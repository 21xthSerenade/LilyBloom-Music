package com.lilybloom.music.data.lyrics

/** Whether a plain lyric line is one of Genius's section markers. */
fun isGeniusSectionHeader(text: String): Boolean {
    val trimmed = text.trim()
    return trimmed.startsWith("[") && trimmed.endsWith("]") && trimmed.length in 3..60
}
