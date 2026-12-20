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

/**
 * Ambient lock-screen player switch on the Appearance page, beside
 * Dynamic Island, with the full-screen allowance and the optional
 * notification access under it.
 *
 * The toggle is the whole feature switch: on, the widgets carry the
 * ambient button and the player opens over the lock screen — by
 * itself while music plays locked, where Android allows it; off,
 * the button goes and the player will not open. Nothing else is
 * gated by it. Under the switch, the two permissions the automatic
 * appearance rides on carry their live status: the Android 14
 * full-screen allowance, and notifications with the ambient
 * channel still at High. Turning ambient on without either
 * explains itself in a popup and routes to the system screen, but
 * the switch still turns on: refusing either costs only the
 * automatic appearance. Notification access is
 * separate and optional — it only adds other apps' notification
 * icons at the foot of the player, and refusing it changes nothing
 * else. The footer names the extra lock-screen switch this phone's
 * maker is known to hide, where there is one.
 */
@Composable
internal fun AmbientSettingsSection() {
    val context = LocalContext.current
    remember(context) { AmbientPreferences.isEnabled(context) }
    val enabled by AmbientPreferences.enabled.collectAsStateWithLifecycle()
    var notificationsGranted by remember {
        mutableStateOf(AmbientNotifications.isAccessEnabled(context))
    }
    var fullScreenGranted by remember {
        mutableStateOf(AmbientFullScreen.canUse(context))
    }
    var alertsGranted by remember {
        mutableStateOf(AmbientFullScreen.alertsAllowed(context))
    }
    // Which missing permission the popup explains: the full-screen
    // allowance, or notifications at High. Null is no popup.
    var permissionPopup by remember { mutableStateOf<String?>(null) }
    // Returning from a system permission screen is the moment the
    // answers change, so that is when they are re-read.
    val lifecycleOwner = LocalLifecycleOwner.current
    DisposableEffect(lifecycleOwner, context) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) {
                notificationsGranted = AmbientNotifications.isAccessEnabled(context)
                fullScreenGranted = AmbientFullScreen.canUse(context)
                alertsGranted = AmbientFullScreen.alertsAllowed(context)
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
            alertsGranted = AmbientFullScreen.alertsAllowed(context)
            fullScreenGranted = AmbientFullScreen.canUse(context)
            permissionPopup = when {
                !alertsGranted -> "alerts"
                !fullScreenGranted -> "fullscreen"
                else -> null
            }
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
                        // Before Android 14 there is no allowance
                        // screen; the channel screen is the honest
                        // destination for this row either way.
                        val intent = AmbientFullScreen.settingsIntent(context)
                            ?: AmbientFullScreen.channelSettingsIntent(context)
                        runCatching { context.startActivity(intent) }
                    } else {
                        permissionPopup = "fullscreen"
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
                    stringResource(R.string.ambient_alerts_missing)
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
                        permissionPopup = "alerts"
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
                runCatching {
                    context.startActivity(
                        DynamicIslandNotificationListener.settingsIntent(context),
                    )
                }
            },
        )
    }

    permissionPopup?.let { kind ->
        AmbientPermissionPopup(
            titleRes = if (kind == "alerts") {
                R.string.ambient_alerts_title
            } else {
                R.string.ambient_fullscreen_title
            },
            bodyRes = if (kind == "alerts") {
                R.string.ambient_alerts_body
            } else {
                R.string.ambient_fullscreen_body
            },
            onOpenSettings = {
                permissionPopup = null
                val intent = if (kind == "alerts") {
                    AmbientFullScreen.channelSettingsIntent(context)
                } else {
                    AmbientFullScreen.settingsIntent(context)
                }
                intent?.let { runCatching { context.startActivity(it) } }
            },
            onDismiss = { permissionPopup = null },
        )
    }
}

/**
 * A missing permission, explained in the app's own material — the iOS menu
 * panel, a neutral white pill for the way to the system screen, and
 * the maker's own extra switch named underneath — rather than a
 * system dialog. "Later" is a real answer: ambient stays on and
 * still opens from a widget.
 */
@Composable
private fun AmbientPermissionPopup(
    titleRes: Int,
    bodyRes: Int,
    onOpenSettings: () -> Unit,
    onDismiss: () -> Unit,
) {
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
                text = stringResource(titleRes),
                color = colors.label,
                fontSize = 20.sp,
                lineHeight = 24.sp,
                fontWeight = FontWeight.SemiBold,
                textAlign = TextAlign.Center,
            )
            Spacer(Modifier.height(8.dp))
            Text(
                text = stringResource(bodyRes),
                color = colors.secondaryLabel,
                fontSize = 15.sp,
                lineHeight = 20.sp,
                textAlign = TextAlign.Center,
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
                    text = stringResource(R.string.ambient_fullscreen_open_settings),
                    color = if (dark) Color.Black else Color.White,
                    fontSize = 16.sp,
                    fontWeight = FontWeight.SemiBold,
                )
            }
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
