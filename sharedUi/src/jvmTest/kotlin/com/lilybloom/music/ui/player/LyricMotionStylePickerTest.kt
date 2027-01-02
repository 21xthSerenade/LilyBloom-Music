package com.lilybloom.music.ui.player

import com.lilybloom.music.data.lyrics.LyricMotionStyle
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class LyricMotionStylePickerTest {
    @Test
    fun eachSurfaceOpenSelectSaveCancelAndReopenIndependently() {
        val surfaces = LyricMotionStylePickerSurface.entries
        var sessions = surfaces.associateWith {
            LyricMotionStylePickerSession(it, LyricMotionStyle.Flip)
        }
        assertEquals(surfaces.size, sessions.values.map { it.surface }.toSet().size)
        assertEquals(
            surfaces.size,
            surfaces.map { LyricMotionStylePickerPolicy.forSurface(it).sessionKey }.toSet().size,
        )

        for (surface in surfaces) {
            val opened = sessions.getValue(surface)
            assertTrue(opened.open)
            val selected = opened.select(LyricMotionStyle.WordColor)
            assertEquals(LyricMotionStyle.WordColor, selected.pending)
            sessions = sessions + (surface to selected)
            for (other in surfaces - surface) {
                assertEquals(LyricMotionStyle.Flip, sessions.getValue(other).pending)
            }

            val (savedStyle, saved) = selected.save()
            assertEquals(LyricMotionStyle.WordColor, savedStyle)
            assertFalse(saved.open)
            assertEquals(LyricMotionStyle.WordColor, saved.reopen().pending)
            assertEquals(surface, saved.reopen().surface)

            val cancelled = selected.cancel()
            assertFalse(cancelled.open)
            assertEquals(LyricMotionStyle.Flip, cancelled.reopen().pending)
            sessions = sessions + (surface to cancelled.reopen())
        }
    }

    @Test
    fun pickerRestoresPriorCompactHeightAndThemeGlassAlpha() {
        for (surface in LyricMotionStylePickerSurface.entries) {
            val policy = LyricMotionStylePickerPolicy.forSurface(surface)
            assertEquals(694f, policy.maxHeight.value)
            assertEquals(520f, policy.gridMaxHeight.value)
            assertTrue(policy.glassAlpha(light = true) > policy.glassAlpha(light = false))
        }
    }
}
