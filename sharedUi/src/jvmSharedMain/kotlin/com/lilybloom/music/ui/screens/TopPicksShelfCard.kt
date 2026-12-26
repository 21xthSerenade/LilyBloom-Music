package com.lilybloom.music.ui.screens

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.State
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import kotlinx.coroutines.delay
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.lilybloom.music.ui.AppUi
import com.lilybloom.music.ui.player.PlayerPlatform
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.PointerId
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.boundsInWindow
import androidx.compose.ui.layout.findRootCoordinates
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.foundation.lazy.grid.items as gridItems
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil3.compose.AsyncImage
import com.lilybloom.music.data.model.HEADER_ART_PX
import com.lilybloom.music.data.model.TopPick
import com.lilybloom.music.data.model.TopPickKind
import com.lilybloom.music.data.model.TopPickMood
import com.lilybloom.music.sharedui.resources.*
import com.lilybloom.music.ui.components.contextClick
import com.lilybloom.music.ui.components.longPressMenuClickable
import com.lilybloom.music.ui.components.thumbnailBorder
import org.jetbrains.compose.resources.painterResource
import org.jetbrains.compose.resources.stringResource

/** What a card says: the small coloured line, the title, and an optional line under it. */
private class CardText(val eyebrow: String, val title: String, val subtitle: String)

