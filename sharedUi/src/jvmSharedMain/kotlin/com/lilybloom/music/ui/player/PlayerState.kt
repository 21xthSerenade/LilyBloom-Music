package com.lilybloom.music.ui.player

import kotlinx.coroutines.flow.first
import androidx.compose.runtime.snapshotFlow
import com.lilybloom.music.playback.PlaybackPosition
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.State
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import coil3.PlatformContext
import coil3.compose.LocalPlatformContext
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import coil3.compose.AsyncImagePainter
import coil3.memory.MemoryCache
import coil3.request.ImageRequest
import com.lilybloom.music.data.canvas.CanvasArtwork
import com.lilybloom.music.data.canvas.CanvasSource
import com.lilybloom.music.data.model.PLAYER_ART_MEMORY_CACHE_KEY_EXTRA
import com.lilybloom.music.data.model.ROW_ART_PX
import com.lilybloom.music.data.model.Song
import com.lilybloom.music.data.model.artworkAt
import kotlin.math.abs
import kotlin.math.roundToInt
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/**
 * The looping clip some releases publish alongside their cover, for [song], or
 * null — a miss is the normal answer.
 */
@Composable
internal fun rememberCanvasArtwork(song: Song): CanvasArtwork? {
    val canvasEnabled by PlayerSettings.animatedCanvas.collectAsStateWithLifecycle()
    val canvasOverCellular by PlayerSettings.canvasOverCellular.collectAsStateWithLifecycle()
    val disableSpotifyCanvas by PlayerSettings.disableSpotifyCanvas.collectAsStateWithLifecycle()
    val prioritizeSpotifyCanvas by PlayerSettings.prioritizeSpotifyCanvas.collectAsStateWithLifecycle()
    val meteredConnection by PlayerSettings.meteredConnection.collectAsStateWithLifecycle()
    // The switch turns the feature off outright; this is the narrower "not
    // over cellular" case — see [PlayerSettings.canvasOverCellular] for why a
    // clip's own loop makes that worth guarding separately from a still image.
    val canvasAllowedNow = canvasEnabled && (meteredConnection != true || canvasOverCellular)
    // Keyed on the song's identity rather than its videoId: a version switch swaps the videoId for
    // another cut of the *same* song, and a canvas is searched for by title and artist — resetting
    // here threw the clip out mid-loop.
    var canvas by remember(song.title, song.artist) { mutableStateOf<CanvasArtwork?>(null) }
    LaunchedEffect(song.videoId, song.albumName, canvasAllowedNow, prioritizeSpotifyCanvas, disableSpotifyCanvas) {
        if (!canvasAllowedNow) {
            canvas = null
            return@LaunchedEffect
        }
        // Anything already settled for this track paints immediately: a reopened player, or a
        // track coming round again in the queue.
        canvas = PlayerPlatform.host.cachedCanvas(song)
            ?: canvas?.takeIf {
                (!disableSpotifyCanvas || it.source != CanvasSource.SPOTIFY) &&
                    it.matches(song.title, song.artist, song.albumName)
            }

        // The album name is looked up separately and lands a moment after the player opens, and it
        // is the field that makes the catalogue searches match. Give it that moment: if it
        // arrives, this effect restarts and all that was spent waiting is the wait.
        if (canvas == null && song.albumName == null) delay(ALBUM_SETTLE_MS)
        // Keep what an earlier pass found if this one comes back empty, rather
        // than pulling a playing clip out from under itself.
        canvas = PlayerPlatform.host.canvasFor(song) ?: canvas
    }

    return canvas?.takeIf { canvasAllowedNow && (!disableSpotifyCanvas || it.source != CanvasSource.SPOTIFY) }
}

/** The full-size cover request, shared by the player and the AutoMix prepared cover so a prepared
 * decode is the entry the player then reads. */
internal fun playerCoverRequest(context: PlatformContext, artworkUrl: String?): ImageRequest.Builder =
    ImageRequest.Builder(context).data(artworkUrl).size(ART_PX)
        .memoryCacheKeyExtra(PLAYER_ART_MEMORY_CACHE_KEY_EXTRA, ART_PX.toString())

/** The player's cover: the one request every surface draws it from, whether it has loaded, and the
 * bounded retries after a failure. */
