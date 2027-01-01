package com.lilybloom.music.ui.player

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.onSizeChanged
import com.lilybloom.music.ui.theme.stableStatusBarInsets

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
            // The star pill belongs to the artwork stage; playlist and
            // full lyrics panels cover that stage, so it steps aside.
            if (!lyricsOpen && !queueOpenState.value) {
                NowPlayingPortraitActionPill(state)
            }
        }
    }
}

