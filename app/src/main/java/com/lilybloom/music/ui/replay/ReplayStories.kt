package com.lilybloom.music.ui.replay

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.PagerState
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.automirrored.rounded.VolumeOff
import androidx.compose.material.icons.automirrored.rounded.VolumeUp
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.lilybloom.music.R
import com.lilybloom.music.data.settings.AppSettings
import com.lilybloom.music.data.stats.ReplaySummary
import com.lilybloom.music.ui.player.MeshGradientBackground
import com.lilybloom.music.ui.player.MeshPalette
import com.lilybloom.music.ui.player.rememberArtworkColors
import com.lilybloom.music.ui.replay.year.BestPart
import com.lilybloom.music.ui.replay.year.BestPartStart
import com.lilybloom.music.ui.replay.year.BestParts
import com.lilybloom.music.ui.replay.year.YearClipPlayer
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit

/** The Replay as a run of full-screen cards you tap through. */
@Composable
fun ReplayStories(
    summary: ReplaySummary,
    start: ReplayStoryPage,
    onClose: () -> Unit,
    /** Shares the card that was on screen when the button was pressed. */
    onShare: (ReplayStoryPage) -> Unit,
    /** Holds the clock while something is up in front of the story. */
    paused: Boolean = false,
) {
    val pages = remember(summary) {
        ReplayStoryPage.ordered.filter { page ->
            when (page) {
                ReplayStoryPage.ALBUMS -> summary.albums.isNotEmpty()
                ReplayStoryPage.GENRES -> summary.genres.isNotEmpty()
                else -> true
            }
        }
    }
    val pagerState = rememberPagerState(
        initialPage = pages.indexOf(start).coerceAtLeast(0),
        pageCount = { pages.size },
    )
    val scope = rememberCoroutineScope()
    var held by remember { mutableStateOf(false) }
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    val lifecycleState by lifecycle.currentStateFlow.collectAsStateWithLifecycle()
    val hidden = !lifecycleState.isAtLeast(Lifecycle.State.STARTED)
    val progress = remember { Animatable(0f) }
    val current by remember { derivedStateOf { pagerState.settledPage } }

    /** Where a tap sends the story. */
    fun goTo(target: Int, animate: Boolean) {
        val next = target.coerceIn(0, pages.lastIndex)
        scope.launch {
            progress.snapTo(0f)
            if (animate) pagerState.animateScrollToPage(next) else pagerState.scrollToPage(next)
        }
    }

    fun step(forward: Boolean) {
        val currentPage = pagerState.settledPage
        if (forward && currentPage == pages.lastIndex) {
            scope.launch { onClose() }
            return
        }
        goTo(currentPage + if (forward) 1 else -1, animate = false)
    }

    LaunchedEffect(current) { progress.snapTo(0f) }
    LaunchedEffect(current, held, paused, hidden) {
        if (held || paused || hidden) return@LaunchedEffect
        if (current == pages.lastIndex) {
            progress.animateTo(1f, tween(PAGE_MILLIS.toInt(), easing = LinearEasing))
            scope.launch { onClose() }
            return@LaunchedEffect
        }
        val remaining = ((1f - progress.value) * PAGE_MILLIS).toInt().coerceAtLeast(0)
        progress.animateTo(1f, tween(remaining, easing = LinearEasing))
        goTo(current + 1, animate = true)
    }


    val page = pages.getOrElse(current) { ReplayStoryPage.INTRO }
    val artwork = summary.storyArtwork(page)
    val palette = rememberArtworkColors(artwork).rotated(storyHue(page))
    val accent = storyAccent(palette)
    val reduceMotion by AppSettings.reduceAnimation.collectAsStateWithLifecycle()
    val context = LocalContext.current
    var muted by remember { mutableStateOf(false) }
    val clipPlayer = remember { YearClipPlayer(context.applicationContext, scope) }
    DisposableEffect(clipPlayer) { onDispose { clipPlayer.release() } }
    LaunchedEffect(muted) { clipPlayer.muted = muted }
    LaunchedEffect(held, paused, hidden) { clipPlayer.hold(held || paused || hidden) }
    val clipStarts = remember { mutableStateMapOf<String, BestPartStart>() }
    LaunchedEffect(summary) {
        val songs = pages.mapNotNull { summary.storySong(it) }.distinctBy { it.videoId }
        val gate = Semaphore(3)
        songs.forEach { song ->
            BestParts.known(song.videoId)?.let { clipStarts[song.videoId] = it }
            launch {
                if (song.videoId !in clipStarts) {
                    gate.withPermit {
                        clipStarts[song.videoId] = BestParts.startFor(context.applicationContext, song)
                    }
                }
            }
        }
    }
    LaunchedEffect(current, summary, hidden) {
        if (hidden) return@LaunchedEffect
        val song = summary.storySong(page)
        val start = song?.let { clipStarts[it.videoId] ?: BestParts.known(it.videoId) }
            ?: BestPartStart(BestPart.fallbackMs(0), BestPartStart.Source.FALLBACK)
        clipPlayer.play(song?.let { clipPlayer.clipFor(it, start.startMs) })
        pages.getOrNull(current + 1)?.let { nextPage ->
            delay(1_200L)
            if (hidden) return@LaunchedEffect
            val nextSong = summary.storySong(nextPage)
            val nextStart = nextSong?.let { clipStarts[it.videoId] ?: BestParts.known(it.videoId) }
                ?: BestPartStart(BestPart.fallbackMs(0), BestPartStart.Source.FALLBACK)
            clipPlayer.prime(nextSong?.let { clipPlayer.clipFor(it, nextStart.startMs) })
        }
    }

    Box(
        Modifier
            .fillMaxSize()
            .background(Color(0xFF17171A)),
    ) {
        Stage(
            pages = pages,
            pagerState = pagerState,
            summary = summary,
            current = current,
            progress = progress,
            onHold = { held = it },
            onStep = ::step,
            onClose = onClose,
            onShare = onShare,
            palette = palette,
            accent = accent,
            reduceMotion = reduceMotion,
            page = page,
            muted = muted,
            onMute = { muted = !muted },
        )
    }
}

