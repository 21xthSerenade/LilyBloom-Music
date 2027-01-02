package com.lilybloom.music.ui.replay.year

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.wrapContentWidth
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.layout
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shadow
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.lilybloom.music.R
import com.lilybloom.music.ui.haptics.Haptic
import com.lilybloom.music.data.model.CARD_ART_PX
import com.lilybloom.music.data.model.ROW_ART_PX
import com.lilybloom.music.ui.player.MeshPalette
import com.lilybloom.music.ui.replay.CHROME_HEIGHT
import com.lilybloom.music.ui.replay.Cover
import com.lilybloom.music.ui.replay.HeadlineRun
import com.lilybloom.music.ui.replay.albumRows
import com.lilybloom.music.ui.replay.artistRows
import com.lilybloom.music.ui.replay.formatDay
import com.lilybloom.music.ui.replay.grouped
import com.lilybloom.music.ui.replay.replayCount
import com.lilybloom.music.ui.icons.SfIcons
import com.lilybloom.music.ui.replay.StoryChip
import com.lilybloom.music.ui.replay.StoryGlassPanel
import com.lilybloom.music.ui.replay.StoryWaveform
import com.lilybloom.music.ui.replay.songRows
import java.time.LocalDate
import java.time.format.TextStyle as DateTextStyle
import kotlin.math.PI
import kotlin.math.sin

/** One card of the year story, drawn over the backdrop the shell has already laid down. */
@Composable
fun YearSlideContent(slide: YearSlide, year: ReplayYear, palette: MeshPalette) {
    val accent = remember(palette) { accentOf(palette) }
    val confetti = remember(palette) { confettiOf(palette) }
    Column(
        Modifier
            .fillMaxSize()
            .statusBarsPadding()
            .navigationBarsPadding()
            .padding(horizontal = 22.dp)
            .padding(top = CHROME_HEIGHT + 6.dp, bottom = 72.dp),
    ) {
        when (slide) {
            YearSlide.OPENER -> Opener(year, accent, confetti)
            YearSlide.MINUTES -> Minutes(year, accent, confetti)
            YearSlide.BUSIEST_DAY -> BusiestDay(year, accent)
            YearSlide.CLOCK -> Clock(year, accent)
            YearSlide.GENRES -> Genres(year, accent)
            YearSlide.ARTIST_REVEAL -> ArtistReveal(year, accent, confetti)
            YearSlide.TOP_ARTISTS -> RankList(
                stringResource(R.string.replay_year_top_artists),
                year.data.summary.artistRows(5),
                circular = true,
                accent = accent,
            )
            YearSlide.SONG_REVEAL -> SongReveal(year, accent, confetti)
            YearSlide.TOP_SONGS -> RankList(
                stringResource(R.string.replay_year_top_songs),
                year.data.summary.songRows(5).drop(1),
                circular = false,
                accent = accent,
            )
            YearSlide.ALBUMS -> RankList(
                stringResource(R.string.replay_year_albums),
                year.data.summary.albumRows(5),
                circular = false,
                accent = accent,
            )
            YearSlide.MONTHS -> Months(year, accent)
            YearSlide.DISCOVERY -> Discovery(year, accent)
            YearSlide.SUMMARY -> Summary(year, accent)
        }
    }
}

private val Setup = TextStyle(fontSize = 30.sp, lineHeight = 34.sp, letterSpacing = (-0.5).sp)
private val Huge = TextStyle(fontWeight = FontWeight.W900, letterSpacing = (-3).sp, color = Color.White)
internal val Detail = TextStyle(fontSize = 19.sp, lineHeight = 24.sp, fontWeight = FontWeight.W600, color = Color.White)

internal fun huge(size: TextUnit) = Huge.copy(fontSize = size, lineHeight = size * 0.95f)

/** A line that sets a card up, arriving word by word from the top of the card. */
@Composable
internal fun SetupLine(text: String, start: Long = 120) {
    val size = when {
        text.length > 86 -> 23.sp
        text.length > 64 -> 26.sp
        text.length > 46 -> 28.sp
        else -> 30.sp
    }
    KineticText(
        listOf(HeadlineRun(text, bold = true)),
        start = start,
        style = Setup.copy(fontSize = size, lineHeight = size * 1.14f),
    )
}

