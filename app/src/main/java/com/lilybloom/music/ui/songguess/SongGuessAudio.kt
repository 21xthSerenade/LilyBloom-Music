package com.lilybloom.music.ui.songguess

import android.content.Context
import android.net.Uri
import android.os.Handler
import android.os.Looper
import androidx.annotation.OptIn
import androidx.media3.common.AudioAttributes
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.source.DefaultMediaSourceFactory
import com.lilybloom.music.data.model.Song
import com.lilybloom.music.data.model.durationMillis
import com.lilybloom.music.playback.AudioCache
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

internal enum class GuessAudioState { IDLE, LOADING, PLAYING, PAUSED, ENDED, ERROR }

/** Short, isolated playback for Guess the Song. Never touches the main player. */
@OptIn(UnstableApi::class)
internal class SongGuessAudio(private val context: Context) {
    private var player: ExoPlayer? = null
    private val _state = MutableStateFlow(GuessAudioState.IDLE)
    val state: StateFlow<GuessAudioState> = _state.asStateFlow()
    val isPlaying: Boolean get() = _state.value == GuessAudioState.PLAYING
    private val _firstPlayingAtMs = MutableStateFlow<Long?>(null)
    val firstPlayingAtMs: StateFlow<Long?> = _firstPlayingAtMs.asStateFlow()
    private var preparedKey: String? = null
    private var limitMs: Long = Long.MAX_VALUE
    private val handler = Handler(Looper.getMainLooper())
    private val limitCheck = object : Runnable {
        override fun run() {
            val current = player ?: return
            val position = runCatching { current.currentPosition }.getOrElse {
                stop()
                _state.value = GuessAudioState.ERROR
                return
            }
            if (position >= limitMs) {
                runCatching { current.pause() }
                _state.value = GuessAudioState.ENDED
                return
            }
            if (_state.value == GuessAudioState.PLAYING ||
                _state.value == GuessAudioState.LOADING
            ) {
                handler.postDelayed(this, 100L)
            }
        }
    }

    /** Buffers one 20 second snippet, paused, for every hint level. */
    fun prepare(song: Song, startMs: Long, reportError: Boolean = false): Boolean {
        val key = "${song.videoId}:${song.localUri}:$startMs"
        if (preparedKey == key && player != null) return true
        val ready = start(song, MAX_SNIPPET_MS, startMs, autoplay = false)
        if (ready) {
            preparedKey = key
        } else if (!reportError) {
            _state.value = GuessAudioState.IDLE
        }
        return ready
    }

    fun playSnippet(song: Song, durationMs: Long, startMs: Long): Boolean {
        if (!prepare(song, startMs, reportError = true)) return false
        val current = player ?: return false
        limitMs = durationMs.coerceIn(1L, MAX_SNIPPET_MS)
        handler.removeCallbacks(limitCheck)
        val position = runCatching { current.currentPosition }.getOrElse {
            stop()
            _state.value = GuessAudioState.ERROR
            return false
        }
        if (position >= limitMs || _state.value == GuessAudioState.ENDED) {
            if (runCatching { current.seekTo(0L) }.isFailure) {
                stop()
                _state.value = GuessAudioState.ERROR
                return false
            }
        }
        _state.value = GuessAudioState.LOADING
        val played = runCatching { current.play() }.isSuccess
        if (!played) {
            stop()
            _state.value = GuessAudioState.ERROR
            return false
        }
        handler.post(limitCheck)
        return true
    }

    fun play(song: Song, durationMs: Long, startMs: Long = 0L): Boolean =
        start(song, durationMs, startMs)

    fun preview(song: Song): Boolean {
        val duration = song.durationMillis().takeIf { it > 0L } ?: Long.MAX_VALUE / 4
        return start(song, duration, 0L)
    }

    fun pause() {
        runCatching { player?.pause() }
        if (player != null && _state.value != GuessAudioState.ENDED &&
            _state.value != GuessAudioState.ERROR
        ) {
            _state.value = GuessAudioState.PAUSED
        }
    }

    fun resume(): Boolean {
        val current = player ?: return false
        if (_state.value == GuessAudioState.ENDED) return false
        _state.value = GuessAudioState.LOADING
        if (runCatching { current.play() }.isFailure) {
            stop()
            _state.value = GuessAudioState.ERROR
            return false
        }
        handler.removeCallbacks(limitCheck)
        handler.post(limitCheck)
        return true
    }

