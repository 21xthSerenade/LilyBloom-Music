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
import com.lilybloom.music.ui.poster.PosterRenderer.PersonLayerKey
import com.lilybloom.music.ui.poster.PosterRenderer.Sparkle
import com.lilybloom.music.ui.poster.PosterRenderer.BokehLight

/** Where the person stands in a frame, for the editor's drag and pinch. */
internal fun PosterRenderer.personFrame(w: Float, h: Float): RectF? {
    val scene = this.scene
    if (scene.splitActive) {
        val frame = splitPhotoFrame(w, h) ?: return null
        return RectF(frame[0], frame[1], frame[2], frame[3])
    }
    if (!scene.personInFront) {
        return if (scene.backdropIsOriginalPhoto) RectF(0f, 0f, w, h) else null
    }
    val person = scene.person ?: return null
    val wide = w > h * 1.05f
    var personH = h * (if (wide) 0.94f else 0.64f) * scene.personSize
    var personW = personH * person.width / person.height.coerceAtLeast(1)
    val maxW = w * 0.98f
    if (personW > maxW) {
        personW = maxW
        personH = personW * person.height / person.width.coerceAtLeast(1)
    }
    val centerX = w / 2f + scene.personShift * w + if (wide) w * 0.17f else 0f
    val top = h - personH + h * 0.012f
    return RectF(centerX - personW / 2f, top, centerX + personW / 2f, top + personH)
}

/** The split photo's subject layer: the cut-out laid back into the photo at exactly the. */
internal fun PosterRenderer.drawSplitSubject(canvas: Canvas, person: Bitmap, w: Float, h: Float) {
    val bounds = scene.subjectBounds ?: return
    val photoFrame = splitPhotoFrame(w, h) ?: return
    val frame = posterSubjectFrame(photoFrame, bounds)
    val targetWidth = (frame[2] - frame[0]).roundToInt().coerceAtLeast(1)
    val targetHeight = (frame[3] - frame[1]).roundToInt().coerceAtLeast(1)
    val shown = if (targetWidth >= person.width && targetHeight >= person.height) {
        person
    } else {
        val bucketWidth = ((targetWidth / 16f).roundToInt() * 16).coerceAtLeast(16)
        val bucketHeight = ((targetHeight / 16f).roundToInt() * 16).coerceAtLeast(16)
        val cached = splitSubjectScaled
        if (cached != null && splitSubjectScaledFor === person &&
            splitSubjectScaledWidth == bucketWidth &&
            splitSubjectScaledHeight == bucketHeight
        ) {
            cached
        } else {
            Bitmap.createScaledBitmap(person, bucketWidth, bucketHeight, true).also {
                splitSubjectScaled = it
                splitSubjectScaledFor = person
                splitSubjectScaledWidth = bucketWidth
                splitSubjectScaledHeight = bucketHeight
            }
        }
    }
    canvas.drawBitmap(
        shown, null,
        RectF(frame[0], frame[1], frame[2], frame[3]),
        facePaint,
    )
}

internal fun PosterRenderer.drawPerson(canvas: Canvas, person: Bitmap, w: Float, h: Float) {
    val frame = personFrame(w, h) ?: return
    val blendAmount = if (scene.design.subjectBlend) {
        scene.design.subjectBlendAmount.coerceIn(0f, 1f)
    } else {
        0f
    }
    val layerLeft = frame.centerX() - frame.width() * 0.72f
    val layerTop = frame.top - frame.height() * 0.06f
    val layerW = frame.width() * 1.44f
    val layerH = maxOf(frame.bottom + frame.height() * 0.04f, h * 1.03f) - layerTop
    val bucketW = ((layerW / 16f).roundToInt() * 16).coerceAtLeast(16)
    val bucketH = ((layerH / 16f).roundToInt() * 16).coerceAtLeast(16)
    val key = PersonLayerKey(
        person, bucketW, bucketH, (blendAmount * 20f).roundToInt(), accent,
    )
    var layer = personLayer
    if (layer == null || personLayerKey != key) {
        layer = Bitmap.createBitmap(bucketW, bucketH, Bitmap.Config.ARGB_8888)
        val layerCanvas = Canvas(layer)
        layerCanvas.scale(bucketW / layerW, bucketH / layerH)
        layerCanvas.translate(-layerLeft, -layerTop)
        drawPersonLayer(layerCanvas, person, frame, h, blendAmount)
        personLayer = layer
        personLayerKey = key
    }
    cardRect.set(layerLeft, layerTop, layerLeft + layerW, layerTop + layerH)
    canvas.drawBitmap(layer, null, cardRect, blitPaint)
}

