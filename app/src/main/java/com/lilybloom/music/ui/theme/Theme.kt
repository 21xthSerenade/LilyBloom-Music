package com.lilybloom.music.ui.theme

import android.app.Activity
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.material3.Typography
import androidx.compose.runtime.Composable
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.tween
import androidx.compose.animation.animateColorAsState
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.State
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.graphics.PointMode
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.draw.drawWithCache
import kotlinx.coroutines.delay
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.ui.Modifier
import androidx.compose.runtime.SideEffect
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.withTransform
import androidx.compose.ui.platform.LocalView
import androidx.core.view.WindowCompat
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp
import com.lilybloom.music.R
import com.lilybloom.music.data.settings.AppFont

// Apple Music's signature red. No longer the primary accent, but kept for the
// spots (Replay's rank badge) that want that specific red regardless of theme.
val AccentRed = Color(0xFFFA2D48)

val LilyTeal = Color(0xFF39C5BB)
val LilyPurple = Color(0xFF7C4DFF)
private val DarkColors = darkColorScheme(
    primary = Color.White,
    onPrimary = Color.Black,
    secondary = LilyTeal,
    tertiary = LilyPurple,
    background = Color.Black,
    onBackground = Color.White,
    surface = Color.Black,
    onSurface = Color.White,
    surfaceVariant = Color(0xFF1C1C1E),
    onSurfaceVariant = Color(0xFF8E8E93),
    outline = Color(0xFF2C2C2E),
)

private val LightColors = lightColorScheme(
    primary = Color(0xFF0B6B64),
    onPrimary = Color.White,
    secondary = LilyTeal,
    tertiary = LilyPurple,
    background = Color.White,
    onBackground = Color.Black,
    surface = Color.White,
    onSurface = Color.Black,
    surfaceVariant = Color(0xFFF2F2F7),
    onSurfaceVariant = Color(0xFF6E6E73),
    outline = Color(0xFFE5E5EA),
)

/**
 * SF Pro Display, the face Apple Music itself is set in, drawn one weight
 * lighter than it is asked for.
 *
 * Measured against Apple Music's own screens, every weight here came out a
 * cut heavier than the same text there: its titles are Semibold where these
 * asked for Bold, its metadata Medium where these asked for Semibold. The
 * shift is made once, in the family, so it reaches the type scale and every
 * weight set in place alike and keeps the steps between them: Heavy draws
 * Bold, Bold draws Semibold, Semibold draws Medium, Medium draws Regular.
 * Regular stays Regular — no lighter cut is bundled, and Apple's body text is
 * Regular too. A FontWeight in this app therefore names the step it sits at in
 * the scale, not the cut it draws.
 *
 * Compose synthesises nothing, so a weight outside these falls back to the
 * nearest one listed.
 */
val SFProDisplay = FontFamily(
    Font(R.font.sf_pro_display_regular, FontWeight.W400),
    Font(R.font.sf_pro_display_regular, FontWeight.W500),
    Font(R.font.sf_pro_display_medium, FontWeight.W600),
    Font(R.font.sf_pro_display_semibold, FontWeight.W700),
    Font(R.font.sf_pro_display_bold, FontWeight.W800),
)

/*
 * Letter spacing measured off Apple Music's own screens: the spacing the
 * bundled Display cut needs, at the weight it draws, to set a line to the
 * width Apple sets it. Apple sets text under 20pt in SF Pro Text, which is
 * spaced looser than Display, so the small sizes open up — about +0.25 to
 * +0.4 at 12 to 14 — and the spacing closes as the size grows, to just under
 * nothing for semibold titles at 18 to 24. The large titles had nothing to
 * measure against and follow the same trend.
 */
private val LilyBloomTypography = Typography(
    displayLarge = TextStyle(fontWeight = FontWeight.W800, fontSize = 34.sp, letterSpacing = (-0.5).sp),
    headlineLarge = TextStyle(fontWeight = FontWeight.W800, fontSize = 30.sp, letterSpacing = (-0.4).sp),
    headlineMedium = TextStyle(fontWeight = FontWeight.W700, fontSize = 22.sp, letterSpacing = (-0.25).sp),
    titleLarge = TextStyle(fontWeight = FontWeight.W700, fontSize = 20.sp, letterSpacing = (-0.2).sp),
    titleMedium = TextStyle(fontWeight = FontWeight.W600, fontSize = 16.sp, letterSpacing = 0.05.sp),
    bodyLarge = TextStyle(fontWeight = FontWeight.W400, fontSize = 16.sp, letterSpacing = 0.2.sp),
    bodyMedium = TextStyle(fontWeight = FontWeight.W400, fontSize = 14.sp, letterSpacing = 0.3.sp),
    labelMedium = TextStyle(fontWeight = FontWeight.W600, fontSize = 12.sp, letterSpacing = 0.25.sp),
    labelSmall = TextStyle(fontWeight = FontWeight.W600, fontSize = 11.sp, letterSpacing = 0.3.sp),
).withFamily(SFProDisplay)

