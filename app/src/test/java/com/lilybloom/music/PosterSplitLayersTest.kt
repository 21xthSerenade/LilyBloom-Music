package com.lilybloom.music

import com.lilybloom.music.ui.poster.PosterScene
import com.lilybloom.music.ui.poster.PosterSubjectBounds
import com.lilybloom.music.ui.poster.posterCoverFrame
import com.lilybloom.music.ui.poster.posterSplitPhotoFrame
import com.lilybloom.music.ui.poster.posterSubjectFrame
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Test

/** The split-layer poster's lock: the subject layer maps through the very rectangle the. */
class PosterSplitLayersTest {

    @Test
    fun subjectLandsWhereItStandsInThePhoto() {
        val cover = posterCoverFrame(1080f, 1920f, 3000, 4000)
        assertArrayEquals(
            floatArrayOf(-180f, 0f, 1260f, 1920f), cover, 0.001f,
        )
        val subject = posterSubjectFrame(
            cover, PosterSubjectBounds(0.25f, 0.1f, 0.75f, 0.9f),
        )
        assertArrayEquals(
            floatArrayOf(180f, 192f, 900f, 1728f), subject, 0.001f,
        )
        assertEquals(540f, (subject[0] + subject[2]) / 2f, 0.001f)
    }

    @Test
    fun reframingMovesBothLayersTogether() {
        val bounds = PosterSubjectBounds(0.2f, 0.05f, 0.8f, 0.95f)
        for ((scale, shift) in listOf(1f to 0f, 1.4f to 0.2f, 1.2f to -0.3f)) {
            val cover = posterCoverFrame(1080f, 1920f, 3000, 4000, scale, shift)
            val subject = posterSubjectFrame(cover, bounds)
            assertEquals(
                bounds.right - bounds.left,
                (subject[2] - subject[0]) / (cover[2] - cover[0]),
                0.0001f,
            )
            assertEquals(
                bounds.bottom - bounds.top,
                (subject[3] - subject[1]) / (cover[3] - cover[1]),
                0.0001f,
            )
            assertEquals(
                bounds.left,
                (subject[0] - cover[0]) / (cover[2] - cover[0]),
                0.0001f,
            )
        }
    }

    @Test
    fun framingNeverOpensAGap() {
        val fitted = posterCoverFrame(1080f, 1920f, 3000, 4000)
        assertArrayEquals(
            fitted, posterCoverFrame(1080f, 1920f, 3000, 4000, scale = 0.6f), 0.001f,
        )
        val shifted = posterCoverFrame(1080f, 1920f, 3000, 4000, shiftX = 10f)
        assertEquals(0f, shifted[0], 0.001f)
        assertEquals(1440f, shifted[2], 0.001f)
    }

    @Test
    fun wideFrameCropsThePhotoTopAndBottom() {
        val cover = posterCoverFrame(1920f, 1080f, 3000, 4000)
        assertArrayEquals(
            floatArrayOf(0f, -740f, 1920f, 1820f), cover, 0.001f,
        )
    }

    @Test
    fun splitStandsOnlyWithPhotoSubjectAndBounds() {
        assertFalse(PosterScene(songs = emptyList()).splitLayers)
        assertFalse(PosterScene(songs = emptyList()).splitActive)
        val asked = PosterScene(songs = emptyList(), splitLayers = true)
        assertFalse(asked.splitActive)
        assertFalse(asked.personInFront)
        assertEquals(null, asked.backdrop)
    }

    @Test
    fun splitPhotoAtRestStandsInItsCoverFrame() {
        assertArrayEquals(
            posterCoverFrame(1080f, 1920f, 3000, 4000),
            posterSplitPhotoFrame(1080f, 1920f, 3000, 4000),
            0.001f,
        )
    }

    @Test
    fun splitPhotoShrinksWholeInsideTheFrame() {
        val frame = posterSplitPhotoFrame(1080f, 1920f, 3000, 4000, scale = 0.5f)
        assertArrayEquals(
            floatArrayOf(180f, 480f, 900f, 1440f), frame, 0.001f,
        )
        val small = posterSplitPhotoFrame(1080f, 1920f, 3000, 4000, scale = 0.25f)
        assertArrayEquals(
            floatArrayOf(360f, 720f, 720f, 1200f), small, 0.001f,
        )
        assertEquals(
            3000f / 4000f,
            (small[2] - small[0]) / (small[3] - small[1]),
            0.0001f,
        )
    }

    @Test
    fun carryingTheSplitPhotoCarriesItsSubject() {
        val bounds = PosterSubjectBounds(0.25f, 0.1f, 0.75f, 0.9f)
        val resting = posterSplitPhotoFrame(1080f, 1920f, 3000, 4000, scale = 0.5f)
        val carried = posterSplitPhotoFrame(
            1080f, 1920f, 3000, 4000,
            scale = 0.5f, offsetX = 0.2f, offsetY = -0.1f,
        )
        assertEquals(0.2f * 1080f, carried[0] - resting[0], 0.001f)
        assertEquals(-0.1f * 1920f, carried[1] - resting[1], 0.001f)
        val subject = posterSubjectFrame(carried, bounds)
        assertEquals(
            bounds.left,
            (subject[0] - carried[0]) / (carried[2] - carried[0]),
            0.0001f,
        )
        assertEquals(
            bounds.top,
            (subject[1] - carried[1]) / (carried[3] - carried[1]),
            0.0001f,
        )
    }

    @Test
    fun splitTransformIsHeldToItsFreeRange() {
        assertArrayEquals(
            posterSplitPhotoFrame(1080f, 1920f, 3000, 4000, scale = 0.25f),
            posterSplitPhotoFrame(1080f, 1920f, 3000, 4000, scale = 0.01f),
            0.001f,
        )
        assertArrayEquals(
            posterSplitPhotoFrame(
                1080f, 1920f, 3000, 4000,
                scale = 2.5f, offsetX = 0.65f, offsetY = -0.65f,
            ),
            posterSplitPhotoFrame(
                1080f, 1920f, 3000, 4000,
                scale = 9f, offsetX = 4f, offsetY = -4f,
            ),
            0.001f,
        )
    }
}
