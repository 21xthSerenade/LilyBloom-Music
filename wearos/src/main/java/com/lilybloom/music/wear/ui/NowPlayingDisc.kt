package com.lilybloom.music.wear.ui

import android.view.HapticFeedbackConstants
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.State
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.foundation.gestures.detectDragGesturesAfterLongPress
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.repeatOnLifecycle
import androidx.wear.compose.material3.Icon
import androidx.wear.compose.material3.Text
import com.lilybloom.music.wear.R
import com.lilybloom.music.wear.data.NowPlaying
import kotlinx.coroutines.delay
import kotlin.math.abs

/** The cover, round, with the progress ring outside it and the play glyph on top. */
@Composable
internal fun PlayDisc(
    np: NowPlaying,
    artwork: ImageBitmap?,
    size: Dp,
    scrubMs: Long?,
    onToggle: () -> Unit,
    onScrubStart: () -> Unit,
    onScrubBy: (Long) -> Unit,
    onScrubRelease: () -> Unit,
    onCommit: () -> Unit,
) {
    val view = LocalView.current
    val density = LocalDensity.current
    val progress = rememberProgress(np)
    val ambient = LocalAmbient.current.active
    val scrubbing = scrubMs != null
    val buffering = np.playing && !np.advancing
    val spin = if (buffering && !ambient && !scrubbing) {
        rememberInfiniteTransition(label = "buffering").animateFloat(
            initialValue = 0f,
            targetValue = 360f,
            animationSpec = infiniteRepeatable(tween(1_100, easing = LinearEasing)),
            label = "spin",
        )
    } else {
        null
    }
    var pressed by remember { mutableStateOf(false) }
    val scale by animateFloatAsState(
        when {
            scrubbing -> 1.04f
            pressed -> 0.94f
            else -> 1f
        },
        label = "discPress",
    )
    val latestScrubbing by rememberUpdatedState(scrubbing)
    val latestDuration by rememberUpdatedState(np.durationMs)
    val latestHapticsEnabled by rememberUpdatedState(np.hapticFeedback)
    val toggleLabel = stringResource(if (np.playing) R.string.pause else R.string.play)

    Box(
        modifier = Modifier
            .size(size)
            .graphicsLayer {
                scaleX = scale
                scaleY = scale
            }
            .drawBehind {
                val stroke = (if (scrubMs != null) 5.dp else 3.5.dp).toPx()
                val inset = stroke / 2f
                val arcSize = Size(this.size.width - stroke, this.size.height - stroke)
                val topLeft = Offset(inset, inset)
                drawArc(
                    color = Color.White.copy(alpha = 0.22f),
                    startAngle = 0f,
                    sweepAngle = 360f,
                    useCenter = false,
                    topLeft = topLeft,
                    size = arcSize,
                    style = Stroke(stroke),
                )
                val turning = spin?.value
                val fraction = if (scrubMs != null && np.durationMs > 0) {
                    scrubMs.toFloat() / np.durationMs
                } else {
                    progress.value
                }
                if (turning != null) {
                    drawArc(
                        color = Color.White,
                        startAngle = turning - 90f,
                        sweepAngle = 70f,
                        useCenter = false,
                        topLeft = topLeft,
                        size = arcSize,
                        style = Stroke(stroke, cap = StrokeCap.Round),
                    )
                } else if (fraction * 360f > 0.5f) {
                    drawArc(
                        color = if (scrubMs != null) AccentRed else Color.White,
                        startAngle = -90f,
                        sweepAngle = 360f * fraction.coerceIn(0f, 1f),
                        useCenter = false,
                        topLeft = topLeft,
                        size = arcSize,
                        style = Stroke(stroke, cap = StrokeCap.Round),
                    )
                }
            }
            .clip(CircleShape)
            .semantics {
                role = Role.Button
                onClick(toggleLabel) {
                    onToggle()
                    true
                }
            }
            .pointerInput(Unit) {
                detectTapGestures(
                    onPress = {
                        pressed = true
                        tryAwaitRelease()
                        pressed = false
                    },
                    onLongPress = {},
                    onTap = { if (latestScrubbing) onCommit() else onToggle() },
                )
            }
            .pointerInput(Unit) {
                val screenPx = with(density) { 210.dp.toPx() }
                detectDragGesturesAfterLongPress(
                    onDragStart = {
                        if (latestDuration > 0) {
                            if (latestHapticsEnabled) {
                                view.performHapticFeedback(HapticFeedbackConstants.LONG_PRESS)
                            }
                            onScrubStart()
                        }
                    },
                    onDrag = { change, drag ->
                        change.consume()
                        if (latestScrubbing) {
                            val span = maxOf(latestDuration / 2, 60_000L)
                            onScrubBy((drag.x / screenPx * span).toLong())
                        }
                    },
                    onDragEnd = { if (latestScrubbing) onScrubRelease() },
                    onDragCancel = { if (latestScrubbing) onScrubRelease() },
                )
            },
        contentAlignment = Alignment.Center,
    ) {
        Box(
            Modifier
                .padding(size * 0.065f)
                .fillMaxSize()
                .clip(CircleShape)
                .background(Color.White.copy(alpha = 0.12f)),
            contentAlignment = Alignment.Center,
        ) {
            if (artwork != null) {
                Image(
                    bitmap = artwork,
                    contentDescription = null,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier.fillMaxSize(),
                )
            }
            Spacer(
                Modifier
                    .fillMaxSize()
                    .background(
                        Color.Black.copy(
                            alpha = when {
                                scrubbing -> 0.62f
                                artwork != null -> 0.30f
                                else -> 0f
                            },
                        ),
                    ),
            )
            if (scrubMs != null) {
                val from = remember(np) { np.positionAt(System.currentTimeMillis()) }
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    Text(
                        text = formatTime(scrubMs),
                        style = WearType.title.copy(fontFeatureSettings = "tnum"),
                        color = Color.White,
                    )
                    Text(
                        text = formatDelta(scrubMs - from),
                        style = WearType.caption.copy(fontFeatureSettings = "tnum"),
                        color = Color.White.copy(alpha = 0.7f),
                    )
                }
            } else {
                Icon(
                    painter = painterResource(if (np.playing) R.drawable.ic_pause else R.drawable.ic_play),
                    contentDescription = null,
                    tint = Color.White,
                    modifier = Modifier.size(size * 0.38f),
                )
            }
        }
    }
}

private fun formatTime(ms: Long): String {
    val total = (ms / 1000).coerceAtLeast(0)
    return "%d:%02d".format(total / 60, total % 60)
}

private fun formatDelta(ms: Long): String =
    (if (ms < 0) "−" else "+") + formatTime(abs(ms))

/** The playhead, run on from the phone's last reading. */
@Composable
private fun rememberProgress(np: NowPlaying): State<Float> {
    val progress = remember { mutableFloatStateOf(np.progressAt(System.currentTimeMillis())) }
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    val ambient = LocalAmbient.current.active
    LaunchedEffect(np, ambient) {
        progress.floatValue = np.progressAt(System.currentTimeMillis())
        if (!np.advancing || ambient) return@LaunchedEffect
        lifecycle.repeatOnLifecycle(Lifecycle.State.STARTED) {
            while (true) {
                progress.floatValue = np.progressAt(System.currentTimeMillis())
                delay(PROGRESS_TICK_MS)
            }
        }
    }
    return progress
}

