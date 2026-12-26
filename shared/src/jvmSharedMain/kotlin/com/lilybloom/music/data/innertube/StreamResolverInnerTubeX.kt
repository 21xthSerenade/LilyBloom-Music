package com.lilybloom.music.data.innertube

import com.lilybloom.music.data.MonotonicClock
import com.lilybloom.music.data.TrackLog
import com.lilybloom.music.data.Http
import com.lilybloom.music.data.NerdStats
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Deferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.async
import kotlinx.coroutines.delay
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import okhttp3.ConnectionPool
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import okhttp3.RequestBody.Companion.toRequestBody
import org.schabi.newpipe.extractor.MediaFormat
import org.schabi.newpipe.extractor.NewPipe
import org.schabi.newpipe.extractor.ServiceList
import org.schabi.newpipe.extractor.downloader.Downloader
import org.schabi.newpipe.extractor.downloader.Request
import org.schabi.newpipe.extractor.downloader.Response
import org.schabi.newpipe.extractor.exceptions.AccountTerminatedException
import org.schabi.newpipe.extractor.exceptions.AgeRestrictedContentException
import org.schabi.newpipe.extractor.exceptions.GeographicRestrictionException
import org.schabi.newpipe.extractor.exceptions.PaidContentException
import org.schabi.newpipe.extractor.exceptions.PrivateContentException
import org.schabi.newpipe.extractor.exceptions.ReCaptchaException
import org.schabi.newpipe.extractor.exceptions.SoundCloudGoPlusContentException
import org.schabi.newpipe.extractor.exceptions.UnsupportedContentInCountryException
import org.schabi.newpipe.extractor.exceptions.YoutubeMusicPremiumContentException
import org.schabi.newpipe.extractor.services.youtube.YoutubeJavaScriptPlayerManager
import org.schabi.newpipe.extractor.stream.AudioStream
import org.schabi.newpipe.extractor.stream.DeliveryMethod
import org.schabi.newpipe.extractor.stream.StreamType
import java.io.IOException
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.TimeUnit


internal suspend fun StreamResolver.resolveUncached(videoId: String): StreamResolver.Stream {
    val resolveStart = MonotonicClock.nowMs()
    val stream = try {
        timed("$videoId InnerTubeX") { innerTubeXStreamAllowingUploads(videoId) }
            ?.let { found ->
                if (!isLiveUrl(found.url)) found
                else timed("$videoId live HLS") { liveHlsStream(videoId) } ?: found
            }
            ?: run {
                TrackLog.w(TAG, "InnerTubeX found no usable stream for $videoId; falling back to extraction")
                timed("$videoId newPipeStream") { newPipeStream(videoId, this::pickForQuality) }
            }
    } catch (e: CancellationException) {
        throw e
    } catch (e: LinkageError) {
        TrackLog.w(
            TAG,
            "resolve hit a linkage failure for $videoId after " +
                "${MonotonicClock.nowMs() - resolveStart}ms: ${e.javaClass.name}: ${e.message}",
            e,
        )
        throw IOException("StreamResolver.Stream resolution cannot run on this device: $e", e)
    } catch (e: Exception) {
        TrackLog.w(
            TAG,
            "resolve failed for $videoId after ${MonotonicClock.nowMs() - resolveStart}ms: " +
                "${e.javaClass.name}: ${e.message}",
            e,
        )
        permanentReason(e)?.let { reason ->
            rememberUnplayable(videoId, reason)
            TrackLog.w(TAG, "$videoId is not playable: $reason; not asking again for 10 minutes")
            throw StreamResolver.PermanentlyUnplayableException(reason)
        }
        throw e
    }
    TrackLog.d(TAG, "TIMING $videoId total resolve: ${MonotonicClock.nowMs() - resolveStart}ms")
    return stream
}

