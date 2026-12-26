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


internal enum class Probe {
    /** Served media bytes; safe to play and to cache. */
    OK,

    /** Answered, but refused this request — the client is the problem. */
    REFUSED,

    /** Never got an answer worth interpreting; blame nothing in particular. */
    UNREACHABLE,

    /** The connection itself was refused before any answer. */
    CONNECTION_REFUSED,
}

/** Read the end of a URL before trusting it. */
internal fun StreamResolver.probe(url: String): Probe {
    val length = url.toHttpUrlOrNull()?.queryParameter("clen")?.toLongOrNull()
    val start = if (length != null && length > AUTH_BOUNDARY_BYTES + PROBE_READ_BYTES) AUTH_BOUNDARY_BYTES else 0L
    val window = PlayerClient.rangeBytesFor(url)
    val range = when {
        window != Long.MAX_VALUE -> "bytes=$start-${minOf(start + window, length ?: Long.MAX_VALUE) - 1}"
        length != null -> "bytes=$start-${length - 1}"
        else -> "bytes=$start-"
    }
    val builder = okhttp3.Request.Builder().url(url)
        .header("Range", range)
    val sentHeaders = mediaHeadersFor(url)
    sentHeaders.forEach { (name, value) -> builder.header(name, value) }
    return try {
        prober.newCall(builder.build()).execute().use { response ->
            val contentType = response.header("Content-Type")
            val verdict = when {
                response.code in REFUSAL_CODES -> Probe.REFUSED
                response.code !in 200..299 && response.code != 416 -> Probe.UNREACHABLE
                contentType?.startsWith("audio/") != true -> Probe.REFUSED
                response.body?.source()?.request(PROBE_READ_BYTES) != true -> Probe.UNREACHABLE
                else -> Probe.OK
            }
            if (verdict != Probe.OK) {
                TrackLog.w(
                    TAG,
                    "probe $verdict: HTTP ${response.code} type=$contentType " +
                        "range=$range ${describeMediaUrl(url)} " +
                        "sent=${sentHeaders.keys.sorted()}",
                )
            }
            verdict
        }
    } catch (e: Exception) {
        TrackLog.w(TAG, "probe failed: ${e.message}")
        if (Http.isConnectionRefused(e)) Probe.CONNECTION_REFUSED else Probe.UNREACHABLE
    }
}

internal val REFUSAL_CODES = setOf(403, 404, 410)

/** A stream URL reduced to what describes it and nothing that could be replayed. */
internal fun StreamResolver.describeMediaUrl(url: String): String {
    val parsed = url.toHttpUrlOrNull() ?: return "url=unparseable"
    return "host=${parsed.host} path=${parsed.encodedPath} " +
        "c=${parsed.queryParameter("c")} itag=${parsed.queryParameter("itag")} " +
        "mime=${parsed.queryParameter("mime")} clen=${parsed.queryParameter("clen")} " +
        "pot=${parsed.queryParameter("pot") != null}"
}

/** The probe's own client: the app's, but on a short leash. */
internal val prober by lazy {
    Http.client.newBuilder()
        .callTimeout(PROBE_TIMEOUT_SECONDS, TimeUnit.SECONDS)
        .build()
}

internal const val PROBE_TIMEOUT_SECONDS = 6L

/** Where googlevideo stops authorising some clients' URLs (InnerTubeX. */
internal const val AUTH_BOUNDARY_BYTES = 1024L * 1024

/** How much of the answer must actually arrive, to catch a stalled body. */
internal const val PROBE_READ_BYTES = 16L * 1024
