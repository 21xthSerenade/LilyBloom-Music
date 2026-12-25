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

/** The chosen face's name for the font row: built-in, imported, or app. */
@Composable
internal fun ambientFontLabel(style: AmbientStyle): String {
    val context = LocalContext.current
    if (style.fontChoice == ImportedFonts.CHOICE_IMPORTED) {
        val name = remember(style.fontImportedPath) {
            ImportedFonts.list(context)
                .firstOrNull { it.path == style.fontImportedPath }?.name
        }
        return name ?: stringResource(R.string.dynamic_island_font_imported)
    }
    val font = BuiltInLyricFonts.firstOrNull { it.id == style.fontChoice }
        ?: BuiltInLyricFonts.first()
    return stringResource(font.labelRes)
}

@Composable
internal fun ambientClockFontLabel(style: AmbientStyle): String {
    val font = BuiltInLyricFonts.firstOrNull { it.id == style.clockFontChoice }
        ?: BuiltInLyricFonts.first()
    return stringResource(font.labelRes)
}

/** A signed percent slider: minus to plus either side of the designed size. */
@Composable
internal fun AmbientPercentSliderRow(
    title: String,
    percent: Int,
    onPercent: (Int) -> Unit,
) {
    AmbientValueSliderRow(
        title = title,
        value = percent,
        range = AmbientStyle.MIN_PERCENT..AmbientStyle.MAX_PERCENT,
        format = { AmbientStyleRender.signedPercentLabel(it) },
        onValue = onPercent,
        centreMark = true,
    )
}

/**
 * An amount slider (blur, dark overlay) shown as an absolute percent:
 * the signed style value -50..50 reads 0..100, so the thumb position
 * and the label agree.
 */
@Composable
internal fun AmbientAbsolutePercentSliderRow(
    title: String,
    percent: Int,
    onPercent: (Int) -> Unit,
) {
    AmbientValueSliderRow(
        title = title,
        value = percent + 50,
        range = 0..100,
        format = { "$it%" },
        onValue = { onPercent(it - 50) },
    )
}

@Composable
internal fun AmbientValueSliderRow(
    title: String,
    value: Int,
    range: IntRange,
    format: (Int) -> String,
    onValue: (Int) -> Unit,
    centreMark: Boolean = false,
) {
    val label = format(value)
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
            value = value.toFloat(),
            onValueChange = { onValue(it.roundToInt()) },
            valueRange = range.first.toFloat()..range.last.toFloat(),
            centreMark = centreMark,
            bubbleLabel = label,
        )
    }
}

/** Colour presets in one scrolling row, custom at the end. */
@Composable
internal fun AmbientColorSwatches(
    selectedArgb: Int,
    presets: List<Int>,
    onSelect: (Int) -> Unit,
    onCustom: () -> Unit,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .horizontalScroll(rememberScrollState())
            .padding(start = 20.dp, end = 20.dp, bottom = 16.dp),
        horizontalArrangement = Arrangement.spacedBy(12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        presets.forEach { argb ->
            val selected = argb == selectedArgb
            Box(
                modifier = Modifier
                    .size(38.dp)
                    .clip(CircleShape)
                    .background(Color(argb))
                    .border(
                        width = if (selected) 2.5.dp else 1.dp,
                        color = if (selected) {
                            MaterialTheme.colorScheme.onBackground
                        } else {
                            MaterialTheme.colorScheme.outline.copy(alpha = 0.4f)
                        },
                        shape = CircleShape,
                    )
                    .clickable { onSelect(argb) },
                contentAlignment = Alignment.Center,
            ) {
                if (selected) {
                    Icon(
                        imageVector = SfIcons.Check,
                        contentDescription = null,
                        tint = if (Color(argb).luminance() > 0.5f) {
                            Color.Black
                        } else {
                            Color.White
                        },
                        modifier = Modifier.size(18.dp),
                    )
                }
            }
        }
        val customSelected = selectedArgb != 0 && selectedArgb !in presets
        Box(
            modifier = Modifier
                .size(38.dp)
                .clip(CircleShape)
                .background(
                    if (customSelected) {
                        Color(selectedArgb)
                    } else {
                        MaterialTheme.colorScheme.surfaceVariant
                    },
                )
                .border(
                    width = if (customSelected) 2.5.dp else 1.dp,
                    color = if (customSelected) {
                        MaterialTheme.colorScheme.onBackground
                    } else {
                        MaterialTheme.colorScheme.outline.copy(alpha = 0.4f)
                    },
                    shape = CircleShape,
                )
                .clickable { onCustom() },
            contentAlignment = Alignment.Center,
        ) {
            Icon(
                imageVector = SfIcons.Tune,
                contentDescription = stringResource(
                    R.string.dynamic_island_custom_color,
                ),
                tint = if (
                    customSelected && Color(selectedArgb).luminance() > 0.5f
                ) {
                    Color.Black
                } else if (customSelected) {
                    Color.White
                } else {
                    MaterialTheme.colorScheme.onSurfaceVariant
                },
                modifier = Modifier.size(18.dp),
            )
        }
    }
}

/** A custom colour in the app's elegant popup. */
@Composable
internal fun AmbientCustomColorPopup(
    initialArgb: Int,
    onPick: (Int) -> Unit,
    onDismiss: () -> Unit,
) {
    val hsv = remember(initialArgb) {
        FloatArray(3).also { android.graphics.Color.colorToHSV(initialArgb, it) }
    }
    var hue by remember { mutableFloatStateOf(hsv[0]) }
    var saturation by remember { mutableFloatStateOf(hsv[1]) }
    var brightness by remember { mutableFloatStateOf(hsv[2]) }
    val argb = android.graphics.Color.HSVToColor(
        floatArrayOf(hue, saturation, brightness),
    )
    IosAlertPopup(onDismiss = onDismiss, widthFraction = 0.88f) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 20.dp, vertical = 19.dp),
        ) {
            Text(
                text = stringResource(R.string.dynamic_island_custom_color),
                fontSize = 17.sp,
                fontWeight = FontWeight.SemiBold,
                color = MaterialTheme.colorScheme.onSurface,
                modifier = Modifier.align(Alignment.CenterHorizontally),
            )
            Spacer(Modifier.height(14.dp))
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(56.dp)
                    .clip(RoundedCornerShape(50))
                    .background(Color(argb)),
                contentAlignment = Alignment.Center,
            ) {
                Text(
                    text = stringResource(R.string.dynamic_island_preview_lyric),
                    color = if (Color(argb).luminance() > 0.5f) {
                        Color.Black
                    } else {
                        Color.White
                    },
                    fontWeight = FontWeight.Bold,
                    maxLines = 1,
                    modifier = Modifier.padding(horizontal = 20.dp),
                )
            }
            Spacer(Modifier.height(10.dp))
            AmbientColorSlider(
                label = stringResource(R.string.dynamic_island_custom_hue),
                value = hue,
                range = 0f..360f,
                onValue = { hue = it },
            )
            AmbientColorSlider(
                label = stringResource(R.string.dynamic_island_custom_saturation),
                value = saturation,
                range = 0f..1f,
                onValue = { saturation = it },
            )
            AmbientColorSlider(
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
private fun AmbientColorSlider(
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
        LiquidBubbleSlider(
            value = value,
            onValueChange = onValue,
            valueRange = range,
            modifier = Modifier.weight(1f),
        )
    }
}
