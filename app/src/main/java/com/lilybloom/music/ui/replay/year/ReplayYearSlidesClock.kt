package com.lilybloom.music.ui.replay.year

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.wrapContentWidth
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.foundation.text.TextAutoSize
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.layout.layout
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shadow
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.em
import androidx.compose.ui.unit.sp
import androidx.core.graphics.ColorUtils
import com.lilybloom.music.R
import com.lilybloom.music.ui.haptics.Haptic
import com.lilybloom.music.data.model.CARD_ART_PX
import com.lilybloom.music.data.model.HEADER_ART_PX
import com.lilybloom.music.data.model.ROW_ART_PX
import com.lilybloom.music.ui.player.MeshPalette
import com.lilybloom.music.ui.replay.CHROME_HEIGHT
import com.lilybloom.music.ui.replay.Cover
import com.lilybloom.music.ui.replay.HeadlineRun
import com.lilybloom.music.ui.replay.ReplayRow
import com.lilybloom.music.ui.replay.albumRows
import com.lilybloom.music.ui.replay.artistRows
import com.lilybloom.music.ui.replay.formatDay
import com.lilybloom.music.ui.replay.formatHour
import com.lilybloom.music.ui.replay.grouped
import com.lilybloom.music.ui.replay.songRows
import java.time.LocalDate
import java.time.format.TextStyle as DateTextStyle
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin

@Composable
internal fun ColumnScope.Clock(year: ReplayYear, accent: Color) {
    val clock = LocalSlideClock.current
    val context = LocalContext.current
    val summary = year.data.summary
    val reveal = YearSlide.CLOCK.revealAtMs
    val peak = summary.peakHour ?: return
    val personality = year.personality ?: return
    SetupLine(stringResource(R.string.replay_year_clock_start))
    Spacer(Modifier.weight(0.4f))
    Box(Modifier.fillMaxWidth().aspectRatio(1.15f), contentAlignment = Alignment.Center) {
        for (h in 0 until 24) clock.beat(BAR_START + h * BAR_STAGGER + BAR_GROW * 45 / 100, Haptic.Tick)
        val hours = remember(summary) {
            val max = summary.hourOfDay.maxOrNull()?.coerceAtLeast(1L) ?: 1L
            FloatArray(24) { summary.hourOfDay.getOrElse(it) { 0L }.toFloat() / max }
        }
        Spacer(
            Modifier.fillMaxSize().drawBehind {
                val t = clock.elapsed()
                val outer = size.minDimension / 2f
                val inner = outer * 0.42f
                for (h in 0 until 24) {
                    val grow = easeOutBack(window(t, BAR_START + h * BAR_STAGGER, BAR_GROW))
                    if (grow <= 0f) continue
                    val angle = (h / 24f) * 2f * PI.toFloat() - PI.toFloat() / 2f
                    val length = (outer - inner) * (0.12f + 0.88f * hours[h]) * grow
                    val isPeak = h == peak
                    val pulse = if (isPeak && !clock.reduceMotion && t > reveal) {
                        1f + 0.08f * sin((t - reveal) / 160f)
                    } else {
                        1f
                    }
                    val start = Offset(center.x + cos(angle) * inner, center.y + sin(angle) * inner)
                    val end = Offset(
                        center.x + cos(angle) * (inner + length * pulse),
                        center.y + sin(angle) * (inner + length * pulse),
                    )
                    drawLine(
                        color = if (isPeak && t > reveal) accent else Color.White.copy(alpha = 0.55f),
                        start = start,
                        end = end,
                        strokeWidth = (if (isPeak) 9.dp else 5.dp).toPx(),
                        cap = StrokeCap.Round,
                    )
                }
            },
        )
        Text(
            formatHour(context, peak),
            style = huge(34.sp).copy(letterSpacing = (-1).sp),
            modifier = Modifier.slam(clock, reveal, from = 2f),
        )
    }
    Spacer(Modifier.weight(0.5f))
    val (title, detail) = when (personality) {
        ListeningPersonality.NIGHT_OWL -> R.string.replay_year_night_owl to R.string.replay_year_night_owl_detail
        ListeningPersonality.EARLY_BIRD -> R.string.replay_year_early_bird to R.string.replay_year_early_bird_detail
        ListeningPersonality.GOLDEN_HOUR -> R.string.replay_year_golden_hour to R.string.replay_year_golden_hour_detail
        ListeningPersonality.DAYTIME -> R.string.replay_year_daytime to R.string.replay_year_daytime_detail
        ListeningPersonality.ALL_DAY -> R.string.replay_year_all_day to R.string.replay_year_all_day_detail
    }
    Text(
        stringResource(title),
        style = huge(50.sp).copy(letterSpacing = (-1.5).sp),
        color = accent,
        modifier = Modifier.enter(clock, reveal + 650, fromScale = 0.5f, fromY = 0.dp, haptic = Haptic.Tap),
    )
    Spacer(Modifier.height(8.dp))
    Text(stringResource(detail), style = Detail, modifier = Modifier.enter(clock, reveal + 1_000))
}

