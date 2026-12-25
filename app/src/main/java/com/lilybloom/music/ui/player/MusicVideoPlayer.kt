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

/** Pure lifecycle decisions for the video engine; unit-tested without Android. */
internal object VideoLifecyclePolicy {
    const val RESOLVE_TIMEOUT_MS = 30_000L
    const val FIRST_FRAME_TIMEOUT_MS = 12_000L
    const val CAP_UPGRADE_DEBOUNCE_MS = 250L
    const val CAP_DOWNGRADE_HYSTERESIS_MS = 1_500L
    const val CAP_FALLBACK_SUPPRESS_MS = 60_000L
    const val ENDED_REVIVE_COOLDOWN_MS = 1_000L
    const val MAX_ENDED_REVIVES = 2
    const val MAX_CACHED_STREAMS = 24
    const val MAX_REMEMBERED_VIDEOS = 64

    enum class Phase { Idle, Resolving, Prepared, Shown, Deferred }

    enum class EndedRevive { Revive, NoSurface, PastEnd, CoolingDown, Exhausted }

    /** The no-surface invariant, checked again at every async completion. */
    fun canPrepare(
        generation: Int,
        currentGeneration: Int,
        surfaceCount: Int,
        playerAlive: Boolean,
        controllerValid: Boolean,
        wantedId: String?,
        videoId: String,
    ): Boolean = generation == currentGeneration && surfaceCount > 0 &&
        playerAlive && controllerValid && wantedId == videoId

    /** First-frame timing starts only once a prepared source has a surface. */
    fun firstFrameWatchdogArmed(phase: Phase, surfaceCount: Int): Boolean =
        phase == Phase.Prepared && surfaceCount > 0

    fun resolveWatchdogArmed(phase: Phase): Boolean = phase == Phase.Resolving

    /** Bounded ended revival; unknown duration is allowed but never loops. */
    fun endedRevive(
        audioPositionMs: Long,
        videoDurationMs: Long,
        surfaceCount: Int,
        attempts: Int,
        lastReviveAtMs: Long,
        nowMs: Long,
    ): EndedRevive = when {
        surfaceCount <= 0 -> EndedRevive.NoSurface
        videoDurationMs > 0L && audioPositionMs >= videoDurationMs - 250L -> EndedRevive.PastEnd
        attempts >= MAX_ENDED_REVIVES -> EndedRevive.Exhausted
        lastReviveAtMs > 0L && nowMs - lastReviveAtMs <= ENDED_REVIVE_COOLDOWN_MS ->
            EndedRevive.CoolingDown
        else -> EndedRevive.Revive
    }

    fun endedReviveTargetMs(audioPositionMs: Long, videoDurationMs: Long): Long {
        val floor = audioPositionMs.coerceAtLeast(0L)
        return if (videoDurationMs > 250L) minOf(floor, videoDurationMs - 250L) else floor
    }

    /** Delay before a cap change applies; null means no change is owed. */
    fun capChangeDelayMs(currentCap: Int, desiredCap: Int, suppressedUntilMs: Long, nowMs: Long): Long? =
        when {
            currentCap <= 0 || desiredCap == currentCap -> null
            nowMs < suppressedUntilMs -> null
            desiredCap > currentCap -> CAP_UPGRADE_DEBOUNCE_MS
            else -> CAP_DOWNGRADE_HYSTERESIS_MS
        }

    /** Any real picture shape plays, square and narrow included. */
    fun acceptsAspect(aspect: Float): Boolean = aspect.isFinite() && aspect > 0f

    /** A shown stream stays up while its replacement resolves. */
    fun keepCurrentWhileResolving(sameVideo: Boolean, frameShown: Boolean, sourceCurrent: Boolean): Boolean =
        sameVideo && frameShown && sourceCurrent

    /** Explicit buffered-byte ceiling by height, beside the duration window. */
    fun targetBufferBytes(capHeight: Int): Int = when {
        capHeight <= 144 -> 2 * 1024 * 1024
        capHeight <= 480 -> 8 * 1024 * 1024
        capHeight <= 720 -> 16 * 1024 * 1024
        else -> 24 * 1024 * 1024
    }

    /** Video share of the shared cache pool: a quarter, at most 128 MiB. */
    fun videoCacheQuotaBytes(poolBytes: Long): Long =
        minOf(128L * 1024 * 1024, (poolBytes / 4).coerceAtLeast(0L))

    /** Keys to evict, oldest first, until [entries] fit [quotaBytes]. */
    fun cacheEvictions(entries: List<Triple<String, Long, Long>>, quotaBytes: Long): List<String> {
        var total = entries.sumOf { it.second }
        if (total <= quotaBytes) return emptyList()
        val evict = ArrayList<String>()
        for (entry in entries.sortedBy { it.third }) {
            if (total <= quotaBytes) break
            evict += entry.first
            total -= entry.second
        }
        return evict
    }
}

/** Seek kinds kept apart so sync never fights the user or a cache restore. */
internal class VideoSeekGate {
    private var lastUserSeekAt = 0L
    private var lastCacheRestoreAt = 0L
    private var lastSyncSeekAt = 0L
    private var syncSeekStartedAt = 0L

    fun onUserSeek(nowMs: Long) {
        lastUserSeekAt = nowMs
        syncSeekStartedAt = 0L
    }

    fun onCacheRestore(nowMs: Long) {
        lastCacheRestoreAt = nowMs
        syncSeekStartedAt = 0L
    }

    fun onSyncSeek(nowMs: Long) {
        lastSyncSeekAt = nowMs
        syncSeekStartedAt = nowMs
    }

    fun reset() {
        lastUserSeekAt = 0L
        lastCacheRestoreAt = 0L
        lastSyncSeekAt = 0L
        syncSeekStartedAt = 0L
    }

    fun canSyncSeek(nowMs: Long, playing: Boolean, driftMs: Long): Boolean {
        val drift = abs(driftMs)
        // A fresh user seek or restore owns the position unless drift is gross.
        if (lastUserSeekAt > 0L && nowMs - lastUserSeekAt <= USER_SEEK_GUARD_MS &&
            drift <= GROSS_DRIFT_MS
        ) return false
        if (lastCacheRestoreAt > 0L && nowMs - lastCacheRestoreAt <= CACHE_RESTORE_GUARD_MS &&
            drift <= GROSS_DRIFT_MS
        ) return false
        val cooldown = if (playing) PLAYING_SYNC_COOLDOWN_MS else PAUSED_SYNC_COOLDOWN_MS
        return lastSyncSeekAt == 0L || nowMs - lastSyncSeekAt > cooldown
    }

