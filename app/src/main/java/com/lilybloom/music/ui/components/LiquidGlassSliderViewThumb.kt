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
import android.animation.ValueAnimator
import android.view.animation.OvershootInterpolator
import com.lilybloom.music.data.settings.AppSettings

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
            Color.argb((26f * alpha).toInt(), 255, 255, 255),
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

/** SeekBar thumb: ordinary round green slider thumb. */
internal class LiquidGlassSeekBarThumbDrawable(
    private val density: Float,
    private val glassEnabled: Boolean,
) : Drawable() {
    private val paint = Paint(Paint.ANTI_ALIAS_FLAG)
    private var pressed = false
    private var pressAmount = 0f
    private var pressAnimator: ValueAnimator? = null
    var fraction: Float = 0f
        set(value) {
            field = value.coerceIn(0f, 1f)
            invalidateSelf()
        }

    override fun draw(canvas: Canvas) {
        drawLiquidGlassRoundViewThumb(
            canvas, paint, bounds.exactCenterX(), bounds.exactCenterY(),
            18f * density, 18f * density,
            6f * density, 0xFF34C759.toInt(), Color.argb(77, 255, 255, 255),
            if (fraction <= 0f) 0f else -9f * density,
            when {
                fraction <= 0f -> 0f
                fraction >= 1f -> 9f * density
                else -> 0f
            },
            frost = false, glassEnabled = glassEnabled,
            pressedAmount = pressAmount, density = density,
            enabled = state.none { it == -android.R.attr.state_enabled },
        )
    }

    override fun onStateChange(state: IntArray): Boolean {
        val next = android.R.attr.state_pressed in state
        if (pressed == next) return false
        pressed = next
        pressAnimator?.cancel()
        if (AppSettings.reduceAnimation.value) {
            pressAmount = if (next) 1f else 0f
            invalidateSelf()
            return true
        }
        // Overshoot both ways: inflate the round thumb on tap, rebound
        // with no liquid morph.
        pressAnimator = ValueAnimator.ofFloat(pressAmount, if (next) 1f else 0f).apply {
            duration = if (next) 300L else 440L
            interpolator = OvershootInterpolator(2.4f)
            addUpdateListener {
                pressAmount = it.animatedValue as Float
                invalidateSelf()
            }
            start()
        }
        return true
    }

    override fun isStateful(): Boolean = true
    override fun getIntrinsicWidth(): Int = (38f * density).toInt()
    override fun getIntrinsicHeight(): Int = (36f * density).toInt()
    override fun setAlpha(alpha: Int) { paint.alpha = alpha }
    override fun setColorFilter(colorFilter: android.graphics.ColorFilter?) {
        paint.colorFilter = colorFilter
    }
    @Deprecated("Deprecated in Java")
    override fun getOpacity(): Int = PixelFormat.TRANSLUCENT
}

/**
 * Ordinary round twin for green Android View sliders. Dark mode is a static white circle. Light mode is a solid
 * thick-white circle with only a smooth radial-gradient outer falloff and no edge stroke. Glass off keeps the knob while idle and goes plain
 * while dragged. The green bar stays straight with exact ends.
 */
internal fun drawLiquidGlassRoundViewThumb(
    canvas: Canvas,
    paint: Paint,
    centerX: Float,
    centerY: Float,
    width: Float,
    height: Float,
    trackThickness: Float,
    filledColor: Int,
    inactiveColor: Int,
    fillStartOffset: Float,
    fillEndOffset: Float,
    frost: Boolean,
    glassEnabled: Boolean,
    pressedAmount: Float,
    density: Float,
    enabled: Boolean = true,
) {
    if (width <= 0f || height <= 0f) return
    val press = pressedAmount.coerceIn(0f, 1f)
    val alpha = if (enabled) 1f else 0.45f
    val glassStrength = if (glassEnabled) 1f else 1f - press
    val radius = minOf(width, height) / 2f
    val radiusX = radius
    val radiusY = radius
    val oval = RectF(centerX - radiusX, centerY - radiusY, centerX + radiusX, centerY + radiusY)

    paint.shader = null
    paint.xfermode = null
    paint.style = Paint.Style.FILL
    if (frost) {
        // One smooth radial falloff, matching Compose: a hairline grey
        // edge outside the solid white knob, fading without ring steps.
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
    } else {
        paint.color = Color.argb((66f * alpha).toInt(), 0, 0, 0)
        canvas.drawOval(
            RectF(oval.left, oval.top + radius * 0.14f, oval.right, oval.bottom + radius * 0.14f),
            paint,
        )
    }
    if (!glassEnabled && press > 0.01f) {
        paint.color = if (frost) {
            Color.argb((255f * press * alpha).toInt(), 255, 255, 255)
        } else {
            Color.argb((255f * press * alpha).toInt(), 36, 36, 40)
        }
        canvas.drawCircle(centerX, centerY, radius, paint)
    }
    if (glassStrength > 0.01f) {
        val effectAlpha = alpha * glassStrength
        paint.color = Color.argb((255f * effectAlpha).toInt(), 255, 255, 255)
        canvas.drawOval(oval, paint)
    }
    if (!frost) {
        paint.style = Paint.Style.STROKE
        paint.strokeWidth = 0.8f * density
        paint.color = Color.argb((89f * alpha).toInt(), 255, 255, 255)
        canvas.drawOval(oval, paint)
    }
    paint.alpha = 255
}
