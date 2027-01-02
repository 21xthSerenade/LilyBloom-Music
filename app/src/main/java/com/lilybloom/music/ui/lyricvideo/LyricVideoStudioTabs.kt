package com.lilybloom.music.ui.lyricvideo

import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.lilybloom.music.R
import com.lilybloom.music.ui.components.lightweightLiquidGlass
import com.lilybloom.music.ui.components.liquidGlassRim
import com.lilybloom.music.ui.haptics.Haptic
import com.lilybloom.music.ui.watermark.WatermarkPreference
import kotlinx.coroutines.launch
import android.content.Context
import androidx.activity.result.ActivityResultLauncher
import androidx.compose.runtime.MutableIntState
import androidx.compose.runtime.MutableState
import com.lilybloom.music.ui.haptics.Haptics
import com.lilybloom.music.ui.player.LyricsShareLine

@Composable
internal fun LyricVideoLyricsTab(
    haptics: Haptics,
    sungLines: List<LyricsShareLine>,
    chosenLines: List<LyricsShareLine>,
    selectedState: MutableState<Set<Int>>,
    savedState: MutableState<Boolean>,
    optionsState: MutableState<LyricVideoOptions>,
) {
    var selected by selectedState
    var saved by savedState
    var options by optionsState
    Text(
        text = stringResource(R.string.lyric_video_description),
        style = MaterialTheme.typography.bodyMedium,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        modifier = Modifier.fillMaxWidth().padding(start = 4.dp),
    )
    LyricOffsetSliderRow(
        haptics = haptics,
        offsetMs = options.lyricsOffsetMs,
        onOffsetChange = { offset ->
            if (offset != options.lyricsOffsetMs) {
                options = options.copy(lyricsOffsetMs = offset)
                saved = false
            }
        },
    )
    SectionLabel(stringResource(R.string.lyric_video_lines))
    Text(
        text = stringResource(R.string.lyric_video_lines_hint),
        style = MaterialTheme.typography.bodySmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        modifier = Modifier.fillMaxWidth().padding(start = 4.dp),
    )
    Row(
        modifier = Modifier.fillMaxWidth().padding(start = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Text(
            text = stringResource(
                R.string.lyric_video_lines_selected, selected.size, sungLines.size,
            ),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.weight(1f),
        )
        SmallAction(stringResource(R.string.lyric_video_select_all)) {
            haptics.play(Haptic.Select)
            selected = sungLines.indices.toSet()
            saved = false
        }
        SmallAction(stringResource(R.string.lyric_video_clear_selection)) {
            haptics.play(Haptic.Select)
            selected = emptySet()
            saved = false
        }
    }
    val glassOn = lyricGlassOn()
    sungLines.forEachIndexed { index, line ->
        val isSelected = index in selected
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(14.dp))
                .background(
                    if (isSelected) {
                        MaterialTheme.colorScheme.surfaceVariant
                    } else {
                        MaterialTheme.colorScheme.surfaceVariant.copy(
                            alpha = if (glassOn) 0.24f else 0.35f,
                        )
                    },
                )
                .liquidGlassRim(RoundedCornerShape(14.dp))
                .clickable(role = Role.Checkbox) {
                    haptics.play(Haptic.Select)
                    selected = if (isSelected) selected - index else selected + index
                    saved = false
                }
                .padding(horizontal = 14.dp, vertical = 11.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Box(
                modifier = Modifier
                    .size(24.dp)
                    .clip(CircleShape)
                    .background(
                        if (isSelected) {
                            StudioSelectedBackground
                        } else {
                            MaterialTheme.colorScheme.surfaceVariant
                        },
                    )
                    .border(
                        width = 1.dp,
                        color = MaterialTheme.colorScheme.outlineVariant,
                        shape = CircleShape,
                    ),
                contentAlignment = Alignment.Center,
            ) {
                if (isSelected) {
                    Icon(
                        imageVector = Icons.Rounded.Check,
                        contentDescription = null,
                        tint = StudioSelectedForeground,
                        modifier = Modifier.size(16.dp),
                    )
                }
            }
            Text(
                text = line.text,
                style = MaterialTheme.typography.bodyLarge,
                color = MaterialTheme.colorScheme.onSurface.copy(
                    alpha = if (isSelected) 1f else 0.66f,
                ),
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f),
            )
            line.startMs?.let { start ->
                Text(
                    text = "%d:%02d".format(start / 60_000, (start / 1000) % 60),
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
    }
    if (chosenLines.isEmpty()) {
        Note(stringResource(R.string.lyric_video_pick_one))
    }
}

@Composable
internal fun LyricVideoBackgroundTab(
    haptics: Haptics,
    optionsState: MutableState<LyricVideoOptions>,
    savedState: MutableState<Boolean>,
    customImagePicker: ActivityResultLauncher<PickVisualMediaRequest>,
) {
    var options by optionsState
    var saved by savedState
    SectionLabel(stringResource(R.string.lyric_video_background))
    val bgChoices = backgroundChoices()
    StylePickerRow(
        title = stringResource(R.string.lyric_video_background),
        choices = bgChoices,
        selectedIndex = bgChoices
            .indexOfFirst { it.first == options.background },
        onSelect = { index ->
            haptics.play(Haptic.Tap)
            options = options.copy(
                background = bgChoices[index].first,
            )
            saved = false
        },
    )
    if (options.background == LyricVideoBackground.CUSTOM) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState())
                .padding(start = 4.dp),
            horizontalArrangement = Arrangement.spacedBy(10.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            LYRIC_VIDEO_CUSTOM_COLORS.forEach { colour ->
                val isSelected = options.customColor == colour
                Box(
                    modifier = Modifier
                        .size(34.dp)
                        .clip(CircleShape)
                        .background(Color(colour))
                        .border(
                            width = if (isSelected) 3.dp else 1.dp,
                            color = if (isSelected) {
                                MaterialTheme.colorScheme.onSurface
                            } else {
                                MaterialTheme.colorScheme.outlineVariant
                            },
                            shape = CircleShape,
                        )
                        .clickable(role = Role.RadioButton) {
                            haptics.play(Haptic.Select)
                            options = options.copy(customColor = colour)
                            saved = false
                        },
                    contentAlignment = Alignment.Center,
                ) {
                    if (isSelected) {
                        Icon(
                            imageVector = Icons.Rounded.Check,
                            contentDescription = null,
                            tint = if (Color(colour).luminance() > 0.5f) {
                                StudioSelectedForeground
                            } else {
                                Color.White
                            },
                            modifier = Modifier.size(18.dp),
                        )
                    }
                }
            }
        }
    }
    if (options.background == LyricVideoBackground.CUSTOM_IMAGE) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .lightweightLiquidGlass(
                    shape = RoundedCornerShape(14.dp),
                    fallbackColor = MaterialTheme.colorScheme
                        .surfaceVariant.copy(alpha = 0.55f),
                    glassAlpha = 0.42f,
                )
                .clickable(role = Role.Button) {
                    haptics.play(Haptic.Tap)
                    customImagePicker.launch(
                        PickVisualMediaRequest(
                            ActivityResultContracts
                                .PickVisualMedia.ImageOnly,
                        ),
                    )
                }
                .padding(horizontal = 14.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                text = stringResource(
                    if (options.customImage == null) {
                        R.string.lyric_video_custom_image_pick
                    } else {
                        R.string.lyric_video_custom_image_change
                    },
                ),
                style = MaterialTheme.typography.bodyLarge,
                fontWeight = FontWeight.SemiBold,
                color = MaterialTheme.colorScheme.onSurface,
            )
        }
        val imageChoices = listOf(
            LyricVideoCustomImageStyle.BLUR to
                stringResource(R.string.lyric_video_custom_image_blur),
            LyricVideoCustomImageStyle.SHARP to
                stringResource(R.string.lyric_video_custom_image_sharp),
            LyricVideoCustomImageStyle.MONO to
                stringResource(R.string.lyric_video_custom_image_mono),
        )
        StylePickerRow(
            title = stringResource(
                R.string.lyric_video_custom_image_style,
            ),
            choices = imageChoices,
            selectedIndex = imageChoices.indexOfFirst {
                it.first == options.customImageStyle
            },
            placeholder = stringResource(
                R.string.lyric_video_custom_image_style_hint,
            ),
            onSelect = { index ->
                haptics.play(Haptic.Tap)
                options = options.copy(
                    customImageStyle = imageChoices[index].first,
                )
                saved = false
            },
        )
    }
}

