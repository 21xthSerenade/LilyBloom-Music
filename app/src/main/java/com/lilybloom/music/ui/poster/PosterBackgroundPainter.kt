package com.lilybloom.music.ui.poster

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.BitmapShader
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.ColorMatrix
import android.graphics.ColorMatrixColorFilter
import android.graphics.LinearGradient
import android.graphics.Matrix
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RadialGradient
import android.graphics.RectF
import android.graphics.Shader
import android.graphics.Typeface
import androidx.core.graphics.ColorUtils
import com.lilybloom.music.R
import com.lilybloom.music.ui.replay.Fonts
import com.lilybloom.music.ui.replay.ellipsised
import com.lilybloom.music.ui.replay.loadBitmap
import com.lilybloom.music.ui.watermark.WatermarkPosition
import com.lilybloom.music.ui.watermark.watermarkPillOrigin
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.roundToInt
import kotlin.math.sin
import kotlin.random.Random
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import com.lilybloom.music.ui.poster.PosterRenderer.BackgroundKey
import com.lilybloom.music.ui.poster.PosterRenderer.Mode

/** Recomputes the artwork palette only when the lead sleeve or the hue turn actually. */
internal fun PosterRenderer.refreshPalette() {
    val lead = scene.songs.firstNotNullOfOrNull { artwork[it.videoId] }
    val hue = scene.design.hueShift.roundToInt().toFloat()
    if (paletteReady && lead === paletteLead && hue == paletteHue) return
    if (!paletteReady || lead !== paletteLead) {
        basePalette = com.lilybloom.music.ui.replay.paletteOf(lead)
        blurredArtwork = null
        blurredArtworkFor = null
        backgroundCache = null
        backgroundCacheKey = null
    }
    paletteReady = true
    paletteLead = lead
    paletteHue = hue
    palette = basePalette.map { rotateHue(it, hue) }
    val hsl = FloatArray(3)
    ColorUtils.colorToHSL(palette[1], hsl)
    hsl[1] = hsl[1].coerceIn(0.45f, 0.9f)
    hsl[2] = hsl[2].coerceIn(0.62f, 0.78f)
    accent = ColorUtils.HSLToColor(hsl)
}


internal fun PosterRenderer.renderIntoLocked(bitmap: Bitmap, timeSeconds: Float, mode: Mode) {
    activeScene.set(sceneState)
    activeArtwork.set(artworkState)
    try {
        renderFrame(bitmap, timeSeconds, mode)
    } finally {
        activeScene.remove()
        activeArtwork.remove()
    }
}

internal fun PosterRenderer.renderFrame(bitmap: Bitmap, timeSeconds: Float, mode: Mode) {
    refreshPalette()
    val canvas = Canvas(bitmap)
    val w = bitmap.width.toFloat()
    val h = bitmap.height.toFloat()
    if (mode == Mode.OVERLAY) {
        canvas.drawColor(Color.TRANSPARENT, android.graphics.PorterDuff.Mode.CLEAR)
    }
    if (mode != Mode.OVERLAY) drawCachedBackground(canvas, bitmap.width, bitmap.height)
    if (mode == Mode.BACKGROUND) return
    if (mode == Mode.OVERLAY && scene.overlayBrightness) drawBrightness(canvas, w, h)
    if (scene.design.effect == PosterEffect.GLOW) drawGlow(canvas, w, h, timeSeconds)
    val frames = cardFrames(w, h)
    drawCards(canvas, w, h, timeSeconds, frames, frontOfPhoto = false)
    if (scene.splitActive) {
        scene.person?.let { drawSplitSubject(canvas, it, w, h) }
    } else if (scene.personInFront) {
        scene.person?.let { drawPerson(canvas, it, w, h) }
    }
    drawCards(canvas, w, h, timeSeconds, frames, frontOfPhoto = true)
    drawEffect(canvas, w, h, timeSeconds)
    drawWatermark(canvas, w, h)
}

