package com.lilybloom.music.data.lyrics

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.doubleOrNull
import kotlinx.serialization.json.jsonPrimitive
import okhttp3.HttpUrl.Companion.toHttpUrl
import kotlin.math.abs

/** Lyrics from LRCLIB — a free, key-less, community lyrics database. */
object LrcLib {

    private const val BASE = "https://lrclib.net/api"

    /** How far a fuzzy hit's filed length may drift from the track playing. */
    private const val DURATION_TOLERANCE_SECONDS = 10.0

    private val json = Json { ignoreUnknownKeys = true }

    /** Synced lyrics for a track, or null when nothing usable is published. */
    suspend fun lyrics(title: String, artist: String, durationMs: Long): List<LyricLine>? =
        withContext(Dispatchers.IO) {
            val cleanTitle = title.clean()
            val cleanArtist = artist.clean()
            val seconds = (durationMs / 1000).toInt()

            val exact = runCatching { exactMatch(cleanTitle, cleanArtist, seconds) }.getOrNull()
            val synced = exact ?: runCatching { bestSearchHit(cleanTitle, cleanArtist, seconds) }
                .getOrNull()
            synced?.let(::parseLrc)?.takeIf { it.isNotEmpty() }
        }

    private fun exactMatch(title: String, artist: String, seconds: Int): String? {
        val url = "$BASE/get".toHttpUrl().newBuilder()
            .addQueryParameter("track_name", title)
            .addQueryParameter("artist_name", artist)
            .addQueryParameter("duration", seconds.toString())
            .build()
        val body = get(url.toString()) ?: return null
        return (json.parseToJsonElement(body) as? JsonObject)
            ?.get("syncedLyrics")?.jsonPrimitive?.contentOrNull
    }

    /** Fuzzy fallback. */
    private fun bestSearchHit(title: String, artist: String, seconds: Int): String? {
        val url = "$BASE/search".toHttpUrl().newBuilder()
            .addQueryParameter("track_name", title)
            .addQueryParameter("artist_name", artist)
            .build()
        val body = get(url.toString()) ?: return null
        val hits = json.parseToJsonElement(body) as? JsonArray ?: return null
        return hits.mapNotNull { it as? JsonObject }
            .filter { it["syncedLyrics"]?.jsonPrimitive?.contentOrNull?.isNotBlank() == true }
            .filter {
                val d = it["duration"]?.jsonPrimitive?.doubleOrNull ?: 0.0
                seconds <= 0 || d <= 0.0 || abs(d - seconds) <= DURATION_TOLERANCE_SECONDS
            }
            .minByOrNull {
                val d = it["duration"]?.jsonPrimitive?.doubleOrNull ?: 0.0
                abs(d - seconds)
            }
            ?.get("syncedLyrics")?.jsonPrimitive?.contentOrNull
    }

    private fun get(url: String): String? = lyricsGet(url)

