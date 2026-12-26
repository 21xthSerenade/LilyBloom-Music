package com.lilybloom.music.ui.player

import android.content.Context
import android.media.MediaFormat
import android.view.TextureView
import android.view.ViewGroup
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.layout.Box
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.layout.layout
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.viewinterop.AndroidView
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.media3.common.C
import androidx.media3.common.Format
import androidx.media3.common.MediaItem
import androidx.media3.common.PlaybackException
import androidx.media3.common.PlaybackParameters
import androidx.media3.common.Player
import androidx.media3.common.VideoSize
import androidx.media3.common.util.UnstableApi
import androidx.media3.datasource.HttpDataSource
import androidx.media3.datasource.okhttp.OkHttpDataSource
import androidx.media3.exoplayer.DefaultLoadControl
import androidx.media3.exoplayer.DefaultRenderersFactory
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.dash.DashMediaSource
import androidx.media3.exoplayer.hls.HlsMediaSource
import androidx.media3.exoplayer.source.MediaSource
import androidx.media3.exoplayer.source.ProgressiveMediaSource
import androidx.media3.exoplayer.video.VideoFrameMetadataListener
import com.metrolist.innertubex.extraction.StreamResolveException
import com.lilybloom.music.BuildConfig
import com.lilybloom.music.data.Http
import com.lilybloom.music.data.TrackLog
import com.lilybloom.music.data.innertube.InnerTubeXResolver
import com.lilybloom.music.data.model.Song
import com.lilybloom.music.data.settings.AppSettings
import com.lilybloom.music.playback.ChunkedDataSource
import com.lilybloom.music.playback.MusicOnlyPlayback
import com.lilybloom.music.playback.AudioCache
import com.lilybloom.music.playback.toSong
import com.lilybloom.music.ui.player.MusicVideoDiagnosticsUi
import com.lilybloom.music.ui.rememberIsForeground
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.MainScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.drop
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlin.math.abs
import kotlin.math.roundToInt

/** A music video's picture, the way the web player's videoDeck plays one. */
@OptIn(UnstableApi::class)
object MusicVideoEngine {

    internal const val TAG = "MusicVideo"

    /** Past this the picture jumps to the audio; under it, its rate is nudged. */
    internal const val SEEK_DRIFT_MS = 1_200L
    internal const val IGNORE_DRIFT_MS = 25L
    internal const val SYNC_EVERY_MS = 700L

    /** How long the picture outlives its last surface: a rotation, a sheet reopened. */
    internal const val RELEASE_GRACE_MS = 60_000L

    /** Bounded ranges, for the same reason as the audio — see [ChunkedDataSource]. */
    internal const val CHUNK_BYTES = 1L * 1024 * 1024

    /** A googlevideo URL lives about six hours; a resolved stream is reused well inside that. */
    internal const val STREAM_TTL_MS = 5 * 60 * 60 * 1000L

    internal val scope = MainScope()

    internal var controller: Player? = null
    internal var player: ExoPlayer? = null
    internal var appContext: Context? = null
    internal class Surface(val view: TextureView, val priority: Int)

    internal val surfaces = ArrayList<Surface>()

    /** The video loaded (or loading) into [player]. */
    internal var loadedId: String? = null
    internal var loadJob: Job? = null
    internal var resolveWatchdogJob: Job? = null
    internal var firstFrameWatchdogJob: Job? = null
    internal var capChangeJob: Job? = null

    /** Which resolve attempt is current; bumped to invalidate stale completions. */
    internal var loadGeneration = 0

    /** Which source epoch is set on [player]; apart from resolve so a shown
     *  stream stays current while its cap replacement resolves. */
    internal var sourceEpoch = 0
    internal var sourceGeneration = -1

    /** The source epoch whose frame proof last landed. */
    internal var frameSourceEpoch = -1

    internal var phase = VideoLifecyclePolicy.Phase.Idle

    /** Load intent held while no surface is attached; consumed exactly once. */
    internal var deferredLoadId: String? = null
    internal var inFlightId: String? = null
    internal var inFlightCap = 0

    /** Cap replacement that fell back, suppressed until this time. */
    internal var capFallbackId: String? = null
    internal var capFallbackCap = 0
    internal var capFallbackUntilMs = 0L

    /** The video the controller last wanted a picture of. */
    internal var lastWantedId: String? = null

    /** Videos the first-frame watchdog has already retried, by retry count. */
    internal val watchdogRetried = LinkedHashMap<String, Int>()

