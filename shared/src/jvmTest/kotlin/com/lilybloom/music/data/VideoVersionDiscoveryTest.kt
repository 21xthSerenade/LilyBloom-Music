package com.lilybloom.music.data

import com.lilybloom.music.data.model.ArtistRef
import com.lilybloom.music.data.model.Song
import com.lilybloom.music.data.sources.TrackMatcher
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

/**
 * Characterization of the Glass Stage verdict on TWICE's "What is Love?":
 * the official MV exists, but the plain Videos searches never surface it
 * on the first page, and the official-source rows they do surface are
 * not eligible. Discovery must fall back to a video-intent phrasing.
 */
class VideoVersionDiscoveryTest {

    private val audio = Song(
        videoId = "audio1",
        title = "What is Love?",
        artist = "TWICE",
        thumbnailUrl = null,
        durationText = "3:29",
    )

    private fun candidate(
        id: String,
        title: String,
        artist: String = "TWICE",
        duration: String? = "3:44",
        official: Boolean = true,
        viewCount: Long? = null,
    ) = Song(
        videoId = id,
        title = title,
        artist = artist,
        thumbnailUrl = null,
        durationText = duration,
        isVideo = true,
        isOfficialMusicVideo = official,
        viewCount = viewCount,
    )

    @Test
    fun videoIntentQueriesRunFirstThenPlainFallback() {
        val queries = videoVersionQueries(TrackMatcher.targetOf(audio))

        assertEquals(
            listOf(
                "what is love twice official music video",
                "what is love official music video",
                "what is love twice",
                "what is love",
            ),
            queries,
        )
    }

    @Test
    fun officialMusicVideoMatchesDespiteVisualIntroDrift() {
        val mv = candidate("omv1", "What is Love?")
        val upload = candidate(
            "ugc1", "TWICE (트와이스) - What is Love? [가사/Lyrics]",
            artist = "웅키", duration = "3:29", official = false,
        )
        // Official-source row: exact title, artist and runtime, still ineligible.
        val officialSource = candidate("osm1", "What is Love?", duration = "3:29", official = false)

        val match = bestOfficialVideo(
            listOf(upload, officialSource, mv),
            TrackMatcher.targetOf(audio),
        )

        assertEquals("omv1", match?.videoId)
    }

    @Test
    fun mvPackagedTitleMatches() {
        val mv = candidate("omv1", "TWICE 'What is Love?' M/V")

        val match = bestOfficialVideo(listOf(mv), TrackMatcher.targetOf(audio))

        assertEquals("omv1", match?.videoId)
    }

    @Test
    fun franchiseChannelMvNamingUnitMatches() {
        val antiYou = Song(
            videoId = "oAfeKjOkzqo",
            title = "アンチユー (feat. 花里みのり&桐谷遥&桃井愛莉&日野森雫&巡音ルカ)",
            artist = "MORE MORE JUMP!",
            thumbnailUrl = null,
            durationText = "3:28",
        )
        val mv = candidate(
            "d3Eqz55SxlA",
            "アンチユー / MORE MORE JUMP！ × 巡音ルカ",
            artist = "プロジェクトセカイ カラフルステージ！ feat. 初音ミク",
            duration = "3:28",
            official = false,
        )

        assertEquals(
            "d3Eqz55SxlA",
            bestOfficialVideo(listOf(mv), TrackMatcher.targetOf(antiYou))?.videoId,
        )
        assertEquals(
            "d3Eqz55SxlA",
            bestOfficialVideo(
                listOf(mv.copy(isVideo = false, isOfficialSource = true)),
                TrackMatcher.targetOf(antiYou),
            )?.videoId,
        )
    }

    @Test
    fun officialSourceOnlyIsNotAVideoVersion() {
        val officialSource = candidate("osm1", "What is Love?", duration = "3:29", official = false)

        assertNull(bestOfficialVideo(listOf(officialSource), TrackMatcher.targetOf(audio)))
    }

    @Test
    fun choreographyUploadRanksBelowTheMusicVideo() {
        // Closer runtime than the MV, so plain ranking alone would pick it.
        val choreography = candidate("omv2", "What is Love? Choreography Video", duration = "3:29")
        val mv = candidate("omv1", "What is Love?")

        val match = bestOfficialVideo(
            listOf(choreography, mv),
            TrackMatcher.targetOf(audio),
        )

        assertEquals("omv1", match?.videoId)
    }

