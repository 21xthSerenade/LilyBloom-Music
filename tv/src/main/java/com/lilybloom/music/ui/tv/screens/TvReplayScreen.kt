package com.lilybloom.music.ui.tv.screens

import android.view.KeyEvent
import androidx.compose.foundation.background
import androidx.compose.foundation.focusable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.onKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.lilybloom.music.data.stats.ReplayPeriod
import com.lilybloom.music.ui.replay.ReplayRow
import com.lilybloom.music.ui.replay.ReplayStoryPage
import com.lilybloom.music.ui.replay.albumRows
import com.lilybloom.music.ui.replay.artistRows
import com.lilybloom.music.ui.replay.cards
import com.lilybloom.music.ui.replay.formatDay
import com.lilybloom.music.ui.replay.formatHour
import com.lilybloom.music.ui.replay.formatListening
import com.lilybloom.music.ui.replay.formatMinutes
import com.lilybloom.music.ui.replay.genreRows
import com.lilybloom.music.ui.replay.grouped
import com.lilybloom.music.ui.replay.localizedChip
import com.lilybloom.music.ui.replay.localizedLabel
import com.lilybloom.music.ui.replay.rememberReplayState
import com.lilybloom.music.ui.replay.songRows
import com.lilybloom.music.ui.replay.storyArtwork
import com.lilybloom.music.ui.replay.storyHeadline
import com.lilybloom.music.ui.tv.components.TvArtwork
import com.lilybloom.music.ui.tv.components.TvButton
import com.lilybloom.music.ui.tv.components.TvChromePinned
import com.lilybloom.music.ui.tv.theme.TvGlass
import com.lilybloom.music.ui.tv.theme.TvType

/**
 * Replay as a story on the big screen: the same pages the phone shows,
 * stepped with left and right on the remote (or the buttons).
 */