@Stable
internal class PlayerArtwork(
    val url: String?,
    private val context: PlatformContext,
    /** The last track's cover, drawn in this one's place until it loads — see [lastCover]. */
    private val holdOver: MemoryCache.Key? = null,
) {
    /** Whether the cover is on screen. Keyed on the artwork rather than on the track, because that
     * is what it actually describes and because only Coil can set it back to true. */
    var loaded by mutableStateOf(false)
        private set

    /** Which go at this cover we are on, and the reason there is more than one. */
    var attempt by mutableIntStateOf(0)
        private set

    /** Latched on an error, and only upwards — cleared by the retry itself. */
    internal var failed by mutableStateOf(false)

    /** The hold-over has been let go of: this cover failed for good, so the previous track's
     * picture no longer stands in its place. */
    private var holdOverDropped by mutableStateOf(false)

    /** This cover's memory-cache entry, once it has been drawn. */
    private var shown: MemoryCache.Key? = null
    private var decodedCover: DecodedAutoMixCover? = null
    private var decodedDuringMix: Long? = null

    fun decodedCoverBefore(generation: Long): DecodedAutoMixCover? =
        decodedCover?.takeIf { decodedDuringMix != generation }

    fun noteDisplayedCover(cover: DecodedAutoMixCover) {
        shown = cover.cacheKey
    }

    /** What the next cover should stand on while it loads: this one, or, if it never got as far as
     * the screen — a track skipped straight past — the one it was standing on itself. */
    val lastCover: MemoryCache.Key? get() = shown ?: holdOver?.takeUnless { holdOverDropped }

    /** The one request for this cover, built once. Built once rather than inline at the sleeve,
     * because Coil compares models to decide whether to start a new load, and two separately built
     * requests are never equal — `ImageRequest` has no `equals`. */
    val request: ImageRequest by derivedStateOf {
        val attempt = attempt
        playerCoverRequest(context, url)
            // Not part of the cache key, so the AutoMix prepared cover still shares it.
            .placeholderMemoryCacheKey(
                holdOver?.takeUnless { holdOverDropped }
                    ?: url?.artworkAt(ROW_ART_PX)?.let { MemoryCache.Key(it) },
            )
            // What makes a retry a new request as far as Coil's model comparison
            // is concerned. Only from the second go onwards, so the ordinary
            // request keeps the memory-cache identity of the AutoMix prepared cover
            // and of a same-size widget request. The disk key is unaffected either way.
            .apply { if (attempt > 0) memoryCacheKeyExtra("attempt", attempt.toString()) }
            .build()
    }

    /** Fed from each painter drawing [request]. */
    fun onState(state: AsyncImagePainter.State) {
        loaded = state is AsyncImagePainter.State.Success
        // Only the failure is latched, and only upwards: the retry that clears
        // it is [failed]'s own effect, and clearing it from a Loading state here
        // would cancel that effect's wait every time the painter passed back
        // through Loading.
        if (state is AsyncImagePainter.State.Success) {
            failed = false
            shown = state.result.memoryCacheKey
            decodedCover = state.result.decodedAutoMixCover()
            decodedDuringMix = PlayerPlatform.host.autoMixVisualState?.value?.takeIf { it.mixActive }?.generation
        }
        if (state is AsyncImagePainter.State.Error) {
            failed = true
            // Only once the retries are spent: while another go is coming
            // the hold-over is still doing its job, and dropping it early
            // would also rebuild the request and reload at once, ahead of
            // the retry's own spacing.
            if (attempt >= ART_RETRIES) onLoadFailed()
        }
    }

    /** This cover is not coming: stop standing the previous track's in its place. */
    internal fun onLoadFailed() {
        holdOverDropped = true
    }

    internal fun retry() {
        failed = false
        attempt++
    }
}

