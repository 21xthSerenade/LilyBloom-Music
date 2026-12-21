package com.lilybloom.music.island

import android.content.Intent
import android.graphics.Color as AndroidColor
import android.provider.OpenableColumns
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Notifications
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.platform.LocalContext
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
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

/**
 * The Dynamic Island's corner of Settings, on the Appearance page.
 *
 * The host is detected first: a phone with a built-in island system runs
 * the island in the plain system overlay (draw-over-other-apps only, no
 * accessibility service), everything else takes the accessibility overlay,
 * and the listener can override either way from the host popup. Each
 * permission is asked for politely and only from here; refusing leaves the
 * choice saved, a quiet "permission needed" row, and the rest of the app
 * exactly as usable as before. Nothing nags from anywhere else.
 *
 * The mini pill and the expanded card are styled separately and in full:
 * each has its own group below with its own live preview, colour presets
 * plus a custom picker, size, radius, position offsets, opacity, liquid
 * glass, shape, artwork, waveform, one lyric line with its own font and
 * size, title, artist, transport, progress, and spring. Automatic
 * calibration from the cutout and status bar stays the base every size
 * and offset adjusts.
 */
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

    // Returning from a system permission screen is the moment the answer
    // changes, so that is when it is re-read and the island started.
    val lifecycleOwner = LocalLifecycleOwner.current
    DisposableEffect(lifecycleOwner, context) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) {
                // Each read is guarded on its own so one failing can
                // never stop the overlay re-read and engine start that
                // returning from the grant screen exists to trigger.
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
        // The popup rule: the updater alert's card, never a stock
        // Android AlertDialog.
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
                    // Normally the composition context is the activity
                    // and this opens in its task, so Back returns here
                    // and ON_RESUME starts the engine. If a wrapped or
                    // non-activity context ever refuses that, retry in
                    // a new task rather than silently doing nothing.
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

    if (showHostPopup) {
        ChoicePopup(
            title = stringResource(R.string.dynamic_island_host),
            subtitle = stringResource(
                if (detection.builtInIslandLikely) {
                    R.string.dynamic_island_host_detected_system
                } else {
                    R.string.dynamic_island_host_detected_accessibility
                },
                detection.manufacturer.ifBlank { "Android" },
            ),
            options = DynamicIslandHostMode.entries.map { stringResource(it.labelRes()) },
            selectedIndex = DynamicIslandHostMode.entries.indexOf(settings.hostMode),
            onSelect = { index ->
                showHostPopup = false
                DynamicIslandPreferences.update(context) {
                    it.copy(hostMode = DynamicIslandHostMode.entries[index])
                }
                DynamicIslandController.ensureStarted(context)
            },
            onDismiss = { showHostPopup = false },
        )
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
                title = stringResource(R.string.dynamic_island_host),
                subtitle = stringResource(
                    if (detection.builtInIslandLikely) {
                        R.string.dynamic_island_host_detected_system
                    } else {
                        R.string.dynamic_island_host_detected_accessibility
                    },
                    detection.manufacturer.ifBlank { "Android" },
                ),
                value = stringResource(settings.hostMode.labelRes()),
                onClick = { showHostPopup = true },
            )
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
            onStyle = { style ->
                DynamicIslandPreferences.update(context) { it.copy(mini = style) }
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
            onStyle = { style ->
                DynamicIslandPreferences.update(context) { it.copy(expanded = style) }
            },
            onReset = {
                DynamicIslandPreferences.update(context) {
                    it.copy(expanded = IslandStateStyle.EXPANDED)
                }
            },
        )
    }
}

/**
 * One island state's complete style group: the mini pill and the expanded
 * card each get this, bound to their own persisted style, with a live
 * preview of exactly that state at the top.
 */
