package com.lilybloom.music.playback

import android.net.Uri
import android.util.Log
import com.lilybloom.music.data.TrackLog
import androidx.media3.common.C
import androidx.media3.common.util.UnstableApi
import androidx.media3.datasource.DataSource
import androidx.media3.datasource.DataSpec
import androidx.media3.datasource.HttpDataSource
import androidx.media3.datasource.TransferListener
import com.lilybloom.music.data.Http
import com.lilybloom.music.data.innertube.PlayerClient
import com.lilybloom.music.data.innertube.StreamResolver
import java.io.IOException
import java.io.InterruptedIOException

/** Fetches a stream as a run of bounded ranges instead of one open-ended read. googlevideo. */
@UnstableApi
class ChunkedDataSource(
    private val upstream: DataSource,
    private val chunkBytes: Long,
) : DataSource {

    private var baseSpec: DataSpec? = null
    private var position = 0L
    private var bytesRemaining = 0L
    private var chunkRemaining = 0L
    private var chunkOpen = false
    private var rangeBytes = chunkBytes

    /** Set when the request can't be improved on, and is simply forwarded. */
    private var passthrough = false

    override fun addTransferListener(transferListener: TransferListener) {
        upstream.addTransferListener(transferListener)
    }

    /** The total size has to be known up front, or there is no way to say where the last range. */
    override fun open(dataSpec: DataSpec): Long {
        baseSpec = dataSpec
        position = dataSpec.position

        val total = dataSpec.uri.getQueryParameter("clen")?.toLongOrNull()
        if (total == null) {
            passthrough = true
            try {
                val opened = upstream.open(dataSpec)
                chunkOpen = true
                return opened
            } catch (e: Exception) {
                if (e !is InterruptedIOException) {
                    val who = dataSpec.uri.host ?: dataSpec.uri.toString().take(120)
                    TrackLog.w(TAG, "$who refused the stream: ${e.message}")
                    report(dataSpec, e)
                }
                throw e
            }
        }

        passthrough = false
        val end = if (dataSpec.length == C.LENGTH_UNSET.toLong()) {
            total
        } else {
            minOf(total, position + dataSpec.length)
        }
        bytesRemaining = (end - position).coerceAtLeast(0L)
        rangeBytes = minOf(chunkBytes, PlayerClient.rangeBytesFor(dataSpec.uri.toString()))
        if (bytesRemaining > 0) openChunk()
        return bytesRemaining
    }

    private fun openChunk() {
        val length = minOf(rangeBytes, bytesRemaining)
        val spec = requireNotNull(baseSpec).buildUpon()
            .setPosition(position)
            .setLength(length)
            .build()
        var openedUpstream = false
        try {
            val opened = upstream.open(spec)
            openedUpstream = true
            ChunkedRangePolicy.validateOpened(
                position = position,
                requested = length,
                opened = opened,
                headers = upstream.responseHeaders,
            )?.let { throw IOException(it) }
        } catch (e: Exception) {
            if (openedUpstream) {
                runCatching { upstream.close() }
                chunkOpen = false
            }
            if (e !is InterruptedIOException) {
                TrackLog.w(
                    TAG,
                    "range $position-${position + length - 1} refused for " +
                        "${spec.uri.getQueryParameter("c")}: ${e.message}",
                )
                report(spec, e)
            }
            throw e
        }
        chunkRemaining = length
        chunkOpen = true
    }

    /** Hands a refusal back to whoever minted the URL that was refused. */
    private fun report(spec: DataSpec, e: Exception) {
        if (e is HttpDataSource.InvalidResponseCodeException) {
            StreamResolver.onPlaybackRefused(spec.uri.toString(), e.responseCode)
        } else if (Http.isConnectionRefused(e)) {
            StreamResolver.onPlaybackConnectionRefused(spec.uri.toString())
        }
    }

    override fun read(buffer: ByteArray, offset: Int, length: Int): Int {
        if (passthrough) return upstream.read(buffer, offset, length)
        if (bytesRemaining == 0L) return C.RESULT_END_OF_INPUT

        var emptyRanges = 0
        while (true) {
            if (chunkRemaining == 0L) {
                closeChunk()
                openChunk()
            }
            val read = upstream.read(buffer, offset, minOf(length.toLong(), chunkRemaining).toInt())
            if (read != C.RESULT_END_OF_INPUT) {
                position += read
                chunkRemaining -= read
                bytesRemaining -= read
                return read
            }
            emptyRanges++
            if (!ChunkedRangePolicy.shouldRetryEmpty(emptyRanges, bytesRemaining)) {
                throw IOException(
                    "Truncated range at byte $position: $bytesRemaining bytes remain " +
                        "after $emptyRanges empty responses",
                )
            }
            chunkRemaining = 0L
        }
    }

    private fun closeChunk() {
        if (chunkOpen) {
            upstream.close()
            chunkOpen = false
        }
    }

    override fun getUri(): Uri? = upstream.uri ?: baseSpec?.uri

    override fun getResponseHeaders(): Map<String, List<String>> = upstream.responseHeaders

    override fun close() {
        closeChunk()
        baseSpec = null
        bytesRemaining = 0L
        chunkRemaining = 0L
    }

    private companion object {
        const val TAG = "LilyBloom Music"

    }

    /** Wraps [upstream]'s sources so everything opened through it is ranged. */
    class Factory(
        private val upstream: DataSource.Factory,
        private val chunkBytes: Long,
    ) : DataSource.Factory {
        override fun createDataSource(): DataSource =
            ChunkedDataSource(upstream.createDataSource(), chunkBytes)
    }
}

/** Pure range checks, kept apart so truncation cannot masquerade as EOF. */
internal object ChunkedRangePolicy {
    const val MAX_EMPTY_RANGES = 3

    fun shouldRetryEmpty(emptyRanges: Int, bytesRemaining: Long): Boolean =
        bytesRemaining > 0 && emptyRanges < MAX_EMPTY_RANGES

    fun validateOpened(
        position: Long,
        requested: Long,
        opened: Long,
        headers: Map<String, List<String>>,
    ): String? {
        if (opened != C.LENGTH_UNSET.toLong() && opened < requested) {
            return "Truncated range at byte $position: opened $opened of $requested bytes"
        }
        val normalized = headers.entries.associate { it.key.lowercase() to it.value }
        normalized["content-length"]?.firstOrNull()?.toLongOrNull()?.let { contentLength ->
            if (contentLength < requested) {
                return "Truncated range at byte $position: " +
                    "Content-Length $contentLength of $requested bytes"
            }
        }
        normalized["content-range"]?.firstOrNull()?.let { contentRange ->
            val match = Regex("""bytes (\d+)-(\d+)/(\d+|\*)""").matchEntire(contentRange.trim())
                ?: return "Invalid Content-Range at byte $position: $contentRange"
            val start = match.groupValues[1].toLong()
            val end = match.groupValues[2].toLong()
            if (start != position || end - start + 1 < requested) {
                return "Wrong Content-Range at byte $position: $contentRange " +
                    "for $requested bytes"
            }
        }
        return null
    }
}