/** Halo, foot shadow and cut-out, drawn once into the person layer. */
internal fun PosterRenderer.drawPersonLayer(
    canvas: Canvas,
    person: Bitmap,
    frame: RectF,
    h: Float,
    blendAmount: Float,
) {
    val centerX = frame.centerX()
    // The blend walks pixels, so it runs at the height on screen,
    // never at the cut-out's full held resolution: the preview copy
    // is small and quick, the export copy is made at export height
    // on a background thread and keeps its detail.
    val targetHeight = ((frame.height() / 64f).roundToInt() * 64)
        .coerceIn(64, person.height)
    val source = if (blendAmount > 0f) {
        blendedPerson(person, blendAmount, targetHeight)
    } else {
        person
    }
    if (blendAmount > 0f) {
        val haloAlpha = (70 * blendAmount).roundToInt().coerceIn(0, 255)
        val halo = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            shader = RadialGradient(
                centerX, frame.centerY(), frame.width() * 0.72f,
                intArrayOf(
                    ColorUtils.setAlphaComponent(accent, haloAlpha),
                    ColorUtils.setAlphaComponent(accent, 0),
                ),
                floatArrayOf(0f, 1f),
                Shader.TileMode.CLAMP,
            )
        }
        canvas.drawOval(
            RectF(
                centerX - frame.width() * 0.72f, frame.top - frame.height() * 0.06f,
                centerX + frame.width() * 0.72f, frame.bottom + frame.height() * 0.04f,
            ),
            halo,
        )
    }
    val shadow = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        shader = RadialGradient(
            centerX, h * 0.985f, frame.width() * 0.42f,
            intArrayOf(0x66000000, 0x00000000),
            floatArrayOf(0f, 1f),
            Shader.TileMode.CLAMP,
        )
    }
    canvas.drawOval(
        RectF(centerX - frame.width() * 0.42f, h * 0.94f,
            centerX + frame.width() * 0.42f, h * 1.03f),
        shadow,
    )
    val shown = if (targetHeight >= source.height) {
        source
    } else {
        val cached = personScaled
        if (cached != null && personScaledFor === source &&
            personScaledHeight == targetHeight
        ) {
            cached
        } else {
            val scaledW = (source.width.toFloat() * targetHeight / source.height)
                .roundToInt().coerceAtLeast(1)
            Bitmap.createScaledBitmap(source, scaledW, targetHeight, true).also {
                personScaled = it
                personScaledFor = source
                personScaledHeight = targetHeight
            }
        }
    }
    canvas.drawBitmap(shown, null, frame, facePaint)
}

/** The blended subject, made once per cut-out, amount step. */
internal fun PosterRenderer.blendedPerson(person: Bitmap, amount: Float, targetHeight: Int): Bitmap {
    val step = (amount * 20f).roundToInt()
    val cached = personBlended
    if (cached != null && personBlendedFor === person &&
        personBlendedAmount == step && personBlendedTint == accent &&
        personBlendedHeight == targetHeight
    ) {
        return cached
    }
    val sized = if (targetHeight >= person.height) {
        person
    } else {
        val scaledW = (person.width.toFloat() * targetHeight / person.height)
            .roundToInt().coerceAtLeast(1)
        Bitmap.createScaledBitmap(person, scaledW, targetHeight, true)
    }
    val blended = blendSubjectIntoBackground(sized, step / 20f, accent)
    personBlended = blended
    personBlendedFor = person
    personBlendedAmount = step
    personBlendedTint = accent
    personBlendedHeight = targetHeight
    return blended
}

/** A soft white disc sprite, [stops] of alpha from heart to rim. */
internal fun PosterRenderer.softDiscSprite(stops: FloatArray, alphas: IntArray): Bitmap {
    val size = 256
    val sprite = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888)
    val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        shader = RadialGradient(
            size / 2f, size / 2f, size / 2f,
            alphas.map { ColorUtils.setAlphaComponent(Color.WHITE, it) }
                .toIntArray(),
            stops,
            Shader.TileMode.CLAMP,
        )
    }
    Canvas(sprite).drawCircle(size / 2f, size / 2f, size / 2f, paint)
    return sprite
}

