package com.lilybloom.music.ui.replay

import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.path
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.core.graphics.ColorUtils
import com.lilybloom.music.R
import com.lilybloom.music.ui.icons.SfIcons
import com.lilybloom.music.ui.player.MeshPalette
import kotlin.math.PI
import kotlin.math.sin

/** The brightest usable colour from a story palette. */
internal fun storyAccent(palette: MeshPalette): Color {
    val hsl = FloatArray(3)
    val best = palette.colors.maxByOrNull { color ->
        ColorUtils.colorToHSL(color.toArgb(), hsl)
        hsl[1] * (1f - kotlin.math.abs(hsl[2] - 0.5f))
    } ?: return Color.White
    ColorUtils.colorToHSL(best.toArgb(), hsl)
    hsl[1] = hsl[1].coerceAtLeast(0.58f)
    hsl[2] = 0.74f
    return Color(ColorUtils.HSLToColor(hsl))
}

/** Four-point Gemini-like sparkle, drawn as a sharp vector. */
internal val StorySparkle: ImageVector by lazy {
    ImageVector.Builder(
        name = "story_sparkle",
        defaultWidth = 24.dp,
        defaultHeight = 24.dp,
        viewportWidth = 24f,
        viewportHeight = 24f,
    ).apply {
        path(fill = androidx.compose.ui.graphics.SolidColor(Color.Black)) {
            moveTo(12f, 1.5f)
            curveTo(13.2f, 7.2f, 16.8f, 10.8f, 22.5f, 12f)
            curveTo(16.8f, 13.2f, 13.2f, 16.8f, 12f, 22.5f)
            curveTo(10.8f, 16.8f, 7.2f, 13.2f, 1.5f, 12f)
            curveTo(7.2f, 10.8f, 10.8f, 7.2f, 12f, 1.5f)
            close()
        }
    }.build()
}

private data class DecorSpot(
    val alignment: Alignment,
    val x: Dp,
    val y: Dp,
    val rotation: Float,
    val size: Dp,
)

private val LilySpots = listOf(
    DecorSpot(Alignment.TopEnd, 92.dp, 74.dp, 11f, 292.dp),
    DecorSpot(Alignment.TopStart, (-92).dp, 112.dp, -13f, 274.dp),
    DecorSpot(Alignment.BottomEnd, 102.dp, (-44).dp, -8f, 314.dp),
    DecorSpot(Alignment.BottomStart, (-78).dp, (-82).dp, 14f, 264.dp),
    DecorSpot(Alignment.Center, 0.dp, (-92).dp, -4f, 332.dp),
    DecorSpot(Alignment.CenterEnd, 88.dp, 34.dp, 18f, 286.dp),
    DecorSpot(Alignment.CenterStart, (-98).dp, 84.dp, -18f, 302.dp),
    DecorSpot(Alignment.BottomEnd, 116.dp, 42.dp, 7f, 342.dp),
    DecorSpot(Alignment.TopStart, (-82).dp, 66.dp, 9f, 272.dp),
    DecorSpot(Alignment.CenterEnd, 108.dp, (-54).dp, -15f, 320.dp),
    DecorSpot(Alignment.BottomStart, (-90).dp, (-28).dp, 12f, 288.dp),
    DecorSpot(Alignment.BottomEnd, 96.dp, (-118).dp, -10f, 302.dp),
    DecorSpot(Alignment.BottomCenter, 0.dp, 66.dp, 5f, 338.dp),
)

