package com.lilybloom.music.ui.player

import android.content.Context
import android.os.SystemClock
import android.view.TextureView
import java.io.File
import androidx.media3.common.MediaItem
import androidx.media3.common.PlaybackException
import androidx.media3.common.PlaybackParameters
import androidx.media3.common.Player
import androidx.media3.common.Timeline
import androidx.media3.common.VideoSize
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.analytics.AnalyticsListener
import com.metrolist.innertubex.extraction.StreamResolveException
import com.lilybloom.music.data.TrackLog
import com.lilybloom.music.data.innertube.InnerTubeXResolver
import com.lilybloom.music.data.settings.AppSettings
import com.lilybloom.music.playback.ChunkedDataSource
import com.lilybloom.music.playback.MusicOnlyPlayback
import com.lilybloom.music.ui.player.MusicVideoDiagnosticsUi
import kotlinx.coroutines.Job
import kotlinx.coroutines.MainScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.drop
import kotlinx.coroutines.launch

/** A music video's picture, the way the web player's videoDeck plays one. */
@OptIn(UnstableApi::class)
object MusicVideoEngine {

    internal const val TAG = "MusicVideo"

    /** Past this the picture jumps to the audio; under it, its rate is nudged. */
    internal const val SEEK_DRIFT_MS = 900L
    internal const val IGNORE_DRIFT_MS = 25L
    internal const val SYNC_EVERY_MS = 250L

    /** No second seek inside this, while the first is still landing. */
    internal const val SEEK_COOLDOWN_MS = 1_500L

    /** How long the picture outlives its last surface: a rotation, a sheet reopened. */
    internal const val RELEASE_GRACE_MS = 10_000L

    /** Bounded ranges, for the same reason as the audio — see [ChunkedDataSource]. */
    internal const val CHUNK_BYTES = 1L * 1024 * 1024

    /** A googlevideo URL lives about six hours; a resolved stream is reused well inside that. */
    internal const val STREAM_TTL_MS = 60 * 60 * 1000L

    internal val scope = MainScope()

    internal var controller: Player? = null
    internal var playbackPlayer: Player? = null
    internal var appContext: android.content.Context? = null
    internal var player: ExoPlayer? = null
    internal var preparationGeneration = 0
    internal var preparationIdentity: VideoPreparationIdentity? = null
    internal var preparationSource: com.lilybloom.music.data.model.Song? = null
    internal var preparationCandidate: com.lilybloom.music.data.model.Song? = null
    internal var preparationCandidateUnavailable: VideoPreparationIdentity? = null
    internal var preparationJob: Job? = null
    internal var preparationStreamJob: Job? = null
    internal var preparationStreamVideoId: String? = null
    internal var preparationStreamCap: Int = 0
    internal var preparationStreamMode: com.lilybloom.music.data.settings.VideoQualityMode? = null
    internal var preparationForeground = false

    /**
     * Single MediaSource/generation owner. Fetch joining stays with
     * [resolveInFlight]; this decides who may unload and install.
     */
    internal val sourceOwnership = VideoSourceOwnership()
    internal var preparationSourceClaim: VideoSourceClaim? = null
    internal var loadSourceClaim: VideoSourceClaim? = null

    /** Bounded non-refusal recovery attempts per video, reset on a frame. */
    internal val recoveryAttempts = HashMap<String, Int>()