    fun toggle(): Boolean = when (_state.value) {
        GuessAudioState.PLAYING -> {
            pause()
            true
        }
        GuessAudioState.PAUSED -> resume()
        GuessAudioState.LOADING -> {
            pause()
            true
        }
        GuessAudioState.IDLE, GuessAudioState.ENDED, GuessAudioState.ERROR -> false
    }

    private fun start(
        song: Song,
        durationMs: Long,
        startMs: Long,
        autoplay: Boolean = true,
    ): Boolean {
        stop()
        return runCatching {
            startLocked(song, durationMs, startMs, autoplay)
        }.getOrElse {
            stop()
            _state.value = GuessAudioState.ERROR
            false
        }
    }

    private fun startLocked(
        song: Song,
        durationMs: Long,
        startMs: Long,
        autoplay: Boolean,
    ): Boolean {
        _firstPlayingAtMs.value = null
        limitMs = durationMs
        _state.value = if (autoplay) GuessAudioState.LOADING else GuessAudioState.IDLE
        val localUri = song.localUri
        val source = if (localUri != null) {
            null to Uri.parse(localUri)
        } else {
            if (!Regex("[A-Za-z0-9_-]{11}").matches(song.videoId)) {
                _state.value = GuessAudioState.ERROR
                return false
            }
            AudioCache.opusShareSource(song.videoId) ?: run {
                _state.value = GuessAudioState.ERROR
                return false
            }
        }
        val start = startMs.coerceAtLeast(0L)
        val end = if (durationMs >= Long.MAX_VALUE / 8) {
            C.TIME_END_OF_SOURCE
        } else {
            start + durationMs.coerceAtLeast(1L)
        }
        val clipping = MediaItem.ClippingConfiguration.Builder()
            .setStartPositionMs(start)
        if (end != C.TIME_END_OF_SOURCE) clipping.setEndPositionMs(end)
        val item = MediaItem.Builder()
            .setUri(source.second)
            .setClippingConfiguration(clipping.build())
            .build()
        val factory = source.first
        val mediaSource = if (factory != null) {
            DefaultMediaSourceFactory(factory).createMediaSource(item)
        } else {
            DefaultMediaSourceFactory(context).createMediaSource(item)
        }
        val next = ExoPlayer.Builder(context.applicationContext).build().apply {
            setAudioAttributes(
                AudioAttributes.Builder()
                    .setUsage(C.USAGE_MEDIA)
                    .setContentType(C.AUDIO_CONTENT_TYPE_MUSIC)
                    .build(),
                false,
            )
            repeatMode = Player.REPEAT_MODE_OFF
            addListener(object : Player.Listener {
                override fun onIsPlayingChanged(isPlaying: Boolean) {
                    if (player !== this@apply) return
                    if (isPlaying) {
                        if (_firstPlayingAtMs.value == null) {
                            _firstPlayingAtMs.value = System.currentTimeMillis()
                        }
                        _state.value = GuessAudioState.PLAYING
                    } else if (playbackState == Player.STATE_ENDED) {
                        _state.value = GuessAudioState.ENDED
                    } else if (_state.value == GuessAudioState.PLAYING) {
                        _state.value = GuessAudioState.PAUSED
                    }
                }

                override fun onPlaybackStateChanged(playbackState: Int) {
                    if (player !== this@apply) return
                    when (playbackState) {
                        Player.STATE_ENDED -> _state.value = GuessAudioState.ENDED
                        Player.STATE_BUFFERING -> {
                            if (playWhenReady &&
                                _state.value != GuessAudioState.PAUSED &&
                                _state.value != GuessAudioState.ERROR
                            ) {
                                _state.value = GuessAudioState.LOADING
                            }
                        }
                    }
                }

                override fun onPlayerError(error: PlaybackException) {
                    if (player !== this@apply) return
                    _state.value = GuessAudioState.ERROR
                }
            })
        }
        player = next
        next.setMediaSource(mediaSource)
        next.prepare()
        if (autoplay) next.play()
        return true
    }

    fun stop() {
        handler.removeCallbacks(limitCheck)
        preparedKey = null
        limitMs = Long.MAX_VALUE
        player?.let {
            runCatching {
                it.pause()
                it.stop()
                it.release()
            }
        }
        player = null
        _firstPlayingAtMs.value = null
        _state.value = GuessAudioState.IDLE
    }
}

private const val MAX_SNIPPET_MS = 20_000L
