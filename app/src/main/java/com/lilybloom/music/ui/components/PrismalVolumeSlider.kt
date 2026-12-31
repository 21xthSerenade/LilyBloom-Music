package com.lilybloom.music.ui.components

import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import com.lilybloom.music.ui.player.VolumeGlassSliderRenderer

/** Prismal volume slider for the player surfaces; the thumb refracts its own track. */
val prismalVolumeSliderRenderer: VolumeGlassSliderRenderer =
    { value, onValueChange, onValueChangeFinished, accentColor, trackColor, modifier ->
        val backdrop = com.styropyr0.prismal.sources.emptyGlassSource()
        var localValue by remember(value) { mutableFloatStateOf(value) }
        com.styropyr0.prismal.components.PrismalGlassSlider(
            value = { localValue },
            onValueChange = { localValue = it; onValueChange(it) },
            valueRange = 0f..1f,
            visibilityThreshold = 0.001f,
            chromaticAberration = 1.5f,
            onValueChangeFinished = onValueChangeFinished,
            backdrop = backdrop,
            accentColor = accentColor,
            trackColor = trackColor,
            modifier = modifier,
        )
    }