    /** `[mm:ss.xx] words`. */
    fun parseLrc(lrc: String): List<LyricLine> {
        val all = lrc.lineSequence().flatMap { rawLine ->
            val (line, isBackground) = stripBackgroundTag(rawLine)
                .let { it.line to it.isBackground }
            val stamps = generateSequence(STAMP.find(line)) { previous ->
                STAMP.find(line, previous.range.last + 1)?.takeIf {
                    line.substring(previous.range.last + 1, it.range.first).isBlank()
                }
            }.toList()
            if (stamps.isEmpty()) return@flatMap emptySequence()
            val body = line.substring(stamps.last().range.last + 1)
            val (marked, alignment) = stripAlignmentMarker(body)
            val voice = VOICE_TAG.find(marked)
            val text = voice?.let { marked.substring(it.range.last + 1) } ?: marked
            val singer = voice?.groupValues?.get(1)?.lowercase()
            stamps.asSequence().map { match ->
                val (minutes, seconds, fraction) = match.destructured
                val fractionMs = when (fraction.length) {
                    2 -> fraction.toLong() * 10
                    3 -> fraction.toLong()
                    else -> 0L
                }
                Triple(singer, isBackground, LyricLine(
                    timeMs = minutes.toLong() * 60_000 + seconds.toLong() * 1_000 + fractionMs,
                    text = EnhancedLrc.decodeEntities(text.replace(WORD_STAMP, "")).trim(),
                    words = parseWordRuns(text),
                    alignment = alignment,
                ))
            }
        }.sortedBy { it.third.timeMs }.toList()
            .let { voiced ->
                val aligned = if (voiced.none { it.first != null }) {
                    voiced.map { it.third to it.second }
                } else {
                    val sides = lineAlignments(voiced.map { it.first }, emptyMap())
                    voiced.mapIndexed { i, (voice, isBackground, line) ->
                        (if (voice == null) line else line.copy(alignment = sides[i])) to isBackground
                    }
                }
                aligned.foldTaggedBackground()
            }

        val kept = all.filterIndexed { index, line ->
            if (!line.isGap) return@filterIndexed true
            val next = all.getOrNull(index + 1) ?: return@filterIndexed true
            next.timeMs - line.timeMs >= MIN_GAP_MS
        }

        val first = kept.firstOrNull() ?: return kept
        return if (!first.isGap && first.timeMs >= MIN_GAP_MS) {
            listOf(LyricLine(0L, "")) + kept
        } else {
            kept
        }
    }

    /** Strip the alignment marker written by [toEnhancedLrc] and return the clean body along. */
    private fun stripAlignmentMarker(body: String): Pair<String, LyricAlignment> {
        if (body.startsWith(ALIGNMENT_MARKER)) {
            return body.substringAfter(ALIGNMENT_MARKER) to LyricAlignment.End
        }
        return body to LyricAlignment.Start
    }

    private const val ALIGNMENT_MARKER = "<R>"

    /** YouTube Music titles are noisy — "(From "Raees")", "| Official Video", "(Lyrical)". */
    private fun String.clean(): String = this
        .replace(NOISE, " ")
        .substringBefore(" | ")
        .replace(Regex("\\s+"), " ")
        .trim()
        .ifBlank { this }

    /** The `<mm:ss.xx>` runs of an "enhanced" A2 line, as words. */
    private fun parseWordRuns(body: String): List<LyricWord> {
        val marks = WORD_STAMP.findAll(body).toList()
        if (marks.isEmpty()) return emptyList()
        val runs = marks.mapIndexed { index, mark ->
            val until = marks.getOrNull(index + 1)?.range?.first ?: body.length
            msOf(mark) to body.substring(mark.range.last + 1, until)
        }
        return wordsFromRuns(
            runs.mapIndexed { index, (startMs, text) ->
                TimedRun(startMs, runs.getOrNull(index + 1)?.first ?: startMs, EnhancedLrc.decodeEntities(text))
            },
        )
    }

    private fun msOf(mark: MatchResult): Long {
        val (minutes, seconds, fraction) = mark.destructured
        val fractionMs = when (fraction.length) {
            2 -> fraction.toLong() * 10
            3 -> fraction.toLong()
            else -> 0L
        }
        return minutes.toLong() * 60_000 + seconds.toLong() * 1_000 + fractionMs
    }

    private val STAMP = Regex("""\[(\d{1,2}):(\d{2})[.:](\d{2,3})]""")
    private val VOICE_TAG = Regex("""^\s*(v\d+):\s*""", RegexOption.IGNORE_CASE)
    private val WORD_STAMP = Regex("""<(\d{1,3}):(\d{2})[.:](\d{2,3})>""")
    private val NOISE = Regex(
        """\((?:from|feat\.?|official|lyrical|video|audio|remix)[^)]*\)|\[[^]]*]|""" +
            """\b(?:official (?:video|audio|music video)|lyrical|full song|4k video)\b""",
        RegexOption.IGNORE_CASE,
    )
}
