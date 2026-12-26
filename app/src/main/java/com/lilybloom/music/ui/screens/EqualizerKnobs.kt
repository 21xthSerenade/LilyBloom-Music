package com.lilybloom.music.ui.screens

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.spring
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.positionChanged
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.lilybloom.music.R
import com.lilybloom.music.playback.EqLayout
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.lilybloom.music.data.settings.AppSettings
import com.lilybloom.music.ui.components.LocalLiquidGlassEnabled
import com.lilybloom.music.ui.components.isGlassSupported
import com.lilybloom.music.ui.player.drawLiquidGlassRoundThumb
import androidx.compose.ui.graphics.luminance
import com.lilybloom.music.ui.haptics.Haptic
import com.lilybloom.music.ui.haptics.rememberHaptics
import java.util.Locale
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.sin
import kotlin.math.roundToInt

/** One of the Tone tab's percent sliders: label and reading over a centre-out track. */
@Composable
internal fun PercentSliderRow(
    label: String,
    percent: Int,
    enabled: Boolean,
    onChange: (Int) -> Unit,
) {
    val haptics = rememberHaptics()
    val trackColor = MaterialTheme.colorScheme.outline
    val fillColor = Color(0xFF34C759).copy(alpha = if (enabled) 1f else 0.35f)
    val knobColor = MaterialTheme.colorScheme.onSurface
    val range = EqLayout.TONE_PERCENT_RANGE
    val latest by rememberUpdatedState(percent)
    val currentOnChange by rememberUpdatedState(onChange)
    var pressed by remember { mutableStateOf(false) }
    val glassEnabled = LocalLiquidGlassEnabled.current && isGlassSupported()
    val reduceAnimation by AppSettings.reduceAnimation.collectAsStateWithLifecycle()
    val grow by animateFloatAsState(
        targetValue = if (pressed) 1f else 0f,
        animationSpec = if (reduceAnimation) {
            snap()
        } else {
            spring(dampingRatio = 0.45f, stiffness = 450f)
        },
        label = "knobGrow",
    )

    Column(Modifier.padding(horizontal = ROW_INSET, vertical = 14.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(
                text = label,
                style = MaterialTheme.typography.bodyLarge,
                color = MaterialTheme.colorScheme.onBackground,
                modifier = Modifier.weight(1f),
            )
            Text(
                text = signedPercent(percent),
                style = MaterialTheme.typography.bodyLarge,
                color = if (percent == 0) {
                    MaterialTheme.colorScheme.onSurfaceVariant
                } else {
                    MaterialTheme.colorScheme.onBackground
                },
            )
        }
        Spacer(Modifier.height(10.dp))
        Canvas(
            modifier = Modifier
                .fillMaxWidth()
                .height(KNOB_RADIUS * 2 + 8.dp)
                .semantics { contentDescription = "$label ${signedPercent(percent)}" }
                .pointerInput(enabled) {
                    if (!enabled) return@pointerInput
                    awaitEachGesture {
                        val down = awaitFirstDown(requireUnconsumed = false)
                        down.consume()
                        pressed = true
                        var last = latest
                        fun report(offset: Offset) {
                            val inset = KNOB_RADIUS.toPx()
                            val usable = (size.width - inset * 2).coerceAtLeast(1f)
                            val fraction = ((offset.x - inset) / usable).coerceIn(0f, 1f)
                            val raw = (fraction * 2f - 1f) * range
                            val snapped = if (abs(raw) < PERCENT_DETENT) 0 else raw.roundToInt()
                            if (snapped != last) {
                                if (snapped == 0 || snapped % 10 == 0) haptics.play(Haptic.Tick)
                                last = snapped
                                currentOnChange(snapped)
                            }
                        }
                        report(down.position)
                        while (true) {
                            val event = awaitPointerEvent()
                            val change = event.changes.firstOrNull { it.id == down.id } ?: break
                            if (!change.pressed) {
                                change.consume()
                                pressed = false
                                break
                            }
                            if (change.positionChanged()) {
                                change.consume()
                                report(change.position)
                            }
                        }
                    }
                },
        ) {
            val inset = KNOB_RADIUS.toPx()
            val usable = size.width - inset * 2
            val centreY = size.height / 2
            val centreX = inset + usable / 2
            val trackHeight = TRACK_WIDTH.toPx()
            val knobX = inset + usable * (percent + range) / (range * 2f)

            drawRoundRect(
                color = trackColor,
                topLeft = Offset(inset, centreY - trackHeight / 2),
                size = Size(usable, trackHeight),
                cornerRadius = CornerRadius(trackHeight / 2),
            )
            if (percent != 0) {
                drawRoundRect(
                    color = fillColor,
                    topLeft = Offset(minOf(centreX, knobX), centreY - trackHeight / 2),
                    size = Size(abs(centreX - knobX), trackHeight),
                    cornerRadius = CornerRadius(trackHeight / 2),
                )
            }
            drawLine(
                color = trackColor.copy(alpha = 0.9f),
                start = Offset(centreX, centreY - trackHeight),
                end = Offset(centreX, centreY + trackHeight),
                strokeWidth = 1.dp.toPx(),
            )
            val roundWidth = 18.dp.toPx()
            val morphHalf = roundWidth / 2f *
                (1f + 0.07f * grow.coerceIn(-0.18f, 1.18f))
            val roundCentreX = knobX.coerceIn(
                morphHalf,
                (size.width - morphHalf).coerceAtLeast(morphHalf),
            )
            drawLiquidGlassRoundThumb(
                center = Offset(roundCentreX, centreY),
                width = roundWidth,
                height = 18.dp.toPx(),
                trackThickness = trackHeight,
                filledColor = fillColor,
                inactiveColor = trackColor.copy(alpha = 0.55f),
                fillStartOffset = if (knobX <= inset + 0.5f) {
                    -roundWidth / 2f
                } else {
                    minOf(centreX, knobX) - roundCentreX
                },
                fillEndOffset = if (knobX >= inset + usable - 0.5f) {
                    roundWidth / 2f
                } else {
                    maxOf(centreX, knobX) - roundCentreX
                },
                frost = knobColor.luminance() < 0.5f,
                glassEnabled = glassEnabled,
                pressedAmount = grow,
                enabled = enabled,
            )
        }
    }
}

