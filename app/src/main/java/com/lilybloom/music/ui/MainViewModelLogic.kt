package com.lilybloom.music.ui

import com.lilybloom.music.auth.profileId
import kotlinx.coroutines.flow.first
import com.lilybloom.music.data.lyrics.LyricLine
import com.lilybloom.music.data.lyrics.LyricsRepository
import com.lilybloom.music.data.lyrics.LyricsSource
import kotlinx.coroutines.delay

/** What the Search tab searches: YouTube Music, or the Local Music folder on this device. */

internal val FILL_IN_RETRIES_MS = longArrayOf(2_000L, 5_000L, 15_000L)

/** [attempt], then again after each of [waitsMs] while it answers null. */
internal suspend fun <T : Any> retryingOrNull(waitsMs: LongArray, attempt: suspend () -> T?): T? {
    attempt()?.let { return it }
    for (wait in waitsMs) {
        delay(wait)
        attempt()?.let { return it }
    }
    return null
}

/** What one lyrics lookup for the playing track was made under. */
/** The in-memory listener cache is partitioned by identity. */
internal fun listenerCacheKey(accountId: String, profileId: String): String = "$accountId:$profileId"

/** Every cache key still holding [accountId]'s listener data. */
internal fun listenerCacheKeysOf(keys: Collection<String>, accountId: String): List<String> =
    keys.filter { key -> key.startsWith("$accountId:") }

internal fun lyricsLookupKey(
    videoId: String,
    sources: Set<LyricsSource>,
    order: List<LyricsSource>,
    prioritizeSyllableSync: Boolean,
): List<Any> = listOf(videoId, sources, order, prioritizeSyllableSync)

/** As above, with the stated metadata and duration bucket of the ask. */
internal fun lyricsLookupKey(
    videoId: String,
    title: String,
    artist: String,
    durationMs: Long,
    sources: Set<LyricsSource>,
    order: List<LyricsSource>,
    prioritizeSyllableSync: Boolean,
): List<Any> = listOf(
    videoId,
    title.trim().lowercase(),
    artist.trim().lowercase(),
    if (durationMs > 0L) (durationMs + 1_000L) / 2_000L else 0L,
    sources,
    order,
    prioritizeSyllableSync,
)

/**
 * Whether two full lookup keys name the same ask apart from the duration
 * bucket at index 3. A duration tick crossing a bucket while that ask is
 * still in flight is the same lookup, not a reason to restart the race.
 */
internal fun lyricsLookupKeysSameExceptDurationBucket(
    first: List<Any>,
    second: List<Any>,
): Boolean = first.size == 7 && second.size == 7 &&
    first.indices.all { index -> index == 3 || first[index] == second[index] }

/**
 * Whether a provider result may be shown before the race settles: only a
 * synced result that fits the track, only into an empty snapshot (embedded
 * lines already there are never displaced early), and never over a manual
 * provider choice. The settled pick may still replace it with a better one.
 */
internal fun shouldPublishEarlyLyrics(
    currentLines: List<LyricLine>?,
    selectedSource: LyricsSource?,
    result: LyricsRepository.Result,
    durationMs: Long,
): Boolean = currentLines == null && selectedSource == null &&
    result.lines.any { it.timeMs > 0L } &&
    LyricsRepository.fitsTrack(result.lines, durationMs)

/** The requests a playlist import is sent in: the first seeds the new playlist. */
internal fun playlistImportBatches(videoIds: List<String>): List<List<String>> =
    videoIds.distinct().chunked(50)
