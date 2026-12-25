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
    fun `glass lyric index activates at line start`() {
        val starts = listOf(0L, 5_000L, 10_000L)
        // Zero house shift: a line activates at its own timestamp.
        assertEquals(0, glassActiveLyricIndex(starts, 4_999L))
        assertEquals(1, glassActiveLyricIndex(starts, 5_000L))
        assertEquals(1, glassActiveLyricIndex(starts, 9_999L))
        assertEquals(2, glassActiveLyricIndex(starts, 10_000L))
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

    @Test
    fun `glass stage back closes popup and menu before exiting`() {
        fun action(
            menu: Boolean = false,
            confirm: Boolean = false,
            downloading: Boolean = false,
            notice: Boolean = false,
            stage: GlassStageStage = GlassStageStage.Active,
        ) = glassStageBackAction(menu, confirm, downloading, notice, stage)
        // Topmost first, even over the mode menu and Setup.
        assertEquals(
            GlassStageBackAction.DismissModelConfirm,
            action(menu = true, confirm = true, stage = GlassStageStage.Setup),
        )
        assertEquals(
            GlassStageBackAction.CancelModelDownload,
            action(confirm = true, downloading = true),
        )
        assertEquals(
            GlassStageBackAction.DismissModelNotice,
            action(menu = true, notice = true),
        )
        assertEquals(GlassStageBackAction.CloseModeMenu, action(menu = true))
        assertEquals(
            GlassStageBackAction.CancelSetup,
            action(stage = GlassStageStage.Setup),
        )
        assertEquals(
            GlassStageBackAction.ReturnToSetup,
            action(stage = GlassStageStage.Framing),
        )
        assertEquals(GlassStageBackAction.Exit, action())
        assertEquals(
            GlassStageBackAction.Exit,
            action(stage = GlassStageStage.Display),
        )
    }

    @Test
    fun `glass lyric frame clock sleeps until near the next line`() {
        val starts = listOf(0L, 10_000L, 20_000L)
        // Next line activates at its own start; no lead anywhere.
        assertEquals(10_000L, glassNextLyricActivationMs(starts, 0))
        assertEquals(null, glassNextLyricActivationMs(starts, 2))
        assertEquals(null, glassNextLyricActivationMs(emptyList(), 0))
        // Activation position is 10_000 + offset.
        assertEquals(9_250L, glassLyricFrameDelayMs(10_000L, 0L, 0))
        assertEquals(9_750L, glassLyricFrameDelayMs(10_000L, 0L, 500))
        // Inside the 750 ms window the frame clock runs.
        assertEquals(0L, glassLyricFrameDelayMs(10_000L, 9_250L, 0))
        assertEquals(0L, glassLyricFrameDelayMs(10_000L, 9_900L, 0))
        // Double speed halves the wall-clock wait.
        assertEquals(4_625L, glassLyricFrameDelayMs(10_000L, 0L, 0, speed = 2f))
    }

    @Test
    fun `glass stage artwork shrinks on short cards`() {
        // Short landscape card: less artwork, controls keep their room.
        assertEquals(127.68f, glassStageArtworkHeightDp(336f, 1f), 0.01f)
        assertEquals(76f, glassStageArtworkHeightDp(200f, 1f), 0.01f)
        // Large font also compacts; tall cards keep the established size.
        assertEquals(140f, glassStageArtworkHeightDp(500f, 1.3f), 0.01f)
        assertEquals(184f, glassStageArtworkHeightDp(500f, 1f), 0.01f)
        assertEquals(184f, glassStageArtworkHeightDp(420f, 1f), 0.01f)
    }

    @Test
    fun `sublines pair by index only when counts match`() {
        val lyrics = listOf(
            LyricLine(timeMs = 1_000L, text = "one"),
            LyricLine(timeMs = 1_000L, text = "two"),
            LyricLine(timeMs = 3_000L, text = "three"),
        )
        val sameCount = listOf(
            LyricLine(timeMs = 1_000L, text = "ichi"),
            LyricLine(timeMs = 1_000L, text = "ni"),
            LyricLine(timeMs = 3_000L, text = "san"),
        )
        assertEquals(
            listOf("ichi", "ni", "san"),
            glassLyricPairs(lyrics, sameCount).map { it.second },
        )
        // Another document, different count and timestamps: nothing pairs
        // by position, so no stale romanization under these lines.
        val otherSong = listOf(
            LyricLine(timeMs = 500L, text = "stale one"),
            LyricLine(timeMs = 2_500L, text = "stale two"),
        )
        assertEquals(
            listOf(null, null, null),
            glassLyricPairs(lyrics, otherSong).map { it.second },
        )
        // Different count but a shared timestamp still pairs that line.
        val partial = listOf(LyricLine(timeMs = 3_000L, text = "san"))
        assertEquals(
            listOf(null, null, "san"),
            glassLyricPairs(lyrics, partial).map { it.second },
        )
    }

    @Test
    fun `identical sublines still show`() {
        val lyrics = listOf(LyricLine(timeMs = 1_000L, text = "same"))
        val subs = listOf(LyricLine(timeMs = 1_000L, text = "same"))
        assertEquals(listOf("same"), glassLyricPairs(lyrics, subs).map { it.second })
    }

    @Test
    fun `glass sub outcomes keep notices distinct`() {
        assertEquals(
            GlassLyricSubNotice.SameLanguage,
            glassLyricSubOutcome(
                "translate",
                com.lilybloom.music.data.lyrics.LyricsTranslation.Result
                    .SameLanguage("en"),
                null,
            ).notice,
        )
        assertEquals(
            GlassLyricSubNotice.AlreadyRomanized,
            glassLyricSubOutcome(
                "roman", null,
                com.lilybloom.music.data.lyrics.LyricsTranslation
                    .RomanizationResult.AlreadyRomanized,
            ).notice,
        )
        assertEquals(
            GlassLyricSubNotice.TranslationUnavailable,
            glassLyricSubOutcome(
                "translate",
                com.lilybloom.music.data.lyrics.LyricsTranslation.Result.Unavailable,
                null,
            ).notice,
        )
        assertEquals(
            GlassLyricSubNotice.RomanizationUnavailable,
            glassLyricSubOutcome(
                "roman", null,
                com.lilybloom.music.data.lyrics.LyricsTranslation
                    .RomanizationResult.Unavailable,
            ).notice,
        )
    }

    @Test
    fun `lyric tap seek adds the offset back`() {
        assertEquals(0.5f, glassLyricSeekFraction(50_000L, 0, 100_000L), 0.0001f)
        assertEquals(0.51f, glassLyricSeekFraction(50_000L, 1_000, 100_000L), 0.0001f)
        assertEquals(0.49f, glassLyricSeekFraction(50_000L, -1_000, 100_000L), 0.0001f)
        assertEquals(0f, glassLyricSeekFraction(500L, -1_000, 100_000L), 0.0001f)
        assertEquals(0f, glassLyricSeekFraction(50_000L, 0, 0L), 0.0001f)
    }

    @Test
    fun `active lyric measure style is the rendered bold style`() {
        val style = glassCurrentLyricStyle(TextStyle(fontSize = 22.sp))
        assertEquals(FontWeight.Bold, style.fontWeight)
        assertEquals(27.sp, style.lineHeight)
    }
}