@Composable
private fun IslandStateStyleGroup(
    title: String,
    subtitle: String,
    style: IslandStateStyle,
    isMini: Boolean,
    onStyle: (IslandStateStyle) -> Unit,
    onReset: () -> Unit,
) {
    var showCustomColor by remember { mutableStateOf(false) }
    var showGradientPopup by remember { mutableStateOf(false) }
    var showGradientStart by remember { mutableStateOf(false) }
    var showGradientEnd by remember { mutableStateOf(false) }
    var showFontPopup by remember { mutableStateOf(false) }

    if (showCustomColor) {
        CustomColorPopup(
            initialArgb = style.customColorArgb,
            onPick = { argb ->
                onStyle(
                    style.copy(
                        color = DynamicIslandColor.CUSTOM,
                        customColorArgb = argb,
                    ),
                )
            },
            onDismiss = { showCustomColor = false },
        )
    }
    if (showGradientStart) {
        CustomColorPopup(
            initialArgb = style.gradientCustomStartArgb,
            onPick = { argb ->
                onStyle(
                    style.copy(
                        gradientPreset = IslandGradientPreset.CUSTOM,
                        gradientCustomStartArgb = argb,
                    ),
                )
            },
            onDismiss = { showGradientStart = false },
        )
    }
    if (showGradientEnd) {
        CustomColorPopup(
            initialArgb = style.gradientCustomEndArgb,
            onPick = { argb ->
                onStyle(
                    style.copy(
                        gradientPreset = IslandGradientPreset.CUSTOM,
                        gradientCustomEndArgb = argb,
                    ),
                )
            },
            onDismiss = { showGradientEnd = false },
        )
    }
    if (showGradientPopup) {
        GradientSourcePopup(
            style = style,
            onSelect = { preset ->
                showGradientPopup = false
                onStyle(style.copy(gradientPreset = preset))
            },
            onDismiss = { showGradientPopup = false },
        )
    }
    if (showFontPopup) {
        LyricFontPopup(
            selected = style.lyricFont,
            onSelect = { font ->
                showFontPopup = false
                onStyle(style.copy(lyricFont = font))
            },
            onDismiss = { showFontPopup = false },
        )
    }

    SettingsGroup(header = title, footer = subtitle, headerTopSpacing = 26.dp) {
        if (isMini) {
            MiniPreview(style)
        } else {
            ExpandedPreview(style)
        }
        RowDivider()
        SettingsRow(
            icon = SfIcons.Gradient,
            title = stringResource(R.string.dynamic_island_color),
            value = stringResource(style.color.labelRes()),
        )
        ColorSwatches(
            selected = style.color,
            customArgb = style.customColorArgb,
            onSelect = { color ->
                if (color == DynamicIslandColor.CUSTOM) {
                    showCustomColor = true
                } else {
                    onStyle(style.copy(color = color))
                }
            },
        )
        RowDivider()
        SliderRow(
            icon = SfIcons.Fullscreen,
            title = stringResource(R.string.dynamic_island_width_adjust),
            value = signedDp(style.widthAdjustDp),
            sliderValue = style.widthAdjustDp,
            onSliderValue = { onStyle(style.copy(widthAdjustDp = it)) },
            valueRange = DynamicIslandPreferences.MIN_WIDTH_ADJUST..
                DynamicIslandPreferences.MAX_WIDTH_ADJUST,
            steps = 47,
        )
        SliderRow(
            icon = SfIcons.Fullscreen,
            title = stringResource(R.string.dynamic_island_height_adjust),
            value = signedDp(style.heightAdjustDp),
            sliderValue = style.heightAdjustDp,
            onSliderValue = { onStyle(style.copy(heightAdjustDp = it)) },
            valueRange = DynamicIslandPreferences.MIN_HEIGHT_ADJUST..
                DynamicIslandPreferences.MAX_HEIGHT_ADJUST,
            steps = 37,
        )
        SliderRow(
            icon = SfIcons.Appearance,
            title = stringResource(R.string.dynamic_island_radius),
            value = if (style.radiusDp < 0f) {
                stringResource(R.string.dynamic_island_radius_auto)
            } else {
                "${style.radiusDp.roundToInt()} dp"
            },
            sliderValue = style.radiusDp,
            onSliderValue = { onStyle(style.copy(radiusDp = it)) },
            valueRange = -1f..DynamicIslandPreferences.MAX_RADIUS,
            steps = 48,
        )
        SliderRow(
            icon = SfIcons.Tune,
            title = stringResource(R.string.dynamic_island_offset_x),
            value = signedDp(style.offsetXDp),
            sliderValue = style.offsetXDp,
            onSliderValue = { onStyle(style.copy(offsetXDp = it)) },
            valueRange = DynamicIslandPreferences.MIN_CAL_OFFSET_X..
                DynamicIslandPreferences.MAX_CAL_OFFSET_X,
            steps = 63,
        )
        SliderRow(
            icon = SfIcons.Tune,
            title = stringResource(R.string.dynamic_island_offset_y),
            value = signedDp(style.offsetYDp),
            sliderValue = style.offsetYDp,
            onSliderValue = { onStyle(style.copy(offsetYDp = it)) },
            valueRange = DynamicIslandPreferences.MIN_CAL_OFFSET_Y..
                DynamicIslandPreferences.MAX_CAL_OFFSET_Y,
            steps = 39,
        )
        SliderRow(
            icon = SfIcons.Gradient,
            title = stringResource(R.string.dynamic_island_opacity),
            value = "${(style.opacity * 100).roundToInt()}%",
            sliderValue = style.opacity,
            onSliderValue = { onStyle(style.copy(opacity = it)) },
            valueRange = DynamicIslandPreferences.MIN_OPACITY..1f,
            steps = 12,
        )
        SettingsSubRow(
            title = stringResource(R.string.dynamic_island_liquid_glass),
            subtitle = stringResource(R.string.dynamic_island_liquid_glass_subtitle),
            checked = style.liquidGlass,
            onCheckedChange = { onStyle(style.copy(liquidGlass = it)) },
        )
        if (!isMini) {
            // Gradient is expanded-card only; the mini pill stays solid
            // AMOLED with no gradient at all. The source is named in
            // words, not left to unlabelled swatches: Automatic
            // (artwork) is the default and follows each track, the
            // named presets and custom colours are explicit choices.
            SettingsRow(
                icon = SfIcons.Gradient,
                title = stringResource(R.string.island_gradient_source),
                subtitle = stringResource(
                    if (style.gradientPreset == IslandGradientPreset.AURORA) {
                        R.string.island_gradient_automatic_subtitle
                    } else {
                        R.string.island_gradient_subtitle
                    },
                ),
                value = stringResource(style.gradientPreset.labelRes()),
                onClick = { showGradientPopup = true },
            )
            GradientSwatches(
                style = style,
                onSelect = { preset -> onStyle(style.copy(gradientPreset = preset)) },
            )
            if (style.gradientPreset != IslandGradientPreset.NONE) {
                SettingsRow(
                    icon = SfIcons.Gradient,
                    title = stringResource(R.string.island_gradient_direction),
                )
                SegmentedControl(
                    options = IslandGradientDirection.entries.map {
                        stringResource(it.labelRes())
                    },
                    selectedIndex = IslandGradientDirection.entries
                        .indexOf(style.gradientDirection),
                    onSelect = {
                        onStyle(
                            style.copy(
                                gradientDirection = IslandGradientDirection.entries[it],
                            ),
                        )
                    },
                    modifier = Modifier.padding(start = 16.dp, end = 16.dp, bottom = 14.dp),
                )
                SliderRow(
                    icon = SfIcons.Gradient,
                    title = stringResource(R.string.island_gradient_intensity),
                    value = "${(style.gradientIntensity * 100).roundToInt()}%",
                    sliderValue = style.gradientIntensity,
                    onSliderValue = { onStyle(style.copy(gradientIntensity = it)) },
                    valueRange = 0f..1f,
                    steps = 19,
                )
                if (style.gradientPreset == IslandGradientPreset.CUSTOM) {
                    SettingsRow(
                        icon = SfIcons.Gradient,
                        title = stringResource(R.string.island_gradient_custom_start),
                        onClick = { showGradientStart = true },
                    )
                    SettingsRow(
                        icon = SfIcons.Gradient,
                        title = stringResource(R.string.island_gradient_custom_end),
                        onClick = { showGradientEnd = true },
                    )
                }
            }
        }
        RowDivider()
        SettingsRow(
            icon = SfIcons.Appearance,
            title = stringResource(R.string.dynamic_island_shape),
        )
        SegmentedControl(
            options = IslandShape.entries.map { stringResource(it.labelRes()) },
            selectedIndex = IslandShape.entries.indexOf(style.shape),
            onSelect = { onStyle(style.copy(shape = IslandShape.entries[it])) },
            modifier = Modifier.padding(start = 16.dp, end = 16.dp, bottom = 14.dp),
        )
        RowDivider()
        SettingsSubRow(
            title = stringResource(R.string.dynamic_island_show_artwork),
            checked = style.showArtwork,
            onCheckedChange = { onStyle(style.copy(showArtwork = it)) },
        )
        SettingsSubRow(
            title = stringResource(R.string.dynamic_island_show_waveform),
            checked = style.showWaveform,
            onCheckedChange = { onStyle(style.copy(showWaveform = it)) },
        )
        if (style.showWaveform) {
            SegmentedControl(
                options = IslandWaveformStyle.entries.map { stringResource(it.labelRes()) },
                selectedIndex = IslandWaveformStyle.entries.indexOf(style.waveformStyle),
                onSelect = {
                    onStyle(style.copy(waveformStyle = IslandWaveformStyle.entries[it]))
                },
                modifier = Modifier.padding(start = 16.dp, end = 16.dp, bottom = 14.dp),
            )
        }
        SettingsSubRow(
            title = stringResource(R.string.dynamic_island_show_lyrics),
            subtitle = stringResource(R.string.dynamic_island_show_lyrics_subtitle),
            checked = style.showLyric,
            onCheckedChange = { onStyle(style.copy(showLyric = it)) },
        )
        if (style.showLyric) {
            SettingsRow(
                icon = SfIcons.Appearance,
                title = stringResource(R.string.dynamic_island_lyric_font),
                value = stringResource(style.lyricFont.labelRes()),
                onClick = { showFontPopup = true },
            )
            SliderRow(
                icon = SfIcons.Tune,
                title = stringResource(R.string.dynamic_island_lyric_font_size),
                value = "${style.lyricFontSizeSp.roundToInt()} sp",
                sliderValue = style.lyricFontSizeSp,
                onSliderValue = { onStyle(style.copy(lyricFontSizeSp = it)) },
                valueRange = DynamicIslandPreferences.MIN_LYRIC_FONT_SP..
                    DynamicIslandPreferences.MAX_LYRIC_FONT_SP,
                steps = 17,
            )
        }
        SettingsSubRow(
            title = stringResource(R.string.dynamic_island_show_title),
            checked = style.showTitle,
            onCheckedChange = { onStyle(style.copy(showTitle = it)) },
        )
        if (!isMini) {
            SettingsSubRow(
                title = stringResource(R.string.dynamic_island_show_artist),
                checked = style.showArtist,
                onCheckedChange = { onStyle(style.copy(showArtist = it)) },
            )
            SettingsSubRow(
                title = stringResource(R.string.dynamic_island_show_progress),
                checked = style.showProgress,
                onCheckedChange = { onStyle(style.copy(showProgress = it)) },
            )
            if (style.showProgress) {
                SegmentedControl(
                    options = IslandProgressStyle.entries.map {
                        stringResource(it.labelRes())
                    },
                    selectedIndex = IslandProgressStyle.entries.indexOf(style.progressStyle),
                    onSelect = {
                        onStyle(style.copy(progressStyle = IslandProgressStyle.entries[it]))
                    },
                    modifier = Modifier.padding(start = 16.dp, end = 16.dp, bottom = 14.dp),
                )
            }
            SettingsSubRow(
                title = stringResource(R.string.dynamic_island_show_transport),
                checked = style.showTransport,
                onCheckedChange = { onStyle(style.copy(showTransport = it)) },
            )
        }
        RowDivider()
        SettingsRow(
            icon = SfIcons.Appearance,
            title = stringResource(R.string.dynamic_island_animation),
        )
        SliderRow(
            icon = SfIcons.Tune,
            title = stringResource(R.string.dynamic_island_animation_duration),
            value = "${style.animationDurationMs} ms",
            sliderValue = style.animationDurationMs.toFloat(),
            onSliderValue = {
                onStyle(style.copy(animationDurationMs = it.roundToInt()))
            },
            valueRange = DynamicIslandPreferences.MIN_ANIMATION_DURATION_MS.toFloat()..
                DynamicIslandPreferences.MAX_ANIMATION_DURATION_MS.toFloat(),
            steps = 14,
        )
        SliderRow(
            icon = SfIcons.Tune,
            title = stringResource(R.string.dynamic_island_animation_elasticity),
            value = "${(style.animationElasticity * 100).roundToInt()}%",
            sliderValue = style.animationElasticity,
            onSliderValue = { onStyle(style.copy(animationElasticity = it)) },
            valueRange = 0f..1f,
            steps = 19,
        )
        RowDivider()
        SettingsRow(
            icon = SfIcons.Tune,
            title = stringResource(R.string.dynamic_island_reset_style),
            onClick = onReset,
        )
    }
}

