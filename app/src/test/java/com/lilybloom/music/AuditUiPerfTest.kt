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
import com.lilybloom.music.ui.player.LyricMeasureKey
import com.lilybloom.music.ui.player.activeLyricIndex
import com.lilybloom.music.ui.player.glassActiveLyricIndex
import com.lilybloom.music.ui.player.glassStageLayout
import com.lilybloom.music.ui.screens.SettingsCategory
import com.lilybloom.music.ui.screens.SettingsChoiceKind
import com.lilybloom.music.ui.theme.effectiveDarkTheme
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** Pure-logic regression tests for the UI/perf audit fixes. */
class AuditUiPerfTest {

    @Test
    fun `active lyric index follows position without a parent read`() {
        val starts = listOf(0L, 1_000L, 2_500L, 4_000L)
        assertEquals(0, activeLyricIndex(starts, -500L))
        assertEquals(0, activeLyricIndex(starts, 999L))
        assertEquals(1, activeLyricIndex(starts, 1_000L))
        assertEquals(2, activeLyricIndex(starts, 3_999L))
        assertEquals(3, activeLyricIndex(starts, 99_000L))
        assertEquals(0, activeLyricIndex(emptyList(), 1_000L))
    }

    @Test
    fun `glass lyric index uses word clock activation`() {
        val starts = listOf(0L, 5_000L, 10_000L)
        // Word clock at 4_700: line 2 activates at 5_000 - 400.
        assertEquals(0, glassActiveLyricIndex(starts, 4_599L))
        assertEquals(1, glassActiveLyricIndex(starts, 4_600L))
        assertEquals(2, glassActiveLyricIndex(starts, 9_600L))
    }

    @Test
    fun `glass stage layout never exceeds available width`() {
        for (available in listOf(240f, 280f, 320f, 400f, 500f, 559f, 560f, 730f, 1_200f)) {
            val layout = glassStageLayout(available)
            assertTrue(
                "overflow at $available: $layout",
                layout.cardWidth + layout.panelWidth + layout.gap * 2 <= available + 0.01f,
            )
            assertTrue(layout.cardWidth >= 0f && layout.panelWidth >= 0f)
        }
        assertTrue(glassStageLayout(320f).compact)
        assertFalse(glassStageLayout(730f).compact)
        // Wide landscape keeps the established card/panel sizes.
        assertEquals(188f, glassStageLayout(730f).cardWidth, 0.01f)
        assertEquals(248.2f, glassStageLayout(730f).panelWidth, 0.01f)
    }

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

    @Test
    fun `lyric measure cache key covers density and font scale`() {
        val base = LyricMeasureKey(
            index = 3,
            mainText = "line",
            subText = null,
            current = false,
            textWidthPx = 600,
            density = 2f,
            fontScale = 1f,
            mainStyle = TextStyle(fontSize = 16.sp),
            subStyle = TextStyle(fontSize = 12.sp),
        )
        assertEquals(base, base.copy())
        assertNotEquals(base, base.copy(density = 3f))
        assertNotEquals(base, base.copy(fontScale = 1.3f))
        assertNotEquals(base, base.copy(textWidthPx = 400))
        assertNotEquals(base, base.copy(current = true))
        assertNotEquals(base, base.copy(mainStyle = TextStyle(fontSize = 20.sp)))
    }
}
