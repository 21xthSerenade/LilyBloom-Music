package com.lilybloom.music.ui.replay

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapShader
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.LinearGradient
import android.graphics.Matrix
import android.graphics.Path
import android.graphics.Paint
import android.graphics.RadialGradient
import android.graphics.RectF
import android.graphics.Shader
import android.graphics.Typeface
import androidx.core.content.res.ResourcesCompat
import androidx.core.graphics.ColorUtils
import androidx.palette.graphics.Palette
import coil3.SingletonImageLoader
import coil3.request.ImageRequest
import coil3.request.SuccessResult
import coil3.request.allowHardware
import coil3.toBitmap
import com.lilybloom.music.R
import com.lilybloom.music.data.model.POSTER_ART_PX
import com.lilybloom.music.data.model.artworkAt
import com.lilybloom.music.data.stats.ReplaySummary
import java.util.Locale

/** The mesh, by hand. */
internal fun drawBackdrop(
    canvas: Canvas,
    context: Context,
    lead: Bitmap?,
    hue: Float,
    index: Int = 7,
    height: Float = POSTER_H.toFloat(),
) {
    val colors = paletteOf(lead).map { rotated(it, hue) }
    posterAccent = accentColor(colors)
    canvas.drawColor(dimmed(colors.first()))

    val anchors = listOf(
        0.20f to 0.16f,
        0.84f to 0.22f,
        0.76f to 0.66f,
        0.18f to 0.78f,
    )
    val paint = Paint(Paint.ANTI_ALIAS_FLAG)
    colors.forEachIndexed { index, color ->
        val (fx, fy) = anchors[index]
        val cx = POSTER_W * fx
        val cy = height * fy
        val radius = POSTER_W * 0.95f
        paint.shader = RadialGradient(
            cx,
            cy,
            radius,
            intArrayOf(
                ColorUtils.setAlphaComponent(color, 210),
                ColorUtils.setAlphaComponent(color, 0),
            ),
            floatArrayOf(0f, 1f),
            Shader.TileMode.CLAMP,
        )
        canvas.drawCircle(cx, cy, radius, paint)
    }
    paint.shader = null

    paint.shader = android.graphics.LinearGradient(
        0f,
        0f,
        0f,
        height,
        intArrayOf(0x8C000000.toInt(), 0x59000000, 0xCC000000.toInt()),
        floatArrayOf(0f, 0.42f, 1f),
        Shader.TileMode.CLAMP,
    )
    canvas.drawRect(0f, 0f, POSTER_W.toFloat(), height, paint)
    paint.shader = null
    drawStoryDecor(canvas, context, index, height)
}

private var posterAccent: Int = Color.WHITE

private fun accentColor(colors: List<Int>): Int {
    val hsl = FloatArray(3)
    val best = colors.maxByOrNull { color ->
        ColorUtils.colorToHSL(color, hsl)
        hsl[1] * (1f - kotlin.math.abs(hsl[2] - 0.5f))
    } ?: return Color.WHITE
    ColorUtils.colorToHSL(best, hsl)
    hsl[1] = hsl[1].coerceAtLeast(0.58f)
    hsl[2] = 0.74f
    return ColorUtils.HSLToColor(hsl)
}

