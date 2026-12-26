package com.lilybloom.music.data

import com.lilybloom.music.data.DebugLog as Log
import com.lilybloom.music.data.innertube.Innertube
import com.lilybloom.music.data.innertube.InnertubeParser
import com.lilybloom.music.data.model.SearchFilter
import com.lilybloom.music.data.model.SearchResult
import com.lilybloom.music.data.model.Song
import com.lilybloom.music.data.model.isOwnVideoItem
import com.lilybloom.music.data.model.ownAudioVersion
import com.lilybloom.music.data.model.ownVideoVersion
import com.lilybloom.music.data.sources.TrackMatcher
import kotlinx.coroutines.CancellationException

internal fun YtMusicRepository.rememberPair(original: Song, counterpartId: String) {
    if (original.videoId == counterpartId) return
    val pair = original to counterpartId
    versionPairs.put(original.videoId, pair, VERSION_CACHE_TTL_MS)
    versionPairs.put(counterpartId, pair, VERSION_CACHE_TTL_MS)
    if (original.isVideo) {
        originalVideoRows.put(counterpartId, original, VERSION_CACHE_TTL_MS)
    }
}

internal suspend fun YtMusicRepository.resolveAudioUncached(song: Song): Song {
    if (song.isOwnVideoItem()) return song.ownAudioVersion()
    cachedAudioVersion(song.videoId)?.let { return it }
    var miss = VersionLookupMiss.NOT_FOUND
    when (val official = officialVersion(song, wantAudio = true)) {
        is OfficialVersion.Found -> {
            rememberAudioVersion(song.videoId, official.song)
            rememberPair(song, official.song.videoId)
            return official.song
        }
        is OfficialVersion.Unavailable -> miss = official.miss
        OfficialVersion.NotPaired -> Unit
    }
    val target = TrackMatcher.targetOf(song)
    for (query in TrackMatcher.queries(target)) {
        val result = search(query, SearchFilter.SONGS)
        result.exceptionOrNull()?.let { failure ->
            if (failure is CancellationException) throw failure
            miss = versionLookupMissFor(failure)
        }
        val candidates = result.getOrNull()
            ?.filterIsInstance<SearchResult.Track>()
            ?.map { it.song }
            .orEmpty()
        val match = TrackMatcher.best(candidates, target)
            ?: TrackMatcher.bestOfficialAudioForVideo(candidates, target)
        if (match != null) {
            Log.d(TAG, "audio switch: '${song.title}' -> '${match.title}' ($query)")
            rememberAudioVersion(song.videoId, match)
            rememberPair(song, match.videoId)
            return match
        }
    }
    Log.w(TAG, "audio switch: no official song match for '${song.title}' by '${song.artist}'")
    if (song.durationText != null && song.artist.isNotBlank()) {
        missingAudioVersions.put(missKey(song.videoId), miss, miss.ttlMs)
    }
    return song
}

internal suspend fun YtMusicRepository.resolveVideoUncached(song: Song): Song? {
    if (song.isOwnVideoItem()) return song.ownVideoVersion()
    originalVideoRow(song.videoId)?.let { return it }
    cachedVideoVersion(song.videoId)?.let { return it }
    var miss = VersionLookupMiss.NOT_FOUND
    when (val official = officialVersion(song, wantAudio = false)) {
        is OfficialVersion.Found -> {
            rememberVideoVersion(song.videoId, official.song)
            rememberPair(song, official.song.videoId)
            return official.song
        }
        is OfficialVersion.Unavailable -> miss = official.miss
        OfficialVersion.NotPaired -> Unit
    }
    val target = videoTargetOf(song)
    for (query in videoVersionQueries(target)) {
        val result = search(query, SearchFilter.VIDEOS)
        result.exceptionOrNull()?.let { failure ->
            if (failure is CancellationException) throw failure
            miss = versionLookupMissFor(failure)
        }
        val candidates = result.getOrNull()
            ?.filterIsInstance<SearchResult.Track>()
            ?.map { it.song }
            .orEmpty()
        bestOfficialVideo(candidates, target)?.let { match ->
            Log.d(TAG, "video switch: '${song.title}' -> '${match.title}' ($query)")
            rememberVideoVersion(song.videoId, match)
            rememberPair(song, match.videoId)
            return match
        }
    }
    Log.w(TAG, "video switch: no video match for '${song.title}' by '${song.artist}'")
    if (song.durationText != null && song.artist.isNotBlank()) {
        missingVideoVersions.put(missKey(song.videoId), miss, miss.ttlMs)
    }
    return null
}

