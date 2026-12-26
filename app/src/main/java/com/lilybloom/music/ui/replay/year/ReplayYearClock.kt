package com.lilybloom.music.ui.replay.year

import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.getValue
import com.lilybloom.music.ui.haptics.Haptic

/** The time on the card being shown, in ms since it arrived. */
class SlideClock(
    val elapsed: () -> Float,
    val reduceMotion: Boolean,
    /** Where this card's haptics are written down; null on a card that is leaving. */
    val beats: HapticBeats? = null,
) {
    /** Asks for [haptic] at [atMs] into the card. */
    fun beat(atMs: Long, haptic: Haptic) {
        beats?.add(atMs, haptic)
    }
}

val LocalSlideClock = compositionLocalOf { SlideClock({ Float.MAX_VALUE }, reduceMotion = true) }

/** One card's haptics: what to strike, and when, in ms into the card. */
class HapticBeats {
    private val at = java.util.TreeMap<Long, Haptic>()

    fun add(atMs: Long, haptic: Haptic) {
        val had = at[atMs]
        if (had == null || weight(haptic) > weight(had)) at[atMs] = haptic
    }

    /** The strongest beat after [afterMs] up to and including [untilMs]. */
    fun strongestBetween(afterMs: Float, untilMs: Float): Haptic? {
        if (untilMs <= afterMs) return null
        val from = kotlin.math.floor(afterMs).toLong() + 1
        val to = kotlin.math.floor(untilMs).toLong()
        if (to < from) return null
        return at.subMap(from, true, to, true).values.maxByOrNull(::weight)
    }

    private fun weight(haptic: Haptic): Int = when (haptic) {
        Haptic.Slam -> 3
        Haptic.Tap -> 2
        else -> 1
    }
}
