package com.lilybloom.music

import com.lilybloom.music.data.model.Song
import com.lilybloom.music.data.sources.TrackMatcher
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** Matching across scripts, split out of TrackMatcherQueryTest. */
class TrackMatcherScriptMatchTest : SourcesTestBase() {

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
    fun `matches the romaji row of a kana title with a syllabic n`() {
        assertTrue(matches(song("Renai", "A", "3:30"), "レンアイ", "A", 210))
    }

}
