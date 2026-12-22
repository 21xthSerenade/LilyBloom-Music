package com.lilybloom.music.ui.player

import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.AnimationSpec
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.State
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.blur
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.withTransform
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.toArgb
import coil3.compose.LocalPlatformContext
import com.lilybloom.music.ui.graphics.FADE_CURVE_STOPS
import com.lilybloom.music.ui.graphics.forPixelAccess
import com.lilybloom.music.ui.graphics.paletteSwatches
import com.lilybloom.music.ui.graphics.smootherStep
import com.lilybloom.music.ui.graphics.toImageBitmap
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.lilybloom.music.ui.graphics.ColorUtils
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import coil3.SingletonImageLoader
import coil3.PlatformContext
import coil3.request.ImageRequest
import coil3.request.SuccessResult
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.withContext
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.min
import kotlin.math.sin

private val FallbackColors = listOf(
    Color(0xFF3A1C71),
    Color(0xFFD76D77),
    Color(0xFF2B5876),
    Color(0xFFFFAF7B),
)

/** The four mesh colours, wrapped so the backdrop can skip recomposition. */
@Immutable
data class MeshPalette(val colors: List<Color>)

/** The Apple Music "Now Playing" backdrop: four luminous colour blobs sampled from the. */
@Composable
fun MeshGradientBackground(
    palette: MeshPalette,
    modifier: Modifier = Modifier,
    trackKey: Any? = null,
    driftMillis: Int = 8_000,
    /** Keep the blobs orbiting instead of letting them settle. */
    continuous: Boolean = false,
    /** How far the blobs are smeared. */
    blurRadius: Dp = 64.dp,
    /** Off for a surface that should read as a still image. */
    animated: Boolean = true,
    /** How long a palette change takes to crossfade. */
    colorFadeMillis: Int = 1400,
    /** Holds the blobs where they are, without the settling drift that turning [continuous]. */
    paused: Boolean = false,
) {
    MeshGradientBackground(palette, modifier, trackKey, driftMillis, continuous, blurRadius, animated,
        colorFadeMillis, paused, mix = null, snapKey = null, settled = false, currentIsOutgoing = false)
}

