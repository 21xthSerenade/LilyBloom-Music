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

private enum class AmbientTab {
    TEMPLATES, CLOCK, BACKGROUND, EFFECTS, FONT, COLOR, MOTION, LAYOUT
}

/**
 * The ambient player's own style, under its switch: a live preview over
 * the same tabs the lock-screen customizer offers.
 */
@Composable
internal fun AmbientCustomization() {
    val context = LocalContext.current
    remember(context) { AmbientPreferences.style(context) }
    val style by AmbientPreferences.style.collectAsStateWithLifecycle()
    var tabName by rememberSaveable { mutableStateOf(AmbientTab.TEMPLATES.name) }
    val tab = runCatching { AmbientTab.valueOf(tabName) }
        .getOrDefault(AmbientTab.TEMPLATES)
    var fontPopupFor by rememberSaveable { mutableStateOf<String?>(null) }
    var customColorFor by rememberSaveable { mutableStateOf<String?>(null) }

    fun update(transform: (AmbientStyle) -> AmbientStyle) {
        AmbientPreferences.setStyle(context, style.edited(transform))
    }

    fontPopupFor?.let { which ->
        LyricFontPickerPopup(
            title = stringResource(
                if (which == "clock") {
                    R.string.ambient_clock_font
                } else {
                    R.string.dynamic_island_lyric_font
                },
            ),
            selectedChoice = if (which == "clock") {
                style.clockFontChoice
            } else {
                style.fontChoice
            },
            selectedImportedPath = style.fontImportedPath,
            onSelect = { choiceId, path ->
                update {
                    if (which == "clock") {
                        it.copy(clockFontChoice = choiceId)
                    } else {
                        it.copy(
                            fontChoice = choiceId,
                            fontImportedPath = path ?: it.fontImportedPath,
                        )
                    }
                }
            },
            onDismiss = { fontPopupFor = null },
        )
    }
    customColorFor?.let { which ->
        AmbientCustomColorPopup(
            initialArgb = when (which) {
                "accent" -> style.accentColorArgb
                "clock" -> style.resolvedClockColorArgb()
                "background" -> style.backgroundColorArgb
                else -> style.textColorArgb
            },
            onPick = { argb ->
                update {
                    when (which) {
                        "accent" -> it.copy(accentColorArgb = argb)
                        "clock" -> it.copy(clockColorArgb = argb)
                        "background" -> it.copy(backgroundColorArgb = argb)
                        else -> it.copy(textColorArgb = argb)
                    }
                }
            },
            onDismiss = { customColorFor = null },
        )
    }

    SettingsGroup(
        header = stringResource(R.string.preview),
        headerTopSpacing = 26.dp,
    ) {
        AmbientPreview(style)
    }

    AmbientTabBar(tab) { tabName = it.name }

    when (tab) {
        AmbientTab.TEMPLATES -> AmbientTemplatesTab(style) { template ->
            AmbientPreferences.setStyle(
                context, AmbientTemplates.apply(template, style),
            )
        }
        AmbientTab.CLOCK -> AmbientClockTab(style, ::update)
        AmbientTab.BACKGROUND -> AmbientBackgroundTab(
            style, ::update,
        ) { customColorFor = "background" }
        AmbientTab.EFFECTS -> AmbientEffectsTab(style, ::update)
        AmbientTab.FONT -> AmbientFontTab(
            style, ::update,
        ) { which -> fontPopupFor = which }
        AmbientTab.COLOR -> AmbientColorTab(
            style, ::update,
        ) { which -> customColorFor = which }
        AmbientTab.MOTION -> AmbientMotionTab(style, ::update)
        AmbientTab.LAYOUT -> AmbientLayoutTab(style, ::update) {
            AmbientPreferences.setStyle(context, AmbientStyle())
        }
    }
}

@Composable
private fun AmbientTabBar(
    selected: AmbientTab,
    onSelect: (AmbientTab) -> Unit,
) {
    val labels = listOf(
        AmbientTab.TEMPLATES to R.string.ambient_tab_templates,
        AmbientTab.CLOCK to R.string.ambient_tab_clock,
        AmbientTab.BACKGROUND to R.string.ambient_tab_background,
        AmbientTab.EFFECTS to R.string.ambient_tab_effects,
        AmbientTab.FONT to R.string.ambient_tab_font,
        AmbientTab.COLOR to R.string.ambient_tab_color,
        AmbientTab.MOTION to R.string.ambient_tab_motion,
        AmbientTab.LAYOUT to R.string.ambient_tab_layout,
    )
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .horizontalScroll(rememberScrollState())
            .padding(horizontal = 16.dp, vertical = 14.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        for ((value, labelRes) in labels) {
            val isSelected = value == selected
            Box(
                modifier = Modifier
                    .clip(RoundedCornerShape(50))
                    .background(
                        if (isSelected) {
                            MaterialTheme.colorScheme.onBackground
                        } else {
                            MaterialTheme.colorScheme.surfaceVariant
                        },
                    )
                    .clickable { onSelect(value) }
                    .padding(horizontal = 16.dp, vertical = 8.dp),
            ) {
                Text(
                    text = stringResource(labelRes),
                    fontSize = 14.sp,
                    fontWeight = if (isSelected) {
                        FontWeight.Medium
                    } else {
                        FontWeight.Normal
                    },
                    color = if (isSelected) {
                        MaterialTheme.colorScheme.background
                    } else {
                        MaterialTheme.colorScheme.onSurfaceVariant
                    },
                )
            }
        }
    }
}

/** Wrapping choice chips for option lists too long for a segmented control. */
@Composable
internal fun AmbientChips(
    options: List<String>,
    selectedIndex: Int,
    onSelect: (Int) -> Unit,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .horizontalScroll(rememberScrollState())
            .padding(start = 16.dp, end = 16.dp, bottom = 14.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        options.forEachIndexed { index, label ->
            val isSelected = index == selectedIndex
            Box(
                modifier = Modifier
                    .clip(RoundedCornerShape(50))
                    .background(
                        if (isSelected) {
                            MaterialTheme.colorScheme.onBackground
                        } else {
                            MaterialTheme.colorScheme.surfaceVariant
                        },
                    )
                    .clickable { if (!isSelected) onSelect(index) }
                    .padding(horizontal = 14.dp, vertical = 7.dp),
            ) {
                Text(
                    text = label,
                    fontSize = 13.sp,
                    fontWeight = if (isSelected) {
                        FontWeight.Medium
                    } else {
                        FontWeight.Normal
                    },
                    color = if (isSelected) {
                        MaterialTheme.colorScheme.background
                    } else {
                        MaterialTheme.colorScheme.onSurfaceVariant
                    },
                )
            }
        }
    }
}
