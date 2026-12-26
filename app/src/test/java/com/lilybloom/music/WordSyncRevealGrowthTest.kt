package com.lilybloom.music

import com.lilybloom.music.data.lyrics.CharGrowth
import com.lilybloom.music.data.lyrics.GrowingWord
import com.lilybloom.music.data.lyrics.LyricLine
import com.lilybloom.music.data.lyrics.LyricSyllable
import com.lilybloom.music.data.lyrics.LyricWord
import com.lilybloom.music.data.lyrics.LyricsPlus
import com.lilybloom.music.data.lyrics.TtmlLyrics
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** Word reveal, held-note letter growth, and per-syllable sweep. */
class WordSyncRevealGrowthTest : WordSyncTestBase() {

    private val line = LyricLine(
        timeMs = 1_000,
        text = "one two",
        words = listOf(
            LyricWord(1_000, 1_500, "one"),
            LyricWord(2_000, 2_400, "two"),
        ),
    )

    @Test
    fun `reveal runs across a word over that word's own span`() {
        assertEquals(0f, line.revealedChars(500), 0.01f)
        assertEquals(0f, line.revealedChars(1_000), 0.01f)
        assertEquals(1.5f, line.revealedChars(1_250), 0.01f)
        assertEquals(3f, line.revealedChars(1_500), 0.01f)
    }

    @Test
    fun `the pause between words fills the space between them`() {
        assertEquals(3.5f, line.revealedChars(1_750), 0.01f)
        assertEquals(4f, line.revealedChars(2_000), 0.01f)
    }

    @Test
    fun `reveal covers the whole line once the last word is done`() {
        assertEquals(7f, line.revealedChars(2_400), 0.01f)
        assertEquals(7f, line.revealedChars(99_000), 0.01f)
    }

    @Test
    fun `a repeated word lines up with its own occurrence`() {
        val repeated = LyricLine(
            timeMs = 0,
            text = "go go go",
            words = listOf(
                LyricWord(0, 100, "go"),
                LyricWord(1_000, 1_100, "go"),
                LyricWord(2_000, 2_100, "go"),
            ),
        )
        assertEquals(6f, repeated.revealedChars(2_000), 0.01f)
    }

    private fun held(text: String, heldMs: Long) = LyricLine(
        timeMs = 0,
        text = text,
        words = listOf(LyricWord(0, heldMs, text)),
    )

    private fun GrowingWord.at(charIndex: Int, positionMs: Long) =
        CharGrowth().also { sampleInto(charIndex, positionMs, it) }

    @Test
    fun `a note carried earns the letter-by-letter treatment and patter does not`() {
        assertEquals(1, held("hold", 1_500).growingWords.size)
        assertTrue(held("hold", 300).growingWords.isEmpty())
    }

    @Test
    fun `how long a word must be held depends on how long it is`() {
        assertTrue(held("ah", 1_500).growingWords.isNotEmpty())
        assertTrue(held("holding", 900).growingWords.isEmpty())
        assertTrue(held("holding", 1_500).growingWords.isNotEmpty())
        assertTrue(held("standing", 4_000).growingWords.isEmpty())
    }

    @Test
    fun `words that do not come apart into letters are left alone`() {
        assertTrue(held("一二三", 2_000).growingWords.isEmpty())
        assertTrue(held("re-do", 2_000).growingWords.isEmpty())
    }

    @Test
    fun `the swell travels along the word rather than pulsing at once`() {
        val word = held("golden", 2_000).growingWords.single()
        assertTrue(word.at(0, 500).scale > word.at(5, 500).scale)
        assertEquals(1f, word.at(5, 500).scale, 0.001f)
        assertTrue(word.at(5, 2_600).scale > word.at(0, 2_600).scale)
    }

    @Test
    fun `every letter comes to rest at the lift an ordinary sung word carries`() {
        val word = held("golden", 2_000).growingWords.single()
        val settled = word.at(0, word.restsAtMs)
        assertEquals(1f, settled.scale, 0.001f)
        assertEquals(0f, settled.shift, 0.001f)
        assertEquals(1f, settled.rise, 0.001f)
        assertEquals(0f, settled.bloom, 0.001f)
    }

    @Test
    fun `the bloom peaks partway up and is gone before the letter settles`() {
        val word = held("golden", 2_000).growingWords.single()
        assertEquals(0f, word.at(0, 0).bloom, 0.001f)
        assertTrue(word.at(0, 800).bloom > 0.3f)
        assertEquals(0f, word.at(0, 2_400).bloom, 0.001f)
    }

