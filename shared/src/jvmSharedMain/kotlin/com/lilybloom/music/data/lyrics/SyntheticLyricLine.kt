package com.lilybloom.music.data.lyrics

/** Where a line the provider only stamped as a whole is taken to end. */
fun syntheticLyricLineEndMs(text: String, startMs: Long, knownEndMs: Long?): Long =
    knownEndMs?.takeIf { it > startMs }
        ?: (startMs + (text.length * 160L).coerceIn(1_200L, 4_500L))

/** Word timings for a line the provider only stamped as a whole. */
fun syntheticLyricWords(text: String, startMs: Long, endMs: Long): List<LyricWord> {
    val pieces = text.split(Regex("\\s+")).filter { it.isNotEmpty() }
    if (pieces.isEmpty()) return emptyList()
    val end = endMs.coerceAtLeast(startMs + pieces.size)
    val weights = pieces.map { it.length + 1 }
    val total = weights.sum().coerceAtLeast(1)
    var cursor = startMs
    return pieces.mapIndexed { index, piece ->
        val span = if (index == pieces.lastIndex) {
            end - cursor
        } else {
            (end - startMs) * weights[index] / total
        }.coerceAtLeast(1L)
        LyricWord(cursor, cursor + span, piece).also { cursor += span }
    }
}