@Composable
internal fun MeshGradientBackground(
    palette: MeshPalette, modifier: Modifier, trackKey: Any?, driftMillis: Int = 8_000,
    continuous: Boolean = false, blurRadius: Dp = 64.dp, animated: Boolean = true,
    colorFadeMillis: Int = 1400, paused: Boolean = false, mix: AutoMixAmbientMix?,
    snapKey: Any?, settled: Boolean, currentIsOutgoing: Boolean,
    directStill: Boolean = false,
) {
    val reduceAnimation by PlayerSettings.reduceAnimation.collectAsStateWithLifecycle()

    val lastDrawn = remember { LastLegacyAmbientColors() }
    val held = remember(mix) {
        if (mix == null) null else lastDrawn.colors ?: run {
            val slots = (cachedArtworkPalette(mix.outgoingUrl)
                ?: if (currentIsOutgoing) palette else MeshPalette(FallbackColors)).tunedSlots()
            LegacyAmbientColors(slots, slots.first().dimmed())
        }
    }
    val tuned = held?.slots ?: palette.tunedSlots()

    val colorSpec: AnimationSpec<Color> = if (directStill || reduceAnimation || !animated) snap() else tween(colorFadeMillis)
    val (animatedColors, baseColor) = key(snapKey) {
        val slots = tuned.mapIndexed { index, color ->
            animateColorAsState(color, colorSpec, label = "meshColor$index")
        }
        slots to animateColorAsState(held?.base ?: tuned.first().dimmed(), colorSpec, label = "meshBase")
    }
    val quantizedColors: List<State<Color>> = animatedColors.map { slot ->
        remember(slot) { derivedStateOf { slot.value.quantized() } }
    }
    val quantizedBase: State<Color> =
        remember(baseColor) { derivedStateOf { baseColor.value.quantized() } }
    val target = remember(mix) {
        mix?.prepared?.palette?.tunedSlots()?.let { LegacyAmbientColors(it, it.first().dimmed()) }
    }

    val phase = remember { Animatable(0f) }
    LaunchedEffect(trackKey, reduceAnimation, continuous, animated, paused, mix, settled) {
        when {
            !animated || reduceAnimation -> phase.snapTo(0f)
            paused || mix != null || settled -> Unit
            continuous -> Unit
            else -> phase.animateTo(
                targetValue = phase.value + DRIFT_RADIANS,
                animationSpec = tween(driftMillis, easing = FastOutSlowInEasing),
            )
        }
    }

    val continuousPhase = remember { mutableFloatStateOf(0f) }
    LaunchedEffect(continuous, animated, reduceAnimation, paused, mix, settled, driftMillis) {
        if (!continuous || !animated || reduceAnimation || paused || mix != null || settled) {
            return@LaunchedEffect
        }
        val stepRadians = (2 * PI).toFloat() * CONTINUOUS_STEP_MS / (driftMillis * 4f)
        while (isActive) {
            delay(CONTINUOUS_STEP_MS)
            continuousPhase.floatValue += stepRadians
        }
    }

    val blobBrushes = remember { arrayOfNulls<Brush>(4) }
    val blobBrushColors = remember { arrayOfNulls<Color>(4) }

    Canvas(
        modifier = modifier
            .fillMaxSize()
            .clipToBounds()
            .graphicsLayer {
                scaleX = 1.3f
                scaleY = 1.3f
            }
            .drawBehind {
                drawRect(
                    if (held == null || mix == null) {
                        if (directStill) tuned.first().dimmed() else quantizedBase.value
                    } else {
                        ambientColor(held.base, target?.base, mix.ease())
                    },
                )
            }
            .blur(blurRadius),
    ) {
        val anchors = MESH_ANCHORS
        val speeds = MESH_SPEEDS
        val drift = if (continuous) continuousPhase.floatValue else phase.value

        val e = mix?.ease() ?: 0f
        val slots = held?.slots ?: if (directStill) tuned else quantizedColors.map { it.value }
        if (held == null && trackKey != null) {
            lastDrawn.colors = LegacyAmbientColors(slots, if (directStill) tuned.first().dimmed() else quantizedBase.value)
        }
        slots.forEachIndexed { index, slot ->
            val color = ambientColor(slot, target?.slots?.get(index), e)
            val anchor = anchors[index]
            val center = Offset(
                x = (anchor.x + 0.16f * cos(drift * speeds[index] + index * 1.7f)) * size.width,
                y = (anchor.y + 0.16f * sin(drift * speeds[index] * 0.9f + index * 2.3f)) * size.height,
            )
            val radius = size.maxDimension * 0.62f
            val brush = if (index in blobBrushColors.indices && blobBrushColors[index] == color) {
                blobBrushes[index]!!
            } else {
                Brush.radialGradient(
                    colorStops = Array(FADE_CURVE_STOPS + 1) { i ->
                        val t = i / FADE_CURVE_STOPS.toFloat()
                        t to color.copy(alpha = BLOB_ALPHA * (1f - smootherStep(t)))
                    },
                    center = Offset.Zero,
                    radius = 1f,
                ).also {
                    if (index in blobBrushes.indices) {
                        blobBrushes[index] = it
                        blobBrushColors[index] = color
                    }
                }
            }
            withTransform({
                translate(center.x, center.y)
                scale(radius, radius, pivot = Offset.Zero)
            }) {
                drawCircle(brush = brush, radius = 1f, center = Offset.Zero)
            }
        }

        drawRect(brush = MeshScrimBrush)
    }
}

private val MESH_ANCHORS = listOf(
    Offset(0.20f, 0.25f),
    Offset(0.80f, 0.20f),
    Offset(0.75f, 0.80f),
    Offset(0.25f, 0.75f),
)

private val MESH_SPEEDS = listOf(1f, -0.7f, 0.85f, -1.15f)

/** A continuous step: often enough that a blurred blob glides, rare enough to idle between. */
private const val CONTINUOUS_STEP_MS = 80L

/** This colour with each channel rounded to a [COLOR_STEPS]th. */
private fun Color.quantized(): Color {
    fun step(channel: Float) = (channel * COLOR_STEPS).toInt() / COLOR_STEPS
    return Color(red = step(red), green = step(green), blue = step(blue), alpha = alpha)
}

private const val COLOR_STEPS = 24f