private fun signedDp(value: Float): String =
    (if (value > 0f) "+" else "") + "${value.roundToInt()} dp"

/** Live preview of the mini pill as currently styled. */
@Composable
private fun MiniPreview(style: IslandStateStyle) {
    val dark = MaterialTheme.colorScheme.background.luminance() < 0.5f
    val (background, onBackground, accent) = previewColors(style, dark)
    val radius = when {
        style.radiusDp >= 0f -> style.radiusDp.dp
        style.shape == IslandShape.ROUNDED -> 18.dp
        else -> 999.dp
    }
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 14.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Text(
            text = stringResource(R.string.dynamic_island_preview),
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.align(Alignment.Start),
        )
        Spacer(Modifier.height(10.dp))
        Row(
            modifier = Modifier
                .islandSurface(style, background, radius, gradient = false)
                .padding(horizontal = 12.dp, vertical = 8.dp)
                .width((190 + style.widthAdjustDp).coerceIn(110f, 300f).dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            if (style.showArtwork) {
                Box(
                    modifier = Modifier
                        .size(30.dp)
                        .clip(RoundedCornerShape(9.dp))
                        .background(accent),
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(
                        SfIcons.MusicNote,
                        contentDescription = null,
                        tint = background,
                        modifier = Modifier.size(17.dp),
                    )
                }
                Spacer(Modifier.width(10.dp))
            }
            if (style.showLyric || style.showTitle) {
                Text(
                    text = stringResource(
                        if (style.showLyric) {
                            R.string.dynamic_island_preview_lyric
                        } else {
                            R.string.dynamic_island_preview_title
                        },
                    ),
                    color = onBackground,
                    fontFamily = previewFontFamily(style.lyricFont),
                    fontSize = style.lyricFontSizeSp.sp,
                    fontWeight = FontWeight.Bold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f),
                )
            } else {
                Spacer(Modifier.weight(1f))
            }
            if (style.showWaveform) {
                Spacer(Modifier.width(10.dp))
                WaveformPreview(style.waveformStyle, accent)
            }
        }
    }
}