/**
 * Search phrasings for the video counterpart, video intent first.
 *
 * Plain audio-style queries can bury the official music video under
 * uploads, official-source rows, or a retitled live performance that
 * still passes the matcher. Asking for the official music video first
 * puts the intended row at the top of the first Videos page; plain
 * phrasings remain as fallbacks for catalogues that do not answer the
 * video-intent wording.
 */
internal fun videoVersionQueries(target: TrackMatcher.Target): List<String> {
    val plain = TrackMatcher.queries(target.copy(artist = videoSearchArtist(target.artist)))
    val official = plain.map { "$it official music video" }
    // A label credit cannot be matched as the artist, but naming the
    // label still steers search to its roster's official channel.
    val byLabel = if (isGeneratedCredit(target.artist) && videoSearchArtist(target.artist).isEmpty()) {
        plain.map { "$it ${TrackMatcher.normalize(target.artist).trim()} official music video" }
    } else {
        emptyList()
    }
    return (official + byLabel + plain).distinct()
}

/**
 * The recording to pair, with a credited artist preferred over a
 * generated Topic or label credit on the audio row. A quoted title
 * proper (the Japanese MV convention, YOASOBI「アイドル」) is unwrapped
 * so the title, not its packaging, is what gets searched and matched.
 */
internal fun videoTargetOf(song: Song): TrackMatcher.Target {
    val target = TrackMatcher.targetOf(song)
        .let { it.copy(title = unwrapQuotedTitle(it.title) ?: it.title) }
    if (!isGeneratedCredit(target.artist)) return target
    val credited = song.artists
        .map { videoSearchArtist(it.name) }
        .firstOrNull { it.isNotBlank() }
    return if (credited == null) target else target.copy(artist = credited)
}

/** Words that mark a credit as a label or distributor, not the artist. */
private val LABEL_WORDS = setOf(
    "entertainment", "records", "recordings", "labels", "label", "smtown", "smej",
)

/** Label names whose shape alone does not say so ("Pony Canyon"). */
private val LABEL_PHRASES = listOf(
    "pony canyon", "nippon columbia", "avex trax", "the orchard",
)

/** The same, in a Japanese company credit (ソニー・ミュージックレーベルズ). */
private val LABEL_MARKERS_JA = listOf(
    "レーベル", "エンタテインメント", "エンターテインメント", "レコード",
    "株式会社", "(株)", "有限会社",
)

/**
 * Whether [artist] is a YouTube-generated credit: an "Artist - Topic"
 * audio channel, or a label-wording channel. The music video then lives
 * on the official artist or label channel under a different credit, so
 * the credit cannot be searched or matched as the artist.
 */
internal fun isGeneratedCredit(artist: String): Boolean {
    val normalized = TrackMatcher.normalize(artist)
    if (LABEL_MARKERS_JA.any { it in normalized }) return true
    if (LABEL_PHRASES.any { it in normalized }) return true
    val words = normalized
        .split(Regex("""[^a-z0-9]+"""))
        .filter { it.isNotEmpty() }
    if (words.lastOrNull() == "topic") return true
    if (words.any { it in LABEL_WORDS }) return true
    // "Warner Music Korea", "Virgin Music", "Universal Music Group":
    // a company shape, where a leading "Music" would be a band name.
    return words.size >= 2 && words.drop(1).any { it == "music" }
}

/** The artist worth searching for: Topic suffix off, label credits dropped. */
internal fun videoSearchArtist(artist: String): String {
    val withoutTopic = artist.replace(Regex("""\s*[-–—]\s*Topic\s*$""", RegexOption.IGNORE_CASE), "")
    return if (isGeneratedCredit(withoutTopic)) "" else withoutTopic.trim()
}

/** Upload shapes that are official videos but not the music video itself. */
private val NON_MV_MARKERS = listOf(
    "choreography", "dance practice", "performance video", "teaser", "trailer",
    "ティーザー", "トレーラー", "ダンス練習", "練習動画",
)

/** A title proper quoted the Japanese way: YOASOBI「アイドル」Official Music Video. */
private val QUOTED_TITLE = Regex("""[「『]([^「」『』]+)[」』]""")

/** Packaging words around a quoted title that say nothing about the take. */
private val QUOTED_TITLE_PACKAGING = setOf(
    "official", "music", "video", "mv", "m", "v", "full", "hd", "hq", "4k",
)

/**
 * The title proper inside 「…」/『…』, or null when the title quotes
 * nothing. Japanese MV titles quote the song and hang the artist and
 * "Official Music Video" outside the brackets; read as ordinary
 * brackets, the song itself is discarded as an aside and every MV by
 * the artist collapses to the same packaging. Words outside the quote
 * that are not that packaging (a take marker, the artist on a label
 * channel) are kept as an aside, so versions still tell takes apart.
 */
