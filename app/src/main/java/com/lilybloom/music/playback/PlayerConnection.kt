package com.lilybloom.music.playback

import android.content.ComponentName
import android.net.Uri
import android.os.Bundle
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.Stable
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import androidx.core.content.ContextCompat
import androidx.core.net.toUri
import androidx.core.os.bundleOf
import androidx.media3.common.MediaItem
import androidx.media3.common.MediaMetadata
import androidx.media3.common.Player
import androidx.media3.common.Timeline
import androidx.media3.session.MediaController
import androidx.media3.session.SessionCommand
import androidx.media3.session.SessionResult
import androidx.media3.session.SessionToken
import com.lilybloom.music.data.model.ArtistRef
import com.lilybloom.music.data.model.NOTIFICATION_ART_PX
import com.lilybloom.music.data.model.PlaybackSourceType
import com.lilybloom.music.data.model.QueueEntryIdentity
import com.lilybloom.music.data.model.QueueTier
import com.lilybloom.music.data.model.Song
import com.lilybloom.music.data.model.artworkAt
import com.lilybloom.music.data.model.youTubeThumbnailFallback
import com.lilybloom.music.data.sources.SourceKind
import com.lilybloom.music.data.sources.SourceRegistry
import com.lilybloom.music.data.sources.SourceResolver
import com.lilybloom.music.data.sources.TrackMatcher
import com.lilybloom.music.download.Downloads
import com.lilybloom.music.ui.rememberIsForeground
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.guava.await
import kotlinx.coroutines.withContext
import java.io.File
import java.util.Locale

/**
 * Duration reads: every tick until this song's own duration has settled,
 * then once a second. A positive value left by the previous song is not
 * settled, so a track change never waits out the slow cadence.
 */
internal fun shouldReadDuration(tick: Int, durationMs: Long, settledForSong: Boolean): Boolean =
    durationMs <= 0L || !settledForSong || tick % 10 == 0

internal val queueSnapshotRefreshRevision = mutableLongStateOf(0L)
internal val queueTierOverrides = mutableStateMapOf<Pair<String, String>, QueueTier>()

private class QueueSnapshotRefreshListener : MediaController.Listener {
    var lastQueueRefreshRevision = Long.MIN_VALUE
    var ready = false

    override fun onExtrasChanged(controller: MediaController, extras: Bundle) {
        if (!ready) return
        val revision = extras.getLong(EXTRA_QUEUE_REFRESH_REVISION, Long.MIN_VALUE)
        val entryId = extras.getString(EXTRA_QUEUE_REFRESH_ENTRY_ID)
        val mediaId = extras.getString(EXTRA_QUEUE_REFRESH_MEDIA_ID)
        val tier = extras.getString(EXTRA_QUEUE_REFRESH_TIER)
            ?.let { runCatching { QueueTier.valueOf(it) }.getOrNull() }
        if (revision <= lastQueueRefreshRevision || entryId == null ||
            mediaId == null || tier == null
        ) return
        lastQueueRefreshRevision = revision
        queueTierOverrides[mediaId to entryId] = tier
        while (queueTierOverrides.size > 512) {
            queueTierOverrides.remove(queueTierOverrides.keys.firstOrNull() ?: break)
        }
        queueSnapshotRefreshRevision.longValue++
    }
}

/** Snapshot of playback state, driven by the MediaController. */
data class PlayerState(
    val song: Song? = null,
    val isPlaying: Boolean = false,
    /** The playhead. */
    val position: ReadOnlyPlaybackPosition = PlaybackPosition(),
    /** Left here rather than moved alongside the position: it settles once per track. */
    val durationMs: Long = 0L,
    val error: String? = null,
    /** True while ExoPlayer is buffering — including our own stream-URL resolution. */
    val isLoading: Boolean = false,
    /** Buffered share of the current item, 0..100, straight from the player. */
    val bufferedPercentage: Int = 0,
    val repeatMode: Int = Player.REPEAT_MODE_OFF,
    val queue: List<Song> = emptyList(),
    val queueIndex: Int = 0,
    /** Whether the queue has somewhere to go either side of the current track. */
    val hasPrevious: Boolean = false,
    val hasNext: Boolean = false,
    /** True while the current item is the replacement installed by a quality upgrade. */
    val isQualityUpgraded: Boolean = false,
    /** Repeat mode for the queue view, after the session's AutoPlay edit reaches its mirror. */
    val queueRepeatMode: Int = Player.REPEAT_MODE_OFF,
    val queuePresentationPending: Boolean = false,
)

internal fun resolveQueueRepeatMode(previous: Int, controller: Int, confirmed: Int?, timelineMatches: Boolean): Int {
    if (confirmed == null) return controller
    return if (timelineMatches) confirmed else previous
}

/** Binds to [PlaybackService] for the lifetime of the composition. */
@Composable
fun rememberMediaController(): MediaController? {
    val context = LocalContext.current
    var controller by remember { mutableStateOf<MediaController?>(null) }
    val listener = remember(context) { QueueSnapshotRefreshListener() }

    DisposableEffect(context) {
        val token = SessionToken(context, ComponentName(context, PlaybackService::class.java))
        val future = MediaController.Builder(context, token)
            .setListener(listener)
            .buildAsync()
        future.addListener(
            {
                val connected = runCatching { future.get() }.getOrNull()
                if (connected != null) {
                    listener.lastQueueRefreshRevision = connected.sessionExtras
                        .getLong(EXTRA_QUEUE_REFRESH_REVISION, Long.MIN_VALUE)
                    listener.ready = true
                }
                controller = connected
            },
            ContextCompat.getMainExecutor(context),
        )
        onDispose {
            MediaController.releaseFuture(future)
            controller = null
        }
    }
    return controller
}
