package com.lilybloom.music.ui.components

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import com.lilybloom.music.ui.player.SheetGlassSliderRenderer
import com.lilybloom.music.ui.player.VolumeGlassSliderRenderer
import com.lilybloom.music.ui.player.vibrantChrome

/** Prismal volume slider; the empty track colour-dodges into the artwork. */
val prismalVolumeSliderRenderer: VolumeGlassSliderRenderer =
    { value, onValueChange, onValueChangeFinished, accentColor, trackColor, vibrantTrack, modifier, showIdleThumb ->
        val backdrop = com.styropyr0.prismal.sources.emptyGlassSource()
        var localValue by remember { mutableFloatStateOf(value) }
        androidx.compose.runtime.LaunchedEffect(value) {
            if (localValue != value) localValue = value
        }
        Box(modifier, contentAlignment = Alignment.Center) {
            if (vibrantTrack) {
                Canvas(Modifier.fillMaxWidth().height(6.dp).vibrantChrome(true)) {
                    drawRoundRect(
                        color = trackColor,
                        size = size,
                        cornerRadius = CornerRadius(size.height / 2f),
                    )
                }
            }
            com.styropyr0.prismal.components.PrismalGlassSlider(
                value = { localValue },
                onValueChange = { localValue = it; onValueChange(it) },
                valueRange = 0f..1f,
                visibilityThreshold = 0.001f,
                chromaticAberration = 1.5f,
                showIdleThumb = showIdleThumb,
                onValueChangeFinished = onValueChangeFinished,
                backdrop = backdrop,
                accentColor = accentColor,
                trackColor = if (vibrantTrack) Color.Transparent else trackColor,
                modifier = Modifier.fillMaxWidth(),
            )
        }
    }

/** Prismal slider for the sound and lyric sheet: speed, pitch, lyric offset. */
val prismalSheetSliderRenderer: SheetGlassSliderRenderer =
    { value, onValueChange, accentColor, modifier ->
        val backdrop = com.styropyr0.prismal.sources.emptyGlassSource()
        var localValue by remember { mutableFloatStateOf(value) }
        androidx.compose.runtime.LaunchedEffect(value) {
            if (localValue != value) localValue = value
        }
        com.styropyr0.prismal.components.PrismalGlassSlider(
            value = { localValue },
            onValueChange = { localValue = it; onValueChange(it) },
            valueRange = 0f..1f,
            visibilityThreshold = 0.001f,
            chromaticAberration = 1.5f,
            backdrop = backdrop,
            accentColor = accentColor,
            trackColor = Color.White.copy(alpha = 0.25f),
            modifier = modifier,
        )
    }
