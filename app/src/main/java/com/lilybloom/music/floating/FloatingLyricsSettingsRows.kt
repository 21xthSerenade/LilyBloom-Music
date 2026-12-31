package com.lilybloom.music.floating

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.lilybloom.music.R
import com.lilybloom.music.data.lyrics.LyricMotionStyle
import com.lilybloom.music.ui.components.LiquidBubbleSlider
import kotlin.math.roundToInt

internal const val WIDE_WIDTH_DP = 400

@Composable
internal fun FloatingChoiceRow(
    label: String,
    selected: Boolean,
    onClick: () -> Unit,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(start = 20.dp, end = 20.dp, bottom = 6.dp)
            .clip(RoundedCornerShape(14.dp))
            .background(
                if (selected) {
                    MaterialTheme.colorScheme.onBackground.copy(alpha = 0.10f)
                } else {
                    MaterialTheme.colorScheme.onBackground.copy(alpha = 0.04f)
                },
            )
            .clickable { onClick() }
            .padding(horizontal = 14.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.bodyLarge,
            fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal,
            color = MaterialTheme.colorScheme.onBackground,
            modifier = Modifier.weight(1f),
        )
        if (selected) {
            Text(
                text = "✓",
                style = MaterialTheme.typography.bodyLarge,
                fontWeight = FontWeight.SemiBold,
                color = MaterialTheme.colorScheme.onBackground,
            )
        }
    }
}

@Composable
internal fun FloatingSliderRow(
    title: String,
    value: Float,
    valueRange: ClosedFloatingPointRange<Float>,
    label: String,
    onValue: (Float) -> Unit,
) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(start = 20.dp, end = 20.dp, top = 10.dp, bottom = 6.dp),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                text = title,
                style = MaterialTheme.typography.bodyLarge,
                color = MaterialTheme.colorScheme.onBackground,
                modifier = Modifier.weight(1f),
            )
            Text(
                text = label,
                style = MaterialTheme.typography.bodyLarge,
                fontWeight = FontWeight.SemiBold,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        LiquidBubbleSlider(
            prismal = true,
            value = value,
            onValueChange = onValue,
            valueRange = valueRange,
            bubbleLabel = label,
        )
    }
}

@Composable
internal fun FloatingPresetSwatches(
    selectedArgb: Int,
    onSelect: (Int) -> Unit,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .horizontalScroll(rememberScrollState())
            .padding(start = 20.dp, end = 20.dp, bottom = 14.dp),
        horizontalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        for (color in FloatingStyle.PRESETS) {
            val selected = selectedArgb == color
            Box(
                modifier = Modifier
                    .size(40.dp)
                    .clip(CircleShape)
                    .background(Color(color))
                    .border(
                        width = if (selected) 3.dp else 1.dp,
                        color = if (selected) {
                            MaterialTheme.colorScheme.onBackground
                        } else {
                            MaterialTheme.colorScheme.outline
                        },
                        shape = CircleShape,
                    )
                    .clickable { onSelect(color) },
            )
        }
    }
}

@Composable
internal fun FloatingCustomColorSliders(
    colorArgb: Int,
    onColor: (Int) -> Unit,
) {
    val red = android.graphics.Color.red(colorArgb)
    val green = android.graphics.Color.green(colorArgb)
    val blue = android.graphics.Color.blue(colorArgb)
    Column(modifier = Modifier.padding(bottom = 8.dp)) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(start = 20.dp, end = 20.dp, bottom = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Box(
                modifier = Modifier
                    .size(44.dp)
                    .clip(RoundedCornerShape(14.dp))
                    .background(Color(colorArgb))
                    .border(
                        1.dp,
                        MaterialTheme.colorScheme.outline,
                        RoundedCornerShape(14.dp),
                    ),
            )
            Spacer(Modifier.width(12.dp))
            Text(
                text = "#%06X".format(colorArgb and 0xFFFFFF),
                style = MaterialTheme.typography.bodyLarge,
                fontWeight = FontWeight.SemiBold,
                color = MaterialTheme.colorScheme.onBackground,
            )
        }
        FloatingSliderRow(
            title = stringResource(R.string.floating_color_red),
            value = red.toFloat(),
            valueRange = 0f..255f,
            label = red.toString(),
        ) { value ->
            onColor(
                android.graphics.Color.rgb(value.roundToInt(), green, blue),
            )
        }
        FloatingSliderRow(
            title = stringResource(R.string.floating_color_green),
            value = green.toFloat(),
            valueRange = 0f..255f,
            label = green.toString(),
        ) { value ->
            onColor(
                android.graphics.Color.rgb(red, value.roundToInt(), blue),
            )
        }
        FloatingSliderRow(
            title = stringResource(R.string.floating_color_blue),
            value = blue.toFloat(),
            valueRange = 0f..255f,
            label = blue.toString(),
        ) { value ->
            onColor(
                android.graphics.Color.rgb(red, green, value.roundToInt()),
            )
        }
    }
}


/** The shared motion style's name, in the app's own strings. */
internal fun LyricMotionStyle.floatingLabelRes(): Int = when (this) {
    LyricMotionStyle.KaraokeSweep -> R.string.lyric_motion_karaoke_sweep
    LyricMotionStyle.WordRise -> R.string.lyric_motion_word_rise
    LyricMotionStyle.Wave -> R.string.lyric_motion_wave
    LyricMotionStyle.Zoom -> R.string.lyric_motion_zoom
    LyricMotionStyle.Blur -> R.string.lyric_motion_blur
    LyricMotionStyle.Glitch -> R.string.lyric_motion_glitch
    LyricMotionStyle.Bounce -> R.string.lyric_motion_bounce
    LyricMotionStyle.Typewriter -> R.string.lyric_motion_typewriter
    LyricMotionStyle.Flip -> R.string.lyric_motion_flip
    LyricMotionStyle.Rotate -> R.string.lyric_motion_rotate
    LyricMotionStyle.WordScale -> R.string.lyric_motion_word_scale
    LyricMotionStyle.WordColor -> R.string.lyric_motion_word_color
    LyricMotionStyle.Underline -> R.string.lyric_motion_underline
    LyricMotionStyle.Float -> R.string.lyric_motion_float
    LyricMotionStyle.Particles -> R.string.lyric_motion_particles
    LyricMotionStyle.BeatShake -> R.string.lyric_motion_beat_shake
    LyricMotionStyle.SplitLetters -> R.string.lyric_motion_split_letters
    LyricMotionStyle.CodeEditor -> R.string.lyric_motion_code_editor
}
