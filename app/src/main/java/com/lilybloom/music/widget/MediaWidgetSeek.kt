package com.lilybloom.music.widget

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Path
import com.lilybloom.music.R
import kotlin.math.sin

/** The widget seek bar: a wavy bitmap the launcher can show, with ten tap
 *  zones over it. RemoteViews cannot drag, so tapping a position seeks. */
internal object MediaWidgetSeek {
    val zoneIds = intArrayOf(
        R.id.widget_seek_0, R.id.widget_seek_1, R.id.widget_seek_2,
        R.id.widget_seek_3, R.id.widget_seek_4, R.id.widget_seek_5,
        R.id.widget_seek_6, R.id.widget_seek_7, R.id.widget_seek_8,
        R.id.widget_seek_9,
    )

    /** Fraction each zone seeks to: its centre. */
    fun fractionFor(zone: Int): Float = (zone + 0.5f) / zoneIds.size

    fun bitmap(fraction: Float, darkMode: Boolean): Bitmap {
        val width = 640
        val height = 48
        val bitmap = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bitmap)
        val centreY = height / 2f
        val stroke = 7f
        val startX = stroke / 2f
        val endX = width - stroke / 2f
        val playedEnd = startX + (endX - startX) * fraction.coerceIn(0f, 1f)
        val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE
            strokeCap = Paint.Cap.ROUND
            strokeWidth = stroke
        }
        paint.color = if (darkMode) 0x52FFFFFF else 0x2E111318
        if (playedEnd < endX) {
            canvas.drawLine(maxOf(startX, playedEnd), centreY, endX, centreY, paint)
        }
        if (fraction > 0f) {
            paint.color = if (darkMode) 0xFFFFFFFF.toInt() else 0xE6111318.toInt()
            val wavelength = 72f
            val amplitude = 6f
            val path = Path()
            var x = startX
            path.moveTo(x, centreY + waveY(x - startX, wavelength, amplitude))
            while (x < playedEnd) {
                x = (x + 8f).coerceAtMost(playedEnd)
                path.lineTo(x, centreY + waveY(x - startX, wavelength, amplitude))
            }
            canvas.drawPath(path, paint)
            // Divider knob at the playhead, like the player.
            paint.style = Paint.Style.FILL
            canvas.drawRoundRect(
                playedEnd - 3f, centreY - 14f,
                playedEnd + 3f, centreY + 14f,
                3f, 3f, paint,
            )
        }
        return bitmap
    }

    private fun waveY(x: Float, wavelength: Float, amplitude: Float): Float =
        (sin(x / wavelength * 2f * Math.PI) * amplitude).toFloat()
}