    /** Eager alignment for the prepared pair; see the preparation coordinator. */
    internal val alignmentDiagnostics = AlignmentDiagnostics()
    internal val videoAlignment = VideoAlignmentOwnership()
    internal val _videoAlignment = MutableStateFlow<VideoAlignmentSnapshot?>(null)
    internal val videoAlignmentSession: StateFlow<VideoAlignmentSnapshot?> =
        _videoAlignment.asStateFlow()
    internal var alignmentJob: Job? = null
    internal var alignmentRetriedAfterFailure = false
    internal var alignmentTappedVideoId: String? = null
    internal var alignmentJoinRecordedPair: Pair<String, String>? = null
    internal var alignmentRecordedState: Pair<VideoAlignmentKey, VideoAlignmentState>? = null
    internal var preparationWarmJob: Job? = null
    internal var firstFrameAtMs = 0L
    internal var lastTextureUpdateAtMs = 0L
    internal var lastTextureAttachmentId = -1L
    internal var lastVideoPositionMs = Long.MIN_VALUE
    internal var lastVideoPositionAtMs = 0L
    internal val stallRecoveries = HashMap<String, Int>()
    internal var syncSettledGeneration = -1
    internal var lastWarmThroughputKbps: Long? = null
    internal var lastWarmThroughputAtMs: Long = 0L
    internal class Surface(
        val view: TextureView,
        val priority: Int,
        /** Identity of this player-to-view attachment, never reused. */
        val attachmentId: Long,
        val attachedAtElapsedMs: Long,
    )

    internal val surfaces = ArrayList<Surface>()

    /** Monotonic source of surface attachment identities. */
    internal var nextSurfaceAttachmentId = 0L

    /** The video loaded (or loading) into [player]. */
    internal var loadedId: String? = null
    internal var loadJob: Job? = null
    internal var watchdogJob: Job? = null
    internal var frameConfirmationJob: Job? = null

    /** First frame confirmed per load generation and surface attachment. */
    internal val firstFrameGate = FirstFrameGate()

    /** Texture-update listeners wrapping Media3's own, by view. */
    internal val textureFrameListeners =
        java.util.WeakHashMap<TextureView, TextureFrameListener>()

    /** Output Surface currently handed to the player, if any. */
    internal var videoOutput: android.view.Surface? = null

    /** Which load attempt is current, bumped by every load and unload. */
    internal var loadGeneration = 0

    /** The [loadGeneration] whose media source is actually set on [player]. */
    internal var sourceGeneration = -1

    /** The video the controller last wanted a picture of. */
    internal var lastWantedId: String? = null

    /** Videos the first-frame watchdog has already retried, by retry count. */
    internal val watchdogRetried = HashMap<String, Int>()

    /** Videos whose resolve already got its one network retry. */
    internal val networkRetried = HashSet<String>()
    internal var syncJob: Job? = null
    internal var releaseJob: Job? = null

    /** Bounded pre-shown drift corrections, per load generation. */
    internal var preShownSeekGeneration = -1
    internal var preShownSeekCount = 0

    /** Attachment and texture that already got their one redraw seek. */
    internal var attachmentRedrawAttachmentId = -1L
    internal var attachmentRedrawTexture: Any? = null
    internal var lastSeekAt = 0L
    internal var seekStartedAt = 0L

    /** How far ahead of the audio a seek is aimed: what the last one took to land. */
    internal var seekLeadMs = 250L

    /**
     * Resolved streams by video and the height asked at, with when: a mini
     * player's 144p answer never evicts the full player's HD one, and the
     * reverse never serves a height nobody asked for.
     */
    internal val streams =
        LinkedHashMap<Pair<String, Int>, Pair<InnerTubeXResolver.VideoStream, Long>>()

    /** Resolves in flight, joined by preparation and load alike: one fetch per ask. */
    internal val resolveInFlight =
        SingleFlight<Pair<String, Int>, InnerTubeXResolver.VideoStream?>(scope)

    /** Bumped when the resolver session turns over, so a stale fetch cannot re-cache. */
    internal var resolveEpoch = 0

    /** One-time progressive-video generations in the shared song-cache pool. */
    internal val oneTime = OneTimeVideoLifecycle(STREAM_TTL_MS)
    internal var oneTimeGeneration = 0
    internal var oneTimeWarmJob: Job? = null

