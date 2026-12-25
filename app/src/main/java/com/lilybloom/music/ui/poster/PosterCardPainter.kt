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
import com.lilybloom.music.ui.poster.PosterRenderer.ShadowKey
import com.lilybloom.music.ui.poster.PosterRenderer.CardFaceKey
import com.lilybloom.music.ui.poster.PosterRenderer.CardFrame


internal fun PosterRenderer.cardFrames(w: Float, h: Float): List<CardFrame> {
    val scene = this.scene
    val count = scene.songs.size.coerceAtLeast(1)
    val wide = w > h * 1.05f
    val aspect = 1.42f
    val widthShare = when {
        wide -> 0.40f
        count == 1 -> 0.84f
        count == 2 -> 0.78f
        else -> 0.72f
    }
    val heightShare = when (count) {
        1 -> 0.80f
        2 -> 0.74f
        else -> 0.68f
    }
    val cardW = minOf(w * widthShare, h * heightShare / aspect)
    val cardH = cardW * aspect
    val anchorX = if (wide && scene.personInFront) w * 0.40f else w * 0.50f
    val anchorY = when {
        wide -> h * 0.50f
        scene.personInFront || scene.splitActive || scene.backdrop != null -> h * 0.40f
        else -> h * 0.47f
    }
    val jitter = synchronized(deckLock) {
        if (deckSeed != scene.design.seed || deckScatter != scene.design.scatter ||
            deckJitter.size < scene.songs.size
        ) {
            deckSeed = scene.design.seed
            deckScatter = scene.design.scatter
            val random = Random(scene.design.seed)
            deckJitter = List(scene.songs.size) {
                floatArrayOf(random.nextFloat(), random.nextFloat(), random.nextFloat())
            }
        }
        deckJitter
    }
    return scene.songs.mapIndexed { index, song ->
        val fanSign = if (index % 2 == 0) 1f else -1f
        val shares = jitter[index]
        val jitterX = (shares[0] - 0.5f) * w * 0.05f * scene.design.scatter
        val jitterY = (shares[1] - 0.5f) * h * 0.03f * scene.design.scatter
        val tilt = fanSign * index * 2.6f * scene.design.scatter +
            (shares[2] - 0.5f) * 5f * scene.design.scatter -
            3.5f * scene.design.scatter
        val deckScale = 1f - index * 0.045f
        val transform = scene.cardTransforms[song.videoId] ?: PosterCardTransform()
        CardFrame(
            videoId = song.videoId,
            centerX = anchorX + fanSign * index * w * 0.045f + jitterX +
                transform.offsetX * w,
            centerY = anchorY - index * h * 0.028f + jitterY + transform.offsetY * h,
            width = cardW * deckScale * transform.scale,
            height = cardH * deckScale * transform.scale,
            rotation = tilt + transform.rotation,
            tilt3d = transform.tilt3d,
        )
    }
}

internal fun PosterRenderer.drawCards(
    canvas: Canvas,
    w: Float,
    h: Float,
    timeSeconds: Float,
    frames: List<CardFrame>,
    frontOfPhoto: Boolean,
) {
    for (index in frames.indices.reversed()) {
        val frame = frames[index]
        val transform = scene.cardTransforms[frame.videoId] ?: PosterCardTransform()
        if (transform.resolvedFrontOfPhoto() != frontOfPhoto) continue
        val bob = sin(timeSeconds * (2f * PI.toFloat() / 3.6f) + index * 1.3f) * h * 0.006f
        val sway = sin(timeSeconds * 0.8f + index * 1.7f) * 0.55f
        canvas.save()
        canvas.translate(frame.centerX, frame.centerY + bob)
        canvas.rotate(frame.rotation + sway)
        fun castShadow(offsetX: Float, offsetY: Float, strength: Float) {
            val sprite = shadowSprite(frame.width, frame.height, strength)
            val expand = frame.width * 0.034f
            cardRect.set(
                -frame.width / 2f - expand + offsetX,
                -frame.height / 2f - expand + offsetY,
                frame.width / 2f + expand + offsetX,
                frame.height / 2f + expand + offsetY,
            )
            canvas.drawBitmap(sprite, null, cardRect, blitPaint)
        }
        if (transform.tilt3d == 0f) {
            castShadow(0f, frame.height * 0.014f, 1f)
        }
        // The card's own 3D turn, projected for real: the near edge stands taller, the far
        // edge falls away, and the whole card narrows as it turns. The focal length rides on
        // the card width, so the preview and the export project identically.
        if (transform.tilt3d != 0f) {
            canvas.concat(perspectiveMatrix(frame.width, frame.height, transform.tilt3d))
            val turnStrength = (kotlin.math.abs(transform.tilt3d) / 45f)
                .coerceIn(0f, 1f)
            val castX = (if (transform.tilt3d > 0f) 1f else -1f) *
                frame.width * (0.010f + 0.018f * turnStrength)
            val castY = frame.height * (0.012f + 0.010f * turnStrength)
            castShadow(castX, castY, 0.85f + 0.45f * turnStrength)
        }
        canvas.translate(-frame.width / 2f, -frame.height / 2f)
        val face = cardFace(index, frame)
        cardRect.set(0f, 0f, frame.width, frame.height)
        canvas.drawBitmap(face, null, cardRect, facePaint)
        drawCardEffect(canvas, frame, index, timeSeconds)
        canvas.restore()
    }
}

