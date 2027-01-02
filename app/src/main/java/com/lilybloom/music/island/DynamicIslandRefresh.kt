package com.lilybloom.music.island

import android.graphics.Color
import android.text.Layout
import android.text.StaticLayout
import android.text.TextPaint
import android.util.TypedValue
import androidx.media3.common.Player
import com.lilybloom.music.R
import com.lilybloom.music.data.ArtworkPrefetch
import com.lilybloom.music.data.lyrics.LyricLine
import com.lilybloom.music.data.model.Song
import com.lilybloom.music.data.model.artworkAt
import com.lilybloom.music.data.model.durationMillis
import com.lilybloom.music.playback.toSong
import com.lilybloom.music.widget.MediaWidgetSnapshot
import kotlin.math.abs
import com.lilybloom.music.island.DynamicIslandEngine.Companion.COVER_PX


/** Glass Stage, or the Classic player turned landscape, suppresses the island. */
internal fun islandPlayerSuppressed(showGlassStage: Boolean, playerLandscape: Boolean): Boolean =
    showGlassStage || playerLandscape

/** Whether the island window may be up at all. */
internal fun dynamicIslandShouldShow(
    songPresent: Boolean,
    stopped: Boolean,
    idleEligible: Boolean,
    idleHidden: Boolean,
    shadeHidden: Boolean,
    foreground: Boolean,
    playerSuppressed: Boolean,
): Boolean = songPresent &&
    (!stopped || idleEligible) &&
    !idleHidden &&
    !shadeHidden &&
    !foreground &&
    !playerSuppressed

internal fun DynamicIslandEngine.refresh() {
    if (!morphRunning && (progress <= 0f || progress >= 1f)) {
        setMorphLayers(false)
    }
    val settings = DynamicIslandPreferences.settings.value
    if (!settings.enabled) {
        expanded = false
        progress = 0f
        idleHidden = false
        idleSinceMs = null
        removeWindows()
        return
    }
    val player = controller
    val item = player?.currentMediaItem
    val song = item?.toSong()
    val mediaId = item?.mediaId
    if (mediaId != lastMediaId) {
        if (idleHidden && mediaId != null) {
            idleHidden = false
            idleSinceMs = android.os.SystemClock.elapsedRealtime()
        }
        lastMediaId = mediaId
        lastTrackChangeAtMs = android.os.SystemClock.elapsedRealtime()
        if (lastLyric.isNotBlank()) retainedLyricText = lastLyric
        lyrics = null
        lyricsCheckedFor = null
        if (mediaId != null && lyricsCache.containsKey(mediaId)) {
            lyrics = lyricsCache[mediaId]
            lyricsCheckedFor = mediaId
        }
        val cachedCover = mediaId?.let { coverCache[it] }
        if (cachedCover != null) {
            coverBitmap = cachedCover.bitmap
            artworkColor = cachedCover.color
            artworkPalette = cachedCover.palette
            coverForMediaId = mediaId
            setCoverTransitionBlur(false)
            applyProgress()
        } else {
            coverForMediaId = null
            artworkPalette = emptyList()
            artworkColor = Color.WHITE
            if (coverBitmap != null) setCoverTransitionBlur(true)
            applyProgress()
        }
        lastPrefetchKey = null
        lastLyricKey = ""
        lastNextLyric = ""
        lastPlaying = null
    }
    val playing = player?.playWhenReady == true &&
        player.playbackState != Player.STATE_ENDED &&
        player.playbackState != Player.STATE_IDLE
    val playIntent = player?.playWhenReady == true &&
        player.playbackState != Player.STATE_ENDED
    val stopped = player?.playbackState == Player.STATE_ENDED ||
        player?.playbackState == Player.STATE_IDLE
    val foreground = DynamicIslandController.appForeground.value
    if (playing || (song != null && !stopped)) {
        idleEligibleMediaId = mediaId
    }
    if (playIntent || foreground) {
        idleHidden = false
        idleSinceMs = null
    }
    val idleCandidate = song != null && !playIntent &&
        (!stopped || mediaId == idleEligibleMediaId)
    if (idleCandidate && !foreground && !shadeHidden) {
        val timeoutMs = settings.idleTimeout.minutes * 60_000L
        if (timeoutMs <= 0L) {
            idleHidden = false
            idleSinceMs = null
        } else {
            val now = android.os.SystemClock.elapsedRealtime()
            val since = idleSinceMs ?: now.also { idleSinceMs = it }
            idleHidden = now - since >= timeoutMs
        }
    } else if (!idleCandidate) {
        idleSinceMs = null
        if (song == null) {
            idleHidden = false
            idleEligibleMediaId = null
        }
    }
    val shouldShow = dynamicIslandShouldShow(
        songPresent = song != null,
        stopped = stopped,
        idleEligible = mediaId == idleEligibleMediaId,
        idleHidden = idleHidden,
        shadeHidden = shadeHidden,
        foreground = foreground,
        playerSuppressed = DynamicIslandController.playerSuppressed.value,
    )
    if (!shouldShow) {
        if (song == null || idleHidden) {
            expanded = false
            progress = 0f
        }
        removeWindows()
        return
    }
    if (windowRoot == null) rebuild()
    if (!windowAdded) addWindows()
    song ?: return
    val positionMs = interpolatedPositionMs(player, playing)
    val durationMs = player?.duration?.takeIf { it > 0L } ?: 0L
    lastDurationMs = durationMs
    if (settings.mini.showLyric || settings.expanded.showLyric) {
        fetchLyricsIfNeeded(song, durationMs)
    }
    val (lyricLine, nextLyricLine) = currentLyricLines(positionMs)
    paint(song, playing, lyricLine, nextLyricLine, positionMs, durationMs, settings)
    loadCoverIfNeeded(song)
    if (player != null) prefetchNeighbours(player, settings)
}

