package com.lilybloom.music

import com.lilybloom.music.data.lyrics.EnhancedLrc
import com.lilybloom.music.data.lyrics.LyricAlignment
import com.lilybloom.music.data.lyrics.LyricLine
import com.lilybloom.music.data.lyrics.TtmlLyrics
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** Word timings and voices from TTML and enhanced LRC. */
class WordSyncTest : WordSyncTestBase() {

    @Test
    fun `reads word timings out of apple ttml`() {
        val lines = TtmlLyrics.parse(ttml).sung()
        assertEquals(2, lines.size)
        assertEquals("I been tryna call", lines[0].text)
        assertEquals(27_395L, lines[0].timeMs)
        assertTrue(lines[0].isWordSynced)
        assertEquals(
            listOf("I", "been", "tryna", "call"),
            lines[0].words.map { it.text },
        )
        assertEquals(27_549L, lines[0].words[0].endMs)
        assertEquals(28_960L, lines[0].endMs)
    }

    @Test
    fun `merges adjacent spans with no space between them into one word`() {
        val line = TtmlLyrics.parse(ttml).sung()[1]
        assertEquals("long enough", line.text)
        assertEquals(listOf("long", "enough"), line.words.map { it.text })
        val enough = line.words[1]
        assertEquals(31_839L, enough.startMs)
        assertEquals(32_529L, enough.endMs)
    }

    @Test
    fun `skips translations and hangs background vocals under the lead`() {
        val lines = TtmlLyrics.parse(
            """
            <tt><body><div>
              <p begin="1.0" end="2.0">
                <span begin="1.0" end="2.0">hello</span>
                <span ttm:role="x-bg" begin="1.5" end="2.4"><span begin="1.5" end="2.4">(ooh)</span></span>
                <span ttm:role="x-translation" xml:lang="es">hola</span>
              </p>
            </div></body></tt>
            """.trimIndent(),
        ).sung()
        val line = lines.single()
        assertEquals("hello", line.text)
        assertEquals("(ooh)", line.background?.text)
        assertEquals(1_500L, line.background?.timeMs)
        assertTrue(line.background!!.isWordSynced)
        assertEquals(2_400L, line.endMs)
    }

    /** A backing span written as a single timed leaf, with no syllables in it. */
    @Test
    fun `reads a background vocal that is one timed span`() {
        val line = TtmlLyrics.parse(
            """
            <tt><body><div>
              <p begin="1.0" end="2.0">
                <span begin="1.0" end="2.0">hello</span>
                <span ttm:role="x-bg" begin="1.5" end="2.0">(ooh)</span>
              </p>
            </div></body></tt>
            """.trimIndent(),
        ).sung().single()
        assertEquals("hello", line.text)
        assertEquals("(ooh)", line.background?.text)
    }

    @Test
    fun `falls back to plain text for line-synced ttml`() {
        val lines = TtmlLyrics.parse(
            """<tt><body><div><p begin="00:12.50">just a line</p></div></body></tt>""",
        ).sung()
        assertEquals("just a line", lines.single().text)
        assertEquals(12_500L, lines.single().timeMs)
        assertTrue(lines.single().words.isEmpty())
    }

    /** Two named voices trading lines, as Apple writes a duet. */
    private val duet = """
        <tt xmlns="http://www.w3.org/ns/ttml">
          <head><metadata>
            <ttm:agent type="person" xml:id="v1"/>
            <ttm:agent type="person" xml:id="v2"/>
            <ttm:agent type="group" xml:id="v1000"/>
          </metadata></head>
          <body><div>
            <p begin="1.0" end="2.0" ttm:agent="v1">mine</p>
            <p begin="2.0" end="3.0" ttm:agent="v2">yours</p>
            <p begin="3.0" end="4.0" ttm:agent="v2">still yours</p>
            <p begin="4.0" end="5.0" ttm:agent="v1">mine again</p>
            <p begin="5.0" end="6.0" ttm:agent="v1000">both of us</p>
          </div></body>
        </tt>
    """.trimIndent()

    @Test
    fun `lays a duet out on alternating sides`() {
        val sides = TtmlLyrics.parse(duet).sung().map { it.alignment }
        assertEquals(
            listOf(
                LyricAlignment.Start,
                LyricAlignment.End,
                LyricAlignment.End,
                LyricAlignment.Start,
                LyricAlignment.Start,
            ),
            sides,
        )
    }

    @Test
    fun `a song with one voice is all on one side`() {
        val sides = TtmlLyrics.parse(ttml).sung().map { it.alignment }
        assertEquals(listOf(LyricAlignment.Start, LyricAlignment.Start), sides)
    }

    @Test
    fun `a song that would land entirely on the right is flipped back`() {
        val sides = TtmlLyrics.parse(
            """
            <tt><head><metadata><ttm:agent type="other" xml:id="v2"/></metadata></head>
            <body><div>
              <p begin="1.0" end="2.0" ttm:agent="v2">one</p>
              <p begin="2.0" end="3.0" ttm:agent="v2">two</p>
            </div></body></tt>
            """.trimIndent(),
        ).sung().map { it.alignment }
        assertEquals(listOf(LyricAlignment.Start, LyricAlignment.Start), sides)
    }

    @Test
    fun `parses every ttml clock shape`() {
        assertEquals(27_395L, TtmlLyrics.time("27.395"))
        assertEquals(65_200L, TtmlLyrics.time("1:05.20"))
        assertEquals(3_723_400L, TtmlLyrics.time("1:02:03.4"))
        assertEquals(1_500L, TtmlLyrics.time("1.5s"))
        assertEquals(250L, TtmlLyrics.time("250ms"))
        assertNull(TtmlLyrics.time(""))
        assertNull(TtmlLyrics.time(null))
    }

    @Test
    fun `bad xml yields nothing rather than throwing`() {
        assertEquals(emptyList<LyricLine>(), TtmlLyrics.parse("<tt><body><p begin="))
    }

    @Test
    fun `reads word timings out of enhanced lrc`() {
        val lines = EnhancedLrc.parse(
            """
            [00:27.39]<00:27.39>I <00:27.54>been <00:27.74>tryna <00:28.07>call
            [00:30.18]<00:30.18>on <00:30.39>my <00:30.64>own
            """.trimIndent(),
        ).sung()
        assertEquals(2, lines.size)
        assertEquals("I been tryna call", lines[0].text)
        assertEquals(listOf("I", "been", "tryna", "call"), lines[0].words.map { it.text })
        assertEquals(27_540L, lines[0].words[0].endMs)
        assertEquals(30_180L, lines[0].words.last().endMs)
    }

    @Test
    fun `plain lrc is left for the line-synced parser`() {
        assertEquals(
            emptyList<LyricLine>(),
            EnhancedLrc.parse("[00:12.00] no word stamps here\n[00:15.00] none here either"),
        )
    }

    @Test
    fun `decodes the html entities simpmusic escapes`() {
        val line = EnhancedLrc.parse("[00:01.00]<00:01.00>don&#x27;t <00:01.50>stop").sung().single()
        assertEquals("don't stop", line.text)
    }

    @Test
    fun `does not double-decode an escaped ampersand`() {
        assertEquals("&#x27;", EnhancedLrc.decodeEntities("&amp;#x27;"))
    }
}
