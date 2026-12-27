package com.lilybloom.music.lockscreen

import android.graphics.Bitmap
import android.os.SystemClock
import android.view.View
import android.view.WindowManager
import coil3.SingletonImageLoader
import coil3.memory.MemoryCache
import coil3.request.ImageRequest
import coil3.request.SuccessResult
import coil3.request.allowHardware
import coil3.toBitmap
import com.lilybloom.music.R
import com.lilybloom.music.data.ArtworkPriority
import com.lilybloom.music.data.ArtworkSharpen
import com.lilybloom.music.data.lyrics.LyricsRepository
import com.lilybloom.music.data.model.PLAYER_ART_MEMORY_CACHE_KEY_EXTRA
import com.lilybloom.music.data.model.PLAYER_ART_PX
import com.lilybloom.music.data.model.artworkAt
import com.lilybloom.music.data.settings.AppSettings
import com.lilybloom.music.widget.MediaWidgetSnapshot
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

internal fun AmbientActivity.refresh() {
    if (!titleInitialized) return
    snapshot = MediaWidgetSnapshot.load(this)
    toggle.setImageResource(MediaWidgetSnapshot.toggleIconRes(snapshot.isPlaying))
    toggle.contentDescription = getString(
        MediaWidgetSnapshot.toggleLabelRes(snapshot.isPlaying),
    )
    like.visibility = when {
        !style.showFavoriteButton -> View.GONE
        snapshot.canLike -> View.VISIBLE
        else -> View.INVISIBLE
    }
    like.setImageResource(
        if (snapshot.isLiked) R.drawable.ic_widget_star_filled else R.drawable.ic_widget_star,
    )
    like.contentDescription = getString(
        if (snapshot.isLiked) R.string.remove_from_liked else R.string.like,
    )
    shuffle.background = AmbientStyleRender.transportBackground(
        this, style, lit = snapshot.shuffleEnabled,
    )
    shuffle.contentDescription = getString(
        if (snapshot.shuffleEnabled) R.string.shuffle_on else R.string.shuffle_off,
    )
    if (snapshot.isPlaying) {
        pausedSinceMs = 0L
        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
    } else if (pausedSinceMs == 0L) {
        pausedSinceMs = SystemClock.elapsedRealtime()
    }
    when {
        !hasDisplayedTrack && snapshot.mediaId == null && pendingMediaId == null -> {
            displayed = snapshot
            hasDisplayedTrack = true
            applyDisplayedText()
        }
        snapshot.mediaId == displayedMediaId && hasDisplayedTrack -> {
            displayed = snapshot
            applyDisplayedText()
            fetchLyricsIfNeeded(snapshot)
            ensureModeLines()
        }
        snapshot.mediaId != pendingMediaId -> startPendingTrack(snapshot)
        else -> fetchLyricsIfNeeded(snapshot)
    }
    updateLyricButtons()
    tick()
}

/** Title and artist of the drawn track, and nothing else's. */
internal fun AmbientActivity.applyDisplayedText() {
    val hasTrack = displayed.hasTrack
    title.text = if (hasTrack) displayed.title else getString(R.string.widget_nothing_played)
    artist.text = displayed.artist
    artist.visibility = if (
        displayed.artist.isBlank() || !style.showArtist
    ) {
        View.GONE
    } else {
        View.VISIBLE
    }
}

/** Holds the incoming track back while its artwork and lyrics are fetched. */
internal fun AmbientActivity.startPendingTrack(incoming: MediaWidgetSnapshot) {
    pendingMediaId = incoming.mediaId
    pendingSinceMs = SystemClock.elapsedRealtime()
    pendingArtwork = null
    val url = incoming.artworkUrl?.takeIf { it.isNotBlank() }
    pendingArtworkSettled = url == null
    val id = incoming.mediaId
    pendingLyricsSettled = id == null ||
        primeCachedLyrics(incoming) ||
        !AppSettings.syncedLyrics.value ||
        AppSettings.lyricsSources.value.isEmpty()
    if (url != null) {
        // One load only: it warms the same cache entry a prefetch would.
        val sized = url.artworkAt(PLAYER_ART_PX) ?: url
        loadPendingArtwork(incoming, sized)
    }
    fetchLyricsIfNeeded(incoming)
    maybeSwapTrack()
}

