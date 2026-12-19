package com.lilybloom.music.island

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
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
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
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
 * The accessibility service is asked for politely and only from here:
 * turning the island on explains what the service is for before opening the
 * system screen, and refusing it leaves the choice saved, a quiet
 * "permission needed" row in this section, and the rest of the app exactly
 * as usable as before. Nothing nags from anywhere else. Calibration of the
 * capsule around the camera cutout lives here too, in tenth-of-a-dp steps.
 */
@Composable
internal fun DynamicIslandSettingsSection() {
    val context = LocalContext.current
    remember(context) { DynamicIslandPreferences.load(context) }
    val settings by DynamicIslandPreferences.settings.collectAsStateWithLifecycle()
    var accessibilityEnabled by remember {
        mutableStateOf(DynamicIslandController.isAccessibilityEnabled(context))
    }
    var notificationsGranted by remember {
        mutableStateOf(DynamicIslandNotificationListener.isEnabled(context))
    }
    var showPermissionDialog by remember { mutableStateOf(false) }

    // Returning from the system permission screen is the moment the answer
    // changes, so that is when it is re-read and the service started.
    val lifecycleOwner = LocalLifecycleOwner.current
    DisposableEffect(lifecycleOwner, context) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) {
                accessibilityEnabled = DynamicIslandController.isAccessibilityEnabled(context)
                notificationsGranted = DynamicIslandNotificationListener.isEnabled(context)
                DynamicIslandController.ensureStarted(context)
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    fun setEnabled(enabled: Boolean) {
        DynamicIslandPreferences.update(context) { it.copy(enabled = enabled) }
        if (enabled) {
            if (DynamicIslandController.isAccessibilityEnabled(context)) {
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
        IosAlertPopup(onDismiss = { showPermissionDialog = false }) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 19.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                Text(
                    text = stringResource(R.string.dynamic_island_permission_title),
                    style = MaterialTheme.typography.bodyLarge.copy(
                        fontSize = 17.sp,
                        fontWeight = FontWeight.W600,
                    ),
                    color = MaterialTheme.colorScheme.onSurface,
                    textAlign = TextAlign.Center,
                )
                Text(
                    text = stringResource(R.string.dynamic_island_permission_body),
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
                label = stringResource(R.string.dynamic_island_permission_grant),
                emphasised = true,
                onClick = {
                    showPermissionDialog = false
                    runCatching {
                        context.startActivity(
                            DynamicIslandController.accessibilitySettingsIntent(),
                        )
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
        if (settings.enabled && !accessibilityEnabled) {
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
            IslandPreview(settings)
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
            SettingsRow(
                icon = SfIcons.Gradient,
                title = stringResource(R.string.dynamic_island_color),
                value = stringResource(settings.color.labelRes()),
            )
            ColorSwatches(settings.color) { color ->
                DynamicIslandPreferences.update(context) { it.copy(color = color) }
            }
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
            CalibrationRow(
                title = stringResource(R.string.dynamic_island_width),
                valueDp = settings.capsuleWidthDp,
                range = DynamicIslandPreferences.MIN_CAPSULE_WIDTH..
                    DynamicIslandPreferences.MAX_CAPSULE_WIDTH,
                onValueDp = { value ->
                    DynamicIslandPreferences.update(context) {
                        it.copy(capsuleWidthDp = value)
                    }
                },
            )
            CalibrationRow(
                title = stringResource(R.string.dynamic_island_height),
                valueDp = settings.capsuleHeightDp,
                range = DynamicIslandPreferences.MIN_CAPSULE_HEIGHT..
                    DynamicIslandPreferences.MAX_CAPSULE_HEIGHT,
                onValueDp = { value ->
                    DynamicIslandPreferences.update(context) {
                        it.copy(capsuleHeightDp = value)
                    }
                },
            )
            SettingsSubRow(
                title = stringResource(R.string.dynamic_island_cutout_shape),
                subtitle = stringResource(R.string.dynamic_island_cutout_shape_subtitle),
                checked = settings.cutoutShape,
                onCheckedChange = { value ->
                    DynamicIslandPreferences.update(context) { it.copy(cutoutShape = value) }
                },
            )
            RowDivider()
            SettingsRow(
                icon = SfIcons.Appearance,
                title = stringResource(R.string.dynamic_island_animation),
            )
            SliderRow(
                icon = SfIcons.Tune,
                title = stringResource(R.string.dynamic_island_animation_duration),
                value = "${settings.animationDurationMs} ms",
                sliderValue = settings.animationDurationMs.toFloat(),
                onSliderValue = { value ->
                    DynamicIslandPreferences.update(context) {
                        it.copy(animationDurationMs = value.roundToInt())
                    }
                },
                valueRange = DynamicIslandPreferences.MIN_ANIMATION_DURATION_MS.toFloat()..
                    DynamicIslandPreferences.MAX_ANIMATION_DURATION_MS.toFloat(),
                steps = 14,
            )
            SliderRow(
                icon = SfIcons.Tune,
                title = stringResource(R.string.dynamic_island_animation_elasticity),
                value = "${(settings.animationElasticity * 100).roundToInt()}%",
                sliderValue = settings.animationElasticity,
                onSliderValue = { value ->
                    DynamicIslandPreferences.update(context) {
                        it.copy(animationElasticity = value)
                    }
                },
                valueRange = 0f..1f,
                steps = 19,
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
            RowDivider()
            SettingsSubRow(
                title = stringResource(R.string.dynamic_island_show_lyrics),
                subtitle = stringResource(R.string.dynamic_island_show_lyrics_subtitle),
                checked = settings.showLyrics,
                onCheckedChange = { value ->
                    DynamicIslandPreferences.update(context) { it.copy(showLyrics = value) }
                },
            )
            RowDivider()
            // Optional, and only ever asked for here: notification access
            // lets another app's notification fold the expanded island back
            // into its pill. Refusing it changes nothing else, and nothing
            // anywhere else in the app mentions it again.
            SettingsRow(
                icon = Icons.Rounded.Notifications,
                title = stringResource(R.string.dynamic_island_notifications),
                subtitle = stringResource(R.string.dynamic_island_notifications_subtitle),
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
    }
}

/** A still of the island as currently set up, since the real one steps aside in-app. */
@Composable
private fun IslandPreview(settings: DynamicIslandSettings) {
    // The pill itself is always AMOLED black with white content, in light
    // and dark mode alike; the chosen colour dresses only the open card,
    // so the preview of the pill never changes with the swatches below.
    val background = Color.Black
    val onBackground = Color.White
    val accent = Color.White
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
                .clip(RoundedCornerShape(999.dp))
                .background(background)
                .padding(horizontal = 12.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Box(
                modifier = Modifier
                    .size((34 * settings.sizeScale).dp)
                    .clip(RoundedCornerShape(10.dp))
                    .background(accent),
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    SfIcons.MusicNote,
                    contentDescription = null,
                    tint = background,
                    modifier = Modifier.size(18.dp),
                )
            }
            if (settings.preset == DynamicIslandPreset.LYRICS) {
                Spacer(Modifier.width(10.dp))
                Text(
                    text = stringResource(R.string.dynamic_island_preview_lyric),
                    color = onBackground,
                    style = MaterialTheme.typography.bodyMedium,
                    fontWeight = FontWeight.Bold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.width(150.dp),
                )
            } else if (settings.preset == DynamicIslandPreset.PILL) {
                // The camera's own black rests between the cover and the
                // waveform; the preview leaves that space empty.
                Spacer(Modifier.width(64.dp))
            }
            Spacer(Modifier.width(10.dp))
            Row(
                horizontalArrangement = Arrangement.spacedBy(3.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                listOf(10, 18, 13, 20, 11).forEach { barHeight ->
                    Box(
                        modifier = Modifier
                            .width(4.dp)
                            .height(barHeight.dp)
                            .clip(RoundedCornerShape(2.dp))
                            .background(accent),
                    )
                }
            }
        }
    }
}

@Composable
private fun ColorSwatches(selected: DynamicIslandColor, onSelect: (DynamicIslandColor) -> Unit) {
    val dark = MaterialTheme.colorScheme.background.luminance() < 0.5f
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(start = 16.dp, end = 16.dp, bottom = 14.dp),
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        DynamicIslandColor.entries.forEach { color ->
            val (background, _, _) = previewColors(color, dark)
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
                }
            }
        }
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
                text = "\u2212",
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

private fun previewColors(color: DynamicIslandColor, dark: Boolean): Triple<Color, Color, Color> =
    when (color) {
        DynamicIslandColor.THEME -> if (dark) {
            Triple(Color(0xFF1C1E24), Color.White, Color(0xFF7FE3C3))
        } else {
            Triple(Color.White, Color(0xFF14181D), Color(0xFF0E7C66))
        }
        DynamicIslandColor.LILY -> Triple(Color(0xFF0B3B34), Color.White, Color(0xFF7FE3C3))
        DynamicIslandColor.VIOLET -> Triple(Color(0xFF2A1B4D), Color.White, Color(0xFFC4B5FD))
        DynamicIslandColor.ROSE -> Triple(Color(0xFF4A1028), Color.White, Color(0xFFFDA4AF))
        DynamicIslandColor.AMBER -> Triple(Color(0xFF3D2A08), Color.White, Color(0xFFFCD34D))
        DynamicIslandColor.MONO -> Triple(Color.Black, Color.White, Color.White)
    }

private fun DynamicIslandPreset.labelRes(): Int = when (this) {
    DynamicIslandPreset.PILL -> R.string.dynamic_island_preset_pill
    DynamicIslandPreset.LYRICS -> R.string.dynamic_island_preset_lyrics
    DynamicIslandPreset.COMPACT -> R.string.dynamic_island_preset_compact
}

private fun DynamicIslandColor.labelRes(): Int = when (this) {
    DynamicIslandColor.THEME -> R.string.dynamic_island_color_theme
    DynamicIslandColor.LILY -> R.string.dynamic_island_color_lily
    DynamicIslandColor.VIOLET -> R.string.dynamic_island_color_violet
    DynamicIslandColor.ROSE -> R.string.dynamic_island_color_rose
    DynamicIslandColor.AMBER -> R.string.dynamic_island_color_amber
    DynamicIslandColor.MONO -> R.string.dynamic_island_color_mono
}
