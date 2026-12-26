package com.lilybloom.music.ui.player

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.awaitTouchSlopOrCancellation
import androidx.compose.foundation.gestures.horizontalDrag
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.positionChanged
import androidx.compose.ui.semantics.ProgressBarRangeInfo
import androidx.compose.ui.semantics.progressBarRangeInfo
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.setProgress
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.lilybloom.music.data.settings.MixBlend
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin

/** Apple Music's scrubber: a hairline round with no thumb knob. */
@Composable
fun ThinSlider(
    value: Float,
    onValueChange: (Float) -> Unit,
    modifier: Modifier = Modifier,
    onValueChangeFinished: (() -> Unit)? = null,
    /** Sends the same travelling sheen across the bar while a version swap is crossfading. Kept
     * separate from [loading]: a mix is playback feedback, not a wait state. An Automix blend
     * draws [mixPulse] instead and suppresses this. */
    mixing: Boolean = false,
    /** The Automix blend's beat pulse — see [rememberMixPulse]. */
    mixPulse: MixPulse? = null,
    /** Sends a travelling sheen across the whole bar. */
    loading: Boolean = false,
    /** Span of the track, as fractions of its duration. */
    transitionWindow: ClosedFloatingPointRange<Float>? = null,
    idleHeight: Dp = 7.dp,
    activeHeight: Dp = 12.dp,
    activeColor: Color = Color.White.copy(alpha = 0.92f),
    inactiveColor: Color = Color.White.copy(alpha = 0.26f),
    /** Halfway between the two track colours: visible against unplayed, invisible under played. */
    markerColor: Color = Color.White.copy(alpha = 0.5f),
    /** Colour-dodges the bar into what is behind it, as the player's glyphs are. */
    vibrant: Boolean = false,
    /** The played stretch as a travelling sine wave. */
    wavy: Boolean = false,
    wavyPlaying: Boolean = false,
    /** Green non-player sliders wear the round knob; player volume does not. */
    roundGlassThumb: Boolean = false,
    /** Player volume is a plain bar: no thumb, knob, or dot in any state. */
    showThumb: Boolean = true,
) {
    var dragging by remember { mutableStateOf(false) }
    var pressed by remember { mutableStateOf(false) }
    val glassEnabled = LocalLiquidGlassSliderEnabled.current
    val dispersion by animateFloatAsState(
        // Round sliders report the press even with glass off, so the idle
        // glass round can fade to plain while dragged and return on release.
        targetValue = if ((pressed || dragging) && (glassEnabled || roundGlassThumb)) 1f else 0f,
        animationSpec = spring(dampingRatio = 0.72f, stiffness = 520f),
        label = "sliderDispersion",
    )
    val reduceAnimation by PlayerSettings.reduceAnimation.collectAsStateWithLifecycle()
    // Round bubble spring, separate from the round volume thumb above:
    // ordinary round thumb, no liquid morph.
    val bubbleAmount by animateFloatAsState(
        targetValue = if ((pressed || dragging) && roundGlassThumb) 1f else 0f,
        animationSpec = if (reduceAnimation) {
            snap()
        } else {
            spring(dampingRatio = 0.45f, stiffness = 450f)
        },
        label = "roundThumbBubble",
    )
    val height by animateDpAsState(
        targetValue = if (dragging) activeHeight else idleHeight,
        animationSpec = spring(
            dampingRatio = Spring.DampingRatioMediumBouncy,
            stiffness = Spring.StiffnessMediumLow,
        ),
        label = "sliderHeight",
    )
    val wavePhase = if (wavy && wavyPlaying && !dragging) {
        rememberInfiniteTransition(label = "seekWave").animateFloat(
            initialValue = 0f,
            targetValue = (2f * PI).toFloat(),
            animationSpec = infiniteRepeatable(
                animation = tween(durationMillis = WAVE_PERIOD_MS, easing = LinearEasing),
            ),
            label = "seekWavePhase",
        )
    } else {
        null
    }
    val wavePath = remember { Path() }
    val waveAmplitude by animateFloatAsState(
        targetValue = if (wavyPlaying && !dragging) 1f else 0.45f,
        animationSpec = tween(durationMillis = 300, easing = FastOutSlowInEasing),
        label = "seekWaveAmplitude",
    )
    var shownLoading by remember { mutableStateOf(loading) }
    var sheenStart by remember { mutableStateOf(System.nanoTime()) }
    LaunchedEffect(loading) {
        if (loading) {
            sheenStart = System.nanoTime()
            shownLoading = true
        } else {
            val remaining = LOADING_MIN_MS - (System.nanoTime() - sheenStart) / 1_000_000L
            if (remaining > 0) delay(remaining)
            shownLoading = false
        }
    }
    val sheenVisible = shownLoading || (mixing && mixPulse?.active != true)
    var shownWindow by remember { mutableStateOf(transitionWindow) }
    LaunchedEffect(transitionWindow) {
        if (transitionWindow != null) shownWindow = transitionWindow
    }
    val windowAlpha by animateFloatAsState(
        targetValue = if (transitionWindow != null) 1f else 0f,
        animationSpec = tween(durationMillis = WINDOW_FADE_MS, easing = FastOutSlowInEasing),
        label = "transitionWindowAlpha",
    )
    val fillFactor by animateFloatAsState(
        targetValue = if (sheenVisible) 0f else 1f,
        animationSpec = tween(durationMillis = MORPH_MS, easing = FastOutSlowInEasing),
        label = "fillFactor",
    )

    Box(
        modifier = modifier
            .fillMaxWidth()
            .height(activeHeight + 22.dp)
            .semantics {
                progressBarRangeInfo = ProgressBarRangeInfo(value.coerceIn(0f, 1f), 0f..1f)
                setProgress { target ->
                    onValueChange(target.coerceIn(0f, 1f))
                    onValueChangeFinished?.invoke()
                    true
                }
            }
            .pointerInput(Unit) {
                awaitEachGesture {
                    val down = awaitFirstDown(requireUnconsumed = true)
                    pressed = true
                    // Only a horizontal drag or a clean tap moves the slider;
                    // vertical scrolls starting on the band pass through.
                    val slop = awaitTouchSlopOrCancellation(down.id) { change, over ->
                        if (kotlin.math.abs(over.x) > kotlin.math.abs(over.y)) change.consume()
                    }
                    if (slop == null) {
                        // Clean tap: jump to the tapped position.
                        dragging = true
                        onValueChange((down.position.x / size.width).coerceIn(0f, 1f))
                        dragging = false
                        pressed = false
                        onValueChangeFinished?.invoke()
                        return@awaitEachGesture
                    }
                    if (!slop.isConsumed) {
                        pressed = false
                        return@awaitEachGesture
                    }
                    dragging = true
                    onValueChange((slop.position.x / size.width).coerceIn(0f, 1f))
                    horizontalDrag(slop.id) { change ->
                        onValueChange((change.position.x / size.width).coerceIn(0f, 1f))
                        change.consume()
                    }
                    dragging = false
                    pressed = false
                    onValueChangeFinished?.invoke()
                }
            },
        contentAlignment = Alignment.Center,
    ) {
        Canvas(
            Modifier
                .fillMaxWidth()
                .height(height)
                .vibrantChrome(vibrant),
        ) {
            val radius = CornerRadius(size.height / 2f)
            val cover = if (dragging) 0f else mixPulse?.cover ?: 0f
            val base = value.coerceIn(0f, 1f)
            val fraction = base + (1f - base) * cover
            val filled = size.width * fraction * fillFactor
            if (wavy) {
                val track = 3.2.dp.toPx()
                val playedEnd = filled.coerceAtLeast(size.height * fillFactor)
                    .coerceAtMost(size.width)
                if (playedEnd < size.width - track / 2f) {
                    drawLine(
                        color = inactiveColor,
                        start = Offset(
                            maxOf(track / 2f, playedEnd),
                            size.height / 2f,
                        ),
                        end = Offset(size.width - track / 2f, size.height / 2f),
                        strokeWidth = track,
                        cap = StrokeCap.Round,
                    )
                }
            } else {
                drawRoundRect(color = inactiveColor, cornerRadius = radius)
            }
            shownWindow?.takeIf { windowAlpha > 0f }?.let { window ->
                val from = size.width * window.start.coerceIn(0f, 1f)
                val to = size.width * window.endInclusive.coerceIn(0f, 1f)
                val span = to - from
                if (span > 0f) {
                    val feather = (span * WINDOW_FEATHER_SHARE)
                        .coerceIn(WINDOW_FEATHER_MIN.toPx(), WINDOW_FEATHER_MAX.toPx())
                        .coerceAtMost(span / 2f)
                    val f = feather / span
                    val full = markerColor.alpha * windowAlpha
                    val ramp = (0..WINDOW_FEATHER_STEPS).map { step ->
                        val t = step / WINDOW_FEATHER_STEPS.toFloat()
                        t to markerColor.copy(alpha = full * t * t * (3f - 2f * t))
                    }
                    val stops = ramp.map { (t, c) -> f * t to c } +
                        ramp.reversed().map { (t, c) -> 1f - f * t to c }
                    drawRoundRect(
                        brush = Brush.horizontalGradient(
                            colorStops = stops.toTypedArray(),
                            startX = from,
                            endX = to,
                        ),
                        size = size,
                        cornerRadius = radius,
                    )
                }
            }
            if (filled > 0f) {
                val alpha = if (dragging) activeColor.alpha else mixPulse?.alpha(activeColor.alpha) ?: activeColor.alpha
                val played = if (roundGlassThumb || !showThumb) {
                    filled.coerceAtMost(size.width)
                } else {
                    filled.coerceAtLeast(size.height * fillFactor).coerceAtMost(size.width)
                }
                if (wavy) {
                    val stroke = 3.2.dp.toPx()
                    val amplitude = 2.4.dp.toPx() * waveAmplitude
                    val wavelength = WAVE_LENGTH.toPx()
                    val centreY = size.height / 2f
                    val endX = played.coerceAtLeast(stroke)
                    val phase = wavePhase?.value ?: 0f
                    val path = wavePath
                    path.reset()
                    var x = stroke / 2f
                    path.moveTo(x, centreY + amplitude * sin((x / wavelength) * 2f * PI.toFloat() - phase))
                    while (x < endX) {
                        x = (x + WAVE_STEP_PX).coerceAtMost(endX)
                        path.lineTo(x, centreY + amplitude * sin((x / wavelength) * 2f * PI.toFloat() - phase))
                    }
                    drawPath(
                        path = path,
                        color = activeColor.copy(alpha = alpha),
                        style = Stroke(width = stroke, cap = StrokeCap.Round),
                    )
                    val thumbWidth = 3.5.dp.toPx()
                    val thumbHeight = minOf(size.height, 16.dp.toPx())
                    val thumbX = endX.coerceIn(
                        thumbWidth / 2f,
                        size.width - thumbWidth / 2f,
                    )
                    drawRoundRect(
                        color = activeColor.copy(alpha = alpha),
                        topLeft = Offset(
                            thumbX - thumbWidth / 2f,
                            centreY - thumbHeight / 2f,
                        ),
                        size = Size(thumbWidth, thumbHeight),
                        cornerRadius = CornerRadius(thumbWidth / 2f),
                    )
                } else {
                    drawRoundRect(
                        color = activeColor.copy(alpha = alpha),
                        size = Size(played, size.height),
                        cornerRadius = radius,
                    )
                }
            }
        }
        if (!wavy && showThumb) {
            Canvas(Modifier.fillMaxWidth().height(activeHeight + 30.dp)) {
                if (roundGlassThumb) {
                    val roundWidth = 18.dp.toPx()
                    val half = roundWidth / 2f
                    val boundaryX = size.width * value.coerceIn(0f, 1f)
                    val cx = boundaryX.coerceIn(half, (size.width - half).coerceAtLeast(half))
                    drawLiquidGlassRoundThumb(
                        center = Offset(cx, size.height / 2f),
                        width = roundWidth,
                        height = 18.dp.toPx(),
                        trackThickness = height.toPx(),
                        filledColor = activeColor,
                        inactiveColor = inactiveColor.copy(alpha = maxOf(inactiveColor.alpha, 0.30f)),
                        fillStartOffset = -half,
                        fillEndOffset = boundaryX - cx,
                        frost = inactiveColor.luminance() < 0.5f,
                        glassEnabled = glassEnabled,
                        pressedAmount = bubbleAmount,
                    )
                } else {
                    val radius = (if (dragging || pressed) 12.dp else 7.dp).toPx()
                    val cx = (size.width * value.coerceIn(0f, 1f))
                        .coerceIn(radius, (size.width - radius).coerceAtLeast(radius))
                    drawLiquidGlassSliderThumb(
                        center = Offset(cx, size.height / 2f),
                        radius = radius,
                        activeColor = activeColor,
                        glassEnabled = glassEnabled,
                        pressedAmount = dispersion,
                    )
                }
            }
        }
        AnimatedVisibility(
            visible = sheenVisible,
            enter = fadeIn(tween(durationMillis = MORPH_MS, easing = FastOutSlowInEasing)) +
                scaleIn(
                    animationSpec = tween(durationMillis = MORPH_MS, easing = FastOutSlowInEasing),
                    initialScale = 0f,
                    transformOrigin = TransformOrigin(0f, 0.5f),
                ),
            exit = fadeOut(tween(durationMillis = MORPH_MS, easing = FastOutSlowInEasing)),
        ) {
            MixSheen(height = height, color = if (vibrant) Color.White.copy(alpha = 0.92f) else activeColor)
        }
    }
}

