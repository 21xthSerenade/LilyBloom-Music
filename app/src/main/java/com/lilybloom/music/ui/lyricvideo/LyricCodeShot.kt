package com.lilybloom.music.ui.lyricvideo

import android.graphics.Canvas
import android.graphics.Color
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.RectF
import android.graphics.Shader
import androidx.core.graphics.ColorUtils
import com.lilybloom.music.data.lyrics.lyricLineActivationMs
import kotlin.math.abs
import kotlin.math.roundToInt
import kotlin.math.sin
import com.lilybloom.music.ui.lyricvideo.LyricVideoPainter.FlexShot

internal fun LyricVideoPainter.lineStartMs(index: Int): Long? =
    lines.getOrNull(index)?.let { it.startMs ?: it.timing?.timeMs }

/** The flexible shot for [active] at [positionMs]. */
internal fun LyricVideoPainter.flexShot(active: Int, positionMs: Float?): Pair<FlexShot, Float> {
    val bounds = flexBounds
    val pattern = ((active % 20) + 20) % 20
    val from = bounds[pattern]
    val to = bounds[pattern + 1]
    val before = bounds[(pattern + 19) % 20]
    val after = bounds[(pattern + 2) % 20]
    val start = lineStartMs(active) ?: 0L
    val prevStart = lineStartMs(active - 1)
    val nextStart = lineStartMs(active + 1)
    val words = timed.getOrElse(active) { emptyList() }
    val spanStart = codeLineDisplayStartMs(
        active, timed, lyricLineActivationMs(prevStart, start),
    ).toFloat()
    val spanEnd = if (nextStart != null) {
        lyricLineActivationMs(start, nextStart).toFloat()
    } else {
        (words.lastOrNull()?.endMs ?: start + 2_000L).toFloat()
    }
    val progress = if (positionMs == null || spanEnd <= spanStart) {
        0.35f
    } else {
        ((positionMs - spanStart) / (spanEnd - spanStart))
            .coerceIn(0f, 1f)
    }
    fun smooth(t: Float): Float {
        val c = t.coerceIn(0f, 1f)
        return c * c * (3f - 2f * c)
    }
    val base = if (pattern == 4) {
        val bellIn = sin(progress * 3.1415927f)
        progress - 0.14f * bellIn * bellIn *
            sin(progress * 6.2831855f)
    } else {
        progress
    }
    val span = (spanEnd - spanStart).coerceAtLeast(1f)
    val prevPrevStart = lineStartMs(active - 2)
    val prevSpan = if (prevStart != null && prevPrevStart != null) {
        spanStart - lyricLineActivationMs(prevPrevStart, prevStart)
    } else {
        0f
    }
    val nextNextStart = lineStartMs(active + 2)
    val nextSpan = if (nextStart != null && nextNextStart != null) {
        lyricLineActivationMs(nextStart, nextNextStart) - spanEnd
    } else {
        0f
    }
    val slopeIn = if (prevSpan > 0f) {
        (span / prevSpan).coerceIn(0.5f, 2f)
    } else {
        1f
    }
    val slopeOut = if (nextSpan > 0f) {
        (span / nextSpan).coerceIn(0.5f, 2f)
    } else {
        1f
    }
    fun chain(
        fromValue: Float,
        toValue: Float,
        beforeValue: Float,
        afterValue: Float,
    ): Float {
        val t = base
        val t2 = t * t
        val t3 = t2 * t
        val m0 = (toValue - beforeValue) / 2f * slopeIn
        val m1 = (afterValue - fromValue) / 2f * slopeOut
        return (2f * t3 - 3f * t2 + 1f) * fromValue +
            (t3 - 2f * t2 + t) * m0 +
            (-2f * t3 + 3f * t2) * toValue +
            (t3 - t2) * m1
    }
    var scale = chain(from.scale, to.scale, before.scale, after.scale)
    var driftX = chain(from.driftX, to.driftX, before.driftX, after.driftX)
    var driftY = chain(from.driftY, to.driftY, before.driftY, after.driftY)
    var tilt = chain(from.tilt, to.tilt, before.tilt, after.tilt)
    var depth = chain(from.depth, to.depth, before.depth, after.depth)
    var crawl = 0f
    var focus = 0f
    var split = 0f
    var flip = 0f
    var cylinder = 0f
    val bell = sin(progress * 3.1415927f).let { it * it }
    val wave = sin(progress * 6.2831855f) * sin(progress * 3.1415927f)
    when (pattern) {
        0 -> {
            driftX += 1.2f * bell
            driftY -= 0.9f * bell
            scale += 0.06f * bell
        }
        1 -> {
            val plateau = smooth(progress / 0.25f) *
                (1f - smooth((progress - 0.75f) / 0.25f))
            scale += 0.38f * plateau
        }
        2 -> {
            driftX += 1.6f * wave
        }
        3 -> {
            scale += 0.30f * bell
            driftY -= 0.5f * bell
        }
        4 -> {
            scale += 0.10f * bell
        }
        5 -> {
            tilt += 14f * bell
            depth += 24f * bell
            driftX += 0.8f * wave
        }
        6 -> {
            val late = progress * progress
            scale += 0.34f * sin(late * 3.1415927f)
                .let { it * it }
        }
        7 -> {
            driftX += 1.1f * wave
            driftY += 0.8f * sin(progress * 12.566371f) *
                sin(progress * 3.1415927f)
        }
        8 -> {
            driftX += 1.9f * wave -
                0.6f * sin(progress * 12.566371f) *
                sin(progress * 3.1415927f)
            val speed = sin(progress * 6.2831855f)
            focus = -0.6f * speed * speed * bell
            scale -= 0.04f * bell
        }
        9 -> {
            val enter = smooth(progress / 0.30f)
            val exit = smooth((progress - 0.70f) / 0.30f)
            crawl = enter * (1f - exit)
            driftY += 1.5f * crawl
            scale += -0.16f * enter * (1f - exit) +
                0.34f * smooth((progress - 0.25f) / 0.45f) *
                (1f - exit)
        }
        10 -> {
            focus = 1.35f * bell *
                (2f * smooth((progress - 0.20f) / 0.45f) - 1f)
            scale += 0.08f * bell
            driftY -= 0.3f * bell
        }
        11 -> {
            val dir = if (active % 2 == 0) -1f else 1f
            driftY += 1.7f * dir * bell
            scale += 0.10f * bell
            tilt += 4f * wave
        }
        12 -> {
            split = bell
            driftX += 0.4f * wave
            scale += 0.04f * bell
        }
        13 -> {
            flip = bell
            tilt += 10f * bell
            depth += 20f * bell
            driftX += 0.5f * wave
        }
        14 -> {
            val crash = smooth(progress / 0.16f) *
                (1f - smooth((progress - 0.72f) / 0.28f))
            scale += 0.48f * crash
            driftY -= 0.35f * crash
        }
        15 -> {
            cylinder = bell
            depth += 16f * bell
            scale += 0.05f * bell
            driftX += 0.3f * wave
        }
        16 -> {
            val envelope = sin(progress * 3.1415927f)
            driftX += (0.32f * sin(progress * 12.566371f) +
                0.18f * sin(progress * 18.849556f)) * envelope
            driftY += 0.26f *
                (sin(progress * 18.849556f + 1.3f) - 0.9636f) *
                envelope
            tilt += 2.5f * sin(progress * 12.566371f) * envelope
        }
        17 -> {
            val enter = smooth(progress / 0.22f)
            val exit = smooth((progress - 0.78f) / 0.22f)
            crawl = 1.45f * enter * (1f - exit)
            driftY += 2.1f * enter * (1f - exit)
            scale += -0.10f * enter * (1f - exit) +
                0.52f * smooth((progress - 0.20f) / 0.50f) *
                (1f - exit)
        }
        18 -> {
            driftX += 1.2f * bell
            driftY -= 0.8f * bell
            scale += 0.16f * bell
            tilt += 4f * wave
        }
        19 -> {
            val snap = smooth(progress / 0.15f) *
                (1f - smooth((progress - 0.75f) / 0.25f))
            scale -= 0.30f * snap
            driftY += 0.45f * snap
        }
    }
    return FlexShot(
        scale, driftX, driftY, tilt, depth, crawl,
        focus, split, flip, cylinder,
    ) to progress
}

