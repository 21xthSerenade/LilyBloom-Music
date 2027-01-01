package com.lilybloom.music.ui.poster

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.Image
import androidx.compose.material.icons.rounded.PhotoLibrary
import androidx.compose.material.icons.rounded.RestartAlt
import androidx.compose.material.icons.rounded.VideoLibrary
import androidx.compose.material.icons.rounded.Wallpaper
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.State
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.lilybloom.music.R
import com.lilybloom.music.ui.watermark.WatermarkPosition
import com.lilybloom.music.ui.watermark.labelRes

/** The song poster editor: up to five songs as floating cards, the user's own photo cut out in
 * front of them (or their video playing behind), and an export as image, moving photo or video
 * with the song on it. */


@Composable
internal fun PhotoTab(
    hasPhoto: Boolean,
    hasVideo: Boolean,
    cutoutOn: Boolean,
    splitLayers: Boolean,
    cutoutAvailable: Boolean,
    cutoutFailed: Boolean,
    cutting: Boolean,
    enhance: PosterEnhance,
    personSize: State<Float>,
    personShift: State<Float>,
    onChangePhoto: () -> Unit,
    onChooseVideo: () -> Unit,
    onRemoveMedia: () -> Unit,
    onCutoutChange: (Boolean) -> Unit,
    onSplitLayersChange: (Boolean) -> Unit,
    onRestoreBackground: () -> Unit,
    design: State<PosterDesign>,
    onDesignChange: (PosterDesign) -> Unit,
    onEnhanceChange: (PosterEnhance) -> Unit,
    onPersonSizeChange: (Float) -> Unit,
    onPersonShiftChange: (Float) -> Unit,
    splitPhotoScale: State<Float>,
    splitPhotoOffsetX: State<Float>,
    splitPhotoOffsetY: State<Float>,
    onSplitPhotoChange: (Float, Float, Float) -> Unit,
) {
    val designNow = design.value
    val subjectBlend = designNow.subjectBlend
    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Text(
            stringResource(
                if (hasVideo) R.string.poster_video_note else R.string.poster_photo_note,
            ),
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            ActionChip(
                icon = Icons.Rounded.PhotoLibrary,
                label = stringResource(
                    if (hasPhoto) R.string.poster_change_photo else R.string.poster_add_photo,
                ),
                modifier = Modifier.weight(1f),
                onClick = onChangePhoto,
            )
            ActionChip(
                icon = Icons.Rounded.VideoLibrary,
                label = stringResource(R.string.poster_choose_video),
                modifier = Modifier.weight(1f),
                onClick = onChooseVideo,
            )
        }
        if (hasPhoto || hasVideo) {
            ActionChip(
                icon = Icons.Rounded.Delete,
                label = stringResource(
                    if (hasVideo) R.string.poster_remove_video else R.string.poster_remove_photo,
                ),
                modifier = Modifier.fillMaxWidth(),
                onClick = onRemoveMedia,
            )
        }
        if (hasPhoto) {
            SwitchRow(
                label = stringResource(R.string.poster_cutout),
                checked = cutoutOn,
                enabled = cutoutAvailable && !cutting,
                onCheckedChange = onCutoutChange,
            )
            SwitchRow(
                label = stringResource(R.string.poster_split_layers),
                checked = splitLayers,
                enabled = cutoutAvailable && !cutting,
                onCheckedChange = onSplitLayersChange,
            )
            if (splitLayers) {
                Text(
                    stringResource(R.string.poster_split_layers_note),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            if (cutoutFailed) {
                Text(
                    stringResource(R.string.poster_cutout_failed),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.error,
                )
            }
            if (cutoutAvailable && !cutoutOn) {
                ActionChip(
                    icon = Icons.Rounded.RestartAlt,
                    label = stringResource(R.string.poster_cutout),
                    modifier = Modifier.fillMaxWidth(),
                    onClick = { onCutoutChange(true) },
                )
            }
            if (cutoutAvailable && cutoutOn) {
                ActionChip(
                    icon = Icons.Rounded.Image,
                    label = stringResource(R.string.poster_restore_background),
                    modifier = Modifier.fillMaxWidth(),
                    onClick = onRestoreBackground,
                )
            }
            if (cutoutAvailable) {
                SwitchRow(
                    label = stringResource(R.string.poster_subject_blend),
                    checked = subjectBlend,
                    enabled = cutoutOn && !cutting,
                    onCheckedChange = { onDesignChange(design.value.copy(subjectBlend = it)) },
                )
                if (subjectBlend && cutoutOn) {
                    SliderRow(
                        label = stringResource(R.string.poster_subject_blend_amount),
                        value = designNow.subjectBlendAmount,
                        valueRange = 0f..1f,
                        neutralValue = 0.6f,
                        onValueChange = {
                            onDesignChange(design.value.copy(subjectBlendAmount = it))
                        },
                    )
                }
            }
        }
        if (hasPhoto || hasVideo) {
            SectionLabel(stringResource(R.string.poster_enhance))
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                ChoiceChip(
                    label = stringResource(R.string.poster_enhance_off),
                    selected = enhance == PosterEnhance.OFF,
                    modifier = Modifier.weight(1f),
                ) { onEnhanceChange(PosterEnhance.OFF) }
                ChoiceChip(
                    label = stringResource(R.string.poster_enhance_sharp),
                    selected = enhance == PosterEnhance.SHARP,
                    modifier = Modifier.weight(1f),
                ) { onEnhanceChange(PosterEnhance.SHARP) }
                ChoiceChip(
                    label = stringResource(R.string.poster_enhance_hd),
                    selected = enhance == PosterEnhance.HD,
                    modifier = Modifier.weight(1f),
                ) { onEnhanceChange(PosterEnhance.HD) }
            }
        }
        if (hasPhoto && splitLayers) {
            SliderRow(
                label = stringResource(R.string.poster_size),
                value = splitPhotoScale.value,
                valueRange = SPLIT_PHOTO_MIN_SCALE..SPLIT_PHOTO_MAX_SCALE,
                neutralValue = 1f,
                onValueChange = {
                    onSplitPhotoChange(
                        splitPhotoOffsetX.value, splitPhotoOffsetY.value, it,
                    )
                },
            )
            SliderRow(
                label = stringResource(R.string.poster_card_offset_x),
                value = splitPhotoOffsetX.value,
                valueRange = -SPLIT_PHOTO_MAX_OFFSET..SPLIT_PHOTO_MAX_OFFSET,
                onValueChange = {
                    onSplitPhotoChange(it, splitPhotoOffsetY.value, splitPhotoScale.value)
                },
            )
            SliderRow(
                label = stringResource(R.string.poster_card_offset_y),
                value = splitPhotoOffsetY.value,
                valueRange = -SPLIT_PHOTO_MAX_OFFSET..SPLIT_PHOTO_MAX_OFFSET,
                onValueChange = {
                    onSplitPhotoChange(splitPhotoOffsetX.value, it, splitPhotoScale.value)
                },
            )
        } else if (hasPhoto) {
            SliderRow(
                label = stringResource(R.string.poster_size),
                value = personSize.value,
                valueRange = 0.6f..1.4f,
                neutralValue = 1f,
                onValueChange = onPersonSizeChange,
            )
            SliderRow(
                label = stringResource(R.string.poster_shift),
                value = personShift.value,
                valueRange = -0.3f..0.3f,
                onValueChange = onPersonShiftChange,
            )
        }
    }
}

