package com.lilybloom.music.ui.player

import android.content.Context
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

    private const val TAG = "MusicVideo"

    /** Past this the picture jumps to the audio; under it, its rate is nudged. */
    private const val SEEK_DRIFT_MS = 1_200L
    private const val IGNORE_DRIFT_MS = 25L
    private const val SYNC_EVERY_MS = 700L

    /** No second seek inside this, while the first is still landing. */
    private const val SEEK_COOLDOWN_MS = 4_000L

    /** How long the picture outlives its last surface: a rotation, a sheet reopened. */
    private const val RELEASE_GRACE_MS = 60_000L

    /** Bounded ranges, for the same reason as the audio — see [ChunkedDataSource]. */
    private const val CHUNK_BYTES = 1L * 1024 * 1024

    /** A googlevideo URL lives about six hours; a resolved stream is reused well inside that. */
    private const val STREAM_TTL_MS = 5 * 60 * 60 * 1000L

    private val scope = MainScope()

    private var controller: Player? = null
    private var player: ExoPlayer? = null
    private class Surface(val view: TextureView, val priority: Int)

    private val surfaces = ArrayList<Surface>()

    /** The surface in front: the highest priority, the latest of equals. */
    private fun top(): TextureView? = surfaces.lastOrNull { s -> surfaces.none { it.priority > s.priority } }?.view

    /** The video loaded (or loading) into [player]. */
    private var loadedId: String? = null
    private var loadJob: Job? = null
    private var watchdogJob: Job? = null

    /** Which load attempt is current, bumped by every [load] and [unload]. */
    private var loadGeneration = 0

    /** The [loadGeneration] whose media source is actually set on [player]. */
    private var sourceGeneration = -1

    /** Whether [player]'s callbacks right now belong to the current load. */
    private fun sourceIsCurrent(): Boolean =
        loadedId != null && sourceGeneration == loadGeneration

    /** The video the controller last wanted a picture of. */
    private var lastWantedId: String? = null

    /** Videos the first-frame watchdog has already retried, by retry count. */
    private val watchdogRetried = HashMap<String, Int>()

    /** Videos whose resolve already got its one network retry. */
    private val networkRetried = HashSet<String>()
    private var syncJob: Job? = null
    private var releaseJob: Job? = null
    private var framePollJob: Job? = null
    private var needsReload = false
    private var lastSeekAt = 0L
    private var seekStartedAt = 0L

    /** How far ahead of the audio a seek is aimed: what the last one took to land. */
    private var seekLeadMs = 250L

    /** Resolved streams by video: the stream, the height it was asked at, and when. */
    private val streams = LinkedHashMap<String, Triple<InnerTubeXResolver.VideoStream, Int, Long>>()

    /** Tracks with no picture to show on this play of them. */
    private val noPicture = HashSet<String>()

    /** Videos the age gate stopped, asked as age-restricted from the start. */
    private val ageGated = HashSet<String>()

    /** Clients whose picture googlevideo refused mid-playback, by video. */
    private val refused = HashMap<String, MutableSet<String>>()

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
                refresh()
            }
        }
        scope.launch {
            AppSettings.preferMusicOnly.drop(1).collect { refresh() }
        }
        scope.launch {
            MusicOnlyPlayback.pictureChanges.drop(1).collect { refresh() }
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
            append("\nwatchdogTimeoutMs=").append(FIRST_FRAME_TIMEOUT_MS)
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

    /** Videos stepped down after a decode/stream failure: the cap to stay at or under. */
    private val stepDown = HashMap<String, Int>()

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
            lastSeekAt = 0L
            sync()
        }
    }

    private val playerListener = object : Player.Listener {
        override fun onRenderedFirstFrame() {
            if (!sourceIsCurrent()) return
            _frameOn.value = top()
            _shownVideoId.value = loadedId
            loadedId?.let { diag(it, "first-frame", "frame rendered ${player?.videoSize?.width}x${player?.videoSize?.height}") }
            loadedId?.let { watchdogRetried.remove(it) }
            watchdogJob?.cancel()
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
            streams.remove(id)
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

    /** The app's MediaController, whose position the picture follows. */
    fun attach(controller: Player?) {
        if (this.controller === controller) return
        this.controller?.removeListener(controllerListener)
        this.controller = controller
        controller?.addListener(controllerListener)
        _playing.value = controller?.isPlaying == true
        refresh()
    }

    /** Puts the picture on [view] until the returned release is called. */
    internal fun claim(view: TextureView, priority: Int): () -> Unit {
        releaseJob?.cancel()
        surfaces.removeAll { it.view === view }
        surfaces += Surface(view, priority)
        val app = view.context.applicationContext
        MusicVideoCache.init(app)
        if (prefs == null) {
            prefs = app.getSharedPreferences("music_video", Context.MODE_PRIVATE).also { stored ->
                val held = stored.getInt(KEY_QUALITY, 0).takeIf { it > 0 }
                _quality.value = _quality.value.copy(held = held)
            }
        }
        val exo = ensurePlayer(app)
        if (top() === view) {
            if (_shownVideoId.value != loadedId) _frameOn.value = null
            exo.setVideoTextureView(view)
            repaint()
            markFrameWhenReady(view, exo)
        }
        refresh()
        return release@{
            val wasTop = top() === view
            surfaces.removeAll { it.view === view }
            if (!wasTop) return@release
            if (_frameOn.value === view) _frameOn.value = null
            val next = top()
            if (next != null) {
                exo.setVideoTextureView(next)
                repaint()
                markFrameWhenReady(next, exo)
            } else {
                exo.clearVideoTextureView(view)
                // No surface: stop decoding, keep the source for a quick return.
                exo.playWhenReady = false
                syncJob?.cancel()
                syncJob = null
                releaseJob?.cancel()
                releaseJob = scope.launch {
                    delay(RELEASE_GRACE_MS)
                    if (surfaces.isEmpty()) unload()
                }
            }
        }
    }

    /** A decoder handed a new surface mid-stream may not re-fire onRenderedFirstFrame. */
    private fun markFrameWhenReady(view: TextureView, exo: ExoPlayer) {
        val id = loadedId ?: return
        val generation = loadGeneration
        framePollJob?.cancel()
        framePollJob = scope.launch {
            repeat(60) { attempt ->
                if (attempt > 0) delay(100L)
                if (top() !== view || _frameOn.value === view) return@launch
                if (loadedId != id || generation != loadGeneration || !sourceIsCurrent()) return@launch
                if (exo.playbackState == Player.STATE_READY && exo.videoSize.width > 0) {
                    _frameOn.value = view
                    _shownVideoId.value = id
                    watchdogJob?.cancel()
                    return@launch
                }
            }
        }
    }

    private fun ensurePlayer(context: Context): ExoPlayer = player ?: ExoPlayer.Builder(
        context,
        DefaultRenderersFactory(context).setEnableDecoderFallback(true),
    )
        .setLoadControl(
            DefaultLoadControl.Builder()
                .setBufferDurationsMs(12_000, 45_000, 800, 1_200)
                .setPrioritizeTimeOverSizeThresholds(true)
                .build(),
        )
        .build()
        .apply {
            volume = 0f
            trackSelectionParameters = trackSelectionParameters.buildUpon()
                .setTrackTypeDisabled(C.TRACK_TYPE_AUDIO, true)
                .build()
            addListener(playerListener)
        }
        .also { player = it }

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

    private fun refresh(newPlay: Boolean = false) {
        val raw = rawWanted()
        if (newPlay || raw?.videoId != lastWantedId) {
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
            if (needsReload || capFor(song.videoId) != loadedCap) load(song.videoId) else startSync()
            return
        }
        load(song.videoId)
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
            // Defer reloads until a surface returns; never decode unseen.
            needsReload = true
            player?.playWhenReady = false
            syncJob?.cancel()
            syncJob = null
            if (releaseJob?.isActive != true) {
                releaseJob = scope.launch {
                    delay(RELEASE_GRACE_MS)
                    if (surfaces.isEmpty()) unload()
                }
            }
            return
        }
        needsReload = false
        unload()
        val generation = loadGeneration
        if (videoId in _unavailable.value) _unavailable.value = _unavailable.value - videoId
        loadedId = videoId
        controller?.currentMediaItem?.toSong()?.let { current ->
            AudioCache.noteVideo(
                current.copy(videoId = videoId, isVideo = true, isOfficialMusicVideo = true),
            )
        }
        val cap = capFor(videoId)
        loadedCap = cap
        triedFormats += "cap=${cap}p"
        diag(videoId, "resolving", "asking InnerTubeX for a video stream")
        startWatchdog(videoId, generation)
        loadJob = scope.launch {
            val stream = try {
                cachedStream(videoId, cap)
                    ?: resolve(videoId, cap)?.also { streams[videoId] = Triple(it, cap, System.currentTimeMillis()) }
            } catch (e: CancellationException) {
                throw e
            } catch (e: StreamResolveException) {
                if (generation != loadGeneration) return@launch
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
                loadedId = null
                if (e.reason != StreamResolveException.Reason.NETWORK) {
                    rememberNoPicture(videoId)
                } else if (networkRetried.add(videoId)) {
                    TrackLog.w(TAG, "video: resolve hit the network; retrying once", about = videoId)
                    delay(1_500L)
                    if (generation == loadGeneration && loadedId == null &&
                        surfaces.isNotEmpty() && rawWanted()?.videoId == videoId
                    ) {
                        load(videoId)
                    }
                } else {
                    _unavailable.value = _unavailable.value + videoId
                }
                return@launch
            } catch (e: Exception) {
                if (generation != loadGeneration) return@launch
                TrackLog.w(TAG, "video: couldn't resolve the picture: ${e.message}", about = videoId)
                diag(videoId, "resolve-error", "${e.javaClass.simpleName}: ${e.message}")
                loadedId = null
                _unavailable.value = _unavailable.value + videoId
                return@launch
            }
            if (generation != loadGeneration) return@launch
            if (stream == null || stream.aspect < MIN_VIDEO_ASPECT) {
                diag(videoId, "no-format", "stream=${stream != null} aspect=${stream?.aspect} height=${stream?.height}")
                rememberNoPicture(videoId)
                loadedId = null
                return@launch
            }
            val exo = player ?: return@launch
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
            val start = controller?.currentPosition?.coerceAtLeast(0L) ?: 0L
            triedFormats += "${stream.height}p ${stream.mimeType} profile=${stream.profileId}"
            diag(
                videoId, "decoding",
                "stream ${stream.height}p ${stream.mimeType} profile=${stream.profileId} " +
                    "aspect=${stream.aspect} heights=${stream.heights} start=${start}ms",
            )
            sourceGeneration = generation
            exo.setMediaSource(source, start + seekLeadMs)
            exo.playWhenReady = controller?.isPlaying == true
            exo.prepare()
            lastSeekAt = System.currentTimeMillis()
            seekStartedAt = lastSeekAt
            startSync()
        }
    }

    /** First-frame watchdog: a picture that has not landed in time is asked for once more with. */
    private fun startWatchdog(videoId: String, generation: Int) {
        watchdogJob?.cancel()
        watchdogJob = scope.launch {
            delay(FIRST_FRAME_TIMEOUT_MS)
            if (generation != loadGeneration || loadedId != videoId ||
                _shownVideoId.value == videoId
            ) {
                return@launch
            }
            if (surfaces.isEmpty()) return@launch
            diag(
                videoId, "watchdog-timeout",
                "no first frame in ${FIRST_FRAME_TIMEOUT_MS}ms; hung at stage=$loadStage " +
                    "exoState=${player?.playbackState} buffered=${player?.bufferedPosition}",
            )
            val retries = watchdogRetried[videoId] ?: 0
            val nextCap = LADDER.firstOrNull { it < loadedCap }
            if (retries < LADDER.size && nextCap != null) {
                watchdogRetried[videoId] = retries + 1
                loadedProfile?.let { refused.getOrPut(videoId) { HashSet() } += it }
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

    private fun retainLoaded() {
        if (loadedId == null) return
        player?.playWhenReady = false
        syncJob?.cancel()
        syncJob = null
        if (releaseJob?.isActive == true) return
        releaseJob?.cancel()
        releaseJob = scope.launch {
            delay(RELEASE_GRACE_MS)
            if (rawWanted() == null) unload()
        }
    }

    private fun unload() {
        releaseJob?.cancel()
        releaseJob = null
        loadGeneration++
        sourceGeneration = -1
        watchdogJob?.cancel()
        watchdogJob = null
        loadJob?.cancel()
        loadJob = null
        syncJob?.cancel()
        syncJob = null
        framePollJob?.cancel()
        framePollJob = null
        needsReload = false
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
        }
        while (streams.size > 24) streams.remove(streams.keys.first())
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
        if (!sourceIsCurrent() || exo.playbackState == Player.STATE_IDLE) return
        val speed = audio.playbackParameters.speed
        val audioPos = audio.currentPosition
        val now = System.currentTimeMillis()
        if (exo.playbackState == Player.STATE_ENDED) {
            // Repeat or seek-back after the picture ended: revive it in place.
            val videoDuration = exo.duration
            if (now - lastSeekAt > 1_000L &&
                (videoDuration <= 0L || audioPos < videoDuration - 250L)
            ) {
                seek(exo, audioPos)
                exo.prepare()
                exo.playWhenReady = audio.isPlaying
            }
            return
        }
        if (!audio.isPlaying) {
            exo.playWhenReady = false
            setSpeed(exo, speed)
            if (_shownVideoId.value == loadedId &&
                abs(exo.currentPosition - audioPos) > 40L && now - lastSeekAt > 120L
            ) seek(exo, audioPos)
            return
        }
        exo.playWhenReady = true
        if (_shownVideoId.value != loadedId) return
        if (exo.playbackState == Player.STATE_BUFFERING) return
        val drift = exo.currentPosition - audioPos
        if (abs(drift) > SEEK_DRIFT_MS) {
            if (now - lastSeekAt > SEEK_COOLDOWN_MS) seek(exo, audioPos + seekLeadMs)
            return
        }
        val nudge = if (abs(drift) > IGNORE_DRIFT_MS) (-drift / 1000f).coerceIn(-0.1f, 0.1f) else 0f
        setSpeed(exo, speed * (1f + nudge))
    }

    private fun seek(exo: ExoPlayer, positionMs: Long) {
        lastSeekAt = System.currentTimeMillis()
        seekStartedAt = lastSeekAt
        exo.seekTo(positionMs.coerceAtLeast(0L))
    }

    private fun setSpeed(exo: ExoPlayer, speed: Float) {
        if (abs(exo.playbackParameters.speed - speed) > 0.005f) {
            exo.playbackParameters = PlaybackParameters(speed)
        }
    }

    /** Narrower than this is a cover held still, not a picture worth showing. */
    private const val MIN_VIDEO_ASPECT = 1.2f

    /** How long a picture gets to land its first frame before the watchdog acts. */
    private const val FIRST_FRAME_TIMEOUT_MS = 12_000L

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
        onDispose { release?.invoke() }
    }

    val shown by MusicVideoEngine.shownVideoId.collectAsStateWithLifecycle()
    val frameOn by MusicVideoEngine.frameOn.collectAsStateWithLifecycle()
    val aspect by MusicVideoEngine.aspect.collectAsStateWithLifecycle()
    val rendered = view != null && frameOn === view && shown == videoId
    val playing by MusicVideoEngine.playing.collectAsStateWithLifecycle()

    val awake = rendered && playing && priority >= 1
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
