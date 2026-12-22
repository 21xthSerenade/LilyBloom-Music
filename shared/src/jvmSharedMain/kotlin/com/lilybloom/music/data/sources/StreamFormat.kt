package com.lilybloom.music.data.sources

import java.util.Locale

/** What a source is about to hand the decoder, as far as the source will say. */
data class StreamFormat(
    /** Container/codec as the source names it, lowercased: `flac`, `opus`, `mp3`. */
    val codec: String? = null,
    val kbps: Int? = null,
    val sampleRateHz: Int? = null,
    val bitDepth: Int? = null,
    /** True when [kbps] was filled in from the tier the source was asked for rather than stated by
     * the source — an addon's HIGH meaning 320. */
    val kbpsInferred: Boolean = false,
) {
    /** Whether this is a bit-exact copy of the master the source holds. Decided on the codec alone.
     * A lossless codec at any bitrate is lossless; a lossy one at any bitrate is not, and no
     * sample rate rescues it — a 192kHz Opus stream is still Opus. */
    val isLossless: Boolean?
        get() = codec?.let { it in LOSSLESS_CODECS }

    /** Dolby Atmos carried in E-AC-3 JOC. This is immersive, but not lossless. */
    val isDolbyAtmos: Boolean
        get() = codec in DOLBY_ATMOS_CODECS

    /** "24-bit · 192 kHz", "FLAC", "320 kbps" — whichever parts are known. */
    val summary: String
        get() = if (isDolbyAtmos) "Dolby Atmos" else listOfNotNull(
            codec?.uppercase(Locale.ROOT),
            bitDepth?.let { "$it-bit" },
            sampleRateHz?.let { "${"%.1f".format(Locale.ROOT, it / 1000f).removeSuffix(".0")} kHz" },
            kbps?.takeIf { isLossless != true }?.let { "$it kbps" },
        ).joinToString(" · ").ifEmpty { "Unknown format" }

    private companion object {
        val LOSSLESS_CODECS = setOf("flac", "alac", "wav", "aiff", "ape", "wv", "dsf", "dff")
        val DOLBY_ATMOS_CODECS = setOf("eac3-joc", "ec3-joc", "dolby-atmos")
    }
}
