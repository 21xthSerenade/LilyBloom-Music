package com.lilybloom.music.data.model

/** YouTube Music's own word on how a music video and the song it is a video of line up. */
class VersionTimeMap(segments: List<Segment>) {

    /** A stretch both cuts share, [durationMs] long in each. */
    data class Segment(val fromStartMs: Long, val toStartMs: Long, val durationMs: Long)

    val segments: List<Segment> = segments.sortedBy { it.fromStartMs }

    init {
        require(this.segments.isNotEmpty()) { "a time map needs at least one segment" }
    }

    /** Where [positionMs] in the playing cut falls in the other one. */
    fun map(positionMs: Long): Long {
        for (segment in segments) {
            if (positionMs < segment.fromStartMs) return segment.toStartMs
            val into = positionMs - segment.fromStartMs
            if (into < segment.durationMs) return segment.toStartMs + into
        }
        val last = segments.last()
        return last.toStartMs + last.durationMs
    }

    /**
     * Where [positionMs] falls musically in the other cut, extrapolated
     * outside the shared stretches instead of locked to a segment edge.
     * Before the first stretch the target's own intro is walked backwards
     * from [Segment.toStartMs], so the result is negative while the target
     * has no content for the source position yet. Between stretches the
     * target gap is walked forwards and held at the next stretch. After
     * the last stretch the target outro keeps advancing.
     */
    fun mapMusical(positionMs: Long): Long {
        val first = segments.first()
        if (positionMs < first.fromStartMs) {
            return first.toStartMs - (first.fromStartMs - positionMs)
        }
        for ((index, segment) in segments.withIndex()) {
            val into = positionMs - segment.fromStartMs
            if (into < segment.durationMs) return segment.toStartMs + into
            val next = segments.getOrNull(index + 1) ?: break
            if (positionMs < next.fromStartMs) {
                val segmentEndTo = segment.toStartMs + segment.durationMs
                val extrapolated = segmentEndTo +
                    (positionMs - (segment.fromStartMs + segment.durationMs))
                return extrapolated.coerceIn(
                    segmentEndTo,
                    maxOf(segmentEndTo, next.toStartMs),
                )
            }
        }
        val last = segments.last()
        return last.toStartMs + last.durationMs +
            (positionMs - (last.fromStartMs + last.durationMs))
    }

    /**
     * How far the source must still advance before the target may start
     * or resume at [positionMs]: the target has no content yet (negative
     * musical position), or its gap is exhausted before the next shared
     * stretch begins. Zero when the target can play in sync now.
     */
    fun holdMsAt(positionMs: Long): Long {
        val first = segments.first()
        if (positionMs < first.fromStartMs) {
            val mapped = mapMusical(positionMs)
            return if (mapped < 0L) -mapped else 0L
        }
        for ((index, segment) in segments.withIndex()) {
            val next = segments.getOrNull(index + 1) ?: break
            val segmentEndFrom = segment.fromStartMs + segment.durationMs
            if (positionMs in segmentEndFrom until next.fromStartMs) {
                val extrapolated = segment.toStartMs + segment.durationMs +
                    (positionMs - segmentEndFrom)
                return if (extrapolated >= next.toStartMs) {
                    next.fromStartMs - positionMs
                } else {
                    0L
                }
            }
        }
        return 0L
    }

    /** The frame to hold while [holdMsAt] is positive at [positionMs]. */
    fun holdPositionMsAt(positionMs: Long): Long {
        val mapped = mapMusical(positionMs)
        return if (mapped < 0L) segments.first().toStartMs else mapped
    }

    /** The same pairing read from the other side. */
    fun inverted(): VersionTimeMap =
        VersionTimeMap(segments.map { Segment(it.toStartMs, it.fromStartMs, it.durationMs) })
}

/** The other version of a track, as YouTube Music pairs it, and how the two line up. */
data class VersionPair(val song: Song, val timeMap: VersionTimeMap?)
