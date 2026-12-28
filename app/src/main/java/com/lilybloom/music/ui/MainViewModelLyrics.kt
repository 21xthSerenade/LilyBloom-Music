package com.lilybloom.music.ui

import androidx.lifecycle.viewModelScope
import com.lilybloom.music.data.YtMusicRepository
import com.lilybloom.music.data.lyrics.EmbeddedLyrics
import com.lilybloom.music.data.lyrics.LyricLine
import com.lilybloom.music.data.lyrics.LyricsRepository
import com.lilybloom.music.data.lyrics.LyricsSource
import com.lilybloom.music.data.lyrics.LyricTimelineMapping
import com.lilybloom.music.data.settings.AppSettings
import com.lilybloom.music.ui.player.LyricsSnapshot
import com.lilybloom.music.data.model.Song
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.drop
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

/** Records [original] paired with [counterpartId] and persists the identity. */
internal fun MainViewModel.rememberVersionPairImpl(original: Song, counterpartId: String, persist: Boolean) {
    if (original.videoId == counterpartId) return
    val state = VersionPairState(
        original = original,
        counterpartId = counterpartId,
        generation = (_versionPair.value?.generation ?: 0L) + 1L,
    )
    _versionPair.value = state
    if (persist) versionPairPrefs.edit().putString("pair", encodeVersionPair(state)).apply()
}

/** Drops the pair, optionally only when it still names [counterpartId]. */
internal fun MainViewModel.clearVersionPairImpl(counterpartId: String? = null) {
    val current = _versionPair.value
    if (counterpartId != null && current?.counterpartId != counterpartId) return
    _versionPair.value = null
    versionPairPrefs.edit().remove("pair").apply()
}

/** How [playingId]'s clock reads on the held lyric document's timeline. */
internal fun MainViewModel.lyricTimelineMappingForImpl(playingId: String): LyricTimelineMapping {
    val documentId = currentLyricsRequest?.videoId ?: playingId
    return lyricTimelineMapping(
        playingId = playingId,
        lyricDocumentId = documentId,
        timeMap = YtMusicRepository.versionTimeMap(playingId, documentId),
        measuredOffsetMs = com.lilybloom.music.playback.smart.VersionAudioAligner
            .getCachedOffsetMs(playingId, documentId),
    )
}

/**
 * Called as the playing track changes; cheap no-op when already loaded.
 * True only when this ask owns the held lyrics now (loaded, in flight, or
 * kept across an Audio/Video pair), so the caller claims ownership after
 * acceptance, never before. A durationless ask for a new track clears the
 * previous track's lines instead of leaving them under the new title.
 */
internal fun MainViewModel.loadLyricsImpl(
    videoId: String,
    title: String,
    artist: String,
    durationMs: Long,
    album: String? = null,
    localUri: String? = null,
    queueEntryId: String? = null,
): Boolean {
    val sources = if (AppSettings.syncedLyrics.value) {
        AppSettings.lyricsSources.value
    } else {
        emptySet()
    }
    val key = lyricsLookupKey(
        videoId, title, artist, durationMs, sources,
        AppSettings.lyricsSourceOrder.value, AppSettings.prioritizeSyllableSync.value,
    )
    if (lyricsFor == key) return true
    // A duration tick that only crosses a bucket never restarts an
    // in-flight, still-unchecked lookup for the same owner and settings.
    val inFlightKey = lyricsFor
    if (inFlightKey != null && lyricsJob?.isActive == true &&
        !_lyricsSnapshot.value.checked &&
        lyricsLookupKeysSameExceptDurationBucket(inFlightKey, key)
    ) {
        return true
    }
    // One logical track: the pair's held or in-flight document stays,
    // isolated to the queue entry the pair was made on.
    val held = currentLyricsRequest
    val pair = _versionPair.value
    if (held != null && held.videoId != videoId && pair != null &&
        pair.involves(held.videoId) && pair.involves(videoId) &&
        pair.original.queueEntryId != null &&
        pair.original.queueEntryId == queueEntryId &&
        lyricsFor?.drop(4) == key.drop(4) &&
        (_lyricsSnapshot.value.lines != null || lyricsJob?.isActive == true)
    ) {
        return true
    }
    if (localUri == null && durationMs <= 0L && sources.isNotEmpty()) {
        if (held?.videoId != videoId) {
            // New track, no duration yet: the old lines are not its.
            lyricsGeneration += 1
            lyricsFor = null
            currentLyricsRequest = null
            selectedLyricsSource = null
            manualLyricsJobs.values.forEach(Job::cancel)
            manualLyricsJobs.clear()
            lyricsProviderResults.clear()
            _lyricsSnapshot.value = LyricsSnapshot()
            lyricsJob?.cancel()
            lyricsJob = null
        }
        return false
    }
    lyricsFor = key
    lyricsGeneration += 1
    val generation = lyricsGeneration
    currentLyricsRequest = MainViewModel.LyricsRequest(videoId, title, artist, durationMs, album, queueEntryId)
    selectedLyricsSource = null
    manualLyricsJobs.values.forEach(Job::cancel)
    manualLyricsJobs.clear()
    lyricsProviderResults.clear()
    lyricsJob?.cancel()
    if (sources.isEmpty()) {
        _lyricsSnapshot.value = LyricsSnapshot(videoId, queueEntryId, checked = true)
        return true
    }
    _lyricsSnapshot.value = LyricsSnapshot(videoId, queueEntryId)
    lyricsJob = viewModelScope.launch {
        var embeddedPlain: List<LyricLine>? = null
        if (localUri != null) {
            EmbeddedLyrics.forUri(getApplication(), localUri)?.let { embedded ->
                if (generation != lyricsGeneration) return@launch
                _lyricsSnapshot.update {
                    it.copy(lines = embedded, source = null, checked = true)
                }
                if (EmbeddedLyrics.isSynced(embedded)) return@launch
                embeddedPlain = embedded
            }
        }
        if (durationMs <= 0L) {
            lyricsFor = null
            return@launch
        }
        val found = LyricsRepository.lyrics(
            videoId, title, artist, durationMs, album, sources,
            AppSettings.lyricsSourceOrder.value, AppSettings.prioritizeSyllableSync.value,
            onSourceStarted = { source -> providerStarted(generation, source) },
            onSourceResult = { source, result ->
                providerFinished(generation, source, result)
            },
            onSourceCancelled = { source -> providerCancelled(generation, source) },
        )
        // A stale flight must never overwrite the current track's lyrics.
        if (generation != lyricsGeneration) return@launch
        val picked = selectedLyricsSource?.let(lyricsProviderResults::get)
        val selected = picked
            ?: found?.takeIf { embeddedPlain == null || EmbeddedLyrics.isSynced(it.lines) }
        _lyricsSnapshot.update {
            when {
                selected == null && embeddedPlain != null ->
                    it.copy(lines = embeddedPlain, source = null, checked = true)
                // An early-published result stands if the race settles empty;
                // a settled pick still replaces it with the better one.
                selected == null && it.lines != null && !it.checked ->
                    it.copy(checked = true)
                else ->
                    it.copy(lines = selected?.lines, source = selected?.source, checked = true)
            }
        }
    }
    return true
}