@Composable
fun TvReplayScreen(
    modifier: Modifier = Modifier,
) {
    TvChromePinned()
    val context = LocalContext.current
    val (replay, setPeriod) = rememberReplayState(active = true, pageOpen = true)
    val summary = replay.summary
    var pageIndex by remember { mutableIntStateOf(0) }
    val pages = ReplayStoryPage.ordered
    val page = pages[pageIndex.coerceIn(0, pages.lastIndex)]
    val stageFocus = remember { FocusRequester() }

    LaunchedEffect(replay.period) { pageIndex = 0 }

    Column(
        modifier = modifier
            .fillMaxSize()
            .padding(start = 48.dp, end = 48.dp, top = 86.dp, bottom = 28.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = "Replay",
                    style = TvType.LargeTitle,
                    color = TvGlass.TextPrimary,
                )
                Text(
                    text = summary?.localizedLabel(context)
                        ?: "Your listening, told back to you.",
                    style = TvType.Callout,
                    color = TvGlass.TextSecondary,
                )
            }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                ReplayPeriod.entries.forEach { period ->
                    TvButton(
                        text = period.localizedChip(context),
                        isPrimary = replay.period == period,
                        onClick = { setPeriod(period) },
                    )
                }
            }
        }
        Spacer(modifier = Modifier.height(18.dp))

        when {
            replay.loading && summary == null -> Box(
                modifier = Modifier.fillMaxSize(),
                contentAlignment = Alignment.Center,
            ) {
                Text(
                    text = "Gathering your listening…",
                    style = TvType.Headline,
                    color = TvGlass.TextSecondary,
                )
            }
            summary == null || summary.isEmpty -> Box(
                modifier = Modifier.fillMaxSize(),
                contentAlignment = Alignment.Center,
            ) {
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    Text(
                        text = "Nothing to replay yet",
                        style = TvType.Title,
                        color = TvGlass.TextPrimary,
                    )
                    Spacer(modifier = Modifier.height(8.dp))
                    Text(
                        text = "Play some music and this page fills itself in.",
                        style = TvType.Callout,
                        color = TvGlass.TextSecondary,
                    )
                }
            }
            else -> {
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(20.dp))
                        .background(Color.White.copy(alpha = 0.06f))
                        .focusRequester(stageFocus)
                        .onKeyEvent { event ->
                            if (event.type != KeyEventType.KeyDown) {
                                return@onKeyEvent false
                            }
                            when (event.nativeKeyEvent.keyCode) {
                                KeyEvent.KEYCODE_DPAD_LEFT -> {
                                    pageIndex = (pageIndex - 1).coerceAtLeast(0)
                                    true
                                }
                                KeyEvent.KEYCODE_DPAD_RIGHT -> {
                                    pageIndex = (pageIndex + 1).coerceAtMost(pages.lastIndex)
                                    true
                                }
                                else -> false
                            }
                        }
                        .focusable(),
                ) {
                    Row(
                        modifier = Modifier.fillMaxSize().padding(34.dp),
                        horizontalArrangement = Arrangement.spacedBy(34.dp),
                    ) {
                        Column(modifier = Modifier.width(380.dp).fillMaxHeight()) {
                            // Story progress, one segment per page.
                            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                pages.forEachIndexed { index, _ ->
                                    Box(
                                        modifier = Modifier
                                            .weight(1f)
                                            .height(4.dp)
                                            .clip(RoundedCornerShape(2.dp))
                                            .background(
                                                if (index <= pageIndex) {
                                                    Color.White
                                                } else {
                                                    Color.White.copy(alpha = 0.25f)
                                                },
                                            ),
                                    )
                                }
                            }
                            Spacer(modifier = Modifier.height(26.dp))
                            val headline = summary.storyHeadline(context, page)
                            Text(
                                text = headline.joinToString("") { it.text },
                                style = TvType.LargeTitle.copy(
                                    fontSize = 34.sp,
                                    lineHeight = 40.sp,
                                ),
                                color = TvGlass.TextPrimary,
                            )
                            Spacer(modifier = Modifier.height(20.dp))
                            val artwork = summary.storyArtwork(page)
                            if (artwork != null) {
                                TvArtwork(
                                    url = artwork,
                                    px = 720,
                                    shape = RoundedCornerShape(16.dp),
                                    modifier = Modifier.size(230.dp),
                                )
                            }
                            replay.memberSince?.let { since ->
                                Spacer(modifier = Modifier.height(16.dp))
                                Text(
                                    text = "Listening since $since",
                                    style = TvType.Callout,
                                    color = TvGlass.TextTertiary,
                                )
                            }
                        }
                        Column(modifier = Modifier.weight(1f).fillMaxHeight()) {
                            when (page) {
                                ReplayStoryPage.INTRO -> TvReplayCards(
                                    rows = summary.cards(context).map {
                                        ReplayRow(
                                            key = it.label,
                                            rank = 0,
                                            title = it.value,
                                            subtitle = listOfNotNull(it.label, it.detail)
                                                .joinToString(" · "),
                                            artworkUrl = it.artworkUrl,
                                            ms = 0,
                                            plays = 0,
                                        )
                                    },
                                )
                                ReplayStoryPage.MINUTES -> Column {
                                    Text(
                                        text = formatMinutes(summary.totalMs),
                                        style = TvType.LargeTitle.copy(fontSize = 72.sp),
                                        color = TvGlass.TextPrimary,
                                    )
                                    Text(
                                        text = "minutes listened",
                                        style = TvType.Headline,
                                        color = TvGlass.TextSecondary,
                                    )
                                    Spacer(modifier = Modifier.height(22.dp))
                                    TvReplayStat("Plays", grouped(summary.totalPlays.toLong()))
                                    TvReplayStat(
                                        "Different songs",
                                        grouped(summary.distinctSongs.toLong()),
                                    )
                                    TvReplayStat(
                                        "Different artists",
                                        grouped(summary.distinctArtists.toLong()),
                                    )
                                    TvReplayStat(
                                        "Different albums",
                                        grouped(summary.distinctAlbums.toLong()),
                                    )
                                }
                                ReplayStoryPage.ARTISTS -> TvReplayRows(summary.artistRows(8))
                                ReplayStoryPage.SONGS -> TvReplayRows(summary.songRows(8))
                                ReplayStoryPage.ALBUMS -> TvReplayRows(summary.albumRows(8))
                                ReplayStoryPage.GENRES -> TvReplayRows(summary.genreRows(8))
                                ReplayStoryPage.HABITS -> Column {
                                    summary.peakHour?.let { hour ->
                                        TvReplayStat(
                                            "You listen most around",
                                            formatHour(context, hour),
                                        )
                                    }
                                    summary.busiestDay?.let { day ->
                                        TvReplayStat(
                                            "Biggest day",
                                            "${formatDay(context, day)} · " +
                                                formatListening(context, summary.busiestDayMs),
                                        )
                                    }
                                    Spacer(modifier = Modifier.height(18.dp))
                                    Text(
                                        text = "Listening by hour",
                                        style = TvType.Headline,
                                        color = TvGlass.TextPrimary,
                                    )
                                    Spacer(modifier = Modifier.height(12.dp))
                                    val peak = summary.hourOfDay.maxOrNull()?.takeIf { it > 0 } ?: 1L
                                    Row(
                                        modifier = Modifier.fillMaxWidth().height(150.dp),
                                        horizontalArrangement = Arrangement.spacedBy(5.dp),
                                        verticalAlignment = Alignment.Bottom,
                                    ) {
                                        summary.hourOfDay.forEach { ms ->
                                            Box(
                                                modifier = Modifier
                                                    .weight(1f)
                                                    .height(
                                                        (12 + 138 * ms / peak).toInt().dp,
                                                    )
                                                    .clip(RoundedCornerShape(4.dp))
                                                    .background(
                                                        Color.White.copy(
                                                            alpha = if (ms == peak) 0.95f else 0.35f,
                                                        ),
                                                    ),
                                            )
                                        }
                                    }
                                    Row(modifier = Modifier.fillMaxWidth()) {
                                        Text(
                                            text = "12 am",
                                            style = TvType.Caption,
                                            color = TvGlass.TextTertiary,
                                            modifier = Modifier.weight(1f),
                                        )
                                        Text(
                                            text = "12 pm",
                                            style = TvType.Caption,
                                            color = TvGlass.TextTertiary,
                                        )
                                        Spacer(modifier = Modifier.weight(1f))
                                        Text(
                                            text = "11 pm",
                                            style = TvType.Caption,
                                            color = TvGlass.TextTertiary,
                                        )
                                    }
                                }
                                ReplayStoryPage.SUMMARY -> TvReplayCards(
                                    rows = summary.cards(context).map {
                                        ReplayRow(
                                            key = it.label,
                                            rank = 0,
                                            title = it.value,
                                            subtitle = listOfNotNull(it.label, it.detail)
                                                .joinToString(" · "),
                                            artworkUrl = it.artworkUrl,
                                            ms = 0,
                                            plays = 0,
                                        )
                                    },
                                )
                            }
                        }
                    }
                }
                Spacer(modifier = Modifier.height(16.dp))
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    TvButton(
                        text = "Previous",
                        enabled = pageIndex > 0,
                        onClick = { pageIndex = (pageIndex - 1).coerceAtLeast(0) },
                    )
                    Text(
                        text = "${pageIndex + 1} of ${pages.size} · left and right on the remote work too",
                        style = TvType.Callout,
                        color = TvGlass.TextTertiary,
                        modifier = Modifier.weight(1f),
                    )
                    TvButton(
                        text = "Next",
                        isPrimary = true,
                        enabled = pageIndex < pages.lastIndex,
                        onClick = {
                            pageIndex = (pageIndex + 1).coerceAtMost(pages.lastIndex)
                            runCatching { stageFocus.requestFocus() }
                        },
                    )
                }
            }
        }
    }
}