    /** Prefetch ownership: full file, partial, segmented, or none. */
    internal val videoPrefetch = VideoPrefetchTracker()
    internal val _videoPrefetch = MutableStateFlow(VideoPrefetchSession())
    internal val videoPrefetchSession: StateFlow<VideoPrefetchSession> =
        _videoPrefetch.asStateFlow()
    internal val oneTimePendingPrune = LinkedHashSet<String>()
    internal var loadedStream: InnerTubeXResolver.VideoStream? = null

    /** Tracks with no picture to show on this play of them. */
    internal val noPicture = HashSet<String>()

    /** Videos the age gate stopped, asked as age-restricted from the start. */
    internal val ageGated = HashSet<String>()

    /** Clients whose picture googlevideo refused mid-playback, by video. */
    internal val refused = HashMap<String, MutableSet<String>>()

    /** The client that minted the loaded picture, for [refused]. */
    internal var loadedProfile: String? = null
    internal var loadedMime: String? = null
    internal var loadedHeight = 0
    internal var decoderName: String? = null

    /** Decoder/ready progress for the current load, for the watchdog. */
    internal var decoderInitializedGeneration = -1
    internal var decoderInitializedAtMs = 0L
    internal var readyToRenderGeneration = -1
    internal var readyToRenderAtMs = 0L

    /** Identity of the running first-frame watchdog, if any. */
    internal var watchdogVideoId: String? = null
    internal var watchdogGeneration = -1
    internal var watchdogAttachmentId: Long? = null

    /** Last Audio master clock identity recorded in diagnostics. */
    internal var lastAudioClockDiagnosticKey: String? = null

    init {
        scope.launch {
            InnerTubeXResolver.sessionGeneration.drop(1).collect {
                noPicture.clear()
                watchdogRetried.clear()
                networkRetried.clear()
                _unavailable.value = emptySet()
                streams.clear()
                resolveEpoch++
                resolveInFlight.clear()
                refused.clear()
                cancelVideoPrefetch("resolver session changed", pruneSpeculative = true)
                refresh()
            }
        }
        scope.launch {
            AppSettings.preferMusicOnly.drop(1).collect { refresh() }
        }
        scope.launch {
            MusicOnlyPlayback.pictureChanges.drop(1).collect { refresh() }
        }
        scope.launch {
            combine(
                AppSettings.meteredConnection,
                AppSettings.videoQualityCellular,
                AppSettings.videoQualityWifi,
            ) { metered, cellular, wifi -> Triple(metered, cellular, wifi) }
                .drop(1)
                .collect { reapplyVideoPreparationPolicy() }
        }
    }

    internal val _shownVideoId = MutableStateFlow<String?>(null)

    /** The video whose frames are on screen now, once its first one has landed. */
    val shownVideoId: StateFlow<String?> = _shownVideoId.asStateFlow()

    internal val _frameOn = MutableStateFlow<TextureView?>(null)

    /** The surface the last frame was drawn to. */
    internal val frameOn: StateFlow<TextureView?> = _frameOn.asStateFlow()

    internal val _unavailable = MutableStateFlow<Set<String>>(emptySet())

    /** The video given up on, so the player shows artwork instead of loading forever. */
    val unavailable: StateFlow<Set<String>> = _unavailable.asStateFlow()

    /**
     * Last rendered frame held over the surface during error
     * recovery, until the replacement's first frame or a terminal
     * verdict. A null bitmap means artwork is the retained visual.
     */
    internal val _retainedVisual = MutableStateFlow<RetainedVideoVisual?>(null)
    internal val retainedVisual: StateFlow<RetainedVideoVisual?> = _retainedVisual.asStateFlow()

    internal val _diagnostics = MutableStateFlow<MusicVideoDiagnosticsUi?>(null)

    internal val preparationTimeline = VideoPreparationTimeline()
    internal val _preparation = MutableStateFlow(VideoPreparationSession())
    internal val preparation: StateFlow<VideoPreparationSession> = _preparation.asStateFlow()