    /** Landing sample for seekLead; only sync seeks produce a valid one. */
    fun syncSeekSampleMs(nowMs: Long): Long? {
        if (syncSeekStartedAt <= 0L) return null
        val took = nowMs - syncSeekStartedAt
        syncSeekStartedAt = 0L
        return took.takeIf { it in 0..MAX_SAMPLE_MS }
    }

    companion object {
        const val USER_SEEK_GUARD_MS = 700L
        const val CACHE_RESTORE_GUARD_MS = 700L
        const val PLAYING_SYNC_COOLDOWN_MS = 4_000L
        const val PAUSED_SYNC_COOLDOWN_MS = 700L
        const val GROSS_DRIFT_MS = 4_000L
        const val MAX_SAMPLE_MS = 4_000L
    }
}

/** A music video's picture, the way the web player's videoDeck plays one. */
@OptIn(UnstableApi::class)
object MusicVideoEngine {

    private const val TAG = "MusicVideo"

    /** Past this the picture jumps to the audio; under it, its rate is nudged. */
    private const val SEEK_DRIFT_MS = 1_200L
    private const val IGNORE_DRIFT_MS = 25L
    private const val SYNC_EVERY_MS = 700L

    /** How long the picture outlives its last surface: a rotation, a sheet reopened. */
    private const val RELEASE_GRACE_MS = 60_000L

    /** Bounded ranges, for the same reason as the audio — see [ChunkedDataSource]. */
    private const val CHUNK_BYTES = 1L * 1024 * 1024

    /** A googlevideo URL lives about six hours; a resolved stream is reused well inside that. */
    private const val STREAM_TTL_MS = 5 * 60 * 60 * 1000L

    private val scope = MainScope()

    private var controller: Player? = null
    private var player: ExoPlayer? = null
    private var appContext: Context? = null
    private class Surface(val view: TextureView, val priority: Int)

    private val surfaces = ArrayList<Surface>()

    /** The surface in front: the highest priority, the latest of equals. */
    private fun top(): TextureView? = surfaces.lastOrNull { s -> surfaces.none { it.priority > s.priority } }?.view

    /** The video loaded (or loading) into [player]. */
    private var loadedId: String? = null
    private var loadJob: Job? = null
    private var resolveWatchdogJob: Job? = null
    private var firstFrameWatchdogJob: Job? = null
    private var capChangeJob: Job? = null

    /** Which resolve attempt is current; bumped to invalidate stale completions. */
    private var loadGeneration = 0

    /** Which source epoch is set on [player]; apart from resolve so a shown
     *  stream stays current while its cap replacement resolves. */
    private var sourceEpoch = 0
    private var sourceGeneration = -1

    /** The source epoch whose frame proof last landed. */
    private var frameSourceEpoch = -1

    private var phase = VideoLifecyclePolicy.Phase.Idle

    /** Load intent held while no surface is attached; consumed exactly once. */
    private var deferredLoadId: String? = null
    private var inFlightId: String? = null
    private var inFlightCap = 0

    /** Cap replacement that fell back, suppressed until this time. */
    private var capFallbackId: String? = null
    private var capFallbackCap = 0
    private var capFallbackUntilMs = 0L

    /** Whether [player]'s callbacks right now belong to the current source. */
    private fun sourceIsCurrent(): Boolean =
        loadedId != null && sourceGeneration == sourceEpoch

    /** The video the controller last wanted a picture of. */
    private var lastWantedId: String? = null

    /** Videos the first-frame watchdog has already retried, by retry count. */
    private val watchdogRetried = LinkedHashMap<String, Int>()

    /** Videos whose resolve already got its one network retry. */
    private val networkRetried = LinkedHashSet<String>()
    private var syncJob: Job? = null
    private var releaseJob: Job? = null
    private var needsReload = false
    private val seekGate = VideoSeekGate()
    private var endedReviveAttempts = 0
    private var lastEndedReviveAt = 0L

    /** How far ahead of the audio a seek is aimed: what the last one took to land. */
    private var seekLeadMs = 250L

    /** Resolved streams by video: the stream, the height it was asked at, and when. */
    private val streams = LinkedHashMap<String, Triple<InnerTubeXResolver.VideoStream, Int, Long>>()

    /** Tracks with no picture to show on this play of them. */
    private val noPicture = LinkedHashSet<String>()

    /** Videos the age gate stopped, asked as age-restricted from the start. */
    private val ageGated = LinkedHashSet<String>()

    /** Clients whose picture googlevideo refused mid-playback, by video. */
    private val refused = LinkedHashMap<String, MutableSet<String>>()

    /** Bounds every remembered-video collection; eldest entries drop first. */
    private fun trimRemembered() {
        while (streams.size > VideoLifecyclePolicy.MAX_CACHED_STREAMS) {
            streams.remove(streams.keys.first())
        }
        val cap = VideoLifecyclePolicy.MAX_REMEMBERED_VIDEOS
        while (noPicture.size > cap) noPicture.remove(noPicture.first())
        while (ageGated.size > cap) ageGated.remove(ageGated.first())
        while (networkRetried.size > cap) networkRetried.remove(networkRetried.first())
        while (watchdogRetried.size > cap) watchdogRetried.remove(watchdogRetried.keys.first())
        while (refused.size > cap) refused.remove(refused.keys.first())
        while (stepDown.size > cap) stepDown.remove(stepDown.keys.first())
    }

    /** The client that minted the loaded picture, for [refused]. */
    private var loadedProfile: String? = null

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

    private val _shownVideoId = MutableStateFlow<String?>(null)

    /** The video whose frames are on screen now, once its first one has landed. */
    val shownVideoId: StateFlow<String?> = _shownVideoId.asStateFlow()

    private val _frameOn = MutableStateFlow<TextureView?>(null)

    /** The surface the last frame was drawn to. */
    internal val frameOn: StateFlow<TextureView?> = _frameOn.asStateFlow()

    private val _unavailable = MutableStateFlow<Set<String>>(emptySet())

    /** The video given up on, so the player shows artwork instead of loading forever. */
    val unavailable: StateFlow<Set<String>> = _unavailable.asStateFlow()

    private val _diagnostics = MutableStateFlow<MusicVideoDiagnosticsUi?>(null)

    /** Last load stage/failure, drawn in the player for a screenshot verdict. */
    val diagnostics: StateFlow<MusicVideoDiagnosticsUi?> = _diagnostics.asStateFlow()

