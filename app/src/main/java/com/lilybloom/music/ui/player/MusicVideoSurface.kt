package com.lilybloom.music.ui.player

import android.view.TextureView
import android.view.ViewGroup
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Image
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
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.layout
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.viewinterop.AndroidView
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.media3.common.util.UnstableApi
import com.lilybloom.music.ui.rememberIsForeground
import kotlin.math.roundToInt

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
    val retained by MusicVideoEngine.retainedVisual.collectAsStateWithLifecycle()
    val retainedForVideo = retained?.takeIf { it.videoId == videoId }
    val retainedFrame = retainedForVideo?.bitmap
    val frameRendered = view != null && frameOn === view && shown == videoId
    // A retained last frame is the picture during recovery: parents
    // keep artwork/spinner away until the replacement frame lands,
    // and a failed recovery clears it to stable artwork instead.
    val rendered = frameRendered || retainedFrame != null
    var retainedWasShown by remember(videoId) { mutableStateOf(false) }
    LaunchedEffect(retainedFrame) {
        if (retainedFrame != null) retainedWasShown = true
    }
    val playing by MusicVideoEngine.playing.collectAsStateWithLifecycle()

    val awake = rendered && playing
    LaunchedEffect(view, awake) { view?.keepScreenOn = awake }

    val report by rememberUpdatedState(onRenderedChanged)
    LaunchedEffect(rendered) { report(rendered) }
    DisposableEffect(Unit) { onDispose { report(false) } }

    val animatedAlpha by animateFloatAsState(
        targetValue = if (frameRendered) 1f else 0f,
        animationSpec = tween(durationMillis = 320),
        label = "musicVideoAlpha",
    )
    // The replacement frame snaps in under the retained frame it
    // replaces; fading it in would flash artwork between the two.
    val alpha = if (frameRendered && retainedWasShown) 1f else animatedAlpha
    // The held frame keeps its own aspect until the replacement
    // frame lands, even if preparation already reported a new one.
    val layoutAspect = if (retainedFrame != null && !frameRendered) {
        retainedForVideo?.aspect ?: aspect
    } else {
        aspect
    }
    val videoLayout = Modifier.layout { measurable, constraints ->
        val width = constraints.maxWidth
        val height = if (constraints.hasBoundedHeight) {
            constraints.maxHeight
        } else {
            (width / layoutAspect).roundToInt()
        }
        val boundsAspect = width.toFloat() / height.coerceAtLeast(1)
        val wider = boundsAspect > layoutAspect
        val (w, h) = if (wider == fit) {
            (height * layoutAspect).roundToInt() to height
        } else {
            width to (width / layoutAspect).roundToInt()
        }
        val placeable = measurable.measure(
            Constraints.fixed(w.coerceAtLeast(1), h.coerceAtLeast(1)),
        )
        layout(width, height) {
            placeable.place((width - w) / 2, (height - h) / 2)
        }
    }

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
            modifier = videoLayout,
        )
        if (retainedFrame != null && !frameRendered) {
            Image(
                bitmap = retainedFrame.asImageBitmap(),
                contentDescription = null,
                contentScale = ContentScale.FillBounds,
                modifier = videoLayout,
            )
        }
    }
}
