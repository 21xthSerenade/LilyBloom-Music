package com.lilybloom.music.playback

import android.media.MediaMetadataRetriever
import android.net.Uri
import com.lilybloom.music.data.TelemetryProvenance
import androidx.media3.common.C
import androidx.media3.common.Format
import androidx.media3.common.MediaItem
import androidx.media3.common.MimeTypes
import androidx.media3.common.Player
import androidx.media3.exoplayer.ExoPlayer
import kotlinx.coroutines.guava.await
import kotlinx.coroutines.guava.future
import com.lilybloom.music.data.listentogether.ListenTogether
import com.lilybloom.music.data.sources.SourceRegistry
import com.lilybloom.music.download.Downloads
import com.lilybloom.music.data.NerdStats
import com.lilybloom.music.data.TrackLog
import com.lilybloom.music.data.innertube.StreamResolver
import com.lilybloom.music.data.sources.TrackMatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import kotlinx.coroutines.CancellationException

/** Starts the second look for the playing track. */
internal fun PlaybackService.lookForBetterCopy(player: ExoPlayer) {
    val item = player.currentMediaItem ?: return
    val mediaId = item.mediaId
    val uri = item.localConfiguration?.uri
    val alreadyPending = QualityUpgrade.isPending(mediaId)
    val shelved = QualityUpgrade.shelvedFor(mediaId)
    if (shelved == null && !alreadyPending && !QualityUpgrade.couldStillUpgrade(mediaId, uri)) return
    if (upgradeJob?.isActive == true) {
        if (upgradeFor == mediaId) return
        cancelStaleUpgradeJob()
    }
    upgradeFor = mediaId
    if (alreadyPending) {
        TrackLog.d("LilyBloom Music", "looking again for a better copy of $mediaId", about = mediaId)
    }
    upgradeJob = scope.launch(TrackLog.about(mediaId)) {
        if (shelved != null) {
            TrackLog.d("LilyBloom Music", "re-offering the upgrade already proved for $mediaId")
            NerdStats.onLosslessRaceStart(mediaId)
            try {
                swapIn(mediaId, shelved)
            } finally {
                NerdStats.onLosslessRaceEnd(mediaId)
            }
            return@launch
        }
        val playingSeconds = withTimeoutOrNull(DURATION_SETTLE_MS) {
            while (true) {
                val ms = withContext(Dispatchers.Main) {
                    this@lookForBetterCopy.player
                        ?.takeIf { it.currentMediaItem?.mediaId == mediaId }
                        ?.duration
                        ?: 0L
                }
                if (ms > 0) return@withTimeoutOrNull ((ms + 500) / 1000).toInt()
                delay(UPGRADE_PROVE_STEP_MS)
            }
            @Suppress("UNREACHABLE_CODE") null
        }
        if (!QualityUpgrade.isPending(mediaId) &&
            (uri == null || !adoptCachedTrack(mediaId, uri, playingSeconds))
        ) {
            return@launch
        }
        val better = withContext(Dispatchers.IO) {
            QualityUpgrade.lookAgain(mediaId, playingSeconds)
        } ?: return@launch
        try {
            swapIn(mediaId, better)
        } finally {
            NerdStats.onLosslessRaceEnd(mediaId)
        }
    }
}

/** Direct Source Stream's resolve: the addons first and alone. */
internal suspend fun PlaybackService.resolveDirect(videoId: String, target: TrackMatcher.Target): Resolved {
    val direct = runCatching { DirectSourceGate.lookup(videoId, target) }
        .onFailure { if (it is CancellationException) throw it }
        .getOrNull()
    if (direct != null) return Resolved.Module(direct)
    val running = DirectSourceGate.stillLooking(videoId)
    TrackLog.d(
        "LilyBloom Music",
        if (running != null) {
            "no addon answered for '${target.title}' within " +
                "${DirectSourceGate.LOOKUP_TIMEOUT_MS / 1000}s; starting it on YouTube and still looking"
        } else {
            "no addon served '${target.title}' directly; playing it from YouTube"
        },
        about = videoId,
    )
    val url = try {
        StreamResolver.resolve(videoId)
    } catch (e: Exception) {
        if (e is CancellationException) throw e
        return Resolved.Module(running?.await() ?: throw e)
    }
    DirectSourceGate.startedOnYouTube(videoId, target)
    return Resolved.YouTube(url)
}

