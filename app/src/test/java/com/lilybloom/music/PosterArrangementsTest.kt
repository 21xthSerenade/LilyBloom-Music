package com.lilybloom.music

import com.lilybloom.music.ui.poster.PosterArrangement
import com.lilybloom.music.ui.poster.PosterCardStyle
import com.lilybloom.music.ui.poster.PosterCardTransform
import com.lilybloom.music.ui.poster.PosterRatio
import com.lilybloom.music.ui.poster.applyTo
import com.lilybloom.music.ui.poster.slots
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class PosterArrangementsTest {

    @Test
    fun everyPresetPlacesEveryCardCountInsideTheFrame() {
        for (preset in PosterArrangement.entries) {
            for (count in 1..5) {
                val places = preset.slots(count, seed = 42L)
                assertEquals("$preset/$count", count, places.size)
                for (place in places) {
                    assertTrue("$preset x", place.centerX in 0.05f..0.95f)
                    assertTrue("$preset y", place.centerY in 0.05f..0.95f)
                    assertTrue("$preset width", place.widthShare in 0.2f..0.9f)
                }
            }
        }
    }

    @Test
    fun applyingKeepsStyleAndSetsThePreset3dTurn() {
        val existing = mapOf(
            "a" to PosterCardTransform(style = PosterCardStyle.GLASS, tilt3d = 18f),
            "b" to PosterCardTransform(style = PosterCardStyle.OUTLINE, tilt3d = -12f),
        )
        val applied = PosterArrangement.GRID.applyTo(
            songIds = listOf("a", "b"),
            existing = existing,
            ratio = PosterRatio.STORY,
            anchorX = 0.5f,
            anchorY = 0.47f,
        )
        // Style is the card's own and survives; the 3D turn is the
        // preset's star effect and lands over the earlier edit.
        assertEquals(PosterCardStyle.GLASS, applied.getValue("a").style)
        assertEquals(PosterCardStyle.OUTLINE, applied.getValue("b").style)
        val places = PosterArrangement.GRID.slots(2)
        assertEquals(places[0].tilt3d, applied.getValue("a").tilt3d, 0.001f)
        assertEquals(places[1].tilt3d, applied.getValue("b").tilt3d, 0.001f)
    }

    @Test
    fun randomPresetIsSeededAndRepeatable() {
        assertEquals(
            PosterArrangement.RANDOM.slots(5, seed = 7L),
            PosterArrangement.RANDOM.slots(5, seed = 7L),
        )
    }
}