    /** Stage the current load last reached, so the watchdog can name where it hung. */
    private var loadStage = "idle"

    /** Caps and resolver profiles tried for the current video, for the log. */
    private val triedFormats = LinkedHashSet<String>()
    private var triedForId: String? = null

    /** Full failure log for a screenshot/copy verdict: app version, video, stage, error. */
    private fun diag(videoId: String, stage: String, detail: String) {
        loadStage = stage
        if (triedForId != videoId) {
            triedForId = videoId
            triedFormats.clear()
        }
        val exo = player
        val title = controller?.currentMediaItem?.mediaMetadata?.title
        val text = buildString {
            append(detail)
            append("\napp=").append(BuildConfig.VERSION_NAME)
            append(" (").append(BuildConfig.VERSION_CODE).append(")")
            append(" time=").append(java.time.Instant.now().toString())
            append("\nvideoId=").append(videoId).append(" title=").append(title)
            append("\nstage=").append(stage)
            append(" cap=").append(loadedCap).append("p")
            append(" tried=").append(triedFormats.toString())
            append("\nphase=").append(phase)
            append(" resolveTimeoutMs=").append(VideoLifecyclePolicy.RESOLVE_TIMEOUT_MS)
            append(" firstFrameTimeoutMs=").append(VideoLifecyclePolicy.FIRST_FRAME_TIMEOUT_MS)
            append(" bufferBytesCap=").append(playerBufferBytes)
            append(" surfaces=").append(surfaces.map { it.priority }.toString())
            append(" frameOnSurface=").append(_frameOn.value != null)
            append("\ndecoderState=").append(exo?.playbackState ?: -1)
            append(" playWhenReady=").append(exo?.playWhenReady)
            append(" bufferedMs=").append(exo?.bufferedPosition ?: -1L)
            append(" videoSize=").append(exo?.videoSize?.width).append("x")
            append(exo?.videoSize?.height)
            append("\nreplaceVideo=").append(AppSettings.preferMusicOnly.value)
            append(" disableArtistVideo=").append(AppSettings.disableArtistVideo.value)
        }
        val next = MusicVideoDiagnosticsUi(videoId, stage, text)
        if (_diagnostics.value != next) _diagnostics.value = next
        TrackLog.w(TAG, "video diag [$stage] $detail", about = videoId)
    }

    private val _quality = MutableStateFlow(MusicVideoQualityUi())

    /** The heights the loaded video offers, the held one, and the one on screen. */
    val quality: StateFlow<MusicVideoQualityUi> = _quality.asStateFlow()

    private var prefs: android.content.SharedPreferences? = null

    /** What the loaded stream was asked for, so a failed high one can step down once. */
    private var loadedCap = 0

    /** Byte ceiling the live player was built with; LoadControl is immutable. */
    private var playerBufferBytes = 0

    /** Videos stepped down after a decode/stream failure: the cap to stay at or under. */
    private val stepDown = LinkedHashMap<String, Int>()

    private val _playing = MutableStateFlow(false)

    /** Whether the audio the picture follows is playing — what keeps the screen awake. */
    val playing: StateFlow<Boolean> = _playing.asStateFlow()

    private val _aspect = MutableStateFlow(16f / 9f)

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

    /** Frame proof for the current source epoch, from the player itself. */
    private fun onFrameProven() {
        if (!sourceIsCurrent() || surfaces.isEmpty()) return
        val view = top() ?: return
        val firstForEpoch = frameSourceEpoch != sourceEpoch
        frameSourceEpoch = sourceEpoch
        phase = VideoLifecyclePolicy.Phase.Shown
        if (_frameOn.value !== view) _frameOn.value = view
        if (_shownVideoId.value != loadedId) _shownVideoId.value = loadedId
        if (firstForEpoch) {
            loadedId?.let { diag(it, "first-frame", "frame rendered ${player?.videoSize?.width}x${player?.videoSize?.height}") }
            loadedId?.let { watchdogRetried.remove(it) }
            // Surface priority may have changed while this stream resolved.
            scheduleCapReevaluation()
        }
        firstFrameWatchdogJob?.cancel()
        firstFrameWatchdogJob = null
    }

