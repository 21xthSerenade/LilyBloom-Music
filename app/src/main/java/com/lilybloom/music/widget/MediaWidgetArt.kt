package com.lilybloom.music.widget

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Rect
import android.graphics.RectF
import android.graphics.Shader
import android.os.SystemClock
import android.util.LruCache
import coil3.SingletonImageLoader
import coil3.request.ImageRequest
import coil3.request.SuccessResult
import coil3.size.Precision
import coil3.request.allowHardware
import coil3.toBitmap
import com.lilybloom.music.data.model.CARD_ART_PX
import com.lilybloom.music.data.model.HEADER_ART_PX
import com.lilybloom.music.data.model.NOTIFICATION_ART_PX
import com.lilybloom.music.data.model.PLAYER_ART_MEMORY_CACHE_KEY_EXTRA
import com.lilybloom.music.data.model.PLAYER_ART_PX
import com.lilybloom.music.data.model.ROW_ART_PX
import com.lilybloom.music.data.model.artworkAt
import java.util.concurrent.ConcurrentHashMap
import kotlin.math.roundToInt

/** The single image a widget draws: the album cover, filling it edge to edge. */
internal object MediaWidgetArt {

    /** Draws the widget's artwork at exactly [widthPx] × [heightPx]. */
    suspend fun render(
        context: Context,
        artworkUrl: String?,
        widthPx: Int,
        heightPx: Int,
        bandPx: Int,
        key: String?,
        cornerRadiusPx: Float,
        darkMode: Boolean = true,
        minimal: Boolean = false,
        clearGlass: Boolean = false,
        style: WidgetStyle = WidgetStyle.AUTO,
    ): Bitmap {
        peek(key, widthPx, heightPx, bandPx, darkMode, minimal, clearGlass, style)?.let { return it }
        val cacheKey = key?.let { cacheKey(it, widthPx, heightPx, bandPx, darkMode, minimal, clearGlass, style) }

        val cover = if (minimal || isCoolingOff(key)) null else loadArtwork(context, artworkUrl, maxOf(widthPx, heightPx))
        val failed = !minimal && cover == null && !artworkUrl.isNullOrBlank()
        if (failed && key != null) failures[key] = SystemClock.elapsedRealtime()
        val composed = Bitmap.createBitmap(widthPx, heightPx, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(composed)
        if (cover != null) canvas.fillCentreCropped(cover) else canvas.fillPlaceholder(darkMode)

        when (style) {
            WidgetStyle.ARTWORK -> canvas.scrimBottom(bandPx, darkMode, clearGlass = true)
            WidgetStyle.POSTER -> {
                canvas.posterVignette()
                canvas.scrimBottom(bandPx, darkMode = true, clearGlass = false)
            }
            WidgetStyle.LIQUID_GLASS -> {
                canvas.blurBottom(composed, (bandPx * 3).coerceIn(1, heightPx), bandPx)
                canvas.drawRect(0f, 0f, widthPx.toFloat(), heightPx.toFloat(), Paint().apply {
                    color = if (darkMode) 0x2EFFFFFF.toInt() else 0x33FFFFFF.toInt()
                })
                canvas.scrimBottom(bandPx, darkMode, clearGlass)
            }
            WidgetStyle.VINYL -> {
                canvas.blurBottom(composed, (bandPx * BLUR_REGION_SCALE).coerceIn(1, heightPx), bandPx)
                canvas.drawRect(0f, 0f, widthPx.toFloat(), heightPx.toFloat(), Paint().apply {
                    color = 0x8C000000.toInt()
                })
                canvas.scrimBottom(bandPx, darkMode = true, clearGlass = false)
            }
            WidgetStyle.AMBIENT -> {
                canvas.blurBottom(composed, heightPx, bandPx)
                canvas.drawRect(0f, 0f, widthPx.toFloat(), heightPx.toFloat(), Paint().apply {
                    color = 0xC4000000.toInt()
                })
            }
            else -> {
                val blurRegion = (bandPx * BLUR_REGION_SCALE).coerceIn(1, heightPx)
                canvas.blurBottom(composed, blurRegion, bandPx)
                canvas.scrimBottom(bandPx, darkMode, clearGlass)
            }
        }

        val rounded = composed.withRoundedCorners(cornerRadiusPx)
        composed.recycle()
        if (!failed) cacheKey?.let { composites.put(it, rounded) }
        return rounded
    }

    /** The composite for these arguments if it has already been drawn. */
    fun peek(
        key: String?,
        widthPx: Int,
        heightPx: Int,
        bandPx: Int,
        darkMode: Boolean = true,
        minimal: Boolean = false,
        clearGlass: Boolean = false,
        style: WidgetStyle = WidgetStyle.AUTO,
    ): Bitmap? =
        key?.let { composites[cacheKey(it, widthPx, heightPx, bandPx, darkMode, minimal, clearGlass, style)] }
            ?.takeIf { !it.isRecycled }

    /** The cover cut to a [sizePx] circle, for the 4×1 widget. */
    suspend fun circle(context: Context, artworkUrl: String?, sizePx: Int, key: String): Bitmap? {
        peekCircle(key, sizePx)?.let { return it }
        if (isCoolingOff(key)) return null
        val cover = loadArtwork(context, artworkUrl, sizePx)
        if (cover == null) {
            if (!artworkUrl.isNullOrBlank()) failures[key] = SystemClock.elapsedRealtime()
            return null
        }
        val square = Bitmap.createBitmap(sizePx, sizePx, Bitmap.Config.ARGB_8888)
        Canvas(square).fillCentreCropped(cover)
        val round = square.withRoundedCorners(sizePx / 2f)
        square.recycle()
        composites.put(circleKey(key, sizePx), round)
        return round
    }

    /** [circle]'s result if it has already been drawn. @see peek */
    fun peekCircle(key: String, sizePx: Int): Bitmap? =
        composites[circleKey(key, sizePx)]?.takeIf { !it.isRecycled }

    private fun circleKey(key: String, sizePx: Int) = "circle|$key|$sizePx"

    /** The cover as a record, drawn once at rest. */
    suspend fun vinyl(
        context: Context,
        artworkUrl: String?,
        sizePx: Int,
        key: String,
    ): Bitmap? {
        val sizePx = vinylBucket(sizePx)
        peekVinyl(key, sizePx)?.let { return it }
        if (isCoolingOff(key)) return null
        val cover = loadArtwork(context, artworkUrl, sizePx)
        if (cover == null) {
            if (!artworkUrl.isNullOrBlank()) failures[key] = SystemClock.elapsedRealtime()
            return null
        }
        val disc = Bitmap.createBitmap(sizePx, sizePx, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(disc)
        val centre = sizePx / 2f
        val radius = centre
        val artworkRadius = radius * VINYL_ARTWORK_FRACTION
        canvas.drawCircle(centre, centre, radius, Paint().apply {
            isAntiAlias = true
            color = 0xFF0B0B0E.toInt()
        })
        val groove = Paint().apply {
            isAntiAlias = true
            style = Paint.Style.STROKE
            strokeWidth = (sizePx / 240f).coerceAtLeast(1f)
        }
        var grooveRadius = radius * 0.985f
        var light = false
        while (grooveRadius > artworkRadius) {
            groove.color = if (light) 0x38FFFFFF.toInt() else 0x1A000000.toInt()
            canvas.drawCircle(centre, centre, grooveRadius, groove)
            grooveRadius -= sizePx / 72f
            light = !light
        }
        canvas.drawCircle(centre, centre, radius, Paint().apply {
            isAntiAlias = true
            shader = LinearGradient(
                0f, 0f, sizePx.toFloat(), sizePx.toFloat(),
                intArrayOf(0x33FFFFFF, Color.TRANSPARENT, 0x1FFFFFFF),
                floatArrayOf(0f, 0.45f, 1f),
                Shader.TileMode.CLAMP,
            )
        })
        val glossBand = radius * VINYL_GLOSS_FRACTION
        canvas.drawArc(
            RectF(
                centre - radius + glossBand / 2f, centre - radius + glossBand / 2f,
                centre + radius - glossBand / 2f, centre + radius - glossBand / 2f,
            ),
            -165f, 105f, false,
            Paint().apply {
                isAntiAlias = true
                style = Paint.Style.STROKE
                strokeWidth = glossBand * 0.72f
                strokeCap = Paint.Cap.ROUND
                shader = LinearGradient(
                    0f, 0f, sizePx.toFloat(), 0f,
                    intArrayOf(Color.TRANSPARENT, 0x4DFFFFFF, Color.TRANSPARENT),
                    floatArrayOf(0f, 0.5f, 1f),
                    Shader.TileMode.CLAMP,
                )
            },
        )
        val label = Bitmap.createBitmap(
            (artworkRadius * 2).roundToInt().coerceAtLeast(1),
            (artworkRadius * 2).roundToInt().coerceAtLeast(1),
            Bitmap.Config.ARGB_8888,
        )
        Canvas(label).fillCentreCropped(cover)
        val roundLabel = label.withRoundedCorners(artworkRadius)
        label.recycle()
        canvas.drawBitmap(
            roundLabel,
            centre - artworkRadius,
            centre - artworkRadius,
            Paint().apply { isFilterBitmap = true },
        )
        roundLabel.recycle()
        canvas.drawCircle(centre, centre, artworkRadius, Paint().apply {
            isAntiAlias = true
            style = Paint.Style.STROKE
            strokeWidth = (sizePx / 140f).coerceAtLeast(1f)
            color = 0x80FFFFFF.toInt()
        })
        val markRadius = radius * 0.032f
        val markOrbit = radius * (1f - VINYL_GLOSS_FRACTION / 2f)
        canvas.drawCircle(centre, centre - markOrbit, markRadius, Paint().apply {
            isAntiAlias = true
            color = 0xE6FFFFFF.toInt()
        })
        val hubRadius = radius * VINYL_CENTRE_FRACTION
        canvas.drawCircle(centre, centre, hubRadius, Paint().apply {
            isAntiAlias = true
            color = 0xFF000000.toInt()
        })
        canvas.drawCircle(centre, centre, hubRadius, Paint().apply {
            isAntiAlias = true
            style = Paint.Style.STROKE
            strokeWidth = (sizePx / 180f).coerceAtLeast(1f)
            color = 0x99FFFFFF.toInt()
        })
        canvas.drawCircle(centre, centre, radius * 0.022f, Paint().apply {
            isAntiAlias = true
            color = 0xFF2A2A30.toInt()
        })
        composites.put(vinylKey(key, sizePx), disc)
        return disc
    }

    /** [vinyl]'s result if it has already been drawn. @see peek */
    fun peekVinyl(key: String, sizePx: Int): Bitmap? =
        composites[vinylKey(key, vinylBucket(sizePx))]?.takeIf { !it.isRecycled }

    private fun vinylBucket(sizePx: Int): Int = when {
        sizePx <= 160 -> 160
        sizePx <= 224 -> 224
        else -> 256
    }

    private fun vinylKey(key: String, sizePx: Int) = "vinyl3|$key|$sizePx"

    /** The 4×1 widget's body: the cover filling a [widthPx] × [heightPx] capsule. */
    suspend fun pill(
        context: Context,
        artworkUrl: String?,
        widthPx: Int,
        heightPx: Int,
        key: String?,
        minimal: Boolean = false,
        darkMode: Boolean = true,
        clearGlass: Boolean = false,
        style: WidgetStyle = WidgetStyle.AUTO,
    ): Bitmap {
        key?.let { peekPill(it, widthPx, heightPx, minimal, darkMode, clearGlass, style) }?.let { return it }
        val cover = if (minimal || key == null || isCoolingOff(key)) {
            null
        } else {
            loadArtwork(context, artworkUrl, ROW_ART_PX)
        }
        val failed = !minimal && cover == null && !artworkUrl.isNullOrBlank()
        if (failed && key != null) failures[key] = SystemClock.elapsedRealtime()

        val composed = Bitmap.createBitmap(widthPx, heightPx, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(composed)
        if (cover == null) {
            canvas.fillPlaceholder(darkMode)
        } else {
            val workW = PILL_WORKING_WIDTH_PX
            val workH = (workW * heightPx / widthPx.coerceAtLeast(1)).coerceAtLeast(4)
            val crop = Bitmap.createBitmap(workW * 4, workH * 4, Bitmap.Config.ARGB_8888)
            Canvas(crop).fillCentreCropped(cover)
            val small = crop.halvedTo(workH.toFloat())
            if (small !== crop) crop.recycle()
            val w = small.width
            val h = small.height
            val pixels = IntArray(w * h)
            small.getPixels(pixels, 0, w, 0, 0, w, h)
            blurInPlace(pixels, IntArray(pixels.size), w, h, (w * PILL_BLUR_FRACTION).roundToInt().coerceAtLeast(1))
            small.setPixels(pixels, 0, w, 0, 0, w, h)
            canvas.drawBitmap(
                small,
                Rect(0, 0, w, h),
                Rect(0, 0, widthPx, heightPx),
                Paint().apply { isFilterBitmap = true },
            )
            small.recycle()
        }
        val scrimTop: Int
        val scrimBottom: Int
        when {
            clearGlass && darkMode -> { scrimTop = 0x14000000.toInt(); scrimBottom = 0x2E000000.toInt() }
            clearGlass -> { scrimTop = 0x14FFFFFF.toInt(); scrimBottom = 0x2EFFFFFF.toInt() }
            darkMode -> { scrimTop = 0x40000000.toInt(); scrimBottom = 0x70000000.toInt() }
            else -> { scrimTop = 0x59FFFFFF.toInt(); scrimBottom = 0x8CFFFFFF.toInt() }
        }
        canvas.drawRect(
            0f,
            0f,
            widthPx.toFloat(),
            heightPx.toFloat(),
            Paint().apply {
                shader = LinearGradient(
                    0f, 0f, 0f, heightPx.toFloat(),
                    scrimTop, scrimBottom, Shader.TileMode.CLAMP,
                )
            },
        )
        val wash = when (style) {
            WidgetStyle.AMBIENT -> 0xB8000000.toInt()
            WidgetStyle.VINYL -> 0x66000000.toInt()
            WidgetStyle.LIQUID_GLASS -> if (darkMode) 0x2EFFFFFF.toInt() else 0x40FFFFFF.toInt()
            WidgetStyle.POSTER -> 0x33000000.toInt()
            else -> 0
        }
        if (wash != 0) {
            canvas.drawRect(0f, 0f, widthPx.toFloat(), heightPx.toFloat(), Paint().apply { color = wash })
        }

        val rounded = composed.withRoundedCorners(heightPx / 2f, PILL_ALPHA)
        composed.recycle()
        if (!failed && key != null) composites.put(pillKey(key, widthPx, heightPx, minimal, darkMode, clearGlass, style), rounded)
        return rounded
    }

    /** [pill]'s result if it has already been drawn. @see peek */
    fun peekPill(
        key: String,
        widthPx: Int,
        heightPx: Int,
        minimal: Boolean = false,
        darkMode: Boolean = true,
        clearGlass: Boolean = false,
        style: WidgetStyle = WidgetStyle.AUTO,
    ): Bitmap? =
        composites[pillKey(key, widthPx, heightPx, minimal, darkMode, clearGlass, style)]?.takeIf { !it.isRecycled }

    private fun pillKey(
        key: String,
        widthPx: Int,
        heightPx: Int,
        minimal: Boolean,
        darkMode: Boolean,
        clearGlass: Boolean,
        style: WidgetStyle = WidgetStyle.AUTO,
    ) = "pill|$key|$widthPx|$heightPx|${if (darkMode) "dark" else "light"}|${style.name}" +
        "${if (minimal) "|minimal" else ""}${if (clearGlass) "|clear" else ""}"

    /** Drops every remembered composite — the last widget has just been removed. */
    fun clear() {
        composites.evictAll()
        failures.clear()
    }

    /** Whether this cover failed recently enough that it isn't worth asking for again yet. */
    private fun isCoolingOff(key: String?): Boolean {
        val failedAt = key?.let { failures[it] } ?: return false
        val since = SystemClock.elapsedRealtime() - failedAt
        if (since in 0 until FAILURE_COOLDOWN_MS) return true
        failures.remove(key)
        return false
    }

    private fun cacheKey(
        key: String,
        widthPx: Int,
        heightPx: Int,
        bandPx: Int,
        darkMode: Boolean,
        minimal: Boolean,
        clearGlass: Boolean,
        style: WidgetStyle = WidgetStyle.AUTO,
    ) = "$key|$widthPx|$heightPx|$bandPx|${if (darkMode) "dark" else "light"}|${style.name}" +
        "${if (minimal) "|minimal" else ""}${if (clearGlass) "|clear" else ""}"

    // ---- artwork ----

    private suspend fun loadArtwork(context: Context, url: String?, longestSidePx: Int): Bitmap? {
        if (url.isNullOrBlank()) return null
        val px = artPxFor(longestSidePx)
        val fallbackPx = NOTIFICATION_ART_PX.takeIf { it != px }
        return load(context, url, px) ?: fallbackPx?.let { load(context, url, it) }
    }

    private suspend fun load(context: Context, url: String, px: Int): Bitmap? {
        val request = ImageRequest.Builder(context)
            .data(url.artworkAt(px) ?: url)
            .size(px)
            .apply {
                if (px == PLAYER_ART_PX) {
                    memoryCacheKeyExtra(PLAYER_ART_MEMORY_CACHE_KEY_EXTRA, px.toString())
                }
            }
            .precision(Precision.EXACT)
            .allowHardware(false)
            .build()
        val result = runCatching { SingletonImageLoader.get(context).execute(request) }.getOrNull()
        return (result as? SuccessResult)?.image?.toBitmap()
    }

    /** The smallest size in the app's existing artwork ladder that still covers a widget this. */
    private fun artPxFor(longestSidePx: Int): Int = when {
        longestSidePx <= ROW_ART_PX -> ROW_ART_PX
        longestSidePx <= CARD_ART_PX -> CARD_ART_PX
        longestSidePx <= NOTIFICATION_ART_PX -> NOTIFICATION_ART_PX
        longestSidePx <= HEADER_ART_PX -> HEADER_ART_PX
        else -> PLAYER_ART_PX
    }


    // ---- tuning ----

    /** How much taller than the transport band the blur runs. */
    private const val BLUR_REGION_SCALE = 2

    /** The four blur strengths, as Gaussian sigmas in fractions of the transport band's height. */
    internal val BLUR_SIGMAS = floatArrayOf(0.035f, 0.070f, 0.110f, 0.155f)

    /** The least sigma, in working-image pixels, the mildest level is allowed to come out at. */
    internal const val MIN_WORKING_SIGMA = 1.6f

    /** Box-filter passes per level. */
    internal const val BLUR_PASSES = 3

    /** Alpha channel for the opaque pixels [boxPass] writes. */
    internal const val OPAQUE = 0xFF shl 24

    /** Where each level of [BLUR_SIGMAS] begins, as a fraction of the blur region. */
    internal val STOPS = floatArrayOf(0.28f, 0.50f, 0.70f, 0.86f)

    /** How far below its stop a level takes to arrive in full. */
    internal const val STOP_FEATHER = 0.26f

    /** [pill]'s opacity: mostly the blurred cover, with some wallpaper through it. */
    private const val PILL_ALPHA = 210

    /** Width of the working image [pill] blurs on. */
    private const val PILL_WORKING_WIDTH_PX = 64

    /** [pill]'s box radius as a fraction of the working width. */
    private const val PILL_BLUR_FRACTION = 0.1f

    /** How far above the band the scrim starts, in bands. */
    internal const val SCRIM_SCALE = 1.2f

    /** The black centre hub's radius as a fraction of the disc's radius. */
    private const val VINYL_CENTRE_FRACTION = 0.10f

    /** The artwork ring's outer radius as a fraction of the disc's radius. */
    private const val VINYL_ARTWORK_FRACTION = 0.70f

    /** The glossy outer band's width as a fraction of the disc's radius. */
    private const val VINYL_GLOSS_FRACTION = 0.30f

    /** Finished composites, by track and size. */
    private val composites = object : LruCache<String, Bitmap>(12 * 1024 * 1024) {
        override fun sizeOf(key: String, value: Bitmap) = value.allocationByteCount
    }

    /** When each cover last failed to load. @see isCoolingOff */
    private val failures = ConcurrentHashMap<String, Long>()

    /** @see isCoolingOff */
    private const val FAILURE_COOLDOWN_MS = 30_000L
}
