package com.lilybloom.music.data.stats

import android.content.Context
import android.util.Log
import com.lilybloom.music.data.model.Song
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import java.io.File
import java.time.Instant
import java.time.LocalDate
import java.time.YearMonth
import java.time.ZoneId
import java.util.Locale

/** Several months added together, on the way to a [ReplaySummary]. */
internal class MergedBucket {
    val tracks = HashMap<String, TrackEntry>()
    val artists = HashMap<String, NameEntry>()
    val albums = HashMap<String, NameEntry>()
    val hours = LongArray(24)
    val days = HashMap<String, Long>()
    /** Per-day sub-buckets for tracks. */
    val trackDays = HashMap<String, DayStats>()
    /** Per-day sub-buckets for artists. */
    val artistDays = HashMap<String, DayStats>()
    /** Per-day sub-buckets for albums. */
    val albumDays = HashMap<String, DayStats>()
    var earliest: String? = null

    fun add(bucket: StoredBucket) {
        bucket.tracks.forEach { entry ->
            tracks.merge(mergeKey(entry), entry.copy()) { a, b -> a.also { it.absorb(b) } }
        }
        bucket.artists.forEach { entry ->
            val lead = entry.copy(name = ListeningStats.primaryArtist(entry.name) ?: entry.name)
            artists.merge(lead.name.lowercase(Locale.ROOT), lead) { a, b -> a.also { it.absorb(b) } }
        }
        bucket.albums.forEach { entry ->
            val key = albumKey(entry.id, entry.name, entry.sub.orEmpty())
            albums.merge(key, entry.copy()) { a, b -> a.also { it.absorb(b) } }
        }
        repeat(24) { hours[it] += bucket.hours.getOrElse(it) { 0L } }
        bucket.days.forEach { (day, ms) ->
            val date = "${bucket.month}-%02d".format(day)
            days[date] = (days[date] ?: 0L) + ms
        }
        if (earliest == null || bucket.month < earliest!!) earliest = bucket.month
    }

    /** Add all day-level sub-buckets for weekly queries. */
    fun addDaySubs(bucket: StoredBucket) {
        bucket.trackDays?.forEach { (dateStr, stats) ->
            trackDays.merge(dateStr, stats) { a, b -> DayStats(a.ms + b.ms, a.plays + b.plays) }
        }
        bucket.artistDays?.forEach { (dateStr, stats) ->
            artistDays.merge(dateStr, stats) { a, b -> DayStats(a.ms + b.ms, a.plays + b.plays) }
        }
        bucket.albumDays?.forEach { (dateStr, stats) ->
            albumDays.merge(dateStr, stats) { a, b -> DayStats(a.ms + b.ms, a.plays + b.plays) }
        }
    }

    /** Add only the days that fall within [range], keyed as "YYYY-MM-DD". */
    fun add(bucket: StoredBucket, range: Pair<LocalDate, LocalDate>) {
        bucket.tracks.forEach { entry ->
            tracks.merge(mergeKey(entry), entry.copy()) { a, b -> a.also { it.absorb(b) } }
        }
        bucket.artists.forEach { entry ->
            val lead = entry.copy(name = ListeningStats.primaryArtist(entry.name) ?: entry.name)
            artists.merge(lead.name.lowercase(Locale.ROOT), lead) { a, b -> a.also { it.absorb(b) } }
        }
        bucket.albums.forEach { entry ->
            val key = albumKey(entry.id, entry.name, entry.sub.orEmpty())
            albums.merge(key, entry.copy()) { a, b -> a.also { it.absorb(b) } }
        }
        addDaySubs(bucket)
        bucket.days.forEach { (day, ms) ->
            val candidate = "${bucket.month}-%02d".format(day)
            val date = runCatching { LocalDate.parse(candidate) }.getOrNull()
                ?: return@forEach
            if (date >= range.first && date <= range.second) {
                days[candidate] = (days[candidate] ?: 0L) + ms
            }
        }
    }

