package com.lilybloom.music

import androidx.compose.foundation.layout.height
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.setValue
import com.lilybloom.music.data.model.LikeStatus

/** A full first screen of a native YouTube Music radio before AutoPlay tops it up. */
/** How much of an artist page's header scrolls away before the top fade begins. */

internal const val TOP_FADE_START = 0.55f

/** How much of the header's height the fade takes to reach full strength. */
internal const val TOP_FADE_RAMP = 0.3f

internal const val INITIAL_RADIO_TRACKS = 24

/** Duration of the smooth scroll-to-top animation in milliseconds. */
internal const val SCROLL_TO_TOP_DURATION_MS = 550

/** Number of items above which we treat a list as "far" and do a bounded jump near the top. */
internal const val FAR_LIST_THRESHOLD = 15

internal fun shouldSkipAfterDislike(
    previousStatus: LikeStatus,
    targetVideoId: String,
    currentVideoId: String?,
): Boolean = previousStatus != LikeStatus.DISLIKE && targetVideoId == currentVideoId

/** [shown] keeps [page]'s own order: every entry is the page's, in the page's sequence. */
internal fun inPageOrder(shown: List<String>, page: List<String>): Boolean {
    val rest = page.iterator()
    return shown.all { key -> rest.asSequence().any { it == key } }
}

/** The tracks a release page's own menu can act on as they stand. */
internal fun <T> loadedWhole(songs: List<T>, continuation: String?): List<T> =
    if (continuation == null) songs else emptyList()