    internal fun recordPreparation(
        readiness: VideoReadiness,
        stage: String,
        detail: String = "",
        officialVideoId: String? = loadedId ?: _preparation.value.officialVideoId,
        sourceVideoId: String? = _preparation.value.sourceVideoId,
        queueEntryId: String? = _preparation.value.queueEntryId,
        cap: Int = loadedCap.takeIf { it > 0 } ?: _preparation.value.cap,
        trackGeneration: Int = _preparation.value.trackGeneration,
    ) {
        val next = VideoPreparationSession(
            trackGeneration = trackGeneration,
            sourceVideoId = sourceVideoId,
            officialVideoId = officialVideoId,
            queueEntryId = queueEntryId,
            cap = cap,
            readiness = readiness,
            failureStage = stage.takeIf { readiness == VideoReadiness.FAILED },
            failureReason = sanitizeVideoDiagnostic(detail).takeIf {
                readiness == VideoReadiness.FAILED && it.isNotBlank()
            },
            updatedAtElapsedMs = SystemClock.elapsedRealtime(),
        )
        _preparation.value = next
        preparationTimeline.record(next, stage, detail)
        TrackLog.d(TAG, "video preparation [$stage] readiness=$readiness $detail", about = officialVideoId)
    }

    /** Local benchmark export; timeline details are sanitized before recording. */
    fun exportPreparationBenchmark(context: Context): File =
        File(context.filesDir, "lilybloom-video-benchmark.txt").apply {
            writeText(preparationTimeline.exportText() + alignmentDiagnostics.exportText())
        }

    /** Last load stage/failure, drawn in the player for a screenshot verdict. */
    val diagnostics: StateFlow<MusicVideoDiagnosticsUi?> = _diagnostics.asStateFlow()

    /** Stage the current load last reached, so the watchdog can name where it hung. */
    internal var loadStage = "idle"

    /** Caps and resolver profiles tried for the current video, for the log. */
    internal val triedFormats = LinkedHashSet<String>()
    internal var triedForId: String? = null

    internal val _quality = MutableStateFlow(MusicVideoQualityUi())

    /** The heights the loaded video offers, the held one, and the one on screen. */
    val quality: StateFlow<MusicVideoQualityUi> = _quality.asStateFlow()

    internal var prefs: android.content.SharedPreferences? = null

    /** What the loaded stream was asked for, so a failed high one can step down once. */
    internal var loadedCap = 0

    /** Videos stepped down after a decode/stream failure: the cap to stay at or under. */
    internal val stepDown = HashMap<String, Int>()

    private val _playing = MutableStateFlow(false)

    /** Whether the audio the picture follows is playing — what keeps the screen awake. */
    val playing: StateFlow<Boolean> = _playing.asStateFlow()

    internal val _aspect = MutableStateFlow(16f / 9f)

    /** The picture's width over its height. */
    val aspect: StateFlow<Float> = _aspect.asStateFlow()

    private val controllerListener = object : Player.Listener {
        override fun onMediaItemTransition(mediaItem: MediaItem?, reason: Int) {
            recordPreparation(
                VideoReadiness.SEARCHING,
                "audio-track-transition",
                "reason=$reason",
                officialVideoId = null,
                sourceVideoId = mediaItem?.mediaId,
            )
            refresh(newPlay = true)
        }
        override fun onIsPlayingChanged(isPlaying: Boolean) {
            _playing.value = isPlaying
            if (isPlaying) {
                recordPreparation(
                    _preparation.value.readiness,
                    "audio-track-start",
                    "positionMs=${controller?.currentPosition ?: -1L}",
                )
            }
            sync()
        }
        override fun onPlaybackParametersChanged(playbackParameters: PlaybackParameters) = sync()
        override fun onPositionDiscontinuity(
            oldPosition: Player.PositionInfo,
            newPosition: Player.PositionInfo,
            reason: Int,
        ) {
            lastSeekAt = 0L
            sync()
        }
    }