private val IconSpots = listOf(
    DecorSpot(Alignment.BottomStart, (-38).dp, (-66).dp, -10f, 206.dp),
    DecorSpot(Alignment.TopEnd, 30.dp, 96.dp, 8f, 206.dp),
    DecorSpot(Alignment.TopStart, (-40).dp, 88.dp, -12f, 206.dp),
    DecorSpot(Alignment.BottomEnd, 32.dp, (-78).dp, 10f, 206.dp),
    DecorSpot(Alignment.BottomEnd, 38.dp, (-58).dp, -8f, 206.dp),
    DecorSpot(Alignment.TopStart, (-32).dp, 124.dp, 12f, 206.dp),
    DecorSpot(Alignment.TopEnd, 36.dp, 88.dp, -11f, 206.dp),
    DecorSpot(Alignment.TopStart, (-38).dp, 110.dp, 9f, 206.dp),
    DecorSpot(Alignment.BottomEnd, 32.dp, (-66).dp, -9f, 206.dp),
    DecorSpot(Alignment.BottomStart, (-36).dp, (-88).dp, 11f, 206.dp),
    DecorSpot(Alignment.TopEnd, 34.dp, 110.dp, -13f, 206.dp),
    DecorSpot(Alignment.TopStart, (-38).dp, 80.dp, 10f, 206.dp),
    DecorSpot(Alignment.TopEnd, 36.dp, 84.dp, -8f, 206.dp),
)

private fun storyIcon(index: Int): ImageVector = when (index % 13) {
    0 -> StorySparkle
    1 -> SfIcons.GraphicEq
    2 -> SfIcons.Star
    3 -> SfIcons.Heart
    4 -> SfIcons.PlayCircle
    5 -> SfIcons.MusicNote
    6 -> SfIcons.SleepTimer
    7 -> StorySparkle
    8 -> SfIcons.MusicNote
    9 -> SfIcons.GraphicEq
    10 -> SfIcons.Star
    11 -> SfIcons.SleepTimer
    else -> SfIcons.Album
}

/** Slow vertical drift for story furniture. */
@Composable
internal fun Modifier.storyFloat(
    seed: Int,
    reduceMotion: Boolean,
    amount: Dp = 7.dp,
    periodMillis: Int = 5_600,
): Modifier {
    if (reduceMotion) return this
    val transition = rememberInfiniteTransition(label = "storyFloat$seed")
    val drift by transition.animateFloat(
        initialValue = -1f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(
            animation = tween(periodMillis, easing = LinearEasing),
            repeatMode = RepeatMode.Reverse,
            initialStartOffset = androidx.compose.animation.core.StartOffset((seed * 613) % periodMillis),
        ),
        label = "storyFloatValue$seed",
    )
    return graphicsLayer { translationY = drift * amount.toPx() }
}

/**
 * The living backdrop furniture: the iconic lily and one large supporting
 * icon move to a different corner on every card, with sparkles and confetti.
 */
