package com.lilybloom.music.playback

import com.lilybloom.music.playback.audio.AudioBlock
import com.lilybloom.music.playback.audio.FloatAudioProcessor
import kotlin.math.abs

/**
 * The player sheet's "Ruang": a small Schroeder-style room.
 *
 * Four damped feedback combs into two series allpasses per channel, the
 * classic cheap reverb. It is deliberately modest: wet levels stay low,
 * feedback stays below the point where the tail builds up, and the wet
 * mix glides between rooms instead of stepping, so switching rooms mid
 * track does not click. [SoundRoom.HENING] is a true bypass once the
 * glide settles, and the tail is flushed on seek like every other stage.
 *
 * Mono and multichannel blocks run the same network per channel; the
 * comb lengths are staggered per channel so stereo does not collapse
 * into a single correlated wash.
 */
class RoomReverbProcessor : FloatAudioProcessor {

    @Volatile
    var room: SoundRoom = SoundRoom.HENING

    /** Whether the room is adding anything right now, tail included. */
    val isEngaged: Boolean
        get() = room != SoundRoom.HENING || wet > WET_EPSILON

    private var sampleRate = 0
    private var channelCount = 0

    /** Per channel, per comb: ring, write index and the damping lowpass state. */
    private var combRings: Array<Array<FloatArray>> = emptyArray()
    private var combIndex: Array<IntArray> = emptyArray()
    private var combLowpass: Array<FloatArray> = emptyArray()

    /** Per channel, per allpass: ring and write index. */
    private var allpassRings: Array<Array<FloatArray>> = emptyArray()
    private var allpassIndex: Array<IntArray> = emptyArray()

    /** The wet mix as it stands, gliding towards [SoundRoom.wet]. */
    private var wet = 0f

    override fun configure(sampleRate: Int, channelCount: Int) {
        this.sampleRate = sampleRate
        this.channelCount = channelCount
        if (sampleRate <= 0 || channelCount < 1) {
            combRings = emptyArray()
            allpassRings = emptyArray()
            return
        }
        combRings = Array(channelCount) { channel ->
            Array(COMB_MS.size) { comb ->
                FloatArray(framesFor(COMB_MS[comb] + channel * CHANNEL_STAGGER_MS))
            }
        }
        combIndex = Array(channelCount) { IntArray(COMB_MS.size) }
        combLowpass = Array(channelCount) { FloatArray(COMB_MS.size) }
        allpassRings = Array(channelCount) { channel ->
            Array(ALLPASS_MS.size) { stage ->
                FloatArray(framesFor(ALLPASS_MS[stage] + channel * CHANNEL_STAGGER_MS))
            }
        }
        allpassIndex = Array(channelCount) { IntArray(ALLPASS_MS.size) }
        wet = room.wet
    }

    override fun process(block: AudioBlock) {
        if (block.frameCount == 0 || combRings.isEmpty()) return
        if (block.channelCount != channelCount) return
        val target = room
        if (target == SoundRoom.HENING && wet <= WET_EPSILON) {
            wet = 0f
            return
        }
        if (wet == 0f) {
            // Coming out of bypass: the rings still hold an old tail.
            combRings.forEach { channel -> channel.forEach { it.fill(0f) } }
            allpassRings.forEach { channel -> channel.forEach { it.fill(0f) } }
            combLowpass.forEach { it.fill(0f) }
        }
        val feedback = target.feedback
        val damping = target.damping
        // One glide step per block is plenty: blocks arrive every few ms.
        wet += (target.wet - wet) * GLIDE
        if (abs(target.wet - wet) < WET_EPSILON) wet = target.wet
        val wetNow = wet
        val dry = 1f - wetNow * DRY_DUCK

        for (frame in 0 until block.frameCount) {
            val base = frame * channelCount
            for (channel in 0 until channelCount) {
                val input = block.samples[base + channel]
                var tail = 0f
                val rings = combRings[channel]
                val indices = combIndex[channel]
                val lowpass = combLowpass[channel]
                for (comb in rings.indices) {
                    val ring = rings[comb]
                    val index = indices[comb]
                    val delayed = ring[index]
                    val damped = delayed * (1f - damping) + lowpass[comb] * damping
                    lowpass[comb] = damped
                    ring[index] = input + damped * feedback
                    indices[comb] = if (index + 1 == ring.size) 0 else index + 1
                    tail += delayed
                }
                tail *= COMB_SUM_GAIN
                val stages = allpassRings[channel]
                val stageIndices = allpassIndex[channel]
                for (stage in stages.indices) {
                    val ring = stages[stage]
                    val index = stageIndices[stage]
                    val delayed = ring[index]
                    val out = delayed - tail * ALLPASS_GAIN
                    ring[index] = tail + out * ALLPASS_GAIN
                    stageIndices[stage] = if (index + 1 == ring.size) 0 else index + 1
                    tail = out
                }
                block.samples[base + channel] = input * dry + tail * wetNow
            }
        }
    }

    override fun flush() {
        combRings.forEach { channel -> channel.forEach { it.fill(0f) } }
        allpassRings.forEach { channel -> channel.forEach { it.fill(0f) } }
        combLowpass.forEach { it.fill(0f) }
        wet = room.wet
    }

    override fun reset() {
        combRings = emptyArray()
        combIndex = emptyArray()
        combLowpass = emptyArray()
        allpassRings = emptyArray()
        allpassIndex = emptyArray()
        wet = 0f
        sampleRate = 0
        channelCount = 0
    }

    private fun framesFor(ms: Float): Int =
        (sampleRate * ms / 1_000f).toInt().coerceAtLeast(1)

    private companion object {
        /** Comb lengths around the classic Freeverb set, trimmed for a small room. */
        val COMB_MS = floatArrayOf(25.3f, 26.9f, 28.9f, 30.7f)
        val ALLPASS_MS = floatArrayOf(5.0f, 1.7f)
        const val CHANNEL_STAGGER_MS = 0.37f
        const val ALLPASS_GAIN = 0.5f

        /** Four combs summed: pulled back so the tail sits under the dry signal. */
        const val COMB_SUM_GAIN = 0.22f

        /** How much of the wet level comes out of the dry, keeping loudness roughly even. */
        const val DRY_DUCK = 0.35f
        const val GLIDE = 0.08f
        const val WET_EPSILON = 0.0005f
    }
}
