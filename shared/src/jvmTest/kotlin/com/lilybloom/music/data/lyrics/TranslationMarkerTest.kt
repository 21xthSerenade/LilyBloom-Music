package com.lilybloom.music.data.lyrics

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertFalse
import kotlin.test.assertTrue
import kotlin.test.assertNotEquals

class TranslationMarkerTest {
    @Test
    fun aChineseAnswerSplitsBackIntoItsLines() {
        val body = "我会永远爱你\n0001\n今晚你别哭\n0002\n[合唱]"
        assertEquals(listOf("我会永远爱你", "今晚你别哭", "[合唱]"), LyricsTranslation.splitMarked(body))
    }

    @Test
    fun aBlankPartFallsBackToItsOriginalSlot() {
        assertEquals(
            listOf("one", "two", "three"),
            LyricsTranslation.withOriginalFallback(
                listOf("one", "", "  "), listOf("one", "two", "three"),
            ),
        )
        // Only a size mismatch fails the batch.
        assertNull(
            LyricsTranslation.withOriginalFallback(
                listOf("one"), listOf("one", "two"),
            ),
        )
    }

    @Test
    fun otherAnswersStillSplit() {
        val body = "Je t'aimerai toujours\n0001\nNe pleure pas ce soir"
        assertEquals(listOf("Je t'aimerai toujours", "Ne pleure pas ce soir"), LyricsTranslation.splitMarked(body))
    }

    @Test
    fun chineseBatchAnswerKeepsSourceAndTranslatedLines() {
        val slots = listOf(
            LyricsTranslation.TextSlot(0, false, "我自然爱着你", false),
            LyricsTranslation.TextSlot(1, false, "今晚你别哭", false),
        )
        val batch = LyricsTranslation.Batch(slots, LyricsTranslation.payload(slots))
        val answer = LyricsTranslation.parseBatchAnswer(
            """[[["Aku secara alami mencintaimu\n\uE0000001\uE001\nJangan menangis malam ini","",null,null]],null,"zh-CN"]""",
            batch,
        )
        assertEquals("zh-CN", answer?.sourceLanguage)
        assertEquals(
            listOf("Aku secara alami mencintaimu", "Jangan menangis malam ini"),
            answer?.translations,
        )
        assertFalse(LyricsTranslation.sameLanguage("zh-CN", "id"))
        assertTrue(LyricsTranslation.sameLanguage("zh-CN", "zh-TW"))
    }

    @Test
    fun malformedChineseBatchAnswerIsUnavailable() {
        val slots = listOf(LyricsTranslation.TextSlot(0, false, "我自然爱着你", false))
        val batch = LyricsTranslation.Batch(slots, LyricsTranslation.payload(slots))
        assertNull(LyricsTranslation.parseBatchAnswer("not json", batch))
        // A single line cannot misalign; a marker remnant is stripped.
        assertEquals(
            listOf("one two"),
            LyricsTranslation.parseBatchAnswer(
                """[[["one\uE0000001\uE001two","",null,null]],null,"zh-CN"]""",
                batch,
            )?.translations,
        )
    }

    @Test
    fun chineseCacheIdentitySeparatesTrackTargetAndText() {
        val slots = listOf(LyricsTranslation.TextSlot(0, false, "我自然爱着你", false))
        val base = LyricsTranslation.cacheKey("track-a", "id", slots)
        assertNotEquals(base, LyricsTranslation.cacheKey("track-b", "id", slots))
        assertNotEquals(base, LyricsTranslation.cacheKey("track-a", "en", slots))
        assertNotEquals(
            base,
            LyricsTranslation.cacheKey(
                "track-a",
                "id",
                listOf(LyricsTranslation.TextSlot(0, false, "今晚你别哭", false)),
            ),
        )
    }

    @Test
    fun unchangedChineseTranslationIsNotReportedAsSuccess() {
        val slots = listOf(
            LyricsTranslation.TextSlot(0, false, "我自然爱着你", false),
            LyricsTranslation.TextSlot(1, false, "今晚你别哭", false),
        )
        assertTrue(
            LyricsTranslation.isUnchangedTranslation(
                slots,
                listOf("我自然爱着你", "今晚你别哭"),
            ),
        )
        assertFalse(
            LyricsTranslation.isUnchangedTranslation(
                slots,
                listOf("Aku secara alami mencintaimu", "Jangan menangis malam ini"),
            ),
        )
    }
}