/**
 * SF Pro Display as the app first shipped it, before [SFProDisplay] moved every
 * weight a cut lighter: each weight draws its own cut, Heavy included. Kept for
 * [AppFont.LEGACY].
 */
val SFProDisplayLegacy = FontFamily(
    Font(R.font.sf_pro_display_regular, FontWeight.W400),
    Font(R.font.sf_pro_display_medium, FontWeight.W500),
    Font(R.font.sf_pro_display_semibold, FontWeight.W600),
    Font(R.font.sf_pro_display_bold, FontWeight.W700),
    Font(R.font.sf_pro_display_heavy, FontWeight.W800),
)

// Heavy, tight typography — the original scale [AppFont.LEGACY] restores.
private val LegacyTypography = Typography(
    displayLarge = TextStyle(fontWeight = FontWeight.W800, fontSize = 34.sp, letterSpacing = (-0.8).sp),
    headlineLarge = TextStyle(fontWeight = FontWeight.W800, fontSize = 30.sp, letterSpacing = (-0.7).sp),
    headlineMedium = TextStyle(fontWeight = FontWeight.W700, fontSize = 22.sp, letterSpacing = (-0.4).sp),
    titleLarge = TextStyle(fontWeight = FontWeight.W700, fontSize = 20.sp, letterSpacing = (-0.3).sp),
    titleMedium = TextStyle(fontWeight = FontWeight.W600, fontSize = 16.sp, letterSpacing = (-0.2).sp),
    bodyLarge = TextStyle(fontWeight = FontWeight.W400, fontSize = 16.sp),
    bodyMedium = TextStyle(fontWeight = FontWeight.W400, fontSize = 14.sp),
    labelMedium = TextStyle(fontWeight = FontWeight.W600, fontSize = 12.sp),
    labelSmall = TextStyle(fontWeight = FontWeight.W600, fontSize = 11.sp),
).withFamily(SFProDisplayLegacy)

/** Applies [family] to every style in the scale, so nothing is left on Roboto. */
private fun Typography.withFamily(family: FontFamily) = Typography(
    displayLarge = displayLarge.copy(fontFamily = family),
    displayMedium = displayMedium.copy(fontFamily = family),
    displaySmall = displaySmall.copy(fontFamily = family),
    headlineLarge = headlineLarge.copy(fontFamily = family),
    headlineMedium = headlineMedium.copy(fontFamily = family),
    headlineSmall = headlineSmall.copy(fontFamily = family),
    titleLarge = titleLarge.copy(fontFamily = family),
    titleMedium = titleMedium.copy(fontFamily = family),
    titleSmall = titleSmall.copy(fontFamily = family),
    bodyLarge = bodyLarge.copy(fontFamily = family),
    bodyMedium = bodyMedium.copy(fontFamily = family),
    bodySmall = bodySmall.copy(fontFamily = family),
    labelLarge = labelLarge.copy(fontFamily = family),
    labelMedium = labelMedium.copy(fontFamily = family),
    labelSmall = labelSmall.copy(fontFamily = family),
)

@Composable
fun LilyBloomTheme(
    darkTheme: Boolean = isSystemInDarkTheme(),
    font: AppFont = AppFont.DEFAULT,
    content: @Composable () -> Unit,
) {
    MaterialTheme(
        colorScheme = if (darkTheme) DarkColors else LightColors,
        typography = when (font) {
            AppFont.DEFAULT -> LilyBloomTypography
            AppFont.LEGACY -> LegacyTypography
        },
        content = content,
    )
}

/**
 * Draws the status and navigation bar glyphs dark or light.
 *
 * `enableEdgeToEdge()` decides this from the *system* dark-mode setting, which
 * is the wrong input the moment the in-app theme disagrees with it: Light theme
 * on a phone in dark mode left white icons on a white bar, invisible. The bars
 * have to follow the content the app is actually painting. The player supplies
 * its own stable light-icon value and paints contrast behind it; every other
 * surface follows the theme. Hence a parameter rather than reading it here.
 */
@Composable
fun SystemBarIcons(dark: Boolean) {
    val view = LocalView.current
    if (view.isInEditMode) return
    val window = findWindow(view) ?: return
    SideEffect {
        WindowCompat.getInsetsController(window, view).apply {
            isAppearanceLightStatusBars = dark
            isAppearanceLightNavigationBars = dark
        }
    }
}