/** The background through its cache: drawn once, blitted every frame. */
internal fun PosterRenderer.drawCachedBackground(canvas: Canvas, width: Int, height: Int) {
    val design = scene.design
    val key = BackgroundKey(
        width, height, design.background, design.customColor, design.customGradient,
        design.customGradientAngle.roundToInt(),
        (quantisedBlur(design.backgroundBlur) * 40f).roundToInt(),
        design.hueShift.roundToInt(), scene.backdrop, paletteLead,
        if (scene.backdropIsOriginalPhoto) {
            (scene.personSize * 100f).roundToInt()
        } else {
            100
        },
        if (scene.backdropIsOriginalPhoto) {
            (scene.personShift * 200f).roundToInt()
        } else {
            0
        },
        scene.splitActive,
        if (scene.splitActive) scene.photo else null,
        if (scene.splitActive) splitScaleStep() else 200,
        if (scene.splitActive) splitOffsetXStep() else 0,
        if (scene.splitActive) splitOffsetYStep() else 0,
        if (scene.splitActive) {
            (scene.design.backgroundBrightness.coerceIn(-1f, 1f) * 100f).roundToInt()
        } else {
            0
        },
    )
    var cached = backgroundCache
    if (cached == null || backgroundCacheKey != key ||
        cached.width != width || cached.height != height
    ) {
        cached = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
        drawBackground(Canvas(cached), width.toFloat(), height.toFloat())
        backgroundCache = cached
        backgroundCacheKey = key
    }
    canvas.drawBitmap(cached, 0f, 0f, null)
    if (!scene.splitActive) {
        drawBrightness(canvas, width.toFloat(), height.toFloat())
    }
}

/** The split photo's transform in the quantised steps the background cache key names. */
internal fun PosterRenderer.splitScaleStep(): Int =
    (scene.splitPhotoScale.coerceIn(SPLIT_PHOTO_MIN_SCALE, SPLIT_PHOTO_MAX_SCALE) * 200f)
        .roundToInt()

internal fun PosterRenderer.splitOffsetXStep(): Int =
    (scene.splitPhotoOffsetX.coerceIn(-SPLIT_PHOTO_MAX_OFFSET, SPLIT_PHOTO_MAX_OFFSET) *
        400f).roundToInt()

internal fun PosterRenderer.splitOffsetYStep(): Int =
    (scene.splitPhotoOffsetY.coerceIn(-SPLIT_PHOTO_MAX_OFFSET, SPLIT_PHOTO_MAX_OFFSET) *
        400f).roundToInt()

/** The blur slider in fortieths. */
internal fun PosterRenderer.quantisedBlur(amount: Float): Float =
    (amount.coerceIn(0f, 1f) * 40f).roundToInt() / 40f

internal fun PosterRenderer.drawBackground(canvas: Canvas, w: Float, h: Float) {
    if (scene.splitActive) {
        drawDesignBackground(canvas, w, h)
        drawBrightness(canvas, w, h)
        val photo = scene.photo ?: return
        val frame = splitPhotoFrame(w, h) ?: return
        val capMultiplier = if (splitScaleStep() > 300) 3f else 1.5f
        val photoSource = if (quantisedBlur(scene.design.backgroundBlur) > 0.01f) {
            blurred(photo, scene.design.backgroundBlur, splitPhoto = true)
        } else {
            splitPhotoDrawSource(photo, w, h, capMultiplier)
        }
        drawCoverInto(canvas, photoSource, frame)
        return
    }
    val backdrop = scene.backdrop
    if (backdrop != null) {
        val ground = if (quantisedBlur(scene.design.backgroundBlur) > 0.01f) {
            blurred(backdrop, scene.design.backgroundBlur)
        } else {
            backdropDrawSource(backdrop, w, h)
        }
        if (scene.backdropIsOriginalPhoto) {
            drawCover(
                canvas, ground, w, h,
                scale = (scene.personSize * 100f).roundToInt() / 100f,
                shiftX = (scene.personShift * 200f).roundToInt() / 200f,
            )
        } else {
            drawCover(canvas, ground, w, h)
        }
        val paint = Paint().apply {
            shader = LinearGradient(
                0f, h * 0.62f, 0f, h,
                intArrayOf(0x00000000, 0x59000000),
                floatArrayOf(0f, 1f),
                Shader.TileMode.CLAMP,
            )
        }
        canvas.drawRect(0f, h * 0.62f, w, h, paint)
        return
    }
    drawDesignBackground(canvas, w, h)
}

