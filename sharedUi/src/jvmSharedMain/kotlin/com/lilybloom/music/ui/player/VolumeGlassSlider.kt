package com.lilybloom.music.ui.player

import androidx.compose.runtime.Composable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color

/** Host-provided Prismal volume slider; null keeps the plain thin slider. */
typealias VolumeGlassSliderRenderer = @Composable (
    value: Float,
    onValueChange: (Float) -> Unit,
    onValueChangeFinished: (() -> Unit)?,
    accentColor: Color,
    trackColor: Color,
    vibrantTrack: Boolean,
    modifier: Modifier,
    showIdleThumb: Boolean = true,
) -> Unit

val LocalVolumeGlassSliderRenderer =
    staticCompositionLocalOf<VolumeGlassSliderRenderer?> { null }

/** Host-provided Prismal slider for the sound and lyric sheet; null keeps ThinSlider. */
typealias SheetGlassSliderRenderer = @Composable (
    value: Float,
    onValueChange: (Float) -> Unit,
    accentColor: Color,
    modifier: Modifier,
) -> Unit

val LocalSheetGlassSliderRenderer =
    staticCompositionLocalOf<SheetGlassSliderRenderer?> { null }
