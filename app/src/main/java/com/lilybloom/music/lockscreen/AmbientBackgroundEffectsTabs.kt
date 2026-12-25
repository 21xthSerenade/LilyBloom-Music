package com.lilybloom.music.lockscreen

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Notifications
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.lilybloom.music.R
import com.lilybloom.music.ui.components.IosSwitch
import com.lilybloom.music.ui.components.iosMenuColors
import com.lilybloom.music.ui.components.iosMenuPanel
import com.lilybloom.music.ui.icons.SfIcons
import com.lilybloom.music.ui.screens.RowDivider
import com.lilybloom.music.ui.screens.SettingsGroup
import com.lilybloom.music.ui.screens.SettingsRow
import com.lilybloom.music.widget.MediaWidget
import androidx.compose.foundation.border
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.layout.width
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.SkipNext
import androidx.compose.material.icons.rounded.SkipPrevious
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.withStyle
import com.lilybloom.music.ui.components.AlertAction
import com.lilybloom.music.ui.components.AlertRule
import com.lilybloom.music.ui.components.IosAlertPopup
import com.lilybloom.music.ui.components.LiquidBubbleSlider
import com.lilybloom.music.ui.fonts.BuiltInLyricFonts
import com.lilybloom.music.ui.fonts.ImportedFonts
import com.lilybloom.music.ui.fonts.LyricFontPickerPopup
import com.lilybloom.music.ui.fonts.builtInFontFamily
import com.lilybloom.music.ui.screens.SegmentedControl
import com.lilybloom.music.ui.screens.SettingsSubRow
import kotlin.math.roundToInt

@Composable
internal fun AmbientBackgroundTab(
    style: AmbientStyle,
    update: ((AmbientStyle) -> AmbientStyle) -> Unit,
    onCustomBackgroundColor: () -> Unit,
) {
    SettingsGroup(
        header = stringResource(R.string.ambient_tab_background),
        headerTopSpacing = 6.dp,
    ) {
        SettingsRow(
            icon = SfIcons.Appearance,
            title = stringResource(R.string.ambient_background_style),
        )
        AmbientChips(
            options = listOf(
                stringResource(R.string.ambient_bg_artwork),
                stringResource(R.string.ambient_bg_blur),
                stringResource(R.string.ambient_bg_dim),
                stringResource(R.string.ambient_bg_mono),
                stringResource(R.string.ambient_bg_gradient),
                stringResource(R.string.ambient_bg_solid),
                stringResource(R.string.ambient_bg_card),
            ),
            selectedIndex = AmbientBackgroundStyle.entries
                .indexOf(style.backgroundStyle),
            onSelect = { index ->
                update {
                    it.copy(
                        backgroundStyle = AmbientBackgroundStyle.entries[index],
                    )
                }
            },
        )
        if (style.backgroundStyle == AmbientBackgroundStyle.BLUR) {
            AmbientAbsolutePercentSliderRow(
                title = stringResource(R.string.ambient_blur_amount),
                percent = style.blurPercent,
                onPercent = { value -> update { it.copy(blurPercent = value) } },
            )
        }
        if (style.backgroundStyle == AmbientBackgroundStyle.GRADIENT) {
            SettingsRow(title = stringResource(R.string.ambient_gradient))
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState())
                    .padding(start = 16.dp, end = 16.dp, bottom = 14.dp),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                for (gradient in AmbientGradients.all) {
                    val selected = gradient.id == style.gradientId
                    Box(
                        modifier = Modifier
                            .size(52.dp)
                            .clip(RoundedCornerShape(16.dp))
                            .background(
                                Brush.verticalGradient(
                                    gradient.colors.map { Color(it) },
                                ),
                            )
                            .then(
                                if (selected) {
                                    Modifier.border(
                                        2.5.dp,
                                        MaterialTheme.colorScheme.onBackground,
                                        RoundedCornerShape(16.dp),
                                    )
                                } else {
                                    Modifier
                                },
                            )
                            .clickable {
                                if (!selected) {
                                    update { it.copy(gradientId = gradient.id) }
                                }
                            },
                    )
                }
            }
        }
        if (style.backgroundStyle == AmbientBackgroundStyle.SOLID ||
            style.backgroundStyle == AmbientBackgroundStyle.CARD
        ) {
            SettingsRow(title = stringResource(R.string.ambient_background_colour))
            AmbientColorSwatches(
                selectedArgb = style.backgroundColorArgb,
                presets = AMBIENT_BACKGROUND_PRESETS,
                onSelect = { argb -> update { it.copy(backgroundColorArgb = argb) } },
                onCustom = onCustomBackgroundColor,
            )
        }
        RowDivider()
        AmbientAbsolutePercentSliderRow(
            title = stringResource(R.string.ambient_scrim),
            percent = style.scrimPercent,
            onPercent = { value -> update { it.copy(scrimPercent = value) } },
        )
        SettingsSubRow(
            title = stringResource(R.string.ambient_vignette),
            checked = style.vignette,
            onCheckedChange = { value -> update { it.copy(vignette = value) } },
        )
        RowDivider()
        SettingsSubRow(
            title = stringResource(R.string.ambient_ken_burns),
            subtitle = stringResource(R.string.ambient_ken_burns_subtitle),
            checked = style.kenBurns,
            onCheckedChange = { value -> update { it.copy(kenBurns = value) } },
        )
        AmbientValueSliderRow(
            title = stringResource(R.string.ambient_brightness),
            value = style.brightnessPercent,
            // 0..100 so the thumb sits at the labelled percent.
            range = 0..AmbientStyle.MAX_BRIGHTNESS_PERCENT,
            format = {
                "${it.coerceAtLeast(AmbientStyle.MIN_BRIGHTNESS_PERCENT)}%"
            },
            onValue = { value ->
                update {
                    it.copy(
                        brightnessPercent = value.coerceAtLeast(
                            AmbientStyle.MIN_BRIGHTNESS_PERCENT,
                        ),
                    )
                }
            },
        )
    }
}

