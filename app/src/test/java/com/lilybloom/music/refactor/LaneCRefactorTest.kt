package com.lilybloom.music.refactor

import com.lilybloom.music.ui.player.edgeScrollSpeed
import org.junit.Assert.assertEquals
import org.junit.Test

/** Lane C split: declarations moved verbatim, so their behaviour must not drift. */
class LaneCRefactorTest {

    @Test
    fun `a negative edge zone is no auto-scroll`() {
        assertEquals(
            0f,
            edgeScrollSpeed(
                top = 0f,
                bottom = 100f,
                viewportStart = 0,
                viewportEnd = 600,
                zone = -50f,
                speed = 1000f,
            ),
            0f,
        )
    }

    @Test
    fun `a row taller than the viewport clears neither edge`() {
        assertEquals(
            0f,
            edgeScrollSpeed(
                top = -100f,
                bottom = 700f,
                viewportStart = 0,
                viewportEnd = 600,
                zone = 50f,
                speed = 1000f,
            ),
            0f,
        )
    }
}
