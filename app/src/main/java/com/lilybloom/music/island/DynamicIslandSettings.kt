package com.lilybloom.music.island

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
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
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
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
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.lilybloom.music.R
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
 * The permission is asked for politely and only from here: turning the
 * island on explains what "display over other apps" is for before opening
 * the system screen, and refusing it leaves the choice saved, a quiet
 * "permission needed" row in this section, and the rest of the app exactly
 * as usable as before. Nothing nags from anywhere else.
 */
@Composable
internal fun DynamicIslandSettingsSection() {
    val context = LocalContext.current
    remember(context) { DynamicIslandPreferences.load(context) }
    val settings by DynamicIslandPreferences.settings.collectAsStateWithLifecycle()
    var canDraw by remember { mutableStateOf(DynamicIslandController.canDrawOverlays(context)) }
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
                canDraw = DynamicIslandController.canDrawOverlays(context)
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
            if (DynamicIslandController.canDrawOverlays(context)) {
                DynamicIslandController.ensureStarted(context)
            } else {
                showPermissionDialog = true
            }
        } else {
            DynamicIslandController.stop(context)
        }
    }

    if (showPermissionDialog) {
        AlertDialog(
            onDismissRequest = { showPermissionDialog = false },
            title = { Text(stringResource(R.string.dynamic_island_permission_title)) },
            text = { Text(stringResource(R.string.dynamic_island_permission_body)) },
            confirmButton = {
                TextButton(
                    onClick = {
                        showPermissionDialog = false
                        runCatching {
                            context.startActivity(
                                DynamicIslandController.overlayPermissionIntent(context),
                            )
                        }
                    },
                ) { Text(stringResource(R.string.dynamic_island_permission_grant)) }
            },
            dismissButton = {
                TextButton(onClick = { showPermissionDialog = false }) {
                    Text(stringResource(R.string.dynamic_island_permission_later))
                }
            },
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
        if (settings.enabled && !canDraw) {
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
                title = stringResource(R.string.dynamic_island_position),
            )
            SegmentedControl(
                options = listOf(
                    stringResource(R.string.dynamic_island_position_top_center),
                    stringResource(R.string.dynamic_island_position_top_left),
                    stringResource(R.string.dynamic_island_position_top_right),
                    stringResource(R.string.dynamic_island_position_bottom_center),
                ),
                selectedIndex = DynamicIslandPosition.entries.indexOf(settings.position),
                onSelect = { index ->
                    DynamicIslandPreferences.update(context) {
                        it.copy(position = DynamicIslandPosition.entries[index])
                    }
                },
                modifier = Modifier.padding(start = 16.dp, end = 16.dp, bottom = 14.dp),
            )
            RowDivider()
            SliderRow(
                icon = SfIcons.Tune,
                title = stringResource(R.string.dynamic_island_offset),
                value = "${settings.edgeOffsetDp} dp",
                sliderValue = settings.edgeOffsetDp.toFloat(),
                onSliderValue = { value ->
                    DynamicIslandPreferences.update(context) {
                        it.copy(edgeOffsetDp = value.roundToInt())
                    }
                },
                valueRange = 0f..DynamicIslandPreferences.MAX_OFFSET_DP.toFloat(),
                steps = 31,
                subtitle = stringResource(R.string.dynamic_island_offset_subtitle),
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
            if (settings.preset != DynamicIslandPreset.COMPACT) {
                Spacer(Modifier.width(10.dp))
                Column(modifier = Modifier.width(190.dp)) {
                    Text(
                        text = stringResource(
                            if (settings.preset == DynamicIslandPreset.LYRICS) {
                                R.string.dynamic_island_preview_lyric
                            } else {
                                R.string.dynamic_island_preview_title
                            },
                        ),
                        color = onBackground,
                        style = MaterialTheme.typography.bodyMedium,
                        fontWeight = FontWeight.Bold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
            Spacer(Modifier.width(8.dp))
            Icon(
                SfIcons.Play,
                contentDescription = null,
                tint = onBackground,
                modifier = Modifier.size(20.dp),
            )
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
