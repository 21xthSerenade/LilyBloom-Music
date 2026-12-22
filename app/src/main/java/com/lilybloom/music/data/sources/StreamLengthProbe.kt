package com.lilybloom.music.data.sources

import com.lilybloom.music.data.Http
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import java.util.concurrent.TimeUnit

/** How big a stream's file is, without reading any of it — for catching an addon that answers a
 * full-length row with a short clip. */
internal object StreamLengthProbe {

    /** The file's total size in bytes, or null when the server will not say. One ranged GET for a
     * single byte, which every server that streams audio has to support for seeking, and which
     * answers the total in `Content-Range`. */
    suspend fun bytesOf(stream: SourceStream): Long? = withContext(Dispatchers.IO) {
        try {
            val request = Request.Builder()
                .url(stream.url)
                .apply { stream.headers.forEach { (name, value) -> header(name, value) } }
                .header("Range", "bytes=0-0")
                .get()
                .build()
            client.newCall(request).execute().use { response ->
                when (response.code) {
                    206 -> response.header("Content-Range")
                        ?.substringAfterLast('/')
                        ?.trim()
                        ?.toLongOrNull()
                    200 -> response.header("Content-Length")?.toLongOrNull()
                    else -> null
                }?.takeIf { it > 0 }
            }
        } catch (e: Exception) {
            // Unmeasured is not short. Cancellation included: the caller's
            // own scope still sees it at its next suspension point.
            null
        }
    }

    /** Whether [bytes] of [format] is too small to hold [expectedSec] of audio, give or take
     * [slackSec]. */
    fun tooShort(bytes: Long, format: StreamFormat, expectedSec: Int, slackSec: Int): Boolean {
        if (bytes <= 0 || expectedSec <= 0) return false
        val floorKbps = if (format.isLossless == true) {
            LOSSLESS_FLOOR_KBPS
        } else {
            minOf(format.kbps?.takeIf { it > 0 } ?: LOSSY_FLOOR_KBPS, LOSSY_FLOOR_KBPS)
        }
        val mostSec = bytes * 8.0 / (floorKbps * 1000.0)
        return mostSec < expectedSec - slackSec
    }

    /** Below what any 16-bit stereo FLAC of music runs at; quiet or mono material sits well above it. */
    private const val LOSSLESS_FLOOR_KBPS = 200

    /** Below every lossy tier an addon offers for music, so only a file that is genuinely short falls under it. */
    private const val LOSSY_FLOOR_KBPS = 64

    /** A size question, so it gets a size question's time: it runs before the first note. */
    private val client: OkHttpClient by lazy {
        Http.transportClient.newBuilder()
            .callTimeout(PROBE_TIMEOUT_SEC, TimeUnit.SECONDS)
            .build()
    }

    private const val PROBE_TIMEOUT_SEC = 4L
}