@Composable
private fun ColumnScope.Opener(year: ReplayYear, accent: Color, confetti: List<Color>) {
    val clock = LocalSlideClock.current
    val reveal = YearSlide.OPENER.revealAtMs
    SetupLine(
        stringResource(R.string.replay_year_opener_start) + " " + year.year + " " +
            stringResource(R.string.replay_year_opener_end),
    )
    Spacer(Modifier.height(12.dp))
    Box(
        Modifier.fillMaxWidth().weight(1f),
        contentAlignment = Alignment.Center,
    ) {
        CoverWall(year, start = 60L, modifier = Modifier.matchParentSize())
        Box(
            Modifier
                .matchParentSize()
                .background(
                    Brush.radialGradient(
                        0f to Color.Black.copy(alpha = 0.68f),
                        0.7f to Color.Black.copy(alpha = 0.3f),
                        1f to Color.Transparent,
                    ),
                ),
        )
        Burst(at = reveal, colors = confetti, modifier = Modifier.matchParentSize())
        Row(Modifier.shake(clock, reveal)) {
            year.year.toString().forEachIndexed { index, digit ->
                Text(
                    text = digit.toString(),
                    style = huge(112.sp).copy(
                        fontFamily = YearDigits,
                        shadow = Shadow(Color.Black.copy(alpha = 0.6f), Offset(0f, 6f), blurRadius = 28f),
                    ),
                    color = Color.White,
                    modifier = Modifier.slam(clock, start = 380L + index * 190L, from = 3.2f),
                )
            }
        }
    }
    Spacer(Modifier.height(12.dp))
    Text(
        stringResource(R.string.replay_year_opener_detail),
        style = Detail.copy(fontWeight = FontWeight.W500),
        color = Color.White.copy(alpha = 0.8f),
        modifier = Modifier.enter(clock, reveal + 300),
    )
    Spacer(Modifier.height(8.dp))
}

/** The year's covers as a tilted wall: three rows drifting in turn left and right. */
@Composable
private fun CoverWall(year: ReplayYear, start: Long, modifier: Modifier) {
    val clock = LocalSlideClock.current
    val summary = year.data.summary
    val rows = remember(summary) {
        val art = (summary.songs.mapNotNull { it.song.thumbnailUrl } + summary.albums.mapNotNull { it.artworkUrl })
            .distinct()
            .take(WALL_ROWS * 7)
        if (art.isEmpty()) {
            emptyList()
        } else {
            List(WALL_ROWS) { r ->
                val own = art.filterIndexed { i, _ -> i % WALL_ROWS == r }
                own.ifEmpty { art.drop(r % art.size) + art.take(r % art.size) }
            }
        }
    }
    if (rows.isEmpty()) return
    Box(
        modifier
            .layout { measurable, constraints ->
                val bleed = WALL_BLEED.roundToPx()
                val width = constraints.maxWidth + bleed * 2
                val placeable = measurable.measure(constraints.copy(minWidth = width, maxWidth = width))
                layout(constraints.maxWidth, placeable.height) { placeable.place(-bleed, 0) }
            }
            .graphicsLayer { compositingStrategy = CompositingStrategy.Offscreen }
            .drawWithContent {
                drawContent()
                drawRect(
                    Brush.verticalGradient(
                        0f to Color.Transparent,
                        0.2f to Color.Black,
                        0.8f to Color.Black,
                        1f to Color.Transparent,
                    ),
                    blendMode = BlendMode.DstIn,
                )
            },
    ) {
        Column(
            verticalArrangement = Arrangement.spacedBy(WALL_GAP, Alignment.CenterVertically),
            modifier = Modifier
                .matchParentSize()
                .graphicsLayer {
                    rotationZ = -9f
                    if (clock.reduceMotion) {
                        alpha = 0.6f
                        return@graphicsLayer
                    }
                    val p = easeOutCubic(window(clock.elapsed(), start, 1_500))
                    val s = 1.18f - 0.18f * p
                    scaleX = s
                    scaleY = s
                    alpha = 0.6f * easeOutCubic((p * 1.8f).coerceAtMost(1f))
                },
        ) {
            rows.forEachIndexed { r, covers ->
                clock.beat(start + r * 120L + 360L, Haptic.Tick)
                val leftward = r % 2 == 0
                val shown = remember(covers) { List(covers.size + 10) { covers[it % covers.size] } }
                Row(
                    horizontalArrangement = Arrangement.spacedBy(WALL_GAP),
                    modifier = Modifier
                        .wrapContentWidth(Alignment.Start, unbounded = true)
                        .graphicsLayer {
                            val step = (WALL_COVER + WALL_GAP).toPx()
                            val run = covers.size * step
                            val t = clock.elapsed()
                            val drift = if (clock.reduceMotion) 0f else (t * WALL_SPEED_DP * density / 1000f) % run
                            val sweep = if (clock.reduceMotion) {
                                0f
                            } else {
                                (1f - easeOutCubic(window(t, start + r * 120L, 1_100))) * 340.dp.toPx()
                            }
                            translationX = if (leftward) sweep - drift - step else drift - run - sweep
                        },
                ) {
                    shown.forEach { url ->
                        Cover(
                            url = url,
                            fallbackText = "",
                            size = WALL_COVER,
                            shape = RoundedCornerShape(10.dp),
                            px = CARD_ART_PX,
                        )
                    }
                }
            }
        }
    }
}

