package com.lilybloom.music.widget

import android.appwidget.AppWidgetManager
import android.content.Context
import android.content.res.Configuration
import android.os.Bundle
import android.os.SystemClock
import com.lilybloom.music.R
import kotlinx.coroutines.withTimeoutOrNull
import kotlin.math.roundToInt

/** Redraws [ids], each within its own [RENDER_TIMEOUT_MS]. */
internal suspend fun MediaWidget.Companion.renderImpl(
    context: Context,
    ids: IntArray,
    fallbackWidthDp: Int,
    fallbackHeightDp: Int,
    deadline: Long?,
    generation: Long,
    optionsById: Map<Int, Bundle>? = null,
) {
    val manager = runCatching { AppWidgetManager.getInstance(context) }.getOrNull() ?: return
    val snapshot = MediaWidgetSnapshot.loadForWidget(context)
    val key = snapshot.artworkUrl ?: KEY_NO_ARTWORK
    for (id in ids) {
        val budget = when (deadline) {
            null -> RENDER_TIMEOUT_MS
            else -> minOf(RENDER_TIMEOUT_MS, deadline - SystemClock.elapsedRealtime())
        }
        if (budget <= 0L) return
        val done = withTimeoutOrNull(budget) {
            renderImpl(
                context, manager, id, snapshot, key,
                fallbackWidthDp, fallbackHeightDp, generation,
                optionsById?.get(id),
            )
        }
        if (done == null && generation == renderGeneration.get()) {
            scheduleRetry(context, id)
        }
    }
}

internal suspend fun MediaWidget.Companion.renderImpl(
    context: Context,
    manager: AppWidgetManager,
    id: Int,
    snapshot: MediaWidgetSnapshot,
    key: String,
    fallbackWidthDp: Int,
    fallbackHeightDp: Int,
    generation: Long,
    optionsOverride: Bundle? = null,
) {
    val config = MediaWidgetConfig.load(context, id)
    val size = measureImpl(
        context, manager, id, fallbackWidthDp, fallbackHeightDp, config, optionsOverride,
    )
    val prevLayout = lastLayout[id]
    val sameShape = prevLayout == size.layout && lastConfig[id] == config &&
        lastSizeKey[id] == size.sizeKey
    val minimal = config.style == WidgetStyle.MINIMAL
    val clearGlass = config.glass == WidgetGlass.CLEAR
    val cached = MediaWidgetArt.peek(
        key, size.widthPx, size.heightPx, size.bandPx, size.darkMode, minimal, clearGlass,
        config.style,
    )
    val needsVinyl = snapshot.artworkUrl != null && when (config.style) {
        WidgetStyle.VINYL -> true
        WidgetStyle.AUTO -> size.layout == R.layout.widget_media_large
        WidgetStyle.ARTWORK, WidgetStyle.MINIMAL, WidgetStyle.LIQUID_GLASS,
        WidgetStyle.POSTER, WidgetStyle.AMBIENT -> false
    }
    val cachedVinyl = if (needsVinyl) {
        MediaWidgetArt.peekVinyl(key, size.vinylPx)
    } else {
        null
    }
    var earlyPushed = false
    if (cached == null || (needsVinyl && cachedVinyl == null)) {
        if (generation == renderGeneration.get()) {
            val early = MediaWidgetSnapshot.loadForWidget(context)
            if (sameShape && lastArt[id] != null) {
                runCatching {
                    manager.partiallyUpdateAppWidget(
                        id,
                        views(context, id, early, size, config, null, null, partial = true),
                    )
                }.onSuccess { MediaWidgetProgress.noteGlyph(id, early.isPlaying) }
            } else {
                manager.push(id, views(context, id, early, size, config, lastArt[id], lastVinyl[id]))
                MediaWidgetProgress.noteGlyph(id, early.isPlaying)
                lastLayout[id] = size.layout
                lastSizeKey[id] = size.sizeKey
                lastConfig[id] = config
            }
            earlyPushed = true
        }
    }
    val art = cached ?: MediaWidgetArt.render(
        context = context,
        artworkUrl = snapshot.artworkUrl,
        widthPx = size.widthPx,
        heightPx = size.heightPx,
        bandPx = size.bandPx,
        key = key,
        cornerRadiusPx = size.cornerRadiusPx,
        darkMode = size.darkMode,
        minimal = minimal,
        clearGlass = clearGlass,
        style = config.style,
    )
    val vinyl = cachedVinyl ?: if (needsVinyl) {
        MediaWidgetArt.vinyl(context, snapshot.artworkUrl, size.vinylPx, key)
    } else {
        null
    }
    if (generation != renderGeneration.get()) return
    val fresh = MediaWidgetSnapshot.loadForWidget(context)
    val fingerprint = fingerprint(fresh, config, size.layout, art, vinyl, size.sizeKey)
    if (!earlyPushed && fingerprint == lastFingerprint[id]) return
    val partial = sameShape && lastArt[id] === art &&
        (vinyl == null || lastVinyl[id] === vinyl) && lastFingerprint[id] != null
    lastArt[id] = art
    if (vinyl != null) lastVinyl[id] = vinyl else lastVinyl.remove(id)
    lastLayout[id] = size.layout
    lastSizeKey[id] = size.sizeKey
    lastConfig[id] = config
    lastFingerprint[id] = fingerprint
    retryCounts.remove(id)
    if (partial) {
        runCatching {
            manager.partiallyUpdateAppWidget(
                id,
                views(context, id, fresh, size, config, null, null, partial = true),
            )
        }.onSuccess { MediaWidgetProgress.noteGlyph(id, fresh.isPlaying) }
    } else {
        manager.push(id, views(context, id, fresh, size, config, art, vinyl))
        MediaWidgetProgress.noteGlyph(id, fresh.isPlaying)
    }
}

