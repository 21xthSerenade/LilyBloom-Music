package com.lilybloom.music.wear

import android.content.Context
import android.util.Log
import com.google.android.gms.tasks.Tasks
import com.google.android.gms.wearable.Wearable
import android.net.Uri
import androidx.media3.common.C
import androidx.media3.datasource.DataSource
import androidx.media3.datasource.DataSpec
import com.google.android.gms.wearable.ChannelClient
import com.lilybloom.music.playback.AudioCache
import com.lilybloom.music.playback.DirectSourceGate
import android.os.SystemClock
import java.io.BufferedOutputStream
import java.io.DataInputStream
import java.io.DataOutputStream
import java.util.concurrent.TimeUnit
import com.lilybloom.music.wear.WearProtocol as P

/** Serves one read of the watch's player — see [P.PATH_STREAM]. */
internal fun WearBridge.serveStreamImpl(context: Context, channel: ChannelClient.Channel, ensureService: () -> Unit) {
    val app = context.applicationContext
    streamPool.execute {
        val client = Wearable.getChannelClient(app)
        var source: DataSource? = null
        try {
            val input = DataInputStream(Tasks.await(client.getInputStream(channel), 10, TimeUnit.SECONDS))
            val output = DataOutputStream(
                BufferedOutputStream(Tasks.await(client.getOutputStream(channel), 10, TimeUnit.SECONDS), STREAM_BUFFER),
            )
            val uri = input.readUTF()
            val position = input.readLong()
            val length = input.readLong()
            val asked = SystemClock.elapsedRealtime()
            val factory = streams ?: run {
                ensureService()
                var waited = 0
                while (streams == null && waited < 6_000) {
                    Thread.sleep(100)
                    waited += 100
                }
                streams
            }
            val opened = factory?.let { f ->
                val ds = f.createDataSource().also { source = it }
                runCatching {
                    DirectSourceGate.ungated { ds.open(
                        DataSpec.Builder()
                            .setUri(
                                Uri.parse(uri).let { parsed ->
                                    if (parsed.scheme != "lilybloom" || parsed.authority != "source") parsed else parsed.buildUpon()
                                        .appendQueryParameter(AudioCache.WATCH_READ_PARAM, "1")
                                        .build()
                                },
                            )
                            .setPosition(position)
                            .setLength(if (length < 0) C.LENGTH_UNSET.toLong() else length)
                            .build(),
                    ) }
                }.onFailure { Log.w(TAG, "stream open failed: ${it.message}") }.getOrNull()
            }
            val ds = source
            if (opened == null || ds == null) {
                output.writeByte(P.STREAM_FAILED)
                output.writeLong(-1L)
                output.flush()
                return@execute
            }
            output.writeByte(P.STREAM_OK)
            output.writeLong(if (opened == C.LENGTH_UNSET.toLong()) -1L else opened)
            output.flush()
            Log.d(TAG, "stream open ${SystemClock.elapsedRealtime() - asked}ms @$position ${uri.take(60)}")
            val buffer = ByteArray(STREAM_BUFFER)
            var served = 0L
            while (true) {
                val read = ds.read(buffer, 0, buffer.size)
                if (read == C.RESULT_END_OF_INPUT) break
                if (read > 0) {
                    output.write(buffer, 0, read)
                    served += read
                }
            }
            output.flush()
            Log.d(TAG, "stream done ${served / 1024}KB in ${SystemClock.elapsedRealtime() - asked}ms")
        } catch (e: Exception) {
            Log.d(TAG, "stream ended: ${e.javaClass.simpleName} ${e.message}")
        } finally {
            runCatching { source?.close() }
            runCatching { Tasks.await(client.close(channel), 5, TimeUnit.SECONDS) }
        }
    }
}

