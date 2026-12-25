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

/** Ambient lock-screen player switch on the Appearance page, beside Dynamic Island. */
@Composable
internal fun AmbientSettingsSection() {
    val context = LocalContext.current
    remember(context) { AmbientPreferences.isEnabled(context) }
    val enabled by AmbientPreferences.enabled.collectAsStateWithLifecycle()
    var blocked by remember {
        if (AmbientPreferences.isEnabled(context)) {
            AmbientFullScreen.ensureChannel(context)
        }
        mutableStateOf(AmbientFullScreen.blocked(context))
    }
    val fullScreenGranted = blocked != AmbientFullScreen.Blocked.FULL_SCREEN_NOT_ALLOWED &&
        AmbientFullScreen.canUse(context)
    val alertsGranted = blocked == AmbientFullScreen.Blocked.NONE ||
        blocked == AmbientFullScreen.Blocked.FULL_SCREEN_NOT_ALLOWED
    var showGuide by rememberSaveable { mutableStateOf(false) }
    var guideAwaitingReturn by rememberSaveable { mutableStateOf(false) }
    val lifecycleOwner = LocalLifecycleOwner.current
    DisposableEffect(lifecycleOwner, context) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) {
                if (AmbientPreferences.isEnabled(context)) {
                    AmbientFullScreen.ensureChannel(context)
                }
                blocked = AmbientFullScreen.blocked(context)
                if (guideAwaitingReturn) {
                    guideAwaitingReturn = false
                    if (AmbientPreferences.isEnabled(context)) {
                        showGuide = true
                    }
                }
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    fun setAmbient(value: Boolean) {
        AmbientPreferences.setEnabled(context, value)
        MediaWidget.refresh(context)
        if (value) {
            AmbientFullScreen.ensureChannel(context)
            blocked = AmbientFullScreen.blocked(context)
            val alertsNow = blocked == AmbientFullScreen.Blocked.NONE ||
                blocked == AmbientFullScreen.Blocked.FULL_SCREEN_NOT_ALLOWED
            val fullScreenNow =
                blocked != AmbientFullScreen.Blocked.FULL_SCREEN_NOT_ALLOWED &&
                    AmbientFullScreen.canUse(context)
            showGuide = !alertsNow || !fullScreenNow
        } else {
            AmbientFullScreen.cancel(context)
        }
    }

    SettingsGroup(
        footer = if (enabled) stringResource(AmbientFullScreen.oemGuidanceRes()) else null,
    ) {
        SettingsRow(
            icon = SfIcons.Clock,
            title = stringResource(R.string.ambient_display),
            subtitle = stringResource(R.string.ambient_display_subtitle),
            trailing = {
                IosSwitch(
                    checked = enabled,
                    onCheckedChange = { setAmbient(it) },
                )
            },
            onClick = { setAmbient(!enabled) },
        )
        if (enabled) {
            RowDivider()
            SettingsRow(
                icon = SfIcons.Fullscreen,
                title = stringResource(R.string.ambient_fullscreen_title),
                subtitle = if (fullScreenGranted) {
                    null
                } else {
                    stringResource(R.string.ambient_fullscreen_missing)
                },
                value = stringResource(
                    if (fullScreenGranted) R.string.enabled else R.string.off,
                ),
                onClick = {
                    if (fullScreenGranted) {
                        val intent = AmbientFullScreen.settingsIntent(context)
                            ?: AmbientFullScreen.channelSettingsIntent(context)
                        runCatching { context.startActivity(intent) }
                    } else {
                        showGuide = true
                    }
                },
            )
            RowDivider()
            SettingsRow(
                icon = Icons.Rounded.Notifications,
                title = stringResource(R.string.ambient_alerts_title),
                subtitle = if (alertsGranted) {
                    null
                } else {
                    stringResource(
                        when (blocked) {
                            AmbientFullScreen.Blocked.NOTIFICATIONS_OFF ->
                                R.string.ambient_blocked_status_off
                            AmbientFullScreen.Blocked.CHANNEL_BLOCKED ->
                                R.string.ambient_blocked_status_channel
                            AmbientFullScreen.Blocked.CHANNEL_TOO_QUIET ->
                                R.string.ambient_blocked_status_quiet
                            AmbientFullScreen.Blocked.CHANNEL_MISSING ->
                                R.string.ambient_blocked_status_missing
                            else -> R.string.ambient_alerts_missing
                        },
                    )
                },
                value = stringResource(
                    if (alertsGranted) R.string.enabled else R.string.off,
                ),
                onClick = {
                    if (alertsGranted) {
                        runCatching {
                            context.startActivity(
                                AmbientFullScreen.channelSettingsIntent(context),
                            )
                        }
                    } else {
                        showGuide = true
                    }
                },
            )
        }
    }

    AmbientCustomization()

    if (showGuide) {
        AmbientPermissionPopup(
            blocked = blocked,
            fullScreenGranted = fullScreenGranted,
            onOpenSettings = {
                val intent = when {
                    !alertsGranted ->
                        AmbientFullScreen.channelSettingsIntent(context)
                    !fullScreenGranted ->
                        AmbientFullScreen.settingsIntent(context)
                            ?: AmbientFullScreen.channelSettingsIntent(context)
                    else -> null
                }
                if (intent == null) {
                    showGuide = false
                    guideAwaitingReturn = false
                } else {
                    showGuide = false
                    guideAwaitingReturn = true
                    val opened = runCatching {
                        context.startActivity(intent)
                    }.isSuccess
                    if (!opened) {
                        guideAwaitingReturn = false
                        showGuide = true
                    }
                }
            },
            onDismiss = {
                showGuide = false
                guideAwaitingReturn = false
            },
        )
    }
}

