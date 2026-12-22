package com.lilybloom.music.data.sources

import android.media.MediaCodecList
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.mediacodec.MediaCodecUtil
import com.lilybloom.music.data.TrackLog
import com.lilybloom.music.data.settings.AppSettings
import com.lilybloom.music.playback.audio.bitperfect.BitPerfectOutput
import java.util.Locale

/** What this particular phone can actually decode, asked once and remembered. One question so far,
 * and it is the one the rest of the app is otherwise free to ignore all the way to silence: Dolby
 * Atmos. */
object DeviceCodecs {

    private const val TAG = "LilyBloom Music"

    /** E-AC-3 JOC, and the plain E-AC-3 core it degrades to. Either decoder is enough to say yes —
     * see the note on fallback above. */
    private val DOLBY_MIMES = listOf("audio/eac3-joc", "audio/eac3")

    @Volatile
    private var probed: Boolean? = null

    /** Test seam, and the field override of last resort. The decision that depends on this lives in
     * [ModuleSource.unplayable] and is tested directly; this exists so a caller can stand in for a
     * device without a decoder. */
    @Volatile
    internal var forced: Boolean? = null

    /** Whether an E-AC-3 (JOC) stream would find a decoder on this device. */
    val playsDolbyAtmos: Boolean
        get() = forced ?: probed ?: probe().also { probed = it }

    /** Whether sources should be asked for Dolby Atmos at all: this phone can decode it, the
     * listener has it on, and no bit-perfect output is ready to take the music. */
    val atmosWanted: Boolean
        get() = playsDolbyAtmos && AppSettings.dolbyAtmos.value && !BitPerfectOutput.ready.value

    /** Why [atmosWanted] is false, for logs. */
    fun atmosRefusal(): String = when {
        !playsDolbyAtmos -> "which this device has no decoder for"
        BitPerfectOutput.ready.value -> "which bit-perfect output cannot carry"
        else -> "which is switched off in Settings"
    }

    /** Yes on anything that cannot be established. A probe that fails outright is exotic and an
     * unsupported device is not, but the cost of the two mistakes is not symmetric: guessing "no"
     * on a capable flagship silently drops it from the tier it is paying for. */
    private fun probe(): Boolean {
        val viaMedia3 = media3Decoders()
        if (viaMedia3 != null) {
            TrackLog.d(TAG, "Dolby Atmos decoders (Media3): ${viaMedia3.ifEmpty { "none" }}")
            return viaMedia3.isNotEmpty()
        }
        return runCatching {
            MediaCodecList(MediaCodecList.REGULAR_CODECS).codecInfos.filter { info ->
                !info.isEncoder && info.supportedTypes.any {
                    it.lowercase(Locale.ROOT) in DOLBY_MIMES
                }
            }.map { it.name }
        }.onSuccess {
            TrackLog.d(TAG, "Dolby Atmos decoders (platform): ${it.ifEmpty { "none" }}")
        }.map {
            it.isNotEmpty()
        }.getOrElse {
            TrackLog.w(TAG, "could not read the codec list; assuming Dolby Atmos plays — ${it.message}")
            true
        }
    }

    /** The decoders Media3 itself would offer the renderer for an Atmos stream, by name, or null if
     * the query failed and the caller should fall back to the platform's own list. */
    @UnstableApi
    private fun media3Decoders(): List<String>? = runCatching {
        DOLBY_MIMES.flatMap { MediaCodecUtil.getDecoderInfos(it, false, false) }
            .map { it.name }
            .distinct()
    }.getOrElse {
        TrackLog.w(TAG, "Media3 could not enumerate Dolby decoders — ${it.message}")
        null
    }
}
