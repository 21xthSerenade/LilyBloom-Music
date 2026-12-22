package com.lilybloom.music.ui.player

import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.unit.constrainHeight
import androidx.compose.ui.unit.constrainWidth
import androidx.compose.ui.unit.offset
import androidx.compose.ui.unit.constrain
import androidx.compose.ui.unit.Constraints
import com.lilybloom.music.ui.graphics.FADE_CURVE_STOPS
import com.lilybloom.music.ui.graphics.smootherStep
import com.lilybloom.music.playback.PlaybackPosition
import com.lilybloom.music.sharedui.resources.*

import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.animation.Crossfade
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.snap
import kotlinx.coroutines.launch
import kotlinx.coroutines.channels.Channel
import androidx.compose.animation.core.AnimationVector1D
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.VectorConverter
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animate
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.awaitVerticalTouchSlopOrCancellation
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.verticalDrag
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.ui.draw.alpha
import kotlinx.coroutines.delay
import kotlin.math.abs
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.Undo
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.IosShare
import androidx.compose.material.icons.rounded.MoreHoriz
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.State
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.MutableFloatState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.movableContentOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.snapshotFlow
import androidx.compose.runtime.snapshots.Snapshot
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.first
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import org.jetbrains.compose.resources.stringResource
import org.jetbrains.compose.resources.stringArrayResource
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.scale
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.runtime.DisposableEffect
import androidx.compose.ui.graphics.layer.drawLayer
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.graphics.layer.GraphicsLayer
import androidx.compose.ui.graphics.rememberGraphicsLayer
import androidx.compose.ui.layout.positionOnScreen
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.geometry.lerp
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.zIndex
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.RectangleShape
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.AwaitPointerEventScope
import androidx.compose.ui.input.pointer.PointerInputChange
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.positionChange
import androidx.compose.ui.input.pointer.util.VelocityTracker
import androidx.compose.ui.input.pointer.util.addPointerInputChange
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.layout.layout
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.isSpecified
import androidx.compose.ui.unit.lerp
import androidx.compose.ui.unit.sp
import com.lilybloom.music.ui.components.ExplicitBadge
import com.lilybloom.music.ui.components.VideoThumbnails
import com.lilybloom.music.ui.components.menuAnchor
import com.lilybloom.music.ui.theme.HideStatusBar
import com.lilybloom.music.ui.theme.rememberScreenOrientation
import com.lilybloom.music.ui.theme.StatusBarIcons
import com.lilybloom.music.ui.theme.stableStatusBarInsets
import com.lilybloom.music.ui.theme.rememberArtworkTopBandLuminance
import com.lilybloom.music.ui.theme.topBandScrimAlpha
import com.lilybloom.music.ui.LyricsProviderState
import com.lilybloom.music.ui.haptics.Haptic
import com.lilybloom.music.ui.haptics.rememberHaptics
import com.lilybloom.music.ui.icons.LilyBloomIcons
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.lilybloom.music.data.canvas.CanvasArtwork
import com.lilybloom.music.data.canvas.CanvasSource
import com.lilybloom.music.data.lyrics.LyricLine
import com.lilybloom.music.data.lyrics.LyricsSource
import com.lilybloom.music.data.settings.LastPlayerScreen
import com.lilybloom.music.data.settings.PlayerTheme
import com.lilybloom.music.data.model.LikeStatus
import com.lilybloom.music.data.model.PlaybackSourceType
import com.lilybloom.music.data.model.PLAYER_ART_PX
import com.lilybloom.music.data.model.QueueEntryIdentity
import com.lilybloom.music.data.model.Song
import com.lilybloom.music.data.model.artworkAt
import com.lilybloom.music.playback.BACK_RESTARTS_AFTER_MS
import dev.chrisbanes.haze.HazeState
import dev.chrisbanes.haze.HazeInputScale
import dev.chrisbanes.haze.HazeStyle
import dev.chrisbanes.haze.HazeTint
import com.lilybloom.music.ui.components.optimizedHazeEffect
import dev.chrisbanes.haze.ExperimentalHazeApi
import dev.chrisbanes.haze.hazeSource
import dev.chrisbanes.haze.materials.ExperimentalHazeMaterialsApi
import kotlin.math.abs
import kotlin.math.pow
import kotlin.math.roundToInt


/** Collapsed-header geometry, shared by the layout and its animation. */
/** Comfortably over the sleeve's drawn size on a phone, without wasting bytes. A rung on the
 * app-wide ladder rather than a number of the player's own, so a large home-screen widget asks for
 * the same copy — see [PLAYER_ART_PX]. */
internal const val ART_PX = PLAYER_ART_PX

/** How many further goes a cover that failed to load gets. Small on purpose. */
internal const val ART_RETRIES = 3

/** How long to leave it before trying a failed cover again. */
internal const val ART_RETRY_DELAY_MS = 1_500L

/** How long a canvas lookup waits for the track's album name before giving up on it. Long enough to
 * cover the album lookup on a normal connection, short enough not to be noticed on a track that
 * has no album to find. */
internal const val ALBUM_SETTLE_MS = 700L

/** Long enough for the post-upgrade rollback cue to be noticed without lingering. */
private const val REVERT_CUE_MS = 2_600L

/** How close the player's reported position has to get to a released scrub handle before the handle
 * stops being drawn where it was dropped. */
internal const val SEEK_SETTLE_TOLERANCE_MS = 1_500L

/** How long that handle is held at the drop point regardless. A backstop, not a schedule: a seek
 * normally settles in a tick or two, and this only decides how long a seek that never settles can
 * freeze the bar for. */
internal const val SEEK_SETTLE_TIMEOUT_MS = 4_000L

private val THUMB_SIZE = 54.dp
private val HEADER_HEIGHT = 60.dp
private val ART_TITLE_GAP = 20.dp

/** The expanded lyrics preview's reserved height between sleeve and title, and how much taller a
 * tall screen may stretch it before the spare height goes back to the controls' gaps instead. */
private val LYRICS_PREVIEW_HEIGHT = 198.dp
private val LYRICS_PREVIEW_STRETCH_MAX = 80.dp

/** How much lower the sleeve's foot (Best Part) sits over full-screen art than on the card. */
private val BANNER_FOOT_DROP = 26.dp

/** How far Best Part hangs below the artwork's foot instead of on it. */
private val BEST_PART_DROP = 54.dp

/** Extra breathing room below the header for the sleeve and lyrics. */
private val SLEEVE_DROP = 8.dp
private val LYRICS_DROP = 22.dp
/** How long the sleeve takes to travel the whole way between the full player and the queue's
 * header. */
private const val QUEUE_TRAVEL_MS = 420
/** How far up the sleeve has to have been dragged for a release to carry on opening the queue
 * rather than falling back, as a share of the sleeve's travel. */
private const val QUEUE_CARRY_FRACTION = 0.3f
/** How fast a release has to be moving, in pixels a second, to decide the queue on its own and
 * overrule [QUEUE_CARRY_FRACTION]. */
private const val QUEUE_FLICK_VELOCITY = 450f
/** The handle strip above the artwork, which always hands drags to the sheet. */
private val DISMISS_STRIP_HEIGHT = 32.dp
/** The breathing room above the sleeve, needed twice: once to apply, once to measure past. */
private val ART_BOX_TOP_PAD = 8.dp
/** How far below the sleeve's top edge the video/audio pill floats. Far enough to clear the
 * artwork's rounded corners, so the pill reads as something laid on the cover rather than
 * something clipped by it. */
private val VERSION_PILL_ART_INSET = 12.dp
/** Share of the motion-artwork banner's height given over to its dissolve. */
private const val HERO_FADE_FRACTION = 0.42f
/** Kept transparent so the cover remains edge-to-edge, while aiding icon contrast. */
/** A modest floor while a subview replaces the hero with its blurred artwork backdrop. */
private const val SUBVIEW_STATUS_SCRIM_MIN_ALPHA = 0.40f

/** How often the legacy mesh re-reads the colours of a playing Canvas clip. Every three seconds,
 * with the mesh's own fade easing each read into the last so the backdrop arrives at its new
 * colour rather than cutting to it. */
private const val MESH_REFRESH_MS = 3_000L

/** How long the mesh's seam takes to reach a clip's edge, in step with the clip's own fade. */
private const val MESH_SEAM_MOVE_MS = 320

/**
 * The widest portrait clip that still gets [PortraitClipScrim]. Narrower than a
 * 3:4 cover, which stops above the controls and has the mesh to stand on there.
 */
private const val PORTRAIT_SCRIM_MAX_ASPECT = 0.7f

private val PortraitClipScrim = Brush.verticalGradient(
    0f to Color.Transparent,
    0.40f to Color.Transparent,
    1f to Color.Black.copy(alpha = 0.70f),
)

/** The default theme's backdrop — see [ArtworkMeshBackdrop] — in a scope of its own: a clip's new
 * frame every few seconds, and the seam moving, reach only this rather than the whole of the
 * player. */
@Composable
private fun PlayerMeshBackdrop(
    trackKey: String,
    imageUrl: String?,
    canvasFrame: () -> ImageBitmap?,
    canvasKey: Any?,
    seamTarget: () -> Dp,
    alpha: () -> Float,
    modifier: Modifier = Modifier,
    ambient: AutoMixAmbient,
    entry: QueueEntryIdentity?,
) {
    val seed = ambient.incoming?.mesh
    val snapKey = rememberAmbientSnapKey(ambient.snapKey(seed != null))
    val mix = ambient.mixFor(seed != null)
    val url = imageUrl ?: ambient.incoming?.resolvedUrl
    val frame = canvasFrame()
    val mesh = key(entry ?: trackKey, snapKey) { rememberArtworkMesh(url, frame, ART_PX, seed, canvasKey) }
    val currentSeamTarget by rememberUpdatedState(seamTarget)
    val seam = remember { Animatable(Snapshot.withoutReadObservation { seamTarget() }, Dp.VectorConverter) }
    // Glides to a clip's edge as the clip fades in, and is put straight where
    // the first measure says: nothing should be seen settling as the player opens.
    LaunchedEffect(seam) {
        snapshotFlow { currentSeamTarget() }.collectLatest { target ->
            if (seam.value == 0.dp || target == 0.dp) {
                seam.snapTo(target)
            } else {
                seam.animateTo(target, tween(MESH_SEAM_MOVE_MS, easing = FastOutSlowInEasing))
            }
        }
    }
    key(snapKey) {
        ArtworkMeshBackdrop(
            mesh = mesh,
            seam = { seam.value },
            modifier = modifier.graphicsLayer { this.alpha = alpha() },
            mix = mix,
            currentIsOutgoing = entry == mix?.outgoing,
            directSelection = ambient.direct,
            directStill = ambient.direct != null && frame == null,
        )
    }
}

/** The legacy theme's backdrop, in a scope of its own for the same reason. */
@Composable
private fun LegacyMeshBackdrop(
    imageUrl: String?,
    canvasFrame: () -> ImageBitmap?,
    canvasKey: Any?,
    trackKey: String,
    modifier: Modifier,
    ambient: AutoMixAmbient,
    entry: QueueEntryIdentity?,
) {
    val url = imageUrl ?: ambient.incoming?.resolvedUrl
    val settled = ambient.incoming?.palette
    val requestedSnap = ambient.snapKey(settled != null)
    val snapKey = rememberAmbientSnapKey(requestedSnap)
    val seed = settled ?: cachedArtworkPalette(url).takeIf { ambient.cancelled || ambient.direct != null }
    val frame = canvasFrame()
    val palette = key(snapKey) { rememberArtworkColors(url, frame, seed, canvasKey) }
    val mix = ambient.mixFor(settled != null)
    MeshGradientBackground(
        palette = palette,
        trackKey = trackKey,
        modifier = modifier,
        mix = mix,
        snapKey = snapKey,
        settled = requestedSnap != null,
        currentIsOutgoing = entry == mix?.outgoing,
        directStill = ambient.direct != null && frame == null,
    )
}

/** How long a full-screen Spotify Canvas holds still after the player has opened. */
private const val SPOTIFY_CANVAS_RESUME_DELAY_MS = 1_000L

/** How long an outgoing Spotify Canvas takes to fade back to its cover once an AutoMix starts. */
private const val AUTOMIX_CANVAS_RETIRE_MS = 700

/** [image] filling this scope, centred and cropped as [ContentScale.Crop] would. */
/** Draws as usual, and keeps what it drew in [layer] for a still taken later. */
private fun Modifier.recordBackdrop(layer: GraphicsLayer): Modifier = drawWithContent {
    layer.record { this@drawWithContent.drawContent() }
    drawLayer(layer)
}

internal fun DrawScope.drawCropped(image: ImageBitmap, alpha: Float = 1f) {
    if (size.width <= 0f || size.height <= 0f) return
    val scale = maxOf(size.width / image.width, size.height / image.height)
    val srcWidth = (size.width / scale).roundToInt().coerceIn(1, image.width)
    val srcHeight = (size.height / scale).roundToInt().coerceIn(1, image.height)
    drawImage(
        image = image,
        srcOffset = IntOffset((image.width - srcWidth) / 2, (image.height - srcHeight) / 2),
        srcSize = IntSize(srcWidth, srcHeight),
        dstSize = IntSize(size.width.roundToInt(), size.height.roundToInt()),
        alpha = alpha,
    )
}

/** An animated cover's frame, and where in its clip it was taken. */
@Immutable
internal class CanvasStill(val url: String, val image: ImageBitmap, val positionMs: Long)

/** The animated cover's frame from where it last held still for the player moving, kept outside the
 * player so it outlives the player closing. One at a time: it is only ever wanted for the clip
 * that is on screen. */
internal object CanvasStills {
    var current by mutableStateOf<CanvasStill?>(null)

    /** Whether [current] is still the clip's frame, rather than one it has played on from. */
    var fresh by mutableStateOf(false)
}

/** The player's side margin. Scrollable panels reach back across it. */
internal val PLAYER_GUTTER = 30.dp
/** How wide the player's content is ever allowed to get. A sleeve and a volume slider stretched
 * right across a tablet aren't a bigger player, just a coarser one; past this the column stops
 * growing and centres itself instead. */
internal val PLAYER_MAX_WIDTH = 560.dp
/** The width from which the player counts as tablet-sized: its backdrop is the full-cover blur in
 * every state, legacy mesh or not, and Settings keeps the full-bleed artwork switch listed — see
 * [fullBleedArtworkAvailable]. */
private val TABLET_PLAYER_MIN_WIDTH = 700.dp

/** The least a landscape window has to offer before the player splits into its two columns: enough
 * that each half still holds what it is given — the sleeve above the lyrics / output / queue row
 * on the left, the credits and transport on the right. */
private val LANDSCAPE_PLAYER_MIN_WIDTH = 560.dp

/** The artwork's own play/pause/scrub pose in the landscape layout. */
private const val ARTWORK_EXPANDED_SCALE = 1f
private const val ARTWORK_PAUSE_SHRINK_SCALE = 0.88f
private const val ARTWORK_DRAG_SHRINK_SCALE = 0.94f

/** The curve and duration those three poses move between — an ease-out cubic over 500ms rather than
 * a spring. */
private val ArtworkScaleEasing = CubicBezierEasing(0.215f, 0.61f, 0.355f, 1f)
private const val ARTWORK_SCALE_DURATION_MS = 500

/** How far a tall screen is allowed to push the transport from the blocks either side of it. The
 * spare height has to land somewhere, and above and below the play button is where it reads as
 * room rather than as a hole. */
private val CONTROL_GAP_SPREAD_MAX = 24.dp
/** The spread [NowPlayingScreen] settled on the last time it was laid out. */
private var lastControlSpread: Dp = 0.dp

/** Whether the full-bleed banner had settled the last time the player was open — the same kind of
 * head start as [lastControlSpread], for the same reason: the player is torn down with its sheet. */
private var lastHeroSettled = false

/** How much of the sheet's travel the rest of the player has gone by before the artwork arrives at
 * the mini player: it is fully faded with this share of the way still to go. */
private const val DOCK_FADE_LEAD = 0.15f

/** The least the faded player is drawn at while docking — see the player's fade. */
private const val DOCK_FADE_FLOOR = 1f / 255f

/** What one frame of docking into the mini player worked out — see [PlayerDock]. */
private class DockFrame {
    /** Where the player sits on screen with the sheet fully open. State, the one field here that
     * is: it arrives a frame after the sheet first lays out, and the frame it arrives in has to
     * hear about it. */
    var anchor: Offset? by mutableStateOf(null)
    /** The player's size [anchor] was measured at. */
    var anchorFor = IntSize.Zero
    /** The mini player's cover, in the sleeve's box. */
    var miniInBox: Rect? = null
    /** The sheet's offset this frame, in the whole pixels it is placed at. */
    var offset = 0f
    /** How much of that the artwork rides — see `dockRide`. */
    var ride = 0f
    /** The sleeve as laid out, in the same box. */
    var sleeve: Rect = Rect.Zero
    /** The sleeve's corner as a shape, made again only when its radius moves: both of the sleeve's
     * clipping layers ask for it, on every frame of any transition, and an unchanged radius needs
     * no new shape. */
    private var cornerRadius = Dp.Unspecified
    private var corner: Shape = RectangleShape
    fun cornerShape(radius: Dp): Shape {
        if (radius != cornerRadius) {
            cornerRadius = radius
            corner = RoundedCornerShape(radius)
        }
        return corner
    }
    /** Where the sleeve's pixels land in the player, for drawing it on top. */
    var portalLeft = 0f
    var portalTop = 0f
    /** How much smaller than laid out the sleeve is drawn there. Always 1 for the portrait sleeve,
     * which is re-laid out at its size each frame; the landscape one keeps its layout and is
     * scaled down onto the cover. */
    var portalScale = 1f
    /** The player itself, for placing the landscape sleeve within it. */
    var host: LayoutCoordinates? = null
    /** The landscape sleeve, as last placed. */
    var landscapeArt: LayoutCoordinates? = null
}

/**
 * One frame of the landscape sleeve's trip to the mini player: where it is
 * drawn in the player, and how small. See `landscapeDockPose`.
 */
private class LandscapeDockPose(val left: Float, val top: Float, val scale: Float)

/** The placeholder tile's corners — one shape, not a new one every frame it moves. */
private val TileShape = RoundedCornerShape(8.dp)

/** The endpoint of the ordinary sleeve, not the animated clip's current share. */
internal fun autoMixStaticSleeveShare(fullBleed: Boolean, settledShare: Float, revealing: Boolean): Float =
    if (!revealing) settledShare else if (fullBleed) 1f else 0f

/** The same bottom feather for the sleeve and a still drawn below the hero host. */
private fun Modifier.artworkBottomFade(shown: () -> Float, fraction: () -> Float): Modifier = drawWithContent {
    drawContent()
    val share = shown()
    if (share > 0f) {
        drawRect(
            brush = Brush.verticalGradient(
                colorStops = Array(FADE_CURVE_STOPS + 1) { i ->
                    val t = i / FADE_CURVE_STOPS.toFloat()
                    t to Color.Black.copy(alpha = 1f - share * smootherStep(t))
                },
                startY = size.height * (1f - fraction()),
                endY = size.height,
            ),
            blendMode = BlendMode.DstIn,
        )
    }
}

/** [content], for as long as [shown] says so. Asked in a scope of its own, which is the whole
 * point: the player's collapse thresholds flip partway through a moving sleeve, and read where the
 * gated thing sits — in the player's own body. */
@Composable
private fun WhileShown(shown: () -> Boolean, content: @Composable () -> Unit) {
    if (shown()) content()
}

/** Whether the full-bleed artwork switch is worth listing in Settings for a window this wide.
 * Public so the settings sheet can leave the switch out entirely where it would do nothing. */
fun fullBleedArtworkAvailable(windowWidth: Dp): Boolean =
    playerFillsWindow(windowWidth) || tabletSizedPlayer(windowWidth)

/**
 * Whether a player given the whole of a window this wide is still narrow enough
 * to run its artwork edge to edge.
 */
private fun playerFillsWindow(windowWidth: Dp): Boolean =
    windowWidth <= PLAYER_MAX_WIDTH + PLAYER_GUTTER * 2

/** Whether the player is tablet-sized — see [TABLET_PLAYER_MIN_WIDTH]. */
private fun tabletSizedPlayer(windowWidth: Dp): Boolean =
    windowWidth >= TABLET_PLAYER_MIN_WIDTH

/** Whether the player takes its landscape shape: the sleeve and the lyrics / output / queue row in
 * the left column, and the right column showing the credits and transport, the lyrics or the queue
 * — one of the three at a time. */
fun landscapePlayerAvailable(windowWidth: Dp, windowHeight: Dp): Boolean =
    windowWidth > windowHeight && windowWidth >= LANDSCAPE_PLAYER_MIN_WIDTH

/** The smallest window side from which a music video's full screen is a layout switched in place
 * rather than a turn of the screen: Android's large-screen line, past which it ignores an app's
 * orientation requests anyway. */
private val IN_PLACE_VIDEO_FULLSCREEN_MIN_SIDE = 600.dp

/** Whether a music video goes full screen where it stands — a tablet, an unfolded foldable — rather
 * than by turning the screen, as on a phone. Asked of the window's shorter side, so the answer
 * doesn't flip with the device. */
private fun videoFullscreenInPlace(windowWidth: Dp, windowHeight: Dp): Boolean =
    minOf(windowWidth, windowHeight) >= IN_PLACE_VIDEO_FULLSCREEN_MIN_SIDE

/** How long the player stands under the lyrics untouched before standing down. */
private const val LYRICS_CONTROLS_IDLE_MS = 5_000L
/** Default Spotify Canvas delay before its optional automatic collapse. */
private const val SPOTIFY_CANVAS_CONTROLS_IDLE_MS = 5_000L
/** One shared travel time keeps the deck, credits and stats moving as a unit. */
private const val SPOTIFY_CANVAS_CONTROLS_ANIMATION_MS = 420
/** The deck's fade back in on returning from lyrics or the queue. */
private const val PLAYER_DECK_FADE_IN_MS = 700
/** Shared top-only scrim transition for the Canvas lower deck. */
private const val SPOTIFY_DECK_TOP_FADE_FRACTION = 0.28f

// The lower glass and the controls use one piece of motion. Keeping the slide
// specification here prevents a busy frame from exposing slightly different
// timings between the surface and the player drawn over it.
private fun playerDeckSlideIn() = slideInVertically(
    animationSpec = tween(
        SPOTIFY_CANVAS_CONTROLS_ANIMATION_MS,
        easing = FastOutSlowInEasing,
    ),
    initialOffsetY = { it },
)

private fun playerDeckSlideOut() = slideOutVertically(
    animationSpec = tween(
        SPOTIFY_CANVAS_CONTROLS_ANIMATION_MS,
        easing = FastOutSlowInEasing,
    ),
    targetOffsetY = { it },
)

/** One lower-deck component, with one animation value owning both its pixels and the space it
 * occupies. */
@Composable
private fun SlidingPlayerDeck(
    visible: Boolean,
    reveal: Animatable<Float, AnimationVector1D>,
    modifier: Modifier = Modifier,
    fadeIn: () -> Boolean = { false },
    content: @Composable () -> Unit,
) {
    var mounted by remember { mutableStateOf(visible) }
    val alpha = remember { Animatable(1f) }

    LaunchedEffect(visible) {
        if (visible) {
            if (fadeIn() && reveal.value < 1f) {
                alpha.snapTo(0f)
                reveal.snapTo(1f)
                mounted = true
                // Slower than the slide, and linear: on FastOutSlowIn the deck
                // was most of the way up within a few frames and read as
                // simply being there.
                alpha.animateTo(
                    1f,
                    tween(PLAYER_DECK_FADE_IN_MS, easing = LinearEasing),
                )
            } else {
                // Hidden part-way through a fade: the slide starts from
                // wherever the height is, with the pixels whole again.
                alpha.snapTo(1f)
                mounted = true
                reveal.animateTo(
                    1f,
                    tween(
                        SPOTIFY_CANVAS_CONTROLS_ANIMATION_MS,
                        easing = FastOutSlowInEasing,
                    ),
                )
            }
        } else {
            reveal.animateTo(
                0f,
                tween(
                    SPOTIFY_CANVAS_CONTROLS_ANIMATION_MS,
                    easing = FastOutSlowInEasing,
                ),
            )
            mounted = false
        }
    }

    if (mounted) {
        Box(
            modifier = modifier
                .graphicsLayer {
                    this.alpha = alpha.value
                    // No buffer of its own to fade through: one would cut the
                    // glyphs' blend off from the backdrop, and they would jump
                    // brighter on the fade's last frame.
                    compositingStrategy = CompositingStrategy.ModulateAlpha
                }
                .layout { measurable, constraints ->
                    val placeable = measurable.measure(constraints.copy(minHeight = 0))
                    val animatedHeight = (placeable.height * reveal.value)
                        .roundToInt()
                        .coerceIn(constraints.minHeight, constraints.maxHeight)
                    layout(placeable.width, animatedHeight) {
                        // No second translation: the weighted sibling above moves
                        // this component's origin as its reported height changes.
                        placeable.placeRelative(0, 0)
                    }
                }
                // A hit target across the whole deck, gaps included. The queue and the lyrics are
                // laid out full height, running on behind the deck, and Compose hands a touch
                // nothing on top claims to whatever sits under it.
                .pointerInput(Unit) {
                    awaitPointerEventScope {
                        while (true) awaitPointerEvent()
                    }
                },
        ) {
            content()
        }
    }
}