/** Live preview of the expanded card as currently styled. */
@Composable
private fun ExpandedPreview(style: IslandStateStyle) {
    val dark = MaterialTheme.colorScheme.background.luminance() < 0.5f
    val (background, onBackground, accent) = previewColors(style, dark)
    val radius = if (style.radiusDp >= 0f) style.radiusDp.dp else 30.dp
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 14.dp),
    ) {
        Text(
            text = stringResource(R.string.dynamic_island_preview),
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Spacer(Modifier.height(10.dp))
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .islandSurface(style, background, radius, gradient = true)
                .padding(horizontal = 18.dp, vertical = 16.dp),
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                if (style.showArtwork) {
                    Box(
                        modifier = Modifier
                            .size(52.dp)
                            .clip(RoundedCornerShape(12.dp))
                            .background(accent),
                        contentAlignment = Alignment.Center,
                    ) {
                        Icon(
                            SfIcons.MusicNote,
                            contentDescription = null,
                            tint = background,
                            modifier = Modifier.size(26.dp),
                        )
                    }
                    Spacer(Modifier.width(12.dp))
                }
                Column(Modifier.weight(1f)) {
                    if (style.showTitle) {
                        Text(
                            text = stringResource(R.string.dynamic_island_preview_title),
                            color = onBackground,
                            fontWeight = FontWeight.Bold,
                            fontSize = 16.sp,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                    if (style.showArtist) {
                        Text(
                            text = stringResource(R.string.dynamic_island_preview_artist),
                            color = onBackground.copy(alpha = 0.7f),
                            fontSize = 13.sp,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                }
                if (style.showWaveform) {
                    WaveformPreview(style.waveformStyle, accent)
                }
            }
            if (style.showLyric) {
                Spacer(Modifier.height(12.dp))
                Text(
                    text = stringResource(R.string.dynamic_island_preview_lyric),
                    color = onBackground,
                    fontFamily = previewFontFamily(style.lyricFont),
                    fontSize = style.lyricFontSizeSp.sp,
                    fontWeight = FontWeight.Bold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            if (style.showProgress) {
                Spacer(Modifier.height(12.dp))
                // Neutral theme ink, as the card itself draws it.
                ProgressPreview(style.progressStyle, onBackground, onBackground)
            }
            if (style.showTransport) {
                Spacer(Modifier.height(10.dp))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.Center,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Icon(
                        SfIcons.PlayLast,
                        contentDescription = null,
                        tint = onBackground,
                        modifier = Modifier.size(24.dp),
                    )
                    Spacer(Modifier.width(28.dp))
                    Icon(
                        SfIcons.Play,
                        contentDescription = null,
                        tint = onBackground,
                        modifier = Modifier.size(30.dp),
                    )
                    Spacer(Modifier.width(28.dp))
                    Icon(
                        SfIcons.PlayNext,
                        contentDescription = null,
                        tint = onBackground,
                        modifier = Modifier.size(24.dp),
                    )
                }
            }
        }
    }
}

/**
 * One preview surface, matching the island itself: solid tint by
 * default, and with liquid glass the same fake glass the overlay draws
 * (tint and opacity floors, diagonal specular gradient, bright rim,
 * inner refraction edge), so the preview never promises a transparency
 * the island does not have.
 */
@Composable
private fun Modifier.islandSurface(
    style: IslandStateStyle,
    background: Color,
    radius: Dp,
    gradient: Boolean,
): Modifier {
    val shape = RoundedCornerShape(radius)
    var base = this
        .alpha(if (style.liquidGlass) maxOf(style.opacity, 0.92f) else style.opacity)
        .clip(shape)
        .background(background)
    if (gradient && style.gradientPreset != IslandGradientPreset.NONE) {
        // The expanded card's aurora, as the island draws it. Artwork
        // aurora previews in the brand palette; on the card it takes
        // the playing cover's colours.
        val colors = style.gradientColors(emptyList()).map { Color(it) }
        val intensity = style.gradientIntensity
        val direction = style.gradientDirection
        // The preview aurora drifts like the card's, on the same slow
        // turn. The phase is read inside drawBehind, so each frame is
        // draw-phase only and the settings around it never recompose.
        // The mini preview passes gradient = false and stays solid.
        val transition = rememberInfiniteTransition(label = "auroraPreview")
        val phase by transition.animateFloat(
            initialValue = 0f,
            targetValue = 1f,
            animationSpec = infiniteRepeatable(
                animation = tween(9_000, easing = LinearEasing),
                repeatMode = RepeatMode.Restart,
            ),
            label = "auroraPreviewPhase",
        )
        base = base.drawBehind {
            val turn = phase * 2f * Math.PI.toFloat()
            val drift = Offset(
                kotlin.math.sin(turn) * 0.16f * size.width,
                kotlin.math.cos(turn) * 0.10f * size.height,
            )
            val (start, end) = when (direction) {
                IslandGradientDirection.DIAGONAL_DOWN ->
                    Offset.Zero to Offset(size.width, size.height)
                IslandGradientDirection.DIAGONAL_UP ->
                    Offset(0f, size.height) to Offset(size.width, 0f)
                IslandGradientDirection.HORIZONTAL ->
                    Offset(0f, size.height / 2) to Offset(size.width, size.height / 2)
                IslandGradientDirection.VERTICAL ->
                    Offset(size.width / 2, 0f) to Offset(size.width / 2, size.height)
            }
            drawRect(
                brush = Brush.linearGradient(
                    colors = listOf(
                        colors.first().copy(alpha = 0.22f * intensity),
                        Color.Transparent,
                        colors.last().copy(alpha = 0.22f * intensity),
                    ),
                    start = start + drift,
                    end = end + drift,
                ),
            )
            val anchors = listOf(
                Triple(-0.08f, 0.04f, 0.62f),
                Triple(1.06f, 0.22f, 0.58f),
                Triple(0.96f, 0.86f, 0.66f),
                Triple(0.02f, 0.94f, 0.54f),
                Triple(0.52f, -0.14f, 0.48f),
            )
            anchors.forEachIndexed { index, (anchorX, anchorY, anchorRadius) ->
                var fx = anchorX
                var fy = anchorY
                when (direction) {
                    IslandGradientDirection.DIAGONAL_DOWN -> Unit
                    IslandGradientDirection.DIAGONAL_UP -> fy = 1f - fy
                    IslandGradientDirection.HORIZONTAL -> fx = 1f - fx
                    IslandGradientDirection.VERTICAL -> {
                        fx = 1f - fx
                        fy = 1f - fy
                    }
                }
                val blobPhase = turn + index * 1.7f
                val center = Offset(
                    fx * size.width +
                        kotlin.math.sin(blobPhase) * 0.14f * size.width,
                    fy * size.height +
                        kotlin.math.cos(blobPhase) * 0.11f * size.height,
                )
                val blobRadius = anchorRadius * size.minDimension
                val color = colors[index % colors.size]
                drawCircle(
                    brush = Brush.radialGradient(
                        colors = listOf(
                            color.copy(
                                alpha = (0.52f + 0.11f *
                                    kotlin.math.sin(blobPhase + 0.9f)) * intensity,
                            ),
                            color.copy(alpha = 0f),
                        ),
                        center = center,
                        radius = blobRadius,
                    ),
                    radius = blobRadius,
                    center = center,
                )
            }
        }
    }
    if (!style.liquidGlass) return base
    return base
        .background(
            Brush.linearGradient(
                listOf(
                    Color.White.copy(alpha = 0.28f),
                    Color.White.copy(alpha = 0.10f),
                    Color.Transparent,
                    Color.Black.copy(alpha = 0.12f),
                ),
            ),
        )
        .border(1.dp, Color.White.copy(alpha = 0.55f), shape)
        .drawBehind {
            val inset = 2.2.dp.toPx()
            val innerRadius = (radius - 2.2.dp).coerceAtLeast(0.dp).toPx()
            drawRoundRect(
                brush = Brush.verticalGradient(
                    listOf(
                        Color.White.copy(alpha = 0.25f),
                        Color.Transparent,
                        Color.White.copy(alpha = 0.19f),
                    ),
                ),
                topLeft = Offset(inset, inset),
                size = Size(size.width - inset * 2, size.height - inset * 2),
                cornerRadius = CornerRadius(innerRadius, innerRadius),
                style = Stroke(width = 1.dp.toPx()),
            )
        }
}

@Composable
private fun WaveformPreview(style: IslandWaveformStyle, color: Color) {
    when (style) {
        IslandWaveformStyle.BARS -> Row(
            horizontalArrangement = Arrangement.spacedBy(3.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            listOf(10, 18, 13, 20, 11).forEach { barHeight ->
                Box(
                    modifier = Modifier
                        .width(4.dp)
                        .height(barHeight.dp)
                        .clip(RoundedCornerShape(2.dp))
                        .background(color),
                )
            }
        }
        IslandWaveformStyle.DOTS -> Row(
            horizontalArrangement = Arrangement.spacedBy(5.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            listOf(5, 9, 6, 10, 7).forEach { dot ->
                Box(
                    modifier = Modifier
                        .size(dot.dp)
                        .clip(CircleShape)
                        .background(color),
                )
            }
        }
        IslandWaveformStyle.WAVE -> Text(
            text = "∿∿∿",
            color = color,
            fontSize = 18.sp,
            fontWeight = FontWeight.Bold,
        )
        IslandWaveformStyle.LINE -> Box(
            modifier = Modifier
                .width(40.dp)
                .height(4.dp)
                .clip(RoundedCornerShape(2.dp))
                .background(color),
        )
    }
}

@Composable
private fun ProgressPreview(style: IslandProgressStyle, accent: Color, onBackground: Color) {
    when (style) {
        IslandProgressStyle.THIN, IslandProgressStyle.THICK -> {
            val trackHeight = if (style == IslandProgressStyle.THICK) 8.dp else 4.dp
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(trackHeight)
                    .clip(RoundedCornerShape(trackHeight / 2))
                    .background(onBackground.copy(alpha = 0.25f)),
            ) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth(0.42f)
                        .height(trackHeight)
                        .clip(RoundedCornerShape(trackHeight / 2))
                        .background(accent),
                )
            }
        }
        IslandProgressStyle.DOTS -> Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            repeat(24) { index ->
                Box(
                    modifier = Modifier
                        .size(5.dp)
                        .clip(CircleShape)
                        .background(
                            if (index < 10) accent else onBackground.copy(alpha = 0.25f),
                        ),
                )
            }
        }
        IslandProgressStyle.SEGMENTED -> Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(3.dp),
        ) {
            repeat(12) { index ->
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .height(6.dp)
                        .clip(RoundedCornerShape(3.dp))
                        .background(
                            if (index < 5) accent else onBackground.copy(alpha = 0.25f),
                        ),
                )
            }
        }
    }
}

/** Many colour presets in one scrolling row, custom included. */
@Composable
private fun ColorSwatches(
    selected: DynamicIslandColor,
    customArgb: Int,
    onSelect: (DynamicIslandColor) -> Unit,
) {
    val dark = MaterialTheme.colorScheme.background.luminance() < 0.5f
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .horizontalScroll(rememberScrollState())
            .padding(start = 16.dp, end = 16.dp, bottom = 14.dp),
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        DynamicIslandColor.entries.forEach { color ->
            val background = if (color == DynamicIslandColor.CUSTOM) {
                Color(customArgb)
            } else {
                previewColors(
                    IslandStateStyle(color = color), dark,
                ).first
            }
            val label = stringResource(color.labelRes())
            Box(
                modifier = Modifier
                    .size(38.dp)
                    .clip(CircleShape)
                    .background(background)
                    .border(
                        width = if (color == selected) 2.5.dp else 1.dp,
                        color = if (color == selected) {
                            MaterialTheme.colorScheme.primary
                        } else {
                            MaterialTheme.colorScheme.outline.copy(alpha = 0.4f)
                        },
                        shape = CircleShape,
                    )
                    .clickable { onSelect(color) }
                    .semantics { contentDescription = label },
                contentAlignment = Alignment.Center,
            ) {
                if (color == selected) {
                    Icon(
                        SfIcons.Check,
                        contentDescription = null,
                        tint = if (background.luminance() > 0.5f) Color.Black else Color.White,
                        modifier = Modifier.size(18.dp),
                    )
                } else if (color == DynamicIslandColor.CUSTOM) {
                    Text(
                        text = "+",
                        color = if (background.luminance() > 0.5f) Color.Black else Color.White,
                        fontSize = 18.sp,
                        fontWeight = FontWeight.Bold,
                    )
                }
            }
        }
    }
}

