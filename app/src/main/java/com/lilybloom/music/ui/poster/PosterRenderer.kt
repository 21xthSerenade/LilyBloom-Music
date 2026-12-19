package com.lilybloom.music.ui.poster

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.RadialGradient
import android.graphics.RectF
import android.graphics.Shader
import androidx.core.content.res.ResourcesCompat
import androidx.core.graphics.ColorUtils
import com.lilybloom.music.R
import com.lilybloom.music.ui.replay.Fonts
import com.lilybloom.music.ui.replay.drawArtwork
import com.lilybloom.music.ui.replay.ellipsised
import com.lilybloom.music.ui.replay.loadBitmap
import kotlin.math.PI
import kotlin.math.roundToInt
import kotlin.math.sin
import kotlin.random.Random

/**
 * Draws a [PosterScene] to a bitmap, at any size and at any moment of its
 * animation. The same drawing backs the editor preview, the saved image, the
 * moving photo and every frame of the exported video, so what the user sees
 * is what leaves the app.
 *
 * Drawn with a software canvas for the same reason the Replay poster and the
 * lyrics card are: it renders identically from API 26 up, including into the
 * overlay bitmap the video exporter hands to Media3.
 */
internal class PosterRenderer(
    private val context: Context,
    private val scene: PosterScene,
    /** Sleeve bitmaps by song video id; a missing one draws a lettered tile. */
    private val artwork: Map<String, Bitmap>,
) {
    private val fonts = Fonts(context)
    private val palette: List<Int> = run {
        val lead = scene.songs.firstNotNullOfOrNull { artwork[it.videoId] }
        com.lilybloom.music.ui.replay.paletteOf(lead).map { rotateHue(it, scene.design.hueShift) }
    }
    private var blurredArtwork: Bitmap? = null
    private var grainTile: Bitmap? = null

    enum class Mode {
        /** Background, cards, person, effect and watermark: the finished poster. */
        FULL,

        /** Only the background, as the still base under a video overlay. */
        BACKGROUND,

        /** Cards, person, effect and watermark on transparency, over a video. */
        OVERLAY,
    }

    fun render(width: Int, height: Int, timeSeconds: Float = 0f, mode: Mode = Mode.FULL): Bitmap {
        val bitmap = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
        renderInto(bitmap, timeSeconds, mode)
        return bitmap
    }

    fun renderInto(bitmap: Bitmap, timeSeconds: Float = 0f, mode: Mode = Mode.FULL) {
        val canvas = Canvas(bitmap)
        val w = bitmap.width.toFloat()
        val h = bitmap.height.toFloat()
        canvas.drawColor(Color.TRANSPARENT, android.graphics.PorterDuff.Mode.CLEAR)
        if (mode != Mode.OVERLAY) drawBackground(canvas, w, h)
        if (mode == Mode.BACKGROUND) return
        if (scene.design.effect == PosterEffect.GLOW) drawGlow(canvas, w, h, timeSeconds)
        drawCards(canvas, w, h, timeSeconds)
        if (scene.personInFront) scene.person?.let { drawPerson(canvas, it, w, h) }
        drawEffect(canvas, w, h, timeSeconds)
        if (scene.watermark) drawWatermark(canvas, w, h)
    }

    // ---- Background -------------------------------------------------------

    private fun drawBackground(canvas: Canvas, w: Float, h: Float) {
        val photo = scene.photo
        if (scene.photoBehind && photo != null) {
            drawCover(canvas, photo, w, h)
            // A light scrim keeps white card type legible over a bright photo.
            canvas.drawColor(0x33000000)
            return
        }
        when (scene.design.background) {
            PosterBackground.GRADIENT -> {
                val paint = Paint().apply {
                    shader = LinearGradient(
                        0f, 0f, w, h,
                        intArrayOf(palette[0], palette[2], palette[1]),
                        floatArrayOf(0f, 0.55f, 1f),
                        Shader.TileMode.CLAMP,
                    )
                }
                canvas.drawRect(0f, 0f, w, h, paint)
            }
            PosterBackground.MESH -> {
                canvas.drawColor(dim(palette[0], 0.55f))
                val anchors = listOf(0.18f to 0.14f, 0.86f to 0.24f, 0.74f to 0.72f, 0.14f to 0.86f)
                val paint = Paint(Paint.ANTI_ALIAS_FLAG)
                palette.forEachIndexed { index, color ->
                    val (fx, fy) = anchors[index % anchors.size]
                    paint.shader = RadialGradient(
                        w * fx, h * fy, maxOf(w, h) * 0.72f,
                        intArrayOf(ColorUtils.setAlphaComponent(color, 215), ColorUtils.setAlphaComponent(color, 0)),
                        floatArrayOf(0f, 1f),
                        Shader.TileMode.CLAMP,
                    )
                    canvas.drawCircle(w * fx, h * fy, maxOf(w, h) * 0.72f, paint)
                }
                paint.shader = null
                canvas.drawColor(0x2E000000)
            }
            PosterBackground.BLURRED_ARTWORK -> {
                val blurred = blurredArtwork ?: makeBlurredArtwork()?.also { blurredArtwork = it }
                if (blurred != null) {
                    drawCover(canvas, blurred, w, h)
                    canvas.drawColor(0x59000000)
                } else {
                    canvas.drawColor(dim(palette[0], 0.6f))
                }
            }
            PosterBackground.DARK -> canvas.drawColor(0xFF0B0B10.toInt())
            PosterBackground.LIGHT -> canvas.drawColor(0xFFF6F4EF.toInt())
            PosterBackground.PHOTO -> canvas.drawColor(dim(palette[0], 0.6f))
        }
    }

    /** The lead sleeve shrunk to a handful of pixels and stretched back: a blur. */
    private fun makeBlurredArtwork(): Bitmap? {
        val lead = scene.songs.firstNotNullOfOrNull { artwork[it.videoId] } ?: return null
        val small = Bitmap.createScaledBitmap(lead, 24, 24, true)
        return Bitmap.createScaledBitmap(small, 240, 240, true)
    }

    private fun drawCover(canvas: Canvas, bitmap: Bitmap, w: Float, h: Float) {
        val scale = maxOf(w / bitmap.width, h / bitmap.height)
        val dw = bitmap.width * scale
        val dh = bitmap.height * scale
        val dst = RectF((w - dw) / 2f, (h - dh) / 2f, (w + dw) / 2f, (h + dh) / 2f)
        canvas.drawBitmap(bitmap, null, dst, Paint(Paint.FILTER_BITMAP_FLAG))
    }

    // ---- Cards ------------------------------------------------------------

    private data class CardBox(val x: Float, val y: Float, val width: Float, val height: Float)

    private fun cardBoxes(w: Float, h: Float): List<CardBox> {
        val count = scene.songs.size.coerceAtLeast(1)
        val wide = w > h
        val cardW = if (wide) w * 0.46f else w * 0.74f
        val cardH = cardW * 0.30f
        val top = h * 0.07f
        val bottom = when {
            wide -> h * 0.90f
            scene.personInFront || scene.photoBehind -> h * 0.60f
            else -> h * 0.88f
        }
        val room = (bottom - top).coerceAtLeast(cardH)
        val step = if (count == 1) 0f else minOf(cardH * 1.18f, (room - cardH) / (count - 1).coerceAtLeast(1))
        val totalH = cardH + step * (count - 1)
        val startY = top + (room - totalH) / 2f
        val random = Random(scene.design.seed)
        return List(count) { index ->
            val sway = (random.nextFloat() - 0.5f) * w * 0.10f * scene.design.scatter
            val baseX = when {
                wide -> w * 0.05f
                index % 2 == 0 -> w * 0.07f
                else -> w - cardW - w * 0.07f
            }
            CardBox(baseX + sway, startY + step * index, cardW, cardH)
        }
    }

    private fun drawCards(canvas: Canvas, w: Float, h: Float, timeSeconds: Float) {
        val boxes = cardBoxes(w, h)
        val random = Random(scene.design.seed + 7)
        scene.songs.forEachIndexed { index, song ->
            val box = boxes[index]
            val tilt = (random.nextFloat() - 0.5f) * 7f * scene.design.scatter +
                sin(timeSeconds * 0.9f + index * 1.7f) * 0.7f
            val bob = sin(timeSeconds * (2f * PI.toFloat() / 3.2f) + index * 1.3f) * h * 0.007f
            canvas.save()
            canvas.translate(box.x + box.width / 2f, box.y + box.height / 2f + bob)
            canvas.rotate(tilt)
            canvas.translate(-box.width / 2f, -box.height / 2f)
            drawCard(canvas, box, index, timeSeconds)
            canvas.restore()
        }
    }

    private fun drawCard(canvas: Canvas, box: CardBox, index: Int, timeSeconds: Float) {
        val song = scene.songs[index]
        val radius = box.height * 0.24f
        val rect = RectF(0f, 0f, box.width, box.height)
        val darkText = scene.design.background == PosterBackground.LIGHT && !scene.photoBehind
        val paint = Paint(Paint.ANTI_ALIAS_FLAG)
        when (scene.design.cardStyle) {
            PosterCardStyle.GLASS -> {
                paint.color = 0x24000000
                canvas.drawRoundRect(RectF(0f, box.height * 0.05f, box.width, box.height * 1.05f), radius, radius, paint)
                paint.color = if (darkText) 0xB8FFFFFF.toInt() else 0x33FFFFFF
                canvas.drawRoundRect(rect, radius, radius, paint)
                paint.style = Paint.Style.STROKE
                paint.strokeWidth = box.height * 0.012f
                paint.color = if (darkText) 0x33000000 else 0x59FFFFFF
                canvas.drawRoundRect(rect, radius, radius, paint)
                paint.style = Paint.Style.FILL
            }
            PosterCardStyle.SOLID -> {
                paint.color = 0x33000000
                canvas.drawRoundRect(RectF(0f, box.height * 0.05f, box.width, box.height * 1.05f), radius, radius, paint)
                paint.color = if (index % 2 == 0) 0xF214141C.toInt() else 0xF2FFFFFF.toInt()
                canvas.drawRoundRect(rect, radius, radius, paint)
            }
            PosterCardStyle.OUTLINE -> {
                paint.style = Paint.Style.STROKE
                paint.strokeWidth = box.height * 0.02f
                paint.color = if (darkText) 0xB3000000.toInt() else 0xD9FFFFFF.toInt()
                canvas.drawRoundRect(rect, radius, radius, paint)
                paint.style = Paint.Style.FILL
            }
            PosterCardStyle.MINIMAL -> Unit
        }

        val solidLight = scene.design.cardStyle == PosterCardStyle.SOLID && index % 2 != 0
        val titleColor = if (darkText || solidLight) 0xFF14141C.toInt() else Color.WHITE
        val artistColor = if (darkText || solidLight) 0x9914141C.toInt() else 0xC7FFFFFF.toInt()

        val pad = box.height * 0.14f
        val artSize = box.height - pad * 2f
        drawArtwork(canvas, artwork[song.videoId], song.title, pad, pad, artSize, circular = false)

        val textX = pad + artSize + box.height * 0.16f
        val barsW = box.height * 0.52f
        val textW = (box.width - textX - barsW - pad).coerceAtLeast(box.width * 0.2f)
        val titlePaint = fonts.body(box.height * 0.21f, titleColor, bold = true)
        if (scene.design.cardStyle == PosterCardStyle.MINIMAL) {
            titlePaint.setShadowLayer(box.height * 0.03f, 0f, box.height * 0.015f, 0x99000000.toInt())
        }
        canvas.drawText(
            ellipsised(song.title, titlePaint, textW),
            textX, box.height * 0.44f, titlePaint,
        )
        val artistPaint = fonts.body(box.height * 0.165f, artistColor)
        if (scene.design.cardStyle == PosterCardStyle.MINIMAL) {
            artistPaint.setShadowLayer(box.height * 0.03f, 0f, box.height * 0.015f, 0x99000000.toInt())
        }
        val artistLine = listOfNotNull(
            song.artist.takeIf { it.isNotBlank() },
            song.durationText?.takeIf { it.isNotBlank() },
        ).joinToString(" · ")
        canvas.drawText(ellipsised(artistLine, artistPaint, textW), textX, box.height * 0.72f, artistPaint)

        // A small equaliser, moving with the poster's clock.
        val barPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = if (darkText || solidLight) 0xFF14141C.toInt() else Color.WHITE
            alpha = 220
        }
        val bars = 4
        val barW = box.height * 0.055f
        val gap = box.height * 0.045f
        val barsX = box.width - pad - bars * barW - (bars - 1) * gap
        for (bar in 0 until bars) {
            val level = 0.35f + 0.65f * (0.5f + 0.5f * sin(timeSeconds * 5.2f + index * 2.1f + bar * 1.4f))
            val barH = box.height * 0.42f * level
            val x = barsX + bar * (barW + gap)
            canvas.drawRoundRect(
                RectF(x, box.height / 2f - barH / 2f, x + barW, box.height / 2f + barH / 2f),
                barW / 2f, barW / 2f, barPaint,
            )
        }
    }

    // ---- Person, effects, watermark ----------------------------------------

    private fun drawPerson(canvas: Canvas, person: Bitmap, w: Float, h: Float) {
        val wide = w > h
        var personH = h * (if (wide) 0.94f else 0.68f) * scene.personSize
        var personW = personH * person.width / person.height.coerceAtLeast(1)
        val maxW = w * 0.96f
        if (personW > maxW) {
            personW = maxW
            personH = personW * person.height / person.width.coerceAtLeast(1)
        }
        val centerX = w / 2f + scene.personShift * w + if (wide) w * 0.16f else 0f
        val left = centerX - personW / 2f
        val top = h - personH + h * 0.015f
        // A soft pool of shadow where they meet the foot of the poster.
        val shadow = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            shader = RadialGradient(
                centerX, h * 0.985f, personW * 0.42f,
                intArrayOf(0x59000000, 0x00000000),
                floatArrayOf(0f, 1f),
                Shader.TileMode.CLAMP,
            )
        }
        canvas.drawOval(
            RectF(centerX - personW * 0.42f, h * 0.94f, centerX + personW * 0.42f, h * 1.03f),
            shadow,
        )
        canvas.drawBitmap(
            person, null,
            RectF(left, top, left + personW, top + personH),
            Paint(Paint.FILTER_BITMAP_FLAG or Paint.ANTI_ALIAS_FLAG),
        )
    }

    private fun drawGlow(canvas: Canvas, w: Float, h: Float, timeSeconds: Float) {
        val pulse = 0.85f + 0.15f * sin(timeSeconds * 1.6f)
        val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            shader = RadialGradient(
                w / 2f + scene.personShift * w, h * 0.72f, maxOf(w, h) * 0.55f * pulse,
                intArrayOf(ColorUtils.setAlphaComponent(palette[1], 120), ColorUtils.setAlphaComponent(palette[1], 0)),
                floatArrayOf(0f, 1f),
                Shader.TileMode.CLAMP,
            )
        }
        canvas.drawCircle(w / 2f + scene.personShift * w, h * 0.72f, maxOf(w, h) * 0.55f * pulse, paint)
    }

    private fun drawEffect(canvas: Canvas, w: Float, h: Float, timeSeconds: Float) {
        when (scene.design.effect) {
            PosterEffect.NONE, PosterEffect.GLOW -> Unit
            PosterEffect.VIGNETTE -> {
                val paint = Paint().apply {
                    shader = RadialGradient(
                        w / 2f, h / 2f, maxOf(w, h) * 0.72f,
                        intArrayOf(0x00000000, 0x73000000),
                        floatArrayOf(0.55f, 1f),
                        Shader.TileMode.CLAMP,
                    )
                }
                canvas.drawRect(0f, 0f, w, h, paint)
            }
            PosterEffect.GRAIN -> {
                val tile = grainTile ?: makeGrainTile().also { grainTile = it }
                val paint = Paint().apply { alpha = 26 }
                val shift = ((timeSeconds * 12).roundToInt() % 64)
                var y = -shift
                while (y < h) {
                    var x = -shift
                    while (x < w) {
                        canvas.drawBitmap(tile, x.toFloat(), y.toFloat(), paint)
                        x += tile.width
                    }
                    y += tile.height
                }
            }
            PosterEffect.SPARKLES -> {
                val random = Random(scene.design.seed + 99)
                val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.WHITE }
                repeat(42) { index ->
                    val x = random.nextFloat() * w
                    val y = random.nextFloat() * h
                    val twinkle = 0.5f + 0.5f * sin(timeSeconds * 2.4f + index * 1.9f)
                    paint.alpha = (40 + 180 * twinkle).roundToInt()
                    val r = (0.004f + random.nextFloat() * 0.006f) * w * (0.6f + twinkle * 0.7f)
                    canvas.drawCircle(x, y, r, paint)
                    canvas.drawRect(x - r * 2.6f, y - r * 0.28f, x + r * 2.6f, y + r * 0.28f, paint)
                    canvas.drawRect(x - r * 0.28f, y - r * 2.6f, x + r * 0.28f, y + r * 2.6f, paint)
                }
            }
        }
    }

    private fun makeGrainTile(): Bitmap {
        val size = 256
        val pixels = IntArray(size * size)
        val random = Random(1234)
        for (i in pixels.indices) {
            val value = random.nextInt(256)
            pixels[i] = Color.argb(255, value, value, value)
        }
        return Bitmap.createBitmap(pixels, size, size, Bitmap.Config.ARGB_8888)
    }

    /** The LilyBloom mark, small in the corner: present, never the subject. */
    private fun drawWatermark(canvas: Canvas, w: Float, h: Float) {
        val darkText = scene.design.background == PosterBackground.LIGHT && !scene.photoBehind
        val textSize = w * 0.026f
        val paint = fonts.body(textSize, if (darkText) 0x8C14141C.toInt() else 0xB3FFFFFF.toInt(), bold = true)
        val label = "LilyBloom Music"
        val textW = paint.measureText(label)
        val margin = w * 0.045f
        val baseline = h - margin
        canvas.drawText(label, w - margin - textW, baseline, paint)
        val logo = runCatching {
            ResourcesCompat.getDrawable(
                context.resources,
                if (darkText) R.drawable.ic_lily_black else R.drawable.ic_lily_white,
                null,
            )
        }.getOrNull() ?: return
        val logoH = textSize * 1.15f
        val logoW = logoH * 1.5f
        val right = w - margin - textW - textSize * 0.45f
        logo.alpha = 190
        logo.setBounds(
            (right - logoW).roundToInt(),
            (baseline - logoH + textSize * 0.22f).roundToInt(),
            right.roundToInt(),
            (baseline + textSize * 0.22f).roundToInt(),
        )
        logo.draw(canvas)
    }

    private fun rotateHue(color: Int, degrees: Float): Int {
        if (degrees == 0f) return color
        val hsl = FloatArray(3)
        ColorUtils.colorToHSL(color, hsl)
        hsl[0] = (hsl[0] + degrees) % 360f
        return ColorUtils.HSLToColor(hsl)
    }

    private fun dim(color: Int, factor: Float): Int {
        val hsl = FloatArray(3)
        ColorUtils.colorToHSL(color, hsl)
        hsl[2] = (hsl[2] * factor).coerceIn(0f, 1f)
        return ColorUtils.HSLToColor(hsl)
    }
}