/** Selects a provider from the player drawer. */
internal fun MainViewModel.selectLyricsProviderImpl(source: LyricsSource) {
    val request = currentLyricsRequest ?: return
    when (_lyricsSnapshot.value.providerStates[source]) {
        LyricsProviderState.FOUND -> {
            selectedLyricsSource = source
            lyricsProviderResults[source]?.let { showLyricsResult(it) }
        }
        LyricsProviderState.FETCHING -> {
            selectedLyricsSource = source
        }
        LyricsProviderState.NOT_FETCHED, null -> {
            selectedLyricsSource = source
            fetchLyricsProvider(request, lyricsGeneration, source)
        }
        LyricsProviderState.NOT_FOUND -> Unit
    }
}

internal fun MainViewModel.fetchLyricsProvider(
    request: MainViewModel.LyricsRequest,
    generation: Long,
    source: LyricsSource,
) {
    if (manualLyricsJobs[source]?.isActive == true) return
    manualLyricsJobs[source] = viewModelScope.launch {
        LyricsRepository.lyrics(
            videoId = request.videoId,
            title = request.title,
            artist = request.artist,
            durationMs = request.durationMs,
            album = request.album,
            sources = setOf(source),
            order = listOf(source),
            prioritizeSyllableSync = false,
            onSourceStarted = { provider -> providerStarted(generation, provider) },
            onSourceResult = { provider, result ->
                providerFinished(generation, provider, result)
            },
            onSourceCancelled = { provider -> providerCancelled(generation, provider) },
        )
    }
}

internal fun MainViewModel.providerStarted(generation: Long, source: LyricsSource) {
    if (generation != lyricsGeneration) return
    _lyricsSnapshot.update {
        it.copy(providerStates = it.providerStates + (source to LyricsProviderState.FETCHING))
    }
}

internal fun MainViewModel.providerFinished(
    generation: Long,
    source: LyricsSource,
    result: LyricsRepository.Result?,
) {
    if (generation != lyricsGeneration) return
    if (result == null) {
        _lyricsSnapshot.update {
            it.copy(providerStates = it.providerStates + (source to LyricsProviderState.NOT_FOUND))
        }
        return
    }
    lyricsProviderResults[source] = result
    _lyricsSnapshot.update { snapshot ->
        val found = snapshot.copy(
            providerStates = snapshot.providerStates + (source to LyricsProviderState.FOUND),
        )
        val selected = selectedLyricsSource
        when {
            selected == source ->
                found.copy(lines = result.lines, source = result.source, checked = true)
            // Show a synced fit as soon as it lands instead of leaving the
            // strip and panel empty until the whole race settles. Checked
            // stays false: the settled pick may replace it with a better one.
            shouldPublishEarlyLyrics(
                found.lines, selected, result, currentLyricsRequest?.durationMs ?: 0L,
            ) -> found.copy(lines = result.lines, source = result.source, checked = false)
            else -> found
        }
    }
}

internal fun MainViewModel.providerCancelled(generation: Long, source: LyricsSource) {
    if (generation != lyricsGeneration) return
    _lyricsSnapshot.update { snapshot ->
        val states = snapshot.providerStates
        if (states[source] == LyricsProviderState.FETCHING) {
            snapshot.copy(
                providerStates = states + (source to LyricsProviderState.NOT_FETCHED),
            )
        } else {
            snapshot
        }
    }
    if (selectedLyricsSource == source) {
        currentLyricsRequest?.let { fetchLyricsProvider(it, generation, source) }
    }
}

internal fun MainViewModel.showLyricsResult(result: LyricsRepository.Result) {
    _lyricsSnapshot.update {
        it.copy(lines = result.lines, source = result.source, checked = true)
    }
}