/**
 * The expanded card's gradient source, named in words: Automatic
 * (artwork) first and selected by default, then the fixed presets,
 * custom colours, and no gradient. Each option carries its swatch and
 * the selected one its check, in neutral white rather than an accent
 * colour, so the choice reads at a glance. The mini pill is not part
 * of this choice; it stays solid AMOLED either way.
 */
@Composable
private fun GradientSourcePopup(
    style: IslandStateStyle,
    onSelect: (IslandGradientPreset) -> Unit,
    onDismiss: () -> Unit,
) {
    val order = listOf(
        IslandGradientPreset.AURORA,
        IslandGradientPreset.LILY,
        IslandGradientPreset.VIOLET,
        IslandGradientPreset.SUNSET,
        IslandGradientPreset.OCEAN,
        IslandGradientPreset.ROSE,
        IslandGradientPreset.CUSTOM,
        IslandGradientPreset.NONE,
    )
    IosAlertPopup(onDismiss = onDismiss, widthFraction = 0.88f) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 20.dp, vertical = 19.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Text(
                text = stringResource(R.string.island_gradient_source),
                style = MaterialTheme.typography.bodyLarge.copy(
                    fontSize = 17.sp,
                    fontWeight = FontWeight.W600,
                ),
                color = MaterialTheme.colorScheme.onSurface,
                textAlign = TextAlign.Center,
            )
            Text(
                text = stringResource(R.string.island_gradient_automatic_subtitle),
                modifier = Modifier.padding(top = 4.dp),
                style = MaterialTheme.typography.bodyMedium.copy(
                    fontSize = 13.sp,
                    lineHeight = 17.sp,
                ),
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                textAlign = TextAlign.Center,
            )
        }
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(max = 420.dp)
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 12.dp, vertical = 6.dp),
        ) {
            order.forEach { preset ->
                val selected = preset == style.gradientPreset
                val colors = style.copy(gradientPreset = preset)
                    .gradientColors(emptyList())
                    .map { Color(it) }
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(14.dp))
                        .then(
                            if (selected) {
                                Modifier.background(
                                    MaterialTheme.colorScheme.onSurface
                                        .copy(alpha = 0.08f),
                                )
                            } else {
                                Modifier
                            },
                        )
                        .clickable { onSelect(preset) }
                        .padding(horizontal = 12.dp, vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Box(
                        modifier = Modifier
                            .size(34.dp)
                            .clip(CircleShape)
                            .then(
                                if (colors.isEmpty()) {
                                    Modifier.background(Color.Black)
                                } else {
                                    Modifier.background(
                                        Brush.linearGradient(colors),
                                    )
                                },
                            )
                            .border(
                                width = 1.dp,
                                color = MaterialTheme.colorScheme.outline
                                    .copy(alpha = 0.4f),
                                shape = CircleShape,
                            ),
                        contentAlignment = Alignment.Center,
                    ) {
                        if (preset == IslandGradientPreset.CUSTOM && !selected) {
                            Text(
                                text = "+",
                                color = Color.White,
                                fontSize = 16.sp,
                                fontWeight = FontWeight.Bold,
                            )
                        }
                    }
                    Spacer(Modifier.width(12.dp))
                    Column(Modifier.weight(1f)) {
                        Text(
                            text = stringResource(preset.labelRes()),
                            style = MaterialTheme.typography.bodyLarge.copy(
                                fontWeight = if (selected) {
                                    FontWeight.W600
                                } else {
                                    FontWeight.Normal
                                },
                            ),
                            color = MaterialTheme.colorScheme.onSurface,
                        )
                        if (preset == IslandGradientPreset.AURORA) {
                            Text(
                                text = stringResource(
                                    R.string.island_gradient_automatic_note,
                                ),
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme
                                    .onSurfaceVariant,
                            )
                        }
                    }
                    if (selected) {
                        Icon(
                            SfIcons.Check,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.onSurface,
                            modifier = Modifier.size(20.dp),
                        )
                    }
                }
            }
        }
        AlertRule()
        AlertAction(
            label = stringResource(R.string.cancel),
            emphasised = false,
            onClick = onDismiss,
        )
    }
}

/** Gradient preset swatches for the expanded card, aurora-filled. */
@Composable
private fun GradientSwatches(
    style: IslandStateStyle,
    onSelect: (IslandGradientPreset) -> Unit,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .horizontalScroll(rememberScrollState())
            .padding(start = 16.dp, end = 16.dp, bottom = 14.dp),
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        IslandGradientPreset.entries.forEach { preset ->
            val colors = style.copy(gradientPreset = preset)
                .gradientColors(emptyList())
                .map { Color(it) }
            val label = stringResource(preset.labelRes())
            Box(
                modifier = Modifier
                    .size(38.dp)
                    .clip(CircleShape)
                    .then(
                        if (colors.isEmpty()) {
                            Modifier.background(Color.Black)
                        } else {
                            Modifier.background(Brush.linearGradient(colors))
                        },
                    )
                    .border(
                        width = if (preset == style.gradientPreset) 2.5.dp else 1.dp,
                        color = if (preset == style.gradientPreset) {
                            MaterialTheme.colorScheme.primary
                        } else {
                            MaterialTheme.colorScheme.outline.copy(alpha = 0.4f)
                        },
                        shape = CircleShape,
                    )
                    .clickable { onSelect(preset) }
                    .semantics { contentDescription = label },
                contentAlignment = Alignment.Center,
            ) {
                if (preset == style.gradientPreset) {
                    Icon(
                        SfIcons.Check,
                        contentDescription = null,
                        tint = Color.White,
                        modifier = Modifier.size(18.dp),
                    )
                } else if (preset == IslandGradientPreset.CUSTOM) {
                    Text(
                        text = "+",
                        color = Color.White,
                        fontSize = 18.sp,
                        fontWeight = FontWeight.Bold,
                    )
                }
            }
        }
    }
}

