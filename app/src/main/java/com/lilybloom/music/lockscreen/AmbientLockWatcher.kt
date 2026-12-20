package com.lilybloom.music.lockscreen

import android.content.BroadcastReceiver
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.SharedPreferences
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.provider.Settings
import android.view.accessibility.AccessibilityEvent
import androidx.core.content.ContextCompat
import com.lilybloom.music.widget.MediaWidgetSnapshot

/**
 * The primary way the ambient player reaches a locked phone: the
 * accessibility service the Dynamic Island already uses, watching for
 * the keyguard while music plays and opening [AmbientActivity]
 * directly.
 *
 * The full-screen intent in [AmbientFullScreen] is the platform's
 * documented door, but on some phones (Motorola in particular) it
 * never launches even with every allowance granted: the lock screen
 * keeps the ordinary media card and nothing else happens. A service
 * bound by the system is exempt from background-activity-launch
 * restrictions, and [AmbientActivity] is `showWhenLocked` and
 * `turnScreenOn`, so a direct launch from the accessibility service
 * lands over the keyguard where the notification could not. The
 * full-screen intent stays as the fallback for phones where the
 * accessibility service is not enabled; the activity is singleTop,
 * so both paths firing is one screen, not two.
 *
 * The watcher reads no screen content. Its signals are the screen
 * and unlock broadcasts, window-state accessibility events (type and
 * package only, like the island), the keyguard state, and the same
 * playback snapshot the widgets read. It launches only while all of
 * these hold: ambient is on, a track is playing, the screen is on,
 * and the keyguard is up. Screen off is deliberately not a launch
 * moment here, so pressing the power button is never fought; waking
 * to the keyguard is. Headset play with the screen off is the
 * full-screen intent's moment.
 *
 * De-duplication is once per track per wake. Dismissing ambient back
 * to the keyguard is respected for that track; the next track, the
 * next wake after screen off, the next press of play after a pause,
 * or unlocking and locking again may open it once more. A cooldown
 * between attempts keeps a burst of window events from becoming a
 * launch loop if the system silently refuses one.
 */
class AmbientLockWatcher(private val context: Context) {

    private val handler = Handler(Looper.getMainLooper())

    /** The track ambient was last auto-opened for in this wake. */
    private var firedForTrack: String? = null

    /** Elapsed-realtime of the last launch attempt, for the cooldown. */
    private var lastLaunchElapsedMs: Long = 0L

    private var started = false

    private val evaluateRunnable = Runnable { evaluate() }
    private val wakeRecheckRunnable = Runnable { evaluate() }

