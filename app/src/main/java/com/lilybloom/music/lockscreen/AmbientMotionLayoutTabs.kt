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
internal fun AmbientMotionTab(
    style: AmbientStyle,
    update: ((AmbientStyle) -> AmbientStyle) -> Unit,
) {
    SettingsGroup(
        header = stringResource(R.string.ambient_tab_motion),
        headerTopSpacing = 6.dp,
    ) {
        SettingsRow(
            icon = SfIcons.Animation,
            title = stringResource(R.string.ambient_motion_style),
        )
        AmbientChips(
            options = listOf(
                stringResource(R.string.ambient_motion_roll),
                stringResource(R.string.ambient_motion_fade),
                stringResource(R.string.ambient_motion_slide),
                stringResource(R.string.ambient_motion_scale),
                stringResource(R.string.ambient_motion_none),
            ),
            selectedIndex = AmbientMotionStyle.entries.indexOf(style.motionStyle),
            onSelect = { index ->
                update { it.copy(motionStyle = AmbientMotionStyle.entries[index]) }
            },
        )
        AmbientPercentSliderRow(
            title = stringResource(R.string.ambient_motion_speed),
            percent = style.motionSpeedPercent,
            onPercent = { value ->
                update { it.copy(motionSpeedPercent = value) }
            },
        )
        SettingsRow(title = stringResource(R.string.ambient_entrance))
        SegmentedControl(
            options = listOf(
                stringResource(R.string.ambient_entrance_none),
                stringResource(R.string.ambient_entrance_fade),
                stringResource(R.string.ambient_entrance_rise),
            ),
            selectedIndex = AmbientEntranceStyle.entries
                .indexOf(style.entranceStyle),
            onSelect = { index ->
                update {
                    it.copy(entranceStyle = AmbientEntranceStyle.entries[index])
                }
            },
            modifier = Modifier.padding(start = 16.dp, end = 16.dp, bottom = 14.dp),
        )
        SettingsSubRow(
            title = stringResource(R.string.ambient_ken_burns),
            subtitle = stringResource(R.string.ambient_ken_burns_subtitle),
            checked = style.kenBurns,
            onCheckedChange = { value -> update { it.copy(kenBurns = value) } },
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
internal fun AmbientLayoutTab(
    style: AmbientStyle,
    update: ((AmbientStyle) -> AmbientStyle) -> Unit,
    onReset: () -> Unit,
) {
    SettingsGroup(
        header = stringResource(R.string.ambient_tab_layout),
        headerTopSpacing = 6.dp,
    ) {
        SettingsRow(title = stringResource(R.string.ambient_transport_style))
        AmbientChips(
            options = listOf(
                stringResource(R.string.ambient_transport_circle),
                stringResource(R.string.ambient_transport_glass),
                stringResource(R.string.ambient_transport_plain),
                stringResource(R.string.ambient_transport_square),
                stringResource(R.string.ambient_transport_pill),
            ),
            selectedIndex = AmbientTransportStyle.entries
                .indexOf(style.transportStyle),
            onSelect = { index ->
                update {
                    it.copy(transportStyle = AmbientTransportStyle.entries[index])
                }
            },
        )
        SettingsSubRow(
            title = stringResource(R.string.ambient_show_progress),
            checked = style.showProgress,
            onCheckedChange = { value -> update { it.copy(showProgress = value) } },
        )
        if (style.showProgress) {
            SettingsRow(title = stringResource(R.string.ambient_progress_style))
            AmbientChips(
                options = listOf(
                    stringResource(R.string.ambient_progress_bar),
                    stringResource(R.string.ambient_progress_thin),
                    stringResource(R.string.ambient_progress_thick),
                    stringResource(R.string.ambient_progress_hidden),
                ),
                selectedIndex = AmbientProgressStyle.entries
                    .indexOf(style.progressStyle),
                onSelect = { index ->
                    update {
                        it.copy(
                            progressStyle = AmbientProgressStyle.entries[index],
                        )
                    }
                },
            )
        }
        AmbientPercentSliderRow(
            title = stringResource(R.string.ambient_edge_padding),
            percent = style.edgePaddingPercent,
            onPercent = { value -> update { it.copy(edgePaddingPercent = value) } },
        )
        SettingsSubRow(
            title = stringResource(R.string.ambient_show_title),
            checked = style.showTitle,
            onCheckedChange = { value -> update { it.copy(showTitle = value) } },
        )
        RowDivider()
        SettingsSubRow(
            title = stringResource(R.string.ambient_show_artist),
            checked = style.showArtist,
            onCheckedChange = { value -> update { it.copy(showArtist = value) } },
        )
        RowDivider()
        SettingsSubRow(
            title = stringResource(R.string.ambient_show_notifications),
            checked = style.showNotifications,
            onCheckedChange = { value ->
                update { it.copy(showNotifications = value) }
            },
        )
        RowDivider()
        SettingsSubRow(
            title = stringResource(R.string.ambient_show_close_button),
            checked = style.showCloseButton,
            onCheckedChange = { value ->
                update { it.copy(showCloseButton = value) }
            },
        )
    }

    SettingsGroup(
        header = stringResource(R.string.ambient_buttons_group),
        footer = stringResource(R.string.ambient_buttons_footer),
        headerTopSpacing = 26.dp,
    ) {
        SettingsSubRow(
            title = stringResource(R.string.ambient_show_translate_button),
            checked = style.showTranslateButton,
            onCheckedChange = { value ->
                update { it.copy(showTranslateButton = value) }
            },
        )
        RowDivider()
        SettingsSubRow(
            title = stringResource(R.string.ambient_show_favorite_button),
            checked = style.showFavoriteButton,
            onCheckedChange = { value ->
                update { it.copy(showFavoriteButton = value) }
            },
        )
        RowDivider()
        SettingsSubRow(
            title = stringResource(R.string.ambient_show_shuffle_button),
            checked = style.showShuffleButton,
            onCheckedChange = { value ->
                update { it.copy(showShuffleButton = value) }
            },
        )
        RowDivider()
        SettingsSubRow(
            title = stringResource(R.string.ambient_show_romanization_button),
            checked = style.showRomanizationButton,
            onCheckedChange = { value ->
                update { it.copy(showRomanizationButton = value) }
            },
        )
    }

    SettingsGroup(
        header = stringResource(R.string.ambient_gestures_group),
        headerTopSpacing = 26.dp,
    ) {
        SettingsSubRow(
            title = stringResource(R.string.ambient_long_press_customize),
            subtitle = stringResource(
                R.string.ambient_long_press_customize_subtitle,
            ),
            checked = style.longPressCustomize,
            onCheckedChange = { value ->
                update { it.copy(longPressCustomize = value) }
            },
        )
        RowDivider()
        SettingsSubRow(
            title = stringResource(R.string.ambient_double_tap_keyguard),
            subtitle = stringResource(
                R.string.ambient_double_tap_keyguard_subtitle,
            ),
            checked = style.doubleTapToKeyguard,
            onCheckedChange = { value ->
                update { it.copy(doubleTapToKeyguard = value) }
            },
        )
        RowDivider()
        SettingsSubRow(
            title = stringResource(R.string.ambient_haptics),
            checked = style.haptics,
            onCheckedChange = { value -> update { it.copy(haptics = value) } },
        )
        RowDivider()
        SettingsRow(
            icon = SfIcons.Revert,
            title = stringResource(R.string.ambient_reset_style),
            onClick = onReset,
        )
    }
}
