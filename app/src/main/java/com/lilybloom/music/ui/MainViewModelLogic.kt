package com.lilybloom.music.ui

import com.lilybloom.music.auth.profileId
import kotlinx.coroutines.flow.first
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

/** The requests a playlist import is sent in: the first seeds the new playlist. */
internal fun playlistImportBatches(videoIds: List<String>): List<List<String>> =
    videoIds.distinct().chunked(50)