/** SF Pro's Heavy cut, for the year alone. */
private val YearDigits = FontFamily(Font(R.font.sf_pro_display_heavy, FontWeight.W900))

private val WALL_COVER = 96.dp
private val WALL_GAP = 10.dp
private val WALL_BLEED = 90.dp
private const val WALL_ROWS = 3
private const val WALL_SPEED_DP = 16f

@Composable
private fun ColumnScope.Minutes(year: ReplayYear, accent: Color, confetti: List<Color>) {
    val clock = LocalSlideClock.current
    val summary = year.data.summary
    val reveal = YearSlide.MINUTES.revealAtMs
    val countFor = 1_900L
    val landed = reveal + countFor
    clock.beat(landed, Haptic.Slam)
    SetupLine(stringResource(R.string.replay_year_minutes_start))
    Spacer(Modifier.weight(0.7f))
    Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.CenterStart) {
        OrbitRings(start = reveal, color = accent, modifier = Modifier.matchParentSize().aspectRatio(1f))
        Burst(at = landed, colors = confetti, modifier = Modifier.matchParentSize())
        Column(Modifier.shake(clock, landed)) {
            val digits = grouped(summary.minutes).length
            CountUp(
                target = summary.minutes,
                start = reveal,
                duration = countFor,
                style = huge(if (digits > 6) 84.sp else 104.sp),
                modifier = Modifier
                    .enter(clock, reveal, duration = 320, fromY = 0.dp, fromScale = 0.6f)
                    .graphicsLayer {
                        val p = window(clock.elapsed(), landed, 360)
                        val s = 1f + 0.14f * sin(p * PI.toFloat())
                        scaleX = s
                        scaleY = s
                        transformOrigin = androidx.compose.ui.graphics.TransformOrigin(0f, 0.5f)
                    },
                format = ::grouped,
            )
            Text(
                pluralStringResource(R.plurals.replay_year_minutes_word, summary.minutes.toInt().coerceAtLeast(0)),
                style = huge(40.sp),
                color = accent,
                modifier = Modifier.enter(clock, reveal + 250),
            )
        }
    }
    Spacer(Modifier.weight(1f))
    val days = summary.minutes / 1_440.0
    val amount = if (days >= 1) {
        stringResource(R.string.replay_year_minutes_days_value, String.format(java.util.Locale.getDefault(), "%.1f", days))
    } else {
        stringResource(R.string.replay_year_minutes_hours_value, grouped(summary.hours))
    }
    KineticText(
        listOf(
            HeadlineRun(stringResource(R.string.replay_year_minutes_days_start) + " ", bold = false),
            HeadlineRun(amount, bold = true),
            HeadlineRun(" " + stringResource(R.string.replay_year_minutes_days_end), bold = false),
        ),
        start = landed + 450,
        style = Setup.copy(fontSize = 26.sp, lineHeight = 30.sp),
    )
    Spacer(Modifier.height(16.dp))
    StoryGlassPanel(reduceMotion = clock.reduceMotion, modifier = Modifier.fillMaxWidth()) {
        Column {
            StoryWaveform(accent, clock.reduceMotion, Modifier.fillMaxWidth())
            Spacer(Modifier.height(10.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(7.dp)) {
                StoryChip(
                    text = com.lilybloom.music.ui.replay.formatListening(androidx.compose.ui.platform.LocalContext.current, summary.totalMs),
                    icon = SfIcons.GraphicEq,
                    reduceMotion = clock.reduceMotion,
                    seed = 109,
                )
                StoryChip(
                    text = LocalContext.current.replayCount(summary.totalPlays, R.plurals.replay_play_count),
                    icon = SfIcons.Play,
                    reduceMotion = clock.reduceMotion,
                    seed = 113,
                )
            }
        }
    }
}