    @Test
    fun topicAudioPairsToOfficialArtistChannelMv() {
        val topicAudio = audio.copy(artist = "TWICE - Topic")
        val mv = candidate("omv1", "What is Love?")

        // The Topic suffix is not part of the artist worth searching for.
        assertEquals(
            listOf(
                "what is love twice official music video",
                "what is love official music video",
                "what is love twice",
                "what is love",
            ),
            videoVersionQueries(TrackMatcher.targetOf(topicAudio)),
        )
        assertEquals(
            "omv1",
            bestOfficialVideo(listOf(mv), TrackMatcher.targetOf(topicAudio))?.videoId,
        )
    }

    @Test
    fun generatedLabelAudioPairsToOfficialArtistChannelMv() {
        val mv = candidate("omv1", "TWICE 'What is Love?' M/V")
        // Same title, official too, but another recording far enough away.
        val otherMv = candidate("omv9", "What Is Love", artist = "Haddaway", duration = "4:01")
        val lyricUpload = candidate(
            "ugc1", "TWICE - What is Love? (Color Coded Lyrics)",
            artist = "fan channel", duration = "3:29", official = false,
        )
        val coverUpload = candidate(
            "ugc2", "What is Love? Cover",
            artist = "fan channel", duration = "3:29", official = false,
        )

        for (label in listOf(
            "JYP Entertainment",
            "Warner Music Korea",
            "Sony Music Entertainment",
            "HYBE LABELS",
            "Republic Records",
            "SMTOWN",
        )) {
            val labelAudio = audio.copy(artist = label)
            // A label credit is not matched as the artist; it only
            // steers a label search phrasing to the label's roster.
            assertEquals(
                listOf(
                    "what is love official music video",
                    "what is love ${label.lowercase()} official music video",
                    "what is love",
                ),
                videoVersionQueries(TrackMatcher.targetOf(labelAudio)),
                label,
            )
            assertEquals(
                "omv1",
                bestOfficialVideo(
                    listOf(lyricUpload, coverUpload, otherMv, mv),
                    TrackMatcher.targetOf(labelAudio),
                )?.videoId,
                label,
            )
            // Without the artist MV, nothing else is substituted.
            assertNull(
                bestOfficialVideo(
                    listOf(lyricUpload, coverUpload, otherMv),
                    TrackMatcher.targetOf(labelAudio),
                ),
                label,
            )
        }
    }

    @Test
    fun creditedArtistWinsOverGeneratedLabelCredit() {
        val labelAudio = audio.copy(
            artist = "JYP Entertainment",
            artists = listOf(ArtistRef("TWICE")),
        )
        val mv = candidate("omv1", "What is Love?")

        assertEquals("TWICE", videoTargetOf(labelAudio).artist)
        assertEquals(
            "what is love twice official music video",
            videoVersionQueries(videoTargetOf(labelAudio)).first(),
        )
        assertEquals(
            "omv1",
            bestOfficialVideo(listOf(mv), videoTargetOf(labelAudio))?.videoId,
        )
    }

    @Test
    fun generatedLabelAudioRejectsLyricAndCoverPackaging() {
        val labelAudio = audio.copy(artist = "JYP Entertainment")
        val lyricVideo = candidate("omv2", "What is Love? (Lyrics)", duration = "3:29")
        val coverVideo = candidate("omv3", "What is Love? Cover", duration = "3:29")

        assertNull(
            bestOfficialVideo(
                listOf(lyricVideo, coverVideo),
                TrackMatcher.targetOf(labelAudio),
            ),
        )
    }

    @Test
    fun artistCreditMismatchStillRejectsAnotherArtistsMv() {
        // Waiving artist agreement is only for generated credits: a real
        // artist credit that disagrees keeps the strict matcher verdict.
        val otherMv = candidate("omv9", "What Is Love", artist = "Haddaway", duration = "3:44")

        assertNull(bestOfficialVideo(listOf(otherMv), TrackMatcher.targetOf(audio)))

        // A runtime inside the audio credit-override window must not
        // vouch for another artist's MV either.
        val exactRuntimeOtherMv = otherMv.copy(durationText = "3:30")
        assertNull(
            bestOfficialVideo(listOf(exactRuntimeOtherMv), TrackMatcher.targetOf(audio)),
        )
        val mv = candidate("omv1", "TWICE 'What is Love?' M/V")
        assertEquals(
            "omv1",
            bestOfficialVideo(
                listOf(exactRuntimeOtherMv, mv),
                TrackMatcher.targetOf(audio),
            )?.videoId,
        )
    }

    @Test
    fun choreographyUploadStandsInWhenItIsTheOnlyOfficialVideo() {
        val choreography = candidate("omv2", "What is Love? Choreography Video", duration = "3:29")

        val match = bestOfficialVideo(listOf(choreography), TrackMatcher.targetOf(audio))

        assertEquals("omv2", match?.videoId)
    }