@Composable
internal fun AmbientEffectsTab(
    style: AmbientStyle,
    update: ((AmbientStyle) -> AmbientStyle) -> Unit,
) {
    SettingsGroup(
        header = stringResource(R.string.ambient_tab_effects),
        headerTopSpacing = 6.dp,
    ) {
        SettingsSubRow(
            title = stringResource(R.string.ambient_glass),
            subtitle = stringResource(R.string.ambient_glass_subtitle),
            checked = style.glassEnabled,
            onCheckedChange = { value -> update { it.copy(glassEnabled = value) } },
        )
        if (style.glassEnabled) {
            AmbientPercentSliderRow(
                title = stringResource(R.string.ambient_glass_opacity),
                percent = style.glassOpacityPercent,
                onPercent = { value ->
                    update { it.copy(glassOpacityPercent = value) }
                },
            )
            AmbientPercentSliderRow(
                title = stringResource(R.string.ambient_glass_corner),
                percent = style.glassCornerPercent,
                onPercent = { value ->
                    update { it.copy(glassCornerPercent = value) }
                },
            )
        }
        RowDivider()
        SettingsRow(title = stringResource(R.string.ambient_text_effect))
        SegmentedControl(
            options = listOf(
                stringResource(R.string.ambient_effect_none),
                stringResource(R.string.ambient_effect_shadow),
                stringResource(R.string.ambient_effect_glow),
            ),
            selectedIndex = AmbientTextEffect.entries.indexOf(style.textEffect),
            onSelect = { index ->
                update { it.copy(textEffect = AmbientTextEffect.entries[index]) }
            },
            modifier = Modifier.padding(start = 16.dp, end = 16.dp, bottom = 14.dp),
        )
        SettingsSubRow(
            title = stringResource(R.string.ambient_unfocused_blur),
            subtitle = stringResource(R.string.ambient_unfocused_blur_subtitle),
            checked = style.unfocusedLyricBlur,
            onCheckedChange = { value ->
                update { it.copy(unfocusedLyricBlur = value) }
            },
        )
        RowDivider()
        SettingsRow(
            icon = SfIcons.Performance,
            title = stringResource(R.string.ambient_performance),
            subtitle = stringResource(R.string.ambient_performance_subtitle),
        )
        SegmentedControl(
            options = listOf(
                stringResource(R.string.ambient_performance_quality),
                stringResource(R.string.ambient_performance_balanced),
                stringResource(R.string.ambient_performance_saver),
            ),
            selectedIndex = AmbientPerformanceMode.entries
                .indexOf(style.performanceMode),
            onSelect = { index ->
                update {
                    it.copy(
                        performanceMode = AmbientPerformanceMode.entries[index],
                    )
                }
            },
            modifier = Modifier.padding(start = 16.dp, end = 16.dp, bottom = 14.dp),
        )
    }
}