/** What the renderer was handed, with the gaps its container left filled in from the. */
internal fun Format.measure(): Measured {
    val streamInfo = flacStreamInfo()
    val rendererDepth = if (pcmEncoding == C.ENCODING_PCM_FLOAT) null else bitDepthOf(pcmEncoding)
    return Measured(
        sampleRateHz = sampleRate.takeIf { it > 0 } ?: streamInfo?.sampleRateHz,
        channels = channelCount.takeIf { it > 0 } ?: streamInfo?.channels,
        bitDepth = rendererDepth ?: streamInfo?.bitDepth,
    )
}

/** The STREAMINFO block carried in this format's initialization data. */
internal fun Format.flacStreamInfo(): FlacStreamInfo? {
    if (sampleMimeType != MimeTypes.AUDIO_FLAC) return null
    val data = initializationData.firstOrNull() ?: return null
    fun byteAt(i: Int) = data[i].toInt() and 0xFF
    fun headerAt(i: Int) = data.size > i + 3 &&
        (byteAt(i) and 0x7F) == 0 &&
        byteAt(i + 1) == 0 && byteAt(i + 2) == 0 && byteAt(i + 3) == STREAM_INFO_BYTES
    val body = when {
        data.size >= 4 && String(data, 0, 4, Charsets.US_ASCII) == "fLaC" ->
            if (headerAt(4)) 8 else 4
        headerAt(0) -> 4
        else -> 0
    }
    if (data.size < body + STREAM_INFO_BYTES) return null
    fun at(i: Int) = byteAt(body + i)
    val sampleRate = (at(10) shl 12) or (at(11) shl 4) or (at(12) shr 4)
    val channels = ((at(12) shr 1) and 0x07) + 1
    val bitDepth = (((at(12) and 0x01) shl 4) or (at(13) shr 4)) + 1
    return FlacStreamInfo(sampleRate, channels, bitDepth).takeIf { sampleRate > 0 }
}

/** Publishes what the decoder is really being fed. */
internal fun PlaybackService.isLocalPlayback(mediaId: String, mediaItem: MediaItem?): Boolean {
    if (mediaId.startsWith("content://") || mediaId.startsWith("file://") || mediaId.startsWith("/")) {
        return true
    }
    val uri = mediaItem?.localConfiguration?.uri
    if (uri != null && (uri.scheme == "file" || uri.scheme == "content")) {
        return true
    }
    val requestUri = mediaItem?.requestMetadata?.mediaUri
    if (requestUri != null && (requestUri.scheme == "file" || requestUri.scheme == "content")) {
        return true
    }
    val extras = mediaItem?.mediaMetadata?.extras
    val localUri = extras?.getString(EXTRA_LOCAL_URI)
    if (!localUri.isNullOrBlank() && (localUri.startsWith("content://") || localUri.startsWith("file://"))) {
        return true
    }
    val localPath = extras?.getString(EXTRA_LOCAL_PATH)
    if (!localPath.isNullOrBlank()) {
        return true
    }
    if (Downloads.verifiedSavedUri(mediaId) != null) {
        return true
    }
    return false
}

internal fun PlaybackService.currentSourceName(mediaId: String?, mediaItem: MediaItem?): String? {
    val id = mediaId ?: return null
    if (isLocalPlayback(id, mediaItem)) {
        return "Local Storage"
    }

    // 1. Forced upgrade stream on active playback URI
    val uri = mediaItem?.localConfiguration?.uri
    if (uri != null) {
        QualityUpgrade.forcedStream(uri)?.let { upgraded ->
            val name = upgraded.sourceConfigId?.let { SourceRegistry.config(it)?.displayName }
            if (!name.isNullOrBlank()) return name
        }
    }

    // 2. Exact recorded source for this media item
    val exactRecorded = NerdStats.exactSourceFor(id)
    if (!exactRecorded.isNullOrBlank()) return exactRecorded

    val sourceTrack = SourceRegistry.parseTrackKey(id)
    if (sourceTrack != null) {
        val config = SourceRegistry.config(sourceTrack.first)
        if (config != null) return config.displayName
        return "Unknown"
    }

    StreamChoice.of(id)?.let { serving ->
        val name = serving.sourceConfigId?.let { SourceRegistry.config(it)?.displayName }
            ?: if (StreamChoice.isSubstitute(id)) "Module" else null
        if (!name.isNullOrBlank()) return name
    }

    // 5. Virtual lilybloom://source?s=... playback URI
    if (uri?.authority == "source") {
        val configId = uri.getQueryParameter("s")
        val name = configId?.let { SourceRegistry.config(it)?.displayName }
        if (!name.isNullOrBlank()) return name
        return "Unknown"
    }

    val recorded = NerdStats.sourceFor(id)
    if (!recorded.isNullOrBlank()) return recorded

    // 7. YouTube video ID
    if (id.length == 11 || uri?.getQueryParameter("v") != null) {
        return "YouTube"
    }

    return "Unknown"
}

