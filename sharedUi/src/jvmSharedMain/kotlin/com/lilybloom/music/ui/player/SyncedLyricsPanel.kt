package com.lilybloom.music.ui.player

import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import com.lilybloom.music.data.lyrics.LyricLine
import com.lilybloom.music.playback.ReadOnlyPlaybackPosition

/** [LyricsPanel] for a screen in another module — the Android TV app's. */
@Composable
fun SyncedLyricsPanel(
    lines: List<LyricLine>,
    trackKey: String,
    position: ReadOnlyPlaybackPosition,
    looking: Boolean,
    isPlaying: Boolean,
    onSeekToLine: (Long) -> Unit,
    /** See [LyricsPanel]'s own: the sung line held mid-panel, not at its top. */
    centerFocus: Boolean = false,
    subLines: List<LyricLine>? = null,
    focusFraction: Float = 0.5f,
    compact: Boolean = false,
    modifier: Modifier = Modifier,
) {
    LyricsPanel(
        lines = lines,
        subLines = subLines,
        trackKey = trackKey,
        playhead = rememberLyricPlayhead(position),
        looking = looking,
        isPlaying = isPlaying,
        onSeekToLine = onSeekToLine,
        controlsOpen = true,
        onRevealControls = {},
        onHideControls = {},
        centerFocus = centerFocus,
        focusFraction = focusFraction,
        compact = compact,
        modifier = modifier,
    )
}
