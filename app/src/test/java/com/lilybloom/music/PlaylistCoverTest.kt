package com.lilybloom.music

import androidx.compose.ui.geometry.Offset
import com.lilybloom.music.data.PlaylistCoverStore
import com.lilybloom.music.ui.components.CoverCropTransform
import com.lilybloom.music.ui.components.coverSourceRect
import com.lilybloom.music.ui.components.initialCoverTransform
import com.lilybloom.music.ui.components.transformCover
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class PlaylistCoverTest {

    @Test
    fun normalizedKey_agreesAcrossSurfaces() {
        assertEquals("yt:PLabc", PlaylistCoverStore.normalizedKey("VLPLabc"))
        // A downloaded copy of the same playlist lands on the same cover.
        assertEquals("yt:PLabc", PlaylistCoverStore.normalizedKey("local:playlist:VLPLabc"))
        assertEquals("offline:p123", PlaylistCoverStore.normalizedKey("local:offline:p123"))
        assertEquals(
            "import:sp_local_123",
            PlaylistCoverStore.normalizedKey("local:playlist:sp_local_123"),
        )
        assertEquals("library:local:all", PlaylistCoverStore.normalizedKey("local:all"))
        assertEquals(
            "library:local:downloads",
            PlaylistCoverStore.normalizedKey("local:downloads"),
        )
        assertEquals("library:local:cache", PlaylistCoverStore.normalizedKey("local:cache"))
        assertEquals("library:app:history", PlaylistCoverStore.normalizedKey("app:history"))
    }

    @Test
    fun normalizedKey_rejectsNonPlaylists() {
        assertNull(PlaylistCoverStore.normalizedKey(null))
        assertNull(PlaylistCoverStore.normalizedKey(""))
        assertNull(PlaylistCoverStore.normalizedKey("local:offline:liked"))
        // A downloaded album shares the local:playlist: prefix.
        assertNull(PlaylistCoverStore.normalizedKey("local:playlist:MPREb_abc"))
        assertNull(PlaylistCoverStore.normalizedKey("UCchannel"))
        // A bare playlist id is ambiguous with a device playlist id.
        assertNull(PlaylistCoverStore.normalizedKey("PLabc"))
    }

    @Test
    fun initialTransform_centresTheCoverFit() {
        // 2000x1000 into a 500px frame: scale 0.5, drawn 1000x500, centred.
        val transform = initialCoverTransform(500f, 2000, 1000)
        assertEquals(1f, transform.zoom, 0.001f)
        assertEquals(-250f, transform.offsetX, 0.001f)
        assertEquals(0f, transform.offsetY, 0.001f)
        val rect = coverSourceRect(transform, 500f, 2000, 1000)
        assertEquals(500, rect.left)
        assertEquals(0, rect.top)
        assertEquals(1000, rect.side)
    }

    @Test
    fun transform_panClampsAtTheEdges() {
        val start = initialCoverTransform(500f, 2000, 1000)
        val panned = transformCover(
            current = start,
            framePx = 500f,
            bitmapWidth = 2000,
            bitmapHeight = 1000,
            centroid = Offset(250f, 250f),
            pan = Offset(-10_000f, 10_000f),
            zoomChange = 1f,
        )
        // Drawn width 1000 in a 500 frame: offset holds within [-500, 0].
        assertEquals(-500f, panned.offsetX, 0.001f)
        assertEquals(0f, panned.offsetY, 0.001f)
        val rect = coverSourceRect(panned, 500f, 2000, 1000)
        assertEquals(1000, rect.left)
        assertEquals(1000, rect.side)
    }

    @Test
    fun transform_zoomKeepsTheCentroidPointAndClampsZoom() {
        val start = CoverCropTransform(zoom = 1f, offsetX = -250f, offsetY = 0f)
        val zoomed = transformCover(
            current = start,
            framePx = 500f,
            bitmapWidth = 2000,
            bitmapHeight = 1000,
            centroid = Offset(250f, 250f),
            pan = Offset.Zero,
            zoomChange = 2f,
        )
        assertEquals(2f, zoomed.zoom, 0.001f)
        // The photo point under the centroid (1000, 500) stays under it:
        // scale is now 1.0, so the offset is centroid - point.
        assertEquals(-750f, zoomed.offsetX, 0.001f)
        assertEquals(-250f, zoomed.offsetY, 0.001f)
        val rect = coverSourceRect(zoomed, 500f, 2000, 1000)
        assertEquals(750, rect.left)
        assertEquals(250, rect.top)
        assertEquals(500, rect.side)

        val clamped = transformCover(
            current = zoomed,
            framePx = 500f,
            bitmapWidth = 2000,
            bitmapHeight = 1000,
            centroid = Offset(250f, 250f),
            pan = Offset.Zero,
            zoomChange = 100f,
        )
        assertEquals(4f, clamped.zoom, 0.001f)
        val unzoomed = transformCover(
            current = clamped,
            framePx = 500f,
            bitmapWidth = 2000,
            bitmapHeight = 1000,
            centroid = Offset(250f, 250f),
            pan = Offset.Zero,
            zoomChange = 0.001f,
        )
        assertEquals(1f, unzoomed.zoom, 0.001f)
        assertTrue(unzoomed.offsetX in -500f..0f)
        assertEquals(0f, unzoomed.offsetY, 0.001f)
    }

    @Test
    fun sourceRect_staysInsideAPortraitPhoto() {
        // 1000x2000 into 500: scale 0.5, drawn 500x1000.
        val start = initialCoverTransform(500f, 1000, 2000)
        assertEquals(0f, start.offsetX, 0.001f)
        assertEquals(-250f, start.offsetY, 0.001f)
        val rect = coverSourceRect(start, 500f, 1000, 2000)
        assertEquals(0, rect.left)
        assertEquals(500, rect.top)
        assertEquals(1000, rect.side)
    }
}
