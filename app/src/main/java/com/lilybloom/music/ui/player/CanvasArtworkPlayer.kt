@file:JvmName("AndroidCanvasArtworkPlayer")

package com.lilybloom.music.ui.player

import android.graphics.Paint
import android.graphics.SurfaceTexture
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.view.TextureView
import android.view.ViewGroup
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.tween
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.runtime.withFrameMillis
import androidx.compose.ui.Modifier
import androidx.compose.ui.MotionDurationScale
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.viewinterop.AndroidView
import androidx.media3.common.MediaItem
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.common.VideoSize
import androidx.media3.common.util.UnstableApi
import com.lilybloom.music.ui.rememberIsForeground
import com.lilybloom.music.data.canvas.CanvasArtwork
import com.lilybloom.music.data.settings.AppSettings
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.withTimeoutOrNull

internal const val TAG = "CanvasArtworkPlayer"

/** How long a clip gets to paint itself onto a surface it was just handed back before the. */
private const val REPAINT_TIMEOUT_MS = 700L

/** How long after a clip leaves the screen its player is released — see its onDispose. */
private const val DEFERRED_RELEASE_MS = 1_000L

internal val mainHandler = Handler(Looper.getMainLooper())

/** Whether and when a clip plays on — see the playback gate and [onResumed]. */
private class ResumeGate {
    /** Whether the last pause was for a transition; starts true for the player opening. */
    var heldForTransition = true

    /** Whether the frame on screen is one a caller holds a still of. */
    var holdingStill = false
}

/** What a clip's player needs to leave the screen without blocking it. */
internal class Teardown {
    var disposed = false

    /** A surface taken away while the player was closing or collapsing. */
    var orphan: SurfaceTexture? = null

    fun releaseOrphan() {
        orphan?.release()
        orphan = null
    }
}

