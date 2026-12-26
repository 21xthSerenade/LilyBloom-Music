package com.lilybloom.music.ui.player

import com.lilybloom.music.sharedui.resources.*

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.core.MutableTransitionState
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyItemScope
import androidx.compose.foundation.lazy.LazyListScope

import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.setValue
import kotlinx.coroutines.flow.first
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.heading
import com.lilybloom.music.data.model.QueueTier
import com.lilybloom.music.data.model.Song

/** One track in [InlineQueue], and where it sits in the player's timeline. */
internal data class QueueTrack(
    val timelineIndex: Int,
    val song: Song,
    val key: String,
    val uniqueEntryId: String? = null,
    val uniqueSongReference: Boolean = false,
)

/** Native snapshots can copy metadata, but must retain a unique occurrence id. */
internal fun QueueTrack.sameEntryAs(other: QueueTrack): Boolean =
    if (uniqueEntryId != null && other.uniqueEntryId != null) {
        uniqueEntryId == other.uniqueEntryId && song.videoId == other.song.videoId
    } else {
        uniqueSongReference && other.uniqueSongReference && song === other.song
    }

/** A queue row the user tapped to play, and where it sat in the viewport. */
internal class QueueTap(val track: QueueTrack, val viewportOffset: Int, val fromHistory: Boolean) {
    /** Whether [playing] is the tapped entry, possibly after a jump re-created it. */
    fun matches(playing: QueueTrack): Boolean = track.sameEntryAs(playing) ||
        (track.song.videoId == playing.song.videoId && track.song.queueEntryId == playing.song.queueEntryId)
}

/** The groups a queue row can be dragged within; a drag never leaves its own. */
internal enum class QueueSection { USER, CONTEXT, AUTOPLAY }

/** Current-track metadata and the sections displayed by [InlineQueue] in running order. */
internal class QueueTracks(
    val nowPlaying: QueueTrack?,
    val user: List<QueueTrack>,
    val context: List<QueueTrack>,
    val autoplay: List<QueueTrack>,
    val history: List<QueueTrack> = emptyList(),
) {
    operator fun get(section: QueueSection): List<QueueTrack> = when (section) {
        QueueSection.USER -> user
        QueueSection.CONTEXT -> context
        QueueSection.AUTOPLAY -> autoplay
    }

    companion object {
        val EMPTY = QueueTracks(null, emptyList(), emptyList(), emptyList())
    }
}

internal fun splitQueue(queue: List<Song>, currentIndex: Int, showHistory: Boolean = false): QueueTracks {
    if (currentIndex !in queue.indices) return QueueTracks.EMPTY
    val seen = HashMap<String, Int>()
    val occurrence = IntArray(queue.size) { i ->
        val id = queue[i].videoId
        seen.getOrDefault(id, 0).also { seen[id] = it + 1 }
    }
    val usedKeys = HashSet<String>()
    val entryCounts = queue.mapNotNull { it.queueEntryId }.groupingBy { it }.eachCount()
    val referenceCounts = java.util.IdentityHashMap<Song, Int>()
    queue.forEach { referenceCounts[it] = (referenceCounts[it] ?: 0) + 1 }
    fun track(index: Int, prefix: String): QueueTrack {
        val song = queue[index]
        val base = prefix + "_" + (song.queueEntryId ?: "${song.videoId}#${occurrence[index]}")
        var key = base
        var repeat = 1
        while (!usedKeys.add(key)) key = base + "~" + repeat++
        return QueueTrack(
            index, song, key,
            uniqueEntryId = song.queueEntryId?.takeIf { entryCounts[it] == 1 },
            uniqueSongReference = referenceCounts[song] == 1,
        )
    }
    val user = ArrayList<QueueTrack>()
    val context = ArrayList<QueueTrack>()
    val autoplay = ArrayList<QueueTrack>()
    for (index in currentIndex + 1 until queue.size) {
        when (queue[index].queueTier) {
            QueueTier.USER_QUEUE -> user += track(index, "user")
            QueueTier.CONTEXT -> context += track(index, "context")
            QueueTier.AUTOPLAY -> autoplay += track(index, "autoplay")
        }
    }
    val history = if (showHistory) (0 until currentIndex).map { track(it, "history") } else emptyList()
    return QueueTracks(track(currentIndex, "np"), user, context, autoplay, history)
}

/** Heading visibility is owned by its live slot, never a detached lazy exit layer. */
internal fun LazyItemScope.queueMotion(reduceAnimation: Boolean, animatePlacement: Boolean): Modifier =
    if (reduceAnimation) Modifier else Modifier.animateItem(
        fadeInSpec = queueHeadingTween(),
        fadeOutSpec = null,
        placementSpec = if (animatePlacement) QUEUE_ROW_MOTION else null,
    )

/** Keep hidden headings only after a visible section. */
internal fun LazyListScope.queueHeadingItem(
    key: String,
    visible: Boolean,
    reduceAnimation: Boolean,
    hasPreviousSection: Boolean,
    visibility: MutableTransitionState<Boolean>? = null,
    content: @Composable () -> Unit,
) {
    if (!hasPreviousSection && visibility == null) {
        if (visible) {
            item(key = key) {
                Box(Modifier.bleedHorizontally(PLAYER_GUTTER)) {
                    Box(Modifier.padding(horizontal = PLAYER_GUTTER)) { content() }
                }
            }
        }
        return
    }
    if (!hasPreviousSection && !visible && visibility?.isIdle != false) return
    item(key = key) {
        val bleed = Modifier.bleedHorizontally(PLAYER_GUTTER)
        if (visibility != null) {
            AnimatedVisibility(visibility, bleed, queueHeadingEnter, queueHeadingExit, label = key) {
                Box(Modifier.padding(horizontal = PLAYER_GUTTER)) { content() }
            }
        } else {
            AnimatedVisibility(
                visible = visible,
                modifier = bleed,
                enter = if (reduceAnimation) EnterTransition.None else queueHeadingEnter,
                exit = if (reduceAnimation) ExitTransition.None else queueHeadingExit,
                label = key,
            ) {
                Box(Modifier.padding(horizontal = PLAYER_GUTTER)) { content() }
            }
        }
    }
}

/** Lazy-list index of the first upcoming section's heading. */
internal fun upcomingStartIndex(tracks: QueueTracks, useSourceHeaders: Boolean): Int {
    if (tracks.history.isEmpty()) return 0
    val userHeading = 1 + tracks.history.size
    if (useSourceHeaders) return userHeading
    if (tracks.user.isNotEmpty()) return userHeading
    val contextHeading = userHeading + 1
    if (tracks.context.isNotEmpty()) return contextHeading
    return contextHeading + 1
}
