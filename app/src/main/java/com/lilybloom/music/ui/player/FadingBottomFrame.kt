package com.lilybloom.music.ui.player

import android.content.Context
import android.graphics.BlendMode
import android.graphics.Canvas
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.PorterDuff
import android.graphics.PorterDuffXfermode
import android.graphics.RenderEffect
import android.graphics.Shader
import android.os.Build
import android.view.TextureView
import android.widget.FrameLayout
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.unit.IntSize
import androidx.annotation.RequiresApi
import com.lilybloom.music.ui.graphics.FADE_CURVE_STOPS
import com.lilybloom.music.ui.graphics.smootherStep
import kotlin.math.roundToInt


/** The pre-[Build.VERSION_CODES.S] bottom fade. */
/** What the update block last applied to the clip's view. */
internal class AppliedLook {
    private var aspect = Float.NaN
    private var mode: CanvasContentMode? = null
    private var alignTop = false
    private var width = -1
    private var height = -1

    private var fade = Float.NaN
    private var fadeBounds = IntSize(-1, -1)
    private var fadeEnd: Float? = Float.NaN

    fun transformDiffers(
        clipAspect: Float,
        contentMode: CanvasContentMode,
        alignPortraitTop: Boolean,
        viewWidth: Int,
        viewHeight: Int,
    ): Boolean {
        if (clipAspect == aspect && contentMode == mode && alignPortraitTop == alignTop &&
            viewWidth == width && viewHeight == height
        ) return false
        aspect = clipAspect
        mode = contentMode
        alignTop = alignPortraitTop
        width = viewWidth
        height = viewHeight
        return true
    }

    fun fadeDiffers(fraction: Float, bounds: IntSize, endPx: Float?): Boolean {
        if (fraction == fade && bounds == fadeBounds && endPx == fadeEnd) return false
        fade = fraction
        fadeBounds = bounds
        fadeEnd = endPx
        return true
    }
}

internal class FadingBottomFrame(context: Context) : FrameLayout(context) {
    /** See [AppliedLook]. */
    val applied = AppliedLook()
    private var bottomShader: LinearGradient? = null
    var bottomEffect: RenderEffect? = null
        private set
    private var textureOpacity = 0
    private var reveal: LiveAutoMixMask? = null
    private var revealFailed = false
    private var revealProgress = 0f
    private var revealBounds = IntSize.Zero
    private var revealGeneration: Long? = null
    private var outgoingMask: OutgoingStillRevealMask? = null
    private var outgoingMaskFailed = false
    private var stillBounds = IntSize.Zero
    private var stillFraction = 0f
    private var stillShader: LinearGradient? = null
    private var outgoingEffectApplied = false

    @RequiresApi(Build.VERSION_CODES.S)
    fun updateBottomFade(fraction: Float, bounds: IntSize, endPx: Float?) {
        bottomShader = createBottomFade(fraction, bounds, endPx)
        bottomEffect = bottomShader?.let {
            RenderEffect.createBlendModeEffect(
                RenderEffect.createOffsetEffect(0f, 0f),
                RenderEffect.createShaderEffect(it),
                BlendMode.DST_IN,
            )
        }
    }

