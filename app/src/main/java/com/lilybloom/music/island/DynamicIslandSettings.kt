package com.lilybloom.music.island

import android.content.Intent
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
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
import androidx.compose.ui.platform.LocalContext
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.lilybloom.music.R
import com.lilybloom.music.ui.components.AlertAction
import com.lilybloom.music.ui.components.AlertRule
import com.lilybloom.music.ui.components.IosAlertPopup
import com.lilybloom.music.ui.components.IosSwitch
import com.lilybloom.music.ui.icons.SfIcons
import com.lilybloom.music.ui.screens.RowDivider
import com.lilybloom.music.ui.screens.SegmentedControl
import com.lilybloom.music.ui.screens.SettingsGroup
import com.lilybloom.music.ui.screens.SettingsRow
import com.lilybloom.music.ui.screens.SettingsSubRow
import com.lilybloom.music.ui.screens.SliderRow
import kotlin.math.roundToInt

/** The Dynamic Island's corner of Settings, on the Appearance page. */
@Composable
internal fun DynamicIslandSettingsSection() {
    val context = LocalContext.current
    remember(context) { DynamicIslandPreferences.load(context) }
    val settings by DynamicIslandPreferences.settings.collectAsStateWithLifecycle()
    var accessibilityEnabled by remember {
        mutableStateOf(DynamicIslandController.isAccessibilityEnabled(context))
    }
    var overlayGranted by remember {
        mutableStateOf(DynamicIslandHost.canDrawSystemOverlay(context))
    }
    var notificationsGranted by remember {
        mutableStateOf(DynamicIslandNotificationListener.isEnabled(context))
    }
    var showPermissionDialog by remember { mutableStateOf(false) }
    var showHostPopup by remember { mutableStateOf(false) }
    var showIdlePopup by remember { mutableStateOf(false) }
    var gesturePopup by remember { mutableStateOf<String?>(null) }

    val detection = remember(context) { DynamicIslandHost.detect(context) }
    val resolvedHost = DynamicIslandHost.resolve(context, settings.hostMode)
    val permissionMissing = settings.enabled && when (resolvedHost) {
        DynamicIslandResolvedHost.SYSTEM_OVERLAY -> !overlayGranted
        DynamicIslandResolvedHost.ACCESSIBILITY -> !accessibilityEnabled
    }

    val lifecycleOwner = LocalLifecycleOwner.current
    DisposableEffect(lifecycleOwner, context) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) {
                runCatching {
                    accessibilityEnabled =
                        DynamicIslandController.isAccessibilityEnabled(context)
                }
                overlayGranted = DynamicIslandHost.canDrawSystemOverlay(context)
                runCatching {
                    notificationsGranted =
                        DynamicIslandNotificationListener.isEnabled(context)
                }
                DynamicIslandController.ensureStarted(context)
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    fun setEnabled(enabled: Boolean) {
        DynamicIslandPreferences.update(context) { it.copy(enabled = enabled) }
        if (enabled) {
            val granted = when (
                DynamicIslandHost.resolve(context, settings.hostMode)
            ) {
                DynamicIslandResolvedHost.SYSTEM_OVERLAY ->
                    DynamicIslandHost.canDrawSystemOverlay(context)
                DynamicIslandResolvedHost.ACCESSIBILITY ->
                    DynamicIslandController.isAccessibilityEnabled(context)
            }
            if (granted) {
                DynamicIslandController.ensureStarted(context)
            } else {
                showPermissionDialog = true
            }
        } else {
            DynamicIslandController.stop(context)
        }
    }

    if (showPermissionDialog) {
        val systemHost = resolvedHost == DynamicIslandResolvedHost.SYSTEM_OVERLAY
        IosAlertPopup(onDismiss = { showPermissionDialog = false }) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 19.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                Text(
                    text = stringResource(
                        if (systemHost) {
                            R.string.dynamic_island_overlay_permission_title
                        } else {
                            R.string.dynamic_island_permission_title
                        },
                    ),
                    style = MaterialTheme.typography.bodyLarge.copy(
                        fontSize = 17.sp,
                        fontWeight = FontWeight.W600,
                    ),
                    color = MaterialTheme.colorScheme.onSurface,
                    textAlign = TextAlign.Center,
                )
                Text(
                    text = stringResource(
                        if (systemHost) {
                            R.string.dynamic_island_overlay_permission_body
                        } else {
                            R.string.dynamic_island_permission_body
                        },
                    ),
                    modifier = Modifier.padding(top = 4.dp),
                    style = MaterialTheme.typography.bodyMedium.copy(
                        fontSize = 13.sp,
                        lineHeight = 17.sp,
                    ),
                    color = MaterialTheme.colorScheme.onSurface,
                    textAlign = TextAlign.Center,
                )
            }
            AlertRule()
            AlertAction(
                label = stringResource(
                    if (systemHost) {
                        R.string.dynamic_island_overlay_permission_grant
                    } else {
                        R.string.dynamic_island_permission_grant
                    },
                ),
                emphasised = true,
                onClick = {
                    showPermissionDialog = false
                    val intent = if (systemHost) {
                        DynamicIslandHost.systemOverlaySettingsIntent(context)
                    } else {
                        DynamicIslandController.accessibilitySettingsIntent()
                    }
                    val launched = runCatching {
                        context.startActivity(intent)
                    }.isSuccess
                    if (!launched) {
                        runCatching {
                            context.startActivity(
                                Intent(intent)
                                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
                            )
                        }
                    }
                },
            )
            AlertRule()
            AlertAction(
                label = stringResource(R.string.dynamic_island_permission_later),
                emphasised = false,
                onClick = { showPermissionDialog = false },
            )
        }
    }

    if (showIdlePopup) {
        ChoicePopup(
            title = stringResource(R.string.island_idle_hide),
            subtitle = stringResource(R.string.island_idle_hide_subtitle),
            options = IslandIdleTimeout.entries.map { stringResource(it.labelRes()) },
            selectedIndex = IslandIdleTimeout.entries.indexOf(settings.idleTimeout),
            onSelect = { index ->
                showIdlePopup = false
                DynamicIslandPreferences.update(context) {
                    it.copy(idleTimeout = IslandIdleTimeout.entries[index])
                }
            },
            onDismiss = { showIdlePopup = false },
        )
    }

    when (gesturePopup) {
        "tap" -> ChoicePopup(
            title = stringResource(R.string.dynamic_island_gesture_tap),
            subtitle = null,
            options = IslandTapAction.entries.map { stringResource(it.labelRes()) },
            selectedIndex = IslandTapAction.entries.indexOf(settings.tapAction),
            onSelect = { index ->
                gesturePopup = null
                DynamicIslandPreferences.update(context) {
                    it.copy(tapAction = IslandTapAction.entries[index])
                }
            },
            onDismiss = { gesturePopup = null },
        )
        "drag" -> ChoicePopup(
            title = stringResource(R.string.dynamic_island_gesture_drag),
            subtitle = null,
            options = IslandDragAction.entries.map { stringResource(it.labelRes()) },
            selectedIndex = IslandDragAction.entries.indexOf(settings.dragAction),
            onSelect = { index ->
                gesturePopup = null
                DynamicIslandPreferences.update(context) {
                    it.copy(dragAction = IslandDragAction.entries[index])
                }
            },
            onDismiss = { gesturePopup = null },
        )
        "flick" -> ChoicePopup(
            title = stringResource(R.string.dynamic_island_gesture_flick),
            subtitle = null,
            options = IslandFlickAction.entries.map { stringResource(it.labelRes()) },
            selectedIndex = IslandFlickAction.entries.indexOf(settings.flickAction),
            onSelect = { index ->
                gesturePopup = null
                DynamicIslandPreferences.update(context) {
                    it.copy(flickAction = IslandFlickAction.entries[index])
                }
            },
            onDismiss = { gesturePopup = null },
        )
    }

    SettingsGroup(
        header = stringResource(R.string.dynamic_island),
        footer = stringResource(R.string.dynamic_island_footer),
        headerTopSpacing = 26.dp,
    ) {
        SettingsRow(
            icon = SfIcons.MusicNote,
            title = stringResource(R.string.dynamic_island),
            subtitle = stringResource(R.string.dynamic_island_subtitle),
            trailing = {
                IosSwitch(checked = settings.enabled, onCheckedChange = ::setEnabled)
            },
            onClick = { setEnabled(!settings.enabled) },
        )
        if (permissionMissing) {
            RowDivider()
            SettingsRow(
                icon = SfIcons.VisibilityOff,
                title = stringResource(R.string.dynamic_island_permission_needed),
                subtitle = stringResource(R.string.dynamic_island_permission_needed_subtitle),
                onClick = { showPermissionDialog = true },
            )
        }
        if (settings.enabled) {
            RowDivider()
            SettingsRow(
                icon = SfIcons.Appearance,
                title = stringResource(R.string.dynamic_island_preset),
            )
            SegmentedControl(
                options = DynamicIslandPreset.entries.map { stringResource(it.labelRes()) },
                selectedIndex = DynamicIslandPreset.entries.indexOf(settings.preset),
                onSelect = { index ->
                    DynamicIslandPreferences.update(context) {
                        it.copy(preset = DynamicIslandPreset.entries[index])
                    }
                },
                modifier = Modifier.padding(start = 16.dp, end = 16.dp, bottom = 14.dp),
            )
            RowDivider()
            SliderRow(
                icon = SfIcons.Fullscreen,
                title = stringResource(R.string.dynamic_island_size),
                value = "${(settings.sizeScale * 100).roundToInt()}%",
                sliderValue = settings.sizeScale,
                onSliderValue = { value ->
                    DynamicIslandPreferences.update(context) { it.copy(sizeScale = value) }
                },
                valueRange = DynamicIslandPreferences.MIN_SIZE..DynamicIslandPreferences.MAX_SIZE,
                steps = 8,
                centeredNeutralValue = 1f,
                valueStep = 0.05f,
            )
            RowDivider()
            SettingsRow(
                icon = SfIcons.Tune,
                title = stringResource(R.string.dynamic_island_calibration),
                subtitle = stringResource(R.string.dynamic_island_calibration_subtitle),
            )
            CalibrationRow(
                title = stringResource(R.string.dynamic_island_offset_x),
                valueDp = settings.calibrationOffsetXDp,
                range = DynamicIslandPreferences.MIN_CAL_OFFSET_X..
                    DynamicIslandPreferences.MAX_CAL_OFFSET_X,
                onValueDp = { value ->
                    DynamicIslandPreferences.update(context) {
                        it.copy(calibrationOffsetXDp = value)
                    }
                },
            )
            CalibrationRow(
                title = stringResource(R.string.dynamic_island_offset_y),
                valueDp = settings.calibrationOffsetYDp,
                range = DynamicIslandPreferences.MIN_CAL_OFFSET_Y..
                    DynamicIslandPreferences.MAX_CAL_OFFSET_Y,
                onValueDp = { value ->
                    DynamicIslandPreferences.update(context) {
                        it.copy(calibrationOffsetYDp = value)
                    }
                },
            )
            RowDivider()
            SettingsRow(
                icon = SfIcons.Tune,
                title = stringResource(R.string.dynamic_island_gestures),
            )
            SettingsRow(
                icon = SfIcons.MusicNote,
                title = stringResource(R.string.dynamic_island_gesture_tap),
                value = stringResource(settings.tapAction.labelRes()),
                onClick = { gesturePopup = "tap" },
            )
            SettingsRow(
                icon = SfIcons.MusicNote,
                title = stringResource(R.string.dynamic_island_gesture_drag),
                value = stringResource(settings.dragAction.labelRes()),
                onClick = { gesturePopup = "drag" },
            )
            SettingsRow(
                icon = SfIcons.MusicNote,
                title = stringResource(R.string.dynamic_island_gesture_flick),
                value = stringResource(settings.flickAction.labelRes()),
                onClick = { gesturePopup = "flick" },
            )
            SettingsSubRow(
                title = stringResource(R.string.dynamic_island_reduce_animation),
                subtitle = stringResource(R.string.dynamic_island_reduce_animation_subtitle),
                checked = settings.reduceAnimation,
                onCheckedChange = { value ->
                    DynamicIslandPreferences.update(context) {
                        it.copy(reduceAnimation = value)
                    }
                },
            )
            SettingsRow(
                icon = SfIcons.Clock,
                title = stringResource(R.string.island_idle_hide),
                subtitle = stringResource(R.string.island_idle_hide_subtitle),
                value = stringResource(settings.idleTimeout.labelRes()),
                onClick = { showIdlePopup = true },
            )
        }
    }

    if (settings.enabled) {
        IslandStateStyleGroup(
            title = stringResource(R.string.dynamic_island_mini),
            subtitle = stringResource(R.string.dynamic_island_mini_subtitle),
            style = settings.mini,
            isMini = true,
            onStyle = { transform ->
                DynamicIslandPreferences.update(context) {
                    it.copy(mini = transform(it.mini))
                }
            },
            onReset = {
                DynamicIslandPreferences.update(context) {
                    it.copy(mini = IslandStateStyle.MINI)
                }
            },
        )
        IslandStateStyleGroup(
            title = stringResource(R.string.dynamic_island_expanded),
            subtitle = stringResource(R.string.dynamic_island_expanded_subtitle),
            style = settings.expanded,
            isMini = false,
            onStyle = { transform ->
                DynamicIslandPreferences.update(context) {
                    it.copy(expanded = transform(it.expanded))
                }
            },
            onReset = {
                DynamicIslandPreferences.update(context) {
                    it.copy(expanded = IslandStateStyle.EXPANDED)
                }
            },
        )
    }
}