    private val screenReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context, intent: Intent) {
            when (intent.action) {
                Intent.ACTION_USER_PRESENT -> {
                    // Unlocked: stand down and re-arm for the next lock.
                    firedForTrack = null
                    AmbientFullScreen.cancel(context)
                }
                Intent.ACTION_SCREEN_OFF -> {
                    // A new wake may open ambient once more. No launch
                    // now: the power button is the listener saying the
                    // phone sleeps, and the full-screen intent covers
                    // play pressed while the screen is off.
                    firedForTrack = null
                }
                Intent.ACTION_SCREEN_ON -> {
                    // Waking to the keyguard. The keyguard state can
                    // lag the broadcast by a beat, so check again
                    // shortly after; de-duplication keeps it to one.
                    scheduleEvaluate(delayMs = 0L)
                    handler.removeCallbacks(wakeRecheckRunnable)
                    handler.postDelayed(wakeRecheckRunnable, WAKE_RECHECK_MS)
                }
            }
        }
    }

    private val snapshotListener =
        SharedPreferences.OnSharedPreferenceChangeListener { _, _ ->
            // Play, pause and track changes are published here. The
            // writer is the playback service's thread; evaluate on
            // the main thread, coalesced, because lyric lines also
            // republish the snapshot while a song plays.
            scheduleEvaluate(delayMs = COALESCE_MS)
        }

    private val ambientPrefsListener =
        SharedPreferences.OnSharedPreferenceChangeListener { _, _ ->
            scheduleEvaluate(delayMs = 0L)
        }

    fun start() {
        if (started) return
        started = true
        ContextCompat.registerReceiver(
            context,
            screenReceiver,
            IntentFilter().apply {
                addAction(Intent.ACTION_SCREEN_ON)
                addAction(Intent.ACTION_SCREEN_OFF)
                addAction(Intent.ACTION_USER_PRESENT)
            },
            ContextCompat.RECEIVER_NOT_EXPORTED,
        )
        MediaWidgetSnapshot.prefs(context)
            .registerOnSharedPreferenceChangeListener(snapshotListener)
        AmbientPreferences.prefs(context)
            .registerOnSharedPreferenceChangeListener(ambientPrefsListener)
        scheduleEvaluate(delayMs = 0L)
    }

    fun stop() {
        if (!started) return
        started = false
        handler.removeCallbacks(evaluateRunnable)
        handler.removeCallbacks(wakeRecheckRunnable)
        runCatching { context.unregisterReceiver(screenReceiver) }
        MediaWidgetSnapshot.prefs(context)
            .unregisterOnSharedPreferenceChangeListener(snapshotListener)
        AmbientPreferences.prefs(context)
            .unregisterOnSharedPreferenceChangeListener(ambientPrefsListener)
        firedForTrack = null
    }

    /**
     * A window changed somewhere. The keyguard coming up, the shade
     * opening over it, and ambient itself appearing all arrive this
     * way; only the event type is read, never its content.
     */
    fun onAccessibilitySignal(eventType: Int) {
        if (!started) return
        if (eventType == AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED) {
            scheduleEvaluate(delayMs = COALESCE_MS)
        }
    }

    private fun scheduleEvaluate(delayMs: Long) {
        if (!started) return
        if (delayMs <= 0L) {
            handler.removeCallbacks(evaluateRunnable)
            handler.post(evaluateRunnable)
        } else if (!handler.hasCallbacks(evaluateRunnable)) {
            handler.postDelayed(evaluateRunnable, delayMs)
        }
    }

    private fun evaluate() {
        if (!started) return
        if (!AmbientPreferences.isEnabled(context)) {
            firedForTrack = null
            return
        }
        val snapshot = MediaWidgetSnapshot.load(context)
        if (!snapshot.hasTrack || !snapshot.isPlaying) {
            // Pause re-arms: the next press of play on the locked
            // phone may open ambient again.
            firedForTrack = null
            return
        }
        if (!AmbientFullScreen.isScreenOn(context)) return
        if (!AmbientFullScreen.isLocked(context)) {
            firedForTrack = null
            return
        }
        val track = snapshot.mediaId ?: return
        if (AmbientFullScreen.isShowing) {
            firedForTrack = track
            return
        }
        if (firedForTrack == track) return
        val now = SystemClock.elapsedRealtime()
        if (now - lastLaunchElapsedMs < LAUNCH_COOLDOWN_MS) return
        // Mark before launching: a launch the system silently refuses
        // must not retry on every window event. The next wake, track
        // or press of play is the retry, and the full-screen intent
        // fallback is still posted by the playback service.
        firedForTrack = track
        lastLaunchElapsedMs = now
        runCatching { context.startActivity(AmbientFullScreen.activityIntent(context)) }
    }

    companion object {
        /**
         * Whether the shared accessibility service is enabled, which
         * is what makes this direct-launch path available at all.
         * Read from the system's enabled-services setting, the same
         * way the island reads it.
         */
        fun isServiceEnabled(context: Context): Boolean {
            val expected = ComponentName(
                context.packageName,
                "com.lilybloom.music.island.DynamicIslandAccessibilityService",
            )
            val enabled = Settings.Secure.getString(
                context.contentResolver,
                Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES,
            ) ?: return false
            return enabled.split(':').any { entry ->
                ComponentName.unflattenFromString(entry) == expected
            }
        }

        /** The system screen where the service is enabled or disabled. */
        fun accessibilitySettingsIntent(): Intent =
            Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS)

        /** Second keyguard check after waking; the first can race it. */
        private const val WAKE_RECHECK_MS = 900L

        /** Window events and snapshot writes arrive in bursts. */
        private const val COALESCE_MS = 350L

        /** Shortest gap between two launch attempts, whatever fires. */
        private const val LAUNCH_COOLDOWN_MS = 2_500L
    }
}
