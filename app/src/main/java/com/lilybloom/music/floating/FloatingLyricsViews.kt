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

    /** Wave travels while the song plays, rests while paused. */
    var wavePlaying: Boolean = false
        set(value) {
            if (field != value) {
                field = value
                if (value) postInvalidateOnAnimation()
            }
        }
    private var wavePhase: Float = 0f
    private var lastWaveFrameMs: Long = 0L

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
        // The player wavy scrubber, drawn the same way: a travelling sine
        // wave on the played stretch, a straight inactive line after it,
        // and a vertical divider pill at the playhead. No knob.
        val density = resources.displayMetrics.density
        val centreY = height / 2f
        val stroke = 3.2f * density
        val left = stroke / 2f
        val right = width - stroke / 2f
        if (right <= left) return
        val fillEnd = left + (right - left) * fraction
        paint.style = Paint.Style.STROKE
        paint.strokeWidth = stroke
        if (fillEnd < right) {
            paint.color = trackColor
            canvas.drawLine(maxOf(left, fillEnd), centreY, right, centreY, paint)
        }
        if (fraction > 0f) {
            paint.color = progressColor
            val wavelength = 34f * density
            val amplitude = 2.4f * density * if (wavePlaying) 1f else 0.45f
            val path = android.graphics.Path()
            var x = left
            path.moveTo(x, centreY + amplitude * kotlin.math.sin((x / wavelength - wavePhase) * 6.2831855f))
            while (x < fillEnd) {
                x = (x + 6f).coerceAtMost(fillEnd)
                path.lineTo(x, centreY + amplitude * kotlin.math.sin((x / wavelength - wavePhase) * 6.2831855f))
            }
            canvas.drawPath(path, paint)
        }
        val divider = SliderGeometry.wavyDivider(
            fillEnd = fillEnd,
            width = width.toFloat(),
            height = height.toFloat(),
            dividerWidth = SliderGeometry.WAVY_DIVIDER_WIDTH_DP * density,
            maxDividerHeight = SliderGeometry.WAVY_DIVIDER_MAX_HEIGHT_DP * density,
        )
        paint.style = Paint.Style.FILL
        paint.color = progressColor
        canvas.drawRoundRect(
            android.graphics.RectF(
                divider.left, divider.top,
                divider.left + divider.width,
                divider.top + divider.height,
            ),
            divider.cornerRadius, divider.cornerRadius, paint,
        )
        paint.style = Paint.Style.STROKE
        if (wavePlaying) {
            val now = android.os.SystemClock.uptimeMillis()
            if (lastWaveFrameMs != 0L) {
                wavePhase += (now - lastWaveFrameMs) / 1000f
            }
            lastWaveFrameMs = now
            postInvalidateOnAnimation()
        } else {
            lastWaveFrameMs = 0L
        }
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