    internal val analyticsListener = object : AnalyticsListener {
        override fun onVideoDecoderInitialized(
            eventTime: AnalyticsListener.EventTime,
            decoderName: String,
            initializedTimestampMs: Long,
            initializationDurationMs: Long,
        ) {
            if (!sourceIsCurrent()) return
            this@MusicVideoEngine.decoderName = decoderName
            noteDecoderInitialized()
            loadedId?.let {
                recordPreparation(
                    VideoReadiness.DECODER_INITIALIZED,
                    "decoder-init",
                    "decoder=$decoderName initMs=$initializationDurationMs " +
                        "generation=$loadGeneration attachment=${topSurface()?.attachmentId}",
                    officialVideoId = it,
                )
                diag(it, "decoder-init", "decoder=$decoderName initMs=$initializationDurationMs")
            }
        }

        override fun onRenderedFirstFrame(
            eventTime: AnalyticsListener.EventTime,
            output: Any,
            renderTimeMs: Long,
        ) {
            // The analytics event carries the timeline of the load
            // that rendered, even when delivered late; its MediaItem
            // id names that load exactly. Player.Listener's callback
            // carries no identity and stays diagnostic only.
            val mediaId = runCatching {
                if (eventTime.timeline.isEmpty ||
                    eventTime.windowIndex !in 0 until eventTime.timeline.windowCount
                ) {
                    null
                } else {
                    eventTime.timeline
                        .getWindow(eventTime.windowIndex, Timeline.Window())
                        .mediaItem.mediaId
                }
            }.getOrNull()
            val load = parseFrameMediaId(mediaId) ?: return
            if (load.first != loadedId || load.second != loadGeneration ||
                sourceGeneration != loadGeneration
            ) {
                recordPreparation(
                    _preparation.value.readiness,
                    "media3-first-frame-stale",
                    "eventVideo=${load.first} eventGeneration=${load.second} " +
                        "loaded=$loadedId generation=$loadGeneration",
                    officialVideoId = load.first,
                )
                return
            }
            textureFrameListeners.values.forEach {
                it.onMedia3FirstFrame(load.first, load.second, output)
            }
            recordPreparation(
                _preparation.value.readiness,
                "media3-first-frame-analytics",
                "generation=${load.second} renderTimeMs=$renderTimeMs " +
                    "output=${output.javaClass.simpleName}",
                officialVideoId = load.first,
            )
        }
    }