/** A rotary knob for the Tone tab's lower pair, turned by dragging vertically. */
@Composable
internal fun KnobControl(
    label: String,
    valueText: String,
    fraction: Float,
    enabled: Boolean,
    onFractionChange: (Float) -> Unit,
) {
    val haptics = rememberHaptics()
    val trackColor = MaterialTheme.colorScheme.outline
    val fillColor = Color(0xFF34C759).copy(alpha = if (enabled) 1f else 0.35f)
    val knobColor = MaterialTheme.colorScheme.onSurface
    val rimColor = MaterialTheme.colorScheme.onSurfaceVariant
    val latest by rememberUpdatedState(fraction)
    val currentOnChange by rememberUpdatedState(onFractionChange)

    Column(horizontalAlignment = Alignment.CenterHorizontally) {
        Box(
            modifier = Modifier
                .size(KNOB_DIAMETER)
                .semantics { contentDescription = "$label $valueText" }
                .pointerInput(enabled) {
                    if (!enabled) return@pointerInput
                    awaitEachGesture {
                        val down = awaitFirstDown(requireUnconsumed = false)
                        down.consume()
                        val startFraction = latest
                        var last = startFraction
                        fun report(offset: Offset) {
                            val travel = KNOB_TRAVEL.toPx().coerceAtLeast(1f)
                            val raw = (startFraction + (down.position.y - offset.y) / travel)
                                .coerceIn(0f, 1f)
                            val snapped = if (abs(raw - 0.5f) < KNOB_DETENT) 0.5f else raw
                            if (abs(snapped - last) > 0.001f) {
                                if (snapped == 0.5f && last != 0.5f) haptics.play(Haptic.Tick)
                                last = snapped
                                currentOnChange(snapped)
                            }
                        }
                        while (true) {
                            val event = awaitPointerEvent()
                            val change = event.changes.firstOrNull { it.id == down.id } ?: break
                            if (!change.pressed) {
                                change.consume()
                                break
                            }
                            if (change.positionChanged()) {
                                change.consume()
                                report(change.position)
                            }
                        }
                    }
                },
            contentAlignment = Alignment.Center,
        ) {
            Canvas(modifier = Modifier.size(KNOB_DIAMETER)) {
                val centre = Offset(size.width / 2, size.height / 2)
                val arcRadius = size.minDimension / 2 - TRACK_WIDTH.toPx()
                val arcTopLeft = Offset(centre.x - arcRadius, centre.y - arcRadius)
                val arcSize = Size(arcRadius * 2, arcRadius * 2)
                val angle = KNOB_START_ANGLE + KNOB_SWEEP_ANGLE * fraction.coerceIn(0f, 1f)

                drawArc(
                    color = trackColor,
                    startAngle = KNOB_START_ANGLE,
                    sweepAngle = KNOB_SWEEP_ANGLE,
                    useCenter = false,
                    topLeft = arcTopLeft,
                    size = arcSize,
                    style = Stroke(width = TRACK_WIDTH.toPx(), cap = StrokeCap.Round),
                )
                if (abs(fraction - 0.5f) > 0.001f) {
                    drawArc(
                        color = fillColor,
                        startAngle = KNOB_CENTRE_ANGLE,
                        sweepAngle = angle - KNOB_CENTRE_ANGLE,
                        useCenter = false,
                        topLeft = arcTopLeft,
                        size = arcSize,
                        style = Stroke(width = TRACK_WIDTH.toPx(), cap = StrokeCap.Round),
                    )
                }
                val knobRadius = arcRadius - 10.dp.toPx()
                drawCircle(
                    color = Color.Black.copy(alpha = 0.18f),
                    radius = knobRadius + 1.5f,
                    center = centre.copy(y = centre.y + 1.5f),
                )
                drawCircle(color = knobColor, radius = knobRadius, center = centre)
                drawCircle(
                    color = rimColor.copy(alpha = 0.35f),
                    radius = knobRadius,
                    center = centre,
                    style = Stroke(width = 1.dp.toPx()),
                )
                val radians = angle * PI / 180.0
                val dotDistance = knobRadius - 9.dp.toPx()
                drawCircle(
                    color = knobColor,
                    radius = 3.5.dp.toPx(),
                    center = Offset(
                        centre.x + (cos(radians) * dotDistance).toFloat(),
                        centre.y + (sin(radians) * dotDistance).toFloat(),
                    ),
                )
            }
            Text(
                text = valueText,
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onBackground,
            )
        }
        Spacer(Modifier.height(8.dp))
        Text(
            text = label,
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            textAlign = TextAlign.Center,
        )
    }
}

