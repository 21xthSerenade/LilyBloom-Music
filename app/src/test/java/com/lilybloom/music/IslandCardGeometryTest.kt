package com.lilybloom.music

import com.lilybloom.music.island.expandedCardTopPx
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class IslandCardGeometryTest {
    @Test
    fun cardSettlesBelowStatusBarWithSmallGap() {
        assertEquals(
            84 + 24,
            expandedCardTopPx(84, 84, 80, gapPx = 24, minGapPx = 12, offsetPx = 0),
        )
    }

    @Test
    fun nearZeroInsetStillClearsCutoutAndShade() {
        val top = expandedCardTopPx(0, 72, 90, gapPx = 24, minGapPx = 12, offsetPx = 0)
        assertEquals(90 + 24, top)
        assertTrue(top > 90)
    }

    @Test
    fun negativeManualOffsetCannotPullCardIntoStatusBar() {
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