/** Warms the next and previous tracks in the queue. */
internal fun DynamicIslandEngine.prefetchNeighbours(player: Player, settings: DynamicIslandSettings) {
    val count = player.mediaItemCount
    if (count <= 1) return
    val current = player.currentMediaItemIndex
    val neighbours = listOf(player.nextMediaItemIndex, player.previousMediaItemIndex)
        .filter { it in 0 until count && it != current }
        .distinct()
        .map { player.getMediaItemAt(it).toSong() }
        .filter { it.videoId != lastMediaId }
    val key = lastMediaId + "|" + neighbours.joinToString(",") { it.videoId }
    if (key == lastPrefetchKey) return
    lastPrefetchKey = key
    for (neighbour in neighbours) {
        ArtworkPrefetch.enqueue(
            context,
            listOf(neighbour.artworkAt(COVER_PX)),
            COVER_PX,
        )
        loadCoverIfNeeded(neighbour)
        if (settings.mini.showLyric || settings.expanded.showLyric) {
            fetchLyrics(neighbour, neighbour.durationMillis(), prefetch = true)
        }
    }
}

internal fun DynamicIslandEngine.interpolatedPositionMs(player: Player?, playing: Boolean): Long {
    val reported = player?.currentPosition?.coerceAtLeast(0L) ?: 0L
    val now = android.os.SystemClock.elapsedRealtime()
    val speed = player?.playbackParameters?.speed?.takeIf { it > 0f } ?: 1f
    val extrapolated = if (playing && positionAnchorAtMs > 0L &&
        positionAnchorMediaId == lastMediaId
    ) {
        positionAnchorMs + ((now - positionAnchorAtMs) * speed).toLong()
    } else {
        reported
    }
    val drift = abs(extrapolated - reported)
    return if (!playing || drift > 750L || positionAnchorMediaId != lastMediaId) {
        positionAnchorMs = reported
        positionAnchorAtMs = now
        positionAnchorMediaId = lastMediaId
        reported
    } else {
        if (reported > positionAnchorMs) {
            positionAnchorMs = reported
            positionAnchorAtMs = now
        }
        extrapolated.coerceAtLeast(reported)
    }
}

