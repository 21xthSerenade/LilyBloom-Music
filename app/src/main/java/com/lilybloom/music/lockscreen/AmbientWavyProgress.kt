package com.lilybloom.music.lockscreen

import android.animation.ValueAnimator
import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Path
import android.view.MotionEvent
import android.view.View
import android.view.animation.LinearInterpolator
import android.widget.ProgressBar
import com.lilybloom.music.ui.player.SliderGeometry

/** The ambient progress bar. */
internal class AmbientWavyProgress(context: Context) :
    ProgressBar(context, null, android.R.attr.progressBarStyleHorizontal) {

    /** Draw the wave instead of the progress drawable. */
    var wavyEnabled: Boolean = false
        set(value) {
            if (field == value) return
            field = value
            updateAnimator()
            invalidate()
        }

    /** Playing with extras allowed; the caller folds saver mode in. */
    var waveActive: Boolean = false
        set(value) {
            if (field == value) return
            field = value
            updateAnimator()
        }

    var activeColorArgb: Int = Color.WHITE
        set(value) {
            field = value
            invalidate()
        }

    var inactiveColorArgb: Int = 0x52FFFFFF
        set(value) {
            field = value
            invalidate()
        }

    /** Called with the 0..1 fraction when a scrub is released. */
    var onSeekFraction: ((Float) -> Unit)? = null

    /** A finger is dragging the bar; the tick must not overwrite it. */
    var scrubbing: Boolean = false
        private set

    /** Wave stroke in dp, following the style's progress thickness. */
    var strokeDp: Float = 3.2f
        set(value) {
            field = value
            invalidate()
        }

    /** Full amplitude while playing, eased down while held still. */
    var amplitudeScale: Float = 1f
        set(value) {
            if (field == value) return
            field = value
            invalidate()
        }

    private var phase: Float = 0f
    private var animator: ValueAnimator? = null
    private val wavePath = Path()
    private val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeCap = Paint.Cap.ROUND
    }

    override fun onDraw(canvas: Canvas) {
        if (!wavyEnabled) {
            super.onDraw(canvas)
            return
        }
        val density = resources.displayMetrics.density
        val stroke = strokeDp * density
        val centreY = height / 2f
        val startX = paddingLeft + stroke / 2f
        val endX = width - paddingRight - stroke / 2f
        if (endX <= startX) return
        val fraction = if (max > 0) {
            (progress.toFloat() / max).coerceIn(0f, 1f)
        } else {
            0f
        }
        val playedEnd = startX + (endX - startX) * fraction
        paint.strokeWidth = stroke
        if (playedEnd < endX) {
            paint.color = inactiveColorArgb
            canvas.drawLine(
                maxOf(startX, playedEnd), centreY, endX, centreY, paint,
            )
        }
        if (fraction > 0f) {
            drawWave(canvas, density, centreY, startX, playedEnd)
        }
        val divider = SliderGeometry.wavyDivider(
            fillEnd = playedEnd,
            width = width.toFloat(),
            height = height.toFloat(),
            dividerWidth = SliderGeometry.WAVY_DIVIDER_WIDTH_DP * density,
            maxDividerHeight = SliderGeometry.WAVY_DIVIDER_MAX_HEIGHT_DP * density,
        )
        paint.style = Paint.Style.FILL
        paint.color = activeColorArgb
        canvas.drawRoundRect(
            android.graphics.RectF(
                divider.left, divider.top,
                divider.left + divider.width,
                divider.top + divider.height,
            ),
            divider.cornerRadius, divider.cornerRadius, paint,
        )
        paint.style = Paint.Style.STROKE
    }

    private fun drawWave(
        canvas: Canvas,
        density: Float,
        centreY: Float,
        startX: Float,
        playedEnd: Float,
    ) {
        val wavelength = WAVE_LENGTH_DP * density
        val amplitude = WAVE_AMPLITUDE_DP * density * amplitudeScale
        wavePath.reset()
        var x = startX
        wavePath.moveTo(
            x,
            centreY + AmbientStyleRender.waveOffsetY(
                x - startX, wavelength, amplitude, phase,
            ),
        )
        while (x < playedEnd) {
            x = (x + WAVE_STEP_PX).coerceAtMost(playedEnd)
            wavePath.lineTo(
                x,
                centreY + AmbientStyleRender.waveOffsetY(
                    x - startX, wavelength, amplitude, phase,
                ),
            )
        }
        paint.color = activeColorArgb
        canvas.drawPath(wavePath, paint)
    }

    override fun onTouchEvent(event: MotionEvent): Boolean {
        if (onSeekFraction == null || max <= 0) return super.onTouchEvent(event)
        val fraction = ((event.x - paddingLeft) /
            (width - paddingLeft - paddingRight).coerceAtLeast(1))
            .coerceIn(0f, 1f)
        when (event.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                scrubbing = true
                parent?.requestDisallowInterceptTouchEvent(true)
                progress = (fraction * max).toInt()
                return true
            }
            MotionEvent.ACTION_MOVE -> {
                if (!scrubbing) return false
                progress = (fraction * max).toInt()
                return true
            }
            MotionEvent.ACTION_UP -> {
                if (!scrubbing) return false
                scrubbing = false
                progress = (fraction * max).toInt()
                onSeekFraction?.invoke(fraction)
                performClick()
                return true
            }
            MotionEvent.ACTION_CANCEL -> {
                scrubbing = false
                return true
            }
        }
        return super.onTouchEvent(event)
    }

    override fun performClick(): Boolean {
        super.performClick()
        return true
    }

    override fun onVisibilityChanged(changedView: View, visibility: Int) {
        super.onVisibilityChanged(changedView, visibility)
        updateAnimator()
    }

    override fun onWindowVisibilityChanged(visibility: Int) {
        super.onWindowVisibilityChanged(visibility)
        updateAnimator()
    }

    override fun onAttachedToWindow() {
        super.onAttachedToWindow()
        updateAnimator()
    }

    override fun onDetachedFromWindow() {
        stopAnimator()
        super.onDetachedFromWindow()
    }

    private fun updateAnimator() {
        val wanted = wavyEnabled && waveActive && isShown &&
            windowVisibility == View.VISIBLE
        if (!wanted) {
            stopAnimator()
            return
        }
        if (animator?.isRunning == true) return
        animator?.cancel()
        animator = ValueAnimator.ofFloat(
            phase, phase + 2f * kotlin.math.PI.toFloat(),
        ).apply {
            duration = WAVE_PERIOD_MS
            repeatCount = ValueAnimator.INFINITE
            interpolator = LinearInterpolator()
            addUpdateListener { running ->
                phase = (running.animatedValue as Float) %
                    (2f * kotlin.math.PI.toFloat())
                invalidate()
            }
            start()
        }
    }

    private fun stopAnimator() {
        animator?.cancel()
        animator = null
    }

    private companion object {
        const val WAVE_PERIOD_MS = 1_600L
        const val WAVE_LENGTH_DP = 34f
        const val WAVE_AMPLITUDE_DP = 2.4f
        const val WAVE_STEP_PX = 6f
    }
}