@Composable
internal fun ColumnScope.Genres(year: ReplayYear, accent: Color) {
    val clock = LocalSlideClock.current
    val reveal = YearSlide.GENRES.revealAtMs
    val genres = year.data.summary.genres.take(5)
    SetupLine(stringResource(R.string.replay_year_genres_start))
    Spacer(Modifier.weight(0.5f))
    Column(Modifier.fillMaxWidth().clipToBounds()) {
        genres.forEachIndexed { index, genre ->
            val size = if (index == 0) 70.sp else 60.sp
            Row(
                verticalAlignment = Alignment.Bottom,
                modifier = Modifier
                    .enter(
                        clock,
                        start = reveal + index * 240L,
                        duration = 620,
                        fromX = if (index % 2 == 0) (-300).dp else 300.dp,
                        fromY = 0.dp,
                        fromRotation = if (index % 2 == 0) -8f else 8f,
                        haptic = Haptic.Tap,
                    )
                    .then(if (index == 0) Modifier.breathe(clock, reveal + 700) else Modifier),
            ) {
                Text(
                    "${index + 1}",
                    style = huge(size * 0.42f),
                    color = accent,
                    modifier = Modifier.padding(end = 8.dp, bottom = 6.dp),
                )
                BasicText(
                    genre.title.replaceFirstChar { it.titlecase() },
                    style = huge(size).copy(lineHeight = 0.95.em, color = if (index == 0) accent else Color.White),
                    maxLines = 1,
                    softWrap = false,
                    autoSize = TextAutoSize.StepBased(minFontSize = size * 0.45f, maxFontSize = size, stepSize = 1.sp),
                )
            }
        }
    }
    Spacer(Modifier.weight(1f))
}

@Composable
internal fun ColumnScope.ArtistReveal(year: ReplayYear, accent: Color, confetti: List<Color>) {
    val clock = LocalSlideClock.current
    val summary = year.data.summary
    val reveal = YearSlide.ARTIST_REVEAL.revealAtMs
    val top = summary.artists.firstOrNull() ?: return
    SetupLine(stringResource(R.string.replay_year_artist_start))
    Box(Modifier.fillMaxWidth().weight(1f), contentAlignment = Alignment.Center) {
        val runners = summary.artists.drop(1).take(4).reversed()
        val step = if (runners.isEmpty()) 0L else ((reveal - 1_500L) / runners.size).coerceAtMost(420L)
        runners.forEachIndexed { index, artist ->
            val rank = runners.size - index + 1
            val from = 1_500L + index * step
            clock.beat(from + step / 2, Haptic.Tap)
            Text(
                "#$rank  ${artist.title}",
                style = huge(34.sp).copy(letterSpacing = (-1).sp),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                color = Color.White.copy(alpha = 0.9f),
                modifier = Modifier.graphicsLayer {
                    val t = clock.elapsed()
                    val p = window(t, from, step.coerceAtLeast(1))
                    alpha = if (p <= 0f || p >= 1f) 0f else sin(p * PI.toFloat())
                    if (!clock.reduceMotion) {
                        val s = 0.7f + 0.5f * p
                        scaleX = s
                        scaleY = s
                    }
                },
            )
        }
        OrbitRings(start = reveal, color = accent, modifier = Modifier.size(300.dp))
        Burst(at = reveal + 380, colors = confetti, modifier = Modifier.size(340.dp))
        Cover(
            url = top.artworkUrl,
            fallbackText = top.title,
            size = 210.dp,
            shape = CircleShape,
            px = HEADER_ART_PX,
            elevated = true,
            modifier = Modifier
                .breathe(clock, reveal + 900)
                .slam(clock, reveal, from = 2.4f),
        )
    }
    KineticText(listOf(HeadlineRun(top.title, bold = true)), start = reveal + 420, style = huge(46.sp).copy(letterSpacing = (-1.5).sp))
    Spacer(Modifier.height(8.dp))
    Text(
        stringResource(R.string.replay_year_minutes_together, grouped(top.ms / 60_000)) +
            "  ·  " + pluralStringResource(R.plurals.replay_play_count, top.plays, grouped(top.plays.toLong())),
        style = Detail,
        modifier = Modifier.enter(clock, reveal + 900),
    )
}

