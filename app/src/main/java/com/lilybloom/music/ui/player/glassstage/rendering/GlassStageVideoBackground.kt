package com.lilybloom.music.ui.player

import android.view.TextureView
import android.view.ViewGroup
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.State
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameMillis
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.viewinterop.AndroidView
import androidx.media3.common.MediaItem
import androidx.media3.common.Player
import androidx.media3.common.VideoSize
import com.lilybloom.music.ui.rememberIsForeground
import java.io.File
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive

private const val VIDEO_CROSSFADE_MS = 650L

/** User-picked Glass Stage video: muted, cropped, gyro-shifted, crossfaded loop. */
@Composable
internal fun GlassStageVideoBackground(path: String, tilt: State<Offset>) {
    val context = LocalContext.current
    val foreground = rememberIsForeground()
    val players = remember(path) {
        List(2) {
            newCanvasDecoder(context).apply {
                repeatMode = Player.REPEAT_MODE_OFF
                volume = 0f
                setMediaItem(MediaItem.fromUri(File(path).toURI().toString()))
                prepare()
            }
        }
    }
    var active by remember(path) { mutableIntStateOf(0) }
    var incoming by remember(path) { mutableStateOf<Int?>(null) }
    var fade by remember(path) { mutableFloatStateOf(0f) }
    val aspects = remember(path) { mutableStateOf(floatArrayOf(0f, 0f)) }

    DisposableEffect(players) {
        val listeners = players.mapIndexed { index, player ->
            object : Player.Listener {
                override fun onVideoSizeChanged(videoSize: VideoSize) {
                    val width = videoSize.width * videoSize.pixelWidthHeightRatio
                    if (width.isFinite() && width > 0f && videoSize.height > 0) {
                        aspects.value = aspects.value.copyOf().also {
                            it[index] = width / videoSize.height
                        }
                    }
                }
            }.also(player::addListener)
        }
        onDispose {
            players.forEachIndexed { index, player ->
                player.removeListener(listeners[index])
                player.release()
            }
        }
    }

    LaunchedEffect(players, foreground) {
        if (!foreground) {
            players.forEach { it.playWhenReady = false }
            return@LaunchedEffect
        }
        if (incoming != null) {
            players[incoming!!].playWhenReady = false
            players[incoming!!].seekTo(0L)
            incoming = null
            fade = 0f
        }
        players[active].playWhenReady = true
        while (isActive) {
            val current = players[active]
            val duration = current.duration
            val remaining = if (duration > 0L) duration - current.currentPosition else Long.MAX_VALUE
            if (incoming == null && duration > VIDEO_CROSSFADE_MS * 3 &&
                remaining in 1..VIDEO_CROSSFADE_MS
            ) {
                val next = 1 - active
                incoming = next
                fade = 0f
                players[next].seekTo(0L)
                players[next].playWhenReady = true
                val startedAt = withFrameMillis { it }
                var now = startedAt
                while (isActive && now - startedAt < remaining) {
                    now = withFrameMillis { it }
                    fade = ((now - startedAt).toFloat() / remaining).coerceIn(0f, 1f)
                }
                if (!isActive) break
                val outgoing = active
                active = next
                incoming = null
                fade = 0f
                players[outgoing].playWhenReady = false
                players[outgoing].seekTo(0L)
            } else if (current.playbackState == Player.STATE_ENDED) {
                current.seekTo(0L)
                current.playWhenReady = true
            }
            delay(50L)
        }
    }

    Box(
        Modifier.fillMaxSize().background(Color.Black).graphicsLayer {
            scaleX = 1.06f
            scaleY = 1.06f
            translationX = tilt.value.x * -18f
            translationY = tilt.value.y * -12f
        },
    ) {
        players.forEachIndexed { index, player ->
            val alpha = when {
                incoming == index -> fade
                incoming != null && active == index -> 1f - fade
                active == index -> 1f
                else -> 0f
            }
            AndroidView(
                factory = { viewContext ->
                    TextureView(viewContext).apply {
                        layoutParams = ViewGroup.LayoutParams(
                            ViewGroup.LayoutParams.MATCH_PARENT,
                            ViewGroup.LayoutParams.MATCH_PARENT,
                        )
                        isOpaque = true
                        player.setVideoTextureView(this)
                        addOnLayoutChangeListener { _, _, _, _, _, _, _, _, _ ->
                            val aspect = aspects.value[index]
                            if (aspect > 0f) {
                                applyContentTransform(aspect, CanvasContentMode.CROP, false)
                            }
                        }
                    }
                },
                update = { view ->
                    view.alpha = alpha
                    val aspect = aspects.value[index]
                    if (aspect > 0f) {
                        view.applyContentTransform(aspect, CanvasContentMode.CROP, false)
                    }
                },
                modifier = Modifier.fillMaxSize(),
            )
        }
        Box(
            Modifier.fillMaxSize().background(
                Brush.horizontalGradient(
                    0f to Color.Black.copy(alpha = 0.10f),
                    0.42f to Color.Black.copy(alpha = 0.055f),
                    0.68f to Color.Black.copy(alpha = 0.072f),
                    1f to Color.Black.copy(alpha = 0.10f),
                ),
            ),
        )
    }
}