/** The ground the background tab chose, drawn whole across the frame. */
internal fun PosterRenderer.drawDesignBackground(canvas: Canvas, w: Float, h: Float) {
    val backdrop = scene.backdrop
    if (backdrop != null) {
        val ground = if (quantisedBlur(scene.design.backgroundBlur) > 0.01f) {
            blurred(backdrop, scene.design.backgroundBlur)
        } else {
            backdropDrawSource(backdrop, w, h)
        }
        drawCover(canvas, ground, w, h)
        val paint = Paint().apply {
            shader = LinearGradient(
                0f, h * 0.62f, 0f, h,
                intArrayOf(0x00000000, 0x59000000),
                floatArrayOf(0f, 1f),
                Shader.TileMode.CLAMP,
            )
        }
        canvas.drawRect(0f, h * 0.62f, w, h, paint)
        return
    }
    when (scene.design.background) {
        PosterBackground.GRADIENT, PosterBackground.PHOTO -> {
            val paint = Paint().apply {
                shader = LinearGradient(
                    0f, 0f, w, h,
                    intArrayOf(dim(palette[0], 0.72f), dim(palette[2], 0.62f), dim(palette[1], 0.55f)),
                    floatArrayOf(0f, 0.55f, 1f),
                    Shader.TileMode.CLAMP,
                )
            }
            canvas.drawRect(0f, 0f, w, h, paint)
        }
        PosterBackground.MESH -> {
            canvas.drawColor(dim(palette[0], 0.5f))
            val anchors = listOf(0.18f to 0.14f, 0.86f to 0.24f, 0.74f to 0.72f, 0.14f to 0.86f)
            val paint = Paint(Paint.ANTI_ALIAS_FLAG)
            palette.forEachIndexed { index, color ->
                val (fx, fy) = anchors[index % anchors.size]
                paint.shader = RadialGradient(
                    w * fx, h * fy, maxOf(w, h) * 0.72f,
                    intArrayOf(ColorUtils.setAlphaComponent(color, 205), ColorUtils.setAlphaComponent(color, 0)),
                    floatArrayOf(0f, 1f),
                    Shader.TileMode.CLAMP,
                )
                canvas.drawCircle(w * fx, h * fy, maxOf(w, h) * 0.72f, paint)
            }
            paint.shader = null
            canvas.drawColor(0x38000000)
        }
        PosterBackground.AURORA -> {
            canvas.drawColor(dim(palette[0], 0.30f))
            val ribbon = Paint(Paint.ANTI_ALIAS_FLAG)
            listOf(0.16f, 0.34f, 0.52f).forEachIndexed { index, fy ->
                val colour = palette[index % palette.size]
                ribbon.shader = LinearGradient(
                    0f, h * (fy - 0.16f), w, h * (fy + 0.20f),
                    intArrayOf(
                        ColorUtils.setAlphaComponent(colour, 0),
                        ColorUtils.setAlphaComponent(colour, 150),
                        ColorUtils.setAlphaComponent(accent, 90),
                        ColorUtils.setAlphaComponent(colour, 0),
                    ),
                    floatArrayOf(0f, 0.42f, 0.68f, 1f),
                    Shader.TileMode.CLAMP,
                )
                val band = Path().apply {
                    moveTo(-w * 0.1f, h * fy)
                    quadTo(w * 0.35f, h * (fy - 0.13f), w * 1.1f, h * (fy + 0.05f))
                    lineTo(w * 1.1f, h * (fy + 0.20f))
                    quadTo(w * 0.4f, h * (fy + 0.02f), -w * 0.1f, h * (fy + 0.16f))
                    close()
                }
                canvas.drawPath(band, ribbon)
            }
            canvas.drawColor(0x30000000)
        }
        PosterBackground.SUNSET -> {
            val paint = Paint().apply {
                shader = LinearGradient(
                    0f, 0f, 0f, h,
                    intArrayOf(
                        dim(palette[2], 0.42f),
                        0xFF6E2B45.toInt(),
                        0xFFB45A3C.toInt(),
                        dim(palette[1], 0.55f),
                    ),
                    floatArrayOf(0f, 0.45f, 0.78f, 1f),
                    Shader.TileMode.CLAMP,
                )
            }
            canvas.drawRect(0f, 0f, w, h, paint)
            val sun = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                shader = RadialGradient(
                    w * 0.5f, h * 0.82f, maxOf(w, h) * 0.52f,
                    intArrayOf(0x8CFFC98A.toInt(), 0x00FFC98A),
                    floatArrayOf(0f, 1f),
                    Shader.TileMode.CLAMP,
                )
            }
            canvas.drawCircle(w * 0.5f, h * 0.82f, maxOf(w, h) * 0.52f, sun)
            canvas.drawColor(0x26000000)
        }
        PosterBackground.NOIR -> {
            canvas.drawColor(0xFF070708.toInt())
            val spot = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                shader = RadialGradient(
                    w * 0.5f, h * 0.30f, maxOf(w, h) * 0.78f,
                    intArrayOf(0x59FFFFFF, 0x14FFFFFF, 0x00FFFFFF),
                    floatArrayOf(0f, 0.55f, 1f),
                    Shader.TileMode.CLAMP,
                )
            }
            canvas.drawCircle(w * 0.5f, h * 0.30f, maxOf(w, h) * 0.78f, spot)
            val rim = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                shader = RadialGradient(
                    w * 0.88f, h * 0.92f, maxOf(w, h) * 0.55f,
                    intArrayOf(ColorUtils.setAlphaComponent(accent, 64), ColorUtils.setAlphaComponent(accent, 0)),
                    floatArrayOf(0f, 1f),
                    Shader.TileMode.CLAMP,
                )
            }
            canvas.drawCircle(w * 0.88f, h * 0.92f, maxOf(w, h) * 0.55f, rim)
        }
        PosterBackground.DARK -> canvas.drawColor(0xFF0B0B10.toInt())
        PosterBackground.LIGHT -> canvas.drawColor(0xFFF6F4EF.toInt())
        PosterBackground.CUSTOM -> {
            val base = scene.design.customColor
            if (scene.design.customGradient) {
                val radians = Math.toRadians(scene.design.customGradientAngle.roundToInt().toDouble())
                val reach = maxOf(w, h)
                val dx = (cos(radians) * reach).toFloat()
                val dy = (sin(radians) * reach).toFloat()
                val paint = Paint().apply {
                    shader = LinearGradient(
                        w / 2f - dx / 2f, h / 2f - dy / 2f,
                        w / 2f + dx / 2f, h / 2f + dy / 2f,
                        intArrayOf(
                            lighten(base, 1.25f),
                            base,
                            dim(base, 0.42f),
                        ),
                        floatArrayOf(0f, 0.52f, 1f),
                        Shader.TileMode.CLAMP,
                    )
                }
                canvas.drawRect(0f, 0f, w, h, paint)
                val glow = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                    shader = RadialGradient(
                        w * 0.82f, h * 0.12f, maxOf(w, h) * 0.62f,
                        intArrayOf(
                            ColorUtils.setAlphaComponent(accent, 92),
                            ColorUtils.setAlphaComponent(accent, 0),
                        ),
                        floatArrayOf(0f, 1f),
                        Shader.TileMode.CLAMP,
                    )
                }
                canvas.drawCircle(w * 0.82f, h * 0.12f, maxOf(w, h) * 0.62f, glow)
            } else {
                canvas.drawColor(base)
            }
        }
        PosterBackground.BLURRED_ARTWORK,
        PosterBackground.SHARP_ARTWORK,
        PosterBackground.MONO_ARTWORK -> drawArtworkBackground(canvas, w, h)
    }
}