    // YOASOBI pattern: catalogue audio on a Topic or generated label
    // channel, with declared artwork, while the official MV lives on
    // the artist or label channel under a quoted Japanese title.
    private val yoasobiAudio = Song(
        videoId = "yoasobiAudio1",
        title = "アイドル",
        artist = "YOASOBI - Topic",
        thumbnailUrl = "https://lh3.googleusercontent.com/idol-cover",
        durationText = "3:33",
        artists = listOf(ArtistRef("YOASOBI")),
        albumName = "アイドル",
    )

    private fun yoasobiCandidate(
        id: String,
        title: String,
        artist: String = "YOASOBI",
        duration: String? = "3:34",
        official: Boolean = true,
        album: String? = null,
    ) = Song(
        videoId = id,
        title = title,
        artist = artist,
        thumbnailUrl = "https://i.ytimg.com/vi/$id/hqdefault.jpg",
        durationText = duration,
        albumName = album,
        isVideo = true,
        isOfficialMusicVideo = official,
    )

    @Test
    fun quotedJapaneseTitleUnwrapsToTheSong() {
        assertEquals(
            "アイドル (yoasobi)",
            unwrapQuotedTitle("YOASOBI「アイドル」 Official Music Video"),
        )
        assertEquals(
            "怪物 (yoasobi instrumental)",
            unwrapQuotedTitle("YOASOBI「怪物」(Instrumental) Official Music Video"),
        )
        assertNull(unwrapQuotedTitle("What is Love?"))
    }

    @Test
    fun yoasobiTopicAudioPairsOfficialArtistChannelMv() {
        val mv = yoasobiCandidate("omvIdol", "YOASOBI「アイドル」 Official Music Video")
        // Same artist, same packaging, different song: the quoted
        // title is the identity, not "official music video".
        val otherMv = yoasobiCandidate(
            "omvKaibutsu", "YOASOBI「怪物」Official Music Video", duration = "3:33",
        )
        val lyricUpload = yoasobiCandidate(
            "ugcLyric", "YOASOBI「アイドル」【歌詞付き】",
            artist = "fan channel", duration = "3:33", official = false,
        )
        val coverUpload = yoasobiCandidate(
            "ugcCover", "アイドル 歌ってみた",
            artist = "fan channel", duration = "3:33", official = false,
        )

        val target = videoTargetOf(yoasobiAudio)
        assertEquals("YOASOBI", target.artist)
        assertEquals("アイドル yoasobi official music video", videoVersionQueries(target).first())

        val match = bestOfficialVideo(
            listOf(lyricUpload, coverUpload, otherMv, mv),
            target,
        )
        assertEquals("omvIdol", match?.videoId)
        // The MV row comes back as listed; the audio artwork is the
        // audio row's own and is not overwritten by pairing.
        assertEquals("https://i.ytimg.com/vi/omvIdol/hqdefault.jpg", match?.thumbnailUrl)
        assertEquals(
            "https://lh3.googleusercontent.com/idol-cover",
            yoasobiAudio.thumbnailUrl,
        )
    }

    @Test
    fun dominantOmvWithLiveEventAlbumAsideBeatsCoverUpload() {
        val tabunAudio = yoasobiAudio.copy(
            videoId = "tabunAudio",
            title = "たぶん",
            artist = "YOASOBI",
            durationText = "4:17",
            albumName = "THE BOOK",
        )
        val mv = candidate(
            "tabunMv",
            "たぶん (YOASOBI 5th ANNIVERSARY DOME LIVE 2024 “超現実”) - Haven't",
            artist = "Yoasobi",
            duration = "4:24",
            viewCount = 176_000_000L,
        )
        val cover = candidate(
            "tabunCover",
            "YOASOBI - Tabun たぶん - Moonatics Cover",
            artist = "Moonatics",
            duration = "4:18",
            viewCount = 101_000L,
        )

        val match = bestOfficialVideo(
            listOf(cover, mv),
            videoTargetOf(tabunAudio),
        )

        assertEquals("tabunMv", match?.videoId)
    }

