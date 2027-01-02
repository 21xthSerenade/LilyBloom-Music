package com.lilybloom.music.ui.poster

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.ColorMatrix
import android.graphics.ColorMatrixColorFilter
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.RectF
import android.graphics.Shader
import androidx.core.graphics.ColorUtils
import kotlin.math.roundToInt


/** The lead sleeve across the whole frame, centre cropped: blurred smooth. */
internal fun PosterRenderer.drawArtworkBackground(canvas: Canvas, w: Float, h: Float) {
    val lead = scene.songs.firstNotNullOfOrNull { artwork[it.videoId] }
    if (lead == null) {
        canvas.drawColor(dim(palette[0], 0.55f))
        return
    }
    val background = scene.design.background
    val amount = quantisedBlur(scene.design.backgroundBlur)
    val blurredGround = background == PosterBackground.BLURRED_ARTWORK
    val source: Bitmap
    val filter: ColorMatrixColorFilter?
    if (blurredGround || amount > 0.01f) {
        val smallSide = if (blurredGround) {
            (44f - amount * 34f).roundToInt().coerceAtLeast(10)
        } else {
            (180f - amount * 170f).roundToInt().coerceAtLeast(10)
        }
        source = blurredArtworkBitmap(lead, w, h, smallSide)
        filter = when {
            background == PosterBackground.MONO_ARTWORK ->
                ColorMatrixColorFilter(ColorMatrix().apply { setSaturation(0f) })
            else -> ColorMatrixColorFilter(
                ColorMatrix().apply { setSaturation(1.18f) },
            )
        }
    } else {
        source = lead
        filter = if (background == PosterBackground.MONO_ARTWORK) {
            ColorMatrixColorFilter(ColorMatrix().apply { setSaturation(0f) })
        } else {
            null
        }
    }
    drawCover(canvas, source, w, h, colorFilter = filter)
    canvas.drawColor(if (blurredGround) 0x66000000 else 0x40000000)
    val foot = Paint().apply {
        shader = LinearGradient(
            0f, h * 0.62f, 0f, h,
            intArrayOf(0x00000000, 0x59000000),
            floatArrayOf(0f, 1f),
            Shader.TileMode.CLAMP,
        )
    }
    canvas.drawRect(0f, h * 0.62f, w, h, foot)
}

/** [lead] centre cropped to the frame and blurred smooth. */
internal fun PosterRenderer.blurredArtworkBitmap(lead: Bitmap, w: Float, h: Float, smallSide: Int): Bitmap {
    val scale = minOf(1f, 960f / maxOf(w, h))
    val outW = (w * scale).roundToInt().coerceAtLeast(1)
    val outH = (h * scale).roundToInt().coerceAtLeast(1)
    val cached = blurredArtwork
    if (cached != null && blurredArtworkFor === lead &&
        blurredArtworkSmallSide == smallSide &&
        blurredArtworkOutW == outW && blurredArtworkOutH == outH
    ) {
        return cached
    }
    val frameAspect = w / h
    val aspectStep = (frameAspect * 100f).roundToInt()
    val heldCrop = croppedArtwork
    val cropped = if (heldCrop != null && croppedArtworkFor === lead &&
        croppedArtworkAspect == aspectStep
    ) {
        heldCrop
    } else {
        val leadAspect = lead.width.toFloat() / lead.height.toFloat()
        val fresh = if (leadAspect > frameAspect) {
            val cropW = (lead.height * frameAspect).roundToInt().coerceIn(1, lead.width)
            Bitmap.createBitmap(lead, (lead.width - cropW) / 2, 0, cropW, lead.height)
        } else {
            val cropH = (lead.width / frameAspect).roundToInt().coerceIn(1, lead.height)
            Bitmap.createBitmap(lead, 0, (lead.height - cropH) / 2, lead.width, cropH)
        }
        croppedArtworkFor = lead
        croppedArtworkAspect = aspectStep
        croppedArtwork = fresh
        fresh
    }
    val smallW = smallSide.coerceAtLeast(4)
    val smallH = (smallW * outH.toFloat() / outW).roundToInt().coerceAtLeast(4)
    val result = steppedScale(steppedScale(cropped, smallW, smallH), outW, outH)
    blurredArtwork = result
    blurredArtworkFor = lead
    blurredArtworkSmallSide = smallSide
    blurredArtworkOutW = outW
    blurredArtworkOutH = outH
    return result
}