/** Iconic lily, supporting icon, rings, sparkles and confetti, moved per card. */
private fun drawStoryDecor(canvas: Canvas, context: Context, index: Int, height: Float) {
    val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.WHITE
        alpha = 42
        style = Paint.Style.STROKE
        strokeWidth = 3f
    }
    val ringX = if (index % 2 == 0) POSTER_W * 1.08f else POSTER_W * -0.08f
    val ringY = height * (0.22f + (index % 4) * 0.055f)
    canvas.drawCircle(ringX, ringY, POSTER_W * 0.42f, paint)
    val ring2X = if (index % 2 == 0) POSTER_W * -0.10f else POSTER_W * 1.10f
    val ring2Y = height * (0.78f - (index % 3) * 0.06f)
    paint.alpha = 30
    canvas.drawCircle(ring2X, ring2Y, POSTER_W * 0.28f, paint)

    val lilySpots = listOf(
        Triple(0.72f, 0.10f, 11f), Triple(-0.18f, 0.16f, -13f),
        Triple(0.76f, 0.72f, -8f), Triple(-0.14f, 0.68f, 14f),
        Triple(0.24f, 0.18f, -4f), Triple(0.74f, 0.42f, 18f),
        Triple(-0.20f, 0.46f, -18f), Triple(0.78f, 0.82f, 7f),
    )
    val (lx, ly, rotation) = lilySpots[index % lilySpots.size]
    val lily = runCatching {
        ResourcesCompat.getDrawable(context.resources, R.drawable.ic_lily_white, null)
    }.getOrNull()
    if (lily != null) {
        val width = 760f
        val lilyHeight = width * 0.86f
        val left = POSTER_W * lx
        val top = height * ly
        canvas.save()
        canvas.rotate(rotation, left + width / 2f, top + lilyHeight / 2f)
        lily.setTint(ColorUtils.setAlphaComponent(Color.WHITE, 64))
        lily.setBounds(left.toInt(), top.toInt(), (left + width).toInt(), (top + lilyHeight).toInt())
        lily.draw(canvas)
        canvas.restore()
    }

    val iconSpots = listOf(
        -0.08f to 0.72f, 0.78f to 0.14f, -0.10f to 0.12f, 0.80f to 0.74f,
        0.82f to 0.70f, -0.08f to 0.20f, 0.80f to 0.12f, -0.10f to 0.16f,
    )
    if (index != 7) {
        val (ix, iy) = iconSpots[index % iconSpots.size]
        drawSupportingIcon(canvas, index, POSTER_W * ix, height * iy, 520f)
    }

    val confetti = listOf(posterAccent, Color.WHITE, 0xFFFF9DE2.toInt(), 0xFF7DE8FF.toInt())
    val points = listOf(
        0.16f to 0.20f, 0.84f to 0.34f, 0.10f to 0.72f,
        0.90f to 0.78f, 0.24f to 0.88f, 0.72f to 0.14f,
    )
    if (index == 7) return
    points.forEachIndexed { i, (fx, fy) ->
        val x = POSTER_W * fx
        val y = height * fy
        canvas.save()
        canvas.rotate((index * 23 + i * 37).toFloat(), x, y)
        paint.style = Paint.Style.FILL
        paint.color = confetti[(i + index) % confetti.size]
        paint.alpha = 210
        canvas.drawRoundRect(RectF(x - 8f, y - 16f, x + 8f, y + 16f), 8f, 8f, paint)
        canvas.restore()
    }
    listOf(0.08f to 0.18f, 0.88f to 0.28f, 0.14f to 0.84f).forEach { (fx, fy) ->
        drawSparkle(canvas, POSTER_W * fx, height * fy, 54f, 220)
    }
}

