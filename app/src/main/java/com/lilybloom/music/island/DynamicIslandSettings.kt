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
import com.lilybloom.music.ui.components.LiquidBubbleSlider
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

/** One island state's complete style group: the mini pill and the expanded card each get. */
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