@Composable
private fun cardText(pick: TopPick, listenerName: String?): CardText {
    val artist = pick.artistName.orEmpty()
    return when (pick.kind) {
        TopPickKind.LATEST_RELEASE -> CardText(
            eyebrow = stringResource(Res.string.top_pick_new_from, artist),
            title = pick.title,
            subtitle = localizeCardSubtitle(pick.subtitle),
        )
        TopPickKind.PERSONAL_STATION -> CardText(
            eyebrow = stringResource(Res.string.top_pick_made_for_you),
            title = listenerName?.substringBefore(' ')?.takeIf { it.isNotBlank() }
                ?.let { stringResource(Res.string.top_pick_named_station, it) }
                ?: stringResource(Res.string.top_pick_your_station),
            subtitle = "",
        )
        TopPickKind.MOOD -> {
            val mood = pick.mood ?: TopPickMood.FEEL_GOOD
            CardText(
                eyebrow = stringResource(Res.string.top_pick_mood_for_you),
                title = stringResource(mood.titleRes()),
                subtitle = stringResource(mood.lineRes()),
            )
        }
        TopPickKind.ARTIST_AND_SIMILAR -> CardText(
            eyebrow = stringResource(Res.string.top_pick_featuring, artist),
            title = stringResource(Res.string.top_pick_and_similar, artist),
            subtitle = "",
        )
        TopPickKind.FEATURED_ARTIST -> CardText(
            eyebrow = stringResource(Res.string.top_pick_featuring, artist),
            title = pick.title,
            subtitle = pick.subtitle,
        )
        TopPickKind.NEW_RELEASE_MIX -> CardText(
            eyebrow = stringResource(Res.string.top_pick_made_for_you),
            title = pick.title,
            subtitle = pick.subtitle,
        )
        TopPickKind.DISCOVERY_STATION -> CardText(
            eyebrow = stringResource(Res.string.top_pick_made_for_you),
            title = stringResource(Res.string.top_pick_discovery_station),
            subtitle = "",
        )
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
internal fun TopPickCard(
    pick: TopPick,
    listenerName: String?,
    onClick: (TopPick, String) -> Unit,
    onLongPress: ((TopPick) -> Unit)?,
    /** The card's place in the row, for the shine's stagger and visibility. */
    index: Int,
    rowState: LazyListState,
    /** Steps each time the row comes to rest, un-read; see [TopPicksShelf]. */
    shineEpoch: State<Int>,
    modifier: Modifier,
) {
    val text = cardText(pick, listenerName)
    val longPress = remember(pick, onLongPress) { onLongPress?.let { held -> { held(pick) } } }
    val visibility = remember { CardVisibility() }
    val shine = rememberLaminatedShine(index, rowState, shineEpoch, visibility)
    var pressAt by remember { mutableStateOf<Offset?>(null) }
    LaunchedEffect(pressAt) {
        if (pressAt != null) {
            delay(PRESS_TILT_HOLD_MS)
            pressAt = null
        }
    }
    var cardSize by remember { mutableStateOf(IntSize.Zero) }
    val pressed = pressAt
    val tiltY by animateFloatAsState(
        targetValue = if (pressed != null && cardSize.width > 0) {
            (pressed.x / cardSize.width - 0.5f) * 2f * MAX_TILT_Y_DEGREES
        } else {
            0f
        },
        animationSpec = spring(dampingRatio = 0.55f, stiffness = 380f),
        label = "topPickTiltY",
    )
    val tiltX by animateFloatAsState(
        targetValue = if (pressed != null && cardSize.height > 0) {
            -(pressed.y / cardSize.height - 0.5f) * 2f * MAX_TILT_X_DEGREES
        } else {
            0f
        },
        animationSpec = spring(dampingRatio = 0.55f, stiffness = 380f),
        label = "topPickTiltX",
    )
    val pressScale by animateFloatAsState(
        targetValue = if (pressed != null) 0.985f else 1f,
        animationSpec = spring(dampingRatio = 0.6f, stiffness = 380f),
        label = "topPickPressScale",
    )
    val density = LocalDensity.current.density
    CompositionLocalProvider(LocalCardVisibility provides visibility) {
    Box(
        modifier = modifier
            .aspectRatio(TOP_PICK_RATIO)
            .onSizeChanged { cardSize = it }
            .onGloballyPositioned { coordinates ->
                // Thresholds only, written when they cross: the card's
                // motion reads them, composition does not, so a scroll
                // frame that crosses nothing recomposes nothing.
                val bounds = coordinates.boundsInWindow()
                val root = coordinates.findRootCoordinates().size
                val overlapWidth = minOf(bounds.right, root.width.toFloat()) -
                    maxOf(bounds.left, 0f)
                val overlapHeight = minOf(bounds.bottom, root.height.toFloat()) -
                    maxOf(bounds.top, 0f)
                visibility.update(
                    any = overlapWidth > 0f && overlapHeight > 0f,
                    mostly = overlapWidth > 0f && bounds.height > 0f &&
                        overlapHeight >= bounds.height * 0.55f,
                )
            }
            .graphicsLayer {
                rotationX = tiltX
                rotationY = tiltY
                scaleX = pressScale
                scaleY = pressScale
                cameraDistance = 14f * density
            }
            .clip(TopPickShape)
            .thumbnailBorder(TopPickShape)
            .background(MaterialTheme.colorScheme.surfaceVariant)
            .pointerInput(Unit) {
                var downAt: Offset? = null
                var downId: PointerId? = null
                awaitPointerEventScope {
                    while (true) {
                        val change = awaitPointerEvent(PointerEventPass.Initial)
                            .changes.firstOrNull() ?: continue
                        when {
                            change.pressed && change.id != downId -> {
                                downAt = change.position
                                downId = change.id
                                pressAt = change.position
                            }
                            change.pressed -> {
                                val start = downAt
                                if (start != null &&
                                    (change.position - start).getDistance() >
                                    viewConfiguration.touchSlop
                                ) {
                                    downAt = null
                                    pressAt = null
                                }
                            }
                            else -> {
                                downAt = null
                                downId = null
                                pressAt = null
                            }
                        }
                    }
                }
            }
            .longPressMenuClickable(onClick = { onClick(pick, text.title) }, onLongClick = longPress)
            .contextClick(longPress),
    ) {
        val eyebrowColor: Color
        val branded: Boolean
        when (pick.kind) {
            TopPickKind.PERSONAL_STATION -> {
                PersonalStationArt(Modifier.fillMaxSize())
                eyebrowColor = Color(0xFFFFD2DA)
                branded = true
            }
            TopPickKind.DISCOVERY_STATION -> {
                DiscoveryStationArt(Modifier.fillMaxSize())
                eyebrowColor = Color(0xFFCDBDFF)
                branded = true
            }
            TopPickKind.MOOD -> {
                val mood = pick.mood ?: TopPickMood.FEEL_GOOD
                val style = remember(mood) { mood.style() }
                MoodArt(mood, style, Modifier.fillMaxSize())
                eyebrowColor = style.eyebrow
                branded = true
            }
            TopPickKind.ARTIST_AND_SIMILAR -> {
                val palette = collagePalette(pick.artistName.orEmpty())
                ArtistCollageArt(pick.images, palette, Modifier.fillMaxSize())
                eyebrowColor = palette.eyebrow
                branded = true
            }
            TopPickKind.LATEST_RELEASE, TopPickKind.NEW_RELEASE_MIX -> {
                ReleaseArt(
                    pick.images.firstOrNull(),
                    Modifier.fillMaxSize(),
                    motion = pick.takeIf { it.kind == TopPickKind.LATEST_RELEASE }?.let { release ->
                        CardMotionSource(release.browseId ?: release.title) {
                            AppUi.host.releaseMotion(release.title, release.artistName.orEmpty())
                        }
                    },
                )
                eyebrowColor = PhotoEyebrow
                branded = false
            }
            TopPickKind.FEATURED_ARTIST -> {
                val coverUrl = remember(pick.images) {
                    pick.images.firstOrNull().croppedAt(HEADER_ART_PX * 3 / 4, HEADER_ART_PX)
                }
                AsyncImage(
                    model = coverUrl.whenArtworkReady(),
                    contentDescription = null,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier.fillMaxSize(),
                )
                val disableArtistVideo by PlayerPlatform.host.settings.disableArtistVideo.collectAsStateWithLifecycle()
                CardMotion(if (disableArtistVideo) null else pick.artistMotion(), Modifier.fillMaxSize())
                Box(
                    Modifier
                        .fillMaxSize()
                        .background(PhotoFootBrush),
                )
                eyebrowColor = PhotoEyebrow
                branded = false
            }
        }
        LaminatedGlass(shine, Modifier.fillMaxSize())
        if (branded) {
            Icon(
                painter = painterResource(Res.drawable.ic_lily_white),
                contentDescription = null,
                tint = Color.White,
                modifier = Modifier
                    .align(Alignment.TopEnd)
                    .padding(top = 12.dp, end = 12.dp)
                    .height(15.dp)
                    .aspectRatio(730f / 484f),
            )
        }
        CardCaption(text, eyebrowColor, Modifier.align(Alignment.BottomStart))
    }
    }
}

@Composable
private fun CardCaption(text: CardText, eyebrowColor: Color, modifier: Modifier) {
    val typography = MaterialTheme.typography
    val eyebrowStyle = remember(typography) {
        typography.bodyMedium.copy(fontSize = 13.sp, lineHeight = 16.sp)
    }
    val titleStyle = remember(typography) {
        typography.titleMedium.copy(
            fontSize = 17.sp,
            lineHeight = 21.sp,
            fontWeight = FontWeight.SemiBold,
        )
    }
    Column(
        modifier = modifier
            .fillMaxWidth()
            .padding(start = 16.dp, end = 16.dp, bottom = 16.dp),
    ) {
        Text(
            text = text.eyebrow,
            style = eyebrowStyle,
            color = eyebrowColor,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
        Text(
            text = text.title,
            style = titleStyle,
            color = Color.White,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
        )
        if (text.subtitle.isNotBlank()) {
            Text(
                text = text.subtitle,
                style = eyebrowStyle,
                color = Color.White.copy(alpha = 0.86f),
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

/** The line above the title on a photo card: white, let through. */
private val PhotoEyebrow = Color.White.copy(alpha = 0.62f)

/** Constant card gradients, built once rather than per card recomposition. */
private val PhotoFootBrush = Brush.verticalGradient(
    0.45f to Color.Transparent,
    0.72f to Color.Black.copy(alpha = 0.45f),
    1f to Color.Black.copy(alpha = 0.82f),
)

internal val ReleaseToneBrush = Brush.verticalGradient(
    0.6f to Color.Black.copy(alpha = 0.08f),
    1f to Color.Black.copy(alpha = 0.38f),
)

internal val ReleaseFadeMaskBrush = Brush.verticalGradient(
    0.78f to Color.Black,
    1f to Color.Transparent,
)

/** How far a pressed card tips toward the finger, at its very edge. */
private const val MAX_TILT_Y_DEGREES = 5f
private const val MAX_TILT_X_DEGREES = 4f

/** Past this, a press is a hold for the menu and the tilt stands down. */
private const val PRESS_TILT_HOLD_MS = 650L
