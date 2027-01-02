package com.lilybloom.music.playback

import android.net.Uri
import androidx.annotation.OptIn
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.setValue
import androidx.media3.common.MediaItem
import androidx.media3.common.util.UnstableApi
import androidx.media3.datasource.DataSource
import androidx.media3.datasource.DataSpec
import androidx.media3.datasource.TransferListener
import com.lilybloom.music.data.TrackLog
import com.lilybloom.music.data.listentogether.ListenTogether
import com.lilybloom.music.data.model.Song
import com.lilybloom.music.data.model.withAudioArtworkHierarchy
import com.lilybloom.music.data.settings.AppSettings
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeoutOrNull

/** "Replace music videos with tracks": a music video is heard as its catalogue song. */
object MusicOnlyPlayback {

    private const val TAG = "LilyBloom Music"

    /** How long a row waits for its audio version before playing the original music video. */
    const val ANSWER_TIMEOUT_MS = 15_000L

    /** How long YouTube's audio answer waits for a slower addon match before it wins. */
    const val ADDON_PREFERENCE_WINDOW_MS = 400L

    /** The hold's own limit, past [ANSWER_TIMEOUT_MS]: nothing may wait on the service forever. */
    private const val HOLD_LIMIT_MS = ANSWER_TIMEOUT_MS + 5_000L

    /** Videos the listener switched to by hand from the player, which stay videos. */
    private val kept = MutableStateFlow<Set<String>>(emptySet())

    /** Videos playing as themselves for now, because no audio version was found. */
    private val settled = MutableStateFlow<Set<String>>(emptySet())

    /** Bumped whenever [kept] or [settled] changes. */
    private var decisions by mutableIntStateOf(0)

    /** Emits whenever a video's picture verdict may have changed, for callers outside Compose. */
    val pictureChanges: Flow<Unit> = combine(kept, settled) { _, _ -> }

    private fun decide(change: () -> Unit) {
        change()
        decisions++
    }

    /** Never in a party, where everyone hears the one cut — see [ListenTogether]. */
    fun isActive(): Boolean =
        AppSettings.preferMusicOnly.value && !ListenTogether.state.value.inParty

    /** Whether [videoId], a music video, shows its picture rather than its artwork. */
    fun showsPicture(videoId: String): Boolean =
        decisions >= 0 && (!isActive() || videoId in kept.value || videoId in settled.value)

    /** Whether this playback URI is a music video still owed its answer. */
    fun holds(uri: Uri): Boolean {
        if (uri.scheme != "lilybloom" || uri.authority != "watch") return false
        if (uri.getQueryParameter("m") != "1") return false
        if (uri.getQueryParameter(DIRECT_YOUTUBE_PARAMETER) == "1") return false
        val videoId = mediaIdIn(uri) ?: return false
        return isActive() && videoId !in kept.value && videoId !in settled.value
    }

    /** A download has no `lilybloom` URI, so it is never converted: it is what's on the device. */
    fun wants(item: MediaItem): Boolean = item.localConfiguration?.uri?.let(::holds) == true

    /** [videoId] plays as itself: no audio version, or none in time. */
    fun settle(videoId: String) = decide { settled.update { it + videoId } }

    /** A later play asks again, as a failed lookup may only have been the network. */
    fun forgetExcept(videoIds: Set<String>) = decide { settled.update { it intersect videoIds } }

    /** The listener switched to [videoId] by hand. */
    fun keep(videoId: String) = decide { kept.update { it + videoId } }

    /** The listener switched away from [videoId] by hand. */
    fun letGo(videoId: String) = decide { kept.update { it - videoId } }

    /** The setting changed, so nothing decided under the old value stands. */
    fun reset() = decide {
        kept.value = emptySet()
        settled.value = emptySet()
    }

    private suspend fun awaitAnswer(videoId: String) {
        withTimeoutOrNull(HOLD_LIMIT_MS) {
            combine(
                AppSettings.preferMusicOnly,
                ListenTogether.state,
                kept,
                settled,
            ) { on, party, keptNow, settledNow ->
                !on || party.inParty || videoId in keptNow || videoId in settledNow
            }.first { it }
        }
    }

    /** [upstream], except that a music video owed its answer does not open until it has one. */
    @OptIn(UnstableApi::class)
    fun holdingFactory(upstream: DataSource.Factory): DataSource.Factory = DataSource.Factory {
        val inner = upstream.createDataSource()
        object : DataSource {
            override fun addTransferListener(transferListener: TransferListener) =
                inner.addTransferListener(transferListener)

            override fun open(dataSpec: DataSpec): Long {
                if (holds(dataSpec.uri)) {
                    mediaIdIn(dataSpec.uri)?.let { videoId ->
                        TrackLog.d(TAG, "holding music video for its audio version", about = videoId)
                        runBlocking { awaitAnswer(videoId) }
                    }
                }
                return inner.open(dataSpec)
            }

            override fun read(buffer: ByteArray, offset: Int, length: Int): Int =
                inner.read(buffer, offset, length)

            override fun getUri(): Uri? = inner.uri

            override fun getResponseHeaders(): Map<String, List<String>> = inner.responseHeaders

            override fun close() = inner.close()
        }
    }
}

/** This audio version, standing in [video]'s place in the queue. */
fun Song.asMusicOnlyOf(video: Song): Song = withAudioArtworkHierarchy(video).copy(
    isVideoOrigin = false,
    durationText = durationText ?: video.durationText,
    artistId = artistId ?: video.artistId,
    artists = artists.ifEmpty { video.artists },
    albumId = albumId ?: video.albumId,
    albumName = albumName ?: video.albumName,
    isExplicit = isExplicit ?: video.isExplicit,
    // Playlist-slot identity belongs to the queue entry being replaced.
    setVideoId = video.setVideoId ?: setVideoId,
    feedbackToken = video.feedbackToken ?: feedbackToken,
    queueTier = video.queueTier,
    queueEntryId = video.queueEntryId,
    radioName = video.radioName,
    playbackSource = video.playbackSource,
    playbackSourceType = video.playbackSourceType,
    playbackSourceId = video.playbackSourceId,
)
