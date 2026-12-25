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

/** Many colour presets in one scrolling row, custom included. */
@Composable
internal fun ColorSwatches(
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

/** The expanded card's gradient source, named in words. */
@Composable
internal fun GradientSourcePopup(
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
internal fun GradientSwatches(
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
internal fun CustomColorPopup(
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
        LiquidBubbleSlider(
            value = value,
            onValueChange = onValue,
            valueRange = range,
            modifier = Modifier.weight(1f),
        )
    }
}
