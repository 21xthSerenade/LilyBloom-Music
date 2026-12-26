package com.lilybloom.music.ui

import android.app.Application
import androidx.lifecycle.viewModelScope
import com.lilybloom.music.data.TopPicks
import com.lilybloom.music.data.AppleArtistPhotos
import com.lilybloom.music.data.model.ArtistRef
import com.lilybloom.music.data.stats.ListeningStats
import com.lilybloom.music.data.stats.ReplayPeriod
import android.util.Log
import java.io.File
import java.time.LocalDateTime
import kotlinx.coroutines.withContext
import kotlinx.coroutines.flow.first
import kotlin.coroutines.cancellation.CancellationException
import com.lilybloom.music.data.model.HomeShelf
import com.lilybloom.music.data.model.withoutRepeatsOf
import com.lilybloom.music.data.model.UiState
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withTimeoutOrNull
import kotlinx.coroutines.launch
import java.util.Locale

/** Puts the Top Picks row on screen. */
internal fun MainViewModel.loadTopPicks(identity: String?, rebuild: Boolean) {
    topPicksJob?.cancel()
    val file = File(getApplication<Application>().filesDir, MainViewModel.TOP_PICKS_FILE)
    val slot = topPicksSlot()
    topPicksJob = viewModelScope.launch {
        val stored = withContext(Dispatchers.IO) {
            runCatching { file.takeIf { it.exists() }?.readText() }.getOrNull()?.let(TopPicks::decode)
        }?.takeIf { it.listener == identity && it.picks.isNotEmpty() }
        stored?.let { AppleArtistPhotos.seed(it.photos) }
        if (stored != null) {
            _topPicks.value = stored.picks
            topPicksSlotShown = stored.day
        } else if (!rebuild) {
            _topPicks.value = null
        }
        if (!rebuild && stored?.day == slot) {
            _topPicksLoading.value = false
            return@launch
        }
        _topPicksLoading.value = _topPicks.value == null
        val built = buildTopPicks(stored)
        if (identity != listenerKey()) return@launch
        _topPicksLoading.value = false
        if (built == null || built.picks.isEmpty()) {
            if (_topPicks.value == null) _topPicks.value = emptyList()
            return@launch
        }
        _topPicks.value = built.picks
        topPicksSlotShown = slot
        withContext(Dispatchers.IO) {
            runCatching {
                file.writeText(
                    TopPicks.encode(
                        TopPicks.Stored(
                            listener = identity,
                            day = slot,
                            picks = built.picks,
                            photos = AppleArtistPhotos.snapshot(),
                            affinity = built.affinity,
                            recent = built.recent,
                        ),
                    ),
                )
            }
        }
    }
}

/** Called when the app comes back to the foreground. */
internal fun MainViewModel.refreshTopPicksIfStaleImpl() {
    if (topPicksJob?.isActive == true) return
    if (topPicksSlotShown == null || topPicksSlotShown == topPicksSlot()) return
    loadTopPicks(listenerKey(), rebuild = false)
}

/** Which hour of the clock [now] falls in: the date and the hour, 00 to 23. */
internal fun MainViewModel.topPicksSlot(now: LocalDateTime = LocalDateTime.now()): String =
    "${now.toLocalDate()}T%02d".format(now.hour)

internal suspend fun MainViewModel.buildTopPicks(stored: TopPicks.Stored?): TopPicks.Build? {
    val shelves = withTimeoutOrNull(8_000L) { _home.first { it !is UiState.Loading } }
        .let { (it as? UiState.Success)?.data.orEmpty() }
    return try {
        TopPicks.build(
            homeShelves = shelves,
            local = localTaste(),
            affinity = stored?.affinity.orEmpty(),
            recent = stored?.recent.orEmpty(),
        )
    } catch (e: CancellationException) {
        throw e
    } catch (e: Exception) {
        Log.w("LilyBloom Music", "topPicks failed: ${e.message}")
        null
    }
}

/** This app's own Replay chart for the month. */
internal suspend fun MainViewModel.localTaste(): TopPicks.LocalTaste {
    val month = runCatching { ListeningStats.summary(ReplayPeriod.THIS_MONTH) }.getOrNull()
        ?: return TopPicks.LocalTaste()
    return TopPicks.LocalTaste(
        artists = month.artists.take(10).map { ArtistRef(name = it.title, browseId = it.browseId) },
        songs = month.songs.take(5).map { it.song },
        genres = month.genres.take(3).map { it.title },
        artistPlays = month.artists.mapNotNull { entry ->
            entry.browseId?.let { it to entry.plays }
        }.toMap(),
    )
}

/** One of the parallel first-page requests has finished. */
internal fun MainViewModel.homeShelfRequestSettled(identity: String?, generation: Long) {
    if (!isCurrentHomeLoad(identity, generation)) return
    _homePendingShelves.value = (_homePendingShelves.value - 1).coerceAtLeast(0)
}

internal fun MainViewModel.isCurrentHomeLoad(identity: String?, generation: Long) =
    identity == listenerKey() && generation == homeLoadGeneration.get()

internal fun MainViewModel.publishHomeShelves(shelves: List<HomeShelf>, prepend: Boolean = false) {
    val existing = (_home.value as? UiState.Success)?.data.orEmpty()
    if (prepend) {
        val replacing = shelves.map { it.title.lowercase(Locale.ROOT) }.toSet()
        homeSeenTitles.addAll(replacing)
        _home.value = UiState.Success(shelves + existing.filterNot {
            it.title.lowercase(Locale.ROOT) in replacing
        })
        return
    }
    val added = shelves.withoutRepeatsOf(existing)
        .filter { homeSeenTitles.add(it.title.lowercase(Locale.ROOT)) }
    if (added.isNotEmpty()) _home.value = UiState.Success(existing + added)
}
