package com.lilybloom.music.island

import android.graphics.Canvas
import android.graphics.Color
import android.graphics.LinearGradient
import android.graphics.Matrix
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RadialGradient
import android.graphics.PixelFormat
import android.graphics.RectF
import android.graphics.Shader
import android.graphics.drawable.Drawable
import android.graphics.drawable.GradientDrawable
import androidx.core.graphics.ColorUtils
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.roundToInt
import kotlin.math.sin


internal enum class IslandGlassFinishing(
    val rimAlpha: Float,
    val haloAlpha: Float,
    val sheenAlpha: Float,
) {
    MATTE(0.35f, 0f, 0f),
    GLOSS(1f, 0.16f, 1f),
    AURORA(0.82f, 0.10f, 0.72f),
}

internal fun islandGlassFinishing(glassFraction: Float, gradientIntensity: Float): IslandGlassFinishing =
    when {
        glassFraction <= 0.01f -> IslandGlassFinishing.MATTE
        gradientIntensity > 0.01f -> IslandGlassFinishing.AURORA
        else -> IslandGlassFinishing.GLOSS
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

        val finishing = islandGlassFinishing(glass, gradientIntensity)
        if (glass > 0.01f && finishing.haloAlpha > 0f) {
            paint.reset()
            paint.isAntiAlias = true
            paint.style = Paint.Style.STROKE
            paint.strokeWidth = 2.4f * density
            val lightFill = ColorUtils.calculateLuminance(fillColor) > 0.55
            paint.color = if (lightFill) {
                Color.argb(
                    (255f * finishing.haloAlpha * glass * drawableAlpha / 255f).roundToInt(),
                    0, 0, 0,
                )
            } else {
                Color.argb(
                    (255f * finishing.haloAlpha * glass * drawableAlpha / 255f).roundToInt(),
                    255, 255, 255,
                )
            }
            val haloInset = paint.strokeWidth / 2f
            insetRect.set(
                rect.left + haloInset, rect.top + haloInset,
                rect.right - haloInset, rect.bottom - haloInset,
            )
            path.reset()
            path.addRoundRect(insetRect, insetRadii(haloInset), Path.Direction.CW)
            canvas.drawPath(path, paint)
            path.reset()
            path.addRoundRect(rect, cornerRadii, Path.Direction.CW)
        }

        if (glass > 0.01f) {
            paint.reset()
            paint.isAntiAlias = true
            paint.style = Paint.Style.FILL
            paint.alpha = (fillAlpha * glass * finishing.sheenAlpha * drawableAlpha / 255f).roundToInt()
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