private class LastLegacyAmbientColors(var colors: LegacyAmbientColors? = null)
private class LegacyAmbientColors(val slots: List<Color>, val base: Color)

private fun MeshPalette.tunedSlots(): List<Color> =
    (colors.ifEmpty { FallbackColors } + FallbackColors).take(4).map { it.tuned() }

private fun ambientColor(from: Color, to: Color?, e: Float): Color = when {
    to == null || e <= 0f -> from
    e >= 1f -> to
    else -> lerp(from, to, e)
}

/** A blob's opacity at its centre. */
private const val BLOB_ALPHA = 0.85f

/** The legibility scrim over the blobs; constant, so built once. */
private val MeshScrimBrush = Brush.verticalGradient(
    colors = listOf(
        Color.Black.copy(alpha = 0.10f),
        Color.Black.copy(alpha = 0.38f),
    ),
)

/** How long each palette in a [cyclingMeshPalette] is held. */
const val MESH_CYCLE_MILLIS = 3_600

/** LilyBloom Music's own colours, for the surfaces that have no artwork to take them from. */
val WelcomeMeshPalettes: List<MeshPalette> = listOf(
    MeshPalette(listOf(Color(0xFFFA2D48), Color(0xFF7B2FF7), Color(0xFFFF7A45), Color(0xFF2E1A8A))),
    MeshPalette(listOf(Color(0xFFFF4E8A), Color(0xFFFF9A3C), Color(0xFFE0245E), Color(0xFF6A1B9A))),
    MeshPalette(listOf(Color(0xFF1E88E5), Color(0xFF00BFA5), Color(0xFF5E35B1), Color(0xFF0D47A1))),
    MeshPalette(listOf(Color(0xFF00C853), Color(0xFF00B8D4), Color(0xFF7C4DFF), Color(0xFF1A237E))),
    MeshPalette(listOf(Color(0xFFD500F9), Color(0xFFFF4081), Color(0xFF651FFF), Color(0xFF4A148C))),
    MeshPalette(listOf(Color(0xFFFFB300), Color(0xFFFF5252), Color(0xFFF06292), Color(0xFF6D2E46))),
)

/** Steps through [palettes] for as long as the caller is composed. */
@Composable
fun cyclingMeshPalette(
    palettes: List<MeshPalette>,
    stepMillis: Int = MESH_CYCLE_MILLIS,
    running: Boolean = true,
): MeshPalette {
    val reduceAnimation by PlayerSettings.reduceAnimation.collectAsStateWithLifecycle()
    var step by remember { mutableIntStateOf(0) }
    LaunchedEffect(reduceAnimation, stepMillis, running) {
        if (reduceAnimation || !running) return@LaunchedEffect
        while (isActive) {
            delay(stepMillis.toLong())
            step++
        }
    }
    return palettes[step % palettes.size]
}

/** Loads the artwork with Coil (software bitmap. */
@Composable
fun rememberArtworkColors(imageUrl: String?, canvasFrame: ImageBitmap? = null): MeshPalette =
    rememberArtworkColors(imageUrl, canvasFrame, seed = null)

@Composable
internal fun rememberArtworkColors(
    imageUrl: String?, canvasFrame: ImageBitmap?, seed: MeshPalette?, clipKey: Any? = imageUrl,
): MeshPalette {
    val context = LocalPlatformContext.current
    var palette by remember(imageUrl, clipKey) { mutableStateOf(seed ?: MeshPalette(FallbackColors)) }

    LaunchedEffect(imageUrl, clipKey) {
        if (imageUrl == null || seed != null) return@LaunchedEffect
        val next = cachedArtworkPalette(imageUrl) ?: run {
            val bitmap = loadArtworkPaletteBitmap(context, imageUrl) ?: return@LaunchedEffect
            withContext(Dispatchers.Default) { MeshPalette(paletteOf(bitmap)) }
        }
        artworkPaletteCache[imageUrl] = next
        palette = next
    }

    LaunchedEffect(imageUrl, clipKey, canvasFrame) {
        val frame = canvasFrame ?: return@LaunchedEffect
        if (isLikelyBlackFrame(frame)) return@LaunchedEffect
        val colors = withContext(Dispatchers.Default) { paletteOf(frame) }
        palette = MeshPalette(colors)
    }
    return palette
}

