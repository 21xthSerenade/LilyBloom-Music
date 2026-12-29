package com.lilybloom.music.ui.replay.year

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.wrapContentWidth
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.graphics.ColorUtils
import com.lilybloom.music.R
import com.lilybloom.music.ui.haptics.Haptic
import com.lilybloom.music.data.model.CARD_ART_PX
import com.lilybloom.music.data.model.ROW_ART_PX
import com.lilybloom.music.ui.player.MeshPalette
import com.lilybloom.music.ui.replay.Cover
import com.lilybloom.music.ui.replay.ReplayRow
import com.lilybloom.music.ui.replay.StoryGlassPanel
import com.lilybloom.music.ui.replay.grouped
import com.lilybloom.music.ui.replay.storyFloat
import java.time.format.TextStyle as DateTextStyle

/** A chart of up to five, cascading in a row at a time, the first one larger. */
@Composable
internal fun ColumnScope.RankList(title: String, rows: List<ReplayRow>, circular: Boolean, accent: Color) {
    val clock = LocalSlideClock.current
    val reveal = 900L
    SetupLine(title)
    Spacer(Modifier.weight(0.4f))
    StoryGlassPanel(reduceMotion = clock.reduceMotion, modifier = Modifier.fillMaxWidth()) {
      Column {
    rows.forEachIndexed { index, row ->
        val lead = index == 0
        val art = if (lead) 96.dp else 62.dp
        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier
                .fillMaxWidth()
                .padding(vertical = 7.dp)
                .enter(clock, reveal + index * 170L, duration = 600, fromX = 140.dp, fromY = 0.dp, fromRotation = 3f, haptic = Haptic.Tap),
        ) {
            Text(
                "${row.rank}",
                style = huge(if (lead) 46.sp else 32.sp).copy(letterSpacing = (-1).sp),
                color = if (lead) accent else Color.White.copy(alpha = 0.85f),
                modifier = Modifier.width(44.dp),
            )
            Cover(
                url = row.artworkUrl,
                fallbackText = row.title,
                size = art,
                shape = if (circular) CircleShape else RoundedCornerShape(18.dp),
                px = if (lead) CARD_ART_PX else ROW_ART_PX,
                elevated = lead,
                modifier = if (lead) Modifier.breathe(clock, reveal + 700) else Modifier,
            )
            Spacer(Modifier.width(14.dp))
            Column(Modifier.weight(1f)) {
                Text(
                    row.title,
                    style = TextStyle(fontSize = if (lead) 24.sp else 19.sp, fontWeight = FontWeight.W800),
                    color = Color.White,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                row.subtitle?.takeIf { it.isNotBlank() }?.let {
                    Text(
                        it,
                        style = TextStyle(fontSize = 14.sp, fontWeight = FontWeight.W500),
                        color = Color.White.copy(alpha = 0.7f),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
        }
    }
      }
    }
    Spacer(Modifier.weight(1f))
}

/** Each month's top song on a ribbon that runs through the year. */
@Composable
internal fun ColumnScope.Months(year: ReplayYear, accent: Color) {
    val clock = LocalSlideClock.current
    val tops = year.data.monthTops
    SetupLine(stringResource(R.string.replay_year_months))
    Spacer(Modifier.weight(0.5f))
    val card = 156.dp
    val gap = 14.dp
    BoxWithConstraints(Modifier.fillMaxWidth().height(card + 70.dp).clipToBounds()) {
        val travel = ((card + gap) * tops.size - gap - maxWidth).coerceAtLeast(0.dp)
        val passes = (travel / (card + gap)).toInt()
        for (k in 1..passes) {
            val p = inverseOf(::easeInOutCubic, (card + gap).value * k / travel.value)
            clock.beat(RIBBON_START + (RIBBON_MS * p).toLong(), Haptic.Tick)
        }
        Row(
            horizontalArrangement = Arrangement.spacedBy(gap),
            modifier = Modifier
                .wrapContentWidth(Alignment.Start, unbounded = true)
                .graphicsLayer {
                    val p = if (clock.reduceMotion) 0f else easeInOutCubic(window(clock.elapsed(), RIBBON_START, RIBBON_MS))
                    translationX = -travel.toPx() * p
                },
        ) {
            tops.forEachIndexed { index, top ->
                Column(
                    Modifier
                        .width(card)
                        .enter(clock, 500L + index * 90L, fromY = 60.dp, fromRotation = if (index % 2 == 0) -6f else 6f)
                        .graphicsLayer { rotationZ = if (index % 2 == 0) -2f else 2f },
                ) {
                    Text(
                        top.month.month.getDisplayName(DateTextStyle.SHORT, java.util.Locale.getDefault()).uppercase(java.util.Locale.getDefault()),
                        style = huge(28.sp).copy(letterSpacing = 0.sp),
                        color = accent,
                    )
                    Spacer(Modifier.height(6.dp))
                    Cover(top.song.song.thumbnailUrl, top.song.song.title, card, RoundedCornerShape(22.dp), CARD_ART_PX, elevated = true, modifier = Modifier.storyFloat(index + 127, clock.reduceMotion, amount = 5.dp))
                    Spacer(Modifier.height(6.dp))
                    Text(
                        top.song.song.title,
                        style = TextStyle(fontSize = 15.sp, fontWeight = FontWeight.W700),
                        color = Color.White,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
        }
    }
    Spacer(Modifier.weight(1f))
}

@Composable
internal fun ColumnScope.Discovery(year: ReplayYear, accent: Color) {
    val clock = LocalSlideClock.current
    val summary = year.data.summary
    val reveal = YearSlide.DISCOVERY.revealAtMs
    SetupLine(stringResource(R.string.replay_year_discovery_start))
    Spacer(Modifier.weight(0.5f))
    val stats = listOf(
        summary.distinctSongs to R.plurals.replay_year_songs_word,
        summary.distinctArtists to R.plurals.replay_year_artists_word,
        summary.distinctAlbums to R.plurals.replay_year_albums_word,
    ).filter { it.first > 0 }
    StoryGlassPanel(reduceMotion = clock.reduceMotion, modifier = Modifier.fillMaxWidth()) {
      Column {
    stats.forEachIndexed { index, (count, word) ->
        val start = reveal + index * 550L
        Row(
            verticalAlignment = Alignment.Bottom,
            modifier = Modifier.enter(clock, start, fromX = (-160).dp, fromY = 0.dp),
        ) {
            CountUp(
                target = count.toLong(),
                start = start,
                duration = 1_300,
                style = huge(80.sp),
                color = if (index == 0) accent else Color.White,
                format = ::grouped,
            )
            Spacer(Modifier.width(10.dp))
            Text(
                pluralStringResource(word, count),
                style = huge(28.sp).copy(letterSpacing = (-0.5).sp),
                modifier = Modifier.padding(bottom = 12.dp),
            )
        }
    }
      }
    }
    Spacer(Modifier.weight(1f))
}

@Composable
internal fun ColumnScope.Summary(year: ReplayYear, accent: Color) {
    val clock = LocalSlideClock.current
    val summary = year.data.summary
    val artist = summary.artists.firstOrNull()
    Row(verticalAlignment = Alignment.CenterVertically) {
        Cover(
            url = artist?.artworkUrl ?: summary.songs.firstOrNull()?.song?.thumbnailUrl,
            fallbackText = artist?.title.orEmpty(),
            size = 112.dp,
            shape = if (artist != null) CircleShape else RoundedCornerShape(8.dp),
            px = CARD_ART_PX,
            elevated = true,
            modifier = Modifier.slam(clock, 200, from = 1.8f),
        )
        Spacer(Modifier.width(16.dp))
        Text(
            stringResource(R.string.replay_year_summary_title, year.year.toString()),
            style = huge(44.sp).copy(letterSpacing = (-1.5).sp),
            modifier = Modifier.enter(clock, 450),
        )
    }
    Spacer(Modifier.height(26.dp))
    StoryGlassPanel(reduceMotion = clock.reduceMotion, modifier = Modifier.fillMaxWidth()) {
      Row(Modifier.fillMaxWidth()) {
        SummaryColumn(
            stringResource(R.string.replay_year_summary_artists),
            summary.artists.take(5).map { it.title },
            start = 700,
            accent = accent,
            modifier = Modifier.weight(1f),
        )
        Spacer(Modifier.width(14.dp))
        SummaryColumn(
            stringResource(R.string.replay_year_summary_songs),
            summary.songs.take(5).map { it.song.title },
            start = 950,
            accent = accent,
            modifier = Modifier.weight(1f),
        )
      }
    }
    Spacer(Modifier.weight(1f))
    Row(Modifier.fillMaxWidth()) {
        SummaryStat(stringResource(R.string.replay_year_summary_minutes), grouped(summary.minutes), 1_900, Modifier.weight(1f))
        summary.genres.firstOrNull()?.let {
            Spacer(Modifier.width(14.dp))
            SummaryStat(stringResource(R.string.top_genre), it.title.replaceFirstChar { c -> c.titlecase() }, 2_100, Modifier.weight(1f))
        }
    }
}

@Composable
private fun SummaryColumn(title: String, names: List<String>, start: Long, accent: Color, modifier: Modifier) {
    val clock = LocalSlideClock.current
    Column(modifier) {
        Text(
            title,
            style = TextStyle(fontSize = 14.sp, fontWeight = FontWeight.W700),
            color = Color.White.copy(alpha = 0.7f),
            modifier = Modifier.enter(clock, start),
        )
        Spacer(Modifier.height(6.dp))
        names.forEachIndexed { index, name ->
            Row(Modifier.padding(vertical = 3.dp).enter(clock, start + 120L + index * 110L, fromY = 18.dp)) {
                Text(
                    "${index + 1}",
                    style = TextStyle(fontSize = 17.sp, fontWeight = FontWeight.W900),
                    color = accent,
                    modifier = Modifier.width(20.dp),
                )
                Text(
                    name,
                    style = TextStyle(fontSize = 17.sp, fontWeight = FontWeight.W700),
                    color = Color.White,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
    }
}

@Composable
private fun SummaryStat(label: String, value: String, start: Long, modifier: Modifier) {
    val clock = LocalSlideClock.current
    StoryGlassPanel(
        reduceMotion = clock.reduceMotion,
        phaseOffsetMillis = (start % 3600).toInt(),
        modifier = modifier.enter(clock, start, fromScale = 0.7f),
    ) {
      Column {
        Text(label, style = TextStyle(fontSize = 14.sp, fontWeight = FontWeight.W700), color = Color.White.copy(alpha = 0.7f))
        Text(value, style = huge(30.sp).copy(letterSpacing = (-0.8).sp), maxLines = 1, overflow = TextOverflow.Ellipsis)
      }
    }
}

/** The card's highlight: the most colourful of its four mesh colours. */
internal fun accentOf(palette: MeshPalette): Color {
    val hsl = FloatArray(3)
    val best = palette.colors.maxByOrNull { color ->
        ColorUtils.colorToHSL(color.toArgb(), hsl)
        hsl[1] * (1f - kotlin.math.abs(hsl[2] - 0.5f))
    } ?: return Color.White
    ColorUtils.colorToHSL(best.toArgb(), hsl)
    hsl[1] = hsl[1].coerceAtLeast(0.55f)
    hsl[2] = 0.72f
    return Color(ColorUtils.HSLToColor(hsl))
}

internal fun confettiOf(palette: MeshPalette): List<Color> {
    val hsl = FloatArray(3)
    return palette.colors.map { color ->
        ColorUtils.colorToHSL(color.toArgb(), hsl)
        hsl[1] = hsl[1].coerceAtLeast(0.6f)
        hsl[2] = 0.68f
        Color(ColorUtils.HSLToColor(hsl))
    } + Color.White
}

internal const val BAR_START = 150L
internal const val BAR_STAGGER = 45L
internal const val BAR_GROW = 520L
internal const val TYPE_DELAY = 250L
internal const val TYPE_MS = 38L
internal const val TYPED_FELT = 40
private const val RIBBON_START = 1_500L
private const val RIBBON_MS = 9_000L

/** Where a rising [curve] over 0..1 reaches [y], by halving. */
private fun inverseOf(curve: (Float) -> Float, y: Float): Float {
    var lo = 0f
    var hi = 1f
    repeat(24) {
        val mid = (lo + hi) / 2f
        if (curve(mid) < y) lo = mid else hi = mid
    }
    return (lo + hi) / 2f
}
