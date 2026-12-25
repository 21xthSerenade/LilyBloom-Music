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

/** A real crossfade: two tracks audible at once. */
@UnstableApi
class CrossfadeController(
    internal val scope: CoroutineScope,
    /** The player backing the session right now. */
    internal val active: () -> ExoPlayer,
    /** The idle player, which the next transition will load the incoming track onto. */
    internal val standby: () -> ExoPlayer,
    /** Moves the session onto the player that has just started the incoming track. */
    internal val onHandoff: (outgoing: ExoPlayer, incoming: ExoPlayer) -> Unit,
    /** Stored Automix analysis for a media item, or an empty [TrackAnalysis] when there is. */
    internal val analysisFor: (MediaItem) -> TrackAnalysis = { TrackAnalysis() },
    /** Queues background analysis for a media item that will soon need it. */
    internal val requestAnalysis: (MediaItem, Long) -> Unit = { _, _ -> },
    /** The low-pass and high-pass riding each side of a transition. */
    internal val filters: TransitionFilters = TransitionFilters.None,
    /** Whether a decode and inference for a media item is running right now. */
    internal val analysisRunningFor: (MediaItem) -> Boolean = { false },
    /** The track about to be loaded onto the standby player. */
    internal val onArmIncoming: (MediaItem, String?) -> Unit = { _, _ -> },
    /** The armed incoming item, only when AutoMix owns the overlap. */
    internal val onArmAutoMixIncoming: (MediaItem) -> Unit = {},
    /** A smooth headroom trim for both players while two tracks overlap. */
    internal val onBlendHeadroom: (Float) -> Unit = {},
    /** True while the service is mid-swap between two versions/cuts of the current track. */
    internal val versionSwapActive: () -> Boolean = { false },
    /** Invoked after [finish] has completed cleanup and returned to IDLE. */
    private val onSettled: () -> Unit = {},
    /** Whether the incoming track's audio is ready to blend into. */
    internal val nextStreamReady: (MediaItem) -> Boolean = { true },
    /** A three-band waveform of a stretch of a media item. */
    internal val mixWaveform: (MediaItem, Long, Double, Double, Int) -> MixWaveform.Bands? = { _, _, _, _, _ -> null },
    /** A player's [LoopMixPort], read through its sink's role; null where there is none. */
    internal val loopPortOf: (ExoPlayer) -> LoopMixPort? = { null },
    /** Stereo audio of a track for a loop mix deck: (item, duration ms, from s, to s, rate). */
    internal val loopRegion: (MediaItem, Long, Double, Double, Int) -> LoopRegion? = { _, _, _, _, _ -> null },
    /** A track's synced lyrics, for vouching a loop instrumental; null when it has none. */
    internal val syncedLines: suspend (MediaItem, Long) -> List<LyricLine>? = { _, _ -> null },
    /** The loudness-normalisation gain a track plays at. */
    internal val loudnessGain: (String) -> Float = { 1f },
    /** The session's playhead moved on purpose during a loop mix. */
    internal val onMixPositionJump: (wrapped: Boolean) -> Unit = {},
) {

    internal enum class Phase {
        /** Nothing in flight; watching for the next transition. */
        IDLE,

        /** The standby player is loading the incoming track and buffering to its cue point. */
        ARMING,

        /** Incoming track rising on one player, outgoing falling on the other. */
        FADING,

        /** The sleep timer is due at this track's end. */
        SLEEP_FADE,

        /** Something interrupted the fade; the outgoing track is being ramped away. */
        BAILING,

        /** A loop mix's decks are being built, or are built and waiting for the outgoing song's. */
        LOOP_ARMING,

        /** The loop mix is playing out of the outgoing sink. */
        LOOP_RUNNING,
    }

    internal var phase = Phase.IDLE

    /** The player the session was on when this transition began. */
    internal var outgoing: ExoPlayer? = null

    /** The player carrying the track arriving. */
    internal var incoming: ExoPlayer? = null

    /** Whether [onHandoff] has run for the transition in flight. */
    internal var handedOff = false

    /** How many items the queue held when the standby was loaded with a copy of it. */
    internal var queuedItemCount = 0

    /** The outgoing player, while it is held at the end of its own track — see [holdAtEnd]. */
    internal var heldAtEnd: ExoPlayer? = null

    /** Set by an idle tick that found a transition coming for the playing track. */
    internal var holdWanted = false

    /** The outgoing track's queue index when the transition armed. */
    internal var outgoingItemIndex = C.INDEX_UNSET

    /** Which player this class's own listener is currently attached to. */
    private var listeningTo: ExoPlayer? = null
    private var tickerJob: Job? = null

    /** Length of the transition in flight, in ms. */
    internal var fadeMs = 0L

    /** Where the fade window ends, in the session player's position ms. */
    internal var fadeEndMs = 0L

    /** Which setting armed the fade in flight, so [driveFade] knows which one being switched. */
    internal var smartFadeActive = false

    /** Where the incoming track is cued when the lap hands the queue over. */
    internal var incomingCueTimeMs: Long = 0L

    /** The tempo-stretch ratio applied to the incoming track for the transition. */
    internal var incomingPlaybackRate: Double = 1.0

    /** Advanced Automix: the speed-up the outgoing track is brought up to before the blend. */
    internal var outgoingPlaybackRate: Double = 1.0

    /** How much faster the incoming timeline runs than the outgoing one through the blend. */
    internal val mediaRatio: Double get() = incomingPlaybackRate / outgoingPlaybackRate

    /** The outgoing speed-up ramp: steps in all, one beat of outgoing media each. */
    internal var rampSteps = 0
    internal var rampStepMs = 0L
    internal var rampStartMs = 0L
    internal var rampStep = 0

    /** The style-specific half of the plan in flight. */
    internal var render = Render()

    /** The Automix plan the transition in flight was armed from, for the mix popup. */
    internal var planInFlight: TransitionPlan? = null

    /** The last reason logged for the seek bar's Automix marker showing or not. */
    internal var lastMarkerVerdict = ""

    /** Decoding the mix popup's waveforms for the blend in flight. */
    internal var mixViewJob: Job? = null

    /** The style fields of a [com.lilybloom.music.playback.smart.TransitionPlan]. */
    internal class Render(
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

        /** Echo the outgoing track out rather than fading or filtering it away. */
        val echo = grid > 0 && echoSeconds > 0.0
        val echoSecondsF = echoSeconds.toFloat()

        /** How long the repeats ring after the dry signal goes, in ms. */
        val echoTailMs = (echoTailSeconds(echoSeconds) * 1000).toFloat()

        /** Hold the two beats in phase by nudging the incoming track's speed. */
        val phaseLock = advanced && lockPhase

        val swapAt = onBeat(bassSwapFraction.coerceIn(0.05, 0.95))

        /** The low end changes hands over half a beat that ends on [swapAt]. */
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


        /** Where the dry outgoing signal is killed and only its echo goes on. */
        val echoAt = onBar(FILTER_ECHO_AT)
        val echoFrom = if (grid > 0) echoAt - 1.0 / grid else echoAt
        val echoKill = if (grid > 0) ECHO_KILL_BEATS / grid else 0.0

        /** How much of the DJ fader curve a blend keeps. */
        val holdFaders = (1.0 - clash).toFloat()
        val swapAtF = swapAt.toFloat()

        /** Where a held outgoing fader starts to fall: no later than the midpoint. */
        val fallFrom = minOf(swapAtF, 0.5f, if (grid > 0) (1.0 - 4.0 / grid).toFloat() else 0.5f)
            .coerceAtLeast(0f)

        /** Where the session moves to the incoming track. */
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

    internal var fadeStartedAt = 0L

    /** Both tracks' analyses as the blend began, for the beat the scrubber glows on. */
    internal var outgoingAnalysis = TrackAnalysis()
    internal var incomingAnalysis = TrackAnalysis()
    internal var bailStartedAt = 0L
    internal var armDeadline = 0L

    /** Length of the fade-out driven by [Phase.SLEEP_FADE], in ms. */
    internal var sleepFadeMs = 0L

    /** Where the outgoing track was when [beginSleepFadeOut] started, in its own position ms. */
    internal var sleepFadeStartPositionMs = 0L

    /** The outgoing track's own volume when [beginSleepFadeOut] started. */
    internal var sleepFadeStartGain = 1f

    /** When the last transition finished, from [SystemClock.elapsedRealtime]. */
    private var settledAt = 0L

    /** Gain the outgoing track was at when the fade was interrupted. */
    internal var bailFromGain = 0f

    /** Dedupes the per-tick plan log down to one line per distinct verdict. */
    internal var lastPlanVerdict = ""

    /** When the speed nudge in flight ends, from [SystemClock.elapsedRealtime]; 0 when none is. */
    internal var nudgeUntil = 0L

    /** No phase is measured before this: the players are settling after a start or a nudge. */
    internal var lockQuietUntil = 0L

    /** Phase errors, in incoming seconds, gathered until there are enough to take a median of. */
    internal val lockErrors = DoubleArray(LOCK_SAMPLES)
    internal var lockCount = 0

    /** [beatAt]'s answer — seconds past the last beat, and that beat's length. */
    internal val beatScratch = DoubleArray(2)

    /** Where each side of the blend really is between the player's own reports. */
    internal val outClock = PositionClock()
    internal val inClock = PositionClock()

    /** A player's position between the moments it actually reports one. */
    internal class PositionClock {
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
    internal fun positionMs(player: ExoPlayer): Double =
        if (player === incoming) inClock.read(player) else outClock.read(player)

    /** The player still coming off a beatmatch stretch after its blend finished, or null. */
    internal var easing: ExoPlayer? = null
    internal var easeRate = 1.0
    internal var easeStep = 0.0
    internal var easeStepMs = 0L
    internal var easeNextAtMs = 0L
    internal var easeItemIndex = 0
    internal var softSpeedJob: Job? = null

    /** True while a transition is armed or running. */
    fun isTransitioning(): Boolean = phase != Phase.IDLE

    /** Applies the listener's speed without exposing AudioTrack's parameter-change click. */
    fun applyPlaybackSpeed(speed: Float) {
        if (isTransitioning()) return
        for (player in listOf(active(), standby()).distinct()) {
            player.setToneAwareSpeed(speed)
        }
    }

    /** How long since the last transition finished, or null while none has. */
    fun msSinceTransition(): Long? =
        settledAt.takeIf { it != 0L }?.let { SystemClock.elapsedRealtime() - it }

    internal var visualGeneration: Long? = null
    internal var visualQueue: List<MediaItem> = emptyList()
    internal var visualCurrentIndex = C.INDEX_UNSET
    internal val visualDeckErrors = object : Player.Listener {
        override fun onPlayerError(error: PlaybackException) = cancelAutoMixVisual()
    }

    fun cancelAutoMixVisual() = AutoMixVisualFeed.cancel(visualGeneration)

    /** Raw playlist mutations can bypass the session wrapper. */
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

    internal val listener = object : Player.Listener {
        override fun onPositionDiscontinuity(
            oldPosition: Player.PositionInfo,
            newPosition: Player.PositionInfo,
            reason: Int,
        ) {
            if (reason == Player.DISCONTINUITY_REASON_SEEK) bail()
        }

        override fun onMediaItemTransition(mediaItem: MediaItem?, reason: Int) {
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

        override fun onPlayWhenReadyChanged(playWhenReady: Boolean, reason: Int) {
            if (playWhenReady || reason != Player.PLAY_WHEN_READY_CHANGE_REASON_END_OF_MEDIA_ITEM) return
            val held = heldAtEnd ?: return
            if (held !== listeningTo) return
            val into = incoming
            if (phase == Phase.FADING && !handedOff && into != null) {
                handOff(held, into)
                return
            }
            releaseHold()
            if (phase == Phase.ARMING) bail()
            held.play()
        }
    }

    /** Keeps [listener] on whichever player is the session. */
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

    /** A skip the listener asked for: drop any blend in flight and get out of the way. */
    fun onSkipRequested() {
        cancelAutoMixVisual()
        if (phase != Phase.IDLE) bail()
    }

    internal fun tick() {
        if (visualGeneration != null && !AppSettings.smartFadeEnabled.value) cancelAutoMixVisual()
        if (phase == Phase.FADING || phase == Phase.BAILING) {
            if (handedOff) {
                outgoing?.playWhenReady = incoming?.playWhenReady ?: true
            } else {
                outgoing?.playWhenReady?.let { incoming?.playWhenReady = it }
            }
        }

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

    internal var pausedMarkerAt = 0L

    /** Where the next transition out of a track starts, in media ms. */
    fun plannedTransitionFor(mediaId: String): Long? =
        plannedTransition?.takeIf { it.first == mediaId }?.second

    internal var plannedTransition: Pair<String, Long>? = null

    /** LilyBloom Music doesn't carry album metadata on [MediaMetadata] yet. */
    internal fun MediaItem.toTransitionInfo(durationMs: Long) = TransitionTrackInfo(
        id = mediaId,
        durationMs = durationMs,
        title = mediaMetadata.title?.toString().orEmpty(),
        artist = mediaMetadata.artist?.toString().orEmpty(),
    )

    /** The overlap on each track's own timeline, as the mix popup draws it. */
    internal class MixGeometry(val outStart: Double, val outEnd: Double, val inStart: Double, val inEnd: Double, val ratio: Double) {
        val outSpan get() = outEnd - outStart
        val context get() = outSpan * MIX_VIEW_CONTEXT
        val outFrom get() = outStart - context
        val outTo get() = outEnd + context
        val inFrom get() = inStart - context * ratio
        val inTo get() = inEnd + context * ratio
    }

    /** A decoded waveform and the stretch of its track, in seconds, it covers. */
    internal class DeckWave(val mediaId: String, val from: Double, val to: Double, val bands: MixWaveform.Bands) {
        fun covers(id: String, start: Double, end: Double) = id == mediaId && from <= start + 0.05 && to >= end - 0.05
    }

    /** The waveforms for the next transition. */
    internal var outgoingWave: DeckWave? = null
    internal var incomingWave: DeckWave? = null

    /** Which pair [mixViewJob] is decoding, so a tick does not start it twice. */
    internal var mixWavePair: String? = null

    /** The media ids [mixViewJob] has still to decode, which the popup shows as skeletons. */
    internal val pendingWaveIds = mutableSetOf<String>()

    /** When a media id's waveform last failed to decode. */
    internal val failedWaveAt = mutableMapOf<String, Long>()

    /** The media ids of the blend [AppSettings.smartMixView] is showing. */
    internal var mixViewIds: Pair<String, String>? = null

    /** The media ids of the pair [AppSettings.smartMixPreview] lays out. */
    internal var mixPreviewIds: Pair<String, String>? = null

    /** When [AppSettings.smartMixPreview] was last planned. */
    internal var mixPreviewAt = 0L

    /** What the last preview showed, so a tick that changes nothing does not republish it. */
    internal var mixPreviewKey = ""

    internal var loopSession: LoopMixSession? = null
    internal var loopBuildJob: Job? = null
    internal var loopAlignJob: Job? = null

    /** The pair (and analyses) the cached loop plan belongs to, and that plan. */
    internal var loopPlanKey: String? = null
    internal var loopPlanned: LoopMix.Plan? = null

    /** Why the pair gets no loop mix, for the log and the stats line; null when it does. */
    internal var loopRefusal: String? = null
    internal var lastLoopVerdict = ""
    internal var loopIncomingStarted = false
    internal var lastLoopPositionMs = -1L
    internal var lastLoopAnnounceAt = 0L
    internal var lastLoopBeat = -1

    /** Synced-lyric spans per media id, once asked. */
    internal class LyricSpans(val spans: List<LoopMix.Span>?)

    internal val lyricSpans = java.util.concurrent.ConcurrentHashMap<String, LyricSpans>()
    internal val lyricsAsked = java.util.concurrent.ConcurrentHashMap.newKeySet<String>()

    /** Where the session's song is during a loop mix, from the mix's own clock: looping. */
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
    internal fun finishLoop() {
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

    /** The mix can't go on (a pause, a seek, a skip. */
    internal fun loopBail(reason: String, settle: Boolean = true) {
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
        val target: Long? = when {
            session == null -> null
            wasHandedOff -> m?.let { LoopMix.positionAt(session.clock, LoopMix.Side.IN, it) }?.let { (it * 1000).roundToLong() }
            tookOver -> (m?.takeIf { it >= 0 }?.let { LoopMix.positionAt(session.clock, LoopMix.Side.OUT, it) }
                ?: session.plan.out.loopStart).let { (it * 1000).roundToLong() }
            else -> null
        }
        finish()
        session?.renderer?.let(::closeLater)
        val sessionPlayer = if (wasHandedOff) into else out
        if (sessionPlayer != null && target != null && (settle || (!wasHandedOff && tookOver))) {
            sessionPlayer.seekTo(target)
        }
    }

    /** Frees the renderer once the retired sink is certain to have stopped calling it. */
    private fun closeLater(renderer: LoopMixRenderer) {
        closeLoopRendererLater(scope, LOOP_RENDERER_CLOSE_DELAY_MS, renderer)
    }

    internal var lastSmartPlan: TransitionPlan? = null
    internal var lastSmartPlanStartMs = 0L

    internal fun finish() {
        clearAutoMixVisual()
        val wasTransitioning = phase != Phase.IDLE
        if (phase != Phase.IDLE) {
            Log.d(TAG, "finish from $phase")
            settledAt = SystemClock.elapsedRealtime()
        }
        AppSettings.smartMixInProgress.value = false
        AppSettings.smartMixBlend.value = null
        clearMixView()
        releaseHold()
        if (handedOff && render.echo) outgoing?.volume = 0f
        filters.open()
        filters.parkEchoes()
        onBlendHeadroom(1f)
        render = Render()
        nudgeUntil = 0L

        if (handedOff) {
            incoming?.let {
                it.volume = 1f
                beginEase(it, incomingPlaybackRate, incomingAnalysis)
            }
            outgoing?.let(::retire)
        } else {
            outgoing?.let { out ->
                out.volume = 1f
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

    /** Puts a player back in the drawer: emptied, silent no longer. */
    private fun retire(player: ExoPlayer) {
        player.stop()
        player.pauseAtEndOfMediaItems = false
        player.volume = 1f
        player.setToneAwareSpeed(AppSettings.playbackSpeed.value)
    }

    /** [filters] addressed by track rather than by session role. */
    internal val tracks = object : TransitionFilters {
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

    /** Which side a ride pass may aim. */
    internal var aimIncoming = true
    internal var aimOutgoing = true

    internal companion object {
        /** How much of each track either side of the overlap the mix popup shows. */
        const val MIX_VIEW_CONTEXT = 0.24

        /** Waveform columns per second of audio in the mix popup. */
        const val MIX_WAVE_BINS_PER_SECOND = 40.0
        const val MIX_WAVE_MAX_BINS = 3_000

        /** How far ahead of a transition its waveforms start decoding. */
        const val MIX_PREFETCH_MS = 30_000L

        /** How often a paused track's seek-bar marker is re-planned. */
        const val PAUSED_MARKER_STEP_MS = 1_000L

        /** Extra decoded either side of the popup's own window. */
        const val MIX_PREFETCH_PAD_SECONDS = 3.0

        /** Points the mix popup's fader lines are sampled at. */
        const val MIX_VIEW_FADER_POINTS = 64

        /** How long a waveform that failed to decode is left before it is tried again. */
        const val MIX_WAVE_RETRY_MS = 5_000L

        /** How long the popup's preview outlives the last plan that laid it out. */
        const val MIX_PREVIEW_STALE_MS = 1_500L

        const val TAG = "LilyBloomCrossfade"

        /** Used only before a pair has been analysed. */
        const val DEFAULT_SMART_FALLBACK_SECONDS = 6.0

        /** Ramp used when a fade is interrupted. */
        const val BAIL_MS = 120L

        /** Head start the standby gets to open the incoming track and buffer to its cue point. */
        const val ARM_LEAD_MS = 4_000L

        /** The earliest, in wall-clock ms before the next item starts. */
        const val MEDIA3_READ_AHEAD_LIMIT_MS = 10_000L

        /** Margin on [MEDIA3_READ_AHEAD_LIMIT_MS] for a position report up to a tick stale and the. */
        const val HOLD_SAFETY_MS = 1_000L

        /** How far ahead of the last safe moment [holdAhead] starts holding: a dozen idle ticks. */
        const val HOLD_AHEAD_MS = 3_000L

        /** States in which a track is measured well enough to be *entered* on. */
        val MEASURED_ENOUGH_TO_ENTER_ON = setOf(
            TrackAnalysisState.ANALYSED,
            TrackAnalysisState.REFINING,
        )

        /** Longest a transition will wait on an incoming track that will not become ready. */
        const val ARM_TIMEOUT_MS = 12_000L

        /** Where the outgoing low-pass sits the instant a filter ride begins. */
        const val FILTER_ENTRY_HZ = 7_000.0

        /** The bottom of a filter ride. */
        const val FILTER_FLOOR_HZ = 300.0

        /** Where the low end is considered to end. */
        const val BASS_SWAP_HZ = 200.0

        /** How much of the fade the low end takes to change hands. */
        const val BASS_SWAP_WIDTH = 0.10

        /** Advanced: the low end changes hands over this many beats, ending on the swap beat. */
        const val SWAP_BEATS = 0.5

        /** Where a filter ride hands its low end over, before bar-snapping. */
        const val FILTER_BASS_SWAP_AT = 0.5

        /** Filter-ride fader shapes, as exponents on progress. */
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

        /** An echo out's dry signal fades over this many beats. */
        const val ECHO_KILL_BEATS = 4.0

        /** The echo's first repeat against the dry level. */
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

        /** How far a nudge moves the incoming speed. */
        const val NUDGE = 0.03f

        /** Longest single nudge; anything left over is corrected on the next reading. */
        const val MAX_NUDGE_MS = 1_500L

        /** Past this much of the blend the outgoing track is too far gone for its beat to matter. */
        const val LOCK_UNTIL = 0.9f

        /** More than this far apart — in beats of the shared pulse. */
        const val LOCK_MAX_BEATS = 0.3

        /** The most the tempo moves in one beat, ramping up or easing back. */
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

        /** Shape of the outgoing low-pass against fade progress. */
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

        /** [ENTRY_HIGH_PASS_HZ]'s counterpart for a beat-matched blend: lower, and briefer. */
        const val BLEND_ENTRY_HIGH_PASS_HZ = 520.0

        /** [ENTRY_OPEN_BY]'s counterpart for a beat-matched blend. */
        const val BLEND_ENTRY_OPEN_BY = 0.45

        /** Where [BLEND_ENTRY_HIGH_PASS_HZ] and [BLEND_ENTRY_OPEN_BY] go at a full vocal. */
        const val BLEND_ENTRY_CLASH_HIGH_PASS_HZ = 950.0
        const val BLEND_ENTRY_CLASH_OPEN_BY = 0.7

        /** Where [BLEND_EXIT_FROM] and [BLEND_EXIT_LOW_PASS_HZ] go at a full collision. */
        const val BLEND_EXIT_CLASH_FROM = 0.12
        const val BLEND_EXIT_CLASH_LOW_PASS_HZ = 1_100.0

        /** Where the outgoing track starts losing its top on a beat-matched blend. */
        const val BLEND_EXIT_FROM = 0.3

        /** Where that low-pass lands by the end of the blend. */
        const val BLEND_EXIT_LOW_PASS_HZ = 2_200.0

        /** Where in the blend the session moves to the incoming track: halfway. */
        const val HANDOFF_AT = 0.5f

        /** Hands off early when the outgoing track is this close to its end. */
        const val HANDOFF_GUARD_MS = 400L

        /** How far a freshly derived beat anchor may sit from the published one before it is worth. */
        const val ANCHOR_TOLERANCE_NANOS = 25_000_000L

        /** Relative tempo change worth re-publishing; beatmatch rates are fixed per blend. */
        const val TEMPO_TOLERANCE = 0.005f

        const val IDLE_STEP_MS = 250L

        /** Arming only waits on a buffer now — nothing is being converged. */
        const val ARM_STEP_MS = 40L
        const val FADE_STEP_MS = 30L

        /** A new position report landed somewhere in the last fade tick. */
        const val HALF_TICK_NANOS = FADE_STEP_MS * 500_000L

        /** Never run a stalled player's position on further than its loop could plausibly sleep. */
        const val MAX_EXTRAPOLATION_NANOS = 600_000_000L
        const val BAIL_STEP_MS = 15L

        /** The loop mix's tick: fine enough for the handoff and the beat pulse. */
        const val LOOP_STEP_MS = 20L

        /** The loop mix's setup: how far ahead its loop must start. */
        const val LOOP_SETUP_SECONDS = 15.0
        const val LOOP_ARM_LEAD_MS = 12_000L
        const val LOOP_MIN_LEAD_MS = 9_000L
        const val LOOP_BUILD_TIMEOUT_MS = 8_000L

        /** After the incoming player starts, how long its clock settles before it is measured. */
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
