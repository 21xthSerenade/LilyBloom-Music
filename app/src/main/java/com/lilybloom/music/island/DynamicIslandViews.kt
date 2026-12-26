package com.lilybloom.music.island

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RectF
import android.view.View
import android.animation.ValueAnimator
import com.lilybloom.music.ui.components.drawLiquidGlassSliderViewThumb
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.sin

/** A decoded cover with its waveform colour and aurora palette. */
internal data class CachedCover(
    val bitmap: Bitmap,
    val color: Int,
    val palette: List<Int>,
)

/** The capsule's waveform: five bars breathing while music plays. */
internal class WaveformView(context: Context) : View(context) {

    var style: IslandWaveformStyle = IslandWaveformStyle.BARS
        set(value) {
            if (field != value) {
                field = value
                invalidate()
            }
        }

    var barColor: Int = Color.WHITE
        set(value) {
            if (field != value) {
                field = value
                invalidate()
            }
        }

    var playing: Boolean = false
        set(value) {
            if (field != value) {
                field = value
                invalidate()
            }
        }

    private val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.FILL
    }
    private val startedAt = System.currentTimeMillis()

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        paint.color = barColor
        val centreY = height / 2f
        val elapsed = (System.currentTimeMillis() - startedAt) / 1000.0
        fun level(index: Int): Double = if (playing) {
            0.35 + 0.65 * abs(sin(elapsed * 4.2 + index * 1.35))
        } else {
            0.22
        }
        when (style) {
            IslandWaveformStyle.BARS -> {
                val bars = 5
                val barWidth = width / (bars * 2f - 1f)
                for (index in 0 until bars) {
                    val halfHeight = (height / 2f * level(index)).toFloat()
                        .coerceAtLeast(barWidth / 2f)
                    val left = index * barWidth * 2f
                    canvas.drawRoundRect(
                        RectF(left, centreY - halfHeight, left + barWidth, centreY + halfHeight),
                        barWidth / 2f,
                        barWidth / 2f,
                        paint,
                    )
                }
            }
            IslandWaveformStyle.DOTS -> {
                val dots = 5
                val step = width / dots.toFloat()
                for (index in 0 until dots) {
                    val radius = (step * 0.16f + step * 0.20f * level(index)).toFloat()
                    canvas.drawCircle(step * index + step / 2f, centreY, radius, paint)
                }
            }
            IslandWaveformStyle.WAVE -> {
                paint.style = Paint.Style.STROKE
                paint.strokeWidth = height * 0.14f
                paint.strokeCap = Paint.Cap.ROUND
                val path = android.graphics.Path()
                val amplitude = if (playing) height * 0.36f else height * 0.08f
                val steps = 48
                for (i in 0..steps) {
                    val x = width * i / steps.toFloat()
                    val y = centreY + sin(elapsed * 6.0 + i * 0.55).toFloat() * amplitude
                    if (i == 0) path.moveTo(x, y) else path.lineTo(x, y)
                }
                canvas.drawPath(path, paint)
                paint.style = Paint.Style.FILL
            }
            IslandWaveformStyle.LINE -> {
                val lineHeight = height * 0.16f
                val filled = if (playing) {
                    0.55f + 0.45f * abs(sin(elapsed * 2.4)).toFloat()
                } else {
                    0.35f
                }
                paint.alpha = 70
                canvas.drawRoundRect(
                    RectF(0f, centreY - lineHeight / 2f, width.toFloat(), centreY + lineHeight / 2f),
                    lineHeight / 2f, lineHeight / 2f, paint,
                )
                paint.alpha = 255
                canvas.drawRoundRect(
                    RectF(
                        0f, centreY - lineHeight / 2f,
                        width * filled, centreY + lineHeight / 2f,
                    ),
                    lineHeight / 2f, lineHeight / 2f, paint,
                )
            }
        }
        if (playing && isShown) postInvalidateDelayed(33L)
    }
}

/** The open card's seek bar: a slim track, the played portion in the cover's colour. */
internal class SeekView(context: Context) : View(context) {

    var style: IslandProgressStyle = IslandProgressStyle.THIN
        set(value) {
            if (field != value) {
                field = value
                invalidate()
            }
        }

    var fraction: Float = 0f
        set(value) {
            val clamped = value.coerceIn(0f, 1f)
            if (field != clamped) {
                field = clamped
                invalidate()
            }
        }

    var trackColor: Int = Color.GRAY
        set(value) {
            field = value
            invalidate()
        }

    var progressColor: Int = Color.WHITE
        set(value) {
            field = value
            invalidate()
        }

