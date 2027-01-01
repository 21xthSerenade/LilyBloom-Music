package com.lilybloom.music.widget

import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import androidx.core.content.ContextCompat
import androidx.media3.common.Player
import androidx.media3.session.MediaController
import androidx.media3.session.SessionCommand
import androidx.media3.session.SessionToken
import com.lilybloom.music.playback.ACTION_TOGGLE_FAVORITE
import com.lilybloom.music.playback.ACTION_TOGGLE_SHUFFLE
import com.lilybloom.music.playback.PlaybackService
import com.lilybloom.music.MainActivity
import com.lilybloom.music.floating.FloatingGuideRequest
import com.lilybloom.music.floating.FloatingLyricsController
import com.lilybloom.music.floating.FloatingToggleResult
import java.util.concurrent.atomic.AtomicBoolean

/** The widget's transport buttons. */
class MediaWidgetActions : BroadcastReceiver() {

    override fun onReceive(context: Context, intent: Intent) {
        val action = intent.action?.takeIf { it in ACTIONS || it == ACTION_SEEK }
            ?: return
        val seekFraction = intent.getFloatExtra(EXTRA_SEEK_FRACTION, -1f)
        val app = context.applicationContext

        if (action == ACTION_FLOATING) {
            val result = FloatingLyricsController.toggle(app)
            if (result == FloatingToggleResult.NEEDS_PERMISSION) {
                FloatingGuideRequest.request()
                runCatching {
                    app.startActivity(
                        Intent(app, MainActivity::class.java)
                            .addFlags(
                                Intent.FLAG_ACTIVITY_NEW_TASK or
                                    Intent.FLAG_ACTIVITY_SINGLE_TOP,
                            )
                            .putExtra(FloatingGuideRequest.EXTRA_SHOW_GUIDE, true),
                    )
                }
            }
            MediaWidget.refresh(app)
            return
        }

        val optimisticMediaId = if (action == ACTION_TOGGLE) {
            val snapshot = MediaWidgetSnapshot.loadForWidget(app)
            snapshot.mediaId?.also { mediaId ->
                val optimistic = !snapshot.isPlaying
                MediaWidgetSnapshot.setOptimisticPlaying(app, mediaId, optimistic)
                MediaWidgetProgress.pushGlyph(app, optimistic)
                MediaWidgetProgress.sync(app)
            }
        } else {
            null
        }

        val pending = goAsync()
        val handler = Handler(Looper.getMainLooper())
        val token = SessionToken(app, ComponentName(app, PlaybackService::class.java))
        val future = MediaController.Builder(app, token).buildAsync()

        val done = AtomicBoolean(false)
        fun release() {
            if (!done.compareAndSet(false, true)) return
            MediaController.releaseFuture(future)
            runCatching { pending.finish() }
        }

        future.addListener(
            {
                val controller = runCatching { future.get() }.getOrNull()
                if (controller == null) {
                    if (optimisticMediaId != null) {
                        MediaWidgetSnapshot.clearOptimisticPlaying(app)
                        MediaWidgetProgress.pushGlyph(
                            app,
                            MediaWidgetSnapshot.loadForWidget(app).isPlaying,
                        )
                        MediaWidget.refresh(app)
                    }
                } else {
                    val ran = runCatching {
                        controller.execute(action, seekFraction)
                    }.getOrDefault(false)
                    if (ran) {
                        fun confirm() {
                            val playing = runCatching { controller.playWhenReady }
                                .getOrDefault(MediaWidgetSnapshot.loadForWidget(app).isPlaying)
                            val mediaId = runCatching {
                                controller.currentMediaItem?.mediaId
                            }.getOrNull() ?: optimisticMediaId
                            if (MediaWidgetSnapshot.confirmPlaying(app, mediaId, playing)) {
                                MediaWidgetProgress.pushGlyph(app, playing)
                                MediaWidgetProgress.sync(app)
                                MediaWidget.refresh(app)
                            } else if (action != ACTION_TOGGLE) {
                                MediaWidget.refresh(app)
                            }
                        }
                        runCatching {
                            controller.addListener(object : Player.Listener {
                                override fun onPlayWhenReadyChanged(
                                    playWhenReady: Boolean,
                                    reason: Int,
                                ) {
                                    confirm()
                                }
                            })
                        }
                        handler.postDelayed(::confirm, CONFIRM_READ_MS)
                        handler.postDelayed(::confirm, CONFIRM_REFRESH_MS)
                        handler.postDelayed(
                            ::confirm,
                            MediaWidgetSnapshot.OVERRIDE_SETTLE_MS + CONFIRM_SETTLE_MARGIN_MS,
                        )
                    } else if (optimisticMediaId != null) {
                        MediaWidgetSnapshot.clearOptimisticPlaying(app)
                        MediaWidgetProgress.pushGlyph(
                            app,
                            MediaWidgetSnapshot.loadForWidget(app).isPlaying,
                        )
                        MediaWidget.refresh(app)
                    }
                }
                handler.postDelayed(::release, SETTLE_MS)
            },
            ContextCompat.getMainExecutor(app),
        )
        handler.postDelayed(::release, GIVE_UP_MS)
        if (optimisticMediaId != null) {
            handler.postDelayed(
                { MediaWidget.refresh(app) },
                MediaWidgetSnapshot.OPTIMISTIC_TTL_MS + EXPIRY_MARGIN_MS,
            )
        }
    }