/** L and R with the trim between them, and a detent at centre for the same reason. */
@Composable
internal fun BalanceControl(
    balance: Float,
    enabled: Boolean,
    onChange: (Float) -> Unit,
) {
    val haptics = rememberHaptics()
    val trackColor = MaterialTheme.colorScheme.outline
    val fillColor = Color(0xFF34C759).copy(alpha = if (enabled) 1f else 0.35f)
    val knobColor = MaterialTheme.colorScheme.onSurface
    val latest by rememberUpdatedState(balance)
    val currentOnChange by rememberUpdatedState(onChange)
    var pressed by remember { mutableStateOf(false) }
    val glassEnabled = LocalLiquidGlassEnabled.current && isGlassSupported()
    val reduceAnimation by AppSettings.reduceAnimation.collectAsStateWithLifecycle()
    val grow by animateFloatAsState(
        targetValue = if (pressed) 1f else 0f,
        animationSpec = if (reduceAnimation) {
            snap()
        } else {
            spring(dampingRatio = 0.45f, stiffness = 450f)
        },
        label = "balanceGrow",
    )

    Column(Modifier.padding(horizontal = ROW_INSET, vertical = 14.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(
                text = stringResource(R.string.equalizer_balance_left),
                style = MaterialTheme.typography.bodyLarge,
                color = MaterialTheme.colorScheme.onBackground,
            )
            Text(
                text = String.format(Locale.getDefault(), "%.2f", balance),
                style = MaterialTheme.typography.bodyLarge,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                textAlign = TextAlign.Center,
                modifier = Modifier.weight(1f),
            )
            Text(
                text = stringResource(R.string.equalizer_balance_right),
                style = MaterialTheme.typography.bodyLarge,
                color = MaterialTheme.colorScheme.onBackground,
            )
        }
        Spacer(Modifier.height(10.dp))
        Canvas(
            modifier = Modifier
                .fillMaxWidth()
                .height(KNOB_RADIUS * 2 + 8.dp)
                .pointerInput(enabled) {
                    if (!enabled) return@pointerInput
                    awaitEachGesture {
                        val down = awaitFirstDown(requireUnconsumed = false)
                        down.consume()
                        pressed = true
                        var last = latest
                        fun report(offset: Offset) {
                            val inset = KNOB_RADIUS.toPx()
                            val usable = (size.width - inset * 2).coerceAtLeast(1f)
                            val fraction = ((offset.x - inset) / usable).coerceIn(0f, 1f)
                            val raw = fraction * 2f - 1f
                            val snapped = if (abs(raw) < BALANCE_DETENT) 0f else raw
                            if (abs(snapped - last) > 0.004f) {
                                if (snapped == 0f && last != 0f) haptics.play(Haptic.Tick)
                                last = snapped
                                currentOnChange(snapped)
                            }
                        }
                        report(down.position)
                        while (true) {
                            val event = awaitPointerEvent()
                            val change = event.changes.firstOrNull { it.id == down.id } ?: break
                            if (!change.pressed) {
                                change.consume()
                                pressed = false
                                break
                            }
                            if (change.positionChanged()) {
                                change.consume()
                                report(change.position)
                            }
                        }
                    }
                },
        ) {
            val inset = KNOB_RADIUS.toPx()
            val usable = size.width - inset * 2
            val centreY = size.height / 2
            val centreX = inset + usable / 2
            val trackHeight = TRACK_WIDTH.toPx()
            val knobX = inset + usable * (balance + 1f) / 2f

            drawRoundRect(
                color = trackColor,
                topLeft = Offset(inset, centreY - trackHeight / 2),
                size = Size(usable, trackHeight),
                cornerRadius = CornerRadius(trackHeight / 2),
            )
            if (abs(balance) > 0.004f) {
                drawRoundRect(
                    color = fillColor,
                    topLeft = Offset(minOf(centreX, knobX), centreY - trackHeight / 2),
                    size = Size(abs(centreX - knobX), trackHeight),
                    cornerRadius = CornerRadius(trackHeight / 2),
                )
            }
            val roundWidth = 18.dp.toPx()
            val morphHalf = roundWidth / 2f *
                (1f + 0.07f * grow.coerceIn(-0.18f, 1.18f))
            val roundCentreX = knobX.coerceIn(
                morphHalf,
                (size.width - morphHalf).coerceAtLeast(morphHalf),
            )
            drawLiquidGlassRoundThumb(
                center = Offset(roundCentreX, centreY),
                width = roundWidth,
                height = 18.dp.toPx(),
                trackThickness = trackHeight,
                filledColor = fillColor,
                inactiveColor = trackColor.copy(alpha = 0.55f),
                fillStartOffset = if (knobX <= inset + 0.5f) {
                    -roundWidth / 2f
                } else {
                    minOf(centreX, knobX) - roundCentreX
                },
                fillEndOffset = if (knobX >= inset + usable - 0.5f) {
                    roundWidth / 2f
                } else {
                    maxOf(centreX, knobX) - roundCentreX
                },
                frost = knobColor.luminance() < 0.5f,
                glassEnabled = glassEnabled,
                pressedAmount = grow,
                enabled = enabled,
            )
        }
    }
}
