package com.lilybloom.music.ui.lyricvideo

/**
 * The editor's inline completion hint and error squiggle, as staging:
 * once a lyric line is fully typed, a faint comment after it suggests
 * the next line's first word, and the line's longest word carries a
 * wavy underline the way an editor flags an unknown name. Both are
 * drawn by the code painter, so preview and export agree.
 */

/** Whether the ghost hint is drawn after a fully typed lyric line. */
internal const val CODE_GHOST_HINT_ENABLED = true

/** Whether the squiggle is drawn under the flagged lyric word. */
internal const val CODE_SQUIGGLE_ENABLED = true

/** How long the ghost hint takes to fade in after the line is typed. */
internal const val CODE_GHOST_HINT_FADE_MS = 250L

/** The ghost hint's strongest alpha, faint against the typed code. */
internal const val CODE_GHOST_HINT_MAX_ALPHA = 110

/** The squiggle's alpha, clear of the string colour it sits under. */
internal const val CODE_SQUIGGLE_ALPHA = 225

/** The comment opening [language] writes, for the ghost hint. */
internal fun codeCommentMarker(language: LyricCodeLanguage): String =
    when (language) {
        LyricCodeLanguage.JAVASCRIPT, LyricCodeLanguage.TYPESCRIPT,
        LyricCodeLanguage.RUST, LyricCodeLanguage.KOTLIN,
        LyricCodeLanguage.GO, LyricCodeLanguage.JAVA,
        LyricCodeLanguage.CPP, LyricCodeLanguage.PHP,
        LyricCodeLanguage.SWIFT, LyricCodeLanguage.C,
        LyricCodeLanguage.CSHARP, LyricCodeLanguage.DART,
        LyricCodeLanguage.ZIG, LyricCodeLanguage.OBJC,
        LyricCodeLanguage.SCSS, LyricCodeLanguage.SCALA -> "//"
        LyricCodeLanguage.PYTHON, LyricCodeLanguage.RUBY,
        LyricCodeLanguage.BASH, LyricCodeLanguage.ELIXIR,
        LyricCodeLanguage.GRAPHQL, LyricCodeLanguage.YAML,
        LyricCodeLanguage.PERL, LyricCodeLanguage.JULIA -> "#"
        LyricCodeLanguage.SQL, LyricCodeLanguage.LUA,
        LyricCodeLanguage.HASKELL -> "--"
        LyricCodeLanguage.CSS -> "/*"
        LyricCodeLanguage.HTML -> "<!--"
        LyricCodeLanguage.ASSEMBLY -> ";"
    }

/** The comment closing [language] needs after the ghost hint, if any. */
private fun codeCommentCloser(language: LyricCodeLanguage): String =
    when (language) {
        LyricCodeLanguage.CSS -> " */"
        LyricCodeLanguage.HTML -> " -->"
        else -> ""
    }

/**
 * The ghost hint after a typed line: the language's own comment
 * suggesting [nextWord], the next line's first word, or a plain
 * "next" when there is no next line to suggest.
 */
internal fun codeGhostHintText(
    language: LyricCodeLanguage,
    nextWord: String?,
): String {
    val word = nextWord
        ?.trim()
        ?.split(Regex("\\s+"))
        ?.firstOrNull()
        ?.filter { it.isLetterOrDigit() || it == '\'' || it == '-' }
        .orEmpty()
    val body = if (word.isEmpty()) "next" else "next: $word"
    return codeCommentMarker(language) + " " + body +
        codeCommentCloser(language)
}

/**
 * How strongly the ghost hint shows at [positionMs]: nothing while
 * the line is still being typed, fading in over
 * [CODE_GHOST_HINT_FADE_MS] once its last word lands at
 * [lastLyricEndMs]. A still frame (no clock) shows it whole.
 */
internal fun codeGhostHintAlpha(
    positionMs: Float?,
    lastLyricEndMs: Long?,
): Float {
    if (positionMs == null) return 1f
    if (lastLyricEndMs == null) return 0f
    return ((positionMs - lastLyricEndMs) / CODE_GHOST_HINT_FADE_MS)
        .coerceIn(0f, 1f)
}

/**
 * Which of [words] the squiggle flags: the longest word, letters and
 * digits only, the first of them on a tie, or -1 for no words. The
 * longest word reads as the unknown name an editor would flag, and
 * it stays put once typed instead of chasing the caret.
 */
internal fun codeSquiggleWordIndex(words: List<String>): Int {
    var flagged = -1
    var longest = -1
    words.forEachIndexed { index, word ->
        val length = word.count { it.isLetterOrDigit() }
        if (length > longest) {
            longest = length
            flagged = index
        }
    }
    return flagged
}
