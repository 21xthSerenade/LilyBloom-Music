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
import com.lilybloom.music.island.DynamicIslandNotificationListener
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

/**
 * Ambient lock-screen player switch on the Appearance page, beside
 * Dynamic Island, with the full-screen allowance and the optional
 * notification access under it.
 *
 * The toggle is the whole feature switch: on, the widgets carry the
 * ambient button and the player opens over the lock screen — by
 * itself while music plays locked, where Android allows it; off,
 * the button goes and the player will not open. Nothing else is
 * gated by it. Under the switch, the routes the automatic
 * appearance rides on carry their live status: the shared
 * accessibility service, which sees the keyguard and opens the
 * player directly and is the route that lands on phones whose lock
 * screen ignores full-screen intents, then the fallback pair, the
 * Android 14 full-screen allowance and notifications with the
 * ambient channel still at High. Turning ambient on with any step
 * unfinished opens the guide popup and walks the steps in one go:
 * each system screen returns to the popup, which re-reads every
 * allowance and offers the next unfinished step, until all of them
 * are done or the listener chooses Later. The switch still turns
 * on either way: refusing a step costs only the automatic
 * appearance. Notification access is the guide's last, optional
 * step — it only adds other apps' notification icons at the foot
 * of the player, and refusing it changes nothing else. The footer
 * names the extra lock-screen switch this phone's maker is known
 * to hide, where there is one.
 */
