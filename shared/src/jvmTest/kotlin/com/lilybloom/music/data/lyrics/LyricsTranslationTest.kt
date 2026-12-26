package com.lilybloom.music.data.lyrics

import java.io.File
import java.net.URLDecoder
import java.nio.file.Files
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlinx.coroutines.runBlocking
import okhttp3.mockwebserver.Dispatcher
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import okhttp3.mockwebserver.RecordedRequest

class LyricsTranslationTest {
    private lateinit var server: MockWebServer
    private lateinit var cacheDir: File

    /** What the fake endpoint does with one request's form fields. */
    private var handler: (Map<String, String>) -> MockResponse = { params ->
        respond(translatedBody(params.getValue("q"), Separator.StrippedDigits), "zh-CN")
    }

    private enum class Separator { Intact, StrippedDigits, BlankLines, Merged, Original }

    private val chineseLines = listOf(
        LyricLine(0, "我自然爱着你"),
        LyricLine(1_000, "今晚你别哭"),
    )

    private val translations = mapOf(
        "我自然爱着你" to "Aku secara alami mencintaimu",
        "今晚你别哭" to "Jangan menangis malam ini",
        "我会永远爱你" to "Aku akan selalu mencintaimu",
    )

    @BeforeTest
    fun setUp() {
        server = MockWebServer()
        server.dispatcher = object : Dispatcher() {
            override fun dispatch(request: RecordedRequest): MockResponse {
                val form = request.body.readUtf8()
                val params = form.split('&').mapNotNull { pair ->
                    val parts = pair.split('=', limit = 2)
                    if (parts.size == 2) {
                        URLDecoder.decode(parts[0], "UTF-8") to
                            URLDecoder.decode(parts[1], "UTF-8")
                    } else {
                        null
                    }
                }.toMap()
                return handler(params)
            }
        }
        server.start()
        cacheDir = Files.createTempDirectory("lyrics-translation-test").toFile()
        LyricsTranslation.cacheDir = cacheDir
        LyricsTranslation.endpointOverride = server.url("/translate").toString()
        LyricsTranslation.clearMemoryCache()
    }

    @AfterTest
    fun tearDown() {
        LyricsTranslation.endpointOverride = null
        LyricsTranslation.cacheDir = null
        LyricsTranslation.clearMemoryCache()
        server.shutdown()
        cacheDir.deleteRecursively()
    }

    private fun respond(body: String, source: String): MockResponse {
        val escaped = body
            .replace("\\", "\\\\")
            .replace("\"", "\\\"")
            .replace("\n", "\\n")
        return MockResponse()
            .setResponseCode(200)
            .setHeader("Content-Type", "application/json")
            .setBody("""[[["$escaped","",null,null]],null,"$source"]""")
    }

    private fun translatedBody(payload: String, separator: Separator): String {
        val lines = payload.split(Regex("\n\uE000[0-9]{4}\uE001\n"))
        val translated = lines.map { translations[it] ?: it }
        return when (separator) {
            Separator.Intact -> translated.mapIndexed { index, line ->
                if (index == 0) line else "\uE000${index.toString().padStart(4, '0')}\uE001\n$line"
            }.joinToString("\n")
            Separator.StrippedDigits -> translated.mapIndexed { index, line ->
                if (index == 0) line else "${index.toString().padStart(4, '0')}\n$line"
            }.joinToString("\n")
            Separator.BlankLines -> translated.joinToString("\n\n")
            Separator.Merged -> translated.joinToString(" ")
            Separator.Original -> lines.mapIndexed { index, line ->
                if (index == 0) line else "\uE000${index.toString().padStart(4, '0')}\uE001\n$line"
            }.joinToString("\n")
        }
    }

    private fun translate(
        trackId: String,
        target: String = "id",
        lines: List<LyricLine> = chineseLines,
    ): LyricsTranslation.Result = runBlocking {
        LyricsTranslation.translate(trackId, lines, target)
    }

    @Test
    fun chineseTranslatesWhenMarkersAreStrippedToBareNumbers() {
        val result = translate("track-stripped")
        assertTrue(result is LyricsTranslation.Result.Translated, "was $result")
        assertEquals(
            listOf("Aku secara alami mencintaimu", "Jangan menangis malam ini"),
            result.lines.map { it.text },
        )
        assertEquals("zh", result.sourceLanguage)
        assertEquals(1, server.requestCount)
        assertNull(LyricsTranslation.lastUnavailableReason)
    }

    @Test
    fun chineseTranslatesWhenSeparatorsCollapseToBlankLines() {
        handler = { params ->
            respond(translatedBody(params.getValue("q"), Separator.BlankLines), "zh-CN")
        }
        val result = translate("track-blank-lines")
        assertTrue(result is LyricsTranslation.Result.Translated, "was $result")
        assertEquals(
            listOf("Aku secara alami mencintaimu", "Jangan menangis malam ini"),
            result.lines.map { it.text },
        )
        assertEquals(1, server.requestCount)
    }

    @Test
    fun aMalformedBatchSplitsDownToSingleLines() {
        handler = { params ->
            val payload = params.getValue("q")
            if (payload.contains('\uE000')) {
                respond(translatedBody(payload, Separator.Merged), "zh-CN")
            } else {
                respond(translations[payload] ?: payload, "zh-CN")
            }
        }
        val result = translate("track-malformed")
        assertTrue(result is LyricsTranslation.Result.Translated, "was $result")
        assertEquals(
            listOf("Aku secara alami mencintaimu", "Jangan menangis malam ini"),
            result.lines.map { it.text },
        )
        assertTrue(server.requestCount > 1)
    }

