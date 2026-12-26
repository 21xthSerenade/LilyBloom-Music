package com.lilybloom.music.playback

import android.net.Uri
import android.os.SystemClock
import androidx.media3.common.MediaItem
import androidx.media3.common.Player
import androidx.media3.exoplayer.DefaultLoadControl
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.upstream.BandwidthMeter
import androidx.media3.exoplayer.upstream.DefaultBandwidthMeter
import kotlinx.coroutines.guava.await
import com.lilybloom.music.data.sources.SourceRegistry
import com.lilybloom.music.data.NerdStats
import com.lilybloom.music.data.TrackLog
import com.lilybloom.music.data.innertube.StreamResolver
import com.lilybloom.music.data.sources.SourceResolver
import com.lilybloom.music.data.sources.SourceStream
import com.lilybloom.music.data.sources.StreamFormat
import com.lilybloom.music.data.sources.TrackMatcher
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.async
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.selects.select
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import kotlin.math.abs

/** Proves the upgraded stream on a second, silent player before a note of the one playing. */
internal suspend fun PlaybackService.auditionUpgrade(
    mediaId: String,
    at: SwapPoint,
    upgradedUri: String,
    stream: SourceStream,
    renditionAlreadyFilled: Boolean,
): Long? {
    QualityUpgrade.beginAudition(mediaId)
    val startedAt = SystemClock.elapsedRealtime()
    val meter = CountingBandwidthMeter(DefaultBandwidthMeter.getSingletonInstance(this))
    withContext(Dispatchers.IO) {
        if (!renditionAlreadyFilled) AudioCache.discardRendition(Uri.parse(upgradedUri))
        AudioCache.warmRange(Uri.parse(upgradedUri), 0, UPGRADE_HEADER_BYTES)
    }
    val audition = withContext(Dispatchers.Main) {
        buildAuditionPlayer(meter).apply {
            setMediaItem(
                at.item.buildUpon()
                    .setUri(upgradedUri)
                    .withResolvedStreamType(stream.url)
                    .build(),
            )
            seekTo(at.position)
            prepare()
        }
    }
    val warmedThrough: Long?
    try {
        warmedThrough = withTimeoutOrNull(UPGRADE_AUDITION_MS) {
            while (true) {
                val verdict = withContext(Dispatchers.Main) {
                    auditionVerdict(audition, at.duration, stream, meter.bytes.get())
                }
                when (verdict) {
                    is Audition.Ready -> return@withTimeoutOrNull verdict.bufferedTo
                    is Audition.Rejected -> {
                        TrackLog.w("LilyBloom Music", "upgrade dropped before it was heard: ${verdict.why}")
                        return@withTimeoutOrNull null
                    }
                    Audition.Waiting -> delay(UPGRADE_PROVE_STEP_MS)
                }
            }
            @Suppress("UNREACHABLE_CODE") null
        }
    } finally {
        withContext(NonCancellable + Dispatchers.Main) { audition.release() }
        QualityUpgrade.endAudition(mediaId)
    }
    val took = SystemClock.elapsedRealtime() - startedAt
    if (warmedThrough == null) {
        TrackLog.d("LilyBloom Music", "upgrade for $mediaId never proved itself in ${took}ms")
        return null
    }
    TrackLog.d(
        "LilyBloom Music",
        "upgrade to ${stream.format.summary} proved in ${took}ms, buffered through ${warmedThrough}ms",
    )
    delay(AUDITION_RELEASE_MS)
    TrackLog.d("LilyBloom Music", AudioCache.cachedSummary(Uri.parse(upgradedUri)))
    return warmedThrough
}

/** Tells Media3 the type of a stream found behind one of our virtual `lilybloom://`. */
internal fun MediaItem.Builder.withResolvedStreamType(streamUrl: String): MediaItem.Builder =
    StreamContainer.manifestMimeOf(streamUrl)?.let(::setMimeType) ?: this

