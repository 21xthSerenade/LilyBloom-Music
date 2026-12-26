package com.lilybloom.music.playback

import android.content.Context
import android.content.SharedPreferences
import com.lilybloom.music.data.model.ArtistRef
import com.lilybloom.music.data.model.PlaybackSourceType
import com.lilybloom.music.data.model.QueueTier
import com.lilybloom.music.data.model.Song
import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import java.nio.charset.StandardCharsets
import java.util.concurrent.Executor
import java.util.concurrent.Executors
import com.lilybloom.music.playback.BoundedContextPersistence.State

/** Validation of a persisted bounded-context snapshot before it is trusted. */
/** Return the restored window only when every cross-object invariant holds. */
internal fun BoundedContextPersistence.validateState(state: State): QueueWindow? {
    val context = state.context
    val source = state.source
    if (context.contextToken.isBlank() || context.sourceKey.isBlank()) return null
    if (source.title.isBlank() || source.id?.isBlank() == true) return null
    if (context.sourceKey != sourceKey(source) || context.browseId != source.id) return null
    if (context.continuationToken?.isBlank() == true) return null
    if (context.continuationState == ContinuationState.AVAILABLE ||
        context.continuationState == ContinuationState.IN_FLIGHT
    ) {
        if (context.continuationToken.isNullOrBlank()) return null
    }
    val seenContinuationTokens = HashSet<String>(context.seenContinuationTokens.size + 1)
    context.seenContinuationTokens.forEach { token ->
        if (token.isBlank() || !seenContinuationTokens.add(token)) return null
    }
    context.continuationToken?.let { token ->
        seenContinuationTokens.add(token)
    }

    val canonical = context.songs
    if (canonical.isEmpty() || canonical.size > MAX_CANONICAL_SONGS) return null
    if (canonical.any { it.videoId.isBlank() || it.queueTier != QueueTier.CONTEXT }) return null
    if (canonical.map { it.contextEntryKey() }.toSet().size != canonical.size) return null
    if (canonical.any { !it.matchesSource(source) }) return null

    val window = runCatching { QueueWindow.restore(state.window) }.getOrNull() ?: return null
    if (state.window.canonicalSize != canonical.size) return null
    if (window.currentCanonicalIndex == null || window.cursor < 0) return null

    if (state.entries.isEmpty() || state.entries.size > MAX_PHYSICAL_ENTRIES) return null
    if (state.currentIndex !in state.entries.indices || state.positionMs < 0L) return null

    val knownCycles = buildSet {
        add(window.cycleId)
        state.window.plannedCycles.forEach { add(it.cycleId) }
    }
    val entryIds = HashSet<String>(state.entries.size)
    val anchors = HashSet<Pair<Int, Long>>()
    state.entries.forEachIndexed { index, entry ->
        val entryId = entry.song.queueEntryId?.takeIf { it.isNotBlank() } ?: return null
        if (!entryIds.add(entryId)) return null
        if (entry.song.videoId.isBlank()) return null

        val canonicalIndex = entry.canonicalIndex
        if (canonicalIndex == null) {
            if (entry.cycleId != null) return null
            if (entry.song.queueTier == QueueTier.CONTEXT && index >= state.currentIndex) {
                return null
            }
            if (entry.song.queueTier != QueueTier.CONTEXT &&
                entry.song.queueTier != QueueTier.USER_QUEUE &&
                entry.song.queueTier != QueueTier.AUTOPLAY
            ) return null
        } else {
            if (entry.song.queueTier != QueueTier.CONTEXT) return null
            if (canonicalIndex !in canonical.indices) return null
            val cycleId = entry.cycleId ?: return null
            if (cycleId < 0L ||
                (cycleId !in knownCycles && index >= state.currentIndex)
            ) return null
            if (!anchors.add(canonicalIndex to cycleId)) return null
            val expected = canonical[canonicalIndex]
            if (entry.song.contextEntryKey() != expected.contextEntryKey()) return null
        }
    }

    val current = state.entries[state.currentIndex]
    if (current.song.queueTier == QueueTier.CONTEXT) {
        val canonicalIndex = current.canonicalIndex ?: return null
        val cycleId = current.cycleId ?: return null
        if (canonicalIndex != window.currentCanonicalIndex || cycleId != window.cycleId) {
            return null
        }
    }
    return window
}

internal fun Song.matchesSource(source: QueueSource): Boolean =
    (playbackSource == null || playbackSource == source.title) &&
        (playbackSourceType == null || playbackSourceType == source.type) &&
        (playbackSourceId == null || playbackSourceId == source.id)

internal fun BoundedContextPersistence.sourceKey(source: QueueSource): String =
    "${source.type.name}:${source.id.orEmpty()}"

internal fun String.toContinuationState(): ContinuationState? =
    runCatching { ContinuationState.valueOf(this) }.getOrNull()

internal fun String.toContinuationDiagnostic(): ContinuationDiagnostic? =
    runCatching { ContinuationDiagnostic.valueOf(this) }.getOrNull()

internal fun String.toPlaybackSourceType(): PlaybackSourceType? =
    runCatching { PlaybackSourceType.valueOf(this) }.getOrNull()