/** [colour] as a cached SRC_IN tint for the white sprites. */
internal fun PosterRenderer.tintFilter(colour: Int): android.graphics.PorterDuffColorFilter {
    if (tintFilters.size > 16) tintFilters.clear()
    return tintFilters.getOrPut(colour) {
        android.graphics.PorterDuffColorFilter(
            colour, android.graphics.PorterDuff.Mode.SRC_IN,
        )
    }
}

/** One sprite blitted into [dst] at [alpha], tinted [colour]. */
internal fun PosterRenderer.drawSprite(canvas: Canvas, sprite: Bitmap, dst: RectF, colour: Int, alpha: Int) {
    spritePaint.alpha = alpha.coerceIn(0, 255)
    spritePaint.colorFilter = tintFilter(colour)
    canvas.drawBitmap(sprite, null, dst, spritePaint)
    spritePaint.colorFilter = null
    spritePaint.alpha = 255
}

internal fun PosterRenderer.drawGlow(canvas: Canvas, w: Float, h: Float, timeSeconds: Float) {
    val pulse = 0.85f + 0.15f * sin(timeSeconds * 1.6f)
    val sprite = glowSprite ?: softDiscSprite(
        floatArrayOf(0f, 1f), intArrayOf(255, 0),
    ).also { glowSprite = it }
    val radius = maxOf(w, h) * 0.55f * pulse
    val centerX = w / 2f + scene.personShift * w
    val centerY = h * 0.72f
    cardRect.set(centerX - radius, centerY - radius, centerX + radius, centerY + radius)
    drawSprite(
        canvas, sprite, cardRect, palette[1],
        (120 * effectFactor()).roundToInt(),
    )
}

/** Effect strength around the settled default, so old designs hold. */
internal fun PosterRenderer.effectFactor(): Float =
    (scene.design.effectIntensity.coerceIn(0f, 1f) / 0.7f).coerceIn(0f, 1.45f)

internal fun PosterRenderer.drawEffect(canvas: Canvas, w: Float, h: Float, timeSeconds: Float) {
    when (scene.design.effect) {
        PosterEffect.NONE, PosterEffect.GLOW -> Unit
        PosterEffect.SHIMMER -> drawShimmer(canvas, w, h, timeSeconds)
        PosterEffect.BOKEH -> drawBokeh(canvas, w, h, timeSeconds)
        PosterEffect.VIGNETTE -> {
            val key = listOf<Any?>(w, h, (effectFactor() * 40f).roundToInt())
            var layer = vignetteLayer
            if (layer == null || vignetteLayerKey != key) {
                val layerW = (w / 2f).roundToInt().coerceAtLeast(1)
                val layerH = (h / 2f).roundToInt().coerceAtLeast(1)
                layer = Bitmap.createBitmap(layerW, layerH, Bitmap.Config.ARGB_8888)
                val paint = Paint().apply {
                    shader = RadialGradient(
                        layerW / 2f, layerH / 2f, maxOf(layerW, layerH) * 0.72f,
                        intArrayOf(
                            0x00000000,
                            ColorUtils.setAlphaComponent(
                                Color.BLACK,
                                (115 * effectFactor()).roundToInt().coerceIn(0, 255),
                            ),
                        ),
                        floatArrayOf(0.55f, 1f),
                        Shader.TileMode.CLAMP,
                    )
                }
                Canvas(layer).drawRect(
                    0f, 0f, layerW.toFloat(), layerH.toFloat(), paint,
                )
                vignetteLayer = layer
                vignetteLayerKey = key
            }
            cardRect.set(0f, 0f, w, h)
            canvas.drawBitmap(layer, null, cardRect, blitPaint)
        }
        PosterEffect.GRAIN -> {
            val tile = grainTile ?: makeGrainTile().also { grainTile = it }
            val shift = ((timeSeconds * 12).roundToInt() % 64).toFloat()
            var shader = grainShader
            if (shader == null) {
                shader = BitmapShader(tile, Shader.TileMode.REPEAT, Shader.TileMode.REPEAT)
                grainShader = shader
                grainShift = Float.NaN
            }
            if (grainShift != shift) {
                grainShift = shift
                shader.setLocalMatrix(Matrix().apply { setTranslate(-shift, -shift) })
            }
            grainPaint.shader = shader
            grainPaint.alpha = (26 * effectFactor()).roundToInt().coerceIn(0, 90)
            canvas.drawRect(0f, 0f, w, h, grainPaint)
        }
        PosterEffect.SPARKLES -> drawSparkles(canvas, w, h, timeSeconds)
    }
}

