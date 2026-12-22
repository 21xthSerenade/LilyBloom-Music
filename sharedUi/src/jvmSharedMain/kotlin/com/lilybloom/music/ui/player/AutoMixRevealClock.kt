package com.lilybloom.music.ui.player

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.withFrameNanos
import com.lilybloom.music.playback.AutoMixVisualPhase
import com.lilybloom.music.playback.AutoMixVisualState
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map

/** A display-frame clock for the AutoMix reveal. */
internal object AutoMixRevealClock {
    private val frame = mutableLongStateOf(0L)
    private var shownGeneration = Long.MIN_VALUE
    private var shown = 0f

    /** [sampled] is the caller's own reading of the same generation's progress. */
    fun progress(state: AutoMixVisualState?, sampled: Float): Float {
        val now = frame.longValue
        if (now == 0L || state == null || !state.mixActive || state.artworkWindow == null) return sampled
        val at = maxOf(sampled, state.artworkProgressAt(now))
        if (state.generation != shownGeneration) {
            shownGeneration = state.generation
            shown = 0f
        }
        shown = maxOf(shown, at)
        return shown
    }

    fun revealing(state: AutoMixVisualState?): Boolean =
        state != null && state.phase == AutoMixVisualPhase.MIXING && state.artworkWindow != null &&
            state.artworkProgress < 1f

    suspend fun tick() {
        while (true) withFrameNanos { frame.longValue = it }
    }
}

/** Run the reveal's frame clock while a window is open. */
@Composable
internal fun AutoMixRevealClockEffect() {
    val feed = PlayerPlatform.host.autoMixVisualState ?: return
    LaunchedEffect(feed) {
        feed.map { AutoMixRevealClock.revealing(it) }.distinctUntilChanged().collectLatest { running ->
            if (running) AutoMixRevealClock.tick()
        }
    }
}
