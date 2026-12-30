package com.lilybloom.music.ui.player

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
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
import androidx.compose.material3.MaterialTheme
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

/**
 * The player's bar, on the shared geometry contract ([SliderGeometry]).
 * A non-wavy bar with a thumb wears the plain 18 dp knob: centre travelling
 * 9..width-9, track spanning the same, fill ending at the centre, touch
 * mapping through the same inset. The wavy seek bar and the volume bar have
 * no thumb at all: a full-width track whose fill ends at width * fraction.
 * The wavy bar keeps its slim vertical divider at the fill end, the
 * separator between the wavy played stretch and the flat remainder.
 * Dragging is static either way: track thickness never changes and nothing
 * springs or lags behind the finger.
 */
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
    /** Colour-dodges only the empty track; the fill keeps its own colour. */
    vibrantInactiveOnly: Boolean = false,
    /** The played stretch as a travelling sine wave, with no thumb. */
    wavy: Boolean = false,
    wavyPlaying: Boolean = false,
    /** Player volume is a plain bar: no thumb, knob, or dot in any state. */
    showThumb: Boolean = true,
) {
    var dragging by remember { mutableStateOf(false) }
    val knobSurface = showThumb && !wavy
    val lightTheme = MaterialTheme.colorScheme.onSurface.luminance() < 0.5f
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
            .pointerInput(knobSurface) {
                fun fractionAt(x: Float): Float = if (knobSurface) {
                    SliderGeometry.fractionAt(
                        size.width.toFloat(),
                        x,
                        SliderGeometry.KNOB_DIAMETER_DP.dp.toPx(),
                    )
                } else {
                    (x / size.width).coerceIn(0f, 1f)
                }
                awaitEachGesture {
                    val down = awaitFirstDown(requireUnconsumed = true)
                    // Only a horizontal drag or a clean tap moves the slider;
                    // vertical scrolls starting on the band pass through.
                    val slop = awaitTouchSlopOrCancellation(down.id) { change, over ->
                        if (kotlin.math.abs(over.x) > kotlin.math.abs(over.y)) change.consume()
                    }
                    if (slop == null) {
                        // Clean tap: jump to the tapped position.
                        dragging = true
                        onValueChange(fractionAt(down.position.x))
                        dragging = false
                        onValueChangeFinished?.invoke()
                        return@awaitEachGesture
                    }
                    if (!slop.isConsumed) {
                        return@awaitEachGesture
                    }
                    dragging = true
                    onValueChange(fractionAt(slop.position.x))
                    horizontalDrag(slop.id) { change ->
                        onValueChange(fractionAt(change.position.x))
                        change.consume()
                    }
                    dragging = false
                    onValueChangeFinished?.invoke()
                }
            },
        contentAlignment = Alignment.Center,
    ) {
        if (vibrantInactiveOnly) {
            Canvas(
                Modifier.fillMaxWidth().height(idleHeight).vibrantChrome(true),
            ) {
                drawRoundRect(
                    color = inactiveColor,
                    size = size,
                    cornerRadius = CornerRadius(size.height / 2f),
                )
            }
        }
        Canvas(
            Modifier
                .fillMaxWidth()
                .height(idleHeight)
                .vibrantChrome(vibrant),
        ) {
            val radius = CornerRadius(size.height / 2f)
            val cover = if (dragging) 0f else mixPulse?.cover ?: 0f
            val base = value.coerceIn(0f, 1f)
            val fraction = base + (1f - base) * cover
            val knob = SliderGeometry.KNOB_DIAMETER_DP.dp.toPx()
            // Track span and the x a fraction maps to, per surface.
            val trackStart = if (knobSurface) SliderGeometry.trackStart(knob) else 0f
            val trackEnd = if (knobSurface) {
                SliderGeometry.trackEnd(size.width, knob)
            } else {
                size.width
            }
            fun mapX(f: Float): Float = if (knobSurface) {
                SliderGeometry.centre(size.width, f, knob)
            } else {
                size.width * f.coerceIn(0f, 1f)
            }
            // Fill ends at the centre (knob) or width * fraction (no thumb);
            // the sheen retracts it toward the track start, and at the
            // minimum there is no fill at all.
            val fillEnd = trackStart + (mapX(fraction) - trackStart) * fillFactor
            if (wavy && !vibrantInactiveOnly) {
                val track = 3.2.dp.toPx()
                val centreY = size.height / 2f
                val waveEnd = fillEnd.coerceIn(track / 2f, (size.width - track / 2f).coerceAtLeast(track / 2f))
                if (fraction <= 0f || fillFactor <= 0f || waveEnd < size.width - track / 2f) {
                    drawLine(
                        color = inactiveColor,
                        start = Offset(
                            if (fraction > 0f && fillFactor > 0f) waveEnd else track / 2f,
                            centreY,
                        ),
                        end = Offset(size.width - track / 2f, centreY),
                        strokeWidth = track,
                        cap = StrokeCap.Round,
                    )
                }
            } else if (!vibrantInactiveOnly) {
                drawRoundRect(
                    color = inactiveColor,
                    topLeft = Offset(trackStart, 0f),
                    size = Size((trackEnd - trackStart).coerceAtLeast(0f), size.height),
                    cornerRadius = radius,
                )
            }
            shownWindow?.takeIf { windowAlpha > 0f }?.let { window ->
                val from = mapX(window.start)
                val to = mapX(window.endInclusive)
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
                        topLeft = Offset(from, 0f),
                        size = Size(span, size.height),
                        cornerRadius = radius,
                    )
                }
            }
            if (fraction > 0f && fillFactor > 0f) {
                val alpha = if (dragging) activeColor.alpha else mixPulse?.alpha(activeColor.alpha) ?: activeColor.alpha
                if (wavy) {
                    val stroke = 3.2.dp.toPx()
                    val amplitude = 2.4.dp.toPx() * waveAmplitude
                    val wavelength = WAVE_LENGTH.toPx()
                    val centreY = size.height / 2f
                    val endX = fillEnd.coerceIn(
                        stroke / 2f,
                        (size.width - stroke / 2f).coerceAtLeast(stroke / 2f),
                    )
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
                } else if (fillEnd > trackStart) {
                    drawRoundRect(
                        color = activeColor.copy(alpha = alpha),
                        topLeft = Offset(trackStart, 0f),
                        size = Size(fillEnd - trackStart, size.height),
                        cornerRadius = radius,
                    )
                }
            }
            if (wavy && fillFactor > 0f) {
                val divider = SliderGeometry.wavyDivider(
                    fillEnd = fillEnd,
                    width = size.width,
                    height = size.height,
                    dividerWidth = SliderGeometry.WAVY_DIVIDER_WIDTH_DP.dp.toPx(),
                    maxDividerHeight = SliderGeometry.WAVY_DIVIDER_MAX_HEIGHT_DP.dp.toPx(),
                )
                val alpha = if (dragging) {
                    activeColor.alpha
                } else {
                    mixPulse?.alpha(activeColor.alpha) ?: activeColor.alpha
                }
                drawRoundRect(
                    color = activeColor.copy(alpha = alpha),
                    topLeft = Offset(divider.left, divider.top),
                    size = Size(divider.width, divider.height),
                    cornerRadius = CornerRadius(divider.cornerRadius),
                )
            }
        }
        if (knobSurface) {
            Canvas(Modifier.fillMaxWidth().height(activeHeight + 30.dp)) {
                val knob = SliderGeometry.KNOB_DIAMETER_DP.dp.toPx()
                drawPlainSliderKnob(
                    center = Offset(
                        SliderGeometry.centre(size.width, value, knob),
                        size.height / 2f,
                    ),
                    radius = knob / 2f,
                    lightTheme = lightTheme,
                )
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
            MixSheen(height = idleHeight, color = if (vibrant) Color.White.copy(alpha = 0.92f) else activeColor)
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
