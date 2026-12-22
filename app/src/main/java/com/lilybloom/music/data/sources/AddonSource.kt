package com.lilybloom.music.data.sources

import com.lilybloom.music.data.TrackLog
import com.lilybloom.music.data.model.Song
import com.lilybloom.music.data.proxy.ProxyRouter
import com.lilybloom.music.data.settings.AppSettings
import com.lilybloom.music.data.sources.addon.AddonAuth
import com.lilybloom.music.data.sources.addon.AddonClient
import com.lilybloom.music.data.sources.addon.AddonException
import com.lilybloom.music.data.sources.addon.AddonManifest
import com.lilybloom.music.data.sources.addon.AddonNotFound
import com.lilybloom.music.data.sources.addon.AddonStream
import com.lilybloom.music.data.sources.addon.AddonTrack
import com.lilybloom.music.data.sources.addon.AddonUnavailable
import com.lilybloom.music.playback.StreamContainer
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.util.Collections
import java.util.Locale

/** A [MusicSource] backed by one addon server the user pointed at. */
class AddonSource(
    override val config: SourceConfig,
) : MusicSource, SourceRegistry.ConfigBacked {

    override val configId: String get() = config.id
    override val kind: SourceKind get() = config.kind
    override val displayName: String get() = config.displayName

    /** Holds the pick for this instance's life: changing it is an edit. */
    private val client = AddonClient(config.baseUrl, config.pickedQuality)

    /** Rows this addon has recently handed over, by their own track id. */
    private val rows = Collections.synchronizedMap(
        object : LinkedHashMap<String, AddonTrack>(64, 0.75f, true) {
            override fun removeEldestEntry(eldest: Map.Entry<String, AddonTrack>) = size > MAX_ROWS
        },
    )

    /** The stored config as it is now: the manifest switches change without this source being. */
    private val live: SourceConfig get() = SourceRegistry.config(config.id) ?: config

    /** True while this addon asked for a lossless output (`checkValidLossless`) and none is. */
    private fun shutOut(what: String): Boolean {
        if (!live.awaitsLosslessOutput) return false
        TrackLog.d(TAG, "${config.displayName}: no lossless output connected; not asking it for $what")
        return true
    }

    /** [shutOut], then the manifest's current answer, then [shutOut] again. */
    private suspend fun admitted(what: String): Boolean {
        if (shutOut(what)) return false
        val declared = refreshPolicy()
        if (shutOut(what)) return false
        if ((declared ?: live.lilybloomAuth) != true) return true
        AddonAuth.standingRefusal()?.let { reason ->
            if (reason != loggedRefusal) {
                loggedRefusal = reason
                TrackLog.d(TAG, "${config.displayName}: skipped until verification is retried — $reason")
            }
            return false
        }
        loggedRefusal = null
        return true
    }

    /** The refusal [admitted] last logged a skip for, so a run of skips costs one line. */
    @Volatile
    private var loggedRefusal: String? = null

    /** Reads the manifest (the client's cached copy when there is one) and stores what it says. */
    suspend fun refreshPolicy(): Boolean? =
        client.manifest().fold(
            onSuccess = { manifest ->
                recordPolicy(manifest)
                manifest.requiresLilyBloomAuth
            },
            onFailure = { failure ->
                if (failure is AddonException) {
                    SourceRegistry.markAddonOutdated(config.id)
                    false
                } else {
                    null
                }
            },
        )

    private fun recordPolicy(manifest: AddonManifest) =
        SourceRegistry.updatePolicy(
            config.id,
            manifest.downloadsAllowed,
            manifest.requiresLosslessOutput,
            manifest.qualityOptions,
            manifest.requiresLilyBloomAuth,
        )

    /** Whether this addon is there and is one this app can use. */
    override suspend fun health(): SourceHealth = withContext(Dispatchers.IO) {
        if (config.baseUrl.isBlank()) {
            return@withContext SourceHealth.Rejected("An addon URL is required")
        }
        if (shutOut("a health check")) {
            return@withContext SourceHealth.Rejected(NEEDS_LOSSLESS_OUTPUT)
        }
        client.manifest().fold(
            onSuccess = { manifest ->
                recordPolicy(manifest)
                if (manifest.requiresLilyBloomAuth) client.checkAuth().exceptionOrNull()?.let { failure ->
                    val reason = failure.message ?: "LilyBloom Music couldn't verify this device"
                    return@fold if (failure is AddonUnavailable) {
                        SourceHealth.Unreachable(reason)
                    } else {
                        SourceHealth.Rejected(reason)
                    }
                }
                SourceHealth.Ok(
                    listOfNotNull(
                        manifest.displayName.takeIf { it.isNotBlank() },
                        manifest.version.takeIf { it.isNotBlank() }?.let { "v$it" },
                    ).joinToString(" ").ifBlank { null },
                )
            },
            onFailure = { failure ->
                if (failure is AddonException) SourceRegistry.markAddonOutdated(config.id)
                if (client.probeSearch().isSuccess) {
                    TrackLog.d(TAG, "${config.displayName}: no manifest, but search answers")
                    return@fold SourceHealth.Ok("No manifest · search works")
                }
                val reason = failure.message ?: "Could not reach the addon"
                if (failure is AddonException) {
                    SourceHealth.Rejected(reason)
                } else {
                    TrackLog.w(TAG, "addon unreachable for ${config.displayName}: $reason")
                    SourceHealth.Unreachable(reason)
                }
            },
        )
    }

    /** What the addon calls itself, or null if it has not said yet. */
    suspend fun manifestName(): String? =
        if (shutOut("its name")) null else client.manifest().getOrNull()?.displayName?.ifBlank { null }

    /** One request, one catalogue, in the order the addon returned it. */
    override suspend fun search(
        query: String,
        limit: Int,
        waitForAll: Boolean,
        request: StreamRequest?,
        target: TrackMatcher.Target?,
    ): List<Song> =
        withContext(Dispatchers.IO) {
            if (query.isBlank()) return@withContext emptyList()
            if (!admitted("a search")) return@withContext emptyList()
            val tier = request?.tier ?: AddonClient.TIER_LOSSLESS
            val tracks = client.search(
                query,
                tier,
                title = target?.title.orEmpty(),
                artist = target?.artist.orEmpty(),
            ).getOrElse { failure ->
                TrackLog.w(TAG, "${config.displayName}: search failed — ${failure.message}")
                return@withContext emptyList()
            }
            tracks.asSequence()
                .filter { it.id.isNotBlank() && it.title.isNotBlank() }
                .take(limit)
                .map { track ->
                    rows[track.id] = track
                    Song(
                        videoId = SourceRegistry.trackKey(config.id, track.id),
                        title = track.title,
                        artist = track.artist,
                        albumName = track.album.ifBlank { null },
                        thumbnailUrl = track.artwork,
                        durationText = track.durationSec?.let {
                            "${it / 60}:${"%02d".format(Locale.ROOT, it % 60)}"
                        },
                        sourceQuality = if (track.isDolbyAtmos) {
                            ModuleSource.DOLBY
                        } else {
                            ModuleSource.qualityTier("${track.audioQuality} ${track.format}")
                        },
                        sourceHiRes = !track.isDolbyAtmos && track.isHiRes,
                    )
                }
                .toList()
        }

    override suspend fun stream(trackId: String, request: StreamRequest): SourceStream? =
        stream(trackId, request, stereoOnly = false)

    /** As [stream], for a row the listener picked from the Addons search. */
    suspend fun stream(trackId: String, request: StreamRequest, stereoOnly: Boolean): SourceStream? =
        withContext(Dispatchers.IO) {
            if (!admitted("a stream")) return@withContext null
            val tier = request.tier
            val result = client.stream(trackId, tier, stereoOnly)
            val answer = result.getOrNull()

            if (answer == null) {
                val failure = result.exceptionOrNull()
                if (failure !is AddonNotFound) {
                    TrackLog.w(TAG, "${config.displayName}: stream failed for $trackId — ${failure?.message}")
                }
                return@withContext fromRow(trackId, tier)
            }

            val url = answer.url.ifBlank { null } ?: run {
                TrackLog.w(
                    TAG,
                    "${config.displayName}: no stream for $trackId" +
                        (answer.error?.ifBlank { null }?.let { " — $it" } ?: ""),
                )
                return@withContext fromRow(trackId, tier)
            }

            openable(url, answer, trackId, tier).also { stream ->
                if (stereoOnly && stream?.format?.isDolbyAtmos == true) {
                    TrackLog.w(
                        TAG,
                        "${config.displayName}: asked for the stereo mix of $trackId with no Atmos hint " +
                            "and was sent Atmos anyway",
                    )
                }
            }
        }

    /** The stream the search row carried, when the `/stream` call had nothing. */
    private fun fromRow(trackId: String, tier: String): SourceStream? {
        val row = rows[trackId] ?: return null
        val url = row.streamURL?.ifBlank { null } ?: return null
        TrackLog.d(TAG, "${config.displayName}: using the search row's own URL for $trackId")
        return openable(url, AddonStream(url = url, format = row.format), trackId, tier)
    }

    /** Everything between a URL the addon named and one the player may open. */
    private fun openable(url: String, answer: AddonStream, trackId: String, tier: String): SourceStream? {
        if (ModuleSource.malformed(url)) {
            TrackLog.w(
                TAG,
                "${config.displayName}: malformed URL for $trackId; skipping it — ${url.take(120)}",
            )
            return null
        }
        if (answer.isEncrypted) {
            TrackLog.w(
                TAG,
                "${config.displayName}: $trackId came back encrypted, which LilyBloom Music never asked for — passing",
            )
            return null
        }

        val format = formatOf(answer, url, tier)
        if (ModuleSource.unplayable(format, atmosAllowed = DeviceCodecs.atmosWanted)) {
            val why = DeviceCodecs.atmosRefusal()
            TrackLog.w(
                TAG,
                "${config.displayName}: answered a $tier request with ${format.summary}, $why — passing",
            )
            return null
        }

        answer.transport?.let { StreamContainer.declare(url, it) }

        ProxyRouter.rememberStreamHost(config.id, url)

        return SourceStream(
            url = url,
            format = format,
            durationSec = rows[trackId]?.durationSec,
        )
    }

    /** What is really on the end of the URL, from what the addon said about it. */
    private fun formatOf(answer: AddonStream, url: String, tier: String): StreamFormat {
        val codec = answer.statedCodec?.takeIf { it in AUDIO_CODECS }
            ?: answer.statedContainer?.takeIf { it in SELF_DESCRIBING_CONTAINERS }
            ?: answer.mimeType?.substringAfterLast('/')?.substringBefore(';')?.trim()
                ?.lowercase(Locale.ROOT)?.takeIf { it in AUDIO_CODECS }
            ?: if (answer.isDolbyAtmos) {
                "eac3-joc"
            } else if (ModuleSource.qualityTier(answer.qualityText) == ModuleSource.LOSSLESS) {
                "flac"
            } else {
                url.substringBefore('?').substringAfterLast('.')
                    .lowercase(Locale.ROOT).takeIf { it in AUDIO_CODECS }
            }

        val tierKbps = when (tier) {
            AddonClient.TIER_HIGH -> 320
            AddonClient.TIER_LOW -> 128
            else -> null
        }
        return StreamFormat(
            codec = codec,
            kbps = answer.kbps ?: tierKbps,
            sampleRateHz = answer.sampleRateHz,
            bitDepth = answer.bits,
            kbpsInferred = answer.kbps == null && tierKbps != null,
        )
    }

    /** What this app asks an addon for, in the vocabulary the reference host uses. */
    private val StreamRequest.tier: String
        get() = when (this) {
            is StreamRequest.Lossless -> AddonClient.TIER_LOSSLESS
            is StreamRequest.Best -> AddonClient.TIER_HIGH
            is StreamRequest.Capped ->
                if (maxKbps <= ModuleSource.LOW_CEILING_KBPS) AddonClient.TIER_LOW else AddonClient.TIER_HIGH
        }

    /** Dropped along with the source it belongs to — see [SourceRegistry.publish]. */
    fun release() {
        rows.clear()
        client.clear()
    }

    /** Forces the next completed track lookup back onto the network. */
    fun clearCompletedTrackCalls() {
        client.clearCompletedTrackCalls()
    }

    private companion object {
        const val TAG = "LilyBloom Music"

        /** What a gated addon's health says, for the editor's Test line. */
        const val NEEDS_LOSSLESS_OUTPUT =
            "This addon only works with a lossless output — use a lossless supported device"

        /** How many search rows to remember. */
        const val MAX_ROWS = 256

        /** Containers that name their own codec. */
        val SELF_DESCRIBING_CONTAINERS = setOf("flac", "wav", "mp3", "aiff")

        /** What may be believed as a codec, from a field or from a URL's extension. `mp4` is in. */
        val AUDIO_CODECS = setOf(
            "flac", "alac", "wav", "aiff", "mp3", "aac", "he-aac", "m4a", "mp4",
            "ogg", "opus", "vorbis", "webm", "eac3-joc", "ec3-joc",
        )
    }
}