    @RequiresApi(Build.VERSION_CODES.TIRAMISU)
    fun applyOrganicReveal(
        view: TextureView,
        generation: Long?,
        progress: Float,
        fadeChanged: Boolean,
        outgoingStill: CanvasStillRevealTarget?,
    ): Boolean {
        val bounds = IntSize(view.width, view.height)
        if (generation == null || !view.isHardwareAccelerated || !(progress > 0f && progress < 1f) ||
            bounds.width <= 0 || bounds.height <= 0
        ) {
            restoreBottomEffect(view, fadeChanged)
            return false
        }
        if (outgoingStill != null) {
            if (outgoingMaskFailed || !stillRevealMaskAvailable() || outgoingStill.bounds.width != bounds.width ||
                outgoingStill.bounds.height !in 1..bounds.height
            ) {
                restoreBottomEffect(view, fadeChanged)
                return false
            }
            val stillChanged = stillBounds != outgoingStill.bounds || stillFraction != outgoingStill.bottomFade
            if (stillChanged) {
                stillBounds = outgoingStill.bounds
                stillFraction = outgoingStill.bottomFade
                stillShader = createBottomFade(stillFraction, stillBounds, null)
            }
            val feather = stillShader
            if (feather == null) {
                restoreBottomEffect(view, fadeChanged)
                return false
            }
            if (!fadeChanged && !stillChanged && outgoingEffectApplied &&
                progress == revealProgress && bounds == revealBounds && generation == revealGeneration
            ) return true
            return runCatching {
                val mask = outgoingMask ?: OutgoingStillRevealMask().also { outgoingMask = it }
                view.setRenderEffect(
                    mask.effect(stillBounds.width.toFloat(), stillBounds.height.toFloat(), progress, generation, bottomShader, feather),
                )
                outgoingEffectApplied = true
                revealProgress = progress
                revealBounds = bounds
                revealGeneration = generation
                true
            }.getOrElse {
                outgoingMaskFailed = true
                restoreBottomEffect(view, fadeChanged)
                false
            }
        }
        if (revealFailed) {
            restoreBottomEffect(view, fadeChanged)
            return false
        }
        if (!fadeChanged && !outgoingEffectApplied && progress == revealProgress &&
            bounds == revealBounds && generation == revealGeneration
        ) return true
        return runCatching {
            val mask = reveal ?: LiveAutoMixMask().also { reveal = it }
            view.setRenderEffect(mask.effect(bounds.width.toFloat(), bounds.height.toFloat(), progress, generation, bottomShader))
            outgoingEffectApplied = false
            revealProgress = progress
            revealBounds = bounds
            revealGeneration = generation
            true
        }.getOrElse {
            revealFailed = true
            restoreBottomEffect(view, fadeChanged)
            false
        }
    }

    @RequiresApi(Build.VERSION_CODES.S)
    private fun restoreBottomEffect(view: TextureView, fadeChanged: Boolean) {
        if (revealProgress == 0f && !fadeChanged) return
        view.setRenderEffect(bottomEffect)
        revealProgress = 0f
        outgoingEffectApplied = false
    }

    fun setTextureOpacity(view: TextureView, opacity: Float) {
        val alpha = (opacity.coerceIn(0f, 1f) * 255).roundToInt()
        if (alpha == textureOpacity) return
        textureOpacity = alpha
        view.setLayerPaint(if (alpha == 255) null else Paint().apply { this.alpha = alpha })
    }

    /** Share of the height, from the bottom, over which the child dissolves. */
    var fadeFraction: Float = 0f
        set(value) {
            val clamped = value.coerceIn(0f, 1f)
            if (clamped == field) return
            field = clamped
            gradient = null
            invalidate()
        }
    /** Optional video bottom in this frame's pixels; null retains the historical view bottom. */
    var fadeEndPx: Float? = null
        set(value) {
            if (value == field) return
            field = value
            gradient = null
            invalidate()
        }

    private val maskPaint = Paint().apply {
        xfermode = PorterDuffXfermode(PorterDuff.Mode.DST_IN)
    }
    private var gradient: LinearGradient? = null
    private var gradientHeight = 0

    override fun onSizeChanged(w: Int, h: Int, oldw: Int, oldh: Int) {
        super.onSizeChanged(w, h, oldw, oldh)
        gradient = null
    }

    override fun dispatchDraw(canvas: Canvas) {
        val fade = fadeFraction
        val endY = fadeEndPx?.coerceIn(0f, height.toFloat()) ?: height.toFloat()
        if (fade <= 0.001f || endY <= 0f) {
            super.dispatchDraw(canvas)
            return
        }
        val shader = gradient?.takeIf { gradientHeight == height } ?: LinearGradient(
            0f,
            endY * (1f - fade),
            0f,
            endY,
            IntArray(FADE_CURVE_STOPS + 1) { i ->
                android.graphics.Color.argb(1f - smootherStep(i / FADE_CURVE_STOPS.toFloat()), 0f, 0f, 0f)
            },
            FloatArray(FADE_CURVE_STOPS + 1) { i -> i / FADE_CURVE_STOPS.toFloat() },
            Shader.TileMode.CLAMP,
        ).also {
            gradient = it
            gradientHeight = height
        }
        maskPaint.shader = shader
        val layer = canvas.saveLayer(0f, 0f, width.toFloat(), height.toFloat(), null)
        super.dispatchDraw(canvas)
        canvas.drawRect(0f, 0f, width.toFloat(), height.toFloat(), maskPaint)
        canvas.restoreToCount(layer)
    }
}
