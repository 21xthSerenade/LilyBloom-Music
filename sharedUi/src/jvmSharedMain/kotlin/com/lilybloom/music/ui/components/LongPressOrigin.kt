package com.lilybloom.music.ui.components

import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.material3.MaterialTheme
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.layout.positionInWindow
import androidx.compose.ui.layout.onPlaced
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalGraphicsContext
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.toSize
import kotlin.math.roundToInt
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.lilybloom.music.ui.player.PlayerSettings
import kotlinx.coroutines.launch

/** One held row or card: where it sat on screen, and what it looked like. */
@Stable
class HeldItem internal constructor(
    /** The item's bounds in window coordinates. */
    val bounds: Rect,
) {
    var image: ImageBitmap? by mutableStateOf(null)
        internal set
}

/** The last hold, for a menu that wants to lift the held item out of its list rather than. */
object LongPressOrigin {
    private var held: HeldItem? = null
    private var recordedAt = 0L

    /** The held item's bounds for as long as its picture is being taken. */
    internal var capturing: Rect? by mutableStateOf(null)

    internal fun record(item: HeldItem) {
        held = item
        recordedAt = System.nanoTime()
    }

    /** The item this opening was a hold on, or null when it wasn't a hold. */
    fun consume(): HeldItem? {
        val item = held?.takeIf { System.nanoTime() - recordedAt < FRESH_NANOS }
        held = null
        return item
    }

    private const val FRESH_NANOS = 500_000_000L
}

/** [combinedClickable] that also tells [LongPressOrigin] what was held. */
@OptIn(ExperimentalFoundationApi::class)
@Composable
fun Modifier.longPressMenuClickable(
    onClick: () -> Unit,
    onLongClick: (() -> Unit)?,
    enabled: Boolean = true,
    liftPadding: PaddingValues = NoLiftPadding,
    pressedScale: Float = 0.985f,
): Modifier {
    val interactionSource = remember { MutableInteractionSource() }
    val pressed by interactionSource.collectIsPressedAsState()
    val reduceAnimation by PlayerSettings.reduceAnimation.collectAsStateWithLifecycle()
    val pressAlpha by animateFloatAsState(
        targetValue = if (pressed && enabled) 0.08f else 0f,
        animationSpec = LilyMotion.press(),
        label = "held item press",
    )
    val capture = remember { HoldCapture() }
    val graphicsContext = LocalGraphicsContext.current
    val scope = rememberCoroutineScope()
    val density = LocalDensity.current
    val layoutDirection = LocalLayoutDirection.current
    val longClick = onLongClick?.let { held ->
        {
            capture.coordinates?.takeIf { it.isAttached }?.let { coordinates ->
                val whole = Rect(coordinates.positionInWindow(), coordinates.size.toSize())
                with(density) {
                    capture.trimLeft = liftPadding.calculateLeftPadding(layoutDirection).toPx()
                    capture.trimRight = liftPadding.calculateRightPadding(layoutDirection).toPx()
                }
                val item = HeldItem(
                    Rect(whole.left + capture.trimLeft, whole.top, whole.right - capture.trimRight, whole.bottom),
                )
                LongPressOrigin.record(item)
                LongPressOrigin.capturing = item.bounds
                capture.pending = item
                capture.requests++
            }
            held()
        }
    }
    return this
        .onPlaced { capture.coordinates = it }
        .iosPressScale(interactionSource, pressedScale, reduceAnimation)
        .background(MaterialTheme.colorScheme.onSurface.copy(alpha = pressAlpha))
        .combinedClickable(
            interactionSource = interactionSource,
            indication = null,
            enabled = enabled,
            onClick = onClick,
            onLongClick = longClick,
        )
        .drawWithContent {
            drawContent()
            val request = capture.requests
            if (request == capture.handled) return@drawWithContent
            capture.handled = request
            val item = capture.pending ?: return@drawWithContent
            capture.pending = null
            val layer = graphicsContext.createGraphicsLayer()
            val trimLeft = capture.trimLeft
            val width = (size.width - trimLeft - capture.trimRight).roundToInt().coerceAtLeast(1)
            layer.record(size = IntSize(width, size.height.roundToInt())) {
                translate(left = -trimLeft) { this@drawWithContent.drawContent() }
            }
            scope.launch {
                try {
                    item.image = layer.toImageBitmap()
                } finally {
                    graphicsContext.releaseGraphicsLayer(layer)
                    if (LongPressOrigin.capturing == item.bounds) LongPressOrigin.capturing = null
                }
            }
        }
}

private class HoldCapture {
    var coordinates: LayoutCoordinates? = null
    var pending: HeldItem? = null
    /** [longPressMenuClickable]'s liftPadding in pixels, left and right, as of the hold. */
    var trimLeft = 0f
    var trimRight = 0f
    /** Read while drawing, so bumping it is what asks for a frame to record. */
    var requests by mutableIntStateOf(0)
    var handled = 0
}

private val NoLiftPadding = PaddingValues()
