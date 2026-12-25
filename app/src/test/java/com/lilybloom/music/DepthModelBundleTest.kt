package com.lilybloom.music

import com.lilybloom.music.ui.poster.MiGanInpainter
import com.lilybloom.music.ui.poster.OrmbgSegmenter
import org.junit.Assert.assertEquals
import org.junit.Test

class DepthModelBundleTest {
    @Test
    fun bundleIsOrmbgPlusMiganAboutSixtyMegabytes() {
        assertEquals(44_445_312L, OrmbgSegmenter.MODEL_BYTES)
        assertEquals(16_312_640L, MiGanInpainter.MODEL_BYTES)
        assertEquals(
            60_757_952L,
            OrmbgSegmenter.MODEL_BYTES + MiGanInpainter.MODEL_BYTES,
        )
    }
}