@Composable
internal fun ColumnScope.SongReveal(year: ReplayYear, accent: Color, confetti: List<Color>) {
    val clock = LocalSlideClock.current
    val reveal = YearSlide.SONG_REVEAL.revealAtMs
    val top = year.data.summary.songs.firstOrNull() ?: return
    val song = top.song
    SetupLine(stringResource(R.string.replay_year_song_start))
    Box(Modifier.fillMaxWidth().weight(1f), contentAlignment = Alignment.Center) {
        Box(
            Modifier
                .size(230.dp)
                .graphicsLayer {
                    val t = clock.elapsed()
                    alpha = 1f - window(t, reveal - 120, 160)
                    if (!clock.reduceMotion) {
                        val s = 0.92f + 0.05f * sin(t / 180f)
                        scaleX = s
                        scaleY = s
                        rotationZ = sin(t / 260f) * 3f
                    }
                }
                .background(Color.White.copy(alpha = 0.14f), RoundedCornerShape(10.dp)),
            contentAlignment = Alignment.Center,
        ) {
            Text("?", style = huge(110.sp), color = Color.White.copy(alpha = 0.75f))
        }
        OrbitRings(start = reveal, color = accent, modifier = Modifier.size(320.dp))
        Burst(at = reveal + 300, colors = confetti, modifier = Modifier.size(360.dp), seed = 11)
        Cover(
            url = song.thumbnailUrl,
            fallbackText = song.title,
            size = 236.dp,
            shape = RoundedCornerShape(10.dp),
            px = HEADER_ART_PX,
            elevated = true,
            modifier = Modifier
                .breathe(clock, reveal + 900)
                .graphicsLayer {
                    if (clock.reduceMotion) return@graphicsLayer
                    rotationY = 90f * (1f - easeOutCubic(window(clock.elapsed(), reveal, 420)))
                    cameraDistance = 14f * density
                }
                .slam(clock, reveal, from = 1.8f),
        )
    }
    for (i in 1..song.title.length.coerceAtMost(TYPED_FELT)) clock.beat(reveal + TYPE_DELAY + i * TYPE_MS, Haptic.Tick)
    val typed by remember(song.title, clock) {
        derivedStateOf {
            if (clock.reduceMotion) return@derivedStateOf song.title.length
            ((clock.elapsed() - reveal - TYPE_DELAY) / TYPE_MS).toInt().coerceIn(0, song.title.length)
        }
    }
    Text(
        song.title.take(typed),
        style = huge(42.sp).copy(letterSpacing = (-1.2).sp),
        maxLines = 2,
        overflow = TextOverflow.Ellipsis,
    )
    Text(
        song.artist,
        style = Detail.copy(fontSize = 21.sp),
        color = accent,
        modifier = Modifier.enter(clock, reveal + 600),
    )
    Spacer(Modifier.height(6.dp))
    Text(
        pluralStringResource(R.plurals.replay_year_played_times, top.plays, grouped(top.plays.toLong())),
        style = Detail,
        modifier = Modifier.enter(clock, reveal + 900),
    )
}
