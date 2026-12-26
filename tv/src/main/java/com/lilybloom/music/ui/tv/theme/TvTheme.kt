package com.lilybloom.music.ui.tv.theme

import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.ReadOnlyComposable
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color

@Immutable
data class TvColorPalette(
    // Accents
    val accentRed: Color,
    val accentRedGlow: Color,
    val accentPink: Color,
    val accentPurple: Color,
    val accentBlue: Color,

    // Canvas & surfaces
    val background: Color,
    val backgroundElevated: Color,
    val surface: Color,
    val surfaceVariant: Color,
    val surfaceFocused: Color,
    val surfaceSelected: Color,

    // Text hierarchy
    val textPrimary: Color,
    val textSecondary: Color,
    val textMuted: Color,

    // Borders & focus
    val borderSubtle: Color,
    val borderFocused: Color,
    val borderFocusedWhite: Color,

    // Overlays & scrims
    val scrimDark: Color,
    val glassOverlay: Color,
    val glassOverlayFocused: Color,

    // Background gradient
    val backgroundGradient: Brush,

    // Whether this is a dark palette
    val isDark: Boolean,

    val canvasTop: Color = Color(0xFF26272C),
    val canvasBottom: Color = Color(0xFF101012),
    val tintsCanvas: Boolean = true,
)

val TvDarkPalette = TvColorPalette(
    accentRed = Color(0xFFFFFFFF),
    accentRedGlow = Color(0x66FFFFFF),
    accentPink = Color(0xFFE5E5EA),
    accentPurple = Color(0xFFD1D1D6),
    accentBlue = Color(0xFF0A84FF),

    background = Color(0xFF08080B),
    backgroundElevated = Color(0xFF101015),
    surface = Color(0xFF17171E),
    surfaceVariant = Color(0xFF22222C),
    surfaceFocused = Color(0xFF323242),
    surfaceSelected = Color(0xFF38151D),

    textPrimary = Color(0xFFFFFFFF),
    textSecondary = Color(0xFFA0A0AB),
    textMuted = Color(0xFF6E6E7A),

    borderSubtle = Color(0xFF282834),
    borderFocused = Color(0xFFFFFFFF),
    borderFocusedWhite = Color(0xFFFFFFFF),

    scrimDark = Color(0xCC000000),
    glassOverlay = Color(0x3320202E),
    glassOverlayFocused = Color(0x44FFFFFF),

    backgroundGradient = Brush.verticalGradient(
        colors = listOf(
            Color(0xFF150D18),
            Color(0xFF0A090D),
            Color(0xFF050507),
        ),
    ),

    isDark = true,
)

val TvOledPalette = TvColorPalette(
    accentRed = Color(0xFFFFFFFF),
    accentRedGlow = Color(0x66FFFFFF),
    accentPink = Color(0xFFE5E5EA),
    accentPurple = Color(0xFFD1D1D6),
    accentBlue = Color(0xFF0A84FF),

    background = Color(0xFF000000),
    backgroundElevated = Color(0xFF080808),
    surface = Color(0xFF0E0E0E),
    surfaceVariant = Color(0xFF161616),
    surfaceFocused = Color(0xFF282828),
    surfaceSelected = Color(0xFF202020),

    textPrimary = Color(0xFFFFFFFF),
    textSecondary = Color(0xFFA5A5B0),
    textMuted = Color(0xFF666670),

    borderSubtle = Color(0xFF1A1A1A),
    borderFocused = Color(0xFFFFFFFF),
    borderFocusedWhite = Color(0xFFFFFFFF),

    scrimDark = Color(0xFA000000),
    glassOverlay = Color(0x22000000),
    glassOverlayFocused = Color(0x44FFFFFF),

    backgroundGradient = Brush.verticalGradient(
        colors = listOf(
            Color(0xFF000000),
            Color(0xFF000000),
            Color(0xFF000000),
        ),
    ),

    isDark = true,
    canvasTop = Color(0xFF000000),
    canvasBottom = Color(0xFF000000),
    tintsCanvas = false,
)

