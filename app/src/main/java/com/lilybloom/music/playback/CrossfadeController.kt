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

/** A real crossfade: two tracks audible at once, the outgoing one falling as the incoming one
 * rises, the way Spotify and Apple Music do it. */
@UnstableApi
class CrossfadeController(
    private val scope: CoroutineScope,
    /** The player backing the session right now. Moves at every [onHandoff]. */
    private val active: () -> ExoPlayer,
    /** The idle player, which the next transition will load the incoming track onto. */
    private val standby: () -> ExoPlayer,
    /** Moves the session onto the player that has just started the incoming track: the
     * MediaSession's player, audio focus, the service's listeners and everything it books against
     * a track change. */
    private val onHandoff: (outgoing: ExoPlayer, incoming: ExoPlayer) -> Unit,
    /** Stored Automix analysis for a media item, or an empty [TrackAnalysis] when there is none
     * yet. */
    private val analysisFor: (MediaItem) -> TrackAnalysis = { TrackAnalysis() },
    /** Queues background analysis for a media item that will soon need it. Cheap to call on every
     * tick: a track already analysed, already in flight, or not yet fully cached is a no-op. */
    private val requestAnalysis: (MediaItem, Long) -> Unit = { _, _ -> },
    /** The low-pass and high-pass riding each side of a transition. This is what makes a plan's
     * [com.lilybloom.music.playback.smart.TransitionPlan.transitionStyle] audible rather than
     * advisory: see [rideFilters]. */
    private val filters: TransitionFilters = TransitionFilters.None,
    /**
     * Whether a decode and inference for a media item is running right now.
     * Only feeds the stats line — nothing about a transition waits on it.
     */
    private val analysisRunningFor: (MediaItem) -> Boolean = { false },
    /** The track about to be loaded onto the standby player, announced at the moment [begin] arms
     * rather than at the handoff. */
    private val onArmIncoming: (MediaItem, String?) -> Unit = { _, _ -> },
    /** The armed incoming item, only when AutoMix owns the overlap. */
    private val onArmAutoMixIncoming: (MediaItem) -> Unit = {},
    /** A smooth headroom trim for both players while two tracks overlap: `1 / sqrt(incomingGain +
     * outgoingGain)`, 1 otherwise. */
    private val onBlendHeadroom: (Float) -> Unit = {},
    /** True while the service is mid-swap between two versions/cuts of the current track. */
    private val versionSwapActive: () -> Boolean = { false },
    /** Invoked after [finish] has completed cleanup and returned to IDLE. */
    private val onSettled: () -> Unit = {},
    /** Whether the incoming track's audio is ready to blend into, as one more condition on showing
     * the Automix window on the seek bar. Only marks the window; arming the transition never waits
     * on it. */
    private val nextStreamReady: (MediaItem) -> Boolean = { true },
    /** A three-band waveform of a stretch of a media item — its duration in ms, then the span in
     * seconds and how many bins — for the mix popup, or null when its audio cannot be read.
     * Blocking; called off the main thread. */
    private val mixWaveform: (MediaItem, Long, Double, Double, Int) -> MixWaveform.Bands? = { _, _, _, _, _ -> null },
    /** A player's [LoopMixPort], read through its sink's role; null where there is none. */
    private val loopPortOf: (ExoPlayer) -> LoopMixPort? = { null },
    /** Stereo audio of a track for a loop mix deck: (item, duration ms, from s, to s, rate). Blocking. */
    private val loopRegion: (MediaItem, Long, Double, Double, Int) -> LoopRegion? = { _, _, _, _, _ -> null },
    /** A track's synced lyrics, for vouching a loop instrumental; null when it has none. */
    private val syncedLines: suspend (MediaItem, Long) -> List<LyricLine>? = { _, _ -> null },
    /** The loudness-normalisation gain a track plays at, so the incoming deck is levelled like its player. */
    private val loudnessGain: (String) -> Float = { 1f },
    /** The session's playhead moved on purpose during a loop mix: a loop wrap (true) or a re-anchor (false). */
    private val onMixPositionJump: (wrapped: Boolean) -> Unit = {},
) {

    private enum class Phase {
        /** Nothing in flight; watching for the next transition. */
        IDLE,

        /** The standby player is loading the incoming track and buffering to its cue point. Silent,
         * and nothing has been committed: abandoning here costs only the standby's decoder. */
        ARMING,

        /** Incoming track rising on one player, outgoing falling on the other. */
        FADING,

        /** The sleep timer is due at this track's end: the outgoing track is being faded to silence
         * on its own, over the same span an ordinary transition would have used, but nothing is
         * being loaded to follow it. See [beginSleepFadeOut]. */
        SLEEP_FADE,

        /** Something interrupted the fade; the outgoing track is being ramped away. */
        BAILING,

        /** A loop mix's decks are being built, or are built and waiting for the outgoing song's loop start. */
        LOOP_ARMING,

        /** The loop mix is playing out of the outgoing sink; the incoming player takes over at its end. */
        LOOP_RUNNING,
    }

    private var phase = Phase.IDLE

    /** The player the session was on when this transition began — the one whose track is being
     * left. */
    private var outgoing: ExoPlayer? = null

    /** The player carrying the track arriving. Becomes the session at [onHandoff]. */
    private var incoming: ExoPlayer? = null

    /** Whether [onHandoff] has run for the transition in flight, which is what decides who owns
     * what if it has to be unwound: before it, [outgoing] is the session and [incoming] is a
     * silent scratch player; after it, they have traded places. */
    private var handedOff = false

    /** How many items the queue held when the standby was loaded with a copy of it. */
    private var queuedItemCount = 0

    /**
     * The outgoing player, while it is held at the end of its own track — see
     * [holdAtEnd]. Null when nothing is held.
     */
    private var heldAtEnd: ExoPlayer? = null

    /**
     * Set by an idle tick that found a transition coming for the playing
     * track — see [holdAhead]. A tick that leaves it false lets go of any hold.
     */
    private var holdWanted = false

    /** The outgoing track's queue index when the transition armed. A player that could not be held
     * moves off it at its end, onto the very song fading in — see [ranOn]. */
    private var outgoingItemIndex = C.INDEX_UNSET

    /** Which player this class's own listener is currently attached to. */
    private var listeningTo: ExoPlayer? = null
    private var tickerJob: Job? = null

    /** Length of the transition in flight, in ms. Fixed when it begins. */
    private var fadeMs = 0L

    /** Where the fade window ends, in the session player's position ms. */
    private var fadeEndMs = 0L

    /** Which setting armed the fade in flight, so [driveFade] knows which one being switched off
     * mid-blend means "stop now" rather than misreading the other mode's control as the fade
     * having been turned off. */
    private var smartFadeActive = false

    /** Where the incoming track is cued when the lap hands the queue over, in its own timeline ms.
     * Standard fades always leave this at 0 — a plain track change starts from the top — and only
     * a Automix plan sets it to an analyzed mix-in point instead. */
    private var incomingCueTimeMs: Long = 0L

    /** The tempo-stretch ratio applied to the incoming track for the transition, stacked on top of
     * whatever [AppSettings.playbackSpeed] the listener already has set — 1.0 is a no-op. */
    private var incomingPlaybackRate: Double = 1.0

    /** Advanced Automix: the speed-up the outgoing track is brought up to before the blend, when it
     * is the slower of the pair — see [rampOutgoing]. 1.0 otherwise, and always 1.0 classically. */
    private var outgoingPlaybackRate: Double = 1.0

    /** How much faster the incoming timeline runs than the outgoing one through the blend. */
    private val mediaRatio: Double get() = incomingPlaybackRate / outgoingPlaybackRate

    /** The outgoing speed-up ramp: steps in all, one beat of outgoing media each, from [rampStartMs]. */
    private var rampSteps = 0
    private var rampStepMs = 0L
    private var rampStartMs = 0L
    private var rampStep = 0

    /** The style-specific half of the plan in flight — everything [rideFilters] needs and nothing
     * else. */
    private var render = Render()

    /** The Automix plan the transition in flight was armed from, for the mix popup; null for a standard fade. */
    private var planInFlight: TransitionPlan? = null

    /** The last reason logged for the seek bar's Automix marker showing or not, so it logs on change. */
    private var lastMarkerVerdict = ""

    /** Decoding the mix popup's waveforms for the blend in flight. */
    private var mixViewJob: Job? = null

    /** The style fields of a [com.lilybloom.music.playback.smart.TransitionPlan], separated out so
     * the standard (non-Smart) path can pass defaults without constructing a plan it never made. */
    private class Render(
        val style: TransitionStyle = TransitionStyle.EQUAL_POWER,
        val bassSwap: Boolean = false,
        bassSwapFraction: Double = 0.7,
        val filterSweep: Double = 0.0,
        val filterVariant: FilterTransitionVariant = FilterTransitionVariant.SWEEP,
        val vocalOverlap: Double = 0.0,
        /** Advanced Automix: DJ fader curves, moves on the beat, phase lock, tempo ease-back. */
        val advanced: Boolean = false,
        /** The overlap's length in outgoing beats; 0 when the grid is not trusted. */
        beats: Double = 0.0,
        lockPhase: Boolean = false,
        /** The plan's echo time; 0 for no echo out. */
        echoSeconds: Double = 0.0,
    ) {
        private val grid = if (advanced && beats >= 2.0) beats else 0.0
        val clash = vocalOverlap.coerceIn(0.0, 1.0)

        /** Echo the outgoing track out rather than fading or filtering it away. Needs the grid it repeats on. */
        val echo = grid > 0 && echoSeconds > 0.0
        val echoSecondsF = echoSeconds.toFloat()

        /** How long the repeats ring after the dry signal goes, in ms. */
        val echoTailMs = (echoTailSeconds(echoSeconds) * 1000).toFloat()

        /** Hold the two beats in phase by nudging the incoming track's speed. */
        val phaseLock = advanced && lockPhase

        val swapAt = onBeat(bassSwapFraction.coerceIn(0.05, 0.95))

        /** The low end changes hands over half a beat that ends on [swapAt]; classically, centred on it. */
        val swapWidth = if (grid > 0) SWAP_BEATS / grid else 2 * BASS_SWAP_WIDTH
        val swapFrom = if (grid > 0) swapAt - swapWidth else swapAt - BASS_SWAP_WIDTH
        val entryOpenBy = onBar(
            when (filterVariant) {
                FilterTransitionVariant.SWEEP -> ENTRY_OPEN_BY
                FilterTransitionVariant.BASS_HANDOFF -> 0.38
                FilterTransitionVariant.ECHO_RIDE -> 0.52
            },
        )
        val vocalEntryOpenBy = onBar(entryOpenBy + (VOCAL_SAFE_ENTRY_OPEN_BY - entryOpenBy) * clash)
        val blendEntryOpenBy = onBar(BLEND_ENTRY_OPEN_BY + (BLEND_ENTRY_CLASH_OPEN_BY - BLEND_ENTRY_OPEN_BY) * clash)
        val blendExitFrom = onBar(BLEND_EXIT_FROM + (BLEND_EXIT_CLASH_FROM - BLEND_EXIT_FROM) * clash)
        val filterSwapAt = onBar(
            when (filterVariant) {
                FilterTransitionVariant.SWEEP -> FILTER_BASS_SWAP_AT
                FilterTransitionVariant.BASS_HANDOFF -> 0.43
                FilterTransitionVariant.ECHO_RIDE -> 0.58
            },
        )
        val filterSwapAtF = filterSwapAt.toFloat()


        /** Where the dry outgoing signal is killed and only its echo goes on: the filter ride's
         * bass handover. The send opens across the beat before it, so what repeats is that one
         * beat — the DJ move of hitting echo on the last beat and pulling the fader. */
        val echoAt = onBar(FILTER_ECHO_AT)
        val echoFrom = if (grid > 0) echoAt - 1.0 / grid else echoAt
        val echoKill = if (grid > 0) ECHO_KILL_BEATS / grid else 0.0

        /** How much of the DJ fader curve a blend keeps: all of it for two tracks that don't sing
         * over each other, none — plain equal power — for a head-on vocal collision, where both
         * faders up would only be louder. */
        val holdFaders = (1.0 - clash).toFloat()
        val swapAtF = swapAt.toFloat()

        /** Where a held outgoing fader starts to fall: no later than the midpoint, and at least a
         * bar before the end, so no fall is ever steeper than one bar. A fader held at full to the
         * swap and then dropped in the beats left was heard as the song cutting out. */
        val fallFrom = minOf(swapAtF, 0.5f, if (grid > 0) (1.0 - 4.0 / grid).toFloat() else 0.5f)
            .coerceAtLeast(0f)

        /**
         * Where the session moves to the incoming track. Advanced: when it
         * actually takes over — the bass swap in a blend.
         */
        val handoffAt = when {
            !advanced -> HANDOFF_AT
            style == TransitionStyle.DJ_BLEND && bassSwap -> swapAtF
            style == TransitionStyle.DJ_FILTER && filterVariant == FilterTransitionVariant.BASS_HANDOFF -> filterSwapAtF
            else -> HANDOFF_AT
        }

        private fun onBeat(fraction: Double): Double =
            if (grid > 0) (round(fraction * grid) / grid).coerceIn(1.0 / grid, 1.0 - 1.0 / grid) else fraction

        private fun onBar(fraction: Double): Double =
            if (grid >= 8.0) {
                (round(fraction * grid / 4.0) * 4.0 / grid).coerceIn(4.0 / grid, 1.0 - 4.0 / grid)
            } else {
                onBeat(fraction)
            }
    }

    private var fadeStartedAt = 0L

    /** Both tracks' analyses as the blend began, for the beat the scrubber glows on — see
     * [publishBlend]. Fixed at the start, like [render], so a refining pass landing mid-blend
     * cannot move the grid under the glow. */
    private var outgoingAnalysis = TrackAnalysis()
    private var incomingAnalysis = TrackAnalysis()
    private var bailStartedAt = 0L
    private var armDeadline = 0L

    /** Length of the fade-out driven by [Phase.SLEEP_FADE], in ms. Fixed when it begins. */
    private var sleepFadeMs = 0L

    /** Where the outgoing track was when [beginSleepFadeOut] started, in its own position ms. */
    private var sleepFadeStartPositionMs = 0L

    /** The outgoing track's own volume when [beginSleepFadeOut] started, so a fade-out that begins
     * mid-ramp (rare, but a plan can be replanned right up to the moment it arms) scales from
     * where the volume actually is rather than assuming it started at full. */
    private var sleepFadeStartGain = 1f

    /** When the last transition finished, from [SystemClock.elapsedRealtime], or zero while none
     * has this session. */
    private var settledAt = 0L

    /**
     * Gain the outgoing track was at when the fade was interrupted, so the ramp
     * out starts from where it actually is rather than from full volume.
     */
    private var bailFromGain = 0f

    /** Dedupes the per-tick plan log down to one line per distinct verdict. */
    private var lastPlanVerdict = ""

    // ---- Phase lock (Advanced Automix) --------------------------------------

    /** When the speed nudge in flight ends, from [SystemClock.elapsedRealtime]; 0 when none is. */
    private var nudgeUntil = 0L

    /** No phase is measured before this: the players are settling after a start or a nudge. */
    private var lockQuietUntil = 0L

    /** Phase errors, in incoming seconds, gathered until there are enough to take a median of. */
    private val lockErrors = DoubleArray(LOCK_SAMPLES)
    private var lockCount = 0

    /** [beatAt]'s answer — seconds past the last beat, and that beat's length — without allocating. */
    private val beatScratch = DoubleArray(2)

    /** Where each side of the blend really is between the player's own reports — see [PositionClock]. */
    private val outClock = PositionClock()
    private val inClock = PositionClock()

    /** A player's position between the moments it actually reports one. */
    private class PositionClock {
        private var player: ExoPlayer? = null
        private var reported = 0L
        private var seenAt = 0L

        fun reset() {
            player = null
        }

        /** [p]'s position now, in ms. */
        fun read(p: ExoPlayer): Double {
            val now = System.nanoTime()
            val position = p.currentPosition
            if (p !== player || position != reported) {
                seenAt = if (p === player) now - HALF_TICK_NANOS else now
                player = p
                reported = position
            }
            if (!p.isPlaying) return position.toDouble()
            val since = (now - seenAt).coerceIn(0L, MAX_EXTRAPOLATION_NANOS)
            return position + since / 1e6 * p.playbackParameters.speed
        }
    }

    /** [player]'s position through whichever clock follows its side of the blend. */
    private fun positionMs(player: ExoPlayer): Double =
        if (player === incoming) inClock.read(player) else outClock.read(player)

    // ---- Tempo ease-back (Advanced Automix) --------------------------------

    /** The player still coming off a beatmatch stretch after its blend finished, or null. */
    private var easing: ExoPlayer? = null
    private var easeRate = 1.0
    private var easeStep = 0.0
    private var easeStepMs = 0L
    private var easeNextAtMs = 0L
    private var easeItemIndex = 0
    private var softSpeedJob: Job? = null

    /** True while a transition is armed or running. For callers about to do something that would
     * otherwise fight this class for the session player mid-blend — [PlaybackService]'s quality
     * upgrade is the one that does. */
    fun isTransitioning(): Boolean = phase != Phase.IDLE

    /** Applies the listener's speed without exposing AudioTrack's parameter-change click. */
    fun applyPlaybackSpeed(speed: Float) {
        if (isTransitioning()) return
        // User-controlled speed must track the slider immediately. A previous
        // gain-notch wrapper restarted for every slider emission and sounded
        // like repeated stalls while dragging.
        for (player in listOf(active(), standby()).distinct()) {
            player.setToneAwareSpeed(speed)
        }
    }

    /** How long since the last transition finished, or null while none has. For the same caller as
     * [isTransitioning], which needs a little more than that flag can give it. */
    fun msSinceTransition(): Long? =
        settledAt.takeIf { it != 0L }?.let { SystemClock.elapsedRealtime() - it }

    private var visualGeneration: Long? = null
    private var visualQueue: List<MediaItem> = emptyList()
    private var visualCurrentIndex = C.INDEX_UNSET
    private val visualDeckErrors = object : Player.Listener {
        override fun onPlayerError(error: PlaybackException) = cancelAutoMixVisual()
    }

    fun cancelAutoMixVisual() = AutoMixVisualFeed.cancel(visualGeneration)

    private fun armAutoMixVisual(out: ExoPlayer, into: ExoPlayer, nextIndex: Int, items: List<MediaItem>) {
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

    private fun clearAutoMixVisual() {
        if (visualGeneration == null) return
        cancelAutoMixVisual()
        outgoing?.removeListener(visualDeckErrors)
        incoming?.removeListener(visualDeckErrors)
        visualGeneration = null
        visualQueue = emptyList()
        visualCurrentIndex = C.INDEX_UNSET
    }

    // MediaMetadata.equals does not compare the contents of extras.
    private fun sameVisualQueueItem(expected: MediaItem, actual: MediaItem?): Boolean =
        actual != null && expected == actual && expected.queueEntryId == actual.queueEntryId &&
            expected.queueTier == actual.queueTier

    /** Raw playlist mutations can bypass the session wrapper. Allow the controller's pure append
     * reconciliation and the service's post-handoff history trim/rotation, but not a replaced or
     * reordered snapshot. Accepted user edits use the intent hook. */
    fun checkAutoMixVisualTimeline(player: ExoPlayer) {
        val visual = AutoMixVisualFeed.pending(visualGeneration) ?: return
        val index = player.currentMediaItemIndex
        val trim = visualCurrentIndex - index
        val retained = visualQueue.size - trim
        if (index !in 0 until player.mediaItemCount || trim < 0 || (!handedOff && trim != 0) ||
            retained > player.mediaItemCount || (0 until retained).any {
                !sameVisualQueueItem(visualQueue[it + trim], player.getMediaItemAt(it))
            } || (!handedOff && player.nextMediaItemIndex != visual.incoming.armedIndex)
        ) {
            cancelAutoMixVisual()
        } else {
            visualQueue = (0 until player.mediaItemCount).map(player::getMediaItemAt)
            visualCurrentIndex = index
        }
    }

    private val listener = object : Player.Listener {
        override fun onPositionDiscontinuity(
            oldPosition: Player.PositionInfo,
            newPosition: Player.PositionInfo,
            reason: Int,
        ) {
            // The listener moving the playhead is something no half-finished
            // crossfade should survive. Nothing this class does registers here
            // any more: the handoff is a role swap, not a seek.
            if (reason == Player.DISCONTINUITY_REASON_SEEK) bail()
        }

        override fun onMediaItemTransition(mediaItem: MediaItem?, reason: Int) {
            // Something replaced the queue out from under the fade — a new album, a new search
            // result — or the user seeked, so the tail still playing is a leftover of a session
            // that no longer exists.
            if (shouldBailOnTransition(reason)) {
                bail()
                return
            }
            when (reason) {
                Player.MEDIA_ITEM_TRANSITION_REASON_AUTO -> {
                    cancelAutoMixVisual()
                    ranOutBeforeHandoff()
                }
                Player.MEDIA_ITEM_TRANSITION_REASON_REPEAT -> cancelAutoMixVisual()
            }
        }

        override fun onPlayerError(error: PlaybackException) = bail()

        // The session reached the end of a track [holdAtEnd] is holding, before the handoff took
        // it off that track.
        override fun onPlayWhenReadyChanged(playWhenReady: Boolean, reason: Int) {
            if (playWhenReady || reason != Player.PLAY_WHEN_READY_CHANGE_REASON_END_OF_MEDIA_ITEM) return
            val held = heldAtEnd ?: return
            if (held !== listeningTo) return
            val into = incoming
            if (phase == Phase.FADING && !handedOff && into != null) {
                // The blend is running and the incoming track is already
                // playing under it: this is just the handoff, a little late.
                handOff(held, into)
                return
            }
            // No blend to hand to. Let the queue move on as it would have.
            releaseHold()
            if (phase == Phase.ARMING) bail()
            held.play()
        }
    }

    /** The session player ran off the end of its track, unheld, before the handoff took it off that
     * track — so it is now playing the song this transition was bringing in, from its first note,
     * on the outgoing side. */
    private fun ranOutBeforeHandoff() {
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

    /** Keeps [listener] on whichever player is the session. It has to move rather than sit on both:
     * arming loads a whole queue onto the standby, which Media3 reports as the playlist changing. */
    internal fun listenTo(target: ExoPlayer) {
        if (listeningTo === target) return
        listeningTo?.removeListener(listener)
        target.addListener(listener)
        listeningTo = target
    }

    fun start() {
        listenTo(active())
        tickerJob?.cancel()
        tickerJob = scope.launch {
            while (isActive) {
                tick()
                delay(
                    when (phase) {
                        Phase.IDLE -> IDLE_STEP_MS
                        Phase.ARMING -> ARM_STEP_MS
                        Phase.FADING -> FADE_STEP_MS
                        Phase.SLEEP_FADE -> FADE_STEP_MS
                        Phase.BAILING -> BAIL_STEP_MS
                        Phase.LOOP_ARMING -> ARM_STEP_MS
                        Phase.LOOP_RUNNING -> LOOP_STEP_MS
                    },
                )
            }
        }
    }

    fun release() {
        clearAutoMixVisual()
        tickerJob?.cancel()
        tickerJob = null
        loopBuildJob?.cancel()
        loopAlignJob?.cancel()
        loopSession?.let {
            it.outPort.disarm()
            it.inPort.disarm()
            closeLater(it.renderer)
        }
        loopSession = null
        endEase(clickless = false)
        releaseHold()
        listeningTo?.removeListener(listener)
        listeningTo = null
        active().volume = 1f
        AppSettings.smartMixInProgress.value = false
        AppSettings.smartMixBlend.value = null
        clearMixView()
        AppSettings.smartMixPreview.value = null
        filters.open()
        filters.parkEchoes()
        onBlendHeadroom(1f)
    }

    // ---- Entry points -------------------------------------------------------

    /** A skip the listener asked for: drop any blend in flight and get out of the way. Crossfade is
     * deliberately a property of tracks *running out*, not of being changed. */
    fun onSkipRequested() {
        cancelAutoMixVisual()
        if (phase != Phase.IDLE) bail()
    }

    // ---- Ticker -------------------------------------------------------------

    private fun tick() {
        if (visualGeneration != null && !AppSettings.smartFadeEnabled.value) cancelAutoMixVisual()
        // A pause has to take the other player with it, or one half of the blend carries on alone
        // over a stopped one.
        if (phase == Phase.FADING || phase == Phase.BAILING) {
            if (handedOff) {
                outgoing?.playWhenReady = incoming?.playWhenReady ?: true
            } else {
                outgoing?.playWhenReady?.let { incoming?.playWhenReady = it }
            }
        }

        // Every tick, not only when a transition can be planned. This used to live inside
        // [considerSmartTransition], which needs an idle phase, a playing player and a known
        // duration.
        publishAnalysisState()
        publishAutomixDetail()
        expireMixPreview()

        if (easing != null && phase == Phase.IDLE) driveEase()

        when (phase) {
            Phase.IDLE -> considerAutoTransition()
            Phase.ARMING -> driveArming()
            Phase.FADING -> driveFade()
            Phase.SLEEP_FADE -> driveSleepFade()
            Phase.BAILING -> driveBail()
            Phase.LOOP_ARMING -> driveLoopArming()
            Phase.LOOP_RUNNING -> driveLoopMix()
        }
    }

    /** Arms a crossfade as the playing track runs out, and holds the track's end for it ahead of
     * that — see [holdAhead]. Whatever path through [planAutoTransition] decides no transition is
     * coming lets go of the hold, which is free. */
    private fun considerAutoTransition() {
        val player = active()
        // Paused or buffering: the transition is no nearer, and a hold already
        // in place is still exactly as right as it was. The seek bar's marker
        // is the exception — see [refreshMarkerWhilePaused].
        if (!player.isPlaying) {
            refreshMarkerWhilePaused(player)
            return
        }
        holdWanted = false
        planAutoTransition(player)
        if (!holdWanted && phase == Phase.IDLE) releaseHold()
    }

    /** Nothing is blended while this holds: in a party every member would start the next track at a
     * moment of their own, and under Karaoke the cut runs on one deck only. Each side ends as a
     * straight cut; the user's mix settings are left as they are. */
    private fun mixingHeld(): Boolean =
        ListenTogether.state.value.inParty || AppSettings.karaokeEnabled.value

    /** Puts the Automix window on the seek bar for a track that is not playing. */
    private fun refreshMarkerWhilePaused(player: ExoPlayer) {
        if (!AppSettings.smartFadeEnabled.value) return
        val now = SystemClock.elapsedRealtime()
        // The mix popup reads the same plan, and someone looking at it is
        // waiting on the next answer rather than glancing at a marker.
        val step = if (AppSettings.mixViewOpen.value) IDLE_STEP_MS else PAUSED_MARKER_STEP_MS
        if (now - pausedMarkerAt < step) return
        pausedMarkerAt = now
        if (versionSwapActive() || mixingHeld()) return
        if (!player.hasNextMediaItem() || player.repeatMode == Player.REPEAT_MODE_ONE) return
        // A queue restored paused is not prepared yet, so the player has no
        // duration until play: the runtime the item was queued with stands in,
        // then the analysed one.
        val item = player.currentMediaItem ?: return
        val duration = player.duration.takeIf { it != C.TIME_UNSET && it > 0L }
            ?: queuedDurationMs(item).takeIf { it > 0L }
            ?: (analysisFor(item).duration * 1000).roundToLong().takeIf { it > 0L }
            ?: return
        considerSmartTransition(duration, markerOnly = true)
    }

    private var pausedMarkerAt = 0L

    /** Where the next transition out of a track starts, in media ms, as the last idle tick planned
     * it — or null when that track has no crossfade or Automix transition coming and simply runs
     * to its end. */
    fun plannedTransitionFor(mediaId: String): Long? =
        plannedTransition?.takeIf { it.first == mediaId }?.second

    private var plannedTransition: Pair<String, Long>? = null

    private fun planAutoTransition(player: ExoPlayer) {
        plannedTransition = null
        // Not while a version swap owns the standby player — see [versionSwapActive].
        if (versionSwapActive()) return
        // Not while listening together. A blend starts the next track early, by a length this
        // device decides for itself from its own copy of the audio — so in a party every member
        // would begin the next song at a different moment.
        if (mixingHeld()) {
            // Left behind by the last pair planned before the party started.
            // The marker describes a transition that is no longer going to
            // happen, and the flag a mix that is no longer running; both would
            // otherwise sit on screen for as long as the party lasts.
            AppSettings.smartTransitionWindow.value = null
            AppSettings.smartMixInProgress.value = false
            return
        }
        // Bit-perfect output carries one stream to the DAC, unchanged. A blend
        // needs two, with gain on both, so the queue plays gapless instead.
        if (BitPerfectOutput.status.value.active) {
            AppSettings.smartTransitionWindow.value = null
            return
        }
        // Nothing to transition *into*, so any analysis state left over from the
        // previous pair is stale — the last track of a queue should not still be
        // claiming both songs are measured.
        if (!player.hasNextMediaItem()) {
            AppSettings.smartTransitionWindow.value = null
            return
        }

        val duration = player.duration
        if (duration == C.TIME_UNSET || duration <= 0L) return

        // Repeating one track would crossfade it into itself, so nothing is armed and no window is
        // marked — but the queue behind the loop has not moved, and what sits after it is still
        // the track that plays next the moment repeat-one comes off.
        if (player.repeatMode == Player.REPEAT_MODE_ONE) {
            if (AppSettings.smartFadeEnabled.value) requestAnalysisAround(player, duration)
            // Stale otherwise: the marker would keep describing the transition
            // planned for this pair before the loop went on, at a point the
            // playhead now runs past on every lap without anything happening.
            AppSettings.smartTransitionWindow.value = null
            return
        }

        // Automix is its own on/off, independent of the manual crossfade
        // length: it decides its own duration from each pair of tracks (beats,
        // tempo, structure), so requiring a nonzero [AppSettings.crossfadeSeconds]
        // first would tie an automatic feature to a manual one it doesn't use.
        if (AppSettings.smartFadeEnabled.value) {
            considerSmartTransition(duration)
            return
        }

        if (configuredFadeMs() <= 0L) return
        // Repeat-all over a one-item queue resolves "next" to the current item:
        // blending it would be the same recording played against itself.
        if (isSelfTransition(player.currentMediaItemIndex, player.nextMediaItemIndex)) return
        val fade = fadeFor(duration)
        if (fade <= 0L) return

        player.currentMediaItem?.mediaId?.let { plannedTransition = it to duration - fade }
        val remaining = duration - player.currentPosition
        if (SleepTimer.afterTrack.value) {
            // The sleep timer is due when this track ends. There is no next
            // track to arm a crossfade into, so run the same fade-out this
            // pair would otherwise have used against silence instead — see
            // [beginSleepFadeOut]. No arm-lead margin: nothing is buffering.
            if (remaining > fade) return
            beginSleepFadeOut(fade)
            return
        }
        holdAhead(player, duration)
        // Arm early: the standby has to open the incoming track and buffer to
        // its cue point, and that work has to be finished by the time the fade
        // is due rather than started then.
        if (remaining > fade + ARM_LEAD_MS) return

        begin(fade, endMs = duration, smart = false)
    }

    /** Arms a Automix transition once its plan says the playhead is close enough to start arming
     * for it. */
    private fun considerSmartTransition(duration: Long, markerOnly: Boolean = false) {
        val player = active()
        val currentItem = player.currentMediaItem ?: return
        val nextIndex = player.nextMediaItemIndex
        if (nextIndex == C.INDEX_UNSET) return
        // One-item repeat-all: "next" is the song already playing, never a pair.
        if (isSelfTransition(player.currentMediaItemIndex, nextIndex)) return
        val nextItem = player.getMediaItemAt(nextIndex)
        // Even a manual catalogue match is still video-origin. AutoMix's
        // analysis and cueing are deliberately never applied to either side
        // of a transition involving a video row.
        if (currentItem.isVideoOrigin || nextItem.isVideoOrigin) {
            AppSettings.smartTransitionWindow.value = null
            AppSettings.smartMixInProgress.value = false
            return
        }
        val nextDuration = nextItemDurationMs(nextIndex, nextItem)

        // Even for the marker alone: a stored analysis is only loaded off disk
        // by asking for it, and without that a paused track plans blind.
        requestAnalysisAround(player, duration)

        // Only used before analysis lands, or when the evidence is too weak for more than a plain
        // fade (see [TransitionTier.PLAIN_CROSSFADE]): once real analysis is available.
        val fallbackSeconds = configuredFadeMs().takeIf { it > 0L }
            ?.div(1000.0)
            ?: DEFAULT_SMART_FALLBACK_SECONDS

        // Resolved once and reused: [analysisFor] was being called five separate
        // times per tick below, and the answer cannot change mid-tick.
        val currentAnalysis = analysisFor(currentItem)
        val nextAnalysis = analysisFor(nextItem)
        val analysisState = AppSettings.smartAnalysis.value
        // The DJ planner is Automix now; there is no separate mode switch.
        val advanced = true

        val plan = planTransition(
            analysis = currentAnalysis,
            nextAnalysis = nextAnalysis,
            currentTrack = currentItem.toTransitionInfo(duration),
            nextTrack = nextItem.toTransitionInfo(nextDuration),
            currentTime = player.currentPosition / 1000.0,
            duration = duration / 1000.0,
            fadeSeconds = fallbackSeconds,
            mode = CrossfadeMode.SMART,
            advanced = advanced,
        )
        // One line per distinct verdict rather than one per 250ms tick, so the
        // log says what the planner decided for this pair without burying it.
        val verdict = "${plan.reason}|${plan.transitionStyle}|fade=${plan.fadeMs}" +
            "|cue=${plan.incomingCueTime}|rate=${plan.incomingPlaybackRate}" +
            "|vocalOverlap=${"%.2f".format(Locale.ROOT, plan.vocalOverlap)}" +
            "|advanced=$advanced|lock=${plan.phaseLock}|variant=${plan.filterVariant}|echo=${plan.echoSeconds}" +
            "|blocked=${plan.blocked}|policy=${plan.policyReasons.joinToString(",")}"
        if (verdict != lastPlanVerdict) {
            lastPlanVerdict = verdict
            Log.d(
                TAG,
                "plan ${currentItem.mediaId}->${nextItem.mediaId}: $verdict " +
                    "bpm=${currentAnalysis.bpm}/${nextAnalysis.bpm} " +
                    "conf=${currentAnalysis.beatConfidence}/${nextAnalysis.beatConfidence}",
            )
        }

        lastSmartPlan = plan
        lastSmartPlanStartMs = (plan.transitionStart * 1000).roundToLong()
        publishMixPreview(currentItem, nextItem, duration, nextDuration, currentAnalysis, nextAnalysis, analysisState, plan, advanced)

        // The loop mix first: a pair it can do never reaches the blend below.
        val loop = loopPlanFor(
            player, currentItem, nextItem, currentAnalysis, nextAnalysis, duration, nextDuration, analysisState,
        )
        if (loop != null && nextStreamReady(nextItem)) {
            val loopStartMs = (loop.out.loopStart * 1000).roundToLong()
            AppSettings.smartTransitionWindow.value = TransitionWindow(
                start = (loopStartMs.toFloat() / duration).coerceIn(0f, 1f),
                end = 1f,
            )
            if (markerOnly) return
            plannedTransition = currentItem.mediaId to loopStartMs
            holdAhead(player, duration)
            if (loopStartMs - player.currentPosition > LOOP_ARM_LEAD_MS) return
            beginLoop(player, loop, currentItem, nextItem, duration, nextDuration)
            return
        }

        // Gated on *both* tracks being measured, not on the plan alone. Until then the planner is
        // still sizing the overlap from a fallback that moves as evidence lands, and a marker that
        // slides along the bar while you watch it is worse than none.
        val markable = !plan.blocked &&
            plan.markerVisible &&
            duration > 0L &&
            analysisState.current == TrackAnalysisState.ANALYSED &&
            analysisState.next in MEASURED_ENOUGH_TO_ENTER_ON &&
            // Last, because it is the only one that can read the cache.
            nextStreamReady(nextItem)
        val markerVerdict = when {
            markable -> "shown"
            plan.blocked -> "hidden: plan blocked (${plan.reason})"
            !plan.markerVisible -> "hidden: plan has no marker (${plan.reason})"
            duration <= 0L -> "hidden: no duration"
            analysisState.current != TrackAnalysisState.ANALYSED -> "hidden: current is ${analysisState.current}"
            analysisState.next !in MEASURED_ENOUGH_TO_ENTER_ON -> "hidden: next is ${analysisState.next}"
            else -> "hidden: next stream not ready"
        }
        if (markerVerdict != lastMarkerVerdict) {
            lastMarkerVerdict = markerVerdict
            Log.d(
                TAG,
                "marker ${currentItem.mediaId} \"${currentItem.mediaMetadata.title}\" -> " +
                    "${nextItem.mediaId} \"${nextItem.mediaMetadata.title}\": $markerVerdict",
            )
        }
        AppSettings.smartTransitionWindow.value = if (markable) {
            TransitionWindow(
                start = (plan.transitionStart * 1000.0 / duration).toFloat().coerceIn(0f, 1f),
                end = (plan.transitionEnd * 1000.0 / duration).toFloat().coerceIn(0f, 1f),
            )
        } else {
            null
        }

        if (plan.blocked || markerOnly) return

        val fade = plan.fadeMs
        if (fade <= 0L) return

        val transitionStartMs = (plan.transitionStart * 1000).roundToLong()
        plannedTransition = currentItem.mediaId to transitionStartMs
        val remaining = transitionStartMs - player.currentPosition
        if (remaining <= MIX_PREFETCH_MS && currentAnalysis.isUsable && nextAnalysis.isUsable) {
            prefetchMixWaves(
                currentItem, nextItem, duration, nextDuration,
                plan.transitionStart, plan.transitionEnd, plan.incomingCueTime,
                plan.incomingPlaybackRate / plan.outgoingPlaybackRate.coerceAtLeast(0.01),
            )
        }
        if (SleepTimer.afterTrack.value) {
            // Automix would start blending into the next track here; the sleep
            // timer means there is no next track, so run the same fade-out
            // against silence instead — see [beginSleepFadeOut].
            if (remaining > 0L) return
            beginSleepFadeOut(fade)
            return
        }
        holdAhead(player, duration)
        // Same arm-ahead margin as the standard path, just measured against the plan's own start
        // rather than a fixed offset from track end — an analyzed mix-out anchor can place that
        // start well before the file actually ends.
        val beatMs = (plan.beatSeconds * 1000).roundToLong()
        val rampMs = if (beatMs > 0L) rampStepsFor(plan.outgoingPlaybackRate) * beatMs else 0L
        if (remaining > ARM_LEAD_MS + rampMs) return

        begin(
            fade,
            endMs = (plan.transitionEnd * 1000).roundToLong(),
            smart = true,
            cueTimeMs = (plan.incomingCueTime * 1000).roundToLong(),
            playbackRate = plan.incomingPlaybackRate,
            outgoingRate = plan.outgoingPlaybackRate,
            beatMs = beatMs,
            renderStyle = renderFor(plan, advanced),
            plan = plan,
        )
    }

    private fun renderFor(plan: TransitionPlan, advanced: Boolean) = Render(
        style = plan.transitionStyle,
        bassSwap = plan.bassSwap,
        bassSwapFraction = plan.bassSwapFraction,
        filterSweep = plan.filterSweep,
        filterVariant = plan.filterVariant,
        vocalOverlap = plan.vocalOverlap,
        advanced = advanced,
        beats = if (plan.beatSeconds > 0) plan.fadeSeconds / plan.beatSeconds else 0.0,
        lockPhase = plan.phaseLock,
        echoSeconds = plan.echoSeconds,
    )

    /** Queues the playing track and the one queued after it for analysis. Cheap no-ops once a track
     * is analysed or already in flight; called every tick so a track that finishes caching
     * mid-song is picked up without a separate trigger. */
    private fun requestAnalysisAround(player: ExoPlayer, duration: Long) {
        val currentItem = player.currentMediaItem ?: return
        val nextIndex = player.nextMediaItemIndex
        if (nextIndex == C.INDEX_UNSET) return
        val nextItem = player.getMediaItemAt(nextIndex)
        if (currentItem.isVideoOrigin || nextItem.isVideoOrigin) return
        requestAnalysis(currentItem, duration)
        requestAnalysis(nextItem, nextItemDurationMs(nextIndex, nextItem))
    }

    /** Keeps the stats line describing the pair that is actually playing. */
    private fun publishAnalysisState() {
        val player = active()
        val currentItem = player.currentMediaItem
        val nextIndex = player.nextMediaItemIndex
        val nextItem = if (nextIndex == C.INDEX_UNSET) null else player.getMediaItemAt(nextIndex)
        AppSettings.smartAnalysis.value = SmartAnalysis(
            current = currentItem?.let { stateOf(it, analysisFor(it)) } ?: TrackAnalysisState.WAITING,
            next = nextItem?.let { stateOf(it, analysisFor(it)) } ?: TrackAnalysisState.WAITING,
        )
    }

    /** Where one track stands, for the stats line. "Analysing" is asked for first because a track
     * can be in flight while a superseded provisional result is already on record, and the work in
     * progress is the more useful thing to say about it. */
    private fun stateOf(item: MediaItem, analysis: TrackAnalysis): TrackAnalysisState = when {
        // Usable first, and a pass in flight *second*. The other order was right up to the point a
        // head-only result started arriving before the whole-track one: a track measured off its
        // opening reads as analysed, then finishes caching.
        analysis.isUsable ->
            if (analysisRunningFor(item)) TrackAnalysisState.REFINING else TrackAnalysisState.ANALYSED
        analysisRunningFor(item) -> TrackAnalysisState.ANALYSING
        // A recorded-but-unusable result is the analyzer's way of saying it tried and got nothing,
        // and that it will not try again — it writes a ready-but-empty entry precisely so the
        // track stops being retried.
        analysis.status == TrackAnalysis.STATUS_READY -> TrackAnalysisState.FAILED
        else -> TrackAnalysisState.WAITING
    }

    /** The next queue item's own duration. Media3 fills a timeline window's duration in when the
     * item is *prepared*, which for the track after this one happens a few seconds before it
     * starts playing. */
    private fun nextItemDurationMs(nextIndex: Int, item: MediaItem): Long {
        val timeline = active().currentTimeline
        if (!timeline.isEmpty) {
            timeline.getWindow(nextIndex, Timeline.Window()).durationMs
                .takeIf { it != C.TIME_UNSET && it > 0 }
                ?.let { return it }
        }
        return queuedDurationMs(item)
    }

    /** The runtime the queue row carried, in milliseconds, or 0 when the item doesn't state one — a
     * local file, or a track queued without a duration. */
    private fun queuedDurationMs(item: MediaItem): Long {
        val uri = item.localConfiguration?.uri ?: return 0L
        val seconds = runCatching { uri.getQueryParameter("d") }.getOrNull()?.toLongOrNull() ?: return 0L
        return if (seconds > 0) seconds * 1000L else 0L
    }

    /** LilyBloom Music doesn't carry album metadata on [MediaMetadata] yet, so [TransitionTrackInfo.album] stays blank. */
    private fun MediaItem.toTransitionInfo(durationMs: Long) = TransitionTrackInfo(
        id = mediaId,
        durationMs = durationMs,
        title = mediaMetadata.title?.toString().orEmpty(),
        artist = mediaMetadata.artist?.toString().orEmpty(),
    )

    /** Loads the standby player with the queue, positioned on the incoming track at the plan's cue
     * point, and leaves it buffering there silently. */
    private fun begin(
        fade: Long,
        endMs: Long,
        smart: Boolean,
        cueTimeMs: Long = 0L,
        playbackRate: Double = 1.0,
        outgoingRate: Double = 1.0,
        beatMs: Long = 0L,
        renderStyle: Render = Render(),
        plan: TransitionPlan? = null,
    ): Boolean {
        val out = active()
        val into = standby()
        if (out === into) return false
        val nextIndex = out.nextMediaItemIndex
        if (nextIndex == C.INDEX_UNSET) return false
        // The last blend's stretch, if it is somehow still easing off: this
        // player is about to be the outgoing side of a new one.
        endEase(clickless = false)

        fadeMs = fade
        fadeEndMs = endMs
        smartFadeActive = smart
        incomingCueTimeMs = cueTimeMs.coerceAtLeast(0L)
        incomingPlaybackRate = playbackRate
        outgoingPlaybackRate = outgoingRate
        rampSteps = if (beatMs > 0L) rampStepsFor(outgoingRate) else 0
        rampStepMs = beatMs
        rampStartMs = endMs - fade - rampSteps * beatMs
        rampStep = 0
        render = renderStyle
        planInFlight = plan
        armDeadline = SystemClock.elapsedRealtime() + ARM_TIMEOUT_MS + rampSteps * beatMs
        handedOff = false
        outgoing = out
        incoming = into
        outgoingItemIndex = out.currentMediaItemIndex

        val t0 = SystemClock.elapsedRealtimeNanos()
        val reused = StandbyQueueTransfer.prepare(out, into, nextIndex, incomingCueTimeMs)
        val transferDurationUs = (SystemClock.elapsedRealtimeNanos() - t0) / 1000L
        queuedItemCount = out.mediaItemCount
        Log.d(
            TAG,
            if (reused) {
                "begin() standby queue reused: ${out.mediaItemCount} tracks in ${transferDurationUs}µs"
            } else {
                "begin() queue transfer: ${out.mediaItemCount} tracks in ${transferDurationUs}µs"
            },
        )

        Log.d(
            TAG,
            "arm ${if (smart) "smart" else "standard"} fade=${fade}ms end=${endMs}ms " +
                "cue=${incomingCueTimeMs}ms rate=$incomingPlaybackRate at=${out.currentPosition}ms " +
                "style=${render.style} bassSwap=${render.bassSwap}@${render.swapAt} " +
                "advanced=${render.advanced} lock=${render.phaseLock} handoff=${render.handoffAt} " +
                "echo=${if (render.echo) "${render.echoSecondsF}s@${render.echoAt}" else "off"} " +
                "sweep=${render.filterSweep}",
        )

        holdAtEnd(out)

        // Carried across so the incoming track inherits the listener's own
        // settings rather than whatever the standby was left on last time.
        into.skipSilenceEnabled = out.skipSilenceEnabled
        into.repeatMode = out.repeatMode
        into.shuffleModeEnabled = false
        // Stacks on top of the listener's speed control rather than replacing
        // it, so a beatmatched transition and "play everything at 1.25x" don't
        // fight each other. Undone in [finish].
        into.setToneAwareSpeed((AppSettings.playbackSpeed.value * incomingPlaybackRate).toFloat())
        into.volume = 0f
        // Before `prepare`, so the standby's per-player audio state is right
        // for the incoming track from its very first decoded frame rather than
        // from the handoff, which is half a blend too late.
        val inItem = out.getMediaItemAt(nextIndex)
        val after = into.nextMediaItemIndex
        val afterId = if (after in 0 until out.mediaItemCount) out.getMediaItemAt(after).mediaId else null
        onArmIncoming(inItem, afterId)
        // Buffers without sounding. Started for real in [startFade].
        into.playWhenReady = false
        into.prepare()
        if (smart && plan != null) {
            val outItem = if (outgoingItemIndex in 0 until out.mediaItemCount) {
                out.getMediaItemAt(outgoingItemIndex)
            } else {
                null
            }
            if (outItem != null) {
                val outDuration = out.duration.takeIf { it != C.TIME_UNSET && it > 0L } ?: 0L
                val geometry = mixGeometry()
                prefetchMixWaves(
                    outItem, inItem, outDuration, queuedDurationMs(inItem),
                    geometry.outStart, geometry.outEnd, geometry.inStart, geometry.ratio,
                )
            }
        }

        phase = Phase.ARMING
        if (smart) {
            // The AutoMix visual keeps the queue it was armed against, so it
            // needs its own snapshot; the plain crossfade above no longer
            // copies the queue at every boundary.
            val snapshot = List(out.mediaItemCount) { out.getMediaItemAt(it) }
            armAutoMixVisual(out, into, nextIndex, snapshot)
            onArmAutoMixIncoming(inItem)
        }
        return true
    }

    /** Stops [out] reading on into the next track, so the handoff can cut its queue without a break
     * in its sound. */
    private fun holdAtEnd(out: ExoPlayer) {
        if (heldAtEnd === out) return
        val duration = out.duration
        if (duration == C.TIME_UNSET || duration <= 0L) return
        val left = duration - out.currentPosition
        if (left <= maxReadAheadMs(out)) {
            Log.d(TAG, "end not held: ${left}ms left, may already be reading on (${maxReadAheadMs(out)}ms)")
            return
        }
        releaseHold()
        out.pauseAtEndOfMediaItems = true
        heldAtEnd = out
        Log.d(TAG, "end held at ${left}ms left")
    }

    /** Holds the playing track's end for the transition an idle tick has found coming, as soon as
     * it is within reach of [holdAtEnd] — whether or not that transition has armed yet. */
    private fun holdAhead(player: ExoPlayer, duration: Long) {
        val left = duration - player.currentPosition
        val limit = maxReadAheadMs(player)
        if (left > limit + HOLD_AHEAD_MS) return
        holdWanted = true
        // Silently, past the point it can be done: [begin] says so once, not
        // every idle tick.
        if (left > limit) holdAtEnd(player)
    }

    /** Undoes [holdAtEnd]. Idempotent; never flushes. */
    private fun releaseHold() {
        heldAtEnd?.pauseAtEndOfMediaItems = false
        heldAtEnd = null
    }

    /** The furthest before its track's end, in media ms, that [player] can have started reading the
     * next one: Media3's wall-clock limit at its current speed, and a margin for a position report
     * that is a tick old and the hop to the playback thread. */
    private fun maxReadAheadMs(player: ExoPlayer): Long {
        val speed = player.playbackParameters.speed.coerceAtLeast(1f)
        return (MEDIA3_READ_AHEAD_LIMIT_MS * speed).roundToLong() + HOLD_SAFETY_MS
    }

    /** Whether [out], left unheld, has run on from its own track into the one after it — the song
     * fading in, started a second time on the player that is leaving. Never true for a held
     * player: it stops on its track. */
    private fun ranOn(out: ExoPlayer): Boolean =
        handedOff && outgoingItemIndex != C.INDEX_UNSET && out.currentMediaItemIndex != outgoingItemIndex

    /** Waits for the standby to have the incoming track ready at its cue point, and for the
     * outgoing track to reach the fade. */
    private fun driveArming() {
        val out = outgoing ?: return bail()
        val into = incoming ?: return bail()
        if (!stillWorthFading()) return bail()
        // Paused while armed: the transition is no longer imminent, and holding
        // a prepared decoder open against a stopped player is worse than arming
        // again when playback resumes.
        if (!out.playWhenReady) return bail()

        val expired = SystemClock.elapsedRealtime() > armDeadline
        val ready = into.playbackState == Player.STATE_READY

        // A standby that never got the incoming track ready has nothing to fade
        // up. Give up and let the queue move on plainly rather than fading into
        // silence.
        if (expired && !ready) return bail()

        // Both sinks write seconds ahead of the speaker. The standby fills its whole buffer while
        // it waits here, so its filter has to be at the blend's opening position before that audio
        // is written, not once the fade starts.
        val outgoingAt = if (fadeMs > 0L && fadeEndMs > 0L) {
            (out.currentPosition + tracks.outgoingLeadMs() - (fadeEndMs - fadeMs)).toFloat() / fadeMs
        } else {
            0f
        }
        rideFilters(0f, outgoingAt.takeIf { it > 0f }?.coerceAtMost(1f))
        if (rampSteps > 0) rampOutgoing(out)

        // Wait for the track to actually reach the fade point. [fadeEndMs] is
        // the track's own duration in standard mode, or a Automix plan's
        // analyzed mix-out anchor when it ends before the file does.
        val atFadePoint = fadeEndMs <= 0L || fadeEndMs - out.currentPosition <= fadeMs
        if (!atFadePoint) return
        if (ready) startFade()
    }

    /** Starts the incoming track under the outgoing one. The session stays where it is: the player,
     * the notification and the queue keep showing the outgoing song through the first half of the
     * blend, while its bar fills to the end. */
    private fun startFade() {
        val out = outgoing ?: return bail()
        val into = incoming ?: return bail()

        into.volume = 0f
        into.playWhenReady = true
        fadeStartedAt = SystemClock.elapsedRealtime()
        nudgeUntil = 0L
        lockCount = 0
        outClock.reset()
        inClock.reset()
        // The incoming player's clock is still settling off its start.
        lockQuietUntil = fadeStartedAt + LOCK_START_MS
        // However the ramp went — a late arm, a slow buffer — the blend starts
        // on the incoming tempo.
        if (rampSteps > 0 && rampStep < rampSteps) {
            rampStep = rampSteps
            out.setToneAwareSpeed((AppSettings.playbackSpeed.value * outgoingPlaybackRate).toFloat())
        }
        outgoingAnalysis = out.currentMediaItem?.let(analysisFor) ?: TrackAnalysis()
        incomingAnalysis = into.currentMediaItem?.let(analysisFor) ?: TrackAnalysis()

        Log.d(TAG, "blend start at cue=${into.currentPosition}ms out=${out.currentPosition}ms")

        // Published before the mix flag, in the same tick: the scrubber shows
        // the old sheen for a mix flag with no blend beside it, and would flash
        // it for a frame otherwise.
        publishBlend(out, into, force = true)
        AppSettings.smartMixInProgress.value = isRealMix()
        if (isRealMix()) publishMixView(out, into)
        // The bar fills to the end through the first half of the blend, which
        // would run straight over the marker for the transition now under way.
        AppSettings.smartTransitionWindow.value = null
        phase = Phase.FADING
        AutoMixVisualFeed.start(visualGeneration, audioSeconds = 0.0)
    }

    /** Moves the session onto the incoming player, halfway through the blend. Everything hanging
     * off the session player — queue index, metadata, the notification, the UI, audio focus —
     * flips to the incoming song at the point it becomes the louder of the two. */
    private fun handOff(
        out: ExoPlayer,
        into: ExoPlayer,
        visualAudioSeconds: Double? = null,
        visualEndSeconds: Double? = null,
    ) {
        if (handedOff) return
        // AutoPlay may have appended to the queue since the standby was loaded
        // with a copy of it — during arming or the first half of the blend,
        // both of which the outgoing player owned — and those tracks would
        // otherwise be lost at the swap.
        reconcileQueue(out, into)

        Log.d(TAG, "handoff at in=${into.currentPosition}ms out=${out.currentPosition}ms")

        // Before the swap, so the listener follows the session rather than
        // firing on a player this class is about to demote.
        listenTo(into)
        handedOff = true
        AutoMixVisualFeed.pending(visualGeneration)?.let { visual ->
            val expected = visualQueue.getOrNull(visual.incoming.armedIndex)
            if (expected == null || into.currentMediaItemIndex != visual.incoming.armedIndex ||
                !sameVisualQueueItem(expected, into.currentMediaItem)
            ) {
                cancelAutoMixVisual()
            } else {
                visualQueue = (0 until into.mediaItemCount).map(into::getMediaItemAt)
                visualCurrentIndex = into.currentMediaItemIndex
            }
        }
        val endOfItemSample = if (visualAudioSeconds == null && AutoMixVisualFeed.pending(visualGeneration) != null) {
            // A hold can hand over between ticks. Sample positions without advancing
            // the interpolated clock used by the faders, before changing session roles.
            val span = effectiveFadeSpan(into)
            val axisMs = if (render.advanced) span * mediaRatio.toFloat() else span.toFloat()
            val elapsed = (into.currentPosition - incomingCueTimeMs).coerceAtLeast(0L).toFloat()
            val remaining = out.duration.takeIf { it != C.TIME_UNSET && it > 0L }?.minus(out.currentPosition)
            val endProgress = remaining?.let { (span - it).toFloat() / span } ?: 0f
            val progress = maxOf(elapsed / axisMs, endProgress).coerceIn(0f, 1f)
            (progress * axisMs / 1000.0) to (axisMs / 1000.0)
        } else null
        onHandoff(out, into)
        val swap = visualAudioSeconds ?: endOfItemSample?.first
        val end = visualEndSeconds ?: endOfItemSample?.second
        if (swap != null && end != null) AutoMixVisualFeed.swap(visualGeneration, swap, end)

        // The outgoing player holds the whole queue too, and a standard crossfade runs right up to
        // its track's natural end — at which point ExoPlayer would do what it always does and
        // advance to the next item, starting the incoming song a second time.
        if (heldAtEnd === out && out.mediaItemCount > out.currentMediaItemIndex + 1) {
            out.removeMediaItems(out.currentMediaItemIndex + 1, out.mediaItemCount)
        }
    }

    /** Copies onto the standby anything appended to the queue while it was arming. AutoPlay
     * extending the queue mid-transition is explicitly allowed — it doesn't change the playing
     * item, so it has never been a reason to drop a blend. */
    private fun reconcileQueue(out: ExoPlayer, into: ExoPlayer) {
        val appended = (queuedItemCount until out.mediaItemCount).map { out.getMediaItemAt(it) }
        if (appended.isEmpty()) return
        into.addMediaItems(appended)
        queuedItemCount = out.mediaItemCount
        Log.d(TAG, "reconciled ${appended.size} appended item(s) onto the incoming player")
    }

    private fun effectiveFadeSpan(player: ExoPlayer): Long {
        val remainingIncoming = player.duration
            .takeIf { it != C.TIME_UNSET && it > 0L }
            ?.minus(incomingCueTimeMs)
            ?.coerceAtLeast(0L)
        val incomingCap = remainingIncoming?.div(3) ?: Long.MAX_VALUE
        return minOf(fadeMs, incomingCap).coerceAtLeast(1L)
    }

    /** The crossfade proper. Driven off the *incoming* track's position rather than off a clock, so
     * a pause parks the transition where it stands and resuming picks it back up — no timer to
     * reconcile. */
    private fun driveFade() {
        val out = outgoing ?: return bail()
        val player = incoming ?: return bail()
        // The incoming track gets the same say over the length as the outgoing one did, so a long
        // crossfade into a short track tightens rather than swallowing it.
        val span = effectiveFadeSpan(player)
        val elapsed = (inClock.read(player) - incomingCueTimeMs).coerceAtLeast(0.0).toFloat()
        // Advanced: [fadeMs] is outgoing time, and a stretched incoming track
        // covers `rate` times as much of its own timeline in it — unscaled, a
        // 4% stretch finished the blend 4% early and left the incoming drop
        // landing after it rather than on its end.
        val wallSpan = if (render.advanced) span * mediaRatio.toFloat() else span.toFloat()
        val incomingProgress = (elapsed / wallSpan).coerceIn(0f, 1f)
        // Duration/decoder timing can put the real file end ahead of the analysed anchor. In that
        // case the outgoing deck must still reach zero before its final sample instead of
        // remaining loud and appearing to stop.
        val outRemaining = out.duration.takeIf { it != C.TIME_UNSET && it > 0L }
            ?.minus(outClock.read(out).toLong())
        val endDrivenProgress = outRemaining?.let {
            ((span - it).toFloat() / span).coerceIn(0f, 1f)
        } ?: 0f
        val progress = maxOf(incomingProgress, endDrivenProgress)

        // Before the handoff the session is still the outgoing player, so a
        // failure on the incoming one would otherwise go unheard: its position
        // stops, the blend parks at whatever mix it had reached, and the
        // outgoing track runs out under it.
        if (!handedOff && player.playbackState == Player.STATE_IDLE) return bail()

        // Faders act at the speaker; everything in the DSP chain — the filters
        // and the headroom trim — acts where each sink is writing, its lead
        // ahead of that. So those are aimed at the blend as it will be when the
        // audio they touch is played, each side by its own lead.
        val incomingAt = ((elapsed + tracks.incomingLeadMs()) / wallSpan).coerceIn(0f, 1f)
        val outgoingAt = (progress + tracks.outgoingLeadMs() / span.toFloat()).coerceIn(0f, 1f)

        val rise = mixRise(progress)
        val fall = mixFall(progress)
        player.volume = rise
        out.volume = if (ranOn(out)) 0f else fall
        onBlendHeadroom(
            headroomFor(mixRise(outgoingAt), outgoingLevel(elapsed / wallSpan + tracks.outgoingLeadMs() / span.toFloat(), wallSpan)),
        )
        if (render.phaseLock) holdPhase(out, player, progress)

        // The midpoint, or sooner if the outgoing track is about to run out
        // from under it: until the handoff its queue still runs on past the
        // track, and reaching the end would start the next item — the very
        // song fading in — a second time on the player that is leaving.
        val visualEnd = wallSpan / 1000.0
        val visualTime = progress * wallSpan / 1000.0
        if (!handedOff && (progress >= render.handoffAt || (outRemaining != null && outRemaining <= HANDOFF_GUARD_MS))) {
            handOff(out, player, visualTime, visualEnd)
        }
        AutoMixVisualFeed.advance(visualGeneration, visualTime, visualEnd)
        if (progress >= 1f) AutoMixVisualFeed.complete(visualGeneration)
        publishBlend(out, player)
        if (AppSettings.smartMixView.value != null) AppSettings.smartMixProgress.value = progress
        rideFilters(incomingAt, outgoingAt)

        // Finish when the fade runs its course or its setting is switched off. The outgoing
        // decoder ending is not completion: its final sample may arrive early, and the incoming
        // fader still has to finish rising.
        val settingSwitchedOff = if (smartFadeActive) {
            !AppSettings.smartFadeEnabled.value
        } else {
            configuredFadeMs() <= 0L
        }
        // An echo out rings past the end of the blend, carried by the outgoing
        // player's own silenced audio, so that player is kept until its tail
        // has been heard out.
        val tailDone = !render.echo || elapsed / wallSpan >= render.echoAt + render.echoTailMs / wallSpan
        val done = (progress >= 1f && tailDone) || settingSwitchedOff
        if (done) {
            // A blend cut short before its midpoint still ends on the incoming
            // track — it is the one playing on, and what [finish] keeps.
            handOff(out, player)
            finish()
        }
    }

    /** Tells the scrubber where the blend's beats fall, and whether it is moving. */
    private fun publishBlend(out: ExoPlayer, into: ExoPlayer, force: Boolean = false) {
        if (!smartFadeActive) return
        val session = if (handedOff) into else out
        val playing = session.isPlaying
        val last = AppSettings.smartMixBlend.value
        // A paused blend's grid is frozen along with its players; re-deriving
        // it against a clock that keeps running would only slide the anchor.
        if (!force && last != null && !playing && !last.playing) return

        // Placed with [beatAt], the grid the phase lock itself steers by: beats counted within the
        // analyzer's downbeat bars, not off one interval from the first beat.
        val sides = if (handedOff) {
            listOf(incomingAnalysis to into, outgoingAnalysis to out)
        } else {
            listOf(outgoingAnalysis to out, incomingAnalysis to into)
        }
        var beatMs = 0f
        var anchor = 0L
        for ((analysis, player) in sides) {
            if (!beatAt(analysis, positionMs(player) / 1000.0)) continue
            val rate = player.playbackParameters.speed.toDouble().takeIf { it > 0.0 } ?: 1.0
            val sinceBeat = beatScratch[0]
            beatMs = (beatScratch[1] * 1000.0 / rate).toFloat()
            anchor = System.nanoTime() - (sinceBeat / rate * 1e9).toLong()
            break
        }
        if (!force && last != null && last.playing == playing && sameGrid(last, beatMs, anchor)) return
        AppSettings.smartMixBlend.value = MixBlend(
            beatMs = beatMs,
            beatAnchorNanos = anchor,
            playing = playing,
        )
    }

    /** The overlap on each track's own timeline, as the mix popup draws it, and the context shown
     * either side of it. Fixed by the plan, so arming and the blend agree on it. */
    private class MixGeometry(val outStart: Double, val outEnd: Double, val inStart: Double, val inEnd: Double, val ratio: Double) {
        val outSpan get() = outEnd - outStart
        val context get() = outSpan * MIX_VIEW_CONTEXT
        val outFrom get() = outStart - context
        val outTo get() = outEnd + context
        val inFrom get() = inStart - context * ratio
        val inTo get() = inEnd + context * ratio
    }

    private fun mixGeometry(): MixGeometry {
        val outEnd = fadeEndMs / 1000.0
        val outStart = outEnd - (fadeMs / 1000.0).coerceAtLeast(0.5)
        val ratio = if (render.advanced) mediaRatio else 1.0
        val inStart = incomingCueTimeMs / 1000.0
        return MixGeometry(outStart, outEnd, inStart, inStart + (outEnd - outStart) * ratio, ratio)
    }

    /** A decoded waveform and the stretch of its track, in seconds, it covers. */
    private class DeckWave(val mediaId: String, val from: Double, val to: Double, val bands: MixWaveform.Bands) {
        fun covers(id: String, start: Double, end: Double) = id == mediaId && from <= start + 0.05 && to >= end - 0.05
    }

    /**
     * The waveforms for the next transition. Decoded ahead of it — see
     * [prefetchMixWaves] — so the popup has them the moment the blend starts.
     */
    private var outgoingWave: DeckWave? = null
    private var incomingWave: DeckWave? = null

    /** Which pair [mixViewJob] is decoding, so a tick does not start it twice. */
    private var mixWavePair: String? = null

    /** The media ids [mixViewJob] has still to decode, which the popup shows as skeletons. */
    private val pendingWaveIds = mutableSetOf<String>()

    /** When a media id's waveform last failed to decode. Held off for [MIX_WAVE_RETRY_MS] rather
     * than retried on the next tick, which with the popup open would be four failing decodes a
     * second. */
    private val failedWaveAt = mutableMapOf<String, Long>()

    private fun waveFailedRecently(id: String) =
        failedWaveAt[id]?.let { SystemClock.elapsedRealtime() - it < MIX_WAVE_RETRY_MS } == true

    /** Decodes both waveforms the mix popup will draw, once the next transition is
     * [MIX_PREFETCH_MS] away. */
    private fun prefetchMixWaves(
        outItem: MediaItem,
        inItem: MediaItem,
        outDurationMs: Long,
        inDurationMs: Long,
        outStart: Double,
        outEnd: Double,
        inStart: Double,
        ratio: Double,
        /** Each side on its own: the popup's preview decodes a track as soon as that one is measured. */
        wantOut: Boolean = true,
        wantIn: Boolean = true,
    ) {
        // Waveforms exist only for the mix view/preview. Decoding both decks
        // for a popup nobody opens wastes two cache reads on every boundary.
        if (!shouldPrefetchMixWaves(AppSettings.smartMixView.value, AppSettings.smartMixPreview.value)) return
        val span = (outEnd - outStart).coerceAtLeast(0.5)
        val pad = span * MIX_VIEW_CONTEXT + MIX_PREFETCH_PAD_SECONDS
        val outFrom = (outStart - pad).coerceAtLeast(0.0)
        val outTo = outEnd + pad
        val inFrom = (inStart - pad * ratio).coerceAtLeast(0.0)
        val inTo = inStart + (span + pad) * ratio
        val pair = "${outItem.mediaId}->${inItem.mediaId}"
        if (mixWavePair != null && mixWavePair != pair) failedWaveAt.clear()
        val outReady = !wantOut || waveFailedRecently(outItem.mediaId) ||
            outgoingWave?.covers(outItem.mediaId, outFrom + MIX_PREFETCH_PAD_SECONDS, outTo - MIX_PREFETCH_PAD_SECONDS) == true
        val inReady = !wantIn || waveFailedRecently(inItem.mediaId) ||
            incomingWave?.covers(inItem.mediaId, inFrom + MIX_PREFETCH_PAD_SECONDS, inTo - MIX_PREFETCH_PAD_SECONDS) == true
        if (outReady && inReady) return
        if (mixViewJob?.isActive == true && mixWavePair == pair) return
        mixViewJob?.cancel()
        mixWavePair = pair
        pendingWaveIds.clear()
        if (!outReady) pendingWaveIds += outItem.mediaId
        if (!inReady) pendingWaveIds += inItem.mediaId
        republishWaves()
        mixViewJob = scope.launch {
            suspend fun wave(item: MediaItem, durationMs: Long, from: Double, to: Double): DeckWave? =
                withContext(Dispatchers.IO) {
                    val began = SystemClock.elapsedRealtime()
                    val bins = ((to - from) * MIX_WAVE_BINS_PER_SECOND).toInt().coerceIn(64, MIX_WAVE_MAX_BINS)
                    val bands = runCatching { mixWaveform(item, durationMs, from, to, bins) }
                        .onFailure { Log.w(TAG, "mix waveform failed for ${item.mediaId}", it) }
                        .getOrNull()
                    Log.d(
                        TAG,
                        "mix waveform ${item.mediaId} " +
                            String.format(Locale.ROOT, "%.1f-%.1fs", from, to) +
                            ": ${if (bands == null) "none" else "ok"} in ${SystemClock.elapsedRealtime() - began}ms",
                    )
                    bands?.let { DeckWave(item.mediaId, from, to, it) }
                }
            if (!outReady) {
                outgoingWave = wave(outItem, outDurationMs, outFrom, outTo)
                if (outgoingWave == null) failedWaveAt[outItem.mediaId] = SystemClock.elapsedRealtime()
                pendingWaveIds -= outItem.mediaId
                republishWaves()
            }
            if (!inReady) {
                incomingWave = wave(inItem, inDurationMs, inFrom, inTo)
                if (incomingWave == null) failedWaveAt[inItem.mediaId] = SystemClock.elapsedRealtime()
                pendingWaveIds -= inItem.mediaId
                republishWaves()
            }
        }
    }

    /** Puts whatever waveforms have arrived into the views the popup can be showing. */
    private fun republishWaves() {
        AppSettings.smartMixView.value?.let { AppSettings.smartMixView.value = withWaves(it, mixViewIds) }
        AppSettings.smartMixPreview.value?.let { AppSettings.smartMixPreview.value = withWaves(it, mixPreviewIds) }
    }

    /** [view] with the decoded waveforms of [ids] in, and each deck marked while its own is still coming. */
    private fun withWaves(view: MixTransitionView, ids: Pair<String, String>?): MixTransitionView {
        fun MixDeck.with(wave: DeckWave?, id: String?): MixDeck {
            val decoded = if (wave != null && wave.mediaId == id) {
                withWave(wave.bands.low, wave.bands.mid, wave.bands.high, wave.from, wave.to)
            } else {
                this
            }
            return decoded.withDecoding(id != null && id in pendingWaveIds)
        }
        return view.withDecks(
            view.outgoing.with(outgoingWave, ids?.first),
            view.incoming.with(incomingWave, ids?.second),
        )
    }

    /** The media ids of the blend [AppSettings.smartMixView] is showing. */
    private var mixViewIds: Pair<String, String>? = null

    /** The media ids of the pair [AppSettings.smartMixPreview] lays out. */
    private var mixPreviewIds: Pair<String, String>? = null

    /** When [AppSettings.smartMixPreview] was last planned, so one nothing is planning any more is let go. */
    private var mixPreviewAt = 0L

    /** What the last preview showed, so a tick that changes nothing does not republish it. */
    private var mixPreviewKey = ""

    /** Lays the next transition out for a mix popup opened by hand between blends: the same decks,
     * frame and faders the blend will show, from the plan as it stands. */
    private fun publishMixPreview(
        currentItem: MediaItem,
        nextItem: MediaItem,
        duration: Long,
        nextDuration: Long,
        currentAnalysis: TrackAnalysis,
        nextAnalysis: TrackAnalysis,
        state: SmartAnalysis,
        plan: TransitionPlan,
        advanced: Boolean,
    ) {
        if (!AppSettings.mixViewOpen.value || AppSettings.smartMixView.value != null) return
        mixPreviewAt = SystemClock.elapsedRealtime()
        val outStart = plan.transitionStart
        val outEnd = maxOf(plan.transitionEnd, outStart + 0.5)
        val inStart = plan.incomingCueTime
        val ratio = plan.incomingPlaybackRate / plan.outgoingPlaybackRate.coerceAtLeast(0.01)
        val geometry = MixGeometry(outStart, outEnd, inStart, inStart + (outEnd - outStart) * ratio, ratio)
        val currentAnalysing = state.current == TrackAnalysisState.WAITING || state.current == TrackAnalysisState.ANALYSING
        val nextAnalysing = state.next == TrackAnalysisState.WAITING || state.next == TrackAnalysisState.ANALYSING
        val beatSeconds = if (currentAnalysis.isUsable) plan.beatSeconds else 0.0
        val beats = if (beatSeconds > 0) (geometry.outSpan / beatSeconds).roundToInt() else 0

        // Before the waveforms, so a decode that starts now is marked on the decks below.
        prefetchMixWaves(
            currentItem, nextItem, duration, nextDuration, outStart, outEnd, inStart, ratio,
            wantOut = currentAnalysis.isUsable,
            wantIn = nextAnalysis.isUsable,
        )

        val ids = currentItem.mediaId to nextItem.mediaId
        val key = "${ids.first}|${ids.second}|${round(outStart * 20)}|${round(outEnd * 20)}|${round(inStart * 20)}|" +
            "$beats|$currentAnalysing|$nextAnalysing|${currentAnalysis.bpm}|${nextAnalysis.bpm}|" +
            "${currentAnalysis.key}|${nextAnalysis.key}|${plan.transitionStyle}|${plan.bassSwap}"
        if (key == mixPreviewKey && mixPreviewIds == ids && AppSettings.smartMixPreview.value != null) return
        mixPreviewKey = key

        // The plan's own fader curves, through the same code the blend will
        // ride them with. Swapped in and straight back out on this thread:
        // [render] is only read by the blend, and no blend is running while
        // there is a plan to preview.
        val planned = renderFor(plan, advanced)
        val running = render
        render = planned
        val samples = MIX_VIEW_FADER_POINTS
        val wallSpan = (plan.fadeMs * if (planned.advanced) ratio else 1.0).toFloat()
        val fadeOut: FloatArray
        val fadeIn: FloatArray
        try {
            fadeOut = FloatArray(samples) { outgoingLevel(it / (samples - 1f), wallSpan).coerceIn(0f, 1f) }
            fadeIn = FloatArray(samples) { mixRise(it / (samples - 1f)).coerceIn(0f, 1f) }
        } finally {
            render = running
        }

        fun deck(item: MediaItem, analysis: TrackAnalysis, durationMs: Long, analysing: Boolean, from: Double, to: Double) = MixDeck(
            title = item.mediaMetadata.title?.toString().orEmpty(),
            artist = item.mediaMetadata.artist?.toString().orEmpty(),
            artworkUrl = item.mediaMetadata.artworkUri?.toString(),
            bpm = if (analysis.isUsable) analysis.bpm else 0.0,
            key = if (analysis.isUsable) analysis.key else "",
            durationMs = durationMs.takeIf { it > 0L } ?: (analysis.duration * 1000).roundToLong(),
            waveStart = from,
            waveEnd = to,
            analysing = analysing,
        )

        mixPreviewIds = ids
        AppSettings.smartMixPreview.value = withWaves(
            MixTransitionView(
                outgoing = deck(currentItem, currentAnalysis, duration, currentAnalysing, geometry.outFrom, geometry.outTo),
                incoming = deck(nextItem, nextAnalysis, nextDuration, nextAnalysing, geometry.inFrom, geometry.inTo),
                outStart = outStart,
                outEnd = outEnd,
                inStart = geometry.inStart,
                inEnd = geometry.inEnd,
                beats = beats,
                beatMarks = beatMarks(currentAnalysis, outStart, outEnd, beatSeconds),
                fadeOut = fadeOut,
                fadeIn = fadeIn,
                bassSwapAt = when {
                    plan.transitionStyle == TransitionStyle.DJ_FILTER &&
                        plan.filterVariant == FilterTransitionVariant.BASS_HANDOFF -> planned.filterSwapAtF
                    planned.bassSwap -> planned.swapAtF
                    else -> -1f
                },
            ),
            ids,
        )
    }

    /** Lets the preview go once the popup is closed, a blend has taken over, or nothing has planned
     * the pair for a while — the queue ran out, a party started, Automix was switched off. */
    private fun expireMixPreview() {
        if (AppSettings.smartMixPreview.value == null) return
        val stale = phase == Phase.IDLE && SystemClock.elapsedRealtime() - mixPreviewAt > MIX_PREVIEW_STALE_MS
        if (AppSettings.mixViewOpen.value && AppSettings.smartMixView.value == null && !stale) return
        AppSettings.smartMixPreview.value = null
        mixPreviewIds = null
        mixPreviewKey = ""
    }

    /** Beats inside [outStart]..[outEnd] on [analysis]'s grid, as fractions of it, for the popup's grid lines. */
    private fun beatMarks(analysis: TrackAnalysis, outStart: Double, outEnd: Double, beatSeconds: Double): FloatArray {
        if (beatSeconds <= 0) return FloatArray(0)
        val span = outEnd - outStart
        val anchor = analysis.downbeats.lastOrNull { it <= outStart } ?: outStart
        val first = anchor + ceil((outStart - anchor) / beatSeconds) * beatSeconds
        return generateSequence(first) { it + beatSeconds }
            .takeWhile { it <= outEnd + 1e-6 }
            .map { ((it - outStart) / span).toFloat() }
            .toList().toFloatArray()
    }

    /** Lays the blend just started out for the mix popup: both tracks' cards, where the overlap
     * sits on each timeline, its beats and the faders it will ride, with whichever waveforms have
     * already been decoded. */
    private fun publishMixView(out: ExoPlayer, into: ExoPlayer) {
        val plan = planInFlight ?: return
        val outItem = out.currentMediaItem ?: return
        val inItem = into.currentMediaItem ?: return
        val geometry = mixGeometry()
        val outStart = geometry.outStart
        val outEnd = geometry.outEnd
        val outSpan = geometry.outSpan
        val beatSeconds = plan.beatSeconds
        val beats = if (beatSeconds > 0) (outSpan / beatSeconds).roundToInt() else 0
        val marks = beatMarks(outgoingAnalysis, outStart, outEnd, beatSeconds)
        val wallSpan = (fadeMs * if (render.advanced) mediaRatio else 1.0).toFloat()
        val samples = MIX_VIEW_FADER_POINTS
        val fadeOut = FloatArray(samples) { outgoingLevel(it / (samples - 1f), wallSpan).coerceIn(0f, 1f) }
        val fadeIn = FloatArray(samples) { mixRise(it / (samples - 1f)).coerceIn(0f, 1f) }

        fun deck(item: MediaItem, player: ExoPlayer, analysis: TrackAnalysis, from: Double, to: Double) = MixDeck(
            title = item.mediaMetadata.title?.toString().orEmpty(),
            artist = item.mediaMetadata.artist?.toString().orEmpty(),
            artworkUrl = item.mediaMetadata.artworkUri?.toString(),
            bpm = analysis.bpm,
            key = analysis.key,
            durationMs = player.duration.takeIf { it != C.TIME_UNSET && it > 0L }
                ?: (analysis.duration * 1000).roundToLong(),
            waveStart = from,
            waveEnd = to,
        )

        AppSettings.smartMixProgress.value = 0f
        mixViewIds = outItem.mediaId to inItem.mediaId
        // The blend is the picture from here; a popup opened on the plan moves onto it.
        AppSettings.smartMixPreview.value = null
        mixPreviewIds = null
        mixPreviewKey = ""
        AppSettings.smartMixView.value = MixTransitionView(
            outgoing = deck(outItem, out, outgoingAnalysis, geometry.outFrom, geometry.outTo),
            incoming = deck(inItem, into, incomingAnalysis, geometry.inFrom, geometry.inTo),
            outStart = outStart,
            outEnd = outEnd,
            inStart = geometry.inStart,
            inEnd = geometry.inEnd,
            beats = beats,
            beatMarks = marks,
            fadeOut = fadeOut,
            fadeIn = fadeIn,
            bassSwapAt = when {
                render.style == TransitionStyle.DJ_FILTER && render.filterVariant == FilterTransitionVariant.BASS_HANDOFF ->
                    render.filterSwapAtF
                render.bassSwap -> render.swapAtF
                else -> -1f
            },
        )
        republishWaves()
    }

    private fun clearMixView() {
        mixViewJob?.cancel()
        mixViewJob = null
        mixWavePair = null
        mixViewIds = null
        outgoingWave = null
        incomingWave = null
        pendingWaveIds.clear()
        failedWaveAt.clear()
        AppSettings.smartMixView.value = null
    }

    /** Whether [beatMs] and [anchor] describe the grid [last] already published, to within a tick's jitter. */
    private fun sameGrid(last: MixBlend, beatMs: Float, anchor: Long): Boolean {
        if (beatMs <= 0f || last.beatMs <= 0f) return beatMs <= 0f && last.beatMs <= 0f
        if (abs(beatMs - last.beatMs) > beatMs * TEMPO_TOLERANCE) return false
        val beatNanos = (beatMs * 1_000_000.0).toLong().coerceAtLeast(1L)
        // Distance between the two anchors, the short way round one beat.
        val offset = Math.floorMod(anchor - last.beatAnchorNanos, beatNanos)
        return minOf(offset, beatNanos - offset) <= ANCHOR_TOLERANCE_NANOS
    }

    /** Starts [Phase.SLEEP_FADE]: the track playing right now is faded to silence on its own, over
     * `fade` ms — the same span a real transition into the next track would have spent on this
     * side of the blend — and then paused. */
    private fun beginSleepFadeOut(fade: Long) {
        val out = active()
        sleepFadeMs = fade.coerceAtLeast(1L)
        sleepFadeStartPositionMs = out.currentPosition
        sleepFadeStartGain = out.volume
        outgoing = out
        incoming = null
        handedOff = false
        Log.d(TAG, "sleep timer due: fading out over ${fade}ms instead of transitioning")
        phase = Phase.SLEEP_FADE
    }

    /** The fade-out proper. Mirrors [driveFade]'s curve on the outgoing side — same [fallGain],
     * same position-driven progress — but there is no incoming track to weigh it against, so the
     * span is simply [sleepFadeMs]. */
    private fun driveSleepFade() {
        val out = outgoing ?: return finishSleepFade()
        // The listener turned the timer off mid-fade — nothing left to do but
        // hand the track back at full volume and let ordinary transition
        // logic resume next tick.
        if (!SleepTimer.afterTrack.value) {
            out.volume = 1f
            outgoing = null
            phase = Phase.IDLE
            return
        }
        val elapsed = (out.currentPosition - sleepFadeStartPositionMs).coerceAtLeast(0L)
        val progress = (elapsed.toFloat() / sleepFadeMs).coerceIn(0f, 1f)
        out.volume = sleepFadeStartGain * fallGain(progress)
        val done = progress >= 1f ||
            out.playbackState == Player.STATE_ENDED ||
            out.playbackState == Player.STATE_IDLE
        if (done) finishSleepFade()
    }

    /** Pauses the track the fade-out was run on and retires the timer that asked for it. */
    private fun finishSleepFade() {
        outgoing?.pause()
        outgoing?.volume = 1f
        SleepTimer.cancel()
        outgoing = null
        phase = Phase.IDLE
    }

    /** Ramps the outgoing track away rather than cutting it, so an interruption has no click in it. */
    private fun driveBail() {
        val leaving = leavingOnBail()
        if (leaving == null) {
            finish()
            return
        }
        val progress = (SystemClock.elapsedRealtime() - bailStartedAt).toFloat() / BAIL_MS
        if (progress < 1f) {
            val fall = if (leaving === outgoing && ranOn(leaving)) 0f else bailFromGain * fallGain(progress)
            leaving.volume = fall
            onBlendHeadroom(headroomFor(1f, fall))
            return
        }
        finish()
    }


    // ---- The loop mix ------------------------------------------------------- Automix's top rung
    // (see [LoopMix]): both songs loop instrumental bars while one tempo ramps from the outgoing
    // song's to the incoming one's.

    private var loopSession: LoopMixSession? = null
    private var loopBuildJob: Job? = null
    private var loopAlignJob: Job? = null

    /** The pair (and analyses) the cached loop plan belongs to, and that plan; null when none is possible. */
    private var loopPlanKey: String? = null
    private var loopPlanned: LoopMix.Plan? = null

    /** Why the pair gets no loop mix, for the log and the stats line; null when it does. */
    private var loopRefusal: String? = null
    private var lastLoopVerdict = ""
    private var loopIncomingStarted = false
    private var lastLoopPositionMs = -1L
    private var lastLoopAnnounceAt = 0L
    private var lastLoopBeat = -1

    /** Synced-lyric spans per media id, once asked: [LyricSpans.spans] null when the song has none. */
    private class LyricSpans(val spans: List<LoopMix.Span>?)

    private val lyricSpans = java.util.concurrent.ConcurrentHashMap<String, LyricSpans>()
    private val lyricsAsked = java.util.concurrent.ConcurrentHashMap.newKeySet<String>()

    /** Asks for [item]'s synced lyrics once; a loop they vouch for needs no vocal mask. */
    private fun askLyrics(item: MediaItem, durationMs: Long) {
        val id = item.mediaId
        if (!lyricsAsked.add(id)) return
        scope.launch(Dispatchers.IO) {
            val lines = runCatching { syncedLines(item, durationMs) }.getOrNull()
            // Only line-synced lyrics say where a voice is; plain text says nothing about time.
            val spans = lines?.takeIf { found -> found.count { it.timeMs > 0 } >= 4 }?.let { found ->
                LoopMix.sungSpans(
                    found.map { line ->
                        val end = line.sungUntilMs ?: line.words.lastOrNull()?.endMs
                        LoopMix.Line(line.timeMs, end, blank = line.isGap || line.text.isBlank())
                    },
                )
            }
            lyricSpans[id] = LyricSpans(spans)
        }
    }

    /** Why [current] -> [next] can't be a loop mix right now, or null when it can. */
    private fun loopRefusalFor(player: ExoPlayer, current: MediaItem, next: MediaItem, state: SmartAnalysis): String? = when {
        !LoopMixRenderer.available -> "no renderer"
        AppSettings.playbackSpeed.value != 1f -> "playback speed is not 1x"
        player.skipSilenceEnabled -> "skip silence is on"
        SleepTimer.afterTrack.value -> "sleep timer"
        state.current != TrackAnalysisState.ANALYSED || state.next != TrackAnalysisState.ANALYSED -> "waiting on analysis"
        isSourceBacked(current) || isSourceBacked(next) -> "analysed off another recording"
        loopPortOf(player)?.supportsLoopMix != true -> "this output can't take it"
        loopPortOf(standby()) == null -> "no standby sink"
        else -> null
    }

    /** A track whose analysis reads a matched YouTube recording rather than what plays. */
    private fun isSourceBacked(item: MediaItem): Boolean {
        val uri = item.localConfiguration?.uri ?: return true
        return uri.getQueryParameter("v") == null && uri.authority == "source"
    }

    /**
     * The loop mix for [current] -> [next], planned once per pair and analysis,
     * or null when the pair gets none (see [loopRefusal]).
     */
    private fun loopPlanFor(
        player: ExoPlayer,
        current: MediaItem,
        next: MediaItem,
        currentAnalysis: TrackAnalysis,
        nextAnalysis: TrackAnalysis,
        durationMs: Long,
        nextDurationMs: Long,
        state: SmartAnalysis,
    ): LoopMix.Plan? {
        val pair = "${current.mediaId}->${next.mediaId}"
        loopRefusalFor(player, current, next, state)?.let { why ->
            noteLoopVerdict(pair, null, why)
            return null
        }
        askLyrics(current, durationMs)
        askLyrics(next, nextDurationMs)
        val outLyrics = lyricSpans[current.mediaId]
        val inLyrics = lyricSpans[next.mediaId]
        if (outLyrics == null || inLyrics == null) {
            noteLoopVerdict(pair, null, "waiting on lyrics")
            return null
        }
        val key = "$pair|${System.identityHashCode(currentAnalysis)}|${System.identityHashCode(nextAnalysis)}"
        val cached = loopPlanned
        // Kept while its loop is still far enough ahead to set up; a seek past
        // that plans again from the new playhead.
        if (key == loopPlanKey && (cached == null || cached.out.loopStart * 1000 - player.currentPosition >= LOOP_MIN_LEAD_MS)) {
            return cached
        }
        val why = StringBuilder()
        val plan = LoopMix.plan(
            out = currentAnalysis,
            outDuration = durationMs / 1000.0,
            inn = nextAnalysis,
            inDuration = nextDurationMs / 1000.0,
            earliestOutSec = player.currentPosition / 1000.0 + LOOP_SETUP_SECONDS,
            sungOut = outLyrics.spans,
            sungIn = inLyrics.spans,
            why = why,
        )
        loopPlanKey = key
        loopPlanned = plan
        val lyricsNote = "lyrics ${if (outLyrics.spans != null) "out" else "-"}/${if (inLyrics.spans != null) "in" else "-"}"
        noteLoopVerdict(pair, plan, if (plan == null) "$why; $lyricsNote" else null)
        return plan
    }

    private fun noteLoopVerdict(pair: String, plan: LoopMix.Plan?, refusal: String?) {
        loopRefusal = refusal
        val verdict = "$pair: " + (plan?.let { "loop mix at ${"%.2f".format(Locale.ROOT, it.out.loopStart)}s · ${describeLoop(it)}" } ?: "no loop mix ($refusal)")
        if (verdict == lastLoopVerdict) return
        lastLoopVerdict = verdict
        Log.d(TAG, "loop $verdict")
    }

    /** "out 4-bar, clear by lyrics · in 2-bar, clear by mask · 111 → 85 BPM over 11 bars". */
    private fun describeLoop(plan: LoopMix.Plan): String {
        val from = plan.out.bpm.roundToInt()
        val to = plan.targetBpm.roundToInt()
        val tempo = if (from == to) "$from BPM" else "$from → $to BPM over ${plan.rampBars} bars"
        val fold = when {
            plan.fold > 1 -> " (next in double time)"
            plan.fold < 1 -> " (next in half time)"
            else -> ""
        }
        fun side(pick: LoopMix.Pick): String {
            val by = when (pick.checkedBy) {
                LoopMix.Check.LYRICS -> "lyrics"
                LoopMix.Check.MASK -> "mask"
                LoopMix.Check.LYRICS_AND_MASK -> "lyrics + mask"
            }
            return "${pick.bars}-bar, clear by $by"
        }
        return "out ${side(plan.out)} · in ${side(plan.inn)} · $tempo$fold"
    }

    /** Starts building the decks, [LOOP_ARM_LEAD_MS] before the loop: decoding both regions and
     * loading the renderer happen off the main thread, then [armLoop] puts them on the sinks. */
    private fun beginLoop(
        out: ExoPlayer,
        plan: LoopMix.Plan,
        outItem: MediaItem,
        inItem: MediaItem,
        durationMs: Long,
        nextDurationMs: Long,
    ) {
        val into = standby()
        if (out === into) return
        val nextIndex = out.nextMediaItemIndex
        if (nextIndex == C.INDEX_UNSET) return
        val outPort = loopPortOf(out) ?: return
        val inPort = loopPortOf(into) ?: return
        endEase(clickless = false)
        phase = Phase.LOOP_ARMING
        smartFadeActive = true
        handedOff = false
        outgoing = out
        incoming = into
        outgoingItemIndex = out.currentMediaItemIndex
        armDeadline = SystemClock.elapsedRealtime() + LOOP_BUILD_TIMEOUT_MS
        armAutoMixVisual(out, into, nextIndex, (0 until out.mediaItemCount).map(out::getMediaItemAt))
        holdAtEnd(out)
        val sampleRate = outPort.sampleRate
        val inLevel = (loudnessGain(inItem.mediaId) / loudnessGain(outItem.mediaId))
            .takeIf { it.isFinite() && it > 0f } ?: 1f
        Log.d(
            TAG,
            "loop build ${outItem.mediaId}->${inItem.mediaId} at ${sampleRate}Hz, loop at " +
                "${"%.2f".format(Locale.ROOT, plan.out.loopStart)}s, playhead ${out.currentPosition}ms",
        )
        loopBuildJob = scope.launch {
            val began = SystemClock.elapsedRealtime()
            val session = withContext(Dispatchers.Default) {
                runCatching {
                    LoopMixSession.build(plan, outItem.mediaId, inItem.mediaId, sampleRate, inLevel) { side, from, to ->
                        if (side == LoopMix.Side.OUT) {
                            loopRegion(outItem, durationMs, from, to, sampleRate)
                        } else {
                            loopRegion(inItem, nextDurationMs, from, to, sampleRate)
                        }
                    }
                }.onFailure { Log.w(TAG, "loop build failed", it) }.getOrNull()
            }
            if (phase != Phase.LOOP_ARMING || outgoing !== out) {
                session?.close()
                return@launch
            }
            if (session == null) {
                loopFallBack("the decks would not build")
                return@launch
            }
            Log.d(TAG, "loop decks built in ${SystemClock.elapsedRealtime() - began}ms")
            armLoop(session, out, into, nextIndex, outPort, inPort)
        }
    }

    /** The decks are built: the incoming player loads its song, and both sinks are armed. */
    private fun armLoop(
        session: LoopMixSession,
        out: ExoPlayer,
        into: ExoPlayer,
        nextIndex: Int,
        outPort: LoopMixPort,
        inPort: LoopMixPort,
    ) {
        val items = (0 until out.mediaItemCount).map { out.getMediaItemAt(it) }
        queuedItemCount = items.size
        into.skipSilenceEnabled = false
        into.repeatMode = out.repeatMode
        into.shuffleModeEnabled = false
        into.setToneAwareSpeed(AppSettings.playbackSpeed.value)
        // Silent through its own sink until the handover, so the player's
        // volume stays where the listener's ear expects it.
        into.volume = 1f
        out.volume = 1f
        filters.open()
        onBlendHeadroom(1f)
        into.setMediaItems(items, nextIndex, (session.inStartTrack * 1000).roundToLong())
        items.getOrNull(nextIndex)?.let { item ->
            val after = into.nextMediaItemIndex
            val afterId = if (after == C.INDEX_UNSET) null else items.getOrNull(after)?.mediaId
            onArmIncoming(item, afterId)
        }
        into.playWhenReady = false
        inPort.armIncoming(LoopMixPort.InArm((session.handoverTrack * 1_000_000).roundToLong()))
        into.prepare()
        session.attach(outPort, inPort)
        loopSession = session
        loopIncomingStarted = false
        lastLoopPositionMs = -1L
        lastLoopBeat = -1
        Log.d(
            TAG,
            "loop armed: takeover at ${session.takeoverUs}us (stream offset ${outPort.streamOffsetUs}us), " +
                "incoming from ${"%.3f".format(Locale.ROOT, session.inStartTrack)}s, handover at " +
                "${"%.3f".format(Locale.ROOT, session.handoverTrack)}s, mix ${"%.1f".format(Locale.ROOT, session.clock.elementAt)}s",
        )
        items.getOrNull(nextIndex)?.let(onArmAutoMixIncoming)
    }

    /** Waits for the outgoing sink to splice over to the renderer. */
    private fun driveLoopArming() {
        val out = outgoing ?: return loopBail("no outgoing player")
        if (!out.playWhenReady) return loopBail("paused before the loop")
        val session = loopSession
        if (session == null) {
            if (SystemClock.elapsedRealtime() > armDeadline) loopFallBack("the decks took too long")
            return
        }
        if (session.outPort.interrupted) return loopBail("the outgoing sink was flushed", settle = false)
        if (session.outPort.tookOver) {
            phase = Phase.LOOP_RUNNING
            AppSettings.smartTransitionWindow.value = null
            AppSettings.smartMixInProgress.value = true
            scope.launch(Dispatchers.Default) {
                session.outPort.spliceLag()?.let { (lag, score) ->
                    Log.d(
                        TAG,
                        "loop splice: deck ${"%+.2f".format(Locale.ROOT, lag * 1000.0 / session.sampleRate)}ms " +
                            "against its song (r=${"%.3f".format(Locale.ROOT, score)})",
                    )
                }
            }
            return
        }
        val m = session.mixSeconds(System.nanoTime(), out.isPlaying) ?: return
        if (m > 1.0) loopBail("the sink never reached the loop")
    }

    /** The mix is running: starts the incoming player, aligns it, hands the session over, and ends. */
    private fun driveLoopMix() {
        val session = loopSession ?: return finish()
        val out = outgoing ?: return loopBail("no outgoing player")
        val into = incoming ?: return loopBail("no incoming player")
        val sessionPlayer = if (handedOff) into else out
        if (session.outPort.interrupted || (loopIncomingStarted && session.inPort.interrupted)) {
            return loopBail("a sink was flushed", settle = false)
        }
        if (!sessionPlayer.playWhenReady) return loopBail("paused", settle = true)
        val now = System.nanoTime()
        val m = session.mixSeconds(now, out.isPlaying) ?: return
        if (!loopIncomingStarted && m >= session.inStartAt) {
            into.playWhenReady = true
            loopIncomingStarted = true
        }
        if (loopIncomingStarted && loopAlignJob == null && into.isPlaying &&
            session.inPort.positionUs != C.TIME_UNSET && m >= session.inStartAt + LOOP_ALIGN_SETTLE_SECONDS
        ) {
            startLoopAlignment(session)
        }
        val visualEnd = session.clock.releaseAt
        if (m >= 0.0) AutoMixVisualFeed.start(visualGeneration, m.coerceAtMost(visualEnd))
        if (!handedOff && m >= session.clock.handoffAt) {
            handOff(out, into, m, visualEnd)
        }
        if (m >= 0.0) {
            AutoMixVisualFeed.advance(visualGeneration, m.coerceAtMost(visualEnd), visualEnd)
            if (m >= visualEnd) AutoMixVisualFeed.complete(visualGeneration)
        }
        publishLoopBeat(session, m, now)
        announceLoopPosition()
        if (m >= session.clock.elementAt + LOOP_END_MARGIN_SECONDS) finishLoop()
    }

    /** Puts the incoming player exactly in step with the deck it takes over from, while it is still
     * silent: measures the offset on both sinks' own clocks, and has its sink drop frames or
     * insert silence to cancel it. */
    private fun startLoopAlignment(session: LoopMixSession) {
        loopAlignJob = scope.launch {
            repeat(LOOP_ALIGN_ROUNDS) { round ->
                val samples = ArrayList<Double>(LOOP_ALIGN_SAMPLES)
                repeat(LOOP_ALIGN_SAMPLES) {
                    session.offsetNow(System.nanoTime())?.let(samples::add)
                    delay(LOOP_ALIGN_SAMPLE_MS)
                }
                if (samples.size < LOOP_ALIGN_SAMPLES / 2) return@launch
                samples.sort()
                val error = samples[samples.size / 2]
                val spread = samples.last() - samples.first()
                Log.d(
                    TAG,
                    "loop align $round: incoming ${"%+.2f".format(Locale.ROOT, error * 1000)}ms against the deck " +
                        "(spread ${"%.2f".format(Locale.ROOT, spread * 1000)}ms)",
                )
                session.recordAligned(error)
                if (LoopMixSession.aligned(error)) return@launch
                // A shift lands where the sink is processing, its lead ahead of
                // what is heard, and runs for as long as it is: both have to
                // have played out before the next reading means anything.
                val port = session.inPort
                val lead = if (port.processedUs != C.TIME_UNSET && port.positionUs != C.TIME_UNSET) {
                    ((port.processedUs - port.positionUs).coerceAtLeast(0L)) / 1e6
                } else {
                    1.0
                }
                session.correct(error)
                delay(((lead + abs(error) + 0.4) * 1000).roundToLong().coerceIn(300L, 12_000L))
            }
            session.offsetNow(System.nanoTime())?.let {
                session.recordAligned(it)
                Log.d(TAG, "loop align: left at ${"%+.2f".format(Locale.ROOT, it * 1000)}ms")
            }
        }
    }

    /** The scrubber's beat pulse, on the mix's own beats (they move through the ramp). */
    private fun publishLoopBeat(session: LoopMixSession, m: Double, now: Long) {
        if (m < 0) return
        val (beat, _) = session.clock.beatAt(m)
        val times = session.clock.beatTimes
        if (beat == lastLoopBeat || beat !in 0 until times.size - 1) return
        lastLoopBeat = beat
        val beatMs = ((times[beat + 1] - times[beat]) * 1000).toFloat()
        val anchor = now - ((m - times[beat]) * 1e9).roundToLong()
        AppSettings.smartMixBlend.value = MixBlend(beatMs = beatMs, beatAnchorNanos = anchor, playing = true)
    }

    /** Re-anchors the session's controllers on the mix's playhead: at every loop wrap (a deliberate
     * jump back) and every couple of seconds through the ramp, where the song runs at the ramp's
     * tempo rather than at 1x. */
    private fun announceLoopPosition() {
        val position = loopPositionMs() ?: return
        val now = SystemClock.elapsedRealtime()
        val wrapped = lastLoopPositionMs >= 0 && position < lastLoopPositionMs - LOOP_WRAP_MS
        lastLoopPositionMs = position
        if (wrapped || now - lastLoopAnnounceAt >= LOOP_ANNOUNCE_MS) {
            lastLoopAnnounceAt = now
            onMixPositionJump(wrapped)
        }
    }

    /** Where the session's song is during a loop mix, from the mix's own clock: looping, following
     * the ramp, and on its own after the release. Null outside one, where the player's own
     * position is the truth. */
    fun loopPositionMs(): Long? {
        if (phase != Phase.LOOP_RUNNING) return null
        val session = loopSession ?: return null
        val playing = outgoing?.isPlaying ?: return null
        val m = session.mixSeconds(System.nanoTime(), playing) ?: return null
        if (m < 0) return null
        val side = if (handedOff) LoopMix.Side.IN else LoopMix.Side.OUT
        val position = LoopMix.positionAt(session.clock, side, m) ?: return null
        return (position * 1000).roundToLong()
    }

    /** The mix played out: the incoming player is the song, the outgoing one is retired. */
    private fun finishLoop() {
        val session = loopSession
        Log.d(
            TAG,
            "loop mix done: incoming ${"%+.2f".format(Locale.ROOT, session?.alignedErrorMs ?: Double.NaN)}ms " +
                "against the deck at the handover",
        )
        loopAlignJob?.cancel()
        loopAlignJob = null
        loopSession = null
        session?.outPort?.disarm()
        session?.inPort?.disarm()
        finish()
        session?.renderer?.let(::closeLater)
    }

    /** The mix can't go on (a pause, a seek, a skip, a flush): settles onto whichever song is ahead
     * in it, at the mix's own position for it — or, when [settle] is false, leaves the session
     * player where something else already put it. */
    private fun loopBail(reason: String, settle: Boolean = true) {
        cancelAutoMixVisual()
        val session = loopSession
        Log.d(TAG, "loop mix stops ($phase): $reason")
        loopBuildJob?.cancel()
        loopBuildJob = null
        loopAlignJob?.cancel()
        loopAlignJob = null
        loopSession = null
        val out = outgoing
        val into = incoming
        val wasHandedOff = handedOff
        val m = session?.mixSeconds(System.nanoTime(), playing = false)
        val tookOver = session?.outPort?.tookOver == true
        session?.outPort?.disarm()
        session?.inPort?.disarm()
        // The settle point, worked out before [finish] forgets the plan.
        val target: Long? = when {
            session == null -> null
            wasHandedOff -> m?.let { LoopMix.positionAt(session.clock, LoopMix.Side.IN, it) }?.let { (it * 1000).roundToLong() }
            tookOver -> (m?.takeIf { it >= 0 }?.let { LoopMix.positionAt(session.clock, LoopMix.Side.OUT, it) }
                ?: session.plan.out.loopStart).let { (it * 1000).roundToLong() }
            else -> null
        }
        finish()
        session?.renderer?.let(::closeLater)
        // The session player, after [finish]: idle by then, so the seek's own
        // discontinuity can't come back here as another bail.
        val sessionPlayer = if (wasHandedOff) into else out
        if (sessionPlayer != null && target != null && (settle || (!wasHandedOff && tookOver))) {
            sessionPlayer.seekTo(target)
        }
    }

    /** The loop mix isn't happening after all: the pair takes the planner's blend instead. */
    private fun loopFallBack(reason: String) {
        Log.d(TAG, "loop mix falls back to a blend: $reason")
        loopPlanned = null
        loopRefusal = reason
        loopBail(reason, settle = false)
    }

    /** Frees the renderer once the retired sink is certain to have stopped calling it. */
    private fun closeLater(renderer: LoopMixRenderer) {
        closeLoopRendererLater(scope, LOOP_RENDERER_CLOSE_DELAY_MS, renderer)
    }

    // ---- Stats for nerds ----------------------------------------------------

    private var lastSmartPlan: TransitionPlan? = null
    private var lastSmartPlanStartMs = 0L

    /**
     * The detailed Automix line under the stream stats: both songs' analysis
     * while it waits, then the planned mix and why a pair isn't beatmatched.
     */
    private fun publishAutomixDetail() {
        val player = active()
        val item = player.currentMediaItem
        val text = when {
            !AppSettings.smartFadeEnabled.value || item == null || mixingHeld() -> null
            else -> describeAutomix(player, item)
        }
        if (AppSettings.automixDetail.value != text) AppSettings.automixDetail.value = text
    }

    private fun describeAutomix(player: ExoPlayer, item: MediaItem): String {
        val session = loopSession
        if (session != null) {
            val m = session.mixSeconds(System.nanoTime(), outgoing?.isPlaying ?: false)
            val stage = when {
                phase == Phase.LOOP_ARMING || m == null || m < 0 ->
                    "loop mix in ${ceil(-(m ?: -LOOP_ARM_LEAD_MS / 1000.0)).toInt().coerceAtLeast(0)} s"
                m < session.clock.releaseAt -> "looping"
                else -> "letting go"
            }
            val aligned = session.alignedErrorMs.takeIf { it.isFinite() }
                ?.let { " · handover ${"%+.1f".format(Locale.ROOT, it)} ms" }.orEmpty()
            return "Automix · $stage · ${describeLoop(session.plan)}$aligned"
        }
        val nextIndex = player.nextMediaItemIndex
        val next = if (nextIndex == C.INDEX_UNSET) null else player.getMediaItemAt(nextIndex)
        val planned = loopPlanned
        if (planned != null && next != null && loopPlanKey?.startsWith("${item.mediaId}->${next.mediaId}|") == true) {
            val inSeconds = (planned.out.loopStart - player.currentPosition / 1000.0).coerceAtLeast(0.0)
            return "Automix · loop mix in ${ceil(inSeconds).toInt()} s · ${describeLoop(planned)}"
        }
        val plan = lastSmartPlan
        if (plan != null && !plan.blocked && next != null && AppSettings.smartTransitionWindow.value != null) {
            val inSeconds = ((lastSmartPlanStartMs - player.currentPosition) / 1000.0).coerceAtLeast(0.0)
            val whenText = if (inSeconds > 0) "in ${ceil(inSeconds).toInt()} s" else "now"
            val bars = if (plan.beatSeconds > 0) (plan.fadeSeconds / (4 * plan.beatSeconds)).roundToInt() else 0
            val length = if (bars > 0) "$bars bars" else "${"%.1f".format(Locale.ROOT, plan.fadeSeconds)} s"
            val why = plan.policyReasons.firstOrNull()?.let { " · $it" }.orEmpty()
            val noLoop = loopRefusal?.let { " · no loop: $it" }.orEmpty()
            return when (plan.transitionStyle) {
                TransitionStyle.EQUAL_POWER -> "Automix · crossfading $whenText · ${"%.0f".format(Locale.ROOT, plan.fadeSeconds)} s$why$noLoop"
                TransitionStyle.DJ_FILTER -> "Automix · filter mix $whenText · $length$why$noLoop"
                else -> {
                    val rate = plan.incomingPlaybackRate
                    val stretch = if (abs(rate - 1) < 0.0005) "same tempo" else "next at ${"%.3f".format(Locale.ROOT, rate)}×"
                    "Automix · mixing $whenText · $length · $stretch$noLoop"
                }
            }
        }
        fun label(target: MediaItem?, outgoing: Boolean): String {
            if (target == null) return "none"
            val analysis = analysisFor(target)
            val state = stateOf(target, analysis)
            if (state == TrackAnalysisState.ANALYSING) return "analysing…"
            if (state == TrackAnalysisState.WAITING) return "waiting"
            if (state == TrackAnalysisState.FAILED || !analysis.isUsable) return "failed"
            val side = if (outgoing) analysis.tailBeats else analysis.headBeats
            val bpm = side?.bpm ?: analysis.bpm
            val confidence = side?.confidence ?: analysis.beatConfidence
            val key = analysis.key.takeIf { it.isNotBlank() }?.let { " $it" }.orEmpty()
            val grid = if (side != null) "model grid" else "dsp grid"
            val refining = if (state == TrackAnalysisState.REFINING) ", refining" else ""
            return "analysed (${bpm.roundToInt()} BPM$key, $grid ${"%.2f".format(Locale.ROOT, confidence)}$refining)"
        }
        return "Automix · this song: ${label(item, true)} · next: ${label(next, false)}"
    }

    // ---- Lifecycle of a transition -----------------------------------------

    /** Abandons whatever is in flight. What has to be put back depends entirely on whether
     * [startFade] got as far as swapping the roles. */
    private fun bail() {
        cancelAutoMixVisual()
        if (phase == Phase.IDLE || phase == Phase.BAILING) return
        if (phase == Phase.LOOP_ARMING || phase == Phase.LOOP_RUNNING) {
            loopBail("interrupted", settle = false)
            return
        }
        Log.d(TAG, "bail from $phase")
        AppSettings.smartMixInProgress.value = false
        AppSettings.smartMixBlend.value = null
        clearMixView()
        if (!handedOff && phase != Phase.FADING) {
            // Nothing was ever audible; no ramp to run.
            finish()
            return
        }
        // Glided open rather than snapped: both tracks are audible here, and
        // if the bail caught a bass swap mid-handover a low end is currently
        // lifted out. Dropping a 24 dB/octave filter in one buffer is the click
        // this ramp exists to avoid.
        filters.open()
        // Whichever track is *not* the session's is the one ramped away: the
        // outgoing tail after the handoff, the incoming track before it.
        if (handedOff) incoming?.volume = 1f else outgoing?.volume = 1f
        bailFromGain = leavingOnBail()?.volume ?: 0f
        bailStartedAt = SystemClock.elapsedRealtime()
        phase = Phase.BAILING
    }

    private fun leavingOnBail(): ExoPlayer? = if (handedOff) outgoing else incoming

    private fun finish() {
        clearAutoMixVisual()
        val wasTransitioning = phase != Phase.IDLE
        if (phase != Phase.IDLE) {
            Log.d(TAG, "finish from $phase")
            // Stamped under this guard rather than beside the assignment at the bottom, because
            // this function is idempotent and gets called with nothing in flight: marking every
            // one of those as a transition just ended would keep pushing the mark forward and hold
            settledAt = SystemClock.elapsedRealtime()
        }
        AppSettings.smartMixInProgress.value = false
        AppSettings.smartMixBlend.value = null
        clearMixView()
        // Before anything else: a transition that never handed off leaves the
        // outgoing player as the session, and it must not pause at the end of
        // its track for a blend that is not coming.
        releaseHold()
        // Unconditional and idempotent, like the speed reset below: correct whether or not this
        // transition ever filtered anything.
        if (handedOff && render.echo) outgoing?.volume = 0f
        filters.open()
        filters.parkEchoes()
        onBlendHeadroom(1f)
        render = Render()
        nudgeUntil = 0L

        if (handedOff) {
            // The roles have already traded: the incoming player is the session
            // and owns the queue from here, and the outgoing one is spare.
            incoming?.let {
                it.volume = 1f
                // Undoes whatever [begin] stacked on for a beatmatched handoff,
                // walked back a beat at a time over a few bars rather than in
                // one jump — the tempo lurch a DJ never lets anyone hear. An
                // unstretched track goes straight to the listener's speed.
                beginEase(it, incomingPlaybackRate, incomingAnalysis)
            }
            outgoing?.let(::retire)
        } else {
            // The transition never became audible, so the session player never
            // moved and the standby is the one to throw away.
            outgoing?.let { out ->
                out.volume = 1f
                // Sped up for a blend that never came: walk it back like any stretch.
                if (outgoingPlaybackRate != 1.0) {
                    beginEase(out, outgoingPlaybackRate, out.currentMediaItem?.let(analysisFor) ?: TrackAnalysis())
                }
            }
            incoming?.let(::retire)
        }

        outgoing = null
        incoming = null
        handedOff = false
        outgoingItemIndex = C.INDEX_UNSET
        queuedItemCount = 0
        incomingCueTimeMs = 0L
        incomingPlaybackRate = 1.0
        outgoingPlaybackRate = 1.0
        rampSteps = 0
        outgoingAnalysis = TrackAnalysis()
        incomingAnalysis = TrackAnalysis()
        phase = Phase.IDLE
        if (wasTransitioning) onSettled()
    }

    /** Still a next track, still playing, still switched on — by whichever setting armed this one. */
    private fun stillWorthFading(): Boolean {
        val stillOn = if (smartFadeActive) AppSettings.smartFadeEnabled.value else configuredFadeMs() > 0L
        return stillOn && (outgoing ?: active()).hasNextMediaItem()
    }

    /** Puts a player back in the drawer: emptied, silent no longer, and on the listener's own
     * playback rate again. */
    private fun retire(player: ExoPlayer) {
        player.stop()
        // Keep the retired timeline so the next transition can reuse it when it still matches the
        // active queue. StandbyQueueTransfer validates every item before reuse and falls back to a
        // full transfer on any mismatch.
        player.pauseAtEndOfMediaItems = false
        player.volume = 1f
        player.setToneAwareSpeed(AppSettings.playbackSpeed.value)
    }

    // ---- Numbers ------------------------------------------------------------

    private fun configuredFadeMs(): Long = AppSettings.crossfadeSeconds.value * 1000L

    /** The configured length, kept off tracks too short to spend it on. A fade that swallows a
     * third of a song stops being a transition and starts being the arrangement. */
    private fun fadeFor(duration: Long): Long {
        val configured = configuredFadeMs()
        if (duration == C.TIME_UNSET || duration <= 0L) return configured
        return minOf(configured, duration / 3).coerceAtLeast(0L)
    }

    /** [filters] addressed by track rather than by session role. The service wires
     * [TransitionFilters.incoming] to the session player's sink and [TransitionFilters.outgoing]
     * to the spare's. */
    private val tracks = object : TransitionFilters {
        override fun incoming(lowPassHz: Float, highPassHz: Float) {
            if (!aimIncoming) return
            if (handedOff) filters.incoming(lowPassHz, highPassHz) else filters.outgoing(lowPassHz, highPassHz)
        }

        override fun outgoing(lowPassHz: Float, highPassHz: Float) {
            if (!aimOutgoing) return
            if (handedOff) filters.outgoing(lowPassHz, highPassHz) else filters.incoming(lowPassHz, highPassHz)
        }

        override fun incomingLeadMs(): Long =
            if (handedOff) filters.incomingLeadMs() else filters.outgoingLeadMs()

        override fun outgoingLeadMs(): Long =
            if (handedOff) filters.outgoingLeadMs() else filters.incomingLeadMs()

        override fun outgoingEcho(delaySeconds: Float, send: Float, dry: Float) {
            if (!aimOutgoing) return
            if (handedOff) {
                filters.outgoingEcho(delaySeconds, send, dry)
            } else {
                filters.incomingEcho(delaySeconds, send, dry)
            }
        }
    }

    /** Which side a ride pass may aim. Both, unless [rideFilters] is evaluating the style at two
     * different points in the blend — one per side, because each side's filter runs its own
     * distance ahead of the speaker. */
    private var aimIncoming = true
    private var aimOutgoing = true

    /** Aims the incoming filter at [incomingAt] and the outgoing one at [outgoingAt]: each the
     * point in the blend its sink is processing *now*, which is seconds past the point being heard
     * — see [TransitionFilterProcessor.leadUs]. */
    private fun rideFilters(incomingAt: Float, outgoingAt: Float?) {
        if (outgoingAt == incomingAt) {
            rideStyle(incomingAt)
            return
        }
        // Incoming first: the few progress-independent branches that open both
        // filters agree with themselves, and the outgoing pass after this one
        // then has the last word on its own side.
        aimOutgoing = false
        rideStyle(incomingAt)
        aimOutgoing = true
        if (outgoingAt == null) return
        aimIncoming = false
        rideStyle(outgoingAt)
        aimIncoming = true
    }

    /** Renders the plan's [TransitionStyle] as filtering across the blend. The gain curve is the
     * same equal-power pair for every style — this is what makes them sound different from each
     * other, and it is the whole of Phase 4. */
    private fun rideStyle(progress: Float) {
        when (render.style) {
            TransitionStyle.DJ_FILTER -> when (render.filterVariant) {
                FilterTransitionVariant.BASS_HANDOFF -> rideFallbackBassHandoff(progress)
                FilterTransitionVariant.SWEEP,
                FilterTransitionVariant.ECHO_RIDE,
                -> rideFilterSweep(progress)
            }
            TransitionStyle.DJ_BLEND ->
                if (render.bassSwap) rideBassSwap(progress) else rideVocalSeparation(progress)
            // GAPLESS is an album being played through, where any filtering would
            // be an edit the record didn't ask for — so it stays open whatever
            // the material does.
            TransitionStyle.GAPLESS -> filters.open()
            // EQUAL_POWER used to be defined the same way: the bottom tier, reached because the
            // evidence was too weak to justify anything more opinionated, therefore don't touch
            // the spectrum.
            TransitionStyle.EQUAL_POWER -> rideVocalSeparation(progress)
        }
        if (render.echo) rideEchoOut(progress)
    }

    /** Echo out, over whatever the style did to the outgoing side: that track stays open — an echo
     * of a muffled signal is only mud — with its low end handed off on the echo beat, the send
     * opening across the beat before it, and the dry signal killed on it. */
    private fun rideEchoOut(progress: Float) {
        val p = progress.toDouble()
        val handover = ((p - (render.echoAt - render.swapWidth)) / render.swapWidth).coerceIn(0.0, 1.0)
        tracks.outgoing(TransitionFilterProcessor.OPEN_HZ, bassCutoff(handover))
        if (p < render.echoFrom) return
        val send = if (p >= render.echoAt) 0.0 else (p - render.echoFrom) / (render.echoAt - render.echoFrom)
        tracks.outgoingEcho(render.echoSecondsF, send.toFloat(), echoDry(progress))
    }

    /** The outgoing dry level in an echo out: whole until the echo beat, gone a fraction of a beat after. */
    private fun echoDry(progress: Float): Float =
        (1.0 - ((progress - render.echoAt) / render.echoKill).coerceIn(0.0, 1.0)).toFloat()

    /** How loud the outgoing track actually is at [progress] — uncapped, since an echo tail runs
     * past the end of the blend — for the headroom trim: its fader, or with an echo out, where the
     * fader stays up for the repeats and the chain does the fading. */
    private fun outgoingLevel(progress: Float, wallSpan: Float): Float {
        if (!render.echo) return mixFall(progress)
        val sinceEcho = (progress - render.echoAt.toFloat()) * wallSpan
        val repeats = if (sinceEcho > 0f) sinceEcho / (render.echoSecondsF * 1000f) else 0f
        val wet = if (sinceEcho > 0f) ECHO_LEVEL * ECHO_DECAY.pow(repeats) else 0f
        return maxOf(echoDry(progress), wet)
    }

    /** The minimum intervention: pull two colliding vocals apart, and otherwise leave the spectrum
     * alone. */
    private fun rideVocalSeparation(progress: Float) {
        val amount = render.vocalOverlap.coerceIn(0.0, 1.0)
        if (amount <= 0.0) {
            filters.open()
            return
        }
        val open = TransitionFilterProcessor.OPEN_HZ.toDouble()
        // Both endpoints scaled by the collision, so a marginal clash is nudged
        // and a full one is properly separated, rather than everything getting
        // the same treatment at different speeds.
        val floor = glide(open, VOCAL_SEPARATION_FLOOR_HZ, amount)
        tracks.outgoing(
            glide(open, floor, progress.toDouble().pow(FILTER_SWEEP_SHAPE)).toFloat(),
            TransitionFilterProcessor.OFF_HZ,
        )
        tracks.incoming(
            TransitionFilterProcessor.OPEN_HZ,
            entryHighPass(progress, amount, VOCAL_SEPARATION_HIGH_PASS_HZ, ENTRY_OPEN_BY),
        )
    }

    /** Pulls the outgoing track behind a closing low-pass while the incoming one arrives with its
     * body lifted out, for a pair too far apart in tempo to blend flat. */
    private fun rideFilterSweep(progress: Float) {
        val sweep = render.filterSweep.coerceIn(0.0, 1.0)
        if (sweep <= 0.0) {
            filters.open()
            return
        }
        // Both ends scaled by [filterSweep], so a partial sweep engages less
        // sharply *and* stops short of the floor rather than crawling the same
        // distance more slowly.
        val open = TransitionFilterProcessor.OPEN_HZ.toDouble()
        val entry = glide(open, FILTER_ENTRY_HZ, sweep)
        val floor = glide(open, FILTER_FLOOR_HZ, sweep)
        val cutoff = glide(entry, floor, progress.toDouble().pow(FILTER_SWEEP_SHAPE))
        val entryCorner = entryHighPass(
            progress,
            sweep,
            glide(ENTRY_HIGH_PASS_HZ, VOCAL_SAFE_ENTRY_HIGH_PASS_HZ, render.clash),
            render.vocalEntryOpenBy,
        )
        // Classic and advanced alike: two tempi that don't match are two kicks that flam, and the 300Hz bed
        // keeps the outgoing kick whole. So the low end still changes hands
        // once, on a beat — only one kick is ever playing.
        val handover = ((progress - (render.filterSwapAt - render.swapWidth)) / render.swapWidth).coerceIn(0.0, 1.0)
        tracks.outgoing(cutoff.toFloat(), bassCutoff(handover))
        tracks.incoming(TransitionFilterProcessor.OPEN_HZ, maxOf(entryCorner, bassCutoff(1.0 - handover)))
    }

    /** A compact fallback move for unmatched grids: keep the mids recognisable, remove the two
     * kicks from each other's way, then darken the outgoing deck as the incoming low end takes
     * over. */
    private fun rideFallbackBassHandoff(progress: Float) {
        val p = progress.toDouble()
        val handover = ((p - (render.filterSwapAt - render.swapWidth)) / render.swapWidth).coerceIn(0.0, 1.0)
        val exitAmount = ((p - render.filterSwapAt) / (1.0 - render.filterSwapAt)).coerceIn(0.0, 1.0)
        val handoffTone = glide(
            TransitionFilterProcessor.OPEN_HZ.toDouble(),
            FALLBACK_HANDOFF_FLOOR_HZ,
            exitAmount.pow(FALLBACK_HANDOFF_SHAPE),
        )
        // If timed masks found two singers, start clearing the outgoing vocal
        // range immediately instead of waiting for the bass exchange.
        val vocalTone = glide(
            TransitionFilterProcessor.OPEN_HZ.toDouble(),
            VOCAL_SEPARATION_FLOOR_HZ,
            render.clash * p.pow(VOCAL_SAFE_EXIT_SHAPE),
        )
        val outgoingTone = minOf(handoffTone, vocalTone).toFloat()
        val incomingEntry = entryHighPass(
            progress,
            1.0,
            glide(FALLBACK_HANDOFF_ENTRY_HZ, VOCAL_SAFE_ENTRY_HIGH_PASS_HZ, render.clash),
            render.vocalEntryOpenBy,
        )
        tracks.outgoing(outgoingTone, bassCutoff(handover))
        tracks.incoming(TransitionFilterProcessor.OPEN_HZ, maxOf(incomingEntry, bassCutoff(1.0 - handover)))
    }

    /** Where the incoming track's high-pass sits at [progress]. Rides from [topHz] down to nothing
     * by [openBy] of the fade, so the track is whole well before it is alone — the filter is there
     * to keep it out of the outgoing vocal's way during the overlap. */
    private fun entryHighPass(progress: Float, amount: Double, topHz: Double, openBy: Double): Float {
        val remaining = (1.0 - progress / openBy).coerceIn(0.0, 1.0)
        return glide(TransitionFilterProcessor.OFF_HZ.toDouble(), topHz, amount * remaining.pow(ENTRY_SHAPE))
            .toFloat()
    }

    /** Geometric interpolation between two cutoffs: [amount] 0 gives [from], 1 gives [to]. */
    private fun glide(from: Double, to: Double, amount: Double): Double =
        from * (to / from).pow(amount.coerceIn(0.0, 1.0))

    /** Hands the low end from one track to the other, once, at the beat the planner chose. */
    private fun rideBassSwap(progress: Float) {
        // 0 before the swap window, 1 after it: how much of the low end has
        // changed hands. Classically a window centred on the swap; advanced,
        // half a beat that ends on it, so the new kick arrives on the one.
        val handover = ((progress - render.swapFrom) / render.swapWidth).coerceIn(0.0, 1.0)
        // The incoming track's own low end is already being held out by the swap, so whichever
        // corner sits higher is the one doing the work. Scaled up by however much the two are
        // actually singing over each other.
        val clash = render.vocalOverlap.coerceIn(0.0, 1.0)
        val entry = maxOf(
            bassCutoff(1.0 - handover),
            entryHighPass(
                progress,
                1.0,
                glide(BLEND_ENTRY_HIGH_PASS_HZ, BLEND_ENTRY_CLASH_HIGH_PASS_HZ, clash),
                render.blendEntryOpenBy,
            ),
        )
        tracks.incoming(TransitionFilterProcessor.OPEN_HZ, entry)
        tracks.outgoing(blendExitLowPass(progress, clash), bassCutoff(handover))
    }

    /** The outgoing track's low-pass through a beat-matched blend: open until [BLEND_EXIT_FROM],
     * then closing to [BLEND_EXIT_LOW_PASS_HZ] by the end. */
    private fun blendExitLowPass(progress: Float, clash: Double): Float {
        val from = render.blendExitFrom
        val amount = ((progress - from) / (1.0 - from)).coerceIn(0.0, 1.0)
        val floor = glide(BLEND_EXIT_LOW_PASS_HZ, BLEND_EXIT_CLASH_LOW_PASS_HZ, clash)
        return glide(TransitionFilterProcessor.OPEN_HZ.toDouble(), floor, amount).toFloat()
    }

    /** [amount] 0 leaves the low end alone; 1 lifts it out entirely. */
    private fun bassCutoff(amount: Double): Float =
        glide(TransitionFilterProcessor.OFF_HZ.toDouble(), BASS_SWAP_HZ, amount).toFloat()

    /** Whether the transition in flight is doing something a plain crossfade could not — which is
     * what [AppSettings.smartMixInProgress] promises the listener when it lights the scrubber up. */
    private fun isRealMix(): Boolean = smartFadeActive && (
        render.style == TransitionStyle.DJ_BLEND ||
            render.style == TransitionStyle.DJ_FILTER ||
            incomingCueTimeMs > 0L ||
            incomingPlaybackRate != 1.0 ||
            outgoingPlaybackRate != 1.0
        )

    /** Equal-power pair: [riseGain]² + [fallGain]² = 1, so the blend never dips. */
    private fun riseGain(progress: Float): Float =
        sin(progress.coerceIn(0f, 1f) * PI.toFloat() / 2f)

    private fun fallGain(progress: Float): Float =
        cos(progress.coerceIn(0f, 1f) * PI.toFloat() / 2f)

    /** The incoming fader for the blend in flight. Classic Automix — and every non-DJ style — is
     * the equal-power [riseGain]. */
    private fun mixRise(progress: Float): Float {
        if (!render.advanced) return riseGain(progress)
        val styled = when (render.style) {
            TransitionStyle.DJ_BLEND ->
                if (render.bassSwap) held(riseGain(progress), riseGain(progress / render.swapAtF)) else riseGain(progress)
            // One smooth pair for every filter gesture: the filters are what
            // tell the variants apart, and the low end changes hands on a beat
            // in all of them, so no fader needs to sit at full to make room.
            TransitionStyle.DJ_FILTER -> riseGain(progress.pow(FILTER_RISE_SHAPE))
            else -> riseGain(progress)
        }
        val vocalSafe = riseGain(progress.pow(VOCAL_SAFE_RISE_SHAPE))
        return styled + (vocalSafe - styled) * render.clash.toFloat()
    }

    /** The outgoing fader, [mixRise]'s partner: held at full in a blend until [Render.fallFrom] —
     * the swap, but never past the midpoint or within a bar of the end — and a smooth fall in a
     * filter ride, where the closing low-pass is already taking it away. */
    private fun mixFall(progress: Float): Float {
        if (!render.advanced) return fallGain(progress)
        // The fader carries the repeats too, so an echo out leaves it up and
        // fades the dry signal in the chain instead — see [rideEchoOut].
        if (render.echo) return 1f
        val styled = when (render.style) {
            TransitionStyle.DJ_BLEND -> {
                if (!render.bassSwap) {
                    fallGain(progress)
                } else {
                    val from = render.fallFrom
                    held(fallGain(progress), if (progress <= from) 1f else fallGain((progress - from) / (1f - from)))
                }
            }
            TransitionStyle.DJ_FILTER -> fallGain(progress.pow(FILTER_FALL_SHAPE))
            else -> fallGain(progress)
        }
        val vocalSafe = fallGain(progress.pow(VOCAL_SAFE_FALL_SHAPE))
        return styled + (vocalSafe - styled) * render.clash.toFloat()
    }

    /** [dj] as far as [Render.holdFaders] allows, the rest of the way back toward [plain]. */
    private fun held(plain: Float, dj: Float): Float = plain + (dj - plain) * render.holdFaders

    // ---- Phase lock ---------------------------------------------------------

    /** Keeps the incoming track's beats on the outgoing track's, the way a DJ rides the jog wheel:
     * measure how far apart the two beats are, then run the incoming track a few percent fast or
     * slow for just long enough to close the gap. */
    private fun holdPhase(out: ExoPlayer, into: ExoPlayer, progress: Float) {
        val now = SystemClock.elapsedRealtime()
        if (nudgeUntil != 0L) {
            // A pause mid-pulse ends it early; the next reading picks up the rest.
            if (now < nudgeUntil && into.isPlaying) return
            nudgeUntil = 0L
            into.setToneAwareSpeed(incomingBaseSpeed())
            lockQuietUntil = now + LOCK_SETTLE_MS
            lockCount = 0
            return
        }
        // Once the outgoing track is on its way out its beat stops mattering.
        if (progress >= LOCK_UNTIL || now < lockQuietUntil) return
        if (!out.isPlaying || !into.isPlaying) {
            lockCount = 0
            return
        }
        val error = phaseError(out, into)
        if (error.isNaN()) return
        lockErrors[lockCount++] = error
        if (lockCount < LOCK_SAMPLES) return
        lockCount = 0
        lockErrors.sort()
        val median = lockErrors[LOCK_SAMPLES / 2]
        if (abs(median) < LOCK_DEADBAND_SECONDS) {
            lockQuietUntil = now + LOCK_IN_PHASE_MS
            return
        }
        val base = incomingBaseSpeed()
        // Ahead slows down, behind speeds up; the pulse lasts as long as it
        // takes that offset in speed to cover the error.
        // Speeding up is capped so a nudge stacked on a large stretch never
        // takes the incoming track past [MAX_TOTAL_SPEED_UP].
        val factor = if (median > 0) {
            1f - NUDGE
        } else {
            minOf(1f + NUDGE, (MAX_TOTAL_SPEED_UP / incomingPlaybackRate).toFloat())
        }
        if (factor <= 1f && median < 0) return
        into.setToneAwareSpeed(base * factor)
        nudgeUntil = now + (abs(median) / (base * abs(factor - 1f)) * 1000).roundToLong().coerceIn(1L, MAX_NUDGE_MS)
    }

    private fun incomingBaseSpeed(): Float = (AppSettings.playbackSpeed.value * incomingPlaybackRate).toFloat()

    /** How far the incoming beat sits ahead (positive) or behind the outgoing one, in
     * incoming-timeline seconds, or NaN when either has no grid or the two are too far apart for
     * this to be a phase error rather than a grid disagreement. */
    private fun phaseError(out: ExoPlayer, into: ExoPlayer): Double {
        if (!beatAt(outgoingAnalysis, positionMs(out) / 1000.0)) return Double.NaN
        val outSince = beatScratch[0]
        val outBeat = beatScratch[1]
        if (!beatAt(incomingAnalysis, positionMs(into) / 1000.0)) return Double.NaN
        val rate = mediaRatio
        val period = minOf(outBeat, beatScratch[1] / rate)
        var diff = (beatScratch[0] / rate - outSince) % period
        if (diff > period / 2) diff -= period else if (diff < -period / 2) diff += period
        if (abs(diff) > period * LOCK_MAX_BEATS) return Double.NaN
        return diff * rate
    }

    /** Where [positionSec] falls in [analysis]'s beat: seconds past the last beat into
     * [beatScratch]`[0]`, that beat's length into `[1]`. False when the track has no grid at all. */
    private fun beatAt(analysis: TrackAnalysis, positionSec: Double): Boolean {
        // The tempo is the authority. A stored beat interval that disagrees with
        // it by more than a quarter is not a beat — a head-only analysis was seen
        // carrying one of 24.7s on a 127 BPM track, which stopped the scrubber's
        // pulse dead for the rest of the blend.
        val fromTempo = if (analysis.bpm > 0.0) 60.0 / analysis.bpm else 0.0
        val interval = analysis.beatInterval
        val nominal = when {
            interval > 0.0 && (fromTempo <= 0.0 || abs(interval / fromTempo - 1.0) < 0.25) -> interval
            fromTempo > 0.0 -> fromTempo
            else -> return false
        }
        val downbeats = analysis.downbeats
        val next = downbeats.binarySearch(positionSec).let { if (it >= 0) it + 1 else -it - 1 }
        val origin: Double
        var beat = nominal
        if (next in 1 until downbeats.size) {
            origin = downbeats[next - 1]
            val bar = downbeats[next] - origin
            // A bar of one to eight beats is a bar, counted from the analyzer's own
            // downbeats. Anything longer is a stretch the analyzer found no
            // downbeat in, and dividing it up would invent a tempo.
            val beatsInBar = (bar / nominal).roundToInt()
            if (beatsInBar in 1..8) beat = bar / beatsInBar
        } else {
            origin = if (next >= 1) downbeats[next - 1] else analysis.firstBeat
        }
        if (beat <= 0.0 || !beat.isFinite()) return false
        beatScratch[0] = ((positionSec - origin) % beat + beat) % beat
        beatScratch[1] = beat
        return true
    }

    // ---- Tempo ease-back ----------------------------------------------------

    /** Starts walking [player] off a beatmatch stretch of [rate], one small step per beat of its
     * own track, instead of snapping it back to the listener's speed the moment the blend ends. */
    private fun beginEase(player: ExoPlayer, rate: Double, analysis: TrackAnalysis) {
        val stretch = rate - 1.0
        if (abs(stretch) < EASE_DONE) {
            player.setToneAwareSpeed(AppSettings.playbackSpeed.value)
            return
        }
        val beat = when {
            analysis.beatInterval > 0.0 -> analysis.beatInterval
            analysis.bpm > 0.0 -> 60.0 / analysis.bpm
            else -> 0.0
        }
        val steps = rampStepsFor(rate)
        easeStep = stretch / steps
        easeRate = rate
        easeStepMs = if (beat > 0.0) (beat * 1000).roundToLong() else EASE_FALLBACK_STEP_MS
        easeItemIndex = player.currentMediaItemIndex
        easeNextAtMs = player.currentPosition + easeStepMs
        easing = player
        // Drops any phase-lock nudge still in flight back onto the plain stretch.
        player.setToneAwareSpeed((AppSettings.playbackSpeed.value * rate).toFloat())
    }

    /** One step of the ease, when the playhead has crossed the next bar. Measured on the track's
     * own position so a pause holds it. */
    private fun driveEase() {
        val player = easing ?: return
        val position = player.currentPosition
        if (player !== active() ||
            player.currentMediaItemIndex != easeItemIndex ||
            position < easeNextAtMs - 2 * easeStepMs ||
            mixingHeld()
        ) {
            endEase()
            return
        }
        if (position < easeNextAtMs) return
        easeRate -= easeStep
        if (abs(easeRate - 1.0) < EASE_DONE) {
            // The last step, the same size as the others.
            endEase(clickless = false)
            return
        }
        player.setToneAwareSpeed((AppSettings.playbackSpeed.value * easeRate).toFloat())
        easeNextAtMs += easeStepMs
    }

    /** Brings the outgoing track up to [outgoingPlaybackRate] over its last [rampSteps] beats
     * before the fade, one [TEMPO_STEP_PER_BEAT] step per beat, so it arrives at the incoming
     * track's tempo instead of the incoming track being slowed to its own. */
    private fun rampOutgoing(out: ExoPlayer) {
        val due = ((out.currentPosition - rampStartMs) / rampStepMs + 1).toInt().coerceIn(0, rampSteps)
        if (due <= rampStep) return
        rampStep = due
        val rate = 1.0 + (outgoingPlaybackRate - 1.0) * due / rampSteps
        out.setToneAwareSpeed((AppSettings.playbackSpeed.value * rate).toFloat())
    }

    /** Beats a tempo change of [rate] takes at [TEMPO_STEP_PER_BEAT]; 0 for none. */
    private fun rampStepsFor(rate: Double): Int {
        val stretch = abs(rate - 1.0)
        return if (stretch < EASE_DONE) 0 else ceil(stretch / TEMPO_STEP_PER_BEAT).toInt()
    }

    /** Puts the easing player on the listener's own speed and forgets it. Idempotent. */
    private fun endEase(clickless: Boolean = true) {
        val player = easing ?: return
        easing = null
        if (clickless) {
            setPlaybackSpeedClickless(player, AppSettings.playbackSpeed.value)
        } else {
            softSpeedJob?.cancel()
            softSpeedJob = null
            player.volume = 1f
            player.setToneAwareSpeed(AppSettings.playbackSpeed.value)
        }
    }

    /** Changes speed behind a very short gain notch. Android's AudioTrack speed path can expose a
     * discontinuity when PlaybackParams changes with a non-zero sample under the cursor; the notch
     * puts that boundary at silence. */
    private fun setPlaybackSpeedClickless(player: ExoPlayer, target: Float) {
        // [target] is the base speed; the player runs it with the Tone tab
        // stacked on top, so that is the number to compare against.
        val effectiveTarget = target * currentToneFactors().first
        if (abs(player.playbackParameters.speed - effectiveTarget) < SPEED_CHANGE_EPSILON) return
        if (!player.isPlaying || player !== active() || player.volume <= 0f) {
            player.setToneAwareSpeed(target)
            return
        }
        softSpeedJob?.cancel()
        softSpeedJob = scope.launch {
            val level = player.volume
            try {
                for (step in 1..SPEED_NOTCH_STEPS) {
                    player.volume = level * (1f - step.toFloat() / SPEED_NOTCH_STEPS)
                    delay(SPEED_NOTCH_STEP_MS)
                }
                player.setToneAwareSpeed(target)
                delay(SPEED_NOTCH_HOLD_MS)
                for (step in 1..SPEED_NOTCH_STEPS) {
                    player.volume = level * step.toFloat() / SPEED_NOTCH_STEPS
                    delay(SPEED_NOTCH_STEP_MS)
                }
            } finally {
                if (player === active() && phase == Phase.IDLE) player.volume = level
            }
        }
    }

    /** See [onBlendHeadroom]. */
    private fun headroomFor(incomingGain: Float, outgoingGain: Float): Float =
        crossfadeHeadroom(incomingGain, outgoingGain)

    // There is deliberately no second, equal-gain pair here any more. It existed for the handoff
    // of a track from one player to the other, where the two signals were the same signal and so
    // summed in amplitude rather than in power.

    private companion object {
        /** How much of each track either side of the overlap the mix popup shows, as a fraction of the overlap. */
        const val MIX_VIEW_CONTEXT = 0.24

        /** Waveform columns per second of audio in the mix popup, and a ceiling for very long windows. */
        const val MIX_WAVE_BINS_PER_SECOND = 40.0
        const val MIX_WAVE_MAX_BINS = 3_000

        /** How far ahead of a transition its waveforms start decoding. */
        const val MIX_PREFETCH_MS = 30_000L

        /** How often a paused track's seek-bar marker is re-planned. */
        const val PAUSED_MARKER_STEP_MS = 1_000L

        /** Extra decoded either side of the popup's own window, for a plan that shifts before it arms. */
        const val MIX_PREFETCH_PAD_SECONDS = 3.0

        /** Points the mix popup's fader lines are sampled at. */
        const val MIX_VIEW_FADER_POINTS = 64

        /** How long a waveform that failed to decode is left before it is tried again. */
        const val MIX_WAVE_RETRY_MS = 5_000L

        /** How long the popup's preview outlives the last plan that laid it out. */
        const val MIX_PREVIEW_STALE_MS = 1_500L

        const val TAG = "LilyBloomCrossfade"

        /** Used only before a pair has been analysed, or when the evidence is too weak for more
         * than a plain fade — see [considerSmartTransition]. Once real analysis lands, the overlap
         * is sized from tempo and structure instead and this is never read. */
        const val DEFAULT_SMART_FALLBACK_SECONDS = 6.0

        /** Ramp used when a fade is interrupted. */
        const val BAIL_MS = 120L

        /** Head start the standby gets to open the incoming track and buffer to its cue point.
         * Sized for a *stream being opened*, which is the only thing arming waits on now — there
         * is no alignment to converge. */
        const val ARM_LEAD_MS = 4_000L

        /** The earliest, in wall-clock ms before the next item starts, that Media3 1.11 lets a
         * player's renderers move on to reading it:
         * `ExoPlayerImplInternal.DURATION_TO_ADVANCE_READING_THRESHOLD_US`. */
        const val MEDIA3_READ_AHEAD_LIMIT_MS = 10_000L

        /**
         * Margin on [MEDIA3_READ_AHEAD_LIMIT_MS] for a position report up to a
         * tick stale and the message's hop to the playback thread.
         */
        const val HOLD_SAFETY_MS = 1_000L

        /**
         * How far ahead of the last safe moment [holdAhead] starts holding: a
         * dozen idle ticks, so one late tick never misses it.
         */
        const val HOLD_AHEAD_MS = 3_000L

        /** States in which a track is measured well enough to be *entered* on. */
        val MEASURED_ENOUGH_TO_ENTER_ON = setOf(
            TrackAnalysisState.ANALYSED,
            TrackAnalysisState.REFINING,
        )

        /** Longest a transition will wait on an incoming track that will not become ready. Past
         * this the queue is left to move on plainly, which is a missed crossfade rather than a
         * broken one. */
        const val ARM_TIMEOUT_MS = 12_000L

        /** Where the outgoing low-pass sits the instant a filter ride begins. */
        const val FILTER_ENTRY_HZ = 7_000.0

        /** The bottom of a filter ride. Below a few hundred hertz a track stops reading as "further
         * away" and starts reading as "broken", which is not the impression a transition should
         * leave of the song being left. */
        const val FILTER_FLOOR_HZ = 300.0

        /** Where the low end is considered to end. Around the fundamental of a bass guitar's upper
         * register, and the usual corner on a mixer's bass kill — high enough to clear the kick
         * and the sub, low enough to leave the body of the vocal alone. */
        const val BASS_SWAP_HZ = 200.0

        /** How much of the fade the low end takes to change hands. */
        const val BASS_SWAP_WIDTH = 0.10

        // ---- Advanced Automix ----------------------------------------------

        /** Advanced: the low end changes hands over this many beats, ending on the swap beat. Half
         * a beat is a hand on the EQ, not a kill switch — long enough that the 24 dB/octave corner
         * moving is no click, short enough that the two kicks never play together. */
        const val SWAP_BEATS = 0.5

        /** Where a filter ride hands its low end over, before bar-snapping. */
        const val FILTER_BASS_SWAP_AT = 0.5

        /** Filter-ride fader shapes, as exponents on progress. Above 1 holds the outgoing fader up
         * longer, since the closing low-pass is already taking it away; below 1 brings the
         * incoming one up a little early behind its high-pass. */
        const val FILTER_FALL_SHAPE = 1.6f
        const val FILTER_RISE_SHAPE = 0.8f

        /** Alternate fallback: a quick bass exchange followed by a shallow exit filter. */
        const val FALLBACK_HANDOFF_ENTRY_HZ = 900.0
        const val FALLBACK_HANDOFF_FLOOR_HZ = 1_600.0
        const val FALLBACK_HANDOFF_SHAPE = 0.8

        /** Vocal-aware fallback: keep the arriving lead out until the outgoing lead has cleared. */
        const val VOCAL_SAFE_ENTRY_HIGH_PASS_HZ = 2_400.0
        const val VOCAL_SAFE_ENTRY_OPEN_BY = 0.78
        const val VOCAL_SAFE_EXIT_SHAPE = 0.55
        const val VOCAL_SAFE_RISE_SHAPE = 1.65f
        const val VOCAL_SAFE_FALL_SHAPE = 0.65f

        /** An echo out's dry signal fades over this many beats. It was a quarter beat, which over a
         * few repeats at half level was heard as the song cutting out rather than trailing off. */
        const val ECHO_KILL_BEATS = 4.0

        /** The echo's first repeat against the dry level, and what each repeat keeps of the one
         * before — [TransitionFilterProcessor]'s wet and feedback, mirrored here for the headroom
         * trim. */
        const val ECHO_LEVEL = 0.5f
        const val ECHO_DECAY = 0.4f

        /** Grace after the incoming track starts before its position is trusted for phase. */
        const val LOCK_START_MS = 300L

        /** Phase readings per decision; the median of these is what gets corrected. */
        const val LOCK_SAMPLES = 5

        /** Under this the two beats are together as far as anyone can hear. */
        const val LOCK_DEADBAND_SECONDS = 0.008

        /** After a nudge: long enough for the audio already buffered to play out at the new speed. */
        const val LOCK_SETTLE_MS = 400L

        /** After a reading in phase, how long before looking again. */
        const val LOCK_IN_PHASE_MS = 500L

        /** How far a nudge moves the incoming speed. Inside the stretch the policy already calls
         * transparent, and over a pulse this short nobody hears the tempo move — just the beats
         * pulling together. */
        const val NUDGE = 0.03f

        /** Longest single nudge; anything left over is corrected on the next reading. */
        const val MAX_NUDGE_MS = 1_500L

        /** Past this much of the blend the outgoing track is too far gone for its beat to matter. */
        const val LOCK_UNTIL = 0.9f

        /** More than this far apart — in beats of the shared pulse — is two grids disagreeing about
         * where the beat is, not a start that landed late, and nudging toward it would only make
         * it worse. */
        const val LOCK_MAX_BEATS = 0.3

        /** The most the tempo moves in one beat, ramping up or easing back. Gradual drift below
         * about 1% a beat reads as the groove, not as the track changing speed. */
        const val TEMPO_STEP_PER_BEAT = 0.0075

        /** The ceiling on a phase-lock nudge stacked on a speed-up. */
        const val MAX_TOTAL_SPEED_UP = 1.12

        /** Close enough to the listener's own speed to call the ease done. */
        const val EASE_DONE = 1e-4

        /** A step every this long when the track has no beat to step on. */
        const val EASE_FALLBACK_STEP_MS = 500L

        /** Short silence around an audible AudioTrack PlaybackParams update. */
        const val SPEED_NOTCH_STEPS = 2
        const val SPEED_NOTCH_STEP_MS = 2L
        const val SPEED_NOTCH_HOLD_MS = 2L
        const val SPEED_CHANGE_EPSILON = 0.0001f

        /** Shape of the outgoing low-pass against fade progress, between [FILTER_ENTRY_HZ] and
         * [FILTER_FLOOR_HZ]. */
        const val FILTER_SWEEP_SHAPE = 0.75

        /** Where the incoming track's high-pass starts on a filter ride. */
        const val ENTRY_HIGH_PASS_HZ = 1_200.0

        /** How far into the fade the incoming track is fully open again. */
        const val ENTRY_OPEN_BY = 0.6

        /** Shape of the incoming high-pass's descent; see [entryHighPass]. */
        const val ENTRY_SHAPE = 0.35

        /** How far [rideVocalSeparation] closes the outgoing track's top at a full collision. */
        const val VOCAL_SEPARATION_FLOOR_HZ = 1_600.0

        /** Where the incoming track's high-pass starts in [rideVocalSeparation]. */
        const val VOCAL_SEPARATION_HIGH_PASS_HZ = 700.0

        /** [ENTRY_HIGH_PASS_HZ]'s counterpart for a beat-matched blend: lower, and briefer. Was
         * 320Hz, which the bass swap almost entirely swallowed. */
        const val BLEND_ENTRY_HIGH_PASS_HZ = 520.0

        /** [ENTRY_OPEN_BY]'s counterpart for a beat-matched blend. */
        const val BLEND_ENTRY_OPEN_BY = 0.45

        /** Where [BLEND_ENTRY_HIGH_PASS_HZ] and [BLEND_ENTRY_OPEN_BY] go at a full vocal collision:
         * a corner high enough to hold the arriving voice's body out, held for most of the blend
         * rather than a third of it. */
        const val BLEND_ENTRY_CLASH_HIGH_PASS_HZ = 950.0
        const val BLEND_ENTRY_CLASH_OPEN_BY = 0.7

        /** Where [BLEND_EXIT_FROM] and [BLEND_EXIT_LOW_PASS_HZ] go at a full collision. */
        const val BLEND_EXIT_CLASH_FROM = 0.12
        const val BLEND_EXIT_CLASH_LOW_PASS_HZ = 1_100.0

        /** Where the outgoing track starts losing its top on a beat-matched blend. */
        const val BLEND_EXIT_FROM = 0.3

        /** Where that low-pass lands by the end of the blend. High enough that the track is still
         * plainly itself — this style is chosen for pairs meant to sound simultaneous — and low
         * enough to take the sibilance off a voice that is leaving. */
        const val BLEND_EXIT_LOW_PASS_HZ = 2_200.0

        /** Where in the blend the session moves to the incoming track: halfway, which with an
         * equal-power curve is the instant the two are equally loud and the incoming one takes
         * over. */
        const val HANDOFF_AT = 0.5f

        /** Hands off early when the outgoing track is this close to its end, before its
         * still-intact queue can advance it. Several fade ticks, so one late tick cannot miss it. */
        const val HANDOFF_GUARD_MS = 400L

        /** How far a freshly derived beat anchor may sit from the published one before it is worth
         * sending. Above a tick's worth of position jitter, well under what the eye reads as a
         * pulse off the beat. */
        const val ANCHOR_TOLERANCE_NANOS = 25_000_000L

        /** Relative tempo change worth re-publishing; beatmatch rates are fixed per blend. */
        const val TEMPO_TOLERANCE = 0.005f

        const val IDLE_STEP_MS = 250L

        /** Arming only waits on a buffer now — nothing is being converged — so this is about how
         * promptly the fade can start once the incoming track is ready, not about a control loop's
         * step size. */
        const val ARM_STEP_MS = 40L
        const val FADE_STEP_MS = 30L

        /** A new position report landed somewhere in the last fade tick; half of one is the best guess. */
        const val HALF_TICK_NANOS = FADE_STEP_MS * 500_000L

        /** Never run a stalled player's position on further than its loop could plausibly sleep. */
        const val MAX_EXTRAPOLATION_NANOS = 600_000_000L
        const val BAIL_STEP_MS = 15L

        /** The loop mix's tick: fine enough for the handoff and the beat pulse, which land on beats. */
        const val LOOP_STEP_MS = 20L

        /** The loop mix's setup: how far ahead its loop must start, and when its decks start building. */
        const val LOOP_SETUP_SECONDS = 15.0
        const val LOOP_ARM_LEAD_MS = 12_000L
        const val LOOP_MIN_LEAD_MS = 9_000L
        const val LOOP_BUILD_TIMEOUT_MS = 8_000L

        /** After the incoming player starts, how long its clock settles before it is measured against the deck. */
        const val LOOP_ALIGN_SETTLE_SECONDS = 1.2
        const val LOOP_ALIGN_ROUNDS = 3
        const val LOOP_ALIGN_SAMPLES = 15
        const val LOOP_ALIGN_SAMPLE_MS = 30L

        /** Past the incoming player's takeover, before the outgoing one is retired. */
        const val LOOP_END_MARGIN_SECONDS = 0.3

        /** A position this far back is a loop wrap; and how often the ramp re-anchors controllers. */
        const val LOOP_WRAP_MS = 400L
        const val LOOP_ANNOUNCE_MS = 2_000L

        /** A retired sink has long stopped rendering by then. */
        const val LOOP_RENDERER_CLOSE_DELAY_MS = 1_500L
    }
}

/** Shared trim for two tracks overlapping. Equal-power faders assume uncorrelated material. DJ
 * bass-swap curves can hold both faders at 1.0, and correlated bass then sums coherently, so
 * `1/sqrt(sum)` still permits ~1.19 full scale and hard clipping. */
internal fun crossfadeHeadroom(incomingGain: Float, outgoingGain: Float): Float {
    val sum = incomingGain.coerceAtLeast(0f) + outgoingGain.coerceAtLeast(0f)
    return if (sum <= 1f) 1f else 1f / sum
}

/** A queue replacement or seek changes what the incoming item is, so the standby copy is no longer
 * a valid tail and the blend must be dropped. AutoPlay's append does not change the playing item
 * and is reconciled instead. */
internal fun shouldBailOnTransition(reason: Int): Boolean =
    reason == Player.MEDIA_ITEM_TRANSITION_REASON_PLAYLIST_CHANGED ||
        reason == Player.MEDIA_ITEM_TRANSITION_REASON_SEEK

/** True when the transition would pair the current item with itself. */
internal fun isSelfTransition(currentIndex: Int, nextIndex: Int): Boolean = currentIndex == nextIndex

/** Whether any surface can show a mix waveform, making prefetch worthwhile. */
internal fun shouldPrefetchMixWaves(view: Any?, preview: Any?): Boolean = view != null || preview != null

/**
 * Closes a native renderer after a delay even when the service scope that
 * scheduled it is cancelled: otherwise nativeDestroy never runs on teardown.
 */
internal fun closeLoopRendererLater(scope: CoroutineScope, delayMs: Long, renderer: AutoCloseable) {
    CoroutineScope(scope.coroutineContext + NonCancellable).launch {
        delay(delayMs)
        renderer.close()
    }
}