/** A probed stream from [InnerTubeXResolver], or null to fall through to extraction. */
internal suspend fun StreamResolver.innerTubeXStream(
    videoId: String,
    maxKbps: Int = maxKbps(),
    requireM4a: Boolean = false,
    uploaded: Boolean = false,
    escalateToUpload: Boolean = true,
    playRefusedUpload: Boolean = false,
): StreamResolver.Stream? {
    val skip = mutableSetOf<String>()
    var ipv4RetrySpent = false
    var attempt = 0
    while (attempt < INNERTUBEX_ATTEMPTS) {
        attempt++
        val found = try {
            InnerTubeXResolver.extract(videoId, maxKbps, skip, requireM4a, uploaded, premiumAudio())
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            TrackLog.w(TAG, "InnerTubeX failed for $videoId: ${e.javaClass.simpleName}: ${e.message}")
            return null
        } ?: return null
        val verdict = timed("$videoId InnerTubeX ${found.profileId} probe") { probe(found.url) }
        if (verdict == Probe.OK) {
            TrackLog.d(TAG, "resolved $videoId via InnerTubeX ${found.profileId} @ ${found.kbps}kbps")
            return StreamResolver.Stream(found.url, found.kbps, found.mimeType, found.loudnessDb)
        }
        TrackLog.w(TAG, "InnerTubeX ${found.profileId} minted an unusable URL for $videoId: $verdict")

        if (verdict == Probe.CONNECTION_REFUSED && !ipv4RetrySpent && Http.noteConnectionRefused()) {
            ipv4RetrySpent = true
            attempt--
            TrackLog.w(TAG, "stream connection refused for $videoId; retrying resolve over IPv4")
            continue
        }

        if (playRefusedUpload && uploaded && verdict == Probe.REFUSED) {
            TrackLog.w(TAG, "playing $videoId's upload stream despite the probe: it is the only copy")
            return StreamResolver.Stream(found.url, found.kbps, found.mimeType, found.loudnessDb)
        }
        skip += found.profileId

        if (escalateToUpload && attempt == 1 && !uploaded &&
            verdict == Probe.REFUSED && !Innertube.cookie.isNullOrBlank()
        ) {
            askAsUpload(videoId, maxKbps, requireM4a)?.let { return it }
        }
    }
    return null
}

/** One ask for [videoId] as the user's own upload; a hit is remembered in [UploadedTracks]. */
internal suspend fun StreamResolver.askAsUpload(videoId: String, maxKbps: Int, requireM4a: Boolean): StreamResolver.Stream? {
    TrackLog.d(TAG, "first stream for $videoId was refused; asking as an upload")
    val found = try {
        InnerTubeXResolver.extract(videoId, maxKbps, emptySet(), requireM4a, uploaded = true, premium = premiumAudio())
    } catch (e: CancellationException) {
        throw e
    } catch (e: Exception) {
        TrackLog.w(TAG, "asking for $videoId as an upload failed: ${e.javaClass.simpleName}: ${e.message}")
        return null
    }
    if (found == null) {
        TrackLog.w(TAG, "no stream for $videoId when asked as an upload")
        return null
    }
    val verdict = timed("$videoId InnerTubeX ${found.profileId} upload probe") { probe(found.url) }
    if (verdict != Probe.OK) {
        TrackLog.w(TAG, "InnerTubeX ${found.profileId} as an upload for $videoId: $verdict")
        return null
    }
    TrackLog.d(TAG, "resolved $videoId as an upload via InnerTubeX ${found.profileId} @ ${found.kbps}kbps")
    UploadedTracks.mark(videoId)
    return StreamResolver.Stream(found.url, found.kbps, found.mimeType, found.loudnessDb)
}

/** [innerTubeXStream], asked as an upload from the start when the track is known to be one. */
internal suspend fun StreamResolver.innerTubeXStreamAllowingUploads(
    videoId: String,
    maxKbps: Int = maxKbps(),
    requireM4a: Boolean = false,
): StreamResolver.Stream? {
    val known = UploadedTracks.contains(videoId)
    if (known) {
        innerTubeXStream(videoId, maxKbps, requireM4a, uploaded = true, playRefusedUpload = true)
            ?.let { return it }
        TrackLog.w(TAG, "$videoId is marked as an upload but did not resolve as one; trying an ordinary ask")
        return innerTubeXStream(videoId, maxKbps, requireM4a, uploaded = false, escalateToUpload = false)
    }
    return innerTubeXStream(videoId, maxKbps, requireM4a)
}
