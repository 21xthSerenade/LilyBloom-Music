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

/** Romanization/translation subline regressions, split out of AuditUiPerfTest. */
class SublinesAuditTest {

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
}
