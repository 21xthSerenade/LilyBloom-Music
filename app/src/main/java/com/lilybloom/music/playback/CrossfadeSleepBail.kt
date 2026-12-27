package com.lilybloom.music.playback

import android.os.SystemClock
import android.util.Log
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.common.Timeline
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.ExoPlayer
import com.lilybloom.music.data.listentogether.ListenTogether
import com.lilybloom.music.data.settings.AppSettings
import com.lilybloom.music.data.settings.MixBlend
import com.lilybloom.music.data.settings.MixDeck
import com.lilybloom.music.data.settings.MixTransitionView
import com.lilybloom.music.playback.audio.bitperfect.BitPerfectOutput
import com.lilybloom.music.data.settings.SmartAnalysis
import com.lilybloom.music.data.settings.TrackAnalysisState
import com.lilybloom.music.data.settings.TransitionWindow
import com.lilybloom.music.data.lyrics.LyricLine
import com.lilybloom.music.data.model.QueueEntryIdentity
import com.lilybloom.music.playback.loopmix.LoopMixPort
import com.lilybloom.music.playback.loopmix.LoopMixRenderer
import com.lilybloom.music.playback.loopmix.LoopMixSession
import com.lilybloom.music.playback.loopmix.LoopRegion
import com.lilybloom.music.playback.smart.CrossfadeMode
import com.lilybloom.music.playback.smart.LoopMix
import com.lilybloom.music.playback.smart.FILTER_ECHO_AT
import com.lilybloom.music.playback.smart.FilterTransitionVariant
import com.lilybloom.music.playback.smart.MixWaveform
import com.lilybloom.music.playback.smart.TrackAnalysis
import com.lilybloom.music.playback.smart.TransitionPlan
import com.lilybloom.music.playback.smart.TransitionStyle
import com.lilybloom.music.playback.smart.TransitionTrackInfo
import com.lilybloom.music.playback.smart.echoTailSeconds
import com.lilybloom.music.playback.smart.planTransition
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.ceil
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.pow
import kotlin.math.round
import kotlin.math.roundToInt
import kotlin.math.roundToLong
import kotlin.math.sin
import java.util.Locale
import com.lilybloom.music.playback.CrossfadeController.Phase
import com.lilybloom.music.playback.CrossfadeController.Companion.TAG
import com.lilybloom.music.playback.CrossfadeController.Companion.BAIL_MS

/** Starts [Phase.SLEEP_FADE]: the track playing right now is faded to silence on its own. */
internal fun CrossfadeController.beginSleepFadeOut(fade: Long) {
    val out = active()
    sleepFadeMs = fade.coerceAtLeast(1L)
    sleepFadeStartPositionMs = out.currentPosition
    sleepFadeStartGain = out.volume
    outgoing = out
    incoming = null
    handedOff = false
    Log.d(TAG, "sleep timer due: fading out over ${fade}ms instead of transitioning")
    phase = Phase.SLEEP_FADE
}

/** The fade-out proper. */
internal fun CrossfadeController.driveSleepFade() {
    val out = outgoing ?: return finishSleepFade()
    if (!SleepTimer.afterTrack.value) {
        out.volume = 1f
        outgoing = null
        phase = Phase.IDLE
        return
    }
    val elapsed = (out.currentPosition - sleepFadeStartPositionMs).coerceAtLeast(0L)
    val progress = (elapsed.toFloat() / sleepFadeMs).coerceIn(0f, 1f)
    out.volume = sleepFadeStartGain * fallGain(progress)
    val done = progress >= 1f ||
        out.playbackState == Player.STATE_ENDED ||
        out.playbackState == Player.STATE_IDLE
    if (done) finishSleepFade()
}

/** Pauses the track the fade-out was run on and retires the timer that asked for it. */
internal fun CrossfadeController.finishSleepFade() {
    outgoing?.pause()
    outgoing?.volume = 1f
    SleepTimer.cancel()
    outgoing = null
    phase = Phase.IDLE
}

/** Ramps the outgoing track away rather than cutting it. */
internal fun CrossfadeController.driveBail() {
    val leaving = leavingOnBail()
    if (leaving == null) {
        finish()
        return
    }
    val progress = (SystemClock.elapsedRealtime() - bailStartedAt).toFloat() / BAIL_MS
    if (progress < 1f) {
        val fall = if (leaving === outgoing && ranOn(leaving)) 0f else bailFromGain * fallGain(progress)
        leaving.volume = slewGain(leaving.volume, fall, GAIN_SLEW_PER_TICK)
        val session = if (handedOff) incoming else outgoing
        session?.let {
            it.volume = slewGain(it.volume, bailSessionGain(bailSessionFromGain, progress), GAIN_SLEW_PER_TICK)
        }
        onBlendHeadroom(headroomFor(session?.volume ?: 1f, leaving.volume))
        return
    }
    finish()
}
