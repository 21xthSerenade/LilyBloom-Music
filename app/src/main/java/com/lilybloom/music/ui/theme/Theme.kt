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
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.animation.animateColorAsState
import androidx.compose.runtime.State
import androidx.compose.ui.geometry.Size
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.ui.Modifier
import androidx.compose.runtime.SideEffect
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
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
 * The shift is read inside [drawBehind], never in composition: a slow
 * reverse drift invalidates only the draw phase, so the page above it does
 * not recompose per frame. [animated] off (reduce-animation) parks the
 * blobs mid-drift instead of removing them.
 */
@Composable
fun Modifier.lilyGradientBackground(
    darkTheme: Boolean,
    animated: Boolean = true,
    songColors: List<Color> = emptyList(),
): Modifier {
    // Aurora colours ease toward the playing song's artwork palette over
    // four seconds. The states are read only inside drawBehind below, so
    // the crossfade invalidates draw, never composition of the page.
    val blobColors: List<State<Color>> = DRIFT_PALETTE.indices.map { index ->
        animateColorAsState(
            targetValue = songColors.getOrNull(index % songColors.size.coerceAtLeast(1))
                ?: DRIFT_PALETTE[index],
            animationSpec = tween(durationMillis = 4_000),
            label = "lilyAuroraSongColor$index",
        )
    }
    val grain = remember { grainPoints() }
    val transition = rememberInfiniteTransition(label = "lilyDrift")
    val shift = transition.animateFloat(
        initialValue = 0f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 36_000),
            repeatMode = RepeatMode.Reverse,
        ),
        label = "lilyDriftShift",
    )
    // Quantized drift: the blobs travel so slowly that 240 steps over the
    // whole cycle is indistinguishable from continuous motion, but the draw
    // phase (and, under liquid glass, the whole-page backdrop recording it
    // sits inside) only invalidates when the step changes, not every frame.
    val drift by remember(animated) {
        derivedStateOf {
            if (animated) (shift.value * DRIFT_STEPS).toInt() / DRIFT_STEPS else 0.5f
        }
    }
    return this.drawBehind {
        drawRect(if (darkTheme) Color.Black else Color.White)
        val baseAlpha = if (darkTheme) 0.26f else 0.22f
        var i = 0
        while (i < DRIFT_BLOBS.size) {
            val angle = DRIFT_BLOBS[i + 3] + drift * 6.28318f
            val center = Offset(
                x = (DRIFT_BLOBS[i] + kotlin.math.cos(angle) * DRIFT_BLOBS[i + 4]) * size.width,
                y = (DRIFT_BLOBS[i + 1] + kotlin.math.sin(angle) * DRIFT_BLOBS[i + 4]) * size.height,
            )
            val radius = DRIFT_BLOBS[i + 2] * size.minDimension
            val color = blobColors[(i / 5) % blobColors.size].value
            drawCircle(
                brush = Brush.radialGradient(
                    colors = listOf(color.copy(alpha = baseAlpha), color.copy(alpha = 0f)),
                    center = center,
                    radius = radius,
                ),
                radius = radius,
                center = center,
            )
            i += 5
        }
        // Very fine static grain over the plain base for depth. Fixed
        // points, drawn at low alpha; no vignette, no per-frame cost beyond
        // the quantized drift steps that already redraw this layer.
        val grainColor = if (darkTheme) Color.White else Color.Black
        val grainAlpha = if (darkTheme) 0.045f else 0.035f
        var g = 0
        while (g < grain.size) {
            drawRect(
                color = grainColor.copy(alpha = grainAlpha * grain[g + 2]),
                topLeft = Offset(grain[g] * size.width, grain[g + 1] * size.height),
                size = Size(1.4f, 1.4f),
            )
            g += 3
        }
    }
}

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

private const val DRIFT_STEPS = 240f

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