    @Test
    fun oneFailingLineKeepsItsOriginalAndIsNotCached() {
        handler = { params ->
            val payload = params.getValue("q")
            if (payload.contains("今晚你别哭")) {
                MockResponse().setResponseCode(500)
            } else {
                respond(translations[payload] ?: payload, "zh-CN")
            }
        }
        val result = translate("track-partial")
        assertTrue(result is LyricsTranslation.Result.Translated, "was $result")
        assertEquals(
            listOf("Aku secara alami mencintaimu", "今晚你别哭"),
            result.lines.map { it.text },
        )
        val requests = server.requestCount
        translate("track-partial")
        assertTrue(server.requestCount > requests, "partial result was cached")
    }

    @Test
    fun unavailableIsReportedWithReasonAndRetriedNextTime() {
        handler = { MockResponse().setResponseCode(500) }
        val result = translate("track-unavailable")
        assertEquals(LyricsTranslation.Result.Unavailable, result)
        assertEquals(
            LyricsTranslation.UnavailableReason.BatchFailed,
            LyricsTranslation.lastUnavailableReason,
        )
        val requests = server.requestCount
        assertTrue(requests > 0)
        translate("track-unavailable")
        assertTrue(server.requestCount > requests, "failure was cached")
    }

    @Test
    fun sameLanguageChineseIsNotTranslated() {
        handler = { params ->
            respond(translatedBody(params.getValue("q"), Separator.Original), "zh-CN")
        }
        val result = translate("track-same", target = "zh-CN")
        assertTrue(result is LyricsTranslation.Result.SameLanguage, "was $result")
        assertNull(LyricsTranslation.lastUnavailableReason)
    }

    @Test
    fun unchangedChineseIsUnavailableAndNotCached() {
        handler = { params ->
            respond(translatedBody(params.getValue("q"), Separator.Original), "zh-CN")
        }
        val result = translate("track-unchanged")
        assertEquals(LyricsTranslation.Result.Unavailable, result)
        assertEquals(
            LyricsTranslation.UnavailableReason.UnchangedText,
            LyricsTranslation.lastUnavailableReason,
        )
        val requests = server.requestCount
        translate("track-unchanged")
        assertTrue(server.requestCount > requests, "unchanged result was cached")
    }

    @Test
    fun aPoisonedCacheEntryIsEvictedAndRetried() {
        val slots = LyricsTranslation.flatten(chineseLines)
        val key = LyricsTranslation.cacheKey("track-poisoned", "id", slots)
        runBlocking {
            LyricsTranslation.writeCache(
                key,
                LyricsTranslation.CachedTranslation(
                    sourceLanguage = "zh-CN",
                    targetLanguage = "id",
                    texts = chineseLines.map { it.text },
                ),
            )
        }
        LyricsTranslation.clearMemoryCache()

        val result = translate("track-poisoned")
        assertTrue(result is LyricsTranslation.Result.Translated, "was $result")
        assertEquals(
            listOf("Aku secara alami mencintaimu", "Jangan menangis malam ini"),
            result.lines.map { it.text },
        )
        assertTrue(server.requestCount > 0, "poisoned cache blocked the retry")

        val requests = server.requestCount
        val cached = translate("track-poisoned")
        assertTrue(cached is LyricsTranslation.Result.Translated, "was $cached")
        assertTrue(cached.fromCache)
        assertEquals(requests, server.requestCount)
    }

    @Test
    fun markerParsingToleratesDamage() {
        // One marker lost: only its slot blanks, alignment is kept.
        assertEquals(
            listOf("satu", "", "tiga"),
            LyricsTranslation.parseMarkedParts("satu\n\uE0000002\uE001\ntiga", 3),
        )
        // Fullwidth digits, markers stripped.
        assertEquals(
            listOf("satu", "dua"),
            LyricsTranslation.parseMarkedParts("satu\n０００１\ndua", 2),
        )
        // Spaced-out digits inside the markers.
        assertEquals(
            listOf("satu", "dua"),
            LyricsTranslation.parseMarkedParts("satu\n\uE000 0 0 0 1 \uE001\ndua", 2),
        )
        // A year in the lyrics is text, not a marker.
        assertEquals(
            listOf("tahun\n2024\nselamanya", "baris kedua"),
            LyricsTranslation.parseMarkedParts(
                "tahun\n2024\nselamanya\n\uE0000001\uE001\nbaris kedua", 2,
            ),
        )
        // A repeated marker cannot be trusted.
        assertNull(
            LyricsTranslation.parseMarkedParts(
                "a\n\uE0000001\uE001\nb\n\uE0000001\uE001\nc", 3,
            ),
        )
    }

    @Test
    fun batchesAreCappedAndScriptHintNamesChinese() {
        val slots = (0 until 100).map {
            LyricsTranslation.TextSlot(it, false, "我自然爱着你", false)
        }
        val batches = LyricsTranslation.batches(slots)
        assertEquals(100, batches.sumOf { it.slots.size })
        assertTrue(batches.all { it.slots.size <= LyricsTranslation.MAX_BATCH_SLOTS })
        assertEquals("zh", LyricsTranslation.scriptLanguageHint(slots))
        assertNull(
            LyricsTranslation.scriptLanguageHint(
                listOf(LyricsTranslation.TextSlot(0, false, "I love you tonight", false)),
            ),
        )
    }
}
