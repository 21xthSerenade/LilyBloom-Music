package com.lilybloom.music.data.innertube

import com.lilybloom.music.data.MonotonicClock
import com.lilybloom.music.data.TrackLog
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import org.schabi.newpipe.extractor.MediaFormat
import org.schabi.newpipe.extractor.NewPipe
import org.schabi.newpipe.extractor.ServiceList
import org.schabi.newpipe.extractor.exceptions.AccountTerminatedException
import org.schabi.newpipe.extractor.exceptions.AgeRestrictedContentException
import org.schabi.newpipe.extractor.exceptions.GeographicRestrictionException
import org.schabi.newpipe.extractor.exceptions.PaidContentException
import org.schabi.newpipe.extractor.exceptions.PrivateContentException
import org.schabi.newpipe.extractor.exceptions.SoundCloudGoPlusContentException
import org.schabi.newpipe.extractor.exceptions.UnsupportedContentInCountryException
import org.schabi.newpipe.extractor.exceptions.YoutubeMusicPremiumContentException
import org.schabi.newpipe.extractor.stream.AudioStream
import org.schabi.newpipe.extractor.stream.DeliveryMethod
import org.schabi.newpipe.extractor.stream.StreamType
import org.schabi.newpipe.extractor.stream.VideoStream as NewPipeVideoStream
import java.io.IOException


/** NewPipe's full extractor, kept for the case where every player client has been turned. */
internal suspend fun StreamResolver.newPipeStream(
    videoId: String,
    select: (List<Pair<Int, AudioStream>>) -> AudioStream?,
): StreamResolver.Stream {
    var failure: Exception? = null
    repeat(EXTRACTION_ATTEMPTS) { attempt ->
        if (attempt > 0) delay(EXTRACTION_RETRY_MS * attempt)
        try {
            return extractStream(videoId, select)
        } catch (e: CancellationException) {
            throw e
        } catch (e: LinkageError) {
            throw IOException("Extractor cannot run on this device: $e", e)
        } catch (e: Exception) {
            permanentReason(e)?.let { reason ->
                TrackLog.w(TAG, "extraction will not succeed for $videoId: $reason")
                throw e
            }
            TrackLog.w(
                TAG,
                "extraction attempt ${attempt + 1} of $EXTRACTION_ATTEMPTS failed for $videoId: ${e.message}",
            )
            failure = e
        }
    }
    throw failure ?: IllegalStateException("Track unavailable: no audio streams")
}

/** The HLS playlist of a live broadcast, or null when [videoId] is not live or has none. */
internal suspend fun StreamResolver.liveHlsStream(videoId: String): StreamResolver.Stream? = try {
    extractionGate.withLock {
        withContext(Dispatchers.IO) {
            val extractor = ServiceList.YouTube.getStreamExtractor(
                "https://www.youtube.com/watch?v=$videoId",
            )
            extractor.fetchPage()
            val live = extractor.streamType == StreamType.LIVE_STREAM ||
                extractor.streamType == StreamType.AUDIO_LIVE_STREAM
            extractor.hlsUrl.takeIf { live && it.isNotBlank() }?.let {
                TrackLog.d(TAG, "live stream $videoId served from its HLS playlist")
                StreamResolver.Stream(url = it, kbps = 0, mimeType = "application/x-mpegURL")
            }
        }
    }
} catch (e: CancellationException) {
    throw e
} catch (e: Exception) {
    TrackLog.w(TAG, "live HLS lookup failed for $videoId: ${e.message}")
    null
}

/** Why [e] means "never", or null if it only means "not just now". */
internal fun StreamResolver.permanentReason(e: Throwable): String? = when (e) {
    is StreamResolver.PermanentlyUnplayableException -> e.message ?: "This track cannot be played"
    is AgeRestrictedContentException ->
        if (Innertube.cookie == null) {
            "This track is age-restricted. Sign in to YouTube to play it."
        } else {
            "YouTube will not serve this age-restricted track to this app."
        }
    is GeographicRestrictionException -> "This track isn't available in your country"
    is UnsupportedContentInCountryException -> "This track isn't available in your country"
    is PaidContentException -> "This track is paid content"
    is YoutubeMusicPremiumContentException -> "This track needs YouTube Music Premium"
    is PrivateContentException -> "This track is private"
    is AccountTerminatedException -> "The channel behind this track was terminated"
    is SoundCloudGoPlusContentException -> "This track needs SoundCloud Go+"
    else -> e.cause?.takeIf { it !== e }?.let(this::permanentReason)
}