/** Apple Music's Now Playing, closely: artwork that shrinks when paused, a hairline scrubber with
 * elapsed / remaining either side, oversized transport glyphs, a volume capsule flanked by speaker
 * icons, and lyrics / AirPlay / queue along the bottom. */
@Composable
@OptIn(ExperimentalHazeApi::class, ExperimentalHazeMaterialsApi::class)
fun NowPlayingScreen(
    song: Song,
    /** Who selected this track in the active Listen Together session. */
    playedBy: String? = null,
    isPlaying: Boolean,
    isLoading: Boolean,
    /** The playhead, read only where it is drawn — never here. Passed as the object rather than its
     * value because a value read at this level is a read in this function's own scope, and it
     * ticks twice a second: the whole player recomposed with it. */
    position: PlaybackPosition,
    durationMs: Long,
    /** A version switch (video vs audio-only), triggered from the player's
     * menu, is fetching and measuring the target cut. */
    audioVersionSwitching: Boolean,
    /** The player has just swapped this item to a higher-quality source. */
    qualityUpgraded: Boolean,
    queue: List<Song>,
    queueIndex: Int,
    hasPrevious: Boolean,
    hasNext: Boolean,
    repeatMode: Int,
    queueRepeatMode: Int = repeatMode,
    queuePresentationPending: Boolean = false,
    shuffleEnabled: Boolean,
    autoplayEnabled: Boolean,
    signedIn: Boolean,
    accountName: String?,
    likeStatus: LikeStatus,
    onToggleLike: () -> Unit,
    onPlayPause: () -> Unit,
    onNext: () -> Unit,
    onPrevious: () -> Unit,
    /** The live transport decision, including the receiver's position when casting. */
    previousRestarts: () -> Boolean,
    /** Read at dispatch so automatic advance cannot turn one swipe into two skips. */
    currentPlaybackSong: () -> Song?,
    /** A control the host has taken away was reached for anyway. The buttons are gone while a party
     * is locked, but a swipe has no button to remove — so the gesture answers instead of silently
     * doing nothing. */
    onBlockedControl: () -> Unit,
    onSeek: (Long) -> Unit,
    /** Seek to a fraction of the track, for the scrubber. Separate from [onSeek] because the
     * scrubber is the one caller that knows *where along the bar* it wants to go rather than a
     * time. */
    onSeekFraction: (Float) -> Unit,
    onToggleShuffle: () -> Unit,
    onCycleRepeat: () -> Unit,
    onToggleAutoplay: () -> Unit,
    onJumpTo: (Int) -> Unit,
    onRemoveFromQueue: (Int) -> Unit,
    onMoveInQueue: (Int, Int) -> Unit,
    /** A queue row started or stopped being dragged. Lets the caller tell a jam's party sync that a
     * reorder is in progress, so it can hold its publish until the row is dropped instead of
     * sending one for every neighbour the drag crosses. */
    onQueueDragActiveChange: (Boolean) -> Unit = {},
    onClearQueue: () -> Unit,
    onQueueSongMenu: (Int, Song) -> Unit = { _, _ -> },
    onQueueSwipeToQueue: suspend (Int, Song) -> Boolean = { _, _ -> false },
    queueUndoNotice: @Composable (HazeState) -> Unit = {},
    onQueueBulkAction: suspend (List<Song>, QueueBulkAction) -> Boolean = { _, _ -> false },
    onQueueRemoveEntries: suspend (List<QueueEntryIdentity>) -> Unit = {},
    onQueueAddAllToPlaylist: (List<Song>) -> Unit = {},
    /** The platform's Settings-backed AutoMix control, sized by the queue row. */
    queueAutoMixControl: (@Composable (Modifier) -> Unit)? = null,
    onOpenMenu: () -> Unit,
    onOpenAlbum: (String) -> Unit,
    /** Opens an artist's page. [browseId] is null for anyone but the lead credit: a track carries a
     * channel id for its main artist and nothing for the rest, so the host resolves those by
     * [name]. */
    onOpenArtist: (browseId: String?, name: String) -> Unit,
    /** Return to the queue-level page named by the caption above the player. */
    onOpenPlaybackSource: () -> Unit,
    /** Open Listen Together, from the party half of the output capsule. The player does not decide
     * whether it has to get out of the way first: the settings page it opens is drawn under the
     * player sheet, and closing the sheet is the caller's business. */
    onListenTogether: () -> Unit,
    lyrics: List<LyricLine>?,
    lyricsSource: LyricsSource?,
    lyricsProviderStates: Map<LyricsSource, LyricsProviderState>,
    onSelectLyricsProvider: (LyricsSource) -> Unit,
    lyricsUnavailable: Boolean,
    lyricsOffsetOpen: Boolean,
    onDismissLyricsOffset: () -> Unit,
    /** The width of the window the player is in — see [fullBleedArtworkAvailable]. */
    windowWidth: Dp,
    /** The window's height, alongside [windowWidth] — needed for exactly one thing: telling a
     * portrait window apart from a landscape one, in [landscapePlayerAvailable]. */
    windowHeight: Dp,
    /** Whether the host's ⋯ menu is up over the player. Like the player's own drawers it pauses a
     * canvas — see [overlayOpen]. */
    menuOpen: () -> Boolean = { false },
    /** Whether a full-screen Spotify Canvas is the player's picture. It keeps playing under the
     * host's ⋯ menu, so that menu blurs the player live rather than a still of it. */
    onLiveCanvasChanged: (Boolean) -> Unit = {},
    modifier: Modifier = Modifier,
) {
    val density = LocalDensity.current
    val haptics = rememberHaptics()

    // Remote tracks whose art lives inside the file resolve it here, once —
    // every surface below reads the same value rather than each triggering
    // its own extraction.
    val remoteArt = rememberRemoteArtworkUrl(song)
    // This is produced by the palette's existing 128 px decode and cache. It
    // samples the upper band rather than the whole sleeve because that is what
    // lies beneath the status bar when the player expands to full bleed.
    val artTopLuminance = rememberArtworkTopBandLuminance(remoteArt, ART_PX)
    val artworkStatusScrimAlpha = topBandScrimAlpha(artTopLuminance)

    // Media-player convention: the player always owns light status icons. The
    // top treatment below, rather than a window-flag flip per cover, provides
    // their contrast and stays visually stable through artwork transitions.
    StatusBarIcons(dark = false)
    // Composed only while the player is, so closing it brings the bar back.
    // The layout below reads [stableStatusBarInsets] and keeps its place.
    val hideStatusBar by PlayerSettings.hideStatusBar.collectAsStateWithLifecycle()
    HideStatusBar(hideStatusBar)

    // Kept local to the player: a modal player is not in the page's Haze
    // source tree, so it needs its own source for the same frosted material as
    // the bottom navigation pill.
    val playerHaze = remember { HazeState() }
    // Only sibling backdrop/list sources: queue actions never capture themselves.
    val queueHaze = remember { HazeState() }
    var showAudioPipeline by remember { mutableStateOf(false) }
    var showCast by remember { mutableStateOf(false) }
    var showAudioOutput by remember { mutableStateOf(false) }
    var showVideoQuality by remember { mutableStateOf(false) }
    var showLyricsProviders by remember { mutableStateOf(false) }
    // Gated on the Bluetooth permission the first time — see [rememberOutputPicker].
    val openAudioOutput = rememberOutputPicker { showAudioOutput = true }
    // Listening in a party whose host has taken the controls: the transport
    // keeps only play/pause, which from here moves this device alone.
    val controlsLocked = rememberControlsLocked()
    var showListenTogetherMembers by remember { mutableStateOf(false) }
    // Who's actually in the party is worth a look before the settings page —
    // see [ListenTogetherMembersSheet]. Only meaningful once there is a party
    // to show, so the pill and the caption fall back to [onListenTogether]
    // itself (create/join) when there isn't one.
    val openListenTogetherMembers: () -> Unit = { showListenTogetherMembers = true }

    val syncedLyricsEnabled by PlayerSettings.syncedLyrics.collectAsStateWithLifecycle()
    val hideLyricsPreview by PlayerSettings.hideLyricsPreview.collectAsStateWithLifecycle()
    val lyricsOffsetMs by PlayerSettings.lyricsOffsetMs.collectAsStateWithLifecycle()
    // A lambda, not a value: read by the lyric strip and panel in scopes of
    // their own, so a tick recomposes them and not the player around them.
    val lyricsPlayhead = rememberLyricPlayhead(position)
    val seekToLyric: (Long) -> Unit = { lineTimeMs ->
        onSeek(adjustedLyricsSeekTarget(lineTimeMs, lyricsOffsetMs))
    }
    val hidePlayerHandle by PlayerSettings.hidePlayerHandle.collectAsStateWithLifecycle()
    val disableBlendEffects by PlayerSettings.disableBlendEffects.collectAsStateWithLifecycle()
    // The lyric slot above the scrubber: the tallest line it holds — titleMedium's
    // own line box — and the 4dp each of them is padded by above and below.
    val lyricSlotHeight = with(density) {
        MaterialTheme.typography.titleMedium.lineHeight.takeIf { it.isSpecified }?.toDp() ?: 24.dp
    } + 8.dp
    val hideSongStatus by PlayerSettings.hideSongStatus.collectAsStateWithLifecycle()

    // Animated cover art: the looping video some labels publish alongside a
    // release, laid over the sleeve. A miss is the normal answer — see
    // CanvasRepository, which is also where the "is this actually the right
    // track" check lives.
    val spotifyCanvasAutoHide by PlayerSettings.spotifyCanvasAutoHide.collectAsStateWithLifecycle()
    val mixing by PlayerSettings.smartMixInProgress.collectAsStateWithLifecycle()
    // A music video plays its own picture where the sleeve is — see
    // [MusicVideoSurface] — and takes the place of any animated cover.
    val videoUnavailable by PlayerPlatform.host.musicVideoUnavailable.collectAsStateWithLifecycle()
    val videoMode = showsMusicVideo(song) && song.videoId !in videoUnavailable
    // Square video thumbnails: the picture takes the sleeve's own slot, cropped
    // to it, in place of the full-width box at the video's shape.
    val squareVideo = videoMode && VideoThumbnails.square
    val fullCanvasWindow = playerFillsWindow(windowWidth)
    val fullBleedArt by PlayerSettings.fullBleedArtwork.collectAsStateWithLifecycle()
    val vinylArtwork by PlayerSettings.vinylArtwork.collectAsStateWithLifecycle()
    val vinylBeatPulse by PlayerSettings.vinylBeatPulse.collectAsStateWithLifecycle()
    val vinylRingShine by PlayerSettings.vinylRingShine.collectAsStateWithLifecycle()
    val vinylArtworkGlow by PlayerSettings.vinylArtworkGlow.collectAsStateWithLifecycle()
    val vinylRippleRings by PlayerSettings.vinylRippleRings.collectAsStateWithLifecycle()
    val sessionCanvas = rememberCanvasArtwork(song)?.takeUnless { videoMode }
        ?.nowPlayingRendition(fullCanvasWindow)
    val coverEntry = remember(song.videoId, song.queueEntryId, queue, queueIndex) {
        coverOccurrence(song, queue, queueIndex)
    }
    // Whether the picture has a frame on screen; the still frame shows until then.
    var videoRendered by remember(song.videoId) { mutableStateOf(false) }
    // The picture's shape, read only at layout (see the sleeve's card rect), so
    // a new aspect re-lays the sleeve out without recomposing the player.
    val videoAspectState = PlayerPlatform.host.musicVideoAspect.collectAsStateWithLifecycle()
    // One rule for a music video on a phone: held upright it is the player,
    // sideways it is the whole screen. The full-screen buttons turn the phone's
    // screen rather than switching a layout.
    val screenOrientation = rememberScreenOrientation()
    // Whether a full-screen button turned the screen, which outlasts the video
    // that asked: the queue can move on to a song while it is still sideways.
    var fullscreenRequested by remember { mutableStateOf(false) }
    val sideways = landscapePlayerAvailable(windowWidth, windowHeight)
    val artworkGate = autoMixArtworkGate()
    val canvasPair = rememberAutoMixCanvasPair(coverEntry, queue, isPlaying, sideways, fullCanvasWindow, fullBleedArt, artworkGate)
    val pair = canvasPair.visual?.takeIf { artworkGate.allows(it.generation) && it.contains(coverEntry) }
    val promotedCanvas = canvasPair.promoted?.takeIf { it.incoming == coverEntry && !videoMode }
    // An outgoing Spotify Canvas fades back to its cover as the mix starts, well
    // before the reveal; the reveal then runs cover to cover. See [AutoMixCanvasPair.beginMix].
    val retiringCanvas = pair?.retiringClip?.takeIf { pair.started }
    val canvasRetire = remember { Animatable(0f) }
    LaunchedEffect(retiringCanvas?.url) {
        canvasRetire.snapTo(0f)
        if (retiringCanvas != null) {
            canvasRetire.animateTo(1f, tween(AUTOMIX_CANVAS_RETIRE_MS, easing = FastOutSlowInEasing))
        }
    }
    val canvasRetired by remember { derivedStateOf { canvasRetire.value >= 1f } }
    val canvasRetiring = retiringCanvas != null && !canvasRetired
    // Read from draw/update lambdas only, so the fade does not recompose the screen.
    val retiringCanvasAlpha: () -> Float = { 1f - canvasRetire.value }
    val canvas = if (pair?.started == true) {
        pair.pinnedClip ?: retiringCanvas.takeIf { canvasRetiring }
    } else promotedCanvas?.incomingClip ?: sessionCanvas
    val staticCanvasMix = pair?.started == true && !pair.liveOutgoing
    // The sleeve drawn as a turning vinyl disc. A clip or a music video is
    // its own picture and keeps its shape; the disc is for still sleeves.
    val vinylSleeve = vinylArtwork && !videoMode && canvas == null
    // A non-Spotify outgoing clip stops on its frame as the reveal begins.
    val freezeOutgoingCanvas = pair?.liveOutgoing == true && pair.freezeOutgoing
    val incomingFullWindow = !sideways && fullCanvasWindow && pair?.incomingClip?.source == CanvasSource.SPOTIFY
    LaunchedEffect(sideways) { if (!sideways) fullscreenRequested = false }
    // A tablet is the other way round: landscape is where it is usually held,
    // so the video stays in the player there as it does upright, and full
    // screen is a layout its buttons switch in place. Turning the screen isn't
    // on offer anyway — Android ignores orientation requests on large screens.
    val fullscreenInPlace = videoFullscreenInPlace(windowWidth, windowHeight)
    var inPlaceFullscreen by rememberSaveable { mutableStateOf(false) }
    LaunchedEffect(fullscreenInPlace, videoMode) {
        if (!fullscreenInPlace || !videoMode) inPlaceFullscreen = false
    }
    val videoFullscreen = videoMode && if (fullscreenInPlace) inPlaceFullscreen else sideways
    val enterFullscreen = {
        if (fullscreenInPlace) {
            inPlaceFullscreen = true
        } else {
            fullscreenRequested = true
            screenOrientation.landscape()
        }
    }
    val exitFullscreen = {
        if (fullscreenInPlace) {
            inPlaceFullscreen = false
        } else {
            fullscreenRequested = false
            screenOrientation.portrait()
        }
    }
    var canvasAspect by remember(canvas?.url) { mutableFloatStateOf(promotedCanvas?.incomingAspect ?: 0f) }
    // Whether the clip actually has a frame on screen right now, and one of them — used to blow
    // the sleeve out to the full-bleed hero treatment and to re-tint the backdrop off the clip's
    // own colours rather than the still sleeve's.
    val canvasRenderedState = remember(canvas?.url) { mutableStateOf(promotedCanvas?.incomingReady == true) }
    var canvasSurfaceRendered by canvasRenderedState
    val canvasRendered = canvasSurfaceRendered && !staticCanvasMix
    RememberDisplayedAutoMixCanvas(canvasPair, coverEntry, canvas, canvasRendered)
    var canvasFrame by remember(coverEntry, remoteArt, canvas?.url) { mutableStateOf<ImageBitmap?>(null) }
    val canvasOwnsAmbient = pair?.started != true
    val ambientCanvasKey = canvas?.url?.takeIf { canvasOwnsAmbient }?.let { Triple(coverEntry, remoteArt, it) }
    // Spotify's phone presentation starts with the full control deck over its
    // video. It leaves on a Canvas tap, or after the optional idle timeout.
    var spotifyCanvasControlsOpen by remember(canvas?.url) { mutableStateOf(true) }
    // How much of the still artwork the clip is covering, reported by the clip
    // itself. Read from a draw scope rather than in composition: it moves every
    // frame of the fade, and the still art it governs is an AsyncImage whose
    // request is rebuilt on each pass and so would not be skipped.
    val canvasCover = remember(canvas?.url) { mutableFloatStateOf(if (promotedCanvas?.incomingReady == true) 1f else 0f) }
    // What the main player stands on — see [PlayerTheme].
    val playerTheme by PlayerSettings.playerTheme.collectAsStateWithLifecycle()
    // Both meshes follow a playing clip's colours. The blurred still cover has
    // nothing to re-tint, and each read is a GPU readback.
    val tintsOffClip = playerTheme != PlayerTheme.SIMPLE
    // How often those colours are re-read — see CanvasArtworkPlayer's
    // refreshFrameEveryMs.
    val meshRefreshMs = MESH_REFRESH_MS.takeIf { tintsOffClip }

    val scrub = rememberPlayerScrub(song.videoId, position, durationMs)
    // Read by the scrubber itself — see [PlayerScrubber.shown].
    val shown: () -> Float = { scrub.shown(position.positionMs, durationMs) }
    // Back restarts the track rather than stepping back once it is a few
    // seconds in. Derived, so this scope hears about the playhead once, when
    // it crosses that point, rather than on every tick.
    val pastRestartPoint by remember(position) {
        derivedStateOf { position.positionMs > BACK_RESTARTS_AFTER_MS }
    }
    // The queue lives inside the player, Apple-style, rather than in a sheet. Read once when this
    // expanded-player instance is created.
    val restoredPlayerScreen = remember { PlayerSettings.lastPlayerScreen.value }
    var queueOpen by remember {
        mutableStateOf(restoredPlayerScreen == LastPlayerScreen.QUEUE)
    }
    var queueVisit by remember { mutableIntStateOf(0) }
    val queueSelection = remember { QueueSelectionState() }
    LaunchedEffect(queueOpen, controlsLocked) {
        if (!queueOpen || controlsLocked) queueSelection.clear()
    }
    var lyricsOpen by remember {
        mutableStateOf(restoredPlayerScreen == LastPlayerScreen.LYRICS)
    }
    val queueSlide = remember { mutableFloatStateOf(0f) }
    // Expensive, song-scoped preparation is deliberately staggered. The small
    // backdrop decode runs after the track hand-off has settled; lyrics and
    // queue are then composed offscreen on separate beats rather than all three
    // competing with the song change. Opening a panel early bypasses its wait.
    var playerPrewarmStage by remember(song.videoId) { mutableIntStateOf(0) }
    LaunchedEffect(song.videoId) {
        // The player only mounts when the mini bar expands, so these stages used to land
        // mid-transition: backdrop decode/blur at 600ms and lyrics/queue composition right after,
        // while the sheet spring was still moving.
        delay(1_100)
        playerPrewarmStage = 1 // 128px backdrop decode + CPU blur
        delay(700)
        playerPrewarmStage = 2 // lyrics layout
        delay(700)
        playerPrewarmStage = 3 // queue layout and initial scroll
    }
    // Whether the lyrics or queue list is actively mid-scroll. The player's own swipe gestures —
    // skip-by-drag and the dismiss band — are suppressed for as long as either is true.
    var lyricsScrolling by remember { mutableStateOf(false) }
    var queueScrolling by remember { mutableStateOf(false) }
    LaunchedEffect(lyricsOpen) { if (!lyricsOpen) lyricsScrolling = false }
    LaunchedEffect(queueOpen) { if (!queueOpen) queueScrolling = false }
    val panelScrolling = lyricsScrolling || queueScrolling
    var lyricsControlsOpen by remember {
        mutableStateOf(restoredPlayerScreen == LastPlayerScreen.LYRICS)
    }
    val karaokeFeature by PlayerSettings.karaokeFeature.collectAsStateWithLifecycle()
    // Each tap or slide on Karaoke's controls, which restarts the wait before they hide.
    var lyricsControlsTouches by remember { mutableIntStateOf(0) }
    var queueControlsOpen by remember { mutableStateOf(true) }
    var queuePaneMounted by remember { mutableStateOf(false) }
    LaunchedEffect(queueSelection.active) {
        // Leave it hidden on exit; the normal scroll-up reveal resumes then.
        if (queueSelection.active) queueControlsOpen = false
    }
    // Shared with Spotify's title placement below. The deck and credits must
    // read one clock: the weighted region changes size as this value moves, so
    // independently animating the title towards that moving target makes it
    // trail behind and overlap the deck on the way back in.
    val playerDeckReveal = remember { Animatable(1f) }
    val playerDeckSettledOpen by remember(playerDeckReveal) {
        derivedStateOf { playerDeckReveal.value >= 0.999f }
    }
    LaunchedEffect(lyricsOpen, queueOpen) {
        PlayerSettings.setLastPlayerScreen(
            when {
                lyricsOpen -> LastPlayerScreen.LYRICS
                queueOpen -> LastPlayerScreen.QUEUE
                else -> LastPlayerScreen.MAIN
            },
        )
        // A fresh visit always starts with the half player present. Scrolling
        // the queue can then dismiss it without this effect firing again.
        if (queueOpen) queueControlsOpen = true
    }
    // Change the panel and its controls in the same snapshot. Driving the
    // controls from a LaunchedEffect left one composed frame where lyrics were
    // open but the half-player was not, so every trip into lyrics briefly
    // started an exit animation and reversed it on the following frame.
    val openLyrics: () -> Unit = {
        lyricsControlsOpen = true
        lyricsOpen = true
        queueOpen = false
    }
    val closeLyrics: () -> Unit = {
        lyricsControlsOpen = false
        lyricsOpen = false
    }
    val toggleLyrics: () -> Unit = {
        if (lyricsOpen) closeLyrics() else openLyrics()
    }
    val toggleQueue: () -> Unit = {
        val opening = !queueOpen
        if (opening && lyricsOpen) queueSlide.floatValue = 1f
        // With the queue rather than after it, for the reason [openLyrics]
        // gives: left to the effect above, it was a second recomposition of
        // the whole player on the sleeve's first frame of moving.
        if (opening) {
            queueVisit++
            queueControlsOpen = true
        }
        queueOpen = opening
        if (opening) closeLyrics()
    }
    val lyricsLoadingLines = stringArrayResource(Res.array.lyrics_loading_lines)
    val lyricsLoadingText = remember(song.videoId) { lyricsLoadingLines.random() }
    val lyricsTranslation = rememberLyricsTranslation(
        trackId = song.videoId,
        lyrics = lyrics,
        lyricsSource = lyricsSource,
        lyricsUnavailable = lyricsUnavailable,
        loadingText = lyricsLoadingText,
        haptics = haptics,
    )
    // The drawer holding the finished card, set the moment Share is confirmed.
    // Nothing is drawn here: the picture is a bitmap and a canvas, which is the
    // phone's to make, so the request is handed down and the sheet comes back
    // through [PlayerHost.LyricsShareSheet].
    var lyricsShare by remember { mutableStateOf<LyricsShareRequest?>(null) }
    // The backdrop the lyrics and queue sit on, kept as it draws, so a shared
    // card carries the player's own background rather than a redrawing of it.
    val backdropLayer = rememberGraphicsLayer()
    val shareScope = rememberCoroutineScope()
    // Whether anything is up over the player: a drawer, a popup, the ⋯ menu.
    val currentMenuOpen by rememberUpdatedState(menuOpen)
    val currentLyricsOffsetOpen by rememberUpdatedState(lyricsOffsetOpen)
    val overlayOpen = remember {
        derivedStateOf {
            currentMenuOpen() || showAudioPipeline || showCast || showAudioOutput || showVideoQuality ||
                showLyricsProviders || showListenTogetherMembers || lyricsShare != null || currentLyricsOffsetOpen
        }
    }
    val lyricsShareEnabled = lyricsShareAvailable
    val lyricPicker = rememberLyricsPicker(
        song = song,
        lines = lyrics,
        subLines = lyricsTranslation.subLines,
        artworkUrl = remoteArt,
        haptics = haptics,
        onCard = { request ->
            shareScope.launch {
                val backdrop = runCatching { backdropLayer.toImageBitmap() }.getOrNull()
                lyricsShare = request.copy(backdrop = backdrop)
            }
        },
    )
    // A pick lives in the lyrics panel. Leaving it any way — the cover in the
    // header, a swipe, the queue — ends the pick, or its bar stays up over the
    // main player and keeps the transport hidden (see [SlidingPlayerDeck]).
    LaunchedEffect(lyricsOpen) {
        if (!lyricsOpen && lyricPicker.picking) lyricPicker.cancel()
    }
    // Nothing here resets [lyricsOpen] on a track change, deliberately.
    var showRevertCue by remember(song.videoId) { mutableStateOf(false) }
    LaunchedEffect(song.videoId, qualityUpgraded) {
        if (!qualityUpgraded) {
            showRevertCue = false
            return@LaunchedEffect
        }
        showRevertCue = true
        delay(REVERT_CUE_MS)
        showRevertCue = false
    }

    // Lyrics are meant to be read continuously, so hold off the device's normal screen timeout —
    // but only while the panel is actually up.
    KeepScreenOn(enabled = lyricsOpen)

    // Back out of full screen to the player, as its corner button does, rather
    // than past it to the mini player: with the phone lying flat no sensor
    // turns the screen back, so Home would be left sideways. First in this list
    // so anything opened over the video, such as its quality sheet, closes first.
    PlayerBackHandler(
        enabled = if (fullscreenInPlace) videoFullscreen else sideways && (videoMode || fullscreenRequested),
        onBack = exitFullscreen,
    )

    // Back out of the lyrics panel to the player, and only from the player itself out to the mini
    // player.
    PlayerBackHandler(enabled = lyricsOpen, onBack = closeLyrics)

    // Back out of the queue to the player.
    PlayerBackHandler(enabled = queueOpen) {
        if (queueSelection.active) queueSelection.clear() else queueOpen = false
    }

    // Registered ahead of the pipeline dialog's own handler below: the pipeline is now only ever
    // opened from the row at the bottom of this drawer, so it is always the topmost of the two
    // when both are up.
    PlayerBackHandler(enabled = showAudioOutput) { showAudioOutput = false }

    PlayerBackHandler(enabled = showVideoQuality) { showVideoQuality = false }

    PlayerBackHandler(enabled = showLyricsProviders) { showLyricsProviders = false }

    PlayerBackHandler(enabled = showListenTogetherMembers) { showListenTogetherMembers = false }

    PlayerBackHandler(enabled = showAudioPipeline) { showAudioPipeline = false }

    PlayerBackHandler(enabled = showCast) { showCast = false }

    PlayerBackHandler(enabled = lyricsOffsetOpen, onBack = onDismissLyricsOffset)

    // Both of these sit ahead of [lyricsOpen]'s own handler — see the note on
    // the queue above — because both are drawn *over* the panel rather than
    // instead of it: back should take away whichever of them is up and leave the
    // lyrics underneath exactly where the reader left them.
    PlayerBackHandler(enabled = lyricsShare != null) { lyricsShare = null }

    // Backing out of a pick drops the pick, not the panel: somebody who changed
    // their mind lands on the same verses they started from rather than having
    // to open the whole panel again.
    PlayerBackHandler(enabled = lyricPicker.picking) { lyricPicker.cancel() }

    // 0 = full sleeve, 1 = queue. Everything that moves reads off this.
    var queueDragging by remember { mutableStateOf(false) }
    // Bumped when a drag hands the value back, so the settle runs again even
    // though [queueOpen] may not have moved: a swipe that gave up short of
    // [QUEUE_CARRY_FRACTION] has to fall back to 0 just as surely as one that
    // carried has to finish reaching 1.
    var queueReleased by remember { mutableIntStateOf(0) }
    LaunchedEffect(queueOpen, queueDragging, queueReleased) {
        if (queueDragging) return@LaunchedEffect
        val target = if (queueOpen) 1f else 0f
        val from = queueSlide.floatValue
        if (from == target) return@LaunchedEffect
        animate(
            initialValue = from,
            targetValue = target,
            animationSpec = tween(
                durationMillis = (QUEUE_TRAVEL_MS * abs(target - from)).roundToInt(),
                easing = FastOutSlowInEasing,
            ),
        ) { value, _ -> queueSlide.floatValue = value }
    }

    // Horizontal fling anywhere on the player skips tracks; the artwork
    // follows the finger so the gesture has something to hold on to.
    val swipeThreshold = with(density) { 72.dp.toPx() }
    val infoScope = rememberCoroutineScope()
    val infoTransition = remember(infoScope) { SongInfoTransition(infoScope) }
    SideEffect { infoTransition.observe(song) }
    DisposableEffect(infoTransition) { onDispose { infoTransition.clear() } }
    // Where the finger has dragged the sleeve to, and the sleeve springing after it.
    val swipeSettle = remember { Animatable(0f) }
    val swipeTargets = remember { Channel<Float>(Channel.CONFLATED) }
    LaunchedEffect(swipeTargets) {
        for (target in swipeTargets) {
            val newest = swipeTargets.tryReceive().getOrNull() ?: target
            launch {
                if (newest != swipeSettle.targetValue) {
                    swipeSettle.animateTo(newest, spring(stiffness = Spring.StiffnessMediumLow))
                }
            }
        }
    }
    val setSwipeOffset: (Float) -> Unit = { swipeTargets.trySend(it) }

    // Signature Apple Music touch: the sleeve shrinks back while paused.
    val artScale by animateFloatAsState(
        targetValue = if (isPlaying) 1f else 0.86f,
        animationSpec = spring(
            dampingRatio = Spring.DampingRatioLowBouncy,
            stiffness = Spring.StiffnessLow,
        ),
        label = "artScale",
    )

    // The vinyl sleeve's turn, the mini player's way: one revolution every eight seconds while
    // playing, holding its angle the moment it pauses. Read only inside the sleeve's graphics
    // layer, so turning never recomposes the player.
    val reduceAnimationForVinyl by PlayerSettings.reduceAnimation.collectAsStateWithLifecycle()
    val vinylDock = LocalPlayerDock.current
    val vinylRotation = remember { Animatable(vinylDock?.vinylAngle ?: 0f) }
    LaunchedEffect(vinylSleeve, isPlaying, reduceAnimationForVinyl) {
        if (vinylSleeve && isPlaying && !reduceAnimationForVinyl) {
            while (true) {
                vinylRotation.animateTo(
                    targetValue = vinylRotation.value + 360f,
                    animationSpec = tween(durationMillis = 8_000, easing = LinearEasing),
                )
            }
        }
    }
    // The optional vinyl effects follow the disc's own rules: they run only on the still-sleeve
    // disc (never over a music video or an animated cover, where [vinylSleeve] is false), only
    // while playing, and not under reduce-animation.
    val vinylEffectsRunning = vinylSleeve && isPlaying && !reduceAnimationForVinyl
    val vinylPulse = remember { Animatable(1f) }
    LaunchedEffect(vinylEffectsRunning && vinylBeatPulse) {
        if (vinylEffectsRunning && vinylBeatPulse) {
            while (true) {
                vinylPulse.animateTo(
                    targetValue = 1.035f,
                    animationSpec = tween(durationMillis = 150, easing = FastOutSlowInEasing),
                )
                vinylPulse.animateTo(
                    targetValue = 1f,
                    animationSpec = tween(durationMillis = 350, easing = FastOutSlowInEasing),
                )
                delay(120)
            }
        } else {
            vinylPulse.animateTo(1f, tween(durationMillis = 220, easing = FastOutSlowInEasing))
        }
    }
    val vinylShineAngle = remember { Animatable(0f) }
    LaunchedEffect(vinylEffectsRunning && vinylRingShine) {
        if (vinylEffectsRunning && vinylRingShine) {
            while (true) {
                vinylShineAngle.animateTo(
                    targetValue = vinylShineAngle.value + 360f,
                    animationSpec = tween(durationMillis = 6_000, easing = LinearEasing),
                )
            }
        }
    }
    val vinylRipplePhase = remember { Animatable(0f) }
    LaunchedEffect(vinylEffectsRunning && vinylRippleRings) {
        if (vinylEffectsRunning && vinylRippleRings) {
            while (true) {
                vinylRipplePhase.snapTo(0f)
                vinylRipplePhase.animateTo(
                    targetValue = 1f,
                    animationSpec = tween(durationMillis = 2_400, easing = LinearEasing),
                )
            }
        }
    }
    val vinylRippleAlpha by animateFloatAsState(
        targetValue = if (vinylEffectsRunning && vinylRippleRings) 1f else 0f,
        animationSpec = tween(durationMillis = 300),
        label = "vinylRippleAlpha",
    )
    // Present when you arrive, out of the way once you are actually reading.
    val karaokeOn by PlayerSettings.karaokeEnabled.collectAsStateWithLifecycle()
    val karaokeStatus by PlayerSettings.karaokeStatus.collectAsStateWithLifecycle()
    val karaokePreparing = karaokeOn && karaokeStatus == KaraokeStatus.Preparing
    LaunchedEffect(
        lyricsOpen, lyricsControlsOpen, scrub.scrubbing, karaokePreparing, lyricsControlsTouches,
    ) {
        if (lyricsOpen && lyricsControlsOpen && !scrub.scrubbing && !karaokePreparing) {
            delay(LYRICS_CONTROLS_IDLE_MS)
            lyricsControlsOpen = false
        }
    }
    // How collapsed the sleeve is, whichever surface asked for it — one 420ms
    // ease for the queue and the lyrics both.
    val animatedCollapse = animateFloatAsState(
        targetValue = if (lyricsOpen || queueOpen) 1f else 0f,
        animationSpec = tween(durationMillis = 420, easing = FastOutSlowInEasing),
        label = "sleeveCollapse",
    )
    // A queue tap/drag already owns a 420ms progress value. Reusing it avoids driving this large
    // layout from two independent animations on every frame.
    val p: () -> Float = {
        val queueOwnsCollapse = !lyricsOpen &&
            (queueOpen || queueDragging || queueSlide.floatValue > 0.001f)
        if (queueOwnsCollapse) queueSlide.floatValue else animatedCollapse.value
    }
    val collapseStarted by remember { derivedStateOf { p() > 0f } }
    val collapseAtRest by remember { derivedStateOf { p() == 0f } }
    val collapsePastSettling by remember { derivedStateOf { p() >= 0.01f } }
    val collapsePastHalf by remember { derivedStateOf { p() >= 0.5f } }
    val collapseAlmostDone by remember { derivedStateOf { p() >= 0.999f } }
    val collapseDone by remember { derivedStateOf { p() >= 1f } }
    val queueShowing by remember { derivedStateOf { queueSlide.floatValue > 0.01f } }

    // Whether the sleeve has finished getting out of the way, and how far the panel that replaces
    // it has faded up since.
    val panelFade = remember {
        // Already up for a player opened onto a panel, as the animated value
        // this replaces started at its first target.
        Animatable(if (Snapshot.withoutReadObservation { collapseDone }) 1f else 0f)
    }
    LaunchedEffect(Unit) {
        snapshotFlow { collapseDone }.collectLatest { settled ->
            panelFade.animateTo(
                if (settled) 1f else 0f,
                tween(durationMillis = 200, easing = FastOutSlowInEasing),
            )
        }
    }
    // Full-bleed is a phone idiom. What the width has to rule out is a player running a foot wider
    // than the column of controls under it — edge to edge meaning "a picture, and separately some
    // controls" rather than "the artwork *is* the player".
    val spotifyCanvasOnPhone = canvas?.source == CanvasSource.SPOTIFY &&
        playerFillsWindow(windowWidth)
    // Spotify Canvas is the player background on a phone, independent of the still-art full-bleed
    // preference. Other providers and static artwork keep answering to that preference exactly as
    // before.
    val heroMode = !videoMode && !vinylSleeve && (
        spotifyCanvasOnPhone ||
            (fullBleedArt && playerFillsWindow(windowWidth))
        )

    // Whether there's a still image to blow out — a placeholder tile is a card or it is nothing,
    // and going full-bleed with one would just tint the top third of the screen.
    val sleeveArt = if (song.isVideo) song.artworkAt(ART_PX) ?: remoteArt else remoteArt
    val art = rememberPlayerArtwork(sleeveArt, trackKey = coverEntry ?: song.videoId)
    val autoMixCover = rememberAutoMixCover(coverEntry, art, artworkGate)
    val autoMixFrames = autoMixCover.framesFor(coverEntry, artworkGate)
    val heroIncomingStill = autoMixFrames?.incoming.takeIf {
        heroMode && pair?.liveOutgoing == true && !pair.liveIncoming
    }
    fun coverLoaded() = autoMixFrames != null || art.loaded
    // Sticky, unlike [PlayerArtwork.loaded]: the banner is the shape of the player rather than a
    // property of the track in it.
    var heroSettled by remember { mutableStateOf(lastHeroSettled) }
    // Listened for rather than keyed on. As keys, a clip's first frame — which
    // can land in the middle of the sleeve coming back out of a panel —
    // recomposed this whole screen to run a block that, every time after the
    // first, had nothing left to do.
    LaunchedEffect(art, coverEntry, canvasRenderedState, artworkGate) {
        if (heroSettled) return@LaunchedEffect
        snapshotFlow {
            autoMixCover.framesFor(coverEntry, artworkGate) != null || art.loaded || canvasRenderedState.value
        }.first { it }
        heroSettled = true
        lastHeroSettled = true
    }
    // The clip that gets the banner, if any. Hoisted because the sleeve keys
    // its opacity on exactly what is mounted here: both are decided in the same
    // composition pass, so the still art is whole again in the very frame the
    // clip goes, rather than a frame later with no artwork anywhere.
    val heroClip = canvas?.takeIf { heroMode && !collapsePastHalf }
    val spotifyCanvasFullscreen = spotifyCanvasOnPhone &&
        heroClip?.source == CanvasSource.SPOTIFY
    val spotifyCanvasPresentation = spotifyCanvasFullscreen && canvasRendered
    // The clip's player, which outlives [heroClip] by the second half of a collapse: mounted from
    // the moment the player is asked back, and let go of once the sleeve has settled into the
    // header.
    val heroClipMounted = canvas?.takeIf {
        heroMode && (!(lyricsOpen || queueOpen) || !collapseDone)
    }
    val clipFullscreen = spotifyCanvasOnPhone &&
        heroClipMounted?.source == CanvasSource.SPOTIFY
    val clipPortrait = !clipFullscreen &&
        heroClipMounted != null && canvasAspect > 0f && canvasAspect < 1f

    // The setting defaults on, restoring the five-second stand-down, but the
    // listener can keep the deck open indefinitely from Spotify integration.
    // Pausing or interacting with a continuous control suspends the countdown;
    // it starts fresh once playback/interaction resumes.
    LaunchedEffect(
        spotifyCanvasPresentation,
        spotifyCanvasControlsOpen,
        spotifyCanvasAutoHide,
        isPlaying,
        scrub.scrubbing,
        lyricsOpen,
        queueOpen,
        mixing,
    ) {
        if (!spotifyCanvasPresentation || !spotifyCanvasControlsOpen ||
            !spotifyCanvasAutoHide || !isPlaying || scrub.scrubbing ||
            lyricsOpen || queueOpen || mixing
        ) return@LaunchedEffect
        delay(SPOTIFY_CANVAS_CONTROLS_IDLE_MS)
        spotifyCanvasControlsOpen = false
    }

    // Returning from a subview, or regaining the TextureView after backgrounding,
    // is a fresh visit, so show the deck again before any optional countdown.
    LaunchedEffect(spotifyCanvasPresentation, lyricsOpen, queueOpen) {
        if (spotifyCanvasPresentation && !lyricsOpen && !queueOpen) {
            spotifyCanvasControlsOpen = true
        }
    }
    // A transition can begin while Canvas is standing alone. Restore and pin
    // the compact deck so both the outgoing and incoming song are identified;
    // normal tap/idle collapsing resumes as soon as the mix finishes.
    LaunchedEffect(spotifyCanvasPresentation, mixing) {
        if (spotifyCanvasPresentation && mixing) spotifyCanvasControlsOpen = true
    }
    // Whether the banner is the presentation at all: full-bleed is on, and there is something to
    // blow out.
    val settlingToSquare = !fullBleedArt && pair?.selectedStill == true && heroIncomingStill != null
    val heroT = animateFloatAsState(
        targetValue = if (
            // Latched first, so a clip coming and going isn't listened for
            // once the banner has settled — see [heroSettled].
            heroMode && (heroSettled || coverLoaded() || canvasRendered) &&
                !settlingToSquare
        ) 1f else 0f,
        // Keep the ordinary sleeve at the square endpoint after promotion, too.
        animationSpec = if (settlingToSquare) snap() else tween(durationMillis = 420, easing = FastOutSlowInEasing),
        label = "heroCanvas",
    )
    val spotifyChromeAlpha by animateFloatAsState(
        targetValue = if (!spotifyCanvasPresentation || spotifyCanvasControlsOpen) 1f else 0f,
        animationSpec = tween(durationMillis = 180, easing = FastOutSlowInEasing),
        label = "spotifyCanvasChrome",
    )
    // How tall that banner is, worked out down in the layout where the sleeve's
    // own geometry is known. Zero until the first measure, which is fine: there
    // is nothing to show that early either.
    var heroHeight by remember { mutableStateOf(0.dp) }
    var playerBounds by remember { mutableStateOf(IntSize.Zero) }
    var expandedSquare by remember { mutableStateOf(Rect.Zero) }
    // The bottom of a top-aligned, contained clip in the full-player view.
    // Use measured pixels and the decoded display aspect, never screen constants.
    fun canvasBottom(aspect: Float): Dp =
        if (aspect > 0f && aspect < 1f && playerBounds.width > 0 && playerBounds.height > 0) {
            val viewAspect = playerBounds.width.toFloat() / playerBounds.height
            val videoHeight = if (aspect >= viewAspect) playerBounds.width / aspect
                else playerBounds.height.toFloat()
            with(density) { videoHeight.toDp() }
        } else 0.dp
    // For the mounted clip — see [heroClipMounted].
    val clipBottom = if (clipPortrait) canvasBottom(canvasAspect) else 0.dp
    // Match the old hero's fade height in physical pixels, not its much larger
    // percentage of a portrait video. The mask ends at the real video bottom.
    fun clipFadeFraction(bottom: Dp): Float = if (bottom > 0.dp) {
        (heroHeight.value * HERO_FADE_FRACTION / bottom.value).coerceIn(0f, 1f)
    } else 0f
    val statusBarTop = stableStatusBarInsets().asPaddingValues().calculateTopPadding()
    // What sits between the status bar and the artwork: the drag strip. Read
    // in three places — the strip itself,
    // the scrim drawn over it and the banner's own height — which all have to
    // agree or the artwork and the credits under it move.
    val topStrip = DISMISS_STRIP_HEIGHT

    // The band of the player a vertical drag belongs to rather than to whatever is under it: from
    // the top of the artwork to the bottom of the credits, in root coordinates.
    var dismissBandTop by remember { mutableFloatStateOf(0f) }
    var dismissBandBottom by remember { mutableFloatStateOf(0f) }
    // The suppressing Column's own coordinates, to put a pointer's local
    // position into the same space as the two edges above.
    var dismissBandSpace by remember { mutableStateOf<LayoutCoordinates?>(null) }

    // Where the caption above the credits leads: the party for a track someone
    // else queued, the queue itself for a queue-built session, and otherwise
    // back to the album or playlist the session was started from.
    val openPlaybackOrigin: () -> Unit = {
        if (playedBy != null) {
            onListenTogether()
        } else if (song.playbackSourceType == PlaybackSourceType.QUEUE) {
            if (!queueOpen) queueVisit++
            queueOpen = true
            closeLyrics()
        } else {
            onOpenPlaybackSource()
        }
    }

    // Horizontal fling skips tracks. The portrait player hangs it on the whole
    // screen, the landscape one on the sleeve alone — the right column there is
    // full of horizontal sliders and a lyric list that should not be one stray
    // sideways drag away from changing the song.
    val startInfoDrag by rememberUpdatedState {
        infoTransition.beginDrag(
            song = song,
            next = songInfoNeighbour(queue, queueIndex, next = true, available = hasNext && !controlsLocked),
            // Freeze the preview decision for this gesture, not the transport's
            // existing release-time restart decision.
            previous = songInfoNeighbour(
                queue, queueIndex, next = false,
                available = !controlsLocked && !previousRestarts(),
            ),
        )
    }
    val releaseInfoDrag by rememberUpdatedState { total: Float ->
        val crossed = total <= -swipeThreshold || total >= swipeThreshold
        when {
            controlsLocked -> {
                infoTransition.cancelDrag()
                if (crossed) onBlockedControl()
            }
            total <= -swipeThreshold -> {
                haptics.play(Haptic.SkipNext)
                infoTransition.finishDrag(
                    next = true, currentSong = currentPlaybackSong, canSlide = { true }, action = onNext,
                )
            }
            total >= swipeThreshold -> {
                haptics.play(Haptic.SkipPrevious)
                infoTransition.finishDrag(
                    next = false, currentSong = currentPlaybackSong,
                    canSlide = { !previousRestarts() }, action = onPrevious,
                )
            }
            else -> infoTransition.cancelDrag()
        }
    }
    val skipSwipeGesture = Modifier.pointerInput(showAudioPipeline, showCast, panelScrolling, controlsLocked, queueOpen) {
        if (showAudioPipeline || showCast || panelScrolling || queueOpen) return@pointerInput
        var total = 0f
        var acceptsDrag = false
        detectHorizontalDragGestures(
            onDragStart = {
                total = 0f
                acceptsDrag = startInfoDrag()
            },
            onDragCancel = {
                if (!acceptsDrag) return@detectHorizontalDragGestures
                setSwipeOffset(0f)
                infoTransition.cancelDrag()
            },
            onDragEnd = {
                if (!acceptsDrag) return@detectHorizontalDragGestures
                releaseInfoDrag(total)
                setSwipeOffset(0f)
            },
            onHorizontalDrag = { _, delta ->
                if (!acceptsDrag) return@detectHorizontalDragGestures
                total += delta
                // Damped: it's a hint, not a drag-to-position.
                setSwipeOffset(total * 0.35f)
                infoTransition.dragBy(total)
            },
        )
    }

    // The scrubber's two halves, shared by both layouts so a drop point is held
    // the same way in each — see [PlayerScrub.pendingSeek].
    val scrubControlsLocked = rememberUpdatedState(controlsLocked)
    val onScrub: (Float) -> Unit = { fraction ->
        if (!scrubControlsLocked.value) PlayerPlatform.host.onAutoMixScrubIntent()
        scrub.drag(fraction)
    }
    val onScrubFinished: () -> Unit = {
        // On release only. Ticking the whole way along the bar turns a scrub
        // into a rattle, and the beat that matters is the one that says where
        // the playhead landed.
        haptics.play(Haptic.Select)
        scrub.release(onSeekFraction)
    }

    val queuePlaybackControls: @Composable () -> Unit = {
        QueuePlaybackControls(
            shuffleEnabled = shuffleEnabled,
            repeatMode = repeatMode,
            autoplayEnabled = autoplayEnabled,
            onToggleShuffle = onToggleShuffle,
            onCycleRepeat = onCycleRepeat,
            onToggleAutoplay = onToggleAutoplay,
            autoMixControl = queueAutoMixControl,
        )
    }

    // Lyrics, output and queue, with the output name under them — the row both
    // layouts end on, and the only thing in the landscape player's left column
    // besides the sleeve.
    val queueRepeatBadgePresence = rememberQueueRepeatBadgePresence(queueOpen, repeatMode, shuffleEnabled)
    val playerActions: @Composable () -> Unit = {
        PlayerActionRow(
            lyricsOpen = lyricsOpen,
            queueOpen = queueOpen,
            repeatMode = repeatMode,
            shuffleEnabled = shuffleEnabled,
            queueRepeatBadgePresence = queueRepeatBadgePresence,
            onToggleLyrics = toggleLyrics,
            onToggleQueue = toggleQueue,
            onOpenOutput = openAudioOutput,
            onListenTogether = onListenTogether,
            onOpenListenTogetherMembers = openListenTogetherMembers,
        )
        // Keep the current output caption visible in every state, except on
        // a phone on its side: its left column is only a phone's width tall,
        // and the sleeve needs that room more than the caption does. A
        // tablet's landscape has room for both.
        if (!(sideways && !fullscreenInPlace)) {
            // Tighter than it was: the transport dock above this row needs
            // the height more than the caption's gap does.
            Spacer(Modifier.height(12.dp))
            Box(
                modifier = Modifier.fillMaxWidth().height(20.dp),
                contentAlignment = Alignment.TopCenter,
            ) {
                OutputCaption(
                    accountName = accountName,
                    onOpenOutput = openAudioOutput,
                    onOpenMembers = openListenTogetherMembers,
                )
            }
        }
    }

    // The drawers and dialogs the player raises over itself. Mounted beside
    // whichever layout is on screen, by [FrostedPlayerFrame] — they are
    // overlays over the player, not part of any shape of it.
    val playerOverlays: @Composable () -> Unit = {
        if (showVideoQuality) {
            VideoQualitySheet(
                hazeState = playerHaze,
                onDismiss = { showVideoQuality = false },
            )
        }
        if (showAudioOutput) {
            AudioOutputSheet(
                hazeState = playerHaze,
                accountName = accountName,
                onDismiss = { showAudioOutput = false },
                onOpenPipeline = { showAudioPipeline = true },
                onOpenCast = { showCast = true },
            )
        }
        if (showLyricsProviders) {
            LyricsProviderSheet(
                hazeState = playerHaze,
                currentSource = lyricsSource,
                states = lyricsProviderStates,
                onSelect = onSelectLyricsProvider,
                onDismiss = { showLyricsProviders = false },
            )
        }
        if (showAudioPipeline) {
            AudioPipelineDialog(
                hazeState = playerHaze,
                isPlaying = isPlaying,
                onDismiss = { showAudioPipeline = false },
            )
        }
        if (showCast) {
            PlayerPlatform.host.CastDialog(
                hazeState = playerHaze,
                onDismiss = { showCast = false },
            )
        }
        if (showListenTogetherMembers) {
            ListenTogetherMembersSheet(
                hazeState = playerHaze,
                onDismiss = { showListenTogetherMembers = false },
                onManage = {
                    showListenTogetherMembers = false
                    onListenTogether()
                },
            )
        }
        if (lyricsOffsetOpen) {
            LyricsOffsetSheet(
                hazeState = playerHaze,
                onDismiss = onDismissLyricsOffset,
            )
        }
        lyricsShare?.let { request ->
            PlayerPlatform.host.LyricsShareSheet(
                hazeState = playerHaze,
                request = request,
                onDismiss = { lyricsShare = null },
            )
        }
        MixViewOverlay(hazeState = playerHaze)
    }

    // A landscape window — a tablet, or a phone on its side — takes an entirely different shape
    // from the portrait player below: two columns rather than one, see [landscapePlayerAvailable]
    // and [LandscapePlayerLayout].
    val landscape = sideways
    // Tablet-sized players use the full-cover blur in all three states, and so
    // does the phone under the simple theme — see the backdrop.
    val tabletArtworkBackdrop = tabletSizedPlayer(windowWidth)
    // Owned by the song-level player composition, not by any one screen state.
    // Opening lyrics/queue, and rotating into or out of landscape, therefore
    // reuse the same tiny pre-blurred bitmap instead of running a screen-sized
    // effect.
    val ambient = rememberAutoMixAmbient(coverEntry, remoteArt, artworkGate)
    val ambientBlurUrl = remoteArt ?: ambient.incoming?.resolvedUrl
    val blurSeed = ambient.incoming?.blur
    val blurSnapKey = rememberAmbientSnapKey(ambient.snapKey(blurSeed != null))
    val fullArtworkBlurImage = rememberFullArtworkBlurImage(
        imageUrl = ambientBlurUrl,
        artPx = ART_PX,
        seed = blurSeed,
        currentSelectionOnly = ambient.direct != null,
        prepare = playerTheme == PlayerTheme.SIMPLE || landscape || tabletArtworkBackdrop ||
            lyricsOpen || queueOpen || playerPrewarmStage >= 1,
    )
    val blurMix = ambient.mixFor(blurSeed != null)
    val heldBlurAvailable = remember(blurMix) {
        blurMix != null && (cachedFullArtworkBlur(blurMix.outgoingUrl) != null ||
            (coverEntry == blurMix.outgoing && fullArtworkBlurImage != null))
    }
    val blurAvailable = if (blurMix != null) heldBlurAvailable else
        ambient.direct != null || blurSeed != null || fullArtworkBlurImage != null
    // One movable Image node, not two backdrop call sites. Compose carries it
    // between the portrait and landscape players; only the cached bitmap
    // changes when the artwork preparation above completes for another song.
    val currentFullArtworkBlurImage = rememberUpdatedState(
        blurSeed ?: (if (ambient.cancelled) cachedFullArtworkBlur(ambientBlurUrl) else null) ?: fullArtworkBlurImage,
    )
    val currentBlurMix = rememberUpdatedState(blurMix)
    val currentBlurSnapKey = rememberUpdatedState(blurSnapKey)
    val currentBlurIsOutgoing = rememberUpdatedState(coverEntry == blurMix?.outgoing)
    val directBlur = rememberUpdatedState(ambient.direct != null)
    val fullArtworkBlurContent = remember {
        movableContentOf<Modifier> { backdropModifier ->
            key(currentBlurSnapKey.value) {
                FullArtworkBlurBackdrop(
                    currentFullArtworkBlurImage.value, backdropModifier,
                    currentBlurMix.value, currentBlurIsOutgoing.value,
                    immediate = directBlur.value,
                )
            }
        }
    }

    // Docking into the mini player — see [PlayerDock]. Both shapes of the
    // player take part: the portrait sleeve morphs into the cover (see the
    // sleeve), the landscape one is carried and scaled onto it (see
    // [landscapeDockPose]).
    val dock = LocalPlayerDock.current
    if (dock != null) {
        // Attached on first placement below rather than here: until then the
        // sheet's window may not have drawn anything, and the mini player's
        // cover is the only artwork on screen.
        DisposableEffect(dock) {
            onDispose { dock.attached = false }
        }
    }
    val dockFrame = remember { DockFrame() }
    // 1 with the player fully open, falling to 0 as the sheet reaches the mini player. Held at 1 —
    // the player exactly as it always was — with no dock, no cover to dock into, or before the
    // sheet's first placement has told this where on screen it is.
    val dockT: () -> Float = {
        if (dock == null) {
            1f
        } else {
            val open = dock.openFraction()
            if (dockFrame.anchor != null && dock.hasMiniArt()) open else 1f
        }
    }
    val docking: () -> Boolean = { dockT() < 1f }
    // The same, for composition: derived, so it recomposes the player twice a trip — as the sheet
    // leaves fully open and as it gets back — rather than on each frame between.
    val dockMoving by remember { derivedStateOf { docking() } }
    // The rest of the player gets out of the way a little ahead of the artwork,
    // so the cover lands on the bar rather than on a ghost of the player.
    val dockFade: () -> Float = { ((dockT() - DOCK_FADE_LEAD) / (1f - DOCK_FADE_LEAD)).coerceIn(0f, 1f) }
    val clipTransitionAlpha: () -> Float = { (1f - 2f * p()).coerceIn(0f, 1f) * dockFade() }

    // The clip's own frame, standing in for it while the sleeve moves — so opening, closing, and
    // collapsing into the lyrics or the queue carry the frame that was on screen rather than
    // swapping to the still cover and back.
    val stillClip = canvas?.takeIf { !clipFullscreen }
    val stillUrl = stillClip?.url
    fun still(): CanvasStill? = CanvasStills.current?.takeIf { it.url == stillUrl }
    // The moves the still is for. Not the drawers and popups, under which the
    // clip pauses but nothing moves.
    val stillMoving = collapseStarted || dockMoving || lyricsOpen || queueOpen || queueDragging
    val queueArtworkMoving by remember { derivedStateOf { queueSlide.floatValue > 0f } }
    val gestureArtwork = dockMoving || (!lyricsOpen && (queueDragging || queueOpen || queueArtworkMoving))
    val gesturePair = pair?.takeIf { it.usesGestureSleeve(gestureArtwork) }

    fun captureStandby(clip: CanvasArtwork): Boolean {
        val tracks = pair ?: return false
        return gestureArtwork && !collapseDone && tracks.incomingClip?.url == clip.url &&
            tracks.incomingReady && tracks.gestureIncoming == null
    }

    fun retainGestureStill(clip: CanvasArtwork, standby: Boolean, image: ImageBitmap?, position: Long) {
        val tracks = pair ?: return
        if (image == null || canvasPair.visual !== tracks) return
        val still = CanvasStill(clip.url, image, position)
        if (standby) {
            if (tracks.incomingClip?.url == clip.url && tracks.incomingReady) tracks.gestureIncoming = still
        } else if (tracks.pinnedClip?.url == clip.url) {
            tracks.gestureOutgoing = still
        }
    }

    // In-place promotion keeps the existing decoder. If the gesture is still
    // held, hand its last frame to the ordinary current-clip still path.
    SideEffect {
        val captured = promotedCanvas?.gestureIncoming ?: return@SideEffect
        if (gestureArtwork && captured.url == stillUrl) {
            CanvasStills.current = captured
            CanvasStills.fresh = true
        }
        promotedCanvas.gestureIncoming = null
    }
    // The hero TextureView sits behind the control/sleeve subtree. Move only the
    // frozen still pixels below that host; the live slot stays where it will be promoted.
    val staticHeroUnderlay = autoMixFrames?.takeIf { frames ->
        pair?.liveIncoming == true && pair.pinnedClip == null && frames.generation == pair.generation &&
            !canvasRetiring && !stillMoving && !overlayOpen.value &&
            (if (heroMode) heroHeight > 0.dp else incomingFullWindow && !expandedSquare.isEmpty)
    }?.base
    // Whether the still is on screen in the clip's place: while it moves, and
    // until the clip has painted the same frame again.
    fun stillTakesOver(): Boolean = still() != null && CanvasStills.fresh &&
        (collapseStarted || dockMoving || lyricsOpen || queueOpen || queueDragging || !canvasRendered)
    // A portrait still is the clip's whole picture, not the banner's square:
    // top-aligned across the player's width, as the clip is contained, and as
    // tall. Read off the still, which is there before a reopened clip knows
    // its own shape.
    fun stillBottomPx(): Float {
        val image = still()?.image ?: return 0f
        if (!heroMode || image.width >= image.height || playerBounds.width <= 0) return 0f
        return minOf(playerBounds.width * image.height / image.width.toFloat(), playerBounds.height.toFloat())
    }
    // The clip's dissolve, held at the banner's height in pixels — see [clipFadeFraction].
    fun sleeveStillBottomPx(): Float = if (heroIncomingStill != null || gesturePair != null) 0f else stillBottomPx()
    fun stillFadeFraction(): Float {
        val bottom = sleeveStillBottomPx()
        if (bottom <= 0f) return HERO_FADE_FRACTION
        return (with(density) { heroHeight.toPx() } * HERO_FADE_FRACTION / bottom).coerceIn(0f, 1f)
    }
    // Where a clip starts, read once as it mounts — see each — from its still,
    // so the first frame it paints is the one already on screen.
    fun stillAtMount(): CanvasStill? = Snapshot.withoutReadObservation { still() }
    val onStillCaptured: (ImageBitmap?, Long) -> Unit = { image, position ->
        val url = stillClip?.url
        if (image != null && url != null) {
            CanvasStills.current = CanvasStill(url, image, position)
            CanvasStills.fresh = true
        } else {
            CanvasStills.current = null
        }
    }
    val onClipResumed: () -> Unit = { CanvasStills.fresh = false }
    // The sleeve, drawn over the faded player while it docks — see the sleeve.
    val sleeveLayer = rememberGraphicsLayer()

    // The player's own end of the docking, for whichever shape it takes: where
    // it sits on screen, the fade, and the artwork drawn over that fade.
    val dockHost: Modifier = Modifier
        .then(
            if (dock != null) {
                Modifier.onGloballyPositioned { coordinates ->
                    dockFrame.host = coordinates
                    // Where the player would be fully open, on screen: its position now, less the
                    // sheet's offset that placed it there. Constant for the life of the sheet, and
                    // that plus the offset of any later frame is where the player is in that
                    if (dockFrame.anchor != null && dockFrame.anchorFor == coordinates.size) {
                        return@onGloballyPositioned
                    }
                    val offset = dock.offset() ?: return@onGloballyPositioned
                    dockFrame.anchorFor = coordinates.size
                    dockFrame.anchor = coordinates.positionOnScreen() - Offset(0f, offset.toInt().toFloat())
                    if (!dock.attached) dock.attached = true
                }
            } else {
                Modifier
            },
        )
        // Outside the fade below, so the artwork is the one thing on the
        // player that doesn't fade on its way to the bar. Drawn on top of
        // everything while it travels, as the one thing still moving.
        .drawWithContent {
            drawContent()
            if (docking()) {
                translate(dockFrame.portalLeft, dockFrame.portalTop) {
                    val portalScale = dockFrame.portalScale
                    scale(portalScale, portalScale, pivot = Offset.Zero) { drawLayer(sleeveLayer) }
                }
            }
        }
        // Never quite zero while docking. A layer at alpha 0 is skipped outright, children and all
        // — and the sleeve records itself for the draw above from inside it, so for the last
        // stretch of the way home the cover went on being drawn from a stale recording.
        .graphicsLayer { alpha = if (docking()) dockFade().coerceAtLeast(DOCK_FADE_FLOOR) else 1f }

    // The ⋯ menu's frost for the drawers and popups over the player — see
    // [FrostedPlayerFrame], which records the player for it and draws them
    // beside it. None under "reduce dynamic blur": the panels go opaque, and a
    // recording nothing reads is the cost that setting exists to remove.
    val reportLiveCanvas by rememberUpdatedState(onLiveCanvasChanged)
    LaunchedEffect(spotifyCanvasPresentation) { reportLiveCanvas(spotifyCanvasPresentation) }
    DisposableEffect(Unit) { onDispose { reportLiveCanvas(false) } }
    val frostOff by PlayerSettings.reduceDynamicBlur.collectAsStateWithLifecycle()
    val frost = if (frostOff) null else PlayerPlatform.host.rememberPlayerFrost()
    FrostedPlayerFrame(
        modifier = modifier,
        // Off where a music video is the backdrop: it can go bright under the
        // controls. On over a Canvas: the controls only show with its dim and
        // glass deck up, so the glyphs blend into the blurred, darkened clip.
        // And off everywhere with "Disable blend effects".
        chrome = !disableBlendEffects && !videoFullscreen,
        softened = !spotifyCanvasPresentation &&
            (playerTheme == PlayerTheme.DEFAULT || playerTheme == PlayerTheme.LEGACY),
        frost = frost,
        live = spotifyCanvasPresentation,
        // Not the host's ⋯ menu: that takes its own still, of everything.
        overlayOpen = { overlayOpen.value && !currentMenuOpen() },
        overlays = playerOverlays,
    ) {
        if (videoFullscreen) {
            val versionAligning by PlayerSettings.versionAlignmentInProgress.collectAsStateWithLifecycle()
            val transitionWindow by PlayerSettings.smartTransitionWindow.collectAsStateWithLifecycle()
            Box(modifier = Modifier.fillMaxSize().then(dockHost)) {
                FullscreenVideoPlayer(
                    song = song,
                    isPlaying = isPlaying,
                    artRequest = art.request,
                    rendered = videoRendered,
                    onRenderedChanged = { videoRendered = it },
                    onExitFullscreen = exitFullscreen,
                    onOpenQuality = { showVideoQuality = true },
                    scrubber = {
                        PlayerScrubber(
                            shown = shown,
                            durationMs = durationMs,
                            loading = versionAligning || audioVersionSwitching,
                            mixing = mixing && !scrub.scrubbing,
                            transitionWindow = transitionWindow
                                ?.takeIf { !scrub.scrubbing && it.end > it.start }
                                ?.let { it.start..it.end },
                            onScrub = onScrub,
                            onScrubFinished = onScrubFinished,
                            wavy = true,
                            isPlaying = isPlaying,
                        ) {
                            PlaybackQualityLabel(
                                song = song,
                                isLoading = isLoading,
                                modifier = Modifier
                                    .align(Alignment.Center)
                                    .padding(horizontal = 8.dp),
                            )
                        }
                    },
                    transport = {
                        TransportRow(
                            isPlaying = isPlaying,
                            isLoading = isLoading || audioVersionSwitching,
                            previousEnabled = !controlsLocked && (hasPrevious || pastRestartPoint),
                            nextEnabled = !controlsLocked && hasNext,
                            onPrevious = onPrevious,
                            onPlayPause = onPlayPause,
                            onNext = onNext,
                            compact = true,
                        )
                    },
                )
            }
        } else if (landscape) {
            // Paused always wins outright over a scrub in progress — see
            // [ARTWORK_PAUSE_SHRINK_SCALE].
            val landscapeArtScale by animateFloatAsState(
                targetValue = when {
                    !isPlaying -> ARTWORK_PAUSE_SHRINK_SCALE
                    scrub.scrubbing -> ARTWORK_DRAG_SHRINK_SCALE
                    else -> ARTWORK_EXPANDED_SCALE
                },
                animationSpec = tween(durationMillis = ARTWORK_SCALE_DURATION_MS, easing = ArtworkScaleEasing),
                label = "landscapeArtworkScale",
            )
            val versionAligning by PlayerSettings.versionAlignmentInProgress.collectAsStateWithLifecycle()
            val transitionWindow by PlayerSettings.smartTransitionWindow.collectAsStateWithLifecycle()
            val panelOpen = lyricsOpen || queueOpen

            // Where the sleeve is drawn this frame on its way to or from the mini player's cover,
            // or null when it can't be worked out.
            fun landscapeDockPose(): LandscapeDockPose? {
                if (dock == null) return null
                val t = dockT()
                val mini = dock.miniArtOnScreen() ?: return null
                val anchor = dockFrame.anchor ?: return null
                val host = dockFrame.host?.takeIf { it.isAttached } ?: return null
                val sleeve = dockFrame.landscapeArt?.takeIf { it.isAttached } ?: return null
                val offset = (dock.offset() ?: return null).toInt().toFloat()
                val travel = dock.sheetTravel.takeIf { it > 0f } ?: return null
                if (sleeve.size.width <= 0) return null
                val open = Rect(
                    offset = anchor + host.localPositionOf(sleeve, Offset.Zero),
                    size = Size(sleeve.size.width.toFloat(), sleeve.size.height.toFloat()),
                )
                val ride = ((mini.top - open.top) / travel).coerceIn(0f, 1f)
                val rect = lerp(mini, open.translate(0f, offset * ride), t)
                // In the player's own pixels, where it sits this frame.
                return LandscapeDockPose(
                    left = rect.left - anchor.x,
                    top = rect.top - anchor.y - offset,
                    scale = rect.width / open.width,
                )
            }
            // The sleeve's corner as laid out, rounding off into the cover's as it
            // lands. Laid out at full size and drawn scaled, so asked for as the
            // radius that comes out right once it has been scaled.
            val landscapeArtShape: () -> Shape = {
                val t = dockT()
                if (vinylSleeve && (dock == null || t >= 1f)) {
                    CircleShape
                } else if (dock == null || t >= 1f) {
                    dockFrame.cornerShape(LANDSCAPE_ART_CORNER)
                } else {
                    val scale = landscapeDockPose()?.scale?.takeIf { it > 0f } ?: 1f
                    dockFrame.cornerShape(lerp(dock.miniArtCorner(), LANDSCAPE_ART_CORNER, t) / scale)
                }
            }

            Box(modifier = Modifier.fillMaxSize().then(dockHost)) {
                LandscapePlayerLayout(
                    pane = when {
                        lyricsOpen -> PlayerPane.Lyrics
                        queueOpen -> PlayerPane.Queue
                        else -> PlayerPane.Main
                    },
                    background = { backgroundModifier ->
                        // The whole screen is the sheets' frost source: there is
                        // no full-bleed banner here to be it instead.
                        fullArtworkBlurContent(
                            backgroundModifier
                                .recordBackdrop(backdropLayer)
                                .hazeSource(playerHaze)
                                .then(if (!frostOff) Modifier.hazeSource(queueHaze, zIndex = -1f) else Modifier),
                        )
                    },
                    artwork = { artworkModifier ->
                        LandscapeArtwork(
                            art = art,
                            autoMixFrames = autoMixFrames,
                            artLoaded = coverLoaded(),
                            canvas = canvas,
                            canvasPair = pair,
                            canvasRendered = canvasRendered,
                            isPlaying = isPlaying,
                            onCanvasRenderedChange = { canvasSurfaceRendered = it },
                            hideCanvas = staticCanvasMix,
                            hiddenCanvasAlpha = { if (canvasRetiring) retiringCanvasAlpha() else 0f },
                            freezeCanvas = freezeOutgoingCanvas,
                            transitionAlpha = dockFade,
                            transitionStill = { still()?.image },
                            transitionStillVisible = { dockMoving && stillTakesOver() },
                            captureStill = dockMoving,
                            onStillCaptured = onStillCaptured,
                            onClipResumed = onClipResumed,
                            // A clip decoding behind a player on its way to the
                            // bar is work nobody sees — see [dockMoving].
                            pausedForTransition = dockMoving || overlayOpen.value,
                            sleeveShape = landscapeArtShape,
                            // Let go of on the way to the mini player, whose
                            // cover sits flat in its bar.
                            shadowFraction = dockT,
                            modifier = artworkModifier
                                .then(
                                    if (dock != null) {
                                        Modifier.onGloballyPositioned { dockFrame.landscapeArt = it }
                                    } else {
                                        Modifier
                                    },
                                )
                                // While it docks the sleeve is drawn by the player
                                // itself, over everything and outside the player's
                                // fade — see [dockHost] — at the place and size
                                // [landscapeDockPose] gives it.
                                .drawWithContent {
                                    val pose = if (docking()) landscapeDockPose() else null
                                    if (pose != null) {
                                        dockFrame.portalLeft = pose.left
                                        dockFrame.portalTop = pose.top
                                        dockFrame.portalScale = pose.scale
                                        sleeveLayer.record { this@drawWithContent.drawContent() }
                                    } else {
                                        if (docking()) {
                                            // Nowhere to fly to this frame: the
                                            // portal draws nothing rather than a
                                            // stale copy.
                                            dockFrame.portalScale = 0f
                                        }
                                        drawContent()
                                    }
                                }
                                .then(skipSwipeGesture)
                                .graphicsLayer {
                                    // The paused shrink and the swipe nudge are
                                    // let go of on the way, as the portrait
                                    // sleeve's are: the cover does neither.
                                    val t = dockT()
                                    val scale = if (t >= 1f) landscapeArtScale else 1f + (landscapeArtScale - 1f) * t
                                    scaleX = scale
                                    scaleY = scale
                                    translationX = if (t >= 1f) swipeSettle.value else swipeSettle.value * t
                                }
                                // With a panel up the sleeve is the way back to
                                // the player, as the portrait thumbnail is.
                                .clickable(
                                    enabled = panelOpen,
                                    interactionSource = remember { MutableInteractionSource() },
                                    indication = null,
                                ) {
                                    queueOpen = false
                                    closeLyrics()
                                },
                        ) {
                            // A music video where the window doesn't make it the whole screen — a
                            // tablet held sideways: the picture takes the sleeve's own square,
                            // letterboxed in black (or cropped to it, under square video
                            if (videoMode) {
                                WhileShown({ !docking() }) {
                                    Box(
                                        modifier = Modifier
                                            .fillMaxSize()
                                            .graphicsLayer {
                                                shape = landscapeArtShape()
                                                clip = true
                                            }
                                            .background(Color.Black),
                                    ) {
                                        if (!videoRendered) VideoLoadingBackdrop(Modifier.fillMaxSize())
                                        MusicVideoSurface(
                                            videoId = song.videoId,
                                            fit = !squareVideo,
                                            onRenderedChanged = { videoRendered = it },
                                            modifier = Modifier.fillMaxSize(),
                                        )
                                        if (!panelOpen) {
                                            VideoCornerControls(
                                                fullscreen = false,
                                                onToggleFullscreen = enterFullscreen,
                                                onOpenQuality = { showVideoQuality = true },
                                                modifier = Modifier
                                                    .align(Alignment.TopEnd)
                                                    .padding(8.dp),
                                            )
                                        }
                                    }
                                }
                            }
                            // The stats belong to the player, not to the sleeve, so
                            // they leave it along with the rest of the player.
                            SleeveNerdStats(
                                song = song,
                                modifier = Modifier
                                    .align(Alignment.BottomCenter)
                                    .offset(y = BEST_PART_DROP)
                                    .padding(horizontal = 10.dp, vertical = 8.dp)
                                    // Faded with the player rather than flown with
                                    // the sleeve: the cover in the bar has none.
                                    .graphicsLayer { alpha = if (panelOpen) 0f else dockFade() },
                                bestPart = { BestPartPill(song, position, playerHaze, onSeek, overlayOpen = { overlayOpen.value }) },
                            )
                        }
                    },
                    actions = playerActions,
                    mainPane = { compact ->
                        LandscapeMainPane(
                            compact = compact,
                            caption = if (hideSongStatus) null else playbackOriginText(song, playedBy),
                            onOpenCaption = openPlaybackOrigin,
                            credits = {
                                LandscapeCredits(
                                    song = song,
                                    infoTransition = infoTransition,
                                    signedIn = signedIn,
                                    likeStatus = likeStatus,
                                    showRevertCue = showRevertCue,
                                    onToggleLike = onToggleLike,
                                    onOpenMenu = onOpenMenu,
                                    onOpenAlbum = onOpenAlbum,
                                    onOpenArtist = onOpenArtist,
                                    iconSize = 25.dp,
                                )
                            },
                            lyricStrip = if (syncedLyricsEnabled && !hideLyricsPreview) {
                                {
                                    CurrentLyricStrip(
                                        lines = lyricsTranslation.displayedLyrics,
                                        trackKey = song.videoId,
                                        playhead = lyricsPlayhead,
                                        isPlaying = isPlaying && position.advancing,
                                        durationMs = durationMs,
                                        lyricsUnavailable = lyricsUnavailable,
                                        loadingText = lyricsLoadingText,
                                        onClick = openLyrics,
                                    )
                                }
                            } else {
                                null
                            },
                            scrubber = {
                                Column {
                                StreamStatsLine(song)
                                PlayerScrubber(
                                    shown = shown,
                                    durationMs = durationMs,
                                    loading = versionAligning || audioVersionSwitching,
                                    mixing = mixing && !scrub.scrubbing,
                                    transitionWindow = transitionWindow
                                        ?.takeIf { !scrub.scrubbing && it.end > it.start }
                                        ?.let { it.start..it.end },
                                    onScrub = onScrub,
                                    onScrubFinished = onScrubFinished,
                                    wavy = true,
                                    isPlaying = isPlaying,
                                ) {
                                    PlaybackQualityLabel(
                                        song = song,
                                        isLoading = isLoading,
                                        modifier = Modifier
                                            .align(Alignment.Center)
                                            .padding(horizontal = 8.dp),
                                    )
                                }
                                }
                            },
                            transport = {
                                TransportRow(
                                    isPlaying = isPlaying,
                                    isLoading = isLoading || audioVersionSwitching,
                                    previousEnabled = !controlsLocked &&
                                        (hasPrevious || pastRestartPoint),
                                    nextEnabled = !controlsLocked && hasNext,
                                    onPrevious = onPrevious,
                                    onPlayPause = onPlayPause,
                                    onNext = onNext,
                                    compact = compact,
                                    animationsActive = !panelOpen,
                                )
                            },
                            // No volume bar in any layout; hardware keys and the output sheet own the level.
                            volume = null,
                        )
                    },
                    lyricsPane = {
                        LandscapeLyricsPane(
                            hasLyrics = lyricsTranslation.displayedLyrics.isNotEmpty(),
                            placeholder = if (lyricsUnavailable) {
                                stringResource(Res.string.lyrics_not_available)
                            } else {
                                lyricsLoadingText
                            },
                            status = lyricsTranslation.status,
                            onStatusClick = { showLyricsProviders = true },
                            picking = lyricPicker.picking,
                            pickBar = {
                                LyricsPickBar(
                                    shareEnabled = lyricPicker.picks.isNotEmpty() &&
                                        !lyricPicker.overBudget,
                                    onCancel = lyricPicker.cancel,
                                    onShare = lyricPicker.share,
                                    hazeState = queueHaze,
                                )
                            },
                            romanizationToggle = {
                                LyricsToggles(lyricsTranslation, lyrics, karaokeFeature, left = true)
                            },
                            translationToggle = {
                                LyricsToggles(lyricsTranslation, lyrics, karaokeFeature, left = false)
                            },
                        ) { panelModifier ->
                            LyricsTranslationMotion(
                                trigger = lyricsTranslation.transition,
                                reduceMotion = lyricsTranslation.reduceMotion,
                                modifier = panelModifier,
                            ) { particleProgress ->
                                // [controlsOpen] is a constant `true`: that flag exists because
                                // the portrait player hides its transport behind the lyrics and
                                // needs a tap to bring it back.
                                LyricsPanel(
                                    lines = lyrics.orEmpty(),
                                    subLines = lyricsTranslation.subLines,
                                    trackKey = song.videoId,
                                    playhead = lyricsPlayhead,
                                    looking = !lyricsUnavailable,
                                    isPlaying = isPlaying && position.advancing,
                                    onSeekToLine = seekToLyric,
                                    controlsOpen = true,
                                    onRevealControls = {},
                                    onHideControls = {},
                                    translationProgress = particleProgress,
                                    canPick = lyricsShareEnabled,
                                    picking = lyricPicker.picking,
                                    picked = lyricPicker.picks,
                                    onPickLine = lyricPicker.pick,
                                    onTogglePick = lyricPicker.toggle,
                                    centerFocus = true,
                                    modifier = Modifier.fillMaxSize(),
                                )
                            }
                        }
                    },
                    queuePane = {
                        InlineQueue(
                            queue = queue,
                            currentIndex = queueIndex,
                            autoplayEnabled = autoplayEnabled,
                            controlsLocked = controlsLocked,
                            hazeState = queueHaze,
                            onJumpTo = onJumpTo,
                            onRemove = onRemoveFromQueue,
                            onMove = onMoveInQueue,
                            onClear = onClearQueue,
                            onSongMenu = onQueueSongMenu,
                            onDragActiveChange = onQueueDragActiveChange,
                            onSwipeToQueue = onQueueSwipeToQueue,
                            gesturesEnabled = queueOpen && !lyricsOpen && !queueDragging,
                            undoNotice = queueUndoNotice,
                            selection = queueSelection,
                            onBulkAction = onQueueBulkAction,
                            onRemoveSelected = onQueueRemoveEntries,
                            modifier = Modifier.fillMaxSize(),
                            onAddAllToPlaylist = onQueueAddAllToPlaylist,
                            playbackControls = queuePlaybackControls,
                            repeatMode = queueRepeatMode,
                            presentationPending = queuePresentationPending,
                            queueVisit = queueVisit,
                        )
                    },
                )
            }
        } else {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .onSizeChanged { playerBounds = it }
                    .then(dockHost)
                    .background(Color.Black),
            ) {
                // Three themes, one rule between them: a full-screen Spotify Canvas is its own
                // backdrop until a panel opens.
                val legacyMeshBackdrop = !tabletArtworkBackdrop && !spotifyCanvasPresentation &&
                    playerTheme == PlayerTheme.LEGACY
                val artworkMeshBackdrop = !tabletArtworkBackdrop && playerTheme == PlayerTheme.DEFAULT
                val fullArtworkBackdropAlpha by animateFloatAsState(
                    targetValue = if (
                        !legacyMeshBackdrop &&
                        (tabletArtworkBackdrop || blurAvailable) &&
                        (!spotifyCanvasPresentation || lyricsOpen || queueOpen) &&
                        (!artworkMeshBackdrop || lyricsOpen || queueOpen)
                    ) 1f else 0f,
                    animationSpec = tween(durationMillis = 360, easing = FastOutSlowInEasing),
                    label = "fullArtworkBackdropCrossfade",
                )
                // One layer for all three, recorded for a shared lyrics card. And a source of the
                // player's frost, under the sleeve and the clip: the banner dissolves into this
                // towards its bottom edge, and glass over that stretch.
                Box(
                    Modifier
                        .fillMaxSize()
                        .recordBackdrop(backdropLayer)
                        .hazeSource(playerHaze, zIndex = -1f),
                ) {
                    if (legacyMeshBackdrop) {
                        // v1.5's backdrop, restored verbatim: no seam, because the blobs
                        // are not anchored to anything on screen — they fill the player and
                        // the artwork simply sits on top of them. Keyed on the track, so
                        // they drift when the player opens and on every skip, then rest.
                        LegacyMeshBackdrop(
                            ambient = ambient,
                            entry = coverEntry,
                            imageUrl = remoteArt,
                            canvasFrame = { canvasFrame.takeIf { canvasOwnsAmbient } },
                            canvasKey = ambientCanvasKey,
                            trackKey = song.videoId,
                            modifier = Modifier
                                .then(if (!frostOff) Modifier.hazeSource(queueHaze, zIndex = -1f) else Modifier)
                                .graphicsLayer { alpha = 1f - fullArtworkBackdropAlpha },
                        )
                    }
                    if (artworkMeshBackdrop) {
                        // Hung from where the picture stops, so the screen carries on in the
                        // colours the artwork ended in: the banner's bottom edge, or a portrait
                        // clip's or its still's.
                        PlayerMeshBackdrop(
                            ambient = ambient,
                            entry = coverEntry,
                            trackKey = song.videoId,
                            imageUrl = remoteArt,
                            canvasFrame = { canvasFrame.takeIf { canvasOwnsAmbient } },
                            canvasKey = ambientCanvasKey,
                            modifier = if (!frostOff) Modifier.hazeSource(queueHaze, zIndex = -1f) else Modifier,
                            seamTarget = {
                                val stillBottom = stillBottomPx()
                                when {
                                    clipPortrait -> clipBottom
                                    stillBottom > 0f -> with(density) { stillBottom.toDp() }
                                    heroMode -> heroHeight
                                    else -> 0.dp
                                }
                            },
                            // Whole until the blurred cover has covered it, rather than
                            // the two fading through each other and dipping toward the
                            // black beneath, and out of the frame altogether after that.
                            alpha = {
                                if (spotifyCanvasPresentation || fullArtworkBackdropAlpha >= 1f) 0f else 1f
                            },
                        )
                    }
                    fullArtworkBlurContent(
                        Modifier
                            .then(if (!frostOff) Modifier.hazeSource(queueHaze, zIndex = -1f) else Modifier)
                            .graphicsLayer { alpha = fullArtworkBackdropAlpha },
                    )
                }

                // Mount once, behind the controls. A known portrait aspect changes the
                // invisible view to full-player bounds before its first frame is shown.
                if ((heroMode && heroHeight > 0.dp) || incomingFullWindow || clipFullscreen) {
                    val standbyClip = pair?.incomingClip?.takeIf { !(lyricsOpen || queueOpen) || !collapseDone }
                    val matchedLiveHero = pair?.liveOutgoing == true && pair.liveIncoming &&
                        sharesHeroRevealFootprint(clipFullscreen, incomingFullWindow, canvasAspect, pair.incomingAspect)
                    if (staticHeroUnderlay != null && pair != null) {
                        val frame = if (heroMode) Modifier.fillMaxWidth().height(heroHeight) else Modifier.layout { measurable, constraints ->
                            val rect = expandedSquare
                            val placeable = measurable.measure(Constraints.fixed(rect.width.roundToInt(), rect.height.roundToInt()))
                            layout(constraints.maxWidth, 0) { placeable.place(rect.left.roundToInt(), rect.top.roundToInt()) }
                        }
                        DecodedCover(
                            staticHeroUnderlay,
                            frame
                                .graphicsLayer {
                                    alpha = outgoingArtworkTailAlpha(pair.standbyOpacity())
                                    if (heroMode) {
                                        compositingStrategy = CompositingStrategy.Offscreen
                                    } else {
                                        scaleX = artScale
                                        scaleY = artScale
                                        translationX = swipeSettle.value
                                        shadowElevation = 10.dp.toPx()
                                        shape = TileShape
                                        clip = true
                                    }
                                }
                                .then(if (heroMode) Modifier.artworkBottomFade({ 1f }, { HERO_FADE_FRACTION }) else Modifier)
                                .hazeSource(playerHaze),
                        )
                    }
                    CanvasPresentationHost(heroClipMounted, standbyClip) { clip, standby ->
                        val stillStart = remember(clip.url) { if (standby) null else stillAtMount() }
                        var slotAspect by remember { mutableFloatStateOf(0f) }
                        val fullscreen = fullCanvasWindow && clip.source == CanvasSource.SPOTIFY
                        val portrait = !fullscreen && slotAspect > 0f && slotAspect < 1f
                        val bottom = if (portrait) canvasBottom(slotAspect) else 0.dp

                        CanvasArtworkPlayer(
                            canvas = clip,
                            isPlaying = isPlaying,
                            // Paused for the whole collapse into the queue/lyrics panel and back,
                            // not just once it hands off to the still frame at p >= 0.5 — see
                            // [CanvasArtworkPlayer.pausedForTransition]. And for the whole trip to
                            pausedForTransition = lyricsOpen || queueOpen || queueDragging ||
                                collapseStarted || dockMoving || (overlayOpen.value && !fullscreen) ||
                                (standby && pair?.started != true) || (!standby && freezeOutgoingCanvas),
                            // Spotify's 9:16 Canvas is the phone background, so it
                            // covers every edge. Other providers retain the contained
                            // portrait treatment introduced for motion cover art.
                            contentMode = if (fullscreen) {
                                CanvasContentMode.CROP
                            } else {
                                CanvasContentMode.FIT_PORTRAIT
                            },
                            alignPortraitTop = portrait,
                            onAspectRatioChanged = {
                                slotAspect = it
                                if (standby) pair?.incomingAspect = it else canvasAspect = it
                            },
                            portraitRevealBounds = playerBounds,
                            // Gone by the half, where [heroClip] lets it go — and the still sleeve
                            // collapsing over it takes exactly the cover this gives up, so the two
                            // never leave a gap or a pop between them.
                            presentationAlpha = {
                                if (gesturePair != null || stillTakesOver()) 0f
                                else if (standby) clipTransitionAlpha()
                                else if (staticCanvasMix) {
                                    if (clip.url == retiringCanvas?.url) retiringCanvasAlpha() * clipTransitionAlpha() else 0f
                                }
                                else if (matchedLiveHero && !pair.sharesClip && !fullscreen) {
                                    // A shared, translucent bottom edge would otherwise show
                                    // the outgoing clip until the exact promotion frame.
                                    outgoingArtworkTailAlpha(pair.reveal()) * clipTransitionAlpha()
                                }
                                else if (pair?.liveOutgoing == true && !pair.liveIncoming && autoMixFrames?.incoming != null && !stillMoving) {
                                    outgoingArtworkTailAlpha(pair.reveal()) * clipTransitionAlpha()
                                }
                                else if (pair != null && !pair.sharesClip && (portrait || fullscreen) &&
                                    pair.incomingClip?.source != CanvasSource.SPOTIFY &&
                                    (pair.liveIncoming || autoMixFrames?.incoming != null)
                                ) (1f - pair.reveal()) * clipTransitionAlpha()
                                else clipTransitionAlpha()
                            },
                            // A full-screen Spotify Canvas holds its frame for a beat
                            // once the player has come all the way up, rather than
                            // setting off with the end of the movement.
                            resumeDelayMs = if (!standby && fullscreen) SPOTIFY_CANVAS_RESUME_DELAY_MS else 0L,
                            startPositionMs = stillStart?.positionMs ?: 0L,
                            revealInstantly = standby || stillStart != null,
                            captureStill = if (standby) captureStandby(clip) else
                                !staticCanvasMix && stillMoving && (!fullscreen || (gesturePair != null && gesturePair.gestureOutgoing == null)),
                            onStillCaptured = { image, position ->
                                if (standby || fullscreen) retainGestureStill(clip, standby, image, position)
                                else onStillCaptured(image, position)
                            },
                            onResumed = {
                                if (standby) pair?.gestureIncoming = null
                                else if (fullscreen) pair?.gestureOutgoing = null
                                else onClipResumed()
                            },
                            onRenderedChanged = {
                                if (standby) pair?.reportIncoming(it) else {
                                    canvasSurfaceRendered = it
                                    pair?.reportOutgoing(it)
                                }
                            },
                            nowPlaying = true,
                            organicReveal = if (standby) {
                                pair?.standbyReveal(staticHeroUnderlay != null || (matchedLiveHero && !stillMoving))
                            } else if (fullBleedArt && heroIncomingStill != null && !stillMoving && gesturePair == null) {
                                pair?.outgoingStillBannerReveal(
                                    autoMixFrames,
                                    IntSize(playerBounds.width, with(density) { heroHeight.roundToPx() }),
                                    HERO_FADE_FRACTION,
                                    clipTransitionAlpha,
                                )
                            } else null,
                            // Frames only for a mesh that will use them.
                            frameCapturePx = if (!standby && canvasOwnsAmbient && tintsOffClip && !fullscreen && !tabletArtworkBackdrop) {
                                CANVAS_FRAME_CAPTURE_PX
                            } else {
                                0
                            },
                            onFrameCaptured = {
                                if (!standby && canvasOwnsAmbient && !fullscreen && !tabletArtworkBackdrop &&
                                    !lyricsOpen && !queueOpen && !queueDragging
                                ) canvasFrame = it
                            },
                            // The full-screen Spotify video has no mesh to re-tint.
                            // Keeping this null also removes the old three-second GPU
                            // readback cadence from this provider alone.
                            refreshFrameEveryMs = if (
                                standby || !canvasOwnsAmbient || fullscreen || tabletArtworkBackdrop || lyricsOpen || queueOpen ||
                                queueDragging || dockMoving
                            ) {
                                null
                            } else {
                                meshRefreshMs
                            },
                            onCoverChanged = { if (!standby) canvasCover.floatValue = it },
                            bottomFade = when {
                                fullscreen -> 0f
                                portrait -> clipFadeFraction(bottom)
                                else -> HERO_FADE_FRACTION
                            },
                            bottomFadeEndPx = if (portrait) with(density) { bottom.toPx() }
                                else null,
                            modifier = Modifier
                                .align(Alignment.TopStart)
                                .then(
                                    if (fullscreen || portrait) Modifier.fillMaxSize()
                                    else Modifier.fillMaxWidth().height(heroHeight),
                                )
                                .hazeSource(playerHaze),
                        )
                    }
                }

                // This transparent top gradient is always present while the modal player owns the
                // system bar. Its opacity follows the actual top-band artwork, rather than
                // changing the status-bar glyph colour per cover.
                val playerSubviewOpen = lyricsOpen || queueOpen || lyricsOffsetOpen ||
                    showAudioPipeline || showCast || showAudioOutput || showVideoQuality || showLyricsProviders ||
                    lyricsShare != null
                val topGradientAlpha = if (playerSubviewOpen) {
                    maxOf(artworkStatusScrimAlpha, SUBVIEW_STATUS_SCRIM_MIN_ALPHA)
                } else {
                    artworkStatusScrimAlpha
                }

                val steps = 8
                val gradientColors = remember(topGradientAlpha) {
                    List(steps) { index ->
                        val progress = index / (steps - 1).toFloat()
                        val factor = (1f - progress).toDouble().pow(1.5).toFloat()
                        Color.Black.copy(alpha = topGradientAlpha * factor)
                    }
                }
                val topScrimBrush = remember(gradientColors) {
                    Brush.verticalGradient(gradientColors)
                }
                // Painted by the handle strip rather than laid out here — see there.

                if (artworkMeshBackdrop && clipPortrait && canvasAspect < PORTRAIT_SCRIM_MAX_ASPECT) {
                    // A clip tall enough to run on under the controls stays visible
                    // through them; a plain scrim protects text and touch targets
                    // without erasing the video. A 3:4 cover has stopped by then.
                    Box(
                        Modifier.matchParentSize()
                            .graphicsLayer {
                                alpha = canvasCover.floatValue * (1f - 2f * p()).coerceIn(0f, 1f) * dockFade()
                            }
                            .background(PortraitClipScrim),
                    )
                }

                // Spotify Canvas keeps its pixels sharp across the whole phone. Pure
                // glass blur belongs only under the temporary lower control deck,
                // above the video. When the deck slides away this layer leaves with
                // it as well.
                AnimatedVisibility(
                    visible = spotifyCanvasPresentation && spotifyCanvasControlsOpen,
                    modifier = Modifier
                        .align(Alignment.BottomCenter)
                        .fillMaxWidth()
                        .fillMaxHeight(0.56f),
                    enter = fadeIn(tween(SPOTIFY_CANVAS_CONTROLS_ANIMATION_MS)) + playerDeckSlideIn(),
                    exit = fadeOut(tween(SPOTIFY_CANVAS_CONTROLS_ANIMATION_MS)) + playerDeckSlideOut(),
                ) {
                    // Subscribe only while Spotify's glass layer exists. Static art and
                    // non-Spotify motion covers do not observe this new state at all.
                    val reduceDynamicBlur by PlayerSettings.reduceDynamicBlur.collectAsStateWithLifecycle()
                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .then(
                                // Flat, too, while a drawer or the ⋯ menu is up: those
                                // blur the playing Canvas live themselves, and the
                                // deck's glass under them would be a second live blur
                                // of the same video for a deck nobody can see.
                                if (reduceDynamicBlur || !renderEffectBlurSupported || overlayOpen.value) {
                                    // A real backdrop RenderEffect is unavailable on older Android
                                    // versions and intentionally skipped when dynamic blur is
                                    // reduced.
                                    Modifier.background(
                                        Brush.verticalGradient(
                                            0.00f to Color.Transparent,
                                            SPOTIFY_DECK_TOP_FADE_FRACTION to Color.Black.copy(alpha = 0.40f),
                                            1.00f to Color.Black.copy(alpha = 0.40f),
                                        ),
                                    )
                                } else {
                                    Modifier.optimizedHazeEffect(
                                        state = playerHaze,
                                        // Do not use HazeMaterials with Transparent:
                                        // that preset treats transparent RGB as black
                                        // and replaces its alpha with a dark 0.8 tint.
                                        style = HazeStyle(
                                            backgroundColor = Color.Transparent,
                                            tints = emptyList(),
                                            // Canvas stays sharp above the deck; the
                                            // lower glass needs stronger separation
                                            // from a moving video than static artwork.
                                            blurRadius = 48.dp,
                                            noiseFactor = 0f,
                                            fallbackTint = HazeTint(Color.Transparent),
                                        ),
                                    ) {
                                        // This is a continuously changing video, so a full
                                        // third-resolution backdrop is still more detail than a
                                        // 48dp blur can preserve. At 18% this processes roughly
                                        inputScale = HazeInputScale.Fixed(0.18f)
                                        canDrawArea = { true }
                                        mask = Brush.verticalGradient(
                                            0.00f to Color.Transparent,
                                            SPOTIFY_DECK_TOP_FADE_FRACTION to Color.Black,
                                            1.00f to Color.Black,
                                        )
                                    }
                                },
                            ),
                    )
                }

                // While the control deck is up, the whole Canvas sits under a flat 50% dim so the
                // buttons and text read against any clip. It fades out as the deck collapses to
                // the full-screen video, and back in with the deck, on the deck's own timing.
                val spotifyCanvasDim = animateFloatAsState(
                    targetValue = if (spotifyCanvasPresentation && spotifyCanvasControlsOpen) 0.5f else 0f,
                    animationSpec = tween(SPOTIFY_CANVAS_CONTROLS_ANIMATION_MS),
                    label = "spotifyCanvasDim",
                )
                val spotifyCanvasDimShowing by remember { derivedStateOf { spotifyCanvasDim.value > 0f } }
                if (spotifyCanvasPresentation || spotifyCanvasDimShowing) {
                    Box(
                        Modifier.matchParentSize()
                            .graphicsLayer { alpha = spotifyCanvasDim.value }
                            .background(Color.Black),
                    )
                }

                Column(
                    modifier = Modifier
                        .fillMaxSize()
                        .windowInsetsPadding(stableStatusBarInsets())
                        .navigationBarsPadding()
                        // Observe unclaimed taps across the whole Canvas. Buttons and
                        // the compact metadata row consume their own taps first; empty
                        // video above or below them toggles the lower deck either way.
                        .toggleSpotifyCanvasControlsOnTap(
                            enabled = spotifyCanvasPresentation && !mixing,
                            onToggle = { spotifyCanvasControlsOpen = !spotifyCanvasControlsOpen },
                        )
                        .then(skipSwipeGesture),
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    // The only strip that passes drags through to the sheet, so the player closes
                    // from the handle and the space around it — not from a stray downward swipe on
                    // the artwork or the controls.
                    Box(
                        modifier = Modifier
                            .zIndex(1f)
                            .fillMaxWidth()
                            .height(topStrip)
                            .drawBehind {
                                // Translated rather than offset: the gradient is laid
                                // out from the canvas origin, not from the rect's.
                                val above = statusBarTop.toPx()
                                translate(top = -above) {
                                    drawRect(
                                        brush = topScrimBrush,
                                        size = Size(size.width, size.height + above),
                                    )
                                }
                            },
                        contentAlignment = Alignment.Center,
                    ) {
                        // While the origin caption is present the handle belongs at the top of the
                        // strip. As lyrics or the queue replace the album-cover player, it glides
                        // into the now-empty strip's vertical centre alongside the caption's fade.
                        if (!hidePlayerHandle) Box(
                            Modifier
                                .align(Alignment.TopCenter)
                                .offset {
                                    IntOffset(
                                        x = 0,
                                        y = lerp(
                                            6.dp,
                                            (topStrip - 5.dp).coerceAtLeast(0.dp) / 2,
                                            p(),
                                        ).roundToPx(),
                                    )
                                }
                                .width(38.dp)
                                .height(5.dp)
                                .graphicsLayer { alpha = spotifyChromeAlpha }
                                .shadow(2.dp, RoundedCornerShape(3.dp), clip = false)
                                .clip(RoundedCornerShape(3.dp))
                                .additiveChrome(LocalPlayerChrome.current)
                                .background(chromeWhite(0.70f)),
                        )
                        // [p] is the shared album-to-panel transition. Keeping this in
                        // composition until its final frame gives the caption a real
                        // fade on both entry and exit, but removes its click target
                        // entirely once lyrics or the queue owns the player.
                        if (!hideSongStatus) {
                            WhileShown({ !collapseAlmostDone }) {
                                PlaybackOriginCaption(
                                    text = playbackOriginText(song, playedBy),
                                    onClick = openPlaybackOrigin,
                                    textAlign = TextAlign.Center,
                                    contentPadding = PaddingValues(start = PLAYER_GUTTER, end = PLAYER_GUTTER, bottom = 1.dp),
                                    modifier = Modifier
                                        .align(Alignment.BottomCenter)
                                        .graphicsLayer { alpha = (1f - p()) * spotifyChromeAlpha },
                                )
                            }
                        }
                    }

                    // The queue measures against this host, not the shrinking space
                    // above SlidingPlayerDeck. The deck still lays out and animates normally.
                    BoxWithConstraints(Modifier.weight(1f).fillMaxWidth()) {
                        val queueHostHeight = maxHeight
                    Column(
                        modifier = Modifier
                            .fillMaxSize()
                            // Swallow vertical drags before the sheet can read them as "dismiss
                            // me". Children that scroll consume first, so the lists are
                            // unaffected.
                            .onGloballyPositioned { dismissBandSpace = it }
                            .pointerInput(showAudioPipeline, showCast, panelScrolling) {
                                if (showAudioPipeline || showCast || panelScrolling) return@pointerInput
                                awaitEachGesture {
                                    // Unconsumed on purpose, as the blanket version was:
                                    // the collapsed sleeve's own clickable — the way back
                                    // out of the queue — has taken the press by the time
                                    // an ancestor sees it.
                                    val down = awaitFirstDown(requireUnconsumed = false)
                                    val space = dismissBandSpace
                                    val y = space?.localToRoot(down.position)?.y
                                        ?: down.position.y
                                    // A panel is up from the moment it is asked for to
                                    // the moment the sleeve has finished growing back —
                                    // never mind where the sleeve is in between.
                                    val panelUp = queueOpen || lyricsOpen ||
                                        queueSlide.floatValue > 0.01f
                                    val bandTop: Float
                                    val bandBottom: Float
                                    if (panelUp) {
                                        bandTop = space?.positionInRoot()?.y ?: 0f
                                        bandBottom = bandTop +
                                            (ART_BOX_TOP_PAD + HEADER_HEIGHT).toPx()
                                    } else {
                                        bandTop = dismissBandTop
                                        bandBottom = dismissBandBottom
                                    }
                                    if (y >= bandTop && y <= bandBottom) {
                                        if (!panelUp) {
                                            dragQueueIn(
                                                down = down,
                                                travel = bandBottom - bandTop -
                                                    HEADER_HEIGHT.toPx(),
                                                slide = queueSlide,
                                                onHold = { dragging ->
                                                    // Start at the anchor before the drag reveals the queue.
                                                    if (dragging && !queueOpen) queueVisit++
                                                    queueDragging = dragging
                                                },
                                                onSettle = { open ->
                                                    if (open != queueOpen) {
                                                        haptics.play(
                                                            if (open) Haptic.Expand else Haptic.Tap,
                                                        )
                                                        if (open) queueControlsOpen = true
                                                        queueOpen = open
                                                    }
                                                    queueReleased++
                                                },
                                            )
                                        }
                                        return@awaitEachGesture
                                    }
                                    // A down already taken means the sheet grabbed it while
                                    // "settling" after a scroll (see
                                    // guardSheetFromContentTouches), and the guard is about to
                                    if (down.isConsumed) return@awaitEachGesture
                                    // What detectVerticalDragGestures does, minus the
                                    // callbacks: cross the slop, then hold the gesture
                                    // to the end so nothing downstream of the first
                                    // event reaches the sheet either.
                                    val drag = awaitVerticalTouchSlopOrCancellation(down.id) { change, _ ->
                                        change.consume()
                                    }
                                    if (drag != null) verticalDrag(drag.id) { it.consume() }
                                }
                            }
                            .padding(horizontal = PLAYER_GUTTER),
                        horizontalAlignment = Alignment.CenterHorizontally,
                    ) {
                    // ---- Top and centre: artwork, then the credits ---- Everything that changes
                    // between the artwork and the queue lives in this one weighted box, so the
                    // controls below it never move.
                    val versionAligning by PlayerSettings.versionAlignmentInProgress.collectAsStateWithLifecycle()
                    val versionSwitching = versionAligning || audioVersionSwitching
                    // Height the artwork block below turns out not to need, spent by the
                    // controls at the foot of the screen. Filled in from inside the box,
                    // where the sleeve's real size is known; see [lastControlSpread].
                    var controlSpread by remember { mutableStateOf(lastControlSpread) }
                    BoxWithConstraints(
                        modifier = Modifier
                            .weight(1f)
                            .widthIn(max = PLAYER_MAX_WIDTH)
                            .fillMaxWidth()
                            .padding(top = ART_BOX_TOP_PAD, bottom = 18.dp),
                    ) {
                        // The height this box would have if the controls at the foot of the screen
                        // were at their natural size.
                        val roomy = maxHeight + controlSpread
                        // The sleeve is square, so it is bounded by whichever of the two axes runs
                        // out first: the player's width on a phone, or — on a tablet, where there
                        // is width to spare — the height left over once the credits row and the
                        val lyricsPreviewBase = if (
                            syncedLyricsEnabled && !hideLyricsPreview && !spotifyCanvasPresentation &&
                            !lyricsUnavailable
                        ) {
                            LYRICS_PREVIEW_HEIGHT + ART_TITLE_GAP
                        } else {
                            0.dp
                        }
                        val wantArt = minOf(
                            maxWidth,
                            roomy - ART_TITLE_GAP - lyricsPreviewBase - HEADER_HEIGHT,
                        )
                        // Held to what the box has actually got, for the single frame it
                        // takes the gaps below to catch up with a change in their own
                        // height: a sleeve a few dp under for one frame is a better
                        // failure than a credits row overhanging the lyric strip.
                        val fullArt = minOf(
                            wantArt,
                            maxHeight - ART_TITLE_GAP - lyricsPreviewBase - HEADER_HEIGHT,
                        ).coerceAtLeast(THUMB_SIZE)
                        // What's left over once the sleeve, the gap and the credits have had
                        // theirs.
                        val slackRaw = (roomy - wantArt - ART_TITLE_GAP - lyricsPreviewBase - HEADER_HEIGHT)
                            .coerceAtLeast(0.dp)
                        // A tall screen's spare height first stretches the lyrics preview — more
                        // air between sleeve and title, which is what the expanded preview is for
                        // — and only what is left past that goes to the controls' gaps.
                        val lyricsPreviewHeight = if (lyricsPreviewBase > 0.dp) {
                            LYRICS_PREVIEW_HEIGHT + slackRaw.coerceAtMost(LYRICS_PREVIEW_STRETCH_MAX)
                        } else {
                            0.dp
                        }
                        val lyricsPreviewBlock = if (lyricsPreviewBase > 0.dp) {
                            lyricsPreviewHeight + ART_TITLE_GAP
                        } else {
                            0.dp
                        }
                        val slack = (slackRaw - (lyricsPreviewBlock - lyricsPreviewBase))
                            .coerceAtLeast(0.dp)
                        // Handed to the two gaps around the transport row instead, which is where
                        // a tall screen should be doing its breathing.
                        val controlDeckIsMeasured = !spotifyCanvasPresentation || playerDeckSettledOpen
                        // The spread is always the with-lyrics answer, even when there is no
                        // lyrics preview to reserve.
                        val spreadSlack = if (lyricsPreviewBase == 0.dp && !spotifyCanvasPresentation) {
                            val refBase = LYRICS_PREVIEW_HEIGHT + ART_TITLE_GAP
                            val refWantArt = minOf(
                                maxWidth,
                                roomy - ART_TITLE_GAP - refBase - HEADER_HEIGHT,
                            )
                            val refSlackRaw = (
                                roomy - refWantArt - ART_TITLE_GAP - refBase - HEADER_HEIGHT
                                ).coerceAtLeast(0.dp)
                            (refSlackRaw - refSlackRaw.coerceAtMost(LYRICS_PREVIEW_STRETCH_MAX))
                                .coerceAtLeast(0.dp)
                        } else {
                            slack
                        }
                        // The panels asked about first, so a collapse on its way in
                        // — whose sleeve leaves rest on its first frame — isn't
                        // listened for here at all.
                        if (!lyricsOpen && !queueOpen && !queueDragging && collapseAtRest && controlDeckIsMeasured) {
                            val target = with(density) {
                                val half = spreadSlack
                                    .coerceAtMost(CONTROL_GAP_SPREAD_MAX * 2)
                                    .toPx()
                                    .div(2f)
                                    .roundToInt()
                                (half * 2).toDp()
                            }
                            // Stepped towards [target] rather than jumped there in one grant, so a
                            // late cancellation (see above) decays instead of standing: still one
                            // pass to settle when the cancellation does land on time.
                            val granted = with(density) {
                                val steppedPx = (controlSpread.toPx() +
                                    (target.toPx() - controlSpread.toPx()) * 0.4f)
                                    .roundToInt()
                                steppedPx.toDp()
                            }
                            if (granted != controlSpread) {
                                SideEffect {
                                    controlSpread = granted
                                    lastControlSpread = granted
                                }
                            }
                        }
                        // Artwork and the title row travel together as one block, so
                        // the pair sits centred while the queue is closed — in whatever
                        // the controls couldn't take, which on all but the tallest
                        // screens is nothing.
                        val groupTop = (
                            maxHeight - fullArt - ART_TITLE_GAP - lyricsPreviewBlock - HEADER_HEIGHT
                            ).coerceAtLeast(0.dp) / 2
                        // No lyrics preview: the title/artist row is locked to the exact top it
                        // has WITH the lyrics preview (recomputed from the with-lyrics sleeve
                        // size), and the enlarged artwork is centred in the space above that
                        val noLyrics = lyricsPreviewBase == 0.dp && !spotifyCanvasPresentation
                        var refArtTop: Dp? = null
                        val lockedTitleTop = if (noLyrics) {
                            val refBase = LYRICS_PREVIEW_HEIGHT + ART_TITLE_GAP
                            val refArt = minOf(
                                maxWidth,
                                roomy - ART_TITLE_GAP - refBase - HEADER_HEIGHT,
                                maxHeight - ART_TITLE_GAP - refBase - HEADER_HEIGHT,
                            ).coerceAtLeast(THUMB_SIZE)
                            val refWantArt = minOf(
                                maxWidth,
                                roomy - ART_TITLE_GAP - refBase - HEADER_HEIGHT,
                            )
                            val refSlack = (roomy - refWantArt - ART_TITLE_GAP - refBase - HEADER_HEIGHT)
                                .coerceAtLeast(0.dp)
                            val refBlock = LYRICS_PREVIEW_HEIGHT +
                                refSlack.coerceAtMost(LYRICS_PREVIEW_STRETCH_MAX) + ART_TITLE_GAP
                            val refGroupTop = (
                                maxHeight - refArt - ART_TITLE_GAP - refBlock - HEADER_HEIGHT
                                ).coerceAtLeast(0.dp) / 2
                            refArtTop = refGroupTop + SLEEVE_DROP
                            refGroupTop + refArt + ART_TITLE_GAP + refBlock
                        } else {
                            null
                        }
                        // Reference with-lyrics title top from roomy alone: roomy is invariant
                        // under controlSpread, so this never drifts while the spread steps between
                        // its lyrics and no-lyrics targets after a song switch.
                        val refTitleTop = run {
                            val refBase = LYRICS_PREVIEW_HEIGHT + ART_TITLE_GAP
                            val refWant = minOf(
                                maxWidth,
                                roomy - ART_TITLE_GAP - refBase - HEADER_HEIGHT,
                            )
                            val refSlackRaw = (roomy - refWant - ART_TITLE_GAP - refBase - HEADER_HEIGHT)
                                .coerceAtLeast(0.dp)
                            val refBlock = LYRICS_PREVIEW_HEIGHT +
                                refSlackRaw.coerceAtMost(LYRICS_PREVIEW_STRETCH_MAX) + ART_TITLE_GAP
                            val refSpread = (refSlackRaw - refSlackRaw.coerceAtMost(LYRICS_PREVIEW_STRETCH_MAX))
                                .coerceIn(0.dp, CONTROL_GAP_SPREAD_MAX * 2)
                            val refMaxHeight = roomy - refSpread
                            val refArt = minOf(
                                refWant,
                                refMaxHeight - ART_TITLE_GAP - refBase - HEADER_HEIGHT,
                            ).coerceAtLeast(THUMB_SIZE)
                            val refGroupTop = (
                                refMaxHeight - refArt - ART_TITLE_GAP - refBlock - HEADER_HEIGHT
                                ).coerceAtLeast(0.dp) / 2
                            refGroupTop + refArt + ART_TITLE_GAP + refBlock
                        }
                        // Final layout spec: with lyrics the sleeve top is fixed where it is;
                        // without lyrics the sleeve top is also fixed, exactly three lyric lines
                        // (3 x 29dp) below the with-lyrics top. Neither state moves, so switching
                        val expandedArtTop = if (lockedTitleTop != null && refArtTop != null) {
                            refArtTop!! + 87.dp
                        } else {
                            groupTop + SLEEVE_DROP
                        }
                        // Functions of the collapse, called at placement and measure
                        // — see [p]. Composition never reads them.
                        fun artSize(): Dp = lerp(fullArt, THUMB_SIZE, p())
                        fun artTop(): Dp = lerp(expandedArtTop, 0.dp, p())
                        // Expanded and height-bound, the sleeve is narrower than the
                        // player and has to be centred in it; collapsed, it belongs
                        // hard against the left edge with the credits beside it.
                        fun artStart(): Dp = lerp((maxWidth - fullArt) / 2, 0.dp, p())
                        // Spotify Canvas is a sandbox of its own: the clip owns the whole screen,
                        // so the credits do not follow the sleeve geometry that stranded them
                        // mid-screen over the video.
                        fun regularTitleTop(): Dp = lerp(
                            if (spotifyCanvasFullscreen) {
                                (maxHeight - HEADER_HEIGHT).coerceAtLeast(0.dp)
                            } else {
                                refTitleTop
                            },
                            0.dp, p(),
                        )
                        fun lyricsPreviewTop(): Dp =
                            lerp(groupTop + fullArt + ART_TITLE_GAP + LYRICS_DROP, 0.dp, p())
                        fun currentTitleTop(): Dp = regularTitleTop()
                        // Collapsed, the thumbnail is a music video's own shape at
                        // the header's height, as every list shows one — see
                        // [trackArtSize] — and the credits start past it.
                        val thumbWidth = if (videoMode && !squareVideo) THUMB_SIZE * (16f / 9f) else THUMB_SIZE
                        fun titleStart(): Dp = lerp(0.dp, thumbWidth + 12.dp, p())

                        // How far down the *screen* the sleeve's bottom edge sits, which is where
                        // the full-bleed banner has to stop for the credits below it not to move
                        // when it appears.
                        val bannerBottom = statusBarTop + topStrip + ART_BOX_TOP_PAD +
                            expandedArtTop + fullArt + ART_TITLE_GAP / 2
                        // Frozen while lyrics are up. The controls now retain their full footprint
                        // across the transition, so this answer is identical on both sides;
                        // avoiding writes during the panel keeps the backdrop independent of its
                        val bannerSettled = !lyricsOpen || heroHeight == 0.dp
                        if (bannerSettled && bannerBottom != heroHeight) {
                            SideEffect { heroHeight = bannerBottom }
                        }

                        // Where the sleeve is drawn, as a function of the collapse — see [p] — in
                        // this box's own pixels. Called at measure, placement and draw;
                        // composition never reads it.
                        val bannerTopPx = with(density) {
                            -(statusBarTop.roundToPx() + topStrip.roundToPx() + ART_BOX_TOP_PAD.roundToPx())
                        }
                        val boxWidthPx = constraints.maxWidth
                        val rtl = LocalLayoutDirection.current == LayoutDirection.Rtl
                        val square = with(density) {
                            val side = fullArt.roundToPx()
                            val start = ((maxWidth - fullArt) / 2).roundToPx()
                            val left = if (rtl) boxWidthPx - start - side else start
                            val x = ((playerBounds.width - boxWidthPx) / 2f).roundToInt() + left
                            val y = expandedArtTop.roundToPx() - bannerTopPx
                            Rect(Offset(x.toFloat(), y.toFloat()), Size(side.toFloat(), side.toFloat()))
                        }
                        if (square != expandedSquare) SideEffect { expandedSquare = square }
                        // The sleeve's rects are in left-to-right pixels, but
                        // [artStart] is an inset from the start edge, as the card's
                        // slot and the title row take it. Right to left, the card and
                        // the header thumbnail are measured in from the right.
                        fun fromStart(start: Float, width: Float): Float =
                            if (rtl) boxWidthPx - start - width else start
                        // How far the expanded sleeve is the banner rather than the
                        // card. Zero until there is a banner to be, which is to say
                        // until [heroHeight] and the player's width have been measured.
                        fun bannerShare(): Float = if (heroHeight > 0.dp && playerBounds.width > 0) {
                            autoMixStaticSleeveShare(fullBleedArt, heroT.value, heroIncomingStill != null)
                        } else 0f
                        // How much of the banner is on screen: its share, given up as
                        // the sleeve collapses — the same movement as the collapse
                        // rather than a fade chained after it.
                        fun bannerShown(): Float = bannerShare() * (1f - p())
                        // The card's paused shrink, let go of as it collapses.
                        // None for a music video: a video doesn't breathe.
                        fun cardScale(): Float =
                            // A vinyl disc doesn't shrink when paused; it stops turning.
                            if (videoMode || vinylSleeve) 1f else artScale + (1f - artScale) * p()
                        fun cardRect(): Rect = with(density) {
                            val side = artSize().roundToPx().toFloat()
                            val square = Rect(
                                offset = Offset(
                                    fromStart(artStart().roundToPx().toFloat(), side),
                                    artTop().roundToPx().toFloat(),
                                ),
                                size = Size(side, side),
                            )
                            if (!videoMode || squareVideo) return@with square
                            // A music video's card is its picture box: the player's full width at
                            // the video's shape, centred on the square's slot — the frame the
                            // sleeve flies to and from the mini player, and morphs from into the
                            val height = boxWidthPx / videoAspectState.value.coerceIn(1f, 2.4f)
                            val video = Rect(
                                offset = Offset(0f, square.center.y - height / 2f),
                                size = Size(boxWidthPx.toFloat(), height),
                            )
                            val thumbW = thumbWidth.roundToPx().toFloat()
                            val thumbH = THUMB_SIZE.roundToPx().toFloat()
                            val thumb = Rect(Offset(fromStart(0f, thumbW), 0f), Size(thumbW, thumbH))
                            lerp(video, thumb, p())
                        }
                        fun sleeveRect(): Rect {
                            val card = cardRect()
                            val share = bannerShare()
                            if (share == 0f) return card
                            val banner = with(density) {
                                Rect(
                                    offset = Offset(-(playerBounds.width - boxWidthPx) / 2f, bannerTopPx.toFloat()),
                                    // A portrait clip's still is as tall as the clip
                                    // is, from the same top edge.
                                    size = Size(
                                        playerBounds.width.toFloat(),
                                        sleeveStillBottomPx().takeIf { it > 0f } ?: heroHeight.roundToPx().toFloat(),
                                    ),
                                )
                            }
                            val thumbSide = with(density) { THUMB_SIZE.roundToPx().toFloat() }
                            val thumb = Rect(Offset(fromStart(0f, thumbSide), 0f), Size(thumbSide, thumbSide))
                            return lerp(card, lerp(banner, thumb, p()), share)
                        }
                        // The box's left edge in the player — the gutter, which the two
                        // widths give back between them.
                        val boxLeftPx = ((playerBounds.width - boxWidthPx) / 2f).roundToInt()
                        // The mini player's cover in this box's own pixels, this frame,
                        // or null when the player isn't docking. The box sits a fixed
                        // padding below the player's top (see [bannerBottom]), and the
                        // player wherever the sheet has put it this frame.
                        fun miniInBox(): Rect? {
                            if (dock == null || !docking()) return null
                            val mini = dock.miniArtOnScreen() ?: return null
                            val anchor = dockFrame.anchor ?: return null
                            val offset = dock.offset() ?: return null
                            dockFrame.offset = offset.toInt().toFloat()
                            return mini.translate(
                                -(anchor.x + boxLeftPx),
                                -(anchor.y + dockFrame.offset - bannerTopPx),
                            )
                        }
                        // How much of the sheet's own travel the artwork rides on its way between
                        // the player and the cover.
                        fun dockRide(sleeve: Rect, mini: Rect): Float {
                            val travel = dock?.sheetTravel ?: return 0f
                            if (travel <= 0f) return 0f
                            // The cover's distance below where the sleeve sits with the
                            // sheet fully open, as a share of the sheet's travel.
                            return ((mini.top + dockFrame.offset - sleeve.top) / travel).coerceIn(0f, 1f)
                        }
                        // A rect of the sleeve's, carried as far towards the cover as
                        // the sheet has gone.
                        fun towardsDock(rect: Rect, mini: Rect?): Rect {
                            if (mini == null) return rect
                            val unridden = dockFrame.offset * (1f - dockFrame.ride)
                            return lerp(mini, rect.translate(0f, -unridden), dockT())
                        }
                        // The banner's dissolve, firmed up into the cover's hard edge as
                        // it docks.
                        fun sleeveShown(): Float = bannerShown() * dockT()
                        fun sleeveCorner(): Dp {
                            // Vinyl: a disc while expanded, rounding back to the
                            // thumbnail's corners as the sleeve collapses into a
                            // panel header, and to the mini cover's as it docks.
                            val corner = if (vinylSleeve) {
                                lerp(fullArt / 2, 8.dp, p())
                            } else {
                                8.dp * (1f - sleeveShown())
                            }
                            val t = dockT()
                            return if (dock == null || t >= 1f) corner else lerp(dock.miniArtCorner(), corner, t)
                        }

                        // The vinyl glow, behind the sleeve: a soft wash of the artwork's dominant
                        // colour, wider than the disc so it spills past its edge.
                        if (vinylSleeve && vinylArtworkGlow && coverLoaded()) {
                            VinylGlow(
                                artworkUrl = remoteArt,
                                modifier = Modifier
                                    .offset {
                                        IntOffset(
                                            (artStart() - artSize() / 4).roundToPx(),
                                            (artTop() - artSize() / 4).roundToPx(),
                                        )
                                    }
                                    .layout { measurable, constraints ->
                                        val side = (artSize() * 3 / 2).roundToPx()
                                        val placeable = measurable.measure(
                                            Constraints.fixed(side, side),
                                        )
                                        layout(constraints.maxWidth, 0) {
                                            placeable.place(0, 0)
                                        }
                                    }
                                    .graphicsLayer {
                                        alpha = (1f - p()).coerceIn(0f, 1f) * dockFade()
                                    },
                            )
                        }

                        // The sleeve proper — card, banner and thumbnail in turn, see
                        // [sleeveRect]. Separate from the slot below, which keeps the
                        // card's place for the stats line and the gestures: a banner
                        // is not where the stats sit, nor where a drag should start.
                        Box(
                            modifier = Modifier
                                // Measured and placed at layout time rather than in composition,
                                // so the collapse costs a layout pass and not a recomposition per
                                // frame.
                                .layout { measurable, constraints ->
                                    // Stashed for the tile inside, which is measured
                                    // within this, and for the player's own draw.
                                    val mini = miniInBox()
                                    val open = sleeveRect()
                                    if (mini != null) dockFrame.ride = dockRide(open, mini)
                                    val rect = towardsDock(open, mini)
                                    dockFrame.miniInBox = mini
                                    dockFrame.sleeve = rect
                                    val placeable = measurable.measure(
                                        Constraints.fixed(rect.width.roundToInt(), rect.height.roundToInt()),
                                    )
                                    layout(constraints.maxWidth, 0) {
                                        val x = rect.left.roundToInt()
                                        val y = rect.top.roundToInt()
                                        dockFrame.portalLeft = (boxLeftPx + x).toFloat()
                                        dockFrame.portalScale = 1f
                                        dockFrame.portalTop = (y - bannerTopPx).toFloat()
                                        placeable.place(x, y)
                                    }
                                }
                                // While it docks the sleeve is drawn by the player itself, over
                                // everything and outside the player's fade, rather than here among
                                // the things fading around it. The same node, laid out right here:
                                .drawWithContent {
                                    if (docking()) {
                                        sleeveLayer.record { this@drawWithContent.drawContent() }
                                    } else {
                                        drawContent()
                                    }
                                }
                                .graphicsLayer {
                                    // The paused shrink and the swipe nudge belong to
                                    // the full card alone. A banner shrinking or sliding
                                    // would open bare backdrop down the screen's edges,
                                    // and the mini player's cover does neither.
                                    val share = bannerShare()
                                    val idle = cardScale()
                                    val t = dockT()
                                    val open = idle + (1f - idle) * share
                                    val scale = if (t >= 1f) open else 1f + (open - 1f) * t
                                    // The beat pulse, let go of as the sleeve
                                    // collapses or docks, like the turn below.
                                    val pulse = if (vinylSleeve) {
                                        1f + (vinylPulse.value - 1f) * (1f - p()) * t
                                    } else {
                                        1f
                                    }
                                    scaleX = scale * pulse
                                    scaleY = scale * pulse
                                    translationX = swipeSettle.value * (1f - p()) * (1f - share) * t
                                    // The disc turns with the cover inside its circular clip; let
                                    // go of as it collapses to the header thumbnail.
                                    rotationZ = if (vinylSleeve) {
                                        val angle = vinylRotation.value * (1f - p())
                                        dock?.vinylAngle = angle
                                        angle
                                    } else {
                                        0f
                                    }
                                }
                                // Haze must observe the drawable layer itself, the
                                // banner included — a source on the surrounding layout
                                // only captured its mesh backdrop.
                                .hazeSource(playerHaze)
                                .graphicsLayer {
                                    // Hands its opacity to a full-bleed clip as the clip takes
                                    // over, and takes it straight back if there is no clip mounted
                                    // to hand it to. The clip is gone by the collapse's half, so
                                    alpha = (
                                        if (gesturePair != null || stillTakesOver()) 1f
                                        else if (canvasRetiring) canvasRetire.value
                                        else if (staticHeroUnderlay != null) 0f
                                        else if (heroMode && pair?.liveOutgoing == true) 1f
                                        else if ((heroMode || incomingFullWindow) && pair?.liveIncoming == true) 1f - pair.standbyOpacity()
                                        else if (staticCanvasMix) 1f
                                        else if (heroClip != null) 1f - canvasCover.floatValue
                                        else 1f
                                        ) *
                                        // A music video has no square sleeve: its
                                        // picture box stands in, still frame first.
                                        // The sleeve is only the collapsed header's
                                        // thumbnail, and what flies to the mini player.
                                        (if (!videoMode || docking()) 1f else (p() * 2f - 1f).coerceIn(0f, 1f))
                                }
                                .graphicsLayer {
                                    val shown = sleeveShown()
                                    // A drop shadow grounds a photo; on the flat placeholder tile
                                    // it has nothing to sit behind, so it just reads as a second,
                                    // darker square ringing the first.
                                    shadowElevation = if (coverLoaded()) {
                                        10.dp.toPx() * (1f - 2f * shown).coerceAtLeast(0f) * dockT()
                                    } else {
                                        0f
                                    }
                                    shape = dockFrame.cornerShape(sleeveCorner())
                                    // What `.shadow` did: it clips only when it casts.
                                    clip = coverLoaded()
                                }
                                .graphicsLayer {
                                    // Clipped a second time, as `.shadow` and then
                                    // `.clip` always did: a card's anti-aliased corners
                                    // come out as they did before the banner moved in.
                                    shape = dockFrame.cornerShape(sleeveCorner())
                                    clip = true
                                    // The mask below erases part of what this layer
                                    // drew, which it can only do in a buffer of its own.
                                    compositingStrategy = if (sleeveShown() > 0f) {
                                        CompositingStrategy.Offscreen
                                    } else {
                                        CompositingStrategy.Auto
                                    }
                                }
                                // The banner dissolves into the backdrop where the
                                // card's bottom edge would have been, and firms back
                                // up into that edge as it collapses.
                                .artworkBottomFade(::sleeveShown, ::stillFadeFraction),
                        ) {
                            // Empty state lives on this tile, not the AsyncImage: a background
                            // *and* a painter both trying to fill the same clipped shape is what
                            // read as two overlapping squares whenever there was nothing to paint.
                            Box(
                                modifier = Modifier
                                    // As wide as the sleeve, for the same reason the
                                    // sleeve is as wide as its box: right to left.
                                    .layout { measurable, constraints ->
                                        val card = towardsDock(cardRect(), dockFrame.miniInBox)
                                        val sleeve = dockFrame.sleeve
                                        val placeable = measurable.measure(
                                            Constraints.fixed(card.width.roundToInt(), card.height.roundToInt()),
                                        )
                                        layout(constraints.maxWidth, 0) {
                                            placeable.place(
                                                (card.left - sleeve.left).roundToInt(),
                                                (card.top - sleeve.top).roundToInt(),
                                            )
                                        }
                                    }
                                    .graphicsLayer {
                                        // The card's own shrink and nudge, where the
                                        // sleeve around it is not taking them.
                                        val share = bannerShare()
                                        val idle = cardScale()
                                        val t = dockT()
                                        val scale = if (t >= 1f) {
                                            idle / (idle + (1f - idle) * share)
                                        } else {
                                            (1f + (idle - 1f) * t) / (1f + (idle + (1f - idle) * share - 1f) * t)
                                        }
                                        scaleX = scale
                                        scaleY = scale
                                        translationX = swipeSettle.value * (1f - p()) * share * t
                                        // Its own corners only once it is smaller than
                                        // the sleeve; as the whole card it takes the
                                        // sleeve's clip, as it always did.
                                        shape = TileShape
                                        clip = share > 0f
                                    }
                                    .drawWithContent {
                                        // A live hero is behind this sleeve. AutoMix makes the
                                        // sleeve visible again for the incoming still, not its
                                        // square empty-state tile over the outgoing video.
                                        if (!heroMode || pair?.liveOutgoing != true || stillTakesOver() || gesturePair != null) {
                                            drawRect(Color.Black.copy(alpha = 0.18f))
                                            drawContent()
                                        }
                                    },
                                contentAlignment = Alignment.Center,
                            ) {
                                if (!coverLoaded() && (!canvasRendered || gesturePair != null)) {
                                    Icon(
                                        imageVector = LilyBloomIcons.MusicNote,
                                        contentDescription = null,
                                        tint = Color.White.copy(alpha = 0.35f),
                                        modifier = Modifier
                                            .size(40.dp)
                                            .graphicsLayer {
                                                val scale = 1f - 0.5f * p()
                                                scaleX = scale
                                                scaleY = scale
                                            },
                                    )
                                }
                            }
                            if (gesturePair != null) {
                                AutoMixGestureCover(art, autoMixFrames, gesturePair) {
                                    gesturePair.gestureOutgoing?.image ?: still()?.takeIf { CanvasStills.fresh }?.image
                                }
                            } else if (heroIncomingStill != null && pair != null) {
                                AutoMixIncomingStill(
                                    heroIncomingStill, pair::reveal, pair.generation, polish = !stillMoving,
                                )
                            // Keyed on the track and on how it is presented, so a video giving way
                            // to the vinyl disc (or the next track arriving) remounts the painter
                            // instead of reusing the slot that was drawing under the video: the
                            } else key(song.videoId, song.queueEntryId, vinylSleeve, videoMode) {
                                AutoMixPlayerCover(
                                // Decode at the sleeve's *expanded* size, always. Coil otherwise
                                // sizes the decode to however large this is when the request goes
                                // out — and changing track from the queue does that while the
                                art = art,
                                frames = autoMixFrames.baseUnderCanvas(pair),
                                // TextureView-backed canvas frames can arrive before Coil has
                                // decoded the sleeve.
                                modifier = Modifier
                                    .fillMaxSize()
                                    .drawWithContent {
                                        if (heroMode && pair?.liveOutgoing == true && !stillTakesOver()) return@drawWithContent
                                        if (staticCanvasMix) {
                                            drawContent()
                                            return@drawWithContent
                                        }
                                        val frame = still()
                                        if (frame == null) {
                                            if (coverLoaded() || !canvasRendered) drawContent()
                                        } else if (
                                            // The clip's still in place of the cover —
                                            // see [stillTakesOver] — and, for the reason
                                            // above, drawn only while it can be seen.
                                            stillTakesOver() || !canvasRendered ||
                                            (heroMode && canvasCover.floatValue < 1f)
                                        ) {
                                            if (canvas?.source == CanvasSource.APPLE && stillTakesOver() && coverLoaded()) {
                                                drawContent()
                                                drawCropped(frame.image, alpha = clipTransitionAlpha())
                                            } else {
                                                drawCropped(frame.image)
                                            }
                                        }
                                    },
                                )
                            }

                            // Where the clip plays when it can't have the banner:
                            // inside the same clip as the still art, taking the
                            // sleeve's corners, shadow and paused shrink for free.
                            if (!heroMode) {
                                // Keep the standby in its original slot while the queue moves.
                                // Do not remount an outgoing decoder past the ordinary cutoff.
                                WhileShown({ !collapsePastHalf || (gestureArtwork && !collapseDone && pair?.incomingClip != null) }) {
                                    CanvasPresentationHost(canvas.takeUnless { collapsePastHalf }, pair?.incomingClip.takeUnless { incomingFullWindow }) { clip, standby ->
                                        val stillStart = remember(clip.url) { if (standby) null else stillAtMount() }
                                        CanvasArtworkPlayer(
                                            canvas = clip,
                                            isPlaying = isPlaying,
                                            // Pause as soon as the panels ask for the collapse.
                                            pausedForTransition = lyricsOpen || queueOpen || queueDragging ||
                                                collapseStarted || dockMoving || overlayOpen.value ||
                                                (standby && pair?.started != true) || (!standby && freezeOutgoingCanvas),
                                            presentationAlpha = {
                                                if (gesturePair != null || stillTakesOver()) 0f
                                                else if (standby) 1f
                                                else if (staticCanvasMix) {
                                                    if (clip.url == retiringCanvas?.url) retiringCanvasAlpha() else 0f
                                                }
                                                else if (incomingFullWindow) 1f - pair.standbyOpacity()
                                                else if (clip.source == CanvasSource.APPLE && coverLoaded()) clipTransitionAlpha()
                                                else 1f
                                            },
                                            startPositionMs = stillStart?.positionMs ?: 0L,
                                            revealInstantly = standby || stillStart != null,
                                            captureStill = if (standby) captureStandby(clip) else !staticCanvasMix && stillMoving,
                                            onStillCaptured = { image, position ->
                                                if (standby) retainGestureStill(clip, true, image, position)
                                                else onStillCaptured(image, position)
                                            },
                                            onResumed = { if (standby) pair?.gestureIncoming = null else onClipResumed() },
                                            onRenderedChanged = {
                                                if (standby) pair?.reportIncoming(it) else {
                                                    canvasSurfaceRendered = it
                                                    pair?.reportOutgoing(it)
                                                }
                                            },
                                            nowPlaying = true,
                                            organicReveal = if (standby) pair?.standbyReveal(!stillMoving) else null,
                                            frameCapturePx = if (!standby && canvasOwnsAmbient && tintsOffClip && !tabletArtworkBackdrop) {
                                                CANVAS_FRAME_CAPTURE_PX
                                            } else 0,
                                            onFrameCaptured = {
                                                if (!standby && canvasOwnsAmbient && !tabletArtworkBackdrop && !lyricsOpen && !queueOpen) {
                                                    canvasFrame = it
                                                }
                                            },
                                            refreshFrameEveryMs = if (
                                                standby || !canvasOwnsAmbient || tabletArtworkBackdrop || lyricsOpen || queueOpen || dockMoving
                                            ) null else meshRefreshMs,
                                            modifier = Modifier.fillMaxSize(),
                                        )
                                    }
                                    val incoming = autoMixFrames?.incoming
                                    if (gesturePair == null && incoming != null && pair?.liveOutgoing == true && !pair.liveIncoming) {
                                        AutoMixIncomingStill(incoming, pair::reveal, pair.generation)
                                    }
                                }
                            }
                            // The vinyl disc's glossy outer ring and solid centre, over the
                            // cover and turning with it — the mini player's disc,
                            // at sleeve size. Faded out with the collapse, where
                            // the sleeve is a thumbnail again.
                            if (vinylSleeve) {
                                Canvas(
                                    Modifier
                                        .fillMaxSize()
                                        .graphicsLayer { alpha = (1f - p()).coerceIn(0f, 1f) },
                                ) {
                                    // Vinyl proportions by diameter: solid black
                                    // centre 10%, artwork ring out to 70%, then
                                    // glossy black outer ring for the last 30%.
                                    val diameter = size.minDimension
                                    val radius = diameter / 2f
                                    drawCircle(
                                        brush = Brush.sweepGradient(
                                            listOf(
                                                Color.Black,
                                                Color(0xFF3A3A3A),
                                                Color.Black,
                                                Color(0xFF222222),
                                                Color.Black,
                                            ),
                                        ),
                                        radius = radius * 0.85f,
                                        style = Stroke(width = diameter * 0.15f),
                                    )
                                    drawCircle(color = Color.Black, radius = radius * 0.10f)
                                }
                                Box(
                                    Modifier
                                        .fillMaxSize()
                                        .graphicsLayer { alpha = (1f - p()).coerceIn(0f, 1f) }
                                        .border(0.5.dp, Color.White.copy(alpha = 0.18f), CircleShape),
                                )
                            }
                        }

                        // The vinyl ring effects, over the sleeve: the shine travelling the glossy
                        // outer ring and the ripples leaving the disc's edge.
                        if (vinylSleeve && (vinylRingShine || vinylRippleRings)) {
                            VinylRingEffects(
                                shine = vinylRingShine,
                                shineAngle = { vinylShineAngle.value },
                                ripple = vinylRippleRings,
                                ripplePhase = { vinylRipplePhase.value },
                                rippleAlpha = { vinylRippleAlpha },
                                modifier = Modifier
                                    .offset {
                                        IntOffset(
                                            (artStart() - artSize() / 4).roundToPx(),
                                            (artTop() - artSize() / 4).roundToPx(),
                                        )
                                    }
                                    .layout { measurable, constraints ->
                                        val side = (artSize() * 3 / 2).roundToPx()
                                        val placeable = measurable.measure(
                                            Constraints.fixed(side, side),
                                        )
                                        layout(constraints.maxWidth, 0) {
                                            placeable.place(0, 0)
                                        }
                                    }
                                    .graphicsLayer {
                                        alpha = (1f - p()).coerceIn(0f, 1f) * dockFade()
                                    },
                            )
                        }

                        // The card's slot: where the sleeve sits as a card, whether or
                        // not it is being drawn as one. Holds the stats line and takes
                        // the gestures, both of which belong to the card's place even
                        // while the artwork runs full bleed around it.
                        Box(
                            modifier = Modifier
                                // The lambda overload deliberately: the Dp one reads its arguments
                                // at composition, so an animated offset recomposes and re-measures
                                // this Box once per frame. Read at placement instead, the same
                                .offset { IntOffset(artStart().roundToPx(), artTop().roundToPx()) }
                                // What `.size(artSize)` measured, asked at measure
                                // time instead of composition.
                                .layout { measurable, constraints ->
                                    val side = artSize().roundToPx()
                                    val placeable = measurable.measure(
                                        constraints.constrain(Constraints.fixed(side, side)),
                                    )
                                    layout(placeable.width, placeable.height) { placeable.placeRelative(0, 0) }
                                }
                                // Where the dismiss band starts. Read here, above the paused
                                // shrink below, so the band covers the sleeve's slot rather than
                                // the 86% of it that is drawn while paused.
                                .onGloballyPositioned { dismissBandTop = it.boundsInRoot().top }
                                .graphicsLayer {
                                    // The paused shrink and the swipe nudge only make
                                    // sense on the full sleeve.
                                    val idle = cardScale()
                                    scaleX = idle
                                    scaleY = idle
                                    translationX = swipeSettle.value * (1f - p())
                                }
                                // Collapsed, the sleeve is the way back: tapping the
                                // thumbnail puts the queue or the lyrics away again.
                                .then(
                                    if (queueOpen || lyricsOpen) {
                                        Modifier.clickable {
                                            queueOpen = false
                                            closeLyrics()
                                        }
                                    } else {
                                        Modifier
                                    },
                                ),
                            contentAlignment = Alignment.Center,
                        ) {
                            // Best Part stays on the sleeve's bottom centre; the measured stream
                            // stats moved over the progress bar. Over a full-screen Spotify Canvas
                            // it leaves the sleeve entirely and sits left, just above the title —
                            WhileShown({ !collapsePastHalf && !spotifyCanvasFullscreen }) {
                                SleeveNerdStats(
                                    song = song,
                                    modifier = Modifier
                                        .align(Alignment.BottomCenter)
                                        .padding(horizontal = 10.dp, vertical = 8.dp)
                                        .graphicsLayer {
                                            alpha = (1f - p() * 2f) * spotifyChromeAlpha
                                            // Full screen, the art runs on past the
                                            // card's foot (the banner dissolving there,
                                            // or a Canvas to the screen's edges), so
                                            // the foot sits lower, nearer the title.
                                            translationY = BEST_PART_DROP.toPx() * (1f - p()) +
                                                BANNER_FOOT_DROP.toPx() * if (spotifyCanvasPresentation) {
                                                    1f - p()
                                                } else {
                                                    bannerShown()
                                                }
                                        },
                                    // Under the stats, or in their place with them off.
                                    bestPart = { BestPartPill(song, position, playerHaze, onSeek, overlayOpen = { overlayOpen.value }) },
                                )
                            }
                        }

                        // The music video, across the player's whole width — the same gutters as
                        // everything under it — at its own shape, centred where the sleeve's
                        // square sits.
                        if (videoMode) {
                            WhileShown({ !collapsePastHalf && !docking() }) {
                                val videoAspect by PlayerPlatform.host.musicVideoAspect
                                    .collectAsStateWithLifecycle()
                                val aspect = videoAspect.coerceIn(1f, 2.4f)
                                Box(
                                    modifier = Modifier
                                        .offset {
                                            if (squareVideo) {
                                                val side = artSize().roundToPx()
                                                return@offset IntOffset(
                                                    fromStart(artStart().roundToPx().toFloat(), side.toFloat()).roundToInt(),
                                                    artTop().roundToPx(),
                                                )
                                            }
                                            val height = (boxWidthPx / aspect).roundToInt()
                                            val centre = (artTop() + artSize() / 2).roundToPx()
                                            IntOffset(0, centre - height / 2)
                                        }
                                        .layout { measurable, _ ->
                                            val width = if (squareVideo) artSize().roundToPx() else boxWidthPx
                                            val height = if (squareVideo) width else (boxWidthPx / aspect).roundToInt()
                                            val placeable = measurable.measure(Constraints.fixed(width, height))
                                            layout(width, height) { placeable.placeRelative(0, 0) }
                                        }
                                        .graphicsLayer {
                                            alpha = (1f - p() * 2f).coerceIn(0f, 1f)
                                            translationX = swipeSettle.value * (1f - p())
                                        },
                                ) {
                                    // Black with a spinner under the picture until
                                    // its first frame lands.
                                    if (!videoRendered) {
                                        VideoLoadingBackdrop(
                                            Modifier
                                                .fillMaxSize()
                                                .clip(RoundedCornerShape(10.dp)),
                                        )
                                    }
                                    MusicVideoSurface(
                                        videoId = song.videoId,
                                        fit = !squareVideo,
                                        onRenderedChanged = { videoRendered = it },
                                        modifier = Modifier
                                            .fillMaxSize()
                                            .clip(RoundedCornerShape(10.dp)),
                                    )
                                    VideoCornerControls(
                                        fullscreen = false,
                                        onToggleFullscreen = enterFullscreen,
                                        onOpenQuality = { showVideoQuality = true },
                                        modifier = Modifier
                                            .align(Alignment.TopEnd)
                                            .padding(8.dp),
                                    )
                                }
                            }
                        }


                        // ---- Expanded lyrics preview ---- Between the sleeve and the title,
                        // expanded by default. Tapping it opens the full lyrics panel (the
                        // existing collapse into the header); back, the thumbnail, or the lyrics
                        if (lyricsPreviewHeight > 0.dp) {
                            WhileShown({ !collapsePastHalf }) {
                                ExpandedLyricsPreview(
                                    lines = lyricsTranslation.displayedLyrics,
                                    subLines = lyricsTranslation.subLines,
                                    trackKey = song.videoId,
                                    playhead = lyricsPlayhead,
                                    isPlaying = isPlaying && position.advancing,
                                    lyricsUnavailable = lyricsUnavailable,
                                    loadingText = lyricsLoadingText,
                                    onClick = openLyrics,
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .height((lyricsPreviewHeight - LYRICS_DROP).coerceAtLeast(0.dp))
                                        .offset { IntOffset(0, lyricsPreviewTop().roundToPx()) }
                                        .graphicsLayer {
                                            alpha = (1f - p() * 2f).coerceIn(0f, 1f) * spotifyChromeAlpha
                                        },
                                )
                            }
                        }

                        // ---- Title + menu ----
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                // Collapsed, this row shares the header with the sleeve rather
                                // than sitting under it, and the two are not the same height —
                                // centring the credits in the taller of the two boxes left them
                                .offset {
                                    IntOffset(
                                        x = 0,
                                        y = (
                                            currentTitleTop() -
                                                lerp(0.dp, (HEADER_HEIGHT - THUMB_SIZE) / 2, p())
                                        ).roundToPx(),
                                    )
                                }
                                // What `.padding(start = titleStart)` laid out, asked at
                                // measure time instead of composition.
                                .layout { measurable, constraints ->
                                    val start = titleStart().roundToPx()
                                    val placeable = measurable.measure(constraints.offset(horizontal = -start))
                                    layout(
                                        constraints.constrainWidth(placeable.width + start),
                                        constraints.constrainHeight(placeable.height),
                                    ) { placeable.placeRelative(start, 0) }
                                }
                                .height(HEADER_HEIGHT)
                                // Where the dismiss band ends — see its top on the artwork above.
                                .onGloballyPositioned { dismissBandBottom = it.boundsInRoot().bottom },
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Column(
                                Modifier
                                    .weight(1f)
                                    // The lyric style disc overlays the gap above repeat, at this
                                    // row's right end: the credits keep 72dp clear of it, so a
                                    // long title or artist line marquees before it can run under
                                    .offset { IntOffset(0, (4.dp * (1f - p())).roundToPx()) }
                                    .padding(end = 72.dp)
                                    // Scaling the already measured type is a draw-only
                                    // operation. Animating fontSize forced both marquee
                                    // texts through shaping and measurement every frame.
                                    .graphicsLayer {
                                        val scale = 1f - 0.2f * p()
                                        scaleX = scale
                                        scaleY = scale
                                        transformOrigin = TransformOrigin(0f, 0.5f)
                                    },
                            ) {

                                // Only while these credits are the screen. Collapsed into a header
                                // over the queue or the lyrics they are a label on a list, and a
                                // label that crawls pulls the eye off whatever is being read below
                                val scrolls = {
                                    !(lyricsOpen || queueOpen || queueDragging) && !collapsePastSettling
                                }
                                SlidingSongInfo(
                                    song = song,
                                    transition = infoTransition,
                                    modifier = Modifier.additiveChrome(LocalPlayerChrome.current),
                                ) { infoSong ->
                                    val song = infoSong
                                    // Stagger each block's artist only if its own title crawls.
                                    var titleOverflowing by remember { mutableStateOf(false) }
                                    val scrolling = scrolls()
                                    val artistColor = chromeWhite(0.55f)
                                    Column {
                                        MarqueeText(
                                            text = song.title,
                                            style = MaterialTheme.typography.titleLarge.copy(
                                                fontSize = 20.sp,
                                            ),
                                            color = Color.White,
                                            enabled = scrolling,
                                            // Before the title, in the artist line's
                                            // colour.
                                            leading = if (song.isExplicit == true) {
                                                { ExplicitBadge(color = artistColor) }
                                            } else {
                                                null
                                            },
                                            onOverflowChange = { titleOverflowing = it },
                                            // Only the tracks YouTube hands us a browse id for
                                            // lead anywhere; the rest stay plain text.
                                            modifier = Modifier.opensPage(song.albumId, onOpenAlbum),
                                        )
                                        ArtistCreditsMarquee(
                                            text = song.artist,
                                            credits = remember(song.artist, song.artists, song.artistId) {
                                                artistCredits(song.artist, song.artists, song.artistId)
                                            },
                                            style = MaterialTheme.typography.titleLarge.copy(
                                                fontWeight = FontWeight.W500,
                                                fontSize = 20.sp,
                                            ),
                                            color = artistColor,
                                            enabled = scrolling,
                                            // A title that's also scrolling gets to go first —
                                            // starting together reads as clutter, so the artist
                                            // waits a beat before it joins in.
                                            startDelayMillis = if (titleOverflowing) MARQUEE_ARTIST_STAGGER_MS else 0L,
                                            onOpenArtist = onOpenArtist,
                                        )
                                    }
                                }
                            }
                            // No transport in the title row: shuffle, previous, play/pause, next
                            // and repeat all live in the plain transport row over the progress
                            // bar, and the credits take the row's whole width.
                        }

                        // Canvas sandbox: Best Part at the left, directly above the title, never
                        // centred over the video and never stacked on the credits.
                        if (spotifyCanvasFullscreen) {
                            WhileShown({ !collapsePastHalf }) {
                                Box(
                                    modifier = Modifier
                                        .align(Alignment.BottomStart)
                                        .padding(bottom = HEADER_HEIGHT + 6.dp)
                                        .graphicsLayer {
                                            alpha = (1f - p() * 2f).coerceIn(0f, 1f) *
                                                spotifyChromeAlpha
                                        },
                                ) {
                                    BestPartPill(
                                        song = song,
                                        position = position,
                                        hazeState = playerHaze,
                                        onSeek = onSeek,
                                        overlayOpen = { overlayOpen.value },
                                        enabled = spotifyCanvasControlsOpen,
                                    )
                                }
                            }
                        }

                        // [lyricsOpen] asked first: a close has already hidden the
                        // panel, and doesn't then listen for the sleeve leaving the
                        // header — which is its first frame of moving.
                        val lyricsPanelVisible = lyricsOpen && collapseDone
                        if (lyricsPanelVisible || playerPrewarmStage >= 2) {
                                LyricsTranslationMotion(
                                    trigger = lyricsTranslation.transition,
                                    reduceMotion = lyricsTranslation.reduceMotion,
                                    modifier = Modifier
                                        .fillMaxSize()
                                        .padding(top = HEADER_HEIGHT)
                                        // Keep the prepared list measured but completely
                                        // outside hit-testing/drawing until it is needed.
                                        .offset {
                                            if (lyricsPanelVisible) IntOffset.Zero else IntOffset(100_000, 0)
                                        }
                                        // Arrives after the sleeve has finished collapsing into
                                        // the header rather than during — see [collapseDone].
                                        .graphicsLayer { alpha = if (lyricsPanelVisible) panelFade.value else 0f }
                                        // Above the mesh, so the share bar frosts the words
                                        // under it and not just the backdrop.
                                        .then(if (!frostOff) Modifier.hazeSource(queueHaze, zIndex = 1f) else Modifier),
                                ) { particleProgress ->
                                    LyricsPanel(
                                        lines = lyrics.orEmpty(),
                                        subLines = lyricsTranslation.subLines,
                                        trackKey = song.videoId,
                                        playhead = lyricsPlayhead,
                                        looking = !lyricsUnavailable,
                                        isPlaying = isPlaying && position.advancing,
                                        active = lyricsPanelVisible,
                                        onSeekToLine = seekToLyric,
                                        controlsOpen = lyricsControlsOpen,
                                        onRevealControls = { lyricsControlsOpen = true },
                                        onHideControls = { lyricsControlsOpen = false },
                                        translationProgress = particleProgress,
                                        onScrollingChange = { lyricsScrolling = it },
                                        canPick = lyricsShareEnabled,
                                        picking = lyricPicker.picking,
                                        picked = lyricPicker.picks,
                                        onPickLine = lyricPicker.pick,
                                        onTogglePick = lyricPicker.toggle,
                                        modifier = Modifier.fillMaxSize(),
                                    )
                                }

                            // Floated over the foot of the lyrics rather than placed in the
                            // controls below them.
                            val translateShown = lyricsPanelVisible && lyricsControlsOpen
                            val translateFade by animateFloatAsState(
                                targetValue = if (translateShown) 1f else 0f,
                                animationSpec = tween(if (translateShown) 220 else 160),
                                label = "translateFade",
                            )
                            if (translateFade > 0.01f && !lyricPicker.picking) {
                                Box(
                                    modifier = Modifier
                                        .align(Alignment.BottomStart)
                                        .graphicsLayer { alpha = translateFade },
                                ) {
                                    // Not tappable on the way out: a disc at 20%
                                    // opacity is on its way to gone, not a target.
                                    LyricsToggles(
                                        lyricsTranslation, lyrics, karaokeFeature, left = true,
                                        enabled = translateShown,
                                    )
                                }
                                Box(
                                    modifier = Modifier
                                        .align(Alignment.BottomEnd)
                                        .graphicsLayer { alpha = translateFade },
                                ) {
                                    LyricsToggles(
                                        lyricsTranslation, lyrics, karaokeFeature, left = false,
                                        enabled = translateShown, onKaraokeTouch = { lyricsControlsTouches++ },
                                    )
                                }
                            }
                            // The bar arrives and leaves without a transition of its own:
                            // it is an instruction over the words, and one that has to
                            // be legible the instant it is on. Anything that animated
                            // would be over the reader's first pick anyway.
                            if (lyricPicker.picking) {
                                LyricsPickBar(
                                    shareEnabled = lyricPicker.picks.isNotEmpty() &&
                                        !lyricPicker.overBudget,
                                    onCancel = lyricPicker.cancel,
                                    onShare = lyricPicker.share,
                                    hazeState = queueHaze,
                                    modifier = Modifier.align(Alignment.BottomCenter),
                                )
                            }
                        }

                        // Toggles and the queue arrive after the sleeve has finished travelling,
                        // and leave before it starts coming back. Held back until the sleeve has
                        // settled, exactly as the lyric sheet above is — except while a finger is
                        val queueContentHeight = (queueHostHeight - ART_BOX_TOP_PAD - 18.dp)
                            .coerceAtLeast(0.dp)
                        val queueDeckInset = (queueContentHeight - maxHeight).coerceAtLeast(0.dp)
                        val queuePanelVisible = !lyricsOpen &&
                            (queueDragging || (queueOpen && queueShowing && collapseDone))
                        if (queuePanelVisible || playerPrewarmStage >= 3 || queuePaneMounted) {
                            // Keep the pane prewarmed even if it was first opened on demand.
                            SideEffect { queuePaneMounted = true }
                            Column(
                                modifier = Modifier
                                    .fillMaxSize()
                                    .layout { measurable, constraints ->
                                        val height = queueContentHeight.roundToPx()
                                        val placeable = measurable.measure(
                                            constraints.copy(minHeight = height, maxHeight = height),
                                        )
                                        // Keep the parent's allocation for deck placement, but
                                        // never resize the queue's measured viewport mid-fling.
                                        layout(placeable.width, constraints.maxHeight) {
                                            placeable.placeRelative(0, 0)
                                        }
                                    }
                                    .padding(top = HEADER_HEIGHT)
                                    .offset {
                                        if (queuePanelVisible) IntOffset.Zero else IntOffset(100_000, 0)
                                    }
                                    .graphicsLayer {
                                        alpha = if (!queuePanelVisible) {
                                            0f
                                        } else if (queueDragging) {
                                            ((queueSlide.floatValue - 0.45f) / 0.55f).coerceIn(0f, 1f)
                                        } else {
                                            panelFade.value
                                        }
                                        translationY = if (queuePanelVisible) {
                                            (1f - queueSlide.floatValue) * 26.dp.toPx()
                                        } else {
                                            0f
                                        }
                                    },
                            ) {
                                InlineQueue(
                                    queue = queue,
                                    currentIndex = queueIndex,
                                    autoplayEnabled = autoplayEnabled,
                                    controlsLocked = controlsLocked,
                                    hazeState = queueHaze,
                                    onJumpTo = onJumpTo,
                                    onRemove = onRemoveFromQueue,
                                    onMove = onMoveInQueue,
                                    onClear = onClearQueue,
                                    onSongMenu = onQueueSongMenu,
                                    onScrollingChange = { queueScrolling = it },
                                    onSwipeToQueue = onQueueSwipeToQueue,
                                    gesturesEnabled = queuePanelVisible && queueOpen && !queueDragging,
                                    undoNotice = queueUndoNotice,
                                    selection = queueSelection,
                                    onBulkAction = onQueueBulkAction,
                                    onRemoveSelected = onQueueRemoveEntries,
                                    onDragActiveChange = onQueueDragActiveChange,
                                    onAddAllToPlaylist = onQueueAddAllToPlaylist,
                                    playerDeckInset = queueDeckInset,
                                    collapsePlayerOnScroll = true,
                                    onRevealPlayer = { if (!queueSelection.active) queueControlsOpen = true },
                                    onHidePlayer = { queueControlsOpen = false },
                                    modifier = Modifier.weight(1f),
                                    playbackControls = queuePlaybackControls,
                                    repeatMode = queueRepeatMode,
                                    presentationPending = queuePresentationPending,
                                    queueVisit = queueVisit,
                                )
                            }
                        }
                    }

                    // ---- Bottom: transport, progress, then toggles ---- One block, measured at
                    // its natural height and pinned to the foot of the player.
                    SlidingPlayerDeck(
                        // A pick owns the screen: the transport is hidden for as long
                        // as it is on, and a scroll that would reveal it is refused
                        // (see [LyricsPanel]'s bottom-half tap), so nothing brings the
                        // player back under somebody choosing lines.
                        visible = !lyricPicker.picking &&
                            (!lyricsOpen || lyricsControlsOpen) &&
                            (!queueOpen || (queueControlsOpen && !queueSelection.active)) &&
                            (!spotifyCanvasPresentation || spotifyCanvasControlsOpen || mixing),
                        reveal = playerDeckReveal,
                        // Back to the main player from lyrics or the queue with the deck stood
                        // down: the sleeve is about to come back out, so the deck has to hold its
                        // full height from the first frame.
                        fadeIn = { !lyricsOpen && !queueOpen && p() > 0f },
                    ) {
                    Column(
                        horizontalAlignment = Alignment.CenterHorizontally,
                    ) {
                    Column(
                        modifier = Modifier
                            .widthIn(max = PLAYER_MAX_WIDTH)
                            .fillMaxWidth(),
                        horizontalAlignment = Alignment.CenterHorizontally,
                    ) {
                    // The lyrics source label, only while the full panel is up: on the main player
                    // the expanded preview above the title is the lyrics, so no one-line strip
                    // sits here any more.
                    val lyricSlot by animateDpAsState(
                        targetValue = if (lyricsOpen) lyricSlotHeight else 0.dp,
                        label = "lyricSlot",
                    )
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(lyricSlot)
                            .then(if (lyricSlot < lyricSlotHeight) Modifier.clipToBounds() else Modifier),
                        contentAlignment = Alignment.CenterStart,
                    ) {
                        if (lyricsOpen) {
                            LyricsStatusWithChange(
                                status = lyricsTranslation.status,
                                onStatusClick = { showLyricsProviders = true },
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .offset(y = 6.dp)
                                    .padding(vertical = 4.dp),
                            )
                        }
                    }
                    // The transport first, under the title: shuffle, previous, play/pause, next
                    // and repeat as plain glyphs, then the stream stats pinned over the progress
                    // bar, then the bottom toolbar.
                    Spacer(Modifier.height(2.dp + controlSpread / 2))
                    // The same state and callbacks the queue's playback
                    // pills drive, so the transport and the queue never
                    // disagree about the mode.
                    TransportDock(
                        isPlaying = isPlaying,
                        isLoading = isLoading || audioVersionSwitching,
                        previousEnabled = !controlsLocked && (hasPrevious || pastRestartPoint),
                        nextEnabled = !controlsLocked && hasNext,
                        shuffleEnabled = shuffleEnabled,
                        repeatMode = repeatMode,
                        onPrevious = onPrevious,
                        onPlayPause = onPlayPause,
                        onNext = onNext,
                        onToggleShuffle = onToggleShuffle,
                        onCycleRepeat = onCycleRepeat,
                        showLyricStyleButton = !lyricsOpen,
                        animationsActive = !lyricPicker.picking &&
                            (!lyricsOpen || lyricsControlsOpen) &&
                            (!queueOpen || queueControlsOpen) &&
                            (!spotifyCanvasPresentation || spotifyCanvasControlsOpen || mixing),
                    )
                    Spacer(Modifier.height(6.dp))
                    // The stream stats, centred over the progress bar and
                    // pinned to it: the format line sits directly above
                    // the bar, under the transport, rather than beside
                    // the title.
                    StreamStatsLine(song)
                    val transitionWindow by PlayerSettings.smartTransitionWindow.collectAsStateWithLifecycle()
                    PlayerScrubber(
                        shown = shown,
                        durationMs = durationMs,
                        loading = versionSwitching,
                        mixing = mixing && !scrub.scrubbing,
                        // Hidden while scrubbing: the planner is still
                        // describing where the transition *would* be, and a
                        // marker under a finger moving the playhead invites
                        // reading it as a drag target.
                        transitionWindow = transitionWindow
                            ?.takeIf { !scrub.scrubbing && it.end > it.start }
                            ?.let { it.start..it.end },
                        onScrub = onScrub,
                        onScrubFinished = onScrubFinished,
                        wavy = true,
                        isPlaying = isPlaying,
                    ) {
                        PlaybackQualityLabel(
                            song = song,
                            isLoading = isLoading,
                            modifier = Modifier
                                .align(Alignment.Center)
                                .padding(horizontal = 8.dp),
                        )
                    }
                    Spacer(Modifier.height(10.dp + controlSpread / 2))

                    playerActions()
                    Spacer(Modifier.height(14.dp))
                    }
                    }
                    }
                    }
                    }
                }
                // Star + ⋯, top-right, on the caption line above the sleeve,
                // held in one floating pill.
                    Box(
                        modifier = Modifier
                            .align(Alignment.TopEnd)
                            .zIndex(2f)
                            // On the "Playing from" caption's line, clear of the artwork: the
                            // pill's buttons are the same 34dp targets the discs were, starting at
                            // the status bar's foot above the sleeve, which starts a top strip
                            .padding(
                                top = statusBarTop,
                                end = PLAYER_GUTTER - 8.dp,
                            )
                            .offset(y = (-4).dp)
                            .graphicsLayer { alpha = spotifyChromeAlpha },
                    ) {
                        // Star and ⋯ in the top-right corner, on the caption line. Guests get no
                        // star, since there's no account to record it against — except on a local
                        // file or a finished download, whose star is the device's own Liked
                            PlayerActionPill { pillInk ->
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                if (signedIn || song.localUri != null) {
                                    val liked = likeStatus == LikeStatus.LIKE
                                    CircleGlyph(
                                        icon = if (liked) LilyBloomIcons.StarFilled else LilyBloomIcons.Star,
                                        contentDescription = stringResource(
                                            if (liked) Res.string.remove_from_liked else Res.string.like,
                                        ),
                                        onClick = onToggleLike,
                                        active = liked,
                                        haptic = if (liked) Haptic.ToggleOff else Haptic.ToggleOn,
                                        showDisc = liked,
                                        iconSize = 22.dp,
                                        tint = pillInk,
                                        modifier = Modifier.size(34.dp),
                                    )
                                    Spacer(Modifier.width(8.dp))
                                }
                                // While the lyrics are up the menu glyph becomes the share entry:
                                // the same pick mode a long-press on a line opens, only on phones
                                // where a card can actually be made. While picking it is the way
                                val lyricsShareGlyphVisible = lyricsOpen && collapseDone && lyricsShareEnabled &&
                                    !lyrics.isNullOrEmpty() && (!lyricsControlsOpen || lyricPicker.picking)
                                CircleGlyph(
                                    icon = when {
                                        showRevertCue -> Icons.AutoMirrored.Rounded.Undo
                                        lyricsShareGlyphVisible && lyricPicker.picking -> Icons.Rounded.Close
                                        lyricsShareGlyphVisible -> Icons.Rounded.IosShare
                                        else -> Icons.Rounded.MoreHoriz
                                    },
                                    contentDescription = stringResource(
                                        when {
                                            showRevertCue -> Res.string.more
                                            lyricsShareGlyphVisible && lyricPicker.picking -> Res.string.cancel
                                            lyricsShareGlyphVisible -> Res.string.share
                                            else -> Res.string.more
                                        },
                                    ),
                                    onClick = when {
                                        showRevertCue -> onOpenMenu
                                        lyricsShareGlyphVisible && lyricPicker.picking -> lyricPicker.cancel
                                        lyricsShareGlyphVisible -> lyricPicker.beginPicking
                                        else -> onOpenMenu
                                    },
                                    haptic = if (lyricsShareGlyphVisible && !showRevertCue) {
                                        Haptic.Select
                                    } else {
                                        Haptic.Tap
                                    },
                                    onLongClick = if (!showRevertCue &&
                                        !lyricsShareGlyphVisible
                                    ) {
                                        onOpenMenu
                                    } else {
                                        null
                                    },
                                    modifier = Modifier.size(34.dp).menuAnchor(),
                                    showDisc = false,
                                    iconSize = 22.dp,
                                    tint = pillInk,
                                )
                            }
                            }
                    }

            }
        }
    }
}