/** Sleeves for [songs], loaded once and shared by preview and export. */
internal suspend fun loadPosterArtwork(
    context: Context,
    songs: List<com.lilybloom.music.data.model.Song>,
): Map<String, Bitmap> {
    val result = mutableMapOf<String, Bitmap>()
    for (song in songs) {
        val url = song.thumbnailUrl ?: continue
        loadBitmap(context, url)?.let { result[song.videoId] = it }
    }
    return result
}

/**
 * The user's photo with the chosen enhancement applied, on device. SHARP is a
 * plain unsharp convolution; HD first upscales smoothly, then sharpens and
 * lifts colour a little. Neither invents detail the photo does not hold.
 */
internal fun enhancePhoto(source: Bitmap, enhance: PosterEnhance): Bitmap {
    if (enhance == PosterEnhance.OFF) return source
    var bitmap = source
    if (enhance == PosterEnhance.HD) {
        val scale = minOf(1.5f, 2400f / maxOf(source.width, source.height).toFloat())
        if (scale > 1.02f) {
            bitmap = Bitmap.createScaledBitmap(
                source,
                (source.width * scale).roundToInt().coerceAtLeast(1),
                (source.height * scale).roundToInt().coerceAtLeast(1),
                true,
            )
        }
    }
    val sharpened = sharpen(bitmap, if (enhance == PosterEnhance.HD) 0.55f else 0.8f)
    return if (enhance == PosterEnhance.HD) liftColour(sharpened) else sharpened
}

