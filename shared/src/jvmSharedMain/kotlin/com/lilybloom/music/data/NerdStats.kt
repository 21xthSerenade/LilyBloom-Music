package com.lilybloom.music.data

import com.lilybloom.music.data.sources.SourceTrackKeys
import com.lilybloom.music.data.sources.StreamFormat
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.update
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.atomic.AtomicLong

/** Architectural provenance of audio pipeline telemetry statistics. */
enum class TelemetryProvenance {
    AUTHORITATIVE,
    MEASURED,
    DERIVED,
    UNKNOWN,
}

/** What the audio decoder is actually being fed, for "stats for nerds". */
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
        /** The file's container where it says something the codec doesn't. */
        val container: String? = null,
        /** Provenance of the displayed source/encoded bitrate. */
        val bitrateProvenance: TelemetryProvenance = TelemetryProvenance.UNKNOWN,
        /** True PCM throughput (sampleRate * bitDepth * channels / 1000). */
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

        /** Whether the decoder is genuinely being fed a lossless codec. */
        val isLossless: Boolean
            get() = isLosslessMime(mimeType)

        /** Dolby Atmos, carried as E-AC-3 JOC; deliberately distinct from lossless. */
        val isDolbyAtmos: Boolean
            get() = isDolbyAtmosMime(mimeType)

        /** Whether this is better than CD quality — the line Tidal. */
        val isHiRes: Boolean
            get() = isLossless && ((bitDepth ?: 0) > 16 || (sampleRateHz ?: 0) > 48_000)

        /** Whether this is lossy, but at the top of what lossy gets. */
        val isHiQuality: Boolean
            get() = !isLossless && (bitrateKbps ?: 0) >= HI_QUALITY_KBPS

        /** Whether this is a medium quality stream (e.g. */
        val isMediumQuality: Boolean
            get() = !isLossless && (bitrateKbps ?: 0) in (LOW_QUALITY_MAX_KBPS + 1) until HI_QUALITY_KBPS

        /** Whether this is a low quality stream (e.g. */
        val isLowQuality: Boolean
            get() = !isLossless && (bitrateKbps ?: 0) in 1..LOW_QUALITY_MAX_KBPS
    }

    /** What the renderer's input mime type looks like when the bytes behind it are bit-exact.. */
    private val LOSSLESS_CODEC_SUFFIXES = listOf("flac", "alac", "raw")

    /** Whether [mimeType] names a bit-exact codec. */
    fun isLosslessMime(mimeType: String?): Boolean =
        mimeType != null && (LOSSLESS_CODEC_SUFFIXES.any { mimeType.endsWith(it) } || mimeType.startsWith("audio/dsd"))

    /** A rate of a megahertz or more, as DSD's are named: 2822400 -> "2.8224 MHz". */
    fun megahertzLabel(hz: Int): String? =
        if (hz < 1_000_000) null
        else java.math.BigDecimal(hz).movePointLeft(6).stripTrailingZeros().toPlainString() + " MHz"

    /** Whether [mimeType] alone proves a Dolby Atmos mix. */
    fun isDolbyAtmosMime(mimeType: String?): Boolean =
        mimeType != null && mimeType.endsWith("eac3-joc", ignoreCase = true)

    fun isRawPcm(mimeType: String?): Boolean =
        mimeType != null && (mimeType == "audio/raw" || mimeType.endsWith("wav", ignoreCase = true) || mimeType == "audio/x-wav")

    /** The upper bound in kbps for a low-bitrate / data-saver lossy stream. */
    const val LOW_QUALITY_MAX_KBPS = 80

    /** The bitrate a lossy stream has to reach to be worth calling out. */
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

    /** Bumped by every [onTrackTransition] and [forgetLastSession]. */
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

    /** YouTube video ids with a module lookup racing YouTube's own resolve for the stream to. */
    val racingLossless = MutableStateFlow<Set<String>>(emptySet())

    fun onLosslessRaceStart(videoId: String) {
        racingLossless.update { it + videoId }
    }

    fun onLosslessRaceEnd(videoId: String) {
        racingLossless.update { it - videoId }
    }

    /** Bitrate in kbps of the stream picked for each videoId. */
    private val picked = ConcurrentHashMap<String, Int>()

    /** As [picked], for the richer format a non-YouTube source can state. */
    private val declared = ConcurrentHashMap<String, StreamFormat>()

    /** Authoritative source name that supplied the stream, keyed by media/track id. */
    private val sources = ConcurrentHashMap<String, String>()

    fun onStreamPicked(videoId: String, kbps: Int, source: String? = null) {
        if (kbps > 0) {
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

    /** The bitrate the stream behind [mediaId] is being served at. */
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

    /** Undoes [onSourceStream] for [trackId]. */
    fun clearDeclared(trackId: String?) {
        if (trackId != null) {
            declared.remove(trackId)
            sources.remove(trackId)
        }
    }

    fun declaredFormat(mediaId: String?): StreamFormat? {
        val key = mediaId ?: return null
        return declared[key]
            ?: SourceTrackKeys.parse(key)?.second?.let { declared[it] }
    }

    /** [mediaId] has become the playing track. */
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
