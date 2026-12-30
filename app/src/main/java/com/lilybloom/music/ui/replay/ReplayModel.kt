package com.lilybloom.music.ui.replay

import android.content.Context
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import com.lilybloom.music.data.model.Song
import com.lilybloom.music.data.stats.ReplayPeriod
import com.lilybloom.music.data.stats.ReplaySummary
import com.lilybloom.music.R
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.util.Locale

/** One run of a card's headline, and whether it is the emphasised part. */
data class HeadlineRun(val text: String, val bold: Boolean)

private fun runs(vararg parts: Pair<String, Boolean>): List<HeadlineRun> =
    parts.map { HeadlineRun(it.first, it.second) }

/** The sentence at the top of [page]. */
fun ReplaySummary.storyHeadline(context: Context, page: ReplayStoryPage): List<HeadlineRun> = when (page) {
    ReplayStoryPage.INTRO -> introRuns(context)
    ReplayStoryPage.MINUTES -> runs(
        context.getString(R.string.replay_minutes_start) to false,
        " " to false,
        context.resources.getQuantityString(
            R.plurals.replay_minutes_unit,
            formatMinutes(totalMs).replace(",", "").toIntOrNull() ?: 0,
            formatMinutes(totalMs),
        ) to true,
        " " to false,
        context.getString(R.string.replay_minutes_end) to false,
    )
    ReplayStoryPage.SONGS -> runs(
        context.getString(R.string.replay_songs_start) to false,
        " " to false,
        context.replayCount(totalPlays, R.plurals.replay_song_count) to true,
        " " to false,
        (if (period == ReplayPeriod.THIS_WEEK) context.getString(R.string.replay_songs_end_week) else context.getString(R.string.replay_songs_end)) to false,
    )
    ReplayStoryPage.ARTISTS -> runs(
        (if (period == ReplayPeriod.THIS_WEEK) context.getString(R.string.replay_artist_start_week) else context.getString(R.string.replay_artist_start)) to false,
        " " to false,
        context.getString(R.string.replay_artist_focus) to true,
        " " to false,
        context.getString(R.string.replay_artist_end) to false,
    )
    ReplayStoryPage.ALBUMS -> runs(
        context.getString(R.string.replay_album_start) to false,
        " " to false,
        context.getString(R.string.replay_album_focus) to true,
        " " to false,
        context.getString(R.string.replay_album_end) to false,
    )
    ReplayStoryPage.GENRES -> runs(
        context.getString(R.string.replay_genre_start) to false,
        " " to false,
        context.getString(R.string.replay_genre_focus) to true,
        " " to false,
        context.getString(R.string.replay_genre_end) to false,
    )
    ReplayStoryPage.HABITS -> runs(
        context.getString(R.string.replay_habits_start) to false,
        " " to false,
        context.replayCount(distinctSongs, R.plurals.replay_song_count) to true,
        " " to false,
        context.getString(R.string.replay_habits_middle) to false,
        " " to false,
        context.replayCount(distinctArtists, R.plurals.replay_artist_count) to true,
        "." to false,
    )
    ReplayStoryPage.SUMMARY -> runs(
        context.getString(R.string.replay_summary_start) to false,
        " " to false,
        if (period == ReplayPeriod.THIS_WEEK) context.getString(R.string.replay_summary_end_week) to true else localizedLabel(context) to true,
        context.getString(R.string.replay_summary_end) to false,
    )
}

/**
 * The intro sentence with "Replay" said once. Some locales already
 * carry the word in the opening fragment ("Replay Anda sudah siap",
 * "Replay ของคุณ พร้อมแล้ว"); the emphasised run supplies it, so the
 * fragment's own copy is dropped rather than doubled.
 */
private fun introRuns(context: Context): List<HeadlineRun> {
    val start = context.getString(R.string.replay_intro_start)
    val end = context.getString(R.string.replay_intro_end)
    val word = Regex("""(?i)\breplay\b""")
    val startHasWord = word.containsMatchIn(start)
    val endHasWord = word.containsMatchIn(end)
    if (!startHasWord && !endHasWord) {
        return runs(start to false, " " to false, "Replay" to true, " " to false, end to false)
    }
    val cleanStart = if (startHasWord) {
        start.replace(word, " ").replace(Regex("""\s+"""), " ")
    } else {
        start
    }
    val cleanEnd = if (endHasWord) {
        end.replace(word, " ").replace(Regex("""\s+"""), " ")
    } else {
        end
    }
    return buildList {
        if (cleanStart.isNotBlank()) {
            add(HeadlineRun(cleanStart.trimEnd() + " ", bold = false))
        }
        add(HeadlineRun("Replay", bold = true))
        if (cleanEnd.isNotBlank()) {
            val suffix = cleanEnd.trimStart()
            add(HeadlineRun(if (suffix.firstOrNull()?.isLetterOrDigit() == true) " $suffix" else suffix, bold = false))
        }
    }
}

