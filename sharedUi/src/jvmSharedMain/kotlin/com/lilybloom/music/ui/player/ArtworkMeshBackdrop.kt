package com.lilybloom.music.ui.player

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.tween
import androidx.compose.animation.core.updateTransition
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.State
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.FilterQuality
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.painter.BitmapPainter
import androidx.compose.ui.layout.ContentScale
import coil3.compose.LocalPlatformContext
import com.lilybloom.music.ui.graphics.argbPixels
import com.lilybloom.music.ui.graphics.forPixelAccess
import com.lilybloom.music.ui.graphics.imageBitmapOf
import com.lilybloom.music.ui.graphics.toImageBitmap
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import com.lilybloom.music.ui.graphics.ColorUtils
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import coil3.PlatformContext
import coil3.SingletonImageLoader
import coil3.request.ImageRequest
import coil3.request.SuccessResult
import coil3.size.Precision
import coil3.size.Scale
import com.lilybloom.music.data.model.CARD_ART_PX
import com.lilybloom.music.data.model.QueueEntryIdentity
import com.lilybloom.music.data.model.ROW_ART_PX
import com.lilybloom.music.data.model.artworkAt
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlin.math.floor
import kotlin.math.roundToInt
import kotlin.random.Random

/** The artwork's own colours, upside down and reduced to a mesh. */
@Immutable
class ArtworkMesh internal constructor(internal val image: ImageBitmap)

/** One pre-blurred bitmap for the full-cover player backdrop. */
@Composable
fun rememberFullArtworkBlurImage(
    imageUrl: String?,
    artPx: Int = CARD_ART_PX,
    prepare: Boolean = true,
): ImageBitmap? = rememberFullArtworkBlurImage(imageUrl, artPx, prepare, seed = null)

@Composable
internal fun rememberFullArtworkBlurImage(
    imageUrl: String?, artPx: Int, prepare: Boolean, seed: ImageBitmap?,
    currentSelectionOnly: Boolean = false,
): ImageBitmap? {
    val context = LocalPlatformContext.current
    var loaded by remember { mutableStateOf(imageUrl to (seed ?: cachedFullArtworkBlur(imageUrl))) }

    LaunchedEffect(imageUrl, artPx, prepare, seed) {
        val image = seed ?: cachedFullArtworkBlur(imageUrl) ?: if (prepare && imageUrl != null) {
            loadFullArtworkBlur(context, imageUrl, artPx)
        } else null
        loaded = imageUrl to image
    }
    return if (currentSelectionOnly && loaded.first != imageUrl) cachedFullArtworkBlur(imageUrl) else loaded.second
}

private suspend fun loadFullArtworkBlur(context: PlatformContext, imageUrl: String, artPx: Int): ImageBitmap? {
    val request = artworkPixelsRequest(context, imageUrl, artPx, FULL_BLUR_SOURCE_PX)
    val result = SingletonImageLoader.get(context).execute(request)
    val bitmap = (result as? SuccessResult)?.image?.toImageBitmap() ?: return null
    val ready = withContext(Dispatchers.Default) { bitmap.boxBlurred(FULL_BLUR_PASSES) }
    fullBlurCache[imageUrl] = ready
    return ready
}

private fun artworkPixelsRequest(
    context: PlatformContext,
    imageUrl: String,
    artPx: Int,
    decodePx: Int,
): ImageRequest = ImageRequest.Builder(context)
    .data(imageUrl.artworkAt(artPx))
    .size(decodePx)
    .forPixelAccess()
    .build()

/** Warms one incoming cover. */
suspend fun prefetchAutoMixArtwork(
    context: PlatformContext,
    imageUrl: String,
    generation: Long,
    prepareCover: (Long) -> Boolean,
    prepareMiniCover: (Long) -> Boolean,
    isStillArmed: (Long) -> Boolean,
) = coroutineScope {
    if (!isStillArmed(generation) || (!prepareCover(generation) && !prepareMiniCover(generation))) return@coroutineScope
    val loader = SingletonImageLoader.get(context)
    fun wantsCover() = isStillArmed(generation) && prepareCover(generation)
    fun wantsMiniCover() = isStillArmed(generation) && prepareMiniCover(generation)

    val miniJob = launch {
        if (!wantsMiniCover()) return@launch
        val mini = loader.execute(
            ImageRequest.Builder(context)
                .data(imageUrl.artworkAt(ROW_ART_PX))
                .size(ROW_ART_PX)
                .scale(Scale.FILL)
                .precision(Precision.INEXACT)
                .build(),
        )
        if (mini is SuccessResult && wantsMiniCover()) AutoMixPreparedCover.retainMini(generation, mini)
    }

    if (!wantsCover()) return@coroutineScope
    val ambient = PreparedAutoMixAmbient(generation, imageUrl)
    preparedAutoMixAmbient = ambient
    if (meshCache[imageUrl] == null) {
        val request = artworkPixelsRequest(context, imageUrl, ART_PX, MESH_PX)
        val result = loader.execute(request)
        (result as? SuccessResult)?.image?.toImageBitmap()?.let { cacheStillMesh(imageUrl, it) }
    }
    if (!wantsCover()) return@coroutineScope
    ambient.mesh = meshCache[imageUrl]
    if (fullBlurCache[imageUrl] == null) loadFullArtworkBlur(context, imageUrl, ART_PX)
    if (!wantsCover()) return@coroutineScope
    ambient.blur = fullBlurCache[imageUrl]
    val palette = prefetchArtworkPalette(context, imageUrl)
    if (wantsCover()) ambient.palette = palette

    miniJob.join()
    if (!wantsCover()) return@coroutineScope
    val cover = loader.execute(
        playerCoverRequest(context, imageUrl.artworkAt(ART_PX))
            .scale(Scale.FILL)
            .precision(Precision.INEXACT)
            .build(),
    )
    if (cover is SuccessResult && wantsCover()) AutoMixPreparedCover.retain(generation, cover)
}