    /** True when the command reached a live or restored queue. */
    private fun MediaController.execute(
        action: String,
        seekFraction: Float = -1f,
    ): Boolean {
        if (mediaItemCount == 0) return false
        when (action) {
            ACTION_SEEK -> {
                if (seekFraction < 0f || duration <= 0L) return false
                seekTo((duration * seekFraction.coerceIn(0f, 1f)).toLong())
            }
            ACTION_TOGGLE -> if (playWhenReady) {
                pause()
            } else {
                if (playbackState == Player.STATE_ENDED) seekTo(0L)
                prepareIfIdle()
                play()
            }
            ACTION_NEXT -> {
                seekToNextMediaItem()
                prepareIfIdle()
            }
            ACTION_PREVIOUS -> {
                seekToPreviousMediaItem()
                prepareIfIdle()
            }
            ACTION_LIKE -> sendCustomCommand(
                SessionCommand(ACTION_TOGGLE_FAVORITE, Bundle.EMPTY),
                Bundle.EMPTY,
            )
            ACTION_SHUFFLE -> sendCustomCommand(
                SessionCommand(ACTION_TOGGLE_SHUFFLE, Bundle.EMPTY),
                Bundle.EMPTY,
            )
        }
        return true
    }

    /** An idle player ignores transport commands until it is prepared. */
    private fun MediaController.prepareIfIdle() {
        if (playbackState == Player.STATE_IDLE) prepare()
    }

    companion object {

        const val ACTION_TOGGLE = "com.lilybloom.music.widget.TOGGLE"
        const val ACTION_NEXT = "com.lilybloom.music.widget.NEXT"
        const val ACTION_PREVIOUS = "com.lilybloom.music.widget.PREVIOUS"
        const val ACTION_LIKE = "com.lilybloom.music.widget.LIKE"
        const val ACTION_SHUFFLE = "com.lilybloom.music.widget.SHUFFLE"
        const val ACTION_FLOATING = "com.lilybloom.music.widget.FLOATING"
        const val ACTION_SEEK = "com.lilybloom.music.widget.SEEK"
        private const val EXTRA_SEEK_FRACTION = "seek_fraction"

        /** Tap-to-seek on the wavy bar: one intent per zone. */
        fun seekPendingIntent(context: Context, fraction: Float): PendingIntent {
            val zone = (fraction * 10).toInt().coerceIn(0, 9)
            return PendingIntent.getBroadcast(
                context,
                REQUEST_SEEK_BASE + zone,
                Intent(context, MediaWidgetActions::class.java)
                    .setAction(ACTION_SEEK)
                    .setData(
                        android.net.Uri.parse("lilybloom://widget-seek/$zone"),
                    )
                    .putExtra(EXTRA_SEEK_FRACTION, fraction),
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
            )
        }

        fun pendingIntent(context: Context, action: String): PendingIntent =
            PendingIntent.getBroadcast(
                context,
                REQUEST_BASE + ACTIONS.indexOf(action),
                Intent(context, MediaWidgetActions::class.java).setAction(action),
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
            )

        /** The floating button's tap. */
        fun floatingPendingIntent(context: Context): PendingIntent =
            if (FloatingLyricsController.canDrawOverlays(context)) {
                pendingIntent(context, ACTION_FLOATING)
            } else {
                PendingIntent.getActivity(
                    context,
                    REQUEST_FLOATING_GUIDE,
                    Intent(context, MainActivity::class.java)
                        .addFlags(
                            Intent.FLAG_ACTIVITY_NEW_TASK or
                                Intent.FLAG_ACTIVITY_SINGLE_TOP,
                        )
                        .putExtra(FloatingGuideRequest.EXTRA_SHOW_GUIDE, true),
                    PendingIntent.FLAG_UPDATE_CURRENT or
                        PendingIntent.FLAG_IMMUTABLE,
                )
            }

        private const val REQUEST_FLOATING_GUIDE = 200

        private val ACTIONS =
            listOf(
                ACTION_TOGGLE, ACTION_NEXT, ACTION_PREVIOUS,
                ACTION_LIKE, ACTION_SHUFFLE, ACTION_FLOATING,
            )

        private const val REQUEST_BASE = 100
        private const val REQUEST_SEEK_BASE = 300

        /** How long the binding is kept after the command, so the service can settle. */
        private const val SETTLE_MS = 2_000L

        /** Backstop for a session that never connects. */
        private const val GIVE_UP_MS = 7_000L

        /** First authoritative read-back, once the session has reported. */
        private const val CONFIRM_READ_MS = 300L

        /** Second read-back, after the service publish has had its say. */
        private const val CONFIRM_REFRESH_MS = 900L

        /** Slack past the override window before the settling read-back. */
        private const val CONFIRM_SETTLE_MARGIN_MS = 200L

        /** Slack past the optimistic glyph's expiry before repainting it away. */
        private const val EXPIRY_MARGIN_MS = 250L
    }
}
