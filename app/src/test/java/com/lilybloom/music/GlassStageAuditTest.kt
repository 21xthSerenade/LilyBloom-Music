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

/** Glass stage layout/back/artwork regressions, split out of AuditUiPerfTest. */
class GlassStageAuditTest {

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
    fun `glass stage artwork shrinks on short cards`() {
        // Short landscape card: less artwork, controls keep their room.
        assertEquals(127.68f, glassStageArtworkHeightDp(336f, 1f), 0.01f)
        assertEquals(76f, glassStageArtworkHeightDp(200f, 1f), 0.01f)
        // Large font also compacts; tall cards keep the established size.
        assertEquals(140f, glassStageArtworkHeightDp(500f, 1.3f), 0.01f)
        assertEquals(184f, glassStageArtworkHeightDp(500f, 1f), 0.01f)
        assertEquals(184f, glassStageArtworkHeightDp(420f, 1f), 0.01f)
    }
}
