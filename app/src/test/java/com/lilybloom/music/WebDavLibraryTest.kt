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

/** WebDAV library listing and sibling artwork, split out of WebDavTest. */
class WebDavLibraryTest {

    @Test
    fun detectsImageFiles() {
        assertTrue(WebDavClient.isImageFile("cover.jpg"))
        assertTrue(WebDavClient.isImageFile("Folder.PNG"))
        assertTrue(WebDavClient.isImageFile("art.webp"))
        assertFalse(WebDavClient.isImageFile("song.mp3"))
        assertFalse(WebDavClient.isImageFile("notes.txt"))
    }

    @Test
    fun artworkFor_prefersConventionalCovers() {
        fun img(name: String) = WebDavClient.Entry(
            url = "https://cloud.example.com/Music/Album/$name",
            displayName = name,
            isCollection = false,
            contentType = "image/jpeg",
        )
        val siblings = listOf(img("IMG_1234.jpg"), img("cover.jpg"), img("back.jpg"))
        assertEquals(
            "https://cloud.example.com/Music/Album/cover.jpg",
            WebDavRepository.artworkFor("https://cloud.example.com/Music/Album/song.mp3", siblings),
        )
    }

    @Test
    fun artworkFor_fallsBackToFirstAlphabetical() {
        fun img(name: String) = WebDavClient.Entry(
            url = "https://cloud.example.com/Music/Album/$name",
            displayName = name,
            isCollection = false,
            contentType = "image/jpeg",
        )
        assertEquals(
            "https://cloud.example.com/Music/Album/a.jpg",
            WebDavRepository.artworkFor(
                "https://cloud.example.com/Music/Album/song.mp3",
                listOf(img("z.jpg"), img("a.jpg")),
            ),
        )
        assertNull(
            WebDavRepository.artworkFor("https://cloud.example.com/Music/Album/song.mp3", emptyList()),
        )
    }

    @Test
    fun `listLibrary collects audio and sibling images`() = runBlocking {
        MockWebServer().use { server ->
            server.start()
            val rootXml = multistatus(
                collection("Music"),
                file("song.mp3", "audio/mpeg"),
                file("cover.jpg", "image/jpeg"),
                collection("Music/Live"),
            )
            val liveXml = multistatus(file("Music/Live/take.flac", "audio/flac"))
            server.dispatcher = object : okhttp3.mockwebserver.Dispatcher() {
                override fun dispatch(request: okhttp3.mockwebserver.RecordedRequest) =
                    MockResponse().setResponseCode(207).setBody(
                        if (request.path?.contains("Live") == true) liveXml else rootXml,
                    )
            }
            val listing = WebDavClient.listLibrary(server.url("/Music").toString(), "", "").getOrThrow()
            assertEquals(2, listing.audio.size)
            assertEquals(1, listing.images.size)
            assertEquals("cover.jpg", listing.images.single().displayName)
        }
    }

    private fun multistatus(vararg rows: String): String = """<?xml version="1.0" encoding="utf-8"?>
<d:multistatus xmlns:d="DAV:">
${rows.joinToString("\n")}
</d:multistatus>
""".trimIndent()

    private fun collection(href: String): String = """
  <d:response>
    <d:href>/$href/</d:href>
    <d:propstat><d:prop>
      <d:displayname>${href.substringAfterLast('/')}</d:displayname>
      <d:resourcetype><d:collection/></d:resourcetype>
    </d:prop></d:propstat>
  </d:response>""".trimIndent()

    private fun file(href: String, mime: String): String = """
  <d:response>
    <d:href>/$href</d:href>
    <d:propstat><d:prop>
      <d:displayname>${href.substringAfterLast('/')}</d:displayname>
      <d:resourcetype/>
      <d:getcontenttype>$mime</d:getcontenttype>
    </d:prop></d:propstat>
  </d:response>""".trimIndent()

    @Test
    fun `ensureCollection tolerates an existing folder`() = runBlocking {
        MockWebServer().use { server ->
            server.start()
            val dir = server.url("/Music").toString()
            server.enqueue(MockResponse().setResponseCode(405))
            WebDavClient.ensureCollection(dir, "", "").getOrThrow()
            assertEquals("MKCOL", server.takeRequest().method)
        }
    }
}