/** Panel-space cylinder shading over the flexible shot. */
internal fun LyricVideoPainter.drawFlexOverlays(canvas: Canvas, shot: FlexShot?) {
    if (shot == null || shot.cylinder <= 0.01f) return
    canvas.save()
    canvas.clipRect(
        -width * 2f, codeSurfaceTop, width * 3f, codeAreaBottom,
    )
    val dark = ColorUtils.setAlphaComponent(
        Color.BLACK, (72f * shot.cylinder).roundToInt(),
    )
    shapePaint.style = Paint.Style.FILL
    shapePaint.shader = LinearGradient(
        0f, 0f, width.toFloat(), 0f,
        intArrayOf(dark, Color.TRANSPARENT, Color.TRANSPARENT, dark),
        floatArrayOf(0f, 0.30f, 0.74f, 1f),
        Shader.TileMode.CLAMP,
    )
    canvas.drawRect(
        -width * 2f, codeSurfaceTop, width * 3f, codeAreaBottom,
        shapePaint,
    )
    shapePaint.shader = null
    canvas.restore()
}

/** Progress through [active]'s activation span. */
internal fun LyricVideoPainter.codeSpanProgress(active: Int, positionMs: Float?): Float {
    val start = lineStartMs(active) ?: 0L
    val prevStart = lineStartMs(active - 1)
    val nextStart = lineStartMs(active + 1)
    val spanStart = codeLineDisplayStartMs(
        active, timed, lyricLineActivationMs(prevStart, start),
    ).toFloat()
    val spanEnd = if (nextStart != null) {
        lyricLineActivationMs(start, nextStart).toFloat()
    } else {
        (timed.getOrElse(active) { emptyList() }
            .lastOrNull()?.endMs ?: start + 2_000L).toFloat()
    }
    if (positionMs == null || spanEnd <= spanStart) return 0.35f
    return ((positionMs - spanStart) / (spanEnd - spanStart))
        .coerceIn(0f, 1f)
}

