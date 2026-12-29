package com.lilybloom.music.ui.screens

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.State
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.runtime.withFrameNanos
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.first
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.BlendMode
import com.lilybloom.music.ui.components.MOTION_FRAME_GAP_MS
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.unit.dp
import coil3.compose.AsyncImage
import com.lilybloom.music.data.model.HEADER_ART_PX
import com.lilybloom.music.sharedui.resources.*
import com.lilybloom.music.ui.components.rememberBlurredBackdrop
import kotlin.math.PI
import kotlin.math.sin

/**
 * One shine sweep across the laminated skin: 0 at the card's left edge.
 *
 * A sweep belongs to an epoch: the shelf first showing, then each time
 * the row comes to rest: and a card spends each epoch once. The spent
 * epoch is saveable, so a card disposed down the feed and composed again
 * on the way back does not sweep again for the same rest; nor does one
 * composed in the feed's prefetch sweep while it is still out of the
 * window, or while either list is still moving.
 */
@Composable
internal fun rememberLaminatedShine(
    index: Int,
    rowState: LazyListState,
    shineEpoch: State<Int>,
    visibility: CardVisibility,
): State<Float> {
    val shine = remember { Animatable(1f) }
    val motion = LocalArtworkMotion.current
    val scrolling = LocalArtworkScrolling.current
    var shoneEpoch by rememberSaveable { mutableIntStateOf(-1) }
    // Every captured input is a key: a card reused at a new index, or
    // a row/visibility/scrolling source swapped under it, must not
    // keep judging eligibility by the stale one.
    LaunchedEffect(motion, index, rowState, shineEpoch, visibility, scrolling) {
        if (!motion) {
            shine.snapTo(1f)
            return@LaunchedEffect
        }
        snapshotFlow { shineEpoch.value }.collectLatest { epoch ->
            if (epoch == shoneEpoch) return@collectLatest
            snapshotFlow { rowState.layoutInfo.visibleItemsInfo.isNotEmpty() }.first { it }
            if (!rowMostlyVisible(rowState, index)) return@collectLatest
            snapshotFlow { !scrolling() && visibility.mostlyVisible.value }.first { it }
            delay(minOf(index, 4) * 70L)
            // The stagger is long enough to start scrolling again in; a
            // sweep nobody is looking at is left for the next rest.
            if (scrolling() || !visibility.mostlyVisible.value ||
                !rowMostlyVisible(rowState, index)
            ) {
                return@collectLatest
            }
            shoneEpoch = epoch
            try {
                shine.snapTo(0f)
                shine.animateTo(1f, tween(SHINE_SWEEP_MS, easing = FastOutSlowInEasing))
            } finally {
                // A new epoch (or motion switching off) cancels the
                // sweep mid-band; without this the band froze on the
                // card until some later epoch happened to sweep it.
                if (shine.value < 1f) {
                    withContext(kotlinx.coroutines.NonCancellable) { shine.snapTo(1f) }
                }
            }
        }
    }
    return shine.asState()
}

/** Whether the card is at least 55% inside its row's viewport, sideways. */
private fun rowMostlyVisible(rowState: LazyListState, index: Int): Boolean {
    val info = rowState.layoutInfo
    val item = info.visibleItemsInfo.firstOrNull { it.index == index } ?: return false
    val inView = minOf(item.offset + item.size, info.viewportEndOffset) -
        maxOf(item.offset, info.viewportStartOffset)
    return inView >= item.size * 0.55f
}

private const val SHINE_SWEEP_MS = 950

/**
 * The laminated skin itself: a clear frame and a faint diagonal reflection,
 * kept as a finished picture, with the shine sweeping in a layer of its
 * own above it. The sweep therefore redraws only its own band: not the
 * reflection and the iridescence beneath it, and not the artwork and
 * caption sharing the card's layer beneath it.
 */