internal fun DynamicIslandEngine.paint(
    song: Song,
    playing: Boolean,
    lyricLine: LyricLine?,
    nextLyricLine: LyricLine?,
    positionMs: Long,
    durationMs: Long,
    settings: DynamicIslandSettings,
) {
    val lyric = lyricLine?.text
    val capsuleText = when {
        settings.mini.showLyric || settings.preset == DynamicIslandPreset.LYRICS ->
            lyric?.takeIf { it.isNotBlank() } ?: song.title
        settings.mini.showTitle -> song.title
        else -> ""
    }
    if (capsuleText != lastTitle) {
        lastTitle = capsuleText
        capsuleTitleView?.text = capsuleText
    }
    if (song.title != lastHeaderTitle) {
        lastHeaderTitle = song.title
        headerTitle?.text = song.title
    }
    if (song.artist != lastSubtitle) {
        lastSubtitle = song.artist
        headerArtist?.text = song.artist
    }
    val subLines = lyricSubLines?.takeIf { lyricSubFor == song.videoId }
    val subIndex = lyricLine?.let { line -> lyrics?.indexOfFirst { it.timeMs == line.timeMs } } ?: -1
    val subText = subLines?.getOrNull(subIndex)?.text?.takeIf { it.isNotBlank() }
    val lyricText = subText ?: lyric?.takeIf { it.isNotBlank() }
        ?: if (lyricsCheckedFor == song.videoId && lyrics.isNullOrEmpty()) {
            context.getString(R.string.dynamic_island_no_lyrics)
        } else if (lyricsCheckedFor != song.videoId) {
            retainedLyricText
        } else {
            ""
        }
    if (lyric != null && lyric.isNotBlank()) retainedLyricText = lyric
    if (lyricText != lastLyric) fitExpandedLyric(lyricText, settings)
    val nextSubText = subLines?.getOrNull(subIndex + 1)?.text?.takeIf { it.isNotBlank() }
    val nextLyricText = nextSubText ?: nextLyricLine?.text?.takeIf { it.isNotBlank() } ?: ""
    val palette = palette(settings.expanded)
    romanizeButton?.alpha = if (lyricMode == "roman") 1f else 0.55f
    translateButton?.alpha = if (lyricMode == "translate") 1f else 0.55f
    val karaoke = if (subText == null && lyricLine != null && lyricText == lyricLine.text) {
        karaokeText(lyricLine, nextLyricLine, positionMs, palette)
    } else {
        null
    }
    val lyricKey = lyricText + "|" + (karaoke?.second ?: -1)
    if (lyricKey != lastLyricKey) {
        lastLyricKey = lyricKey
        lastLyric = lyricText
        lyricView?.text = karaoke?.first ?: lyricText
    }
    if (nextLyricText != lastNextLyric) {
        lastNextLyric = nextLyricText
        nextLyricView?.text = nextLyricText
    }
    if (playing != lastPlaying) {
        lastPlaying = playing
        val icon = MediaWidgetSnapshot.toggleIconRes(playing)
        val label = context.getString(if (playing) R.string.pause else R.string.play)
        bigPlayPauseButton?.setImageResource(icon)
        bigPlayPauseButton?.contentDescription = label
        waveformView?.playing = playing
        expandedWaveformView?.playing = playing
    }
    waveformView?.barColor = artworkColor
    expandedWaveformView?.barColor = artworkColor
    coverBitmap?.let { bitmap ->
        if (bitmap !== lastPaintedCoverBitmap) {
            lastPaintedCoverBitmap = bitmap
            coverView?.setImageBitmap(bitmap)
            headerCover?.setImageBitmap(bitmap)
        }
    }
    if (!scrubbing && seekView != null) {
        val fraction = if (durationMs > 0L) {
            (positionMs.toFloat() / durationMs).coerceIn(0f, 1f)
        } else {
            0f
        }
        seekView?.playing = playing
        seekView?.fraction = fraction
        val elapsedText = formatTime(positionMs)
        if (elapsedText != lastElapsedText) {
            lastElapsedText = elapsedText
            elapsedView?.text = elapsedText
        }
        val remainingText = if (durationMs > 0L) {
            "-" + formatTime((durationMs - positionMs).coerceAtLeast(0L))
        } else {
            ""
        }
        if (remainingText != lastRemainingText) {
            lastRemainingText = remainingText
            remainingView?.text = remainingText
        }
    }
}

/** Sizes the expanded card's lyric so the whole sung line fits its two reserved rows. */
internal fun DynamicIslandEngine.fitExpandedLyric(text: String, settings: DynamicIslandSettings) {
    val view = lyricView ?: return
    val configuredSp = settings.expanded.lyricFontSizeSp * settings.sizeScale
    val availablePx = dp(expandedWidthDp(settings)) -
        2 * dp(18f * settings.sizeScale)
    if (text.isBlank() || availablePx <= 0) {
        view.textSize = configuredSp
        return
    }
    val floorSp = maxOf(10f * settings.sizeScale, configuredSp * 0.625f)
        .coerceAtMost(configuredSp)
    val paint = TextPaint(view.paint)
    var sizeSp = configuredSp
    while (sizeSp > floorSp) {
        paint.textSize = TypedValue.applyDimension(
            TypedValue.COMPLEX_UNIT_SP, sizeSp,
            context.resources.displayMetrics,
        )
        val rows = StaticLayout.Builder
            .obtain(text, 0, text.length, paint, availablePx)
            .setAlignment(Layout.Alignment.ALIGN_NORMAL)
            .setLineSpacing(view.lineSpacingExtra, view.lineSpacingMultiplier)
            .setIncludePad(view.includeFontPadding)
            .setBreakStrategy(view.breakStrategy)
            .setHyphenationFrequency(view.hyphenationFrequency)
            .build()
            .lineCount
        if (rows <= 2) break
        sizeSp = maxOf(floorSp, sizeSp - 1f)
    }
    view.textSize = sizeSp
}

internal fun DynamicIslandEngine.paintTimes(fraction: Float) {
    if (lastDurationMs <= 0L) return
    val positionMs = (fraction * lastDurationMs).toLong()
    val elapsedText = formatTime(positionMs)
    if (elapsedText != lastElapsedText) {
        lastElapsedText = elapsedText
        elapsedView?.text = elapsedText
    }
    val remainingText = "-" + formatTime(lastDurationMs - positionMs)
    if (remainingText != lastRemainingText) {
        lastRemainingText = remainingText
        remainingView?.text = remainingText
    }
}

internal fun DynamicIslandEngine.formatTime(ms: Long): String {
    val totalSeconds = ms / 1000L
    val minutes = totalSeconds / 60L
    val seconds = totalSeconds % 60L
    return "%d:%02d".format(java.util.Locale.ROOT, minutes, seconds)
}