    /** Videos whose resolve already got its one network retry. */
    internal val networkRetried = LinkedHashSet<String>()
    internal var syncJob: Job? = null
    internal var releaseJob: Job? = null
    internal var needsReload = false
    internal val seekGate = VideoSeekGate()
    internal var endedReviveAttempts = 0
    internal var lastEndedReviveAt = 0L

    /** How far ahead of the audio a seek is aimed: what the last one took to land. */
    internal var seekLeadMs = 250L

    /** Resolved streams by video: the stream, the height it was asked at, and when. */
    internal val streams = LinkedHashMap<String, Triple<InnerTubeXResolver.VideoStream, Int, Long>>()

    /** Tracks with no picture to show on this play of them. */
    internal val noPicture = LinkedHashSet<String>()

    /** Videos the age gate stopped, asked as age-restricted from the start. */
    internal val ageGated = LinkedHashSet<String>()

    /** Clients whose picture googlevideo refused mid-playback, by video. */
    internal val refused = LinkedHashMap<String, MutableSet<String>>()

    /** The client that minted the loaded picture, for [refused]. */
    internal var loadedProfile: String? = null
    internal var loadedStreamUrl: String? = null
    internal val runtimeRecovered = LinkedHashSet<String>()

    init {
        scope.launch {
            InnerTubeXResolver.sessionGeneration.drop(1).collect {
                noPicture.clear()
                watchdogRetried.clear()
                networkRetried.clear()
                _unavailable.value = emptySet()
                streams.clear()
                refused.clear()
                ageGated.clear()
                stepDown.clear()
                runtimeRecovered.clear()
                refresh(explicitIntent = true)
            }
        }
        scope.launch {
            AppSettings.preferMusicOnly.drop(1).collect { refresh(explicitIntent = true) }
        }
        scope.launch {
            MusicOnlyPlayback.pictureChanges.drop(1).collect {
                refresh(explicitIntent = true)
            }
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

    internal val _diagnostics = MutableStateFlow<MusicVideoDiagnosticsUi?>(null)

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

    /** Byte ceiling the live player was built with; LoadControl is immutable. */
    internal var playerBufferBytes = 0

    /** Videos stepped down after a decode/stream failure: the cap to stay at or under. */
    internal val stepDown = LinkedHashMap<String, Int>()

    private val _playing = MutableStateFlow(false)

    /** Whether the audio the picture follows is playing — what keeps the screen awake. */
    val playing: StateFlow<Boolean> = _playing.asStateFlow()

    internal val _aspect = MutableStateFlow(16f / 9f)

    /** The picture's width over its height. */
    val aspect: StateFlow<Float> = _aspect.asStateFlow()

    private val controllerListener = object : Player.Listener {
        override fun onMediaItemTransition(mediaItem: MediaItem?, reason: Int) = refresh(newPlay = true)
        override fun onIsPlayingChanged(isPlaying: Boolean) {
            _playing.value = isPlaying
            sync()
        }
        override fun onPlaybackParametersChanged(playbackParameters: PlaybackParameters) = sync()
        override fun onPositionDiscontinuity(
            oldPosition: Player.PositionInfo,
            newPosition: Player.PositionInfo,
            reason: Int,
        ) {
            seekGate.onUserSeek(System.currentTimeMillis())
            endedReviveAttempts = 0
            sync()
        }
    }

    internal val frameMetadataListener = object : VideoFrameMetadataListener {
        override fun onVideoFrameAboutToBeRendered(
            presentationTimeUs: Long,
            releaseTimeNs: Long,
            format: Format,
            mediaFormat: MediaFormat?,
        ) {
            // Cheap steady-state exit; proof matters on load and handoff.
            if (frameSourceEpoch == sourceEpoch && _frameOn.value === top()) return
            onFrameProven()
        }
    }

    internal val playerListener = object : Player.Listener {
        override fun onRenderedFirstFrame() = onFrameProven()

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
            if (playbackState == Player.STATE_READY) {
                endedReviveAttempts = 0
                seekGate.syncSeekSampleMs(System.currentTimeMillis())?.let { took ->
                    seekLeadMs = ((seekLeadMs + took) / 2).coerceIn(0L, 1_500L)
                }
            }
        }

        override fun onPlayerError(error: PlaybackException) {
            if (!sourceIsCurrent()) return
            val id = loadedId ?: return
            val playerUrl = player?.currentMediaItem?.localConfiguration?.uri?.toString()
            if (!VideoLifecyclePolicy.errorIsCurrent(loadedStreamUrl, playerUrl)) {
                diag(id, "stale-player-error", "ignored error from replaced source")
                return
            }
            TrackLog.w(TAG, "video: playback failed at ${loadedCap}p (${error.errorCodeName})", about = id)
            diag(
                id, "player-error",
                "${error.errorCodeName} ${error.message} cause=" +
                    generateSequence<Throwable>(error) { it.cause }.drop(1)
                        .joinToString(" <- ") {
                            "${it.javaClass.name}: ${it.message} at " +
                                it.stackTrace.take(4).joinToString(" > ")
                        },
            )
            streams.remove(id)
            val causeNames = generateSequence<Throwable>(error) { it.cause }
                .map { it.javaClass.name }.toList()
            if (VideoLifecyclePolicy.runtimeRecovery(
                    error.errorCode, causeNames, id in runtimeRecovered,
                )
            ) {
                runtimeRecovered += id
                TrackLog.w(TAG, "video: runtime surface or codec failure; fresh player", about = id)
                unload(releasePlayer = true)
                if (surfaces.isNotEmpty() && rawWanted()?.videoId == id) load(id)
                return
            }
            // Broken source: its last frame no longer counts as shown.
            _shownVideoId.value = null
            _frameOn.value = null
            frameSourceEpoch = -1
            val profile = loadedProfile
            if (profile != null && isRefusal(error)) {
                val skip = refused.getOrPut(id) { HashSet() }
                if (skip.add(profile) && skip.size <= MAX_REFUSED_CLIENTS) {
                    TrackLog.w(TAG, "video: $profile refused; asking the next client", about = id)
                    InnerTubeXResolver.onVideoRefused()
                    load(id)
                    return
                }
            }
            val nextCap = LADDER.firstOrNull { it < loadedCap }
            if (nextCap != null && (stepDown[id] ?: Int.MAX_VALUE) > nextCap) {
                stepDown[id] = nextCap
                TrackLog.w(TAG, "video: stepping down to ${nextCap}p", about = id)
                load(id)
                return
            }
            giveUp(id)
        }
    }

    /** Explicit Video tap: clear the give-up verdict and ask again. */
    fun retryExplicit(videoId: String) {
        forgetVerdict(videoId)
        refresh(explicitIntent = true)
    }

    /** The app's MediaController, whose position the picture follows. */
    fun attach(controller: Player?) {
        if (this.controller === controller) return
        this.controller?.removeListener(controllerListener)
        this.controller = controller
        controller?.addListener(controllerListener)
        _playing.value = controller?.isPlaying == true
        if (controller == null) {
            // No session to follow: invalidate resolves, stop, release on grace.
            loadGeneration++
            loadJob?.cancel()
            loadJob = null
            inFlightId = null
            resolveWatchdogJob?.cancel()
            firstFrameWatchdogJob?.cancel()
            capChangeJob?.cancel()
            player?.playWhenReady = false
            syncJob?.cancel()
            syncJob = null
            scheduleGraceRelease()
            return
        }
        refresh()
    }

    /** Holds the picture at [height] from now on, or lets it choose with null. */
    fun setQuality(height: Int?) {
        prefs?.edit()?.apply {
            if (height == null) remove(KEY_QUALITY) else putInt(KEY_QUALITY, height)
        }?.apply()
        _quality.value = _quality.value.copy(held = height)
        val id = loadedId ?: return
        streams.remove(id)
        stepDown.remove(id)
        capFallbackId = null
        capFallbackUntilMs = 0L
        val neededBytes = VideoLifecyclePolicy.targetBufferBytes(
            maxOf(AUTO_HEIGHT, height ?: AUTO_HEIGHT),
        )
        if (player != null && neededBytes > playerBufferBytes) {
            // LoadControl cannot grow in place; rebuild under the new cap.
            unload(releasePlayer = true)
        }
        load(id)
    }

    /** Heights to walk down when a picture will not decode or land. */
    internal val LADDER = listOf(720, 480)

    /** Where Auto opens, as on the web player: the top of YouTube's H.264 ladder. */
    internal const val AUTO_HEIGHT = 720
    internal const val MINI_HEIGHT = 144
    internal const val METERED_HEIGHT = 480
    internal const val KEY_QUALITY = "quality"

    /** The same as the audio's: googlevideo's ways of refusing a URL. */
    internal val REFUSAL_CODES = setOf(403, 404, 410)

    /** How many refused clients a picture is worth before it's given up — the audio's three. */
    private const val MAX_REFUSED_CLIENTS = 3

    /** What the plain ask fails with when the age gate is why. */
    internal val ESCALATED_REASONS = setOf(
        StreamResolveException.Reason.AGE_RESTRICTED,
        StreamResolveException.Reason.NO_PLAYABLE_STREAM,
    )
}
