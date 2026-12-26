package com.lilybloom.music

import com.lilybloom.music.data.jiosaavn.RawSongItem
import com.lilybloom.music.data.jiosaavn.prioritizeExplicit
import com.lilybloom.music.data.jiosaavn.selectBestSaavnStream
import com.lilybloom.music.data.sources.SourceConfig
import com.lilybloom.music.data.sources.SourceKind
import com.lilybloom.music.data.sources.SourceRegistry
import com.lilybloom.music.data.sources.TrackMatcher
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** JioSaavn duplicate, explicit-edition, and CDN handling. */
class JioSaavnSourceTest : SourcesTestBase() {

    /** JioSaavn currently lists these as the same title and artist even though they are. */
    @Test
    fun `uses the album to separate duplicate JioSaavn recordings`() {
        val target = TrackMatcher.Target(
            "Brown Rang",
            "Yo Yo Honey Singh",
            durationSec = 175,
            album = "International Villager",
        )
        val wanted = song("Brown Rang", "Yo Yo Honey Singh", duration = "2:59")
            .copy(albumName = "International Villager")
        val wrongButCloser = song("Brown Rang", "Yo Yo Honey Singh", duration = "2:54")
            .copy(albumName = "Chaar Ikke")

        assertEquals(wanted, TrackMatcher.best(listOf(wrongButCloser, wanted), target))
    }

    @Test
    fun `detects conflicting releases when the requested album is unknown`() {
        val target = TrackMatcher.Target("Brown Rang", "Yo Yo Honey Singh", durationSec = 175)
        val internationalVillager = song("Brown Rang", "Yo Yo Honey Singh", "2:59")
            .copy(albumName = "International Villager")
        val chaarIkke = song("Brown Rang", "Yo Yo Honey Singh", "2:54")
            .copy(albumName = "Chaar Ikke")

        assertTrue(
            TrackMatcher.hasConflictingAlbums(
                listOf(internationalVillager, chaarIkke),
                target,
            ),
        )
        assertFalse(
            TrackMatcher.hasConflictingAlbums(
                listOf(
                    internationalVillager,
                    internationalVillager.copy(albumName = "International Villager (Deluxe Edition)"),
                ),
                target,
            ),
        )
        assertFalse(
            TrackMatcher.hasConflictingAlbums(
                listOf(internationalVillager, chaarIkke),
                target.copy(album = "International Villager"),
            ),
        )
    }

    @Test
    fun `uses the uniquely fullest credit to resolve a JioSaavn release collision`() {
        val target = TrackMatcher.Target("Ek Dil Ek Jaan", "Shivam Pathak", durationSec = 220)
        val original = song(
            "Ek Dil Ek Jaan",
            "Shivam Pathak, Mujtaba Aziz Naza, Kunal Pandit, Farhan Sabri",
            "3:40",
        ).copy(albumName = "Padmaavat")
        val compilation = song("Ek Dil Ek Jaan", "Shivam Pathak", "3:39")
            .copy(albumName = "Top 20 - Romantic Songs 2018")
        val fromCompilation = song(
            "Ek Dil Ek Jaan (From Padmaavat)",
            "Shivam Pathak, Sanjay Leela Bhansali, A.M. Turaz",
            "3:39",
        ).copy(albumName = "Bollywood Magic Mix")

        assertEquals(
            original,
            TrackMatcher.uniquelyMostCreditedCloseMatch(
                listOf(original, compilation, fromCompilation),
                target,
            ),
        )
    }

    @Test
    fun `retains JioSaavn refusal when conflicting releases tie on credit coverage`() {
        val target = TrackMatcher.Target("Mere Bina", "Pritam, Nikhil D'Souza", durationSec = 290)
        val first = song("Mere Bina", "Pritam, Nikhil D'Souza", "4:49").copy(albumName = "Crook")
        val second = song("Mere Bina", "Pritam, Nikhil D'Souza", "4:51").copy(albumName = "Sad Love Hits")

        assertNull(TrackMatcher.uniquelyMostCreditedCloseMatch(listOf(first, second), target))
    }

    @Test
    fun `target keeps the queued album identity`() {
        val queued = song("Brown Rang", "Yo Yo Honey Singh", "2:59")
            .copy(albumName = "International Villager")
        assertEquals("International Villager", TrackMatcher.targetOf(queued).album)
    }

    @Test
    fun `JioSaavn prioritizes the uncensored duplicate`() {
        val clean = RawSongItem(id = "clean", title = "Starboy", explicitContent = "0")
        val explicit = RawSongItem(id = "explicit", title = "Starboy", explicitContent = "1")
        val anotherClean = RawSongItem(id = "clean-2", title = "Starboy", explicitContent = "0")

        assertEquals(
            listOf("explicit", "clean", "clean-2"),
            prioritizeExplicit(listOf(clean, explicit, anotherClean)).map { it.id },
        )
    }

    @Test
    fun `JioSaavn accepts textual explicit flags defensively`() {
        assertTrue(RawSongItem(explicitContent = "true").isExplicit)
        assertFalse(RawSongItem(explicitContent = "false").isExplicit)
        assertFalse(RawSongItem(explicitContent = "").isExplicit)
    }

    @Test
    fun `JioSaavn is off by default on a fresh install`() {
        assertFalse(SourceConfig(kind = SourceKind.JIOSAAVN).enabled)
        val sources = SourceRegistry.sourcesForInit(emptyList(), forceJioSaavnOff = true)

        assertFalse(sources.single { it.kind == SourceKind.JIOSAAVN }.enabled)
        assertTrue(sources.single { it.kind == SourceKind.YOUTUBE }.enabled)
    }

