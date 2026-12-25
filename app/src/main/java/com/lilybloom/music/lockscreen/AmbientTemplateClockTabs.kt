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
internal fun AmbientTemplatesTab(
    style: AmbientStyle,
    onApply: (AmbientTemplate) -> Unit,
) {
    SettingsGroup(
        header = stringResource(R.string.ambient_tab_templates),
        headerTopSpacing = 6.dp,
    ) {
        val templates = AmbientTemplates.all
        Column(
            modifier = Modifier.padding(horizontal = 16.dp, vertical = 14.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            var index = 0
            while (index < templates.size) {
                Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    for (slot in 0 until 2) {
                        val template = templates.getOrNull(index + slot)
                        if (template == null) {
                            Spacer(Modifier.weight(1f))
                        } else {
                            AmbientTemplateCard(
                                template = template,
                                applied = AmbientTemplates.apply(template, style),
                                selected = style.templateId == template.id,
                                modifier = Modifier.weight(1f),
                                onClick = { onApply(template) },
                            )
                        }
                    }
                }
                index += 2
            }
        }
    }
}

@Composable
private fun AmbientTemplateCard(
    template: AmbientTemplate,
    applied: AmbientStyle,
    selected: Boolean,
    modifier: Modifier = Modifier,
    onClick: () -> Unit,
) {
    val context = LocalContext.current
    val clockFamily = remember(applied.clockFontChoice) {
        val font = BuiltInLyricFonts.firstOrNull {
            it.id == applied.clockFontChoice
        } ?: BuiltInLyricFonts.first()
        builtInFontFamily(context, font)
    }
    val clockText = remember(applied) {
        AmbientStyleRender.clockText(context, applied, java.util.Date())
    }
    Column(modifier = modifier.clickable(onClick = onClick)) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(104.dp)
                .clip(RoundedCornerShape(18.dp))
                .background(
                    when (applied.backgroundStyle) {
                        AmbientBackgroundStyle.SOLID ->
                            Brush.verticalGradient(
                                listOf(
                                    Color(applied.backgroundColorArgb),
                                    Color(applied.backgroundColorArgb),
                                ),
                            )
                        else -> Brush.verticalGradient(
                            AmbientGradients.require(applied.gradientId)
                                .colors.map { Color(it) },
                        )
                    },
                )
                .then(
                    if (selected) {
                        Modifier.border(
                            2.5.dp,
                            MaterialTheme.colorScheme.onBackground,
                            RoundedCornerShape(18.dp),
                        )
                    } else {
                        Modifier
                    },
                )
                .padding(horizontal = 12.dp, vertical = 10.dp),
        ) {
            Column(modifier = Modifier.fillMaxWidth()) {
                Text(
                    text = clockText,
                    color = Color(applied.resolvedClockColorArgb()),
                    fontFamily = clockFamily,
                    fontSize = (24f * applied.scale(applied.clockSizePercent) *
                        if (applied.clockStyle == AmbientClockStyle.STACKED) {
                            0.8f
                        } else {
                            1f
                        }).sp,
                    fontWeight = ambientFontWeight(applied.clockWeight),
                    textAlign = ambientTextAlign(applied.clockAlign),
                    lineHeight = 26.sp,
                    modifier = Modifier.fillMaxWidth(),
                )
                Spacer(Modifier.weight(1f))
                val raw = stringResource(R.string.dynamic_island_preview_lyric)
                Text(
                    text = if (applied.uppercaseLyrics) raw.uppercase() else raw,
                    color = Color(applied.accentColorArgb),
                    fontSize = 10.sp,
                    maxLines = 1,
                    textAlign = ambientTextAlign(applied.lyricAlign),
                    modifier = Modifier.fillMaxWidth(),
                )
            }
        }
        Text(
            text = if (selected) {
                "✓ " + stringResource(template.labelRes)
            } else {
                stringResource(template.labelRes)
            },
            fontSize = 13.sp,
            fontWeight = if (selected) FontWeight.Medium else FontWeight.Normal,
            color = MaterialTheme.colorScheme.onBackground,
            textAlign = TextAlign.Center,
            modifier = Modifier
                .fillMaxWidth()
                .padding(top = 6.dp),
        )
    }
}

internal fun ambientFontWeight(weight: AmbientClockWeight): FontWeight =
    when (weight) {
        AmbientClockWeight.LIGHT -> FontWeight.Light
        AmbientClockWeight.REGULAR -> FontWeight.Normal
        AmbientClockWeight.MEDIUM -> FontWeight.Medium
        AmbientClockWeight.BOLD -> FontWeight.Bold
        AmbientClockWeight.BLACK -> FontWeight.Black
    }

internal fun ambientTextAlign(align: AmbientAlign): TextAlign = when (align) {
    AmbientAlign.START -> TextAlign.Start
    AmbientAlign.CENTER -> TextAlign.Center
    AmbientAlign.END -> TextAlign.End
}

@Composable
internal fun ambientAlignOptions(): List<String> = listOf(
    stringResource(R.string.ambient_align_start),
    stringResource(R.string.ambient_align_center),
    stringResource(R.string.ambient_align_end),
)

