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

/**
 * A music video's picture, the way the web player's videoDeck plays one: a
 * second ExoPlayer, video only and silent, held to the main player's clock.
 *
 * The audio is untouched — it stays in [com.lilybloom.music.playback.PlaybackService]
 * with everything that runs on it (the cache, the EQ, crossfade, Listen
 * Together) — and stays the clock. The picture follows it: its rate nudged a
 * few percent for small drift, a seek for a large one. It streams only while a
 * surface wants it, so a music video playing with the screen off or the player
 * shut costs no more data than the song.
 *
 * Surfaces take turns holding the one decoder, the last one mounted in front —
 * the full player over the mini player, the landscape player over either — as
 * only one of them is ever on screen at a time.
 */
@OptIn(UnstableApi::class)
object MusicVideoEngine {

    private const val TAG = "MusicVideo"

    /** Past this the picture jumps to the audio; under it, its rate is nudged. */
    private const val SEEK_DRIFT_MS = 450L
    private const val IGNORE_DRIFT_MS = 25L
    private const val SYNC_EVERY_MS = 250L

    /** No second seek inside this, while the first is still landing. */
    private const val SEEK_COOLDOWN_MS = 1_500L

    /** How long the picture outlives its last surface: a rotation, a sheet reopened. */
    private const val RELEASE_GRACE_MS = 4_000L

    /** Bounded ranges, for the same reason as the audio — see [ChunkedDataSource]. */
    private const val CHUNK_BYTES = 1L * 1024 * 1024

    /** A googlevideo URL lives about six hours; a resolved stream is reused well inside that. */
    private const val STREAM_TTL_MS = 60 * 60 * 1000L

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

    /**
     * Which load attempt is current, bumped by every [load] and [unload].
     * Async work captures it and stands down when it moves: a resolve or a
     * watchdog belonging to the previous track — or to an earlier attempt at
     * this same video, at another cap — must not write its verdict, its
     * stream or its failure onto the track that replaced it.
     */
    private var loadGeneration = 0

    /**
     * The [loadGeneration] whose media source is actually set on [player],
     * or -1 while the current load is still resolving. The player's listener
     * callbacks carry no identity of their own, so without this an error or
     * a first frame left over from the previous track's source, delivered
     * after [loadedId] already names the next video, was read as that
     * video's own: it stepped the new video down, or gave up on it outright
     * and left it on its vinyl sleeve.
     */
    private var sourceGeneration = -1

    /** Whether [player]'s callbacks right now belong to the current load. */
    private fun sourceIsCurrent(): Boolean =
        loadedId != null && sourceGeneration == loadGeneration

    /**
     * The video the controller last wanted a picture of, so a change of
     * track is told apart from the same track asking again (a surface
     * claimed, the player expanded). A new play of a video is owed a fresh
     * ask; see [forgetVerdict].
     */
    private var lastWantedId: String? = null

    /** Videos the first-frame watchdog has already retried, by retry count. */
    private val watchdogRetried = HashMap<String, Int>()

    /** Videos whose resolve already got its one network retry. */
    private val networkRetried = HashSet<String>()
    private var syncJob: Job? = null
    private var releaseJob: Job? = null
    private var lastSeekAt = 0L
    private var seekStartedAt = 0L

    /** How far ahead of the audio a seek is aimed: what the last one took to land. */
    private var seekLeadMs = 250L

    /** Resolved streams by video: the stream, the height it was asked at, and when. */
    private val streams = LinkedHashMap<String, Triple<InnerTubeXResolver.VideoStream, Int, Long>>()

    /**
     * Tracks with no picture to show on this play of them, so the player
     * settles on the artwork instead of asking again and again. The verdict
     * belongs to the play, not to the video: a later play of the same video
     * asks afresh (see [forgetVerdict]), as does a session change, which can
     * open an age gate.
     */
    private val noPicture = HashSet<String>()

    /** Videos the age gate stopped, asked as age-restricted from the start. */
    private val ageGated = HashSet<String>()

