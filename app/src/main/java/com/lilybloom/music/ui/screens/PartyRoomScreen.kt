package com.lilybloom.music.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.basicMarquee
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.gestures.detectDragGesturesAfterLongPress
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.unit.IntSize
import androidx.compose.foundation.layout.offset
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.border
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.zIndex
import kotlin.math.roundToInt
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.ime
import androidx.compose.foundation.layout.union
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.union
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.MoreVert
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.SkipNext
import androidx.compose.material.icons.rounded.SkipPrevious
import androidx.compose.material.icons.rounded.Shuffle
import androidx.compose.material.icons.rounded.Repeat
import androidx.compose.material.icons.rounded.RepeatOne
import androidx.compose.material.icons.rounded.HowToVote
import androidx.compose.material.icons.rounded.PlaylistPlay
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Groups
import androidx.compose.material.icons.rounded.Translate
import androidx.compose.material.icons.rounded.Language
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.ButtonDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.blur
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import coil3.compose.AsyncImage
import coil3.imageLoader
import coil3.request.ImageRequest
import androidx.compose.ui.platform.LocalContext
import com.lilybloom.music.R
import com.lilybloom.music.data.settings.AppSettings
import com.lilybloom.music.ui.components.iosMenuPanel
import com.lilybloom.music.ui.components.LocalAppBackdrop
import com.lilybloom.music.ui.components.LocalLiquidGlassEnabled
import com.lilybloom.music.ui.components.glass.glassSource
import com.lilybloom.music.ui.components.glass.rememberLayerGlassBackdrop
import com.lilybloom.music.ui.components.isGlassSupported
import com.lilybloom.music.ui.components.liquidGlass
import com.lilybloom.music.ui.components.lightweightLiquidGlass
import com.lilybloom.music.ui.components.liquidBubblePress
import com.lilybloom.music.ui.player.PlayerScrubber
import com.lilybloom.music.data.YtMusicRepository
import com.lilybloom.music.data.listentogether.ListenTogether
import com.lilybloom.music.data.listentogether.PartyActivity
import com.lilybloom.music.data.listentogether.PartyChatMessage
import com.lilybloom.music.data.listentogether.PartyMember
import com.lilybloom.music.data.listentogether.PartyTrack
import com.lilybloom.music.data.lyrics.LyricLine
import com.lilybloom.music.data.lyrics.LyricsRepository
import com.lilybloom.music.data.lyrics.LyricsTranslation
import com.lilybloom.music.data.model.SearchFilter
import com.lilybloom.music.data.model.SearchResult
import com.lilybloom.music.data.model.Song
import com.lilybloom.music.data.model.UserPlaylist
import com.lilybloom.music.data.model.artworkAt
import com.lilybloom.music.playback.PlaybackPosition
import com.lilybloom.music.ui.components.IosSwitch
import com.lilybloom.music.ui.icons.SfIcons
import com.lilybloom.music.ui.player.LyricMotionStyleButton
import com.lilybloom.music.ui.player.SyncedLyricsPanel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import android.app.Activity
import android.view.Window
import android.view.WindowManager
import androidx.compose.ui.platform.LocalContext
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope

private enum class RoomTab { Chat, Lyrics, Queue, Members }

/**
 * The room's soft-input pin, reference counted across overlapping room
 * compositions. AnimatedContent keeps the exiting room composed while the
 * entering one starts, so a plain capture-and-restore lets the old room's
 * dispose restore a stale mode over the new room's pin and the composer
 * relapses until the room is left and re-entered. The first acquire captures
 * the mode to restore, later acquires only deepen the count, and the restore
 * happens once, when the last room leaves. Main thread only, like the
 * composition and lifecycle callbacks that call it.
 */
internal object RoomSoftInputPin {
    private var depth = 0
    private var previousMode: Int? = null

    fun acquire(window: Window?) {
        if (window == null) return
        if (depth == 0) {
            val current = window.attributes.softInputMode
            // A mode already pinned with nobody holding it is a leak from an
            // earlier room, not a mode worth restoring to the rest of the app.
            previousMode = current.takeIf {
                it and WindowManager.LayoutParams.SOFT_INPUT_MASK_ADJUST !=
                    WindowManager.LayoutParams.SOFT_INPUT_ADJUST_NOTHING
            } ?: WindowManager.LayoutParams.SOFT_INPUT_ADJUST_UNSPECIFIED
        }
        depth++
        apply(window)
    }

    /** Re-pin if anything reset the window mode while a room is composed. */
    fun apply(window: Window?) {
        if (window == null || depth == 0) return
        if (window.attributes.softInputMode !=
            WindowManager.LayoutParams.SOFT_INPUT_ADJUST_NOTHING
        ) {
            window.setSoftInputMode(WindowManager.LayoutParams.SOFT_INPUT_ADJUST_NOTHING)
        }
    }

    fun release(window: Window?) {
        if (window == null || depth == 0) return
        depth--
        if (depth == 0) {
            previousMode?.let(window::setSoftInputMode)
            previousMode = null
        }
    }
}

/**
 * The room as one full screen: song card, info pill, and four tabs whose panels
 * scroll their own contents. The page itself never scrolls.
 */