private val artworkPaletteCache = object : LinkedHashMap<String, MeshPalette>(0, 0.75f, true) {
    override fun removeEldestEntry(eldest: Map.Entry<String, MeshPalette>) = size > 8
}

internal fun cachedArtworkPalette(imageUrl: String?): MeshPalette? = imageUrl?.let(artworkPaletteCache::get)

internal suspend fun prefetchArtworkPalette(context: PlatformContext, imageUrl: String): MeshPalette? {
    cachedArtworkPalette(imageUrl)?.let { return it }
    val bitmap = loadArtworkPaletteBitmap(context, imageUrl) ?: return null
    val palette = withContext(Dispatchers.Default) { MeshPalette(paletteOf(bitmap)) }
    artworkPaletteCache[imageUrl] = palette
    return palette
}

private suspend fun loadArtworkPaletteBitmap(context: PlatformContext, imageUrl: String): ImageBitmap? {
    val request = ImageRequest.Builder(context)
        .data(imageUrl)
        .size(128)
        .forPixelAccess()
        .build()
    val result = SingletonImageLoader.get(context).execute(request)
    return (result as? SuccessResult)?.image?.toImageBitmap()
}

/** How far the blobs travel in one settle. */
private const val DRIFT_RADIANS = (PI * 0.45f).toFloat()

/** The player's four mesh colours for [bitmap]. */
fun artworkMeshColors(bitmap: ImageBitmap): List<Color> = paletteOf(bitmap)

/** Four mesh colours drawn from the artwork. */
private fun paletteOf(bitmap: ImageBitmap): List<Color> {
    fun swatchesOf(clearFilters: Boolean): List<Color> =
        paletteSwatches(bitmap, 24, clearFilters)
            .sortedByDescending { it.population }
            .map { Color(it.rgb) }

    val found = swatchesOf(clearFilters = false).ifEmpty {
        swatchesOf(clearFilters = true)
    }

    val distinct = found.distinctEnough()
    return when {
        distinct.isEmpty() -> FallbackColors
        distinct.size >= 4 -> distinct.take(4)
        else -> distinct.expandedToFour()
    }
}

/** Drop near-duplicates, so the four blobs don't collapse into one wash. */
private fun List<Color>.distinctEnough(): List<Color> {
    val kept = mutableListOf<Color>()
    forEach { color -> if (kept.none { it.isCloseTo(color) }) kept += color }
    return kept
}

private fun Color.isCloseTo(other: Color): Boolean {
    val a = hsl()
    val b = other.hsl()
    val hueGap = abs(a[0] - b[0]).let { min(it, 360f - it) }
    return hueGap < 15f && abs(a[2] - b[2]) < 0.12f
}

/** Fill the empty slots off the art itself, fanning hue and lightness out. */
private fun List<Color>.expandedToFour(): List<Color> {
    val out = toMutableList()
    var step = 1
    while (out.size < 4) {
        out += this[(out.size - size) % size].shifted(24f * step, 0.12f * step)
        step++
    }
    return out
}

private fun Color.shifted(hue: Float, lightness: Float): Color {
    val hsl = hsl()
    hsl[0] = (hsl[0] + hue) % 360f
    hsl[2] = (hsl[2] + lightness).coerceIn(0.2f, 0.7f)
    return Color(ColorUtils.HSLToColor(hsl))
}

private fun Color.hsl(): FloatArray =
    FloatArray(3).also { ColorUtils.colorToHSL(toArgb(), it) }

/** Boost saturation and clamp lightness so any artwork yields a rich, non-muddy mesh. */
private fun Color.tuned(): Color {
    val hsl = FloatArray(3)
    ColorUtils.colorToHSL(toArgb(), hsl)
    hsl[1] = (hsl[1] * 1.35f).coerceAtMost(1f)
    hsl[2] = hsl[2].coerceIn(0.28f, 0.58f)
    return Color(ColorUtils.HSLToColor(hsl))
}

private fun Color.dimmed(): Color {
    val hsl = FloatArray(3)
    ColorUtils.colorToHSL(toArgb(), hsl)
    hsl[2] = 0.12f
    return Color(ColorUtils.HSLToColor(hsl))
}