/** The finishing effect. */
@Composable
internal fun EffectsTab(
    design: State<PosterDesign>,
    onDesignChange: (PosterDesign) -> Unit,
    watermarkPosition: WatermarkPosition,
    onWatermarkPositionChange: (WatermarkPosition) -> Unit,
) {
    val current = design.value
    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        ChoicePopupRow(
            title = stringResource(R.string.poster_tab_effects),
            options = remember {
                listOf(
                    PosterEffect.NONE to R.string.poster_effect_none,
                    PosterEffect.GRAIN to R.string.poster_effect_grain,
                    PosterEffect.VIGNETTE to R.string.poster_effect_vignette,
                    PosterEffect.GLOW to R.string.poster_effect_glow,
                    PosterEffect.SPARKLES to R.string.poster_effect_sparkles,
                    PosterEffect.SHIMMER to R.string.poster_effect_shimmer,
                    PosterEffect.BOKEH to R.string.poster_effect_bokeh,
                )
            },
            selected = current.effect,
        ) { onDesignChange(current.copy(effect = it)) }
        if (current.effect != PosterEffect.NONE) {
            SliderRow(
                label = stringResource(R.string.poster_effect_intensity),
                value = current.effectIntensity,
                valueRange = 0f..1f,
                neutralValue = 0.7f,
            ) { value -> onDesignChange(current.copy(effectIntensity = value)) }
        }
        ChoicePopupRow(
            title = stringResource(R.string.watermark_position),
            options = remember {
                WatermarkPosition.entries.map { it to it.labelRes }
            },
            selected = watermarkPosition,
        ) { onWatermarkPositionChange(it) }
    }
}

