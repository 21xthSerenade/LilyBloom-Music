package com.lilybloom.music.ui.components

import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.PixelFormat
import android.graphics.RadialGradient
import android.graphics.RectF
import android.graphics.Shader
import android.graphics.drawable.Drawable
import com.lilybloom.music.ui.player.SliderGeometry

/**
 * Android View twin of the Compose plain knob: a white circle in dark mode,
 * the same over a smooth grey radial falloff in light mode. No edge stroke,
 * no shadow, static in every state.
 */
internal fun drawPlainSliderKnobView(
    canvas: Canvas,
    paint: Paint,
    centerX: Float,
    centerY: Float,
    radius: Float,
    lightTheme: Boolean,
    density: Float,
    enabled: Boolean = true,
) {
    if (radius <= 0f) return
    val alpha = if (enabled) 1f else 0.45f
    paint.shader = null
    paint.xfermode = null
    paint.style = Paint.Style.FILL
    if (lightTheme) {
        val haloRadius = radius + 1.1f * density
        val haloCenterY = centerY + radius * 0.03f
        paint.shader = RadialGradient(
            centerX,
            haloCenterY,
            haloRadius,
            intArrayOf(
                Color.TRANSPARENT,
                Color.TRANSPARENT,
                Color.argb((36f * alpha).toInt(), 154, 160, 166),
                Color.argb((10f * alpha).toInt(), 154, 160, 166),
                Color.TRANSPARENT,
            ),
            floatArrayOf(0f, 0.84f, 0.91f, 0.97f, 1f),
            Shader.TileMode.CLAMP,
        )
        canvas.drawCircle(centerX, haloCenterY, haloRadius, paint)
        paint.shader = null
    }
    paint.color = Color.argb((255f * alpha).toInt(), 255, 255, 255)
    canvas.drawCircle(centerX, centerY, radius, paint)
    paint.alpha = 255
}

/**
 * SeekBar thumb on the shared contract: exactly the 18 dp knob wide, so
 * AbsSeekBar insets its travel and track by the 9 dp radius and the centre
 * lands at 9 + fraction * (width - 18). Height stays 36 dp for the row's
 * touch target; the knob draws centred in the bounds.
 */
internal class PlainSeekBarThumbDrawable(
    private val density: Float,
    private val lightTheme: Boolean = false,
) : Drawable() {
    private val paint = Paint(Paint.ANTI_ALIAS_FLAG)

    override fun draw(canvas: Canvas) {
        drawPlainSliderKnobView(
            canvas, paint, bounds.exactCenterX(), bounds.exactCenterY(),
            SliderGeometry.KNOB_RADIUS_DP * density,
            lightTheme, density,
            enabled = state.none { it == -android.R.attr.state_enabled },
        )
    }

    override fun isStateful(): Boolean = true
    override fun getIntrinsicWidth(): Int =
        (SliderGeometry.KNOB_DIAMETER_DP * density).toInt()
    override fun getIntrinsicHeight(): Int = (36f * density).toInt()
    override fun setAlpha(alpha: Int) { paint.alpha = alpha }
    override fun setColorFilter(colorFilter: android.graphics.ColorFilter?) {
        paint.colorFilter = colorFilter
    }
    @Deprecated("Deprecated in Java")
    override fun getOpacity(): Int = PixelFormat.TRANSLUCENT
}

/**
 * SeekBar track on the shared contract. AbsSeekBar gives this drawable the
 * bounds between the knob-radius insets, so the flat grey track spans
 * 9..width-9 and the green fill ends at the knob centre: none at the
 * minimum, full at the maximum. With an explicit [zeroFraction] the fill
 * runs between the zero position and the centre, ticked at zero.
 */
internal class PlainSeekBarTrackDrawable(
    private val density: Float,
    private val zeroFraction: Float? = null,
) : Drawable() {
    private val paint = Paint(Paint.ANTI_ALIAS_FLAG)

    override fun onLevelChange(level: Int): Boolean {
        invalidateSelf()
        return true
    }

    override fun draw(canvas: Canvas) {
        val fraction = (level / 10_000f).coerceIn(0f, 1f)
        val trackHeight = 6f * density
        val centreY = bounds.exactCenterY()
        val top = centreY - trackHeight / 2f
        val left = bounds.left.toFloat()
        val width = bounds.width().toFloat()
        if (width <= 0f) return
        val enabled = state.none { it == -android.R.attr.state_enabled }
        paint.style = Paint.Style.FILL
        paint.color = Color.argb(41, 255, 255, 255)
        canvas.drawRoundRect(
            RectF(left, top, left + width, top + trackHeight),
            trackHeight / 2f, trackHeight / 2f, paint,
        )
        // Bounds already start at the track start, so a zero-diameter knob
        // in the shared geometry maps fraction to centre within them.
        val fill = SliderGeometry.fillSpan(width, fraction, 0f, zeroFraction)
        if (!fill.isEmpty) {
            paint.color = if (enabled) {
                0xFF34C759.toInt()
            } else {
                Color.argb(89, 0x34, 0xC7, 0x59)
            }
            canvas.drawRoundRect(
                RectF(left + fill.start, top, left + fill.end, top + trackHeight),
                trackHeight / 2f, trackHeight / 2f, paint,
            )
        }
        if (zeroFraction != null) {
            val zeroX = left + SliderGeometry.centre(width, zeroFraction, 0f)
            paint.color = Color.argb(140, 255, 255, 255)
            canvas.drawRoundRect(
                RectF(zeroX - density, centreY - 7f * density, zeroX + density, centreY + 7f * density),
                density, density, paint,
            )
        }
    }

    override fun isStateful(): Boolean = true
    override fun setAlpha(alpha: Int) { paint.alpha = alpha }
    override fun setColorFilter(colorFilter: android.graphics.ColorFilter?) {
        paint.colorFilter = colorFilter
    }
    @Deprecated("Deprecated in Java")
    override fun getOpacity(): Int = PixelFormat.TRANSLUCENT
}