@Composable
internal fun AmbientClockTab(
    style: AmbientStyle,
    update: ((AmbientStyle) -> AmbientStyle) -> Unit,
) {
    SettingsGroup(
        header = stringResource(R.string.ambient_tab_clock),
        headerTopSpacing = 6.dp,
    ) {
        SettingsSubRow(
            title = stringResource(R.string.ambient_show_clock),
            checked = style.showClock,
            onCheckedChange = { value -> update { it.copy(showClock = value) } },
        )
        if (style.showClock) {
            SettingsRow(
                icon = SfIcons.Clock,
                title = stringResource(R.string.ambient_clock_style),
            )
            AmbientChips(
                options = listOf(
                    stringResource(R.string.ambient_clock_style_classic),
                    stringResource(R.string.ambient_clock_style_stacked),
                    stringResource(R.string.ambient_clock_style_outline),
                    stringResource(R.string.ambient_clock_style_mono),
                    stringResource(R.string.ambient_clock_style_rounded),
                    stringResource(R.string.ambient_clock_style_minimal),
                ),
                selectedIndex = AmbientClockStyle.entries.indexOf(style.clockStyle),
                onSelect = { index ->
                    update { it.copy(clockStyle = AmbientClockStyle.entries[index]) }
                },
            )
            SettingsRow(title = stringResource(R.string.ambient_align))
            AmbientChips(
                options = ambientAlignOptions(),
                selectedIndex = AmbientAlign.entries.indexOf(style.clockAlign),
                onSelect = { index ->
                    update { it.copy(clockAlign = AmbientAlign.entries[index]) }
                },
            )
            SettingsRow(title = stringResource(R.string.ambient_clock_weight))
            AmbientChips(
                options = listOf(
                    stringResource(R.string.ambient_weight_light),
                    stringResource(R.string.ambient_weight_regular),
                    stringResource(R.string.ambient_weight_medium),
                    stringResource(R.string.ambient_weight_bold),
                    stringResource(R.string.ambient_weight_black),
                ),
                selectedIndex = AmbientClockWeight.entries.indexOf(style.clockWeight),
                onSelect = { index ->
                    update {
                        it.copy(clockWeight = AmbientClockWeight.entries[index])
                    }
                },
            )
            SettingsRow(title = stringResource(R.string.ambient_clock_format))
            SegmentedControl(
                options = listOf(
                    stringResource(R.string.ambient_format_auto),
                    stringResource(R.string.ambient_format_24),
                    stringResource(R.string.ambient_format_12),
                ),
                selectedIndex = AmbientClockFormat.entries.indexOf(style.clockFormat),
                onSelect = { index ->
                    update {
                        it.copy(clockFormat = AmbientClockFormat.entries[index])
                    }
                },
                modifier = Modifier.padding(start = 16.dp, end = 16.dp, bottom = 14.dp),
            )
            AmbientPercentSliderRow(
                title = stringResource(R.string.ambient_clock_size),
                percent = style.clockSizePercent,
                onPercent = { value -> update { it.copy(clockSizePercent = value) } },
            )
            RowDivider()
            SettingsSubRow(
                title = stringResource(R.string.ambient_show_seconds),
                checked = style.showSeconds,
                onCheckedChange = { value ->
                    update { it.copy(showSeconds = value) }
                },
            )
            RowDivider()
            SettingsSubRow(
                title = stringResource(R.string.ambient_show_ampm),
                checked = style.showAmPm,
                onCheckedChange = { value -> update { it.copy(showAmPm = value) } },
            )
        }
        RowDivider()
        SettingsSubRow(
            title = stringResource(R.string.ambient_show_date),
            checked = style.showDate,
            onCheckedChange = { value -> update { it.copy(showDate = value) } },
        )
        if (style.showDate) {
            SettingsRow(title = stringResource(R.string.ambient_date_style))
            AmbientChips(
                options = listOf(
                    stringResource(R.string.ambient_date_full),
                    stringResource(R.string.ambient_date_short),
                    stringResource(R.string.ambient_date_numeric),
                    stringResource(R.string.ambient_date_weekday),
                ),
                selectedIndex = AmbientDateStyle.entries.indexOf(style.dateStyle),
                onSelect = { index ->
                    update { it.copy(dateStyle = AmbientDateStyle.entries[index]) }
                },
            )
            SettingsSubRow(
                title = stringResource(R.string.ambient_date_above_clock),
                checked = style.dateAboveClock,
                onCheckedChange = { value ->
                    update { it.copy(dateAboveClock = value) }
                },
            )
            AmbientPercentSliderRow(
                title = stringResource(R.string.ambient_date_size),
                percent = style.dateSizePercent,
                onPercent = { value -> update { it.copy(dateSizePercent = value) } },
            )
        }
        RowDivider()
        SettingsSubRow(
            title = stringResource(R.string.ambient_show_battery),
            checked = style.showBattery,
            onCheckedChange = { value -> update { it.copy(showBattery = value) } },
        )
    }
}