/** Main thread. */
internal fun PlaybackService.auditionVerdict(
    audition: ExoPlayer,
    previousDuration: Long,
    stream: SourceStream,
    bytesLoaded: Long,
): Audition {
    audition.playerError?.let {
        return Audition.Rejected("${it.errorCodeName} opening ${stream.format.summary}")
    }
    if (audition.playbackState == Player.STATE_ENDED) {
        return Audition.Rejected("replacement ended immediately")
    }
    if (audition.playbackState != Player.STATE_READY) return Audition.Waiting
    val length = audition.duration
    if (length <= 0) return Audition.Waiting
    if (previousDuration > 0 && abs(length - previousDuration) > upgradeLengthSlackMs) {
        return Audition.Rejected("replacement is ${length}ms against ${previousDuration}ms")
    }
    val mime = audition.audioFormat?.sampleMimeType
    if (mime != null && stream.format.isLossless == true && !NerdStats.isLosslessMime(mime)) {
        return Audition.Rejected("promised ${stream.format.summary}, decoder was handed $mime")
    }
    val buffered = audition.bufferedPosition
    val wantedThrough = (player?.currentPosition ?: 0L) + UPGRADE_PREBUFFER_MS
    if (buffered >= wantedThrough || audition.bufferedPercentage >= 100) {
        if (bytesLoaded < MIN_PROVEN_LOAD_BYTES) return Audition.Waiting
        return Audition.Ready(buffered)
    }
    return Audition.Waiting
}

/** The throwaway player an upgrade is proved on. */
internal fun PlaybackService.buildAuditionPlayer(meter: BandwidthMeter): ExoPlayer = ExoPlayer.Builder(this)
    .setRenderersFactory(FfmpegFallbackRenderersFactory(this))
    .setMediaSourceFactory(requireNotNull(mediaSourceFactory))
    .setBandwidthMeter(meter)
    .setLoadControl(
        DefaultLoadControl.Builder()
            .setBufferDurationsMs(
                AUDITION_BUFFER_MS,
                AUDITION_BUFFER_MS,
                START_PLAYBACK_MS,
                START_PLAYBACK_MS,
            )
            .setTargetBufferBytes(AUDITION_BUFFER_BYTES)
            .build(),
    )
    .build()
    .apply {
        playWhenReady = false
        volume = 0f
    }

/** Puts the old stream back if the upgraded one turns out to be broken. */
internal fun PlaybackService.watchUpgrade(
    mediaId: String,
    previousUri: String,
    position: Long,
    previousDuration: Long,
    previousFormat: StreamFormat?,
) {
    if (previousDuration <= 0) return
    scope.launch(TrackLog.about(mediaId)) {
        val agreed = withTimeoutOrNull(UPGRADE_PROVE_MS) {
            while (true) {
                val current = player?.takeIf { it.currentMediaItem?.mediaId == mediaId }
                    ?: return@withTimeoutOrNull false
                val now = current.duration
                if (now > 0) return@withTimeoutOrNull abs(now - previousDuration) <= upgradeLengthSlackMs
                if (current.playbackState == Player.STATE_ENDED) return@withTimeoutOrNull false
                delay(UPGRADE_PROVE_STEP_MS)
            }
            @Suppress("UNREACHABLE_CODE") false
        }
        if (agreed == true) return@launch
        val player = player ?: return@launch
        val item = player.currentMediaItem ?: return@launch
        if (item.mediaId != mediaId) return@launch
        TrackLog.w(
            "LilyBloom Music",
            "upgrade reverted: replacement reports ${player.duration}ms against " +
                "${previousDuration}ms (state=${player.playbackState}, " +
                "buffered=${player.bufferedPosition}ms)",
        )
        QualityUpgrade.forget(mediaId)
        if (previousFormat != null) {
            val prevSource = StreamChoice.of(mediaId)?.sourceConfigId?.let { SourceRegistry.config(it)?.displayName }
                ?: if (StreamChoice.isSubstitute(mediaId)) "Module" else "YouTube"
            NerdStats.onSourceStream(mediaId, previousFormat, prevSource)
        } else {
            NerdStats.clearDeclared(mediaId)
        }
        swappingMediaId = mediaId
        val abandoned = item.localConfiguration?.uri
        player.replaceMediaItem(
            player.currentMediaItemIndex,
            item.buildUpon()
                .setUri(previousUri)
                .setMimeType(null)
                .build(),
        )
        player.seekTo(player.currentMediaItemIndex, position)
        player.prepare()
        abandoned?.let {
            launch(Dispatchers.IO) {
                delay(RECOVERY_DELAY_MS)
                AudioCache.discardRendition(it)
            }
        }
    }
}