private fun drawSupportingIcon(canvas: Canvas, index: Int, left: Float, top: Float, size: Float) {
    val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.WHITE
        alpha = 52
        style = Paint.Style.STROKE
        strokeWidth = 18f
        strokeCap = Paint.Cap.ROUND
        strokeJoin = Paint.Join.ROUND
    }
    val cx = left + size / 2f
    val cy = top + size / 2f
    when (index % 8) {
        0, 7 -> drawSparkle(canvas, cx, cy, size * 0.46f, 52)
        1 -> {
            val heights = floatArrayOf(0.35f, 0.62f, 0.45f, 0.85f, 0.55f, 1f, 0.62f, 0.4f)
            heights.forEachIndexed { i, fraction ->
                val x = left + size * (0.12f + i * 0.11f)
                val h = size * 0.72f * fraction
                canvas.drawLine(x, cy - h / 2f, x, cy + h / 2f, paint)
            }
        }
        2 -> {
            val path = Path()
            repeat(10) { i ->
                val angle = -Math.PI / 2.0 + i * Math.PI / 5.0
                val radius = if (i % 2 == 0) size * 0.44f else size * 0.19f
                val x = cx + kotlin.math.cos(angle).toFloat() * radius
                val y = cy + kotlin.math.sin(angle).toFloat() * radius
                if (i == 0) path.moveTo(x, y) else path.lineTo(x, y)
            }
            path.close()
            canvas.drawPath(path, paint)
        }
        3 -> {
            val path = Path().apply {
                moveTo(cx, top + size * 0.86f)
                cubicTo(left + size * 0.08f, top + size * 0.62f, left + size * 0.10f, top + size * 0.18f, left + size * 0.34f, top + size * 0.18f)
                cubicTo(left + size * 0.44f, top + size * 0.18f, cx, top + size * 0.28f, cx, top + size * 0.38f)
                cubicTo(cx, top + size * 0.28f, left + size * 0.56f, top + size * 0.18f, left + size * 0.66f, top + size * 0.18f)
                cubicTo(left + size * 0.90f, top + size * 0.18f, left + size * 0.92f, top + size * 0.62f, cx, top + size * 0.86f)
                close()
            }
            canvas.drawPath(path, paint)
        }
        4 -> {
            canvas.drawCircle(cx, cy, size * 0.42f, paint)
            canvas.drawCircle(cx, cy, size * 0.14f, paint)
            val play = Path().apply {
                moveTo(cx - size * 0.06f, cy - size * 0.10f)
                lineTo(cx - size * 0.06f, cy + size * 0.10f)
                lineTo(cx + size * 0.12f, cy)
                close()
            }
            paint.style = Paint.Style.FILL
            canvas.drawPath(play, paint)
        }
        5 -> {
            canvas.drawLine(left + size * 0.38f, top + size * 0.78f, left + size * 0.38f, top + size * 0.24f, paint)
            canvas.drawLine(left + size * 0.76f, top + size * 0.68f, left + size * 0.76f, top + size * 0.14f, paint)
            canvas.drawLine(left + size * 0.38f, top + size * 0.24f, left + size * 0.76f, top + size * 0.14f, paint)
            canvas.drawCircle(left + size * 0.28f, top + size * 0.78f, size * 0.10f, paint)
            canvas.drawCircle(left + size * 0.66f, top + size * 0.68f, size * 0.10f, paint)
        }
        else -> {
            val path = Path().apply {
                moveTo(left + size * 0.82f, top + size * 0.66f)
                cubicTo(left + size * 0.58f, top + size * 0.82f, left + size * 0.20f, top + size * 0.62f, left + size * 0.20f, top + size * 0.38f)
                cubicTo(left + size * 0.20f, top + size * 0.20f, left + size * 0.36f, top + size * 0.10f, left + size * 0.52f, top + size * 0.08f)
                cubicTo(left + size * 0.38f, top + size * 0.24f, left + size * 0.36f, top + size * 0.46f, left + size * 0.52f, top + size * 0.60f)
                cubicTo(left + size * 0.62f, top + size * 0.69f, left + size * 0.74f, top + size * 0.70f, left + size * 0.82f, top + size * 0.66f)
                close()
            }
            canvas.drawPath(path, paint)
        }
    }
}

private fun drawSparkle(canvas: Canvas, cx: Float, cy: Float, radius: Float, alpha: Int) {
    val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.WHITE
        this.alpha = alpha
        style = Paint.Style.FILL
    }
    val path = Path().apply {
        moveTo(cx, cy - radius)
        cubicTo(cx + radius * 0.12f, cy - radius * 0.28f, cx + radius * 0.28f, cy - radius * 0.12f, cx + radius, cy)
        cubicTo(cx + radius * 0.28f, cy + radius * 0.12f, cx + radius * 0.12f, cy + radius * 0.28f, cx, cy + radius)
        cubicTo(cx - radius * 0.12f, cy + radius * 0.28f, cx - radius * 0.28f, cy + radius * 0.12f, cx - radius, cy)
        cubicTo(cx - radius * 0.28f, cy - radius * 0.12f, cx - radius * 0.12f, cy - radius * 0.28f, cx, cy - radius)
        close()
    }
    canvas.drawPath(path, paint)
}