/**
 * The chrome backdrop's colours: brand teal [LilyTeal] (#39C5BB) into purple,
 * deep in dark theme and pastel in light. Shared by the animated backdrop
 * below and by the static floor the glass surfaces sample in MainActivity, so
 * the blur and the page behind it never disagree about the hue.
 */
fun lilyBackdropColors(darkTheme: Boolean): List<Color> =
    if (darkTheme) listOf(Color.Black, Color.Black) else listOf(Color.White, Color.White)

/**
 * Subtle drifting gradients over a plain base: AMOLED black in dark theme,
 * white in light. Only a few soft aurora blobs near the edges move, at low
 * alpha, so most of the page stays plain and content keeps its contrast.
 *
 * This layer is drawn inside the liquid-glass backdrop recording and the
 * haze source (see MainActivity), so every invalidation of it re-records
 * the whole page and re-runs every blur sampling it. It therefore never
 * asks for a frame it does not need:
 *
 * - The drift advances on a timer, one [DRIFT_STEPS]th of its cycle at a
 *   time, instead of an infinite transition. A transition holds the frame
 *   clock open at display refresh rate for as long as the page is up,
 *   even though the blobs move a pixel or so a second; the timer wakes
 *   the draw phase a few times a second and lets the phone idle between.
 * - The song-colour crossfade is read through a quantized state, so its
 *   four seconds invalidate the draw in colour steps the eye cannot tell
 *   apart on a blob this soft, not once per frame.
 * - [animated] off (reduce-animation, the player up, the app behind
 *   another) parks the drift where it is and snaps the colours, so a
 *   track change behind the player never redraws the covered page.
 * - The static grain is four cached point batches, not 900 rectangles
 *   re-issued on every redraw of the layer.
 */
@Composable
fun Modifier.lilyGradientBackground(
    darkTheme: Boolean,
    animated: Boolean = true,
    songColors: List<Color> = emptyList(),
): Modifier {
    // Aurora colours ease toward the playing song's artwork palette over
    // four seconds, quantized before anything reads them: the states are
    // read only inside the draw below, so a colour step invalidates draw,
    // never composition of the page.
    val blobColors: List<State<Color>> = DRIFT_PALETTE.indices.map { index ->
        val crossfade = animateColorAsState(
            targetValue = songColors.getOrNull(index % songColors.size.coerceAtLeast(1))
                ?: DRIFT_PALETTE[index],
            animationSpec = if (animated) tween(durationMillis = 4_000) else snap(),
            label = "lilyAuroraSongColor$index",
        )
        remember(crossfade) { derivedStateOf { crossfade.value.quantized() } }
    }
    val grain = remember { grainPoints() }
    // Where the drift sits in its cycle, 0..1, and which way it is
    // travelling. Held across [animated] toggles so the blobs resume
    // from where they parked instead of jumping back to a fixed pose.
    var drift by remember { mutableFloatStateOf(0.5f) }
    val driftDirection = remember { floatArrayOf(1f) }
    LaunchedEffect(animated) {
        if (!animated) return@LaunchedEffect
        while (true) {
            delay(DRIFT_STEP_MS)
            var next = drift + driftDirection[0] / DRIFT_STEPS
            if (next >= 1f) {
                next = 1f
                driftDirection[0] = -1f
            } else if (next <= 0f) {
                next = 0f
                driftDirection[0] = 1f
            }
            drift = next
        }
    }
    return this.drawWithCache {
        // Grain offsets in pixels for this size, bucketed by strength so
        // each bucket is one drawPoints call at one alpha. Rebuilt only
        // when the layer is resized.
        val grainBuckets = Array(GRAIN_ALPHA_STEPS) { mutableListOf<Offset>() }
        var g = 0
        while (g < grain.size) {
            val bucket = ((grain[g + 2] - 0.4f) / 0.6f * GRAIN_ALPHA_STEPS)
                .toInt().coerceIn(0, GRAIN_ALPHA_STEPS - 1)
            grainBuckets[bucket].add(Offset(grain[g] * size.width, grain[g + 1] * size.height))
            g += 3
        }
        // One cached unit radial brush per blob, keyed by its quantized
        // colour and the theme alpha. The drift moves centres a few
        // times a second and every move re-records the page; the brush
        // itself only changes on a colour step, so it is built then and
        // carried by the transform the rest of the time.
        val blobBrushes = arrayOfNulls<Brush>(DRIFT_BLOBS.size / 5)
        val blobBrushKeys = arrayOfNulls<Pair<Color, Float>>(DRIFT_BLOBS.size / 5)
        onDrawBehind {
            drawRect(if (darkTheme) Color.Black else Color.White)
            val baseAlpha = if (darkTheme) 0.26f else 0.22f
            val at = drift
            var i = 0
            while (i < DRIFT_BLOBS.size) {
                val angle = DRIFT_BLOBS[i + 3] + at * 6.28318f
                val center = Offset(
                    x = (DRIFT_BLOBS[i] + kotlin.math.cos(angle) * DRIFT_BLOBS[i + 4]) * size.width,
                    y = (DRIFT_BLOBS[i + 1] + kotlin.math.sin(angle) * DRIFT_BLOBS[i + 4]) * size.height,
                )
                val radius = DRIFT_BLOBS[i + 2] * size.minDimension
                val blob = i / 5
                val color = blobColors[blob % blobColors.size].value
                val key = color to baseAlpha
                val brush = if (blobBrushKeys[blob] == key) {
                    blobBrushes[blob]!!
                } else {
                    Brush.radialGradient(
                        colors = listOf(color.copy(alpha = baseAlpha), color.copy(alpha = 0f)),
                        center = Offset.Zero,
                        radius = 1f,
                    ).also {
                        blobBrushes[blob] = it
                        blobBrushKeys[blob] = key
                    }
                }
                withTransform({
                    translate(center.x, center.y)
                    scale(radius, radius, pivot = Offset.Zero)
                }) {
                    drawCircle(brush = brush, radius = 1f, center = Offset.Zero)
                }
                i += 5
            }
            // Very fine static grain over the plain base for depth.
            val grainColor = if (darkTheme) Color.White else Color.Black
            val grainAlpha = if (darkTheme) 0.045f else 0.035f
            for (bucket in grainBuckets.indices) {
                val strength = 0.4f + 0.6f * (bucket + 0.5f) / GRAIN_ALPHA_STEPS
                drawPoints(
                    points = grainBuckets[bucket],
                    pointMode = PointMode.Points,
                    color = grainColor.copy(alpha = grainAlpha * strength),
                    strokeWidth = 1.4f,
                    cap = StrokeCap.Square,
                )
            }
        }
    }
}