/** The one moment the drawn track changes: artwork, title. */
internal fun AmbientActivity.maybeSwapTrack() {
    val pending = pendingMediaId ?: return
    if (snapshot.mediaId != pending) return
    val timedOut = SystemClock.elapsedRealtime() - pendingSinceMs >= AmbientActivity.SWAP_TIMEOUT_MS
    if (!timedOut && !(pendingArtworkSettled && pendingLyricsSettled)) return
    displayed = snapshot
    displayedMediaId = pending
    hasDisplayedTrack = true
    pendingMediaId = null
    val artwork = pendingArtwork
    pendingArtwork = null
    when {
        artwork != null -> setArtwork(artwork)
        displayed.artworkUrl.isNullOrBlank() -> setArtwork(null)
    }
    applyDisplayedText()
    lyricWindowKey = null
    updateLyricWindow()
    ensureModeLines()
}

/** The incoming cover at the player's rung. */
internal fun AmbientActivity.loadPendingArtwork(incoming: MediaWidgetSnapshot, sizedUrl: String) {
    val id = incoming.mediaId
    val loader = SingletonImageLoader.get(this)
    val cached = runCatching {
        loader.memoryCache?.get(
            MemoryCache.Key(
                sizedUrl,
                mapOf(PLAYER_ART_MEMORY_CACHE_KEY_EXTRA to PLAYER_ART_PX.toString()),
            ),
        )?.image?.toBitmap()
    }.getOrNull()
    if (cached != null) {
        pendingArtwork = sharpenIfSmall(cached)
        pendingArtworkSettled = true
        return
    }
    scope.launch {
        val request = ImageRequest.Builder(this@loadPendingArtwork)
            .data(sizedUrl)
            .size(PLAYER_ART_PX)
            .memoryCacheKeyExtra(
                PLAYER_ART_MEMORY_CACHE_KEY_EXTRA,
                PLAYER_ART_PX.toString(),
            )
            .allowHardware(false)
            .apply { extras.set(ArtworkPriority.KEY, ArtworkPriority.AMBIENT) }
            .build()
        val bitmap = withContext(Dispatchers.IO) {
            val result = runCatching { loader.execute(request) }.getOrNull()
            (result as? SuccessResult)?.image?.toBitmap()
                ?.let { sharpenIfSmall(it) }
        }
        when {
            pendingMediaId == id && snapshot.mediaId == id -> {
                pendingArtwork = bitmap
                pendingArtworkSettled = true
                maybeSwapTrack()
            }
            displayedMediaId == id && bitmap != null -> setArtwork(bitmap)
        }
    }
}

/** A small embedded cover stretched full-bleed gets its edge contrast back. */
internal fun AmbientActivity.sharpenIfSmall(bitmap: Bitmap): Bitmap {
    val drawnPx = maxOf(
        resources.displayMetrics.widthPixels,
        resources.displayMetrics.heightPixels,
    )
    return if (bitmap.width < drawnPx && bitmap.height < drawnPx) {
        ArtworkSharpen.sharpen(bitmap)
    } else {
        bitmap
    }
}

/** The shared cache's settled answer for this track. */
internal fun AmbientActivity.primeCachedLyrics(forSnapshot: MediaWidgetSnapshot): Boolean {
    val id = forSnapshot.mediaId ?: return false
    if (!AppSettings.syncedLyrics.value) return false
    linesByTrack[id]?.let { return it.any { line -> line.timeMs > 0L } }
    val cached = LyricsRepository.cached(
        videoId = id,
        sources = AppSettings.lyricsSources.value,
        order = AppSettings.lyricsSourceOrder.value,
        prioritizeSyllableSync = AppSettings.prioritizeSyllableSync.value,
        title = forSnapshot.title,
        artist = forSnapshot.artist,
        durationMs = forSnapshot.lyricsDurationMs,
    )?.lines?.takeIf { lines ->
        lines.any { it.text.isNotBlank() && it.timeMs > 0L }
    } ?: return false
    trimCache(linesByTrack)
    linesByTrack[id] = cached
    lyricsMissedUnder.remove(id)
    return true
}

/** Lyrics for [id] settled one way or another: swap and redraw. */
internal fun AmbientActivity.onLyricsSettled(id: String) {
    if (pendingMediaId == id) {
        pendingLyricsSettled = true
        maybeSwapTrack()
    }
    if (displayedMediaId == id) {
        lyricWindowKey = null
        updateLyricWindow()
        ensureModeLines()
    }
}