@Composable
internal fun LaminatedGlass(
    shine: State<Float>,
    modifier: Modifier = Modifier,
    outerCornerRadius: androidx.compose.ui.unit.Dp = 11.dp,
    innerCornerRadius: androidx.compose.ui.unit.Dp = 7.dp,
) {
    Box(modifier) {
        Box(
            Modifier
                .fillMaxSize()
                .then(RetainedArt)
                .drawWithCache {
                    val w = size.width
                    val h = size.height
                    val reflection = Brush.linearGradient(
                        0f to Color.White.copy(alpha = 0.10f),
                        0.35f to Color.White.copy(alpha = 0.03f),
                        0.6f to Color.Transparent,
                        start = Offset.Zero,
                        end = Offset(w, h),
                    )
                    val iridescence = Brush.linearGradient(
                        0f to Color(0xFF7DE8FF).copy(alpha = 0.045f),
                        0.5f to Color.Transparent,
                        1f to Color(0xFFFF9DE2).copy(alpha = 0.04f),
                        start = Offset(w, 0f),
                        end = Offset(0f, h),
                    )
                    onDrawBehind {
                        drawRect(reflection)
                        drawRect(iridescence)
                    }
                },
        )
        Box(
            Modifier
                .fillMaxSize()
                .graphicsLayer { }
                .drawWithCache {
                    val w = size.width
                    val h = size.height
                    // Built once at the card's own origin and carried across
                    // by translation, rather than rebuilt around the band's
                    // centre on every frame of the sweep.
                    val band = Brush.linearGradient(
                        0f to Color.Transparent,
                        0.38f to Color.White.copy(alpha = 0.05f),
                        0.5f to Color.White.copy(alpha = 0.16f),
                        0.56f to Color.White.copy(alpha = 0.07f),
                        0.72f to Color.Transparent,
                        start = Offset(-0.5f * w, h),
                        end = Offset(0.5f * w, 0f),
                    )
                    // The frames ride in this layer, above the band as they
                    // were drawn before; two stroked outlines are the cheap
                    // part of a sweep frame, the full-card gradients are not.
                    val outerInset = 0.75.dp.toPx()
                    val outerSize = Size(w - 1.5.dp.toPx(), h - 1.5.dp.toPx())
                    val outerCorner = CornerRadius(outerCornerRadius.toPx())
                    val outerStroke = Stroke(width = 1.5.dp.toPx())
                    val innerInset = 6.dp.toPx()
                    val innerSize = Size(w - 12.dp.toPx(), h - 12.dp.toPx())
                    val innerCorner = CornerRadius(innerCornerRadius.toPx())
                    val innerStroke = Stroke(width = 1.dp.toPx())
                    onDrawBehind {
                        val progress = shine.value
                        if (progress < 1f) {
                            val center = -0.55f * w + progress * 2.1f * w
                            translate(left = center) {
                                drawRect(
                                    brush = band,
                                    topLeft = Offset(-center, 0f),
                                    size = Size(w, h),
                                )
                            }
                        }
                        drawRoundRect(
                            brush = LaminateOuterFrameBrush,
                            topLeft = Offset(outerInset, outerInset),
                            size = outerSize,
                            cornerRadius = outerCorner,
                            style = outerStroke,
                        )
                        drawRoundRect(
                            brush = LaminateInnerFrameBrush,
                            topLeft = Offset(innerInset, innerInset),
                            size = innerSize,
                            cornerRadius = innerCorner,
                            style = innerStroke,
                        )
                    }
                },
        )
    }
}

/** The laminate frame's two edge gradients; constant, so built once. */
private val LaminateOuterFrameBrush = Brush.verticalGradient(
    listOf(
        Color.White.copy(alpha = 0.42f),
        Color.White.copy(alpha = 0.14f),
        Color.White.copy(alpha = 0.22f),
    ),
)

private val LaminateInnerFrameBrush = Brush.verticalGradient(
    listOf(
        Color.White.copy(alpha = 0.26f),
        Color.White.copy(alpha = 0.05f),
    ),
)

