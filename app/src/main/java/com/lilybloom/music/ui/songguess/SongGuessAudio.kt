package com.lilybloom.music.ui.songguess

import android.content.Context
import android.net.Uri
import androidx.annotation.OptIn
import androidx.media3.common.AudioAttributes
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.source.DefaultMediaSourceFactory
import com.lilybloom.music.data.model.Song
import com.lilybloom.music.playback.AudioCache

/** Short, isolated playback for Guess the Song questions. */
@OptIn(UnstableApi::class)
internal class SongGuessAudio(private val context: Context) {
    private var player: ExoPlayer? = null

    fun play(song: Song, durationMs: Long, startMs: Long = 0L): Boolean {
        stop()
        val localUri = song.localUri
        val source = if (localUri != null) {
            null to Uri.parse(localUri)
        } else {
            if (!Regex("[A-Za-z0-9_-]{11}").matches(song.videoId)) return false
            AudioCache.opusShareSource(song.videoId) ?: return false
        }
        val start = startMs.coerceAtLeast(0L)
        val item = MediaItem.Builder()
            .setUri(source.second)
            .setClippingConfiguration(
                MediaItem.ClippingConfiguration.Builder()
                    .setStartPositionMs(start)
                    .setEndPositionMs(start + durationMs.coerceAtLeast(1L))
                    .build(),
            )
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
            setMediaSource(mediaSource)
            prepare()
            play()
        }
        player = next
        return true
    }

    fun stop() {
        player?.let {
            runCatching {
                it.pause()
                it.stop()
                it.release()
            }
        }
        player = null
    }
}