private const val SHEEN_BAND_FRACTION = 0.34f

/** One full travel of the seek wave, and the wave's length along the bar. */
private const val WAVE_PERIOD_MS = 1_600
private val WAVE_LENGTH = 34.dp

/** Sampling step for the wave path, in pixels: smooth at any density, still a short path. */
private const val WAVE_STEP_PX = 6f

/** Share of the Automix window each feathered end takes, before the limits below. */
private const val WINDOW_FEATHER_SHARE = 0.4f

/** Shortest feather, so a narrow window still dissolves rather than ends. */
private val WINDOW_FEATHER_MIN = 6.dp

/** Longest feather, so a long blend still reads as a stretch rather than a smudge. */
private val WINDOW_FEATHER_MAX = 40.dp

/** Gradient stops per feather; enough that the smoothstep has no visible facets. */
private const val WINDOW_FEATHER_STEPS = 6

/** How long the Automix window takes to fade in or out. */
private const val WINDOW_FADE_MS = 500

/** One beat clock for everything that pulses with an Automix blend. */
@Stable
class MixPulse internal constructor(private val blend: () -> MixBlend?) {
    /** Whether a blend is running right now. */
    val active: Boolean by derivedStateOf { blend() != null }

    /** Whether the blend is playing; a paused one lets the pulse settle and the clock stop. */
    internal val playing: Boolean by derivedStateOf { blend()?.playing == true }

