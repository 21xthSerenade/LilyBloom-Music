package com.lilybloom.music.ui.lyricvideo

import android.content.Context
import android.os.Handler
import android.os.Looper
import androidx.media3.common.AudioAttributes
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.source.DefaultMediaSourceFactory
import com.lilybloom.music.data.model.Song
import com.lilybloom.music.ui.player.EDGE_FADE_IN_MS
import com.lilybloom.music.ui.player.EDGE_FADE_OUT_MS
import com.lilybloom.music.ui.player.ShareTimeline
import com.lilybloom.music.ui.player.lyricSongAudioFor
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive

/**
 * The song segment under the lyric video preview, on a player of its
 * own so the preview leaves no trace in the queue, the history or the
 * notification. It plays exactly the stretches the export cuts — the
 * timeline's segments, from the same source the exporter reads — laid
 * back to back, so changing the picked lines re-cuts what is heard and
 * the words light on the audio's own clock rather than a silent guess
 * at it. No picked lines, no timeline, no audio: the studio stops this
 * the moment the selection empties.
 *
 * Positions are spoken in output time — milliseconds into the video —
 * and translated to a segment and an offset inside it here, which is
 * what lets the seek slider seek the song and the timer read the video.
 */
@UnstableApi
internal class LyricVideoAudio(private val context: Context) {

    /** Told when the segment plays to its end. */
    var onEnded: (() -> Unit)? = null

    /** Told when the audio cannot be had or stops being playable. */
    var onUnavailable: (() -> Unit)? = null

    private var segments: List<Pair<Long, Long>> = emptyList()

    /** Output milliseconds before each segment, for the frame clock. */
    private var segmentStartsMs = LongArray(0)

    /** The whole segment's length in output milliseconds, fades included. */
    private var totalMs = 0L
    private var ready = false

    /**
     * The edge fades, as a volume ramp read off the player's own
     * position — the same ramps the exporter bakes in, so the preview
     * sounds like the file. Polled while playing rather than timed,
     * so buffering holds the ramp with the audio instead of spending
     * it in silence, and every stop, pause and seek settles the volume
     * for where the segment actually stands.
     */
    private val fadeHandler = Handler(Looper.getMainLooper())
    private val fadeTick = object : Runnable {
        override fun run() {
            if (!isReady) return
            applyFadeGain()
            if (player.isPlaying || player.playWhenReady) {
                fadeHandler.postDelayed(this, FADE_POLL_MS)
            }
        }
    }

    private val playerDelegate = lazy {
        ExoPlayer.Builder(context.applicationContext)
            // Same as the main player: dynamic scheduling leaves the
            // reported position stale, and the preview sweep reads
            // that as stutter and delay.
            .experimentalSetDynamicSchedulingEnabled(false)
            .build().apply {
            setAudioAttributes(
                AudioAttributes.Builder()
                    .setUsage(C.USAGE_MEDIA)
                    .setContentType(C.AUDIO_CONTENT_TYPE_MUSIC)
                    .build(),
                false,
            )
            repeatMode = Player.REPEAT_MODE_OFF
            addListener(object : Player.Listener {
                override fun onPlaybackStateChanged(playbackState: Int) {
                    if (playbackState == Player.STATE_ENDED) {
                        fadeHandler.removeCallbacks(fadeTick)
                        volume = 1f
                        onEnded?.invoke()
                    }
                }

                override fun onPlayerError(error: PlaybackException) {
                    ready = false
                    fadeHandler.removeCallbacks(fadeTick)
                    volume = 1f
                    onUnavailable?.invoke()
                }
            })
        }
    }
    private val player: ExoPlayer by playerDelegate

    /**
     * Load [song]'s segment for [timeline] and start it at [fromOutputMs]
     * when [play] is set. False when the song's audio cannot be had at
     * all; the studio then runs its silent clock and says so. Loading a
     * new timeline replaces the old segment whole, which is the re-sync
     * a changed selection asks for.
     */
    suspend fun load(
        song: Song,
        timeline: ShareTimeline,
        fromOutputMs: Long,
        play: Boolean,
    ): Boolean {
        val source = lyricSongAudioFor(song)
        if (source == null || timeline.segments.isEmpty()) {
            ready = false
            fadeHandler.removeCallbacks(fadeTick)
            return false
        }
        // A newer timeline may have replaced this load while the source
        // was being found; never let the stale segment sound.
        currentCoroutineContext().ensureActive()
        val (factory, uri) = source
        val mediaSourceFactory = if (factory != null) {
            DefaultMediaSourceFactory(factory)
        } else {
            DefaultMediaSourceFactory(context)
        }
        val sources = timeline.segments.map { (start, end) ->
            val item = MediaItem.Builder()
                .setUri(uri)
                .setClippingConfiguration(
                    MediaItem.ClippingConfiguration.Builder()
                        .setStartPositionMs(start.coerceAtLeast(0L))
                        .setEndPositionMs(end.coerceAtLeast(start + 1L))
                        .build(),
                )
                .build()
            mediaSourceFactory.createMediaSource(item)
        }
        segments = timeline.segments
        segmentStartsMs = LongArray(segments.size)
        var before = 0L
        segments.forEachIndexed { index, (start, end) ->
            segmentStartsMs[index] = before
            before += (end - start).coerceAtLeast(0L)
        }
        totalMs = before
        player.setMediaSources(sources)
        seekToOutput(fromOutputMs)
        player.prepare()
        ready = true
        // Off the requested start, not the not-yet-landed seek.
        player.volume = fadeGainAt(fromOutputMs)
        if (play) {
            player.play()
            startFadePoll()
        } else {
            player.pause()
            fadeHandler.removeCallbacks(fadeTick)
        }
        return true
    }

