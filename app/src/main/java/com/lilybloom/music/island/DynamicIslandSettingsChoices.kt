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

/** An elegant in-app choice popup: title, optional note, options, cancel. */
@Composable
internal fun ChoicePopup(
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

/** One calibration value with tenth-of-a-dp steps. */
@OptIn(ExperimentalFoundationApi::class)
@Composable
internal fun CalibrationRow(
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
internal fun previewColors(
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

internal fun IslandIdleTimeout.labelRes(): Int = when (this) {
    IslandIdleTimeout.ONE_MINUTE -> R.string.island_idle_1_minute
    IslandIdleTimeout.FIVE_MINUTES -> R.string.island_idle_5_minutes
    IslandIdleTimeout.FIFTEEN_MINUTES -> R.string.island_idle_15_minutes
    IslandIdleTimeout.THIRTY_MINUTES -> R.string.island_idle_30_minutes
    IslandIdleTimeout.NEVER -> R.string.island_idle_never
}

internal fun DynamicIslandPreset.labelRes(): Int = when (this) {
    DynamicIslandPreset.PILL -> R.string.dynamic_island_preset_pill
    DynamicIslandPreset.LYRICS -> R.string.dynamic_island_preset_lyrics
    DynamicIslandPreset.COMPACT -> R.string.dynamic_island_preset_compact
}

private fun DynamicIslandHostMode.labelRes(): Int = when (this) {
    DynamicIslandHostMode.AUTO -> R.string.dynamic_island_host_auto
    DynamicIslandHostMode.SYSTEM -> R.string.dynamic_island_host_system
    DynamicIslandHostMode.ACCESSIBILITY -> R.string.dynamic_island_host_accessibility
}

internal fun IslandTapAction.labelRes(): Int = when (this) {
    IslandTapAction.EXPAND_COLLAPSE -> R.string.dynamic_island_action_expand_collapse
    IslandTapAction.PLAY_PAUSE -> R.string.dynamic_island_action_play_pause
    IslandTapAction.NEXT -> R.string.dynamic_island_action_next
    IslandTapAction.PREVIOUS -> R.string.dynamic_island_action_previous
    IslandTapAction.OPEN_APP -> R.string.dynamic_island_action_open_app
    IslandTapAction.NONE -> R.string.dynamic_island_action_none
}

internal fun IslandDragAction.labelRes(): Int = when (this) {
    IslandDragAction.EXPAND_COLLAPSE -> R.string.dynamic_island_action_expand_collapse
    IslandDragAction.OPEN_SHADE -> R.string.dynamic_island_action_open_shade
    IslandDragAction.NONE -> R.string.dynamic_island_action_none
}

internal fun IslandFlickAction.labelRes(): Int = when (this) {
    IslandFlickAction.CHANGE_TRACK -> R.string.dynamic_island_action_change_track
    IslandFlickAction.EXPAND_COLLAPSE -> R.string.dynamic_island_action_expand_collapse
    IslandFlickAction.PLAY_PAUSE -> R.string.dynamic_island_action_play_pause
    IslandFlickAction.NONE -> R.string.dynamic_island_action_none
}

internal fun IslandShape.labelRes(): Int = when (this) {
    IslandShape.PILL -> R.string.dynamic_island_shape_pill
    IslandShape.CUTOUT -> R.string.dynamic_island_shape_cutout
    IslandShape.ROUNDED -> R.string.dynamic_island_shape_rounded
}

internal fun IslandWaveformStyle.labelRes(): Int = when (this) {
    IslandWaveformStyle.BARS -> R.string.dynamic_island_waveform_bars
    IslandWaveformStyle.DOTS -> R.string.dynamic_island_waveform_dots
    IslandWaveformStyle.WAVE -> R.string.dynamic_island_waveform_wave
    IslandWaveformStyle.LINE -> R.string.dynamic_island_waveform_line
}

internal fun IslandProgressStyle.labelRes(): Int = when (this) {
    IslandProgressStyle.THIN -> R.string.dynamic_island_progress_thin
    IslandProgressStyle.THICK -> R.string.dynamic_island_progress_thick
    IslandProgressStyle.DOTS -> R.string.dynamic_island_progress_dots
    IslandProgressStyle.SEGMENTED -> R.string.dynamic_island_progress_segmented
}

internal fun IslandLyricFont.labelRes(): Int = when (this) {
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

internal fun IslandGradientPreset.labelRes(): Int = when (this) {
    IslandGradientPreset.NONE -> R.string.island_gradient_none
    IslandGradientPreset.AURORA -> R.string.island_gradient_aurora
    IslandGradientPreset.LILY -> R.string.island_gradient_lily
    IslandGradientPreset.VIOLET -> R.string.island_gradient_violet
    IslandGradientPreset.SUNSET -> R.string.island_gradient_sunset
    IslandGradientPreset.OCEAN -> R.string.island_gradient_ocean
    IslandGradientPreset.ROSE -> R.string.island_gradient_rose
    IslandGradientPreset.CUSTOM -> R.string.island_gradient_custom
}

internal fun IslandGradientDirection.labelRes(): Int = when (this) {
    IslandGradientDirection.DIAGONAL_DOWN ->
        R.string.island_gradient_direction_diagonal_down
    IslandGradientDirection.DIAGONAL_UP ->
        R.string.island_gradient_direction_diagonal_up
    IslandGradientDirection.HORIZONTAL -> R.string.island_gradient_direction_horizontal
    IslandGradientDirection.VERTICAL -> R.string.island_gradient_direction_vertical
}

internal fun DynamicIslandColor.labelRes(): Int = when (this) {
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