internal fun PosterRenderer.drawSparkles(canvas: Canvas, w: Float, h: Float, timeSeconds: Float) {
    if (sparkleSeed != scene.design.seed) {
        sparkleSeed = scene.design.seed
        val random = Random(scene.design.seed + 99)
        sparkles = List(46) {
            Sparkle(
                xShare = random.nextFloat(),
                yShare = random.nextFloat(),
                baseShare = 0.006f + random.nextFloat() * 0.011f,
                gold = random.nextFloat() < 0.4f,
            )
        }
    }
    val paint = sparklePaint
    sparkles.forEachIndexed { index, sparkle ->
        val x = sparkle.xShare * w
        val y = sparkle.yShare * h
        val base = sparkle.baseShare * w
        val gold = sparkle.gold
        val twinkle = 0.5f + 0.5f * sin(timeSeconds * 2.2f + index * 1.9f)
        val r = base * (0.55f + twinkle * 0.75f)
        paint.color = if (gold) 0xFFFFD98A.toInt() else Color.WHITE
        paint.alpha = ((20 + 70 * twinkle) * effectFactor()).roundToInt().coerceIn(0, 255)
        canvas.drawCircle(x, y, r * 1.15f, paint)
        paint.alpha = ((36 + 190 * twinkle) * effectFactor()).roundToInt().coerceIn(0, 255)
        val waist = r * 0.16f
        sparklePath.reset()
        sparklePath.moveTo(x, y - r)
        sparklePath.quadTo(x + waist, y - waist, x + r, y)
        sparklePath.quadTo(x + waist, y + waist, x, y + r)
        sparklePath.quadTo(x - waist, y + waist, x - r, y)
        sparklePath.quadTo(x - waist, y - waist, x, y - r)
        sparklePath.close()
        canvas.drawPath(sparklePath, paint)
        if (index % 3 == 0) {
            paint.alpha = ((28 + 120 * twinkle) * effectFactor()).roundToInt().coerceIn(0, 255)
            canvas.drawCircle(x + r * 1.8f, y + r * 1.2f, r * 0.14f, paint)
        }
    }
}

/** A slow band of light crossing the poster diagonally. */
internal fun PosterRenderer.drawShimmer(canvas: Canvas, w: Float, h: Float, timeSeconds: Float) {
    val factor = effectFactor()
    if (factor <= 0f) return
    val travel = ((timeSeconds * 0.07f) % 1.6f) - 0.3f
    val centerX = w * travel
    val band = w * 0.34f
    val sprite = shimmerSprite ?: run {
        val made = Bitmap.createBitmap(256, 8, Bitmap.Config.ARGB_8888)
        val paint = Paint().apply {
            shader = LinearGradient(
                0f, 0f, 256f, 0f,
                intArrayOf(
                    0x00FFFFFF,
                    ColorUtils.setAlphaComponent(Color.WHITE, 75),
                    ColorUtils.setAlphaComponent(0xFFFFD98A.toInt(), 128),
                    ColorUtils.setAlphaComponent(Color.WHITE, 75),
                    0x00FFFFFF,
                ),
                floatArrayOf(0f, 0.32f, 0.5f, 0.68f, 1f),
                Shader.TileMode.CLAMP,
            )
        }
        Canvas(made).drawRect(0f, 0f, 256f, 8f, paint)
        made.also { shimmerSprite = it }
    }
    canvas.save()
    canvas.rotate(-18f, w / 2f, h / 2f)
    spritePaint.alpha = (116f * factor).roundToInt().coerceIn(0, 255)
    cardRect.set(centerX - band, -h * 0.4f, centerX + band, h * 1.4f)
    canvas.drawBitmap(sprite, null, cardRect, spritePaint)
    spritePaint.alpha = 255
    canvas.restore()
}