/** Frosted laminated panel behind poster statistics. */
internal fun drawGlassPanel(canvas: Canvas, left: Float, top: Float, right: Float, bottom: Float) {
    val bounds = RectF(left, top, right, bottom)
    val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = ColorUtils.setAlphaComponent(0xFF121216.toInt(), 97)
        style = Paint.Style.FILL
    }
    canvas.drawRoundRect(bounds, 64f, 64f, paint)
    paint.style = Paint.Style.STROKE
    paint.strokeWidth = 3f
    paint.color = ColorUtils.setAlphaComponent(Color.WHITE, 62)
    canvas.drawRoundRect(bounds, 64f, 64f, paint)
    paint.strokeWidth = 2f
    paint.color = ColorUtils.setAlphaComponent(Color.WHITE, 28)
    canvas.drawRoundRect(RectF(left + 18f, top + 18f, right - 18f, bottom - 18f), 50f, 50f, paint)
}

/** Four colours off the sleeve, saturated and held to a mid lightness so any artwork. */
internal fun paletteOf(bitmap: Bitmap?): List<Int> {
    val fallback = listOf(0xFF3A1C71.toInt(), 0xFFD76D77.toInt(), 0xFF2B5876.toInt(), 0xFFFFAF7B.toInt())
    val source = bitmap ?: return fallback
    val swatches = runCatching {
        Palette.from(source).maximumColorCount(24).generate().swatches
            .sortedByDescending { it.population }
            .map { it.rgb }
    }.getOrNull().orEmpty()
    if (swatches.isEmpty()) return fallback
    return (swatches + fallback).take(4).map(::tuned)
}

/** [color] turned [degrees] around the wheel, tone untouched — see [storyHue]. */
private fun rotated(color: Int, degrees: Float): Int {
    if (degrees == 0f) return color
    val hsl = FloatArray(3)
    ColorUtils.colorToHSL(color, hsl)
    hsl[0] = (hsl[0] + degrees) % 360f
    return ColorUtils.HSLToColor(hsl)
}

private fun tuned(color: Int): Int {
    val hsl = FloatArray(3)
    ColorUtils.colorToHSL(color, hsl)
    hsl[1] = (hsl[1] * 1.35f).coerceAtMost(1f)
    hsl[2] = hsl[2].coerceIn(0.28f, 0.58f)
    return ColorUtils.HSLToColor(hsl)
}

private fun dimmed(color: Int): Int {
    val hsl = FloatArray(3)
    ColorUtils.colorToHSL(color, hsl)
    hsl[2] = 0.10f
    return ColorUtils.HSLToColor(hsl)
}

internal fun drawHeader(
    canvas: Canvas,
    context: Context,
    type: Fonts,
    summary: ReplaySummary,
    holder: String,
    memberSince: String?,
): Float {
    val label = summary.localizedLabel(context)
    val title = if (label.length == 4 && label.all { it.isDigit() }) {
        "Replay ${label.takeLast(2)}"
    } else {
        "Replay · $label"
    }
    val brand = type.heading(42f, 0xE6FFFFFF.toInt()).apply {
        textAlign = Paint.Align.RIGHT
    }
    val wordWidth = brand.measureText("LilyBloom Music")
    val titlePaint = type.heading(46f, 0xFFFFFFFF.toInt())
    val titleWidth = POSTER_W - MARGIN * 2 - wordWidth - LOGO_GAP - 72f
    canvas.drawText(ellipsised(title, titlePaint, titleWidth), MARGIN, 132f, titlePaint)
    canvas.drawText("LilyBloom Music", POSTER_W - MARGIN, 132f, brand)
    drawLogo(canvas, context, POSTER_W - MARGIN - wordWidth - LOGO_GAP, 132f)

    val credit = listOfNotNull(
        holder.ifBlank { context.getString(R.string.default_replay_holder) },
        memberSince?.let { context.getString(R.string.member_since_value, it) },
    ).joinToString(" · ")
    canvas.drawText(credit.uppercase(Locale.ROOT), MARGIN, 182f, type.label(24f, 0x8CFFFFFF.toInt()))
    return 300f
}

