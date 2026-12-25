package com.lilybloom.music.island

import android.animation.ValueAnimator
import android.app.Activity
import android.app.Application
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.res.Configuration
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.LinearGradient
import android.graphics.Matrix
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RadialGradient
import android.graphics.PixelFormat
import android.graphics.Rect
import android.graphics.RectF
import android.graphics.RenderEffect
import android.graphics.Shader
import android.graphics.Typeface
import android.graphics.drawable.Drawable
import android.graphics.drawable.GradientDrawable
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.provider.Settings
import android.text.Layout
import android.text.Spannable
import android.text.SpannableString
import android.text.StaticLayout
import android.text.TextPaint
import android.text.TextUtils
import android.text.style.ForegroundColorSpan
import android.text.style.StyleSpan
import android.util.TypedValue
import android.view.Choreographer
import android.view.Gravity
import android.view.MotionEvent
import android.view.VelocityTracker
import android.view.View
import android.view.ViewConfiguration
import android.view.ViewGroup
import android.view.WindowInsets
import android.view.WindowManager
import android.view.animation.LinearInterpolator
import android.widget.FrameLayout
import android.widget.ImageButton
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextView
import androidx.core.content.ContextCompat
import androidx.core.content.res.ResourcesCompat
import androidx.core.graphics.ColorUtils
import androidx.media3.common.Player
import androidx.media3.session.MediaController
import androidx.media3.session.SessionToken
import coil3.SingletonImageLoader
import coil3.request.ImageRequest
import coil3.request.SuccessResult
import coil3.request.allowHardware
import coil3.toBitmap
import com.lilybloom.music.MainActivity
import com.lilybloom.music.R
import com.lilybloom.music.data.ArtworkPrefetch
import com.lilybloom.music.data.lyrics.lyricActiveLineIndex
import com.lilybloom.music.data.lyrics.lyricWordPositionMs
import com.lilybloom.music.data.lyrics.lyricSweepPositionMs
import com.lilybloom.music.data.lyrics.EmbeddedLyrics
import com.lilybloom.music.data.lyrics.LyricLine
import com.lilybloom.music.data.lyrics.LyricsRepository
import com.lilybloom.music.data.model.Song
import com.lilybloom.music.data.model.artworkAt
import com.lilybloom.music.data.model.durationMillis
import com.lilybloom.music.data.settings.AppSettings
import com.lilybloom.music.data.settings.ThemeMode
import com.lilybloom.music.floating.FloatingGuideRequest
import com.lilybloom.music.floating.FloatingLyricsController
import com.lilybloom.music.floating.FloatingToggleResult
import com.lilybloom.music.playback.PlaybackService
import com.lilybloom.music.playback.toSong
import com.lilybloom.music.widget.MediaWidgetSnapshot
import kotlinx.coroutines.CoroutineExceptionHandler
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.roundToInt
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

/** The island's surface. */
internal class IslandBackgroundDrawable : Drawable() {

    var fillColor: Int = Color.BLACK
        set(value) {
            if (field != value) {
                field = value
                invalidateSelf()
            }
        }

    /** Corner radii in px, eight values as GradientDrawable takes. */
    var cornerRadii: FloatArray = FloatArray(8)
        set(value) {
            if (field.contentEquals(value)) return
            field = value.copyOf()
            invalidateSelf()
        }

    /** 0 is the solid surface, 1 is full liquid glass. */
    var glassFraction: Float = 0f
        set(value) {
            val clamped = value.coerceIn(0f, 1f)
            if (field != clamped) {
                field = clamped
                invalidateSelf()
            }
        }

    /** The expanded card's aurora gradient: colours, strength, direction and morph weight. */
    var gradientColors: IntArray = IntArray(0)
        set(value) {
            if (field === value) return
            if (!field.contentEquals(value)) {
                field = value
                invalidateSelf()
            }
        }

    /** The card's resting size, which the aurora shaders are built at once and mapped from. */
    var auroraReferenceWidthPx: Float = 0f
    var auroraReferenceHeightPx: Float = 0f

    var gradientIntensity: Float = 0f
        set(value) {
            val clamped = value.coerceIn(0f, 1f)
            if (field != clamped) {
                field = clamped
                invalidateSelf()
            }
        }