@Composable
private fun TvReplayStat(label: String, value: String) {
    Row(
        modifier = Modifier.fillMaxWidth().padding(vertical = 7.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            text = label,
            style = TvType.Body,
            color = TvGlass.TextSecondary,
            modifier = Modifier.weight(1f),
        )
        Text(
            text = value,
            style = TvType.Headline,
            color = TvGlass.TextPrimary,
        )
    }
}

@Composable
private fun TvReplayRows(rows: List<ReplayRow>) {
    if (rows.isEmpty()) {
        Text(
            text = "Not enough listening here yet.",
            style = TvType.Callout,
            color = TvGlass.TextSecondary,
        )
        return
    }
    LazyColumn(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        items(rows, key = { it.key }) { row ->
            TvReplayRowItem(row, showRank = true)
        }
    }
}

@Composable
private fun TvReplayCards(rows: List<ReplayRow>) {
    LazyColumn(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        items(rows, key = { it.key }) { row ->
            TvReplayRowItem(row, showRank = false)
        }
    }
}

@Composable
private fun TvReplayRowItem(row: ReplayRow, showRank: Boolean) {
    val context = LocalContext.current
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(12.dp))
            .background(Color.White.copy(alpha = 0.06f))
            .padding(horizontal = 14.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(13.dp),
    ) {
        if (showRank) {
            Text(
                text = "${row.rank}",
                style = TvType.Headline.copy(fontWeight = FontWeight.W800),
                color = TvGlass.TextSecondary,
                modifier = Modifier.width(30.dp),
            )
        }
        TvArtwork(
            url = row.artworkUrl,
            px = 256,
            shape = RoundedCornerShape(8.dp),
            modifier = Modifier.size(48.dp),
        )
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = row.title,
                style = TvType.Body.copy(fontWeight = FontWeight.W600),
                color = TvGlass.TextPrimary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            row.subtitle?.takeIf { it.isNotBlank() }?.let { subtitle ->
                Text(
                    text = subtitle,
                    style = TvType.Caption,
                    color = TvGlass.TextSecondary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
        if (row.ms > 0) {
            Text(
                text = formatListening(context, row.ms),
                style = TvType.Callout,
                color = TvGlass.TextSecondary,
            )
        }
    }
}