internal fun drawTotals(
    canvas: Canvas,
    context: Context,
    type: Fonts,
    summary: ReplaySummary,
    top: Float,
): Float {
    canvas.drawText(
        formatMinutes(summary.totalMs),
        MARGIN,
        top + 120f,
        type.heading(148f, Color.WHITE),
    )
    canvas.drawText(
        context.getString(R.string.minutes_listened).uppercase(context.resources.configuration.locales[0]),
        MARGIN,
        top + 176f,
        type.label(30f, 0xB3FFFFFF.toInt(), tracking = 0.14f),
    )
    canvas.drawText(
        "${context.replayCount(summary.totalPlays, R.plurals.replay_play_count)} · " +
            "${context.replayCount(summary.distinctSongs, R.plurals.replay_song_count)} · " +
            context.replayCount(summary.distinctArtists, R.plurals.replay_artist_count),
        MARGIN,
        top + 232f,
        type.body(30f, 0x99FFFFFF.toInt()),
    )
    return top + 320f
}

/** The two charts side by side. */
internal fun drawColumns(
    canvas: Canvas,
    context: Context,
    type: Fonts,
    songs: List<ReplayRow>,
    artists: List<ReplayRow>,
    covers: Map<String, Bitmap?>,
    top: Float,
): Float {
    val columnWidth = (POSTER_W - MARGIN * 2 - COLUMN_GAP) / 2f
    val right = MARGIN + columnWidth + COLUMN_GAP

    val locale = context.resources.configuration.locales[0]
    val rows = maxOf(songs.size, artists.size)
    drawGlassPanel(canvas, MARGIN - 24f, top - 44f, POSTER_W - MARGIN + 24f, top + 54f + rows * ROW_HEIGHT + 20f)
    canvas.drawText(
        context.getString(R.string.top_songs).uppercase(locale),
        MARGIN,
        top,
        type.label(28f, 0xB3FFFFFF.toInt(), tracking = 0.16f),
    )
    canvas.drawText(
        context.getString(R.string.top_artists).uppercase(locale),
        right,
        top,
        type.label(28f, 0xB3FFFFFF.toInt(), tracking = 0.16f),
    )
    var y = top + 54f
    repeat(rows) { index ->
        songs.getOrNull(index)?.let {
            drawRow(canvas, context, type, it, covers, MARGIN, y, columnWidth, false)
        }
        artists.getOrNull(index)?.let {
            drawRow(canvas, context, type, it, covers, right, y, columnWidth, true)
        }
        y += ROW_HEIGHT
    }
    return y + 40f
}

private fun drawRow(
    canvas: Canvas,
    context: Context,
    type: Fonts,
    row: ReplayRow,
    covers: Map<String, Bitmap?>,
    x: Float,
    y: Float,
    width: Float,
    circular: Boolean,
) {
    canvas.drawText(
        row.rank.toString(),
        x,
        y + ART * 0.68f,
        type.heading(34f, if (row.rank == 1) posterAccent else 0x73FFFFFF),
    )
    val artX = x + 44f
    val art = row.artworkUrl?.let { covers[it] }
    drawArtwork(canvas, art, row.title, artX, y, ART, circular)

    val textX = artX + ART + 20f
    val textWidth = width - (textX - x)
    val title = type.body(30f, Color.WHITE, bold = true)
    canvas.drawText(ellipsised(row.title, title, textWidth), textX, y + 36f, title)
    val sub = type.body(25f, 0x99FFFFFF.toInt())
    val detail = listOfNotNull(row.subtitle, formatListening(context, row.ms)).joinToString(" · ")
    canvas.drawText(ellipsised(detail, sub, textWidth), textX, y + 72f, sub)
}