    var gradientDirection: IslandGradientDirection =
        IslandGradientDirection.DIAGONAL_DOWN
        set(value) {
            if (field != value) {
                field = value
                invalidateSelf()
            }
        }

    var gradientWeight: Float = 0f
        set(value) {
            val clamped = value.coerceIn(0f, 1f)
            if (field != clamped) {
                field = clamped
                invalidateSelf()
            }
        }

    /** The aurora drift, 0 to 1 over one slow turn. */
    var gradientPhase: Float = 0f
        set(value) {
            val wrapped = value - kotlin.math.floor(value)
            if (field != wrapped) {
                field = wrapped
                invalidateSelf()
            }
        }

    /** Alpha of the plain rim on the solid card; glass draws its own. */
    var rimAlpha: Int = 0
        set(value) {
            if (field != value) {
                field = value
                invalidateSelf()
            }
        }

    var density: Float = 1f

    private val paint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val path = Path()
    private val drawRect = RectF()
    private val insetRect = RectF()
    private val insetRadiiArray = FloatArray(8)
    private var drawableAlpha = 255
    private var colorFilterValue: android.graphics.ColorFilter? = null

    private val glassMatrix = Matrix()
    private val glassSheen = LinearGradient(
        0f, 0f, 1f, 1f,
        intArrayOf(
            Color.argb(72, 255, 255, 255),
            Color.argb(26, 255, 255, 255),
            Color.TRANSPARENT,
            Color.argb(30, 0, 0, 0),
        ),
        floatArrayOf(0f, 0.35f, 0.62f, 1f),
        Shader.TileMode.CLAMP,
    )
    private val glassBand = LinearGradient(
        0f, 0f, 0f, 0.45f,
        Color.argb(56, 255, 255, 255),
        Color.TRANSPARENT,
        Shader.TileMode.CLAMP,
    )
    private val glassRim = LinearGradient(
        0f, 0f, 0f, 1f,
        intArrayOf(
            Color.argb(216, 255, 255, 255),
            Color.argb(84, 255, 255, 255),
            Color.argb(140, 255, 255, 255),
        ),
        floatArrayOf(0f, 0.55f, 1f),
        Shader.TileMode.CLAMP,
    )
    private val glassInner = LinearGradient(
        0f, 0f, 0f, 1f,
        intArrayOf(
            Color.argb(64, 255, 255, 255),
            Color.TRANSPARENT,
            Color.argb(48, 255, 255, 255),
        ),
        floatArrayOf(0f, 0.5f, 1f),
        Shader.TileMode.CLAMP,
    )

    override fun draw(canvas: Canvas) {
        val bounds = bounds
        if (bounds.isEmpty) return
        drawRect.set(bounds)
        val rect = drawRect
        val glass = glassFraction

        val fillAlpha = maxOf(
            Color.alpha(fillColor),
            (GLASS_TINT_FLOOR * glass).roundToInt(),
        )
        paint.reset()
        paint.isAntiAlias = true
        paint.style = Paint.Style.FILL
        paint.color = ColorUtils.setAlphaComponent(fillColor, fillAlpha)
        paint.alpha = (paint.alpha * drawableAlpha / 255f).roundToInt()
        paint.colorFilter = colorFilterValue
        path.reset()
        path.addRoundRect(rect, cornerRadii, Path.Direction.CW)
        canvas.drawPath(path, paint)

        drawAurora(canvas, rect, path)

        if (glass > 0.01f) {
            paint.alpha = (fillAlpha * glass * drawableAlpha / 255f).roundToInt()
            glassMatrix.setScale(rect.width(), rect.height())
            glassMatrix.postTranslate(rect.left, rect.top)
            glassSheen.setLocalMatrix(glassMatrix)
            paint.shader = glassSheen
            canvas.drawPath(path, paint)
            paint.shader = null

            val bandHeight = rect.height() * 0.45f
            glassBand.setLocalMatrix(glassMatrix)
            paint.shader = glassBand
            canvas.save()
            canvas.clipPath(path)
            canvas.drawRect(rect.left, rect.top, rect.right, rect.top + bandHeight, paint)
            canvas.restore()
            paint.shader = null

            paint.style = Paint.Style.STROKE
            paint.strokeWidth = 1.2f * density
            glassRim.setLocalMatrix(glassMatrix)
            paint.shader = glassRim
            val rimInset = paint.strokeWidth / 2f
            insetRect.set(
                rect.left + rimInset, rect.top + rimInset,
                rect.right - rimInset, rect.bottom - rimInset,
            )
            path.reset()
            path.addRoundRect(insetRect, insetRadii(rimInset), Path.Direction.CW)
            canvas.drawPath(path, paint)

            paint.strokeWidth = 1f * density
            glassInner.setLocalMatrix(glassMatrix)
            paint.shader = glassInner
            val innerInset = 2.2f * density
            insetRect.set(
                rect.left + innerInset, rect.top + innerInset,
                rect.right - innerInset, rect.bottom - innerInset,
            )
            path.reset()
            path.addRoundRect(insetRect, insetRadii(innerInset), Path.Direction.CW)
            canvas.drawPath(path, paint)
            paint.shader = null
        } else if (rimAlpha > 0) {
            paint.style = Paint.Style.STROKE
            paint.strokeWidth = 1f * density
            paint.color = Color.argb(rimAlpha, 255, 255, 255)
            val rimInset = paint.strokeWidth / 2f
            insetRect.set(
                rect.left + rimInset, rect.top + rimInset,
                rect.right - rimInset, rect.bottom - rimInset,
            )
            path.reset()
            path.addRoundRect(insetRect, insetRadii(rimInset), Path.Direction.CW)
            canvas.drawPath(path, paint)
        }
        paint.reset()
    }