@Composable
private fun ColumnScope.BusiestDay(year: ReplayYear, accent: Color) {
    val clock = LocalSlideClock.current
    val context = LocalContext.current
    val summary = year.data.summary
    val reveal = YearSlide.BUSIEST_DAY.revealAtMs
    val busiest = summary.busiestDay ?: return
    SetupLine(stringResource(R.string.replay_year_busiest_start))
    Spacer(Modifier.height(10.dp))
    Text(
        formatDay(context, busiest),
        style = huge(58.sp),
        color = accent,
        modifier = Modifier.slam(clock, reveal, from = 2.2f),
    )
    Spacer(Modifier.height(18.dp))
    StoryGlassPanel(
        reduceMotion = clock.reduceMotion,
        modifier = Modifier.fillMaxWidth().weight(1f),
    ) {
        YearGrid(year, busiest, accent, reveal, Modifier.fillMaxSize())
    }
    Spacer(Modifier.height(14.dp))
    Text(
        stringResource(R.string.replay_year_busiest_minutes, grouped(summary.busiestDayMs / 60_000)),
        style = Detail,
        modifier = Modifier.enter(clock, reveal + 500),
    )
    year.data.busiestDaySong?.let { song ->
        Spacer(Modifier.height(10.dp))
        Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.enter(clock, reveal + 850)) {
            Cover(song.thumbnailUrl, song.title, 48.dp, RoundedCornerShape(14.dp), ROW_ART_PX, elevated = true)
            Spacer(Modifier.width(12.dp))
            Text(
                stringResource(R.string.replay_year_busiest_song, song.title),
                style = Detail.copy(fontWeight = FontWeight.W500),
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

/** The whole year as twelve rows of days, each lit by how much was played on it. */
@Composable
private fun YearGrid(year: ReplayYear, busiest: String, accent: Color, reveal: Long, modifier: Modifier) {
    val clock = LocalSlideClock.current
    val cells = remember(year) {
        val max = year.data.dayMs.values.maxOrNull()?.coerceAtLeast(1L) ?: 1L
        Array(12) { m ->
            val month = java.time.YearMonth.of(year.year, m + 1)
            FloatArray(31) { d ->
                if (d >= month.lengthOfMonth()) -1f
                else (year.data.dayMs["%04d-%02d-%02d".format(java.util.Locale.ROOT, year.year, m + 1, d + 1)] ?: 0L)
                    .toFloat() / max
            }
        }
    }
    val target = remember(busiest) {
        runCatching { LocalDate.parse(busiest) }.getOrNull()?.let { it.monthValue - 1 to it.dayOfMonth - 1 }
    }
    val monthLabels = remember {
        java.time.Month.entries.map { it.getDisplayName(DateTextStyle.NARROW, java.util.Locale.getDefault()) }
    }
    Row(modifier) {
        Column(Modifier.padding(end = 6.dp), verticalArrangement = Arrangement.SpaceEvenly) {
            monthLabels.forEachIndexed { m, label ->
                Text(
                    label,
                    style = TextStyle(fontSize = 10.sp, fontWeight = FontWeight.W700),
                    color = Color.White.copy(alpha = 0.6f),
                    modifier = Modifier.weight(1f).enter(clock, 200L + m * 70L, fromY = 0.dp, fromX = (-12).dp),
                )
            }
        }
        Spacer(
            Modifier
                .weight(1f)
                .fillMaxSize()
                .drawBehind {
                    val t = clock.elapsed()
                    val rowH = size.height / 12f
                    val cell = minOf(size.width / 31f, rowH)
                    val gap = cell * 0.18f
                    val box = cell - gap
                    for (m in 0 until 12) {
                        val rowIn = easeOutCubic(window(t, 200L + m * 70L, 420))
                        if (rowIn <= 0f) continue
                        val y = m * rowH + (rowH - box) / 2f
                        for (d in 0 until 31) {
                            val v = cells[m][d]
                            if (v < 0f) continue
                            val x = d * cell
                            val lit = if (v > 0f) 0.25f + 0.75f * v else 0.08f
                            drawRoundRect(
                                color = (if (v > 0f) accent else Color.White).copy(alpha = lit * rowIn),
                                topLeft = Offset(x, y),
                                size = Size(box, box),
                                cornerRadius = CornerRadius(box * 0.28f),
                            )
                        }
                    }
                    target?.let { (m, d) ->
                        val p = window(t, reveal, 900)
                        if (p <= 0f) return@let
                        val cx = d * cell + box / 2f
                        val cy = m * rowH + rowH / 2f
                        drawRoundRect(
                            color = Color.White,
                            topLeft = Offset(cx - box / 2f, cy - box / 2f),
                            size = Size(box, box),
                            cornerRadius = CornerRadius(box * 0.28f),
                        )
                        val ring = if (clock.reduceMotion) 0f else easeOutCubic(p)
                        if (ring in 0.01f..0.99f) {
                            drawCircle(
                                color = Color.White.copy(alpha = 1f - ring),
                                radius = box * (1f + ring * 6f),
                                center = Offset(cx, cy),
                                style = Stroke(width = 2.dp.toPx()),
                            )
                        }
                    }
                },
        )
    }
}
