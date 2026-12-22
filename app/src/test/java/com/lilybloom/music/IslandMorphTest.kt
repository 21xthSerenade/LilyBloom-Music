package com.lilybloom.music

import com.lilybloom.music.island.islandMorphDurationMs
import com.lilybloom.music.island.islandMorphEasing
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class IslandMorphTest {
    @Test
    fun easingEndpointsAreExact() {
        assertEquals(0f, islandMorphEasing(0f), 0f)
        assertEquals(1f, islandMorphEasing(1f), 0f)
        assertEquals(0f, islandMorphEasing(-0.5f), 0f)
        assertEquals(1f, islandMorphEasing(1.5f), 0f)
    }

    @Test
    fun easingIsMonotonicWithNoOvershoot() {
        var previous = 0f
        for (step in 0..100) {
            val value = islandMorphEasing(step / 100f)
            assertTrue(value >= previous)
            assertTrue(value in 0f..1f)
            previous = value
        }
    }

    @Test
    fun easingMatchesCubicBezierCurve() {
        assertEquals(0.2698f, islandMorphEasing(0.1f), 0.001f)
        assertEquals(0.7791f, islandMorphEasing(0.25f), 0.001f)
        assertEquals(0.9548f, islandMorphEasing(0.5f), 0.001f)
        assertEquals(0.9923f, islandMorphEasing(0.75f), 0.001f)
    }

    @Test
    fun durationIs350OpenAnd300Close() {
        assertEquals(350f, islandMorphDurationMs(0f, 1f, 1f), 0f)
        assertEquals(300f, islandMorphDurationMs(1f, 0f, 1f), 0f)
    }

    @Test
    fun reversalScalesWithRemainingTravel() {
        assertEquals(175f, islandMorphDurationMs(0.5f, 1f, 1f), 0f)
        assertEquals(150f, islandMorphDurationMs(0.5f, 0f, 1f), 0f)
        assertEquals(700f, islandMorphDurationMs(0f, 1f, 2f), 0f)
    }
}
