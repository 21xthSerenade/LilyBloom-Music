package com.lilybloom.music.data

import com.lilybloom.music.data.sources.SourceTrackKeys
import com.lilybloom.music.data.sources.StreamFormat
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.update
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.atomic.AtomicLong

/**
 * Architectural provenance of audio pipeline telemetry statistics.
 */
enum class TelemetryProvenance {
    AUTHORITATIVE,
    MEASURED,
    DERIVED,
    UNKNOWN,
}

/** What the audio decoder is actually being fed, for "stats for nerds". Every figure here is
 * measured rather than inferred, and every label derived from them — "High Quality", "Lossless",
 * "Hi-Res Lossless" — is decided on the measurements alone. */
object NerdStats {

    class Snapshot(
        val mimeType: String?,
        val bitrateKbps: Int?,
        val sampleRateHz: Int?,
        val channels: Int?,
        /** From the decoder's PCM encoding, where it states one. */
        val bitDepth: Int? = null,
        /** What the source said it would serve, when it came from one that says. */
        val claimed: StreamFormat? = null,
        /** Authoritative source/provider that supplied this stream. */
        val sourceName: String? = null,
        /**
         * The file's container where it says something the codec doesn't —
         * "DSF" or "DFF" for DSD, which reaches the decoder as plain PCM.
         */
        val container: String? = null,
        /** Provenance of the displayed source/encoded bitrate. */
        val bitrateProvenance: TelemetryProvenance = TelemetryProvenance.UNKNOWN,
        /** True PCM throughput (sampleRate * bitDepth * channels / 1000). Never conflated with encoded bitrate. */
        val pcmDataRateKbps: Int? = null,
        /** The queue item this describes; see [publish]. */
        val mediaId: String? = null,
    ) {
        /** Whether what arrived is measurably worse than what was promised. */
        val downgraded: Boolean
            get() {
                val wantedRate = claimed?.sampleRateHz
                val wantedDepth = claimed?.bitDepth
                return (wantedRate != null && sampleRateHz != null && sampleRateHz < wantedRate) ||
                    (wantedDepth != null && bitDepth != null && bitDepth < wantedDepth)
            }

        /** Whether the decoder is genuinely being fed a lossless codec — the figure the Now Playing
         * screen's "Lossless" badge is gated on, not just what a source promised. */
        val isLossless: Boolean
            get() = isLosslessMime(mimeType)

        /** Dolby Atmos, carried as E-AC-3 JOC; deliberately distinct from lossless. */
        val isDolbyAtmos: Boolean
            get() = isDolbyAtmosMime(mimeType)

        /** Whether this is better than CD quality — the line Tidal, Qobuz and Apple Music all draw
         * it at: past 16-bit or past 48kHz, not merely lossless. */
        val isHiRes: Boolean
            get() = isLossless && ((bitDepth ?: 0) > 16 || (sampleRateHz ?: 0) > 48_000)

        /** Whether this is lossy, but at the top of what lossy gets — a 320kbps AAC or MP3 from a
         * module's HIGH tier, rather than YouTube's 160kbps Opus. */
        val isHiQuality: Boolean
            get() = !isLossless && (bitrateKbps ?: 0) >= HI_QUALITY_KBPS

        /**
         * Whether this is a medium quality stream (e.g. YouTube Opus ~160kbps, AAC 128-192kbps).
         * Sits strictly between low-quality (<= 80kbps) and high-quality (>= 256kbps).
         */
        val isMediumQuality: Boolean
            get() = !isLossless && (bitrateKbps ?: 0) in (LOW_QUALITY_MAX_KBPS + 1) until HI_QUALITY_KBPS

        /**
         * Whether this is a low quality stream (e.g. YouTube Opus 50-70kbps).
         */
        val isLowQuality: Boolean
            get() = !isLossless && (bitrateKbps ?: 0) in 1..LOW_QUALITY_MAX_KBPS
    }

    /** What the renderer's input mime type looks like when the bytes behind it are bit-exact.
     * `audio/raw` is here because that is how Media3 names PCM — a WAV stream reaches the renderer
     * as raw samples, not as `audio/wav`. */
    private val LOSSLESS_CODEC_SUFFIXES = listOf("flac", "alac", "raw")

    /** Whether [mimeType] names a bit-exact codec. Exposed because the decoder's own verdict is
     * also what decides whether a track playing from the disk cache is worth hunting a better copy
     * of. */
    fun isLosslessMime(mimeType: String?): Boolean =
        mimeType != null && (LOSSLESS_CODEC_SUFFIXES.any { mimeType.endsWith(it) } || mimeType.startsWith("audio/dsd"))

