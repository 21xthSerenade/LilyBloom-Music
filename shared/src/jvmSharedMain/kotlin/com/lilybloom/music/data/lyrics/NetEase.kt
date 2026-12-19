package com.lilybloom.music.data.lyrics

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.Serializable
import okhttp3.HttpUrl.Companion.toHttpUrl
import kotlin.math.abs

/**
 * Line-synced lyrics from NetEase Cloud Music's public web endpoints.
 *
 * No account and no key: the same unauthenticated search and lyric calls the
 * NetEase web player itself makes. The catalogue is the point — Japanese,
 * Korean and Chinese tracks that the English-leaning sources routinely miss
 * are filed here as a matter of course, usually with whole-line LRC timing.
 *
 * It sits behind [LrcLib] and ahead of [Genius] in the default order: a track
 * LRCLIB already answers never waits on this, and one it doesn't gets timed
 * lines from here before falling back to Genius's plain text.
 *
 * Matching is strict on purpose. A search for a common title returns covers,
 * karaoke cuts and same-named songs by other artists, and NetEase files a
 * great many of them. A candidate is only taken when the title matches and
 * either the artist matches or the length is near-exact — the second arm is
 * what lets a track through when YouTube names the artist in romaji and
 * NetEase files them in their own script, or the other way round.
 */
object NetEase {

    private const val SEARCH = "https://music.163.com/api/cloudsearch/pc"
    private const val LYRIC = "https://music.163.com/api/song/lyric"

    /** How far a candidate's length may drift when the artist also matches. */
    private const val DURATION_TOLERANCE_MS = 10_000L

    /** How far it may drift when the length is the only corroboration. */
    private const val EXACT_DURATION_MS = 3_000L

    /** Candidates worth a lyric request, best first. */
    private const val MAX_TRIES = 3

    suspend fun lyrics(
        title: String,
        artist: String,
        durationMs: Long,
    ): List<LyricLine>? = withContext(Dispatchers.IO) {
        val candidates = search(title, artist) ?: return@withContext null
        best(candidates, title, artist, durationMs)
            .take(MAX_TRIES)
            .firstNotNullOfOrNull { song -> lyric(song.id) }
    }

    private fun search(title: String, artist: String): List<Song>? {
        val url = SEARCH.toHttpUrl().newBuilder()
            .addQueryParameter("s", "$title $artist".trim())
            .addQueryParameter("type", "1")
            .addQueryParameter("offset", "0")
            .addQueryParameter("limit", "10")
            .build()
        val body = netEaseGet(url.toString()) ?: return null
        return runCatching {
            lyricsJson.decodeFromString<SearchResponse>(body).result?.songs
        }.getOrNull()
    }

    private fun lyric(id: Long): List<LyricLine>? {
        val url = LYRIC.toHttpUrl().newBuilder()
            .addQueryParameter("id", id.toString())
            .addQueryParameter("lv", "1")
            .addQueryParameter("kv", "1")
            .addQueryParameter("tv", "-1")
            .build()
        val body = netEaseGet(url.toString()) ?: return null
        val response = runCatching {
            lyricsJson.decodeFromString<LyricResponse>(body)
        }.getOrNull() ?: return null
        if (response.nolyric || response.uncollected) return null
        return linesOf(response.lrc?.lyric)
    }

    /**
     * The LRC NetEase hands back, as lines. Its files open with stamped
     * songwriter and composer credits, cut the same way [KuGou]'s are. A
     * document with no stamps at all is plain text and comes back untimed,
     * which still beats no words — the repository keeps it behind every
     * timed answer.
     */
    internal fun linesOf(lrc: String?): List<LyricLine>? {
        if (lrc.isNullOrBlank()) return null
        val cleaned = with(KuGou) { lrc.stripCredits() }
        val timed = LrcLib.parseLrc(cleaned.ifBlank { lrc })
        if (timed.any { it.text.isNotBlank() }) return timed
        val plain = lrc.lineSequence()
            .map { it.replace(STAMP, "").trim() }
            .filter { it.isNotEmpty() && !CREDIT.matches(it) }
            .map { LyricLine(timeMs = 0L, text = it) }
            .toList()
        return plain.takeIf { it.isNotEmpty() }
    }

    /**
     * Candidates that are plausibly the recording being played, best first:
     * exact title and artist ahead of looser matches, closer lengths ahead of
     * further ones. Anything that cannot corroborate itself is dropped rather
     * than ranked low — a wrong song's words in time with the right one is a
     * worse answer than Genius's plain text.
     */
    internal fun best(
        songs: List<Song>,
        title: String,
        artist: String,
        durationMs: Long,
    ): List<Song> {
        val wantTitle = title.normalised()
        val wantArtist = artist.normalised()
        return songs.mapNotNull { song ->
            val titleScore = matchScore(song.name.normalised(), wantTitle)
                ?: return@mapNotNull null
            val artistScore = song.ar.maxOfOrNull { matchScore(it.name.normalised(), wantArtist) ?: 0 }
                ?: 0
            val drift = if (durationMs > 0 && song.dt > 0) abs(song.dt - durationMs) else null
            val corroborated = when {
                artistScore > 0 -> drift == null || drift <= DURATION_TOLERANCE_MS
                else -> drift != null && drift <= EXACT_DURATION_MS
            }
            if (!corroborated) return@mapNotNull null
            song to (titleScore * 2 + artistScore) * 100_000L - (drift ?: DURATION_TOLERANCE_MS)
        }.sortedByDescending { it.second }.map { it.first }
    }

    /** 2 for the same name, 1 for one containing the other, null for neither. */
    private fun matchScore(candidate: String, wanted: String): Int? = when {
        candidate.isEmpty() || wanted.isEmpty() -> null
        candidate == wanted -> 2
        candidate.contains(wanted) || wanted.contains(candidate) -> 1
        else -> null
    }

    /**
     * Case, spacing and punctuation are not part of a name. NetEase files
     * "クリスマスソング" and YouTube may carry the same with spaces or a
     * bracketed suffix already stripped upstream; what is left should compare
     * equal. Letters and digits in any script are kept.
     */
    private fun String.normalised(): String =
        lowercase().filter { it.isLetterOrDigit() }

    private val STAMP = Regex("""\[\d{1,2}:\d{2}(?:\.\d{1,3})?]""")
    private val CREDIT = Regex(""".+[:：].+""")

    @Serializable
    internal data class SearchResponse(val result: Result? = null) {
        @Serializable
        data class Result(val songs: List<Song> = emptyList())
    }

    @Serializable
    internal data class Song(
        val id: Long,
        val name: String = "",
        /** Length in milliseconds, as NetEase files it. */
        val dt: Long = 0,
        val ar: List<Artist> = emptyList(),
    ) {
        @Serializable
        data class Artist(val name: String = "")
    }

    @Serializable
    internal data class LyricResponse(
        val lrc: Lrc? = null,
        val nolyric: Boolean = false,
        val uncollected: Boolean = false,
    ) {
        @Serializable
        data class Lrc(val lyric: String? = null)
    }
}