internal fun unwrapQuotedTitle(title: String): String? {
    val match = QUOTED_TITLE.find(title) ?: return null
    val inner = match.groupValues[1].trim()
    if (inner.isEmpty()) return null
    val outside = title.removeRange(match.range)
    val aside = TrackMatcher.normalize(outside)
        .split(Regex("""[^\p{L}\p{N}]+"""))
        .filter { it.isNotEmpty() && it !in QUOTED_TITLE_PACKAGING }
    return if (aside.isEmpty()) inner else "$inner (${aside.joinToString(" ")})"
}

/** [candidate] with its quoted title proper unwrapped, for matching only. */
private fun matchable(candidate: Song): Song =
    unwrapQuotedTitle(candidate.title)?.let { candidate.copy(title = it) } ?: candidate

/**
 * The eligible video counterpart among search [candidates], or null.
 *
 * Only official music videos qualify; uploads and official-source rows
 * never do, however exact their title and runtime. Choreography and
 * similar official uploads rank below the music video itself, and only
 * stand in when no plain official music video matches. The row
 * returned is the candidate as listed, artwork and all; unwrapping a
 * quoted title only steers the match.
 */
internal fun bestOfficialVideo(candidates: List<Song>, target: TrackMatcher.Target): Song? {
    val wantedTitle = unwrapQuotedTitle(target.title) ?: target.title
    val wanted = TrackMatcher.parseTitle(wantedTitle, target.artist)
    val official = candidates.filter { candidate ->
        candidate.isVideo &&
            (candidate.isOfficialMusicVideo ||
                (target.artistId != null && candidate.artistId == target.artistId)) &&
            !hasNonMvPackaging(candidate, wanted)
    }
    val (plain, marked) = official.partition { candidate ->
        NON_MV_MARKERS.none { marker -> candidate.title.contains(marker, ignoreCase = true) }
    }
    fun strict(pool: List<Song>): Song? {
        // The unwrapped title first, the listed title as a fallback
        // for the rare quote that is not the song proper.
        val forms = pool.flatMap { listOf(matchable(it), it) }
        val match = TrackMatcher.best(forms, target.copy(title = wantedTitle))
            ?: return null
        return pool.firstOrNull { it.videoId == match.videoId }
    }
    return strict(plain)
        ?: officialChannelMatch(plain, target, wanted)
        ?: strict(marked)
        ?: officialChannelMatch(marked, target, wanted)
}

/** Packaging that makes an upload a fan, lyric or cover video, not the MV. */
private val NON_MV_PACKAGING = setOf(
    "lyric", "lyrics", "cover", "karaoke", "fanmade", "fan", "color", "coded",
    "unofficial", "tribute", "parody",
)

/** The same packaging in Japanese, where it runs into the title with no spaces. */
private val NON_MV_PACKAGING_JA = listOf(
    "歌詞", "歌ってみた", "カバー", "カラオケ", "踊ってみた", "弾いてみた",
    "ファンメイド", "非公式",
)

/** Whether [candidate]'s title packaging marks it fan, lyric or cover. */
private fun hasNonMvPackaging(candidate: Song, wanted: TrackMatcher.TitleParts): Boolean {
    if (packagingWords(candidate, wanted).any { it in NON_MV_PACKAGING }) return true
    val title = TrackMatcher.normalize(candidate.title)
    return NON_MV_PACKAGING_JA.any { marker ->
        marker in title && marker !in wanted.core
    }
}

/** Title words beyond the song's own and the channel's: the packaging. */
private fun packagingWords(candidate: Song, wanted: TrackMatcher.TitleParts): List<String> {
    val own = wanted.words.toSet() + TrackMatcher.normalize(candidate.artist)
        .split(Regex("""[^a-z0-9]+"""))
        .filter { it.isNotEmpty() }
    return TrackMatcher.normalize(candidate.title)
        .split(Regex("""[^\p{L}\p{N}]+"""))
        .filter { it.isNotEmpty() && it !in own }
}

/** Whether the MV title itself names the credited artist (YOASOBI「…」). */
private fun titleNamesArtist(candidate: Song, artist: String): Boolean {
    if (artist.isBlank() || isGeneratedCredit(artist)) return false
    val wanted = TrackMatcher.normalize(artist)
        .split(Regex("""[^\p{L}\p{N}]+"""))
        .filter { it.isNotEmpty() }
    if (wanted.isEmpty() || wanted.joinToString("").length < 3) return false
    val words = TrackMatcher.normalize(candidate.title)
        .split(Regex("""[^\p{L}\p{N}]+"""))
        .filter { it.isNotEmpty() }
    return (0..words.size - wanted.size).any { at ->
        words.subList(at, at + wanted.size) == wanted
    }
}

