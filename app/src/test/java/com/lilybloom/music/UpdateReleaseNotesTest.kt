package com.lilybloom.music

import com.lilybloom.music.data.UpdateReleaseNotes
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class UpdateReleaseNotesTest {

    private val assetJson = """
        {
          "version": 1,
          "notes": {
            "en": "- English notes",
            "id": "- Catatan Indonesia",
            "ja": "- 日本語のメモ",
            "zh-CN": "- 简体中文",
            "zh-TW": "- 繁體中文（台灣）",
            "zh-HK": "- 繁體中文（香港）",
            "pt": "- Notas em português"
          }
        }
    """.trimIndent()

    private val notes = UpdateReleaseNotes.parseAsset(assetJson)

    @Test
    fun `app language wins over system language`() {
        assertEquals(
            "- 日本語のメモ",
            UpdateReleaseNotes.select(notes, appTag = "ja", systemTags = listOf("id-ID", "en-US")),
        )
    }

    @Test
    fun `system language is used when the app follows the system`() {
        assertEquals(
            "- Catatan Indonesia",
            UpdateReleaseNotes.select(notes, appTag = "system", systemTags = listOf("id-ID")),
        )
        assertEquals(
            "- Catatan Indonesia",
            UpdateReleaseNotes.select(notes, appTag = null, systemTags = listOf("in_ID")),
        )
    }

    @Test
    fun `legacy Indonesian code resolves to id`() {
        assertEquals("id", UpdateReleaseNotes.normalizeTag("in"))
        assertEquals("id", UpdateReleaseNotes.normalizeTag("in-ID"))
        assertEquals(
            "- Catatan Indonesia",
            UpdateReleaseNotes.select(notes, appTag = "in", systemTags = listOf("en")),
        )
    }

    @Test
    fun `regional variants collapse to their language`() {
        assertEquals(
            "- Notas em português",
            UpdateReleaseNotes.select(notes, appTag = null, systemTags = listOf("pt-BR")),
        )
        assertEquals(
            "- English notes",
            UpdateReleaseNotes.select(notes, appTag = null, systemTags = listOf("en-GB")),
        )
    }

    @Test
    fun `Chinese variants stay distinct`() {
        assertEquals("zh-HK", UpdateReleaseNotes.normalizeTag("zh-Hant-HK"))
        assertEquals("zh-HK", UpdateReleaseNotes.normalizeTag("zh-MO"))
        assertEquals("zh-TW", UpdateReleaseNotes.normalizeTag("zh-Hant"))
        assertEquals("zh-TW", UpdateReleaseNotes.normalizeTag("zh-TW"))
        assertEquals("zh-CN", UpdateReleaseNotes.normalizeTag("zh-Hans"))
        assertEquals("zh-CN", UpdateReleaseNotes.normalizeTag("zh"))
        assertEquals(
            "- 繁體中文（香港）",
            UpdateReleaseNotes.select(notes, appTag = null, systemTags = listOf("zh-Hant-HK")),
        )
        assertEquals(
            "- 繁體中文（台灣）",
            UpdateReleaseNotes.select(notes, appTag = "zh-Hant", systemTags = listOf("zh-CN")),
        )
        assertEquals(
            "- 简体中文",
            UpdateReleaseNotes.select(notes, appTag = null, systemTags = listOf("zh-SG")),
        )
    }

    @Test
    fun `unsupported languages fall back to English`() {
        assertEquals(
            "- English notes",
            UpdateReleaseNotes.select(notes, appTag = "nb", systemTags = listOf("fi-FI", "sv-SE")),
        )
        assertEquals(
            "- English notes",
            UpdateReleaseNotes.select(notes, appTag = null, systemTags = emptyList()),
        )
        assertNull(UpdateReleaseNotes.normalizeTag("he"))
        assertNull(UpdateReleaseNotes.normalizeTag("iw-IL"))
        assertNull(UpdateReleaseNotes.normalizeTag(""))
        assertNull(UpdateReleaseNotes.normalizeTag(null))
    }

    @Test
    fun `second system language is tried before English`() {
        assertEquals(
            "- 日本語のメモ",
            UpdateReleaseNotes.select(notes, appTag = null, systemTags = listOf("fi-FI", "ja-JP")),
        )
    }

    @Test
    fun `bare locale map and object or array values parse`() {
        val parsed = UpdateReleaseNotes.parseAsset(
            """
            {
              "en": {"notes": "- Object form"},
              "id": ["Baris satu", "- Baris dua"],
              "ja": {"markdown": "- Markdown form"}
            }
            """.trimIndent(),
        )
        assertEquals("- Object form", parsed["en"])
        assertEquals("- Baris satu\n- Baris dua", parsed["id"])
        assertEquals("- Markdown form", parsed["ja"])
    }

    @Test
    fun `malformed or blank assets yield no notes`() {
        assertTrue(UpdateReleaseNotes.parseAsset(null).isEmpty())
        assertTrue(UpdateReleaseNotes.parseAsset("").isEmpty())
        assertTrue(UpdateReleaseNotes.parseAsset("not json").isEmpty())
        assertTrue(UpdateReleaseNotes.parseAsset("""{"notes":{"en":"  "}}""").isEmpty())
        assertTrue(UpdateReleaseNotes.parseAsset("""{"notes":{"en":42}}""").isEmpty())
    }

    @Test
    fun `marker sections in the release body parse per locale`() {
        val body = """
            ## What's new
            <!-- lilybloom-notes:en -->
            - English notes
            <!-- /lilybloom-notes -->
            <!-- lilybloom-notes:id -->
            - Catatan Indonesia
            <!-- /lilybloom-notes -->
        """.trimIndent()
        val sections = UpdateReleaseNotes.parseBodySections(body)
        assertEquals("- English notes", sections["en"])
        assertEquals("- Catatan Indonesia", sections["id"])
        assertEquals(
            "- Catatan Indonesia",
            UpdateReleaseNotes.select(sections, appTag = "id", systemTags = listOf("en")),
        )
    }

    @Test
    fun `tagged headings in the release body parse per locale`() {
        val body = """
            ## [en]
            - English notes
            ## [zh-TW]
            - 繁體中文（台灣）
        """.trimIndent()
        val sections = UpdateReleaseNotes.parseBodySections(body)
        assertEquals("- English notes", sections["en"])
        assertEquals("- 繁體中文（台灣）", sections["zh-TW"])
    }

    @Test
    fun `plain release body has no language sections`() {
        assertTrue(UpdateReleaseNotes.parseBodySections("- Just English notes").isEmpty())
        assertTrue(UpdateReleaseNotes.parseBodySections(null).isEmpty())
        assertTrue(UpdateReleaseNotes.parseBodySections("## What's new\n- Faster").isEmpty())
    }

    @Test
    fun `notes asset is found by exact name and bounded size`() {
        val release = Json.parseToJsonElement(
            """
            {"assets":[
              {"name":"LilyBloom-Music-v3.0.0.apk","browser_download_url":"https://x/apk","state":"uploaded","size":100},
              {"name":"LilyBloom-Music-update-notes.json","browser_download_url":"https://x/notes","state":"uploaded","size":2048,"digest":"sha256:abc","updated_at":"2026-12-30T00:00:00Z"}
            ]}
            """.trimIndent(),
        ).jsonObject
        val asset = UpdateReleaseNotes.findAsset(release)
        assertEquals("https://x/notes", asset?.url)
        assertTrue(asset?.cacheKey?.contains("sha256:abc") == true)

        val oversized = Json.parseToJsonElement(
            """
            {"assets":[
              {"name":"LilyBloom-Music-update-notes.json","browser_download_url":"https://x/notes","state":"uploaded","size":${UpdateReleaseNotes.MAX_ASSET_BYTES + 1}}
            ]}
            """.trimIndent(),
        ).jsonObject
        assertNull(UpdateReleaseNotes.findAsset(oversized))
        assertNull(UpdateReleaseNotes.findAsset(Json.parseToJsonElement("""{"assets":[]}""").jsonObject))
    }
}