    @Test
    fun `the opt-in migration disables JioSaavn once for existing installs`() {
        val previouslyEnabled = SourceConfig(kind = SourceKind.JIOSAAVN, enabled = true)

        val migrated = SourceRegistry.sourcesForInit(
            listOf(previouslyEnabled),
            forceJioSaavnOff = true,
        )
        assertFalse(migrated.single { it.kind == SourceKind.JIOSAAVN }.enabled)

        val userEnabledAgain = migrated.map {
            if (it.kind == SourceKind.JIOSAAVN) it.copy(enabled = true) else it
        }
        val nextLaunch = SourceRegistry.sourcesForInit(
            userEnabledAgain,
            forceJioSaavnOff = false,
        )
        assertTrue(nextLaunch.single { it.kind == SourceKind.JIOSAAVN }.enabled)
    }

    @Test
    fun `disabled JioSaavn and addons are excluded from the source list used by downloads`() {
        val disabledJio = SourceConfig(kind = SourceKind.JIOSAAVN, enabled = false)
        val disabledAddon = SourceConfig(
            kind = SourceKind.ADDON,
            baseUrl = "https://disabled.example",
            enabled = false,
        )
        val enabledAddon = SourceConfig(
            kind = SourceKind.ADDON,
            baseUrl = "https://enabled.example",
            enabled = true,
        )
        val youtube = SourceConfig(kind = SourceKind.YOUTUBE)

        val enabled = SourceRegistry.enabledConfigs(
            listOf(disabledJio, disabledAddon, enabledAddon, youtube),
        )

        assertEquals(listOf(enabledAddon.id, youtube.id), enabled.map { it.id })
    }

    @Test
    fun `JioSaavn upgrades a parameterized 96kbps CDN URL without losing its query`() {
        val url = "https://aac.saavncdn.com/871/song_96.mp4?Expires=123&Signature=abc"

        val selected = selectBestSaavnStream(url, supports320 = true)!!

        assertEquals(
            "https://aac.saavncdn.com/871/song_320.mp4?Expires=123&Signature=abc",
            selected.url,
        )
        assertEquals(320, selected.kbps)
    }

    @Test
    fun `JioSaavn never calls an unrecognised unchanged URL 320kbps`() {
        val url = "https://aac.saavncdn.com/871/song.mp4?token=abc"

        val selected = selectBestSaavnStream(url, supports320 = true)!!

        assertEquals(url, selected.url)
        assertNull(selected.kbps)
    }

    @Test
    fun `explicit YouTube track cannot match the censored JioSaavn edition`() {
        val target = TrackMatcher.Target(
            "Starboy",
            "The Weeknd",
            durationSec = 230,
            album = "Starboy",
            isExplicit = true,
        )
        val clean = song("Starboy", "The Weeknd", "3:50")
            .copy(albumName = "Starboy", isExplicit = false)
        val uncensored = clean.copy(videoId = "uncensored", isExplicit = true)

        assertEquals(uncensored, TrackMatcher.best(listOf(clean, uncensored), target))
        assertNull(TrackMatcher.score(clean, target))
    }

    @Test
    fun `unknown YouTube explicit state does not reject the credited JioSaavn track`() {
        val target = TrackMatcher.Target(
            "For A Reason",
            "Karan Aujla, IKKY",
            durationSec = 180,
            isExplicit = null,
        )
        val wanted = song(
            "For A Reason",
            "Karan Aujla, IKKY, Ikwinder Sahota, Milan D'Agostini",
            "3:00",
        ).copy(videoId = "vLSaC03b", albumName = "P-POP CULTURE", isExplicit = true)
        val remix = song("For A Reason", "Aye Manny", "3:00")
            .copy(videoId = "sN24LH3L", albumName = "For A Reason (Remix)", isExplicit = false)

        assertEquals(wanted, TrackMatcher.best(listOf(remix, wanted), target))
        assertEquals(listOf(wanted), TrackMatcher.ranked(listOf(remix, wanted), target))
    }

    @Test
    fun `missing YouTube badge does not reject explicit I Really Do`() {
        val target = TrackMatcher.Target(
            "I Really Do...",
            "Karan Aujla",
            durationSec = 193,
            isExplicit = null,
        )
        val wanted = song(
            "I Really Do...",
            "Karan Aujla, IKKY, Ikwinder Sahota, Jamal Europe",
            "3:13",
        ).copy(videoId = "1vja2Ptl", albumName = "P-POP CULTURE", isExplicit = true)
        val otherSong = song("I Really Do...", "Arjun Viraat, Shefali Alvares", "3:02")
            .copy(videoId = "WeCT149y", albumName = "I Really Do...", isExplicit = false)

        assertEquals(wanted, TrackMatcher.best(listOf(otherSong, wanted), target))
    }

    @Test
    fun `unlabelled music video timing cannot make another artist the Brown Rang match`() {
        val target = TrackMatcher.Target(
            "Brown Rang",
            "Yo Yo Honey Singh",
            durationSec = 211,
            isVideo = false,
        )
        val wantedAudio = song("Brown Rang", "Yo Yo Honey Singh", "2:59")
            .copy(videoId = "vj2tW1iy", albumName = "International Villager")
        val wrongExactRuntime = song("Brown Rang", "Lovely, Jais Rikhi, Love Sagar", "3:30")
            .copy(videoId = "UgOpg53G", albumName = "Brown Rang")

        assertEquals(wantedAudio, TrackMatcher.best(listOf(wrongExactRuntime, wantedAudio), target))
        assertEquals(
            listOf(wantedAudio),
            TrackMatcher.ranked(listOf(wrongExactRuntime, wantedAudio), target),
        )
        assertFalse(TrackMatcher.hasConflictingAlbums(listOf(wantedAudio), target))
    }
}