    /** Clients whose picture googlevideo refused mid-playback, by video. */
    private val refused = HashMap<String, MutableSet<String>>()

    /** The client that minted the loaded picture, for [refused]. */
    private var loadedProfile: String? = null

    init {
        // Signing in is what opens an age gate, so every "no picture" verdict
        // and every URL minted for the old session is owed a fresh ask.
        scope.launch {
            InnerTubeXResolver.sessionGeneration.drop(1).collect {
                noPicture.clear()
                watchdogRetried.clear()
                networkRetried.clear()
                _unavailable.value = emptySet()
                streams.clear()
                refused.clear()
                refresh()
            }
        }
        scope.launch {
            AppSettings.preferMusicOnly.drop(1).collect { refresh() }
        }
        scope.launch {
            // A held video that found no audio version settles as itself
            // without a media item change, so its picture is asked for here.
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

    /**
     * Full failure log for a screenshot/copy verdict: app version, video,
     * stage, error, formats/clients tried, watchdog, decoder/surface state
     * and both video toggles. Never stream URLs, headers, tokens or cookies.
     */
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
        // A transition is a new play of whatever landed — the next video, a
        // repeat of this one, a version swap — so its picture is asked for
        // afresh rather than inheriting an earlier play's fallback verdict.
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
            // A seek on the audio: follow it at once rather than on the next tick.
            lastSeekAt = 0L
            sync()
        }
    }

    private val playerListener = object : Player.Listener {
        // Every callback here is gated on [sourceIsCurrent]: none of them
        // names the video it belongs to, and one left over from the previous
        // track's source must not mark the next video shown, cancel its
        // watchdog, lend it the old picture's shape, or fail it.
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
            // An error from the previous track's source, delivered while the
            // next video is still resolving, is not the next video failing:
            // stepping it down or giving up on it here is what left a fresh
            // music video sitting on its artwork.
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
            // googlevideo turned this client's URL away: the next client in
            // InnerTubeX's catalog gets a turn, as the audio's probe does.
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
            // Above 1080p YouTube serves VP9 and AV1, which not every phone
            // decodes, and a modest phone can fail a 1080p picture outright
            // while the audio plays on. Walk down the ladder (1080, 720,
            // 480) before giving up, rather than one try at the top height.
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

    /**
     * No picture for [id] on this play: remember it and tell the player to
     * show artwork instead of the video.
     */
    private fun rememberNoPicture(id: String) {
        noPicture += id
        _unavailable.value = _unavailable.value + id
    }

    /**
     * [id] is owed a fresh ask: its fallback verdict and the retry budgets
     * spent reaching it belong to an earlier play. What was learned about
     * the video itself — a cap it could not decode, a client googlevideo
     * refused, an age gate — is kept, as it only helps the new ask.
     */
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

    /** The app's MediaController, whose position the picture follows. Main thread. */
    fun attach(controller: Player?) {
        if (this.controller === controller) return
        this.controller?.removeListener(controllerListener)
        this.controller = controller
        controller?.addListener(controllerListener)
        _playing.value = controller?.isPlaying == true
        refresh()
    }

    /**
     * Puts the picture on [view] until the returned release is called, unless
     * a surface of higher [priority] holds it — the full player's outranks the
     * mini player's, whichever was mounted last. Main thread.
     */
    internal fun claim(view: TextureView, priority: Int): () -> Unit {
        releaseJob?.cancel()
        surfaces.removeAll { it.view === view }
        surfaces += Surface(view, priority)
        val app = view.context.applicationContext
        if (prefs == null) {
            prefs = app.getSharedPreferences("music_video", Context.MODE_PRIVATE).also { stored ->
                val held = stored.getInt(KEY_QUALITY, 0).takeIf { it > 0 }
                _quality.value = _quality.value.copy(held = held)
            }
        }
        val exo = ensurePlayer(app)
        if (top() === view) {
            _frameOn.value = null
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
                releaseJob = scope.launch {
                    delay(RELEASE_GRACE_MS)
                    if (surfaces.isEmpty()) unload()
                }
            }
        }
    }