    /** A rate of a megahertz or more, as DSD's are named: 2822400 -> "2.8224 MHz". Null below that,
     * where each caller keeps its own kHz wording. */
    fun megahertzLabel(hz: Int): String? =
        if (hz < 1_000_000) null
        else java.math.BigDecimal(hz).movePointLeft(6).stripTrailingZeros().toPlainString() + " MHz"

    /** Whether [mimeType] alone proves a Dolby Atmos mix. Only E-AC-3 JOC does: plain E-AC-3 is
     * Dolby Digital Plus (a 5.1 core with no height objects), and AC-4 likewise carries ordinary
     * channel audio. */
    fun isDolbyAtmosMime(mimeType: String?): Boolean =
        mimeType != null && mimeType.endsWith("eac3-joc", ignoreCase = true)

    fun isRawPcm(mimeType: String?): Boolean =
        mimeType != null && (mimeType == "audio/raw" || mimeType.endsWith("wav", ignoreCase = true) || mimeType == "audio/x-wav")

    /**
     * The upper bound in kbps for a low-bitrate / data-saver lossy stream.
     */
    const val LOW_QUALITY_MAX_KBPS = 80

    /** The bitrate a lossy stream has to reach to be worth calling out. At 256 an Apple-style AAC
     * counts and YouTube's Opus, which tops out around 160, does not — which is the distinction
     * the label exists to draw. */
    const val HI_QUALITY_KBPS = 256

    fun codecLabel(mimeType: String?): String? {
        if (mimeType == null) return null
        return when {
            mimeType.endsWith("flac", ignoreCase = true) -> "FLAC"
            mimeType.endsWith("opus", ignoreCase = true) -> "Opus"
            mimeType.endsWith("mp4a-latm", ignoreCase = true) || mimeType.endsWith("aac", ignoreCase = true) -> "AAC"
            mimeType.endsWith("mpeg", ignoreCase = true) || mimeType.endsWith("mp3", ignoreCase = true) -> "MP3"
            mimeType.endsWith("alac", ignoreCase = true) -> "ALAC"
            mimeType.endsWith("x-wav", ignoreCase = true) ||
                mimeType.endsWith("vnd.wave", ignoreCase = true) ||
                mimeType.endsWith("wav", ignoreCase = true) -> "WAV"
            mimeType.endsWith("aiff", ignoreCase = true) -> "AIFF"
            mimeType.endsWith("raw", ignoreCase = true) -> "PCM"
            mimeType.startsWith("audio/dsd", ignoreCase = true) -> mimeType.substringAfter('/').uppercase()
            mimeType.endsWith("vorbis", ignoreCase = true) -> "Vorbis"
            mimeType.endsWith("eac3-joc", ignoreCase = true) -> "E-AC-3 JOC"
            mimeType.endsWith("eac3", ignoreCase = true) -> "E-AC-3"
            mimeType.endsWith("ac4", ignoreCase = true) -> "AC-4"
            mimeType.contains("/") -> mimeType.substringAfterLast("/").uppercase()
            else -> mimeType.uppercase()
        }
    }

    private val generation = AtomicLong(1L)

    /** Bumped by every [onTrackTransition] and [forgetLastSession]. Read once at the start of
     * building a [Snapshot] and handed back to [publish], so a build that a track change overtook
     * is dropped instead of landing. */
    val currentGeneration: Long get() = generation.get()

    /** The queue item [current] may describe, as of the last [onTrackTransition]. */
    @Volatile
    private var activeMediaId: String? = null

    val current = MutableStateFlow<Snapshot?>(null)

    /** Sets [current], unless the track [snapshot] describes has stopped being the one playing. */
    fun publish(snapshot: Snapshot, expectedGeneration: Long): Boolean {
        if (expectedGeneration != currentGeneration) return false
        val active = activeMediaId
        if (active != null && snapshot.mediaId != null && snapshot.mediaId != active) return false
        current.value = snapshot
        return true
    }

    /** YouTube video ids with a module lookup racing YouTube's own resolve for the stream to
     * actually play — see [PlaybackService][com.lilybloom.music.playback.PlaybackService]'s
     * resolving data source. */
    val racingLossless = MutableStateFlow<Set<String>>(emptySet())

    fun onLosslessRaceStart(videoId: String) {
        // Upgrade lookups also run for read-ahead items, so two loader threads can arrive here
        // together.
        racingLossless.update { it + videoId }
    }

    fun onLosslessRaceEnd(videoId: String) {
        // Atomic for the same reason as start: completing one read-ahead lookup
        // must not discard a concurrently-started lookup for another track.
        racingLossless.update { it - videoId }
    }

