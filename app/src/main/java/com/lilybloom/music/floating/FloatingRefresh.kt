package com.lilybloom.music.floating

import android.graphics.Bitmap
import android.graphics.Color
import android.os.SystemClock
import android.view.View
import androidx.media3.common.Player
import coil3.SingletonImageLoader
import coil3.request.ImageRequest
import coil3.request.SuccessResult
import coil3.request.allowHardware
import coil3.toBitmap
import com.lilybloom.music.R
import com.lilybloom.music.data.model.Song
import com.lilybloom.music.data.model.artworkAt
import com.lilybloom.music.data.model.durationMillis
import com.lilybloom.music.playback.StableSessionPlayer
import com.lilybloom.music.playback.toSong
import com.lilybloom.music.widget.MediaWidgetSnapshot
import java.util.Locale
import kotlin.math.abs
import kotlin.math.roundToInt
import kotlin.math.roundToLong
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch
import com.lilybloom.music.floating.FloatingLyricsEngine.Companion.ARTWORK_PX
import com.lilybloom.music.floating.FloatingLyricsEngine.Companion.LYRIC_CLOCK_DRIFT_MS
import com.lilybloom.music.floating.FloatingLyricsEngine.Companion.LYRIC_CLOCK_SLEW_MIN_MS
import com.lilybloom.music.floating.FloatingLyricsEngine.Companion.LYRIC_CLOCK_STALL_MS


internal fun FloatingLyricsEngine.prepareIfIdle() {
    val player = controller ?: return
    if (player.playbackState == Player.STATE_IDLE) player.prepare()
}

internal fun FloatingLyricsEngine.togglePlayPause() {
    val player = controller ?: return
    if (player.playWhenReady) {
        player.pause()
    } else {
        if (player.playbackState == Player.STATE_ENDED) player.seekTo(0L)
        prepareIfIdle()
        player.play()
    }
    refresh()
}

internal fun FloatingLyricsEngine.refresh() {
    if (destroyed) return
    if (popupClosing) return
    val player = controller
    val item = player?.currentMediaItem
    val currentSong = item?.toSong()
    val mediaId = item?.mediaId
    playing = player?.playWhenReady == true &&
        player.playbackState != Player.STATE_ENDED &&
        player.playbackState != Player.STATE_IDLE
    durationMs = player?.duration?.takeIf { it > 0L }
        ?: currentSong?.durationMillis()?.takeIf { it > 0L }
        ?: 0L
    val trackChanged = mediaId != song?.videoId
    if (trackChanged) {
        song = currentSong
        lyricRenderKey = ""
        if (mediaId != artworkForMediaId) {
            loadArtworkIfNeeded(currentSong)
        }
    }
    val fetchCheckKey = "$mediaId|$durationMs"
    if (trackChanged || fetchCheckKey != lastFetchCheckKey) {
        lastFetchCheckKey = fetchCheckKey
        fetchLyricsIfNeeded(currentSong)
    }
    if (trackChanged) ensureModeLines()

    val style = FloatingLyricsPreferences.style.value
    val hideForPause = style.hideWhenPaused && !playing
    if (hideForPause) {
        if (bubbleAdded) {
            removeWindow(bubbleRoot, bubbleAdded)
            bubbleAdded = false
        }
        if (popupAdded) {
            finishPopupImmediately()
        }
        return
    }
    if (!bubbleAdded) {
        bubbleAdded = addWindow(bubbleRoot, bubbleParams)
    }
    if (!popupOpen) return

    val palette = palette(style)
    val titleText = currentSong?.title
        ?: context.getString(R.string.widget_nothing_played)
    if (titleView?.text?.toString() != titleText) {
        titleView?.text = titleText
    }
    val artistText = currentSong?.artist.orEmpty()
    if (artistView?.text?.toString() != artistText) {
        artistView?.text = artistText
    }
    val artistVisibility =
        if (currentSong?.artist.isNullOrBlank()) View.GONE else View.VISIBLE
    if (artistView?.visibility != artistVisibility) {
        artistView?.visibility = artistVisibility
    }
    val toggleKey = "$playing|${palette.onBackground}"
    if (toggleKey != playPauseKey) {
        playPauseKey = toggleKey
        playPauseButton?.apply {
            setImageResource(MediaWidgetSnapshot.toggleIconRes(playing))
            contentDescription = context.getString(
                MediaWidgetSnapshot.toggleLabelRes(playing),
            )
            setColorFilter(palette.onBackground)
        }
    }
    val sampledMs = if (scrubbing && durationMs > 0L) {
        (scrubFraction * durationMs).toLong()
    } else {
        livePositionMs()
    }
    val positionMs = if (scrubbing) {
        sampledMs
    } else {
        lyricClockPositionMs(sampledMs, mediaId)
    }
    seekView?.wavePlaying = playing
    if (!scrubbing) {
        seekView?.let { seek ->
            val raw = if (durationMs > 0L) {
                (positionMs.toFloat() / durationMs).coerceIn(0f, 1f)
            } else {
                0f
            }
            val steps = seek.width.takeIf { it > 0 }?.toFloat()
            seek.fraction = if (steps != null) {
                (raw * steps).roundToInt() / steps
            } else {
                raw
            }
        }
    }
    paintTimes(positionMs)
    updateLyricWindow(positionMs, palette)
}

/** The playhead the player's own lyrics read. */
internal fun FloatingLyricsEngine.livePositionMs(): Long {
    val controllerPosition =
        controller?.currentPosition?.coerceAtLeast(0L) ?: 0L
    val live = StableSessionPlayer.running ?: return controllerPosition
    val expectedId = controller?.currentMediaItem?.mediaId
        ?: song?.videoId
        ?: return controllerPosition
    if (live.currentMediaItem?.mediaId != expectedId) {
        return controllerPosition
    }
    return live.currentPosition.coerceAtLeast(0L)
}

