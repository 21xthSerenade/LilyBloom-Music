package com.lilybloom.music.ui.poster

import android.graphics.Bitmap
import android.graphics.Color
import kotlin.math.roundToInt


/** The cut-out subject blended into whatever stands behind them. */
internal fun blendSubjectIntoBackground(person: Bitmap, amount: Float, tint: Int): Bitmap {
    val strength = amount.coerceIn(0f, 1f)
    if (strength <= 0f) return person
    val width = person.width
    val height = person.height
    if (width < 4 || height < 4) return person
    val pixels = IntArray(width * height)
    person.getPixels(pixels, 0, width, 0, 0, width, height)
    val alpha = IntArray(pixels.size) { Color.alpha(pixels[it]) }
    // The feather band rides on the subject's own size, so the preview
    // copy and the export copy blend by the same share of the person.
    val radius = (minOf(width, height) * (0.004f + 0.010f * strength))
        .roundToInt().coerceIn(2, 32)
    val blurred = boxBlurAlpha(alpha, width, height, radius)
    val tintR = Color.red(tint)
    val tintG = Color.green(tint)
    val tintB = Color.blue(tint)
    val out = IntArray(pixels.size)
    for (i in pixels.indices) {
        val a = alpha[i]
        if (a == 0) {
            out[i] = Color.TRANSPARENT
            continue
        }
        val feathered = featheredAlpha(a, blurred[i], strength)
        if (feathered == 0) {
            out[i] = Color.TRANSPARENT
            continue
        }
        val colour = pixels[i]
        val edge = 1f - blurred[i] / 255f
        val mix = (0.05f + 0.10f * edge) * strength
        fun channel(value: Int, target: Int): Int =
            (value + (target - value) * mix).roundToInt().coerceIn(0, 255)
        out[i] = Color.argb(
            feathered,
            channel(Color.red(colour), tintR),
            channel(Color.green(colour), tintG),
            channel(Color.blue(colour), tintB),
        )
    }
    return Bitmap.createBitmap(out, width, height, Bitmap.Config.ARGB_8888)
}

/** One pixel's alpha after the blend feather. */
internal fun featheredAlpha(alpha: Int, blurredAlpha: Int, amount: Float): Int {
    if (alpha <= 0) return 0
    val neighbourhood = (blurredAlpha.coerceIn(0, 255) / 255f)
    val exponent = 0.7f + 0.9f * amount.coerceIn(0f, 1f)
    val scaled = alpha * Math.pow(neighbourhood.toDouble(), exponent.toDouble()).toFloat()
    return scaled.roundToInt().coerceIn(0, 255)
}

/** Separable box blur over an alpha plane, sliding window, edge clamped. */
internal fun boxBlurAlpha(alpha: IntArray, width: Int, height: Int, radius: Int): IntArray {
    if (radius <= 0) return alpha.copyOf()
    val horizontal = IntArray(alpha.size)
    val window = radius * 2 + 1
    for (y in 0 until height) {
        val row = y * width
        var sum = 0
        for (x in -radius..radius) {
            sum += alpha[row + x.coerceIn(0, width - 1)]
        }
        for (x in 0 until width) {
            horizontal[row + x] = sum / window
            val leaving = alpha[row + (x - radius).coerceIn(0, width - 1)]
            val entering = alpha[row + (x + radius + 1).coerceIn(0, width - 1)]
            sum += entering - leaving
        }
    }
    val out = IntArray(alpha.size)
    for (x in 0 until width) {
        var sum = 0
        for (y in -radius..radius) {
            sum += horizontal[y.coerceIn(0, height - 1) * width + x]
        }
        for (y in 0 until height) {
            out[y * width + x] = sum / window
            val leaving = horizontal[(y - radius).coerceIn(0, height - 1) * width + x]
            val entering = horizontal[(y + radius + 1).coerceIn(0, height - 1) * width + x]
            sum += entering - leaving
        }
    }
    return out
}
