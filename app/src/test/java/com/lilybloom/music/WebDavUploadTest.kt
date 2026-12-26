package com.lilybloom.music

import com.lilybloom.music.data.webdav.update
import coil3.network.NetworkHeaders
import com.lilybloom.music.data.webdav.WebDavAuth
import com.lilybloom.music.data.webdav.WebDavClient
import com.lilybloom.music.data.webdav.WebDavCoilAuth
import com.lilybloom.music.data.webdav.WebDavConfig
import com.lilybloom.music.data.webdav.WebDavRepository
import kotlinx.coroutines.runBlocking
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** WebDAV upload naming and conditional put, split out of WebDavTest. */
class WebDavUploadTest {

    @Test
    fun derivesParentFolder() {
        assertEquals(
            "Album",
            WebDavRepository.parentFolderName("https://cloud.example.com/Music/Artist/Album/song.mp3"),
        )
    }

    @Test
    fun uploadFileName_prefersArtistTitle() {
        assertEquals(
            "Artist - Title.mp3",
            WebDavClient.uploadFileName("Title", "Artist", "mp3"),
        )
    }

    @Test
    fun uploadFileName_dropsUnknownArtistAndSanitizes() {
        assertEquals(
            "Title _ Live.flac",
            WebDavClient.uploadFileName("Title / Live", "Unknown Artist", "FLAC"),
        )
    }

    @Test
    fun uploadFileName_blankFallsBack() {
        assertEquals("track.mp3", WebDavClient.uploadFileName("  ", "", ""))
    }

    @Test
    fun resolveNumberedName_incrementsCaseInsensitively() {
        assertEquals(
            "Title.mp3",
            WebDavClient.resolveNumberedName("Title", "mp3", emptySet()),
        )
        assertEquals(
            "Title (2).mp3",
            WebDavClient.resolveNumberedName(
                "Title", "mp3", setOf("title.MP3", "Title (1).mp3"),
            ),
        )
    }

    @Test
    fun joinUrl_encodesSegments() {
        assertEquals(
            "https://cloud.example.com/Music/Artist%20-%20Title.mp3",
            WebDavClient.joinUrl("https://cloud.example.com/Music/", "Artist - Title.mp3"),
        )
    }

    @Test
    fun `exists maps 200 and 404, put honors If-None-Match`() = runBlocking {
        MockWebServer().use { server ->
            server.start()
            val base = server.url("/Music").toString().trimEnd('/')
            val target = "$base/Artist%20-%20Title.mp3"

            server.enqueue(MockResponse().setResponseCode(404))
            assertEquals(false, WebDavClient.exists(target, "", "").getOrThrow())

            server.enqueue(MockResponse().setResponseCode(201))
            var progress = -1L
            assertEquals(
                WebDavClient.PutResult.Uploaded,
                WebDavClient.putFile(
                    fileUrl = target,
                    stream = "hello".byteInputStream(),
                    contentLength = 5,
                    mimeType = "audio/mpeg",
                    username = "", password = "",
                    overwrite = false,
                    onProgress = { progress = it },
                ).getOrThrow(),
            )
            assertEquals(5L, progress)
            server.takeRequest()
            val put = server.takeRequest()
            assertEquals("PUT", put.method)
            assertEquals("*", put.getHeader("If-None-Match"))

            server.enqueue(MockResponse().setResponseCode(412))
            assertEquals(
                WebDavClient.PutResult.AlreadyExists,
                WebDavClient.putFile(
                    fileUrl = target,
                    stream = "hello".byteInputStream(),
                    contentLength = 5,
                    mimeType = "audio/mpeg",
                    username = "", password = "",
                    overwrite = false,
                ).getOrThrow(),
            )
            server.takeRequest()

            server.enqueue(MockResponse().setResponseCode(204))
            assertEquals(
                WebDavClient.PutResult.Uploaded,
                WebDavClient.putFile(
                    fileUrl = target,
                    stream = "hello".byteInputStream(),
                    contentLength = 5,
                    mimeType = "audio/mpeg",
                    username = "", password = "",
                    overwrite = true,
                ).getOrThrow(),
            )
            assertNull(server.takeRequest().getHeader("If-None-Match"))
        }
    }
}
