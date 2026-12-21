package com.lilybloom.music.ui.lyricvideo

import android.content.Context
import androidx.media3.common.AudioAttributes
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.source.DefaultMediaSourceFactory
import com.lilybloom.music.data.model.Song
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
    private var ready = false

    private val playerDelegate = lazy {
        ExoPlayer.Builder(context.applicationContext).build().apply {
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
                    if (playbackState == Player.STATE_ENDED) onEnded?.invoke()
                }

                override fun onPlayerError(error: PlaybackException) {
                    ready = false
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
        player.setMediaSources(sources)
        seekToOutput(fromOutputMs)
        player.prepare()
        ready = true
        if (play) player.play() else player.pause()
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
        if (isReady) player.play()
    }

    fun pause() {
        if (playerDelegate.isInitialized()) runCatching { player.pause() }
    }

    /** Seek to [outputMs] into the video, across segment boundaries. */
    fun seekToOutput(outputMs: Long) {
        if (!playerDelegate.isInitialized() || segments.isEmpty()) return
        var left = outputMs.coerceAtLeast(0L)
        segments.forEachIndexed { index, (start, end) ->
            val length = (end - start).coerceAtLeast(1L)
            if (left < length) {
                player.seekTo(index, left)
                return
            }
            left -= length
        }
        player.seekTo(segments.lastIndex, (segments.last().second - segments.last().first - 1L)
            .coerceAtLeast(0L))
    }

    /** Where the segment has reached, in output milliseconds. */
    fun outputPositionMs(): Long {
        if (!playerDelegate.isInitialized() || segments.isEmpty()) return 0L
        // Asked every frame by the preview clock: a table lookup, not
        // a walk over the segments building a sublist each time.
        val index = player.currentMediaItemIndex.coerceIn(0, segments.lastIndex)
        return segmentStartsMs[index] + player.currentPosition.coerceAtLeast(0L)
    }

    fun stop() {
        ready = false
        segments = emptyList()
        segmentStartsMs = LongArray(0)
        if (playerDelegate.isInitialized()) {
            runCatching {
                player.pause()
                player.stop()
                player.clearMediaItems()
            }
        }
    }

    fun release() {
        ready = false
        if (playerDelegate.isInitialized()) {
            runCatching { player.release() }
        }
    }
}