    @Test
    fun pairedLiveAsideOmvWithoutViewsBeatsCoverOnlySearch() {
        val tabunAudio = yoasobiAudio.copy(
            videoId = "tabunAudio",
            title = "たぶん",
            artist = "YOASOBI",
            durationText = "4:17",
            albumName = "THE BOOK",
        )
        val pair = candidate(
            "tabunMv",
            "たぶん (YOASOBI 5th ANNIVERSARY DOME LIVE 2024 “超現実”) - Haven't",
            artist = "Yoasobi",
            duration = "4:24",
            viewCount = null,
        )
        val cover = candidate(
            "tabunCover",
            "YOASOBI - Tabun たぶん - Moonatics Cover",
            artist = "Moonatics",
            duration = "4:18",
            viewCount = 101_000L,
        )

        val selection = selectVideoVersion(pair, listOf(cover), videoTargetOf(tabunAudio))

        assertEquals("tabunMv", selection?.song?.videoId)
        assertEquals("pair", selection?.source)
    }

    @Test
    fun romanizedAudioMatchesLocalizedLongOmvTitle() {
        val romanizedAudio = yoasobiAudio.copy(
            videoId = "tabunAudio",
            title = "Tabun",
            artist = "YOASOBI",
            durationText = "4:17",
            albumName = "THE BOOK",
        )
        val mv = candidate(
            "tabunMv",
            "たぶん (YOASOBI 5th ANNIVERSARY DOME LIVE 2024 “超現実”) - Haven't",
            artist = "Yoasobi",
            duration = "4:24",
            viewCount = 176_000_000L,
        )
        val cover = candidate(
            "tabunCover",
            "YOASOBI - Tabun たぶん - Moonatics Cover",
            artist = "Moonatics",
            duration = "4:18",
            viewCount = 101_000L,
        )

        val match = bestOfficialVideo(
            listOf(cover, mv),
            videoTargetOf(romanizedAudio),
        )

        assertEquals("tabunMv", match?.videoId)
    }

    @Test
    fun romanizedAudioMatchesPairedLocalizedLongOmvWithoutViews() {
        val romanizedAudio = yoasobiAudio.copy(
            videoId = "harukaAudio",
            title = "Haruka",
            artist = "YOASOBI",
            durationText = "4:03",
            albumName = "THE BOOK",
        )
        val pair = candidate(
            "harukaMv",
            "はるか (YOASOBI DOME LIVE 2024) - Far Away",
            artist = "Yoasobi",
            duration = "4:10",
            viewCount = null,
        )

        val selection = selectVideoVersion(
            pair,
            emptyList(),
            videoTargetOf(romanizedAudio),
        )

        assertEquals("harukaMv", selection?.song?.videoId)
        assertEquals("pair", selection?.source)
    }

    @Test
    fun localizedLongTitleWithDifferentContextTitleStaysRejected() {
        val romanizedAudio = yoasobiAudio.copy(
            videoId = "tabunAudio",
            title = "Tabun",
            artist = "YOASOBI",
            durationText = "4:17",
            albumName = "THE BOOK",
        )
        val otherMv = candidate(
            "otherMv",
            "はるか (YOASOBI DOME LIVE 2024) - Far Away",
            artist = "Yoasobi",
            duration = "4:20",
            viewCount = 176_000_000L,
        )

        assertNull(
            bestOfficialVideo(
                listOf(otherMv),
                videoTargetOf(romanizedAudio),
            ),
        )
    }

    @Test
    fun yoasobiGeneratedLabelAudioPairsOfficialArtistChannelMv() {
        // Drift past the credit-override window, so only the
        // generated-credit waiver can pair these rows.
        val gunjouAudio = yoasobiAudio.copy(
            title = "群青",
            durationText = "4:08",
            artists = emptyList(),
            albumName = "THE BOOK",
        )
        val mv = yoasobiCandidate(
            "omvGunjou", "YOASOBI「群青」Official Music Video", duration = "4:20",
        )
        val otherMv = yoasobiCandidate(
            "omvOther", "群青 Official Music Video",
            artist = "別のアーティスト", duration = "4:47",
        )

        for (label in listOf(
            "Sony Music Labels Inc.",
            "Sony Music Entertainment (Japan) Inc.",
            "SMEJ",
            "ソニー・ミュージックレーベルズ",
        )) {
            val labelAudio = gunjouAudio.copy(artist = label)
            assertEquals(true, isGeneratedCredit(label), label)
            assertEquals("群青 official music video", videoVersionQueries(videoTargetOf(labelAudio)).first(), label)
            assertEquals(
                "omvGunjou",
                bestOfficialVideo(
                    listOf(otherMv, mv),
                    videoTargetOf(labelAudio),
                )?.videoId,
                label,
            )
            // Without the artist MV, nothing else is substituted.
            assertNull(
                bestOfficialVideo(listOf(otherMv), videoTargetOf(labelAudio)),
                label,
            )
        }

        // A credited artist on the label row is preferred for search,
        // and the pairing still needs no shared channel.
        val credited = gunjouAudio.copy(
            artist = "Sony Music Labels Inc.",
            artists = listOf(ArtistRef("YOASOBI")),
        )
        assertEquals("YOASOBI", videoTargetOf(credited).artist)
        assertEquals(
            "omvGunjou",
            bestOfficialVideo(listOf(mv), videoTargetOf(credited))?.videoId,
        )
    }

