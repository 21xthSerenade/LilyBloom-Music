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
