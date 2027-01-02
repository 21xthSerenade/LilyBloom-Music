package com.lilybloom.music.ui.tv.theme

import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.tv.material3.MaterialTheme
import androidx.tv.material3.Typography
import androidx.tv.material3.darkColorScheme
import com.lilybloom.music.R
import com.lilybloom.music.data.settings.TvSettings

val TvSFProDisplay = FontFamily(
    Font(R.font.sf_pro_display_regular, FontWeight.W400),
    Font(R.font.sf_pro_display_medium, FontWeight.W500),
    Font(R.font.sf_pro_display_semibold, FontWeight.W600),
    Font(R.font.sf_pro_display_bold, FontWeight.W700),
    Font(R.font.sf_pro_display_heavy, FontWeight.W800),
)

val TvGoogleSans = FontFamily(
    Font(R.font.google_sans_regular, FontWeight.W400),
    Font(R.font.google_sans_medium, FontWeight.W500),
    Font(R.font.google_sans_bold, FontWeight.W700),
)

val TvMinecraft = FontFamily(
    Font(R.font.minecraft, FontWeight.W400),
    Font(R.font.minecraft_bold, FontWeight.W700),
)

fun createTvTypography(palette: TvColorPalette): Typography = Typography(
    displayLarge = TextStyle(
        fontFamily = TvSFProDisplay,
        fontWeight = FontWeight.W800,
        fontSize = 37.sp,
        lineHeight = 44.sp,
        letterSpacing = (-0.7).sp,
        color = palette.textPrimary,
    ),
    displayMedium = TextStyle(
        fontFamily = TvSFProDisplay,
        fontWeight = FontWeight.W800,
        fontSize = 31.sp,
        lineHeight = 37.sp,
        letterSpacing = (-0.5).sp,
        color = palette.textPrimary,
    ),
    displaySmall = TextStyle(
        fontFamily = TvSFProDisplay,
        fontWeight = FontWeight.W700,
        fontSize = 24.sp,
        lineHeight = 31.sp,
        letterSpacing = (-0.3).sp,
        color = palette.textPrimary,
    ),
    headlineLarge = TextStyle(
        fontFamily = TvSFProDisplay,
        fontWeight = FontWeight.W700,
        fontSize = 20.sp,
        lineHeight = 27.sp,
        color = palette.textPrimary,
    ),
    headlineMedium = TextStyle(
        fontFamily = TvSFProDisplay,
        fontWeight = FontWeight.W700,
        fontSize = 17.sp,
        lineHeight = 24.sp,
        color = palette.textPrimary,
    ),
    headlineSmall = TextStyle(
        fontFamily = TvSFProDisplay,
        fontWeight = FontWeight.W600,
        fontSize = 15.sp,
        lineHeight = 20.sp,
        color = palette.textPrimary,
    ),
    titleLarge = TextStyle(
        fontFamily = TvSFProDisplay,
        fontWeight = FontWeight.W600,
        fontSize = 15.sp,
        lineHeight = 20.sp,
        color = palette.textPrimary,
    ),
    titleMedium = TextStyle(
        fontFamily = TvSFProDisplay,
        fontWeight = FontWeight.W600,
        fontSize = 14.sp,
        lineHeight = 19.sp,
        color = palette.textPrimary,
    ),
    titleSmall = TextStyle(
        fontFamily = TvSFProDisplay,
        fontWeight = FontWeight.W500,
        fontSize = 12.sp,
        lineHeight = 17.sp,
        color = palette.textSecondary,
    ),
    bodyLarge = TextStyle(
        fontFamily = TvSFProDisplay,
        fontWeight = FontWeight.W400,
        fontSize = 14.sp,
        lineHeight = 20.sp,
        color = palette.textPrimary,
    ),
    bodyMedium = TextStyle(
        fontFamily = TvSFProDisplay,
        fontWeight = FontWeight.W400,
        fontSize = 12.sp,
        lineHeight = 17.sp,
        color = palette.textSecondary,
    ),
    bodySmall = TextStyle(
        fontFamily = TvSFProDisplay,
        fontWeight = FontWeight.W400,
        fontSize = 11.sp,
        lineHeight = 14.sp,
        color = palette.textMuted,
    ),
    labelLarge = TextStyle(
        fontFamily = TvSFProDisplay,
        fontWeight = FontWeight.W600,
        fontSize = 13.sp,
        lineHeight = 17.sp,
        color = palette.textPrimary,
    ),
    labelMedium = TextStyle(
        fontFamily = TvSFProDisplay,
        fontWeight = FontWeight.W600,
        fontSize = 11.sp,
        lineHeight = 15.sp,
        color = palette.textSecondary,
    ),
    labelSmall = TextStyle(
        fontFamily = TvSFProDisplay,
        fontWeight = FontWeight.W600,
        fontSize = 11.sp,
        lineHeight = 14.sp,
        color = palette.textMuted,
    ),
)