/** The vinyl glow: the artwork's dominant colour as a soft radial wash behind the disc. */
@Composable
private fun VinylGlow(artworkUrl: String?, modifier: Modifier = Modifier) {
    val color = rememberArtworkColors(artworkUrl).colors.firstOrNull() ?: return
    Canvas(modifier.fillMaxSize()) {
        val radius = size.minDimension / 2f
        drawCircle(
            brush = Brush.radialGradient(
                colors = listOf(
                    color.copy(alpha = 0.50f),
                    color.copy(alpha = 0.22f),
                    Color.Transparent,
                ),
                center = center,
                radius = radius,
            ),
            radius = radius,
            center = center,
        )
    }
}

/** The vinyl ring effects over the disc, on the same oversized canvas as [VinylGlow]: the disc
 * occupies the middle two thirds, so its diameter is two thirds of the canvas and its glossy ring
 * is the band the sleeve itself draws. */
@Composable
private fun VinylRingEffects(
    shine: Boolean,
    shineAngle: () -> Float,
    ripple: Boolean,
    ripplePhase: () -> Float,
    rippleAlpha: () -> Float,
    modifier: Modifier = Modifier,
) {
    Canvas(modifier.fillMaxSize()) {
        val diameter = size.minDimension * 2f / 3f
        val radius = diameter / 2f
        if (ripple) {
            val fade = rippleAlpha()
            if (fade > 0f) {
                for (ring in 0..1) {
                    val phase = (ripplePhase() + ring / 2f) % 1f
                    drawCircle(
                        color = Color.White.copy(alpha = (1f - phase) * 0.35f * fade),
                        radius = radius * (1f + 0.30f * phase),
                        center = center,
                        style = Stroke(width = diameter * 0.012f * (1f - phase) + 1f),
                    )
                }
            }
        }
        if (shine) {
            val ringRadius = radius * 0.85f
            rotate(degrees = shineAngle(), pivot = center) {
                drawArc(
                    brush = Brush.sweepGradient(
                        0f to Color.White.copy(alpha = 0.60f),
                        0.14f to Color.Transparent,
                        0.86f to Color.Transparent,
                        1f to Color.White.copy(alpha = 0.60f),
                        center = center,
                    ),
                    startAngle = -45f,
                    sweepAngle = 90f,
                    useCenter = false,
                    topLeft = Offset(center.x - ringRadius, center.y - ringRadius),
                    size = Size(ringRadius * 2f, ringRadius * 2f),
                    style = Stroke(width = diameter * 0.15f, cap = StrokeCap.Round),
                )
            }
        }
    }
}