/** One card shadow at a size bucket: the card silhouette grown in four lightening layers. */
internal fun PosterRenderer.shadowSprite(cardW: Float, cardH: Float, strength: Float): Bitmap {
    val bucketW = ((cardW / 8f).roundToInt() * 8).coerceAtLeast(8)
    val bucketH = ((cardH / 8f).roundToInt() * 8).coerceAtLeast(8)
    val key = ShadowKey(bucketW, bucketH, (strength * 10f).roundToInt())
    shadowCache[key]?.let { return it }
    val expand = bucketW * 0.034f
    val sprite = Bitmap.createBitmap(
        (bucketW + expand * 2f).roundToInt().coerceAtLeast(1),
        (bucketH + expand * 2f).roundToInt().coerceAtLeast(1),
        Bitmap.Config.ARGB_8888,
    )
    val canvas = Canvas(sprite)
    val paint = Paint(Paint.ANTI_ALIAS_FLAG)
    val radius = bucketW * 0.075f
    val layers = floatArrayOf(0.030f, 0.021f, 0.013f, 0.006f)
    val alphas = intArrayOf(0x14, 0x20, 0x2E, 0x3D)
    for (i in layers.indices) {
        val grow = bucketW * layers[i]
        val inset = expand - grow
        paint.color = ((alphas[i] * strength).roundToInt().coerceIn(0, 255) shl 24)
        canvas.drawRoundRect(
            RectF(inset, inset, sprite.width - inset, sprite.height - inset),
            radius + grow, radius + grow, paint,
        )
    }
    shadowCache[key] = sprite
    while (shadowCache.size > 8) {
        val eldest = shadowCache.entries.iterator()
        if (!eldest.hasNext()) break
        eldest.next()
        eldest.remove()
    }
    return sprite
}

/** A turn of [tiltDegrees] around the vertical axis through the card's centre. */
internal fun PosterRenderer.perspectiveMatrix(cardW: Float, cardH: Float, tiltDegrees: Float): Matrix {
    val turn = Math.toRadians(tiltDegrees.toDouble())
    val cosTurn = cos(turn).toFloat()
    val sinTurn = sin(turn).toFloat()
    val focal = cardW * 2.4f
    val halfW = cardW / 2f
    val halfH = cardH / 2f
    fun project(x: Float, y: Float): Pair<Float, Float> {
        val depth = -x * sinTurn
        val scale = focal / (focal + depth)
        return (x * cosTurn * scale) to (y * scale)
    }
    val corners = listOf(
        -halfW to -halfH, halfW to -halfH, halfW to halfH, -halfW to halfH,
    )
    val src = FloatArray(8)
    val dst = FloatArray(8)
    corners.forEachIndexed { index, (x, y) ->
        src[index * 2] = x
        src[index * 2 + 1] = y
        val (px, py) = project(x, y)
        dst[index * 2] = px
        dst[index * 2 + 1] = py
    }
    return Matrix().apply { setPolyToPoly(src, 0, dst, 0, 4) }
}

/** One card's finished face at [frame]'s size. */
internal fun PosterRenderer.cardFace(index: Int, frame: CardFrame): Bitmap {
    val song = scene.songs[index]
    val transform = scene.cardTransforms[song.videoId] ?: PosterCardTransform()
    val style = transform.resolvedStyle(scene.design)
    val bucketW = ((frame.width / 8f).roundToInt() * 8).coerceAtLeast(8)
    val bucketH = ((frame.height / 8f).roundToInt() * 8).coerceAtLeast(8)
    val sleeve = artwork[song.videoId]
    val key = CardFaceKey(
        song.videoId, index, bucketW, bucketH, style,
        (transform.tilt3d / 2f).roundToInt(),
        sleeve,
        song.title, song.artist, song.durationText,
        scene.design.font, scene.importedFontPath,
        accent, palette[index % palette.size],
    )
    cardCache[key]?.let { return it }
    val face = Bitmap.createBitmap(bucketW, bucketH, Bitmap.Config.ARGB_8888)
    drawCard(Canvas(face), bucketW.toFloat(), bucketH.toFloat(), index)
    cardCache[key] = face
    while (cardCache.size > 10) {
        val eldest = cardCache.entries.iterator()
        if (!eldest.hasNext()) break
        eldest.next()
        eldest.remove()
    }
    return face
}

