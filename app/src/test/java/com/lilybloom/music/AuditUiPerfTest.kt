package com.lilybloom.music

import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.unit.sp
import com.lilybloom.music.data.model.HomeShelf
import com.lilybloom.music.data.model.Song
import com.lilybloom.music.data.settings.ThemeMode
import com.lilybloom.music.ui.components.backdrop.backdropForceDue
import com.lilybloom.music.ui.navigation.AppRoute
import com.lilybloom.music.ui.navigation.decodeSavedStack
import com.lilybloom.music.ui.navigation.encodeSavedStack
import com.lilybloom.music.ui.player.GlassStageBackAction
import com.lilybloom.music.ui.player.GlassStageStage
import com.lilybloom.music.ui.player.LyricMeasureKey
import com.lilybloom.music.ui.player.glassLyricFrameDelayMs
import com.lilybloom.music.ui.player.glassNextLyricActivationMs
import com.lilybloom.music.ui.player.glassStageArtworkHeightDp
import com.lilybloom.music.ui.player.glassStageBackAction
import com.lilybloom.music.ui.player.activeLyricIndex
import com.lilybloom.music.ui.player.glassActiveLyricIndex
import com.lilybloom.music.data.lyrics.LyricLine
import com.lilybloom.music.ui.player.glassCurrentLyricStyle
import com.lilybloom.music.ui.player.glassLyricPairs
import com.lilybloom.music.ui.player.glassLyricSeekFraction
import com.lilybloom.music.ui.player.glassLyricSubOutcome
import com.lilybloom.music.ui.player.GlassLyricSubNotice
import com.lilybloom.music.ui.player.glassStageLayout
import androidx.compose.ui.text.font.FontWeight
import com.lilybloom.music.ui.screens.SettingsCategory
import com.lilybloom.music.ui.screens.SettingsChoiceKind
import com.lilybloom.music.ui.theme.effectiveDarkTheme
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** Pure-logic regression tests for the UI/perf audit fixes: shell, nav, backdrop. */
class AuditUiPerfTest {

    @Test
    fun `effective theme is one decision for splash root and bars`() {
        assertTrue(effectiveDarkTheme(ThemeMode.SYSTEM, systemDark = true))
        assertFalse(effectiveDarkTheme(ThemeMode.SYSTEM, systemDark = false))
        assertFalse(effectiveDarkTheme(ThemeMode.LIGHT, systemDark = true))
        assertTrue(effectiveDarkTheme(ThemeMode.DARK, systemDark = false))
    }

    @Test
    fun `saved nav stack round trips and drops payload routes`() {
        val routes = listOf(
            AppRoute.Settings,
            AppRoute.SettingsSection(SettingsCategory.APPEARANCE),
            AppRoute.SettingsChoice(SettingsChoiceKind.FONT),
            AppRoute.Poster(Song(videoId = "x", title = "t", artist = "a", thumbnailUrl = null)),
            AppRoute.LibraryShowAll(HomeShelf("Playlists", emptyList())),
            AppRoute.History,
        )
        val encoded = encodeSavedStack(routes)
        assertEquals(
            listOf(
                "Settings",
                "SettingsSection:APPEARANCE",
                "SettingsChoice:FONT",
                "History",
            ),
            encoded,
        )
        assertEquals(
            listOf(
                AppRoute.Settings,
                AppRoute.SettingsSection(SettingsCategory.APPEARANCE),
                AppRoute.SettingsChoice(SettingsChoiceKind.FONT),
                AppRoute.History,
            ),
            decodeSavedStack(encoded),
        )
    }

    @Test
    fun `saved nav stack rejects unknown and malformed values`() {
        assertEquals(
            listOf(AppRoute.Settings),
            decodeSavedStack(
                listOf(
                    "Settings",
                    "Nope",
                    "SettingsSection:UNKNOWN",
                    "SettingsChoice:",
                    "x".repeat(200),
                ),
            ),
        )
        assertTrue(decodeSavedStack(emptyList()).isEmpty())
    }

    @Test
    fun `forced backdrop records coalesce unless immediate`() {
        // Repeated spec-change forces inside the cadence wait.
        assertFalse(
            backdropForceDue(
                elapsedMs = 10L,
                minIntervalMs = 96L,
                hasRecord = true,
                immediate = false,
            ),
        )
        assertTrue(
            backdropForceDue(
                elapsedMs = 96L,
                minIntervalMs = 96L,
                hasRecord = true,
                immediate = false,
            ),
        )
        // Source identity changes and first captures never wait.
        assertTrue(
            backdropForceDue(
                elapsedMs = 0L,
                minIntervalMs = 96L,
                hasRecord = true,
                immediate = true,
            ),
        )
        assertTrue(
            backdropForceDue(
                elapsedMs = 0L,
                minIntervalMs = 96L,
                hasRecord = false,
                immediate = false,
            ),
        )
    }
}
