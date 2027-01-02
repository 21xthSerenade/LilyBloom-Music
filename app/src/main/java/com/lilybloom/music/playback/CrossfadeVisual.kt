package com.lilybloom.music.playback

import android.os.SystemClock
import android.util.Log
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.common.Timeline
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.ExoPlayer
import com.lilybloom.music.data.listentogether.ListenTogether
import com.lilybloom.music.data.settings.AppSettings
import com.lilybloom.music.data.settings.MixBlend
import com.lilybloom.music.data.settings.MixDeck
import com.lilybloom.music.data.settings.MixTransitionView
import com.lilybloom.music.playback.audio.bitperfect.BitPerfectOutput
import com.lilybloom.music.data.settings.SmartAnalysis
import com.lilybloom.music.data.settings.TrackAnalysisState
import com.lilybloom.music.data.settings.TransitionWindow
import com.lilybloom.music.data.lyrics.LyricLine
import com.lilybloom.music.data.model.QueueEntryIdentity
import com.lilybloom.music.playback.loopmix.LoopMixPort
import com.lilybloom.music.playback.loopmix.LoopMixRenderer
import com.lilybloom.music.playback.loopmix.LoopMixSession
import com.lilybloom.music.playback.loopmix.LoopRegion
import com.lilybloom.music.playback.smart.CrossfadeMode
import com.lilybloom.music.playback.smart.LoopMix
import com.lilybloom.music.playback.smart.FILTER_ECHO_AT
import com.lilybloom.music.playback.smart.FilterTransitionVariant
import com.lilybloom.music.playback.smart.MixWaveform
import com.lilybloom.music.playback.smart.TrackAnalysis
import com.lilybloom.music.playback.smart.TransitionPlan
import com.lilybloom.music.playback.smart.TransitionStyle
import com.lilybloom.music.playback.smart.TransitionTrackInfo
import com.lilybloom.music.playback.smart.echoTailSeconds
import com.lilybloom.music.playback.smart.planTransition
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.ceil
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.pow
import kotlin.math.round
import kotlin.math.roundToInt
import kotlin.math.roundToLong
import kotlin.math.sin
import java.util.Locale
import com.lilybloom.music.playback.CrossfadeController.Phase
import com.lilybloom.music.playback.CrossfadeController.Companion.TAG


internal fun CrossfadeController.armAutoMixVisual(out: ExoPlayer, into: ExoPlayer, nextIndex: Int, items: List<MediaItem>) {
    fun trackAt(index: Int): AutoMixVisualTrack? {
        val item = items.getOrNull(index) ?: return null
        val entryId = item.queueEntryId
        val ordinal = (0 until index).count {
            val prior = items[it]
            prior.mediaId == item.mediaId && prior.queueEntryId == entryId
        }
        return AutoMixVisualTrack(
            QueueEntryIdentity(item.mediaId, entryId, ordinal),
            index,
            item.mediaMetadata.artworkUri?.toString(),
        )
    }
    val from = trackAt(out.currentMediaItemIndex) ?: return
    val to = trackAt(nextIndex) ?: return
    visualQueue = items
    visualCurrentIndex = from.armedIndex
    visualGeneration = AutoMixVisualFeed.arm(from, to)
    out.addListener(visualDeckErrors)
    into.addListener(visualDeckErrors)
}

internal fun CrossfadeController.clearAutoMixVisual() {
    if (visualGeneration == null) return
    cancelAutoMixVisual()
    outgoing?.removeListener(visualDeckErrors)
    incoming?.removeListener(visualDeckErrors)
    visualGeneration = null
    visualQueue = emptyList()
    visualCurrentIndex = C.INDEX_UNSET
}

internal fun CrossfadeController.sameVisualQueueItem(expected: MediaItem, actual: MediaItem?): Boolean =
    actual != null && expected == actual && expected.queueEntryId == actual.queueEntryId &&
        expected.queueTier == actual.queueTier

/** The session player ran off the end of its track, unheld. */
internal fun CrossfadeController.ranOutBeforeHandoff() {
    if (handedOff) return
    when (phase) {
        Phase.ARMING, Phase.LOOP_ARMING, Phase.LOOP_RUNNING -> bail()
        Phase.FADING -> {
            val out = outgoing ?: return bail()
            val into = incoming ?: return bail()
            Log.d(TAG, "outgoing ran on into the next track before the handoff")
            out.volume = 0f
            handOff(out, into)
        }
        else -> Unit
    }
}