internal fun PosterRenderer.drawCard(canvas: Canvas, cardW: Float, cardH: Float, index: Int) {
    val song = scene.songs[index]
    val radius = cardW * 0.075f
    val rect = RectF(0f, 0f, cardW, cardH)
    val paint = Paint(Paint.ANTI_ALIAS_FLAG)
    val style = (scene.cardTransforms[song.videoId] ?: PosterCardTransform())
        .resolvedStyle(scene.design)
    val tilt3d = ((scene.cardTransforms[song.videoId]?.tilt3d ?: 0f) / 2f)
        .roundToInt() * 2f
    if (tilt3d != 0f) {
        val edge = cardW * 0.014f * kotlin.math.abs(sin(Math.toRadians(tilt3d.toDouble()))).toFloat()
        val edgePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = 0xE614141C.toInt() }
        val shift = if (tilt3d > 0f) edge else -edge
        canvas.drawRoundRect(
            RectF(rect.left + shift, rect.top, rect.right + shift, rect.bottom),
            radius, radius, edgePaint,
        )
    }
    when (style) {
        PosterCardStyle.PLAYER -> {
            paint.shader = LinearGradient(
                0f, 0f, cardW * 0.35f, cardH,
                intArrayOf(0xF72A2A35.toInt(), 0xF7121219.toInt()),
                floatArrayOf(0f, 1f),
                Shader.TileMode.CLAMP,
            )
            canvas.drawRoundRect(rect, radius, radius, paint)
            paint.shader = null
        }
        PosterCardStyle.GLASS -> {
            paint.shader = LinearGradient(
                0f, 0f, cardW * 0.25f, cardH,
                intArrayOf(
                    0x59FFFFFF,
                    0x331E1E28,
                    0x8C0C0C12.toInt(),
                    0xB30A0A10.toInt(),
                ),
                floatArrayOf(0f, 0.38f, 0.72f, 1f),
                Shader.TileMode.CLAMP,
            )
            canvas.drawRoundRect(rect, radius, radius, paint)
            paint.shader = null
            drawThickGlass(canvas, cardW, cardH, radius)
        }
        PosterCardStyle.SOLID -> {
            val base = dim(palette[index % palette.size], 0.34f)
            paint.shader = LinearGradient(
                0f, 0f, cardW, cardH,
                intArrayOf(lighten(base, 1.35f), base),
                floatArrayOf(0f, 1f),
                Shader.TileMode.CLAMP,
            )
            canvas.drawRoundRect(rect, radius, radius, paint)
            paint.shader = null
        }
        PosterCardStyle.OUTLINE -> {
            paint.color = 0x8C0B0B12.toInt()
            canvas.drawRoundRect(rect, radius, radius, paint)
        }
        PosterCardStyle.MINIMAL -> {
            paint.color = 0x590B0B12.toInt()
            canvas.drawRoundRect(rect, radius, radius, paint)
        }
    }
    run {
        val sheenAlpha = if (style == PosterCardStyle.GLASS) 64 else 26
        val sheen = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            shader = LinearGradient(
                0f, 0f, cardW, cardH * 0.62f,
                intArrayOf(
                    ColorUtils.setAlphaComponent(Color.WHITE, sheenAlpha),
                    ColorUtils.setAlphaComponent(Color.WHITE, sheenAlpha / 3),
                    0x00FFFFFF,
                ),
                floatArrayOf(0f, 0.45f, 1f),
                Shader.TileMode.CLAMP,
            )
        }
        canvas.save()
        val clip = Path().apply { addRoundRect(rect, radius, radius, Path.Direction.CW) }
        canvas.clipPath(clip)
        canvas.drawRect(rect, sheen)
        canvas.restore()
    }
    paint.style = Paint.Style.STROKE
    paint.strokeWidth = (cardW * 0.0045f).coerceAtLeast(1f)
    paint.color = when (style) {
        PosterCardStyle.OUTLINE -> 0xE6FFFFFF.toInt()
        PosterCardStyle.GLASS -> 0x99FFFFFF.toInt()
        PosterCardStyle.MINIMAL -> 0x40FFFFFF
        else -> 0x59FFFFFF
    }
    canvas.drawRoundRect(rect, radius, radius, paint)
    if (style == PosterCardStyle.GLASS) {
        val inset = (cardW * 0.006f).coerceAtLeast(1f)
        paint.strokeWidth = (cardW * 0.0035f).coerceAtLeast(1f)
        paint.color = 0xB3FFFFFF.toInt()
        canvas.drawRoundRect(
            RectF(inset, inset, cardW - inset, cardH - inset),
            radius - inset, radius - inset, paint,
        )
    }
    paint.style = Paint.Style.FILL
    if (tilt3d != 0f) {
        val strength = (kotlin.math.abs(tilt3d) / 45f).coerceIn(0f, 1f)
        val darkAlpha = (strength * 92).roundToInt()
        val lightAlpha = (strength * 54).roundToInt()
        val shade = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            shader = LinearGradient(
                0f, 0f, cardW, 0f,
                if (tilt3d > 0f) {
                    intArrayOf(
                        ColorUtils.setAlphaComponent(Color.WHITE, lightAlpha),
                        0x00000000,
                        ColorUtils.setAlphaComponent(Color.BLACK, darkAlpha),
                    )
                } else {
                    intArrayOf(
                        ColorUtils.setAlphaComponent(Color.BLACK, darkAlpha),
                        0x00000000,
                        ColorUtils.setAlphaComponent(Color.WHITE, lightAlpha),
                    )
                },
                floatArrayOf(0f, 0.5f, 1f),
                Shader.TileMode.CLAMP,
            )
        }
        canvas.drawRoundRect(rect, radius, radius, shade)
    }

    val pad = cardW * 0.065f
    val artW = cardW - pad * 2f
    val belowArt = cardW * 0.485f
    val artH = minOf(artW, (cardH - pad - belowArt).coerceAtLeast(cardW * 0.30f))
    drawArtworkRect(canvas, artwork[song.videoId], song.title, pad, pad, artW, artH)

    val textW = cardW - pad * 2f
    var y = pad + artH + cardW * 0.108f
    val titlePaint = textPaint(cardW * 0.074f, Color.WHITE, bold = true)
    val artistPaint = textPaint(cardW * 0.056f, 0xD9FFFFFF.toInt())
    if (style == PosterCardStyle.GLASS || style == PosterCardStyle.MINIMAL ||
        style == PosterCardStyle.OUTLINE
    ) {
        titlePaint.setShadowLayer(cardW * 0.012f, 0f, cardW * 0.004f, 0x99000000.toInt())
        artistPaint.setShadowLayer(cardW * 0.010f, 0f, cardW * 0.003f, 0x99000000.toInt())
    }
    canvas.drawText(ellipsised(song.title, titlePaint, textW), pad, y, titlePaint)
    y += cardW * 0.080f
    val artistLine = song.artist.takeIf { it.isNotBlank() } ?: "LilyBloom Music"
    canvas.drawText(ellipsised(artistLine, artistPaint, textW), pad, y, artistPaint)

    // Progress stands still on the card, in the preview and in every
    // export alike: a poster is a moment in the song, not a player
    // counting through it. Each card rests at its own point, with the
    // song's own length beside it.
    y += cardW * 0.062f
    val duration = parseClock(song.durationText)
    val fraction = 0.22f + (index * 0.17f) % 0.5f
    val trackH = (cardW * 0.013f).coerceAtLeast(2f)
    paint.color = 0x47FFFFFF
    canvas.drawRoundRect(RectF(pad, y, pad + textW, y + trackH), trackH, trackH, paint)
    paint.color = accent
    canvas.drawRoundRect(
        RectF(pad, y, pad + textW * fraction, y + trackH), trackH, trackH, paint,
    )
    canvas.drawCircle(pad + textW * fraction, y + trackH / 2f, cardW * 0.016f, paint)
    y += cardW * 0.050f
    val timePaint = textPaint(cardW * 0.041f, 0xB3FFFFFF.toInt())
    canvas.drawText(formatClock(((duration ?: 210) * fraction).roundToInt()), pad, y, timePaint)
    val total = song.durationText?.takeIf { it.isNotBlank() } ?: formatClock(duration ?: 210)
    canvas.drawText(total, pad + textW - timePaint.measureText(total), y, timePaint)

    val controlsY = cardH - pad - cardW * 0.055f
    drawSkip(canvas, cardW * 0.30f, controlsY, cardW * 0.052f, forward = false)
    paint.color = accent
    canvas.drawCircle(cardW / 2f, controlsY, cardW * 0.075f, paint)
    paint.color = Color.WHITE
    val barW = cardW * 0.020f
    val barH = cardW * 0.068f
    canvas.drawRoundRect(
        RectF(cardW / 2f - barW * 1.55f, controlsY - barH / 2f,
            cardW / 2f - barW * 0.55f, controlsY + barH / 2f),
        barW / 2f, barW / 2f, paint,
    )
    canvas.drawRoundRect(
        RectF(cardW / 2f + barW * 0.55f, controlsY - barH / 2f,
            cardW / 2f + barW * 1.55f, controlsY + barH / 2f),
        barW / 2f, barW / 2f, paint,
    )
    drawSkip(canvas, cardW * 0.70f, controlsY, cardW * 0.052f, forward = true)
}

