package com.lilybloom.music

import com.lilybloom.music.data.model.Song
import com.lilybloom.music.data.sources.TrackMatcher
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** What a source is asked for, and matching across scripts and version markers. */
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
    fun `matches the romaji catalogue row for a mixed-script request`() {
        assertTrue(
            matches(
                song("Dai Zero Kan", "10-FEET", "4:48"),
                title = "第ゼロ感 - Dai Zero Kan",
                artist = "10-FEET",
                durationSec = 288,
            ),
        )
    }

    @Test
    fun `rejects the cover take of a CJK recording`() {
        assertFalse(
            matches(
                song("第ゼロ感 (Cover)", "Raise A Suilen", "4:49"),
                title = "第ゼロ感",
                artist = "10-FEET",
                durationSec = 288,
            ),
        )
        assertFalse(
            matches(
                song("残響散歌 (カバー)", "Aimer", "4:49"),
                title = "残響散歌",
                artist = "Aimer",
                durationSec = 288,
            ),
        )
    }

    /** A CJK head with its Latin filing in brackets is the same title, not packaging. */
    @Test
    fun `matches a bracketed CJK translation against its Latin filing`() {
        assertTrue(
            matches(
                song("Love", "Singer", "2:53"),
                title = "愛(Love)",
                artist = "Singer",
                durationSec = 174,
            ),
        )
        assertTrue(
            matches(
                song("Love (愛)", "Singer", "2:53"),
                title = "愛",
                artist = "Singer",
                durationSec = 174,
            ),
        )
        assertFalse(
            matches(
                song("Film Name", "Some Artist", "4:07"),
                title = "Song Name (From \"Film Name\")",
                artist = "Singer",
                durationSec = 247,
            ),
        )
        assertFalse(
            matches(
                song("Night", "Singer", "4:20"),
                title = "夜に駆ける (Racing Into The Night)",
                artist = "Singer",
                durationSec = 260,
            ),
        )
    }

    /** The take marker may live on the release: title "KALYANI" + album "KALYANI (Remix)". */
    @Test
    fun `accepts the remix single whose marker lives on the album`() {
        assertTrue(
            matches(
                song("KALYANI", "ARJN, KDS, FIFTY4, Shreya Ghoshal", "4:29", album = "KALYANI (Remix)"),
                title = "KALYANI (Remix)",
                artist = "ARJN, KDS, FIFTY4 & Shreya Ghoshal",
                durationSec = 270,
            ),
        )
    }

    @Test
    fun `still rejects the original recording for a remix request`() {
        assertFalse(
            matches(
                song("KALYANI", "ARJN, KDS, FIFTY4, Shreya Ghoshal", "4:30", album = "KALYANI"),
                title = "KALYANI (Remix)",
                artist = "ARJN, KDS, FIFTY4 & Shreya Ghoshal",
                durationSec = 270,
            ),
        )
    }

    @Test
    fun `a plain request ignores the album when the row needs no marker`() {
        assertTrue(
            matches(
                song("KALYANI", "ARJN, KDS, FIFTY4, Shreya Ghoshal", "4:29", album = "KALYANI (Remix)"),
                title = "KALYANI",
                artist = "ARJN, KDS, FIFTY4 & Shreya Ghoshal",
                durationSec = 269,
            ),
        )
    }

    /** Same title, same length — only the album says this one has no vocals. */
    @Test
    fun `rejects the instrumental twin for a vocal request`() {
        assertFalse(
            matches(
                song(
                    "Am I Dreaming", "Metro Boomin", "4:16",
                    album = "METRO BOOMIN PRESENTS SPIDER-MAN: ACROSS THE SPIDER-VERSE " +
                        "(SOUNDTRACK FROM AND INSPIRED BY THE MOTION PICTURE " +
                        "(METROVERSE INSTRUMENTAL EDITION))",
                ),
                title = "Am I Dreaming",
                artist = "Metro Boomin, A\$AP Rocky & Roisee",
                durationSec = 257,
            ),
        )
    }

    @Test
    fun `accepts the instrumental twin for an instrumental request`() {
        assertTrue(
            matches(
                song(
                    "Am I Dreaming", "Metro Boomin", "4:16",
                    album = "METRO BOOMIN PRESENTS SPIDER-MAN: ACROSS THE SPIDER-VERSE " +
                        "(SOUNDTRACK FROM AND INSPIRED BY THE MOTION PICTURE " +
                        "(METROVERSE INSTRUMENTAL EDITION))",
                ),
                title = "Am I Dreaming (Instrumental)",
                artist = "Metro Boomin",
                durationSec = 257,
            ),
        )
    }

    @Test
    fun `still matches the vocal original from the same soundtrack`() {
        assertTrue(
            matches(
                song(
                    "Am I Dreaming", "Metro Boomin, A\$AP Rocky, Roisee", "4:16",
                    album = "METRO BOOMIN PRESENTS SPIDER-MAN: ACROSS THE SPIDER-VERSE " +
                        "(SOUNDTRACK FROM AND INSPIRED BY THE MOTION PICTURE)",
                ),
                title = "Am I Dreaming",
                artist = "Metro Boomin, A\$AP Rocky & Roisee",
                durationSec = 257,
            ),
        )
    }

    @Test
    fun `matches the plain Mayonaka row across the wave-dash spellings`() {
        assertEquals(
            listOf("真夜中のドア stay miki matsubara", "真夜中のドア stay"),
            TrackMatcher.queries(
                TrackMatcher.Target(
                    "真夜中のドア〜stay with me - Mayonaka no Door~stay with me",
                    "Miki Matsubara",
                ),
            ),
        )
        assertTrue(
            matches(
                song("真夜中のドア〜stay with me", "miki matsubara", "5:12", album = "松原みき ベスト・コレクション"),
                title = "真夜中のドア〜stay with me - Mayonaka no Door~stay with me",
                artist = "Miki Matsubara",
                durationSec = 312,
            ),
        )
    }

    @Test
    fun `matches the club mix take for a club mix request`() {
        assertTrue(
            matches(
                song(
                    "真夜中のドア〜stay with me (Original club mix)", "miki matsubara", "5:46",
                    album = "POCKET PARK (Remastered)",
                ),
                title = "真夜中のドア〜stay with me (Original club mix)",
                artist = "Miki Matsubara",
                durationSec = 346,
            ),
        )
        assertFalse(
            matches(
                song("真夜中のドア〜stay with me", "miki matsubara", "5:12"),
                title = "真夜中のドア〜stay with me (Original club mix)",
                artist = "Miki Matsubara",
                durationSec = 346,
            ),
        )
    }

    /** One extra query in the other script, without the artist — never a second pair. */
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

    @Test
    fun `matches the katakana row for a romaji-queried Koi Kogare`() {
        assertTrue(
            matches(
                song("コイコガレ", "MUGI", "2:39", album = "LAST KISS"),
                title = "コイコガレ - koikogare",
                artist = "MUGI",
                durationSec = 159,
            ),
        )
        assertFalse(
            matches(
                song("Koi Kogare", "milet, MAN WITH A MISSION", "3:36"),
                title = "コイコガレ - koikogare",
                artist = "MUGI",
                durationSec = 159,
            ),
        )
    }

    @Test
    fun `matches the instrumental twin for an instrumental Kizuna request`() {
        assertTrue(
            matches(
                song(
                    "Kizuna No Kiseki Instrumental", "MAN WITH A MISSION, milet", "3:43",
                    album = "Kizuna No Kiseki / Koi Kogare",
                ),
                title = "絆ノ奇跡 -Instrumental- - Kizuna No Kiseki Instrumental",
                artist = "MAN WITH A MISSION & milet",
                durationSec = 223,
            ),
        )
        assertFalse(
            matches(
                song("Kizuna No Kiseki", "MAN WITH A MISSION, milet", "3:43", album = "Kizuna No Kiseki"),
                title = "絆ノ奇跡 -Instrumental- - Kizuna No Kiseki Instrumental",
                artist = "MAN WITH A MISSION & milet",
                durationSec = 223,
            ),
        )
    }

    @Test
    fun `separates vocal from instrumental blue`() {
        assertTrue(
            matches(
                song("blue (instrumental)", "yung kai", "3:36", album = "shades of blue (instrumental)"),
                title = "blue (instrumental)",
                artist = "yung kai",
                durationSec = 216,
            ),
        )
        assertFalse(
            matches(
                song("blue", "yung kai", "3:36", album = "shades of blue"),
                title = "blue (instrumental)",
                artist = "yung kai",
                durationSec = 216,
            ),
        )
    }

    @Test
    fun `transliterates kana to romaji`() {
        assertEquals("koikogare", TrackMatcher.romajiOf("コイコガレ"))
        assertEquals("abunaikioku", TrackMatcher.romajiOf("アブナイキオク"))
        assertEquals("kiseki", TrackMatcher.romajiOf("きせき"))
        assertEquals("gakkou", TrackMatcher.romajiOf("がっこう"))
        assertEquals("shimbun", TrackMatcher.romajiOf("しんぶん"))
        assertEquals("kyou", TrackMatcher.romajiOf("きょう"))
        assertEquals("第zero感", TrackMatcher.romajiOf("第ゼロ感"))
        assertEquals("doa", TrackMatcher.romajiOf("ドア"))
        assertEquals("sharuru", TrackMatcher.romajiOf("シャルル"))
        assertEquals("janki", TrackMatcher.romajiOf("ジャンキ"))
        assertEquals("chotto", TrackMatcher.romajiOf("ちょっと"))
        assertEquals("jetto", TrackMatcher.romajiOf("ジェット"))
        assertEquals("renai", TrackMatcher.romajiOf("レンアイ"))
    }

    @Test
    fun `matches the romaji row of a kana title with a syllabic n`() {
        assertTrue(matches(song("Renai", "A", "3:30"), "レンアイ", "A", 210))
    }

    /** The album only ever supplies markers the request asked for, never extra ones. */
    @Test
    fun `album naming beyond the wanted take does not refuse the row`() {
        assertTrue(
            matches(song("Song (Remix)", "Artist", "3:30", album = "Song (Remixes)"), "Song (Remix)", "Artist", 210),
        )
        assertTrue(
            matches(song("Song (Live)", "Artist", "3:30", album = "MTV Unplugged"), "Song (Live)", "Artist", 210),
        )
        assertTrue(
            matches(
                song("Song (Acoustic)", "Artist", "3:30", album = "Acoustic Sessions"),
                "Song (Acoustic)", "Artist", 210,
            ),
        )
    }

    /** A version word that is the title's last word is still the title. */
    @Test
    fun `a title ending in a version word does not take the live recording`() {
        assertFalse(matches(song("Let Me Live (Live)", "Queen", "4:45"), "Let Me Live", "Queen", 285))
        assertTrue(matches(song("Let Me Live", "Queen", "4:45"), "Let Me Live", "Queen", 285))
    }

    /** The katakana middle dot joins a transliterated name; it doesn't separate artists. */
    @Test
    fun `a katakana full name is one artist`() {
        assertFalse(TrackMatcher.sharesArtist("ジョン・レノン", "ジョン・ウィリアムズ"))
        assertTrue(TrackMatcher.sharesArtist("ジョン・レノン", "ジョン・レノン、オノ・ヨーコ"))
    }
}
