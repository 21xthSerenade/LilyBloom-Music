package com.lilybloom.music

import com.lilybloom.music.ui.player.GlassStageBackAction
import com.lilybloom.music.ui.player.GlassStageMode
import com.lilybloom.music.ui.player.GlassStageStage
import com.lilybloom.music.ui.player.PlayerModeOutcome
import com.lilybloom.music.ui.player.glassStageArtworkHeightDp
import com.lilybloom.music.ui.player.glassStageBackAction
import com.lilybloom.music.ui.player.glassStageLayout
import com.lilybloom.music.ui.player.playerModeSelection
import com.lilybloom.music.ui.player.playerModeSheetDismiss
import com.lilybloom.music.ui.player.playerSheetOrigin
import com.lilybloom.music.ui.player.storedPlayerMode
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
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
    fun `player mode selection remembers mode and orientation`() {
        assertEquals(
            PlayerModeOutcome(GlassStageMode.Portrait, landscape = false, glassStageActive = false),
            playerModeSelection(GlassStageMode.Portrait),
        )
        assertEquals(
            PlayerModeOutcome(GlassStageMode.Classic, landscape = true, glassStageActive = false),
            playerModeSelection(GlassStageMode.Classic),
        )
        assertEquals(
            PlayerModeOutcome(GlassStageMode.GlassStage, landscape = true, glassStageActive = true),
            playerModeSelection(GlassStageMode.GlassStage),
        )
    }

    @Test
    fun `player mode transitions round trip through classic and glass`() {
        // Portrait -> Classic -> Portrait.
        var outcome = playerModeSelection(GlassStageMode.Classic)
        assertEquals(GlassStageMode.Classic, outcome.mode)
        assertTrue(outcome.landscape)
        outcome = playerModeSelection(GlassStageMode.Portrait)
        assertEquals(GlassStageMode.Portrait, outcome.mode)
        assertFalse(outcome.landscape)
        // Classic -> Glass Stage -> Classic, and Glass Stage -> Portrait.
        outcome = playerModeSelection(GlassStageMode.GlassStage)
        assertTrue(outcome.glassStageActive)
        assertTrue(outcome.landscape)
        outcome = playerModeSelection(GlassStageMode.Classic)
        assertEquals(GlassStageMode.Classic, outcome.mode)
        assertFalse(outcome.glassStageActive)
        outcome = playerModeSelection(GlassStageMode.Portrait)
        assertEquals(GlassStageMode.Portrait, outcome.mode)
        assertFalse(outcome.landscape)
    }

    @Test
    fun `dismissing the mode sheet stays in the current mode`() {
        // Regression: cancelling the sheet opened from Classic used to
        // force Portrait and overwrite the remembered mode.
        for (mode in GlassStageMode.entries) {
            assertEquals(playerModeSelection(mode), playerModeSheetDismiss(mode))
            assertEquals(mode, playerModeSheetDismiss(mode).mode)
        }
        assertTrue(playerModeSheetDismiss(GlassStageMode.Classic).landscape)
        assertFalse(playerModeSheetDismiss(GlassStageMode.Portrait).landscape)
    }

    @Test
    fun `sheet origin is where it opened, not the remembered mode`() {
        val unspecified = android.content.pm.ActivityInfo.SCREEN_ORIENTATION_UNSPECIFIED
        val landscape = android.content.pm.ActivityInfo.SCREEN_ORIENTATION_LANDSCAPE
        val portrait = android.content.pm.ActivityInfo.SCREEN_ORIENTATION_PORTRAIT
        // Rotated by hand into the sideways player: origin Classic
        // even though nothing forced landscape.
        assertEquals(GlassStageMode.Classic, playerSheetOrigin(sideways = true, unspecified))
        // Classic just chosen and still rotating: origin Classic.
        assertEquals(GlassStageMode.Classic, playerSheetOrigin(sideways = false, landscape))
        assertEquals(GlassStageMode.Portrait, playerSheetOrigin(sideways = false, portrait))
        assertEquals(GlassStageMode.Portrait, playerSheetOrigin(sideways = false, unspecified))
        // Dismissing from Portrait stays Portrait whatever is stored.
        assertEquals(
            GlassStageMode.Portrait,
            playerModeSheetDismiss(playerSheetOrigin(sideways = false, unspecified)).mode,
        )
    }

    @Test
    fun `stored mode reapplies only when one was chosen`() {
        assertEquals(GlassStageMode.Classic, storedPlayerMode("Classic"))
        assertEquals(GlassStageMode.GlassStage, storedPlayerMode("GlassStage"))
        assertEquals(GlassStageMode.Portrait, storedPlayerMode("Portrait"))
        // Never chosen, or unreadable: no reapply, sensor keeps control.
        assertEquals(null, storedPlayerMode(null))
        assertEquals(null, storedPlayerMode(""))
        assertEquals(null, storedPlayerMode("Sideways"))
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
