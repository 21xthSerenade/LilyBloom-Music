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

/**
 * The widget's transport buttons.
 *
 * Playback is reached by **binding** the session, never by starting it. That is
 * the whole reason this is possible at all: `startService` and
 * `startForegroundService` are refused from the background on API 26+ and 31+,
 * and a tap on a home-screen widget is the background — but `bindService` is not
 * restricted, and a `MediaController` binds. Same handshake the app itself uses,
 * from [rememberMediaController][com.lilybloom.music.playback.rememberMediaController].
 *
 * Binding also creates [PlaybackService] when needed; its bounded persisted
 * queue is restored before the controller connects, so widget playback works
 * after process death without serializing the full live queue on progress ticks.
 */
class MediaWidgetActions : BroadcastReceiver() {

    override fun onReceive(context: Context, intent: Intent) {
        val action = intent.action?.takeIf { it in ACTIONS } ?: return
        val app = context.applicationContext

        // The floating lyrics button needs no session: it switches
        // the bubble on or off in this process, which the broadcast
        // has just brought up. Permission missing since the widget
        // rendered sends the listener to the in-app guide instead.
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

        // The glyph flips now, before the controller has even
        // connected. Binding the session and waiting for the
        // service to publish the new state left a window in which
        // every render repainted the pre-tap glyph, and the icon
        // ended up one press behind the music. The optimistic state
        // stands in the snapshot (see
        // MediaWidgetSnapshot.loadForWidget) until the session
        // confirms it below or it expires unconfirmed.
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

        // Held open across the connect: a controller that arrives after the
        // broadcast has returned arrives in a process that may already be gone.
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
                    // The session never came up: the optimistic glyph
                    // has nothing to confirm it, so take it back now
                    // rather than at expiry.
                    if (optimisticMediaId != null) {
                        MediaWidgetSnapshot.clearOptimisticPlaying(app)
                        MediaWidgetProgress.pushGlyph(
                            app,
                            MediaWidgetSnapshot.loadForWidget(app).isPlaying,
                        )
                        MediaWidget.refresh(app)
                    }
                } else {
                    val ran = runCatching { controller.execute(action) }.getOrDefault(false)
                    if (ran) {
                        // Authoritative refresh, read from the session
                        // after the command ran — not from the snapshot
                        // the tap started from, and not synchronously:
                        // a MediaController's own state only moves when
                        // the session reports back, so reading it in
                        // this same breath would confirm the pre-tap
                        // state and repaint the old glyph. The listener
                        // confirms the moment the session answers; the
                        // delayed reads cover commands that change no
                        // play state (next while playing) and a session
                        // that refused or redirected the command (a
                        // locked party, the queue's end), where the
                        // reported state overwrites the optimistic flip.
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
                                // The glyph read was stale against a
                                // just-tapped toggle's override, but
                                // this command's own news (a new
                                // track's title and lyric) still
                                // wants its refresh; the render
                                // reads the override, so the glyph
                                // it draws stays the tapped one.
                                MediaWidget.refresh(app)
                            }
                            // A stale toggle read repaints nothing:
                            // the optimistic glyph stands and the
                            // settle read below decides it once.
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
                        // Once more after the service has had its say,
                        // so a track change's title, lyric and like
                        // land even if that publish raced this one.
                        handler.postDelayed(::confirm, CONFIRM_REFRESH_MS)
                        // And once past the override window, where a
                        // still-disagreeing session is a refused
                        // command rather than a stale read, so the
                        // glyph settles back instead of standing
                        // optimistic until expiry.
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
                // Not released on the spot. The command has been sent, but the
                // service still has a stream to resolve before it goes foreground
                // and can hold itself up; dropping the last binding inside that
                // window is how a tap on play ends with a service that shut down
                // instead of one that started playing.
                handler.postDelayed(::release, SETTLE_MS)
            },
            ContextCompat.getMainExecutor(app),
        )
        // If the service never comes up, nothing above ever runs — and a
        // PendingResult that is never finished is a broadcast the system waits out
        // and then reports as not responding.
        handler.postDelayed(::release, GIVE_UP_MS)
        if (optimisticMediaId != null) {
            // Backstop: an optimistic glyph nobody confirmed expires
            // in the snapshot, and this repaint is what takes it off
            // the home screen instead of leaving it standing.
            handler.postDelayed(
                { MediaWidget.refresh(app) },
                MediaWidgetSnapshot.OPTIMISTIC_TTL_MS + EXPIRY_MARGIN_MS,
            )
        }
    }

    /** True when the command reached a live or restored queue. */
    private fun MediaController.execute(action: String): Boolean {
        // No live or restored queue means the buttons have nothing to control.
        if (mediaItemCount == 0) return false
        when (action) {
            ACTION_TOGGLE -> if (playWhenReady) {
                pause()
            } else {
                // Sitting at the end of the queue, play() alone would set
                // playWhenReady on a player with nowhere left to go.
                if (playbackState == Player.STATE_ENDED) seekTo(0L)
                prepareIfIdle()
                play()
            }
            // Skipping does not start anything that wasn't already started —
            // skipping while paused leaves you paused, here as everywhere else.
            // The prepare is so the new track actually loads, and so the session
            // reports it and the widget follows.
            ACTION_NEXT -> {
                seekToNextMediaItem()
                prepareIfIdle()
            }
            ACTION_PREVIOUS -> {
                seekToPreviousMediaItem()
                prepareIfIdle()
            }
            // The same session commands the notification's Favorite and Shuffle
            // send, so the service does the work — optimistic like with a
            // YouTube write behind it, shuffle as one queue transaction — and
            // republishes the widget state when it has.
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

        fun pendingIntent(context: Context, action: String): PendingIntent =
            PendingIntent.getBroadcast(
                context,
                // Distinct per action, so the buttons cannot collapse into
                // one PendingIntent — extras are ignored when they are compared,
                // and only the request code and the action tell them apart.
                REQUEST_BASE + ACTIONS.indexOf(action),
                Intent(context, MediaWidgetActions::class.java).setAction(action),
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
            )

        /**
         * The floating button's tap. With the draw-over-apps
         * permission granted it is a broadcast that toggles the
         * bubble in place; without it, an activity intent that opens
         * the app on the permission guide, since a widget tap is one
         * of the launches Android exempts from the background
         * restrictions and the guide is an in-app popup.
         */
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

        /** How long the binding is kept after the command, so the service can settle. */
        private const val SETTLE_MS = 2_000L

        /** Backstop for a session that never connects. Inside the broadcast window. */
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