    /** Whether a segment is loaded and playable. */
    val isReady: Boolean get() = ready && playerDelegate.isInitialized()

    /**
     * Whether the segment is actually sounding right now, as opposed to
     * loading or buffering with play requested. The preview clock holds
     * its extrapolated position while this is false, so a stall freezes
     * the words with the audio instead of running ahead of it.
     */
    val isPlaying: Boolean
        get() = playerDelegate.isInitialized() && player.isPlaying

    fun play() {
        if (isReady) {
            applyFadeGain()
            player.play()
            startFadePoll()
        }
    }

    fun pause() {
        fadeHandler.removeCallbacks(fadeTick)
        if (playerDelegate.isInitialized()) runCatching {
            player.pause()
            // Settled for the paused position, so resuming mid-segment
            // is full level and resuming at an edge still ramps.
            if (isReady) applyFadeGain() else player.volume = 1f
        }
    }

    private fun startFadePoll() {
        fadeHandler.removeCallbacks(fadeTick)
        fadeHandler.post(fadeTick)
    }

    /** The volume the segment's current position calls for. */
    private fun applyFadeGain() {
        if (!playerDelegate.isInitialized() || totalMs <= 0L) return
        player.volume = fadeGainAt(outputPositionMs())
    }

    /** Edge-fade gain at [positionMs] into the segment. */
    private fun fadeGainAt(positionMs: Long): Float {
        if (totalMs <= 0L) return 1f
        val position = positionMs.coerceIn(0L, totalMs)
        // A very short segment fades over a share of itself rather
        // than never reaching full level.
        val fadeIn = minOf(EDGE_FADE_IN_MS, totalMs / 4).coerceAtLeast(1L)
        val fadeOut = minOf(EDGE_FADE_OUT_MS, totalMs / 2).coerceAtLeast(1L)
        var gain = 1f
        if (position < fadeIn) gain = minOf(gain, position.toFloat() / fadeIn)
        val remaining = totalMs - position
        if (remaining < fadeOut) gain = minOf(gain, remaining.toFloat() / fadeOut)
        return gain.coerceIn(0f, 1f)
    }

    /** Seek to [outputMs] into the video, across segment boundaries. */
    fun seekToOutput(outputMs: Long) {
        if (!playerDelegate.isInitialized() || segments.isEmpty()) return
        var left = outputMs.coerceAtLeast(0L)
        var landed = false
        segments.forEachIndexed { index, (start, end) ->
            val length = (end - start).coerceAtLeast(1L)
            if (!landed && left < length) {
                player.seekTo(index, left)
                landed = true
            }
            left -= length
        }
        if (!landed) {
            player.seekTo(segments.lastIndex, (segments.last().second - segments.last().first - 1L)
                .coerceAtLeast(0L))
        }
        // The volume for where the seek lands, settled now rather than
        // at the next poll: a seek back to the start ramps in again,
        // a seek to the middle is full level at once. The player's
        // reported position still names the old spot until the seek
        // lands, so the gain is read off the target.
        if (totalMs > 0L) player.volume = fadeGainAt(outputMs)
    }

    /** Where the segment has reached, in output milliseconds. */
    fun outputPositionMs(): Long {
        if (!playerDelegate.isInitialized() || segments.isEmpty()) return 0L
        // Asked every frame by the preview clock: a table lookup, not
        // a walk over the segments building a sublist each time.
        val index = player.currentMediaItemIndex.coerceIn(0, segments.lastIndex)
        val segmentLength = (segments[index].second - segments[index].first)
            .coerceAtLeast(0L)
        return segmentStartsMs[index] +
            player.currentPosition.coerceIn(0L, segmentLength)
    }

    fun stop() {
        ready = false
        segments = emptyList()
        segmentStartsMs = LongArray(0)
        totalMs = 0L
        fadeHandler.removeCallbacks(fadeTick)
        if (playerDelegate.isInitialized()) {
            runCatching {
                player.pause()
                player.stop()
                player.clearMediaItems()
                player.volume = 1f
            }
        }
    }

    fun release() {
        ready = false
        fadeHandler.removeCallbacks(fadeTick)
        if (playerDelegate.isInitialized()) {
            runCatching { player.release() }
        }
    }
}

/** How often the edge-fade ramp re-reads the player's position. */
private const val FADE_POLL_MS = 40L