/** The custom colour picker: hue, saturation and brightness, live. */
@Composable
private fun CustomColorPopup(
    initialArgb: Int,
    onPick: (Int) -> Unit,
    onDismiss: () -> Unit,
) {
    val hsv = remember(initialArgb) {
        FloatArray(3).also { AndroidColor.colorToHSV(initialArgb, it) }
    }
    var hue by remember { mutableStateOf(hsv[0]) }
    var saturation by remember { mutableStateOf(hsv[1]) }
    var brightness by remember { mutableStateOf(hsv[2]) }
    val argb = AndroidColor.HSVToColor(floatArrayOf(hue, saturation, brightness))
    IosAlertPopup(onDismiss = onDismiss, widthFraction = 0.88f) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 20.dp, vertical = 19.dp),
        ) {
            Text(
                text = stringResource(R.string.dynamic_island_custom_color),
                style = MaterialTheme.typography.bodyLarge.copy(
                    fontSize = 17.sp,
                    fontWeight = FontWeight.W600,
                ),
                color = MaterialTheme.colorScheme.onSurface,
                modifier = Modifier.align(Alignment.CenterHorizontally),
            )
            Spacer(Modifier.height(14.dp))
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(56.dp)
                    .clip(RoundedCornerShape(999.dp))
                    .background(Color(argb)),
                contentAlignment = Alignment.Center,
            ) {
                Text(
                    text = stringResource(R.string.dynamic_island_preview_lyric),
                    color = if (Color(argb).luminance() > 0.5f) Color.Black else Color.White,
                    fontWeight = FontWeight.Bold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.padding(horizontal = 20.dp),
                )
            }
            Spacer(Modifier.height(10.dp))
            ColorSlider(
                label = stringResource(R.string.dynamic_island_custom_hue),
                value = hue,
                range = 0f..360f,
                onValue = { hue = it },
            )
            ColorSlider(
                label = stringResource(R.string.dynamic_island_custom_saturation),
                value = saturation,
                range = 0f..1f,
                onValue = { saturation = it },
            )
            ColorSlider(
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
private fun ColorSlider(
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
        Slider(
            value = value,
            onValueChange = onValue,
            valueRange = range,
            modifier = Modifier.weight(1f),
        )
    }
}

/**
 * The lyric font dropdown for one island state: searchable, with system
 * fonts, the app's bundled fonts and the imported TTF/OTF in one elegant
 * popup. Importing writes the shared imported-fonts store
 * (filesDir/imported_fonts, "selected_font_path"), so the same font is
 * the global fallback everywhere; deleting clears that selection. Every
 * row previews the sample lyric in its own face.
 */
@Composable
private fun LyricFontPopup(
    selected: IslandLyricFont,
    onSelect: (IslandLyricFont) -> Unit,
    onDismiss: () -> Unit,
) {
    val context = LocalContext.current
    var query by remember { mutableStateOf("") }
    var importedFile by remember { mutableStateOf(IslandImportedFont.selectedFile(context)) }
    var importFailed by remember { mutableStateOf(false) }

    val importLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.OpenDocument(),
    ) { uri ->
        if (uri == null) return@rememberLauncherForActivityResult
        val displayName = runCatching {
            context.contentResolver.query(
                uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null,
            )?.use { cursor ->
                if (cursor.moveToFirst()) cursor.getString(0) else null
            }
        }.getOrNull()
        val imported = IslandImportedFont.importFrom(context, uri, displayName)
        if (imported != null) {
            importedFile = imported
            importFailed = false
            onSelect(IslandLyricFont.IMPORTED)
        } else {
            importFailed = true
        }
    }

    val systemFonts = listOf(
        IslandLyricFont.DEFAULT, IslandLyricFont.SERIF, IslandLyricFont.MONOSPACE,
        IslandLyricFont.CONDENSED, IslandLyricFont.LIGHT, IslandLyricFont.MEDIUM,
        IslandLyricFont.BOLD, IslandLyricFont.BLACK, IslandLyricFont.CASUAL,
        IslandLyricFont.CURSIVE,
    )
    val appFonts = listOf(IslandLyricFont.SF_PRO, IslandLyricFont.CORMORANT)

    IosAlertPopup(onDismiss = onDismiss, widthFraction = 0.9f) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 20.dp, vertical = 19.dp),
        ) {
            Text(
                text = stringResource(R.string.dynamic_island_lyric_font),
                style = MaterialTheme.typography.bodyLarge.copy(
                    fontSize = 17.sp,
                    fontWeight = FontWeight.W600,
                ),
                color = MaterialTheme.colorScheme.onSurface,
                modifier = Modifier.align(Alignment.CenterHorizontally),
            )
            Spacer(Modifier.height(12.dp))
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(12.dp))
                    .background(MaterialTheme.colorScheme.onSurface.copy(alpha = 0.06f))
                    .padding(horizontal = 14.dp, vertical = 11.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                BasicTextField(
                    value = query,
                    onValueChange = { query = it },
                    singleLine = true,
                    textStyle = MaterialTheme.typography.bodyLarge.copy(
                        color = MaterialTheme.colorScheme.onSurface,
                    ),
                    cursorBrush = SolidColor(MaterialTheme.colorScheme.primary),
                    modifier = Modifier.weight(1f),
                    decorationBox = { inner ->
                        if (query.isEmpty()) {
                            Text(
                                text = stringResource(R.string.dynamic_island_font_search),
                                style = MaterialTheme.typography.bodyLarge,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                        inner()
                    },
                )
            }
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(max = 380.dp)
                    .verticalScroll(rememberScrollState()),
            ) {
                FontSection(
                    title = stringResource(R.string.dynamic_island_font_system),
                    fonts = systemFonts,
                    query = query,
                    selected = selected,
                    onSelect = onSelect,
                )
                FontSection(
                    title = stringResource(R.string.dynamic_island_font_app),
                    fonts = appFonts,
                    query = query,
                    selected = selected,
                    onSelect = onSelect,
                )
                Text(
                    text = stringResource(R.string.dynamic_island_font_imported)
                        .uppercase(),
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(top = 16.dp, bottom = 6.dp),
                )
                val file = importedFile
                if (file != null) {
                    FontRow(
                        label = file.name,
                        font = IslandLyricFont.IMPORTED,
                        selected = selected == IslandLyricFont.IMPORTED,
                        onClick = { onSelect(IslandLyricFont.IMPORTED) },
                    )
                } else {
                    Text(
                        text = stringResource(R.string.dynamic_island_font_none_imported),
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                if (importFailed) {
                    Text(
                        text = stringResource(R.string.dynamic_island_font_import_failed),
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.error,
                        modifier = Modifier.padding(top = 8.dp),
                    )
                }
            }
        }
        AlertRule()
        AlertAction(
            label = stringResource(R.string.dynamic_island_font_import),
            emphasised = true,
            onClick = {
                importLauncher.launch(
                    arrayOf(
                        "font/ttf", "font/otf", "application/x-font-ttf",
                        "application/x-font-otf", "application/octet-stream",
                    ),
                )
            },
        )
        if (importedFile != null) {
            AlertRule()
            AlertAction(
                label = stringResource(R.string.delete),
                emphasised = false,
                destructive = true,
                onClick = {
                    IslandImportedFont.clear(context)
                    importedFile = null
                    if (selected == IslandLyricFont.IMPORTED) {
                        onSelect(IslandLyricFont.DEFAULT)
                    }
                },
            )
        }
        AlertRule()
        AlertAction(
            label = stringResource(R.string.cancel),
            emphasised = false,
            onClick = onDismiss,
        )
    }
}

@Composable
private fun FontSection(
    title: String,
    fonts: List<IslandLyricFont>,
    query: String,
    selected: IslandLyricFont,
    onSelect: (IslandLyricFont) -> Unit,
) {
    val visible = fonts.filter { font ->
        query.isBlank() ||
            font.name.replace('_', ' ').contains(query, ignoreCase = true)
    }
    if (visible.isEmpty()) return
    Text(
        text = title.uppercase(),
        style = MaterialTheme.typography.labelSmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        modifier = Modifier.padding(top = 16.dp, bottom = 6.dp),
    )
    visible.forEach { font ->
        FontRow(
            label = stringResource(font.labelRes()),
            font = font,
            selected = font == selected,
            onClick = { onSelect(font) },
        )
    }
}

