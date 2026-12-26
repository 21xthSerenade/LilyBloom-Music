package com.lilybloom.music.ui.screens

import androidx.compose.foundation.background
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.ime
import androidx.compose.foundation.layout.union
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import com.lilybloom.music.data.settings.AppSettings
import com.lilybloom.music.ui.components.LocalAppBackdrop
import com.lilybloom.music.ui.components.LocalLiquidGlassEnabled
import com.lilybloom.music.ui.components.backdrop.backdrops.layerBackdrop
import com.lilybloom.music.ui.components.backdrop.backdrops.rememberLayerBackdrop
import com.lilybloom.music.ui.components.isGlassSupported
import com.lilybloom.music.ui.components.liquidGlass
import com.lilybloom.music.ui.components.LiquidGlassMaterialMode
import com.lilybloom.music.ui.components.LiquidGlassReach
import com.lilybloom.music.ui.components.lightweightLiquidGlass
import com.lilybloom.music.data.listentogether.ListenTogether
import com.lilybloom.music.data.listentogether.PartyActivity
import com.lilybloom.music.data.listentogether.PartyChatMessage
import androidx.lifecycle.compose.collectAsStateWithLifecycle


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
        this.liquidGlass(shape, mode = LiquidGlassMaterialMode.BLURRED, reach = LiquidGlassReach.BACKDROP_BLUR)
    } else {
        this.lightweightLiquidGlass(shape, fallbackColor, glassAlpha)
    }
}
