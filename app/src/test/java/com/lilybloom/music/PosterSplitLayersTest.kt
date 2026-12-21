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

/**
 * The split-layer poster's lock: the subject layer maps through the
 * very rectangle the photo is drawn into, so the subject stands
 * exactly where it stands in the photo at every free size and place
 * the photo is carried to, and the split only ever stands when photo,
 * subject and bounds are all held.
 */
class PosterSplitLayersTest {

    @Test
    fun subjectLandsWhereItStandsInThePhoto() {
        // A 3000 by 4000 photo covering a 1080 by 1920 story frame:
        // the height fits exactly and the width overflows evenly.
        val cover = posterCoverFrame(1080f, 1920f, 3000, 4000)
        assertArrayEquals(
            floatArrayOf(-180f, 0f, 1260f, 1920f), cover, 0.001f,
        )
        // The middle half of the photo's width, a tenth down to nine
        // tenths of its height, lands on the same shares of the cover.
        val subject = posterSubjectFrame(
            cover, PosterSubjectBounds(0.25f, 0.1f, 0.75f, 0.9f),
        )
        assertArrayEquals(
            floatArrayOf(180f, 192f, 900f, 1728f), subject, 0.001f,
        )
        // The subject's centre is the photo's centre, in the frame too.
        assertEquals(540f, (subject[0] + subject[2]) / 2f, 0.001f)
    }

    @Test
    fun reframingMovesBothLayersTogether() {
        val bounds = PosterSubjectBounds(0.2f, 0.05f, 0.8f, 0.95f)
        for ((scale, shift) in listOf(1f to 0f, 1.4f to 0.2f, 1.2f to -0.3f)) {
            val cover = posterCoverFrame(1080f, 1920f, 3000, 4000, scale, shift)
            val subject = posterSubjectFrame(cover, bounds)
            // Whatever the framing, the subject keeps its shares of
            // the photo: that is the lock the split stands on.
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
        // A size below the cover fit is held at the fit, and a shift
        // past the overflow stops at its edge, exactly as the photo
        // itself has always framed.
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
        // Asked for but holding nothing to split: the resting states
        // stand exactly as before, never a half-split frame.
        val asked = PosterScene(songs = emptyList(), splitLayers = true)
        assertFalse(asked.splitActive)
        assertFalse(asked.personInFront)
        assertEquals(null, asked.backdrop)
    }

    @Test
    fun splitPhotoAtRestStandsInItsCoverFrame() {
        // Untouched, the split photo fills the frame exactly as the
        // restored photo does, so enabling the split never jumps it.
        assertArrayEquals(
            posterCoverFrame(1080f, 1920f, 3000, 4000),
            posterSplitPhotoFrame(1080f, 1920f, 3000, 4000),
            0.001f,
        )
    }

    @Test
    fun splitPhotoShrinksWholeInsideTheFrame() {
        // Half the cover size: the whole 3000 by 4000 photo, in its
        // own shape, stands inside the story frame with the chosen
        // background showing around it. The cover framing the restored
        // photo keeps would have held this scale at the fit instead.
        val frame = posterSplitPhotoFrame(1080f, 1920f, 3000, 4000, scale = 0.5f)
        assertArrayEquals(
            floatArrayOf(180f, 480f, 900f, 1440f), frame, 0.001f,
        )
        // A quarter of the cover size fits the frame whole, uncropped.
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
        // The travel is a share of the frame in either direction.
        assertEquals(0.2f * 1080f, carried[0] - resting[0], 0.001f)
        assertEquals(-0.1f * 1920f, carried[1] - resting[1], 0.001f)
        // And the subject keeps its shares of the photo wherever the
        // photo was carried, which is the lock between the layers.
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
        // Past either end of the pinch the photo stops at the range
        // the gesture and sliders name, never lost off the frame.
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