@Composable
internal fun LyricVideoEffectsTab(
    context: Context,
    haptics: Haptics,
    optionsState: MutableState<LyricVideoOptions>,
    savedState: MutableState<Boolean>,
    painterState: MutableState<LyricVideoPainter?>,
    sharpPainterState: MutableState<LyricVideoPainter?>,
    previewTick: MutableIntState,
) {
    var options by optionsState
    var saved by savedState
    var painter by painterState
    var sharpPainter by sharpPainterState
    SectionLabel(stringResource(R.string.lyric_video_effect))
    val fxChoices = effectChoices()
    StylePickerRow(
        title = stringResource(R.string.lyric_video_effect),
        choices = fxChoices,
        selectedIndex = fxChoices
            .indexOfFirst { it.first == options.effect },
        onSelect = { index ->
            haptics.play(Haptic.Tap)
            options = options.copy(effect = fxChoices[index].first)
            saved = false
        },
    )
    if (options.effect != LyricVideoEffect.NONE) {
        SignedPercentSliderRow(
            label = stringResource(R.string.poster_effect_intensity),
            value = options.effectIntensity,
            valueRange = 0f..2f,
            onValueChange = {
                painter?.effectIntensity = it
                sharpPainter?.effectIntensity = it
                previewTick.intValue++
            },
            onValueChangeFinished = {
                options = options.copy(effectIntensity = it)
                saved = false
            },
        )
    }
    SectionLabel(stringResource(R.string.watermark_position))
    val watermarkChoices = watermarkChoices()
    StylePickerRow(
        title = stringResource(R.string.watermark_position),
        choices = watermarkChoices,
        selectedIndex = watermarkChoices
            .indexOfFirst { it.first == options.watermarkPosition },
        onSelect = { index ->
            haptics.play(Haptic.Tap)
            val picked = watermarkChoices[index].first
            options = options.copy(watermarkPosition = picked)
            WatermarkPreference.write(context, picked)
            saved = false
        },
    )
}
