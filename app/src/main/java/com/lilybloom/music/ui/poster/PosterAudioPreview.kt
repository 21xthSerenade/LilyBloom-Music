package com.lilybloom.music.ui.poster

import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import androidx.compose.ui.draw.clip
import androidx.compose.ui.unit.coerceAtLeast
import androidx.media3.common.AudioAttributes
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.source.DefaultMediaSourceFactory
import com.lilybloom.music.data.model.Song

/** Hears the exported video's song before exporting: the chosen stretch. */
@androidx.annotation.OptIn(UnstableApi::class)
internal class PosterAudioPreview(private val context: android.content.Context) {
    var onEnded: (() -> Unit)? = null

    /** Where the current clip starts in the song, in milliseconds. */
    private var clipStartMs = 0L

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
            })
        }
    }
    private val player: ExoPlayer by playerDelegate

    /** True when [song]'s audio could be opened and the preview started. */
    fun play(song: Song, startMs: Long, durationMs: Long): Boolean {
        val source = posterAudioFor(song) ?: return false
        val item = MediaItem.Builder()
            .setUri(source.uri)
            .setClippingConfiguration(
                MediaItem.ClippingConfiguration.Builder()
                    .setStartPositionMs(startMs.coerceAtLeast(0L))
                    .setEndPositionMs(startMs.coerceAtLeast(0L) + durationMs.coerceAtLeast(1L))
                    .build(),
            )
            .build()
        val mediaSource = if (source.factory != null) {
            DefaultMediaSourceFactory(source.factory).createMediaSource(item)
        } else {
            DefaultMediaSourceFactory(context).createMediaSource(item)
        }
        clipStartMs = startMs.coerceAtLeast(0L)
        player.setMediaSource(mediaSource)
        player.prepare()
        player.play()
        return true
    }

    /** Where the preview has reached in the song, in milliseconds. */
    fun positionMs(): Long {
        if (!playerDelegate.isInitialized()) return clipStartMs
        return clipStartMs + player.currentPosition.coerceAtLeast(0L)
    }

    fun stop() {
        if (!playerDelegate.isInitialized()) return
        runCatching {
            player.pause()
            player.stop()
        }
    }

    fun release() {
        if (playerDelegate.isInitialized()) {
            runCatching { player.release() }
        }
    }
}