private fun sharpen(source: Bitmap, amount: Float): Bitmap {
    val width = source.width
    val height = source.height
    if (width < 3 || height < 3) return source
    val pixels = IntArray(width * height)
    source.getPixels(pixels, 0, width, 0, 0, width, height)
    val out = pixels.copyOf()
    val centre = 1f + 4f * amount
    for (y in 1 until height - 1) {
        for (x in 1 until width - 1) {
            val i = y * width + x
            val c = pixels[i]
            val alpha = Color.alpha(c)
            if (alpha == 0) continue
            fun channel(shift: Int): Int {
                val value = centre * ((c shr shift) and 0xFF) -
                    amount * (((pixels[i - 1] shr shift) and 0xFF) + ((pixels[i + 1] shr shift) and 0xFF) +
                        ((pixels[i - width] shr shift) and 0xFF) + ((pixels[i + width] shr shift) and 0xFF))
                return value.roundToInt().coerceIn(0, 255)
            }
            out[i] = Color.argb(alpha, channel(16), channel(8), channel(0))
        }
    }
    return Bitmap.createBitmap(out, width, height, Bitmap.Config.ARGB_8888)
}

private fun liftColour(source: Bitmap): Bitmap {
    val result = Bitmap.createBitmap(source.width, source.height, Bitmap.Config.ARGB_8888)
    val matrix = android.graphics.ColorMatrix().apply { setSaturation(1.12f) }
    val paint = Paint().apply { colorFilter = android.graphics.ColorMatrixColorFilter(matrix) }
    Canvas(result).drawBitmap(source, 0f, 0f, paint)
    return result
}

/** Trims fully transparent borders, so the person fills their own frame. */
internal fun trimTransparent(source: Bitmap): Bitmap {
    val width = source.width
    val height = source.height
    val pixels = IntArray(width * height)
    source.getPixels(pixels, 0, width, 0, 0, width, height)
    var left = width
    var right = -1
    var top = height
    var bottom = -1
    for (y in 0 until height) {
        for (x in 0 until width) {
            if (Color.alpha(pixels[y * width + x]) > 12) {
                if (x < left) left = x
                if (x > right) right = x
                if (y < top) top = y
                if (y > bottom) bottom = y
            }
        }
    }
    if (right < left || bottom < top) return source
    val pad = 4
    left = (left - pad).coerceAtLeast(0)
    top = (top - pad).coerceAtLeast(0)
    right = (right + pad).coerceAtMost(width - 1)
    bottom = (bottom + pad).coerceAtMost(height - 1)
    return Bitmap.createBitmap(source, left, top, right - left + 1, bottom - top + 1)
}