@Composable
internal fun AmbientSettingsSection() {
    val context = LocalContext.current
    remember(context) { AmbientPreferences.isEnabled(context) }
    val enabled by AmbientPreferences.enabled.collectAsStateWithLifecycle()
    var notificationsGranted by remember {
        mutableStateOf(AmbientNotifications.isAccessEnabled(context))
    }
    // The exact blocked state, not a pair of booleans: notifications
    // off, a blocked or quiet channel, and the full-screen allowance
    // are different fixes, and the rows and popup name the real one.
    // The channel is ensured first when ambient is on, so a missing
    // channel is created at High rather than reported as allowed.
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
    var accessibilityGranted by remember {
        mutableStateOf(AmbientLockWatcher.isServiceEnabled(context))
    }
    var showGuide by rememberSaveable { mutableStateOf(false) }
    // The one-go authorization walk: while it is active, returning
    // from a system screen reopens the guide on the next unfinished
    // step instead of dropping the listener back in Settings to
    // hunt for the next row. Saved across process death, because a
    // permission screen is exactly where the process can be killed.
    var guideAwaitingReturn by rememberSaveable { mutableStateOf(false) }
    // Returning from a system permission screen is the moment the
    // answers change, so that is when they are re-read.
    val lifecycleOwner = LocalLifecycleOwner.current
    DisposableEffect(lifecycleOwner, context) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) {
                notificationsGranted = AmbientNotifications.isAccessEnabled(context)
                accessibilityGranted = AmbientLockWatcher.isServiceEnabled(context)
                if (AmbientPreferences.isEnabled(context)) {
                    AmbientFullScreen.ensureChannel(context)
                }
                blocked = AmbientFullScreen.blocked(context)
                if (guideAwaitingReturn) {
                    // Back from a step's system screen: the walk
                    // continues in the same popup, on whatever step
                    // is still unfinished — or on the ready state
                    // when that was the last one.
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
            // The channel exists from the moment ambient is on, so
            // its status row and its system screen are real.
            AmbientFullScreen.ensureChannel(context)
            blocked = AmbientFullScreen.blocked(context)
            accessibilityGranted = AmbientLockWatcher.isServiceEnabled(context)
            // Never a silent fail: with any step unfinished the
            // automatic appearance is not whole, so the guide opens
            // at once and walks every unfinished step in one go.
            val alertsNow = blocked == AmbientFullScreen.Blocked.NONE ||
                blocked == AmbientFullScreen.Blocked.FULL_SCREEN_NOT_ALLOWED
            val fullScreenNow =
                blocked != AmbientFullScreen.Blocked.FULL_SCREEN_NOT_ALLOWED &&
                    AmbientFullScreen.canUse(context)
            notificationsGranted = AmbientNotifications.isAccessEnabled(context)
            showGuide = !accessibilityGranted || !alertsNow ||
                !fullScreenNow || !notificationsGranted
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
                icon = SfIcons.Lock,
                title = stringResource(R.string.ambient_accessibility_title),
                subtitle = stringResource(
                    if (accessibilityGranted) {
                        R.string.ambient_accessibility_subtitle
                    } else {
                        R.string.ambient_accessibility_missing
                    },
                ),
                value = stringResource(
                    if (accessibilityGranted) R.string.enabled else R.string.off,
                ),
                onClick = {
                    if (accessibilityGranted) {
                        runCatching {
                            context.startActivity(
                                AmbientLockWatcher.accessibilitySettingsIntent(),
                            )
                        }
                    } else {
                        showGuide = true
                    }
                },
            )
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
                        // Before Android 14 there is no allowance
                        // screen; the channel screen is the honest
                        // destination for this row either way.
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
        RowDivider()
        SettingsRow(
            icon = Icons.Rounded.Notifications,
            title = stringResource(R.string.ambient_notifications),
            subtitle = stringResource(R.string.ambient_notifications_subtitle),
            value = stringResource(
                if (notificationsGranted) R.string.enabled else R.string.off,
            ),
            onClick = {
                if (notificationsGranted) {
                    runCatching {
                        context.startActivity(
                            DynamicIslandNotificationListener.settingsIntent(context),
                        )
                    }
                } else {
                    showGuide = true
                }
            },
        )
    }

    AmbientCustomization()

    if (showGuide) {
        AmbientPermissionPopup(
            blocked = blocked,
            fullScreenGranted = fullScreenGranted,
            accessibilityGranted = accessibilityGranted,
            notificationsGranted = notificationsGranted,
            onOpenSettings = {
                // The first unfinished step's own system screen, in
                // the popup's order: accessibility, then the
                // notification channel, then the Android 14
                // full-screen allowance, then the optional
                // notification access for the icon row. Returning
                // reopens this popup on the next unfinished step, so
                // the whole authorization is one walk, not four
                // separate hunts through Settings.
                val intent = when {
                    !accessibilityGranted ->
                        AmbientLockWatcher.accessibilitySettingsIntent()
                    !alertsGranted ->
                        AmbientFullScreen.channelSettingsIntent(context)
                    !fullScreenGranted ->
                        AmbientFullScreen.settingsIntent(context)
                            ?: AmbientFullScreen.channelSettingsIntent(context)
                    !notificationsGranted ->
                        DynamicIslandNotificationListener.settingsIntent(context)
                    else -> null
                }
                if (intent == null) {
                    // Every step is done; the button is the way out.
                    showGuide = false
                    guideAwaitingReturn = false
                } else {
                    showGuide = false
                    guideAwaitingReturn = true
                    val opened = runCatching {
                        context.startActivity(intent)
                    }.isSuccess
                    if (!opened) {
                        // No system screen to return from: stay in
                        // the guide rather than vanishing mid-walk.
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

/**
 * A missing permission, explained in the app's own material — the iOS menu
 * panel, a neutral white pill for the way to the system screen, and
 * the maker's own extra switch named underneath — rather than a
 * system dialog. The popup is the whole walk: it names the step it
 * is on, Continue opens that step's system screen, and returning
 * lands back here on the next unfinished step until every step is
 * allowed and the popup says so. "Later" is a real answer at any
 * point: ambient stays on and still opens from a widget.
 */
@Composable
internal fun AmbientPermissionPopup(
    blocked: AmbientFullScreen.Blocked,
    fullScreenGranted: Boolean,
    accessibilityGranted: Boolean,
    notificationsGranted: Boolean,
    onOpenSettings: () -> Unit,
    onDismiss: () -> Unit,
) {
    val alertsGranted = blocked == AmbientFullScreen.Blocked.NONE ||
        blocked == AmbientFullScreen.Blocked.FULL_SCREEN_NOT_ALLOWED
    val stepsDone = listOf(
        accessibilityGranted,
        alertsGranted,
        fullScreenGranted,
        notificationsGranted,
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
            // The steps in fix order, each with its live state: the
            // accessibility service first, since it alone opens
            // ambient over the keyguard, then the fallback pair, the
            // notification channel and the full-screen allowance,
            // then the optional notification access, and the maker's
            // own switch below.
            AmbientGuideStep(
                text = if (accessibilityGranted) {
                    stringResource(R.string.ambient_accessibility_title) +
                        ": " + stringResource(R.string.ambient_step_ready)
                } else {
                    stringResource(R.string.ambient_step_accessibility)
                },
                done = accessibilityGranted,
                colors = colors,
            )
            Spacer(Modifier.height(10.dp))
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
            AmbientGuideStep(
                text = if (notificationsGranted) {
                    stringResource(R.string.ambient_notifications) +
                        ": " + stringResource(R.string.ambient_step_ready)
                } else {
                    stringResource(R.string.ambient_step_notification_icons)
                },
                done = notificationsGranted,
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
            // White neutral, the app's accent on a dark panel; near
            // black on a light one. Never the theme's purple or teal.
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

/**
 * The ambient player's own style, under its switch: a live preview
 * of the lock screen as it will look, then lyrics (face, size, line
 * count, karaoke), artwork and clock, the side buttons, and text
 * and accent colours. Every edit persists at once through
 * [AmbientPreferences.updateStyle] and ambient reads it live, so
 * the preview and a lock screen already up move together. Nothing
 * here is gated by the switch above: the style can be set before
 * ambient is ever turned on.
 */
@Composable
private fun AmbientCustomization() {
    val context = LocalContext.current
    remember(context) { AmbientPreferences.style(context) }
    val style by AmbientPreferences.style.collectAsStateWithLifecycle()
    var showFontPopup by rememberSaveable { mutableStateOf(false) }
    var customColorFor by rememberSaveable { mutableStateOf<String?>(null) }

    fun update(transform: (AmbientStyle) -> AmbientStyle) {
        AmbientPreferences.updateStyle(context, transform)
    }

    if (showFontPopup) {
        LyricFontPickerPopup(
            title = stringResource(R.string.dynamic_island_lyric_font),
            selectedChoice = style.fontChoice,
            selectedImportedPath = style.fontImportedPath,
            onSelect = { choiceId, path ->
                update {
                    it.copy(
                        fontChoice = choiceId,
                        // Keep the last imported file named while a
                        // built-in face is chosen, so picking the
                        // imported row again finds it.
                        fontImportedPath = path ?: it.fontImportedPath,
                    )
                }
            },
            onDismiss = { showFontPopup = false },
        )
    }
    customColorFor?.let { which ->
        AmbientCustomColorPopup(
            initialArgb = if (which == "accent") {
                style.accentColorArgb
            } else {
                style.textColorArgb
            },
            onPick = { argb ->
                update {
                    if (which == "accent") {
                        it.copy(accentColorArgb = argb)
                    } else {
                        it.copy(textColorArgb = argb)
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

    SettingsGroup(
        header = stringResource(R.string.ambient_lyrics_group),
        headerTopSpacing = 26.dp,
    ) {
        SettingsRow(
            icon = SfIcons.Font,
            title = stringResource(R.string.dynamic_island_lyric_font),
            value = ambientFontLabel(style),
            onClick = { showFontPopup = true },
        )
        RowDivider()
        AmbientPercentSliderRow(
            title = stringResource(R.string.dynamic_island_lyric_font_size),
            percent = style.lyricSizePercent,
            onPercent = { value -> update { it.copy(lyricSizePercent = value) } },
        )
        RowDivider()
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
        RowDivider()
        SettingsSubRow(
            title = stringResource(R.string.ambient_karaoke),
            subtitle = stringResource(R.string.ambient_karaoke_subtitle),
            checked = style.karaoke,
            onCheckedChange = { value -> update { it.copy(karaoke = value) } },
        )
    }

    SettingsGroup(
        header = stringResource(R.string.ambient_artwork_clock_group),
        headerTopSpacing = 26.dp,
    ) {
        SettingsRow(
            icon = SfIcons.Appearance,
            title = stringResource(R.string.ambient_artwork_style),
        )
        SegmentedControl(
            options = listOf(
                stringResource(R.string.widget_style_artwork_full),
                stringResource(R.string.poster_bg_blur),
            ),
            selectedIndex = AmbientArtworkStyle.entries.indexOf(style.artworkStyle),
            onSelect = { index ->
                update { it.copy(artworkStyle = AmbientArtworkStyle.entries[index]) }
            },
            modifier = Modifier.padding(start = 16.dp, end = 16.dp, bottom = 14.dp),
        )
        if (style.artworkStyle == AmbientArtworkStyle.BLUR) {
            AmbientPercentSliderRow(
                title = stringResource(R.string.ambient_blur_amount),
                percent = style.blurPercent,
                onPercent = { value -> update { it.copy(blurPercent = value) } },
            )
        }
        RowDivider()
        SettingsSubRow(
            title = stringResource(R.string.ambient_show_clock),
            checked = style.showClock,
            onCheckedChange = { value -> update { it.copy(showClock = value) } },
        )
        if (style.showClock) {
            AmbientPercentSliderRow(
                title = stringResource(R.string.ambient_clock_size),
                percent = style.clockSizePercent,
                onPercent = { value -> update { it.copy(clockSizePercent = value) } },
            )
        }
        RowDivider()
        SettingsSubRow(
            title = stringResource(R.string.ambient_show_date),
            checked = style.showDate,
            onCheckedChange = { value -> update { it.copy(showDate = value) } },
        )
        if (style.showDate) {
            AmbientPercentSliderRow(
                title = stringResource(R.string.ambient_date_size),
                percent = style.dateSizePercent,
                onPercent = { value -> update { it.copy(dateSizePercent = value) } },
            )
        }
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
        header = stringResource(R.string.ambient_colours_group),
        headerTopSpacing = 26.dp,
    ) {
        SettingsRow(
            icon = SfIcons.Gradient,
            title = stringResource(R.string.ambient_text_colour),
        )
        AmbientColorSwatches(
            selectedArgb = style.textColorArgb,
            onSelect = { argb -> update { it.copy(textColorArgb = argb) } },
            onCustom = { customColorFor = "text" },
        )
        RowDivider()
        SettingsRow(
            icon = SfIcons.Gradient,
            title = stringResource(R.string.ambient_accent_colour),
            subtitle = stringResource(R.string.ambient_accent_colour_subtitle),
        )
        AmbientColorSwatches(
            selectedArgb = style.accentColorArgb,
            onSelect = { argb -> update { it.copy(accentColorArgb = argb) } },
            onCustom = { customColorFor = "accent" },
        )
        RowDivider()
        SettingsRow(
            icon = SfIcons.Revert,
            title = stringResource(R.string.ambient_reset_style),
            onClick = { AmbientPreferences.setStyle(context, AmbientStyle()) },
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

/**
 * A signed percent slider: minus to plus either side of the designed
 * size, 0 in the centre with its mark, the liquid bubble carrying
 * the value under the finger — the studios' percent model.
 */
@Composable
private fun AmbientPercentSliderRow(
    title: String,
    percent: Int,
    onPercent: (Int) -> Unit,
) {
    val label = if (percent > 0) "+$percent%" else "$percent%"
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
            value = percent.toFloat(),
            onValueChange = { onPercent(it.roundToInt()) },
            valueRange = AmbientStyle.MIN_PERCENT.toFloat()..
                AmbientStyle.MAX_PERCENT.toFloat(),
            centreMark = true,
            bubbleLabel = label,
        )
    }
}

/** Colour presets in one scrolling row, custom at the end. */
@Composable
private fun AmbientColorSwatches(
    selectedArgb: Int,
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
        AMBIENT_COLOR_PRESETS.forEach { argb ->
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
        // Custom: the current colour when it is no preset, ringed
        // then, and always the way into the picker popup.
        val customSelected = selectedArgb !in AMBIENT_COLOR_PRESETS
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

/** The presets both colour rows offer, white first as shipped. */
private val AMBIENT_COLOR_PRESETS = listOf(
    0xFFFFFFFF.toInt(),
    0xFFFFE3B3.toInt(),
    0xFFFFC7D6.toInt(),
    0xFFFF9E9E.toInt(),
    0xFFB8F1CC.toInt(),
    0xFFA8E6E0.toInt(),
    0xFFA9D6FF.toInt(),
    0xFFC9B8FF.toInt(),
    0xFFF5C6FF.toInt(),
    0xFFD8DEE9.toInt(),
    0xFF111318.toInt(),
)

/**
 * A custom colour in the app's elegant popup: the colour previewed
 * on the lyric it will light, hue, saturation and brightness under
 * it, Done and Cancel as the popup's own actions.
 */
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

/**
 * The ambient screen in miniature, drawn from the style being
 * edited: clock and date as chosen, the lyric window at its line
 * count and face with the centre line mid-karaoke-sweep in the
 * accent colour, title and artist, progress, and the button row in
 * its real order with the hidden buttons gone. The backdrop stands
 * in for the cover — full artwork a deep gradient, blurred a
 * softer one — since the listener's actual cover is whatever is
 * playing when the phone locks.
 */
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
    val now = remember { java.util.Date() }
    val clockText = remember(now) {
        java.text.SimpleDateFormat(
            if (android.text.format.DateFormat.is24HourFormat(context)) {
                "HH:mm"
            } else {
                "h:mm"
            },
            java.util.Locale.getDefault(),
        ).format(now)
    }
    val dateText = remember(now) {
        java.text.SimpleDateFormat(
            "EEEE, d MMMM",
            java.util.Locale.getDefault(),
        ).format(now)
    }
    val sampleLines = listOf(
        stringResource(R.string.font_preview_sample),
        stringResource(R.string.dynamic_island_preview_lyric),
        stringResource(R.string.font_preview_sample),
        stringResource(R.string.dynamic_island_preview_lyric),
        stringResource(R.string.font_preview_sample),
        stringResource(R.string.dynamic_island_preview_lyric),
        stringResource(R.string.font_preview_sample),
    )
    val centre = style.lineCount / 2
    val lyricScale = style.scale(style.lyricSizePercent)
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 16.dp)
            .clip(RoundedCornerShape(28.dp))
            .background(
                Brush.verticalGradient(
                    if (style.artworkStyle == AmbientArtworkStyle.BLUR) {
                        listOf(Color(0xFF3A4258), Color(0xFF14161D))
                    } else {
                        listOf(Color(0xFF5B4A8A), Color(0xFF1B2A4A), Color(0xFF0B0D14))
                    },
                ),
            ),
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 22.dp, vertical = 20.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            if (style.showClock) {
                Text(
                    text = clockText,
                    color = textColor,
                    fontSize = (40f * style.scale(style.clockSizePercent)).sp,
                    fontWeight = FontWeight.Light,
                    maxLines = 1,
                )
            }
            if (style.showDate) {
                Text(
                    text = dateText,
                    color = textColor.copy(alpha = 0.9f),
                    fontSize = (12f * style.scale(style.dateSizePercent)).sp,
                    maxLines = 1,
                )
            }
            Spacer(Modifier.height(18.dp))
            for (slot in 0 until style.lineCount) {
                val distance = kotlin.math.abs(slot - centre)
                val line = sampleLines[
                    (slot + (sampleLines.size - style.lineCount) / 2)
                        .coerceIn(0, sampleLines.lastIndex)
                ]
                if (slot == centre && style.karaoke) {
                    // Mid-sweep: the sung half in the accent, the
                    // rest held back, as the lock screen draws it.
                    val split = (line.length * 3 / 5).coerceIn(0, line.length)
                    Text(
                        text = buildAnnotatedString {
                            withStyle(SpanStyle(color = accent)) {
                                append(line.substring(0, split))
                            }
                            withStyle(
                                SpanStyle(color = textColor.copy(alpha = 0.42f)),
                            ) {
                                append(line.substring(split))
                            }
                        },
                        fontFamily = fontFamily,
                        fontSize = (19f * lyricScale).sp,
                        fontWeight = FontWeight.Medium,
                        textAlign = TextAlign.Center,
                        maxLines = 2,
                    )
                } else {
                    Text(
                        text = line,
                        color = textColor.copy(
                            alpha = when (distance) {
                                0 -> 1f
                                1 -> 0.7f
                                else -> 0.45f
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
                        fontWeight = if (distance == 0) {
                            FontWeight.Medium
                        } else {
                            FontWeight.Normal
                        },
                        textAlign = TextAlign.Center,
                        maxLines = 1,
                    )
                }
                if (slot < style.lineCount - 1) {
                    Spacer(Modifier.height(6.dp))
                }
            }
            Spacer(Modifier.height(18.dp))
            Text(
                text = stringResource(R.string.dynamic_island_preview_title),
                color = textColor,
                fontSize = 15.sp,
                fontWeight = FontWeight.Medium,
                maxLines = 1,
            )
            Text(
                text = stringResource(R.string.dynamic_island_preview_artist),
                color = textColor.copy(alpha = 0.8f),
                fontSize = 12.sp,
                maxLines = 1,
            )
            Spacer(Modifier.height(12.dp))
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(4.dp)
                    .clip(RoundedCornerShape(50))
                    .background(textColor.copy(alpha = 0.2f)),
            ) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth(0.45f)
                        .height(4.dp)
                        .clip(RoundedCornerShape(50))
                        .background(accent),
                )
            }
            Spacer(Modifier.height(14.dp))
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                if (style.showTranslateButton) {
                    AmbientPreviewButton(SfIcons.Translate, textColor)
                }
                if (style.showFavoriteButton) {
                    AmbientPreviewButton(SfIcons.Star, textColor)
                }
                Spacer(Modifier.weight(1f))
                AmbientPreviewButton(Icons.Rounded.SkipPrevious, textColor, size = 40.dp)
                AmbientPreviewButton(Icons.Rounded.PlayArrow, textColor, size = 48.dp)
                AmbientPreviewButton(Icons.Rounded.SkipNext, textColor, size = 40.dp)
                Spacer(Modifier.weight(1f))
                if (style.showShuffleButton) {
                    AmbientPreviewButton(SfIcons.Shuffle, textColor)
                }
                if (style.showRomanizationButton) {
                    AmbientPreviewButton(SfIcons.Language, textColor)
                }
            }
        }
    }
}

@Composable
private fun AmbientPreviewButton(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    tint: Color,
    size: androidx.compose.ui.unit.Dp = 34.dp,
) {
    Box(
        modifier = Modifier
            .size(size)
            .clip(CircleShape)
            .background(Color.White.copy(alpha = 0.14f)),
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
