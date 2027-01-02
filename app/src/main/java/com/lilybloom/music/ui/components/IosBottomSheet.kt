package com.lilybloom.music.ui.components

import androidx.activity.compose.BackHandler
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.animate
import androidx.compose.animation.core.spring
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.util.VelocityTracker
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.lilybloom.music.data.settings.AppSettings
import kotlin.math.abs
import kotlin.math.roundToInt
import kotlin.math.sqrt
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch

/** Same-window iOS sheet: interruptible spring, finger tracking, velocity handoff. */
@Composable
fun IosBottomSheet(
    onDismiss: () -> Unit,
    modifier: Modifier = Modifier,
    containerColor: Color = MaterialTheme.colorScheme.background,
    shape: Shape = RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp),
    dragHandle: Boolean = true,
    dismissOnBack: Boolean = true,
    fullScreen: Boolean = false,
    content: @Composable (dismiss: (after: () -> Unit) -> Unit) -> Unit,
) {
    val scope = rememberCoroutineScope()
    val reduceAnimation by AppSettings.reduceAnimation.collectAsStateWithLifecycle()
    var dragOffset by remember { mutableFloatStateOf(0f) }
    var sheetHeightPx by remember { mutableIntStateOf(0) }
    var dismissing by remember { mutableStateOf(false) }
    var settleJob by remember { mutableStateOf<Job?>(null) }
    val entrance = remember { Animatable(1f) }

    LaunchedEffect(reduceAnimation) {
        if (dismissing) return@LaunchedEffect
        if (reduceAnimation) entrance.snapTo(0f)
        else entrance.animateTo(0f, LilyMotion.sheet())
    }

    fun dismissSheet(velocity: Float = 0f, after: () -> Unit = {}) {
        if (dismissing) return
        dismissing = true
        settleJob?.cancel()
        settleJob = scope.launch {
            if (!reduceAnimation) {
                animate(
                    initialValue = dragOffset,
                    targetValue = sheetHeightPx.coerceAtLeast(900).toFloat(),
                    initialVelocity = velocity,
                    animationSpec = spring(dampingRatio = 1f, stiffness = 300f),
                ) { value, _ -> dragOffset = value }
            }
            onDismiss()
            after()
        }
    }

    fun settleSheet(velocity: Float) {
        settleJob?.cancel()
        settleJob = scope.launch {
            if (reduceAnimation) {
                dragOffset = 0f
            } else {
                animate(
                    initialValue = dragOffset,
                    targetValue = 0f,
                    initialVelocity = velocity,
                    animationSpec = LilyMotion.sheet(),
                ) { value, _ -> dragOffset = value }
            }
        }
    }

    BackHandler(enabled = dismissOnBack) { dismissSheet() }

    val travel = sheetHeightPx.coerceAtLeast(900).toFloat()
    Box(
        modifier = modifier
            .fillMaxSize()
            .background(
                MaterialTheme.colorScheme.scrim.copy(
                    alpha = 0.48f * (1f - ((entrance.value * travel + dragOffset) / travel)
                        .coerceIn(0f, 1f)),
                ),
            )
            .clickable { dismissSheet() }
            .imePadding(),
    ) {
        Surface(
            color = containerColor,
            contentColor = MaterialTheme.colorScheme.onSurface,
            shape = shape,
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .then(if (fullScreen) Modifier.fillMaxSize() else Modifier.widthIn(max = 640.dp))
                .fillMaxWidth()
                .onSizeChanged { sheetHeightPx = it.height }
                .offset {
                    IntOffset(0, (entrance.value * travel + dragOffset).roundToInt())
                }
                .clickable(onClick = {}),
        ) {
            Column(Modifier.fillMaxWidth()) {
                if (dragHandle) {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(28.dp)
                            .pointerInput(reduceAnimation) {
                                val tracker = VelocityTracker()
                                var rawDrag = 0f
                                detectVerticalDragGestures(
                                    onDragStart = {
                                        settleJob?.cancel()
                                        tracker.resetTracking()
                                        rawDrag = if (dragOffset < 0f) {
                                            -(dragOffset * dragOffset) / 24f
                                        } else {
                                            dragOffset
                                        }
                                    },
                                    onDragEnd = {
                                        val velocity = tracker.calculateVelocity().y
                                        val projected = dragOffset + velocity * 0.18f
                                        if (projected > travel * 0.32f || velocity > 1_400f) {
                                            dismissSheet(velocity)
                                        } else {
                                            settleSheet(velocity)
                                        }
                                    },
                                    onDragCancel = { settleSheet(0f) },
                                ) { change, amount ->
                                    change.consume()
                                    rawDrag += amount
                                    tracker.addPosition(
                                        change.uptimeMillis,
                                        Offset(change.position.x, rawDrag),
                                    )
                                    dragOffset = if (rawDrag >= 0f) {
                                        rawDrag
                                    } else {
                                        -sqrt(abs(rawDrag) * 24f)
                                    }
                                }
                            },
                        contentAlignment = Alignment.Center,
                    ) {
                        Box(
                            Modifier
                                .width(38.dp)
                                .height(5.dp)
                                .clip(CircleShape)
                                .background(MaterialTheme.colorScheme.onSurface.copy(alpha = 0.28f)),
                        )
                    }
                }
                content { after -> dismissSheet(after = after) }
            }
        }
    }
}

/** [IosBottomSheet] in its own window, above global chrome such as the mini player. */
@Composable
fun IosBottomSheetDialog(
    onDismiss: () -> Unit,
    containerColor: Color = MaterialTheme.colorScheme.background,
    content: @Composable (dismiss: (after: () -> Unit) -> Unit) -> Unit,
) {
    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(
            usePlatformDefaultWidth = false,
            decorFitsSystemWindows = false,
        ),
    ) {
        IosBottomSheet(
            onDismiss = onDismiss,
            containerColor = containerColor,
            content = content,
        )
    }
}
