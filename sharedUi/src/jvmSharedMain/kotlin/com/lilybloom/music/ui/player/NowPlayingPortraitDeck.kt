package com.lilybloom.music.ui.player

import androidx.compose.ui.unit.offset
import androidx.compose.animation.fadeIn
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.lilybloom.music.data.settings.CoverSize
import com.lilybloom.music.data.settings.SeekBarStyle


/** The sliding control deck: lyric strip, scrubber, transport and actions. */
@Composable
internal fun NowPlayingPortraitDeck(
    state: NowPlayingPortraitState,
    controlSpread: Dp,
    versionSwitching: Boolean,
) {
    with(state) {
        var showLyricsProviders by showLyricsProvidersState
        var spotifyCanvasControlsOpen by spotifyCanvasControlsOpenState
        var queueOpen by queueOpenState
        var lyricsControlsOpen by lyricsControlsOpenState
        var queueControlsOpen by queueControlsOpenState
        SlidingPlayerDeck(
            visible = !lyricPicker.picking &&
                (!lyricsOpen || lyricsControlsOpen) &&
                (!queueOpen || (queueControlsOpen && !queueSelection.active)) &&
                (!spotifyCanvasPresentation || spotifyCanvasControlsOpen || mixing),
            reveal = playerDeckReveal,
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
        val coverSize by PlayerSettings.coverSize.collectAsStateWithLifecycle()
        val seekBarStyle by PlayerSettings.seekBarStyle.collectAsStateWithLifecycle()
        val showPlayerStats by PlayerSettings.showPlayerStats.collectAsStateWithLifecycle()
        // Small cover already shows full lyrics above; the strip would
        // duplicate it and fight the lyric controls for the same tap.
        if (!lyricsOpen && !queueOpen && syncedLyricsEnabled && !hideLyricsPreview &&
            coverSize != CoverSize.SMALL
        ) {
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
            Spacer(Modifier.height(8.dp))
        }
        val transitionWindow by PlayerSettings.smartTransitionWindow.collectAsStateWithLifecycle()
        PlayerScrubber(
            shown = shown,
            durationMs = durationMs,
            loading = versionSwitching,
            mixing = mixing && !scrub.scrubbing,
            transitionWindow = transitionWindow
                ?.takeIf { !scrub.scrubbing && it.end > it.start }
                ?.let { it.start..it.end },
            onScrub = onScrub,
            onScrubFinished = onScrubFinished,
            wavy = seekBarStyle == SeekBarStyle.WAVY,
            thick = seekBarStyle == SeekBarStyle.THICK,
            isPlaying = isPlaying,
        ) {
            PlaybackQualityLabel(
                song = song,
                modifier = Modifier
                    .align(Alignment.Center)
                    .padding(horizontal = 8.dp),
            )
        }
        Spacer(Modifier.height(2.dp))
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
            animationsActive = !lyricPicker.picking &&
                (!lyricsOpen || lyricsControlsOpen) &&
                (!queueOpen || queueControlsOpen) &&
                (!spotifyCanvasPresentation || spotifyCanvasControlsOpen || mixing),
        )
        if (showPlayerVolume) {
            Spacer(Modifier.height(10.dp))
            if (showPlayerStats) StreamStatsLine(song)
            Spacer(Modifier.height(4.dp))
            PlayerVolumeBar()
            Spacer(Modifier.height(controlSpread))
        } else {
            Spacer(Modifier.height(10.dp + controlSpread))
        }

        playerActions()
        Spacer(Modifier.height(14.dp))
        }
        }
        }
    }
}
