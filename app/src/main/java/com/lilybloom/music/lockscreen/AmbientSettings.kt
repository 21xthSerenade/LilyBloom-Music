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

// ---- customization ----
