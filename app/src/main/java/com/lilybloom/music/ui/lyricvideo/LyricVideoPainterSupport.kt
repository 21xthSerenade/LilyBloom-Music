package com.lilybloom.music.ui.lyricvideo

import android.graphics.Bitmap
import android.graphics.BlurMaskFilter
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import com.lilybloom.music.ui.replay.ellipsised


internal fun LyricVideoPainter.blurFilterFor(radius: Float): BlurMaskFilter {
    val bucket = (radius * 2f).toInt() / 2f
    if (blurFilter == null || blurFilterRadius != bucket) {
        blurFilter = BlurMaskFilter(
            bucket.coerceAtLeast(1f), BlurMaskFilter.Blur.NORMAL,
        )
        blurFilterRadius = bucket
    }
    return blurFilter!!
}

internal fun LyricVideoPainter.ellipsisedCached(text: String, paint: Paint, maxWidth: Float): String {
    val key = (text.hashCode() * 31 + paint.textSize.toBits()) * 31 +
        maxWidth.toBits()
    ellipsisedCache[key]?.let { return it }
    if (ellipsisedCache.size > 64) ellipsisedCache.clear()
    return ellipsised(text, paint, maxWidth).also { ellipsisedCache[key] = it }
}

internal fun LyricVideoPainter.measureCached(paint: Paint, text: String): Float {
    val key = (text.hashCode() * 31 + paint.textSize.toBits()) * 31 +
        (paint.typeface?.hashCode() ?: 0)
    measureCache[key]?.let { return it }
    if (measureCache.size > 512) measureCache.clear()
    return paint.measureText(text).also { measureCache[key] = it }
}

/** Only the Code header and watermark, transparent elsewhere. */
internal fun LyricVideoPainter.renderCodeChrome(positionMs: Float?, into: Bitmap): Bitmap {
    into.eraseColor(android.graphics.Color.TRANSPARENT)
    val canvas = Canvas(into)
    drawCodeHeaderPill(canvas, positionMs)
    drawFooter(canvas)
    return into
}
