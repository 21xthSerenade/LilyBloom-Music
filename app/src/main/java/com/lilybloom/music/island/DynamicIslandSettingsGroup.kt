package com.lilybloom.music.island

import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.lilybloom.music.R
import com.lilybloom.music.ui.icons.SfIcons
import com.lilybloom.music.ui.screens.RowDivider
import com.lilybloom.music.ui.screens.SegmentedControl
import com.lilybloom.music.ui.screens.SettingsGroup
import com.lilybloom.music.ui.screens.SettingsRow
import com.lilybloom.music.ui.screens.SettingsSubRow
import com.lilybloom.music.ui.screens.SliderRow
import kotlin.math.roundToInt


/** One island state's complete style group: the mini pill and the expanded card each get. */
@Composable
internal fun IslandStateStyleGroup(
    title: String,
    subtitle: String,
    style: IslandStateStyle,
    isMini: Boolean,
    onStyle: ((IslandStateStyle) -> IslandStateStyle) -> Unit,
    onReset: () -> Unit,
) {
    var showCustomColor by remember { mutableStateOf(false) }
    var showGradientPopup by remember { mutableStateOf(false) }
    var showGradientStart by remember { mutableStateOf(false) }
    var showGradientEnd by remember { mutableStateOf(false) }
    var showFontPopup by remember { mutableStateOf(false) }

    if (showCustomColor) {
        CustomColorPopup(
            initialArgb = style.customColorArgb,
            onPick = { argb ->
                onStyle { it.copy(
                        color = DynamicIslandColor.CUSTOM,
                        customColorArgb = argb,
                    ) }
            },
            onDismiss = { showCustomColor = false },
        )
    }
    if (showGradientStart) {
        CustomColorPopup(
            initialArgb = style.gradientCustomStartArgb,
            onPick = { argb ->
                onStyle { it.copy(
                        gradientPreset = IslandGradientPreset.CUSTOM,
                        gradientCustomStartArgb = argb,
                    ) }
            },
            onDismiss = { showGradientStart = false },
        )
    }
    if (showGradientEnd) {
        CustomColorPopup(
            initialArgb = style.gradientCustomEndArgb,
            onPick = { argb ->
                onStyle { it.copy(
                        gradientPreset = IslandGradientPreset.CUSTOM,
                        gradientCustomEndArgb = argb,
                    ) }
            },
            onDismiss = { showGradientEnd = false },
        )
    }
    if (showGradientPopup) {
        GradientSourcePopup(
            style = style,
            onSelect = { preset ->
                showGradientPopup = false
                onStyle { it.copy(gradientPreset = preset) }
            },
            onDismiss = { showGradientPopup = false },
        )
    }
    if (showFontPopup) {
        LyricFontPopup(
            selected = style.lyricFont,
            onSelect = { font ->
                showFontPopup = false
                onStyle { it.copy(lyricFont = font) }
            },
            onDismiss = { showFontPopup = false },
        )
    }

    SettingsGroup(header = title, footer = subtitle, headerTopSpacing = 26.dp) {
        if (isMini) {
            MiniPreview(style)
        } else {
            ExpandedPreview(style)
        }
        RowDivider()
        SettingsRow(
            icon = SfIcons.Gradient,
            title = stringResource(R.string.dynamic_island_color),
            value = stringResource(style.color.labelRes()),
        )
        ColorSwatches(
            selected = style.color,
            customArgb = style.customColorArgb,
            onSelect = { color ->
                if (color == DynamicIslandColor.CUSTOM) {
                    showCustomColor = true
                } else {
                    onStyle { it.copy(color = color) }
                }
            },
        )
        RowDivider()
        SliderRow(
            icon = SfIcons.Fullscreen,
            title = stringResource(R.string.dynamic_island_width_adjust),
            value = signedDp(style.widthAdjustDp),
            sliderValue = style.widthAdjustDp,
            onSliderValue = { value -> onStyle { it.copy(widthAdjustDp = value) } },
            valueRange = DynamicIslandPreferences.MIN_WIDTH_ADJUST..
                DynamicIslandPreferences.MAX_WIDTH_ADJUST,
            steps = 47,
            centeredNeutralValue = 0f,
            valueStep = 3f,
        )
        SliderRow(
            icon = SfIcons.Fullscreen,
            title = stringResource(R.string.dynamic_island_height_adjust),
            value = signedDp(style.heightAdjustDp),
            sliderValue = style.heightAdjustDp,
            onSliderValue = { value -> onStyle { it.copy(heightAdjustDp = value) } },
            valueRange = DynamicIslandPreferences.MIN_HEIGHT_ADJUST..
                DynamicIslandPreferences.MAX_HEIGHT_ADJUST,
            steps = 37,
            centeredNeutralValue = 0f,
            valueStep = 2f,
        )
        SliderRow(
            icon = SfIcons.Appearance,
            title = stringResource(R.string.dynamic_island_radius),
            value = if (style.radiusDp < 0f) {
                stringResource(R.string.dynamic_island_radius_auto)
            } else {
                "${style.radiusDp.roundToInt()} dp"
            },
            sliderValue = style.radiusDp,
            onSliderValue = { value -> onStyle { it.copy(radiusDp = value) } },
            valueRange = -1f..DynamicIslandPreferences.MAX_RADIUS,
            steps = 48,
        )
        SliderRow(
            icon = SfIcons.Tune,
            title = stringResource(R.string.dynamic_island_offset_x),
            value = signedDp(style.offsetXDp),
            sliderValue = style.offsetXDp,
            onSliderValue = { value -> onStyle { it.copy(offsetXDp = value) } },
            valueRange = DynamicIslandPreferences.MIN_CAL_OFFSET_X..
                DynamicIslandPreferences.MAX_CAL_OFFSET_X,
            steps = 63,
            centeredNeutralValue = 0f,
            valueStep = 1f,
        )
        SliderRow(
            icon = SfIcons.Tune,
            title = stringResource(R.string.dynamic_island_offset_y),
            value = signedDp(style.offsetYDp),
            sliderValue = style.offsetYDp,
            onSliderValue = { value -> onStyle { it.copy(offsetYDp = value) } },
            valueRange = DynamicIslandPreferences.MIN_CAL_OFFSET_Y..
                DynamicIslandPreferences.MAX_CAL_OFFSET_Y,
            steps = 39,
            centeredNeutralValue = 0f,
            valueStep = 1f,
        )
        SliderRow(
            icon = SfIcons.Gradient,
            title = stringResource(R.string.dynamic_island_opacity),
            value = "${(style.opacity * 100).roundToInt()}%",
            sliderValue = style.opacity,
            onSliderValue = { value -> onStyle { it.copy(opacity = value) } },
            valueRange = DynamicIslandPreferences.MIN_OPACITY..1f,
            steps = 12,
        )
        SettingsSubRow(
            title = stringResource(R.string.dynamic_island_liquid_glass),
            subtitle = stringResource(R.string.dynamic_island_liquid_glass_subtitle),
            checked = style.liquidGlass,
            onCheckedChange = { checked -> onStyle { it.copy(liquidGlass = checked) } },
        )
        if (!isMini) {
            SettingsRow(
                icon = SfIcons.Gradient,
                title = stringResource(R.string.island_gradient_source),
                subtitle = stringResource(
                    if (style.gradientPreset == IslandGradientPreset.AURORA) {
                        R.string.island_gradient_automatic_subtitle
                    } else {
                        R.string.island_gradient_subtitle
                    },
                ),
                value = stringResource(style.gradientPreset.labelRes()),
                onClick = { showGradientPopup = true },
            )
            GradientSwatches(
                style = style,
                onSelect = { preset -> onStyle { it.copy(gradientPreset = preset) } },
            )
            if (style.gradientPreset != IslandGradientPreset.NONE) {
                SettingsRow(
                    icon = SfIcons.Gradient,
                    title = stringResource(R.string.island_gradient_direction),
                )
                SegmentedControl(
                    options = IslandGradientDirection.entries.map {
                        stringResource(it.labelRes())
                    },
                    selectedIndex = IslandGradientDirection.entries
                        .indexOf(style.gradientDirection),
                    onSelect = { selected ->
                        onStyle { it.copy(
                                gradientDirection = IslandGradientDirection.entries[selected],
                            ) }
                    },
                    modifier = Modifier.padding(start = 16.dp, end = 16.dp, bottom = 14.dp),
                )
                SliderRow(
                    icon = SfIcons.Gradient,
                    title = stringResource(R.string.island_gradient_intensity),
                    value = "${(style.gradientIntensity * 100).roundToInt()}%",
                    sliderValue = style.gradientIntensity,
                    onSliderValue = { value -> onStyle { it.copy(gradientIntensity = value) } },
                    valueRange = 0f..1f,
                    steps = 19,
                )
                if (style.gradientPreset == IslandGradientPreset.CUSTOM) {
                    SettingsRow(
                        icon = SfIcons.Gradient,
                        title = stringResource(R.string.island_gradient_custom_start),
                        onClick = { showGradientStart = true },
                    )
                    SettingsRow(
                        icon = SfIcons.Gradient,
                        title = stringResource(R.string.island_gradient_custom_end),
                        onClick = { showGradientEnd = true },
                    )
                }
            }
        }
        RowDivider()
        SettingsRow(
            icon = SfIcons.Appearance,
            title = stringResource(R.string.dynamic_island_shape),
        )
        SegmentedControl(
            options = IslandShape.entries.map { stringResource(it.labelRes()) },
            selectedIndex = IslandShape.entries.indexOf(style.shape),
            onSelect = { selected -> onStyle { it.copy(shape = IslandShape.entries[selected]) } },
            modifier = Modifier.padding(start = 16.dp, end = 16.dp, bottom = 14.dp),
        )
        RowDivider()
        SettingsSubRow(
            title = stringResource(R.string.dynamic_island_show_artwork),
            checked = style.showArtwork,
            onCheckedChange = { checked -> onStyle { it.copy(showArtwork = checked) } },
        )
        SettingsSubRow(
            title = stringResource(R.string.dynamic_island_show_waveform),
            checked = style.showWaveform,
            onCheckedChange = { checked -> onStyle { it.copy(showWaveform = checked) } },
        )
        if (style.showWaveform) {
            SegmentedControl(
                options = IslandWaveformStyle.entries.map { stringResource(it.labelRes()) },
                selectedIndex = IslandWaveformStyle.entries.indexOf(style.waveformStyle),
                onSelect = { selected ->
                    onStyle { it.copy(waveformStyle = IslandWaveformStyle.entries[selected]) }
                },
                modifier = Modifier.padding(start = 16.dp, end = 16.dp, bottom = 14.dp),
            )
        }
        SettingsSubRow(
            title = stringResource(R.string.dynamic_island_show_lyrics),
            subtitle = stringResource(R.string.dynamic_island_show_lyrics_subtitle),
            checked = style.showLyric,
            onCheckedChange = { checked -> onStyle { it.copy(showLyric = checked) } },
        )
        if (style.showLyric) {
            SettingsRow(
                icon = SfIcons.Appearance,
                title = stringResource(R.string.dynamic_island_lyric_font),
                value = stringResource(style.lyricFont.labelRes()),
                onClick = { showFontPopup = true },
            )
            SliderRow(
                icon = SfIcons.Tune,
                title = stringResource(R.string.dynamic_island_lyric_font_size),
                value = "${style.lyricFontSizeSp.roundToInt()} sp",
                sliderValue = style.lyricFontSizeSp,
                onSliderValue = { value -> onStyle { it.copy(lyricFontSizeSp = value) } },
                valueRange = DynamicIslandPreferences.MIN_LYRIC_FONT_SP..
                    DynamicIslandPreferences.MAX_LYRIC_FONT_SP,
                steps = 17,
            )
        }
        SettingsSubRow(
            title = stringResource(R.string.dynamic_island_show_title),
            checked = style.showTitle,
            onCheckedChange = { checked -> onStyle { it.copy(showTitle = checked) } },
        )
        if (!isMini) {
            SettingsSubRow(
                title = stringResource(R.string.dynamic_island_show_artist),
                checked = style.showArtist,
                onCheckedChange = { checked -> onStyle { it.copy(showArtist = checked) } },
            )
            SettingsSubRow(
                title = stringResource(R.string.dynamic_island_show_progress),
                checked = style.showProgress,
                onCheckedChange = { checked -> onStyle { it.copy(showProgress = checked) } },
            )
            if (style.showProgress) {
                SegmentedControl(
                    options = IslandProgressStyle.entries.map {
                        stringResource(it.labelRes())
                    },
                    selectedIndex = IslandProgressStyle.entries.indexOf(style.progressStyle),
                    onSelect = { selected ->
                        onStyle { it.copy(progressStyle = IslandProgressStyle.entries[selected]) }
                    },
                    modifier = Modifier.padding(start = 16.dp, end = 16.dp, bottom = 14.dp),
                )
            }
            SettingsSubRow(
                title = stringResource(R.string.dynamic_island_show_transport),
                checked = style.showTransport,
                onCheckedChange = { checked -> onStyle { it.copy(showTransport = checked) } },
            )
        }
        RowDivider()
        SettingsRow(
            icon = SfIcons.Appearance,
            title = stringResource(R.string.dynamic_island_animation),
        )
        SliderRow(
            icon = SfIcons.Tune,
            title = stringResource(R.string.dynamic_island_animation_duration),
            value = "${style.animationDurationMs} ms",
            sliderValue = style.animationDurationMs.toFloat(),
            onSliderValue = { value ->
                onStyle { it.copy(animationDurationMs = value.roundToInt()) }
            },
            valueRange = DynamicIslandPreferences.MIN_ANIMATION_DURATION_MS.toFloat()..
                DynamicIslandPreferences.MAX_ANIMATION_DURATION_MS.toFloat(),
            steps = 14,
        )
        SliderRow(
            icon = SfIcons.Tune,
            title = stringResource(R.string.dynamic_island_animation_elasticity),
            value = "${(style.animationElasticity * 100).roundToInt()}%",
            sliderValue = style.animationElasticity,
            onSliderValue = { value -> onStyle { it.copy(animationElasticity = value) } },
            valueRange = 0f..1f,
            steps = 19,
        )
        RowDivider()
        SettingsRow(
            icon = SfIcons.Tune,
            title = stringResource(R.string.dynamic_island_reset_style),
            onClick = onReset,
        )
    }
}
