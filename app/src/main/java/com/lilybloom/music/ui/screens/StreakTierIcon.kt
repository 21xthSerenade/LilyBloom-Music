package com.lilybloom.music.ui.screens

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.withTransform
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import kotlin.math.cos
import kotlin.math.sin

/** One petal rising from [base], turned [angle] degrees around it. */
private fun DrawScope.petal(
    base: Offset,
    length: Float,
    width: Float,
    angle: Float,
    color: Color,
) {
    val path = Path().apply {
        moveTo(base.x, base.y)
        cubicTo(
            base.x - width, base.y - length * 0.35f,
            base.x - width * 0.55f, base.y - length * 0.85f,
            base.x, base.y - length,
        )
        cubicTo(
            base.x + width * 0.55f, base.y - length * 0.85f,
            base.x + width, base.y - length * 0.35f,
            base.x, base.y,
        )
        close()
    }
    withTransform({ rotate(angle, base) }) { drawPath(path, color) }
}

private fun DrawScope.stem(from: Offset, to: Offset, color: Color, width: Float) {
    val path = Path().apply {
        moveTo(from.x, from.y)
        quadraticBezierTo(
            (from.x + to.x) / 2f, (from.y + to.y) / 2f,
            to.x, to.y,
        )
    }
    drawPath(path, color, style = Stroke(width = width, cap = StrokeCap.Round))
}

private fun DrawScope.star(center: Offset, radius: Float, color: Color) {
    val path = Path().apply {
        moveTo(center.x, center.y - radius)
        quadraticBezierTo(center.x, center.y, center.x + radius, center.y)
        quadraticBezierTo(center.x, center.y, center.x, center.y + radius)
        quadraticBezierTo(center.x, center.y, center.x - radius, center.y)
        quadraticBezierTo(center.x, center.y, center.x, center.y - radius)
        close()
    }
    drawPath(path, color)
}

/** A small open lily: five petals and gold stamens around [center]. */
private fun DrawScope.lily(
    center: Offset,
    length: Float,
    petalColor: Color,
    alpha: Float,
) {
    listOf(-68f, -34f, 0f, 34f, 68f).forEach { angle ->
        petal(center, length, length * 0.34f, angle, petalColor.copy(alpha = alpha))
    }
    val gold = Color(0xFFF5C86B).copy(alpha = alpha)
    listOf(-24f, 0f, 24f).forEach { angle ->
        val rad = Math.toRadians(angle.toDouble())
        val tip = Offset(
            center.x + (sin(rad) * length * 0.42f).toFloat(),
            center.y - (cos(rad) * length * 0.42f).toFloat(),
        )
        drawLine(gold, center, tip, strokeWidth = length * 0.045f, cap = StrokeCap.Round)
        drawCircle(gold, radius = length * 0.07f, center = tip)
    }
}

/**
 * The streak stage mark, drawn clean at any size: coloured, soft light
 * behind it, one flower family growing from seed to galaxy. A golden
 * seed, green sprout, pink bud, bright bloom, white and gold lily,
 * emerald garden, purple meadow, orange sunrise, violet galaxy lily.
 */