    internal val coverAnim = Animatable(0f)
    internal val depthAnim = Animatable(0f)
    internal var level by mutableFloatStateOf(0f)

    /** Kept across restarts of the clock, so a blend ending never jumps the phase. */
    internal var phase = 0.0
    internal var locked = false

    /** 0..1: how far the blend has claimed the bar and the label, eased in and out. */
    val cover: Float get() = coverAnim.value

    /** [fullAlpha] as the pulse modulates it: [fullAlpha] on the beat. */
    fun alpha(fullAlpha: Float, restShare: Float = PULSE_REST): Float {
        val rest = fullAlpha * restShare
        val pulsed = rest + (fullAlpha - rest) * level
        return fullAlpha + (pulsed - fullAlpha) * depthAnim.value
    }

    internal fun blendNow(): MixBlend? = blend()
}

/** Runs the beat clock for [mixBlend]. */
@Composable
fun rememberMixPulse(mixBlend: () -> MixBlend?, enabled: Boolean): MixPulse {
    val current by rememberUpdatedState(mixBlend)
    val pulse = remember { MixPulse { current() } }
    val active = pulse.active
    val playing = pulse.playing
    LaunchedEffect(active, playing, enabled) {
        launch {
            pulse.coverAnim.animateTo(
                if (active) 1f else 0f,
                tween(durationMillis = COVER_MS, easing = FastOutSlowInEasing),
            )
        }
        launch {
            pulse.depthAnim.animateTo(
                if (active && playing && enabled) 1f else 0f,
                tween(durationMillis = PULSE_FADE_MS, easing = FastOutSlowInEasing),
            )
        }
        if (!enabled) return@LaunchedEffect
        var last = System.nanoTime()
        while ((active && playing) || pulse.depthAnim.value > 0f) {
            withFrameNanos {
                val now = System.nanoTime()
                val dt = (now - last).coerceIn(0L, MAX_FRAME_NANOS)
                last = now
                val blend = pulse.blendNow()
                val beatNanos = blend?.beatMs?.takeIf { it > 0f }?.let { it * 1_000_000.0 }
                var phase = pulse.phase
                if (beatNanos != null && blend != null) {
                    phase += dt / beatNanos
                    val target = Math.floorMod(now - blend.beatAnchorNanos, beatNanos.toLong()) / beatNanos
                    val error = ((target - phase) % 1.0 + 1.5) % 1.0 - 0.5
                    phase += if (pulse.locked) error * PHASE_PULL else error
                    pulse.locked = true
                } else {
                    phase += dt / BREATH_NANOS
                    if (blend != null) pulse.locked = false
                }
                phase -= kotlin.math.floor(phase)
                pulse.phase = phase
                pulse.level = beatShape(phase.toFloat())
            }
        }
        pulse.locked = false
    }
    return pulse
}

