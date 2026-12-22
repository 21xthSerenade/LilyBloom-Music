package com.lilybloom.music.wear.ui

import android.content.Context
import android.os.Build
import android.os.VibrationEffect
import android.os.Vibrator
import android.os.VibratorManager
import android.provider.Settings
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import com.lilybloom.music.wear.data.NowPlaying

/** The watch's motor, with a short pattern for each playback event. */
class WearHaptics internal constructor(context: Context) {
    private val app = context.applicationContext

    private val vibrator: Vibrator? = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
        (context.getSystemService(Context.VIBRATOR_MANAGER_SERVICE) as? VibratorManager)?.defaultVibrator
    } else {
        @Suppress("DEPRECATION")
        context.getSystemService(Context.VIBRATOR_SERVICE) as? Vibrator
    }

    private val pauseEffect = VibrationEffect.createWaveform(
        longArrayOf(0L, 22L, 38L, 16L),
        intArrayOf(0, 200, 0, 120),
        -1,
    )
    private val resumeEffect = VibrationEffect.createWaveform(
        longArrayOf(0L, 14L, 22L, 20L),
        intArrayOf(0, 120, 0, 200),
        -1,
    )

    fun pause() = play(pauseEffect)

    fun resume() = play(resumeEffect)

    private fun play(effect: VibrationEffect) {
        val motor = vibrator ?: return
        if (!motor.hasVibrator()) return
        val enabled = runCatching {
            Settings.System.getInt(
                app.contentResolver,
                Settings.System.HAPTIC_FEEDBACK_ENABLED,
                1,
            ) != 0
        }.getOrDefault(true)
        if (!enabled) return
        motor.vibrate(effect)
    }
}

@Composable
fun rememberWearHaptics(): WearHaptics {
    val context = LocalContext.current
    return remember(context) { WearHaptics(context) }
}

/** Buzzes once when the phone's playback pauses or resumes. */
@Composable
fun PlaybackHapticsEffect(np: NowPlaying) {
    val haptics = rememberWearHaptics()
    val ambient = LocalAmbient.current
    var lastMediaId by remember { mutableStateOf<String?>(null) }
    var lastPlaying by remember { mutableStateOf<Boolean?>(null) }

    LaunchedEffect(np.mediaId, np.playing, np.hapticFeedback, ambient.active) {
        val previousMediaId = lastMediaId
        val previousPlaying = lastPlaying
        lastMediaId = np.mediaId
        lastPlaying = np.playing
        if (!np.hapticFeedback ||
            previousMediaId == null ||
            previousPlaying == null ||
            ambient.active
        ) {
            return@LaunchedEffect
        }
        if (previousMediaId == np.mediaId && previousPlaying != np.playing) {
            if (np.playing) haptics.resume() else haptics.pause()
        }
    }
}
