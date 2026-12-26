package com.lilybloom.music.ui.components

import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.PorterDuff
import android.graphics.PorterDuffXfermode
import android.graphics.RadialGradient
import android.graphics.RectF
import android.graphics.Shader
import android.graphics.PixelFormat
import android.graphics.drawable.Drawable

private val viewDispersionColors = intArrayOf(
    0xFFFF5F6D.toInt(), 0xFFFFB35C.toInt(), 0xFFFFE66D.toInt(),
    0xFF7CFFB2.toInt(), 0xFF5FD4FF.toInt(), 0xFF7C8CFF.toInt(),
    0xFFD28CFF.toInt(),
)

/** Android View twin of the Compose slider thumb material. */
internal fun drawLiquidGlassSliderViewThumb(
    canvas: Canvas,
    paint: Paint,
    centerX: Float,
    centerY: Float,
    radius: Float,
    activeColor: Int,
    glassEnabled: Boolean,
    pressedAmount: Float,
    density: Float,
    enabled: Boolean = true,
) {
    if (radius <= 0f) return
    val press = pressedAmount.coerceIn(0f, 1f)
    val alpha = if (enabled) 1f else 0.38f
    paint.shader = null
    paint.xfermode = null
    paint.style = Paint.Style.FILL
    paint.color = Color.argb((52f * alpha).toInt(), 0, 0, 0)
    canvas.drawCircle(centerX, centerY + radius * 0.12f, radius * 1.02f, paint)
    if (!glassEnabled) {
        paint.color = activeColor
        paint.alpha = (Color.alpha(activeColor) * alpha).toInt()
        canvas.drawCircle(centerX, centerY, radius, paint)
        paint.alpha = 255
        return
    }
    val frost = (0.2126f * Color.red(activeColor) + 0.7152f * Color.green(activeColor) +
        0.0722f * Color.blue(activeColor)) / 255f <= 0.55f
    paint.shader = RadialGradient(
        centerX - radius * 0.34f,
        centerY - radius * 0.38f,
        radius * 1.45f,
        intArrayOf(
            Color.argb(((if (frost) 230f else 117f) * alpha).toInt(), 255, 255, 255),
            Color.argb(((if (frost) 46f else 56f) * alpha).toInt(), Color.red(activeColor), Color.green(activeColor), Color.blue(activeColor)),
            Color.argb((41f * alpha).toInt(), 255, 255, 255),
        ),
        floatArrayOf(0f, 0.58f, 1f),
        Shader.TileMode.CLAMP,
    )
    canvas.drawCircle(centerX, centerY, radius, paint)
    paint.shader = null
    paint.style = Paint.Style.STROKE
    paint.strokeCap = Paint.Cap.ROUND
    paint.strokeWidth = 1.15f * density
    paint.color = Color.argb(((132f + 76f * press) * alpha).toInt(), 255, 255, 255)
    canvas.drawArc(
        RectF(centerX - radius * 0.92f, centerY - radius * 0.92f,
            centerX + radius * 0.92f, centerY + radius * 0.92f),
        -148f, 104f, false, paint,
    )
    paint.strokeWidth = 0.8f * density
    paint.color = if (frost) {
        Color.argb(((71f + 56f * press) * alpha).toInt(), 0, 0, 0)
    } else {
        Color.argb(((87f + 56f * press) * alpha).toInt(), 255, 255, 255)
    }
    canvas.drawCircle(centerX, centerY, radius, paint)
    if (press <= 0.01f || !enabled) return
    paint.xfermode = PorterDuffXfermode(PorterDuff.Mode.SCREEN)
    paint.strokeWidth = 1.25f * density
    viewDispersionColors.forEachIndexed { index, color ->
        val arcRadius = radius * (0.88f + index * 0.035f)
        paint.color = color
        paint.alpha = (press * (235f - index * 19f)).toInt().coerceIn(0, 255)
        canvas.drawArc(
            RectF(centerX - arcRadius, centerY - arcRadius,
                centerX + arcRadius, centerY + arcRadius),
            -82f + index * 2.2f, 64f, false, paint,
        )
    }
    paint.alpha = 255
    paint.xfermode = null
}

/** SeekBar thumb with the same pressed top-right dispersion. */
internal class LiquidGlassSeekBarThumbDrawable(
    private val density: Float,
    private val glassEnabled: Boolean,
) : Drawable() {
    private val paint = Paint(Paint.ANTI_ALIAS_FLAG)
    private var pressed = false

    override fun draw(canvas: Canvas) {
        val radius = minOf(bounds.width(), bounds.height()) / 2f
        drawLiquidGlassSliderViewThumb(
            canvas, paint, bounds.exactCenterX(), bounds.exactCenterY(),
            radius, Color.WHITE, glassEnabled, if (pressed) 1f else 0f, density,
            enabled = state.none { it == -android.R.attr.state_enabled },
        )
    }

    override fun onStateChange(state: IntArray): Boolean {
        val next = android.R.attr.state_pressed in state
        if (pressed == next) return false
        pressed = next
        invalidateSelf()
        return true
    }

    override fun isStateful(): Boolean = true
    override fun getIntrinsicWidth(): Int = (28f * density).toInt()
    override fun getIntrinsicHeight(): Int = (28f * density).toInt()
    override fun setAlpha(alpha: Int) { paint.alpha = alpha }
    override fun setColorFilter(colorFilter: android.graphics.ColorFilter?) {
        paint.colorFilter = colorFilter
    }
    @Deprecated("Deprecated in Java")
    override fun getOpacity(): Int = PixelFormat.TRANSLUCENT
}
