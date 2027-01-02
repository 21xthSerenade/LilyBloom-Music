package com.lilybloom.music.floating

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.lilybloom.music.R
import com.lilybloom.music.data.settings.AppSettings
import com.lilybloom.music.ui.player.FloatingLyricMotionStylePickerDialog
import com.lilybloom.music.ui.components.IosSwitch
import com.lilybloom.music.ui.icons.SfIcons
import com.lilybloom.music.ui.screens.RowDivider
import com.lilybloom.music.ui.screens.SettingsGroup
import com.lilybloom.music.ui.screens.SettingsRow
import com.lilybloom.music.ui.screens.SettingsSubRow
import kotlin.math.roundToInt

/** Floating lyrics in Settings, as its own setup page entered from the main Settings page. */
@Composable
internal fun FloatingLyricsSettingsSection() {
    val context = LocalContext.current
    remember(context) {
        FloatingLyricsPreferences.isEnabled(context)
        FloatingLyricsPreferences.style(context)
    }
    val enabled by FloatingLyricsPreferences.enabled.collectAsStateWithLifecycle()
    val style by FloatingLyricsPreferences.style.collectAsStateWithLifecycle()
    val motionStyle by AppSettings.lyricMotionStyle.collectAsStateWithLifecycle()
    var showMotionPicker by rememberSaveable { mutableStateOf(false) }
    var permissionGranted by remember {
        mutableStateOf(FloatingLyricsController.canDrawOverlays(context))
    }
    var showGuide by rememberSaveable { mutableStateOf(false) }
    var guideAwaitingReturn by rememberSaveable { mutableStateOf(false) }

    val lifecycleOwner = LocalLifecycleOwner.current
    DisposableEffect(lifecycleOwner, context) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) {
                permissionGranted =
                    FloatingLyricsController.onPermissionMaybeGranted(context)
                if (guideAwaitingReturn) {
                    guideAwaitingReturn = false
                    if (FloatingLyricsPreferences.isEnabled(context)) {
                        showGuide = true
                    }
                }
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    fun setFloating(value: Boolean) {
        val result = FloatingLyricsController.setEnabled(context, value)
        permissionGranted = FloatingLyricsController.canDrawOverlays(context)
        if (result == FloatingToggleResult.NEEDS_PERMISSION) {
            showGuide = true
        }
    }

    if (showGuide) {
        FloatingPermissionPopup(
            permissionGranted = permissionGranted,
            onOpenSettings = {
                if (permissionGranted) {
                    showGuide = false
                } else {
                    showGuide = false
                    guideAwaitingReturn = true
                    val opened = runCatching {
                        context.startActivity(
                            FloatingLyricsController.overlaySettingsIntent(context),
                        )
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

    SettingsGroup {
        SettingsRow(
            icon = SfIcons.Translate,
            title = stringResource(R.string.floating_lyrics),
            subtitle = stringResource(R.string.floating_lyrics_subtitle),
            trailing = {
                IosSwitch(
                    checked = enabled,
                    onCheckedChange = { setFloating(it) },
                )
            },
            onClick = { setFloating(!enabled) },
        )
        if (enabled) {
            RowDivider()
            SettingsRow(
                icon = SfIcons.Apps,
                title = stringResource(R.string.floating_permission_row),
                subtitle = stringResource(
                    R.string.floating_permission_row_subtitle,
                ),
                value = stringResource(
                    if (permissionGranted) R.string.enabled else R.string.off,
                ),
                onClick = { showGuide = true },
            )
        }
    }

    if (!enabled) return

    SettingsGroup(header = stringResource(R.string.floating_style_group)) {
        FloatingSliderRow(
            title = stringResource(R.string.floating_width),
            value = style.widthDp.toFloat(),
            valueRange = FloatingStyle.MIN_WIDTH_DP.toFloat()..
                FloatingStyle.MAX_WIDTH_DP.toFloat(),
            label = "${style.widthDp} dp",
        ) { value ->
            FloatingLyricsPreferences.updateStyle(context) {
                it.copy(widthDp = value.roundToInt())
            }
        }
        RowDivider()
        SettingsSubRow(
            title = stringResource(R.string.floating_wide),
            checked = style.widthDp >= WIDE_WIDTH_DP,
            onCheckedChange = { wide ->
                FloatingLyricsPreferences.updateStyle(context) {
                    it.copy(
                        widthDp = if (wide) {
                            FloatingStyle.MAX_WIDTH_DP
                        } else {
                            FloatingStyle.DEFAULT_WIDTH_DP
                        },
                    )
                }
            },
        )
        RowDivider()
        SettingsRow(
            icon = SfIcons.Gradient,
            title = stringResource(R.string.floating_background),
        )
        val backgrounds = listOf(
            FloatingBackground.AMOLED to R.string.floating_background_amoled,
            FloatingBackground.AUTOMATIC_ARTWORK to
                R.string.floating_background_automatic,
            FloatingBackground.ARTWORK_BLUR to R.string.floating_background_blur,
            FloatingBackground.PRESET to R.string.floating_background_preset,
            FloatingBackground.CUSTOM to R.string.floating_background_custom,
        )
        Column(modifier = Modifier.padding(bottom = 8.dp)) {
            for ((background, labelRes) in backgrounds) {
                FloatingChoiceRow(
                    label = stringResource(labelRes),
                    selected = style.background == background,
                ) {
                    FloatingLyricsPreferences.updateStyle(context) {
                        it.copy(background = background)
                    }
                }
            }
        }
        if (style.background == FloatingBackground.PRESET) {
            FloatingPresetSwatches(style.presetColorArgb) { color ->
                FloatingLyricsPreferences.updateStyle(context) {
                    it.copy(presetColorArgb = color)
                }
            }
        }
        if (style.background == FloatingBackground.CUSTOM) {
            FloatingCustomColorSliders(style.customColorArgb) { color ->
                FloatingLyricsPreferences.updateStyle(context) {
                    it.copy(customColorArgb = color)
                }
            }
        }
        RowDivider()
        FloatingSliderRow(
            title = stringResource(R.string.floating_opacity),
            value = style.opacityPercent.toFloat(),
            valueRange = FloatingStyle.MIN_OPACITY_PERCENT.toFloat()..100f,
            label = "${style.opacityPercent}%",
        ) { value ->
            FloatingLyricsPreferences.updateStyle(context) {
                it.copy(opacityPercent = value.roundToInt())
            }
        }
        if (style.background == FloatingBackground.ARTWORK_BLUR) {
            RowDivider()
            FloatingSliderRow(
                title = stringResource(R.string.floating_blur),
                value = style.blurPercent.toFloat(),
                valueRange = 0f..100f,
                label = "${style.blurPercent}%",
            ) { value ->
                FloatingLyricsPreferences.updateStyle(context) {
                    it.copy(blurPercent = value.roundToInt())
                }
            }
        }
        RowDivider()
        SettingsRow(
            icon = SfIcons.Animation,
            title = stringResource(R.string.lyric_motion_style),
            subtitle = stringResource(R.string.lyric_motion_style_subtitle),
            value = stringResource(motionStyle.floatingLabelRes()),
            onClick = { showMotionPicker = true },
        )
    }

    if (showMotionPicker) {
        FloatingLyricMotionStylePickerDialog(
            selected = motionStyle,
            onSelect = { AppSettings.setLyricMotionStyle(it) },
            onDismiss = { showMotionPicker = false },
        )
    }

    SettingsGroup(header = stringResource(R.string.floating_behaviour_group)) {
        SettingsSubRow(
            title = stringResource(R.string.floating_lock_touch_through),
            subtitle = stringResource(
                R.string.floating_lock_touch_through_subtitle,
            ),
            checked = style.lockTouchThrough,
            onCheckedChange = { locked ->
                FloatingLyricsPreferences.updateStyle(context) {
                    it.copy(lockTouchThrough = locked)
                }
            },
        )
        RowDivider()
        SettingsSubRow(
            title = stringResource(R.string.floating_hide_when_paused),
            subtitle = stringResource(
                R.string.floating_hide_when_paused_subtitle,
            ),
            checked = style.hideWhenPaused,
            onCheckedChange = { hide ->
                FloatingLyricsPreferences.updateStyle(context) {
                    it.copy(hideWhenPaused = hide)
                }
            },
        )
        RowDivider()
        SettingsRow(
            icon = SfIcons.Revert,
            title = stringResource(R.string.floating_reset_style),
            onClick = { FloatingLyricsPreferences.resetStyle(context) },
        )
    }
}