    /** Bitrate in kbps of the stream picked for each videoId. Keyed by track rather than kept as a
     * single "last picked": the read-ahead resolves the *next* track through the same code, so one
     * loose value would end up describing the wrong song. */
    private val picked = ConcurrentHashMap<String, Int>()

    /** As [picked], for the richer format a non-YouTube source can state. */
    private val declared = ConcurrentHashMap<String, StreamFormat>()

    /** Authoritative source name that supplied the stream, keyed by media/track id. */
    private val sources = ConcurrentHashMap<String, String>()

    fun onStreamPicked(videoId: String, kbps: Int, source: String? = null) {
        if (kbps > 0) {
            // Enough for the queue in hand; this is a lookup, not a store.
            if (picked.size >= MAX_REMEMBERED) picked.clear()
            picked[videoId] = kbps
        }
        if (!source.isNullOrBlank()) {
            if (sources.size >= MAX_REMEMBERED) sources.clear()
            sources[videoId] = source
        }
    }

    /** Recorded as a source hands over a stream, keyed by that source's own track id. */
    fun onSourceStream(trackId: String?, format: StreamFormat, source: String? = null) {
        if (trackId.isNullOrBlank()) return
        if (declared.size >= MAX_REMEMBERED) declared.clear()
        declared[trackId] = format
        if (!source.isNullOrBlank()) {
            if (sources.size >= MAX_REMEMBERED) sources.clear()
            sources[trackId] = source
        }
    }

    fun recordSource(mediaId: String?, source: String?) {
        if (mediaId.isNullOrBlank() || source.isNullOrBlank()) return
        if (sources.size >= MAX_REMEMBERED) sources.clear()
        sources[mediaId] = source
    }

    fun exactSourceFor(mediaId: String?): String? = mediaId?.let { sources[it] }

    fun sourceFor(mediaId: String?): String? {
        val key = mediaId ?: return null
        return sources[key]
            ?: SourceTrackKeys.parse(key)?.second?.let { sources[it] }
    }

    fun pickedBitrateKbps(videoId: String?): Int? = videoId?.let { picked[it] }

    /** The bitrate the stream behind [mediaId] is being served at, for when the decoder doesn't
     * say, and how much that figure is worth. */
    fun sourceBitrate(mediaId: String?, measuredKbps: () -> Int?): Pair<Int, TelemetryProvenance>? {
        val declared = declaredFormat(mediaId)
        declared?.takeUnless { it.kbpsInferred }?.kbps
            ?.let { return it to TelemetryProvenance.AUTHORITATIVE }
        if (declared?.isLossless == true) return null
        if (declared != null) {
            measuredKbps()?.let { return it to TelemetryProvenance.MEASURED }
            declared.kbps?.let { return it to TelemetryProvenance.DERIVED }
        }
        pickedBitrateKbps(mediaId)?.let { return it to TelemetryProvenance.AUTHORITATIVE }
        return measuredKbps()?.let { it to TelemetryProvenance.MEASURED }
    }

    /** Undoes [onSourceStream] for [trackId]. For when a swap to a claimed-better stream doesn't
     * pan out and the player falls back to what it had — see
     * [PlaybackService][com.lilybloom.music.playback.PlaybackService]'s upgrade revert. */
    fun clearDeclared(trackId: String?) {
        if (trackId != null) {
            declared.remove(trackId)
            sources.remove(trackId)
        }
    }

    /**
     * @param mediaId the queue's id for the track, which for a source-backed
     *   one wraps the source's id — unwrapped here so callers don't each have
     *   to know the key format.
     */
    fun declaredFormat(mediaId: String?): StreamFormat? {
        val key = mediaId ?: return null
        return declared[key]
            ?: SourceTrackKeys.parse(key)?.second?.let { declared[it] }
    }

    /** [mediaId] has become the playing track. Only [current] goes. What was declared, picked and
     * sourced for [mediaId] is keyed by the track and was recorded by the resolver before this
     * point: a read-ahead resolve, or the standby deck's during a crossfade. */
    fun onTrackTransition(mediaId: String? = null) {
        generation.incrementAndGet()
        activeMediaId = mediaId
        current.value = null
    }

    /** Drops everything measured about the last player, because there isn't one any more. */
    fun forgetLastSession() {
        generation.incrementAndGet()
        activeMediaId = null
        current.value = null
        racingLossless.value = emptySet()
        picked.clear()
        declared.clear()
        sources.clear()
    }

    private const val MAX_REMEMBERED = 64
}
