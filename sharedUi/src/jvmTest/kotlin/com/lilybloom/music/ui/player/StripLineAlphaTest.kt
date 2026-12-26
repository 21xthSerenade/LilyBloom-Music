package com.lilybloom.music.ui.player

import com.lilybloom.music.data.lyrics.LyricTimelineMapping
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class StripLineAlphaTest {

    @Test
    fun activeLineAlphaNeverZeroInsideItsRange() {
        for (position in listOf(10_000L, 11_000L, 11_999L)) {
            val alpha = stripLineAlpha(position, 10_000L, 12_000L, active = true)
            assertTrue("alpha $alpha at $position", alpha >= STRIP_ACTIVE_ALPHA_MIN)
            assertTrue(alpha > 0f)
        }
        // Full strength away from the fade, source timestamps unshifted.
        assertEquals(0.78f, stripLineAlpha(10_000L, 10_000L, 12_000L, true), 0.001f)
    }

    @Test
    fun exitingLineMayFadeToZero() {
        assertEquals(0f, stripLineAlpha(12_000L, 10_000L, 12_000L, active = false), 0.001f)
        assertEquals(0f, stripLineAlpha(13_000L, 10_000L, 12_000L, active = true), 0.001f)
    }

    @Test
    fun unknownMappingSharesIdentityDiscontinuityKey() {
        assertEquals(
            lyricMappingDiscontinuityKey(LyricTimelineMapping.Identity),
            lyricMappingDiscontinuityKey(LyricTimelineMapping.Unknown),
        )
        assertTrue(
            lyricMappingDiscontinuityKey(LyricTimelineMapping.Offset(500L)) !=
                lyricMappingDiscontinuityKey(LyricTimelineMapping.Identity),
        )
    }
}
