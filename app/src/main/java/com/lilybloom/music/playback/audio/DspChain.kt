package com.lilybloom.music.playback.audio

import android.util.Log
import com.lilybloom.music.BuildConfig
import com.lilybloom.music.playback.EqualizerProcessor
import com.lilybloom.music.playback.KaraokeProcessor
import com.lilybloom.music.playback.LoudnessProcessor
import com.lilybloom.music.playback.RoomReverbProcessor
import com.lilybloom.music.playback.SpatialAudioProcessor
import com.lilybloom.music.playback.TransitionFilterProcessor

/** Composite DSP chain executing LilyBloom Music's custom audio processors in their. */
class DspChain(
    val spatial: SpatialAudioProcessor = SpatialAudioProcessor(),
    val equalizer: EqualizerProcessor = EqualizerProcessor(),
    val transition: TransitionFilterProcessor = TransitionFilterProcessor(),
    val loudness: LoudnessProcessor = LoudnessProcessor(),
    /** First: the vocal mask was computed from the track as decoded, before any shaping. */
    val karaoke: KaraokeProcessor = KaraokeProcessor(),
    /** The player sheet's room, after the equaliser so the tail carries the shaped sound. */
    val room: RoomReverbProcessor = RoomReverbProcessor(),
) : FloatAudioProcessor {

    private var currentSampleRate: Int = 0
    private var processCounter: Long = 0L

    override fun configure(sampleRate: Int, channelCount: Int) {
        this.currentSampleRate = sampleRate
        karaoke.configure(sampleRate, channelCount)
        spatial.configure(sampleRate, channelCount)
        equalizer.configure(sampleRate, channelCount)
        room.configure(sampleRate, channelCount)
        transition.configure(sampleRate, channelCount)
        loudness.configure(sampleRate, channelCount)
    }

    /** A new track has begun gaplessly on this sink; see [LoudnessProcessor.onStreamBoundary]. */
    fun onStreamBoundary() {
        karaoke.onStreamBoundary()
        loudness.onStreamBoundary()
    }

    override fun process(block: AudioBlock) {
        if (block.frameCount == 0) return

        if (BuildConfig.DEBUG) {
            processCounter++
            if (processCounter == 1L || processCounter % 500L == 0L) {
                try {
                    val count = processCounter
                    val frames = block.frameCount
                    val sr = currentSampleRate
                    val spatialOn = spatial.enabled
                    val eqOn = equalizer.isEnabled
                    val transitionOn = transition.isFiltering
                    Log.d(
                        TAG,
                        "process() #$count frames=$frames sr=$sr " +
                            "spatial=$spatialOn eq=$eqOn transition=$transitionOn",
                    )
                } catch (_: Throwable) {
                }
            }
        }

        karaoke.process(block)
        spatial.process(block)
        equalizer.process(block)
        room.process(block)
        transition.process(block)
        loudness.holdLimiter = dspNeedsLimiter(
            equalizerShaping = equalizer.isShaping,
            spatialEnabled = spatial.enabled,
            transitionFiltering = transition.isFiltering,
            echoEngaged = transition.isEchoing,
            roomEngaged = room.isEngaged,
        )

        loudness.process(block)
    }

    @Suppress("DEPRECATION")
    override fun flush() {
        karaoke.flush()
        spatial.flush()
        equalizer.flush()
        room.flush()
        transition.flush()
        loudness.flush()
    }

    override fun reset() {
        processCounter = 0L
        karaoke.reset()
        spatial.reset()
        equalizer.reset()
        room.reset()
        transition.reset()
        loudness.reset()
    }

    companion object {
        private const val TAG = "DspChain"
    }
}

/** Whether any stage can lift the mix past full scale and needs the limiter. */
internal fun dspNeedsLimiter(
    equalizerShaping: Boolean,
    spatialEnabled: Boolean,
    transitionFiltering: Boolean,
    echoEngaged: Boolean,
    roomEngaged: Boolean = false,
): Boolean = equalizerShaping || spatialEnabled || transitionFiltering || echoEngaged || roomEngaged