internal fun FloatingLyricsEngine.anchorLyricPosition(
    positionMs: Long,
    mediaId: String?,
    nowUptimeMs: Long = SystemClock.uptimeMillis(),
    speed: Float = playbackSpeed(),
) {
    lyricAnchorPositionMs = positionMs
    lyricAnchorUptimeMs = nowUptimeMs
    lyricAnchorMediaId = mediaId
    lyricAnchorSpeed = speed
}

/** Where the song is on the lyric clock: the anchored sample extrapolated by the wall at. */
internal fun FloatingLyricsEngine.lyricClockPositionMs(sampleMs: Long, mediaId: String?): Long {
    val now = SystemClock.uptimeMillis()
    val speed = playbackSpeed()
    if (sampleMs != lastClockSampleMs) {
        lastClockSampleMs = sampleMs
        lastClockSampleAtMs = now
        if (lyricClockStalled &&
            mediaId != null && mediaId == lyricAnchorMediaId
        ) {
            anchorLyricPosition(
                lyricAnchorPositionMs, mediaId, now, speed,
            )
        }
        lyricClockStalled = false
    }
    if (!playing || mediaId == null || lyricAnchorPositionMs < 0L ||
        lyricAnchorMediaId != mediaId || speed != lyricAnchorSpeed
    ) {
        anchorLyricPosition(sampleMs, mediaId, now, speed)
        return sampleMs
    }
    val extrapolatedMs = lyricAnchorPositionMs +
        ((now - lyricAnchorUptimeMs).coerceAtLeast(0L) * speed)
            .roundToLong()
    if (lyricClockStalled) {
        return lyricAnchorPositionMs.coerceAtLeast(0L)
    }
    if (now - lastClockSampleAtMs > LYRIC_CLOCK_STALL_MS) {
        lyricClockStalled = true
        anchorLyricPosition(extrapolatedMs, mediaId, now, speed)
        return extrapolatedMs.coerceAtLeast(0L)
    }
    val driftMs = sampleMs - extrapolatedMs
    if (abs(driftMs) > LYRIC_CLOCK_DRIFT_MS) {
        anchorLyricPosition(sampleMs, mediaId, now, speed)
        return sampleMs
    }
    if (abs(driftMs) > LYRIC_CLOCK_SLEW_MIN_MS) {
        val correctionMs = driftMs / 4L
        lyricAnchorPositionMs += correctionMs
        return (extrapolatedMs + correctionMs).coerceAtLeast(0L)
    }
    return extrapolatedMs.coerceAtLeast(0L)
}

internal fun FloatingLyricsEngine.playbackSpeed(): Float =
    controller?.playbackParameters?.speed?.takeIf { it > 0f } ?: 1f

internal fun FloatingLyricsEngine.paintTimes(positionMs: Long? = null) {
    val position = positionMs ?: if (scrubbing && durationMs > 0L) {
        (scrubFraction * durationMs).toLong()
    } else {
        livePositionMs()
    }
    val elapsedText = formatTime(position)
    if (elapsedView?.text?.toString() != elapsedText) {
        elapsedView?.text = elapsedText
    }
    val remainingText = if (durationMs > 0L) {
        "-" + formatTime((durationMs - position).coerceAtLeast(0L))
    } else {
        ""
    }
    if (remainingView?.text?.toString() != remainingText) {
        remainingView?.text = remainingText
    }
}

internal fun FloatingLyricsEngine.formatTime(ms: Long): String {
    val totalSeconds = ms / 1000L
    return "%d:%02d".format(Locale.ROOT, totalSeconds / 60L, totalSeconds % 60L)
}

internal fun FloatingLyricsEngine.loadArtworkIfNeeded(forSong: Song?) {
    val id = forSong?.videoId ?: return
    val url = forSong.artworkAt(ARTWORK_PX) ?: forSong.thumbnailUrl ?: return
    artworkJob?.cancel()
    artworkJob = scope.launch {
        val request = ImageRequest.Builder(context)
            .data(url)
            .size(ARTWORK_PX)
            .allowHardware(false)
            .build()
        val result = runCatching {
            SingletonImageLoader.get(context).execute(request)
        }.getOrNull()
        val bitmap = (result as? SuccessResult)?.image?.toBitmap()
            ?: return@launch
        if (song?.videoId != id) return@launch
        artworkBitmap = bitmap
        artworkForMediaId = id
        artworkDominant = dominantColour(bitmap)
        if (popupClosing) {
            popupStyleDirty = true
            return@launch
        }
        coverView?.setImageBitmap(bitmap)
        applyPopupBackground()
    }
}

/** The cover's average saturated colour, deepened by the palette. */
internal fun FloatingLyricsEngine.dominantColour(bitmap: Bitmap): Int {
    val sample = runCatching {
        Bitmap.createScaledBitmap(bitmap, 16, 16, true)
    }.getOrNull() ?: return Color.BLACK
    var red = 0L
    var green = 0L
    var blue = 0L
    var count = 0L
    for (x in 0 until sample.width) {
        for (y in 0 until sample.height) {
            val pixel = sample.getPixel(x, y)
            val max = maxOf(Color.red(pixel), Color.green(pixel), Color.blue(pixel))
            val min = minOf(Color.red(pixel), Color.green(pixel), Color.blue(pixel))
            if (max - min < 24) continue
            red += Color.red(pixel)
            green += Color.green(pixel)
            blue += Color.blue(pixel)
            count++
        }
    }
    if (count == 0L) return 0xFF1C1E24.toInt()
    return Color.rgb(
        (red / count).toInt(),
        (green / count).toInt(),
        (blue / count).toInt(),
    )
}