@Composable
internal fun PartyRoomScreen(
    state: ListenTogether.State,
    chatMessages: List<PartyChatMessage>,
    pinnedMessageId: String?,
    activity: List<PartyActivity>,
    typingNames: List<String>,
    onBack: () -> Unit,
    onShareInvite: () -> Unit,
    onLeave: () -> Unit,
) {
    var tab by remember { mutableStateOf(RoomTab.Chat) }
    val glassOn = LocalLiquidGlassEnabled.current && isGlassSupported()
    val roomBackdrop = rememberLayerGlassBackdrop()
    val density = LocalDensity.current
    val imeBottomPx = WindowInsets.ime.getBottom(density)
    val keyboardOpen = imeBottomPx > 0
    // The manifest leaves soft input unspecified, so the system resizes the
    // window for the keyboard and Compose still reports the full IME inset:
    // padding by that inset inside the already-shrunk window doubles the
    // keyboard height and floats the composer far above it. Guessing the
    // resize from layout height failed here because this screen sits inside
    // AnimatedContent, whose content constraints stay full height. Pin the
    // room to adjustNothing instead: the window never resizes or pans, and
    // the live IME inset alone lifts the composer, tracking keyboard resize
    // and any DPI with no fixed numbers.
    val context = LocalContext.current
    val hostActivity = remember(context) {
        var ctx: android.content.Context? = context
        while (ctx is android.content.ContextWrapper && ctx !is Activity) ctx = ctx.baseContext
        ctx as? Activity
    }
    DisposableEffect(hostActivity) {
        val window = hostActivity?.window
        RoomSoftInputPin.acquire(window)
        onDispose { RoomSoftInputPin.release(window) }
    }
    // The pin used to be applied once, so anything that reset the window
    // mode while the room stayed composed (a sheet or dialog window coming
    // and going, the gallery picker pausing the activity, an overlapping
    // room copy disposing late) left the composer floating or buried until
    // the room was left and re-entered. Reapply on every recomposition,
    // which covers tab switches and the emoji panel, and again on resume,
    // which covers returning from the gallery with no state change. The
    // previous mode is restored only when the last room leaves.
    SideEffect { RoomSoftInputPin.apply(hostActivity?.window) }
    LifecycleEventEffect(Lifecycle.Event.ON_RESUME) {
        RoomSoftInputPin.apply(hostActivity?.window)
    }
    BoxWithConstraints(Modifier.fillMaxSize()) {
        if (glassOn) {
            Box(
                Modifier.fillMaxSize().glassSource(roomBackdrop)
                    .background(MaterialTheme.colorScheme.background),
            ) {
                // Uniform backdrop: a blurred artwork layer broke into a
                // visible horizontal seam where its bright region ended,
                // in every tab. Glass sampling a flat theme backdrop stays
                // even across the whole panel.
                Box(
                    Modifier.fillMaxSize().background(
                        MaterialTheme.colorScheme.background,
                    ),
                )
            }
        }
        CompositionLocalProvider(LocalAppBackdrop provides roomBackdrop) {
    Column(
        Modifier
            .fillMaxSize()
            .windowInsetsPadding(WindowInsets.statusBars)
            .windowInsetsPadding(WindowInsets.ime.union(WindowInsets.navigationBars))
            .padding(horizontal = 16.dp, vertical = if (keyboardOpen) 6.dp else 10.dp),
    ) {
        RoomSongCard(state, onBack, compact = keyboardOpen)
        Spacer(Modifier.height(if (keyboardOpen) 6.dp else 10.dp))
        RoomInfoPill(
            state,
            onShareInvite,
            onMembers = { tab = RoomTab.Members },
            onQueue = { tab = RoomTab.Queue },
        )
        Spacer(Modifier.height(if (keyboardOpen) 6.dp else 10.dp))
        RoomTabs(tab) { tab = it }
        Spacer(Modifier.height(if (keyboardOpen) 6.dp else 10.dp))
        Box(
            Modifier
                .fillMaxWidth()
                .weight(1f)
                .roomGlass(
                    RoundedCornerShape(24.dp),
                    fallbackColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.45f),
                ),
        ) {
            when (tab) {
                RoomTab.Chat -> PartyChat(
                    state, chatMessages, pinnedMessageId, activity, typingNames,
                    modifier = Modifier.fillMaxSize(),
                )
                RoomTab.Lyrics -> RoomLyrics(state)
                RoomTab.Queue -> RoomQueue(state)
                RoomTab.Members -> RoomMembers(state, onLeave)
            }
        }
    }
        }
    }
}

