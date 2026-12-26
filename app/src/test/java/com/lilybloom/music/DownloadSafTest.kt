package com.lilybloom.music

import com.lilybloom.music.download.DownloadFileIdentity
import com.lilybloom.music.download.DownloadStoreSaf
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** The SD-card folder decisions that used to nest, mislabel and duplicate. */
class DownloadSafTest {

    @Test
    fun `choosing the card root, Music or LilyBloom Music lands in one place`() {
        assertEquals(
            listOf("Music", "LilyBloom Music"),
            DownloadStoreSaf.targetSegments("1234-5678:", "SD card"),
        )
        assertEquals(
            listOf("LilyBloom Music"),
            DownloadStoreSaf.targetSegments("1234-5678:Music", "Music"),
        )
        assertEquals(
            emptyList<String>(),
            DownloadStoreSaf.targetSegments("1234-5678:Music/LilyBloom Music", "LilyBloom Music"),
        )
        assertEquals(
            emptyList<String>(),
            DownloadStoreSaf.targetSegments("1234-5678:music/lilybloom music", "lilybloom music"),
        )
        assertEquals(
            listOf("Music", "LilyBloom Music"),
            DownloadStoreSaf.targetSegments("1234-5678:Downloads", "Downloads"),
        )
    }

    @Test
    fun `an opaque provider folder is judged by its own name`() {
        assertEquals(
            listOf("LilyBloom Music"),
            DownloadStoreSaf.targetSegments("opaque-id", "Music"),
        )
        assertEquals(
            emptyList<String>(),
            DownloadStoreSaf.targetSegments("opaque-id", "LilyBloom Music"),
        )
        assertEquals(
            listOf("Music", "LilyBloom Music"),
            DownloadStoreSaf.targetSegments("opaque-id", "Trips"),
        )
    }

    @Test
    fun `the label names the folder downloads will actually use`() {
        assertEquals(
            "SD card · Music/LilyBloom Music",
            DownloadStoreSaf.destinationLabel("1234-5678:", "SD card"),
        )
        assertEquals(
            "SD card · Music/LilyBloom Music",
            DownloadStoreSaf.destinationLabel("1234-5678:Music", "Music"),
        )
        assertEquals(
            "SD card · Downloads/Music/LilyBloom Music",
            DownloadStoreSaf.destinationLabel("1234-5678:Downloads", "Downloads"),
        )
        assertEquals(
            "Internal storage · Music/LilyBloom Music",
            DownloadStoreSaf.destinationLabel("primary:Music/LilyBloom Music", "LilyBloom Music"),
        )
        assertEquals(
            "Trips/Music/LilyBloom Music",
            DownloadStoreSaf.destinationLabel("opaque-id", "Trips"),
        )
    }

    @Test
    fun `a rename the provider renamed again is still the finished file`() {
        assertTrue(DownloadStoreSaf.acceptRenamed("Artist - Song.m4a", "Artist - Song.m4a"))
        assertTrue(DownloadStoreSaf.acceptRenamed("Artist - Song (1).m4a", "Artist - Song.m4a"))
        assertFalse(DownloadStoreSaf.acceptRenamed(".Artist - Song.m4a.part", "Artist - Song.m4a"))
        assertFalse(DownloadStoreSaf.acceptRenamed(null, "Artist - Song.m4a"))
        assertFalse(DownloadStoreSaf.acceptRenamed("", "Artist - Song.m4a"))
    }

    @Test
    fun `a roots row only matches its own volume`() {
        assertTrue(DownloadStoreSaf.rootMatches("1234-5678:Music", "1234-5678", "1234-5678:"))
        assertTrue(DownloadStoreSaf.rootMatches("1234-5678:Music", null, "1234-5678:"))
        assertFalse(DownloadStoreSaf.rootMatches("1234-5678:Music", "1234", "1234:"))
        assertFalse(DownloadStoreSaf.rootMatches("primary:Music", "1234-5678", "1234-5678:"))
    }

    @Test
    fun `a SAF uri, a MediaStore row and a path name the same file`() {
        val saf = DownloadFileIdentity.keyForUri(
            "content://com.android.externalstorage.documents/tree/1234-5678%3AMusic" +
                "/document/1234-5678%3AMusic%2FLilyBloom%20Music%2FArtist%20-%20Song.m4a",
        )
        val mediaStore = DownloadFileIdentity.keyForMediaStore(
            volumeName = "1234-5678",
            relativePath = "Music/LilyBloom Music/",
            displayName = "Artist - Song.m4a",
        )
        val path = DownloadFileIdentity.keyForPath(
            "/storage/1234-5678/Music/LilyBloom Music/Artist - Song.m4a",
        )
        assertEquals(mediaStore, saf)
        assertEquals(path, saf)
    }

    @Test
    fun `internal storage matches however it is spelled`() {
        val saf = DownloadFileIdentity.keyForUri(
            "content://com.android.externalstorage.documents/document/" +
                "primary%3AMusic%2FLilyBloom%20Music%2FSong.m4a",
        )
        val mediaStore = DownloadFileIdentity.keyForMediaStore(
            volumeName = "external_primary",
            relativePath = "Music/LilyBloom Music/",
            displayName = "Song.m4a",
        )
        val path = DownloadFileIdentity.keyForPath(
            "/storage/emulated/0/Music/LilyBloom Music/Song.m4a",
        )
        assertEquals(mediaStore, saf)
        assertEquals(path, saf)
    }

    @Test
    fun `different files and bare names do not match`() {
        val one = DownloadFileIdentity.keyForMediaStore(
            "1234-5678", "Music/LilyBloom Music/", "Song.m4a",
        )
        val other = DownloadFileIdentity.keyForMediaStore(
            "8765-4321", "Music/LilyBloom Music/", "Song.m4a",
        )
        assertFalse(one == other)
        assertNull(DownloadFileIdentity.keyForMediaStore(null, null, "Song.m4a"))
        assertNull(DownloadFileIdentity.keyForUri("content://media/external/audio/media/42"))
    }

    @Test
    fun `only the downloads folder itself counts as the downloads folder`() {
        assertTrue(DownloadFileIdentity.isDownloadFolder("Music/LilyBloom Music/"))
        assertTrue(DownloadFileIdentity.isDownloadFolder("Downloads/Music/LilyBloom Music/"))
        assertFalse(DownloadFileIdentity.isDownloadFolder("Music/LilyBloom Music Backup/"))
        assertFalse(
            DownloadFileIdentity.isDownloadFolder(
                "Music/LilyBloom Music/Music/LilyBloom Music/",
            ),
        )
        assertFalse(DownloadFileIdentity.isDownloadFolder("Music/"))
        assertFalse(DownloadFileIdentity.isDownloadFolder(null))
    }

    @Test
    fun `volumes are read from document ids and paths`() {
        assertEquals("1234-5678", DownloadFileIdentity.volumeOfDocumentId("1234-5678:Music"))
        assertEquals("primary", DownloadFileIdentity.volumeOfDocumentId("primary:Music"))
        assertNull(DownloadFileIdentity.volumeOfDocumentId("opaque-id"))
        assertEquals("1234-5678", DownloadFileIdentity.volumeOfPath("/storage/1234-5678/Music"))
        assertEquals("primary", DownloadFileIdentity.volumeOfPath("/storage/emulated/0/Music"))
        assertNull(DownloadFileIdentity.volumeOfPath("/data/user/0/files"))
    }
}