internal fun drawAlbums(
    canvas: Canvas,
    context: Context,
    type: Fonts,
    albums: List<ReplayRow>,
    covers: Map<String, Bitmap?>,
    top: Float,
): Float {
    if (albums.isEmpty()) return top
    drawGlassPanel(canvas, MARGIN - 24f, top - 44f, POSTER_W - MARGIN + 24f, top + 430f)
    canvas.drawText(
        context.getString(R.string.top_albums).uppercase(context.resources.configuration.locales[0]),
        MARGIN,
        top,
        type.label(28f, 0xB3FFFFFF.toInt(), tracking = 0.16f),
    )
    val size = 200f
    val gap = (POSTER_W - MARGIN * 2 - size * POSTER_ALBUMS) / (POSTER_ALBUMS - 1)
    val y = top + 40f
    albums.take(POSTER_ALBUMS).forEachIndexed { index, album ->
        val x = MARGIN + index * (size + gap)
        drawArtwork(canvas, album.artworkUrl?.let { covers[it] }, album.title, x, y, size, false)
        val name = type.body(25f, Color.WHITE, bold = true)
        canvas.drawText(ellipsised(album.title, name, size), x, y + size + 38f, name)
        val sub = type.body(22f, 0x8CFFFFFF.toInt())
        canvas.drawText(
            ellipsised(album.subtitle ?: formatListening(context, album.ms), sub, size),
            x,
            y + size + 70f,
            sub,
        )
    }
    return top + 470f
}

internal fun drawGenres(canvas: Canvas, context: Context, type: Fonts, summary: ReplaySummary, top: Float) {
    val genres = summary.genreRows(POSTER_GENRES)
    if (genres.isEmpty()) return
    drawGlassPanel(canvas, MARGIN - 24f, top - 44f, POSTER_W - MARGIN + 24f, top + 150f)
    canvas.drawText(
        context.getString(R.string.top_genres).uppercase(context.resources.configuration.locales[0]),
        MARGIN,
        top,
        type.label(28f, 0xB3FFFFFF.toInt(), tracking = 0.16f),
    )
    val paint = type.body(32f, Color.WHITE, bold = true)
    val chip = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = 0x26FFFFFF }
    var x = MARGIN
    val y = top + 44f
    genres.forEach { genre ->
        val width = paint.measureText(genre.title) + 44f
        if (x + width > POSTER_W - MARGIN) return
        canvas.drawRoundRect(RectF(x, y, x + width, y + 62f), 31f, 31f, chip)
        canvas.drawText(genre.title, x + 22f, y + 42f, paint)
        x += width + 14f
    }
}

internal fun drawFooter(canvas: Canvas, context: Context, type: Fonts) {
    canvas.drawText(
        context.getString(R.string.counted_on_device_with_lilybloom),
        MARGIN,
        POSTER_H - 64f,
        type.label(24f, 0x73FFFFFF, tracking = 0.08f),
    )
}

/** A cover, cropped square and rounded — or, where one never loaded. */
internal fun drawArtwork(
    canvas: Canvas,
    bitmap: Bitmap?,
    fallback: String,
    x: Float,
    y: Float,
    size: Float,
    circular: Boolean,
) {
    val bounds = RectF(x, y, x + size, y + size)
    val radius = if (circular) size / 2f else size * 0.10f
    val paint = Paint(Paint.ANTI_ALIAS_FLAG)
    if (bitmap != null) {
        val scale = size / minOf(bitmap.width, bitmap.height).toFloat()
        val matrix = Matrix().apply {
            setScale(scale, scale)
            postTranslate(
                x - (bitmap.width * scale - size) / 2f,
                y - (bitmap.height * scale - size) / 2f,
            )
        }
        paint.shader = BitmapShader(bitmap, Shader.TileMode.CLAMP, Shader.TileMode.CLAMP)
            .apply { setLocalMatrix(matrix) }
        canvas.drawRoundRect(bounds, radius, radius, paint)
        paint.shader = null
    } else {
        val hue = (fallback.hashCode().toFloat() % 360f + 360f) % 360f
        paint.color = ColorUtils.HSLToColor(floatArrayOf(hue, 0.55f, 0.45f))
        canvas.drawRoundRect(bounds, radius, radius, paint)
    }
    drawLaminatedArtwork(canvas, bounds, radius)
}

