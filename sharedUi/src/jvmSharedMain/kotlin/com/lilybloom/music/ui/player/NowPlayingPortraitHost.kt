package com.lilybloom.music.ui.player

import com.lilybloom.music.playback.ReadOnlyPlaybackPosition
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.AnimationVector1D
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.State
import androidx.compose.runtime.MutableFloatState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.layer.GraphicsLayer
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntSize
import com.lilybloom.music.ui.theme.stableStatusBarInsets
import com.lilybloom.music.ui.haptics.Haptics
import androidx.compose.runtime.MutableIntState
import androidx.compose.runtime.MutableState
import androidx.compose.ui.unit.Density
import com.lilybloom.music.data.canvas.CanvasArtwork
import com.lilybloom.music.data.lyrics.LyricLine
import com.lilybloom.music.data.settings.PlayerTheme
import com.lilybloom.music.data.model.LikeStatus
import com.lilybloom.music.data.model.QueueEntryIdentity
import com.lilybloom.music.data.model.Song
import dev.chrisbanes.haze.HazeState

/** Portrait Now Playing drawn from state owned by [NowPlayingScreen]. */
@Composable
internal fun NowPlayingPortrait(state: NowPlayingPortraitState, dockHost: Modifier) {
    with(state) {
        var playerBounds by playerBoundsState
        var spotifyCanvasControlsOpen by spotifyCanvasControlsOpenState
        Box(
            modifier = Modifier
                .fillMaxSize()
                .onSizeChanged { playerBounds = it }
                .then(dockHost)
                .background(Color.Black),
        ) {
            val artworkMeshBackdrop = NowPlayingPortraitBackdrop(state)
            val topScrimBrush = NowPlayingPortraitScrim(state, artworkMeshBackdrop)
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .windowInsetsPadding(stableStatusBarInsets())
                    .navigationBarsPadding()
                    .toggleSpotifyCanvasControlsOnTap(
                        enabled = spotifyCanvasPresentation && !mixing,
                        onToggle = { spotifyCanvasControlsOpen = !spotifyCanvasControlsOpen },
                    )
                    .then(skipSwipeGesture),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                NowPlayingPortraitTopStrip(state, topScrimBrush)
                NowPlayingPortraitBody(state)
            }
            NowPlayingPortraitActionPill(state)
        }
    }
}