/** The glass card inside thick glass: a deep bevelled rim the content sits within, drawn once
 * into the cached card face so the preview and every export blit it for free. */
internal fun PosterRenderer.drawThickGlass(canvas: Canvas, cardW: Float, cardH: Float, radius: Float) {
    val rect = RectF(0f, 0f, cardW, cardH)
    val clip = Path().apply { addRoundRect(rect, radius, radius, Path.Direction.CW) }
    canvas.save()
    canvas.clipPath(clip)
    val band = cardW * 0.030f
    val bandPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeWidth = band * 2f
        shader = LinearGradient(
            0f, 0f, cardW * 0.4f, cardH,
            intArrayOf(0x66FFFFFF, 0x1AFFFFFF, 0x14000000, 0x40000000),
            floatArrayOf(0f, 0.35f, 0.72f, 1f),
            Shader.TileMode.CLAMP,
        )
    }
    canvas.drawRoundRect(rect, radius, radius, bandPaint)
    val inner = band
    val refract = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeWidth = (cardW * 0.004f).coerceAtLeast(1f)
        shader = LinearGradient(
            0f, 0f, cardW, cardH,
            intArrayOf(0xCCFFFFFF.toInt(), 0x33FFFFFF, 0x59FFFFFF),
            floatArrayOf(0f, 0.55f, 1f),
            Shader.TileMode.CLAMP,
        )
    }
    canvas.drawRoundRect(
        RectF(inner, inner, cardW - inner, cardH - inner),
        (radius - inner).coerceAtLeast(1f), (radius - inner).coerceAtLeast(1f),
        refract,
    )
    val innerShade = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeWidth = (cardW * 0.010f).coerceAtLeast(1f)
        color = 0x26000000
    }
    val shadeInset = inner + cardW * 0.008f
    canvas.drawRoundRect(
        RectF(shadeInset, shadeInset, cardW - shadeInset, cardH - shadeInset),
        (radius - shadeInset).coerceAtLeast(1f),
        (radius - shadeInset).coerceAtLeast(1f),
        innerShade,
    )
    val specular = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        shader = LinearGradient(
            0f, 0f, cardW * 0.85f, cardH * 0.42f,
            intArrayOf(0x59FFFFFF, 0x14FFFFFF, 0x00FFFFFF),
            floatArrayOf(0f, 0.45f, 1f),
            Shader.TileMode.CLAMP,
        )
    }
    canvas.drawRect(0f, 0f, cardW, cardH * 0.42f, specular)
    val caustic = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        shader = RadialGradient(
            cardW * 0.5f, cardH * 1.02f, cardW * 0.62f,
            intArrayOf(0x2EFFFFFF, 0x00FFFFFF),
            floatArrayOf(0f, 1f),
            Shader.TileMode.CLAMP,
        )
    }
    canvas.drawCircle(cardW * 0.5f, cardH * 1.02f, cardW * 0.62f, caustic)
    canvas.restore()
    val rim = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeWidth = (cardW * 0.006f).coerceAtLeast(1f)
        shader = LinearGradient(
            0f, 0f, 0f, cardH,
            intArrayOf(0xE6FFFFFF.toInt(), 0x4DFFFFFF, 0x80FFFFFF.toInt()),
            floatArrayOf(0f, 0.5f, 1f),
            Shader.TileMode.CLAMP,
        )
    }
    val rimInset = rim.strokeWidth / 2f
    canvas.drawRoundRect(
        RectF(rimInset, rimInset, cardW - rimInset, cardH - rimInset),
        radius - rimInset, radius - rimInset, rim,
    )
}

