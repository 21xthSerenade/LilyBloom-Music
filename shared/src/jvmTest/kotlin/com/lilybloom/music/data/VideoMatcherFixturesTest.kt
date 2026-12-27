package com.lilybloom.music.data

import com.lilybloom.music.data.model.Song
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

/**
 * Named regressions for plain YTM titles: the row that reads exact
 * can be a concert, art or official-source take, OMV type alone
 * does not say which, and duration alone then chooses wrong. View
 * dominance, pair competition and official-source ineligibility
 * are what separate the music video in each fixture.
 */
class VideoMatcherFixturesTest {

    private fun audio(id: String, title: String, artist: String, duration: String) = Song(
        videoId = id,
        title = title,
        artist = artist,
        thumbnailUrl = "https://lh3.googleusercontent.com/$id-cover",
        durationText = duration,
    )

    private fun candidate(
        id: String,
        title: String,
        artist: String,
        duration: String,
        views: Long? = null,
        official: Boolean = true,
        officialSource: Boolean = false,
        artistId: String? = null,
    ) = Song(
        videoId = id,
        title = title,
        artist = artist,
        thumbnailUrl = "https://i.ytimg.com/vi/$id/hqdefault.jpg",
        durationText = duration,
        artistId = artistId,
        isVideo = true,
        isOfficialMusicVideo = official,
        isOfficialSource = officialSource,
        viewCount = views,
    )

    @Test
    fun whatIsLoveDominantMvBeatsPlainConcertPairCandidate() {
        val target = videoTargetOf(audio("audioWhatLove", "What is Love?", "TWICE", "3:29"))
        // Plain title, OMV type, exact runtime: duration alone
        // chooses this concert row, and YouTube pairs it.
        val concertPair = candidate(
            "M83concert1", "What is Love?", "TWICE", "3:29", views = 2_000_000,
        )
        val mv = candidate(
            "i0p1whatlov", "What is Love?", "TWICE", "3:44", views = 700_000_000,
        )

        val selection = selectVideoVersion(concertPair, listOf(mv), target)

        assertEquals("i0p1whatlov", selection?.song?.videoId)
        assertEquals("search", selection?.source)
        assertEquals("dominance", selection?.reason)
        assertEquals(2_000_000L, selection?.competitorMaxViewCount)
        assertTrue(selection!!.logLine("audioWhatLove", 4).contains("reason=dominance"))
        assertTrue(selection.logLine("audioWhatLove", 4).contains("chosen=i0p1whatlov"))
    }

    @Test
    fun afterlifeDominantMvDrift110BeatsLiveOfficialSourcePair() {
        val target = videoTargetOf(
            audio("audioAfterlife", "Afterlife", "Avenged Sevenfold", "5:52"),
        )
        // The paired row is a live official-source take under a
        // plain title at the exact runtime.
        val livePair = candidate(
            "H9Odafterli", "Afterlife", "Avenged Sevenfold", "5:52",
            views = 10_000_000, official = false, officialSource = true,
        )
        // The MV drifts 110 seconds on visual intro and credits,
        // past the usual 90 second window.
        val mv = candidate(
            "HIRNafterli", "Afterlife", "Avenged Sevenfold", "7:42",
            views = 300_000_000,
        )

        val selection = selectVideoVersion(livePair, listOf(mv), target)

        assertEquals("HIRNafterli", selection?.song?.videoId)
        assertEquals("dominance", selection?.reason)
        assertEquals(110, selection?.driftSec)
        // The official-source row alone is never a video version.
        assertNull(selectVideoVersion(livePair, emptyList(), target))
        assertNull(bestOfficialVideo(listOf(livePair), target))
    }

    @Test
    fun dominanceNeedsTenTimesViewsAndDriftWithin180() {
        val target = videoTargetOf(
            audio("audioAfterlife", "Afterlife", "Avenged Sevenfold", "5:52"),
        )
        val competitor = candidate(
            "H9Odafterli", "Afterlife", "Avenged Sevenfold", "5:52",
            views = 40_000_000, official = false, officialSource = true,
        )
        // Under ten times the known competitor: no drift widening.
        val weakMv = candidate(
            "HIRNafterli", "Afterlife", "Avenged Sevenfold", "7:42",
            views = 300_000_000,
        )
        assertNull(bestOfficialVideo(listOf(competitor, weakMv), target))
        // Past 180 seconds of drift: no dominance either.
        val farMv = weakMv.copy(durationText = "9:00", viewCount = 900_000_000)
        assertNull(bestOfficialVideo(listOf(competitor, farMv), target))
        // No known competitor: an unopposed row earns no drift.
        assertNull(bestOfficialVideo(listOf(weakMv), target))
        // Unknown views earn no dominance.
        assertNull(
            bestOfficialVideo(
                listOf(competitor, weakMv.copy(viewCount = null)), target,
            ),
        )
    }