/** The song that soundtracks and captions [page], rotating through the top songs. */
fun ReplaySummary.storySong(page: ReplayStoryPage): Song? {
    if (songs.isEmpty()) return null
    val preferred = when (page) {
        ReplayStoryPage.ARTISTS -> artists.firstOrNull()?.title?.let { artist ->
            songs.firstOrNull { it.song.artist.equals(artist, ignoreCase = true) }?.song
        }
        ReplayStoryPage.ALBUMS -> albums.firstOrNull()?.title?.let { album ->
            songs.firstOrNull { it.song.albumName.equals(album, ignoreCase = true) }?.song
        }
        else -> null
    }
    return preferred ?: songs[page.ordinal % songs.size].song
}

fun ReplayPeriod.localizedChip(context: Context): String = when (this) {
    ReplayPeriod.THIS_WEEK -> context.getString(R.string.replay_this_week)
    ReplayPeriod.THIS_MONTH -> context.getString(R.string.this_month)
    ReplayPeriod.THIS_YEAR -> context.getString(R.string.this_year)
    ReplayPeriod.ALL_TIME -> context.getString(R.string.all_time)
}

/** The period picker's short name for each stretch — see `PeriodPicker`. */
fun ReplayPeriod.localizedTab(context: Context): String = when (this) {
    ReplayPeriod.THIS_WEEK -> context.getString(R.string.replay_period_weekly)
    ReplayPeriod.THIS_MONTH -> context.getString(R.string.replay_period_monthly)
    ReplayPeriod.THIS_YEAR -> context.getString(R.string.replay_period_yearly)
    ReplayPeriod.ALL_TIME -> context.getString(R.string.replay_period_lifetime)
}

fun ReplaySummary.localizedLabel(context: Context): String = when (period) {
    ReplayPeriod.THIS_WEEK -> context.getString(R.string.replay_this_week)
    ReplayPeriod.THIS_MONTH -> DateTimeFormatter.ofPattern("MMMM yyyy", Locale.getDefault())
        .format(LocalDate.now())
        .replaceFirstChar { it.titlecase(Locale.getDefault()) }
    ReplayPeriod.THIS_YEAR -> LocalDate.now().year.toString()
    ReplayPeriod.ALL_TIME -> context.getString(R.string.all_time)
}

/** Which cover a card is washed in. */
fun ReplaySummary.storyArtwork(page: ReplayStoryPage): String? {
    val pool = (
        songs.map { it.song.thumbnailUrl } +
            artists.map { it.artworkUrl } +
            albums.map { it.artworkUrl }
        ).filterNotNull().distinct()
    val pinned = when (page) {
        ReplayStoryPage.SONGS -> songs.firstOrNull()?.song?.thumbnailUrl
        ReplayStoryPage.ARTISTS -> artists.firstOrNull()?.artworkUrl
        ReplayStoryPage.ALBUMS -> albums.firstOrNull()?.artworkUrl
        else -> null
    }
    if (pinned != null) return pinned
    if (pool.isEmpty()) return null
    return pool[page.ordinal % pool.size]
}

/** How far a card's palette is turned around the colour wheel. */
fun storyHue(page: ReplayStoryPage): Float = when (page) {
    ReplayStoryPage.INTRO -> 0f
    ReplayStoryPage.MINUTES -> 40f
    ReplayStoryPage.SONGS -> 95f
    ReplayStoryPage.ARTISTS -> 145f
    ReplayStoryPage.ALBUMS -> 195f
    ReplayStoryPage.GENRES -> 240f
    ReplayStoryPage.HABITS -> 285f
    ReplayStoryPage.SUMMARY -> 325f
}

/** Which page of the story view something opens onto. */
enum class ReplayStoryPage {
    INTRO, MINUTES, ARTISTS, SONGS, ALBUMS, GENRES, HABITS, SUMMARY;

    companion object {
        val ordered: List<ReplayStoryPage> = entries
    }
}

/** Listening time, in the largest unit that still says something. */
fun formatListening(context: Context, ms: Long): String {
    val minutes = ms / 60_000
    return when {
        minutes < 60 -> context.getString(R.string.minutes_short, minutes)
        minutes < 1_440 -> context.getString(R.string.hours_minutes_short, minutes / 60, minutes % 60)
        else -> context.getString(R.string.minutes_grouped_short, grouped(minutes))
    }
}

/** The headline figure on the minutes card: always minutes, always grouped. */
fun formatMinutes(ms: Long): String = grouped(ms / 60_000)

fun grouped(value: Long): String = String.format(Locale.US, "%,d", value)

/** "3 pm", "midnight" — an hour of the day said the way anyone would say it. */
fun formatHour(context: Context, hour: Int): String = when (hour) {
    0 -> context.getString(R.string.midnight)
    12 -> context.getString(R.string.midday)
    in 1..11 -> context.getString(R.string.hour_am, hour)
    else -> context.getString(R.string.hour_pm, hour - 12)
}

/** `2026-08-14` as "14 August". */
fun formatDay(context: Context, iso: String): String = runCatching {
    LocalDate.parse(iso).format(
        DateTimeFormatter.ofPattern("d MMMM", context.resources.configuration.locales[0]),
    )
}.getOrDefault(iso)