@Composable
internal fun rememberPlayerArtwork(remoteArt: String?, trackKey: Any? = null): PlayerArtwork {
    val context = LocalPlatformContext.current
    val artUrl = remoteArt?.artworkAt(ART_PX)
    val last = remember { arrayOfNulls<PlayerArtwork>(1) }
    val art = remember(artUrl) {
        PlayerArtwork(artUrl, context, last[0]?.lastCover).also { last[0] = it }
    }
    // The artwork state is keyed on the cover, so two tracks sharing one
    // share the state too — including a spent failure, which would leave
    // the second track standing on a dead request until the player
    // remounted. A new track is owed a fresh go at the same cover.
    LaunchedEffect(trackKey) {
        if (art.failed && art.attempt >= ART_RETRIES) art.retry()
    }
    LaunchedEffect(artUrl, art.failed) {
        // A track with no artwork at all fails immediately and would fail
        // identically three more times: there is no request to make, so there is
        // nothing a second go could do differently.
        if (artUrl == null || !art.failed || art.attempt >= ART_RETRIES) return@LaunchedEffect
        delay(ART_RETRY_DELAY_MS)
        art.retry()
    }
    return art
}

/**
 * The seek bar's own state: a drag in progress, and where the handle was
 * dropped until the player's position catches up with it.
 */
@Stable
internal class PlayerScrub {
    var scrubbing by mutableStateOf(false)
        private set
    var value by mutableFloatStateOf(0f)
        private set

    /** After releasing the scrubber the player needs to buffer before it reports the new position.
     * Kept showing where the user dropped it so the handle doesn't snap back and then jump forward
     * once loading finishes. */
    internal var pendingSeek by mutableStateOf<Float?>(null)

    /** Where the handle is drawn. */
    fun shown(positionMs: Long, durationMs: Long): Float {
        val fraction = if (durationMs > 0) positionMs.toFloat() / durationMs else 0f
        return when {
            scrubbing -> value
            pendingSeek != null -> pendingSeek!!
            else -> fraction.coerceIn(0f, 1f)
        }
    }

    fun drag(to: Float) {
        scrubbing = true
        value = to
    }

    fun release(seekTo: (Float) -> Unit) {
        pendingSeek = value
        seekTo(value)
        scrubbing = false
    }
}

@Composable
internal fun rememberPlayerScrub(trackId: String, position: PlaybackPosition, durationMs: Long): PlayerScrub {
    val scrub = remember { PlayerScrub() }
    var pendingSeek by scrub::pendingSeek

    // Released as soon as the player's own position agrees with where the handle was dropped — and
    // unconditionally a few seconds later whether it agrees or not.
    LaunchedEffect(durationMs, pendingSeek) {
        val target = pendingSeek ?: return@LaunchedEffect
        if (durationMs <= 0) return@LaunchedEffect
        snapshotFlow { position.positionMs }.first { positionMs ->
            abs(positionMs - (target * durationMs).toLong()) < SEEK_SETTLE_TOLERANCE_MS
        }
        pendingSeek = null
    }
    LaunchedEffect(pendingSeek) {
        if (pendingSeek == null) return@LaunchedEffect
        delay(SEEK_SETTLE_TIMEOUT_MS)
        pendingSeek = null
    }
    LaunchedEffect(trackId) { pendingSeek = null }

    return scrub
}

/**
 * The volume bar's state: the system output level, tweened to whatever the
 * system reports, and followed exactly under a finger.
 */
@Stable
internal class PlayerVolume(
    private val system: SystemVolume,
    private val scope: CoroutineScope,
) {
    /**
     * Animatable rather than plain state: a hardware volume step is a jump of
     * 1/15th of the bar, which reads as a stutter unless it's tweened.
     */
    val level = Animatable(system.level.value)
    var dragging by mutableStateOf(false)
        private set

    fun drag(to: Float) {
        dragging = true
        // Follow the finger exactly; only external changes tween.
        scope.launch { level.snapTo(to) }
        system.set(to)
    }

    fun release() {
        dragging = false
    }
}

@Composable
internal fun rememberPlayerVolume(): PlayerVolume {
    val system = PlayerPlatform.host.volume
    val scope = rememberCoroutineScope()
    val volume = remember(system) { PlayerVolume(system, scope) }
    // Hardware volume keys and the system panel change the level behind our
    // back; the host follows them, and so does the bar.
    val systemVolume by system.level.collectAsStateWithLifecycle()

    // Glide to the level the system reports, but never fight the finger — a
    // drag writes the level, which calls straight back through here.
    LaunchedEffect(systemVolume) {
        if (!volume.dragging) {
            volume.level.animateTo(systemVolume, tween(durationMillis = 220, easing = FastOutSlowInEasing))
        }
    }

    return volume
}