/** One card's animated finish over its face, clipped to the card's own rounded shape and. */
internal fun PosterRenderer.drawCardEffect(
    canvas: Canvas,
    frame: CardFrame,
    index: Int,
    timeSeconds: Float,
) {
    val transform = scene.cardTransforms[frame.videoId] ?: PosterCardTransform()
    val effect = transform.resolvedEffect(scene.design)
    if (effect == PosterCardEffect.NONE) return
    val intensity = transform.resolvedEffectIntensity(scene.design)
    if (intensity <= 0f) return
    val speed = transform.resolvedEffectSpeed(scene.design)
    val cardW = frame.width
    val cardH = frame.height
    val radius = cardW * 0.075f
    val rect = RectF(0f, 0f, cardW, cardH)
    val t = timeSeconds * speed + index * 0.83f
    canvas.save()
    clipPath.reset()
    clipPath.addRoundRect(rect, radius, radius, Path.Direction.CW)
    canvas.clipPath(clipPath)
    when (effect) {
        PosterCardEffect.NONE -> Unit
        PosterCardEffect.GLASS_SHINE -> drawGlassShine(canvas, cardW, cardH, t, intensity)
        PosterCardEffect.BUBBLES -> drawCardBubbles(canvas, cardW, cardH, t, intensity, index)
        PosterCardEffect.HOLOGRAM -> drawHologram(canvas, cardW, cardH, t, intensity)
        PosterCardEffect.RIM -> drawRimLight(canvas, rect, radius, cardW, t, intensity)
        PosterCardEffect.MATTE -> drawMatte(canvas, rect, radius, cardW, cardH, intensity)
    }
    canvas.restore()
    if (effect == PosterCardEffect.RIM) {
        drawRimGlow(canvas, rect, radius, cardW, t, intensity)
    }
}

/** A band of light looping diagonally across the card. */
internal fun PosterRenderer.drawGlassShine(
    canvas: Canvas,
    cardW: Float,
    cardH: Float,
    t: Float,
    intensity: Float,
) {
    val phase = ((t / 3.2f + 0.35f) % 1f + 1f) % 1f
    val travel = -0.55f + phase * 2.1f
    val centerX = cardW * travel
    val band = cardW * 0.34f
    val peak = (120 * intensity).roundToInt().coerceIn(0, 255)
    canvas.save()
    canvas.rotate(-16f, cardW / 2f, cardH / 2f)
    val paint = effectPaint.apply {
        style = Paint.Style.FILL
        shader = LinearGradient(
            centerX - band, 0f, centerX + band, 0f,
            intArrayOf(
                0x00FFFFFF,
                ColorUtils.setAlphaComponent(Color.WHITE, peak / 3),
                ColorUtils.setAlphaComponent(Color.WHITE, peak),
                ColorUtils.setAlphaComponent(Color.WHITE, peak / 3),
                0x00FFFFFF,
            ),
            floatArrayOf(0f, 0.34f, 0.5f, 0.66f, 1f),
            Shader.TileMode.CLAMP,
        )
    }
    canvas.drawRect(centerX - band, -cardH * 0.35f, centerX + band, cardH * 1.35f, paint)
    val thinBand = cardW * 0.07f
    val thinX = centerX + band * 1.25f
    paint.shader = LinearGradient(
        thinX - thinBand, 0f, thinX + thinBand, 0f,
        intArrayOf(
            0x00FFFFFF,
            ColorUtils.setAlphaComponent(Color.WHITE, peak / 2),
            0x00FFFFFF,
        ),
        floatArrayOf(0f, 0.5f, 1f),
        Shader.TileMode.CLAMP,
    )
    canvas.drawRect(thinX - thinBand, -cardH * 0.35f, thinX + thinBand, cardH * 1.35f, paint)
    paint.shader = null
    canvas.restore()
}

