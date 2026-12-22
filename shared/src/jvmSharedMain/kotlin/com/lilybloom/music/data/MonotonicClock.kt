package com.lilybloom.music.data

/** Milliseconds on a monotonic clock. */
object MonotonicClock {
    private val origin = System.nanoTime()

    @Volatile
    var nowMs: () -> Long = { (System.nanoTime() - origin) / 1_000_000L }
}
