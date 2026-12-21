package com.lilybloom.music.data.lyrics

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

/**
 * NetEase matching and parsing, against the response shapes its web
 * endpoints actually returned on 2026-12-20: a cloudsearch hit for back
 * number's クリスマスソング and the LRC document filed under it, trimmed to
 * the fields and lines that matter.
 */
class NetEaseTest {

    private val search = """
        {"result":{"songs":[
        {"id":36871044,"name":"クリスマスソング","dt":342520,
         "ar":[{"name":"back number","alias":["バクナン"]}],
         "al":{"name":"クリスマスソング"}},
        {"id":1,"name":"クリスマスソング","dt":200000,
         "ar":[{"name":"Someone Else"}]},
        {"id":2,"name":"別の曲","dt":342520,
         "ar":[{"name":"back number"}]}
        ]}}
    """.trimIndent().replace("\n", "")

    @Test
    fun `reads a cloudsearch hit`() {
        val songs = lyricsJson.decodeFromString<NetEase.SearchResponse>(search)
            .result!!.songs
        assertEquals(3, songs.size)
        assertEquals(36871044L, songs[0].id)
        assertEquals(342520L, songs[0].dt)
        assertEquals("back number", songs[0].ar.single().name)
    }

    @Test
    fun `the same title, artist and length wins`() {
        val songs = lyricsJson.decodeFromString<NetEase.SearchResponse>(search)
            .result!!.songs
        val best = NetEase.best(songs, "クリスマスソング", "back number", 342_000)
        assertEquals(listOf(36871044L), best.map { it.id })
    }

    @Test
    fun `a same-named song by another artist at another length is dropped`() {
        val songs = listOf(
            NetEase.Song(1, "クリスマスソング", 200_000, listOf(NetEase.Song.Artist("Someone Else"))),
        )
        assertTrue(NetEase.best(songs, "クリスマスソング", "back number", 342_000).isEmpty())
    }

    @Test
    fun `an artist filed in another script still matches on exact length`() {
        // YouTube says Hikaru Utada, NetEase files 宇多田ヒカル. The title and
        // a near-exact length are corroboration enough.
        val songs = listOf(
            NetEase.Song(1, "First Love", 257_000, listOf(NetEase.Song.Artist("宇多田ヒカル"))),
        )
        assertEquals(1, NetEase.best(songs, "First Love", "Hikaru Utada", 257_500).size)
        // But not at a different length: that is a different recording.
        assertTrue(NetEase.best(songs, "First Love", "Hikaru Utada", 200_000).isEmpty())
    }

    @Test
    fun `credits are cut and the sung lines keep their stamps`() {
        val lrc = """
            [00:00.00] 作词 : 清水依与吏
            [00:01.00] 作曲 : 清水依与吏
            [00:37.88]どこかで鐘が鳴って
            [00:44.02]らしくない言葉が浮かんで
        """.trimIndent()
        val lines = NetEase.linesOf(lrc)!!.filter { it.text.isNotBlank() }
        assertEquals(listOf("どこかで鐘が鳴って", "らしくない言葉が浮かんで"), lines.map { it.text })
        assertEquals(37_880L, lines[0].timeMs)
        assertEquals(44_020L, lines[1].timeMs)
    }

    @Test
    fun `an untimed document comes back as plain lines`() {
        val lines = NetEase.linesOf("first line\nsecond line")!!
        assertEquals(listOf("first line", "second line"), lines.map { it.text })
        assertTrue(lines.all { it.timeMs == 0L })
    }

    @Test
    fun `no lyrics is not a match`() {
        assertNull(NetEase.linesOf(null))
        assertNull(NetEase.linesOf("  "))
        val response = lyricsJson.decodeFromString<NetEase.LyricResponse>(
            """{"nolyric":true,"uncollected":false}""",
        )
        assertTrue(response.nolyric)
        assertNull(response.lrc)
    }

    @Test
    fun `netease sits behind lrclib and ahead of genius`() {
        val offered = LyricsSource.offered
        assertTrue(offered.indexOf(LyricsSource.LRCLIB) < offered.indexOf(LyricsSource.NETEASE))
        assertTrue(offered.indexOf(LyricsSource.NETEASE) < offered.indexOf(LyricsSource.GENIUS))
    }
}