    @Test
    fun yoasobiAudioPairsLabelChannelMvWithoutSharedChannel() {
        val gunjouAudio = yoasobiAudio.copy(
            title = "群青",
            artist = "YOASOBI",
            durationText = "4:08",
            albumName = "THE BOOK",
        )
        // Label channel, visual intro well past the tight runtime
        // window: the title naming the artist is the agreement.
        val labelMv = yoasobiCandidate(
            "omvGunjou",
            "YOASOBI「群青」Official Music Video",
            artist = "Sony Music Entertainment (Japan) Inc.",
            duration = "4:41",
        )
        assertEquals(
            "omvGunjou",
            bestOfficialVideo(listOf(labelMv), videoTargetOf(gunjouAudio))?.videoId,
        )

        // Same label channel and title, but nothing names the artist:
        // only a tight runtime may pair it.
        val unnamedFar = yoasobiCandidate(
            "omvFar", "群青 Official Music Video",
            artist = "Sony Music Entertainment (Japan) Inc.", duration = "4:41",
        )
        assertNull(bestOfficialVideo(listOf(unnamedFar), videoTargetOf(gunjouAudio)))
        val unnamedClose = unnamedFar.copy(videoId = "omvClose", durationText = "4:13")
        assertEquals(
            "omvClose",
            bestOfficialVideo(listOf(unnamedClose), videoTargetOf(gunjouAudio))?.videoId,
        )
    }

    @Test
    fun yoasobiRejectsFanLyricAndCoverPackaging() {
        val labelAudio = yoasobiAudio.copy(
            artist = "Sony Music Labels Inc.",
            artists = emptyList(),
        )
        val packaged = listOf(
            yoasobiCandidate("omvLyric", "YOASOBI「アイドル」【歌詞付き】", duration = "3:33"),
            yoasobiCandidate("omvCover", "YOASOBI「アイドル」カバー", duration = "3:33"),
            yoasobiCandidate("omvUta", "アイドル 歌ってみた", duration = "3:33"),
            yoasobiCandidate(
                "omvColor", "アイドル (Color Coded Lyrics)", duration = "3:33",
            ),
            yoasobiCandidate("omvFan", "YOASOBI「アイドル」Fanmade MV", duration = "3:33"),
        )

        assertNull(bestOfficialVideo(packaged, videoTargetOf(labelAudio)))
    }

    @Test
    fun yoasobiDifferentSongWithSamePackagingDoesNotPair() {
        val yoruAudio = yoasobiAudio.copy(
            title = "夜に駆ける",
            durationText = "4:21",
            albumName = "THE BOOK",
        )
        val wrongSongs = listOf(
            yoasobiCandidate(
                "omvKaibutsu", "YOASOBI「怪物」Official Music Video", duration = "4:21",
            ),
            yoasobiCandidate(
                "omvIdol", "YOASOBI「アイドル」 Official Music Video", duration = "4:20",
            ),
        )
        assertNull(bestOfficialVideo(wrongSongs, videoTargetOf(yoruAudio)))

        val mv = yoasobiCandidate(
            "omvYoru", "YOASOBI「夜に駆ける」Official Music Video", duration = "4:22",
        )
        assertEquals(
            "omvYoru",
            bestOfficialVideo(wrongSongs + mv, videoTargetOf(yoruAudio))?.videoId,
        )
    }

    @Test
    fun yoasobiReleaseBreaksTieBetweenLabelChannelMvs() {
        val labelAudio = yoasobiAudio.copy(
            artist = "Sony Music Labels Inc.",
            artists = emptyList(),
            albumName = "THE BOOK 3",
        )
        val otherRelease = yoasobiCandidate(
            "omvOtherRelease", "アイドル Official Music Video",
            artist = "Sony Music Entertainment (Japan) Inc.",
            duration = "3:40",
            album = "THE BOOK",
        )
        val sameRelease = yoasobiCandidate(
            "omvSameRelease", "アイドル Official Music Video",
            artist = "Sony Music Entertainment (Japan) Inc.",
            duration = "3:40",
            album = "THE BOOK 3",
        )

        assertEquals(
            "omvSameRelease",
            bestOfficialVideo(
                listOf(otherRelease, sameRelease),
                videoTargetOf(labelAudio),
            )?.videoId,
        )
    }