@Composable
internal fun StoryDecor(index: Int, accent: Color, reduceMotion: Boolean) {
    val lily = LilySpots[index % LilySpots.size]
    val iconSpot = IconSpots[index % IconSpots.size]
    val secondary = storyIcon(index + 4)
    Box(Modifier.fillMaxSize()) {
        Canvas(Modifier.fillMaxSize()) {
            val ringColor = Color.White.copy(alpha = 0.16f)
            val firstCenter = if (index % 2 == 0) {
                Offset(size.width * 1.08f, size.height * (0.22f + (index % 4) * 0.055f))
            } else {
                Offset(size.width * -0.08f, size.height * (0.22f + (index % 4) * 0.055f))
            }
            val secondCenter = if (index % 2 == 0) {
                Offset(size.width * -0.10f, size.height * (0.78f - (index % 3) * 0.06f))
            } else {
                Offset(size.width * 1.10f, size.height * (0.78f - (index % 3) * 0.06f))
            }
            drawCircle(ringColor, size.minDimension * 0.42f, firstCenter, style = Stroke(1.dp.toPx()))
            drawCircle(ringColor.copy(alpha = 0.11f), size.minDimension * 0.28f, secondCenter, style = Stroke(1.dp.toPx()))

            val confetti = listOf(accent, Color.White, Color(0xFFFF9DE2), Color(0xFF7DE8FF))
            val points = listOf(
                0.16f to 0.20f, 0.84f to 0.34f, 0.10f to 0.72f,
                0.90f to 0.78f, 0.24f to 0.88f, 0.72f to 0.14f,
            )
            points.forEachIndexed { i, (fx, fy) ->
                val shifted = (i + index) % points.size
                val (px, py) = points[shifted]
                rotate(degrees = (index * 23 + i * 37).toFloat(), pivot = Offset(size.width * px, size.height * py)) {
                    drawRoundRect(
                        color = confetti[(i + index) % confetti.size].copy(alpha = 0.82f),
                        topLeft = Offset(size.width * px - 3.dp.toPx(), size.height * py - 6.dp.toPx()),
                        size = Size(6.dp.toPx(), 12.dp.toPx()),
                        cornerRadius = CornerRadius(3.dp.toPx()),
                    )
                }
                if (fx == px && fy == py) Unit
            }
        }

        Image(
            painter = painterResource(R.drawable.ic_lily_white),
            contentDescription = null,
            modifier = Modifier
                .align(lily.alignment)
                .offset(x = lily.x, y = lily.y)
                .width(lily.size)
                .height(lily.size * 0.86f)
                .storyFloat(index, reduceMotion, amount = 8.dp, periodMillis = 7_000)
                .graphicsLayer {
                    alpha = 0.25f
                    rotationZ = lily.rotation
                },
        )
        Icon(
            imageVector = storyIcon(index),
            contentDescription = null,
            tint = Color.White.copy(alpha = 0.20f),
            modifier = Modifier
                .align(iconSpot.alignment)
                .offset(x = iconSpot.x, y = iconSpot.y)
                .size(iconSpot.size)
                .storyFloat(index + 31, reduceMotion, amount = 9.dp, periodMillis = 6_500)
                .graphicsLayer { rotationZ = iconSpot.rotation },
        )
        Icon(
            imageVector = secondary,
            contentDescription = null,
            tint = Color.White.copy(alpha = 0.16f),
            modifier = Modifier
                .align(if (index % 2 == 0) Alignment.TopStart else Alignment.BottomEnd)
                .offset(
                    x = if (index % 2 == 0) 18.dp else (-20).dp,
                    y = if (index % 2 == 0) 112.dp else (-126).dp,
                )
                .size(74.dp)
                .storyFloat(index + 57, reduceMotion, amount = 6.dp, periodMillis = 5_200),
        )
        listOf(
            Alignment.TopStart to (24.dp to 104.dp),
            Alignment.TopEnd to ((-34).dp to 164.dp),
            Alignment.BottomStart to (42.dp to (-126).dp),
        ).forEachIndexed { i, (alignment, offset) ->
            Icon(
                imageVector = StorySparkle,
                contentDescription = null,
                tint = Color.White.copy(alpha = 0.82f),
                modifier = Modifier
                    .align(alignment)
                    .offset(x = offset.first, y = offset.second)
                    .size((15 + i * 3).dp)
                    .storyFloat(index + 71 + i, reduceMotion, amount = 4.dp, periodMillis = 2_400 + i * 350),
            )
        }
    }
}