/** How long the fill takes to glide out to full width, and back, around a blend. */
private const val COVER_MS = 700

/** How long the beat pulse takes to swell in as a blend starts and settle as it ends. */
private const val PULSE_FADE_MS = 900

/** Opacity between beats, as a share of the fill's own: low enough to read, never gone. */
private const val PULSE_REST = 0.1f

/** Share of the remaining phase error corrected each frame; small enough to be invisible. */
private const val PHASE_PULL = 0.06

/** Breathing period when neither track's tempo is known. */
private const val BREATH_NANOS = 1_800_000_000.0

/** A dropped frame or a backgrounded app must not fling the phase forward. */
private const val MAX_FRAME_NANOS = 100_000_000L

/** The pulse's brightness through one beat, 0..1: a raised cosine squared. */
private fun beatShape(phase: Float): Float {
    val c = 0.5f + 0.5f * cos(2f * PI.toFloat() * phase)
    return c * c
}

/** Length of one morph step — entry, fill retraction, fill return, exit. */
private const val MORPH_MS = 450

/** Shortest time the sheen stays up, so even an instant switch still plays its morph. */
private const val LOADING_MIN_MS = 600L

/** A highlight sweeping the bar's full thickness — played *and* unplayed alike. */
@Composable
private fun MixSheen(height: Dp, color: Color) {
    val transition = rememberInfiniteTransition(label = "mixSheen")
    val phase by transition.animateFloat(
        initialValue = -SHEEN_BAND_FRACTION,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 1000, easing = LinearEasing),
            repeatMode = RepeatMode.Reverse,
        ),
        label = "mixSheenPhase",
    )
    Canvas(
        Modifier
            .fillMaxWidth()
            .height(height),
    ) {
        val band = size.width * SHEEN_BAND_FRACTION
        val x = phase * size.width
        drawRoundRect(
            brush = Brush.horizontalGradient(
                colorStops = arrayOf(
                    0f to Color.Transparent,
                    0.5f to color,
                    1f to Color.Transparent,
                ),
                startX = x,
                endX = x + band,
            ),
            size = Size(size.width, size.height),
            cornerRadius = CornerRadius(size.height / 2f),
        )
    }
}