    internal val playerListener = object : Player.Listener {
        override fun onRenderedFirstFrame() {
            val id = loadedId ?: return
            // Media3 1.11.1's Player callback carries no surface or
            // load identity, so it is diagnostic only and is never
            // attributed to the top surface. The analytics event,
            // whose MediaItem id names the load, is the signal.
            recordPreparation(
                _preparation.value.readiness,
                "media3-first-frame-callback",
                "generation=$loadGeneration attachment=${topSurface()?.attachmentId} " +
                    "surfaceIdentity=none",
                officialVideoId = id,
            )
        }

        override fun onVideoSizeChanged(videoSize: VideoSize) {
            if (!sourceIsCurrent()) return
            val width = videoSize.width * videoSize.pixelWidthHeightRatio
            if (width > 0f && videoSize.height > 0) {
                _aspect.value = width / videoSize.height
                _quality.value = _quality.value.copy(activeHeight = videoSize.height)
            }
        }

        override fun onPlaybackStateChanged(playbackState: Int) {
            if (!sourceIsCurrent()) return
            when (playbackState) {
                Player.STATE_BUFFERING -> recordPreparation(
                    VideoReadiness.BUFFERING,
                    "buffering-start",
                    "bufferedMs=${player?.bufferedPosition ?: -1L} bufferedDurationMs=${player?.totalBufferedDuration ?: -1L}",
                )
                Player.STATE_READY -> {
                    val readyToRender = top() != null &&
                        (player?.videoSize?.width ?: 0) > 0
                    if (readyToRender) noteReadyToRender()
                    if ((player?.totalBufferedDuration ?: 0L) > 0L) {
                        recordPreparation(
                            VideoReadiness.BUFFER_READY,
                            "buffer-ready",
                            "bufferedMs=${player?.bufferedPosition ?: -1L} " +
                                "bufferedDurationMs=${player?.totalBufferedDuration ?: -1L} " +
                                "prefetchState=${videoPrefetch.session.state} fullFileCached=${videoPrefetch.session.isFullFileCached}",
                        )
                    }
                    recordPreparation(
                        if (readyToRender) {
                            VideoReadiness.READY_TO_RENDER
                        } else {
                            VideoReadiness.PLAYER_READY
                        },
                        "player-state-ready",
                        "surface=${top() != null} attachment=${topSurface()?.attachmentId} " +
                            "decoderInitialized=${decoderInitializedGeneration == loadGeneration} " +
                            "videoSize=${player?.videoSize?.width}x${player?.videoSize?.height}",
                    )
                }
            }
            if (playbackState == Player.STATE_ENDED) {
                recordPreparation(
                    VideoReadiness.CANCELLED,
                    "player-ended",
                    "generation=$loadGeneration",
                )
            }
            if (playbackState == Player.STATE_READY && seekStartedAt > 0L) {
                val took = System.currentTimeMillis() - seekStartedAt
                seekLeadMs = ((seekLeadMs + took) / 2).coerceIn(0L, 1_500L)
                seekStartedAt = 0L
            }
        }

        override fun onPlayerError(error: PlaybackException) {
            if (!sourceIsCurrent()) return
            val id = loadedId ?: return
            TrackLog.w(TAG, "video: playback failed at ${loadedCap}p (${error.errorCodeName})", about = id)
            diag(
                id, "player-error",
                "${error.errorCodeName} ${error.message} cause=" +
                    generateSequence<Throwable>(error) { it.cause }.drop(1)
                        .joinToString(" <- ") { "${it.javaClass.simpleName}: ${it.message}" },
            )
            val hadRenderedFrame = _shownVideoId.value == id ||
                _retainedVisual.value?.videoId == id
            val refusal = isRefusal(error)
            val profile = loadedProfile
            var refusalProfilesRemaining = false
            if (profile != null && refusal) {
                val skip = refused.getOrPut(id) { HashSet() }
                refusalProfilesRemaining = skip.add(profile) &&
                    skip.size <= MAX_REFUSED_CLIENTS
            }
            val plan = videoRecoveryPlan(
                errorClass = classifyVideoError(error.errorCode, refusal),
                loadedCap = loadedCap,
                ladder = LADDER,
                recoveryAttempts = recoveryAttempts[id] ?: 0,
                hadRenderedFrame = hadRenderedFrame,
                refusalProfilesRemaining = refusalProfilesRemaining,
            )
            recordPreparation(
                VideoReadiness.FAILED,
                "player-error-recovery",
                "class=${plan.errorClass} action=${plan.action} cap=${plan.cap}p " +
                    "attempts=${recoveryAttempts[id] ?: 0} hadFrame=$hadRenderedFrame " +
                    "retainVisual=${plan.retainVisual}",
                officialVideoId = id,
                cap = plan.cap,
            )
            removeStreams(id)
            oneTimeFailed()
            when (plan.action) {
                VideoRecoveryAction.GIVE_UP -> giveUp(id)
                VideoRecoveryAction.RETRY_SAME_CAP,
                VideoRecoveryAction.STEP_DOWN,
                -> {
                    if (refusal && refusalProfilesRemaining) {
                        TrackLog.w(
                            TAG,
                            "video: $profile refused; asking the next client",
                            about = id,
                        )
                        InnerTubeXResolver.onVideoRefused()
                    } else {
                        recoveryAttempts[id] = (recoveryAttempts[id] ?: 0) + 1
                    }
                    if (plan.action == VideoRecoveryAction.STEP_DOWN) {
                        stepDown[id] = plan.cap
                        TrackLog.w(TAG, "video: stepping down to ${plan.cap}p", about = id)
                    }
                    // Same cap or controlled step-down only; the
                    // retained visual stays until the replacement
                    // frame lands or recovery settles on artwork.
                    load(
                        id,
                        recovery = VideoRecoveryRequest(plan.cap, plan.retainVisual),
                    )
                }
            }
        }
    }

