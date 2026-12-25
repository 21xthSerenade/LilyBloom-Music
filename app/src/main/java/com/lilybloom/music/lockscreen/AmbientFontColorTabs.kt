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
internal fun AmbientFontTab(
    style: AmbientStyle,
    update: ((AmbientStyle) -> AmbientStyle) -> Unit,
    onFontPopup: (String) -> Unit,
) {
    SettingsGroup(
        header = stringResource(R.string.ambient_tab_font),
        headerTopSpacing = 6.dp,
    ) {
        SettingsRow(
            icon = SfIcons.Font,
            title = stringResource(R.string.dynamic_island_lyric_font),
            value = ambientFontLabel(style),
            onClick = { onFontPopup("lyric") },
        )
        RowDivider()
        SettingsRow(
            icon = SfIcons.Clock,
            title = stringResource(R.string.ambient_clock_font),
            value = ambientClockFontLabel(style),
            onClick = { onFontPopup("clock") },
        )
        RowDivider()
        AmbientPercentSliderRow(
            title = stringResource(R.string.dynamic_island_lyric_font_size),
            percent = style.lyricSizePercent,
            onPercent = { value -> update { it.copy(lyricSizePercent = value) } },
        )
        SettingsRow(
            icon = SfIcons.Notes,
            title = stringResource(R.string.ambient_line_count),
        )
        SegmentedControl(
            options = AmbientStyle.LINE_COUNTS.map { it.toString() },
            selectedIndex = AmbientStyle.LINE_COUNTS.indexOf(style.lineCount)
                .coerceAtLeast(0),
            onSelect = { index ->
                update { it.copy(lineCount = AmbientStyle.LINE_COUNTS[index]) }
            },
            modifier = Modifier.padding(start = 16.dp, end = 16.dp, bottom = 14.dp),
        )
        AmbientPercentSliderRow(
            title = stringResource(R.string.ambient_line_spacing),
            percent = style.lyricLineSpacingPercent,
            onPercent = { value ->
                update { it.copy(lyricLineSpacingPercent = value) }
            },
        )
        AmbientPercentSliderRow(
            title = stringResource(R.string.ambient_letter_spacing),
            percent = style.letterSpacingPercent,
            onPercent = { value ->
                update { it.copy(letterSpacingPercent = value) }
            },
        )
        SettingsRow(title = stringResource(R.string.ambient_lyric_align))
        AmbientChips(
            options = ambientAlignOptions(),
            selectedIndex = AmbientAlign.entries.indexOf(style.lyricAlign),
            onSelect = { index ->
                update { it.copy(lyricAlign = AmbientAlign.entries[index]) }
            },
        )
        SettingsSubRow(
            title = stringResource(R.string.ambient_lyric_bold),
            checked = style.lyricBold,
            onCheckedChange = { value -> update { it.copy(lyricBold = value) } },
        )
        RowDivider()
        SettingsSubRow(
            title = stringResource(R.string.ambient_uppercase_lyrics),
            checked = style.uppercaseLyrics,
            onCheckedChange = { value ->
                update { it.copy(uppercaseLyrics = value) }
            },
        )
        RowDivider()
        SettingsSubRow(
            title = stringResource(R.string.ambient_karaoke),
            subtitle = stringResource(R.string.ambient_karaoke_subtitle),
            checked = style.karaoke,
            onCheckedChange = { value -> update { it.copy(karaoke = value) } },
        )
    }
}

@Composable
internal fun AmbientColorTab(
    style: AmbientStyle,
    update: ((AmbientStyle) -> AmbientStyle) -> Unit,
    onCustomColor: (String) -> Unit,
) {
    SettingsGroup(
        header = stringResource(R.string.ambient_tab_color),
        headerTopSpacing = 6.dp,
    ) {
        SettingsRow(
            icon = SfIcons.Gradient,
            title = stringResource(R.string.ambient_text_colour),
        )
        AmbientColorSwatches(
            selectedArgb = style.textColorArgb,
            presets = AMBIENT_COLOR_PRESETS,
            onSelect = { argb -> update { it.copy(textColorArgb = argb) } },
            onCustom = { onCustomColor("text") },
        )
        RowDivider()
        SettingsRow(
            icon = SfIcons.Gradient,
            title = stringResource(R.string.ambient_accent_colour),
            subtitle = stringResource(R.string.ambient_accent_colour_subtitle),
        )
        AmbientColorSwatches(
            selectedArgb = style.accentColorArgb,
            presets = AMBIENT_COLOR_PRESETS,
            onSelect = { argb -> update { it.copy(accentColorArgb = argb) } },
            onCustom = { onCustomColor("accent") },
        )
        RowDivider()
        SettingsRow(
            icon = SfIcons.Clock,
            title = stringResource(R.string.ambient_clock_colour),
        )
        Row(
            modifier = Modifier.padding(start = 16.dp, end = 16.dp, bottom = 4.dp),
        ) {
            val following = style.clockColorArgb == 0
            Box(
                modifier = Modifier
                    .clip(RoundedCornerShape(50))
                    .background(
                        if (following) {
                            MaterialTheme.colorScheme.onBackground
                        } else {
                            MaterialTheme.colorScheme.surfaceVariant
                        },
                    )
                    .clickable {
                        if (!following) update { it.copy(clockColorArgb = 0) }
                    }
                    .padding(horizontal = 14.dp, vertical = 7.dp),
            ) {
                Text(
                    text = stringResource(R.string.ambient_clock_colour_follow),
                    fontSize = 13.sp,
                    color = if (following) {
                        MaterialTheme.colorScheme.background
                    } else {
                        MaterialTheme.colorScheme.onSurfaceVariant
                    },
                )
            }
        }
        AmbientColorSwatches(
            selectedArgb = style.clockColorArgb,
            presets = AMBIENT_COLOR_PRESETS,
            onSelect = { argb -> update { it.copy(clockColorArgb = argb) } },
            onCustom = { onCustomColor("clock") },
        )
        RowDivider()
        SettingsRow(
            icon = SfIcons.Appearance,
            title = stringResource(R.string.ambient_background_colour),
        )
        AmbientColorSwatches(
            selectedArgb = style.backgroundColorArgb,
            presets = AMBIENT_BACKGROUND_PRESETS,
            onSelect = { argb -> update { it.copy(backgroundColorArgb = argb) } },
            onCustom = { onCustomColor("background") },
        )
    }
}