/** Soft out of focus lights drifting behind the finish, seeded per design. */
internal fun PosterRenderer.drawBokeh(canvas: Canvas, w: Float, h: Float, timeSeconds: Float) {
    val factor = effectFactor()
    if (factor <= 0f) return
    if (bokehSeed != scene.design.seed) {
        bokehSeed = scene.design.seed
        val random = Random(scene.design.seed + 417)
        bokeh = List(26) { index ->
            BokehLight(
                xShare = random.nextFloat(),
                yShare = random.nextFloat(),
                radiusShare = 0.025f + random.nextFloat() * 0.075f,
                colourIndex = index,
                alphaBase = 16f + random.nextFloat() * 40f,
            )
        }
    }
    val sprite = bokehSprite ?: softDiscSprite(
        floatArrayOf(0f, 0.72f, 1f), intArrayOf(255, 85, 0),
    ).also { bokehSprite = it }
    bokeh.forEachIndexed { index, light ->
        val baseX = light.xShare * w
        val baseY = light.yShare * h
        val radius = light.radiusShare * w
        val colour = when (index % 4) {
            0 -> Color.WHITE
            1 -> 0xFFFFD98A.toInt()
            else -> palette[index % palette.size]
        }
        val drift = sin(timeSeconds * 0.35f + index * 1.7f) * w * 0.012f
        val alpha = (light.alphaBase * factor).roundToInt().coerceIn(0, 255)
        cardRect.set(
            baseX + drift - radius, baseY - radius,
            baseX + drift + radius, baseY + radius,
        )
        drawSprite(canvas, sprite, cardRect, colour, alpha)
    }
}

internal fun PosterRenderer.makeGrainTile(): Bitmap {
    val size = 256
    val pixels = IntArray(size * size)
    val random = Random(1234)
    for (i in pixels.indices) {
        val value = random.nextInt(256)
        pixels[i] = Color.argb(255, value, value, value)
    }
    return Bitmap.createBitmap(pixels, size, size, Bitmap.Config.ARGB_8888)
}

/** The LilyBloom mark as a small dark pill, mandatory on every poster. */
internal fun PosterRenderer.drawWatermark(canvas: Canvas, w: Float, h: Float) {
    val position = scene.watermarkPosition
    val cacheW = w.roundToInt().coerceAtLeast(1)
    val cacheH = h.roundToInt().coerceAtLeast(1)
    val cached = watermarkCache
    if (cached != null && watermarkCacheW == cacheW && watermarkCacheH == cacheH &&
        watermarkCachePosition == position
    ) {
        canvas.drawBitmap(cached, watermarkCacheLeft, watermarkCacheTop, blitPaint)
        return
    }
    val textSize = minOf(w * 0.037f, h * 0.052f).coerceAtLeast(10f)
    val paint = textPaint(textSize, Color.WHITE, bold = true)
    val label = "LilyBloom Music"
    val textW = paint.measureText(label)
    val logoH = textSize * 1.28f
    val logoW = logoH * (512f / 440f)
    val gap = textSize * 0.42f
    val padX = textSize * 0.78f
    val padY = textSize * 0.48f
    val pillW = padX * 2f + logoW + gap + textW
    val pillH = logoH + padY * 2f
    // The shared placement: bottom centre keeps this poster's own
    // settled bottom, every other template hugs the frame with the
    // same safe margin in every ratio. Preview and every export
    // run this renderer, so they place the pill identically.
    val (left, top) = watermarkPillOrigin(
        frameWidth = w,
        frameHeight = h,
        pillWidth = pillW,
        pillHeight = pillH,
        position = position,
        bottomCenterBottom = h - h * 0.026f,
    )
    val margin = textSize * 0.16f
    val pill = Bitmap.createBitmap(
        (pillW + margin * 2f).roundToInt().coerceAtLeast(1),
        (pillH + margin * 2f).roundToInt().coerceAtLeast(1),
        Bitmap.Config.ARGB_8888,
    )
    drawWatermarkPill(
        Canvas(pill), RectF(margin, margin, margin + pillW, margin + pillH),
        textSize, paint, label, logoW, logoH, gap, padX,
    )
    watermarkCache = pill
    watermarkCacheW = cacheW
    watermarkCacheH = cacheH
    watermarkCachePosition = position
    watermarkCacheLeft = left - margin
    watermarkCacheTop = top - margin
    canvas.drawBitmap(pill, watermarkCacheLeft, watermarkCacheTop, blitPaint)
}