    private val auroraPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.FILL
    }
    private val auroraMatrix = Matrix()
    private var auroraKey: Long = Long.MIN_VALUE
    private var auroraWash: LinearGradient? = null
    private var auroraBlobs: Array<RadialGradient?> = arrayOfNulls(AURORA_BLOBS.size / 3)
    private var auroraBlobCentres = FloatArray(AURORA_BLOBS.size)

    /** The Home aurora on the card: a soft linear wash along the chosen direction and large. */
    private fun drawAurora(canvas: Canvas, rect: RectF, clip: Path) {
        val strength = gradientIntensity * gradientWeight
        if (strength <= 0.01f || gradientColors.isEmpty()) return
        val referenceWidth = auroraReferenceWidthPx.takeIf { it > 0f }
            ?: rect.width()
        val referenceHeight = auroraReferenceHeightPx.takeIf { it > 0f }
            ?: rect.height()
        ensureAuroraShaders(referenceWidth, referenceHeight)
        val wash = auroraWash ?: return
        val scaleX = rect.width() / referenceWidth
        val scaleY = rect.height() / referenceHeight
        canvas.save()
        canvas.clipPath(clip)
        val turn = gradientPhase * 2f * PI.toFloat()
        auroraMatrix.setTranslate(
            sin(turn) * 0.16f * referenceWidth,
            cos(turn) * 0.10f * referenceHeight,
        )
        auroraMatrix.postScale(scaleX, scaleY)
        auroraMatrix.postTranslate(rect.left, rect.top)
        wash.setLocalMatrix(auroraMatrix)
        auroraPaint.shader = wash
        auroraPaint.alpha = (strength * drawableAlpha).roundToInt()
            .coerceIn(0, 255)
        canvas.drawRect(rect, auroraPaint)
        var index = 0
        var blob = 0
        while (index < AURORA_BLOBS.size) {
            val shader = auroraBlobs[blob]
            if (shader != null) {
                val phase = turn + blob * 1.7f
                val dx = sin(phase) * 0.14f * referenceWidth
                val dy = cos(phase) * 0.11f * referenceHeight
                auroraMatrix.setTranslate(dx, dy)
                auroraMatrix.postScale(scaleX, scaleY)
                auroraMatrix.postTranslate(rect.left, rect.top)
                shader.setLocalMatrix(auroraMatrix)
                auroraPaint.shader = shader
                auroraPaint.alpha = ((205f + 50f * sin(phase + 0.9f)) *
                    strength * drawableAlpha / 255f)
                    .roundToInt().coerceIn(0, 255)
                val radius = AURORA_BLOBS[index + 2] *
                    minOf(referenceWidth, referenceHeight) *
                    maxOf(scaleX, scaleY)
                canvas.drawCircle(
                    rect.left + (auroraBlobCentres[index] + dx) * scaleX,
                    rect.top + (auroraBlobCentres[index + 1] + dy) * scaleY,
                    radius,
                    auroraPaint,
                )
            }
            index += 3
            blob++
        }
        auroraPaint.shader = null
        auroraPaint.alpha = 255
        canvas.restore()
    }

    /** Builds the cached shaders at the card's resting size when the colours. */
    private fun ensureAuroraShaders(referenceWidth: Float, referenceHeight: Float) {
        var key = referenceWidth.roundToInt().toLong() * 1_000_003L +
            referenceHeight.roundToInt()
        key = key * 31 + gradientDirection.ordinal
        for (color in gradientColors) key = key * 31 + color
        if (key == auroraKey && auroraWash != null) return
        auroraKey = key
        val (startX, startY, endX, endY) = when (gradientDirection) {
            IslandGradientDirection.DIAGONAL_DOWN ->
                floatArrayOf(0f, 0f, referenceWidth, referenceHeight)
            IslandGradientDirection.DIAGONAL_UP ->
                floatArrayOf(0f, referenceHeight, referenceWidth, 0f)
            IslandGradientDirection.HORIZONTAL ->
                floatArrayOf(0f, referenceHeight / 2f, referenceWidth, referenceHeight / 2f)
            IslandGradientDirection.VERTICAL ->
                floatArrayOf(referenceWidth / 2f, 0f, referenceWidth / 2f, referenceHeight)
        }
        auroraWash = LinearGradient(
            startX, startY, endX, endY,
            intArrayOf(
                ColorUtils.setAlphaComponent(gradientColors.first(), 96),
                Color.TRANSPARENT,
                ColorUtils.setAlphaComponent(gradientColors.last(), 96),
            ),
            floatArrayOf(0f, 0.55f, 1f),
            Shader.TileMode.CLAMP,
        )
        val minDimension = minOf(referenceWidth, referenceHeight)
        var index = 0
        var blob = 0
        while (index < AURORA_BLOBS.size) {
            var fx = AURORA_BLOBS[index]
            var fy = AURORA_BLOBS[index + 1]
            when (gradientDirection) {
                IslandGradientDirection.DIAGONAL_DOWN -> Unit
                IslandGradientDirection.DIAGONAL_UP -> fy = 1f - fy
                IslandGradientDirection.HORIZONTAL -> fx = 1f - fx
                IslandGradientDirection.VERTICAL -> {
                    fx = 1f - fx
                    fy = 1f - fy
                }
            }
            val centerX = fx * referenceWidth
            val centerY = fy * referenceHeight
            auroraBlobCentres[index] = centerX
            auroraBlobCentres[index + 1] = centerY
            auroraBlobCentres[index + 2] = AURORA_BLOBS[index + 2]
            val radius = AURORA_BLOBS[index + 2] * minDimension
            val color = gradientColors[blob % gradientColors.size]
            auroraBlobs[blob] = RadialGradient(
                centerX, centerY, radius,
                ColorUtils.setAlphaComponent(color, 176),
                Color.TRANSPARENT,
                Shader.TileMode.CLAMP,
            )
            index += 3
            blob++
        }
    }

    private fun insetRadii(inset: Float): FloatArray {
        for (index in 0 until 8) {
            insetRadiiArray[index] =
                (cornerRadii.getOrElse(index) { 0f } - inset).coerceAtLeast(0f)
        }
        return insetRadiiArray
    }

    override fun setAlpha(alpha: Int) {
        drawableAlpha = alpha.coerceIn(0, 255)
        invalidateSelf()
    }

    override fun setColorFilter(colorFilter: android.graphics.ColorFilter?) {
        colorFilterValue = colorFilter
        invalidateSelf()
    }

    @Deprecated("Deprecated in Java")
    override fun getOpacity(): Int = PixelFormat.TRANSLUCENT

    private companion object {
        /** Fill alpha floor at full glass, matching the palette tint. */
        const val GLASS_TINT_FLOOR = 0xDB

        /** Aurora blob anchors: x, y, radius as fractions, as on Home. */
        val AURORA_BLOBS = floatArrayOf(
            -0.08f, 0.04f, 0.62f,
            1.06f, 0.22f, 0.58f,
            0.96f, 0.86f, 0.66f,
            0.02f, 0.94f, 0.54f,
            0.52f, -0.14f, 0.48f,
        )
    }
}