    /** The wave travels while playing and rests flatter paused. */
    var playing: Boolean = false
        set(value) {
            if (field != value) {
                field = value
                invalidate()
            }
        }

    var glassEnabled: Boolean = false
        set(value) {
            if (field != value) {
                field = value
                invalidate()
            }
        }

    var scrubbing: Boolean = false
        set(value) {
            if (field == value) return
            field = value
            pressAnimator?.cancel()
            pressAnimator = ValueAnimator.ofFloat(pressAmount, if (value) 1f else 0f).apply {
                duration = 180L
                addUpdateListener {
                    pressAmount = it.animatedValue as Float
                    invalidate()
                }
                start()
            }
        }

    private var pressAmount = 0f
    private var pressAnimator: ValueAnimator? = null

    private val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.FILL
    }

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        val density = resources.displayMetrics.density
        val centreY = height / 2f
        when (style) {
            IslandProgressStyle.THIN, IslandProgressStyle.THICK -> {
                val stroke = (if (style == IslandProgressStyle.THICK) 4f else 3f) * density
                val thumbWidth = 3.5f * density
                val thumbHeight = minOf(height.toFloat(), 16f * density)
                val left = thumbWidth / 2f
                val right = width - thumbWidth / 2f
                val thumbX = left + (right - left) * fraction
                paint.style = Paint.Style.STROKE
                paint.strokeCap = Paint.Cap.ROUND
                paint.strokeWidth = stroke
                paint.color = trackColor
                if (thumbX < right) {
                    canvas.drawLine(thumbX, centreY, right, centreY, paint)
                }
                if (thumbX > left) {
                    val amplitude = 2.4f * density * if (playing) 1f else 0.45f
                    val wavelength = 34f * density
                    val phase = if (playing) {
                        (android.os.SystemClock.uptimeMillis() % 1600L) /
                            1600f * 2f * PI.toFloat()
                    } else {
                        0f
                    }
                    val path = Path()
                    var x = left
                    path.moveTo(
                        x,
                        centreY + amplitude *
                            sin((x / wavelength) * 2f * PI.toFloat() - phase),
                    )
                    while (x < thumbX) {
                        x = (x + 4f * density).coerceAtMost(thumbX)
                        path.lineTo(
                            x,
                            centreY + amplitude *
                                sin((x / wavelength) * 2f * PI.toFloat() - phase),
                        )
                    }
                    paint.color = progressColor
                    canvas.drawPath(path, paint)
                }
                paint.style = Paint.Style.FILL
                paint.color = progressColor
                canvas.drawRoundRect(
                    RectF(
                        thumbX - thumbWidth / 2f,
                        centreY - thumbHeight / 2f,
                        thumbX + thumbWidth / 2f,
                        centreY + thumbHeight / 2f,
                    ),
                    thumbWidth / 2f,
                    thumbWidth / 2f,
                    paint,
                )
                if (pressAmount > 0.01f) {
                    drawLiquidGlassSliderViewThumb(
                        canvas, paint, thumbX, centreY,
                        (7f + 3f * pressAmount) * density, progressColor,
                        glassEnabled, pressAmount, density,
                    )
                }
            }
            IslandProgressStyle.DOTS -> {
                val dots = 24
                val step = width / dots.toFloat()
                val radius = minOf(step * 0.28f, 3.5f * density)
                for (index in 0 until dots) {
                    paint.color = if ((index + 0.5f) / dots <= fraction) {
                        progressColor
                    } else {
                        trackColor
                    }
                    canvas.drawCircle(step * index + step / 2f, centreY, radius, paint)
                }
            }
            IslandProgressStyle.SEGMENTED -> {
                val segments = 12
                val gap = 3f * density
                val segmentWidth = (width - gap * (segments - 1)) / segments
                val segmentHeight = 6f * density
                for (index in 0 until segments) {
                    val left = index * (segmentWidth + gap)
                    paint.color = trackColor
                    canvas.drawRoundRect(
                        RectF(
                            left, centreY - segmentHeight / 2f,
                            left + segmentWidth, centreY + segmentHeight / 2f,
                        ),
                        segmentHeight / 2f, segmentHeight / 2f, paint,
                    )
                    val segmentStart = index.toFloat() / segments
                    val segmentFill = ((fraction - segmentStart) * segments)
                        .coerceIn(0f, 1f)
                    if (segmentFill > 0f) {
                        paint.color = progressColor
                        canvas.drawRoundRect(
                            RectF(
                                left, centreY - segmentHeight / 2f,
                                left + segmentWidth * segmentFill,
                                centreY + segmentHeight / 2f,
                            ),
                            segmentHeight / 2f, segmentHeight / 2f, paint,
                        )
                    }
                }
            }
        }
    }
}
