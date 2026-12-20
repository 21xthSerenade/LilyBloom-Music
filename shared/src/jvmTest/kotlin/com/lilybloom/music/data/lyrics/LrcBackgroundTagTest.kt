package com.lilybloom.music.data.lyrics

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

/**
 * The `[bg:]` tag: the answering vocal written on a row of its own. It has
 * to land as [LyricLine.background] under the lead it answers — the small
 * dimmed line the player already draws — keeping its own stamp, never as
 * lead text and never as a row the cursor moves on to.
 */
class LrcBackgroundTagTest {

    private fun sung(lrc: String) = LrcLib.parseLrc(lrc).filterNot { it.isGap }

    @Test
    fun aTaggedLineFoldsUnderTheLeadItAnswers() {
        val lines = sung(
            """
            [00:10.00]Lead words here
            [00:11.50][bg:]echoed words
            [00:14.00]Next lead
            """.trimIndent(),
        )
        assertEquals(listOf("Lead words here", "Next lead"), lines.map { it.text })
        val answering = lines[0].background!!
        assertEquals("echoed words", answering.text)
        // Its own stamp, so it opens on its own clock under the lead.
        assertEquals(11_500L, answering.timeMs)
        assertNull(lines[1].background)
    }

    @Test
    fun theWordsMayRideInsideTheTag() {
        val lines = sung(
            """
            [00:10.00]Lead words
            [00:11.00][bg: echoed words]
            """.trimIndent(),
        )
        assertEquals("echoed words", lines.single().background?.text)
    }

    @Test
    fun theTagMaySitBeforeTheStamp() {
        val lines = sung(
            """
            [00:10.00]Lead words
            [bg:][00:11.00]echoed words
            """.trimIndent(),
        )
        assertEquals("echoed words", lines.single().background?.text)
        assertEquals(11_000L, lines.single().background?.timeMs)
    }

    @Test
    fun aTagMidLineIsLyricTextNotATag() {
        val lines = sung("[00:10.00]sing it [bg: softly] now")
        assertEquals("sing it [bg: softly] now", lines.single().text)
        assertNull(lines.single().background)
    }

    @Test
    fun wordStampsOnTheAnsweringLineSurvive() {
        val lines = sung(
            """
            [00:10.00]<00:10.00>Lead <00:10.50>words
            [00:11.00][bg:]<00:11.00>echoed <00:11.60>words <00:12.20>
            """.trimIndent(),
        )
        val answering = lines.single().background!!
        assertEquals("echoed words", answering.text)
        assertEquals(listOf("echoed", "words"), answering.words.map { it.text })
        assertTrue(answering.isWordSynced)
        assertEquals(12_200L, answering.endMs)
    }

    @Test
    fun twoTaggedRowsAnsweringOneLeadMerge() {
        val lines = sung(
            """
            [00:10.00]Lead words
            [00:11.00][bg:]first echo
            [00:12.00][bg:]second echo
            """.trimIndent(),
        )
        assertEquals("first echo second echo", lines.single().background?.text)
        assertEquals(11_000L, lines.single().background?.timeMs)
    }

    @Test
    fun aTaggedLineWithNoLeadBeforeItStandsOnItsOwn() {
        val lines = sung(
            """
            [00:05.00][bg:]opening echo
            [00:10.00]Lead words
            """.trimIndent(),
        )
        assertEquals(listOf("opening echo", "Lead words"), lines.map { it.text })
        assertNull(lines[0].background)
    }

    @Test
    fun aRepeatedChorusAnswersAtEveryStamp() {
        val lines = sung(
            """
            [00:10.00][00:30.00]Chorus lead
            [00:11.00][00:31.00][bg:]chorus echo
            """.trimIndent(),
        )
        assertEquals(2, lines.size)
        assertEquals(listOf("chorus echo", "chorus echo"), lines.map { it.background?.text })
        assertEquals(listOf(11_000L, 31_000L), lines.map { it.background?.timeMs })
    }

    @Test
    fun anEnhancedFileFoldsTheSameWay() {
        val lines = EnhancedLrc.parse(
            """
            [00:10.00]<00:10.00>Lead <00:10.50>words
            [00:11.00][bg:]<00:11.00>echoed <00:11.60>words
            [00:14.00]<00:14.00>Next <00:14.50>lead
            """.trimIndent(),
        ).filterNot { it.isGap }
        assertEquals(listOf("Lead words", "Next lead"), lines.map { it.text })
        assertEquals("echoed words", lines[0].background?.text)
        assertTrue(lines[0].background!!.isWordSynced)
    }

    @Test
    fun theEnhancedWriterRoundTripsTheTag() {
        val lines = listOf(
            LyricLine(
                timeMs = 10_000L,
                text = "Lead words",
                words = listOf(
                    LyricWord(10_000L, 10_500L, "Lead"),
                    LyricWord(10_500L, 11_000L, "words"),
                ),
                background = LyricLine(
                    timeMs = 11_500L,
                    text = "echoed words",
                    words = listOf(
                        LyricWord(11_500L, 12_000L, "echoed"),
                        LyricWord(12_000L, 12_600L, "words"),
                    ),
                ),
            ),
        )
        val written = lines.toEnhancedLrc()
        assertTrue("[bg:]" in written, written)
        val reparsed = sung(written)
        assertEquals("Lead words", reparsed.single().text)
        assertEquals("echoed words", reparsed.single().background?.text)
        assertEquals(11_500L, reparsed.single().background?.timeMs)
    }

    @Test
    fun aLineSyncedAnswerStillEarnsTheEnhancedField() {
        val lines = listOf(
            LyricLine(
                timeMs = 10_000L,
                text = "Lead words",
                background = LyricLine(timeMs = 11_500L, text = "echoed words"),
            ),
        )
        val reparsed = sung(lines.toEnhancedLrc())
        assertEquals("Lead words", reparsed.single().text)
        assertEquals("echoed words", reparsed.single().background?.text)
    }
}
