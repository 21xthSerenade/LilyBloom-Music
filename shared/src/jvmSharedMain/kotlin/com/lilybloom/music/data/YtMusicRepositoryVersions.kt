package com.lilybloom.music.data

import com.lilybloom.music.data.DebugLog as Log
import com.lilybloom.music.data.innertube.Innertube
import com.lilybloom.music.data.innertube.InnertubeParser
import com.lilybloom.music.data.model.Account
import com.lilybloom.music.data.model.AccountChannel
import com.lilybloom.music.data.model.isExactArtistMatch
import com.lilybloom.music.data.model.normalizedArtistName
import com.lilybloom.music.data.model.ArtistPage
import com.lilybloom.music.data.model.BrowseType
import com.lilybloom.music.data.model.HomeFeed
import com.lilybloom.music.data.model.HomeShelf
import com.lilybloom.music.data.model.KeyedMix
import com.lilybloom.music.data.model.LibraryPage
import com.lilybloom.music.data.model.LibraryState
import com.lilybloom.music.data.model.LikeStatus
import com.lilybloom.music.data.model.MoodGenreSection
import com.lilybloom.music.data.model.playlistMoves
import com.lilybloom.music.data.model.PlaylistPrivacy
import com.lilybloom.music.data.model.SearchFilter
import com.lilybloom.music.data.model.SearchResult
import com.lilybloom.music.data.model.ShelfItem
import com.lilybloom.music.data.model.Song
import com.lilybloom.music.data.model.SongMenu
import com.lilybloom.music.data.model.UserPlaylist
import com.lilybloom.music.data.model.VersionTimeMap
import com.lilybloom.music.data.model.WatchTarget
import com.lilybloom.music.data.sources.TrackMatcher
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.withContext
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.serialization.json.JsonObject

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
    val target = TrackMatcher.targetOf(song)
    for (query in TrackMatcher.queries(target)) {
        val result = search(query, SearchFilter.VIDEOS)
        result.exceptionOrNull()?.let { failure ->
            if (failure is CancellationException) throw failure
            miss = versionLookupMissFor(failure)
        }
        val candidates = result.getOrNull()
            ?.filterIsInstance<SearchResult.Track>()
            ?.map { it.song }
            .orEmpty()
        val official = candidates.filter { it.isVideo && it.isOfficialMusicVideo }
        TrackMatcher.best(official, target)?.let { match ->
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
