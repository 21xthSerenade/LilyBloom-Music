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

/** Glass lyric index/measure/clock regressions, split out of AuditUiPerfTest. */
class GlassLyricAuditTest {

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