/** The player's backdrop wherever there is no sleeve to hang a mesh off: the lyrics. */
@Composable
fun FullArtworkBlurBackdrop(
    image: ImageBitmap?,
    modifier: Modifier = Modifier,
) {
    FullArtworkBlurBackdrop(image, modifier, mix = null, currentIsOutgoing = false)
}

@Composable
internal fun FullArtworkBlurBackdrop(
    image: ImageBitmap?, modifier: Modifier, mix: AutoMixAmbientMix?, currentIsOutgoing: Boolean,
    immediate: Boolean = false,
) {
    Box(modifier = modifier.fillMaxSize().background(FallbackBackdrop)) {
        val history = remember { BlurLayers() }
        val heldTarget = remember(mix) {
            if (mix == null) null else history.target ?: cachedFullArtworkBlur(mix.outgoingUrl)
                ?: image.takeIf { currentIsOutgoing }
        }
        FullBlurTrackFade(if (mix == null) image else heldTarget, history, draw = mix == null, immediate = immediate)
        if (mix != null) {
            val held = remember(mix) {
                history.layers?.map { (bitmap, alpha) -> bitmap to alpha.value }
                    ?: listOfNotNull((cachedFullArtworkBlur(mix.outgoingUrl)
                        ?: image.takeIf { currentIsOutgoing })?.let { it to 1f })
            }
            held.forEach { (bitmap, opacity) ->
                FullBlurImage(bitmap, Modifier.fillMaxSize().graphicsLayer { alpha = opacity })
            }
            mix.prepared?.blur?.let {
                FullBlurImage(it, Modifier.fillMaxSize().graphicsLayer { alpha = mix.ease() })
            }
        }

        Canvas(Modifier.fillMaxSize()) { drawRect(brush = FullArtworkScrim) }
    }
}

private class BlurLayers {
    var target: ImageBitmap? = null
    var layers: List<Pair<ImageBitmap, State<Float>>>? = null
}

/** The ordinary Crossfade behavior, with its visible layers accessible for the AutoMix. */
@Composable
private fun FullBlurTrackFade(image: ImageBitmap?, history: BlurLayers, draw: Boolean, immediate: Boolean) {
    val fade = updateTransition(image, label = "preparedBackdropImage")
    val visible = remember { mutableStateListOf(fade.currentState) }
    if (immediate || (fade.currentState == fade.targetState && visible.size > 1)) {
        visible.removeAll { it != fade.targetState }
    }
    if (fade.targetState !in visible) visible.add(fade.targetState)
    val layers = visible.mapNotNull { bitmap ->
        key(bitmap) {
            val alpha = fade.animateFloat(transitionSpec = { if (immediate) snap() else tween(320, easing = FastOutSlowInEasing) }) {
                if (it == bitmap) 1f else 0f
            }
            bitmap?.let {
                if (draw) FullBlurImage(it, Modifier.fillMaxSize().graphicsLayer { this.alpha = if (immediate) 1f else alpha.value })
                it to alpha
            }
        }
    }
    SideEffect {
        if (draw) {
            history.target = image
            history.layers = layers
        }
    }
}

@Composable
private fun FullBlurImage(bitmap: ImageBitmap, modifier: Modifier) {
    val painter = remember(bitmap) { BitmapPainter(bitmap) }
    Image(painter = painter, contentDescription = null, contentScale = ContentScale.Crop, modifier = modifier)
}

/** The mesh for the artwork at [imageUrl], or null until one has been read. */
@Composable
fun rememberArtworkMesh(
    imageUrl: String?,
    canvasFrame: ImageBitmap? = null,
    /** The artwork size to read, which should be the one the caller already has on screen. */
    artPx: Int = CARD_ART_PX,
): ArtworkMesh? = rememberArtworkMesh(imageUrl, canvasFrame, artPx, seed = null)

