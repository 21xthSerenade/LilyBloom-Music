package com.lilybloom.music.data.innertube

import com.lilybloom.music.data.TrackLog
import com.lilybloom.music.data.Http
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import org.schabi.newpipe.extractor.downloader.Request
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

/** Read a picture URL before ExoPlayer spends its first-frame budget on it. */
fun StreamResolver.probeVideo(stream: InnerTubeXResolver.VideoStream): Boolean {
    if ("mpegurl" in stream.mimeType.lowercase()) return true
    val url = stream.url
    val length = url.toHttpUrlOrNull()?.queryParameter("clen")?.toLongOrNull()
    val start = if (length != null && length > AUTH_BOUNDARY_BYTES + PROBE_READ_BYTES) {
        AUTH_BOUNDARY_BYTES
    } else {
        0L
    }
    val window = PlayerClient.rangeBytesFor(url)
    val range = when {
        window != Long.MAX_VALUE -> "bytes=$start-${minOf(start + window, length ?: Long.MAX_VALUE) - 1}"
        length != null -> "bytes=$start-${length - 1}"
        else -> "bytes=$start-"
    }
    val builder = okhttp3.Request.Builder().url(url).header("Range", range)
    val sentHeaders = stream.headers.ifEmpty { mediaHeadersFor(url) }
    sentHeaders.forEach { (name, value) -> builder.header(name, value) }
    return try {
        videoProber.newCall(builder.build()).execute().use { response ->
            val contentType = response.header("Content-Type").orEmpty()
            val ok = response.code in 200..299 &&
                (contentType.startsWith("video/") || contentType.startsWith("application/octet-stream")) &&
                response.body?.source()?.request(PROBE_READ_BYTES) == true
            TrackLog.d(
                TAG,
                "video probe ${if (ok) "ok" else "refused"}: HTTP ${response.code} " +
                    "type=$contentType ${stream.height}p ${stream.codec} via ${stream.profileId}",
                about = stream.videoId,
            )
            ok
        }
    } catch (e: Exception) {
        TrackLog.w(TAG, "video probe failed: ${e.message}", about = stream.videoId)
        false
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

private val videoProber by lazy {
    Http.client.newBuilder()
        .callTimeout(2_500L, TimeUnit.MILLISECONDS)
        .build()
}

internal const val PROBE_TIMEOUT_SECONDS = 6L

/** Where googlevideo stops authorising some clients' URLs (InnerTubeX. */
internal const val AUTH_BOUNDARY_BYTES = 1024L * 1024

/** How much of the answer must actually arrive, to catch a stalled body. */
internal const val PROBE_READ_BYTES = 16L * 1024
