package com.lilybloom.music.ui.player

import kotlin.math.sqrt
import kotlinx.coroutines.launch
import kotlinx.coroutines.Job
import com.lilybloom.music.ui.components.LilyMotion
import androidx.compose.ui.input.pointer.util.VelocityTracker
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.spring
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.input.nestedscroll.NestedScrollConnection
import androidx.compose.ui.input.nestedscroll.NestedScrollSource
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.Velocity
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.lilybloom.music.ui.utils.containSheetGestures
import dev.chrisbanes.haze.HazeState
import kotlin.math.roundToInt

internal val DRAWER_SHAPE = RoundedCornerShape(topStart = 26.dp, topEnd = 26.dp)

/** The widest the drawer itself gets, however wide the window behind it is. */
internal val DRAWER_MAX_WIDTH = 640.dp
internal val ROW_SHAPE = RoundedCornerShape(16.dp)
internal val SCRIM_COLOR = Color.Black.copy(alpha = 0.5f)

/** How much of its own height the drawer has to be dragged before letting go dismisses it. */

/** The bottom-edge drawer shell every player sheet in this package puts up. */
@Composable
fun PlayerDrawer(
    hazeState: HazeState,
    title: String,
    onDismiss: () -> Unit,
    modifier: Modifier = Modifier,
    /** Air between the title and whatever the drawer opens with. */
    titleGap: Dp = 14.dp,
    /** The tallest the drawer grows before its rows scroll. */
    maxHeight: Dp = 560.dp,
    content: @Composable ColumnScope.() -> Unit,
) {

    var drag by remember { mutableFloatStateOf(0f) }
    var rawDrag by remember { mutableFloatStateOf(0f) }
    var height by remember { mutableIntStateOf(0) }
    var dismissing by remember { mutableStateOf(false) }
    val reduceAnimation by PlayerSettings.reduceAnimation.collectAsStateWithLifecycle()
    val entrance = remember { Animatable(1f) }
    val scope = rememberCoroutineScope()
    val velocityTracker = remember { VelocityTracker() }
    var settleJob by remember { mutableStateOf<Job?>(null) }
    LaunchedEffect(height, reduceAnimation) {
        if (height <= 0) return@LaunchedEffect
        if (reduceAnimation) entrance.snapTo(0f) else entrance.animateTo(0f, LilyMotion.sheet())
    }
    val sheetHeight = if (height > 0) height.toFloat() else 900f
    val offset = entrance.value * sheetHeight + drag
    val scrimAlpha = (1f - offset / sheetHeight).coerceIn(0f, 1f)
    fun dismissSheet(velocity: Float = 0f) {
        if (dismissing) return
        dismissing = true
        settleJob?.cancel()
        if (reduceAnimation) {
            onDismiss()
            return
        }
        settleJob = scope.launch {
            val settle = Animatable(drag)
            settle.animateTo(
                targetValue = sheetHeight * (1f - entrance.value),
                animationSpec = spring(dampingRatio = 1f, stiffness = 300f),
                initialVelocity = velocity,
            ) { drag = value }
            onDismiss()
        }
    }
    fun returnSheet(velocity: Float = 0f) {
        settleJob?.cancel()
        if (reduceAnimation) {
            drag = 0f
            rawDrag = 0f
            return
        }
        settleJob = scope.launch {
            val settle = Animatable(drag)
            settle.animateTo(0f, LilyMotion.sheet(), initialVelocity = velocity) { drag = value }
            rawDrag = 0f
        }
    }
    fun dismissOnRelease(velocity: Float = 0f) {
        val projected = drag + velocity * 0.18f
        if (projected > sheetHeight * 0.32f || velocity > 1_400f) {
            dismissSheet(velocity)
        } else {
            returnSheet(velocity)
        }
    }
    val drawerScroll = remember {
        object : NestedScrollConnection {
            override fun onPreScroll(available: Offset, source: NestedScrollSource): Offset {
                if (drag <= 0f || available.y >= 0f) return Offset.Zero
                val used = available.y.coerceAtLeast(-drag)
                drag += used
                return Offset(0f, used)
            }

            override fun onPostScroll(consumed: Offset, available: Offset, source: NestedScrollSource): Offset {
                if (source == NestedScrollSource.UserInput && available.y > 0f) { drag += available.y; rawDrag = drag }
                if (drag > 0f && available.y < 0f) {
                    val used = available.y.coerceAtLeast(-drag)
                    drag += used
                    rawDrag = drag
                    return Offset(0f, used)
                }
                return available
            }

            override suspend fun onPreFling(available: Velocity): Velocity {
                if (drag <= 0f) return Velocity.Zero
                dismissOnRelease(available.y)
                return available
            }

            override suspend fun onPostFling(consumed: Velocity, available: Velocity) = available
        }
    }

    Box(
        modifier = modifier
            .fillMaxSize()
            .containSheetGestures()
            .background(SCRIM_COLOR.copy(alpha = SCRIM_COLOR.alpha * scrimAlpha))
            .clickable(
                indication = null,
                interactionSource = remember { MutableInteractionSource() },
                onClick = { dismissSheet() },
            ),
        contentAlignment = Alignment.BottomCenter,
    ) {
        Column(
            modifier = Modifier
                .heightIn(max = maxHeight)
                .widthIn(max = DRAWER_MAX_WIDTH)
                .fillMaxWidth()
                .onSizeChanged { height = it.height }
                .offset { IntOffset(0, offset.roundToInt()) }
                .clip(DRAWER_SHAPE)
                .playerMenuSurface(DRAWER_SHAPE, hazeState)
                .clickable(
                    indication = null,
                    interactionSource = remember { MutableInteractionSource() },
                    onClick = {},
                )
                .then(if (drawerFollowsListScroll) Modifier.nestedScroll(drawerScroll) else Modifier)
                .pointerInput(height, reduceAnimation) {
                    detectVerticalDragGestures(
                        onDragStart = {
                            settleJob?.cancel()
                            velocityTracker.resetTracking()
                            rawDrag = if (drag < 0f) -(drag * drag) / 24f else drag
                        },
                        onDragEnd = { dismissOnRelease(velocityTracker.calculateVelocity().y) },
                        onDragCancel = { returnSheet() },
                    ) { change, delta ->
                        velocityTracker.addPosition(change.uptimeMillis, change.position)
                        rawDrag += delta
                        drag = if (rawDrag >= 0f) rawDrag else -sqrt(-rawDrag * 24f)
                    }
                }
                .navigationBarsPadding()
                .padding(horizontal = 16.dp)
                .padding(top = 10.dp, bottom = 20.dp)
                .verticalScroll(rememberScrollState()),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Box(
                Modifier
                    .padding(bottom = 12.dp)
                    .size(width = 36.dp, height = 4.dp)
                    .clip(CircleShape)
                    .background(Color.White.copy(alpha = 0.25f)),
            )
            Text(
                text = title,
                style = MaterialTheme.typography.titleLarge.copy(
                    fontSize = 19.sp,
                    fontWeight = FontWeight.Bold,
                ),
                color = Color.White,
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(start = 4.dp, bottom = titleGap),
            )
            content()
        }
    }
}