internal fun PosterRenderer.drawWatermarkPill(
    canvas: Canvas,
    pill: RectF,
    textSize: Float,
    paint: Paint,
    label: String,
    logoW: Float,
    logoH: Float,
    gap: Float,
    padX: Float,
) {
    val pillH = pill.height()
    val fill = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = 0x33000000 }
    canvas.drawRoundRect(
        RectF(pill.left, pill.top + textSize * 0.10f, pill.right, pill.bottom + textSize * 0.10f),
        pillH / 2f, pillH / 2f, fill,
    )
    fill.color = 0x8C0B0B12.toInt()
    canvas.drawRoundRect(pill, pillH / 2f, pillH / 2f, fill)
    fill.style = Paint.Style.STROKE
    fill.strokeWidth = (textSize * 0.045f).coerceAtLeast(1f)
    fill.color = 0x40FFFFFF
    canvas.drawRoundRect(pill, pillH / 2f, pillH / 2f, fill)
    val logoLeft = pill.left + padX
    watermarkLogoBitmap(logoW, logoH)?.let { logo ->
        canvas.drawBitmap(
            logo, null,
            RectF(
                logoLeft, pill.centerY() - logoH / 2f,
                logoLeft + logoW, pill.centerY() + logoH / 2f,
            ),
            watermarkLogoPaint,
        )
    }
    val metrics = paint.fontMetrics
    canvas.drawText(
        label,
        logoLeft + logoW + gap,
        pill.centerY() - (metrics.ascent + metrics.descent) / 2f,
        paint,
    )
}

/** The watermark mark, pre-rendered once at four times its drawn size for exactly this. */
internal fun PosterRenderer.watermarkLogoBitmap(logoW: Float, logoH: Float): Bitmap? {
    val targetW = (logoW * 4f).roundToInt().coerceAtLeast(1)
    val targetH = (logoH * 4f).roundToInt().coerceAtLeast(1)
    if (watermarkLogoW == targetW && watermarkLogoH == targetH) {
        return watermarkLogo
    }
    watermarkLogoW = targetW
    watermarkLogoH = targetH
    watermarkLogo = runCatching {
        val source = BitmapFactory.decodeResource(
            context.resources,
            R.drawable.ic_lily_white,
            BitmapFactory.Options().apply {
                inScaled = false
                inPreferredConfig = Bitmap.Config.ARGB_8888
            },
        ) ?: return@runCatching null
        var current = source
        while (current.width > targetW * 2 || current.height > targetH * 2) {
            val next = Bitmap.createScaledBitmap(
                current,
                (current.width / 2).coerceAtLeast(targetW),
                (current.height / 2).coerceAtLeast(targetH),
                true,
            )
            if (current !== source) current.recycle()
            current = next
        }
        if (current.width != targetW || current.height != targetH) {
            val next = Bitmap.createScaledBitmap(current, targetW, targetH, true)
            if (current !== source) current.recycle()
            current = next
        }
        if (current !== source) source.recycle()
        current.apply { setHasMipMap(true) }
    }.getOrNull()
    return watermarkLogo
}

/** Type in the chosen face. */
internal fun PosterRenderer.textPaint(size: Float, color: Int, bold: Boolean = false): Paint {
    if (scene.design.font == PosterFont.APP) return fonts.body(size, color, bold)
    resolveFace()
    val face = (if (bold) faceBold else faceRegular) ?: faceRegular ?: faceBold
        ?: return fonts.body(size, color, bold)
    return Paint(Paint.ANTI_ALIAS_FLAG or Paint.SUBPIXEL_TEXT_FLAG).apply {
        typeface = face
        textSize = size
        this.color = color
        isFakeBoldText = bold && !face.isBold
    }
}

internal fun PosterRenderer.resolveFace() {
    val key = scene.design.font to scene.importedFontPath
    if (faceKey == key) return
    faceKey = key
    faceRegular = posterTypeface(context, key.first, key.second, bold = false)
    faceBold = posterTypeface(context, key.first, key.second, bold = true)
        ?: faceRegular
}

internal fun PosterRenderer.rotateHue(color: Int, degrees: Float): Int {
    if (degrees == 0f) return color
    val hsl = FloatArray(3)
    ColorUtils.colorToHSL(color, hsl)
    hsl[0] = (hsl[0] + degrees) % 360f
    return ColorUtils.HSLToColor(hsl)
}

internal fun PosterRenderer.dim(color: Int, factor: Float): Int {
    val hsl = FloatArray(3)
    ColorUtils.colorToHSL(color, hsl)
    hsl[2] = (hsl[2] * factor).coerceIn(0f, 1f)
    return ColorUtils.HSLToColor(hsl)
}

internal fun PosterRenderer.lighten(color: Int, factor: Float): Int {
    val hsl = FloatArray(3)
    ColorUtils.colorToHSL(color, hsl)
    hsl[2] = (hsl[2] * factor).coerceIn(0f, 1f)
    return ColorUtils.HSLToColor(hsl)
}