@Composable
internal fun StreakTierIcon(
    stage: Int,
    color: Color,
    modifier: Modifier = Modifier,
    size: Dp = 40.dp,
    dimmed: Boolean = false,
) {
    val alpha = if (dimmed) 0.35f else 1f
    Canvas(modifier = modifier.size(size)) {
        val w = this.size.width
        val h = this.size.height
        fun at(x: Float, y: Float) = Offset(w * x, h * y)
        // Soft light, kept quiet so it reads as an icon, not a poster.
        drawCircle(
            color.copy(alpha = 0.16f * alpha),
            radius = w * 0.44f,
            center = at(0.5f, 0.5f),
        )
        val green = Color(0xFF3E9B5F).copy(alpha = alpha)
        val leaf = Color(0xFF58B368).copy(alpha = alpha)
        when (stage) {
            0 -> { // Golden seed with a fresh sprout.
                withTransform({ rotate(-24f, at(0.46f, 0.58f)) }) {
                    drawOval(
                        Color(0xFFB97A3C).copy(alpha = alpha),
                        topLeft = at(0.28f, 0.34f),
                        size = Size(w * 0.36f, h * 0.48f),
                    )
                    drawOval(
                        Color(0xFFF0C07A).copy(alpha = alpha),
                        topLeft = at(0.28f, 0.34f),
                        size = Size(w * 0.36f, h * 0.48f),
                        style = Stroke(width = w * 0.035f),
                    )
                }
                stem(at(0.58f, 0.34f), at(0.66f, 0.18f), green, w * 0.045f)
                petal(at(0.66f, 0.20f), h * 0.16f, w * 0.09f, -48f, leaf)
                petal(at(0.66f, 0.20f), h * 0.14f, w * 0.08f, 52f, leaf)
            }
            1 -> { // Two-leaf sprout.
                stem(at(0.5f, 0.88f), at(0.5f, 0.46f), green, w * 0.055f)
                petal(at(0.5f, 0.50f), h * 0.38f, w * 0.20f, -58f, leaf)
                petal(
                    at(0.5f, 0.50f), h * 0.38f, w * 0.20f, 58f,
                    Color(0xFF74C98A).copy(alpha = alpha),
                )
            }
            2 -> { // Pink bud, not yet open.
                stem(at(0.5f, 0.90f), at(0.5f, 0.52f), green, w * 0.05f)
                petal(at(0.5f, 0.78f), h * 0.26f, w * 0.11f, -62f, leaf)
                petal(at(0.5f, 0.78f), h * 0.26f, w * 0.11f, 62f, leaf)
                petal(
                    at(0.5f, 0.56f), h * 0.42f, w * 0.20f, 0f,
                    Color(0xFFF2A7BB).copy(alpha = alpha),
                )
                petal(
                    at(0.5f, 0.56f), h * 0.36f, w * 0.11f, -14f,
                    Color(0xFFF8C3D2).copy(alpha = alpha),
                )
            }
            3 -> { // Bright bloom opening.
                stem(at(0.5f, 0.92f), at(0.5f, 0.58f), green, w * 0.05f)
                petal(at(0.5f, 0.82f), h * 0.24f, w * 0.10f, -62f, leaf)
                petal(at(0.5f, 0.82f), h * 0.24f, w * 0.10f, 62f, leaf)
                listOf(-46f, 0f, 46f).forEach { angle ->
                    petal(
                        at(0.5f, 0.58f), h * 0.42f, w * 0.19f, angle,
                        Color(0xFFF06292).copy(alpha = alpha),
                    )
                }
                drawCircle(
                    Color(0xFFFFD98A).copy(alpha = alpha),
                    radius = w * 0.055f,
                    center = at(0.5f, 0.52f),
                )
            }
            4 -> { // White and gold lily, fully open.
                stem(at(0.5f, 0.94f), at(0.5f, 0.62f), green, w * 0.05f)
                petal(at(0.5f, 0.86f), h * 0.22f, w * 0.10f, -64f, leaf)
                petal(at(0.5f, 0.86f), h * 0.22f, w * 0.10f, 64f, leaf)
                lily(at(0.5f, 0.60f), h * 0.44f, Color(0xFFFFF6E8), alpha)
            }
            5 -> { // Emerald garden of three lilies.
                val emerald = Color(0xFF2FA37C).copy(alpha = alpha)
                petal(at(0.5f, 0.94f), h * 0.34f, w * 0.13f, -38f, emerald)
                petal(at(0.5f, 0.94f), h * 0.34f, w * 0.13f, 38f, emerald)
                stem(at(0.30f, 0.92f), at(0.30f, 0.52f), green, w * 0.04f)
                stem(at(0.70f, 0.92f), at(0.70f, 0.52f), green, w * 0.04f)
                stem(at(0.5f, 0.94f), at(0.5f, 0.44f), green, w * 0.045f)
                lily(at(0.30f, 0.52f), h * 0.26f, Color(0xFFDFF5E9), alpha)
                lily(at(0.70f, 0.52f), h * 0.26f, Color(0xFFDFF5E9), alpha)
                lily(at(0.5f, 0.44f), h * 0.32f, Color(0xFFFFFFFF), alpha)
            }
            6 -> { // Purple meadow under small flowers.
                val hill = Path().apply {
                    moveTo(0f, h * 0.72f)
                    quadraticBezierTo(w * 0.5f, h * 0.48f, w, h * 0.72f)
                    lineTo(w, h)
                    lineTo(0f, h)
                    close()
                }
                drawPath(hill, Color(0xFF6D4BA8).copy(alpha = alpha))
                val spots = listOf(
                    0.18f to 0.58f, 0.34f to 0.48f, 0.52f to 0.56f,
                    0.68f to 0.46f, 0.84f to 0.58f, 0.42f to 0.70f,
                    0.62f to 0.72f,
                )
                spots.forEach { (x, y) ->
                    stem(at(x, y + 0.16f), at(x, y), green, w * 0.03f)
                    listOf(-50f, 0f, 50f).forEach { angle ->
                        petal(
                            at(x, y), h * 0.11f, w * 0.05f, angle,
                            Color(0xFFC9A7F5).copy(alpha = alpha),
                        )
                    }
                    drawCircle(
                        Color(0xFFFFE3A3).copy(alpha = alpha),
                        radius = w * 0.028f,
                        center = at(x, y - 0.02f),
                    )
                }
            }
            7 -> { // Sunrise over a gold lily.
                val sun = Color(0xFFF59A4B).copy(alpha = alpha)
                listOf(-60f, -30f, 0f, 30f, 60f).forEach { angle ->
                    val rad = Math.toRadians(angle.toDouble())
                    val inner = Offset(
                        w * 0.5f + (sin(rad) * w * 0.34f).toFloat(),
                        h * 0.62f - (cos(rad) * h * 0.34f).toFloat(),
                    )
                    val outer = Offset(
                        w * 0.5f + (sin(rad) * w * 0.44f).toFloat(),
                        h * 0.62f - (cos(rad) * h * 0.44f).toFloat(),
                    )
                    drawLine(
                        sun, inner, outer,
                        strokeWidth = w * 0.045f, cap = StrokeCap.Round,
                    )
                }
                drawArc(
                    color = Color(0xFFF7B25C).copy(alpha = alpha),
                    startAngle = 180f,
                    sweepAngle = 180f,
                    useCenter = true,
                    topLeft = at(0.20f, 0.32f),
                    size = Size(w * 0.60f, h * 0.60f),
                )
                stem(at(0.5f, 0.96f), at(0.5f, 0.72f), green, w * 0.05f)
                petal(at(0.5f, 0.90f), h * 0.20f, w * 0.09f, -64f, leaf)
                petal(at(0.5f, 0.90f), h * 0.20f, w * 0.09f, 64f, leaf)
                lily(at(0.5f, 0.72f), h * 0.34f, Color(0xFFFFE0B0), alpha)
            }
            else -> { // Galaxy: violet lily inside a star ring.
                withTransform({ rotate(-18f, at(0.5f, 0.52f)) }) {
                    drawOval(
                        Color(0xFF8B7CF0).copy(alpha = alpha),
                        topLeft = at(0.06f, 0.30f),
                        size = Size(w * 0.88f, h * 0.44f),
                        style = Stroke(width = w * 0.045f),
                    )
                }
                lily(at(0.5f, 0.62f), h * 0.42f, Color(0xFFCFC4FF), alpha)
                val starColor = Color(0xFFFFE9B8).copy(alpha = alpha)
                star(at(0.16f, 0.18f), w * 0.07f, starColor)
                star(at(0.86f, 0.14f), w * 0.055f, starColor)
                star(at(0.88f, 0.84f), w * 0.06f, starColor)
            }
        }
    }
}