val TvMidnightPalette = TvColorPalette(
    accentRed = Color(0xFF0A84FF),
    accentRedGlow = Color(0x660A84FF),
    accentPink = Color(0xFF5E5CE6),
    accentPurple = Color(0xFFBF5AF2),
    accentBlue = Color(0xFF64D2FF),

    background = Color(0xFF070B14),
    backgroundElevated = Color(0xFF0D1424),
    surface = Color(0xFF121B30),
    surfaceVariant = Color(0xFF1B2844),
    surfaceFocused = Color(0xFF283B64),
    surfaceSelected = Color(0xFF172B4D),

    textPrimary = Color(0xFFFFFFFF),
    textSecondary = Color(0xFFA0B0CB),
    textMuted = Color(0xFF657595),

    borderSubtle = Color(0xFF1E2E50),
    borderFocused = Color(0xFFFFFFFF),
    borderFocusedWhite = Color(0xFFFFFFFF),

    scrimDark = Color(0xCC000000),
    glassOverlay = Color(0x33121B30),
    glassOverlayFocused = Color(0x44FFFFFF),

    backgroundGradient = Brush.verticalGradient(
        colors = listOf(
            Color(0xFF0D162B),
            Color(0xFF080D1A),
            Color(0xFF050810),
        ),
    ),

    isDark = true,
    canvasTop = Color(0xFF18213A),
    canvasBottom = Color(0xFF070A12),
)



val LocalTvColors = compositionLocalOf { TvDarkPalette }

object TvColors {
    val AccentRed: Color
        @Composable
        @ReadOnlyComposable
        get() = LocalTvColors.current.accentRed

    val AccentRedGlow: Color
        @Composable
        @ReadOnlyComposable
        get() = LocalTvColors.current.accentRedGlow

    val AccentPink: Color
        @Composable
        @ReadOnlyComposable
        get() = LocalTvColors.current.accentPink

    val AccentPurple: Color
        @Composable
        @ReadOnlyComposable
        get() = LocalTvColors.current.accentPurple

    val AccentBlue: Color
        @Composable
        @ReadOnlyComposable
        get() = LocalTvColors.current.accentBlue

    val Background: Color
        @Composable
        @ReadOnlyComposable
        get() = LocalTvColors.current.background

    val BackgroundElevated: Color
        @Composable
        @ReadOnlyComposable
        get() = LocalTvColors.current.backgroundElevated

    val Surface: Color
        @Composable
        @ReadOnlyComposable
        get() = LocalTvColors.current.surface

    val SurfaceVariant: Color
        @Composable
        @ReadOnlyComposable
        get() = LocalTvColors.current.surfaceVariant

    val SurfaceFocused: Color
        @Composable
        @ReadOnlyComposable
        get() = LocalTvColors.current.surfaceFocused

    val SurfaceSelected: Color
        @Composable
        @ReadOnlyComposable
        get() = LocalTvColors.current.surfaceSelected

    val TextPrimary: Color
        @Composable
        @ReadOnlyComposable
        get() = LocalTvColors.current.textPrimary

    val TextSecondary: Color
        @Composable
        @ReadOnlyComposable
        get() = LocalTvColors.current.textSecondary

    val TextMuted: Color
        @Composable
        @ReadOnlyComposable
        get() = LocalTvColors.current.textMuted

    val BorderSubtle: Color
        @Composable
        @ReadOnlyComposable
        get() = LocalTvColors.current.borderSubtle

    val BorderFocused: Color
        @Composable
        @ReadOnlyComposable
        get() = LocalTvColors.current.borderFocused

    val BorderFocusedWhite: Color
        @Composable
        @ReadOnlyComposable
        get() = LocalTvColors.current.borderFocusedWhite

    val ScrimDark: Color
        @Composable
        @ReadOnlyComposable
        get() = LocalTvColors.current.scrimDark

    val GlassOverlay: Color
        @Composable
        @ReadOnlyComposable
        get() = LocalTvColors.current.glassOverlay

    val GlassOverlayFocused: Color
        @Composable
        @ReadOnlyComposable
        get() = LocalTvColors.current.glassOverlayFocused

    val BackgroundGradient: Brush
        @Composable
        @ReadOnlyComposable
        get() = LocalTvColors.current.backgroundGradient
}

object TvThemeColors {
    val current: TvColorPalette
        @Composable
        @ReadOnlyComposable
        get() = LocalTvColors.current
}