/** A release's card, as Apple Music draws one: the cover whole, as a square at the top. */
@Composable
internal fun ReleaseArt(url: String?, modifier: Modifier, motion: CardMotionSource? = null) {
    var covered by remember { mutableFloatStateOf(0f) }
    // The cropped addresses are worked out once per cover, not on every
    // recomposition of the card around them.
    val backdropUrl = remember(url) { url.croppedAt(BACKDROP_SOURCE_PX) }
    val coverUrl = remember(url) { url.croppedAt(HEADER_ART_PX) }
    // Once the clip covers the still outright, the still and its offscreen
    // fade mask leave the tree instead of compositing at alpha zero under
    // every video frame; they return, from the image cache, as it leaves.
    val stillCovered by remember { derivedStateOf { covered >= 0.999f } }
    Box(modifier.background(Color.Black)) {
        AsyncImage(
            model = rememberBlurredBackdrop(backdropUrl.whenArtworkReady()),
            contentDescription = null,
            contentScale = ContentScale.FillBounds,
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .fillMaxWidth()
                .fillMaxHeight(0.42f),
        )
        Box(
            Modifier
                .fillMaxSize()
                .background(ReleaseToneBrush),
        )
        if (!stillCovered) {
            AsyncImage(
                model = coverUrl.whenArtworkReady(),
                contentDescription = null,
                contentScale = ContentScale.Crop,
                modifier = Modifier
                    .fillMaxWidth()
                    .aspectRatio(1f)
                    .graphicsLayer {
                        compositingStrategy = CompositingStrategy.Offscreen
                        alpha = 1f - covered
                    }
                    .drawWithContent {
                        drawContent()
                        drawRect(
                            ReleaseFadeMaskBrush,
                            blendMode = BlendMode.DstIn,
                        )
                    },
            )
        }
        CardMotion(
            motion,
            Modifier.fillMaxWidth().aspectRatio(1f),
            bottomFade = 0.22f,
            onCover = { covered = it },
        )
    }
}

/** Whether Top Picks may load its pictures yet. */
val LocalArtworkImages = compositionLocalOf { true }

/** This image, or nothing yet while [LocalArtworkImages] is holding pictures back. */
@Composable
internal fun String?.whenArtworkReady(): String? = if (LocalArtworkImages.current) this else null

/** One full breath of the stations' motion. */
internal const val STATION_PERIOD_MS = 9_000

/** A 0→1 loop of [periodMs], held wherever it is while [LocalArtworkMotion] is off or. */
@Composable
internal fun loopPhase(periodMs: Int): State<Float> {
    val phase = remember { mutableFloatStateOf(0f) }
    val running = LocalArtworkMotion.current
    val scrolling = LocalArtworkScrolling.current
    val visibility = LocalCardVisibility.current
    LaunchedEffect(running, periodMs, scrolling, visibility) {
        if (!running) return@LaunchedEffect
        var last = Long.MIN_VALUE
        while (true) {
            // Held while either list moves, and while the card is composed
            // in the feed's prefetch but still outside the window.
            if (scrolling() || visibility?.anyVisible?.value == false) {
                snapshotFlow {
                    !scrolling() && visibility?.anyVisible?.value != false
                }.first { it }
                last = Long.MIN_VALUE
            }
            withFrameNanos { now ->
                if (last != Long.MIN_VALUE) {
                    phase.floatValue = (phase.floatValue + (now - last) / (periodMs * 1_000_000f)) % 1f
                }
                last = now
            }
            delay(MOTION_FRAME_GAP_MS)
        }
    }
    return phase
}

/** Keeps a card's drawn artwork as a finished picture between its own frames. */
internal val RetainedArt = Modifier.graphicsLayer { compositingStrategy = CompositingStrategy.Offscreen }

internal fun wave(phase: Float, offset: Float): Float = sin(2f * PI.toFloat() * (phase + offset))

/** Whatever a canvas can work out once per size rather than once per frame. */
internal class SizeCache<T : Any>(private val build: (Size) -> T) {
    private var size = Size.Unspecified
    private var value: T? = null

    fun get(current: Size): T {
        val cached = value
        if (cached != null && current == size) return cached
        size = current
        return build(current).also { value = it }
    }
}
