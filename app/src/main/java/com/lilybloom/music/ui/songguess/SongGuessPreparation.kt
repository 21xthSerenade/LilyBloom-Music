package com.lilybloom.music.ui.songguess

import android.content.Context
import com.lilybloom.music.data.lyrics.EmbeddedLyrics
import com.lilybloom.music.data.lyrics.LyricLine
import com.lilybloom.music.data.lyrics.LyricsRepository
import com.lilybloom.music.data.lyrics.LyricsTranslation
import com.lilybloom.music.data.model.Song
import com.lilybloom.music.data.model.durationMillis
import com.lilybloom.music.data.settings.AppSettings
import java.util.Locale
import kotlin.math.min
import kotlinx.coroutines.withTimeoutOrNull

internal val GuessSnippetDurationsMs = listOf(5_000L, 8_000L, 12_000L, 20_000L)
internal val GuessSnippetSeconds = listOf(5, 8, 12, 20)

internal data class GuessRomanizedStage(
    val prompt: String?,
    val choices: List<String?>,
)

internal suspend fun fetchGuessSyncedLines(
    context: Context,
    song: Song,
): List<LyricLine> = withTimeoutOrNull(6_000L) {
    runCatching {
        song.localUri
            ?.let { EmbeddedLyrics.forUri(context, it) }
            ?.takeIf { EmbeddedLyrics.isSynced(it) }
            ?: LyricsRepository.lyrics(
                videoId = song.videoId,
                title = song.title,
                artist = song.artist,
                durationMs = song.durationMillis(),
                album = song.albumName,
                sources = AppSettings.lyricsSources.value,
                order = AppSettings.lyricsSourceOrder.value,
            )?.lines?.takeIf { EmbeddedLyrics.isSynced(it) }
    }.getOrNull()
}.orEmpty()
    .filter { it.text.trim().length in 3..90 }
    .distinctBy { it.timeMs to it.text.trim() }
    .sortedBy { it.timeMs }

/** Same representative-section rule as Solo: skip only a long sparse intro. */
internal fun representativeGuessSnippetStart(song: Song, lines: List<LyricLine>): Long {
    val duration = song.durationMillis()
    val firstVocal = lines.firstOrNull { it.text.isNotBlank() }?.timeMs
    val desired = when {
        firstVocal != null && firstVocal <= 8_000L -> 0L
        firstVocal != null -> (firstVocal - 2_000L).coerceAtLeast(0L)
        duration in 1..45_000L -> 0L
        duration > 45_000L -> min(25_000L, (duration * 0.12f).toLong())
        else -> 0L
    }
    return if (duration > 20_000L) {
        desired.coerceAtMost(duration - 20_000L)
    } else {
        desired
    }
}

/**
 * Romanizes/transliterates only the prompt and visible choices through the
 * existing memory/disk cache. Null means a non-Latin stage could not be made
 * reliably readable and should be replaced before it is shown.
 */
internal suspend fun romanizeGuessStage(
    song: Song,
    prompt: String,
    choices: List<String>,
): GuessRomanizedStage? {
    val originals = listOf(prompt) + choices
    if (originals.none(::hasGuessNonLatinLetters)) {
        return GuessRomanizedStage(null, List(choices.size) { null })
    }
    val result = withTimeoutOrNull(12_000L) {
        runCatching {
            LyricsTranslation.romanize(
                trackId = "song-guess:${song.videoId}:${originals.hashCode()}",
                lines = originals.mapIndexed { index, text ->
                    LyricLine(timeMs = index * 1_000L, text = text)
                },
                targetLanguageTag = Locale.getDefault().toLanguageTag(),
            )
        }.getOrNull()
    } ?: return null
    val romanized = (result as? LyricsTranslation.RomanizationResult.Romanized)
        ?.lines?.map { it.text.trim() }
        ?: return null
    if (romanized.size != originals.size) return null
    val reliable = originals.zip(romanized).all { (original, converted) ->
        if (!hasGuessNonLatinLetters(original)) {
            true
        } else {
            converted.isNotBlank() &&
                !converted.equals(original, ignoreCase = true) &&
                !hasGuessNonLatinLetters(converted)
        }
    }
    if (!reliable) return null
    fun display(original: String, converted: String): String? =
        converted.takeIf { hasGuessNonLatinLetters(original) && it.isNotBlank() }
    return GuessRomanizedStage(
        prompt = display(prompt, romanized.first()),
        choices = choices.mapIndexed { index, original ->
            display(original, romanized[index + 1])
        },
    )
}

internal fun hasGuessNonLatinLetters(text: String): Boolean = text.any { char ->
    char.isLetter() && Character.UnicodeScript.of(char.code) !in setOf(
        Character.UnicodeScript.LATIN,
        Character.UnicodeScript.COMMON,
        Character.UnicodeScript.INHERITED,
    )
}