/** Laminate skin and moving glare for story artwork and panels. */
@Composable
internal fun LaminatedStoryOverlay(
    cornerRadius: Dp,
    reduceMotion: Boolean,
    phaseOffsetMillis: Int = 0,
    modifier: Modifier = Modifier,
) {
    val transition = rememberInfiniteTransition(label = "storyLaminateShine")
    val progress by transition.animateFloat(
        initialValue = 0f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(
            animation = tween(3_600, easing = LinearEasing),
            repeatMode = RepeatMode.Restart,
            initialStartOffset = androidx.compose.animation.core.StartOffset(phaseOffsetMillis % 3_600),
        ),
        label = "storyLaminateShineProgress",
    )
    Box(
        modifier.drawWithCache {
            val w = size.width
            val h = size.height
            val reflection = Brush.linearGradient(
                0f to Color.White.copy(alpha = 0.10f),
                0.35f to Color.White.copy(alpha = 0.03f),
                0.62f to Color.Transparent,
                start = Offset.Zero,
                end = Offset(w, h),
            )
            val iridescence = Brush.linearGradient(
                0f to Color(0xFF7DE8FF).copy(alpha = 0.045f),
                0.5f to Color.Transparent,
                1f to Color(0xFFFF9DE2).copy(alpha = 0.04f),
                start = Offset(w, 0f),
                end = Offset(0f, h),
            )
            val band = Brush.linearGradient(
                0f to Color.Transparent,
                0.38f to Color.White.copy(alpha = 0.05f),
                0.50f to Color.White.copy(alpha = 0.18f),
                0.56f to Color.White.copy(alpha = 0.08f),
                0.72f to Color.Transparent,
                start = Offset(-0.5f * w, h),
                end = Offset(0.5f * w, 0f),
            )
            val outerFrame = Brush.verticalGradient(
                listOf(
                    Color.White.copy(alpha = 0.42f),
                    Color.White.copy(alpha = 0.14f),
                    Color.White.copy(alpha = 0.24f),
                ),
            )
            onDrawBehind {
                drawRect(reflection)
                drawRect(iridescence)
                if (!reduceMotion) {
                    val sweep = (progress / 0.38f).coerceIn(0f, 1f)
                    if (sweep < 1f) {
                        val center = -0.55f * w + sweep * 2.1f * w
                        translate(left = center) {
                            drawRect(band, topLeft = Offset(-center, 0f), size = Size(w, h))
                        }
                    }
                }
                val radius = cornerRadius.toPx().coerceAtMost(minOf(w, h) / 2f)
                drawRoundRect(
                    brush = outerFrame,
                    topLeft = Offset(0.75.dp.toPx(), 0.75.dp.toPx()),
                    size = Size(w - 1.5.dp.toPx(), h - 1.5.dp.toPx()),
                    cornerRadius = CornerRadius(radius),
                    style = Stroke(1.5.dp.toPx()),
                )
                if (w > 54.dp.toPx() && h > 54.dp.toPx()) {
                    drawRoundRect(
                        color = Color.White.copy(alpha = 0.16f),
                        topLeft = Offset(6.dp.toPx(), 6.dp.toPx()),
                        size = Size(w - 12.dp.toPx(), h - 12.dp.toPx()),
                        cornerRadius = CornerRadius((radius - 4.dp.toPx()).coerceAtLeast(2.dp.toPx())),
                        style = Stroke(1.dp.toPx()),
                    )
                }
            }
        },
    )
}

/** Frosted laminated panel for story statistics. */
@Composable
internal fun StoryGlassPanel(
    reduceMotion: Boolean,
    modifier: Modifier = Modifier,
    phaseOffsetMillis: Int = 1_150,
    content: @Composable BoxScope.() -> Unit,
) {
    val shape = RoundedCornerShape(22.dp)
    Box(
        modifier
            .clip(shape)
            .background(Color(0xFF121216).copy(alpha = 0.38f))
            .border(1.dp, Color.White.copy(alpha = 0.24f), shape),
    ) {
        Box(Modifier.padding(14.dp), content = content)
        LaminatedStoryOverlay(
            cornerRadius = 22.dp,
            reduceMotion = reduceMotion,
            phaseOffsetMillis = phaseOffsetMillis,
            modifier = Modifier.matchParentSize(),
        )
    }
}

@Composable
internal fun StoryChip(
    text: String,
    icon: ImageVector? = null,
    lily: Boolean = false,
    reduceMotion: Boolean = false,
    seed: Int = 0,
) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(6.dp),
        modifier = Modifier
            .storyFloat(seed, reduceMotion, amount = 3.dp, periodMillis = 4_600)
            .clip(CircleShape)
            .background(Color.White.copy(alpha = 0.16f))
            .border(1.dp, Color.White.copy(alpha = 0.24f), CircleShape)
            .padding(horizontal = 10.dp, vertical = 7.dp),
    ) {
        when {
            lily -> Image(
                painter = painterResource(R.drawable.ic_lily_white),
                contentDescription = null,
                modifier = Modifier.width(17.dp).height(15.dp),
            )
            icon != null -> Icon(icon, contentDescription = null, tint = Color.White, modifier = Modifier.size(14.dp))
        }
        Text(
            text = text,
            style = MaterialTheme.typography.labelMedium,
            fontWeight = FontWeight.W800,
            color = Color.White,
            maxLines = 1,
        )
    }
}