/** The full-screen story card. */
@Composable
private fun Stage(
    pages: List<ReplayStoryPage>,
    pagerState: PagerState,
    summary: ReplaySummary,
    current: Int,
    progress: Animatable<Float, *>,
    onHold: (Boolean) -> Unit,
    onStep: (Boolean) -> Unit,
    onClose: () -> Unit,
    onShare: (ReplayStoryPage) -> Unit,
    palette: MeshPalette,
    accent: Color,
    reduceMotion: Boolean,
    page: ReplayStoryPage,
    muted: Boolean,
    onMute: () -> Unit,
) {
    Box(
        Modifier
            .fillMaxSize()
            .background(Color(0xFF17171A))
            .pointerInput(Unit) {
                detectTapGestures(
                    onPress = {
                        onHold(true)
                        tryAwaitRelease()
                        onHold(false)
                    },
                    onLongPress = {},
                    onTap = { offset -> onStep(offset.x >= size.width * BACK_ZONE) },
                )
            },
    ) {
        MeshGradientBackground(palette = palette, trackKey = page.name, animated = !reduceMotion, continuous = !reduceMotion)
        StoryDecor(index = page.ordinal, accent = accent, reduceMotion = reduceMotion)
        Box(
            Modifier
                .fillMaxSize()
                .background(
                    Brush.verticalGradient(
                        0.0f to Color.Black.copy(alpha = 0.45f),
                        0.35f to Color.Black.copy(alpha = 0.10f),
                        1.0f to Color.Black.copy(alpha = 0.34f),
                    ),
                ),
        )

        HorizontalPager(state = pagerState, modifier = Modifier.fillMaxSize()) { index ->
            StoryPage(
                page = pages[index],
                summary = summary,
                accent = accent,
                reduceMotion = reduceMotion,
                onShare = onShare,
            )
        }

        StoryChrome(
            label = summary.localizedLabel(LocalContext.current),
            count = pages.size,
            current = current,
            progress = progress.value,
            onClose = onClose,
            muted = muted,
            onMute = onMute,
        )
    }
}

/** The furniture that doesn't move between cards: the cross, the run of progress segments. */
@Composable
internal fun StoryChrome(
    label: String,
    count: Int,
    current: Int,
    progress: Float,
    onClose: () -> Unit,
    muted: Boolean = false,
    onMute: (() -> Unit)? = null,
) {
    Column(
        Modifier
            .fillMaxWidth()
            .statusBarsPadding()
            .padding(horizontal = 20.dp),
    ) {
        Row(Modifier.fillMaxWidth().padding(top = 10.dp), horizontalArrangement = Arrangement.End) {
            if (onMute != null) {
                Icon(
                    imageVector = if (muted) Icons.AutoMirrored.Rounded.VolumeOff else Icons.AutoMirrored.Rounded.VolumeUp,
                    contentDescription = stringResource(if (muted) R.string.replay_year_unmute else R.string.replay_year_mute),
                    tint = Color.White,
                    modifier = Modifier
                        .size(34.dp)
                        .clip(CircleShape)
                        .background(Color.White.copy(alpha = 0.16f))
                        .border(1.dp, Color.White.copy(alpha = 0.24f), CircleShape)
                        .clickable(onClick = onMute)
                        .padding(6.dp),
                )
                Spacer(Modifier.width(8.dp))
            }
            Icon(
                imageVector = Icons.Rounded.Close,
                contentDescription = stringResource(R.string.close_replay),
                tint = Color.White,
                modifier = Modifier
                    .size(34.dp)
                    .clip(CircleShape)
                    .background(Color.White.copy(alpha = 0.16f))
                    .border(1.dp, Color.White.copy(alpha = 0.24f), CircleShape)
                    .clickable(onClick = onClose)
                    .padding(6.dp),
            )
        }
        Spacer(Modifier.height(6.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
            repeat(count) { index ->
                Segment(
                    fraction = when {
                        index < current -> 1f
                        index > current -> 0f
                        else -> progress
                    },
                    modifier = Modifier.weight(1f),
                )
            }
        }
        Spacer(Modifier.height(14.dp))
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(
                text = if (label.length == 4 && label.all { it.isDigit() }) {
                    "Replay ${label.takeLast(2)}"
                } else {
                    "Replay · $label"
                },
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.W700,
                color = Color.White,
                modifier = Modifier.weight(1f),
            )
            Icon(
                painter = painterResource(R.drawable.ic_lily_white),
                contentDescription = null,
                tint = Color.White.copy(alpha = 0.9f),
                modifier = Modifier.size(width = 26.dp, height = 17.dp),
            )
            Spacer(Modifier.width(7.dp))
            Text(
                text = "LilyBloom Music",
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.W700,
                color = Color.White.copy(alpha = 0.9f),
            )
        }
    }
}

@Composable
internal fun Segment(fraction: Float, modifier: Modifier = Modifier) {
    Box(
        modifier
            .height(2.5.dp)
            .clip(RoundedCornerShape(2.dp))
            .background(Color.White.copy(alpha = 0.28f)),
    ) {
        Box(
            Modifier
                .fillMaxWidth(fraction.coerceIn(0f, 1f))
                .height(2.5.dp)
                .background(Color.White),
        )
    }
}