/** Soft bubbles rising inside the card and looping back to the foot. */
internal fun PosterRenderer.drawCardBubbles(
    canvas: Canvas,
    cardW: Float,
    cardH: Float,
    t: Float,
    intensity: Float,
    index: Int,
) {
    val count = (10 + 14 * intensity).roundToInt()
    val fill = effectPaint.apply { style = Paint.Style.FILL; shader = null }
    val rim = effectPaint2.apply { style = Paint.Style.STROKE; shader = null }
    for (i in 0 until count) {
        val seedA = fract(sin((i * 127.1f + index * 311.7f)) * 43758.547f)
        val seedB = fract(sin((i * 269.5f + index * 183.3f)) * 28001.838f)
        val seedC = fract(sin((i * 113.5f + index * 271.9f)) * 12543.123f)
        val radius = cardW * (0.016f + seedC * 0.042f)
        val riseRate = 0.05f + seedB * 0.075f
        val yShare = 1f - fract(seedA + t * riseRate)
        val wobble = sin(t * (1.1f + seedB) + i * 1.7f) * cardW * 0.012f
        val x = cardW * (0.08f + seedB * 0.84f) + wobble
        val y = cardH * yShare
        val fade = sin(yShare * PI.toFloat()).coerceIn(0f, 1f)
        val alpha = ((36 + 90 * seedC) * intensity * fade).roundToInt()
            .coerceIn(0, 255)
        if (alpha <= 0) continue
        fill.shader = RadialGradient(
            x - radius * 0.35f, y - radius * 0.35f, radius * 1.25f,
            intArrayOf(
                ColorUtils.setAlphaComponent(Color.WHITE, alpha / 2),
                ColorUtils.setAlphaComponent(accent, alpha / 3),
                ColorUtils.setAlphaComponent(Color.WHITE, 0),
            ),
            floatArrayOf(0f, 0.72f, 1f),
            Shader.TileMode.CLAMP,
        )
        canvas.drawCircle(x, y, radius, fill)
        rim.color = ColorUtils.setAlphaComponent(Color.WHITE, alpha)
        rim.strokeWidth = (cardW * 0.0035f).coerceAtLeast(1f)
        canvas.drawCircle(x, y, radius, rim)
        fill.shader = null
        fill.color = ColorUtils.setAlphaComponent(Color.WHITE, (alpha * 1.4f).roundToInt().coerceIn(0, 255))
        canvas.drawCircle(
            x - radius * 0.38f, y - radius * 0.42f,
            (radius * 0.20f).coerceAtLeast(1f), fill,
        )
    }
}

/** Iridescent foil: a rainbow wash whose hues travel with time under fine diagonal lines. */
internal fun PosterRenderer.drawHologram(
    canvas: Canvas,
    cardW: Float,
    cardH: Float,
    t: Float,
    intensity: Float,
) {
    val alpha = (64 * intensity).roundToInt().coerceIn(0, 255)
    val hueBase = (t * 36f) % 360f
    val colours = IntArray(6) { step ->
        val hsl = floatArrayOf((hueBase + step * 60f) % 360f, 0.85f, 0.68f)
        ColorUtils.setAlphaComponent(ColorUtils.HSLToColor(hsl), alpha)
    }
    val paint = effectPaint.apply {
        style = Paint.Style.FILL
        shader = LinearGradient(
            -cardW * 0.4f + (0.5f + 0.5f * sin(t * 0.35f)) * cardW * 0.8f, 0f,
            cardW * 1.2f, cardH,
            colours,
            floatArrayOf(0f, 0.2f, 0.4f, 0.6f, 0.8f, 1f),
            Shader.TileMode.CLAMP,
        )
    }
    canvas.drawRect(0f, 0f, cardW, cardH, paint)
    val linePaint = effectPaint2.apply {
        style = Paint.Style.STROKE
        shader = null
        color = ColorUtils.setAlphaComponent(
            Color.WHITE, (34 * intensity).roundToInt().coerceIn(0, 255),
        )
        strokeWidth = (cardW * 0.004f).coerceAtLeast(1f)
    }
    val spacing = cardW * 0.09f
    val drift = (t * cardW * 0.03f) % spacing
    var x = -cardH * 0.5f + drift
    while (x < cardW + cardH * 0.5f) {
        canvas.drawLine(x, cardH, x + cardH * 0.5f, 0f, linePaint)
        x += spacing
    }
    val streakX = cardW * (0.5f + 0.34f * sin(t * 0.7f))
    val streak = effectPaint.apply {
        style = Paint.Style.FILL
        shader = LinearGradient(
            streakX - cardW * 0.22f, 0f, streakX + cardW * 0.22f, 0f,
            intArrayOf(
                0x00FFFFFF,
                ColorUtils.setAlphaComponent(
                    Color.WHITE, (52 * intensity).roundToInt().coerceIn(0, 255),
                ),
                0x00FFFFFF,
            ),
            floatArrayOf(0f, 0.5f, 1f),
            Shader.TileMode.CLAMP,
        )
    }
    canvas.drawRect(0f, 0f, cardW, cardH, streak)
    streak.shader = null
}