internal fun PlaybackService.resolveLocalUri(mediaId: String, mediaItem: MediaItem?): Uri? {
    val directUriStr = when {
        mediaId.startsWith("content://") || mediaId.startsWith("file://") -> mediaId
        mediaId.startsWith("/") -> "file://$mediaId"
        else -> null
    }
    if (directUriStr != null) return Uri.parse(directUriStr)

    val localConfigUri = mediaItem?.localConfiguration?.uri
    if (localConfigUri != null && (localConfigUri.scheme == "file" || localConfigUri.scheme == "content")) {
        return localConfigUri
    }

    val requestUri = mediaItem?.requestMetadata?.mediaUri
    if (requestUri != null && (requestUri.scheme == "file" || requestUri.scheme == "content")) {
        return requestUri
    }

    val extras = mediaItem?.mediaMetadata?.extras
    val localUriStr = extras?.getString(EXTRA_LOCAL_URI)
    if (!localUriStr.isNullOrBlank()) {
        return Uri.parse(localUriStr)
    }

    val localPath = extras?.getString(EXTRA_LOCAL_PATH)
    if (!localPath.isNullOrBlank()) {
        return Uri.fromFile(java.io.File(localPath))
    }

    val downloadedUri = Downloads.verifiedSavedUri(mediaId)
    if (downloadedUri != null) {
        return Uri.parse(downloadedUri)
    }

    return null
}

internal fun PlaybackService.resolveLocalBitrate(mediaId: String, mediaItem: MediaItem?) {
    if (!isLocalPlayback(mediaId, mediaItem)) return
    if (localBitrateCache.containsKey(mediaId)) return

    val uri = resolveLocalUri(mediaId, mediaItem) ?: return
    scope.launch(Dispatchers.IO) {
        val kbps = runCatching {
            val retriever = MediaMetadataRetriever()
            var bps: Long? = null
            var durMs: Long? = null
            try {
                retriever.setDataSource(this@resolveLocalBitrate, uri)
                bps = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_BITRATE)?.toLongOrNull()
                durMs = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION)?.toLongOrNull()
            } finally {
                retriever.release()
            }

            if (bps != null && bps > 0) {
                ((bps + 500L) / 1000L).toInt()
            } else if (durMs != null && durMs > 0) {
                val sizeBytes = when (uri.scheme) {
                    "file" -> uri.path?.let { java.io.File(it).length() }
                    "content" -> contentResolver.openFileDescriptor(uri, "r")?.use { it.statSize }
                    else -> null
                }
                if (sizeBytes != null && sizeBytes > 0) {
                    ((sizeBytes * 8000L) / durMs / 1000L).toInt().takeIf { it > 0 }
                } else null
            } else null
        }.getOrNull()

        if (kbps != null && kbps > 0) {
            localBitrateCache[mediaId] = kbps
            withContext(Dispatchers.Main) {
                if (player?.currentMediaItem?.mediaId == mediaId) {
                    publishNerdStats()
                }
            }
        }
    }
}