@Composable
internal fun rememberArtworkMesh(
    imageUrl: String?, canvasFrame: ImageBitmap?, artPx: Int, seed: ArtworkMesh?,
    clipKey: Any? = imageUrl,
): ArtworkMesh? {
    val context = LocalPlatformContext.current
    var mesh by remember(imageUrl, clipKey) {
        mutableStateOf(seed ?: clipMeshFor(clipKey) ?: imageUrl?.let(meshCache::get))
    }

    LaunchedEffect(imageUrl, artPx, clipKey) {
        if (imageUrl == null || mesh != null) return@LaunchedEffect
        val request = artworkPixelsRequest(context, imageUrl, artPx, MESH_PX)
        repeat(MESH_ATTEMPTS) { attempt ->
            if (attempt > 0) delay(MESH_RETRY_DELAY_MS)
            val result = SingletonImageLoader.get(context).execute(request)
            val bitmap = (result as? SuccessResult)?.image?.toImageBitmap()
            if (bitmap != null) {
                val found = cacheStillMesh(imageUrl, bitmap)
                if (found != null) mesh = found
                return@LaunchedEffect
            }
        }
    }

    LaunchedEffect(imageUrl, clipKey, canvasFrame) {
        val frame = canvasFrame ?: return@LaunchedEffect
        val found = withContext(Dispatchers.Default) {
            if (isLikelyBlackFrame(frame)) null else meshOf(frame, imageUrl?.hashCode() ?: 0)
        } ?: return@LaunchedEffect
        mesh = found
        if (clipKey != null) lastClipMesh = ClipMesh(clipKey, found)
    }
    return mesh
}

/** The player's backdrop: [mesh] hung from where the artwork stops. */
@Composable
fun ArtworkMeshBackdrop(
    mesh: ArtworkMesh?,
    modifier: Modifier = Modifier,
    /** How far down the surface the artwork's bottom edge sits. */
    seam: () -> Dp = { 0.dp },
    /** What the surface is before any artwork has been read. */
    fallback: Color = FallbackBackdrop,
) {
    ArtworkMeshBackdrop(mesh, modifier, seam, fallback, mix = null)
}

@Composable
internal fun ArtworkMeshBackdrop(
    mesh: ArtworkMesh?, modifier: Modifier, seam: () -> Dp, fallback: Color = FallbackBackdrop,
    mix: AutoMixAmbientMix?, currentIsOutgoing: Boolean = false,
    directSelection: Pair<Long, QueueEntryIdentity>? = null, directStill: Boolean = false,
) {
    val reduceAnimation by PlayerSettings.reduceAnimation.collectAsStateWithLifecycle()

    var shown by remember { mutableStateOf(mesh) }
    var incoming by remember { mutableStateOf<ArtworkMesh?>(null) }
    var fadingToFallback by remember { mutableStateOf(false) }
    val fade = remember { Animatable(0f) }
    var appliedDirect by remember { mutableStateOf<Pair<Long, QueueEntryIdentity>?>(null) }
    val immediate = directSelection != null && (appliedDirect != directSelection || directStill)

    LaunchedEffect(mesh, mix, reduceAnimation, directSelection, directStill) {
        if (mix != null) return@LaunchedEffect
        val next = mesh
        if (immediate) {
            shown = next
            incoming = null
            fadingToFallback = false
            appliedDirect = directSelection
            return@LaunchedEffect
        }
        incoming?.let { shown = it }
        incoming = null
        fadingToFallback = false
        val current = shown
        if (next === current) return@LaunchedEffect

        if (current == null || reduceAnimation) {
            shown = next
            return@LaunchedEffect
        }
        incoming = next
        fadingToFallback = next == null
        fade.snapTo(0f)
        fade.animateTo(1f, tween(MESH_FADE_MS, easing = FastOutSlowInEasing))
        shown = next
        incoming = null
        fadingToFallback = false
    }

    val drawn = remember { DrawnMesh() }
    val outgoing = remember(mix) {
        if (mix == null) null else drawn.copy().also {
            if (!it.wasDrawn) it.base = mix.outgoingUrl?.let { url -> clipMeshFor(url) ?: meshCache[url] }
                ?: mesh.takeIf { currentIsOutgoing }
        }
    }
    Canvas(
        modifier = modifier
            .fillMaxSize()
            .background(fallback),
    ) {
        val seamY = seam().toPx().coerceIn(0f, size.height)
        if (outgoing != null && mix != null) {
            outgoing.base?.let { drawMesh(it, seamY, alpha = outgoing.baseAlpha) }
            outgoing.overlay?.let { drawMesh(it, seamY, alpha = outgoing.alpha) }
            mix.prepared?.mesh?.let { drawMesh(it, seamY, alpha = mix.ease()) }
        } else {
            drawn.wasDrawn = true
            drawn.base = if (immediate) mesh else shown
            drawn.baseAlpha = if (!immediate && fadingToFallback) 1f - fade.value else 1f
            drawn.overlay = incoming.takeUnless { immediate }
            drawn.alpha = fade.value
            drawn.base?.let { drawMesh(it, seamY, alpha = drawn.baseAlpha) }
            drawn.overlay?.let { drawMesh(it, seamY, alpha = drawn.alpha) }
        }

        drawRect(
            brush = Brush.verticalGradient(
                colors = listOf(
                    Color.Black.copy(alpha = 0.06f),
                    Color.Black.copy(alpha = 0.30f),
                ),
            ),
        )
    }
}
