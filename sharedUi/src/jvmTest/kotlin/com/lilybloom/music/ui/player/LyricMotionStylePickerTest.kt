package com.lilybloom.music.ui.player

import com.lilybloom.music.data.lyrics.LyricMotionStyle
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class LyricMotionStylePickerTest {
    @Test
    fun openSelectSaveCancelAndReopen() {
        val opened = LyricMotionStylePickerSession(LyricMotionStyle.Flip)
        assertTrue(opened.open)
        assertEquals(LyricMotionStyle.Flip, opened.pending)

        val selected = opened.select(LyricMotionStyle.WordColor)
        assertTrue(selected.open)
        assertEquals(LyricMotionStyle.WordColor, selected.pending)

        val (savedStyle, saved) = selected.save()
        assertEquals(LyricMotionStyle.WordColor, savedStyle)
        assertFalse(saved.open)
        assertEquals(LyricMotionStyle.WordColor, saved.reopen().pending)

        val cancelled = selected.cancel()
        assertFalse(cancelled.open)
        assertEquals(LyricMotionStyle.Flip, cancelled.reopen().pending)
    }

    @Test
    fun pickerFitsContentAndUsesThemeGlassAlpha() {
        assertTrue(LyricMotionStylePickerPolicy.maxHeight.value < 760f)
        assertTrue(LyricMotionStylePickerPolicy.gridMaxHeight.value < LyricMotionStylePickerPolicy.maxHeight.value)
        assertTrue(
            LyricMotionStylePickerPolicy.glassAlpha(light = true) >
                LyricMotionStylePickerPolicy.glassAlpha(light = false),
        )
    }
}