/** Runs [draw] with the code screen staged: the depth perspective at [codeDepthPercent]. */
internal fun LyricVideoPainter.withCodeStaging(
    canvas: Canvas,
    panel: RectF,
    active: Int,
    positionMs: Float?,
    draw: () -> Unit,
) {
    var tilt = codeTiltPercent.coerceIn(-100, 100).toFloat()
    var depth = codeDepthPercent.coerceIn(-100, 100).toFloat()
    var crawl = 0f
    var flip = 0f
    var cylinder = 0f
    if (options.codeCamera == LyricCodeCamera.FLEXIBLE &&
        positionMs != null
    ) {
        val (shot, _) = flexShot(active, positionMs)
        tilt = (tilt + shot.tilt).coerceIn(-100f, 100f)
        depth = (depth + shot.depth).coerceIn(-100f, 100f)
        crawl = shot.crawl
        flip = shot.flip
        cylinder = shot.cylinder
    }
    if (options.codeCamera == LyricCodeCamera.BULLET_TIME &&
        positionMs != null
    ) {
        val span = codeSpanProgress(active, positionMs)
        val bell = sin(span * 3.1415927f).let { it * it }
        val wave = sin(span * 6.2831855f) *
            sin(span * 3.1415927f)
        tilt = (tilt + 18f * wave).coerceIn(-100f, 100f)
        depth = (depth + 26f * bell).coerceIn(-100f, 100f)
    }
    if (tilt == 0f && depth == 0f && crawl == 0f &&
        flip == 0f && cylinder == 0f
    ) {
        draw()
        return
    }
    val amount = abs(depth) / 100f
    val farX = panel.width() * 0.15f * amount
    val nearX = panel.width() * 0.030f * amount
    val farY = panel.height() * 0.085f * amount
    val nearY = panel.height() * 0.045f * amount
    codeSrcCorners[0] = panel.left; codeSrcCorners[1] = panel.top
    codeSrcCorners[2] = panel.right; codeSrcCorners[3] = panel.top
    codeSrcCorners[4] = panel.right; codeSrcCorners[5] = panel.bottom
    codeSrcCorners[6] = panel.left; codeSrcCorners[7] = panel.bottom
    if (depth >= 0f) {
        codeDstCorners[0] = panel.left - nearX
        codeDstCorners[1] = panel.top - nearY
        codeDstCorners[2] = panel.right - farX
        codeDstCorners[3] = panel.top + farY
        codeDstCorners[4] = panel.right - farX
        codeDstCorners[5] = panel.bottom - farY
        codeDstCorners[6] = panel.left - nearX
        codeDstCorners[7] = panel.bottom + nearY
    } else {
        codeDstCorners[0] = panel.left + farX
        codeDstCorners[1] = panel.top + farY
        codeDstCorners[2] = panel.right + nearX
        codeDstCorners[3] = panel.top - nearY
        codeDstCorners[4] = panel.right + nearX
        codeDstCorners[5] = panel.bottom + nearY
        codeDstCorners[6] = panel.left + farX
        codeDstCorners[7] = panel.bottom - farY
    }
    if (crawl > 0f) {
        val topInset = panel.width() * 0.16f * crawl
        val topDrop = panel.height() * 0.10f * crawl
        val footSpread = panel.width() * 0.03f * crawl
        codeDstCorners[0] += topInset
        codeDstCorners[1] += topDrop
        codeDstCorners[2] -= topInset
        codeDstCorners[3] += topDrop
        codeDstCorners[4] += footSpread
        codeDstCorners[6] -= footSpread
    }
    if (cylinder > 0f) {
        val bowX = panel.width() * 0.045f * cylinder
        val bowY = panel.height() * 0.028f * cylinder
        codeDstCorners[0] += bowX
        codeDstCorners[1] += bowY
        codeDstCorners[2] -= bowX
        codeDstCorners[3] += bowY
        codeDstCorners[4] -= bowX
        codeDstCorners[5] -= bowY
        codeDstCorners[6] += bowX
        codeDstCorners[7] -= bowY
    }
    codeStagingMatrix.reset()
    if (depth != 0f || crawl > 0f || cylinder > 0f) {
        codeStagingMatrix.setPolyToPoly(
            codeSrcCorners, 0, codeDstCorners, 0, 4,
        )
    }
    if (tilt != 0f) {
        codeStagingMatrix.preRotate(
            tilt.coerceIn(-100f, 100f) / 100f * MAX_CODE_TILT_DEGREES,
            panel.centerX(), panel.centerY(),
        )
    }
    if (flip > 0f) {
        codeStagingMatrix.postScale(
            1f - 0.26f * flip, 1f, panel.centerX(), panel.centerY(),
        )
    }
    canvas.save()
    canvas.concat(codeStagingMatrix)
    try {
        draw()
    } finally {
        canvas.restore()
    }
}
