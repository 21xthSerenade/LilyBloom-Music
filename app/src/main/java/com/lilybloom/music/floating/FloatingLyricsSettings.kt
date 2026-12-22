package com.lilybloom.music.floating

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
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
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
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
import androidx.compose.ui.res.painterResource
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
import com.lilybloom.music.data.lyrics.LyricMotionStyle
import com.lilybloom.music.data.settings.AppSettings
import com.lilybloom.music.ui.player.LyricMotionStylePickerDialog
import com.lilybloom.music.ui.components.IosSwitch
import com.lilybloom.music.ui.components.LiquidBubbleSlider
import com.lilybloom.music.ui.components.iosMenuColors
import com.lilybloom.music.ui.components.iosMenuPanel
import com.lilybloom.music.ui.icons.SfIcons
import com.lilybloom.music.ui.screens.RowDivider
import com.lilybloom.music.ui.screens.SettingsGroup
import com.lilybloom.music.ui.screens.SettingsRow
import com.lilybloom.music.ui.screens.SettingsSubRow
import kotlin.math.roundToInt

/**
 * Floating lyrics in Settings, as its own setup page entered from
 * the main Settings page beside Dynamic Island and Ambient, with
 * back returning there: the switch, the one permission it needs
 * with its live state, and the style that shapes the bubble and
 * popup. This page is the one place that style is edited; the
 * popup's gear opens it rather than carrying a second copy of
 * every control. Turning it on without the permission opens the guide popup;
 * returning from the system screen reopens it on the ready state.
 * Nothing else in the app is gated on the switch or the permission.
 */
@Composable
internal fun FloatingLyricsSettingsSection() {
    val context = LocalContext.current
    remember(context) {
        FloatingLyricsPreferences.isEnabled(context)
        FloatingLyricsPreferences.style(context)
    }
    val enabled by FloatingLyricsPreferences.enabled.collectAsStateWithLifecycle()
    val style by FloatingLyricsPreferences.style.collectAsStateWithLifecycle()
    // The motion style is the shared choice, not a floating-only one:
    // picking it here stages the player and the lyric video too.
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
        // Five named fills read better as choice rows than as a
        // segmented control squeezed to a word each.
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
        LyricMotionStylePickerDialog(
            selected = motionStyle,
            // The shared choice only: the floating engine collects
            // it and restyles the live popup in the same turn, so
            // picking here is visible on the card without reopening
            // it, exactly as picking in the player is.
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

private const val WIDE_WIDTH_DP = 400

@Composable
private fun FloatingChoiceRow(
    label: String,
    selected: Boolean,
    onClick: () -> Unit,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(start = 20.dp, end = 20.dp, bottom = 6.dp)
            .clip(RoundedCornerShape(14.dp))
            .background(
                if (selected) {
                    MaterialTheme.colorScheme.onBackground.copy(alpha = 0.10f)
                } else {
                    MaterialTheme.colorScheme.onBackground.copy(alpha = 0.04f)
                },
            )
            .clickable { onClick() }
            .padding(horizontal = 14.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.bodyLarge,
            fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal,
            color = MaterialTheme.colorScheme.onBackground,
            modifier = Modifier.weight(1f),
        )
        if (selected) {
            Text(
                text = "✓",
                style = MaterialTheme.typography.bodyLarge,
                fontWeight = FontWeight.SemiBold,
                color = MaterialTheme.colorScheme.onBackground,
            )
        }
    }
}

@Composable
private fun FloatingSliderRow(
    title: String,
    value: Float,
    valueRange: ClosedFloatingPointRange<Float>,
    label: String,
    onValue: (Float) -> Unit,
) {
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
            value = value,
            onValueChange = onValue,
            valueRange = valueRange,
            bubbleLabel = label,
        )
    }
}

@Composable
private fun FloatingPresetSwatches(
    selectedArgb: Int,
    onSelect: (Int) -> Unit,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .horizontalScroll(rememberScrollState())
            .padding(start = 20.dp, end = 20.dp, bottom = 14.dp),
        horizontalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        for (color in FloatingStyle.PRESETS) {
            val selected = selectedArgb == color
            Box(
                modifier = Modifier
                    .size(40.dp)
                    .clip(CircleShape)
                    .background(Color(color))
                    .border(
                        width = if (selected) 3.dp else 1.dp,
                        color = if (selected) {
                            MaterialTheme.colorScheme.onBackground
                        } else {
                            MaterialTheme.colorScheme.outline
                        },
                        shape = CircleShape,
                    )
                    .clickable { onSelect(color) },
            )
        }
    }
}

