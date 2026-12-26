package com.lilybloom.music.ui.player

import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import coil3.compose.LocalPlatformContext
import com.lilybloom.music.ui.graphics.forPixelAccess
import com.lilybloom.music.ui.graphics.paletteSwatches
import com.lilybloom.music.ui.graphics.toImageBitmap
import androidx.compose.ui.unit.dp
import com.lilybloom.music.ui.graphics.ColorUtils
import coil3.SingletonImageLoader
import coil3.PlatformContext
import coil3.request.ImageRequest
import coil3.request.SuccessResult
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlin.math.abs
import kotlin.math.min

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
internal fun Color.tuned(): Color {
    val hsl = FloatArray(3)
    ColorUtils.colorToHSL(toArgb(), hsl)
    hsl[1] = (hsl[1] * 1.35f).coerceAtMost(1f)
    hsl[2] = hsl[2].coerceIn(0.28f, 0.58f)
    return Color(ColorUtils.HSLToColor(hsl))
}

internal fun Color.dimmed(): Color {
    val hsl = FloatArray(3)
    ColorUtils.colorToHSL(toArgb(), hsl)
    hsl[2] = 0.12f
    return Color(ColorUtils.HSLToColor(hsl))
}
