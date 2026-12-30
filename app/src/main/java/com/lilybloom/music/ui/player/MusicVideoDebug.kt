package com.lilybloom.music.ui.player

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Popup
import androidx.compose.ui.window.PopupProperties
import androidx.compose.ui.Alignment
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlin.math.roundToInt

// Feature-branch only. Remove before merging to main or releasing.
internal data class MusicVideoDebugSnapshot(
    val videoId: String? = null,
    val profile: String? = null,
    val transport: String = "direct-range",
    val cap: Int = 0,
    val activeHeight: Int? = null,
    val state: String = "idle",
    val audioPositionMs: Long = 0,
    val videoPositionMs: Long = 0,
    val bufferedAheadMs: Long = 0,
    val driftMs: Long = 0,
    val bandwidthBps: Long = 0,
    val lastHttpStatus: Int? = null,
    val rangeCount: Int = 0,
    val downloadedBytes: Long = 0,
    val rangeFailures: Int = 0,
    val seekCount: Int = 0,
    val refreshCount: Int = 0,
)

internal object MusicVideoDebug {
    private val startedAt = System.currentTimeMillis()
    private val events = ArrayDeque<String>()
    private val _snapshot = MutableStateFlow(MusicVideoDebugSnapshot())
    val snapshot: StateFlow<MusicVideoDebugSnapshot> = _snapshot.asStateFlow()

    @Synchronized
    fun event(type: String, detail: String = "") {
        val elapsed = System.currentTimeMillis() - startedAt
        val line = "+${elapsed}ms [$type]" + if (detail.isBlank()) "" else " $detail"
        events.addLast(line)
        while (events.size > 3000) events.removeFirst()
    }

    @Synchronized
    fun update(block: (MusicVideoDebugSnapshot) -> MusicVideoDebugSnapshot) {
        _snapshot.value = block(_snapshot.value)
    }

    @Synchronized
    fun clear() {
        events.clear()
        _snapshot.value = MusicVideoDebugSnapshot()
        event("debug", "cleared")
    }

    @Synchronized
    fun markdown(): String {
        val s = _snapshot.value
        val stamp = SimpleDateFormat("yyyy-MM-dd HH:mm:ss", Locale.US).format(Date())
        return buildString {
            appendLine("# LilyBloom Video Debug")
            appendLine()
            appendLine("- Exported: $stamp")
            appendLine("- Branch scope: feature only, remove before public release")
            appendLine("- Video ID: ${s.videoId ?: "-"}")
            appendLine("- Profile: ${s.profile ?: "-"}")
            appendLine("- Transport: ${s.transport}")
            appendLine("- Cap: ${s.cap}p")
            appendLine("- Active height: ${s.activeHeight ?: "-"}")
            appendLine("- State: ${s.state}")
            appendLine("- Audio position: ${s.audioPositionMs}ms")
            appendLine("- Video position: ${s.videoPositionMs}ms")
            appendLine("- Buffered ahead: ${s.bufferedAheadMs}ms")
            appendLine("- Drift: ${s.driftMs}ms")
            appendLine("- Bandwidth estimate: ${s.bandwidthBps} bps")
            appendLine("- Last HTTP status: ${s.lastHttpStatus ?: "-"}")
            appendLine("- Downloaded: ${s.downloadedBytes} bytes (${"%.2f".format(s.downloadedBytes / 1048576.0)} MiB)")
            appendLine("- Range requests: ${s.rangeCount}")
            appendLine("- Range failures: ${s.rangeFailures}")
            appendLine("- Sync seeks: ${s.seekCount}")
            appendLine("- URL refreshes: ${s.refreshCount}")
            appendLine()
            appendLine("## Timeline")
            appendLine()
            appendLine("```text")
            events.forEach { appendLine(it) }
            appendLine("```")
        }
    }
}

@Composable
internal fun MusicVideoDebugOverlay(modifier: Modifier = Modifier) {
    val snapshot by MusicVideoDebug.snapshot.collectAsStateWithLifecycle()
    val clipboard = LocalClipboardManager.current
    val context = LocalContext.current
    var minimized by remember { mutableStateOf(false) }
    var offsetX by remember { mutableStateOf(0f) }
    var offsetY by remember { mutableStateOf(0f) }
    val exporter = rememberLauncherForActivityResult(
        ActivityResultContracts.CreateDocument("text/markdown"),
    ) { uri ->
        if (uri != null) {
            runCatching {
                context.contentResolver.openOutputStream(uri)?.use { out ->
                    out.write(MusicVideoDebug.markdown().toByteArray())
                }
            }
            MusicVideoDebug.event("debug", "markdown export finished uri=${uri != null}")
        }
    }

    Popup(
        alignment = Alignment.TopStart,
        offset = IntOffset(offsetX.roundToInt(), offsetY.roundToInt()),
        properties = PopupProperties(focusable = false, dismissOnClickOutside = false),
    ) {
    Box(
        modifier
            .widthIn(max = 340.dp)
            .background(Color.Black.copy(alpha = 0.82f), RoundedCornerShape(14.dp))
            .padding(10.dp),
    ) {
        Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth()
                    .pointerInput(Unit) {
                        detectDragGestures { change, drag ->
                            change.consume()
                            offsetX += drag.x
                            offsetY += drag.y
                        }
                    },
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Text("VIDEO DEBUG  (geser di sini)", color = Color.White, fontSize = 11.sp, fontFamily = FontFamily.Monospace)
                TextButton(onClick = { minimized = !minimized }) {
                    Text(if (minimized) "Buka" else "Kecilkan", fontSize = 11.sp)
                }
            }
            if (!minimized) {
                val lines = listOf(
                    "state=${snapshot.state} transport=${snapshot.transport}",
                    "profile=${snapshot.profile ?: "-"}",
                    "cap=${snapshot.cap}p active=${snapshot.activeHeight ?: "-"}p",
                    "audio=${snapshot.audioPositionMs / 1000}s video=${snapshot.videoPositionMs / 1000}s drift=${snapshot.driftMs}ms",
                    "buffer=${snapshot.bufferedAheadMs / 1000}s bw=${snapshot.bandwidthBps / 1000}kbps",
                    "data=${"%.2f".format(snapshot.downloadedBytes / 1048576.0)}MiB http=${snapshot.lastHttpStatus ?: "-"} ranges=${snapshot.rangeCount} fail=${snapshot.rangeFailures}",
                    "seeks=${snapshot.seekCount} refresh=${snapshot.refreshCount}",
                )
                lines.forEach {
                    Text(it, color = Color.White, fontSize = 11.sp, fontFamily = FontFamily.Monospace)
                }
                Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                    TextButton(onClick = {
                        clipboard.setText(AnnotatedString(MusicVideoDebug.markdown()))
                        MusicVideoDebug.event("debug", "full log copied")
                    }) { Text("Copy log", fontSize = 11.sp) }
                    TextButton(onClick = {
                        val name = "lilybloom-video-debug-" +
                            SimpleDateFormat("yyyyMMdd-HHmmss", Locale.US).format(Date()) + ".md"
                        exporter.launch(name)
                    }) { Text("Export .md", fontSize = 11.sp) }
                    TextButton(onClick = { MusicVideoDebug.clear() }) {
                        Text("Clear", fontSize = 11.sp)
                    }
                }
            }
        }
    }
}
    }