    /** Explicit Video tap: clear the give-up verdict and ask again. */
    fun retryExplicit(videoId: String) {
        onVideoTap(videoId)
        forgetVerdict(videoId)
        refresh(explicitIntent = true)
    }

    /** The app's MediaController, whose position the picture follows. */
    fun attach(controller: Player?) {
        if (this.controller === controller) return
        this.controller?.removeListener(controllerListener)
        this.controller = controller
        controller?.addListener(controllerListener)
        val clock = audioMasterClock()
        _playing.value = clock.isPlaying
        recordAudioClockDiagnostic(
            clock,
            if (controller != null) {
                "audio-controller-attached"
            } else {
                "audio-controller-detached"
            },
        )
        refresh()
    }

    /** Explicit manual height, or the fixed mode target with null. */
    fun setQuality(height: Int?) {
        prefs?.edit()?.apply {
            if (height == null) remove(KEY_QUALITY) else putInt(KEY_QUALITY, height)
        }?.apply()
        _quality.value = _quality.value.copy(held = height)
        val id = loadedId ?: return
        stepDown.remove(id)
        val desired = height?.coerceAtLeast(BASE_VIDEO_HEIGHT)
            ?: videoModeCeiling(currentVideoQualityMode())
        if (loadedCap != desired) {
            // Manual quality is explicit: the old cap's writer stops
            // and its speculative bytes go; no silent upgrade either way.
            if (videoPrefetch.session.isRunning &&
                videoPrefetch.session.cap != desired
            ) {
                cancelVideoPrefetch("manual quality change", pruneSpeculative = true)
            }
            loadedStream = null
            load(id, requireExactCap = true, exactCap = desired)
        }
    }

    /** Narrower than this is a cover held still, not a picture worth showing. */
    internal const val MIN_VIDEO_ASPECT = 1.2f

    /** How long a picture gets to land its first frame before the watchdog acts. */
    internal const val FIRST_FRAME_TIMEOUT_MS = 20_000L

    /** Heights to walk down when a picture will not decode or land. */
    internal val LADDER = listOf(720, 480)

    /** Fixed artwork/full base and the fixed high-mode target. */
    internal const val BASE_VIDEO_HEIGHT = 480
    internal const val AUTO_HEIGHT = 720
    internal const val MINI_HEIGHT = 144
    internal const val KEY_QUALITY = "quality"

    /** The same as the audio's: googlevideo's ways of refusing a URL. */
    internal val REFUSAL_CODES = setOf(403, 404, 410)

    /** How many refused clients a picture is worth before it's given up — the audio's three. */
    internal const val MAX_REFUSED_CLIENTS = 3

    /** What the plain ask fails with when the age gate is why. */
    internal val ESCALATED_REASONS = setOf(
        StreamResolveException.Reason.AGE_RESTRICTED,
        StreamResolveException.Reason.NO_PLAYABLE_STREAM,
    )

    /** How long the usual picture ask has before visionOS starts beside it. */
    internal const val VISIONOS_DELAY_MS = 750L

    internal val NEWPIPE_REASONS = setOf(
        StreamResolveException.Reason.UNAVAILABLE,
        StreamResolveException.Reason.NO_PLAYABLE_STREAM,
        StreamResolveException.Reason.EXPLICIT_UNSUPPORTED,
        StreamResolveException.Reason.UNKNOWN,
    )
}