@Composable
private fun FloatingCustomColorSliders(
    colorArgb: Int,
    onColor: (Int) -> Unit,
) {
    val red = android.graphics.Color.red(colorArgb)
    val green = android.graphics.Color.green(colorArgb)
    val blue = android.graphics.Color.blue(colorArgb)
    Column(modifier = Modifier.padding(bottom = 8.dp)) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(start = 20.dp, end = 20.dp, bottom = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Box(
                modifier = Modifier
                    .size(44.dp)
                    .clip(RoundedCornerShape(14.dp))
                    .background(Color(colorArgb))
                    .border(
                        1.dp,
                        MaterialTheme.colorScheme.outline,
                        RoundedCornerShape(14.dp),
                    ),
            )
            Spacer(Modifier.width(12.dp))
            Text(
                text = "#%06X".format(colorArgb and 0xFFFFFF),
                style = MaterialTheme.typography.bodyLarge,
                fontWeight = FontWeight.SemiBold,
                color = MaterialTheme.colorScheme.onBackground,
            )
        }
        FloatingSliderRow(
            title = stringResource(R.string.floating_color_red),
            value = red.toFloat(),
            valueRange = 0f..255f,
            label = red.toString(),
        ) { value ->
            onColor(
                android.graphics.Color.rgb(value.roundToInt(), green, blue),
            )
        }
        FloatingSliderRow(
            title = stringResource(R.string.floating_color_green),
            value = green.toFloat(),
            valueRange = 0f..255f,
            label = green.toString(),
        ) { value ->
            onColor(
                android.graphics.Color.rgb(red, value.roundToInt(), blue),
            )
        }
        FloatingSliderRow(
            title = stringResource(R.string.floating_color_blue),
            value = blue.toFloat(),
            valueRange = 0f..255f,
            label = blue.toString(),
        ) { value ->
            onColor(
                android.graphics.Color.rgb(red, green, value.roundToInt()),
            )
        }
    }
}

/**
 * The elegant in-app guide for the one permission floating lyrics
 * needs, in the same popup language as the ambient guide: what it is,
 * the single step with its live state, and Later as a real answer.
 * The switch stays on either way; granting the permission brings the
 * bubble up without another tap.
 */
@Composable
internal fun FloatingPermissionPopup(
    permissionGranted: Boolean,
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
                        if (dark) {
                            Color.White.copy(alpha = 0.10f)
                        } else {
                            Color.Black.copy(alpha = 0.06f)
                        },
                    ),
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    painter = painterResource(R.drawable.ic_floating_lyrics),
                    contentDescription = null,
                    tint = colors.label,
                    modifier = Modifier.size(28.dp),
                )
            }
            Spacer(Modifier.height(16.dp))
            Text(
                text = stringResource(
                    if (permissionGranted) {
                        R.string.floating_permission_done_title
                    } else {
                        R.string.floating_permission_title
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
                    if (permissionGranted) {
                        R.string.floating_permission_done_body
                    } else {
                        R.string.floating_permission_body
                    },
                ),
                color = colors.secondaryLabel,
                fontSize = 15.sp,
                lineHeight = 20.sp,
                textAlign = TextAlign.Center,
            )
            Spacer(Modifier.height(16.dp))
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Box(
                    modifier = Modifier
                        .size(26.dp)
                        .clip(CircleShape)
                        .background(
                            if (permissionGranted) {
                                colors.label
                            } else {
                                if (dark) {
                                    Color.White.copy(alpha = 0.12f)
                                } else {
                                    Color.Black.copy(alpha = 0.08f)
                                }
                            },
                        ),
                    contentAlignment = Alignment.Center,
                ) {
                    Text(
                        text = if (permissionGranted) "✓" else "1",
                        color = if (permissionGranted) {
                            MaterialTheme.colorScheme.background
                        } else {
                            colors.label
                        },
                        fontSize = 14.sp,
                        fontWeight = FontWeight.SemiBold,
                    )
                }
                Spacer(Modifier.width(12.dp))
                Text(
                    text = stringResource(
                        if (permissionGranted) {
                            R.string.floating_permission_ready
                        } else {
                            R.string.floating_permission_step
                        },
                    ),
                    color = colors.label,
                    fontSize = 15.sp,
                    lineHeight = 20.sp,
                    modifier = Modifier.weight(1f),
                )
            }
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
                        if (permissionGranted) {
                            R.string.done
                        } else {
                            R.string.floating_permission_continue
                        },
                    ),
                    color = if (dark) Color.Black else Color.White,
                    fontSize = 16.sp,
                    fontWeight = FontWeight.SemiBold,
                )
            }
            if (!permissionGranted) {
                Spacer(Modifier.height(6.dp))
                Row(
                    modifier = Modifier
                        .clip(RoundedCornerShape(50))
                        .clickable(
                            interactionSource = remember {
                                MutableInteractionSource()
                            },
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

/** The shared motion style's name, in the app's own strings. */
private fun LyricMotionStyle.floatingLabelRes(): Int = when (this) {
    LyricMotionStyle.KaraokeSweep -> R.string.lyric_motion_karaoke_sweep
    LyricMotionStyle.WordRise -> R.string.lyric_motion_word_rise
    LyricMotionStyle.Wave -> R.string.lyric_motion_wave
    LyricMotionStyle.Zoom -> R.string.lyric_motion_zoom
    LyricMotionStyle.Blur -> R.string.lyric_motion_blur
    LyricMotionStyle.Glitch -> R.string.lyric_motion_glitch
    LyricMotionStyle.Bounce -> R.string.lyric_motion_bounce
    LyricMotionStyle.Typewriter -> R.string.lyric_motion_typewriter
    LyricMotionStyle.Flip -> R.string.lyric_motion_flip
    LyricMotionStyle.Rotate -> R.string.lyric_motion_rotate
    LyricMotionStyle.WordScale -> R.string.lyric_motion_word_scale
    LyricMotionStyle.WordColor -> R.string.lyric_motion_word_color
    LyricMotionStyle.Underline -> R.string.lyric_motion_underline
    LyricMotionStyle.Float -> R.string.lyric_motion_float
    LyricMotionStyle.Particles -> R.string.lyric_motion_particles
    LyricMotionStyle.BeatShake -> R.string.lyric_motion_beat_shake
    LyricMotionStyle.SplitLetters -> R.string.lyric_motion_split_letters
    LyricMotionStyle.CodeEditor -> R.string.lyric_motion_code_editor
}