    fun toSummary(period: ReplayPeriod, today: LocalDate): ReplaySummary {
        val weekRange = if (period.needsDayFilter()) period.range(today) else null

        val songTotals = if (weekRange != null) {
            tracks.values.mapNotNull { entry ->
                val (ms, plays) = entry.weekRange(weekRange)
                if (ms > 0) Triple(entry, ms, plays) else null
            }
        } else {
            tracks.values.map { Triple(it, it.ms, it.plays) }
        }
        val (podcastTotals, musicTotals) = songTotals.partition { it.first.countsAsPodcast() }
        val podcastMs = podcastTotals.sumOf { it.second }
        val rankedSongs = musicTotals
            .rankedByTimeAndPlays(ms = { it.second }, plays = { it.third })
            .map { (entry, ms, plays) ->
                RankedSong(
                    song = Song(
                        videoId = entry.id,
                        title = entry.title,
                        artist = entry.artist,
                        thumbnailUrl = entry.art,
                        artistId = entry.artistId,
                        albumId = entry.albumId,
                        albumName = entry.album,
                    ),
                    ms = ms,
                    plays = plays,
                )
            }

        fun artistKeyOf(name: String) = (ListeningStats.primaryArtist(name) ?: name).lowercase(Locale.ROOT)
        val (podcastTracks, musicTracks) = tracks.values.partition { it.countsAsPodcast() }
        val showKeys = podcastTracks.mapTo(HashSet()) { artistKeyOf(it.artist) } -
            musicTracks.mapTo(HashSet()) { artistKeyOf(it.artist) }
        val musicArtists = artists.values.filter { artistKeyOf(it.name) !in showKeys }

        val rankedArtists = if (weekRange != null) {
            musicArtists
                .mapNotNull { entry ->
                    val (ms, plays) = entry.weekRange(weekRange)
                    if (ms > 0) entry to (ms to plays) else null
                }
                .sortedWith(compareByDescending<Pair<NameEntry, Pair<Long, Int>>> { it.second.first }
                    .thenByDescending { it.second.second })
                .map { (entry, msPlays) ->
                    val (ms, plays) = msPlays
                    RankedEntry(
                        title = entry.name,
                        subtitle = entry.sub,
                        artworkUrl = ArtistFacts.imageFor(entry.name) ?: entry.art,
                        browseId = entry.id ?: ArtistFacts.browseIdFor(entry.name),
                        ms = ms,
                        plays = plays,
                    )
                }
        } else {
            musicArtists
                .sortedWith(compareByDescending<NameEntry> { it.ms }.thenByDescending { it.plays })
                .map {
                    RankedEntry(
                        title = it.name,
                        subtitle = it.sub,
                        artworkUrl = ArtistFacts.imageFor(it.name) ?: it.art,
                        browseId = it.id ?: ArtistFacts.browseIdFor(it.name),
                        ms = it.ms,
                        plays = it.plays,
                    )
                }
        }

        val releases = foldAlbumsByTitle(albums.values)
        val rankedAlbums = if (weekRange != null) {
            releases
                .mapNotNull { entry ->
                    val (ms, plays) = entry.weekRange(weekRange)
                    if (ms > 0) entry to (ms to plays) else null
                }
                .sortedWith(compareByDescending<Pair<NameEntry, Pair<Long, Int>>> { it.second.first }
                    .thenByDescending { it.second.second })
                .map { (entry, msPlays) ->
                    val (ms, plays) = msPlays
                    RankedEntry(entry.name, entry.sub, entry.art, entry.id, ms, plays)
                }
        } else {
            releases
                .sortedWith(compareByDescending<NameEntry> { it.ms }.thenByDescending { it.plays })
                .map { RankedEntry(it.name, it.sub, it.art, it.id, it.ms, it.plays) }
        }

        val genreMs = LinkedHashMap<String, Long>()
        val genrePlays = LinkedHashMap<String, Int>()
        val genreArt = LinkedHashMap<String, String?>()
        rankedArtists.forEach { artist ->
            ArtistFacts.genresFor(artist.title).forEach { genre ->
                genreMs[genre] = (genreMs[genre] ?: 0L) + artist.ms
                genrePlays[genre] = (genrePlays[genre] ?: 0) + artist.plays
                if (genreArt[genre] == null) genreArt[genre] = artist.artworkUrl
            }
        }
        rankedArtists.take(ARTISTS_TO_RESOLVE)
            .filter { it.artworkUrl == null || it.browseId == null }
            .forEach { ArtistFacts.noticed(it.title) }

        val rankedGenres = genreMs.entries
            .sortedByDescending { it.value }
            .map {
                RankedEntry(
                    title = it.key,
                    subtitle = null,
                    artworkUrl = genreArt[it.key],
                    browseId = null,
                    ms = it.value,
                    plays = genrePlays[it.key] ?: 0,
                )
            }

        val busiest = days.entries.maxByOrNull { it.value }
        return ReplaySummary(
            period = period,
            label = period.label(today),
            totalMs = rankedSongs.sumOf { it.ms } + podcastMs,
            totalPlays = rankedSongs.sumOf { it.plays },
            songs = rankedSongs,
            artists = rankedArtists,
            albums = rankedAlbums,
            genres = rankedGenres,
            hourOfDay = hours.toList(),
            busiestDay = busiest?.key,
            busiestDayMs = busiest?.value ?: 0L,
            distinctSongs = rankedSongs.size,
            distinctArtists = rankedArtists.size,
            distinctAlbums = rankedAlbums.size,
            since = earliest,
        )
    }
}

/** How an album is filed: uses [albumId] as the primary key when available (stable across. */
internal fun albumKey(name: String, artist: String): String =
    name.lowercase(Locale.ROOT) + ALBUM_KEY_SEPARATOR + artist.lowercase(Locale.ROOT)

/** @see albumKey(albumId, name, artist) — overload for keyed lookups. */
internal fun albumKey(albumId: String?, name: String, artist: String): String =
    albumId?.let { it } ?: albumKey(name, artist)

/** Which row of the song chart [entry] is added into. */
internal fun mergeKey(entry: TrackEntry): String =
    if (entry.id.startsWith("content://") || entry.id.startsWith("file://")) {
        "local" + ALBUM_KEY_SEPARATOR + albumKey(entry.title, entry.artist)
    } else {
        entry.id
    }

/** [albums] with every entry that would be drawn as the same row folded into one. */
internal fun foldAlbumsByTitle(albums: Collection<NameEntry>): List<NameEntry> {
    val folded = LinkedHashMap<String, NameEntry>()
    albums
        .sortedWith(compareByDescending<NameEntry> { it.id != null }.thenByDescending { it.ms })
        .forEach { entry ->
            val key = albumKey(entry.name, entry.sub.orEmpty())
            val existing = folded[key]
            if (existing == null) {
                folded[key] = entry.copy(days = entry.days.mapValuesTo(mutableMapOf()) { it.value.copy() })
            } else {
                existing.absorb(entry)
            }
        }
    return folded.values.toList()
}

/** @see albumKey */
internal val ALBUM_KEY_SEPARATOR = Char(UNIT_SEPARATOR).toString()

/** ASCII 0x1F, which exists for exactly this and cannot occur in a title. */
internal const val UNIT_SEPARATOR = 31

/** How far down the artist chart a page opening will send lookups for. */
internal const val ARTISTS_TO_RESOLVE = 15
