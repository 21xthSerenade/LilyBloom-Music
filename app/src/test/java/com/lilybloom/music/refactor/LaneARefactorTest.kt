package com.lilybloom.music.refactor

import com.lilybloom.music.data.model.LikeStatus
import com.lilybloom.music.data.settings.AppSettings
import com.lilybloom.music.data.settings.clampCacheLimit
import com.lilybloom.music.data.settings.normalizePerformanceRefreshRate
import com.lilybloom.music.inPageOrder
import com.lilybloom.music.loadedWhole
import com.lilybloom.music.lockscreen.AmbientStyle
import com.lilybloom.music.lockscreen.AmbientTemplates
import com.lilybloom.music.lockscreen.edited
import com.lilybloom.music.shouldSkipAfterDislike
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** Lane A split: declarations moved verbatim, so their behaviour must not drift. */
class LaneARefactorTest {

    @Test
    fun `performance refresh rate keeps its accepted band`() {
        assertEquals(50, normalizePerformanceRefreshRate(50))
        assertEquals(240, normalizePerformanceRefreshRate(240))
        assertEquals(120, normalizePerformanceRefreshRate(49))
        assertEquals(120, normalizePerformanceRefreshRate(241))
    }

    @Test
    fun `cache limit clamps at both ends`() {
        assertEquals(
            AppSettings.DEFAULT_CACHE_LIMIT_BYTES,
            AppSettings.clampCacheLimit(1L),
        )
        assertEquals(
            AppSettings.MAX_CACHE_LIMIT_BYTES,
            AppSettings.clampCacheLimit(AppSettings.MAX_CACHE_LIMIT_BYTES),
        )
        assertEquals(
            AppSettings.UNLIMITED_CACHE_LIMIT_BYTES,
            AppSettings.clampCacheLimit(AppSettings.MAX_CACHE_LIMIT_BYTES + 1),
        )
    }

    @Test
    fun `page order and whole-list helpers keep their answers`() {
        assertTrue(inPageOrder(listOf("a", "c"), listOf("a", "b", "c")))
        assertFalse(inPageOrder(listOf("c", "a"), listOf("a", "b", "c")))
        assertEquals(listOf(1, 2), loadedWhole(listOf(1, 2), null))
        assertEquals(emptyList<Int>(), loadedWhole(listOf(1, 2), "next"))
    }

    @Test
    fun `dislike skip only fires on the playing track`() {
        assertTrue(shouldSkipAfterDislike(LikeStatus.LIKE, "v1", "v1"))
        assertFalse(shouldSkipAfterDislike(LikeStatus.DISLIKE, "v1", "v1"))
        assertFalse(shouldSkipAfterDislike(LikeStatus.LIKE, "v1", "v2"))
        assertFalse(shouldSkipAfterDislike(LikeStatus.LIKE, "v1", null))
    }

    @Test
    fun `a manual ambient edit turns the style custom`() {
        val edited = AmbientStyle().edited { it.copy(lyricBold = true) }
        assertTrue(edited.lyricBold)
        assertEquals(AmbientTemplates.CUSTOM_ID, edited.templateId)
        assertNotNull(AmbientTemplates.byId(AmbientTemplates.CUSTOM_ID))
    }
}