internal fun PlaybackService.publishNerdStats() {
    val player = player ?: return
    val format = player.audioFormat
    val mediaId = player.currentMediaItem?.mediaId
    val generation = NerdStats.currentGeneration
    val measured = format?.measure()
    val dsd = format?.codecs?.takeIf { it.startsWith("dsd") }
    val dsdRateHz = dsd?.removePrefix("dsd")?.toIntOrNull()?.times(44_100)
    val isLossless = dsd != null || NerdStats.isLosslessMime(format?.sampleMimeType)
    val isRawPcm = NerdStats.isRawPcm(format?.sampleMimeType)
    val pcmDataRate = measured?.pcmBitrateKbps

    val (bitrate, provenance) = when {
        format?.averageBitrate != null && format.averageBitrate > 0 ->
            Pair((format.averageBitrate + 500) / 1000, TelemetryProvenance.AUTHORITATIVE)
        format?.bitrate != null && format.bitrate > 0 ->
            Pair((format.bitrate + 500) / 1000, TelemetryProvenance.AUTHORITATIVE)
        mediaId != null && localBitrateCache.containsKey(mediaId) ->
            Pair(localBitrateCache[mediaId], TelemetryProvenance.AUTHORITATIVE)
        dsd == null && isRawPcm && pcmDataRate != null ->
            Pair(pcmDataRate, TelemetryProvenance.DERIVED)
        else ->
            NerdStats.sourceBitrate(mediaId) { measuredStreamKbps(player) }
                ?: Pair(null, TelemetryProvenance.UNKNOWN)
    }

    NerdStats.publish(NerdStats.Snapshot(
        mimeType = dsd?.let { "audio/$it" } ?: format?.sampleMimeType,
        bitrateKbps = bitrate,
        bitrateProvenance = provenance,
        pcmDataRateKbps = if (isLossless) pcmDataRate else null,
        sampleRateHz = dsdRateHz ?: measured?.sampleRateHz,
        channels = measured?.channels,
        bitDepth = if (dsd != null) 1 else if (isLossless) measured?.bitDepth else null,
        claimed = NerdStats.declaredFormat(mediaId),
        sourceName = currentSourceName(mediaId, player.currentMediaItem),
        container = when (format?.containerMimeType) {
            "audio/x-dsf" -> "DSF"
            "audio/x-dff" -> "DFF"
            "audio/x-wav", "audio/vnd.wave", "audio/wav" -> "WAV"
            else -> null
        },
        mediaId = mediaId,
    ), expectedGeneration = generation)
}

/** The playing stream's real bitrate: its full size over its length. */
internal fun PlaybackService.measuredStreamKbps(player: Player): Int? {
    val uri = player.currentMediaItem?.localConfiguration?.uri ?: return null
    val key = uri.toString()
    measuredBitrateCache[key]?.let { return it }
    val durationMs = player.duration.takeIf { it != C.TIME_UNSET && it > 0 } ?: return null
    if (measuringBitrate.add(key)) {
        scope.launch(Dispatchers.IO) {
            try {
                val bytes = AudioCache.contentLengthOf(uri)
                if (bytes > 0) {
                    val kbps = (bytes * 8 / durationMs).toInt()
                    if (kbps > 0) measuredBitrateCache[key] = kbps
                }
            } finally {
                measuringBitrate.remove(key)
            }
        }
    }
    return null
}

/** Serialize only the bounded window needed for a future cold-start resume. */
internal fun PlaybackService.saveQueueSnapshot(player: ExoPlayer) {
    if (ListenTogether.state.value.inParty) return
    if (player.mediaItemCount == 0) {
        persistedQueueStart = 0
        LastPlayed.clear()
        BoundedContextPersistence.clear()
        return
    }
    val range = LastPlayed.window(player.mediaItemCount, player.currentMediaItemIndex)
    if (range.isEmpty()) return
    persistedQueueStart = range.first
    LastPlayed.saveQueue(
        songs = range.map { player.getMediaItemAt(it).toSong() },
        index = player.currentMediaItemIndex - range.first,
    )
    saveBoundedContextSnapshot(player)
    savePlaybackState(player)
}

/** PCM sample depth the renderer settled on, in bits. */
internal fun bitDepthOf(pcmEncoding: Int): Int? = when (pcmEncoding) {
    C.ENCODING_PCM_8BIT -> 8
    C.ENCODING_PCM_16BIT, C.ENCODING_PCM_16BIT_BIG_ENDIAN -> 16
    C.ENCODING_PCM_24BIT, C.ENCODING_PCM_24BIT_BIG_ENDIAN -> 24
    C.ENCODING_PCM_32BIT, C.ENCODING_PCM_32BIT_BIG_ENDIAN -> 32
    C.ENCODING_PCM_FLOAT -> 32
    else -> null
}
