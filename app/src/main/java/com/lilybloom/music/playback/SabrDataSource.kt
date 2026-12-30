package com.lilybloom.music.playback

import android.net.Uri
import androidx.media3.common.C
import androidx.media3.common.util.UnstableApi
import androidx.media3.datasource.BaseDataSource
import androidx.media3.datasource.DataSource
import androidx.media3.datasource.DataSpec
import com.lilybloom.music.data.innertube.InnerTubeXResolver
import com.metrolist.innertubex.sabr.ExperimentalSabrApi
import com.metrolist.innertubex.sabr.SabrBootstrap
import com.metrolist.innertubex.sabr.SabrVideoStream
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeoutOrNull
import java.io.IOException
import java.util.TreeMap

@OptIn(ExperimentalSabrApi::class, UnstableApi::class)
class SabrDataSource(
    private val bootstrap: SabrBootstrap,
    private val playbackPositionMs: () -> Long,
    private val onBytes: (Int) -> Unit,
    private val onEvent: (String) -> Unit,
) : BaseDataSource(false) {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val chunks = TreeMap<Long, ByteArray>()
    private var job: Job? = null
    private var position = 0L
    private var remaining = 0L
    private var streamFailed: Throwable? = null
    private var streamEnded = false
    private var openedUri: Uri? = null

    override fun open(dataSpec: DataSpec): Long {
        transferInitializing(dataSpec)
        openedUri = dataSpec.uri
        position = dataSpec.position
        val total = bootstrap.selectedVideoContentLengthBytes ?: C.LENGTH_UNSET.toLong()
        remaining = if (dataSpec.length == C.LENGTH_UNSET.toLong()) {
            if (total == C.LENGTH_UNSET.toLong()) C.LENGTH_UNSET.toLong() else total - position
        } else {
            dataSpec.length
        }
        ensureStream(position)
        transferStarted(dataSpec)
        return remaining
    }

    private fun ensureStream(fromByte: Long) {
        synchronized(chunks) {
            if (chunks.keys.any { it <= fromByte && fromByte < it + chunks[it]!!.size }) return
        }
        job?.cancel()
        streamFailed = null
        streamEnded = false
        val total = bootstrap.selectedVideoContentLengthBytes ?: 0L
        val initialMs = if (fromByte <= 0L || total <= 0L) {
            playbackPositionMs().coerceAtLeast(0L)
        } else {
            (bootstrap.durationMs * fromByte / total).coerceAtLeast(0L)
        }
        onEvent("sabr-open byte=$fromByte initial=${initialMs}ms")
        job = scope.launch {
            try {
                SabrVideoStream(
                    httpClient = InnerTubeXResolver.sabrHttpClient(),
                    bootstrap = bootstrap,
                    playbackPositionMs = playbackPositionMs,
                    initialPlayerTimeMs = initialMs,
                    tokenSupplier = { InnerTubeXResolver.sabrPoToken(bootstrap.videoId) },
                ).chunks(partialSegments = true).collect { chunk ->
                    synchronized(chunks) {
                        chunks[chunk.startRange] = chunk.data
                        while (chunks.size > MAX_CHUNKS) chunks.remove(chunks.firstKey())
                    }
                    onBytes(chunk.data.size)
                }
                streamEnded = true
            } catch (e: Throwable) {
                streamFailed = e
                onEvent("sabr-fail ${e.javaClass.simpleName}")
            }
        }
    }

    override fun read(buffer: ByteArray, offset: Int, length: Int): Int {
        if (length == 0) return 0
        if (remaining == 0L) return C.RESULT_END_OF_INPUT
        val deadline = System.currentTimeMillis() + READ_TIMEOUT_MS
        while (true) {
            val found = synchronized(chunks) {
                val entry = chunks.entries.lastOrNull { it.key <= position && position < it.key + it.value.size }
                entry?.let {
                    val start = (position - it.key).toInt()
                    val count = minOf(length, it.value.size - start, remaining.coerceAtMost(Int.MAX_VALUE.toLong()).toInt())
                    System.arraycopy(it.value, start, buffer, offset, count)
                    count
                }
            }
            if (found != null && found > 0) {
                position += found
                if (remaining != C.LENGTH_UNSET.toLong()) remaining -= found
                bytesTransferred(found)
                return found
            }
            streamFailed?.let { throw IOException("SABR stream failed", it) }
            if (streamEnded) return C.RESULT_END_OF_INPUT
            if (System.currentTimeMillis() > deadline) throw IOException("SABR read timed out at $position")
            Thread.sleep(20)
        }
    }

    override fun getUri(): Uri? = openedUri

    override fun close() {
        openedUri = null
        transferEnded()
    }

    class Factory(
        private val bootstrap: SabrBootstrap,
        private val playbackPositionMs: () -> Long,
        private val onBytes: (Int) -> Unit,
        private val onEvent: (String) -> Unit,
    ) : DataSource.Factory {
        private var shared: SabrDataSource? = null
        override fun createDataSource(): DataSource =
            shared ?: SabrDataSource(bootstrap, playbackPositionMs, onBytes, onEvent).also { shared = it }
    }

    private companion object {
        const val MAX_CHUNKS = 512
        const val READ_TIMEOUT_MS = 20_000L
    }
}
