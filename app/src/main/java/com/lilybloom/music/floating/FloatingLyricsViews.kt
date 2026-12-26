package com.lilybloom.music.floating

import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.RectF
import android.view.MotionEvent
import android.view.View
import android.animation.ValueAnimator
import android.view.animation.OvershootInterpolator
import com.lilybloom.music.data.settings.AppSettings
import com.lilybloom.music.ui.components.drawLiquidGlassRoundViewThumb

/** The popup's corner resize grip: a small triangle of dots. */
internal class FloatingResizeHandleView(context: Context) : View(context) {

    var dotColor: Int = Color.WHITE
    var activeDotColor: Int = Color.WHITE

    var dragging: Boolean = false
        set(value) {
            if (field != value) {
                field = value
                invalidate()
            }
        }

    private val paint = Paint(Paint.ANTI_ALIAS_FLAG)

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        val density = resources.displayMetrics.density
        paint.style = Paint.Style.FILL
        paint.color = if (dragging) activeDotColor else dotColor
        val step = 8f * density
        val dotRadius = 1.8f * density
        val right = width / 2f + step
        val bottom = height / 2f + step
        for (row in 0..2) {
            for (column in 0..(2 - row)) {
                canvas.drawCircle(
                    right - column * step,
                    bottom - row * step,
                    dotRadius,
                    paint,
                )
            }
        }
    }
}

/** The popup's seek bar: a hairline track, a filled run and a thumb. */
internal class FloatingSeekView(context: Context) : View(context) {

    var fraction: Float = 0f
        set(value) {
            val kept = value.coerceIn(0f, 1f)
            if (field != kept) {
                field = kept
                invalidate()
            }
        }

    var trackColor: Int = Color.GRAY
    var progressColor: Int = Color.WHITE
    var thumbColor: Int = Color.WHITE
    private var scrubbing = false
    private var pressAmount = 0f
    private var pressAnimator: ValueAnimator? = null

    private fun setScrubbing(value: Boolean) {
        if (scrubbing == value) return
        scrubbing = value
        pressAnimator?.cancel()
        if (AppSettings.reduceAnimation.value) {
            pressAmount = if (value) 1f else 0f
            invalidate()
            return
        }
        // Overshoot both ways: inflate the round thumb on tap, rebound
        // past the round thumb on release, then settle.
        pressAnimator = ValueAnimator.ofFloat(pressAmount, if (value) 1f else 0f).apply {
            duration = if (value) 300L else 440L
            interpolator = OvershootInterpolator(2.4f)
            addUpdateListener {
                pressAmount = it.animatedValue as Float
                invalidate()
            }
            start()
        }
    }

    /** Fraction under the finger, and whether the finger has lifted. */
    var onScrub: ((Float, Boolean) -> Unit)? = null

    private val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        strokeCap = Paint.Cap.ROUND
    }

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        val density = resources.displayMetrics.density
        val centreY = height / 2f
        val inset = 8f * density
        val left = inset
        val right = width - inset
        if (right <= left) return
        paint.style = Paint.Style.STROKE
        paint.strokeWidth = 4f * density
        paint.color = trackColor
        canvas.drawLine(left, centreY, right, centreY, paint)
        val progressX = left + (right - left) * fraction
        if (fraction > 0f) {
            paint.color = progressColor
            canvas.drawLine(left, centreY, progressX, centreY, paint)
        }
        val roundWidth = 18f * density
        val morphWidth = roundWidth * (1f + 0.07f * pressAmount.coerceIn(-0.18f, 1.18f))
        val roundCentreX = progressX.coerceIn(
            morphWidth / 2f,
            (width - morphWidth / 2f).coerceAtLeast(morphWidth / 2f),
        )
        val frost = (0.2126f * Color.red(thumbColor) + 0.7152f * Color.green(thumbColor) +
            0.0722f * Color.blue(thumbColor)) / 255f < 0.5f
        drawLiquidGlassRoundViewThumb(
            canvas, paint, roundCentreX, centreY,
            roundWidth, 18f * density,
            4f * density, progressColor,
            Color.argb(maxOf(Color.alpha(trackColor), 77), Color.red(trackColor),
                Color.green(trackColor), Color.blue(trackColor)),
            if (fraction <= 0f) left - roundCentreX else -roundWidth / 2f,
            if (fraction >= 1f) roundWidth / 2f else progressX - roundCentreX,
            frost, AppSettings.liquidGlass.value, pressAmount, density,
        )
    }

    override fun onTouchEvent(event: MotionEvent): Boolean {
        val density = resources.displayMetrics.density
        val inset = 8f * density
        val usable = (width - inset * 2f).coerceAtLeast(1f)
        val touched = ((event.x - inset) / usable).coerceIn(0f, 1f)
        return when (event.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                setScrubbing(true)
                parent?.requestDisallowInterceptTouchEvent(true)
                fraction = touched
                onScrub?.invoke(touched, false)
                true
            }
            MotionEvent.ACTION_MOVE -> {
                fraction = touched
                onScrub?.invoke(touched, false)
                true
            }
            MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                setScrubbing(false)
                fraction = touched
                onScrub?.invoke(touched, true)
                performClick()
                true
            }
            else -> super.onTouchEvent(event)
        }
    }

    override fun performClick(): Boolean {
        super.performClick()
        return true
    }
}

/** A small pill toggle in the popup's own colours. */
private class FloatingToggleView(
    context: Context,
    private val checkedTrack: Int,
    private val checkedThumb: Int,
) : View(context) {

    var isChecked: Boolean = false
        set(value) {
            if (field != value) {
                field = value
                invalidate()
            }
        }

    var onToggle: ((Boolean) -> Unit)? = null

    private val paint = Paint(Paint.ANTI_ALIAS_FLAG)

    init {
        isClickable = true
        setOnClickListener {
            isChecked = !isChecked
            onToggle?.invoke(isChecked)
        }
    }

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        val density = resources.displayMetrics.density
        val track = RectF(0f, 0f, width.toFloat(), height.toFloat())
        paint.style = Paint.Style.FILL
        paint.color = if (isChecked) checkedTrack else 0xFF3A3D45.toInt()
        canvas.drawRoundRect(track, height / 2f, height / 2f, paint)
        val thumbRadius = height / 2f - 3f * density
        val thumbX = if (isChecked) {
            width - height / 2f
        } else {
            height / 2f
        }
        paint.color = if (isChecked) checkedThumb else Color.WHITE
        canvas.drawCircle(thumbX, height / 2f, thumbRadius, paint)
    }
}
