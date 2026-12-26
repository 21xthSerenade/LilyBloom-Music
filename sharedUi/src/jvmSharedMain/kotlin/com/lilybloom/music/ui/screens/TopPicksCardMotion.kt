package com.lilybloom.music.ui.screens

import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyListLayoutInfo
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.foundation.gestures.ScrollableState
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.lilybloom.music.data.canvas.CanvasArtwork
import com.lilybloom.music.data.canvas.CanvasSource
import com.lilybloom.music.ui.AppUi
import com.lilybloom.music.ui.player.CanvasArtworkPlayer
import com.lilybloom.music.ui.player.PlayerSettings
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import com.lilybloom.music.data.model.TopPick
import com.lilybloom.music.sharedui.resources.*

/** Where a card's Apple Music clip comes from: [lookup]. */
internal class CardMotionSource(val key: Any, val lookup: suspend () -> CanvasArtwork?)

/** The artist's own looping clip, for the cards that show their face. */
internal fun TopPick.artistMotion(): CardMotionSource? {
    val channel = artistBrowseId ?: return null
    val name = artistName ?: return null
    return CardMotionSource(channel) { AppUi.host.artistMotion(channel, name) }
}

/** A card's clip over the still it sits on. */
@Composable
internal fun CardMotion(
    source: CardMotionSource?,
    modifier: Modifier,
    bottomFade: Float = 0f,
    onCover: (Float) -> Unit = {},
) {
    if (source == null || !LocalArtworkImages.current) return
    val disableSpotifyCanvas by PlayerSettings.disableSpotifyCanvas.collectAsStateWithLifecycle()
    val resolvedClip by produceState<CanvasArtwork?>(null, source.key, disableSpotifyCanvas) {
        if (disableSpotifyCanvas && value?.source == CanvasSource.SPOTIFY) value = null
        value = source.lookup()
    }
    val clip = resolvedClip?.takeIf { !disableSpotifyCanvas || it.source != CanvasSource.SPOTIFY }
    val slot = LocalClipSlot.current
    val reportFound by rememberUpdatedState(slot?.onClipFound)
    val found = clip != null
    // Keyed on the slot too: refreshed picks hand the card a new
    // slot over a fresh has-clip map, and reporting only on a found
    // change left that map empty, so no card could ever own the
    // row's clip again.
    DisposableEffect(found, slot) {
        reportFound?.invoke(found)
        onDispose { reportFound?.invoke(false) }
    }
    val canvas = clip ?: return
    val motion = LocalArtworkMotion.current
    val visibility = LocalCardVisibility.current
    // Read here, in the clip's own composition, so the owner changing or the
    // card leaving the window recomposes this clip and not the whole card.
    val mayPlay = slot?.mayPlay?.invoke() != false &&
        visibility?.anyVisible?.value != false
    val scrolling = LocalArtworkScrolling.current
    var mounted by remember { mutableStateOf(false) }
    LaunchedEffect(motion, mayPlay, scrolling) {
        when {
            !mayPlay -> mounted = false
            motion -> if (!mounted) {
                delay(CLIP_START_DELAY_MS)
                snapshotFlow { scrolling() }.first { !it }
                mounted = true
            }
            else -> {
                delay(CLIP_RELEASE_DELAY_MS)
                mounted = false
            }
        }
    }
    if (!mounted) return
    CanvasArtworkPlayer(
        canvas = canvas,
        isPlaying = true,
        modifier = modifier,
        bottomFade = bottomFade,
        onCoverChanged = onCover,
        pausedForTransition = !motion || scrolling(),
    )
}

/** How long a card waits, once nothing stands in its clip's way. */
private const val CLIP_START_DELAY_MS = 400L

/** How long a clip stays paused and mounted once the page stops being looked at before its. */
private const val CLIP_RELEASE_DELAY_MS = 1_000L

/** The cover size the backdrop is cut from: it ends up 48px wide. */
internal const val BACKDROP_SOURCE_PX = 160

/** Whether Top Picks' and Find Your Mood's artwork may move. */
val LocalArtworkMotion = compositionLocalOf { true }

/** Whether the page, or the row the artwork sits in. */
val LocalArtworkScrolling = staticCompositionLocalOf<() -> Boolean> { { false } }

/** [content], with [state]'s scrolling added to what [LocalArtworkScrolling] answers. */
@Composable
internal fun PausedWhileScrolling(state: ScrollableState, content: @Composable () -> Unit) {
    val outer = LocalArtworkScrolling.current
    val scrolling = remember(outer, state) { { outer() || state.isScrollInProgress } }
    CompositionLocalProvider(LocalArtworkScrolling provides scrolling, content = content)
}

/**
 * One card's share of its row's clip: whether it [mayPlay], asked rather than
 * handed over as a value, so a new owner does not recompose every card in
 * the row or replace the slot each card already holds.
 */
internal class ClipSlot(val mayPlay: () -> Boolean, val onClipFound: (Boolean) -> Unit)

/**
 * Where a card stands in the window, as two thresholds rather than a
 * fraction: written from layout on every scroll frame, read only by the
 * card's motion, so scrolling itself recomposes nothing and a threshold
 * crossing recomposes only what starts or stops.
 */
internal class CardVisibility {
    val anyVisible = mutableStateOf(false)
    val mostlyVisible = mutableStateOf(false)

    fun update(any: Boolean, mostly: Boolean) {
        if (anyVisible.value != any) anyVisible.value = any
        if (mostlyVisible.value != mostly) mostlyVisible.value = mostly
    }
}

/** The card's [CardVisibility], or null outside a card that reports one. */
internal val LocalCardVisibility = compositionLocalOf<CardVisibility?> { null }

/** The card's [ClipSlot], or null outside a row that shares one out. */
internal val LocalClipSlot = compositionLocalOf<ClipSlot?> { null }

/** Which of the cards with a clip the row's slot goes to: the one most fully in view. */
internal fun clipOwner(layout: LazyListLayoutInfo, hasClip: Map<Int, Boolean>): Int {
    val start = layout.viewportStartOffset
    val end = layout.viewportEndOffset
    return layout.visibleItemsInfo
        .filter { hasClip[it.index] == true && it.size > 0 }
        .maxByOrNull { (minOf(it.offset + it.size, end) - maxOf(it.offset, start)).toFloat() / it.size }
        ?.index ?: -1
}