/** The bright inner rim: accent light running around the edge. */
internal fun PosterRenderer.drawRimLight(
    canvas: Canvas,
    rect: RectF,
    radius: Float,
    cardW: Float,
    t: Float,
    intensity: Float,
) {
    val pulse = 0.78f + 0.22f * sin(t * 1.9f)
    val paint = effectPaint.apply {
        style = Paint.Style.STROKE
        shader = LinearGradient(
            0f, 0f, rect.width(), rect.height(),
            intArrayOf(
                ColorUtils.setAlphaComponent(
                    Color.WHITE, (200 * intensity * pulse).roundToInt().coerceIn(0, 255),
                ),
                ColorUtils.setAlphaComponent(
                    accent, (170 * intensity * pulse).roundToInt().coerceIn(0, 255),
                ),
                ColorUtils.setAlphaComponent(
                    Color.WHITE, (90 * intensity * pulse).roundToInt().coerceIn(0, 255),
                ),
                ColorUtils.setAlphaComponent(
                    accent, (190 * intensity * pulse).roundToInt().coerceIn(0, 255),
                ),
            ),
            floatArrayOf(0f, 0.38f, 0.68f, 1f),
            Shader.TileMode.CLAMP,
        )
    }
    val inset = cardW * 0.008f
    paint.strokeWidth = (cardW * 0.010f).coerceAtLeast(1.5f)
    canvas.drawRoundRect(
        RectF(inset, inset, rect.width() - inset, rect.height() - inset),
        radius - inset, radius - inset, paint,
    )
    val innerInset = cardW * 0.026f
    paint.strokeWidth = (cardW * 0.004f).coerceAtLeast(1f)
    canvas.drawRoundRect(
        RectF(innerInset, innerInset, rect.width() - innerInset, rect.height() - innerInset),
        radius - innerInset, radius - innerInset, paint,
    )
}

/** The rim's outer glow, feathered layers hugging the silhouette. */
internal fun PosterRenderer.drawRimGlow(
    canvas: Canvas,
    rect: RectF,
    radius: Float,
    cardW: Float,
    t: Float,
    intensity: Float,
) {
    val pulse = 0.78f + 0.22f * sin(t * 1.9f)
    val paint = effectPaint.apply {
        style = Paint.Style.STROKE
        shader = null
    }
    val layers = listOf(0.030f to 26, 0.020f to 44, 0.011f to 74)
    for ((grow, alpha) in layers) {
        val expand = cardW * grow
        paint.color = ColorUtils.setAlphaComponent(
            accent, (alpha * intensity * pulse).roundToInt().coerceIn(0, 255),
        )
        paint.strokeWidth = (cardW * 0.012f).coerceAtLeast(1.5f)
        canvas.drawRoundRect(
            RectF(-expand, -expand, rect.width() + expand, rect.height() + expand),
            radius + expand, radius + expand, paint,
        )
    }
}

/** A matte laminate over the whole card: a flat soft veil that takes the gloss down. */
internal fun PosterRenderer.drawMatte(
    canvas: Canvas,
    rect: RectF,
    radius: Float,
    cardW: Float,
    cardH: Float,
    intensity: Float,
) {
    // The matte finish never moves: only its intensity speaks, and
    // that in fortieths. Held as an overlay per card size bucket
    // and blitted, instead of a full-card gradient and two stroked
    // rims re-rasterised on every preview and export frame.
    val bucketW = ((cardW / 8f).roundToInt() * 8).coerceAtLeast(8)
    val bucketH = ((cardH / 8f).roundToInt() * 8).coerceAtLeast(8)
    val key = listOf<Any?>(bucketW, bucketH, (intensity * 40f).roundToInt())
    var layer = matteCache[key]
    if (layer == null) {
        layer = Bitmap.createBitmap(bucketW, bucketH, Bitmap.Config.ARGB_8888)
        drawMatteLayer(
            Canvas(layer),
            RectF(0f, 0f, bucketW.toFloat(), bucketH.toFloat()),
            bucketW * 0.075f,
            bucketW.toFloat(),
            bucketH.toFloat(),
            (intensity * 40f).roundToInt() / 40f,
        )
        matteCache[key] = layer
        while (matteCache.size > 4) {
            val eldest = matteCache.entries.iterator()
            if (!eldest.hasNext()) break
            eldest.next()
            eldest.remove()
        }
    }
    cardRect.set(0f, 0f, cardW, cardH)
    canvas.drawBitmap(layer, null, cardRect, blitPaint)
}