    private val frameMetadataListener = object : VideoFrameMetadataListener {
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

    private val playerListener = object : Player.Listener {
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
            TrackLog.w(TAG, "video: playback failed at ${loadedCap}p (${error.errorCodeName})", about = id)
            diag(
                id, "player-error",
                "${error.errorCodeName} ${error.message} cause=" +
                    generateSequence<Throwable>(error) { it.cause }.drop(1)
                        .joinToString(" <- ") { "${it.javaClass.simpleName}: ${it.message}" },
            )
            streams.remove(id)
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

    /** No picture for [id] on this play: remember it and tell the player to show artwork. */
    private fun rememberNoPicture(id: String) {
        noPicture += id
        _unavailable.value = _unavailable.value + id
    }

    /** [id] is owed a fresh ask: its fallback verdict and the retry budgets spent reaching it. */
    private fun forgetVerdict(id: String) {
        noPicture -= id
        watchdogRetried.remove(id)
        networkRetried.remove(id)
        if (id in _unavailable.value) _unavailable.value = _unavailable.value - id
    }

    /** No picture for [id]: remember it and tell the player to show artwork. */
    private fun giveUp(id: String) {
        val prior = _diagnostics.value?.takeIf { it.videoId == id }
        diag(id, "give-up", "artwork fallback after [${prior?.stage}] ${prior?.detail}")
        rememberNoPicture(id)
        unload()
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

    /** Warm resume inside the grace window; the player is released after it. */
    private fun scheduleGraceRelease() {
        if (releaseJob?.isActive == true) return
        releaseJob = scope.launch {
            delay(RELEASE_GRACE_MS)
            if (surfaces.isEmpty() || rawWanted() == null) unload(releasePlayer = true)
        }
    }

    /** Puts the picture on [view] until the returned release is called. */
    internal fun claim(view: TextureView, priority: Int): () -> Unit {
        releaseJob?.cancel()
        releaseJob = null
        surfaces.removeAll { it.view === view }
        surfaces += Surface(view, priority)
        val app = view.context.applicationContext
        appContext = app
        MusicVideoCache.init(app)
        if (prefs == null) {
            prefs = app.getSharedPreferences("music_video", Context.MODE_PRIVATE).also { stored ->
                val held = stored.getInt(KEY_QUALITY, 0).takeIf { it > 0 }
                _quality.value = _quality.value.copy(held = held)
            }
        }
        val exo = ensurePlayer(app)
        if (top() === view) {
            if (_frameOn.value !== view) _frameOn.value = null
            exo.setVideoTextureView(view)
            repaint()
        }
        refresh()
        return release@{
            val wasTop = top() === view
            surfaces.removeAll { it.view === view }
            view.keepScreenOn = false
            if (!wasTop) return@release
            if (_frameOn.value === view) _frameOn.value = null
            val next = top()
            val current = player
            if (next != null) {
                current?.setVideoTextureView(next)
                repaint()
                // Collapse or handoff: re-evaluate the cap with hysteresis.
                scheduleCapReevaluation()
                sync()
            } else {
                current?.clearVideoTextureView(view)
                onLastSurfaceDetached()
            }
        }
    }

    /** Zero surfaces: cancel resolves, never prepare or play, keep one intent. */
    private fun onLastSurfaceDetached() {
        loadGeneration++
        loadJob?.cancel()
        loadJob = null
        inFlightId = null
        resolveWatchdogJob?.cancel()
        resolveWatchdogJob = null
        firstFrameWatchdogJob?.cancel()
        firstFrameWatchdogJob = null
        capChangeJob?.cancel()
        capChangeJob = null
        player?.playWhenReady = false
        syncJob?.cancel()
        syncJob = null
        val wantedId = rawWanted()?.videoId
        deferredLoadId = when {
            wantedId == null -> null
            // A prepared source resumes in place; anything else reloads once.
            wantedId == loadedId && sourceIsCurrent() -> null
            else -> wantedId
        }
        needsReload = deferredLoadId != null
        if (phase == VideoLifecyclePolicy.Phase.Resolving) {
            phase = VideoLifecyclePolicy.Phase.Deferred
        }
        releaseJob?.cancel()
        releaseJob = null
        scheduleGraceRelease()
    }

    private fun ensurePlayer(context: Context): ExoPlayer = player ?: run {
        // Byte ceiling follows the held quality, not just Auto: a held
        // 1080p stream under the 720p ceiling rebuffers on size alone.
        val capHeight = maxOf(AUTO_HEIGHT, _quality.value.held ?: AUTO_HEIGHT)
        playerBufferBytes = VideoLifecyclePolicy.targetBufferBytes(capHeight)
        ExoPlayer.Builder(
            context,
            DefaultRenderersFactory(context).setEnableDecoderFallback(true),
        )
        .setLoadControl(
            DefaultLoadControl.Builder()
                .setBufferDurationsMs(12_000, 45_000, 800, 1_200)
                .setTargetBufferBytes(playerBufferBytes)
                .setPrioritizeTimeOverSizeThresholds(false)
                .build(),
        )
        .build()
        .apply {
            volume = 0f
            trackSelectionParameters = trackSelectionParameters.buildUpon()
                .setTrackTypeDisabled(C.TRACK_TYPE_AUDIO, true)
                .build()
            addListener(playerListener)
            setVideoFrameMetadataListener(frameMetadataListener)
        }
        .also { player = it }
    }

    /** A paused decoder handed a new surface draws nothing until asked to. */
    private fun repaint() {
        val exo = player ?: return
        if (!exo.playWhenReady && exo.playbackState != Player.STATE_IDLE &&
            _shownVideoId.value == loadedId
        ) {
            exo.seekTo(exo.currentPosition)
        }
    }

    /** The track the picture should be of, before this play's verdict: the controller's. */
    private fun rawWanted(): Song? {
        val song = controller?.currentMediaItem?.toSong() ?: return null
        if (!song.isVideo) return null
        if (!MusicOnlyPlayback.showsPicture(song.videoId)) {
            diag(song.videoId, "blocked-toggle", "Replace videos with tracks is holding this video as audio")
            return null
        }
        return song
    }

    /** [raw], unless this play of it already settled on the artwork. */
    private fun wanted(raw: Song?): Song? {
        if (raw != null && raw.videoId in noPicture) {
            if (_diagnostics.value?.videoId != raw.videoId) {
                diag(raw.videoId, "blocked-cache", "no-picture verdict for this play of the video")
            }
            return null
        }
        return raw
    }

    private fun refresh(newPlay: Boolean = false, explicitIntent: Boolean = false) {
        val raw = rawWanted()
        // A null with no current item is a transient unknown (swap, attach
        // race), not a verdict: it must not erase the held intent.
        val itemKnown = controller?.currentMediaItem != null
        if (explicitIntent && raw != null) {
            // The listener or session asked again: a settled no-picture
            // verdict for this play no longer stands.
            lastWantedId = raw.videoId
            forgetVerdict(raw.videoId)
        } else if ((newPlay || raw?.videoId != lastWantedId) &&
            (raw != null || itemKnown)
        ) {
            lastWantedId = raw?.videoId
            raw?.let { forgetVerdict(it.videoId) }
        }
        val song = if (surfaces.isEmpty()) null else wanted(raw)
        if (song == null) {
            retainLoaded()
            return
        }
        releaseJob?.cancel()
        releaseJob = null
        if (song.videoId == loadedId) {
            when {
                needsReload || deferredLoadId == song.videoId -> {
                    deferredLoadId = null
                    load(song.videoId)
                }
                loadJob?.isActive == true && inFlightId == song.videoId -> Unit
                // Intent survived but its source did not (cancelled resolve,
                // released player): reload instead of resuming nothing.
                !sourceIsCurrent() ||
                    player?.playbackState == Player.STATE_IDLE -> load(song.videoId)
                capFor(song.videoId) != loadedCap && sourceIsCurrent() ->
                    scheduleCapReevaluation()
                else -> resumeInPlace()
            }
            return
        }
        if (loadJob?.isActive == true && inFlightId == song.videoId) return
        deferredLoadId = null
        load(song.videoId)
    }

    /** Reattach with a prepared source: resume once, no duplicate prepare. */
    private fun resumeInPlace() {
        if (surfaces.isEmpty() || !sourceIsCurrent()) return
        val exo = player ?: return
        if (exo.playbackState != Player.STATE_IDLE && exo.playbackState != Player.STATE_ENDED) {
            exo.playWhenReady = controller?.isPlaying == true
        }
        if (frameSourceEpoch != sourceEpoch) {
            phase = VideoLifecyclePolicy.Phase.Prepared
            armFirstFrameWatchdog()
        } else {
            phase = VideoLifecyclePolicy.Phase.Shown
        }
        startSync()
        sync()
    }

    /** Debounced upgrade, hysteresis-delayed downgrade; rechecked on fire. */
    private fun scheduleCapReevaluation() {
        val id = loadedId ?: return
        if (surfaces.isEmpty() || !sourceIsCurrent()) return
        val suppressedUntil = if (capFallbackId == id && capFallbackCap == capFor(id)) {
            capFallbackUntilMs
        } else {
            0L
        }
        val delayMs = VideoLifecyclePolicy.capChangeDelayMs(
            loadedCap, capFor(id), suppressedUntil, System.currentTimeMillis(),
        ) ?: return
        capChangeJob?.cancel()
        capChangeJob = scope.launch {
            delay(delayMs)
            if (surfaces.isEmpty() || loadedId != id || !sourceIsCurrent()) return@launch
            if (rawWanted()?.videoId != id) return@launch
            if (loadJob?.isActive == true) return@launch
            val desired = capFor(id)
            val until = if (capFallbackId == id && capFallbackCap == desired) {
                capFallbackUntilMs
            } else {
                0L
            }
            if (VideoLifecyclePolicy.capChangeDelayMs(
                    loadedCap, desired, until, System.currentTimeMillis(),
                ) == null
            ) return@launch
            load(id)
        }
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

    /** The height asked for: the held one, else what Auto opens at for this connection. */
    private fun capFor(videoId: String): Int {
        if (surfaces.isNotEmpty() && surfaces.all { it.priority == 0 }) return MINI_HEIGHT
        val metered = AppSettings.meteredConnection.value == true
        val auto = if (metered) METERED_HEIGHT else AUTO_HEIGHT
        val ceiling = stepDown[videoId]
        val held = _quality.value.held ?: return if (ceiling != null) minOf(auto, ceiling) else auto
        return if (ceiling != null) minOf(held, ceiling) else held
    }

    /** A refusal from googlevideo itself, as opposed to a decoder or network failure. */
    private fun isRefusal(error: PlaybackException): Boolean =
        generateSequence<Throwable>(error) { it.cause }
            .filterIsInstance<HttpDataSource.InvalidResponseCodeException>()
            .any { it.responseCode in REFUSAL_CODES }

    /** [videoId]'s picture, asked plainly and then — when that found nothing. */
    private suspend fun resolve(videoId: String, cap: Int): InnerTubeXResolver.VideoStream? {
        val skip = refused[videoId].orEmpty().toSet()
        if (videoId !in ageGated) {
            val plain = try {
                withContext(Dispatchers.IO) { InnerTubeXResolver.extractVideo(videoId, cap, skip) }
            } catch (e: StreamResolveException) {
                if (e.reason !in ESCALATED_REASONS) throw e
                null
            }
            if (plain != null) return plain
            TrackLog.d(TAG, "video: nothing asked plainly; asking as age-restricted", about = videoId)
        }
        return withContext(Dispatchers.IO) {
            InnerTubeXResolver.extractVideo(videoId, cap, skip, ageRestricted = true)
        }?.also { ageGated += videoId }
    }

    private fun load(videoId: String) {
        if (surfaces.isEmpty()) {
            // Hold intent only; never resolve into a player nobody can see.
            deferredLoadId = videoId
            needsReload = true
            phase = VideoLifecyclePolicy.Phase.Deferred
            player?.playWhenReady = false
            syncJob?.cancel()
            syncJob = null
            scheduleGraceRelease()
            return
        }
        val cap = capFor(videoId)
        val keepCurrent = VideoLifecyclePolicy.keepCurrentWhileResolving(
            sameVideo = videoId == loadedId,
            frameShown = _shownVideoId.value == videoId && frameSourceEpoch == sourceEpoch,
            sourceCurrent = sourceIsCurrent(),
        )
        needsReload = false
        deferredLoadId = null
        capChangeJob?.cancel()
        capChangeJob = null
        loadJob?.cancel()
        loadJob = null
        if (!keepCurrent) unload()
        // Invalidate any older resolve; a kept source stays current by epoch.
        loadGeneration++
        val generation = loadGeneration
        inFlightId = videoId
        inFlightCap = cap
        phase = VideoLifecyclePolicy.Phase.Resolving
        if (videoId in _unavailable.value) _unavailable.value = _unavailable.value - videoId
        loadedId = videoId
        if (!keepCurrent) loadedCap = cap
        controller?.currentMediaItem?.toSong()?.let { current ->
            AudioCache.noteVideo(
                current.copy(videoId = videoId, isVideo = true, isOfficialMusicVideo = true),
            )
        }
        triedFormats += "cap=${cap}p"
        diag(
            videoId, "resolving",
            "asking InnerTubeX for a video stream" +
                if (keepCurrent) " while ${loadedCap}p keeps playing" else "",
        )
        startResolveWatchdog(videoId, generation, cap, keepCurrent)
        loadJob = scope.launch {
            val stream = try {
                cachedStream(videoId, cap)
                    ?: resolve(videoId, cap)?.also {
                        streams[videoId] = Triple(it, cap, System.currentTimeMillis())
                        trimRemembered()
                    }
            } catch (e: CancellationException) {
                throw e
            } catch (e: StreamResolveException) {
                if (generation != loadGeneration) return@launch
                inFlightId = null
                resolveWatchdogJob?.cancel()
                TrackLog.w(TAG, "video: no picture (${e.reason}): ${e.message}", about = videoId)
                val attempts = e.diagnostics?.attempts.orEmpty()
                attempts.forEach { a ->
                    TrackLog.w(TAG, "video: ${a.profileId} (${a.clientName}): ${a.outcome}", about = videoId)
                }
                diag(
                    videoId, "resolve-failed",
                    "${e.reason}: ${e.message}" +
                        if (attempts.isEmpty()) "\nno client attempts recorded"
                        else attempts.joinToString("") { "\n${it.profileId} (${it.clientName}): ${it.outcome}" },
                )
                if (keepCurrent) {
                    onCapReplacementFailed(videoId, cap)
                    return@launch
                }
                loadedId = null
                phase = VideoLifecyclePolicy.Phase.Idle
                if (e.reason != StreamResolveException.Reason.NETWORK) {
                    rememberNoPicture(videoId)
                } else if (networkRetried.add(videoId)) {
                    TrackLog.w(TAG, "video: resolve hit the network; retrying once", about = videoId)
                    delay(1_500L)
                    if (generation == loadGeneration && loadedId == null &&
                        surfaces.isNotEmpty() && rawWanted()?.videoId == videoId
                    ) {
                        load(videoId)
                    } else if (generation == loadGeneration && loadedId == null &&
                        (surfaces.isEmpty() || controller?.currentMediaItem == null)
                    ) {
                        // Retry owed, just nowhere to show it yet.
                        loadedId = videoId
                        deferLoad(videoId)
                    }
                } else {
                    _unavailable.value = _unavailable.value + videoId
                }
                return@launch
            } catch (e: Exception) {
                if (generation != loadGeneration) return@launch
                inFlightId = null
                resolveWatchdogJob?.cancel()
                TrackLog.w(TAG, "video: couldn't resolve the picture: ${e.message}", about = videoId)
                diag(videoId, "resolve-error", "${e.javaClass.simpleName}: ${e.message}")
                if (keepCurrent) {
                    onCapReplacementFailed(videoId, cap)
                    return@launch
                }
                loadedId = null
                phase = VideoLifecyclePolicy.Phase.Idle
                _unavailable.value = _unavailable.value + videoId
                return@launch
            }
            resolveWatchdogJob?.cancel()
            resolveWatchdogJob = null
            if (generation != loadGeneration) return@launch
            inFlightId = null
            if (stream == null || !VideoLifecyclePolicy.acceptsAspect(stream.aspect)) {
                diag(videoId, "no-format", "stream=${stream != null} aspect=${stream?.aspect} height=${stream?.height}")
                if (keepCurrent) {
                    onCapReplacementFailed(videoId, cap)
                    return@launch
                }
                rememberNoPicture(videoId)
                loadedId = null
                phase = VideoLifecyclePolicy.Phase.Idle
                return@launch
            }
            // Quota eviction off the main thread, before bytes are cached.
            withContext(Dispatchers.IO) { MusicVideoCache.evictOverQuota(videoId) }
            if (generation != loadGeneration) return@launch
            val exo = ensurePlayerForLoad()
            if (exo == null) {
                failLoadBeforePrepare(videoId, cap, keepCurrent)
                return@launch
            }
            // Final guard: generation, surface, session, and wanted track.
            val mayPrepare = VideoLifecyclePolicy.canPrepare(
                generation = generation,
                currentGeneration = loadGeneration,
                surfaceCount = surfaces.size,
                playerAlive = player === exo,
                controllerValid = controller != null,
                wantedId = rawWanted()?.videoId,
                videoId = videoId,
            )
            if (!mayPrepare) {
                if (generation == loadGeneration &&
                    (surfaces.isEmpty() || controller?.currentMediaItem == null)
                ) {
                    deferLoad(videoId)
                } else if (generation == loadGeneration) {
                    failLoadBeforePrepare(videoId, cap, keepCurrent)
                }
                return@launch
            }
            val upstream = OkHttpDataSource.Factory(Http.client)
                .setDefaultRequestProperties(stream.headers)
            val cachedUpstream = MusicVideoCache.dataSourceFactory(
                upstream, videoId, stream.height,
            )
            val mediaItem = MediaItem.Builder().setUri(stream.url)
                .apply { if (stream.mimeType.isNotBlank()) setMimeType(stream.mimeType) }
                .build()
            val source: MediaSource = when {
                stream.mimeType.contains("mpegurl", ignoreCase = true) ||
                    stream.url.contains(".m3u8") ->
                    HlsMediaSource.Factory(cachedUpstream).createMediaSource(mediaItem)
                stream.mimeType.contains("dash", ignoreCase = true) ||
                    stream.url.contains(".mpd") ->
                    DashMediaSource.Factory(cachedUpstream).createMediaSource(mediaItem)
                else -> ProgressiveMediaSource.Factory(
                    MusicVideoCache.dataSourceFactory(
                        ChunkedDataSource.Factory(upstream, CHUNK_BYTES),
                        videoId,
                        stream.height,
                        segmented = false,
                    ),
                ).createMediaSource(mediaItem)
            }
            if (stream.aspect > 0f) _aspect.value = stream.aspect
            _quality.value = _quality.value.copy(heights = stream.heights, activeHeight = stream.height)
            loadedProfile = stream.profileId
            loadedCap = cap
            capFallbackId = null
            capFallbackUntilMs = 0L
            val start = controller?.currentPosition?.coerceAtLeast(0L) ?: 0L
            triedFormats += "${stream.height}p ${stream.mimeType} profile=${stream.profileId}"
            diag(
                videoId, "decoding",
                "stream ${stream.height}p ${stream.mimeType} profile=${stream.profileId} " +
                    "aspect=${stream.aspect} heights=${stream.heights} start=${start}ms",
            )
            // Swap point: only now does the old stream stop.
            sourceEpoch++
            sourceGeneration = sourceEpoch
            frameSourceEpoch = -1
            endedReviveAttempts = 0
            phase = VideoLifecyclePolicy.Phase.Prepared
            exo.setMediaSource(source, start + seekLeadMs)
            exo.playWhenReady = controller?.isPlaying == true
            exo.prepare()
            seekGate.onCacheRestore(System.currentTimeMillis())
            armFirstFrameWatchdog()
            startSync()
        }
    }

    /** Guard stopped a prepare; never leave a half-loaded session behind. */
    private fun failLoadBeforePrepare(videoId: String, cap: Int, keepCurrent: Boolean) {
        if (keepCurrent) {
            onCapReplacementFailed(videoId, cap)
        } else {
            loadedId = null
            loadedCap = 0
            phase = VideoLifecyclePolicy.Phase.Idle
        }
    }

    /** Replacement resolve failed: the shown stream stays, retry is suppressed. */
    private fun onCapReplacementFailed(videoId: String, cap: Int) {
        capFallbackId = videoId
        capFallbackCap = cap
        capFallbackUntilMs = System.currentTimeMillis() +
            VideoLifecyclePolicy.CAP_FALLBACK_SUPPRESS_MS
        phase = VideoLifecyclePolicy.Phase.Shown
        diag(videoId, "cap-fallback", "keeping ${loadedCap}p; ${cap}p replacement unavailable")
        startSync()
        sync()
    }

    /** Player may have been released on grace while a surface stayed claimed. */
    private fun ensurePlayerForLoad(): ExoPlayer? {
        player?.let { return it }
        val context = appContext ?: return null
        if (surfaces.isEmpty()) return null
        val exo = ensurePlayer(context)
        top()?.let { exo.setVideoTextureView(it) }
        return exo
    }

    /** Resolve-phase deadline, apart from first-frame rendering. */
    private fun startResolveWatchdog(videoId: String, generation: Int, cap: Int, keepCurrent: Boolean) {
        resolveWatchdogJob?.cancel()
        resolveWatchdogJob = scope.launch {
            delay(VideoLifecyclePolicy.RESOLVE_TIMEOUT_MS)
            if (generation != loadGeneration || loadedId != videoId) return@launch
            if (!VideoLifecyclePolicy.resolveWatchdogArmed(phase)) return@launch
            diag(
                videoId, "resolve-timeout",
                "no stream in ${VideoLifecyclePolicy.RESOLVE_TIMEOUT_MS}ms; stage=$loadStage",
            )
            loadGeneration++
            loadJob?.cancel()
            loadJob = null
            inFlightId = null
            if (keepCurrent) {
                onCapReplacementFailed(videoId, cap)
            } else if (networkRetried.add(videoId) && surfaces.isNotEmpty() &&
                rawWanted()?.videoId == videoId
            ) {
                load(videoId)
            } else if (surfaces.isEmpty() || controller?.currentMediaItem == null) {
                deferLoad(videoId)
            } else {
                loadedId = null
                phase = VideoLifecyclePolicy.Phase.Idle
                _unavailable.value = _unavailable.value + videoId
            }
        }
    }

    /** First-frame deadline, armed only for a prepared source with a surface. */
    private fun armFirstFrameWatchdog() {
        val videoId = loadedId ?: return
        if (!VideoLifecyclePolicy.firstFrameWatchdogArmed(phase, surfaces.size)) return
        val epoch = sourceEpoch
        firstFrameWatchdogJob?.cancel()
        firstFrameWatchdogJob = scope.launch {
            delay(VideoLifecyclePolicy.FIRST_FRAME_TIMEOUT_MS)
            if (epoch != sourceEpoch || loadedId != videoId) return@launch
            if (frameSourceEpoch == epoch || surfaces.isEmpty()) return@launch
            diag(
                videoId, "watchdog-timeout",
                "no first frame in ${VideoLifecyclePolicy.FIRST_FRAME_TIMEOUT_MS}ms; " +
                    "hung at stage=$loadStage exoState=${player?.playbackState} " +
                    "buffered=${player?.bufferedPosition}",
            )
            val retries = watchdogRetried[videoId] ?: 0
            val nextCap = LADDER.firstOrNull { it < loadedCap }
            if (retries < LADDER.size && nextCap != null) {
                watchdogRetried[videoId] = retries + 1
                loadedProfile?.let { refused.getOrPut(videoId) { LinkedHashSet() } += it }
                stepDown[videoId] = nextCap
                TrackLog.w(TAG, "video: no first frame; retrying at ${nextCap}p with a fresh stream", about = videoId)
                streams.remove(videoId)
                load(videoId)
            } else if (retries == 0) {
                watchdogRetried[videoId] = 1
                TrackLog.w(TAG, "video: no first frame; retrying with a fresh stream", about = videoId)
                streams.remove(videoId)
                load(videoId)
            } else {
                TrackLog.w(TAG, "video: no first frame after retry; showing artwork", about = videoId)
                giveUp(videoId)
            }
        }
    }

    private fun cachedStream(videoId: String, cap: Int): InnerTubeXResolver.VideoStream? {
        val (stream, askedFor, at) = streams[videoId] ?: return null
        if (askedFor != cap || System.currentTimeMillis() - at > STREAM_TTL_MS) {
            streams.remove(videoId)
            return null
        }
        return stream
    }

    /** Holds [videoId] as owed intent until a surface and a wanted track return. */
    private fun deferLoad(videoId: String) {
        deferredLoadId = videoId
        needsReload = true
        phase = VideoLifecyclePolicy.Phase.Deferred
    }

    private fun retainLoaded() {
        // Transient unknown (no current item): keep the resolve and the
        // intent; only a definite other track cancels it.
        if (controller?.currentMediaItem == null) {
            val owed = inFlightId ?: deferredLoadId
                ?: loadedId?.takeIf { !sourceIsCurrent() }
            if (owed != null && loadJob?.isActive != true) deferLoad(owed)
            player?.playWhenReady = false
            syncJob?.cancel()
            syncJob = null
            scheduleGraceRelease()
            return
        }
        // A resolve for a track nobody wants must not prepare later.
        if (loadJob?.isActive == true && inFlightId != rawWanted()?.videoId) {
            loadGeneration++
            loadJob?.cancel()
            loadJob = null
            inFlightId = null
            resolveWatchdogJob?.cancel()
            resolveWatchdogJob = null
            if (phase == VideoLifecyclePolicy.Phase.Resolving) {
                phase = VideoLifecyclePolicy.Phase.Idle
            }
        }
        if (loadedId == null) return
        player?.playWhenReady = false
        syncJob?.cancel()
        syncJob = null
        scheduleGraceRelease()
    }

    private fun unload(releasePlayer: Boolean = false) {
        releaseJob?.cancel()
        releaseJob = null
        loadGeneration++
        sourceEpoch++
        sourceGeneration = -1
        frameSourceEpoch = -1
        phase = VideoLifecyclePolicy.Phase.Idle
        deferredLoadId = null
        inFlightId = null
        resolveWatchdogJob?.cancel()
        resolveWatchdogJob = null
        firstFrameWatchdogJob?.cancel()
        firstFrameWatchdogJob = null
        capChangeJob?.cancel()
        capChangeJob = null
        loadJob?.cancel()
        loadJob = null
        syncJob?.cancel()
        syncJob = null
        needsReload = false
        seekGate.reset()
        endedReviveAttempts = 0
        lastEndedReviveAt = 0L
        loadedId = null
        loadedProfile = null
        loadedCap = 0
        _shownVideoId.value = null
        _frameOn.value = null
        _aspect.value = 16f / 9f
        _quality.value = _quality.value.copy(heights = emptyList(), activeHeight = null)
        player?.let {
            it.stop()
            it.clearMediaItems()
            if (releasePlayer) {
                it.removeListener(playerListener)
                it.release()
                player = null
                playerBufferBytes = 0
            }
        }
        trimRemembered()
    }

    private fun startSync() {
        if (syncJob?.isActive == true) return
        syncJob = scope.launch {
            while (isActive) {
                sync()
                delay(SYNC_EVERY_MS)
            }
        }
    }

    /** Holds the picture to the audio: same play state, same rate, the same moment. */
    private fun sync() {
        val audio = controller ?: return
        val exo = player ?: return
        if (surfaces.isEmpty()) {
            exo.playWhenReady = false
            return
        }
        if (!sourceIsCurrent() || exo.playbackState == Player.STATE_IDLE) return
        val speed = audio.playbackParameters.speed
        val audioPos = audio.currentPosition
        val now = System.currentTimeMillis()
        if (exo.playbackState == Player.STATE_ENDED) {
            val decision = VideoLifecyclePolicy.endedRevive(
                audioPositionMs = audioPos,
                videoDurationMs = exo.duration,
                surfaceCount = surfaces.size,
                attempts = endedReviveAttempts,
                lastReviveAtMs = lastEndedReviveAt,
                nowMs = now,
            )
            if (decision == VideoLifecyclePolicy.EndedRevive.Revive) {
                endedReviveAttempts++
                lastEndedReviveAt = now
                exo.seekTo(
                    VideoLifecyclePolicy.endedReviveTargetMs(audioPos, exo.duration),
                )
                exo.prepare()
                exo.playWhenReady = audio.isPlaying
            }
            return
        }
        if (!audio.isPlaying) {
            exo.playWhenReady = false
            setSpeed(exo, speed)
            val drift = exo.currentPosition - audioPos
            if (_shownVideoId.value == loadedId && abs(drift) > 40L &&
                seekGate.canSyncSeek(now, playing = false, driftMs = drift)
            ) syncSeek(exo, audioPos, now)
            return
        }
        exo.playWhenReady = true
        if (_shownVideoId.value != loadedId) return
        if (exo.playbackState == Player.STATE_BUFFERING) return
        val drift = exo.currentPosition - audioPos
        if (abs(drift) > SEEK_DRIFT_MS) {
            if (seekGate.canSyncSeek(now, playing = true, driftMs = drift)) {
                syncSeek(exo, audioPos + seekLeadMs, now)
            }
            return
        }
        val nudge = if (abs(drift) > IGNORE_DRIFT_MS) (-drift / 1000f).coerceIn(-0.1f, 0.1f) else 0f
        setSpeed(exo, speed * (1f + nudge))
    }

    private fun syncSeek(exo: ExoPlayer, positionMs: Long, nowMs: Long) {
        seekGate.onSyncSeek(nowMs)
        exo.seekTo(positionMs.coerceAtLeast(0L))
    }

    private fun setSpeed(exo: ExoPlayer, speed: Float) {
        if (abs(exo.playbackParameters.speed - speed) > 0.005f) {
            exo.playbackParameters = PlaybackParameters(speed)
        }
    }

    /** Heights to walk down when a picture will not decode or land. */
    private val LADDER = listOf(720, 480)

    /** Where Auto opens, as on the web player: the top of YouTube's H.264 ladder. */
    private const val AUTO_HEIGHT = 720
    private const val MINI_HEIGHT = 144
    private const val METERED_HEIGHT = 480
    private const val KEY_QUALITY = "quality"

    /** The same as the audio's: googlevideo's ways of refusing a URL. */
    private val REFUSAL_CODES = setOf(403, 404, 410)

    /** How many refused clients a picture is worth before it's given up — the audio's three. */
    private const val MAX_REFUSED_CLIENTS = 3

    /** What the plain ask fails with when the age gate is why. */
    private val ESCALATED_REASONS = setOf(
        StreamResolveException.Reason.AGE_RESTRICTED,
        StreamResolveException.Reason.NO_PLAYABLE_STREAM,
    )
}

/** Where the playing music video shows: [videoId]'s picture. */
@OptIn(UnstableApi::class)
@Composable
internal fun AndroidMusicVideo(
    videoId: String,
    fit: Boolean,
    onRenderedChanged: (Boolean) -> Unit,
    modifier: Modifier,
    /** Which surface wins when two are mounted: the full player's, over the mini player's. */
    priority: Int = 1,
) {
    val foreground = rememberIsForeground()
    var view by remember { mutableStateOf<TextureView?>(null) }
    DisposableEffect(view, foreground, priority) {
        val target = view
        val release = if (target != null && foreground) MusicVideoEngine.claim(target, priority) else null
        onDispose {
            target?.keepScreenOn = false
            release?.invoke()
        }
    }

    val shown by MusicVideoEngine.shownVideoId.collectAsStateWithLifecycle()
    val frameOn by MusicVideoEngine.frameOn.collectAsStateWithLifecycle()
    val aspect by MusicVideoEngine.aspect.collectAsStateWithLifecycle()
    val rendered = view != null && frameOn === view && shown == videoId
    val playing by MusicVideoEngine.playing.collectAsStateWithLifecycle()

    val awake = foreground && rendered && playing && priority >= 1
    LaunchedEffect(view, awake) { view?.keepScreenOn = awake }

    val report by rememberUpdatedState(onRenderedChanged)
    LaunchedEffect(rendered) { report(rendered) }
    DisposableEffect(Unit) { onDispose { report(false) } }

    val alpha by animateFloatAsState(
        targetValue = if (rendered) 1f else 0f,
        animationSpec = tween(durationMillis = 320),
        label = "musicVideoAlpha",
    )

    Box(modifier.clipToBounds(), contentAlignment = Alignment.Center) {
        AndroidView(
            factory = { context ->
                TextureView(context).apply {
                    layoutParams = ViewGroup.LayoutParams(
                        ViewGroup.LayoutParams.MATCH_PARENT,
                        ViewGroup.LayoutParams.MATCH_PARENT,
                    )
                    isOpaque = false
                    this.alpha = 0f
                    view = this
                }
            },
            update = { it.alpha = alpha },
            onRelease = { if (view === it) view = null },
            modifier = Modifier.layout { measurable, constraints ->
                val width = constraints.maxWidth
                val height = if (constraints.hasBoundedHeight) {
                    constraints.maxHeight
                } else {
                    (width / aspect).roundToInt()
                }
                val boundsAspect = width.toFloat() / height.coerceAtLeast(1)
                val wider = boundsAspect > aspect
                val (w, h) = if (wider == fit) {
                    (height * aspect).roundToInt() to height
                } else {
                    width to (width / aspect).roundToInt()
                }
                val placeable = measurable.measure(Constraints.fixed(w.coerceAtLeast(1), h.coerceAtLeast(1)))
                layout(width, height) {
                    placeable.place((width - w) / 2, (height - h) / 2)
                }
            },
        )
    }
}
