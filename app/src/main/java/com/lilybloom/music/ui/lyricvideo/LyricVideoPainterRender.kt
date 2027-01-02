package com.lilybloom.music.ui.lyricvideo

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import com.lilybloom.music.data.lyrics.lyricSweepPositionMs
import com.lilybloom.music.R
import com.lilybloom.music.ui.lyricvideo.LyricVideoPainter.FlexShot
import kotlin.math.roundToInt

/** The frame at [positionMs] with its sub-millisecond part kept, so a karaoke sweep. */
internal fun LyricVideoPainter.renderPreciseImpl(positionMs: Float?, into: Bitmap?): Bitmap {
    val bitmap = into ?: Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
    val canvas = Canvas(bitmap)
    val active = if (positionMs == null) 0 else activeLineIndex(lines, positionMs)
    val still = positionMs == null
    val sweepPositionMs = if (positionMs == null) null else {
        val words = timed.getOrElse(active) { emptyList() }
        val lyricWords = words.filter { it.startMs > 0L || it.endMs > 0L }
        lyricSweepPositionMs(
            positionMs,
            lyricWords.firstOrNull()?.startMs ?: 0L,
            lyricWords.lastOrNull()?.endMs ?: 0L,
            lyricWords.lastOrNull()?.startMs ?: 0L,
            lines.getOrNull(active + 1)?.let {
                it.startMs ?: it.timing?.timeMs
            },
        )
    }
    if (options.style == LyricVideoStyle.CODE_EDITOR) {
        canvas.drawBitmap(codeGroundLayer, 0f, 0f, bitmapPaint)
        drawStaging(canvas, active, positionMs, LyricVideoPainter.Layer.NEIGHBOURS)
        drawStaging(
            canvas, active, positionMs, LyricVideoPainter.Layer.DYNAMIC,
            sweepPositionMs = sweepPositionMs,
        )
        return bitmap
    }
    if (chromeLayer == null || chromeStill != still) {
        val chrome = chromeLayer
            ?: Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
                .also { chromeLayer = it }
        val chromeCanvas = Canvas(chrome)
        chromeCanvas.drawBitmap(base, 0f, 0f, bitmapPaint)
        drawStaging(chromeCanvas, active, positionMs, LyricVideoPainter.Layer.CHROME)
        chromeStill = still
        staticActive = Int.MIN_VALUE
    }
    if (staticLayer == null || staticActive != active || staticStill != still) {
        val layer = staticLayer
            ?: Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
                .also { staticLayer = it }
        val layerCanvas = Canvas(layer)
        layerCanvas.drawBitmap(chromeLayer!!, 0f, 0f, bitmapPaint)
        drawStaging(layerCanvas, active, positionMs, LyricVideoPainter.Layer.NEIGHBOURS)
        staticActive = active
        staticStill = still
    }
    canvas.drawBitmap(staticLayer!!, 0f, 0f, bitmapPaint)
    drawStaging(canvas, active, sweepPositionMs, LyricVideoPainter.Layer.DYNAMIC)
    return bitmap
}

/** The footer mark, pre-rendered once at its drawn size. */
internal fun LyricVideoPainter.createFooterLogo(): Bitmap? {
    return runCatching {
        val source = BitmapFactory.decodeResource(
            context.resources,
            R.drawable.ic_lily_white,
            BitmapFactory.Options().apply {
                inScaled = false
                inPreferredConfig = Bitmap.Config.ARGB_8888
            },
        ) ?: return@runCatching null
        val targetW = (footerLogoW * LyricVideoPainter.FOOTER_LOGO_SUPERSAMPLE)
            .roundToInt().coerceAtLeast(1)
        val targetH = (footerLogoH * LyricVideoPainter.FOOTER_LOGO_SUPERSAMPLE)
            .roundToInt().coerceAtLeast(1)
        var current = source
        while (current.width > targetW * 2 || current.height > targetH * 2) {
            val next = Bitmap.createScaledBitmap(
                current,
                (current.width / 2).coerceAtLeast(targetW),
                (current.height / 2).coerceAtLeast(targetH),
                true,
            )
            if (current !== source) current.recycle()
            current = next
        }
        if (current.width != targetW || current.height != targetH) {
            val next = Bitmap.createScaledBitmap(current, targetW, targetH, true)
            if (current !== source) current.recycle()
            current = next
        }
        if (current !== source) source.recycle()
        current.apply { setHasMipMap(true) }
    }.getOrNull()
}

internal fun createFlexBounds(): List<FlexShot> = listOf(
    FlexShot(1.08f, 0.0f, 0.0f, 0f, 0f),
    FlexShot(1.28f, 0.6f, -0.4f, 6f, 10f),
    FlexShot(1.42f, -0.4f, 0.3f, -5f, 14f),
    FlexShot(1.18f, 0.8f, 0.2f, 8f, -10f),
    FlexShot(1.34f, -0.6f, -0.5f, -8f, -14f),
    FlexShot(1.22f, 0.3f, 0.6f, 4f, 8f),
    FlexShot(1.38f, -0.8f, 0.1f, -10f, 18f),
    FlexShot(1.15f, 0.5f, -0.6f, 7f, -12f),
    FlexShot(1.30f, -0.3f, 0.4f, -6f, 10f),
    FlexShot(1.08f, 0.0f, 0.0f, 0f, 0f),
    FlexShot(1.24f, 0.5f, -0.3f, 5f, 12f),
    FlexShot(1.36f, -0.5f, 0.4f, -7f, 16f),
    FlexShot(1.16f, 0.7f, 0.1f, 9f, -8f),
    FlexShot(1.32f, -0.7f, -0.4f, -4f, -16f),
    FlexShot(1.20f, 0.2f, 0.5f, 6f, 10f),
    FlexShot(1.40f, -0.3f, -0.2f, -9f, 18f),
    FlexShot(1.14f, 0.6f, -0.5f, 8f, -10f),
    FlexShot(1.28f, -0.6f, 0.3f, -6f, 14f),
    FlexShot(1.26f, 0.4f, -0.3f, 5f, 12f),
    FlexShot(1.18f, -0.5f, 0.4f, -6f, -10f),
    FlexShot(1.08f, 0.0f, 0.0f, 0f, 0f),
)