object TvDimensions {
    val SafeMarginHorizontal = 38.dp
    val SafeMarginVertical = 22.dp
    val CardSpacing = 16.dp
    val ShelfSpacing = 24.dp
    val TopNavBarHeight = 51.dp

    /** Where scrolling content starts so its first row clears the floating tab bar. */
    val ContentTop = 69.dp

    val NavigationRailWidth = 61.dp
    val NavigationRailExpandedWidth = 176.dp
}

/** tvOS "materials" on a dark canvas. */
object TvGlass {
    /** Resting fill for buttons, rows, the tab bar's capsule. */
    val Fill = Color.White.copy(alpha = 0.10f)
    /** Resting fill for a primary button, a touch brighter than [Fill]. */
    val FillStrong = Color.White.copy(alpha = 0.18f)
    /** The selected-but-unfocused tab or segment. */
    val FillSelected = Color.White.copy(alpha = 0.28f)
    /** The tab bar's own capsule. */
    val Bar = Color.White.copy(alpha = 0.08f)
    /** Placeholder behind artwork that hasn't loaded. */
    val Placeholder = Color(0xFF2E2F33)
    val Hairline = Color.White.copy(alpha = 0.10f)

    /** The focused platter: tvOS inverts a focused control to white. */
    val Platter = Color.White
    val OnPlatter = Color(0xFF0C0C0E)
    val OnPlatterSecondary = Color(0xFF0C0C0E).copy(alpha = 0.60f)

    val TextPrimary = Color.White
    val TextSecondary = Color.White.copy(alpha = 0.60f)
    val TextTertiary = Color.White.copy(alpha = 0.38f)

    /** Apple Music red, kept for the few places that mean "music": playing, liked. */
    val AppleRed = Color(0xFFFA2D48)
    val Destructive = Color(0xFFFF453A)
}

/** The 10-foot type ramp, in the dp space of a 1080p panel (960 × 540 dp). */
object TvType {
    val LargeTitle = TextStyle(fontFamily = TvSFProDisplay, fontWeight = FontWeight.W700, fontSize = 29.sp, lineHeight = 34.sp, letterSpacing = (-0.3).sp)
    val Title = TextStyle(fontFamily = TvSFProDisplay, fontWeight = FontWeight.W700, fontSize = 22.sp, lineHeight = 27.sp, letterSpacing = (-0.3).sp)
    val Headline = TextStyle(fontFamily = TvSFProDisplay, fontWeight = FontWeight.W600, fontSize = 16.sp, lineHeight = 20.sp)
    val Body = TextStyle(fontFamily = TvSFProDisplay, fontWeight = FontWeight.W500, fontSize = 14.sp, lineHeight = 18.sp)
    val Callout = TextStyle(fontFamily = TvSFProDisplay, fontWeight = FontWeight.W400, fontSize = 13.sp, lineHeight = 18.sp)
    val CardTitle = TextStyle(fontFamily = TvSFProDisplay, fontWeight = FontWeight.W500, fontSize = 12.sp, lineHeight = 15.sp)
    val Caption = TextStyle(fontFamily = TvSFProDisplay, fontWeight = FontWeight.W400, fontSize = 11.sp, lineHeight = 14.sp)
    val Tab = TextStyle(fontFamily = TvSFProDisplay, fontWeight = FontWeight.W600, fontSize = 13.sp, lineHeight = 17.sp)
}

val LocalTvFontFamily = compositionLocalOf { TvSFProDisplay }

@Composable
fun LilyBloomTvTheme(
    content: @Composable () -> Unit,
) {
    val tvThemeId by TvSettings.tvTheme.collectAsState()
    val tvUiScale by TvSettings.tvUiScale.collectAsState()

    val palette = when (tvThemeId.lowercase()) {
        "pure_black", "oled", "pure_black_oled" -> TvOledPalette
        "midnight" -> TvMidnightPalette
        else -> TvDarkPalette
    }

    val colorScheme = darkColorScheme(
        primary = palette.accentRed,
        onPrimary = Color.Black,
        primaryContainer = palette.surfaceVariant,
        onPrimaryContainer = palette.textPrimary,
        secondary = palette.accentPink,
        onSecondary = Color.Black,
        background = palette.background,
        onBackground = palette.textPrimary,
        surface = palette.surface,
        onSurface = palette.textPrimary,
        surfaceVariant = palette.surfaceVariant,
        onSurfaceVariant = palette.textSecondary,
        border = palette.borderSubtle,
    )

    val typography = remember(palette) {
        createTvTypography(palette)
    }

    val baseDensity = LocalDensity.current
    val scaledDensity = remember(baseDensity, tvUiScale) {
        Density(density = baseDensity.density * tvUiScale, fontScale = baseDensity.fontScale * tvUiScale)
    }

    CompositionLocalProvider(
        LocalTvColors provides palette,
        LocalTvFontFamily provides TvSFProDisplay,
        LocalDensity provides scaledDensity,
    ) {
        MaterialTheme(
            colorScheme = colorScheme,
            typography = typography,
            content = content,
        )
    }
}