/** The looping video that plays over a track's cover art. */
@OptIn(UnstableApi::class)
@Composable
internal fun AndroidCanvasArtworkPlayer(
    canvas: CanvasArtwork,
    isPlaying: Boolean,
    modifier: Modifier = Modifier,
    contentMode: CanvasContentMode = CanvasContentMode.CROP,
    /** Align a contained portrait clip to the top; other callers retain centered FIT. */
    alignPortraitTop: Boolean = false,
    /** The decoded video's display aspect, or zero until Media3 knows it. */
    onAspectRatioChanged: (Float) -> Unit = {},
    /** The full player bounds required before a portrait hero may reveal its first frame. */
    portraitRevealBounds: IntSize = IntSize.Zero,
    /** Fades a full-player portrait clip away as the existing sleeve collapses. */
    presentationAlpha: () -> Float = { 1f },
    organicReveal: CanvasOrganicReveal? = null,
    /** Fires once the clip has an actual frame on screen, and again if it drops back to none. */
    onRenderedChanged: (Boolean) -> Unit = {},
    /** A single frame off the playing clip, for callers that want to re-tint around it. */
    onFrameCaptured: (ImageBitmap) -> Unit = {},
    /** Keep calling [onFrameCaptured] every so many milliseconds instead of only once. */
    refreshFrameEveryMs: Long? = null,
    /** The longest edge of the bitmap [onFrameCaptured] is handed. */
    frameCapturePx: Int = FRAME_CAPTURE_PX,
    /** How much of whatever is behind the clip it is currently hiding. */
    onCoverChanged: (Float) -> Unit = {},
    /** Share of the clip's height, measured up from its bottom edge. */
    bottomFade: Float = 0f,
    /** Optional end of the fade in view pixels; defaults to the view's bottom edge. */
    bottomFadeEndPx: Float? = null,
    /** Halts decoding for the length of a caller-driven transition. */
    pausedForTransition: Boolean = false,
    /** See [CanvasArtworkPlayer]'s parameter of the same name. */
    resumeDelayMs: Long = 0L,
    startPositionMs: Long = 0L,
    revealInstantly: Boolean = false,
    captureStill: Boolean = false,
    onStillCaptured: (ImageBitmap?, Long) -> Unit = { _, _ -> },
    onResumed: () -> Unit = {},
    nowPlaying: Boolean = false,
) {
    val context = LocalContext.current

    var url by remember(canvas) { mutableStateOf(canvas.url) }
    var rendered by remember(canvas) { mutableStateOf(false) }
    var clipAspect by remember(canvas) { mutableFloatStateOf(0f) }
    var bounds by remember { mutableStateOf(IntSize.Zero) }
    var textureView by remember(canvas) { mutableStateOf<TextureView?>(null) }
    var lastMediaTimestamp by remember { mutableLongStateOf(0L) }
    var pendingTextureFrame by remember { mutableStateOf<SurfaceTexture?>(null) }
    var frameTick by remember(canvas) { mutableIntStateOf(0) }
    var surfaceGeneration by remember(canvas) { mutableIntStateOf(0) }
    val currentContentMode by rememberUpdatedState(contentMode)
    val currentAlignPortraitTop by rememberUpdatedState(alignPortraitTop)
    val currentPortraitRevealBounds by rememberUpdatedState(portraitRevealBounds)
    val currentPresentationAlpha by rememberUpdatedState(presentationAlpha)
    val currentPausedForTransition by rememberUpdatedState(pausedForTransition)
    val reportAspect by rememberUpdatedState(onAspectRatioChanged)
    val currentStartPositionMs by rememberUpdatedState(startPositionMs)
    val currentResumeDelayMs by rememberUpdatedState(resumeDelayMs)
    val reportResumed by rememberUpdatedState(onResumed)
    val teardown = remember { Teardown() }
    val gate = remember { ResumeGate() }

    val owned = if (nowPlaying) rememberNowPlayingDecoder(context, teardown) else null
    val player = if (nowPlaying) owned?.player ?: return else remember { newCanvasDecoder(context) }

    fun confirmTextureFrame(surface: SurfaceTexture): Boolean {
        if (owned?.closed == true) return false
        val view = textureView ?: return false
        if (nowPlaying && (surface !== view.surfaceTexture || surface.timestamp == lastMediaTimestamp ||
                player.playerError != null || clipAspect <= 0f)
        ) return false
        if (gate.holdingStill && player.playWhenReady) {
            gate.holdingStill = false
            reportResumed()
        }
        if (rendered) return true
        val transformed = view.applyContentTransform(clipAspect, currentContentMode, currentAlignPortraitTop)
        val portrait = currentContentMode == CanvasContentMode.FIT_PORTRAIT && clipAspect > 0f && clipAspect < 1f
        val expected = currentPortraitRevealBounds
        val layoutReady = !portrait ||
            (expected != IntSize.Zero && view.width == expected.width && view.height == expected.height)
        if (!layoutReady || (currentContentMode != CanvasContentMode.CROP && !transformed)) return false
        rendered = true
        frameTick++
        return true
    }

    LaunchedEffect(pendingTextureFrame, url) {
        val surface = pendingTextureFrame ?: return@LaunchedEffect
        withTimeoutOrNull(REPAINT_TIMEOUT_MS) {
            do {
                withFrameMillis { }
            } while (textureView?.surfaceTexture === surface && !confirmTextureFrame(surface))
        }
        pendingTextureFrame = null
    }

    DisposableEffect(player) {
        val listener = object : Player.Listener {
            override fun onVideoSizeChanged(videoSize: VideoSize) {
                val width = videoSize.width * videoSize.pixelWidthHeightRatio
                val aspect = if (width.isFinite() && width > 0f && videoSize.height > 0) {
                    width / videoSize.height
                } else 0f
                if (aspect != clipAspect) rendered = false
                clipAspect = aspect
                reportAspect(aspect)
                textureView?.applyContentTransform(clipAspect, currentContentMode, currentAlignPortraitTop)
            }

            override fun onPlayerError(error: PlaybackException) {
                val alternate = canvas.fallbackUrl
                if (nowPlaying) {
                    pendingTextureFrame = null
                    lastMediaTimestamp = textureView?.surfaceTexture?.timestamp ?: 0L
                }
                rendered = false
                if (alternate != null && alternate != url) {
                    url = alternate
                }
            }
        }
        player.addListener(listener)
        onDispose {
            if (owned?.closed != true) player.removeListener(listener)
            teardown.disposed = true
            if (!nowPlaying) {
                player.stop()
                mainHandler.postDelayed(
                    {
                        player.release()
                        teardown.releaseOrphan()
                    },
                    DEFERRED_RELEASE_MS,
                )
            }
        }
    }

    LaunchedEffect(url) {
        if (nowPlaying) lastMediaTimestamp = textureView?.surfaceTexture?.timestamp ?: 0L
        rendered = false
        clipAspect = 0f
        reportAspect(0f)
        val item = MediaItem.Builder().setUri(url)
        mimeTypeOf(url)?.let { item.setMimeType(it) }
        val startAt = currentStartPositionMs
        gate.holdingStill = startAt > 0L
        if (nowPlaying) {
            runCatching {
                player.setMediaItem(item.build(), startAt)
                player.prepare()
            }.onFailure { rendered = false }
        } else {
            player.setMediaItem(item.build(), startAt)
            player.prepare()
        }
    }

    val foreground = rememberIsForeground()
    LaunchedEffect(foreground, pausedForTransition) {
        val play = foreground && !pausedForTransition
        val afterTransition = gate.heldForTransition
        gate.heldForTransition = pausedForTransition
        if (play && afterTransition && currentResumeDelayMs > 0L) delay(currentResumeDelayMs)
        player.playWhenReady = play
    }

    val reportStill by rememberUpdatedState(onStillCaptured)
    LaunchedEffect(captureStill) {
        if (!captureStill) return@LaunchedEffect
        withFrameMillis { }
        withFrameMillis { }
        val view = textureView
        if (!rendered || view == null) return@LaunchedEffect
        val surface = view.surfaceTexture ?: return@LaunchedEffect
        val report = reportStill
        val position = player.currentPosition
        val capturedUrl = url
        val still = view.copyStill(player.videoSize, clipAspect, contentMode, alignPortraitTop)
        if (!isActive || !rendered || url != capturedUrl || view.surfaceTexture !== surface) {
            still?.recycle()
            return@LaunchedEffect
        }
        if (still != null) gate.holdingStill = true
        report(still?.asImageBitmap(), position)
    }

    LaunchedEffect(surfaceGeneration) {
        if (surfaceGeneration == 0) return@LaunchedEffect
        if (!nowPlaying) rendered = false
        val before = frameTick
        if (player.playbackState != Player.STATE_IDLE) {
            player.seekTo(player.currentPosition)
        }
        delay(REPAINT_TIMEOUT_MS)
        if (frameTick == before) {
            rendered = false
        }
    }

    val reportRendered by rememberUpdatedState(onRenderedChanged)
    LaunchedEffect(rendered) {
        reportRendered(rendered)
    }
    val reportFrame by rememberUpdatedState(onFrameCaptured)
    LaunchedEffect(rendered, frameCapturePx) {
        if (!rendered) return@LaunchedEffect
        if (frameCapturePx <= 0) return@LaunchedEffect
        withFrameMillis { }
        val view = textureView ?: return@LaunchedEffect
        view.captureAt(frameCapturePx, clipAspect, contentMode, alignPortraitTop)
            ?.let { reportFrame(it.asImageBitmap()) }
    }

    LaunchedEffect(
        rendered, refreshFrameEveryMs, frameCapturePx, clipAspect, contentMode, alignPortraitTop,
        isPlaying, pausedForTransition,
    ) {
        val interval = refreshFrameEveryMs ?: return@LaunchedEffect
        if (frameCapturePx <= 0) return@LaunchedEffect
        if (!rendered || !isPlaying || pausedForTransition) return@LaunchedEffect
        while (isActive) {
            delay(interval)
            val view = textureView ?: continue
            view.captureAt(frameCapturePx, clipAspect, contentMode, alignPortraitTop)
                ?.let { reportFrame(it.asImageBitmap()) }
        }
    }

    val alpha by animateFloatAsState(
        targetValue = if (rendered) 1f else 0f,
        animationSpec = if (revealInstantly) snap() else tween(durationMillis = 320),
        label = "canvasAlpha",
    )

    val reportCover by rememberUpdatedState(onCoverChanged)
    val reportsCover = organicReveal == null
    LaunchedEffect(reportsCover) {
        if (reportsCover) snapshotFlow { alpha * currentPresentationAlpha() }.collect { reportCover(it) }
    }
    DisposableEffect(Unit) {
        onDispose {
            reportRendered(false)
            reportCover(0f)
            reportAspect(0f)
        }
    }

    val reducedMotion = if (organicReveal?.allowSpatialMask == true) AppSettings.reduceAnimation.collectAsStateWithLifecycle() else null
    val systemMotion = if (organicReveal?.allowSpatialMask == true) rememberCoroutineScope().coroutineContext[MotionDurationScale] else null
    AndroidView(
        factory = { viewContext ->
            val texture = TextureView(viewContext).apply {
                layoutParams = ViewGroup.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT,
                    ViewGroup.LayoutParams.MATCH_PARENT,
                )
                isOpaque = false
                if (nowPlaying) setLayerPaint(Paint().apply { this.alpha = 0 }) else this.alpha = 0f
                player.setVideoTextureView(this)
                val delegate = surfaceTextureListener
                surfaceTextureListener = object : TextureView.SurfaceTextureListener {
                    /** Whether the next surface is a replacement for one taken away. */
                    private var replacing = false

                    override fun onSurfaceTextureAvailable(
                        surface: SurfaceTexture,
                        width: Int,
                        height: Int,
                    ) {
                        if (nowPlaying) lastMediaTimestamp = 0L
                        delegate?.onSurfaceTextureAvailable(surface, width, height)
                        teardown.releaseOrphan()
                        if (!replacing) return
                        replacing = false
                        surfaceGeneration++
                    }

                    override fun onSurfaceTextureSizeChanged(
                        surface: SurfaceTexture,
                        width: Int,
                        height: Int,
                    ) {
                        delegate?.onSurfaceTextureSizeChanged(surface, width, height)
                        if (currentContentMode == CanvasContentMode.FIT_PORTRAIT && clipAspect in 0f..1f) {
                            rendered = false
                        }
                    }

                    override fun onSurfaceTextureDestroyed(surface: SurfaceTexture): Boolean {
                        replacing = true
                        rendered = false
                        pendingTextureFrame = null
                        if (owned?.released == true) return true
                        if (currentPausedForTransition || teardown.disposed) {
                            teardown.orphan = surface
                            return false
                        }
                        return delegate?.onSurfaceTextureDestroyed(surface) ?: true
                    }

                    override fun onSurfaceTextureUpdated(surface: SurfaceTexture) {
                        delegate?.onSurfaceTextureUpdated(surface)
                        if (!confirmTextureFrame(surface) && nowPlaying && !rendered && owned?.closed != true) {
                            pendingTextureFrame = surface
                        }
                    }
                }
            }
            textureView = texture
            FadingBottomFrame(viewContext).apply {
                layoutParams = ViewGroup.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT,
                    ViewGroup.LayoutParams.MATCH_PARENT,
                )
                addView(texture)
            }
        },
        update = { frame ->
            val view = frame.getChildAt(0) as TextureView
            val applied = frame.applied
            val visibility = if ((nowPlaying && !rendered) ||
                (contentMode == CanvasContentMode.FIT_PORTRAIT && clipAspect <= 0f)
            ) {
                0f
            } else {
                alpha * presentationAlpha()
            }
            val progress = organicReveal?.progress?.invoke() ?: 1f
            val outgoingStill = organicReveal?.outgoingStill
            if (applied.transformDiffers(clipAspect, contentMode, alignPortraitTop, view.width, view.height)) {
                view.applyContentTransform(clipAspect, contentMode, alignPortraitTop)
            }
            val masked = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                val fadeChanged = applied.fadeDiffers(bottomFade, bounds, bottomFadeEndPx)
                if (fadeChanged) frame.updateBottomFade(bottomFade, bounds, bottomFadeEndPx)
                val generation = organicReveal?.generation?.takeIf {
                    organicReveal.allowSpatialMask && nowPlaying && visibility > 0f &&
                        reducedMotion?.value != true && systemMotion?.scaleFactor != 0f
                }
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                    frame.applyOrganicReveal(view, generation, progress, fadeChanged, outgoingStill)
                } else {
                    if (fadeChanged) view.setRenderEffect(frame.bottomEffect)
                    false
                }
            } else {
                frame.fadeFraction = bottomFade
                frame.fadeEndPx = bottomFadeEndPx
                false
            }
            val opacity = when {
                outgoingStill != null -> if (masked) alpha * outgoingStill.presentationAlpha() else visibility
                masked -> visibility
                else -> visibility * progress
            }
            if (nowPlaying) frame.setTextureOpacity(view, opacity) else view.alpha = opacity
        },
        modifier = modifier.onSizeChanged { bounds = it },
    )
}
