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

/** The primary way the ambient player reaches a locked phone. */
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
                    firedForTrack = null
                    AmbientFullScreen.cancel(context)
                }
                Intent.ACTION_SCREEN_OFF -> {
                    firedForTrack = null
                }
                Intent.ACTION_SCREEN_ON -> {
                    scheduleEvaluate(delayMs = 0L)
                    handler.removeCallbacks(wakeRecheckRunnable)
                    handler.postDelayed(wakeRecheckRunnable, WAKE_RECHECK_MS)
                }
            }
        }
    }

    private val snapshotListener =
        SharedPreferences.OnSharedPreferenceChangeListener { _, _ ->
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

    /** A window changed somewhere. */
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
        firedForTrack = track
        lastLaunchElapsedMs = now
        runCatching { context.startActivity(AmbientFullScreen.activityIntent(context)) }
    }

    companion object {
        /** Whether the shared accessibility service is enabled. */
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
