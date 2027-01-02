package com.lilybloom.music.data.lyrics

import kotlin.math.abs

/** One deterministic spark: offsets in ems from the word's centre. */
data class LyricParticle(
    val dxEm: Float,
    val dyEm: Float,
    val radiusEm: Float,
    val alpha: Float,
    val colorArgb: Int,
)

/** The most sparks any surface draws for one word. */
const val LYRIC_MOTION_MAX_PARTICLES = 18

/** The sparks over a word at [positionMs], capped and deterministic: the same seed and moment
 * always give the same field, so the preview, the export and a seek back all agree, and a weak
 * phone pays for at most [LYRIC_MOTION_MAX_PARTICLES] circles. */
fun lyricMotionParticles(
    seed: Int,
    positionMs: Float,
    count: Int = LYRIC_MOTION_MAX_PARTICLES,
): List<LyricParticle> {
    val kept = count.coerceIn(0, LYRIC_MOTION_MAX_PARTICLES)
    return (0 until kept).map { index ->
        val period = 900f + (index % 5) * 260f
        val phase = ((positionMs + index * 173f) % period) / period
        val spread = lyricMotionHash(seed * 31 + index, 7L)
        val drift = lyricMotionHash(seed * 37 + index, 11L)
        LyricParticle(
            dxEm = spread * 0.55f + drift * 0.22f * phase,
            dyEm = -0.15f - phase * 0.85f,
            radiusEm = 0.020f + 0.022f * abs(drift),
            alpha = (minOf(1f, phase * 5f) * (1f - phase) *
                (1.5f - 0.5f * (1f - phase)) * 0.85f).coerceIn(0f, 1f),
            colorArgb = lyricMotionWordColor(seed + index),
        )
    }
}