    @Test
    fun requestedTwiceAndYoasobiCatalogueRowsPairOfficialMvs() {
        data class Case(
            val artist: String,
            val title: String,
            val audioDuration: String,
            val mvTitle: String,
            val mvArtist: String,
            val mvDuration: String,
        )

        val cases = listOf(
            Case("TWICE", "What is Love?", "3:29", "TWICE 'What is Love?' M/V", "TWICE", "3:44"),
            Case("TWICE", "TT", "3:32", "TWICE 'TT' M/V", "TWICE", "3:39"),
            Case("TWICE", "FANCY", "3:34", "TWICE 'FANCY' M/V", "JYP Entertainment", "3:38"),
            Case("TWICE", "Feel Special", "3:27", "TWICE 'Feel Special' M/V", "TWICE", "3:38"),
            Case(
                "TWICE", "I CAN'T STOP ME", "3:32",
                "TWICE 'I CAN'T STOP ME' M/V", "TWICE", "4:02",
            ),
            Case("TWICE", "SET ME FREE", "3:01", "TWICE 'SET ME FREE' M/V", "TWICE", "3:17"),
            Case(
                "YOASOBI", "アイドル", "3:33",
                "YOASOBI「アイドル」 Official Music Video", "YOASOBI", "3:34",
            ),
            Case(
                "YOASOBI", "怪物", "3:26",
                "YOASOBI「怪物」Official Music Video", "YOASOBI", "3:33",
            ),
            Case(
                "YOASOBI", "群青", "4:08",
                "YOASOBI「群青」Official Music Video", "Sony Music Entertainment (Japan) Inc.", "4:20",
            ),
            Case(
                "YOASOBI", "夜に駆ける", "4:21",
                "YOASOBI「夜に駆ける」Official Music Video", "YOASOBI", "4:22",
            ),
            Case(
                "YOASOBI", "勇者", "3:14",
                "YOASOBI「勇者」 Official Music Video", "YOASOBI", "3:24",
            ),
            Case(
                "YOASOBI", "祝福", "3:16",
                "YOASOBI「祝福」 Official Music Video", "YOASOBI", "3:24",
            ),
        )

        cases.forEachIndexed { index, case ->
            val cover = "https://lh3.googleusercontent.com/catalogue-$index"
            val catalogueAudio = Song(
                videoId = "catalogue$index",
                title = case.title,
                artist = "${case.artist} - Topic",
                thumbnailUrl = cover,
                durationText = case.audioDuration,
                artists = listOf(ArtistRef(case.artist)),
            )
            val mv = Song(
                videoId = "official$index",
                title = case.mvTitle,
                artist = case.mvArtist,
                thumbnailUrl = "https://i.ytimg.com/vi/official$index/hqdefault.jpg",
                durationText = case.mvDuration,
                isVideo = true,
                isOfficialMusicVideo = true,
            )
            val lyric = mv.copy(
                videoId = "lyric$index",
                title = "${case.title} Lyrics",
                artist = "fan channel",
                durationText = case.audioDuration,
                isOfficialMusicVideo = false,
            )
            val coverUpload = mv.copy(
                videoId = "cover$index",
                title = "${case.title} Cover",
                artist = "fan channel",
                durationText = case.audioDuration,
                isOfficialMusicVideo = false,
            )

            val match = bestOfficialVideo(
                listOf(lyric, coverUpload, mv),
                videoTargetOf(catalogueAudio),
            )
            assertEquals(mv.videoId, match?.videoId, "${case.artist} ${case.title}")
            assertEquals(cover, catalogueAudio.thumbnailUrl)
            assertNull(
                bestOfficialVideo(listOf(lyric, coverUpload), videoTargetOf(catalogueAudio)),
            )
        }
    }

    @Test
    fun indonesianDottedDurationsStillPairOfficialMv() {
        val dottedAudio = audio.copy(artist = "TWICE - Topic", durationText = "3.29")
        val mv = candidate("omv1", "What is Love?", duration = "3.44")

        assertEquals(209, TrackMatcher.secondsOf(dottedAudio.durationText))
        assertEquals(224, TrackMatcher.secondsOf(mv.durationText))
        assertEquals(
            "omv1",
            bestOfficialVideo(listOf(mv), videoTargetOf(dottedAudio))?.videoId,
        )
    }

