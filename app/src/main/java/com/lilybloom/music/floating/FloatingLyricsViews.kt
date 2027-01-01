package com.lilybloom.music.floating

import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.RectF
import android.view.MotionEvent
import android.view.View
import com.lilybloom.music.ui.components.drawPlainSliderKnobView
import com.lilybloom.music.ui.player.SliderGeometry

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
    /** Fraction under the finger, and whether the finger has lifted. */
    var onScrub: ((Float, Boolean) -> Unit)? = null

    private val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        strokeCap = Paint.Cap.ROUND
    }

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        val density = resources.displayMetrics.density
        val centreY = height / 2f
        val knob = SliderGeometry.KNOB_DIAMETER_DP * density
        val left = SliderGeometry.trackStart(knob)
        val right = SliderGeometry.trackEnd(width.toFloat(), knob)
        if (right <= left) return
        paint.style = Paint.Style.STROKE
        paint.strokeWidth = 4f * density
        paint.color = trackColor
        canvas.drawLine(left, centreY, right, centreY, paint)
        val centreX = SliderGeometry.centre(width.toFloat(), fraction, knob)
        if (fraction > 0f) {
            // Wavy like the player scrubber, same wavelength and amplitude
            // as the ambient progress bar.
            paint.color = progressColor
            val wavelength = 34f * density
            val amplitude = 2.4f * density
            val path = android.graphics.Path()
            var x = left
            path.moveTo(x, centreY + amplitude * kotlin.math.sin((x - left) / wavelength * 6.2831855f))
            while (x < centreX) {
                x = (x + 6f).coerceAtMost(centreX)
                path.lineTo(x, centreY + amplitude * kotlin.math.sin((x - left) / wavelength * 6.2831855f))
            }
            canvas.drawPath(path, paint)
        }
        val lightTheme = (0.2126f * Color.red(thumbColor) + 0.7152f * Color.green(thumbColor) +
            0.0722f * Color.blue(thumbColor)) / 255f < 0.5f
        drawPlainSliderKnobView(
            canvas, paint, centreX, centreY,
            knob / 2f, lightTheme, density,
        )
    }

    override fun onTouchEvent(event: MotionEvent): Boolean {
        val density = resources.displayMetrics.density
        val touched = SliderGeometry.fractionAt(
            width.toFloat(),
            event.x,
            SliderGeometry.KNOB_DIAMETER_DP * density,
        )
        return when (event.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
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