/** A missing permission, explained in the app's own material. */
@Composable
internal fun AmbientPermissionPopup(
    blocked: AmbientFullScreen.Blocked,
    fullScreenGranted: Boolean,
    onOpenSettings: () -> Unit,
    onDismiss: () -> Unit,
) {
    val alertsGranted = blocked == AmbientFullScreen.Blocked.NONE ||
        blocked == AmbientFullScreen.Blocked.FULL_SCREEN_NOT_ALLOWED
    val stepsDone = listOf(
        alertsGranted,
        fullScreenGranted,
    )
    val currentStep = stepsDone.indexOfFirst { !it }
    val allDone = currentStep < 0
    val colors = iosMenuColors()
    val dark = MaterialTheme.colorScheme.background.luminance() < 0.5f
    Dialog(onDismissRequest = onDismiss) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .iosMenuPanel(colors = colors)
                .padding(horizontal = 24.dp, vertical = 26.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Box(
                modifier = Modifier
                    .size(56.dp)
                    .clip(CircleShape)
                    .background(
                        if (dark) Color.White.copy(alpha = 0.10f)
                        else Color.Black.copy(alpha = 0.06f),
                    ),
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    imageVector = SfIcons.Lock,
                    contentDescription = null,
                    tint = colors.label,
                    modifier = Modifier.size(26.dp),
                )
            }
            Spacer(Modifier.height(16.dp))
            Text(
                text = stringResource(
                    if (allDone) {
                        R.string.ambient_guide_done_title
                    } else {
                        R.string.ambient_blocked_title
                    },
                ),
                color = colors.label,
                fontSize = 20.sp,
                lineHeight = 24.sp,
                fontWeight = FontWeight.SemiBold,
                textAlign = TextAlign.Center,
            )
            Spacer(Modifier.height(8.dp))
            Text(
                text = stringResource(
                    if (allDone) {
                        R.string.ambient_guide_done_body
                    } else {
                        R.string.ambient_blocked_body
                    },
                ),
                color = colors.secondaryLabel,
                fontSize = 15.sp,
                lineHeight = 20.sp,
                textAlign = TextAlign.Center,
            )
            if (!allDone) {
                Spacer(Modifier.height(10.dp))
                Text(
                    text = stringResource(
                        R.string.ambient_guide_step_of,
                        currentStep + 1,
                        stepsDone.size,
                    ),
                    color = colors.secondaryLabel,
                    fontSize = 13.sp,
                    lineHeight = 18.sp,
                    fontWeight = FontWeight.Medium,
                    textAlign = TextAlign.Center,
                )
            }
            Spacer(Modifier.height(16.dp))
            AmbientGuideStep(
                text = if (
                    blocked == AmbientFullScreen.Blocked.NONE ||
                    blocked == AmbientFullScreen.Blocked.FULL_SCREEN_NOT_ALLOWED
                ) {
                    stringResource(R.string.ambient_alerts_title) +
                        ": " + stringResource(R.string.ambient_step_ready)
                } else {
                    stringResource(
                        when (blocked) {
                            AmbientFullScreen.Blocked.NOTIFICATIONS_OFF ->
                                R.string.ambient_step_notifications_off
                            AmbientFullScreen.Blocked.CHANNEL_BLOCKED ->
                                R.string.ambient_step_channel_blocked
                            AmbientFullScreen.Blocked.CHANNEL_TOO_QUIET ->
                                R.string.ambient_step_channel_quiet
                            AmbientFullScreen.Blocked.CHANNEL_MISSING ->
                                R.string.ambient_step_channel_missing
                            else -> R.string.ambient_alerts_body
                        },
                    )
                },
                done = blocked == AmbientFullScreen.Blocked.NONE ||
                    blocked == AmbientFullScreen.Blocked.FULL_SCREEN_NOT_ALLOWED,
                colors = colors,
            )
            Spacer(Modifier.height(10.dp))
            AmbientGuideStep(
                text = if (fullScreenGranted) {
                    stringResource(R.string.ambient_fullscreen_title) +
                        ": " + stringResource(R.string.ambient_step_ready)
                } else {
                    stringResource(R.string.ambient_step_fullscreen)
                },
                done = fullScreenGranted,
                colors = colors,
            )
            Spacer(Modifier.height(10.dp))
            Text(
                text = stringResource(AmbientFullScreen.oemGuidanceRes()),
                color = colors.secondaryLabel,
                fontSize = 13.sp,
                lineHeight = 18.sp,
                textAlign = TextAlign.Center,
            )
            Spacer(Modifier.height(22.dp))
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(50))
                    .background(if (dark) Color.White else Color(0xFF111318))
                    .clickable(
                        interactionSource = remember { MutableInteractionSource() },
                        indication = null,
                        onClick = onOpenSettings,
                    )
                    .padding(vertical = 14.dp),
                contentAlignment = Alignment.Center,
            ) {
                Text(
                    text = stringResource(
                        if (allDone) {
                            R.string.done
                        } else {
                            R.string.ambient_guide_continue
                        },
                    ),
                    color = if (dark) Color.Black else Color.White,
                    fontSize = 16.sp,
                    fontWeight = FontWeight.SemiBold,
                )
            }
            if (!allDone) {
                Spacer(Modifier.height(6.dp))
                Row(
                    modifier = Modifier
                        .clip(RoundedCornerShape(50))
                        .clickable(
                            interactionSource = remember { MutableInteractionSource() },
                            indication = null,
                            onClick = onDismiss,
                        )
                        .padding(horizontal = 22.dp, vertical = 10.dp),
                    horizontalArrangement = Arrangement.Center,
                ) {
                    Text(
                        text = stringResource(R.string.later),
                        color = colors.secondaryLabel,
                        fontSize = 16.sp,
                        fontWeight = FontWeight.Medium,
                    )
                }
            }
        }
    }
}