    @Test
    fun twiceAudioPairsLabelChannelMvWithoutSharedChannel() {
        val labelMv = candidate(
            "omv1", "TWICE 'What is Love?' M/V", artist = "JYP Entertainment",
        )
        assertEquals(
            "omv1",
            bestOfficialVideo(listOf(labelMv), TrackMatcher.targetOf(audio))?.videoId,
        )

        // Nothing names the artist and the runtime is far: the label
        // channel alone does not substitute another recording.
        val unnamedFar = candidate(
            "omvFar", "What is Love? Official Music Video",
            artist = "JYP Entertainment", duration = "4:14",
        )
        assertNull(bestOfficialVideo(listOf(unnamedFar), TrackMatcher.targetOf(audio)))
    }

    @Test
    fun sameArtistChannelAloneDoesNotProveMusicVideo() {
        val catalogue = audio.copy(artistId = "UCartist")
        // Same channel, exact title and runtime, but nothing says this
        // upload is the music video: channel equality alone is not
        // OMV evidence, however official the channel is.
        val sameChannelUpload = candidate("upload1", "What is Love?", official = false)
            .copy(artistId = "UCartist")
        val fan = candidate("fan1", "What is Love? Official Music Video", official = false)
            .copy(artistId = "UCfan")

        assertNull(
            bestOfficialVideo(listOf(fan, sameChannelUpload), videoTargetOf(catalogue)),
        )
    }

    @Test
    fun sameArtistChannelExplicitMusicVideoStandsInBelowVerifiedOmv() {
        val catalogue = audio.copy(artistId = "UCartist")
        // Same channel and explicitly packaged as the music video,
        // with a closer runtime than the verified OMV: it may stand
        // in when nothing verified exists, but never outrank one.
        val fallback = candidate(
            "fallback1", "TWICE 'What is Love?' Official Music Video",
            duration = "3:29", official = false,
        ).copy(artistId = "UCartist")
        val mv = candidate("omv1", "What is Love?")

        assertEquals(
            "fallback1",
            bestOfficialVideo(listOf(fallback), videoTargetOf(catalogue))?.videoId,
        )
        assertEquals(
            "omv1",
            bestOfficialVideo(listOf(fallback, mv), videoTargetOf(catalogue))?.videoId,
        )
    }

    @Test
    fun livePerformanceBySameArtistNeverBeatsOfficialStudioMv() {
        val catalogue = audio.copy(artistId = "UCartist")
        val mv = candidate("omv1", "TWICE 'What is Love?' M/V")
            .copy(artistId = "UCartist")
        // Every live shape shares the artist channel, carries the OMV
        // flag, and sits closer to the audio runtime than the studio
        // MV; none of that may let it win, or stand in alone.
        val liveTitles = listOf(
            "TWICE - What is Love? (Live)",
            "TWICE 'What is Love?' Live Performance",
            "What is Love? Official Live Video",
            "TWICE What is Love? Concert",
            "TWICE - What is Love? TWICELIGHTS World Tour",
            "What is Love? Summer Festival Stage",
            "TWICE 'What is Love?' Comeback Stage",
            "TWICE - What is Love? [Music Bank]",
            "TWICE 'What is Love?' Showcase",
            "TWICE - What is Love? Fanmeeting",
            "TWICE 'What is Love?' 라이브 무대",
            "TWICE「What is Love?」ライブ映像",
        )
        for ((index, title) in liveTitles.withIndex()) {
            val live = candidate("live$index", title, duration = "3:29")
                .copy(artistId = "UCartist")
            assertEquals(
                "omv1",
                bestOfficialVideo(listOf(live, mv), videoTargetOf(catalogue))?.videoId,
                title,
            )
            assertNull(
                bestOfficialVideo(listOf(live), videoTargetOf(catalogue)),
                title,
            )
        }
    }

    @Test
    fun candidatesRankGloballyAcrossQueries() {
        val catalogue = audio.copy(artistId = "UCartist")
        // The first query surfaces only weaker eligible rows; the
        // studio MV arrives in a later query and must still win.
        val firstQuery = listOf(
            candidate("live1", "TWICE - What is Love? (Live)", duration = "3:29")
                .copy(artistId = "UCartist"),
            candidate("choreo1", "What is Love? Choreography Video", duration = "3:29"),
            candidate(
                "fallback1", "TWICE 'What is Love?' Official Music Video",
                duration = "3:29", official = false,
            ).copy(artistId = "UCartist"),
        )
        val laterQuery = listOf(candidate("omv1", "TWICE 'What is Love?' M/V"))

        assertEquals(
            "omv1",
            bestOfficialVideoAcrossQueries(
                listOf(firstQuery, laterQuery),
                videoTargetOf(catalogue),
            )?.videoId,
        )
        // Without the later query the explicit same-channel MV stands
        // in above the choreography upload, and the live row is out.
        assertEquals(
            "fallback1",
            bestOfficialVideoAcrossQueries(
                listOf(firstQuery),
                videoTargetOf(catalogue),
            )?.videoId,
        )
    }

