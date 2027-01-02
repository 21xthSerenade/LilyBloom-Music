package com.lilybloom.music.ui.player

import android.content.Context
import android.net.Uri
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi
import androidx.media3.datasource.DataSource
import com.lilybloom.music.playback.AudioCache
import com.lilybloom.music.data.YtMusicRepository
import com.lilybloom.music.data.model.SearchFilter
import com.lilybloom.music.data.model.SearchResult
import com.lilybloom.music.data.model.Song
import com.lilybloom.music.data.sources.SourceRegistry
import com.lilybloom.music.data.sources.TrackMatcher
import java.util.concurrent.ConcurrentHashMap
import androidx.media3.exoplayer.ExoPlayer
import kotlin.coroutines.resume
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull


/** Marks the song's own items for [RoutingSourceFactory]. */
internal object SongAudio

/** Where the share video's audio is read from, and which stretches of it. */
internal class ShareAudio(
    /** Null for a device file, read through the plain chain. */
    val factory: DataSource.Factory?,
    val uri: Uri,
    val timeline: ShareTimeline,
)

/** Where a song's audio is read from, for the lyric video preview and the export alike, so the
 * segment heard while editing is the segment the file carries: a device file directly — the very
 * recording the lyrics were timed against. */
internal suspend fun lyricSongAudioFor(song: Song): Pair<DataSource.Factory?, Uri>? {
    song.localUri?.takeIf { it.isNotBlank() }?.let { return null to Uri.parse(it) }
    val id = youTubeIdOf(song) ?: return null
    return AudioCache.opusShareSource(id)
}

private suspend fun youTubeIdOf(song: Song): String? {
    val key = song.videoId
    if (key.isBlank()) return null
    val local = key.startsWith("content://") || key.startsWith("file://")
    if (!local && SourceRegistry.parseTrackKey(key) == null) return key
    youTubeMatches[key]?.let { return it }
    val target = TrackMatcher.targetOf(song).copy(isVideo = false)
    if (target.title.isBlank()) return null
    return withContext(Dispatchers.IO) {
        for (query in TrackMatcher.queries(target)) {
            val candidates = runCatching { YtMusicRepository.search(query, SearchFilter.SONGS).getOrNull() }
                .getOrNull()
                ?.filterIsInstance<SearchResult.Track>()
                ?.map { it.song }
                .orEmpty()
            val match = TrackMatcher.best(candidates, target) ?: continue
            youTubeMatches[key] = match.videoId
            return@withContext match.videoId
        }
        null
    }
}

/** Addon and JioSaavn rows already matched to YouTube, so a second export doesn't search again. */
private val youTubeMatches = ConcurrentHashMap<String, String>()

/** The clip's length, read off a muted player that is released straight after. */
@androidx.annotation.OptIn(UnstableApi::class)
internal suspend fun probeLengthMs(context: Context, url: String): Long? = withContext(Dispatchers.Main) {
    val player = ExoPlayer.Builder(context).build()
    try {
        withTimeoutOrNull(PROBE_TIMEOUT_MS) {
            suspendCancellableCoroutine { cont ->
                player.addListener(object : Player.Listener {
                    override fun onPlaybackStateChanged(state: Int) {
                        if (state == Player.STATE_READY && cont.isActive) {
                            cont.resume(player.duration.takeIf { it != C.TIME_UNSET && it > 0 })
                        }
                    }

                    override fun onPlayerError(error: PlaybackException) {
                        if (cont.isActive) cont.resume(null)
                    }
                })
                player.volume = 0f
                player.setMediaItem(MediaItem.fromUri(url))
                player.prepare()
            }
        }
    } finally {
        player.release()
    }
}
