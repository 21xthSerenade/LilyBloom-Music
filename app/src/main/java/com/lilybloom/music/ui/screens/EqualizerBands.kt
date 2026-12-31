package com.lilybloom.music.ui.screens

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.foundation.layout.Box
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.positionChanged
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.lilybloom.music.playback.EqLayout
import com.lilybloom.music.ui.player.drawPlainSliderKnob
import androidx.compose.ui.graphics.luminance
import com.lilybloom.music.ui.haptics.Haptic
import com.lilybloom.music.ui.haptics.rememberHaptics
import java.util.Locale
import kotlin.math.abs
import kotlin.math.roundToInt

/** Seven vertical faders, drawn. */
@Composable
internal fun BandSliders(
    bands: List<Float>,
    enabled: Boolean,
    onChange: (List<Float>) -> Unit,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = ROW_INSET - 4.dp, vertical = 14.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
    ) {
        EqLayout.MANUAL_BANDS_HZ.forEachIndexed { index, hz ->
            val value = bands.getOrElse(index) { 0f }
            Column(
                modifier = Modifier.weight(1f),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                Text(
                    text = formatGain(value),
                    style = MaterialTheme.typography.labelSmall,
                    color = if (abs(value) < 0.05f) {
                        MaterialTheme.colorScheme.onSurfaceVariant
                    } else {
                        MaterialTheme.colorScheme.onBackground
                    },
                    maxLines = 1,
                )
                Spacer(Modifier.height(8.dp))
                BandFader(
                    enabled = enabled,
                    value = value,
                    onChange = { updated ->
                        onChange(bands.toMutableList().also { it[index] = updated })
                    },
                )
                Spacer(Modifier.height(8.dp))
                Text(
                    text = formatFrequency(hz),
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    textAlign = TextAlign.Center,
                    maxLines = 1,
                )
            }
        }
    }
}

@Composable
private fun BandFader(
    value: Float,
    enabled: Boolean,
    onChange: (Float) -> Unit,
) {
    val haptics = rememberHaptics()
    val range = EqLayout.MANUAL_RANGE_DB
    val latest by rememberUpdatedState(value)
    // Prismal has no vertical slider; the horizontal one is rotated into the
    // fader slot, so the thumb is glass and drag runs bottom to top.
    Box(
        modifier = Modifier.width(FADER_WIDTH).height(FADER_HEIGHT),
        contentAlignment = Alignment.Center,
    ) {
        com.lilybloom.music.ui.components.LiquidBubbleSlider(
            value = value,
            onValueChange = { raw ->
                val snapped = snapGain(raw, range)
                if (abs(snapped - latest) > 0.001f) {
                    haptics.play(Haptic.Tick)
                    onChange(snapped)
                }
            },
            valueRange = -range..range,
            zeroValue = 0f,
            enabled = enabled,
            fillColor = Color(0xFF34C759),
            prismal = true,
            modifier = Modifier
                .width(FADER_HEIGHT)
                .graphicsLayer { rotationZ = -90f },
        )
    }
}

/** Half-decibel steps, with a wider one at zero. */
private fun snapGain(raw: Float, range: Float): Float {
    if (abs(raw) < ZERO_DETENT_DB) return 0f
    return ((raw * 2f).roundToInt() / 2f).coerceIn(-range, range)
}

private fun formatGain(value: Float): String = when {
    abs(value) < 0.05f -> "0"
    value > 0 -> "+" + trimGain(value)
    else -> trimGain(value)
}

/** "+6" rather than "+6.0", but "+6.5" when the half matters. */
private fun trimGain(value: Float): String =
    if (abs(value - value.roundToInt()) < 0.05f) {
        value.roundToInt().toString()
    } else {
        String.format(Locale.getDefault(), "%.1f", value)
    }

/** "60", "2.5k", "14k" — the labels a hardware equaliser prints. */
private fun formatFrequency(hz: Float): String = when {
    hz < 1_000f -> hz.roundToInt().toString()
    hz % 1_000f == 0f -> "${(hz / 1_000f).roundToInt()}k"
    else -> String.format(Locale.getDefault(), "%.1fk", hz / 1_000f)
}

/** "+10%", "0%", "-10%": the sign is the direction, so zero wears none. */
internal fun signedPercent(percent: Int): String = when {
    percent > 0 -> "+$percent%"
    percent < 0 -> "$percent%"
    else -> "0%"
}

/** A knob's 0..1 travel as a whole percent around centre. */
internal fun percentAt(fraction: Float): Int =
    ((fraction.coerceIn(0f, 1f) * 2f - 1f) * EqLayout.TONE_PERCENT_RANGE).roundToInt()