/** [source] resampled to [targetW] by [targetH] in steps of at most two to one. */
internal fun PosterRenderer.steppedScale(source: Bitmap, targetW: Int, targetH: Int): Bitmap {
    var current = source
    while (true) {
        val nextW = when {
            current.width > targetW * 2 -> current.width / 2
            current.width < targetW / 2 -> current.width * 2
            else -> targetW
        }
        val nextH = when {
            current.height > targetH * 2 -> current.height / 2
            current.height < targetH / 2 -> current.height * 2
            else -> targetH
        }
        if (nextW == current.width && nextH == current.height) return current
        current = Bitmap.createScaledBitmap(
            current, nextW.coerceAtLeast(1), nextH.coerceAtLeast(1), true,
        )
        if (current.width == targetW && current.height == targetH) return current
    }
}

/** The user's dark-to-light choice over whatever background was drawn. */
internal fun PosterRenderer.drawBrightness(canvas: Canvas, w: Float, h: Float) {
    val brightness = scene.design.backgroundBrightness
    if (brightness == 0f) return
    val colour = if (brightness > 0f) {
        ColorUtils.setAlphaComponent(Color.WHITE, (brightness * 140).roundToInt())
    } else {
        ColorUtils.setAlphaComponent(Color.BLACK, (-brightness * 170).roundToInt())
    }
    brightnessPaint.color = colour
    canvas.drawRect(0f, 0f, w, h, brightnessPaint)
}

/** [source] blurred by [amount], cached against the quantised amount so a slider drag. */
internal fun PosterRenderer.blurred(
    source: Bitmap,
    amount: Float,
    splitPhoto: Boolean = false,
): Bitmap {
    val quantised = quantisedBlur(amount)
    if (quantised <= 0.01f) return source
    val cached = if (splitPhoto) blurredSplitPhoto else blurredBackdrop
    val cachedFor = if (splitPhoto) blurredSplitPhotoFor else blurredBackdropFor
    val cachedAmount = if (splitPhoto) {
        blurredSplitPhotoAmount
    } else {
        blurredBackdropAmount
    }
    if (cached != null && cachedFor === source &&
        cachedAmount == quantised
    ) {
        return cached
    }
    val heldCapped = blurCapped
    val capped = if (maxOf(source.width, source.height) <= 1280) {
        source
    } else if (heldCapped != null && blurCappedFor === source) {
        heldCapped
    } else {
        val capScale = 1280f / maxOf(source.width, source.height)
        Bitmap.createScaledBitmap(
            source,
            (source.width * capScale).roundToInt().coerceAtLeast(1),
            (source.height * capScale).roundToInt().coerceAtLeast(1),
            true,
        ).also {
            blurCappedFor = source
            blurCapped = it
        }
    }
    val smallSide = (240f - quantised * 216f).roundToInt().coerceAtLeast(16)
    val downScale = smallSide.toFloat() / maxOf(capped.width, capped.height)
    val smallW = (capped.width * downScale).roundToInt().coerceAtLeast(1)
    val smallH = (capped.height * downScale).roundToInt().coerceAtLeast(1)
    val upScale = minOf(1f, 960f / maxOf(capped.width, capped.height).toFloat())
    val outW = (capped.width * upScale).roundToInt().coerceAtLeast(1)
    val outH = (capped.height * upScale).roundToInt().coerceAtLeast(1)
    val result = steppedScale(steppedScale(capped, smallW, smallH), outW, outH)
    if (splitPhoto) {
        blurredSplitPhoto = result
        blurredSplitPhotoFor = source
        blurredSplitPhotoAmount = quantised
    } else {
        blurredBackdrop = result
        blurredBackdropFor = source
        blurredBackdropAmount = quantised
    }
    return result
}

internal fun PosterRenderer.drawCover(
    canvas: Canvas,
    bitmap: Bitmap,
    w: Float,
    h: Float,
    scale: Float = 1f,
    shiftX: Float = 0f,
    colorFilter: ColorMatrixColorFilter? = null,
) {
    val frame = posterCoverFrame(w, h, bitmap.width, bitmap.height, scale, shiftX)
    drawCoverInto(canvas, bitmap, frame, colorFilter)
}

/** [bitmap] blitted into a cover [frame] of left, top, right, bottom. */
internal fun PosterRenderer.drawCoverInto(
    canvas: Canvas,
    bitmap: Bitmap,
    frame: FloatArray,
    colorFilter: ColorMatrixColorFilter? = null,
) {
    facePaint.colorFilter = colorFilter
    canvas.drawBitmap(
        bitmap, null,
        RectF(frame[0], frame[1], frame[2], frame[3]),
        facePaint,
    )
    facePaint.colorFilter = null
}

/** The rectangle the split photo stands in at [w] by [h]. */
internal fun PosterRenderer.splitPhotoFrame(w: Float, h: Float): FloatArray? {
    val photo = scene.photo ?: return null
    return posterSplitPhotoFrame(
        w, h, photo.width, photo.height,
        scale = splitScaleStep() / 200f,
        offsetX = splitOffsetXStep() / 400f,
        offsetY = splitOffsetYStep() / 400f,
    )
}