/** The size to draw this instance at, in bitmap pixels. */
internal fun MediaWidget.Companion.measureImpl(
    context: Context,
    manager: AppWidgetManager,
    id: Int,
    fallbackWidthDp: Int,
    fallbackHeightDp: Int,
    config: MediaWidgetConfig,
    optionsOverride: Bundle? = null,
): MediaWidget.Companion.WidgetSize {
    val options = optionsOverride
        ?: runCatching { manager.getAppWidgetOptions(id) }.getOrNull()
    val configuration = context.resources.configuration
    val landscape = configuration.orientation == Configuration.ORIENTATION_LANDSCAPE
    val widthDp = options?.getInt(
        if (landscape) {
            AppWidgetManager.OPTION_APPWIDGET_MAX_WIDTH
        } else {
            AppWidgetManager.OPTION_APPWIDGET_MIN_WIDTH
        },
    )?.takeIf { it > 0 } ?: fallbackWidthDp
    val heightDp = options?.getInt(
        if (landscape) {
            AppWidgetManager.OPTION_APPWIDGET_MIN_HEIGHT
        } else {
            AppWidgetManager.OPTION_APPWIDGET_MAX_HEIGHT
        },
    )?.takeIf { it > 0 } ?: fallbackHeightDp

    val tinyHeight = heightDp < TINY_HEIGHT_DP
    val tinyWidth = widthDp < TINY_WIDTH_DP
    val layout = if (tinyHeight || tinyWidth) {
        R.layout.widget_media_compact
    } else when (config.variant) {
        WidgetVariant.COMPACT -> R.layout.widget_media_compact
        WidgetVariant.WIDE ->
            if (widthDp >= 180) R.layout.widget_media_wide else R.layout.widget_media_compact
        WidgetVariant.LARGE -> when {
            widthDp >= 180 && heightDp >= 180 -> R.layout.widget_media_large
            widthDp >= WIDE_LAYOUT_MIN_DP -> R.layout.widget_media_wide
            else -> R.layout.widget_media_compact
        }
        WidgetVariant.AUTO -> when {
            widthDp >= WIDE_LAYOUT_MIN_DP && heightDp >= LARGE_LAYOUT_MIN_HEIGHT_DP ->
                R.layout.widget_media_large
            widthDp >= WIDE_LAYOUT_MIN_DP -> R.layout.widget_media_wide
            else -> R.layout.widget_media_compact
        }
    }
    val resources = context.resources
    val density = resources.displayMetrics.density
    val rawWidth = widthDp * density
    val rawHeight = heightDp * density
    val longest = maxOf(rawWidth, rawHeight)
    val scale = if (longest > MAX_BITMAP_PX) MAX_BITMAP_PX / longest else 1f
    val short = heightDp < SHORT_HEIGHT_DP
    val fontScale = configuration.fontScale
    val fontExtraDp = if (fontScale > 1f) {
        ((fontScale - 1f) * FONT_EXTRA_BASE_DP).roundToInt()
    } else {
        0
    }
    val bandDp = (when {
        tinyHeight -> heightDp.coerceIn(TINY_BAND_MIN_DP, BAND_SHORT_DP)
        layout == R.layout.widget_media_large && heightDp >= HUGE_HEIGHT_DP ->
            BAND_HUGE_DP
        layout == R.layout.widget_media_large ->
            if (heightDp >= LARGE_FULL_HEIGHT_DP) BAND_LARGE_DP else BAND_LARGE_SHORT_DP
        heightDp >= HUGE_HEIGHT_DP -> BAND_TALL_DP
        short -> BAND_SHORT_DP
        else -> BAND_DP
    } + if (tinyHeight) 0 else fontExtraDp)
        .coerceAtMost(heightDp.coerceAtLeast(TINY_BAND_MIN_DP))
    val band = (bandDp * density).roundToInt()
    val buttonDp = when {
        tinyHeight -> (heightDp - TINY_BUTTON_INSET_DP)
            .coerceIn(BUTTON_TINY_DP, BUTTON_SHORT_DP)
        widthDp >= HUGE_WIDTH_DP || heightDp >= HUGE_HEIGHT_DP -> BUTTON_HUGE_DP
        widthDp >= TALL_WIDTH_DP || heightDp >= TALL_HEIGHT_DP -> BUTTON_TALL_DP
        short -> BUTTON_SHORT_DP
        layout == R.layout.widget_media_compact -> BUTTON_COMPACT_DP
        widthDp >= BUTTON_FULL_MIN_WIDTH_DP -> BUTTON_WIDE_DP
        widthDp >= BUTTON_MID_MIN_WIDTH_DP -> BUTTON_MID_DP
        else -> BUTTON_SHORT_DP
    }
    val vinylRoomDp = minOf(
        heightDp - bandDp - VINYL_MARGIN_DP,
        widthDp - VINYL_SIDE_MARGIN_DP,
    )
    val vinylDp = when (layout) {
        R.layout.widget_media_large -> maxOf(
            VINYL_LARGE_DP, vinylRoomDp.coerceAtMost(VINYL_HUGE_DP),
        )
        R.layout.widget_media_wide -> maxOf(
            VINYL_WIDE_DP, vinylRoomDp.coerceAtMost(VINYL_WIDE_HUGE_DP),
        )
        else -> if (short) {
            VINYL_COMPACT_SHORT_DP
        } else {
            maxOf(
                VINYL_COMPACT_DP,
                vinylRoomDp.coerceAtMost(VINYL_COMPACT_HUGE_DP),
            )
        }
    }
    val vinylPx = (vinylDp * density).roundToInt().coerceAtMost(MAX_VINYL_PX)
    val systemDark = (configuration.uiMode and Configuration.UI_MODE_NIGHT_MASK) ==
        Configuration.UI_MODE_NIGHT_YES
    val darkMode = when {
        config.style == WidgetStyle.POSTER || config.style == WidgetStyle.AMBIENT ||
            config.style == WidgetStyle.VINYL -> true
        config.glass == WidgetGlass.DARK -> true
        config.glass == WidgetGlass.LIGHT -> false
        else -> systemDark
    }
    val titleSp = when {
        widthDp >= HUGE_WIDTH_DP && heightDp >= HUGE_HEIGHT_DP -> 20f
        widthDp >= TALL_WIDTH_DP && heightDp >= TALL_HEIGHT_DP -> 18f
        short -> 14f
        config.style == WidgetStyle.POSTER -> 21f
        config.style == WidgetStyle.AMBIENT || config.style == WidgetStyle.MINIMAL -> 15f
        layout == R.layout.widget_media_compact && widthDp < 140 -> 15f
        else -> 16f
    }
    return MediaWidget.Companion.WidgetSize(
        layout = layout,
        widthDp = widthDp,
        heightDp = heightDp,
        widthPx = (rawWidth * scale).roundToInt().coerceAtLeast(1),
        heightPx = (rawHeight * scale).roundToInt().coerceAtLeast(1),
        bandDp = bandDp,
        bandPx = (band * scale).roundToInt().coerceAtLeast(1),
        vinylDp = vinylDp,
        vinylPx = vinylPx,
        buttonDp = buttonDp,
        titleSp = titleSp,
        lyricSp = when {
            widthDp >= HUGE_WIDTH_DP && heightDp >= HUGE_HEIGHT_DP -> 14f
            short -> 11f
            config.style == WidgetStyle.AMBIENT -> 14f
            else -> 12f
        },
        showArtist = when (layout) {
            R.layout.widget_media_large -> heightDp >= LARGE_FULL_HEIGHT_DP
            R.layout.widget_media_wide -> heightDp >= ARTIST_MIN_HEIGHT_DP
            else -> false
        },
        showLyric = !tinyHeight && (layout == R.layout.widget_media_large ||
            (!short && fontScale <= FONT_LYRIC_MAX_SCALE)),
        showTimes = layout == R.layout.widget_media_large &&
            heightDp >= LARGE_FULL_HEIGHT_DP,
        showLikeButton = widthDp >= LIKE_MIN_WIDTH_DP,
        showAmbientButton = when (layout) {
            R.layout.widget_media_compact -> widthDp >= AMBIENT_COMPACT_MIN_WIDTH_DP
            else -> widthDp >= AMBIENT_MIN_WIDTH_DP
        },
        showShuffleButton = when (layout) {
            R.layout.widget_media_compact -> widthDp >= SHUFFLE_COMPACT_MIN_WIDTH_DP
            else -> widthDp >= SHUFFLE_MIN_WIDTH_DP
        },
        showTitle = !tinyHeight,
        showPrevNext = !tinyWidth,
        cornerRadiusPx = (
            resources.getDimension(R.dimen.widget_corner_radius) * scale -
                CORNER_INSET_PX
            ).coerceAtLeast(0f),
        darkMode = darkMode,
    )
}