/** Resolves a YouTube-queued track by racing the higher-ranked modules against YouTube. */
internal suspend fun PlaybackService.resolveWithModulePriority(
    videoId: String,
    target: TrackMatcher.Target,
): Resolved {
    if (StreamChoice.substitutesRefused(videoId)) {
        return Resolved.YouTube(StreamResolver.resolve(videoId))
    }
    if (DirectSourceGate.isActive()) return resolveDirect(videoId, target)
    NerdStats.onLosslessRaceStart(videoId)
    val lookup = scope.async(Dispatchers.IO + TrackLog.about(videoId)) {
        withTimeoutOrNull(SUBSTITUTE_TIMEOUT_MS) { SourceResolver.substituteForYouTube(target) }
    }
    val fallback = scope.async(Dispatchers.IO + TrackLog.about(videoId)) {
        runCatching { StreamResolver.resolve(videoId) }
    }

    val quick: SourceStream? = select {
        lookup.onAwait { it }
        fallback.onAwait { resolved -> if (resolved.isSuccess) null else lookup.await() }
    }

    if (quick != null && StreamContainer.isManifest(quick.url)) {
        val url = runCatching { fallback.await().getOrThrow() }.getOrNull()
        if (url != null) {
            TrackLog.d(
                "LilyBloom Music",
                "'${target.title}' was offered ${quick.format.summary} as a manifest; " +
                    "starting on YouTube and swapping to it under the music",
                about = videoId,
            )
            val handed = QualityUpgrade.settledForLess(
                mediaId = videoId,
                target = target,
                inFlight = CompletableDeferred(quick),
                playing = NerdStats.pickedBitrateKbps(videoId)?.let { StreamFormat(kbps = it) },
            )
            if (!handed) NerdStats.onLosslessRaceEnd(videoId)
            return Resolved.YouTube(url)
        }
        TrackLog.w(
            "LilyBloom Music",
            "'${target.title}' has only a manifest and YouTube cannot serve it; " +
                "letting it fail once to declare its type",
            about = videoId,
        )
        NerdStats.onLosslessRaceEnd(videoId)
        return Resolved.Module(quick)
    }

    if (quick != null) {
        fallback.cancel()
        if (!quick.belowRequest) {
            NerdStats.onLosslessRaceEnd(videoId)
            return Resolved.Module(quick)
        }
        val settled = QualityUpgrade.settledForLess(
            mediaId = videoId,
            target = target,
            playing = quick.format,
            servedBy = quick.sourceConfigId,
        )
        if (!settled) NerdStats.onLosslessRaceEnd(videoId)
        return Resolved.Module(quick)
    }

    val url = fallback.await().getOrThrow()
    val pending = QualityUpgrade.settledForLess(
        mediaId = videoId,
        target = target,
        inFlight = lookup.takeIf { lookup.isActive },
        playing = NerdStats.pickedBitrateKbps(videoId)?.let { StreamFormat(kbps = it) },
    )
    if (!pending) NerdStats.onLosslessRaceEnd(videoId)
    return Resolved.YouTube(url)
}
