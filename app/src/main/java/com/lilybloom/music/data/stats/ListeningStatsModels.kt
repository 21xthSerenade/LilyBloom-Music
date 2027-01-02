package com.lilybloom.music.data.stats

import com.lilybloom.music.data.model.Song
import kotlinx.serialization.Serializable
import java.time.LocalDate
import java.time.YearMonth

/** Daily-level listening for a single track or artist. */
@Serializable
public data class DayStats(
    var ms: Long = 0L,
    var plays: Int = 0,
)

/** One track's totals inside a bucket. */
@Serializable
data class TrackEntry(
    val id: String,
    val title: String = "",
    val artist: String = "",
    var album: String? = null,
    var albumId: String? = null,
    var artistId: String? = null,
    var art: String? = null,
    var ms: Long = 0L,
    var plays: Int = 0,
    var last: Long = 0L,
    /** Per-day breakdown for weekly queries. */
    var days: MutableMap<String, DayStats> = mutableMapOf(),
    /** Played as a podcast episode — see [Song.isPodcast]. */
    var podcast: Boolean = false,
) {
    /** Whether Replay should keep this off its charts and count only its minutes. */
    fun countsAsPodcast(): Boolean {
        if (podcast) return true
        if (album != null || albumId != null) return false
        return ms >= LONG_LISTEN_MS * plays.coerceAtLeast(1)
    }

    fun absorb(other: TrackEntry) {
        ms += other.ms
        plays += other.plays
        last = maxOf(last, other.last)
        podcast = podcast || other.podcast
        if (album == null) album = other.album
        if (albumId == null) albumId = other.albumId
        if (artistId == null) artistId = other.artistId
        if (art == null) art = other.art
        if (other.days.isNotEmpty()) {
            other.days.forEach { (dateKey, stats) ->
                days.computeIfAbsent(dateKey) { DayStats() }.also { existing ->
                    existing.ms += stats.ms
                    existing.plays += stats.plays
                }
            }
        }
    }

    /** Sum ms/plays for days that fall within [range]. */
    fun weekRange(range: Pair<LocalDate, LocalDate>): Pair<Long, Int> {
        var totalMs = 0L
        var totalPlays = 0
        if (days.isNotEmpty()) {
            for ((dateStr, stats) in days) {
                val date = runCatching { LocalDate.parse(dateStr) }.getOrNull() ?: continue
                if (date >= range.first && date <= range.second) {
                    totalMs += stats.ms
                    totalPlays += stats.plays
                }
            }
        } else {
            return ms to plays
        }
        return totalMs to totalPlays
    }
}

/** One artist's or album's totals. */
@Serializable
data class NameEntry(
    val name: String = "",
    val sub: String? = null,
    var art: String? = null,
    var id: String? = null,
    var ms: Long = 0L,
    var plays: Int = 0,
    val key: String? = null,
    /** Per-day breakdown for weekly queries. */
    var days: MutableMap<String, DayStats> = mutableMapOf(),
) {
    fun absorb(other: NameEntry) {
        ms += other.ms
        plays += other.plays
        if (art == null) art = other.art
        if (id == null) id = other.id
        if (other.days.isNotEmpty()) {
            other.days.forEach { (dateKey, stats) ->
                days.computeIfAbsent(dateKey) { DayStats() }.also { existing ->
                    existing.ms += stats.ms
                    existing.plays += stats.plays
                }
            }
        }
    }

    /** Sum ms/plays for days that fall within [range]. */
    fun weekRange(range: Pair<LocalDate, LocalDate>): Pair<Long, Int> {
        var totalMs = 0L
        var totalPlays = 0
        if (days.isNotEmpty()) {
            for ((dateStr, stats) in days) {
                val date = runCatching { LocalDate.parse(dateStr) }.getOrNull() ?: continue
                if (date >= range.first && date <= range.second) {
                    totalMs += stats.ms
                    totalPlays += stats.plays
                }
            }
        } else {
            return ms to plays
        }
        return totalMs to totalPlays
    }
}

/** One calendar month on disk. */
@Serializable
data class StoredBucket(
    val version: Int = 1,
    val month: String,
    val tracks: List<TrackEntry> = emptyList(),
    val artists: List<NameEntry> = emptyList(),
    val albums: List<NameEntry> = emptyList(),
    /** Milliseconds played per hour of the day, 0..23. */
    val hours: List<Long> = List(24) { 0L },
    /** Milliseconds played per day of the month. */
    val days: Map<Int, Long> = emptyMap(),
    /** Per-day sub-buckets for tracks. */
    val trackDays: Map<String, DayStats>? = null,
    /** Per-day sub-buckets for artists. */
    val artistDays: Map<String, DayStats>? = null,
    /** Per-day sub-buckets for albums. */
    val albumDays: Map<String, DayStats>? = null,
)

/** A row on one of the four charts. */
data class RankedEntry(
    val title: String,
    val subtitle: String?,
    val artworkUrl: String?,
    val browseId: String?,
    val ms: Long,
    val plays: Int,
)

/** A calendar year, for the Replay year story. */
data class ReplayYearData(
    val year: Int,
    val summary: ReplaySummary,
    /** Milliseconds listened per day, keyed `YYYY-MM-DD`. */
    val dayMs: Map<String, Long>,
    /** Each month's top song, oldest month first. */
    val monthTops: List<ReplayMonthTop>,
    /** The song played most on [ReplaySummary.busiestDay], when the months kept per-day counts. */
    val busiestDaySong: Song?,
)

/** One month's top song. */
data class ReplayMonthTop(val month: YearMonth, val song: RankedSong)

/** Average listening per play past which an unflagged, album-less track reads as a podcast. */
private const val LONG_LISTEN_MS = 20 * 60_000L

/** A song row, which keeps the whole [Song] so tapping it can play it. */
data class RankedSong(val song: Song, val ms: Long, val plays: Int)

/** Orders songs by time listened and times played together. */
internal fun <T> List<T>.rankedByTimeAndPlays(ms: (T) -> Long, plays: (T) -> Int): List<T> {
    if (isEmpty()) return this
    val topMs = maxOf(ms).coerceAtLeast(1L).toDouble()
    val topPlays = maxOf(plays).coerceAtLeast(1).toDouble()
    val score = { item: T -> ms(item) / topMs + plays(item) / topPlays }
    return sortedWith(
        compareByDescending(score).thenByDescending(ms).thenByDescending(plays),
    )
}
