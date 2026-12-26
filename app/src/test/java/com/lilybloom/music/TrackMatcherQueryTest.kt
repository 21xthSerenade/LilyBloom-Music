package com.lilybloom.music

import com.lilybloom.music.data.model.Song
import com.lilybloom.music.data.sources.TrackMatcher
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** What a source is asked for. */
class TrackMatcherQueryTest : SourcesTestBase() {

    /** What a source is asked for. */
    @Test

    fun `asks for the title a catalogue would file the track under`() {
        val queries = TrackMatcher.queries(
            TrackMatcher.Target("Paniyon Sa (From \"Satyameva Jayate\") | Official Video", "Atif Aslam, Tulsi Kumar"),
        )
        assertEquals(listOf("paniyon sa atif aslam", "paniyon sa"), queries)
    }

    /** A version marker is part of what to search for, not packaging to drop. */

    @Test
    fun `keeps the version marker in the query`() {
        assertEquals(
            "shape of you acoustic",
            TrackMatcher.queries(TrackMatcher.Target("Shape of You (Acoustic)", "")).single(),
        )
    }

    @Test
    fun `drops a Portuguese guest credit from the query`() {
        assertEquals(
            listOf("o mundo é mal froid", "o mundo é mal"),
            TrackMatcher.queries(TrackMatcher.Target("O Mundo É Mal (part. Clara Lima)", "Froid")),
        )
        assertEquals(
            "song part",
            TrackMatcher.queries(TrackMatcher.Target("Song (Part 1)", "")).single(),
        )
        assertEquals(
            listOf("part of me"),
            TrackMatcher.queries(TrackMatcher.Target("Part of Me", "")),
        )
    }

    @Test
    fun `ignores a YouTube type label in the artist slot`() {
        assertEquals(
            "lud session 2",
            TrackMatcher.queries(TrackMatcher.Target("Lud Session 2", "Música")).single(),
        )
    }

    @Test
    fun `has nothing to ask for without a title`() {
        assertTrue(TrackMatcher.queries(TrackMatcher.Target("", "Atif Aslam")).isEmpty())
    }

    /** A mixed-script upload is filed under its transliteration, not its original script. */

    @Test
    fun `asks for the romaji filing of a mixed-script title`() {
        assertEquals(
            listOf("dai zero kan 10-feet", "dai zero kan"),
            TrackMatcher.queries(TrackMatcher.Target("第ゼロ感 - Dai Zero Kan", "10-FEET")),
        )
    }

    /** A pure CJK title is kept rather than emptied into asking for nothing. */

    @Test
    fun `keeps a pure CJK title instead of asking for nothing`() {
        assertEquals(
            listOf("残響散歌 aimer", "残響散歌"),
            TrackMatcher.queries(TrackMatcher.Target("残響散歌", "Aimer")),
        )
    }

    @Test
    fun `asks both scripts for a transliterated pair`() {
        assertEquals(
            listOf("koikogare mugi", "koikogare", "コイコガレ"),
            TrackMatcher.queries(TrackMatcher.Target("コイコガレ - koikogare", "MUGI")),
        )
        assertEquals(
            listOf("コイコガレ mugi", "コイコガレ", "koikogare"),
            TrackMatcher.queries(TrackMatcher.Target("コイコガレ", "MUGI")),
        )
    }

    /** "Title - Artist" in two scripts is not a transliteration. */

    @Test
    fun `keeps a CJK title whose dash tail is the artist`() {
        assertEquals(
            listOf("紅蓮華 lisa", "紅蓮華"),
            TrackMatcher.queries(TrackMatcher.Target("紅蓮華 - LiSA", "LiSA")),
        )
    }
}