/** One font choice, previewing the sample lyric in its own face. */
@Composable
private fun FontRow(
    label: String,
    font: IslandLyricFont,
    selected: Boolean,
    onClick: () -> Unit,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(12.dp))
            .then(
                if (selected) {
                    Modifier.background(
                        MaterialTheme.colorScheme.primary.copy(alpha = 0.10f),
                    )
                } else {
                    Modifier
                },
            )
            .clickable(onClick = onClick)
            .padding(horizontal = 12.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f)) {
            Text(
                text = label,
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Text(
                text = stringResource(R.string.dynamic_island_preview_lyric),
                fontFamily = previewFontFamily(font),
                fontSize = 17.sp,
                fontWeight = FontWeight.Bold,
                color = MaterialTheme.colorScheme.onSurface,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
        if (selected) {
            Icon(
                SfIcons.Check,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.primary,
                modifier = Modifier.size(20.dp),
            )
        }
    }
}

/** The Compose face matching an island lyric font, for previews. */
@Composable
private fun previewFontFamily(font: IslandLyricFont): FontFamily {
    val context = LocalContext.current
    val importedFamily = remember(context, font) {
        if (font == IslandLyricFont.IMPORTED) {
            IslandImportedFont.selectedFile(context)?.let { file ->
                runCatching { FontFamily(Font(file)) }.getOrNull()
            }
        } else {
            null
        }
    }
    return when (font) {
        IslandLyricFont.SERIF -> FontFamily.Serif
        IslandLyricFont.CORMORANT ->
            FontFamily(Font(R.font.cormorant_garamond_bold, FontWeight.W700))
        IslandLyricFont.MONOSPACE -> FontFamily.Monospace
        IslandLyricFont.SF_PRO ->
            FontFamily(Font(R.font.sf_pro_display_bold, FontWeight.W700))
        IslandLyricFont.IMPORTED -> importedFamily ?: FontFamily.Default
        else -> FontFamily.Default
    }
}

/** An elegant in-app choice popup: title, optional note, options, cancel. */
@Composable
private fun ChoicePopup(
    title: String,
    subtitle: String?,
    options: List<String>,
    selectedIndex: Int,
    onSelect: (Int) -> Unit,
    onDismiss: () -> Unit,
) {
    IosAlertPopup(onDismiss = onDismiss, widthFraction = 0.88f) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 19.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Text(
                text = title,
                style = MaterialTheme.typography.bodyLarge.copy(
                    fontSize = 17.sp,
                    fontWeight = FontWeight.W600,
                ),
                color = MaterialTheme.colorScheme.onSurface,
                textAlign = TextAlign.Center,
            )
            if (subtitle != null) {
                Text(
                    text = subtitle,
                    modifier = Modifier.padding(top = 4.dp),
                    style = MaterialTheme.typography.bodyMedium.copy(
                        fontSize = 13.sp,
                        lineHeight = 17.sp,
                    ),
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    textAlign = TextAlign.Center,
                )
            }
        }
        options.forEachIndexed { index, option ->
            AlertRule()
            AlertAction(
                label = option,
                emphasised = index == selectedIndex,
                onClick = { onSelect(index) },
            )
        }
        AlertRule()
        AlertAction(
            label = stringResource(R.string.cancel),
            emphasised = false,
            onClick = onDismiss,
        )
    }
}

/**
 * One calibration value with tenth-of-a-dp steps: a tap moves 0.1 dp for
 * lining the capsule up over the camera, a long press moves 1.0 dp.
 */
@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun CalibrationRow(
    title: String,
    valueDp: Float,
    range: ClosedFloatingPointRange<Float>,
    onValueDp: (Float) -> Unit,
) {
    fun stepped(delta: Float) {
        val next = ((valueDp + delta) * 10f).roundToInt() / 10f
        onValueDp(next.coerceIn(range.start, range.endInclusive))
    }
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(start = 16.dp, end = 16.dp, top = 6.dp, bottom = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            text = title,
            style = MaterialTheme.typography.bodyLarge,
            color = MaterialTheme.colorScheme.onBackground,
            modifier = Modifier.weight(1f),
        )
        Text(
            text = String.format(java.util.Locale.ROOT, "%.1f dp", valueDp),
            style = MaterialTheme.typography.bodyLarge,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Spacer(Modifier.width(8.dp))
        val decrease = stringResource(R.string.dynamic_island_decrease)
        val increase = stringResource(R.string.dynamic_island_increase)
        Box(
            modifier = Modifier
                .size(40.dp)
                .clip(CircleShape)
                .background(MaterialTheme.colorScheme.onBackground.copy(alpha = 0.06f))
                .combinedClickable(
                    onClick = { stepped(-0.1f) },
                    onLongClick = { stepped(-1.0f) },
                )
                .semantics { contentDescription = decrease },
            contentAlignment = Alignment.Center,
        ) {
            Text(
                text = "−",
                style = MaterialTheme.typography.titleLarge,
                color = MaterialTheme.colorScheme.onBackground,
            )
        }
        Spacer(Modifier.width(8.dp))
        Box(
            modifier = Modifier
                .size(40.dp)
                .clip(CircleShape)
                .background(MaterialTheme.colorScheme.onBackground.copy(alpha = 0.06f))
                .combinedClickable(
                    onClick = { stepped(0.1f) },
                    onLongClick = { stepped(1.0f) },
                )
                .semantics { contentDescription = increase },
            contentAlignment = Alignment.Center,
        ) {
            Text(
                text = "+",
                style = MaterialTheme.typography.titleLarge,
                color = MaterialTheme.colorScheme.onBackground,
            )
        }
    }
}

/** Background, on-background and accent for one state's preview. */
private fun previewColors(
    style: IslandStateStyle,
    dark: Boolean,
): Triple<Color, Color, Color> {
    val base = when (style.color) {
        DynamicIslandColor.THEME -> if (dark) {
            Triple(Color(0xFF1C1E24), Color.White, Color(0xFF7FE3C3))
        } else {
            Triple(Color.White, Color(0xFF14181D), Color(0xFF0E7C66))
        }
        DynamicIslandColor.LILY -> Triple(Color(0xFF0B3B34), Color.White, Color(0xFF7FE3C3))
        DynamicIslandColor.VIOLET -> Triple(Color(0xFF2A1B4D), Color.White, Color(0xFFC4B5FD))
        DynamicIslandColor.ROSE -> Triple(Color(0xFF4A1028), Color.White, Color(0xFFFDA4AF))
        DynamicIslandColor.AMBER -> Triple(Color(0xFF3D2A08), Color.White, Color(0xFFFCD34D))
        DynamicIslandColor.MIDNIGHT -> Triple(Color(0xFF0A1128), Color.White, Color(0xFF93C5FD))
        DynamicIslandColor.OCEAN -> Triple(Color(0xFF063B4D), Color.White, Color(0xFF67E8F9))
        DynamicIslandColor.FOREST -> Triple(Color(0xFF142E1B), Color.White, Color(0xFF86EFAC))
        DynamicIslandColor.SUNSET -> Triple(Color(0xFF4A1E0B), Color.White, Color(0xFFFDBA74))
        DynamicIslandColor.GRAPE -> Triple(Color(0xFF350B4D), Color.White, Color(0xFFE9D5FF))
        DynamicIslandColor.CANDY -> Triple(Color(0xFFFCE7F3), Color(0xFF500724), Color(0xFFDB2777))
        DynamicIslandColor.SAND -> Triple(Color(0xFFF5EFE0), Color(0xFF3E2F16), Color(0xFFB45309))
        DynamicIslandColor.SLATE -> Triple(Color(0xFF334155), Color.White, Color(0xFFCBD5E1))
        DynamicIslandColor.CRIMSON -> Triple(Color(0xFF4C0519), Color.White, Color(0xFFFDA4AF))
        DynamicIslandColor.TEAL -> Triple(Color(0xFF042F2E), Color.White, Color(0xFF5EEAD4))
        DynamicIslandColor.CUSTOM -> {
            val background = Color(style.customColorArgb)
            if (background.luminance() > 0.45f) {
                Triple(background, Color(0xFF14181D), Color(0xFF14181D))
            } else {
                Triple(background, Color.White, Color.White)
            }
        }
        DynamicIslandColor.MONO -> Triple(Color.Black, Color.White, Color.White)
    }
    return if (style.liquidGlass) {
        Triple(base.first.copy(alpha = 0.86f), base.second, base.third)
    } else {
        base
    }
}

