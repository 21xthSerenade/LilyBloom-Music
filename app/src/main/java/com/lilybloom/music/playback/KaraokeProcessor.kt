package com.lilybloom.music.playback

import androidx.media3.common.C
import com.lilybloom.music.playback.audio.AudioBlock
import com.lilybloom.music.playback.karaoke.StemCut
import com.lilybloom.music.playback.karaoke.StemSeparator

/** One track's stems; see [com.lilybloom.music.playback.karaoke.KaraokeMasks]. */
fun interface KaraokeMaskSource {
    /** Fills [into] with each stem's share of every bin ([StemSeparator.STEMS] runs of. */
    fun sharesAt(trackSample: Long, sampleRate: Int, channel: Int, into: FloatArray): Boolean
}

/** Karaoke's stage of the [com.lilybloom.music.playback.audio.DspChain]: drums, bass. */
class KaraokeProcessor {
    @Volatile var enabled = false

    /** The sliders, in [StemSeparator]'s stem order: 1 as recorded. */
    @Volatile var levels: FloatArray = FloatArray(StemSeparator.STEMS) { 1f }

    /** Track time of the next block, in µs, or [C.TIME_UNSET] when the sink can't say. */
    var blockTrackUs = C.TIME_UNSET

    @Volatile private var current: KaraokeMaskSource? = null
    @Volatile private var upcoming: KaraokeMaskSource? = null
    @Volatile private var pastBoundary = false

    private var sampleRate = 0
    private var channels = 0
    private var cut: StemCut? = null
    private var fed = 0L
    private var trackOffset = 0L
    private var scratch = FloatArray(0)

    /** Whether the last block went through the cut (false on a mono stream. */
    @Volatile var running = false
        private set

    /** How far behind the input the output runs; 0 while not cutting. */
    val latencyUs: Long
        get() = if (cut != null && sampleRate > 0) StemCut.LATENCY * 1_000_000L / sampleRate else 0L

    /** The playing track's masks and the next one's. */
    fun setSources(current: KaraokeMaskSource?, upcoming: KaraokeMaskSource?) {
        this.current = current
        this.upcoming = upcoming
        pastBoundary = false
    }

    fun configure(sampleRate: Int, channelCount: Int) {
        this.sampleRate = sampleRate
        channels = channelCount
        cut = null
    }

    fun process(block: AudioBlock) {
        val frames = block.frameCount
        if (!enabled || channels != 2 || sampleRate <= 0 || frames == 0) {
            cut = null
            running = false
            return
        }
        running = true
        val active = cut ?: StemCut().also {
            cut = it
            fed = 0
        }
        levels.copyInto(active.levels)
        if (blockTrackUs != C.TIME_UNSET) trackOffset = (blockTrackUs * sampleRate + 500_000L) / 1_000_000L - fed
        if (scratch.size < frames * 2) scratch = FloatArray(frames * 2)
        block.samples.copyInto(scratch, 0, 0, frames * 2)
        val source = if (pastBoundary) upcoming else current
        val offset = trackOffset
        active.process(scratch, frames, block.samples) { centre, channel, into ->
            val sample = centre + offset
            source != null && sample >= 0 && source.sharesAt(sample, sampleRate, channel, into)
        }
        fed += frames
    }

    /** A new track has begun gaplessly on this sink. */
    fun onStreamBoundary() {
        pastBoundary = true
    }

    /** A seek or a skip: the audio starts again, and the service's current track is the one. */
    fun flush() {
        cut?.reset()
        fed = 0
        pastBoundary = false
    }

    fun reset() {
        cut = null
        running = false
        sampleRate = 0
        channels = 0
    }
}
