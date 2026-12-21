package com.lilybloom.music

import com.lilybloom.music.island.expandedCardTopPx
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class IslandCardGeometryTest {
    // Density 3: status bar 28dp = 84px, gap 8dp = 24px, min gap 4dp = 12px.
    @Test
    fun cardSettlesBelowStatusBarWithSmallGap() {
        assertEquals(
            84 + 24,
            expandedCardTopPx(84, 84, 80, gapPx = 24, minGapPx = 12, offsetPx = 0),
        )
    }

    @Test
    fun nearZeroInsetStillClearsCutoutAndShade() {
        // Overlay insets can read near zero; the cutout bottom and the
        // shade region still place the card below the camera line.
        val top = expandedCardTopPx(0, 72, 90, gapPx = 24, minGapPx = 12, offsetPx = 0)
        assertEquals(90 + 24, top)
        assertTrue(top > 90)
    }

    @Test
    fun negativeManualOffsetCannotPullCardIntoStatusBar() {
        // -20dp offset at density 3, calibrated against the old flush
        // resting place: floored at the minimum gap under the bar.
        assertEquals(
            84 + 12,
            expandedCardTopPx(84, 84, 80, gapPx = 24, minGapPx = 12, offsetPx = -60),
        )
    }

    @Test
    fun positiveManualOffsetStillMovesCardDown() {
        assertEquals(
            84 + 24 + 30,
            expandedCardTopPx(84, 84, 80, gapPx = 24, minGapPx = 12, offsetPx = 30),
        )
    }
}