fun Context.replayCount(count: Int, plural: Int): String =
    resources.getQuantityString(plural, count, grouped(count.toLong()))

/** One line of one chart, with the four categories flattened onto a common shape. */
data class ReplayRow(
    val key: String,
    val rank: Int,
    val title: String,
    val subtitle: String?,
    val artworkUrl: String?,
    val ms: Long,
    val plays: Int,
)

fun ReplaySummary.songRows(limit: Int): List<ReplayRow> {
    fun identity(title: String, artist: String): String {
        val cleanTitle = title.lowercase(Locale.ROOT)
            .replace(Regex("\\b(official|music|video|audio|lyric|visualizer|mv)\\b"), " ")
            .replace(Regex("[^\\p{L}\\p{N}]+"), " ")
            .trim()
        val cleanArtist = artist.lowercase(Locale.ROOT)
            .replace(Regex("[^\\p{L}\\p{N}]+"), " ")
            .trim()
        return "$cleanTitle|$cleanArtist"
    }
    return songs
        .groupBy { identity(it.song.title, it.song.artist) }
        .values
        .map { entries ->
            val first = entries.first()
            first.copy(
                ms = entries.sumOf { it.ms },
                plays = entries.sumOf { it.plays },
            )
        }
        .sortedByDescending { it.ms }
        .take(limit)
        .mapIndexed { index, entry ->
            ReplayRow(
                key = entry.song.videoId,
                rank = index + 1,
                title = entry.song.title,
                subtitle = entry.song.artist.takeIf { it.isNotBlank() },
                artworkUrl = entry.song.thumbnailUrl,
                ms = entry.ms,
                plays = entry.plays,
            )
        }
}

fun ReplaySummary.artistRows(limit: Int): List<ReplayRow> =
    artists.take(limit).mapIndexed { index, entry ->
        ReplayRow(
            key = entry.title,
            rank = index + 1,
            title = entry.title,
            subtitle = null,
            artworkUrl = entry.artworkUrl,
            ms = entry.ms,
            plays = entry.plays,
        )
    }

fun ReplaySummary.albumRows(limit: Int): List<ReplayRow> =
    albums.take(limit).mapIndexed { index, entry ->
        ReplayRow(
            key = entry.title + "|" + entry.subtitle.orEmpty(),
            rank = index + 1,
            title = entry.title,
            subtitle = entry.subtitle,
            artworkUrl = entry.artworkUrl,
            ms = entry.ms,
            plays = entry.plays,
        )
    }

/** Genres, with the artwork deliberately dropped. */
fun ReplaySummary.genreRows(limit: Int): List<ReplayRow> =
    genres.filter { it.title.isNotBlank() }
        .distinctBy { it.title.lowercase(Locale.ROOT) }
        .take(limit.coerceAtLeast(0))
        .mapIndexed { index, entry ->
            ReplayRow(
                key = entry.title,
                rank = index + 1,
                title = entry.title,
                subtitle = null,
                artworkUrl = null,
                ms = entry.ms,
                plays = entry.plays,
            )
        }

/** One of the Replay headline cards shown on Library and inside Replay. */
data class ReplayHeroCard(
    val label: String,
    val value: String,
    val detail: String?,
    val artworkUrl: String?,
    val page: ReplayStoryPage,
)

/** The four headline facts, in their Library navigation order: overview, songs. */
fun ReplaySummary.cards(context: Context): List<ReplayHeroCard> = buildList {
    add(
        ReplayHeroCard(
            label = context.getString(R.string.minutes_listened),
            value = formatMinutes(totalMs),
            detail = "${context.replayCount(totalPlays, R.plurals.replay_play_count)} · " +
                localizedLabel(context),
            artworkUrl = songs.firstOrNull()?.song?.thumbnailUrl,
            page = ReplayStoryPage.MINUTES,
        ),
    )
    songs.firstOrNull()?.let {
        add(
            ReplayHeroCard(
                label = context.getString(R.string.top_song),
                value = it.song.title,
                detail = "${it.song.artist} · ${context.replayCount(it.plays, R.plurals.replay_play_count)}",
                artworkUrl = it.song.thumbnailUrl,
                page = ReplayStoryPage.SONGS,
            ),
        )
    }
    artists.firstOrNull()?.let {
        add(
            ReplayHeroCard(
                label = context.getString(R.string.top_artist),
                value = it.title,
                detail = "${formatListening(context, it.ms)} · " +
                    context.replayCount(it.plays, R.plurals.replay_play_count),
                artworkUrl = it.artworkUrl,
                page = ReplayStoryPage.ARTISTS,
            ),
        )
    }
    albums.firstOrNull()?.let {
        add(
            ReplayHeroCard(
                label = context.getString(R.string.top_album),
                value = it.title,
                detail = listOfNotNull(it.subtitle, formatListening(context, it.ms)).joinToString(" · "),
                artworkUrl = it.artworkUrl,
                page = ReplayStoryPage.ALBUMS,
            ),
        )
    }
}
