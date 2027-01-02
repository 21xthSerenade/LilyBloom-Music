package com.lilybloom.music.ui.replay

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.IosShare
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.graphics.ColorUtils
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import coil3.compose.AsyncImage
import com.lilybloom.music.R
import com.lilybloom.music.data.model.CARD_ART_PX
import com.lilybloom.music.data.model.HEADER_ART_PX
import com.lilybloom.music.data.model.ROW_ART_PX
import com.lilybloom.music.data.model.artworkAt
import com.lilybloom.music.data.settings.AppSettings
import com.lilybloom.music.data.stats.ReplaySummary
import com.lilybloom.music.ui.player.MeshPalette
import com.lilybloom.music.ui.icons.SfIcons

@Composable
internal fun StoryPage(
    page: ReplayStoryPage,
    summary: ReplaySummary,
    accent: Color,
    reduceMotion: Boolean,
    onShare: (ReplayStoryPage) -> Unit,
) {
    Column(
        Modifier
            .fillMaxSize()
            .statusBarsPadding()
            .navigationBarsPadding()
            .padding(horizontal = 20.dp)
            .padding(top = CHROME_HEIGHT, bottom = 18.dp),
    ) {
        Box(Modifier.weight(1f).fillMaxWidth()) {
            Column(Modifier.fillMaxSize()) {
                val headline = summary.storyHeadline(LocalContext.current, page)
                when (page) {
                    ReplayStoryPage.INTRO -> Intro(summary, headline, accent, reduceMotion)
                    ReplayStoryPage.MINUTES -> Minutes(summary, headline, accent, reduceMotion)
                    ReplayStoryPage.SONGS ->
                        Leaderboard(page, headline, summary.songRows(STORY_ROWS), circular = false, accent, reduceMotion)
                    ReplayStoryPage.ARTISTS ->
                        Leaderboard(page, headline, summary.artistRows(STORY_ROWS), circular = true, accent, reduceMotion)
                    ReplayStoryPage.ALBUMS ->
                        Leaderboard(page, headline, summary.albumRows(STORY_ROWS), circular = false, accent, reduceMotion)
                    ReplayStoryPage.GENRES -> Genres(summary, headline, accent, reduceMotion)
                    ReplayStoryPage.HABITS -> Habits(summary, headline, accent, reduceMotion)
                    ReplayStoryPage.SUMMARY -> Recap(summary, headline, accent, reduceMotion)
                }
            }
        }
        Row(
            Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(12.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            summary.storySong(page)?.let { song ->
                Row(
                    Modifier.weight(1f),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Cover(
                        url = song.thumbnailUrl,
                        fallbackText = song.title,
                        size = 42.dp,
                        shape = RoundedCornerShape(12.dp),
                        px = ROW_ART_PX,
                        reduceMotion = reduceMotion,
                        phaseOffsetMillis = page.ordinal * 610,
                    )
                    Spacer(Modifier.width(10.dp))
                    Column(Modifier.weight(1f)) {
                        Text(
                            text = song.title,
                            style = MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.W800,
                            color = Color.White,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                        Text(
                            text = song.artist,
                            style = MaterialTheme.typography.bodySmall,
                            color = Color.White.copy(alpha = 0.68f),
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                }
            } ?: Spacer(Modifier.weight(1f))
            Box(
                Modifier
                    .size(46.dp)
                    .storyFloat(page.ordinal + 91, reduceMotion, amount = 3.dp, periodMillis = 3_800)
                    .clip(CircleShape)
                    .background(Color.White.copy(alpha = 0.18f))
                    .border(1.dp, Color.White.copy(alpha = 0.26f), CircleShape)
                    .clickable { onShare(page) },
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    imageVector = Icons.Rounded.IosShare,
                    contentDescription = stringResource(R.string.share_my_replay),
                    tint = Color.White,
                    modifier = Modifier.size(20.dp),
                )
            }
        }
    }
}

/** The sentence at the top of every card, with its supporting icon. */
@Composable
private fun Headline(page: ReplayStoryPage, parts: List<HeadlineRun>) {
    StoryKicker(
        page.ordinal,
        stringResource(
            when (page) {
                ReplayStoryPage.INTRO -> R.string.replay
                ReplayStoryPage.MINUTES -> R.string.minutes
                ReplayStoryPage.ARTISTS -> R.string.artists
                ReplayStoryPage.SONGS -> R.string.songs
                ReplayStoryPage.ALBUMS -> R.string.albums
                ReplayStoryPage.GENRES -> R.string.top_genres
                ReplayStoryPage.HABITS -> R.string.replay_habits
                ReplayStoryPage.SUMMARY -> R.string.replay_summary
            },
        ),
    )
    Spacer(Modifier.height(10.dp))
    val headlineLength = parts.sumOf { it.text.length }
    val headlineSize = when {
        headlineLength > 86 -> 24.sp
        headlineLength > 64 -> 27.sp
        headlineLength > 46 -> 30.sp
        else -> 32.sp
    }
    Text(
        text = buildAnnotatedString {
            parts.forEach { run ->
                withStyle(
                    SpanStyle(
                        fontWeight = if (run.bold) FontWeight.W900 else FontWeight.W600,
                        color = if (run.bold) Color.White else Color.White.copy(alpha = 0.66f),
                    ),
                ) { append(run.text) }
            }
        },
        style = MaterialTheme.typography.displayLarge,
        fontSize = headlineSize,
        lineHeight = headlineSize * 1.16f,
        softWrap = true,
        modifier = Modifier.fillMaxWidth(),
    )
}

@Composable
private fun ColumnScope.Intro(
    summary: ReplaySummary,
    headline: List<HeadlineRun>,
    accent: Color,
    reduceMotion: Boolean,
) {
    Headline(ReplayStoryPage.INTRO, headline)
    Spacer(Modifier.weight(1f))
    Box {
        ArtworkCollage(summary, accent, reduceMotion)
        StorySticker(
            text = LocalContext.current.resources.getQuantityString(
                R.plurals.replay_minutes_unit,
                summary.minutes.toInt().coerceAtLeast(0),
                formatMinutes(summary.totalMs),
            ).uppercase(),
            icon = SfIcons.PlayCircle,
            rotation = -5f,
            reduceMotion = reduceMotion,
            seed = 11,
            modifier = Modifier.align(Alignment.BottomStart).offset(x = 4.dp, y = (-8).dp),
        )
        StorySticker(
            text = summary.localizedLabel(LocalContext.current).uppercase(),
            lily = true,
            rotation = 6f,
            reduceMotion = reduceMotion,
            seed = 17,
            modifier = Modifier.align(Alignment.TopEnd).offset(x = (-4).dp, y = 4.dp),
        )
    }
    Spacer(Modifier.weight(1f))
    Row(horizontalArrangement = Arrangement.spacedBy(7.dp)) {
        StoryChip(LocalContext.current.replayCount(summary.totalPlays, R.plurals.replay_play_count), SfIcons.Play, reduceMotion = reduceMotion, seed = 21)
        summary.peakHour?.let {
            StoryChip(formatHour(LocalContext.current, it), SfIcons.SleepTimer, reduceMotion = reduceMotion, seed = 23)
        }
    }
    Spacer(Modifier.height(12.dp))
    Text(
        text = stringResource(R.string.replay_private_counting),
        style = MaterialTheme.typography.bodyMedium,
        color = Color.White.copy(alpha = 0.58f),
    )
}

@Composable
private fun ColumnScope.Minutes(
    summary: ReplaySummary,
    headline: List<HeadlineRun>,
    accent: Color,
    reduceMotion: Boolean,
) {
    val context = LocalContext.current
    Headline(ReplayStoryPage.MINUTES, headline)
    Spacer(Modifier.height(18.dp))
    StoryGlassPanel(reduceMotion = reduceMotion, modifier = Modifier.fillMaxWidth()) {
        Column {
            StoryWaveform(accent, reduceMotion, Modifier.fillMaxWidth())
            Spacer(Modifier.height(8.dp))
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                Text("00.00", color = Color.White.copy(alpha = 0.62f), style = MaterialTheme.typography.labelMedium)
                summary.peakHour?.let {
                    Text(
                        formatHour(context, it),
                        color = Color.White,
                        style = MaterialTheme.typography.labelMedium,
                        fontWeight = FontWeight.W800,
                    )
                }
                Text("24.00", color = Color.White.copy(alpha = 0.62f), style = MaterialTheme.typography.labelMedium)
            }
        }
    }
    Spacer(Modifier.weight(1f))
    Box {
        ArtworkCollage(summary, accent, reduceMotion)
        StorySticker(
            text = formatListening(context, summary.totalMs).uppercase(),
            icon = SfIcons.GraphicEq,
            rotation = 5f,
            reduceMotion = reduceMotion,
            seed = 29,
            modifier = Modifier.align(Alignment.TopEnd).offset(x = (-8).dp, y = 8.dp),
        )
    }
    Spacer(Modifier.weight(1f))
    Row(horizontalArrangement = Arrangement.spacedBy(7.dp)) {
        StoryChip(context.replayCount(summary.totalPlays, R.plurals.replay_play_count), SfIcons.Play, reduceMotion = reduceMotion, seed = 31)
        summary.songs.firstOrNull()?.let {
            StoryChip("${it.plays}× ${it.song.title}", lily = true, reduceMotion = reduceMotion, seed = 37)
        }
    }
    Spacer(Modifier.height(12.dp))
    Text(
        text = buildString {
            if (summary.hours >= 1) {
                append(context.getString(R.string.replay_hours_across, grouped(summary.hours)))
                append(", ")
            } else {
                append(context.getString(R.string.replay_across))
                append(" ")
            }
            append(context.resources.getQuantityString(
                R.plurals.replay_play_count,
                summary.totalPlays,
                grouped(summary.totalPlays.toLong()),
            ))
            if (summary.peakHour != null) {
                append(", mostly around ")
                append(formatHour(context, summary.peakHour!!))
                append(".")
            } else {
                append(".")
            }
        },
        style = MaterialTheme.typography.bodyLarge,
        color = Color.White.copy(alpha = 0.68f),
    )
}

/** A number one with its runners-up in a laminated glass panel. */
@Composable
private fun ColumnScope.Leaderboard(
    page: ReplayStoryPage,
    headline: List<HeadlineRun>,
    rows: List<ReplayRow>,
    circular: Boolean,
    accent: Color,
    reduceMotion: Boolean,
) {
    val context = LocalContext.current
    val lead = rows.firstOrNull() ?: return
    val shape = if (circular) CircleShape else RoundedCornerShape(22.dp)
    Headline(page, headline)
    Spacer(Modifier.height(18.dp))
    Box(Modifier.fillMaxWidth()) {
        StoryVinyl(
            accent = accent,
            reduceMotion = reduceMotion,
            modifier = Modifier
                .align(Alignment.CenterEnd)
                .offset(x = 54.dp)
                .size(190.dp),
        )
        Row(verticalAlignment = Alignment.CenterVertically) {
            Cover(
                lead.artworkUrl,
                lead.title,
                148.dp,
                shape,
                HEADER_ART_PX,
                elevated = true,
                reduceMotion = reduceMotion,
                phaseOffsetMillis = page.ordinal * 430,
                modifier = Modifier
                    .storyFloat(page.ordinal + 41, reduceMotion, amount = 6.dp)
                    .rotate(if (circular) 0f else -3f),
            )
            Spacer(Modifier.width(16.dp))
            Column(Modifier.weight(1f)) {
                Text(
                    text = lead.title,
                    style = MaterialTheme.typography.headlineMedium,
                    fontSize = 27.sp,
                    lineHeight = 30.sp,
                    fontWeight = FontWeight.W900,
                    color = Color.White,
                    maxLines = 3,
                    overflow = TextOverflow.Ellipsis,
                )
                lead.subtitle?.let {
                    Text(
                        text = it,
                        style = MaterialTheme.typography.bodyLarge,
                        color = Color.White.copy(alpha = 0.74f),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
                Spacer(Modifier.height(8.dp))
                StoryChip(
                    text = "${formatListening(context, lead.ms)} · ${lead.plays}×",
                    icon = SfIcons.Play,
                    reduceMotion = reduceMotion,
                    seed = page.ordinal + 43,
                )
            }
        }
        StorySticker(
            text = "#1",
            icon = SfIcons.Star,
            rotation = -5f,
            reduceMotion = reduceMotion,
            seed = page.ordinal + 47,
            modifier = Modifier.align(Alignment.BottomStart).offset(x = 8.dp, y = 10.dp),
        )
    }
    Spacer(Modifier.weight(1f))
    if (rows.size > 1) {
        StoryGlassPanel(reduceMotion = reduceMotion, modifier = Modifier.fillMaxWidth()) {
            Column {
                rows.drop(1).forEach { row ->
                    Row(
                        Modifier.fillMaxWidth().padding(vertical = 6.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        RankBadge(row.rank, accent)
                        Cover(
                            row.artworkUrl,
                            row.title,
                            40.dp,
                            if (circular) CircleShape else RoundedCornerShape(12.dp),
                            ROW_ART_PX,
                            reduceMotion = reduceMotion,
                            phaseOffsetMillis = row.rank * 520,
                        )
                        Spacer(Modifier.width(12.dp))
                        Column(Modifier.weight(1f)) {
                            Text(
                                text = row.title,
                                style = MaterialTheme.typography.bodyLarge,
                                fontWeight = FontWeight.W700,
                                color = Color.White.copy(alpha = 0.94f),
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                            row.subtitle?.let {
                                Text(
                                    text = it,
                                    style = MaterialTheme.typography.bodySmall,
                                    color = Color.White.copy(alpha = 0.58f),
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                            }
                        }
                        Text(
                            text = formatListening(context, row.ms),
                            style = MaterialTheme.typography.labelMedium,
                            color = Color.White.copy(alpha = 0.58f),
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun ColumnScope.Genres(
    summary: ReplaySummary,
    headline: List<HeadlineRun>,
    accent: Color,
    reduceMotion: Boolean,
) {
    val context = LocalContext.current
    val rows = summary.genreRows(STORY_ROWS)
    val lead = rows.firstOrNull() ?: return
    val maxMs = rows.maxOfOrNull { it.ms }?.coerceAtLeast(1L) ?: 1L
    Headline(ReplayStoryPage.GENRES, headline)
    Spacer(Modifier.height(14.dp))
    Row(horizontalArrangement = Arrangement.spacedBy(7.dp)) {
        StoryChip(
            text = "${((lead.ms * 100) / maxOf(summary.totalMs, 1L)).coerceIn(0, 100)}%",
            icon = SfIcons.GraphicEq,
            reduceMotion = reduceMotion,
            seed = 53,
        )
        StoryChip("${rows.size} · ${stringResource(R.string.top_genres)}", lily = true, reduceMotion = reduceMotion, seed = 59)
    }
    Spacer(Modifier.weight(1f))
    Text(
        text = lead.title,
        style = MaterialTheme.typography.displayLarge,
        fontSize = 62.sp,
        lineHeight = 64.sp,
        fontWeight = FontWeight.W900,
        color = Color.White,
        maxLines = 2,
        overflow = TextOverflow.Ellipsis,
        modifier = Modifier.storyFloat(61, reduceMotion, amount = 4.dp),
    )
    Text(
        text = formatListening(context, lead.ms),
        style = MaterialTheme.typography.titleMedium,
        color = accent,
        fontWeight = FontWeight.W800,
    )
    Spacer(Modifier.height(22.dp))
    StoryGlassPanel(reduceMotion = reduceMotion, modifier = Modifier.fillMaxWidth()) {
        Column {
            rows.forEach { row ->
                Row(
                    Modifier.fillMaxWidth().padding(vertical = 5.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    RankBadge(row.rank, accent)
                    Text(
                        text = row.title,
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.W700,
                        color = Color.White.copy(alpha = 0.9f),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.width(92.dp),
                    )
                    Box(
                        Modifier
                            .weight(1f)
                            .height(9.dp)
                            .clip(CircleShape)
                            .background(Color.White.copy(alpha = 0.14f)),
                    ) {
                        Box(
                            Modifier
                                .fillMaxWidth((row.ms.toFloat() / maxMs).coerceIn(0.04f, 1f))
                                .height(9.dp)
                                .clip(CircleShape)
                                .background(accent),
                        )
                    }
                    Spacer(Modifier.width(10.dp))
                    Text(
                        text = formatListening(context, row.ms),
                        style = MaterialTheme.typography.labelMedium,
                        color = Color.White.copy(alpha = 0.55f),
                    )
                }
            }
        }
    }
    Spacer(Modifier.height(8.dp))
}

@Composable
private fun ColumnScope.Habits(
    summary: ReplaySummary,
    headline: List<HeadlineRun>,
    accent: Color,
    reduceMotion: Boolean,
) {
    val context = LocalContext.current
    Headline(ReplayStoryPage.HABITS, headline)
    Spacer(Modifier.height(18.dp))
    StoryGlassPanel(reduceMotion = reduceMotion, modifier = Modifier.fillMaxWidth()) {
        Column {
            StoryWaveform(accent, reduceMotion, Modifier.fillMaxWidth())
            Spacer(Modifier.height(8.dp))
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                Text(formatHour(context, 0), color = Color.White.copy(alpha = 0.58f), style = MaterialTheme.typography.labelMedium)
                summary.peakHour?.let {
                    Text(
                        formatHour(context, it),
                        color = Color.White,
                        style = MaterialTheme.typography.labelMedium,
                        fontWeight = FontWeight.W900,
                    )
                }
                Text(formatHour(context, 12), color = Color.White.copy(alpha = 0.58f), style = MaterialTheme.typography.labelMedium)
            }
        }
    }
    Spacer(Modifier.weight(1f))
    val stats = buildList {
        summary.peakHour?.let {
            add(Triple(formatHour(context, it), stringResource(R.string.when_you_listen_the_most), SfIcons.SleepTimer))
        }
        add(Triple(grouped(summary.totalPlays.toLong()), stringResource(R.string.play), SfIcons.Play))
        add(Triple(formatListening(context, summary.totalMs), stringResource(R.string.minutes_listened), SfIcons.GraphicEq))
        summary.songs.firstOrNull()?.let {
            add(Triple("${it.plays}×", it.song.title, SfIcons.Star))
        }
        if (summary.distinctAlbums > 0) {
            add(Triple(grouped(summary.distinctAlbums.toLong()), stringResource(R.string.different_albums), SfIcons.Album))
        }
        summary.busiestDay?.let {
            add(
                Triple(
                    formatDay(context, it),
                    stringResource(R.string.your_biggest_day, formatListening(context, summary.busiestDayMs)),
                    SfIcons.Clock,
                ),
            )
        }
    }.take(4)
    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        stats.chunked(2).forEachIndexed { rowIndex, rowStats ->
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp), modifier = Modifier.fillMaxWidth()) {
                rowStats.forEachIndexed { index, stat ->
                    StoryGlassPanel(
                        reduceMotion = reduceMotion,
                        phaseOffsetMillis = 700 + (rowIndex * 2 + index) * 620,
                        modifier = Modifier.weight(1f),
                    ) {
                        Column {
                            Icon(stat.third, contentDescription = null, tint = accent, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.height(8.dp))
                            Text(
                                stat.first,
                                style = MaterialTheme.typography.headlineSmall,
                                fontWeight = FontWeight.W900,
                                color = Color.White,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                            Text(
                                stat.second,
                                style = MaterialTheme.typography.bodySmall,
                                color = Color.White.copy(alpha = 0.62f),
                                maxLines = 2,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                    }
                }
                if (rowStats.size == 1) Spacer(Modifier.weight(1f))
            }
        }
    }
    Spacer(Modifier.height(8.dp))
}

@Composable
private fun ColumnScope.Recap(
    summary: ReplaySummary,
    headline: List<HeadlineRun>,
    accent: Color,
    reduceMotion: Boolean,
) {
    Headline(ReplayStoryPage.SUMMARY, headline)
    Spacer(Modifier.height(18.dp))
    Box {
        ArtworkCollage(summary, accent, reduceMotion, compact = true)
        StorySticker(
            text = summary.localizedLabel(LocalContext.current).uppercase(),
            lily = true,
            rotation = 6f,
            reduceMotion = reduceMotion,
            seed = 67,
            modifier = Modifier.align(Alignment.TopEnd).offset(x = (-4).dp, y = 4.dp),
        )
    }
    Spacer(Modifier.height(18.dp))
    StoryGlassPanel(reduceMotion = reduceMotion, modifier = Modifier.fillMaxWidth()) {
        Column {
            RecapLine(stringResource(R.string.minutes), formatMinutes(summary.totalMs), accent)
            summary.songs.firstOrNull()?.let { RecapLine(stringResource(R.string.top_song), it.song.title, accent) }
            summary.artists.firstOrNull()?.let { RecapLine(stringResource(R.string.top_artist), it.title, accent) }
            summary.albums.firstOrNull()?.let { RecapLine(stringResource(R.string.top_album), it.title, accent) }
            summary.genres.firstOrNull()?.let { RecapLine(stringResource(R.string.top_genre), it.title, accent) }
        }
    }
    Spacer(Modifier.weight(1f))
    Text(
        text = stringResource(R.string.tap_share_for_picture),
        style = MaterialTheme.typography.bodyLarge,
        color = Color.White.copy(alpha = 0.62f),
    )
}

@Composable
private fun RecapLine(label: String, value: String, accent: Color) {
    Row(
        Modifier.fillMaxWidth().padding(vertical = 9.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(
            Modifier
                .size(8.dp)
                .clip(CircleShape)
                .background(accent),
        )
        Spacer(Modifier.width(10.dp))
        Text(
            text = label,
            style = MaterialTheme.typography.bodyMedium,
            color = Color.White.copy(alpha = 0.58f),
            modifier = Modifier.width(92.dp),
        )
        Text(
            text = value,
            style = MaterialTheme.typography.titleMedium,
            fontWeight = FontWeight.W800,
            color = Color.White,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f),
        )
    }
}

@Composable
internal fun Cover(
    url: String?,
    fallbackText: String,
    size: Dp,
    shape: Shape,
    px: Int,
    modifier: Modifier = Modifier,
    elevated: Boolean = false,
    laminated: Boolean = true,
    reduceMotion: Boolean? = null,
    phaseOffsetMillis: Int = 0,
) {
    val settingReduceMotion by AppSettings.reduceAnimation.collectAsStateWithLifecycle()
    val effectiveReduceMotion = reduceMotion ?: settingReduceMotion
    val base = modifier
        .size(size)
        .let { if (elevated) it.shadow(18.dp, shape, clip = false) else it }
        .clip(shape)
    Box(base) {
        when {
            url != null -> AsyncImage(
                model = url.artworkAt(px),
                contentDescription = null,
                contentScale = ContentScale.Crop,
                modifier = Modifier.fillMaxSize(),
            )
            fallbackText.isNotBlank() -> InitialTile(fallbackText, size, shape)
            else -> Box(Modifier.fillMaxSize().background(Color.White.copy(alpha = 0.10f)))
        }
        if (laminated) {
            LaminatedStoryOverlay(
                cornerRadius = if (shape == CircleShape) size / 2 else 18.dp,
                reduceMotion = effectiveReduceMotion,
                phaseOffsetMillis = phaseOffsetMillis,
                modifier = Modifier.fillMaxSize(),
            )
        }
    }
}

/** The scatter of covers and faces the opening cards are built around. */
@Composable
private fun ArtworkCollage(
    summary: ReplaySummary,
    accent: Color,
    reduceMotion: Boolean,
    modifier: Modifier = Modifier,
    compact: Boolean = false,
) {
    val covers = remember(summary) {
        summary.songs.mapNotNull { it.song.thumbnailUrl }.distinct().take(3)
    }
    val faces = remember(summary) {
        summary.artists.mapNotNull { it.artworkUrl }.distinct()
            .filterNot { it in covers }
            .take(3)
    }
    if (covers.isEmpty() && faces.isEmpty()) return

    BoxWithConstraints(modifier.fillMaxWidth().height(if (compact) 190.dp else 300.dp)) {
        val w = maxWidth
        val h = maxHeight
        val squares = listOf(
            Triple(0.26f to 0.34f, 168.dp, -3f),
            Triple(0.05f to 0.10f, 88.dp, -9f),
            Triple(0.62f to 0.04f, 72.dp, 7f),
        )
        val circles = listOf(
            Triple(0.02f to 0.62f, 62.dp, 0f),
            Triple(0.70f to 0.34f, 76.dp, 0f),
            Triple(0.44f to 0.78f, 66.dp, 0f),
        )
        StoryVinyl(
            accent = accent,
            reduceMotion = reduceMotion,
            modifier = Modifier
                .offset(x = w * 0.58f, y = h * 0.08f)
                .size(if (compact) 150.dp else 210.dp),
        )
        covers.forEachIndexed { index, url ->
            val (position, size, angle) = squares[index]
            Cover(
                url = url,
                fallbackText = "",
                size = size,
                shape = RoundedCornerShape(22.dp),
                px = CARD_ART_PX,
                modifier = Modifier
                    .offset(x = w * position.first, y = h * position.second)
                    .storyFloat(index + 73, reduceMotion, amount = 6.dp, periodMillis = 5_600)
                    .rotate(angle),
                elevated = true,
                reduceMotion = reduceMotion,
                phaseOffsetMillis = index * 760,
            )
        }
        faces.forEachIndexed { index, url ->
            val (position, size, _) = circles[index]
            Cover(
                url = url,
                fallbackText = "",
                size = size,
                shape = CircleShape,
                px = CARD_ART_PX,
                modifier = Modifier
                    .offset(x = w * position.first, y = h * position.second)
                    .storyFloat(index + 83, reduceMotion, amount = 5.dp, periodMillis = 5_100),
                elevated = true,
                reduceMotion = reduceMotion,
                phaseOffsetMillis = 900 + index * 680,
            )
        }
    }
}

/** [this] with every colour turned [degrees] around the wheel, tone untouched. */
internal fun MeshPalette.rotated(degrees: Float): MeshPalette {
    if (degrees == 0f) return this
    return MeshPalette(
        colors.map { color ->
            val hsl = FloatArray(3)
            ColorUtils.colorToHSL(color.toArgb(), hsl)
            hsl[0] = (hsl[0] + degrees) % 360f
            Color(ColorUtils.HSLToColor(hsl))
        },
    )
}

/** How much room [StoryChrome] takes above a card's content. */
internal val CHROME_HEIGHT = 96.dp

/** How far down a chart a card goes. */
private const val STORY_ROWS = 5

/** The shape of a story card, everywhere. */
internal const val STORY_ASPECT = 9f / 16f

/** How long a card holds before moving on, unless a finger is on the screen. */
internal const val PAGE_MILLIS = 14_000f

/** The share of the width that means "back" — the left edge, as everywhere else. */
internal const val BACK_ZONE = 0.32f