/** Real liquid glass when Appearance enables it, flat fallback otherwise. */
@Composable
internal fun Modifier.roomGlass(
    shape: RoundedCornerShape,
    fallbackColor: Color,
    glassAlpha: Float = 0.4f,
): Modifier {
    val reduceDynamicBlur by AppSettings.reduceDynamicBlur.collectAsStateWithLifecycle()
    return if (LocalLiquidGlassEnabled.current && isGlassSupported() && !reduceDynamicBlur) {
        this.liquidGlass(shape)
    } else {
        this.lightweightLiquidGlass(shape, fallbackColor, glassAlpha)
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun RoomSongCard(state: ListenTogether.State, onBack: () -> Unit, compact: Boolean = false) {
    val track = state.playback.track
    val locked = state.controlsLocked
    var positionMs by remember { mutableLongStateOf(0L) }
    var scrubbing by remember { mutableStateOf<Float?>(null) }
    LaunchedEffect(state.playback.seq, state.playback.isPlaying) {
        while (true) {
            positionMs = ListenTogether.partyPositionMs() ?: 0L
            delay(250)
        }
    }
    val localDurationMs by ListenTogether.localTrackDurationMs.collectAsStateWithLifecycle()
    val durationMs = track?.durationMs?.takeIf { it > 0L }
        ?: state.queue.items.firstOrNull { it.videoId == track?.videoId }?.durationMs?.takeIf { it > 0L }
        ?: localDurationMs
    val voted = state.you?.memberId != null && state.you?.memberId in state.playback.skipVoters
    Column(
        Modifier
            .fillMaxWidth()
            .roomGlass(
                RoundedCornerShape(24.dp),
                fallbackColor = MaterialTheme.colorScheme.surfaceVariant,
            )
            .padding(horizontal = 8.dp, vertical = if (compact) 6.dp else 10.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            IconButton(onClick = onBack) {
                Icon(
                    Icons.AutoMirrored.Rounded.ArrowBack,
                    contentDescription = stringResource(R.string.back),
                    tint = MaterialTheme.colorScheme.onSurface,
                )
            }
            if (track?.thumbnailUrl != null) {
                AsyncImage(
                    model = track.thumbnailUrl.artworkAt(256),
                    contentDescription = null,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier.size(if (compact) 48.dp else 64.dp).clip(RoundedCornerShape(14.dp)),
                )
            } else {
                Box(
                    Modifier.size(if (compact) 48.dp else 64.dp).clip(RoundedCornerShape(14.dp))
                        .background(MaterialTheme.colorScheme.surface),
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(SfIcons.MusicNote, contentDescription = null, tint = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
            Spacer(Modifier.width(12.dp))
            Column(Modifier.weight(1f)) {
                Text(
                    text = track?.title?.takeIf { it.isNotBlank() }
                        ?: stringResource(R.string.listen_together_nothing_playing),
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.SemiBold,
                    color = MaterialTheme.colorScheme.onSurface,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.basicMarquee(),
                )
                Text(
                    text = track?.artist.orEmpty(),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
        run {
            Box(Modifier.fillMaxWidth().padding(horizontal = 8.dp)) {
                PlayerScrubber(
                    shown = {
                        scrubbing ?: if (durationMs > 0L) {
                            (positionMs.toFloat() / durationMs).coerceIn(0f, 1f)
                        } else {
                            0f
                        }
                    },
                    durationMs = durationMs,
                    loading = false,
                    mixing = false,
                    transitionWindow = null,
                    onScrub = { if (!locked) scrubbing = it },
                    onScrubFinished = {
                        if (!locked) {
                            scrubbing?.let { ListenTogether.seek((it * durationMs).toLong()) }
                        }
                        scrubbing = null
                    },
                    wavy = true,
                    isPlaying = state.playback.isPlaying,
                    activeColor = MaterialTheme.colorScheme.onSurface,
                    inactiveColor = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.26f),
                    labelColor = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
        Row(
            Modifier.fillMaxWidth().padding(horizontal = 4.dp)
                .roomGlass(
                    RoundedCornerShape(percent = 50),
                    fallbackColor = Color.Transparent,
                    glassAlpha = 0.25f,
                )
                .padding(horizontal = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            IconButton(onClick = { ListenTogether.shuffleQueue() }, enabled = !locked) {
                Icon(
                    Icons.Rounded.Shuffle,
                    contentDescription = stringResource(R.string.listen_together_shuffle),
                    tint = if (state.playback.shuffleEnabled) {
                        MaterialTheme.colorScheme.onSurface
                    } else {
                        MaterialTheme.colorScheme.onSurfaceVariant
                    },
                    modifier = Modifier.size(if (state.playback.shuffleEnabled) 26.dp else 22.dp),
                )
            }
            IconButton(onClick = { ListenTogether.previous() }, enabled = !locked) {
                Icon(Icons.Rounded.SkipPrevious, contentDescription = null, tint = MaterialTheme.colorScheme.onSurface, modifier = Modifier.size(30.dp))
            }
            IconButton(
                onClick = {
                    if (state.playback.isPlaying) ListenTogether.pause() else ListenTogether.play()
                },
                enabled = !locked && track != null,
                modifier = Modifier.size(56.dp),
            ) {
                Icon(
                    if (state.playback.isPlaying) Icons.Rounded.Pause else Icons.Rounded.PlayArrow,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.onSurface,
                    modifier = Modifier.size(40.dp),
                )
            }
            IconButton(onClick = { ListenTogether.next() }, enabled = !locked) {
                Icon(Icons.Rounded.SkipNext, contentDescription = null, tint = MaterialTheme.colorScheme.onSurface, modifier = Modifier.size(30.dp))
            }
            IconButton(
                onClick = {
                    ListenTogether.setRepeat(
                        when (state.playback.repeatMode) {
                            "off" -> "all"
                            "all" -> "one"
                            else -> "off"
                        },
                    )
                },
                enabled = !locked,
            ) {
                Icon(
                    if (state.playback.repeatMode == "one") Icons.Rounded.RepeatOne else Icons.Rounded.Repeat,
                    contentDescription = stringResource(R.string.listen_together_repeat),
                    tint = if (state.playback.repeatMode == "off") {
                        MaterialTheme.colorScheme.onSurfaceVariant
                    } else {
                        MaterialTheme.colorScheme.onSurface
                    },
                )
            }
            var voteNowMs by remember { mutableLongStateOf(System.currentTimeMillis()) }
            LaunchedEffect(state.playback.skipVoteEndsAtMs) {
                while (state.playback.skipVoteEndsAtMs > System.currentTimeMillis()) {
                    voteNowMs = System.currentTimeMillis()
                    delay(500)
                }
                voteNowMs = System.currentTimeMillis()
            }
            val voteSecondsLeft = ((state.playback.skipVoteEndsAtMs - voteNowMs) / 1000L)
                .coerceAtLeast(0L).toInt()
            val voteActive = state.playback.skipVotes > 0 && voteSecondsLeft > 0
            TextButton(
                onClick = { ListenTogether.voteSkip() },
                enabled = track != null && !(voted && voteActive),
                colors = ButtonDefaults.textButtonColors(
                    contentColor = MaterialTheme.colorScheme.onSurface,
                    disabledContentColor = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.55f),
                ),
            ) {
                Icon(Icons.Rounded.HowToVote, contentDescription = null, modifier = Modifier.size(18.dp))
                Spacer(Modifier.width(4.dp))
                Text(
                    if (voteActive) {
                        stringResource(
                            R.string.listen_together_vote_skip_timer,
                            state.playback.skipVotes,
                            voteSecondsLeft,
                        )
                    } else {
                        stringResource(R.string.listen_together_vote_skip)
                    },
                )
            }
        }
    }
}

@Composable
private fun RoomInfoPill(state: ListenTogether.State, onShareInvite: () -> Unit, onMembers: () -> Unit, onQueue: () -> Unit) {
    Row(
        Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        RoomInfoChip(
            text = state.members.size.toString(),
            modifier = Modifier.weight(0.7f),
            icon = true,
            onClick = onMembers,
        )
        RoomInfoChip(
            text = stringResource(R.string.listen_together_queue_count, state.queue.items.size),
            modifier = Modifier.weight(1f),
            onClick = onQueue,
        )
        RoomInfoChip(
            text = stringResource(R.string.listen_together_invite_code, state.code.orEmpty()),
            modifier = Modifier.weight(1.2f),
            accent = true,
            onClick = onShareInvite,
        )
    }
}

@Composable
private fun RoomInfoChip(
    text: String,
    modifier: Modifier = Modifier,
    accent: Boolean = false,
    icon: Boolean = false,
    onClick: (() -> Unit)? = null,
) {
    Box(
        modifier
            .roomGlass(
                RoundedCornerShape(percent = 50),
                fallbackColor = MaterialTheme.colorScheme.surfaceVariant,
            )
            .then(
                if (onClick != null) {
                    Modifier.combinedClickable(
                        onClick = { onClick.invoke() },
                    )
                } else {
                    Modifier
                },
            )
            .padding(horizontal = 10.dp, vertical = 9.dp),
        contentAlignment = Alignment.Center,
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            if (icon) {
                Icon(
                    Icons.Rounded.Groups,
                    contentDescription = stringResource(R.string.listen_together_listening_count, text.toIntOrNull() ?: 0),
                    tint = MaterialTheme.colorScheme.onSurface,
                    modifier = Modifier.size(18.dp),
                )
                Spacer(Modifier.width(6.dp))
            }
            Text(
            text = text,
            style = MaterialTheme.typography.labelLarge,
            fontWeight = if (accent) FontWeight.SemiBold else FontWeight.Normal,
            color = if (accent) {
                MaterialTheme.colorScheme.onSurface
            } else {
                MaterialTheme.colorScheme.onSurface
            },
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

@Composable
private fun RoomTabs(selected: RoomTab, onSelect: (RoomTab) -> Unit) {
    val labels = listOf(
        RoomTab.Chat to stringResource(R.string.listen_together_chat),
        RoomTab.Lyrics to stringResource(R.string.listen_together_tab_lyrics),
        RoomTab.Queue to stringResource(R.string.queue),
        RoomTab.Members to stringResource(R.string.listen_together_tab_members),
    )
    val selectedIndex = labels.indexOfFirst { it.first == selected }.coerceAtLeast(0)
    var rowSize by remember { mutableStateOf(IntSize.Zero) }
    var held by remember { mutableStateOf(false) }
    var dragIndex by remember { mutableFloatStateOf(Float.NaN) }
    val bubbleIndex by animateFloatAsState(
        targetValue = if (dragIndex.isNaN()) selectedIndex.toFloat() else dragIndex,
        animationSpec = spring(dampingRatio = 0.72f, stiffness = 380f),
        label = "roomTabBubble",
    )
    Box(
        Modifier
            .fillMaxWidth()
            .roomGlass(
                RoundedCornerShape(percent = 50),
                fallbackColor = MaterialTheme.colorScheme.surfaceVariant,
            )
            .padding(4.dp),
    ) {
        if (rowSize.width > 0) {
            val tabWidth = rowSize.width / labels.size
            Box(
                Modifier
                    .offset { IntOffset((bubbleIndex * tabWidth).roundToInt(), 0) }
                    .width(with(LocalDensity.current) { tabWidth.toDp() })
                    .height(38.dp)
                    .liquidBubblePress(held, RoundedCornerShape(percent = 50))
                    .roomGlass(
                        RoundedCornerShape(percent = 50),
                        fallbackColor = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.18f),
                        glassAlpha = 0.55f,
                    ),
            )
        }
        Row(
            Modifier
                .fillMaxWidth()
                .onSizeChanged { rowSize = it }
                .pointerInput(labels.size) {
                    awaitEachGesture {
                        val down = awaitFirstDown(requireUnconsumed = false)
                        val tabWidth = size.width / labels.size.toFloat()
                        if (tabWidth <= 0f) return@awaitEachGesture
                        fun indexFor(x: Float): Float =
                            (x / tabWidth - 0.5f).coerceIn(0f, labels.lastIndex.toFloat())
                        held = true
                        dragIndex = indexFor(down.position.x)
                        var dragging = false
                        var cancelled = false
                        while (true) {
                            val event = awaitPointerEvent()
                            val change = event.changes.firstOrNull { it.id == down.id }
                                ?: event.changes.firstOrNull()
                            if (change == null) break
                            if (!change.pressed) {
                                if (dragging && !cancelled) {
                                    change.consume()
                                    onSelect(labels[indexFor(change.position.x).roundToInt()].first)
                                }
                                break
                            }
                            val dx = change.position.x - down.position.x
                            val dy = change.position.y - down.position.y
                            if (!dragging && !cancelled) {
                                if (kotlin.math.abs(dx) > viewConfiguration.touchSlop &&
                                    kotlin.math.abs(dx) >= kotlin.math.abs(dy)
                                ) {
                                    dragging = true
                                } else if (kotlin.math.abs(dy) > viewConfiguration.touchSlop &&
                                    kotlin.math.abs(dy) > kotlin.math.abs(dx)
                                ) {
                                    cancelled = true
                                }
                            }
                            if (dragging && !cancelled &&
                                (change.position.x < -viewConfiguration.touchSlop ||
                                    change.position.x > size.width + viewConfiguration.touchSlop ||
                                    change.position.y < -viewConfiguration.touchSlop ||
                                    change.position.y > size.height + viewConfiguration.touchSlop)
                            ) {
                                cancelled = true
                            }
                            if (dragging && !cancelled) {
                                change.consume()
                                dragIndex = indexFor(change.position.x)
                            }
                            if (cancelled) dragIndex = Float.NaN
                        }
                        held = false
                        dragIndex = Float.NaN
                    }
                },
        ) {
            labels.forEach { (tab, label) ->
                val active = tab == selected
                Box(
                    Modifier
                        .weight(1f)
                        .clip(RoundedCornerShape(percent = 50))
                        .clickable { onSelect(tab) }
                        .padding(vertical = 9.dp),
                    contentAlignment = Alignment.Center,
                ) {
                    Text(
                        text = label,
                        style = MaterialTheme.typography.labelLarge,
                        fontWeight = if (active) FontWeight.SemiBold else FontWeight.Normal,
                        color = if (active) {
                            MaterialTheme.colorScheme.onSurface
                        } else {
                            MaterialTheme.colorScheme.onSurfaceVariant
                        },
                        maxLines = 1,
                    )
                }
            }
        }
    }
}

@Composable
private fun RoomLyrics(state: ListenTogether.State) {
    val track = state.playback.track
    var lines by remember(track?.videoId) { mutableStateOf<List<LyricLine>?>(null) }
    var subLines by remember(track?.videoId) { mutableStateOf<List<LyricLine>?>(null) }
    var subMode by remember(track?.videoId) { mutableStateOf<String?>(null) }
    var looking by remember(track?.videoId) { mutableStateOf(track != null) }
    val position = remember { PlaybackPosition() }
    val scope = rememberCoroutineScope()
    val localDurationMs by ListenTogether.localTrackDurationMs.collectAsStateWithLifecycle()
    LaunchedEffect(track?.videoId) {
        val current = track ?: return@LaunchedEffect
        subLines = null
        subMode = null
        val sources = if (AppSettings.syncedLyrics.value) AppSettings.lyricsSources.value else emptySet()
        val cached = LyricsRepository.cached(
            current.videoId, sources,
            AppSettings.lyricsSourceOrder.value, AppSettings.prioritizeSyllableSync.value,
        )
        if (!cached?.lines.isNullOrEmpty()) {
            lines = cached?.lines
            looking = false
            return@LaunchedEffect
        }
        lines = null
        looking = true
        var attempt = 0
        while (true) {
            val duration = current.durationMs?.takeIf { it > 0L }
                ?: ListenTogether.localTrackDurationMs.value.takeIf { it > 0L }
                ?: state.queue.items.firstOrNull { it.videoId == current.videoId }?.durationMs ?: 0L
            val found = if (sources.isEmpty() || duration <= 0L) {
                null
            } else {
                runCatching {
                    LyricsRepository.lyrics(
                        current.videoId, current.title, current.artist,
                        duration, null, sources,
                        AppSettings.lyricsSourceOrder.value, AppSettings.prioritizeSyllableSync.value,
                    )
                }.getOrNull()
            }
            if (!found?.lines.isNullOrEmpty()) {
                lines = found?.lines
                looking = false
                break
            }
            attempt++
            if (attempt >= 6) {
                lines = found?.lines
                looking = false
                break
            }
            delay(if (duration <= 0L) 400L else 600L * attempt)
        }
    }
    LaunchedEffect(state.queue.index, state.queue.items.map { it.videoId }) {
        val next = state.queue.items.getOrNull(state.queue.index + 1) ?: return@LaunchedEffect
        val sources = if (AppSettings.syncedLyrics.value) AppSettings.lyricsSources.value else emptySet()
        if (sources.isEmpty()) return@LaunchedEffect
        if (LyricsRepository.cached(
                next.videoId, sources,
                AppSettings.lyricsSourceOrder.value, AppSettings.prioritizeSyllableSync.value,
            ) != null
        ) return@LaunchedEffect
        val duration = next.durationMs?.takeIf { it > 0L } ?: return@LaunchedEffect
        runCatching {
            LyricsRepository.lyrics(
                next.videoId, next.title, next.artist, duration, null, sources,
                AppSettings.lyricsSourceOrder.value, AppSettings.prioritizeSyllableSync.value,
            )
        }
    }
    LaunchedEffect(state.playback.seq, state.playback.isPlaying) {
        while (true) {
            position.report(
                // The party position as-is: the shared lyric lead in
                // LyricTiming is the only cut, same as every other surface.
                (ListenTogether.partyPositionMs() ?: 0L).coerceAtLeast(0L),
                isPlaying = state.playback.isPlaying,
            )
            delay(50)
        }
    }
    fun toggleSub(mode: String) {
        val current = track ?: return
        val source = lines.orEmpty()
        if (source.isEmpty()) return
        if (subMode == mode) {
            subMode = null
            subLines = null
            return
        }
        subMode = mode
        scope.launch {
            val target = AppSettings.translationLanguage.value.ifBlank {
                java.util.Locale.getDefault().language.ifBlank { "en" }
            }
            subLines = when (mode) {
                "roman" -> (LyricsTranslation.romanize(current.videoId, source, target)
                    as? LyricsTranslation.RomanizationResult.Romanized)?.lines
                else -> (LyricsTranslation.translate(current.videoId, source, target)
                    as? LyricsTranslation.Result.Translated)?.lines
            }
            if (subLines == null && subMode == mode) subMode = null
        }
    }
    Box(Modifier.fillMaxSize()) {
        if (track == null) {
            Text(
                text = stringResource(R.string.listen_together_nothing_playing),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                textAlign = TextAlign.Center,
                modifier = Modifier.align(Alignment.Center).padding(24.dp),
            )
        } else {
            SyncedLyricsPanel(
                lines = lines.orEmpty(),
                subLines = subLines,
                trackKey = track.videoId,
                position = position,
                looking = looking,
                isPlaying = state.playback.isPlaying,
                onSeekToLine = { if (!state.controlsLocked) ListenTogether.seek(it) },
                centerFocus = true,
                focusFraction = 0.38f,
                compact = true,
                modifier = Modifier.fillMaxSize(),
            )
        }
        Row(
            Modifier.align(Alignment.TopEnd).padding(12.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Box(
                Modifier.size(40.dp).clip(CircleShape).background(
                    if (subMode == "roman") MaterialTheme.colorScheme.onSurface
                    else MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.7f),
                ).clickable(enabled = track != null && !lines.isNullOrEmpty()) { toggleSub("roman") },
                contentAlignment = Alignment.Center,
            ) {
                Icon(Icons.Rounded.Language, contentDescription = "Romanization", tint = if (subMode == "roman") MaterialTheme.colorScheme.surface else MaterialTheme.colorScheme.onSurface, modifier = Modifier.size(20.dp))
            }
            Box(
                Modifier.size(40.dp).clip(CircleShape).background(
                    if (subMode == "translate") MaterialTheme.colorScheme.onSurface
                    else MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.7f),
                ).clickable(enabled = track != null && !lines.isNullOrEmpty()) { toggleSub("translate") },
                contentAlignment = Alignment.Center,
            ) {
                Icon(Icons.Rounded.Translate, contentDescription = "Translate", tint = if (subMode == "translate") MaterialTheme.colorScheme.surface else MaterialTheme.colorScheme.onSurface, modifier = Modifier.size(20.dp))
            }
            LyricMotionStyleButton(enabled = track != null, discSize = 40.dp, iconSize = 20.dp, themeAware = true)
        }
    }
}

private object RoomQueueCache {
    var library: List<Song>? = null
    var playlists: List<UserPlaylist>? = null
    var history: List<Song>? = null
    val playlistSongs = mutableMapOf<String, List<Song>>()
    val searches = mutableMapOf<String, List<Song>>()
    var loadedAtMs: Long = 0L
    fun fresh(): Boolean = System.currentTimeMillis() - loadedAtMs < 120_000L
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun RoomQueue(state: ListenTogether.State) {
    val scope = rememberCoroutineScope()
    var query by remember { mutableStateOf("") }
    var results by remember { mutableStateOf<List<Song>?>(null) }
    var searching by remember { mutableStateOf(false) }
    var sourceSongs by remember { mutableStateOf<List<Song>?>(null) }
    var playlists by remember { mutableStateOf<List<UserPlaylist>?>(null) }
    var sourceLoading by remember { mutableStateOf(false) }
    var selected by remember { mutableStateOf<Map<String, Song>>(emptyMap()) }
    val locked = state.controlsLocked
    val context = LocalContext.current
    LaunchedEffect(state.queue.items.map { it.thumbnailUrl }) {
        state.queue.items.mapNotNull { it.thumbnailUrl }.distinct().take(30).forEach { url ->
            context.imageLoader.enqueue(
                ImageRequest.Builder(context).data(url.artworkAt(128)).build(),
            )
        }
    }
    fun songToTrack(song: Song) = PartyTrack(
        videoId = song.videoId,
        title = song.title,
        artist = song.artist,
        thumbnailUrl = song.thumbnailUrl,
        durationMs = song.durationText?.split(':')
            ?.mapNotNull { it.toLongOrNull() }
            ?.takeIf { it.isNotEmpty() }
            ?.fold(0L) { acc, part -> acc * 60 + part }
            ?.times(1000L),
    )
    fun closeSource() {
        results = null
        sourceSongs = null
        playlists = null
        query = ""
        selected = emptyMap()
    }
    suspend fun fetchSource(kind: String) {
        when (kind) {
            "library" -> RoomQueueCache.library = YtMusicRepository.library().getOrNull()
                ?.let { (it.librarySongs + it.likedSongs).distinctBy { song -> song.videoId } }
                .orEmpty()
            "playlist" -> RoomQueueCache.playlists =
                YtMusicRepository.userPlaylists().getOrNull().orEmpty()
            else -> RoomQueueCache.history = YtMusicRepository.history().getOrNull().orEmpty()
        }
        RoomQueueCache.loadedAtMs = System.currentTimeMillis()
    }
    LaunchedEffect(Unit) {
        if (!RoomQueueCache.fresh()) {
            coroutineScope {
                listOf("library", "playlist", "history")
                    .map { kind -> async { runCatching { fetchSource(kind) } } }
                    .awaitAll()
            }
        }
    }
    fun loadSource(kind: String) {
        selected = emptyMap()
        val cachedSongs = when (kind) {
            "library" -> RoomQueueCache.library
            "history" -> RoomQueueCache.history
            else -> null
        }
        val cachedPlaylists = if (kind == "playlist") RoomQueueCache.playlists else null
        if (cachedSongs != null || cachedPlaylists != null) {
            playlists = cachedPlaylists
            sourceSongs = cachedSongs
            results = null
            if (RoomQueueCache.fresh()) return
        }
        if (sourceLoading) return
        sourceLoading = true
        scope.launch {
            fetchSource(kind)
            when (kind) {
                "library" -> { playlists = null; sourceSongs = RoomQueueCache.library.orEmpty() }
                "playlist" -> { sourceSongs = null; playlists = RoomQueueCache.playlists.orEmpty() }
                else -> { playlists = null; sourceSongs = RoomQueueCache.history.orEmpty() }
            }
            results = null
            sourceLoading = false
        }
    }
    fun toggleSelect(song: Song) {
        selected = if (song.videoId in selected) {
            selected - song.videoId
        } else {
            selected + (song.videoId to song)
        }
    }
    LaunchedEffect(query) {
        val term = query.trim()
        if (term.length < 2) return@LaunchedEffect
        RoomQueueCache.searches[term.lowercase()]?.let { cached ->
            results = cached
            return@LaunchedEffect
        }
        delay(350L)
        searching = true
        val found = YtMusicRepository.search(term, SearchFilter.SONGS)
            .getOrNull().orEmpty()
            .mapNotNull {
                when (it) {
                    is SearchResult.Track -> it.song
                    is SearchResult.TopTrack -> it.song
                    is SearchResult.Browse -> null
                }
            }
        RoomQueueCache.searches[term.lowercase()] = found
        if (query.trim() == term) results = found
        searching = false
    }
    Column(Modifier.fillMaxSize()) {
        Row(
            Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Box(
                Modifier.weight(1f).clip(RoundedCornerShape(percent = 50))
                    .background(MaterialTheme.colorScheme.surfaceVariant)
                    .padding(horizontal = 16.dp, vertical = 11.dp),
            ) {
                if (query.isEmpty()) {
                    Text(
                        text = stringResource(R.string.listen_together_search_song_hint),
                        style = MaterialTheme.typography.bodyLarge,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                    )
                }
                BasicTextField(
                    value = query,
                    onValueChange = { query = it },
                    singleLine = true,
                    textStyle = MaterialTheme.typography.bodyLarge.copy(color = MaterialTheme.colorScheme.onSurface),
                    cursorBrush = SolidColor(MaterialTheme.colorScheme.onSurface),
                    keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                    keyboardActions = KeyboardActions(onSearch = {
                        if (query.isNotBlank() && !searching) {
                            searching = true
                            selected = emptyMap()
                            scope.launch {
                                val found = YtMusicRepository.search(query.trim(), SearchFilter.SONGS)
                                    .getOrNull().orEmpty()
                                results = found.mapNotNull {
                                    when (it) {
                                        is SearchResult.Track -> it.song
                                        is SearchResult.TopTrack -> it.song
                                        is SearchResult.Browse -> null
                                    }
                                }
                                searching = false
                            }
                        }
                    }),
                    modifier = Modifier.fillMaxWidth(),
                )
            }
            if (searching) {
                Spacer(Modifier.width(10.dp))
                CircularProgressIndicator(Modifier.size(20.dp), strokeWidth = 2.dp, color = MaterialTheme.colorScheme.onSurface)
            }
        }
        val browsing = results != null || sourceSongs != null || playlists != null
        Row(
            Modifier.fillMaxWidth().padding(horizontal = 16.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            listOf(
                "library" to R.string.listen_together_library,
                "playlist" to R.string.playlists,
                "history" to R.string.history,
            ).forEach { (kind, label) ->
                Box(
                    Modifier.weight(1f)
                        .roomGlass(
                            RoundedCornerShape(percent = 50),
                            fallbackColor = MaterialTheme.colorScheme.surfaceVariant,
                        )
                        .clickable(enabled = !locked && !sourceLoading) { loadSource(kind) }
                        .padding(vertical = 9.dp),
                    contentAlignment = Alignment.Center,
                ) {
                    Text(
                        text = stringResource(label),
                        style = MaterialTheme.typography.labelLarge,
                        color = MaterialTheme.colorScheme.onSurface,
                        maxLines = 1,
                    )
                }
            }
            if (sourceLoading) CircularProgressIndicator(Modifier.size(20.dp), strokeWidth = 2.dp, color = MaterialTheme.colorScheme.onSurface)
            if (browsing && selected.isEmpty()) {
                TextButton(
                    onClick = { closeSource() },
                    colors = ButtonDefaults.textButtonColors(contentColor = MaterialTheme.colorScheme.onSurface),
                ) {
                    Text(stringResource(R.string.cancel))
                }
            }
        }
        if (selected.isNotEmpty()) {
            Row(
                Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Box(
                    Modifier.weight(1f)
                        .clip(RoundedCornerShape(percent = 50))
                        .background(MaterialTheme.colorScheme.onSurface)
                        .clickable(enabled = !locked) {
                            ListenTogether.queueAdd(selected.values.map(::songToTrack))
                            closeSource()
                        }
                        .padding(vertical = 11.dp),
                    contentAlignment = Alignment.Center,
                ) {
                    Text(
                        text = stringResource(R.string.listen_together_add_selected, selected.size),
                        style = MaterialTheme.typography.labelLarge,
                        fontWeight = FontWeight.SemiBold,
                        color = MaterialTheme.colorScheme.surface,
                        maxLines = 1,
                    )
                }
                Box(
                    Modifier.roomGlass(
                        RoundedCornerShape(percent = 50),
                        fallbackColor = MaterialTheme.colorScheme.surfaceVariant,
                    )
                        .clickable { selected = emptyMap() }
                        .padding(horizontal = 18.dp, vertical = 11.dp),
                    contentAlignment = Alignment.Center,
                ) {
                    Text(
                        text = stringResource(R.string.cancel),
                        style = MaterialTheme.typography.labelLarge,
                        color = MaterialTheme.colorScheme.onSurface,
                        maxLines = 1,
                    )
                }
            }
        }
        val shownPlaylists = playlists
        val shown = results ?: sourceSongs
        if (shownPlaylists != null && results == null && sourceSongs == null) {
            if (shownPlaylists.isEmpty()) {
                Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                    Text(
                        text = stringResource(R.string.listen_together_no_results),
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            } else {
                LazyColumn(
                    Modifier.fillMaxSize(),
                    contentPadding = PaddingValues(horizontal = 12.dp, vertical = 4.dp),
                ) {
                    itemsIndexed(shownPlaylists, key = { _, playlist -> playlist.playlistId }) { _, playlist ->
                        QueueTrackRow(
                            title = playlist.title,
                            artist = playlist.subtitle,
                            thumbnailUrl = com.lilybloom.music.ui.components
                                .rememberPlaylistCoverModel(playlist.browseId, playlist.thumbnailUrl),
                            current = false,
                            onClick = if (locked || sourceLoading) null else {
                                {
                                    val cached = RoomQueueCache.playlistSongs[playlist.browseId]
                                    if (cached != null) {
                                        sourceSongs = cached
                                        playlists = null
                                    } else {
                                        sourceLoading = true
                                        scope.launch {
                                            val songs = YtMusicRepository
                                                .browseSongs(playlist.browseId)
                                                .getOrNull()?.songs.orEmpty()
                                            RoomQueueCache.playlistSongs[playlist.browseId] = songs
                                            sourceSongs = songs
                                            playlists = null
                                            sourceLoading = false
                                        }
                                    }
                                }
                            },
                        )
                    }
                }
            }
        } else if (shown != null) {
            if (shown.isEmpty()) {
                Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                    Text(
                        text = stringResource(R.string.listen_together_no_results),
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            } else {
                LazyColumn(
                    Modifier.fillMaxSize(),
                    contentPadding = PaddingValues(horizontal = 12.dp, vertical = 4.dp),
                ) {
                    itemsIndexed(shown, key = { index, song -> "${song.videoId}:$index" }) { _, song ->
                        val isSelected = song.videoId in selected
                        QueueTrackRow(
                            title = song.title,
                            artist = song.artist,
                            thumbnailUrl = song.thumbnailUrl,
                            current = false,
                            selected = isSelected,
                            onClick = if (locked) null else {
                                {
                                    if (selected.isNotEmpty()) {
                                        toggleSelect(song)
                                    } else {
                                        ListenTogether.queueAdd(listOf(songToTrack(song)))
                                        closeSource()
                                    }
                                }
                            },
                            onLongClick = if (locked) null else {
                                { toggleSelect(song) }
                            },
                            trailing = if (locked || selected.isNotEmpty()) null else {
                                {
                                    IconButton(onClick = {
                                        ListenTogether.queueAdd(
                                            listOf(songToTrack(song)),
                                            playNext = true,
                                        )
                                        closeSource()
                                    }) {
                                        Icon(
                                            Icons.Rounded.PlaylistPlay,
                                            contentDescription = stringResource(R.string.listen_together_play_next),
                                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                        )
                                    }
                                }
                            },
                        )
                    }
                }
            }
        } else if (state.queue.items.isEmpty()) {
            Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                Text(
                    text = stringResource(R.string.listen_together_queue_empty),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    textAlign = TextAlign.Center,
                    modifier = Modifier.padding(24.dp),
                )
            }
        } else {
            if (!locked && (state.you?.isHost == true || state.you?.isCoHost == true)) {
                Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp)) {
                    Spacer(Modifier.weight(1f))
                    TextButton(onClick = { ListenTogether.queueClear() }) {
                        Text(
                            stringResource(R.string.listen_together_clear_queue),
                            color = MaterialTheme.colorScheme.error,
                        )
                    }
                }
            }
            val playingVideoId = state.playback.track?.videoId
            val currentIndex = state.queue.items.indices
                .filter { state.queue.items[it].videoId == playingVideoId }
                .minByOrNull { kotlin.math.abs(it - state.queue.index) }
                ?: state.queue.index
            var dragOrder by remember(state.queue.items.map { it.videoId }, state.queue.seq) {
                mutableStateOf(state.queue.items.indices.toList())
            }
            var draggingIndex by remember { mutableStateOf<Int?>(null) }
            var dragOffsetY by remember { mutableFloatStateOf(0f) }
            val rowHeightPx = with(LocalDensity.current) { 64.dp.toPx() }
            LazyColumn(
                Modifier.fillMaxSize(),
                contentPadding = PaddingValues(horizontal = 12.dp, vertical = 4.dp),
            ) {
                itemsIndexed(
                    dragOrder,
                    key = { _, originalIndex ->
                        "${state.queue.items[originalIndex].videoId}:$originalIndex"
                    },
                ) { position, index ->
                    val track = state.queue.items[index]
                    var menuOpen by remember(track.videoId, index) { mutableStateOf(false) }
                    val isDragging = draggingIndex == index
                    Box(
                        Modifier
                            .animateItem()
                            .offset { IntOffset(0, if (isDragging) dragOffsetY.roundToInt() else 0) }
                            .zIndex(if (isDragging) 1f else 0f)
                            .graphicsLayer {
                                if (isDragging) {
                                    scaleX = 1.02f
                                    scaleY = 1.02f
                                    shadowElevation = 12f
                                    shape = RoundedCornerShape(16.dp)
                                    clip = true
                                }
                            }
                            .then(
                                if (isDragging) {
                                    Modifier.clip(RoundedCornerShape(16.dp))
                                        .background(MaterialTheme.colorScheme.surface)
                                } else {
                                    Modifier
                                },
                            )
                            .then(
                                if (locked) Modifier else Modifier.pointerInput(track.videoId, index) {
                                    detectDragGesturesAfterLongPress(
                                        onDragStart = {
                                            draggingIndex = index
                                            dragOffsetY = 0f
                                        },
                                        onDragEnd = {
                                            val target = dragOrder.indexOf(index)
                                            draggingIndex = null
                                            dragOffsetY = 0f
                                            if (target >= 0 && target != index) {
                                                ListenTogether.queueMove(index, target, track.videoId)
                                            }
                                        },
                                        onDragCancel = {
                                            draggingIndex = null
                                            dragOffsetY = 0f
                                            dragOrder = state.queue.items.indices.toList()
                                        },
                                        onDrag = { change, dragAmount ->
                                            change.consume()
                                            dragOffsetY += dragAmount.y
                                            val currentPosition = dragOrder.indexOf(index)
                                            if (currentPosition >= 0) {
                                                val steps = (dragOffsetY / rowHeightPx).roundToInt()
                                                val target = (currentPosition + steps)
                                                    .coerceIn(0, dragOrder.lastIndex)
                                                if (target != currentPosition) {
                                                    dragOrder = dragOrder.toMutableList().apply {
                                                        removeAt(currentPosition)
                                                        add(target, index)
                                                    }
                                                    dragOffsetY -= (target - currentPosition) * rowHeightPx
                                                }
                                            }
                                        },
                                    )
                                },
                            ),
                    ) {
                    QueueTrackRow(
                        title = track.title,
                        artist = track.artist,
                        thumbnailUrl = track.thumbnailUrl,
                        current = index == currentIndex,
                        subtitle = track.addedBy?.let {
                            stringResource(R.string.listen_together_added_by, it)
                        },
                        onClick = if (locked) null else {
                            { ListenTogether.setTrack(track, 0L, true) }
                        },
                        trailing = if (locked) null else {
                            {
                                Box {
                                    IconButton(onClick = { menuOpen = true }) {
                                        Icon(
                                            Icons.Rounded.MoreVert,
                                            contentDescription = stringResource(R.string.more),
                                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                        )
                                    }
                                    DropdownMenu(expanded = menuOpen, onDismissRequest = { menuOpen = false }, modifier = Modifier.iosMenuPanel(), containerColor = Color.Transparent, tonalElevation = 0.dp, shadowElevation = 0.dp) {
                                        DropdownMenuItem(
                                            text = { Text(stringResource(R.string.listen_together_play_now)) },
                                            onClick = {
                                                menuOpen = false
                                                ListenTogether.setTrack(track, 0L, true)
                                            },
                                        )
                                        if (index > 0) {
                                            DropdownMenuItem(
                                                text = { Text(stringResource(R.string.listen_together_move_up)) },
                                                onClick = {
                                                    menuOpen = false
                                                    ListenTogether.queueMove(index, if (index <= state.queue.index) state.queue.index + 1 else index - 1, track.videoId)
                                                },
                                            )
                                        }
                                        if (index < state.queue.items.lastIndex) {
                                            DropdownMenuItem(
                                                text = { Text(stringResource(R.string.listen_together_move_down)) },
                                                onClick = {
                                                    menuOpen = false
                                                    ListenTogether.queueMove(index, index + 1, track.videoId)
                                                },
                                            )
                                        }
                                        DropdownMenuItem(
                                            text = { Text(stringResource(R.string.listen_together_remove_from_queue)) },
                                            onClick = {
                                                menuOpen = false
                                                ListenTogether.queueRemove(track.videoId, index)
                                            },
                                        )
                                    }
                                }
                            }
                        },
                    )
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun QueueTrackRow(
    title: String,
    artist: String,
    thumbnailUrl: String?,
    current: Boolean,
    selected: Boolean = false,
    subtitle: String? = null,
    onClick: (() -> Unit)? = null,
    onLongClick: (() -> Unit)? = null,
    trailing: (@Composable () -> Unit)? = null,
) {
    Row(
        Modifier.fillMaxWidth()
            .clip(RoundedCornerShape(16.dp))
            .background(
                when {
                    current -> MaterialTheme.colorScheme.onSurface
                    selected -> MaterialTheme.colorScheme.onSurface.copy(alpha = 0.08f)
                    else -> MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0f)
                },
            )
            .then(
                when {
                    onLongClick != null -> Modifier.combinedClickable(
                        onClick = { onClick?.invoke() },
                        onLongClick = { onLongClick.invoke() },
                    )
                    onClick != null -> Modifier.clickable { onClick() }
                    else -> Modifier
                },
            )
            .padding(horizontal = 8.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (thumbnailUrl != null) {
            AsyncImage(
                model = thumbnailUrl.artworkAt(128),
                contentDescription = null,
                contentScale = ContentScale.Crop,
                modifier = Modifier.size(48.dp).clip(RoundedCornerShape(10.dp)),
            )
        } else {
            Box(
                Modifier.size(48.dp).clip(RoundedCornerShape(10.dp))
                    .background(MaterialTheme.colorScheme.surfaceVariant),
                contentAlignment = Alignment.Center,
            ) {
                Icon(SfIcons.MusicNote, contentDescription = null, tint = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f)) {
            Text(
                text = title,
                style = MaterialTheme.typography.bodyLarge,
                fontWeight = if (current) FontWeight.SemiBold else FontWeight.Normal,
                color = if (current) MaterialTheme.colorScheme.surface else MaterialTheme.colorScheme.onSurface,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Text(
                text = if (subtitle != null) "$artist · $subtitle" else artist,
                style = MaterialTheme.typography.bodyMedium,
                color = if (current) {
                    MaterialTheme.colorScheme.surface.copy(alpha = 0.75f)
                } else {
                    MaterialTheme.colorScheme.onSurfaceVariant
                },
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
        if (selected) {
            Icon(
                Icons.Rounded.CheckCircle,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onSurface,
                modifier = Modifier.size(22.dp),
            )
        } else {
            trailing?.invoke()
        }
    }
}

@Composable
private fun RoomMembers(state: ListenTogether.State, onLeave: () -> Unit) {
    val you = state.you
    Column(Modifier.fillMaxSize()) {
        if (you?.isHost == true) {
            Row(
                Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 12.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Column(Modifier.weight(1f)) {
                    Text(
                        text = stringResource(R.string.listen_together_host_only),
                        style = MaterialTheme.typography.bodyLarge,
                        color = MaterialTheme.colorScheme.onSurface,
                    )
                    Text(
                        text = stringResource(R.string.listen_together_host_only_subtitle),
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                IosSwitch(
                    checked = state.hostOnlyControl,
                    onCheckedChange = { ListenTogether.setHostOnlyControl(it) },
                )
            }
        }
        LazyColumn(
            Modifier.fillMaxWidth().weight(1f),
            contentPadding = PaddingValues(horizontal = 12.dp, vertical = 4.dp),
        ) {
            itemsIndexed(state.members, key = { _, member -> member.memberId }) { _, member ->
                RoomMemberRow(state, member)
            }
        }
        TextButton(
            onClick = onLeave,
            modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp)
                .clip(RoundedCornerShape(percent = 50))
                .background(MaterialTheme.colorScheme.surface.copy(alpha = 0.14f))
                .border(
                    0.5.dp,
                    MaterialTheme.colorScheme.onSurface.copy(alpha = 0.22f),
                    RoundedCornerShape(percent = 50),
                ),
        ) {
            Text(
                text = stringResource(R.string.listen_together_leave),
                color = MaterialTheme.colorScheme.error,
            )
        }
    }
}

@Composable
private fun RoomMemberRow(state: ListenTogether.State, member: PartyMember) {
    val you = state.you
    val isYou = member.memberId == you?.memberId
    val canModerate = (you?.isHost == true || you?.isCoHost == true) && !member.isHost && !isYou
    var menuOpen by remember(member.memberId) { mutableStateOf(false) }
    Row(
        Modifier.fillMaxWidth().padding(horizontal = 8.dp, vertical = 9.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (member.avatarUrl != null) {
            AsyncImage(
                model = member.avatarUrl.artworkAt(128),
                contentDescription = null,
                contentScale = ContentScale.Crop,
                modifier = Modifier.size(42.dp).clip(CircleShape),
            )
        } else {
            Box(
                Modifier.size(42.dp).clip(CircleShape).background(MaterialTheme.colorScheme.surfaceVariant),
                contentAlignment = Alignment.Center,
            ) {
                Text(
                    text = member.displayName.take(1).uppercase(),
                    style = MaterialTheme.typography.labelLarge,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f)) {
            Text(
                text = member.displayName,
                style = MaterialTheme.typography.bodyLarge,
                color = MaterialTheme.colorScheme.onSurface,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            val role = when {
                member.isHost -> stringResource(R.string.listen_together_host)
                member.isCoHost -> stringResource(R.string.listen_together_co_host)
                !member.connected -> stringResource(R.string.listen_together_away)
                else -> null
            }
            val muted = if (member.chatMuted) {
                if (isYou) {
                    stringResource(R.string.listen_together_chat_muted)
                } else {
                    stringResource(R.string.listen_together_chat_muted_other, member.displayName)
                }
            } else {
                null
            }
            val subtitle = if (member.chatMuted && !isYou) {
                muted
            } else {
                listOfNotNull(role, muted).joinToString(" · ")
            }
            if (!subtitle.isNullOrBlank()) {
                Text(
                    text = subtitle,
                    style = MaterialTheme.typography.bodyMedium,
                    color = if (member.chatMuted) {
                        MaterialTheme.colorScheme.error
                    } else {
                        MaterialTheme.colorScheme.onSurfaceVariant
                    },
                )
            }
        }
        if (isYou) {
            Text(
                text = stringResource(R.string.listen_together_you),
                style = MaterialTheme.typography.labelLarge,
                color = MaterialTheme.colorScheme.onSurface,
            )
        }
        if (canModerate || (you?.isHost == true && !member.isHost && !isYou)) {
            Box {
                IconButton(onClick = { menuOpen = true }) {
                    Icon(
                        Icons.Rounded.MoreVert,
                        contentDescription = stringResource(R.string.more),
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                DropdownMenu(expanded = menuOpen, onDismissRequest = { menuOpen = false }, modifier = Modifier.iosMenuPanel(), containerColor = Color.Transparent, tonalElevation = 0.dp, shadowElevation = 0.dp) {
                    if (you?.isHost == true) {
                        DropdownMenuItem(
                            text = {
                                Text(
                                    stringResource(
                                        if (member.isCoHost) R.string.listen_together_remove_co_host
                                        else R.string.listen_together_make_co_host,
                                    ),
                                )
                            },
                            onClick = {
                                menuOpen = false
                                ListenTogether.setCoHost(member.memberId, !member.isCoHost)
                            },
                        )
                    }
                    DropdownMenuItem(
                        text = {
                            Text(
                                stringResource(
                                    if (member.chatMuted) R.string.listen_together_chat_unmute
                                    else R.string.listen_together_chat_mute,
                                ),
                            )
                        },
                        onClick = {
                            menuOpen = false
                            ListenTogether.setChatMuted(member.memberId, !member.chatMuted)
                        },
                    )
                    DropdownMenuItem(
                        text = { Text(stringResource(R.string.listen_together_remove)) },
                        onClick = {
                            menuOpen = false
                            ListenTogether.kick(member.memberId)
                        },
                    )
                }
            }
        }
    }
}
