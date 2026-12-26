package com.lilybloom.music.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.basicMarquee
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.gestures.detectDragGesturesAfterLongPress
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
import androidx.compose.runtime.mutableIntStateOf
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
import com.lilybloom.music.ui.components.backdrop.backdrops.layerBackdrop
import com.lilybloom.music.ui.components.backdrop.backdrops.rememberLayerBackdrop
import com.lilybloom.music.ui.components.isGlassSupported
import com.lilybloom.music.ui.components.liquidGlass
import com.lilybloom.music.ui.components.lightweightLiquidGlass
import com.lilybloom.music.ui.player.PlayerScrubber
import com.lilybloom.music.data.YtMusicRepository
import com.lilybloom.music.data.listentogether.ListenTogether
import com.lilybloom.music.data.listentogether.PartyActivity
import com.lilybloom.music.data.listentogether.PartyChatMessage
import com.lilybloom.music.data.listentogether.PartyMember
import com.lilybloom.music.data.listentogether.PartyTrack
import com.lilybloom.music.data.lyrics.LyricLine
import com.lilybloom.music.data.lyrics.LyricsRepository
import com.lilybloom.music.data.LocaleTags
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
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope


internal enum class RoomTab { Chat, Lyrics, Queue, Members }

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
    val roomBackdrop = rememberLayerBackdrop()
    val density = LocalDensity.current
    val keyboardOpen = WindowInsets.ime.getBottom(density) > 0
    // Manifest adjustResize plus this one inset pad: composer sits above IME.
    BoxWithConstraints(Modifier.fillMaxSize()) {
        if (glassOn) {
            Box(
                Modifier.fillMaxSize().layerBackdrop(
                    roomBackdrop,
                    recordKey = MaterialTheme.colorScheme.background,
                )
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