/** [backdrop] at a size the frame can show: capped at one and a half times the frame's. */
internal fun PosterRenderer.backdropDrawSource(backdrop: Bitmap, w: Float, h: Float): Bitmap {
    val cap = (maxOf(w, h) * 1.5f).roundToInt().coerceAtLeast(1)
    if (maxOf(backdrop.width, backdrop.height) <= cap) return backdrop
    val cached = backdropDraw
    if (cached != null && backdropDrawFor === backdrop && backdropDrawCap == cap) {
        return cached
    }
    val scale = cap.toFloat() / maxOf(backdrop.width, backdrop.height)
    val scaled = Bitmap.createScaledBitmap(
        backdrop,
        (backdrop.width * scale).roundToInt().coerceAtLeast(1),
        (backdrop.height * scale).roundToInt().coerceAtLeast(1),
        true,
    )
    backdropDrawFor = backdrop
    backdropDrawCap = cap
    backdropDraw = scaled
    return scaled
}

/** The split photo at a size the frame can actually show. */
internal fun PosterRenderer.splitPhotoDrawSource(
    photo: Bitmap,
    w: Float,
    h: Float,
    capMultiplier: Float,
): Bitmap {
    val cap = (maxOf(w, h) * capMultiplier).roundToInt().coerceAtLeast(1)
    if (maxOf(photo.width, photo.height) <= cap) return photo
    val cached = splitPhotoDraw
    if (cached != null && splitPhotoDrawFor === photo && splitPhotoDrawCap == cap) {
        return cached
    }
    val scale = cap.toFloat() / maxOf(photo.width, photo.height)
    val scaled = Bitmap.createScaledBitmap(
        photo,
        (photo.width * scale).roundToInt().coerceAtLeast(1),
        (photo.height * scale).roundToInt().coerceAtLeast(1),
        true,
    )
    splitPhotoDrawFor = photo
    splitPhotoDrawCap = cap
    splitPhotoDraw = scaled
    return scaled
}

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