/**
 * This colour with each channel rounded to a [COLOR_STEPS]th, so a slow
 * crossfade read through it changes in steps instead of every frame. On
 * a blob drawn at a quarter alpha under a blur, a step is invisible.
 */
private fun Color.quantized(): Color {
    fun step(channel: Float) = (channel * COLOR_STEPS).toInt() / COLOR_STEPS
    return Color(red = step(red), green = step(green), blue = step(blue), alpha = alpha)
}

private const val COLOR_STEPS = 24f
private const val GRAIN_ALPHA_STEPS = 4

/** Deterministic fine-grain points: x, y, strength, all in 0..1. */
private fun grainPoints(): FloatArray {
    val count = 900
    val points = FloatArray(count * 3)
    var seed = 0x2545F491
    fun next(): Float {
        seed = seed * 1103515245 + 12345
        return ((seed ushr 16) and 0x7FFF) / 32768f
    }
    var i = 0
    while (i < points.size) {
        points[i] = next(); points[i + 1] = next(); points[i + 2] = 0.4f + next() * 0.6f
        i += 3
    }
    return points
}

/**
 * Drift steps per half cycle. The blobs travel at most a few pixels a
 * second, so a step every [DRIFT_STEP_MS] moves one by about a pixel —
 * under a gradient hundreds of pixels wide, indistinguishable from
 * continuous motion, at a fraction of the redraws. Each step re-records
 * the page into the glass backdrop, so the count is the cost.
 */
private const val DRIFT_STEPS = 96f
private const val DRIFT_STEP_MS = 375L

/**
 * A handful of large, soft aurora blobs anchored near the edges, so only
 * their faint tails drift across the plain base. Flattened x, y, radius
 * (fractions of the smaller dimension), phase, travel; hoisted so a draw
 * allocates nothing but the gradient brushes themselves.
 */
private val DRIFT_BLOBS = floatArrayOf(
    -0.08f, 0.04f, 0.62f, 0f, 0.035f,
    1.06f, 0.22f, 0.58f, 1.7f, 0.03f,
    0.96f, 0.86f, 0.66f, 3.1f, 0.035f,
    0.02f, 0.94f, 0.54f, 4.4f, 0.03f,
    0.52f, -0.14f, 0.48f, 2.3f, 0.025f,
)

private val DRIFT_PALETTE = arrayOf(
    LilyTeal, LilyPurple, Color(0xFFFF7AC6), LilyTeal, LilyPurple,
)

/** Plain AMOLED black / white backdrop with subtle drifting gradients. */
@Composable
fun LilyGradientBackground(
    darkTheme: Boolean,
    animated: Boolean = true,
    content: @Composable () -> Unit,
) {
    Box(
        modifier = Modifier
            .fillMaxSize()
            .lilyGradientBackground(darkTheme = darkTheme, animated = animated),
    ) { content() }
}
