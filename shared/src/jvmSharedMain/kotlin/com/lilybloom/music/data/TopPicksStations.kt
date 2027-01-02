package com.lilybloom.music.data

import com.lilybloom.music.data.DebugLog as Log
import com.lilybloom.music.data.model.ShelfItem
import com.lilybloom.music.data.model.Song
import com.lilybloom.music.data.model.HomeShelf
import com.lilybloom.music.data.model.TopPickMood
import com.lilybloom.music.data.model.TopPick
import com.lilybloom.music.data.model.TopPickKind
import com.lilybloom.music.data.model.WatchTarget
import java.util.Locale
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit

/** A Made for You station that sounds different on every tap. */
internal suspend fun TopPicks.freshStationImpl(pick: TopPick, target: WatchTarget): Result<List<Song>> = coroutineScope {
    val mixAsync = async { YtMusicRepository.watchQueue(target) }
    val history = YtMusicRepository.recentHistory().getOrNull().orEmpty()
    val seeds = history.take(SEED_POOL).shuffled().take(SEED_RADIOS)
    val radios = seeds.map { seed ->
        async {
            YtMusicRepository.watchQueue(WatchTarget(playlistId = "RDAMVM${seed.videoId}", videoId = seed.videoId))
                .getOrNull().orEmpty()
        }
    }
    val mix = mixAsync.await().getOrElse { failure ->
        if (seeds.isEmpty()) return@coroutineScope Result.failure(failure)
        emptyList()
    }
    val around = radios.awaitAll().flatten()

    val discovery = pick.kind == TopPickKind.DISCOVERY_STATION
    val heard = if (discovery) history.mapTo(HashSet()) { it.videoId } + pick.exclude else emptySet()
    val seedArtist = pick.artistName?.takeIf { discovery }?.lowercase(Locale.ROOT)
    fun keep(song: Song): Boolean =
        song.videoId !in heard &&
            (seedArtist == null || !song.artist.lowercase(Locale.ROOT).contains(seedArtist))
    val core = mix.filter(::keep).shuffled().take(STATION_FROM_MIX)
    val coreIds = core.mapTo(HashSet()) { it.videoId }
    val extra = around.filter { keep(it) && it.videoId !in coreIds }
        .distinctBy { it.videoId }
        .shuffled()
        .take(STATION_SIZE - core.size)
    val station = (core + extra).shuffled()
    Log.d(TAG, "station ${pick.kind}: mix=${mix.size} core=${core.size} radios=${seeds.size} extra=${extra.size}")
    when {
        station.size >= MIN_FILTERED_QUEUE -> Result.success(station)
        mix.isNotEmpty() -> Result.success(mix.shuffled())
        else -> Result.failure(IllegalStateException("${pick.kind} came back empty"))
    }
}

/** Apple Music photos for [artists] and the people their fans also play, by name. */
internal suspend fun TopPicks.applePhotosImpl(artists: List<TopPicks.ArtistCard>): Map<String, String> = coroutineScope {
    val catalogues = LinkedHashMap<String, suspend () -> Collection<String>>()
    artists.forEach { artist -> catalogues.putIfAbsent(artist.name) { AppleCatalogue.titlesOf(artist.page) } }
    artists.forEach { artist ->
        artist.related.forEach { (name, channel) ->
            catalogues.putIfAbsent(name) {
                YtMusicRepository.artistLanding(channel).getOrNull()?.let(AppleCatalogue::titlesOf).orEmpty()
            }
        }
    }
    val limiter = Semaphore(PHOTO_LOOKUPS_AT_ONCE)
    catalogues.map { (name, catalogue) ->
        async { limiter.withPermit { AppleArtistPhotos.photoFor(name, catalogue)?.let { name to it } } }
    }.awaitAll().filterNotNull().toMap()
}

internal fun TopPicks.latestReleaseImpl(
    artists: List<TopPicks.ArtistCard>,
    shownPicks: Set<String> = emptySet(),
): TopPick? {
    data class Candidate(val rank: Int, val artist: TopPicks.ArtistCard, val item: ShelfItem, val year: Int, val single: Boolean)
    val candidates = artists.flatMapIndexed { rank, artist ->
        artist.page.sections
            .mapNotNull { shelf -> shelf.items.firstOrNull()?.takeIf { it.browseId?.startsWith("MPRE") == true } }
            .map { item ->
                Candidate(rank, artist, item, yearOf(item.subtitle), SINGLE.containsMatchIn(item.subtitle))
            }
    }
    val ordered = candidates.sortedWith(
        compareByDescending<Candidate> { it.year }.thenByDescending { it.single }.thenBy { it.rank },
    )
    val best = ordered.firstOrNull { candidate ->
        pickSignature(
            TopPickKind.LATEST_RELEASE,
            candidate.artist.name,
            candidate.item.title,
        ) !in shownPicks
    } ?: ordered.firstOrNull() ?: return null
    return TopPick(
        kind = TopPickKind.LATEST_RELEASE,
        title = best.item.title,
        subtitle = best.item.subtitle,
        artistName = best.artist.name,
        images = listOfNotNull(best.item.thumbnailUrl),
        browseId = best.item.browseId,
    )
}

/** A mood's queue: the mood's own playlists, played as they are and shuffled together. */
internal suspend fun TopPicks.moodQueueImpl(pick: TopPick): Result<List<Song>> = coroutineScope {
    val mood = pick.mood ?: return@coroutineScope Result.failure(IllegalStateException("mood card without a mood"))
    val shelves = YtMusicRepository.moodGenreShelves(TopPickMood.CATEGORY_BROWSE_ID, mood.params)
        .getOrElse { return@coroutineScope Result.failure(it) }
    val playlists = { shelf: HomeShelf -> shelf.items.filter { it.browseId?.startsWith("VL") == true } }
    val candidates = shelves.filter { playlists(it).isNotEmpty() }
    val score = { shelf: HomeShelf ->
        val title = shelf.title.lowercase(Locale.ROOT)
        2 * mood.shelfWords.count { it in title } + pick.hints.count { it.isNotBlank() && it in title }
    }
    val best = candidates.maxOfOrNull(score)
        ?: return@coroutineScope Result.failure(IllegalStateException("no playlists for $mood"))
    val shelf = candidates.filter { score(it) == best }.random()
    val chosen = playlists(shelf).take(6).shuffled().take(MOOD_PLAYLISTS)
    val songs = chosen.map { item ->
        async {
            val playlistId = item.browseId!!.removePrefix("VL")
            YtMusicRepository.playlistAsAudio(playlistId).getOrNull()?.takeIf { it.isNotEmpty() }
                ?: YtMusicRepository.browseSongs(item.browseId!!).getOrNull()?.songs.orEmpty()
        }
    }.awaitAll().flatten()
        .distinctBy { it.videoId }
        .shuffled()
        .take(MOOD_QUEUE)
    if (songs.isEmpty()) Result.failure(IllegalStateException("$mood playlists were empty"))
    else Result.success(songs)
}
