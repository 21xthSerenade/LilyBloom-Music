package com.lilybloom.music.lockscreen

import android.content.ComponentName
import android.os.Bundle
import androidx.core.content.ContextCompat
import androidx.media3.common.Player
import androidx.media3.session.MediaController
import androidx.media3.session.SessionCommand
import androidx.media3.session.SessionToken
import com.google.common.util.concurrent.ListenableFuture
import com.lilybloom.music.playback.ACTION_TOGGLE_FAVORITE
import com.lilybloom.music.playback.ACTION_TOGGLE_SHUFFLE
import com.lilybloom.music.playback.PlaybackService
import com.lilybloom.music.widget.MediaWidgetActions

/** A kept MediaController for the ambient screen: transport and seek run
 *  directly on the session instead of a broadcast plus a fresh bind per tap,
 *  which is where the transport delay came from. */
internal class AmbientTransport(private val activity: AmbientActivity) {
    private var future: ListenableFuture<MediaController>? = null
    private var controller: MediaController? = null

    fun connect() {
        if (future != null) return
        val token = SessionToken(
            activity, ComponentName(activity, PlaybackService::class.java),
        )
        val built = MediaController.Builder(activity, token).buildAsync()
        future = built
        built.addListener(
            { controller = runCatching { built.get() }.getOrNull() },
            ContextCompat.getMainExecutor(activity),
        )
    }

    fun release() {
        future?.let { MediaController.releaseFuture(it) }
        future = null
        controller = null
    }

    /** True when the command ran on the live session. */
    fun execute(action: String): Boolean {
        val live = controller ?: return false
        if (live.mediaItemCount == 0) return false
        return runCatching {
            when (action) {
                MediaWidgetActions.ACTION_TOGGLE -> if (live.playWhenReady) {
                    live.pause()
                } else {
                    if (live.playbackState == Player.STATE_ENDED) live.seekTo(0L)
                    if (live.playbackState == Player.STATE_IDLE) live.prepare()
                    live.play()
                }
                MediaWidgetActions.ACTION_NEXT -> {
                    live.seekToNextMediaItem()
                    if (live.playbackState == Player.STATE_IDLE) live.prepare()
                }
                MediaWidgetActions.ACTION_PREVIOUS -> {
                    live.seekToPreviousMediaItem()
                    if (live.playbackState == Player.STATE_IDLE) live.prepare()
                }
                MediaWidgetActions.ACTION_LIKE -> live.sendCustomCommand(
                    SessionCommand(ACTION_TOGGLE_FAVORITE, Bundle.EMPTY),
                    Bundle.EMPTY,
                )
                MediaWidgetActions.ACTION_SHUFFLE -> live.sendCustomCommand(
                    SessionCommand(ACTION_TOGGLE_SHUFFLE, Bundle.EMPTY),
                    Bundle.EMPTY,
                )
                else -> return false
            }
            true
        }.getOrDefault(false)
    }

    /** Seek to a 0..1 fraction of the current track. */
    fun seekFraction(fraction: Float): Boolean {
        val live = controller ?: return false
        val duration = live.duration
        if (duration <= 0L) return false
        return runCatching {
            live.seekTo((duration * fraction.coerceIn(0f, 1f)).toLong())
            true
        }.getOrDefault(false)
    }
}

/** Transport tap: direct session first, broadcast only as the fallback. */
internal fun AmbientActivity.onTransport(action: String) {
    if (!transport.execute(action)) {
        runCatching { MediaWidgetActions.pendingIntent(this, action).send() }
    }
}