private fun IslandIdleTimeout.labelRes(): Int = when (this) {
    IslandIdleTimeout.ONE_MINUTE -> R.string.island_idle_1_minute
    IslandIdleTimeout.FIVE_MINUTES -> R.string.island_idle_5_minutes
    IslandIdleTimeout.FIFTEEN_MINUTES -> R.string.island_idle_15_minutes
    IslandIdleTimeout.THIRTY_MINUTES -> R.string.island_idle_30_minutes
    IslandIdleTimeout.NEVER -> R.string.island_idle_never
}

private fun DynamicIslandPreset.labelRes(): Int = when (this) {
    DynamicIslandPreset.PILL -> R.string.dynamic_island_preset_pill
    DynamicIslandPreset.LYRICS -> R.string.dynamic_island_preset_lyrics
    DynamicIslandPreset.COMPACT -> R.string.dynamic_island_preset_compact
}

private fun DynamicIslandHostMode.labelRes(): Int = when (this) {
    DynamicIslandHostMode.AUTO -> R.string.dynamic_island_host_auto
    DynamicIslandHostMode.SYSTEM -> R.string.dynamic_island_host_system
    DynamicIslandHostMode.ACCESSIBILITY -> R.string.dynamic_island_host_accessibility
}

private fun IslandTapAction.labelRes(): Int = when (this) {
    IslandTapAction.EXPAND_COLLAPSE -> R.string.dynamic_island_action_expand_collapse
    IslandTapAction.PLAY_PAUSE -> R.string.dynamic_island_action_play_pause
    IslandTapAction.NEXT -> R.string.dynamic_island_action_next
    IslandTapAction.PREVIOUS -> R.string.dynamic_island_action_previous
    IslandTapAction.OPEN_APP -> R.string.dynamic_island_action_open_app
    IslandTapAction.NONE -> R.string.dynamic_island_action_none
}

private fun IslandDragAction.labelRes(): Int = when (this) {
    IslandDragAction.EXPAND_COLLAPSE -> R.string.dynamic_island_action_expand_collapse
    IslandDragAction.OPEN_SHADE -> R.string.dynamic_island_action_open_shade
    IslandDragAction.NONE -> R.string.dynamic_island_action_none
}

private fun IslandFlickAction.labelRes(): Int = when (this) {
    IslandFlickAction.CHANGE_TRACK -> R.string.dynamic_island_action_change_track
    IslandFlickAction.EXPAND_COLLAPSE -> R.string.dynamic_island_action_expand_collapse
    IslandFlickAction.PLAY_PAUSE -> R.string.dynamic_island_action_play_pause
    IslandFlickAction.NONE -> R.string.dynamic_island_action_none
}

private fun IslandShape.labelRes(): Int = when (this) {
    IslandShape.PILL -> R.string.dynamic_island_shape_pill
    IslandShape.CUTOUT -> R.string.dynamic_island_shape_cutout
    IslandShape.ROUNDED -> R.string.dynamic_island_shape_rounded
}

private fun IslandWaveformStyle.labelRes(): Int = when (this) {
    IslandWaveformStyle.BARS -> R.string.dynamic_island_waveform_bars
    IslandWaveformStyle.DOTS -> R.string.dynamic_island_waveform_dots
    IslandWaveformStyle.WAVE -> R.string.dynamic_island_waveform_wave
    IslandWaveformStyle.LINE -> R.string.dynamic_island_waveform_line
}

private fun IslandProgressStyle.labelRes(): Int = when (this) {
    IslandProgressStyle.THIN -> R.string.dynamic_island_progress_thin
    IslandProgressStyle.THICK -> R.string.dynamic_island_progress_thick
    IslandProgressStyle.DOTS -> R.string.dynamic_island_progress_dots
    IslandProgressStyle.SEGMENTED -> R.string.dynamic_island_progress_segmented
}

private fun IslandLyricFont.labelRes(): Int = when (this) {
    IslandLyricFont.DEFAULT -> R.string.dynamic_island_font_default
    IslandLyricFont.SERIF -> R.string.dynamic_island_font_serif
    IslandLyricFont.MONOSPACE -> R.string.dynamic_island_font_monospace
    IslandLyricFont.CONDENSED -> R.string.dynamic_island_font_condensed
    IslandLyricFont.LIGHT -> R.string.dynamic_island_font_light
    IslandLyricFont.MEDIUM -> R.string.dynamic_island_font_medium
    IslandLyricFont.BOLD -> R.string.dynamic_island_font_bold
    IslandLyricFont.BLACK -> R.string.dynamic_island_font_black
    IslandLyricFont.CASUAL -> R.string.dynamic_island_font_casual
    IslandLyricFont.CURSIVE -> R.string.dynamic_island_font_cursive
    IslandLyricFont.SF_PRO -> R.string.dynamic_island_font_sf_pro
    IslandLyricFont.CORMORANT -> R.string.dynamic_island_font_cormorant
    IslandLyricFont.IMPORTED -> R.string.dynamic_island_font_imported
}

private fun IslandGradientPreset.labelRes(): Int = when (this) {
    IslandGradientPreset.NONE -> R.string.island_gradient_none
    IslandGradientPreset.AURORA -> R.string.island_gradient_aurora
    IslandGradientPreset.LILY -> R.string.island_gradient_lily
    IslandGradientPreset.VIOLET -> R.string.island_gradient_violet
    IslandGradientPreset.SUNSET -> R.string.island_gradient_sunset
    IslandGradientPreset.OCEAN -> R.string.island_gradient_ocean
    IslandGradientPreset.ROSE -> R.string.island_gradient_rose
    IslandGradientPreset.CUSTOM -> R.string.island_gradient_custom
}

private fun IslandGradientDirection.labelRes(): Int = when (this) {
    IslandGradientDirection.DIAGONAL_DOWN ->
        R.string.island_gradient_direction_diagonal_down
    IslandGradientDirection.DIAGONAL_UP ->
        R.string.island_gradient_direction_diagonal_up
    IslandGradientDirection.HORIZONTAL -> R.string.island_gradient_direction_horizontal
    IslandGradientDirection.VERTICAL -> R.string.island_gradient_direction_vertical
}

private fun DynamicIslandColor.labelRes(): Int = when (this) {
    DynamicIslandColor.THEME -> R.string.dynamic_island_color_theme
    DynamicIslandColor.LILY -> R.string.dynamic_island_color_lily
    DynamicIslandColor.VIOLET -> R.string.dynamic_island_color_violet
    DynamicIslandColor.ROSE -> R.string.dynamic_island_color_rose
    DynamicIslandColor.AMBER -> R.string.dynamic_island_color_amber
    DynamicIslandColor.MIDNIGHT -> R.string.dynamic_island_color_midnight
    DynamicIslandColor.OCEAN -> R.string.dynamic_island_color_ocean
    DynamicIslandColor.FOREST -> R.string.dynamic_island_color_forest
    DynamicIslandColor.SUNSET -> R.string.dynamic_island_color_sunset
    DynamicIslandColor.GRAPE -> R.string.dynamic_island_color_grape
    DynamicIslandColor.CANDY -> R.string.dynamic_island_color_candy
    DynamicIslandColor.SAND -> R.string.dynamic_island_color_sand
    DynamicIslandColor.SLATE -> R.string.dynamic_island_color_slate
    DynamicIslandColor.CRIMSON -> R.string.dynamic_island_color_crimson
    DynamicIslandColor.TEAL -> R.string.dynamic_island_color_teal
    DynamicIslandColor.CUSTOM -> R.string.dynamic_island_color_custom
    DynamicIslandColor.MONO -> R.string.dynamic_island_color_mono
}
