package com.lilybloom.music.data.sources

import kotlin.math.abs

/** Points for the credit agreeing, or null when it disagrees. */
internal fun artistScore(wanted: String, got: String): Int? {
    val want = artistNames(wanted)
    val have = artistNames(got)
    if (want.isEmpty() || have.isEmpty()) return 0
    val shared = TrackMatcher.sharesArtist(wanted, got)
    if (!shared) return null
    return if (want == have) ARTIST_EXACT else ARTIST_SHARED
}

/** The credited artists, each as its own list of words. */
internal fun artistNames(value: String): Set<List<String>> = TrackMatcher.foldLatin(TrackMatcher.normalize(value))
    .split(ARTIST_SEPARATORS)
    .map { name ->
        name.split(WORD_SPLIT)
            .map { it.replace(NON_ALNUM, "") }
            .filter { it.length > 1 }
    }
    .filter { it.isNotEmpty() }
    .toSet()

internal fun sameArtist(a: List<String>, b: List<String>) = runOf(a, b) || runOf(b, a)

/** Whether [outer] contains [inner] as a run of whole words. */
internal fun runOf(outer: List<String>, inner: List<String>): Boolean {
    if (inner.isEmpty() || inner.size > outer.size) return false
    return (0..outer.size - inner.size).any { at ->
        outer.subList(at, at + inner.size) == inner
    }
}

/** Points for the runtimes agreeing, or null when they are too far apart to be the same. */
internal fun durationScore(wanted: Int?, got: Int?, allowVideoDrift: Boolean = false): Int? {
    if (wanted == null || got == null) return 0
    val drift = abs(wanted - got)
    return when {
        drift > TrackMatcher.DURATION_LIMIT_SEC && allowVideoDrift && drift <= VIDEO_TrackMatcher.DURATION_LIMIT_SEC -> 0
        drift > TrackMatcher.DURATION_LIMIT_SEC -> null
        drift <= DURATION_TIGHT_SEC -> DURATION_TIGHT
        else -> DURATION_LOOSE
    }
}

/** Exact release agreement is deliberately stronger than the difference between a tight. */
internal fun albumScore(wanted: String?, got: String?): Int {
    val want = albumKey(wanted) ?: return 0
    val have = albumKey(got) ?: return 0
    return if (want == have) ALBUM_EXACT else 0
}

/** Clean and uncensored editions can be otherwise metadata-identical. */
internal fun explicitScore(wanted: Boolean?, got: Boolean?): Int? = when {
    wanted == null || got == null -> 0
    wanted != got -> null
    else -> EXPLICIT_EXACT
}

/** Take markers carried by the release rather than the row ("KALYANI (Remix)" as the album. */
internal fun albumVersionMarkers(album: String?): Set<String> =
    if (album.isNullOrBlank()) emptySet() else TrackMatcher.parseTitle(album).versions

/** Punctuation, spacing and a trailing edition label are catalogue formatting. */
internal fun albumKey(value: String?): String? {
    var text = TrackMatcher.normalize(value.orEmpty()).trim()
    if (text.isEmpty()) return null
    repeat(BRACKET_PASSES) { text = BRACKETED.replace(text, " ") }
    val words = text.split(WORD_SPLIT)
        .map { it.replace(NON_ALNUM, "") }
        .filter { it.isNotEmpty() && it !in ALBUM_NOISE_WORDS }
    return words.joinToString("").takeIf { it.isNotEmpty() }
}

internal fun contextScore(wanted: TrackMatcher.TitleParts, got: TrackMatcher.TitleParts): Int =
    if (wanted.context.any { it in got.context }) CONTEXT_SHARED else 0

/** Everything that reaches scoring has already matched on title and version. */
internal const val BASE = 100
internal const val ARTIST_EXACT = 25
internal const val ARTIST_SHARED = 10

/** Carried by a match the runtime vouched for rather than the credit. */
internal const val CREDITS_DISAGREE = -30

/** How exactly two runtimes must agree before that is allowed to stand in for a shared. */
internal const val CREDIT_OVERRIDE_SEC = 2
internal const val DURATION_TIGHT = 40
internal const val DURATION_LOOSE = 15
internal const val ALBUM_EXACT = 35
internal const val EXPLICIT_EXACT = 20
internal const val CONTEXT_SHARED = 20

/** Within this many seconds is the same master, allowing for trimmed silence. */
internal const val DURATION_TIGHT_SEC = 3