private fun drawLaminatedArtwork(canvas: Canvas, bounds: RectF, radius: Float) {
    val paint = Paint(Paint.ANTI_ALIAS_FLAG)
    canvas.save()
    val clip = Path().apply { addRoundRect(bounds, radius, radius, Path.Direction.CW) }
    canvas.clipPath(clip)
    paint.shader = LinearGradient(
        bounds.left,
        bounds.top,
        bounds.right,
        bounds.bottom,
        intArrayOf(
            ColorUtils.setAlphaComponent(Color.WHITE, 26),
            ColorUtils.setAlphaComponent(Color.WHITE, 8),
            Color.TRANSPARENT,
            ColorUtils.setAlphaComponent(0xFFFF9DE2.toInt(), 12),
        ),
        floatArrayOf(0f, 0.35f, 0.62f, 1f),
        Shader.TileMode.CLAMP,
    )
    canvas.drawRect(bounds, paint)
    paint.shader = LinearGradient(
        bounds.left - bounds.width() * 0.4f,
        bounds.bottom,
        bounds.left + bounds.width() * 0.75f,
        bounds.top,
        intArrayOf(
            Color.TRANSPARENT,
            ColorUtils.setAlphaComponent(Color.WHITE, 13),
            ColorUtils.setAlphaComponent(Color.WHITE, 46),
            ColorUtils.setAlphaComponent(Color.WHITE, 20),
            Color.TRANSPARENT,
        ),
        floatArrayOf(0f, 0.38f, 0.5f, 0.56f, 0.72f),
        Shader.TileMode.CLAMP,
    )
    canvas.drawRect(bounds, paint)
    paint.shader = null
    canvas.restore()

    paint.style = Paint.Style.STROKE
    paint.strokeWidth = 4f
    paint.color = ColorUtils.setAlphaComponent(Color.WHITE, 107)
    canvas.drawRoundRect(bounds, radius, radius, paint)
    if (bounds.width() > 150f) {
        paint.strokeWidth = 3f
        paint.color = ColorUtils.setAlphaComponent(Color.WHITE, 41)
        canvas.drawRoundRect(
            RectF(bounds.left + 18f, bounds.top + 18f, bounds.right - 18f, bounds.bottom - 18f),
            (radius - 12f).coerceAtLeast(6f),
            (radius - 12f).coerceAtLeast(6f),
            paint,
        )
    }
}

/** A card's sentence, wrapped, with the emphasised runs in the heavier face. */
internal fun drawRuns(
    canvas: Canvas,
    type: Fonts,
    runs: List<HeadlineRun>,
    x: Float,
    top: Float,
    maxWidth: Float,
): Float {
    val bold = type.heading(HEADLINE_SIZE, Color.WHITE)
    val plain = type.body(HEADLINE_SIZE, 0x9EFFFFFF.toInt(), bold = true)

    val text = StringBuilder()
    val weights = ArrayList<Boolean>()
    runs.forEach { run ->
        text.append(run.text)
        repeat(run.text.length) { weights += run.bold }
    }

    var lineX = x
    var y = top + HEADLINE_SIZE
    var index = 0
    while (index < text.length) {
        if (text[index].isWhitespace()) {
            index++
            continue
        }
        var end = index
        while (end < text.length && !text[end].isWhitespace()) end++
        val word = text.substring(index, end)
        val paint = if (weights[index]) bold else plain
        val width = paint.measureText("$word ")
        if (lineX + width - x > maxWidth && lineX > x) {
            lineX = x
            y += HEADLINE_LEADING
        }
        canvas.drawText(word, lineX, y, paint)
        lineX += width
        index = end
    }
    return y + 24f
}