/** Background presets plus the user's own: a colour or gradient of their choosing. */
@Composable
internal fun BackgroundTab(
    designState: State<PosterDesign>,
    hasBackgroundPhoto: Boolean,
    onDesignChange: (PosterDesign) -> Unit,
    onPickBackgroundPhoto: () -> Unit,
    onRemoveBackgroundPhoto: () -> Unit,
) {
    // Read inside the tab: a background slider then recomposes this
    // tab alone, not the preview wrapper or the export rows.
    val design = designState.value
    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        ChoicePopupRow(
            title = stringResource(R.string.poster_tab_background),
            options = remember {
                listOf(
                    PosterBackground.GRADIENT to R.string.poster_bg_gradient,
                    PosterBackground.MESH to R.string.poster_bg_mesh,
                    PosterBackground.BLURRED_ARTWORK to R.string.poster_bg_blur,
                    PosterBackground.SHARP_ARTWORK to
                        R.string.lyric_video_background_artwork_sharp,
                    PosterBackground.MONO_ARTWORK to
                        R.string.lyric_video_background_artwork_mono,
                    PosterBackground.AURORA to R.string.poster_bg_aurora,
                    PosterBackground.SUNSET to R.string.poster_bg_sunset,
                    PosterBackground.NOIR to R.string.poster_bg_noir,
                    PosterBackground.DARK to R.string.poster_bg_dark,
                    PosterBackground.LIGHT to R.string.poster_bg_light,
                    PosterBackground.PHOTO to R.string.poster_bg_photo,
                    PosterBackground.CUSTOM to R.string.poster_bg_custom,
                )
            },
            selected = design.background,
        ) { picked ->
            onDesignChange(designState.value.copy(background = picked))
            if (picked == PosterBackground.PHOTO && !hasBackgroundPhoto) {
                onPickBackgroundPhoto()
            }
        }
        if (design.background == PosterBackground.CUSTOM) {
            SectionLabel(stringResource(R.string.poster_bg_color))
            LazyRow(
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                items(POSTER_CUSTOM_COLORS, key = { it }) { colour ->
                    val isSelected = design.customColor == colour
                    Box(
                        modifier = Modifier
                            .size(42.dp)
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
                            .clickable { onDesignChange(designState.value.copy(customColor = colour)) },
                        contentAlignment = Alignment.Center,
                    ) {
                        if (isSelected) {
                            Icon(
                                Icons.Rounded.Check,
                                contentDescription = stringResource(R.string.poster_bg_color),
                                tint = Color.White,
                                modifier = Modifier.size(20.dp),
                            )
                        }
                    }
                }
            }
            SwitchRow(
                label = stringResource(R.string.poster_bg_custom_gradient),
                checked = design.customGradient,
            ) { onDesignChange(designState.value.copy(customGradient = it)) }
            if (design.customGradient) {
                SliderRow(
                    label = stringResource(R.string.poster_bg_gradient_angle),
                    value = design.customGradientAngle,
                    valueRange = 0f..360f,
                    neutralValue = 0f,
                ) { onDesignChange(designState.value.copy(customGradientAngle = it)) }
            }
        }
        ActionChip(
            icon = Icons.Rounded.Wallpaper,
            label = stringResource(
                if (hasBackgroundPhoto) {
                    R.string.poster_bg_change_photo
                } else {
                    R.string.poster_bg_pick_photo
                },
            ),
            modifier = Modifier.fillMaxWidth(),
            onClick = onPickBackgroundPhoto,
        )
        if (hasBackgroundPhoto) {
            ActionChip(
                icon = Icons.Rounded.Delete,
                label = stringResource(R.string.poster_bg_remove_photo),
                modifier = Modifier.fillMaxWidth(),
                onClick = onRemoveBackgroundPhoto,
            )
        }
        SliderRow(
            label = stringResource(R.string.poster_bg_blur_amount),
            value = design.backgroundBlur,
            valueRange = 0f..1f,
            neutralValue = 0f,
        ) { onDesignChange(designState.value.copy(backgroundBlur = it)) }
        SliderRow(
            label = stringResource(R.string.poster_bg_brightness),
            value = design.backgroundBrightness,
            valueRange = -1f..1f,
        ) { onDesignChange(designState.value.copy(backgroundBrightness = it)) }
    }
}

/** Elegant deep colours for a custom background; white type reads on all. */
internal val POSTER_CUSTOM_COLORS = listOf(
    0xFF123B3C.toInt(),
    0xFF1B2A4A.toInt(),
    0xFF3A1C4E.toInt(),
    0xFF4E1F2E.toInt(),
    0xFF5C3317.toInt(),
    0xFF1E3A24.toInt(),
    0xFF101014.toInt(),
    0xFF6E2434.toInt(),
    0xFF274156.toInt(),
    0xFF4A3B12.toInt(),
    0xFF2E1A47.toInt(),
    0xFF0F2E3D.toInt(),
    0xFF3D2C1E.toInt(),
    0xFF40222E.toInt(),
    0xFF17352B.toInt(),
    0xFF232946.toInt(),
)
