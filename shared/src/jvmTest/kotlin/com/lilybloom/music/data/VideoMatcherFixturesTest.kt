package com.lilybloom.music.data

import com.lilybloom.music.data.model.Song
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlinx.coroutines.runBlocking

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
        // Real rows, fetched 2026-12-28: same title, same channel,
        // both OMV. The concert sits closer to the audio runtime.
        val channel = "UCAq0pFGa2w9SjxOq0ZxKVIw"
        val concertPair = candidate(
            "M83nVWOlQ0k", "What is Love?", "TWICE", "3:33",
            views = 4_400_000, artistId = channel,
        )
        val mv = candidate(
            "i0p1bmr0EmE", "What is Love?", "TWICE", "3:44",
            views = 966_000_000, artistId = channel,
        )

        val selection = selectVideoVersion(concertPair, listOf(mv), target)

        assertEquals("i0p1bmr0EmE", selection?.song?.videoId)
        assertEquals("search", selection?.source)
        assertEquals("dominance", selection?.reason)
        assertEquals(4_400_000L, selection?.competitorMaxViewCount)
        assertTrue(selection!!.logLine("audioWhatLove", 4).contains("reason=dominance"))
        assertTrue(selection.logLine("audioWhatLove", 4).contains("chosen=i0p1bmr0EmE"))
        // Paired as the MV, it keeps priority over the concert row.
        val paired = selectVideoVersion(mv, listOf(concertPair), target)
        assertEquals("i0p1bmr0EmE", paired?.song?.videoId)
        assertEquals("pair", paired?.source)
    }

    @Test
    fun afterlifeMvBeatsStaticArtRowAtTwiceViews() {
        val target = videoTargetOf(
            audio("audioAfterlife", "Afterlife", "Avenged Sevenfold", "5:53"),
        )
        // Real rows, fetched 2026-12-28: same title, same channel,
        // both OMV. The static art row matches the audio runtime;
        // the MV is 110 seconds shorter and only 2.37x the views.
        val channel = "UCJls2FMEbRYxi28jcuKe2vA"
        val staticPair = candidate(
            "vJB8NCxcWe8", "Afterlife", "Avenged Sevenfold", "5:54",
            views = 5_900_000, artistId = channel,
        )
        val mv = candidate(
            "KG0gp3Q5HwE", "Afterlife", "Avenged Sevenfold", "4:03",
            views = 14_000_000, artistId = channel,
        )

        val selection = selectVideoVersion(staticPair, listOf(mv), target)

        assertEquals("KG0gp3Q5HwE", selection?.song?.videoId)
        assertEquals("dominance", selection?.reason)
        assertEquals(110, selection?.driftSec)
        assertEquals(5_900_000L, selection?.competitorMaxViewCount)
    }

    @Test
    fun dominanceNeedsTwiceViewsAndDriftWithin180() {
        val target = videoTargetOf(
            audio("audioAfterlife", "Afterlife", "Avenged Sevenfold", "5:53"),
        )
        val competitor = candidate(
            "vJB8NCxcWe8", "Afterlife", "Avenged Sevenfold", "5:54",
            views = 5_900_000, official = false, officialSource = true,
        )
        // Under twice the known competitor: no drift widening.
        val weakMv = candidate(
            "KG0gp3Q5HwE", "Afterlife", "Avenged Sevenfold", "4:03",
            views = 10_000_000,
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
    fun eillSuffixedMvBeatsExactTitlePianoSession() {
        val target = videoTargetOf(audio("audioEill", "フィナーレ。", "eill", "4:03"))
        // Real rows, fetched 2026-12-28: the piano session title
        // matches the audio exactly; the anime MV carries the
        // romanised suffix. Same channel, both OMV.
        val channel = "UC4iNFY-sJX359rLWBIZkUbw"
        val pianoPair = candidate(
            "xBqkJOTz6C0", "フィナーレ。", "eill", "4:45",
            views = 867_000, artistId = channel,
        )
        val mv = candidate(
            "1lYb9nLO_FY", "フィナーレ。 - Finale.", "eill", "4:03",
            views = 39_000_000, artistId = channel,
        )
        // Suffixed rivals with live and cover packaging stay out
        // however many views they carry.
        val liveSuffix = candidate(
            "eillLive001", "フィナーレ。 - Finale. (Live)", "eill", "4:03",
            views = 60_000_000, artistId = channel,
        )
        val coverSuffix = candidate(
            "eillCover01", "フィナーレ。 - Finale. (Cover)", "eill", "4:03",
            views = 55_000_000, artistId = channel,
        )

        val selection = selectVideoVersion(
            pianoPair, listOf(liveSuffix, coverSuffix, mv), target,
        )

        assertEquals("1lYb9nLO_FY", selection?.song?.videoId)
        assertEquals("dominance", selection?.reason)
    }

    @Test
    fun unknownRivalViewsDoNotVetoTheViewsWinner() {
        val target = videoTargetOf(audio("audioWhatLove", "What is Love?", "TWICE", "3:29"))
        val channel = "UCAq0pFGa2w9SjxOq0ZxKVIw"
        val concert = candidate(
            "M83nVWOlQ0k", "What is Love?", "TWICE", "3:33",
            views = null, artistId = channel,
        )
        val mv = candidate(
            "i0p1bmr0EmE", "What is Love?", "TWICE", "3:44",
            views = 966_000_000, artistId = channel,
        )
        // Pair row with no stated tally cannot lock out the MV.
        val pairNoViews = concert.copy(viewCount = null)
        val selection = selectVideoVersion(pairNoViews, listOf(mv, concert), target)
        assertEquals("i0p1bmr0EmE", selection?.song?.videoId)
    }

    @Test
    fun eillPairWithUnknownTallyDoesNotVetoStrictMv() {
        val target = videoTargetOf(audio("audioEill", "フィナーレ。", "eill", "4:03"))
        val channel = "UC4iNFY-sJX359rLWBIZkUbw"
        val pianoPair = candidate(
            "xBqkJOTz6C0", "フィナーレ。", "eill", "4:45",
            views = null, artistId = channel,
        )
        val mv = candidate(
            "1lYb9nLO_FY", "フィナーレ。 - Finale.", "eill", "4:03",
            views = 39_000_000, artistId = channel,
        )
        val selection = selectVideoVersion(pianoPair, listOf(mv), target)
        assertEquals("1lYb9nLO_FY", selection?.song?.videoId)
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

    @Test
    fun anonymousRetryFindsNightmareDominanceWhenSessionPoolMissesIt() = runBlocking {
        val target = videoTargetOf(
            audio("KAljnUezZFk", "Nightmare", "Avenged Sevenfold", "6:15"),
        )
        val channel = "UCJls2FMEbRYxi28jcuKe2vA"
        val mv = candidate(
            "94bGzWyHbu0", "Nightmare", "Avenged Sevenfold", "6:16",
            views = 248_000_000, artistId = channel,
        )
        val rivals = listOf(
            candidate(
                "ApmKHzFLR1g", "Nightmare", "Avenged Sevenfold", "6:25",
                views = 3_900_000, artistId = channel,
            ),
            candidate(
                "XptslJml1do", "Nightmare", "Avenged Sevenfold", "6:16",
                views = 17_000_000, artistId = channel,
            ),
            candidate(
                "hR-haIXmrXs", "Nightmare", "Avenged Sevenfold", "6:15",
                views = 78_000, artistId = channel,
            ),
        )
        var retries = 0
        val attempt = selectVideoVersionWithAnonymousRetry(
            pairCandidate = null,
            sessionCandidates = emptyList(),
            target = target,
            sessionSearchFailed = false,
        ) {
            retries++
            AnonymousVideoSearch(rivals + mv)
        }
        assertEquals(1, retries)
        assertTrue(attempt.anonymousRetried)
        assertEquals("94bGzWyHbu0", attempt.selection?.song?.videoId)
        assertEquals("dominance", attempt.selection?.reason)
    }

    @Test
    fun anonymousRetryDoesNotRunWhenSessionPoolSelects() = runBlocking {
        val target = videoTargetOf(
            audio("audioWhatLove", "What is Love?", "TWICE", "3:29"),
        )
        val mv = candidate(
            "i0p1bmr0EmE", "What is Love?", "TWICE", "3:44",
            views = 966_000_000,
        )
        var retries = 0
        val attempt = selectVideoVersionWithAnonymousRetry(
            pairCandidate = null,
            sessionCandidates = listOf(mv),
            target = target,
            sessionSearchFailed = false,
        ) {
            retries++
            AnonymousVideoSearch(emptyList())
        }
        assertEquals(0, retries)
        assertFalse(attempt.anonymousRetried)
        assertEquals("i0p1bmr0EmE", attempt.selection?.song?.videoId)
    }

    @Test
    fun anonymousGunslingerUgcStaysIneligibleAndFailureStaysTransient() = runBlocking {
        val target = videoTargetOf(
            audio("audioGunslinger", "Gunslinger", "Avenged Sevenfold", "4:11"),
        )
        val geraldUgc = candidate(
            "gunGerald01", "Gunslinger (Official Music Video)", "Gerald", "4:11",
            views = 500_000_000, official = false, artistId = "UCgerald",
        )
        val ugcAttempt = selectVideoVersionWithAnonymousRetry(
            pairCandidate = null,
            sessionCandidates = emptyList(),
            target = target,
            sessionSearchFailed = false,
        ) {
            AnonymousVideoSearch(listOf(geraldUgc))
        }
        assertNull(ugcAttempt.selection)
        assertFalse(ugcAttempt.searchFailed)

        val failedAttempt = selectVideoVersionWithAnonymousRetry(
            pairCandidate = null,
            sessionCandidates = emptyList(),
            target = target,
            sessionSearchFailed = false,
        ) {
            throw IllegalStateException("search unavailable")
        }
        assertNull(failedAttempt.selection)
        assertTrue(failedAttempt.searchFailed)
    }
}