/** The LilyBloom Music mark, baseline-aligned with the word beside it. */
internal fun drawLogo(canvas: Canvas, context: Context, right: Float, baseline: Float) {
    val logo = runCatching {
        ResourcesCompat.getDrawable(context.resources, R.drawable.ic_lily_white, null)
    }.getOrNull() ?: return
    val left = right - LOGO_W
    val top = baseline - LOGO_H
    logo.setTint(0xE6FFFFFF.toInt())
    logo.setBounds(left.toInt(), top.toInt(), (left + LOGO_W).toInt(), (top + LOGO_H).toInt())
    logo.draw(canvas)
}

/** Trims [text] to [width], with an ellipsis, the way a single-line row would. */
internal fun ellipsised(text: String, paint: Paint, width: Float): String {
    if (paint.measureText(text) <= width) return text
    var end = text.length
    while (end > 1 && paint.measureText(text.take(end) + "…") > width) end--
    return text.take(end).trimEnd() + "…"
}

/** The app's own face, on a canvas. */
internal class Fonts(context: Context) {
    private val heavy = font(context, R.font.sf_pro_display_heavy) ?: Typeface.DEFAULT_BOLD
    private val semibold = font(context, R.font.sf_pro_display_semibold) ?: Typeface.DEFAULT_BOLD
    private val regular = font(context, R.font.sf_pro_display_regular) ?: Typeface.DEFAULT

    fun heading(size: Float, color: Int) = paint(heavy, size, color)

    fun body(size: Float, color: Int, bold: Boolean = false) =
        paint(if (bold) semibold else regular, size, color)

    fun label(size: Float, color: Int, tracking: Float = 0.10f) =
        paint(semibold, size, color).apply { letterSpacing = tracking }

    private fun paint(face: Typeface, size: Float, color: Int) =
        Paint(Paint.ANTI_ALIAS_FLAG or Paint.SUBPIXEL_TEXT_FLAG).apply {
            typeface = face
            textSize = size
            this.color = color
        }

    private fun font(context: Context, id: Int): Typeface? =
        runCatching { ResourcesCompat.getFont(context, id) }.getOrNull()
}

/** One sleeve as a software bitmap at [px]. */
internal suspend fun loadBitmap(
    context: Context,
    url: String,
    px: Int = POSTER_ART_PX,
): Bitmap? = runCatching {
    val request = ImageRequest.Builder(context)
        .data(url.artworkAt(px))
        .size(px)
        .allowHardware(false)
        .build()
    (SingletonImageLoader.get(context).execute(request) as? SuccessResult)?.image?.toBitmap()
}.getOrNull()

/** 9:16, the share poster's shape; the live story itself is full-screen. */
internal const val POSTER_W = 1080
internal const val POSTER_H = 1920

internal const val MARGIN = 72f

/** The mark's drawn size. */
private const val LOGO_W = 66f
private const val LOGO_H = 44f
private const val LOGO_GAP = 20f

/** The width type and artwork are laid out in. */
internal const val CONTENT_W = POSTER_W - MARGIN * 2

/** Matches the 30sp the card on screen sets its sentence at, at 3x. */
private const val HEADLINE_SIZE = 88f
private const val HEADLINE_LEADING = 108f

/** How far down a chart a shared card goes — the same five the card shows. */
internal const val CARD_ROWS = 5
private const val COLUMN_GAP = 36f
private const val ROW_HEIGHT = 116f
private const val ART = 84f

internal const val POSTER_ROWS = 5
internal const val POSTER_ALBUMS = 3
private const val POSTER_GENRES = 4