/** A release name with its edition packaging off, for agreement only. */
private fun releaseKey(album: String?): String? {
    val words = TrackMatcher.normalize(album.orEmpty())
        .replace(Regex("""[(\[].*?[)\]]"""), " ")
        .split(Regex("""[^\p{L}\p{N}]+"""))
        .filter {
            it.isNotEmpty() && it !in setOf(
                "album", "single", "deluxe", "edition", "version", "explicit", "clean",
            )
        }
    return words.joinToString("").takeIf { it.isNotEmpty() }
}

/** Visual intros/outros can make the MV far longer than its audio master. */
private const val VIDEO_DRIFT_LIMIT_SEC = 90

/**
 * The official artist/label MV when the two rows share no channel.
 *
 * Catalogue audio is credited to a generated Topic or label channel,
 * while the MV lives on the official artist channel, or the other way
 * round; neither side's credit can be required to name the other.
 * Artist agreement is therefore waived only where a generated credit
 * or the MV title naming the artist explains the disagreement, and
 * only for an official music video whose title, take markers and
 * runtime line up. A title naming the artist is agreement enough to
 * allow visual-intro drift; without it the runtime must stay tight,
 * so another artist's same-titled MV is not substituted. Fan, lyric
 * and cover packaging stays out however official the row claims to be.
 * Among eligible rows, one naming the artist wins, then an exact
 * title, then a matching release, then the closest runtime.
 */
private fun officialChannelMatch(
    candidates: List<Song>,
    target: TrackMatcher.Target,
    wanted: TrackMatcher.TitleParts,
): Song? {
    val wantedSec = target.durationSec ?: return null
    if (wanted.core.isBlank()) return null
    val wantedRelease = releaseKey(target.album)
    data class Ranked(
        val song: Song,
        val namesArtist: Boolean,
        val exactTitle: Boolean,
        val sameRelease: Boolean,
        val drift: Int,
    )
    return candidates
        .mapNotNull { candidate ->
            val namesArtist = titleNamesArtist(candidate, target.artist) ||
                TrackMatcher.sharesArtist(target.artist, candidate.artist)
            val generatedSide = isGeneratedCredit(target.artist) ||
                isGeneratedCredit(candidate.artist)
            if (!namesArtist && !generatedSide) return@mapNotNull null
            val got = listOf(matchable(candidate).title, candidate.title)
                .map { TrackMatcher.parseTitle(it, candidate.artist) }
                .firstOrNull {
                    (it.core == wanted.core || it.core.contains(wanted.core)) &&
                        it.versions == wanted.versions
                } ?: return@mapNotNull null
            if (hasNonMvPackaging(candidate, wanted)) return@mapNotNull null
            val gotSec = TrackMatcher.secondsOf(candidate.durationText)
                ?: return@mapNotNull null
            val drift = kotlin.math.abs(wantedSec - gotSec)
            val limit = if (namesArtist) VIDEO_DRIFT_LIMIT_SEC else TrackMatcher.DURATION_LIMIT_SEC
            if (drift > limit) return@mapNotNull null
            Ranked(
                song = candidate,
                namesArtist = namesArtist,
                exactTitle = got.core == wanted.core,
                sameRelease = wantedRelease != null &&
                    wantedRelease == releaseKey(candidate.albumName),
                drift = drift,
            )
        }
        .minWithOrNull(
            compareBy<Ranked> { !it.namesArtist }
                .thenBy { !it.exactTitle }
                .thenBy { !it.sameRelease }
                .thenBy { it.drift },
        )
        ?.song
}

/** The other version of [song] as YouTube Music pairs it. */
internal suspend fun YtMusicRepository.officialVersion(song: Song, wantAudio: Boolean): OfficialVersion {
    val pair = try {
        InnertubeParser.parseVersionPair(Innertube.next(song.videoId), song.videoId, wantAudio)
    } catch (e: CancellationException) {
        throw e
    } catch (e: Exception) {
        Log.w(TAG, "version pair lookup failed for '${song.title}': ${e.message}")
        return OfficialVersion.Unavailable(versionLookupMissFor(e))
    } ?: run {
        Log.d(TAG, "version pair: YouTube pairs nothing with '${song.title}'")
        return OfficialVersion.NotPaired
    }
    pair.timeMap?.let { map ->
        versionTimeMaps.put(song.videoId to pair.song.videoId, map, VERSION_CACHE_TTL_MS)
        versionTimeMaps.put(
            pair.song.videoId to song.videoId, map.inverted(), VERSION_CACHE_TTL_MS,
        )
    }
    Log.d(
        TAG,
        "version pair: '${song.title}' -> '${pair.song.title}' (${pair.song.videoId}), " +
            "segments=${pair.timeMap?.segments?.size ?: 0}",
    )
    return OfficialVersion.Found(pair.song)
}