    @Test
    fun duplicateCandidatesMergeStrongestEvidenceAcrossQueries() {
        val thin = candidate("omv1", "What is Love?", duration = null, official = false)
        val rich = candidate("omv1", "TWICE 'What is Love?' M/V")
            .copy(artistId = "UCartist", albumName = "What is Love?")

        val merged = mergeVideoCandidates(listOf(thin, rich))

        assertEquals(1, merged.size)
        assertEquals(true, merged.single().isOfficialMusicVideo)
        assertEquals("UCartist", merged.single().artistId)
        assertEquals("3:44", merged.single().durationText)
        assertEquals(
            "omv1",
            bestOfficialVideoAcrossQueries(
                listOf(listOf(thin), listOf(rich)),
                TrackMatcher.targetOf(audio),
            )?.videoId,
        )

        // The same id listed once as a live performance stays out,
        // even when another query lists it without the packaging.
        val liveListing = candidate("omv1", "TWICE - What is Love? (Live)", duration = "3:29")
        assertNull(
            bestOfficialVideoAcrossQueries(
                listOf(listOf(rich), listOf(liveListing)),
                TrackMatcher.targetOf(audio),
            ),
        )
    }

    @Test
    fun liveAudioTargetStillPairsWithItsLiveVideo() {
        val liveAudio = audio.copy(title = "What is Love? (Live)", durationText = "3:44")
        val live = candidate("live1", "TWICE - What is Love? (Live)", duration = "3:44")
        val mv = candidate("omv1", "TWICE 'What is Love?' M/V")

        assertEquals(
            "live1",
            bestOfficialVideo(listOf(mv, live), videoTargetOf(liveAudio))?.videoId,
        )
    }

    @Test
    fun liveWordInSongTitleIsNotLivePackaging() {
        val liveForeverAudio = Song(
            videoId = "audioLiveForever",
            title = "Live Forever",
            artist = "Oasis",
            thumbnailUrl = null,
            durationText = "4:36",
        )
        val mv = candidate(
            "omvLiveForever", "Oasis - Live Forever (Official Music Video)",
            artist = "Oasis", duration = "4:37",
        )
        val live = candidate(
            "liveForeverLive", "Oasis - Live Forever (Live)",
            artist = "Oasis", duration = "4:36",
        )

        assertEquals(
            "omvLiveForever",
            bestOfficialVideo(
                listOf(live, mv),
                videoTargetOf(liveForeverAudio),
            )?.videoId,
        )
        assertNull(bestOfficialVideo(listOf(live), videoTargetOf(liveForeverAudio)))
    }

    @Test
    fun sessionWordAloneIsNotLivePackaging() {
        val sessionAudio = Song(
            videoId = "audioSession",
            title = "Session",
            artist = "Artist",
            thumbnailUrl = null,
            durationText = "3:30",
        )
        val sessionMv = candidate(
            "omvSession", "Artist - Session (Official Music Video)",
            artist = "Artist", duration = "3:31",
        )
        assertEquals(
            "omvSession",
            bestOfficialVideo(listOf(sessionMv), videoTargetOf(sessionAudio))?.videoId,
        )

        // A studio-session upload is not rejected for the word alone.
        val studioSession = candidate(
            "studioSession", "TWICE - What is Love? (Studio Session) Official Music Video",
            duration = "3:44",
        )
        assertEquals(
            "studioSession",
            bestOfficialVideo(listOf(studioSession), videoTargetOf(audio))?.videoId,
        )

        // Performance-shaped session phrases still reject for a
        // studio target, and still pair with a live audio target.
        val liveSession = candidate(
            "liveSession", "TWICE - What is Love? (Live Session)",
            duration = "3:29",
        )
        val acousticSession = candidate(
            "acousticSession", "TWICE - What is Love? (Acoustic Session)",
            duration = "3:29",
        )
        assertNull(bestOfficialVideo(listOf(liveSession), videoTargetOf(audio)))
        assertNull(bestOfficialVideo(listOf(acousticSession), videoTargetOf(audio)))
        val liveAudio = audio.copy(title = "What is Love? (Live Session)")
        assertEquals(
            "liveSession",
            bestOfficialVideo(listOf(liveSession), videoTargetOf(liveAudio))?.videoId,
        )
    }
}
