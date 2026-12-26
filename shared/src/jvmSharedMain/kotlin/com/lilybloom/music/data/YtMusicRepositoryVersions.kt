package com.lilybloom.music.data

import com.lilybloom.music.data.DebugLog as Log
import com.lilybloom.music.data.innertube.Innertube
import com.lilybloom.music.data.innertube.InnertubeParser
import com.lilybloom.music.data.model.SearchFilter
import com.lilybloom.music.data.model.SearchResult
import com.lilybloom.music.data.model.Song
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
    missingAudioVersions.put(missKey(song.videoId), miss, miss.ttlMs)
    return song
}

internal suspend fun YtMusicRepository.resolveVideoUncached(song: Song): Song? {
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
    missingVideoVersions.put(missKey(song.videoId), miss, miss.ttlMs)
    return null
}

/**
 * Search phrasings for the video counterpart, plain ones first.
 *
 * The plain audio-style queries bury some official music videos under
 * uploads and official-source rows on the first Videos page (TWICE's
 * "What is Love?" is the known case), so a video-intent phrasing follows
 * as a fallback. It only runs when the plain queries found no eligible
 * video, leaving tracks that already resolve untouched.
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
    return (plain + official + byLabel).distinct()
}

/**
 * The recording to pair, with a credited artist preferred over a
 * generated Topic or label credit on the audio row.
 */
internal fun videoTargetOf(song: Song): TrackMatcher.Target {
    val target = TrackMatcher.targetOf(song)
    if (!isGeneratedCredit(target.artist)) return target
    val credited = song.artists
        .map { videoSearchArtist(it.name) }
        .firstOrNull { it.isNotBlank() }
    return if (credited == null) target else target.copy(artist = credited)
}

/** Words that mark a credit as a label or distributor, not the artist. */
private val LABEL_WORDS = setOf(
    "entertainment", "records", "recordings", "labels", "label", "smtown",
)

/**
 * Whether [artist] is a YouTube-generated credit: an "Artist - Topic"
 * audio channel, or a label-wording channel. The music video then lives
 * on the official artist or label channel under a different credit, so
 * the credit cannot be searched or matched as the artist.
 */
internal fun isGeneratedCredit(artist: String): Boolean {
    val words = TrackMatcher.normalize(artist)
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
)

/**
 * The eligible video counterpart among search [candidates], or null.
 *
 * Only official music videos qualify; uploads and official-source rows
 * never do, however exact their title and runtime. Choreography and
 * similar official uploads rank below the music video itself, and only
 * stand in when no plain official music video matches.
 */
internal fun bestOfficialVideo(candidates: List<Song>, target: TrackMatcher.Target): Song? {
    val wanted = TrackMatcher.parseTitle(target.title, target.artist)
    val official = candidates.filter { candidate ->
        candidate.isVideo && candidate.isOfficialMusicVideo &&
            packagingWords(candidate, wanted).none { it in NON_MV_PACKAGING }
    }
    val (plain, marked) = official.partition { candidate ->
        NON_MV_MARKERS.none { marker -> candidate.title.contains(marker, ignoreCase = true) }
    }
    return TrackMatcher.best(plain, target)
        ?: generatedCreditMatch(plain, target)
        ?: TrackMatcher.best(marked, target)
        ?: generatedCreditMatch(marked, target)
}

/** Packaging that makes an upload a fan, lyric or cover video, not the MV. */
private val NON_MV_PACKAGING = setOf(
    "lyric", "lyrics", "cover", "karaoke", "fanmade", "fan", "color", "coded",
)

/** Title words beyond the song's own and the channel's: the packaging. */
private fun packagingWords(candidate: Song, wanted: TrackMatcher.TitleParts): List<String> {
    val own = wanted.words.toSet() + TrackMatcher.normalize(candidate.artist)
        .split(Regex("""[^a-z0-9]+"""))
        .filter { it.isNotEmpty() }
    return TrackMatcher.normalize(candidate.title)
        .split(Regex("""[^\p{L}\p{N}]+"""))
        .filter { it.isNotEmpty() && it !in own }
}

/**
 * The official artist/label MV for audio credited to a generated channel.
 *
 * A Topic or label credit never names the MV's channel, so artist
 * agreement is waived only for that class, and only for an official
 * music video whose title, take markers and runtime all line up.
 * Fan, lyric and cover uploads stay out: they are not official music
 * videos, and their packaging is rejected here as well.
 */
private fun generatedCreditMatch(
    candidates: List<Song>,
    target: TrackMatcher.Target,
): Song? {
    if (!isGeneratedCredit(target.artist)) return null
    val wanted = TrackMatcher.parseTitle(target.title, target.artist)
    val wantedSec = target.durationSec ?: return null
    if (wanted.core.isBlank()) return null
    return candidates
        .mapNotNull { candidate ->
            val got = TrackMatcher.parseTitle(candidate.title, candidate.artist)
            if (got.core != wanted.core && !got.core.contains(wanted.core)) {
                return@mapNotNull null
            }
            if (got.versions != wanted.versions) return@mapNotNull null
            if (packagingWords(candidate, wanted).any { it in NON_MV_PACKAGING }) {
                return@mapNotNull null
            }
            val gotSec = TrackMatcher.secondsOf(candidate.durationText)
                ?: return@mapNotNull null
            val drift = kotlin.math.abs(wantedSec - gotSec)
            if (drift > TrackMatcher.DURATION_LIMIT_SEC) return@mapNotNull null
            candidate to drift
        }
        .minByOrNull { it.second }
        ?.first
}

/** The other version of [song] as YouTube Music pairs it. */
internal suspend fun YtMusicRepository.officialVersion(song: Song, wantAudio: Boolean): OfficialVersion {
    if (Innertube.cookie == null) {
        return OfficialVersion.Unavailable(VersionLookupMiss.AUTH_UNAVAILABLE)
    }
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