    @Test
    fun eillDominantMvBeatsPlainArtRow() {
        val target = videoTargetOf(audio("audioEill", "片っぽ", "eill", "3:10"))
        val artRow = candidate(
            "xBqkeillart", "片っぽ", "eill", "3:10", views = 500_000,
        )
        val mv = candidate(
            "1lYbeillmv1", "片っぽ", "eill", "4:05", views = 80_000_000,
        )

        val selection = selectVideoVersion(artRow, listOf(mv), target)

        assertEquals("1lYbeillmv1", selection?.song?.videoId)
        assertEquals("dominance", selection?.reason)
    }

    @Test
    fun seizeFanLyricVideoNeverWinsOnViews() {
        val target = videoTargetOf(
            audio("audioSeize", "Seize the Day", "Avenged Sevenfold", "5:32"),
        )
        val fanLyric = candidate(
            "seizeFanLyr", "Seize the Day (Lyrics)", "Avenged Sevenfold", "5:32",
            views = 900_000_000, official = false,
        )
        val mv = candidate(
            "seizeMv0001", "Seize the Day", "Avenged Sevenfold", "6:05",
            views = 200_000_000,
        )

        val selection = selectVideoVersion(null, listOf(fanLyric, mv), target)

        assertEquals("seizeMv0001", selection?.song?.videoId)
        assertNull(bestOfficialVideo(listOf(fanLyric), target))
    }

    @Test
    fun gunslingerGeraldUgcIsRejected() {
        val target = videoTargetOf(
            audio("audioGunslinger", "Gunslinger", "Avenged Sevenfold", "4:11"),
        )
        val geraldUgc = candidate(
            "gunGerald01", "Gunslinger (Official Music Video)", "Gerald", "4:11",
            views = 500_000_000, official = false, artistId = "UCgerald",
        )
        val mv = candidate(
            "gunMv000001", "Gunslinger", "Avenged Sevenfold", "4:40",
            views = 60_000_000,
        )

        assertNull(bestOfficialVideo(listOf(geraldUgc), target))
        assertEquals(
            "gunMv000001",
            bestOfficialVideo(listOf(geraldUgc, mv), target)?.videoId,
        )
    }

    @Test
    fun littlePieceOfHeavenIgnoresNightmareCompetitor() {
        val target = videoTargetOf(
            audio(
                "audioLittlePiece", "A Little Piece of Heaven",
                "Avenged Sevenfold", "8:01",
            ),
        )
        // Same artist, closer runtime, far more views, different
        // song: never a competitor for this title.
        val nightmare = candidate(
            "nightmare01", "Nightmare", "Avenged Sevenfold", "8:01",
            views = 900_000_000,
        )
        val exactCompetitor = candidate(
            "littleArt01", "A Little Piece of Heaven", "Avenged Sevenfold",
            "8:01", views = 1_000_000,
        )
        val mv = candidate(
            "littleMv001", "A Little Piece of Heaven", "Avenged Sevenfold",
            "8:40", views = 100_000_000,
        )

        val selection = selectVideoVersion(
            exactCompetitor, listOf(nightmare, mv), target,
        )

        assertEquals("littleMv001", selection?.song?.videoId)
        assertEquals(1_000_000L, selection?.competitorMaxViewCount)
    }

    @Test
    fun officialSourceSameChannelExplicitPackagingIsIneligible() {
        val catalogue = audio("audioWhatLove", "What is Love?", "TWICE", "3:29")
            .copy(artistId = "UCartist")
        val officialSource = candidate(
            "osmWhatLove", "TWICE 'What is Love?' Official Music Video",
            "TWICE", "3:29", views = 900_000_000,
            official = false, officialSource = true, artistId = "UCartist",
        )

        assertNull(
            bestOfficialVideo(listOf(officialSource), videoTargetOf(catalogue)),
        )
    }

    @Test
    fun pairFallbackIsReturnedUncachedAndLivePairIsNot() {
        val target = videoTargetOf(audio("audioWhatLove", "What is Love?", "TWICE", "3:29"))
        val pair = candidate(
            "pairWhatLov", "What is Love?", "TWICE", "6:49", views = null,
        )
        val selection = selectVideoVersion(pair, emptyList(), target)
        assertEquals("pairWhatLov", selection?.song?.videoId)
        assertEquals("pair-fallback", selection?.reason)
        assertFalse(selection!!.cacheable)

        val livePair = pair.copy(title = "TWICE - What is Love? (Live)")
        assertNull(selectVideoVersion(livePair, emptyList(), target))
    }
}