    @Test
    fun `letters lean away from the middle of the word as it swells`() {
        val word = held("golden", 2_000).growingWords.single()
        assertTrue(word.at(0, 800).shift < 0f)
        assertTrue(word.at(5, 2_300).shift > 0f)
    }

    @Test
    fun `a line of ordinary syllables has nothing to animate`() {
        val patter = LyricLine(
            timeMs = 0,
            text = "one two three",
            words = listOf(
                LyricWord(0, 200, "one"),
                LyricWord(200, 400, "two"),
                LyricWord(400, 700, "three"),
            ),
        )
        assertTrue(patter.growingWords.isEmpty())
        assertFalse(patter.isGrowing(300))
    }

    @Test
    fun `a line with no word timings has nothing to animate`() {
        assertTrue(LyricLine(0, "no timings here").growingWords.isEmpty())
        assertFalse(LyricLine(0, "no timings here").isGrowing(500))
    }

    @Test
    fun `a line with no word timings reveals whole`() {
        val plain = LyricLine(1_000, "no timings here")
        assertEquals(0f, plain.revealedChars(999), 0.01f)
        assertEquals(15f, plain.revealedChars(1_000), 0.01f)
    }

    @Test
    fun `ttml keeps each syllable's own timing on the word`() {
        val enough = TtmlLyrics.parse(ttml).sung()[1].words[1]
        assertEquals(
            listOf(LyricSyllable(31_839, 31_996, 0, 1), LyricSyllable(31_996, 32_529, 1, 6)),
            enough.syllables,
        )
        assertTrue(TtmlLyrics.parse(ttml).sung()[1].words[0].syllables.isEmpty())
    }

    @Test
    fun `the sweep follows syllables rather than spreading over the word`() {
        val line = TtmlLyrics.parse(ttml).sung()[1]
        assertEquals(5.5f, line.revealedChars(31_917), 0.05f)
        assertEquals(8.5f, line.revealedChars(32_262), 0.05f)
        assertEquals(listOf(0..3, 5..5, 6..10), line.sweepSpans)
    }

    @Test
    fun `lyricsplus keeps each syllable's own timing on the word`() {
        val line = LyricsPlus.parse(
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
        ).sung().single()
        assertTrue(line.words[0].syllables.isEmpty())
        assertEquals(
            listOf(LyricSyllable(31_839, 31_996, 0, 1), LyricSyllable(31_996, 32_529, 1, 6)),
            line.words[1].syllables,
        )
    }

    @Test
    fun `a pause between two syllables rests on the boundary`() {
        val word = LyricWord(
            1_000, 2_000, "hello",
            listOf(LyricSyllable(1_000, 1_200, 0, 3), LyricSyllable(1_600, 2_000, 3, 5)),
        )
        assertEquals(3f, word.charsSungAt(1_400), 0.01f)
        assertEquals(4f, word.charsSungAt(1_800), 0.01f)
    }

    @Test
    fun `stripping brackets moves the syllables with the letters`() {
        val word = LyricWord(
            0, 600, "(enough)",
            listOf(LyricSyllable(0, 100, 0, 2), LyricSyllable(100, 600, 2, 8)),
        )
        val stripped = word.withoutChars { it == '(' || it == ')' }!!
        assertEquals("enough", stripped.text)
        assertEquals(listOf(LyricSyllable(0, 100, 0, 1), LyricSyllable(100, 600, 1, 6)), stripped.syllables)
        assertNull(LyricWord(0, 1, "()").withoutChars { it == '(' || it == ')' })
    }

    @Test
    fun `a quick word barely lifts and a held one goes all the way up`() {
        val line = LyricLine(
            timeMs = 1_000,
            text = "a hold",
            words = listOf(LyricWord(1_000, 1_100, "a"), LyricWord(2_000, 3_200, "hold")),
        )
        val quickPeak = (1_000L..2_000L step 10).maxOf { line.wordLift(0, it) }
        val heldPeak = (2_000L..4_000L step 10).maxOf { line.wordLift(1, it) }
        assertTrue("quick word rose to $quickPeak", quickPeak < 0.3f)
        assertEquals(1f, heldPeak, 0.01f)
        assertEquals(line.wordFall(1, 3_400), line.wordLift(1, 3_400), 0.001f)
    }
}