@Composable
internal fun StorySticker(
    text: String,
    icon: ImageVector? = null,
    lily: Boolean = false,
    rotation: Float = -4f,
    reduceMotion: Boolean = false,
    seed: Int = 0,
    modifier: Modifier = Modifier,
) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(6.dp),
        modifier = modifier
            .storyFloat(seed, reduceMotion, amount = 5.dp, periodMillis = 3_200)
            .graphicsLayer { rotationZ = rotation }
            .clip(CircleShape)
            .background(Color.White)
            .padding(horizontal = 11.dp, vertical = 8.dp),
    ) {
        when {
            lily -> Image(
                painter = painterResource(R.drawable.ic_lily_black),
                contentDescription = null,
                modifier = Modifier.width(20.dp).height(17.dp),
            )
            icon != null -> Icon(icon, contentDescription = null, tint = Color(0xFF111111), modifier = Modifier.size(14.dp))
        }
        Text(
            text = text,
            style = MaterialTheme.typography.labelMedium,
            fontWeight = FontWeight.W900,
            color = Color(0xFF111111),
            maxLines = 1,
        )
    }
}

/** Animated waveform bars for minutes and habits cards. */
@Composable
internal fun StoryWaveform(accent: Color, reduceMotion: Boolean, modifier: Modifier = Modifier) {
    val transition = rememberInfiniteTransition(label = "storyWaveform")
    val phase by transition.animateFloat(
        initialValue = 0f,
        targetValue = (2f * PI).toFloat(),
        animationSpec = infiniteRepeatable(tween(1_150, easing = LinearEasing), RepeatMode.Restart),
        label = "storyWaveformPhase",
    )
    Canvas(modifier.height(42.dp)) {
        val bars = 24
        val gap = 3.dp.toPx()
        val barWidth = (size.width - gap * (bars - 1)) / bars
        val heights = floatArrayOf(
            0.43f, 0.71f, 0.52f, 0.90f, 0.62f, 1f, 0.71f, 0.48f,
            0.81f, 1f, 0.67f, 0.43f, 0.76f, 0.95f, 0.57f, 0.86f,
            0.52f, 0.71f, 1f, 0.62f, 0.43f, 0.81f, 0.67f, 0.48f,
        )
        repeat(bars) { i ->
            val dance = if (reduceMotion) 1f else 0.78f + 0.22f * sin(phase + i * 0.72f)
            val h = size.height * heights[i] * dance
            val x = i * (barWidth + gap)
            drawRoundRect(
                brush = Brush.verticalGradient(listOf(Color.White, accent.copy(alpha = 0.55f))),
                topLeft = Offset(x, (size.height - h) / 2f),
                size = Size(barWidth, h),
                cornerRadius = CornerRadius(barWidth / 2f),
            )
        }
    }
}

/** Slowly turning vinyl behind cover-story artwork. */
@Composable
internal fun StoryVinyl(accent: Color, reduceMotion: Boolean, modifier: Modifier = Modifier) {
    val transition = rememberInfiniteTransition(label = "storyVinyl")
    val angle by transition.animateFloat(
        initialValue = 0f,
        targetValue = 360f,
        animationSpec = infiniteRepeatable(tween(18_000, easing = LinearEasing), RepeatMode.Restart),
        label = "storyVinylAngle",
    )
    Canvas(modifier) {
        val radius = size.minDimension / 2f
        drawCircle(Color(0xFF17171C), radius, center)
        rotate(if (reduceMotion) 0f else angle, center) {
            repeat(9) { i ->
                drawCircle(
                    color = Color.White.copy(alpha = 0.10f),
                    radius = radius * (0.42f + i * 0.065f),
                    center = center,
                    style = Stroke(1.dp.toPx()),
                )
            }
            drawCircle(accent, radius * 0.30f, center)
            drawCircle(Color.White.copy(alpha = 0.85f), radius * 0.055f, center)
        }
        drawCircle(Color.White.copy(alpha = 0.22f), radius, center, style = Stroke(1.dp.toPx()))
    }
}

/** A small kicker with the card's supporting icon. */
@Composable
internal fun StoryKicker(index: Int, text: String) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(7.dp),
    ) {
        Icon(storyIcon(index), contentDescription = null, tint = Color.White, modifier = Modifier.size(15.dp))
        Text(
            text = text.uppercase(),
            style = MaterialTheme.typography.labelMedium,
            fontWeight = FontWeight.W900,
            color = Color.White.copy(alpha = 0.86f),
            maxLines = 1,
        )
    }
}
