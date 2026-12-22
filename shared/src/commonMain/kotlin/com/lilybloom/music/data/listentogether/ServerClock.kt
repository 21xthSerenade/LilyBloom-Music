package com.lilybloom.music.data.listentogether


/** This device's offset from the party server's clock. Everything the party shares is expressed on
 * the server's timeline — a position and the server time it was true at — so a device that cannot
 * translate that timeline into its own cannot be in sync. */
class ServerClock(
    /** This device's monotonic milliseconds. Injected because the right source differs per
     * platform: Android wants `SystemClock.elapsedRealtime`, which counts through deep sleep, and
     * a desktop has `System.nanoTime`. */
    private val localNowMs: () -> Long = { System.nanoTime() / 1_000_000L },
) {

    private data class Sample(val offsetMs: Long, val roundTripMs: Long, val takenAtMs: Long)

    private val samples = ArrayDeque<Sample>()

    @Volatile
    var offsetMs: Long? = null
        private set

    @Volatile
    var roundTripMs: Long = 0
        private set

    /** True once at least one round trip has completed. */
    val synced: Boolean get() = offsetMs != null

    @Synchronized
    fun record(sentAtLocalMs: Long, serverMs: Long, receivedAtLocalMs: Long) {
        val roundTrip = (receivedAtLocalMs - sentAtLocalMs).coerceAtLeast(0)
        val midpoint = sentAtLocalMs + roundTrip / 2
        samples.addLast(Sample(serverMs - midpoint, roundTrip, receivedAtLocalMs))
        while (samples.size > WINDOW) samples.removeFirst()

        // Stale samples are dropped before choosing, or one lucky round trip
        // early in a session would pin the offset for the whole of it — and
        // clocks do drift, on a phone by milliseconds per minute.
        val cutoff = receivedAtLocalMs - SAMPLE_TTL_MS
        val usable = samples.filter { it.takenAtMs >= cutoff }.ifEmpty { samples.toList() }
        val best = usable.minBy { it.roundTripMs }
        offsetMs = best.offsetMs
        roundTripMs = best.roundTripMs
    }

    /** The server's clock, read from here. Null until the first pong lands. */
    fun serverNowMs(): Long? = offsetMs?.let { localNowMs() + it }

    @Synchronized
    fun reset() {
        samples.clear()
        offsetMs = null
        roundTripMs = 0
    }

    /** This device's monotonic reading, for stamping a ping on its way out. */
    fun nowMs(): Long = localNowMs()

    companion object {
        private const val WINDOW = 12
        private const val SAMPLE_TTL_MS = 120_000L
    }
}