/** One guide step: a filled dot when done, a ring while it blocks. */
@Composable
private fun AmbientGuideStep(
    text: String,
    done: Boolean,
    colors: com.lilybloom.music.ui.components.IosMenuColors,
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.Top,
    ) {
        Box(
            modifier = Modifier
                .padding(top = 5.dp)
                .size(10.dp)
                .clip(CircleShape)
                .background(
                    if (done) {
                        colors.label
                    } else {
                        colors.secondaryLabel.copy(alpha = 0.35f)
                    },
                ),
        )
        Spacer(Modifier.size(12.dp))
        Text(
            text = text,
            color = if (done) colors.secondaryLabel else colors.label,
            fontSize = 14.sp,
            lineHeight = 19.sp,
            modifier = Modifier.weight(1f),
        )
    }
}


// ---- customization ----

private enum class AmbientTab {
    TEMPLATES, CLOCK, BACKGROUND, EFFECTS, FONT, COLOR, MOTION, LAYOUT
}

/**
 * The ambient player's own style, under its switch: a live preview over
 * the same tabs the lock-screen customizer offers.
 */
@Composable
private fun AmbientCustomization() {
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
private fun AmbientChips(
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

@Composable
private fun AmbientTemplatesTab(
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

private fun ambientFontWeight(weight: AmbientClockWeight): FontWeight =
    when (weight) {
        AmbientClockWeight.LIGHT -> FontWeight.Light
        AmbientClockWeight.REGULAR -> FontWeight.Normal
        AmbientClockWeight.MEDIUM -> FontWeight.Medium
        AmbientClockWeight.BOLD -> FontWeight.Bold
        AmbientClockWeight.BLACK -> FontWeight.Black
    }

private fun ambientTextAlign(align: AmbientAlign): TextAlign = when (align) {
    AmbientAlign.START -> TextAlign.Start
    AmbientAlign.CENTER -> TextAlign.Center
    AmbientAlign.END -> TextAlign.End
}

@Composable
private fun ambientAlignOptions(): List<String> = listOf(
    stringResource(R.string.ambient_align_start),
    stringResource(R.string.ambient_align_center),
    stringResource(R.string.ambient_align_end),
)

@Composable
private fun AmbientClockTab(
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

@Composable
private fun AmbientBackgroundTab(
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
private fun AmbientEffectsTab(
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

@Composable
private fun AmbientFontTab(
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
private fun AmbientColorTab(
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

@Composable
private fun AmbientMotionTab(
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
private fun AmbientLayoutTab(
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

/** The chosen face's name for the font row: built-in, imported, or app. */
@Composable
private fun ambientFontLabel(style: AmbientStyle): String {
    val context = LocalContext.current
    if (style.fontChoice == ImportedFonts.CHOICE_IMPORTED) {
        val name = remember(style.fontImportedPath) {
            ImportedFonts.list(context)
                .firstOrNull { it.path == style.fontImportedPath }?.name
        }
        return name ?: stringResource(R.string.dynamic_island_font_imported)
    }
    val font = BuiltInLyricFonts.firstOrNull { it.id == style.fontChoice }
        ?: BuiltInLyricFonts.first()
    return stringResource(font.labelRes)
}

@Composable
private fun ambientClockFontLabel(style: AmbientStyle): String {
    val font = BuiltInLyricFonts.firstOrNull { it.id == style.clockFontChoice }
        ?: BuiltInLyricFonts.first()
    return stringResource(font.labelRes)
}

/** A signed percent slider: minus to plus either side of the designed size. */
@Composable
private fun AmbientPercentSliderRow(
    title: String,
    percent: Int,
    onPercent: (Int) -> Unit,
) {
    AmbientValueSliderRow(
        title = title,
        value = percent,
        range = AmbientStyle.MIN_PERCENT..AmbientStyle.MAX_PERCENT,
        format = { AmbientStyleRender.signedPercentLabel(it) },
        onValue = onPercent,
        centreMark = true,
    )
}

/**
 * An amount slider (blur, dark overlay) shown as an absolute percent:
 * the signed style value -50..50 reads 0..100, so the thumb position
 * and the label agree.
 */
@Composable
private fun AmbientAbsolutePercentSliderRow(
    title: String,
    percent: Int,
    onPercent: (Int) -> Unit,
) {
    AmbientValueSliderRow(
        title = title,
        value = percent + 50,
        range = 0..100,
        format = { "$it%" },
        onValue = { onPercent(it - 50) },
    )
}

@Composable
private fun AmbientValueSliderRow(
    title: String,
    value: Int,
    range: IntRange,
    format: (Int) -> String,
    onValue: (Int) -> Unit,
    centreMark: Boolean = false,
) {
    val label = format(value)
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
            value = value.toFloat(),
            onValueChange = { onValue(it.roundToInt()) },
            valueRange = range.first.toFloat()..range.last.toFloat(),
            centreMark = centreMark,
            bubbleLabel = label,
        )
    }
}

/** Colour presets in one scrolling row, custom at the end. */
@Composable
private fun AmbientColorSwatches(
    selectedArgb: Int,
    presets: List<Int>,
    onSelect: (Int) -> Unit,
    onCustom: () -> Unit,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .horizontalScroll(rememberScrollState())
            .padding(start = 20.dp, end = 20.dp, bottom = 16.dp),
        horizontalArrangement = Arrangement.spacedBy(12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        presets.forEach { argb ->
            val selected = argb == selectedArgb
            Box(
                modifier = Modifier
                    .size(38.dp)
                    .clip(CircleShape)
                    .background(Color(argb))
                    .border(
                        width = if (selected) 2.5.dp else 1.dp,
                        color = if (selected) {
                            MaterialTheme.colorScheme.onBackground
                        } else {
                            MaterialTheme.colorScheme.outline.copy(alpha = 0.4f)
                        },
                        shape = CircleShape,
                    )
                    .clickable { onSelect(argb) },
                contentAlignment = Alignment.Center,
            ) {
                if (selected) {
                    Icon(
                        imageVector = SfIcons.Check,
                        contentDescription = null,
                        tint = if (Color(argb).luminance() > 0.5f) {
                            Color.Black
                        } else {
                            Color.White
                        },
                        modifier = Modifier.size(18.dp),
                    )
                }
            }
        }
        val customSelected = selectedArgb != 0 && selectedArgb !in presets
        Box(
            modifier = Modifier
                .size(38.dp)
                .clip(CircleShape)
                .background(
                    if (customSelected) {
                        Color(selectedArgb)
                    } else {
                        MaterialTheme.colorScheme.surfaceVariant
                    },
                )
                .border(
                    width = if (customSelected) 2.5.dp else 1.dp,
                    color = if (customSelected) {
                        MaterialTheme.colorScheme.onBackground
                    } else {
                        MaterialTheme.colorScheme.outline.copy(alpha = 0.4f)
                    },
                    shape = CircleShape,
                )
                .clickable { onCustom() },
            contentAlignment = Alignment.Center,
        ) {
            Icon(
                imageVector = SfIcons.Tune,
                contentDescription = stringResource(
                    R.string.dynamic_island_custom_color,
                ),
                tint = if (
                    customSelected && Color(selectedArgb).luminance() > 0.5f
                ) {
                    Color.Black
                } else if (customSelected) {
                    Color.White
                } else {
                    MaterialTheme.colorScheme.onSurfaceVariant
                },
                modifier = Modifier.size(18.dp),
            )
        }
    }
}

/** A custom colour in the app's elegant popup. */
@Composable
private fun AmbientCustomColorPopup(
    initialArgb: Int,
    onPick: (Int) -> Unit,
    onDismiss: () -> Unit,
) {
    val hsv = remember(initialArgb) {
        FloatArray(3).also { android.graphics.Color.colorToHSV(initialArgb, it) }
    }
    var hue by remember { mutableFloatStateOf(hsv[0]) }
    var saturation by remember { mutableFloatStateOf(hsv[1]) }
    var brightness by remember { mutableFloatStateOf(hsv[2]) }
    val argb = android.graphics.Color.HSVToColor(
        floatArrayOf(hue, saturation, brightness),
    )
    IosAlertPopup(onDismiss = onDismiss, widthFraction = 0.88f) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 20.dp, vertical = 19.dp),
        ) {
            Text(
                text = stringResource(R.string.dynamic_island_custom_color),
                fontSize = 17.sp,
                fontWeight = FontWeight.SemiBold,
                color = MaterialTheme.colorScheme.onSurface,
                modifier = Modifier.align(Alignment.CenterHorizontally),
            )
            Spacer(Modifier.height(14.dp))
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(56.dp)
                    .clip(RoundedCornerShape(50))
                    .background(Color(argb)),
                contentAlignment = Alignment.Center,
            ) {
                Text(
                    text = stringResource(R.string.dynamic_island_preview_lyric),
                    color = if (Color(argb).luminance() > 0.5f) {
                        Color.Black
                    } else {
                        Color.White
                    },
                    fontWeight = FontWeight.Bold,
                    maxLines = 1,
                    modifier = Modifier.padding(horizontal = 20.dp),
                )
            }
            Spacer(Modifier.height(10.dp))
            AmbientColorSlider(
                label = stringResource(R.string.dynamic_island_custom_hue),
                value = hue,
                range = 0f..360f,
                onValue = { hue = it },
            )
            AmbientColorSlider(
                label = stringResource(R.string.dynamic_island_custom_saturation),
                value = saturation,
                range = 0f..1f,
                onValue = { saturation = it },
            )
            AmbientColorSlider(
                label = stringResource(R.string.dynamic_island_custom_brightness),
                value = brightness,
                range = 0f..1f,
                onValue = { brightness = it },
            )
        }
        AlertRule()
        AlertAction(
            label = stringResource(R.string.done),
            emphasised = true,
            onClick = {
                onPick(argb)
                onDismiss()
            },
        )
        AlertRule()
        AlertAction(
            label = stringResource(R.string.cancel),
            emphasised = false,
            onClick = onDismiss,
        )
    }
}

@Composable
private fun AmbientColorSlider(
    label: String,
    value: Float,
    range: ClosedFloatingPointRange<Float>,
    onValue: (Float) -> Unit,
) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Text(
            text = label,
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.width(96.dp),
        )
        LiquidBubbleSlider(
            value = value,
            onValueChange = onValue,
            valueRange = range,
            modifier = Modifier.weight(1f),
        )
    }
}

/** The ambient screen in miniature, drawn from the style being edited. */
@Composable
private fun AmbientPreview(style: AmbientStyle) {
    val context = LocalContext.current
    val textColor = Color(style.textColorArgb)
    val accent = Color(style.accentColorArgb)
    val fontFamily = remember(style.fontChoice, style.fontImportedPath) {
        if (style.fontChoice == ImportedFonts.CHOICE_IMPORTED) {
            ImportedFonts.fontFamilyFor(style.fontImportedPath)
        } else {
            val font = BuiltInLyricFonts.firstOrNull { it.id == style.fontChoice }
                ?: BuiltInLyricFonts.first()
            builtInFontFamily(context, font)
        }
    }
    val clockFamily = remember(style.clockFontChoice) {
        val font = BuiltInLyricFonts.firstOrNull {
            it.id == style.clockFontChoice
        } ?: BuiltInLyricFonts.first()
        builtInFontFamily(context, font)
    }
    val now = remember(style) { java.util.Date() }
    val clockText = remember(style, now) {
        AmbientStyleRender.clockText(context, style, now)
    }
    val dateText = remember(style, now) {
        AmbientStyleRender.dateText(style, now)
    }
    // One sample language in every slot, never a mixed window.
    val sampleLine = stringResource(R.string.dynamic_island_preview_lyric)
    val sampleLines = List(7) { sampleLine }
    val centre = style.lineCount / 2
    val lyricScale = style.scale(style.lyricSizePercent)
    val glassModifier = if (style.glassEnabled) {
        Modifier
            .clip(
                RoundedCornerShape(
                    (24f * style.scale(style.glassCornerPercent)).dp,
                ),
            )
            .background(
                // Dark fill like the ambient screen's glass: a white
                // wash left white text unreadable over bright art.
                Color.Black.copy(
                    alpha = (0.30f * style.scale(style.glassOpacityPercent))
                        .coerceIn(0.12f, 0.55f),
                ),
            )
            .border(
                1.dp,
                Color.White.copy(alpha = 0.28f),
                RoundedCornerShape(
                    (24f * style.scale(style.glassCornerPercent)).dp,
                ),
            )
            .padding(horizontal = 16.dp, vertical = 10.dp)
    } else {
        Modifier
    }
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 16.dp)
            .clip(RoundedCornerShape(28.dp))
            .background(
                when (style.backgroundStyle) {
                    AmbientBackgroundStyle.SOLID,
                    AmbientBackgroundStyle.CARD -> Brush.verticalGradient(
                        listOf(
                            Color(style.backgroundColorArgb),
                            Color(style.backgroundColorArgb),
                        ),
                    )
                    AmbientBackgroundStyle.MONO -> Brush.verticalGradient(
                        listOf(Color(0xFF3A3F47), Color(0xFF101114)),
                    )
                    AmbientBackgroundStyle.DIM -> Brush.verticalGradient(
                        listOf(Color(0xFF2A2440), Color(0xFF0B0D14)),
                    )
                    AmbientBackgroundStyle.BLUR -> Brush.verticalGradient(
                        listOf(Color(0xFF3A4258), Color(0xFF14161D)),
                    )
                    else -> Brush.verticalGradient(
                        AmbientGradients.require(style.gradientId)
                            .colors.map { Color(it) },
                    )
                },
            ),
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(
                    horizontal = (22f * style.scale(style.edgePaddingPercent)).dp,
                    vertical = 20.dp,
                ),
            horizontalAlignment = when (style.clockAlign) {
                AmbientAlign.START -> Alignment.Start
                AmbientAlign.CENTER -> Alignment.CenterHorizontally
                AmbientAlign.END -> Alignment.End
            },
        ) {
            Column(modifier = glassModifier) {
                val clockLine: @Composable () -> Unit = {
                    if (style.showClock) {
                        Text(
                            text = clockText,
                            color = Color(style.resolvedClockColorArgb()),
                            fontFamily = clockFamily,
                            fontSize = (40f * style.scale(style.clockSizePercent) *
                                if (style.clockStyle ==
                                    AmbientClockStyle.STACKED
                                ) {
                                    0.82f
                                } else {
                                    1f
                                }).sp,
                            fontWeight = ambientFontWeight(style.clockWeight),
                            textAlign = ambientTextAlign(style.clockAlign),
                            lineHeight = 42.sp,
                            modifier = Modifier.fillMaxWidth(),
                        )
                    }
                }
                val dateLine: @Composable () -> Unit = {
                    if (style.showDate) {
                        Text(
                            text = dateText,
                            color = textColor.copy(alpha = 0.9f),
                            fontSize = (12f * style.scale(style.dateSizePercent)).sp,
                            textAlign = ambientTextAlign(style.clockAlign),
                            modifier = Modifier.fillMaxWidth(),
                        )
                    }
                }
                if (style.dateAboveClock) {
                    dateLine()
                    clockLine()
                } else {
                    clockLine()
                    dateLine()
                }
            }
            Spacer(Modifier.height(18.dp))
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .then(glassModifier),
            ) {
                for (slot in 0 until style.lineCount) {
                    val distance = kotlin.math.abs(slot - centre)
                    val raw = sampleLines[
                        (slot + (sampleLines.size - style.lineCount) / 2)
                            .coerceIn(0, sampleLines.lastIndex)
                    ]
                    val line = if (style.uppercaseLyrics) {
                        raw.uppercase()
                    } else {
                        raw
                    }
                    val weight = when {
                        distance == 0 && style.lyricBold -> FontWeight.Bold
                        distance == 0 -> FontWeight.Medium
                        else -> FontWeight.Normal
                    }
                    if (slot == centre && style.karaoke) {
                        val split = (line.length * 3 / 5)
                            .coerceIn(0, line.length)
                        Text(
                            text = buildAnnotatedString {
                                withStyle(SpanStyle(color = accent)) {
                                    append(line.substring(0, split))
                                }
                                withStyle(
                                    SpanStyle(
                                        color = textColor.copy(alpha = 0.42f),
                                    ),
                                ) {
                                    append(line.substring(split))
                                }
                            },
                            fontFamily = fontFamily,
                            fontSize = (19f * lyricScale).sp,
                            fontWeight = weight,
                            textAlign = ambientTextAlign(style.lyricAlign),
                            maxLines = 2,
                            modifier = Modifier.fillMaxWidth(),
                        )
                    } else {
                        Text(
                            text = line,
                            color = textColor.copy(
                                alpha = when (distance) {
                                    0 -> 1f
                                    1 -> 0.82f
                                    else -> 0.62f
                                },
                            ),
                            fontFamily = fontFamily,
                            fontSize = (
                                when (distance) {
                                    0 -> 19f
                                    1 -> 13f
                                    else -> 12f
                                } * lyricScale
                                ).sp,
                            fontWeight = weight,
                            textAlign = ambientTextAlign(style.lyricAlign),
                            maxLines = 1,
                            modifier = Modifier.fillMaxWidth(),
                        )
                    }
                    if (slot < style.lineCount - 1) {
                        Spacer(
                            Modifier.height(
                                (6f * style.scale(
                                    style.lyricLineSpacingPercent,
                                )).dp,
                            ),
                        )
                    }
                }
            }
            Spacer(Modifier.height(18.dp))
            if (style.showTitle) {
                Text(
                    text = stringResource(R.string.dynamic_island_preview_title),
                    color = textColor,
                    fontSize = 15.sp,
                    fontWeight = FontWeight.Medium,
                    maxLines = 1,
                    textAlign = TextAlign.Center,
                    modifier = Modifier.fillMaxWidth(),
                )
            }
            if (style.showArtist) {
                Text(
                    text = stringResource(R.string.dynamic_island_preview_artist),
                    color = textColor.copy(alpha = 0.8f),
                    fontSize = 12.sp,
                    maxLines = 1,
                    textAlign = TextAlign.Center,
                    modifier = Modifier.fillMaxWidth(),
                )
            }
            if (style.showProgress &&
                style.progressStyle != AmbientProgressStyle.HIDDEN
            ) {
                Spacer(Modifier.height(12.dp))
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(
                            when (style.progressStyle) {
                                AmbientProgressStyle.THIN -> 2.dp
                                AmbientProgressStyle.THICK -> 7.dp
                                else -> 4.dp
                            },
                        )
                        .clip(RoundedCornerShape(50))
                        .background(textColor.copy(alpha = 0.2f)),
                ) {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth(0.45f)
                            .height(
                                when (style.progressStyle) {
                                    AmbientProgressStyle.THIN -> 2.dp
                                    AmbientProgressStyle.THICK -> 7.dp
                                    else -> 4.dp
                                },
                            )
                            .clip(RoundedCornerShape(50))
                            .background(accent),
                    )
                }
            }
            Spacer(Modifier.height(14.dp))
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .then(glassModifier),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                if (style.showTranslateButton) {
                    AmbientPreviewButton(
                        SfIcons.Translate, textColor, style, size = 28.dp,
                    )
                }
                if (style.showFavoriteButton) {
                    AmbientPreviewButton(
                        SfIcons.Star, textColor, style, size = 28.dp,
                    )
                }
                Spacer(Modifier.weight(1f))
                AmbientPreviewButton(
                    Icons.Rounded.SkipPrevious, textColor, style, size = 34.dp,
                )
                AmbientPreviewButton(
                    Icons.Rounded.PlayArrow, textColor, style, size = 42.dp,
                )
                AmbientPreviewButton(
                    Icons.Rounded.SkipNext, textColor, style, size = 34.dp,
                )
                Spacer(Modifier.weight(1f))
                if (style.showShuffleButton) {
                    AmbientPreviewButton(
                        SfIcons.Shuffle, textColor, style, size = 28.dp,
                    )
                }
                if (style.showRomanizationButton) {
                    AmbientPreviewButton(
                        SfIcons.Language, textColor, style, size = 28.dp,
                    )
                }
            }
        }
    }
}

@Composable
private fun AmbientPreviewButton(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    tint: Color,
    style: AmbientStyle,
    size: androidx.compose.ui.unit.Dp = 34.dp,
) {
    val shape = when (style.transportStyle) {
        AmbientTransportStyle.SQUARE -> RoundedCornerShape(10.dp)
        AmbientTransportStyle.PILL -> RoundedCornerShape(50)
        else -> CircleShape
    }
    Box(
        modifier = Modifier
            .size(size)
            .clip(shape)
            .background(
                Color.White.copy(
                    alpha = when (style.transportStyle) {
                        AmbientTransportStyle.PLAIN -> 0f
                        AmbientTransportStyle.GLASS -> 0.16f
                        else -> 0.14f
                    },
                ),
            )
            .then(
                if (style.transportStyle == AmbientTransportStyle.GLASS) {
                    Modifier.border(1.dp, Color.White.copy(alpha = 0.35f), shape)
                } else {
                    Modifier
                },
            ),
        contentAlignment = Alignment.Center,
    ) {
        Icon(
            imageVector = icon,
            contentDescription = null,
            tint = tint,
            modifier = Modifier.size(size * 0.52f),
        )
    }
}
