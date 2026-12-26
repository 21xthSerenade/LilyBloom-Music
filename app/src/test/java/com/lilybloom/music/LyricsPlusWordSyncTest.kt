package com.lilybloom.music

import com.lilybloom.music.data.lyrics.LyricAlignment
import com.lilybloom.music.data.lyrics.LyricLine
import com.lilybloom.music.data.lyrics.LyricsPlus
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import com.lilybloom.music.data.lyrics.TtmlLyrics
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** LyricsPlus voices, syllable merging, and line-synced break synthesis. */
class LyricsPlusWordSyncTest : WordSyncTestBase() {

    private fun singer(id: String) = buildJsonObject { put("singer", JsonPrimitive(id)) }

    /** The same duet the TTML tests cover, as LyricsPlus states it. */
    @Test
    fun `lays out a lyricsplus duet from the voices it names`() {
        val sides = LyricsPlus.parse(
            LyricsPlus.Response(
                metadata = LyricsPlus.Metadata(
                    agents = mapOf(
                        "v1" to LyricsPlus.Agent(type = "person"),
                        "v2" to LyricsPlus.Agent(type = "person"),
                        "v1000" to LyricsPlus.Agent(type = "group"),
                    ),
                ),
                lyrics = listOf(
                    LyricsPlus.Line(time = 1_000, duration = 1_000, text = "mine", element = singer("v1")),
                    LyricsPlus.Line(time = 2_000, duration = 1_000, text = "yours", element = singer("v2")),
                    LyricsPlus.Line(time = 3_000, duration = 1_000, text = "still yours", element = singer("v2")),
                    LyricsPlus.Line(time = 4_000, duration = 1_000, text = "mine again", element = singer("v1")),
                    LyricsPlus.Line(time = 5_000, duration = 1_000, text = "both", element = singer("v1000")),
                ),
            ),
        ).filterNot { it.isGap }.map { it.alignment }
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
    fun `a voice named by alias is matched to its declaration`() {
        val sides = LyricsPlus.parse(
            LyricsPlus.Response(
                metadata = LyricsPlus.Metadata(
                    agents = mapOf("agent1" to LyricsPlus.Agent(type = "group", alias = "v1")),
                ),
                lyrics = listOf(
                    LyricsPlus.Line(time = 1_000, duration = 500, text = "everyone", element = singer("v1")),
                ),
            ),
        ).filterNot { it.isGap }.map { it.alignment }
        assertEquals(listOf(LyricAlignment.Start), sides)
    }

    @Test
    fun `the older tag list still marks the answering side`() {
        val sides = LyricsPlus.parse(
            LyricsPlus.Response(
                lyrics = listOf(
                    LyricsPlus.Line(time = 1_000, duration = 500, text = "mine"),
                    LyricsPlus.Line(
                        time = 2_000,
                        duration = 500,
                        text = "yours",
                        element = buildJsonArray { add(JsonPrimitive("opposite")) },
                    ),
                ),
            ),
        ).filterNot { it.isGap }.map { it.alignment }
        assertEquals(listOf(LyricAlignment.Start, LyricAlignment.End), sides)
    }

    @Test
    fun `a payload that says nothing about voices stays on one side`() {
        val sides = LyricsPlus.parse(
            LyricsPlus.Response(
                lyrics = listOf(
                    LyricsPlus.Line(time = 1_000, duration = 500, text = "one"),
                    LyricsPlus.Line(time = 2_000, duration = 500, text = "two"),
                ),
            ),
        ).filterNot { it.isGap }.map { it.alignment }
        assertEquals(listOf(LyricAlignment.Start, LyricAlignment.Start), sides)
    }

    @Test
    fun `merges lyricsplus syllables on their trailing space`() {
        val lines = LyricsPlus.parse(
            LyricsPlus.Response(
                type = "Word",
                lyrics = listOf(
                    LyricsPlus.Line(
                        time = 30_189,
                        duration = 2_340,
                        text = "long enough",
                        syllabus = listOf(
                            LyricsPlus.Syllable(time = 30_189, duration = 341, text = "long "),
                            LyricsPlus.Syllable(time = 31_839, duration = 157, text = "e"),
                            LyricsPlus.Syllable(time = 31_996, duration = 533, text = "nough"),
                        ),
                    ),
                ),
            ),
        ).sung()
        val line = lines.single()
        assertEquals("long enough", line.text)
        assertEquals(listOf("long", "enough"), line.words.map { it.text })
        assertEquals(30_189L, line.words[0].startMs)
        assertEquals(32_529L, line.words[1].endMs)
    }

    private fun lineSynced(vararg rows: Triple<Long, Long?, String>) = LyricsPlus.parse(
        LyricsPlus.Response(
            type = "Line",
            lyrics = rows.map { (time, duration, text) ->
                LyricsPlus.Line(time = time, duration = duration, text = text, syllabus = emptyList())
            },
        ),
    )

    /** "Qayde Se", as LyricsPlus actually serves it: `type: Line`, empty syllabus. */
    @Test
    fun `a slowly sung line-synced song gets no break between its lines`() {
        val lines = lineSynced(
            Triple(19_740L, 10_020L, "दिल जला के मुस्कुराने की जो आदत हुई है मुझे"),
            Triple(29_760L, 9_910L, "लग रहा है, क़ायदे से अब मोहब्बत हुई है मुझे"),
            Triple(39_670L, 10_000L, "मेरी तुम्हीं से है जवाब-दारी"),
        )
        assertEquals(1, lines.count { it.isGap })
        assertTrue(lines.first().isGap)
        assertEquals(3, lines.sung().size)
    }

    /** The bug this guards: a break stamped at the same millisecond as a line shadows it. */
    @Test
    fun `no break ever shares a stamp with the line it follows`() {
        val lines = lineSynced(
            Triple(19_740L, 10_020L, "one"),
            Triple(29_760L, 9_910L, "two"),
            Triple(39_670L, 10_000L, "three"),
        )
        val sungStamps = lines.sung().map { it.timeMs }.toSet()
        val clashes = lines.filter { it.isGap && it.timeMs in sungStamps }
        assertEquals(emptyList<LyricLine>(), clashes)
    }

    /** With no duration to go on, the distance to the next stamp proves nothing. */
    @Test
    fun `a line-synced source with no durations gets no synthesised breaks`() {
        val lines = lineSynced(
            Triple(1_000L, null, "one"),
            Triple(20_000L, null, "two"),
        )
        assertEquals(0, lines.count { it.isGap })
    }

    /** A stated end well short of the next line is a real break, and is drawn. */
    @Test
    fun `a stated line end short of the next stamp is marked as a break`() {
        val lines = lineSynced(
            Triple(1_000L, 2_000L, "before the solo"),
            Triple(30_000L, 2_000L, "after the solo"),
        )
        val gap = lines.single { it.isGap && it.timeMs > 0 }
        assertEquals(3_000L, gap.timeMs)
    }

    /** Same for line-synced TTML, where the end lives on the `<p>`. */
    @Test
    fun `line-synced ttml takes its break from the paragraph end`() {
        val lines = TtmlLyrics.parse(
            """
            <tt><body><div>
              <p begin="1.0" end="3.0">before the solo</p>
              <p begin="30.0" end="32.0">after the solo</p>
            </div></body></tt>
            """.trimIndent(),
        )
        assertEquals(2, lines.sung().size)
        assertEquals(3_000L, lines.single { it.isGap && it.timeMs > 0 }.timeMs)
    }
}
