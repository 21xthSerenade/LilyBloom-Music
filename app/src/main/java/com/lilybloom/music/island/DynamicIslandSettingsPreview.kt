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

internal fun signedDp(value: Float): String =
    (if (value > 0f) "+" else "") + "${value.roundToInt()} dp"

/** Live preview of the mini pill as currently styled. */
@Composable
internal fun MiniPreview(style: IslandStateStyle) {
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
internal fun ExpandedPreview(style: IslandStateStyle) {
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
                Box(
                    modifier = Modifier.height((style.lyricFontSizeSp * 2.8f).dp),
                    contentAlignment = Alignment.CenterStart,
                ) {
                    Text(
                        text = stringResource(R.string.dynamic_island_preview_lyric),
                        color = onBackground,
                        fontFamily = previewFontFamily(style.lyricFont),
                        fontSize = style.lyricFontSizeSp.sp,
                        fontWeight = FontWeight.Bold,
                        maxLines = 2,
                        overflow = TextOverflow.Clip,
                    )
                }
            }
            if (style.showProgress) {
                Spacer(Modifier.height(12.dp))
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

/** One preview surface, matching the island itself: solid tint by default. */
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
        val colors = style.gradientColors(emptyList()).map { Color(it) }
        val intensity = style.gradientIntensity
        val direction = style.gradientDirection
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