    /**
     * A decoder handed a new surface mid-stream may not re-fire
     * onRenderedFirstFrame; without this the new surface stays alpha 0
     * behind the loading backdrop while frames land on it. Poll briefly
     * (buffering at hand-off is normal, so one 900ms guess missed it) and
     * mark the frame once the player is plainly ready with a sized video.
     */
    private fun markFrameWhenReady(view: TextureView, exo: ExoPlayer) {
        // The load this hand-off belongs to. If the track moves on while
        // polling, the ready decoder is the old video's, and marking the new
        // one shown here would cancel its watchdog before its own first
        // frame had a chance to land.
        val id = loadedId ?: return
        val generation = loadGeneration
        scope.launch {
            repeat(20) {
                delay(300L)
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
        // Decoder fallback: a hardware VP9 decoder that fails to initialise
        // on a modest phone otherwise leaves a black fetching box while the
        // audio plays; falling back to software at 720p lands a frame.
        DefaultRenderersFactory(context).setEnableDecoderFallback(true),
    )
        // Small buffers: this is a silent picture following the audio clock,
        // not a standalone video. The default 50s buffer target keeps it
        // fetching long before the first frame is allowed out.
        .setLoadControl(
            DefaultLoadControl.Builder()
                .setBufferDurationsMs(5_000, 15_000, 1_000, 2_000)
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

    /**
     * The track the picture should be of, before this play's verdict: the
     * controller's, when it is a music video showing its picture.
     */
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
            // A different video than the one last wanted, or a new play of
            // the same one: neither inherits the fallback verdict an earlier
            // play reached, so moving from one music video to the next asks
            // for the next one's picture instead of standing on artwork.
            // Within one play the verdict stands, so a pictureless video is
            // not asked for over and over.
            lastWantedId = raw?.videoId
            raw?.let { forgetVerdict(it.videoId) }
        }
        val song = if (surfaces.isEmpty()) null else wanted(raw)
        if (song == null) {
            // The picture is kept through the grace period after its last
            // surface goes; a track change to one with none drops it now.
            if (surfaces.isNotEmpty() || raw?.videoId != loadedId) unload()
            return
        }
        if (song.videoId == loadedId) {
            // Mini player caps at 144p; expanding to the full player
            // reloads at the full cap, minimising drops back down.
            if (capFor(song.videoId) != loadedCap) load(song.videoId) else startSync()
            return
        }
        load(song.videoId)
    }

    /**
     * Holds the picture at [height] from now on, or lets it choose with null —
     * the web player's quality box. The playing video reloads at once, at the
     * moment the audio is at.
     */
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
        // Only the mini player (priority 0) is showing: 144p is plenty
        // for a thumbnail-sized picture and decodes on any phone.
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

    /**
     * [videoId]'s picture, asked plainly and then — when that found nothing —
     * as age-restricted, which InnerTubeX needs told: see
     * [InnerTubeXResolver.extractVideo]. A video that needed it is asked that
     * way from the start next time.
     */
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
        unload()
        // This attempt's identity: everything async below stands down if a
        // later load or unload moves the generation on, even when the later
        // load is this same video at another cap.
        val generation = loadGeneration
        if (videoId in _unavailable.value) _unavailable.value = _unavailable.value - videoId
        loadedId = videoId
        val cap = capFor(videoId)
        loadedCap = cap
        triedFormats += "cap=${cap}p"
        diag(videoId, "resolving", "asking InnerTubeX for a video stream")
        // The watchdog covers resolve as well as decode: a resolve that
        // hangs otherwise left the player fetching forever, with no
        // fallback, while the audio played on.
        startWatchdog(videoId, generation)
        loadJob = scope.launch {
            val stream = try {
                cachedStream(videoId, cap)
                    ?: resolve(videoId, cap)?.also { streams[videoId] = Triple(it, cap, System.currentTimeMillis()) }
            } catch (e: CancellationException) {
                throw e
            } catch (e: StreamResolveException) {
                // A resolve that outlived its track writes nothing onto the
                // one that replaced it: no verdict, no diagnostics.
                if (generation != loadGeneration) return@launch
                TrackLog.w(TAG, "video: no picture (${e.reason}): ${e.message}", about = videoId)
                // InnerTubeX's message is generic; what each client was told
                // is only in its diagnostics, and it is what says why.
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
                // Settled for this play: the age gate by a sign-in (which
                // clears [noPicture]), the rest by the next play of the
                // video. A network failure is asked again on the next
                // surface or track change.
                if (e.reason != StreamResolveException.Reason.NETWORK) {
                    rememberNoPicture(videoId)
                } else if (networkRetried.add(videoId)) {
                    // A transient network failure is not a pictureless
                    // video: ask once more before falling back to artwork —
                    // but only if this video is still the one playing, never
                    // resurrecting the previous track over the current one.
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
                // Not remembered as pictureless: the next surface or track
                // change asks again.
                TrackLog.w(TAG, "video: couldn't resolve the picture: ${e.message}", about = videoId)
                diag(videoId, "resolve-error", "${e.javaClass.simpleName}: ${e.message}")
                loadedId = null
                _unavailable.value = _unavailable.value + videoId
                return@launch
            }
            if (generation != loadGeneration) return@launch
            // A catalogue track's "video" is its cover held still; nothing to show.
            if (stream == null || stream.aspect < MIN_VIDEO_ASPECT) {
                diag(videoId, "no-format", "stream=${stream != null} aspect=${stream?.aspect} height=${stream?.height}")
                rememberNoPicture(videoId)
                loadedId = null
                return@launch
            }
            val exo = player ?: return@launch
            val upstream = OkHttpDataSource.Factory(Http.client)
                .setDefaultRequestProperties(stream.headers)
            val mediaItem = MediaItem.Builder().setUri(stream.url)
                .apply { if (stream.mimeType.isNotBlank()) setMimeType(stream.mimeType) }
                .build()
            // The HLS fallback ask can hand back a manifest instead of a
            // progressive file; each shape needs its own source factory.
            val source: MediaSource = when {
                stream.mimeType.contains("mpegurl", ignoreCase = true) ||
                    stream.url.contains(".m3u8") ->
                    HlsMediaSource.Factory(upstream).createMediaSource(mediaItem)
                stream.mimeType.contains("dash", ignoreCase = true) ||
                    stream.url.contains(".mpd") ->
                    DashMediaSource.Factory(upstream).createMediaSource(mediaItem)
                else -> ProgressiveMediaSource.Factory(
                    ChunkedDataSource.Factory(upstream, CHUNK_BYTES),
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
            // From here the player's callbacks are this load's own; before
            // it they belonged to whatever source was there last.
            sourceGeneration = generation
            exo.setMediaSource(source, start + seekLeadMs)
            exo.playWhenReady = controller?.isPlaying == true
            exo.prepare()
            lastSeekAt = System.currentTimeMillis()
            seekStartedAt = lastSeekAt
            startSync()
        }
    }

    /**
     * First-frame watchdog: a picture that has not landed in time is asked
     * for once more with a fresh stream (a refused or stale URL is the
     * usual cause), then given up on so the artwork comes back instead of
     * a black loading box for the whole song.
     */
    private fun startWatchdog(videoId: String, generation: Int) {
        watchdogJob?.cancel()
        watchdogJob = scope.launch {
            delay(FIRST_FRAME_TIMEOUT_MS)
            // Only the load that armed it: a watchdog left over from the
            // previous track, or from an earlier attempt at this video,
            // must not step down or give up on the attempt now running.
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

    private fun unload() {
        // Whatever was loading or playing is no longer current: its resolve,
        // its watchdog and its player's callbacks all stand down from here,
        // so none of them can land on the next track.
        loadGeneration++
        sourceGeneration = -1
        watchdogJob?.cancel()
        watchdogJob = null
        loadJob?.cancel()
        loadJob = null
        syncJob?.cancel()
        syncJob = null
        loadedId = null
        loadedProfile = null
        loadedCap = 0
        _shownVideoId.value = null
        _frameOn.value = null
        // The next video lays out at the plain 16:9 until its own stream
        // says otherwise, not at the shape of the one before it.
        _aspect.value = 16f / 9f
        _quality.value = _quality.value.copy(heights = emptyList(), activeHeight = null)
        player?.let {
            it.stop()
            it.clearMediaItems()
        }
        while (streams.size > 8) streams.remove(streams.keys.first())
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
        if (!sourceIsCurrent() || exo.playbackState == Player.STATE_IDLE || exo.playbackState == Player.STATE_ENDED) return
        val speed = audio.playbackParameters.speed
        val audioPos = audio.currentPosition
        val now = System.currentTimeMillis()
        if (!audio.isPlaying) {
            exo.playWhenReady = false
            setSpeed(exo, speed)
            // Paused: the exact frame, so a scrub shows where it lands.
            // Not before the first frame, for the same flush reason below.
            if (_shownVideoId.value == loadedId &&
                abs(exo.currentPosition - audioPos) > 40L && now - lastSeekAt > 120L
            ) seek(exo, audioPos)
            return
        }
        exo.playWhenReady = true
        // Before the first frame lands, never seek: each seek flushes the
        // decoder, and on a slow phone the 1.5s cooldown re-seeked before
        // any frame could render, so the picture stayed black until the
        // watchdog gave up. The load already starts at the audio's
        // position; drift correction begins once a frame is on screen.
        if (_shownVideoId.value != loadedId) return
        if (exo.playbackState == Player.STATE_BUFFERING) return
        val drift = exo.currentPosition - audioPos
        if (abs(drift) > SEEK_DRIFT_MS) {
            if (now - lastSeekAt > SEEK_COOLDOWN_MS) seek(exo, audioPos + seekLeadMs)
            return
        }
        // Catch up (or wait) over about a second, rather than jumping.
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
    private const val FIRST_FRAME_TIMEOUT_MS = 20_000L

    /** Heights to walk down when a picture will not decode or land. */
    private val LADDER = listOf(720, 480)

    /** Where Auto opens, as on the web player: the top of YouTube's H.264 ladder. */
    // 720p by default: 1080p VP9 software-decodes too slowly on modest
    // phones to land a first frame; the quality picker can still raise it.
    private const val AUTO_HEIGHT = 720
    private const val MINI_HEIGHT = 144
    private const val METERED_HEIGHT = 480
    private const val KEY_QUALITY = "quality"

    /** The same as the audio's: googlevideo's ways of refusing a URL. */
    private val REFUSAL_CODES = setOf(403, 404, 410)

    /** How many refused clients a picture is worth before it's given up — the audio's three. */
    private const val MAX_REFUSED_CLIENTS = 3

    /**
     * What the plain ask fails with when the age gate is why: InnerTubeX names
     * the gate only when no client answered at all, and otherwise reports the
     * clients that answered without a picture as no playable stream.
     */
    private val ESCALATED_REASONS = setOf(
        StreamResolveException.Reason.AGE_RESTRICTED,
        StreamResolveException.Reason.NO_PLAYABLE_STREAM,
    )
}

/**
 * Where the playing music video shows: [videoId]'s picture, fitted into or
 * cropped to these bounds. Shows nothing until a frame of that video has
 * landed here, so a caller keeps its still artwork underneath and the picture
 * fades in over it. Holds the picture only while the app is on screen.
 */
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

    // A video being watched keeps the screen awake, as any video player does —
    // only while it plays, and only on the surface its frames are reaching.
    val awake = rendered && playing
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
                    // Blend rather than punch a hole: the still art stays
                    // visible underneath for the length of the fade.
                    isOpaque = false
                    this.alpha = 0f
                    view = this
                }
            },
            update = { it.alpha = alpha },
            onRelease = { if (view === it) view = null },
            // The picture at its own shape: letterboxed into the bounds, or
            // overflowing them and cropped by the clip above.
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