internal fun PosterRenderer.drawMatteLayer(
    canvas: Canvas,
    rect: RectF,
    radius: Float,
    cardW: Float,
    cardH: Float,
    intensity: Float,
) {
    val veil = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        shader = LinearGradient(
            0f, 0f, cardW * 0.3f, cardH,
            intArrayOf(
                ColorUtils.setAlphaComponent(
                    0xFFF2EDE4.toInt(),
                    (52 * intensity).roundToInt().coerceIn(0, 255),
                ),
                ColorUtils.setAlphaComponent(
                    0xFFD8D2C8.toInt(),
                    (30 * intensity).roundToInt().coerceIn(0, 255),
                ),
                ColorUtils.setAlphaComponent(
                    0xFF8E8A84.toInt(),
                    (44 * intensity).roundToInt().coerceIn(0, 255),
                ),
            ),
            floatArrayOf(0f, 0.55f, 1f),
            Shader.TileMode.CLAMP,
        )
    }
    canvas.drawRoundRect(rect, radius, radius, veil)
    val edge = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        color = ColorUtils.setAlphaComponent(
            Color.BLACK, (58 * intensity).roundToInt().coerceIn(0, 255),
        )
        strokeWidth = (cardW * 0.020f).coerceAtLeast(2f)
    }
    val inset = cardW * 0.010f
    canvas.drawRoundRect(
        RectF(inset, inset, cardW - inset, cardH - inset),
        radius - inset, radius - inset, edge,
    )
    val topLight = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        color = ColorUtils.setAlphaComponent(
            Color.WHITE, (36 * intensity).roundToInt().coerceIn(0, 255),
        )
        strokeWidth = (cardW * 0.004f).coerceAtLeast(1f)
    }
    val topInset = cardW * 0.024f
    canvas.drawRoundRect(
        RectF(topInset, topInset, cardW - topInset, cardH - topInset),
        radius - topInset, radius - topInset, topLight,
    )
}

/** The fractional part, always in 0 to 1, for hash layouts. */
internal fun PosterRenderer.fract(value: Float): Float = value - kotlin.math.floor(value)

/** A skip glyph: a bar and a triangle pointing the way it skips. */
internal fun PosterRenderer.drawSkip(canvas: Canvas, centerX: Float, centerY: Float, size: Float, forward: Boolean) {
    val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = 0xF2FFFFFF.toInt() }
    val direction = if (forward) 1f else -1f
    val barX = centerX + direction * size * 0.72f
    canvas.drawRoundRect(
        RectF(barX - size * 0.13f, centerY - size * 0.78f,
            barX + size * 0.13f, centerY + size * 0.78f),
        size * 0.10f, size * 0.10f, paint,
    )
    val path = Path().apply {
        moveTo(centerX - direction * size * 0.62f, centerY - size * 0.78f)
        lineTo(centerX + direction * size * 0.48f, centerY)
        lineTo(centerX - direction * size * 0.62f, centerY + size * 0.78f)
        close()
    }
    canvas.drawPath(path, paint)
}

/** The sleeve cropped to a wide rounded frame, or a lettered tile. */
internal fun PosterRenderer.drawArtworkRect(
    canvas: Canvas,
    bitmap: Bitmap?,
    fallback: String,
    x: Float,
    y: Float,
    width: Float,
    height: Float,
) {
    val bounds = RectF(x, y, x + width, y + height)
    val radius = width * 0.055f
    val paint = Paint(Paint.ANTI_ALIAS_FLAG)
    if (bitmap != null) {
        val scale = maxOf(width / bitmap.width, height / bitmap.height)
        val matrix = Matrix().apply {
            setScale(scale, scale)
            postTranslate(
                x - (bitmap.width * scale - width) / 2f,
                y - (bitmap.height * scale - height) / 2f,
            )
        }
        paint.shader = BitmapShader(bitmap, Shader.TileMode.CLAMP, Shader.TileMode.CLAMP)
            .apply { setLocalMatrix(matrix) }
        canvas.drawRoundRect(bounds, radius, radius, paint)
        paint.shader = null
    } else {
        val hue = (fallback.hashCode().toFloat() % 360f + 360f) % 360f
        paint.color = ColorUtils.HSLToColor(floatArrayOf(hue, 0.5f, 0.34f))
        canvas.drawRoundRect(bounds, radius, radius, paint)
        val letter = fallback.trim().firstOrNull()?.uppercase() ?: "L"
        val letterPaint = textPaint(height * 0.42f, Color.WHITE, bold = true)
        canvas.drawText(
            letter,
            x + (width - letterPaint.measureText(letter)) / 2f,
            y + height * 0.66f,
            letterPaint,
        )
    }
    paint.style = Paint.Style.STROKE
    paint.strokeWidth = (width * 0.0035f).coerceAtLeast(1f)
    paint.color = 0x33FFFFFF
    canvas.drawRoundRect(bounds, radius, radius, paint)
    paint.style = Paint.Style.FILL
}