/** How many times the watch page is worth asking for before giving up. */
internal const val EXTRACTION_ATTEMPTS = 3

/** Multiplied by the attempt number, so the wait grows if the first retry doesn't take. */
internal const val EXTRACTION_RETRY_MS = 1000L

/** One extraction at a time, across the whole app. */
internal val extractionGate = Mutex()

internal suspend fun StreamResolver.extractStream(
    videoId: String,
    select: (List<Pair<Int, AudioStream>>) -> AudioStream?,
): StreamResolver.Stream = extractionGate.withLock {
    withContext(Dispatchers.IO) {
        val waited = MonotonicClock.nowMs()
        val extractor = ServiceList.YouTube.getStreamExtractor(
            "https://www.youtube.com/watch?v=$videoId",
        )
        extractor.fetchPage()
        val candidates = extractor.audioStreams
            .filter {
                !it.content.isNullOrBlank() &&
                    it.deliveryMethod == DeliveryMethod.PROGRESSIVE_HTTP
            }
        val stream = select(candidates.map { it.averageBitrate to it })
            ?: error("Track unavailable: no audio streams")
        TrackLog.d(
            TAG,
            "NewPipe picked ${stream.format?.name} @ ${stream.averageBitrate}kbps " +
                "(extraction held the gate ${MonotonicClock.nowMs() - waited}ms)",
        )
        StreamResolver.Stream(
            url = stream.content,
            kbps = stream.averageBitrate,
            mimeType = stream.mime,
        )
    }
}

/** The container, which is all NewPipe's mime type reports. `MediaFormat.WEBMA_OPUS`. */
internal val AudioStream.mime: String get() = format?.mimeType.orEmpty()

/** Whether these bytes are AAC in MP4, asked of the format rather than its name. */
internal val AudioStream.isM4a: Boolean
    get() = format == MediaFormat.M4A

internal val AudioStream.isWebmOpus: Boolean
    get() = format == MediaFormat.WEBMA_OPUS


/** NewPipe video-only picture, last resort when InnerTubeX clients are refused. */
suspend fun StreamResolver.newPipeVideo(
    videoId: String,
    maxHeight: Int,
): InnerTubeXResolver.VideoStream? = extractionGate.withLock {
    withContext(Dispatchers.IO) {
        val extractor = ServiceList.YouTube.getStreamExtractor(
            "https://www.youtube.com/watch?v=$videoId",
        )
        extractor.fetchPage()
        val all = extractor.videoOnlyStreams.filter {
            !it.content.isNullOrBlank() &&
                it.deliveryMethod == DeliveryMethod.PROGRESSIVE_HTTP &&
                it.height > 0
        }
        val decodable = all.filterNot { it.isAv1 }.ifEmpty { all }
        val fitting = decodable.filter { it.height <= maxHeight }
            .ifEmpty { decodable.minByOrNull { it.height }?.let(::listOf).orEmpty() }
        val pick = fitting.maxWithOrNull(
            compareBy<NewPipeVideoStream>({ it.height }, { it.isH264 }, { it.bitrate }),
        ) ?: return@withContext null
        val url = pick.content
        TrackLog.d(
            TAG,
            "NewPipe picture for $videoId: ${pick.width}x${pick.height} ${pick.codec} " +
                "(${all.size} video-only streams)",
            about = videoId,
        )
        InnerTubeXResolver.VideoStream(
            videoId = videoId,
            url = url,
            width = pick.width,
            height = pick.height,
            mimeType = pick.format?.mimeType.orEmpty(),
            headers = PlayerClient.forStreamUrl(url).mediaHeaders(),
            heights = all.map { it.height }.distinct().sortedDescending(),
            profileId = NEWPIPE_VIDEO_PROFILE,
        )
    }
}

private val NewPipeVideoStream.isH264: Boolean get() = codec?.startsWith("avc1") == true
private val NewPipeVideoStream.isAv1: Boolean get() = codec?.startsWith("av01") == true
