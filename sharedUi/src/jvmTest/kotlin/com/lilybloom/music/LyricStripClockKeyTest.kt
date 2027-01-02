package com.lilybloom.music

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import com.lilybloom.music.data.lyrics.LyricLine
import com.lilybloom.music.playback.PlaybackPosition
import com.lilybloom.music.ui.player.CurrentLyricStrip
import com.lilybloom.music.ui.player.LyricPlayhead
import org.junit.Rule
import org.junit.Test

class LyricStripClockKeyTest {
    @get:Rule val compose = createComposeRule()

    @Test
    fun stripFollowsNewClockWhenTrackKeyChangesWithSameLines() {
        val lines = listOf(
            LyricLine(0L, "first line"),
            LyricLine(1_000L, "second line"),
            LyricLine(2_000L, "third line"),
        )
        val position = PlaybackPosition().apply { report(100L, isPlaying = false) }
        val playhead = LyricPlayhead(position, mutableStateOf(0))
        var trackKey by mutableStateOf("audio-id")

        compose.setContent {
            CurrentLyricStrip(
                lines = lines,
                trackKey = trackKey,
                playhead = playhead,
                isPlaying = false,
                durationMs = 3_000L,
                lyricsUnavailable = false,
                loadingText = "loading",
                onClick = {},
            )
        }
        compose.onNodeWithText("first line").assertIsDisplayed()

        compose.runOnIdle {
            position.report(1_100L, isPlaying = false)
            trackKey = "official-video-id"
        }
        compose.onNodeWithText("second line").assertIsDisplayed()

        compose.runOnIdle {
            position.report(2_100L, isPlaying = false)
            trackKey = "audio-id"
        }
        compose.onNodeWithText("third line").assertIsDisplayed()
    }
}