/** The upward half of the sleeve's vertical gesture: dragged up, the artwork block pulls the queue
 * in behind it, following the finger the whole way and settling to whichever end it was nearer on
 * release. */
private suspend fun AwaitPointerEventScope.dragQueueIn(
    down: PointerInputChange,
    travel: Float,
    slide: MutableFloatState,
    onHold: (Boolean) -> Unit,
    onSettle: (Boolean) -> Unit,
) {
    // A block with nowhere to travel — a player not yet measured — would divide
    // by nothing and snap the queue open on the first pixel of movement.
    if (travel < 1f) return

    var pulled = 0f
    val drag = awaitVerticalTouchSlopOrCancellation(down.id) { change, overSlop ->
        if (overSlop < 0f) {
            pulled = -overSlop
            change.consume()
        }
    }
    if (drag == null || pulled <= 0f) return

    onHold(true)
    val velocity = VelocityTracker()
    velocity.addPointerInputChange(drag)
    slide.floatValue = (pulled / travel).coerceIn(0f, 1f)
    verticalDrag(drag.id) { change ->
        velocity.addPointerInputChange(change)
        pulled -= change.positionChange().y
        slide.floatValue = (pulled / travel).coerceIn(0f, 1f)
        change.consume()
    }

    // A flick decides on its own — it says "open" without asking the finger to
    // travel at all. Anything slower goes to whichever end it got nearer to.
    val flick = -velocity.calculateVelocity().y
    val open = when {
        flick >= QUEUE_FLICK_VELOCITY -> true
        flick <= -QUEUE_FLICK_VELOCITY -> false
        else -> slide.floatValue >= QUEUE_CARRY_FRACTION
    }
    onHold(false)
    onSettle(open)
}
