package com.lilybloom.music.download

import android.content.Context
import com.lilybloom.music.data.DebugLog as Log
import com.lilybloom.music.data.model.Song
import com.lilybloom.music.data.settings.AppSettings
import com.lilybloom.music.playback.AudioCache
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.withContext

/** The next track to fetch, or null when the queue is empty. */
internal fun Downloads.takeNext(): Song? = synchronized(lock) {
    val entry = pending.entries.firstOrNull() ?: return null
    pending.remove(entry.key)
    running[entry.key] = null
    entry.value
}

/** Attach the job fetching [videoId], unless it has been cancelled meanwhile. */
internal fun Downloads.onRunning(videoId: String, job: Job) {
    val cancelled = synchronized(lock) {
        if (videoId !in running) return@synchronized true
        running[videoId] = job
        false
    }
    if (cancelled) job.cancel()
}

/** [videoId] is finished, one way or another, and no longer holds a worker. */
internal fun Downloads.onIdle(videoId: String) {
    synchronized(lock) { running.remove(videoId) }
}

/** Whether anything is still queued or in flight — see [DownloadService]'s workers. */
internal fun Downloads.busy(): Boolean = synchronized(lock) { pending.isNotEmpty() || running.isNotEmpty() }

/** The service is gone, so nothing is running any more. */
internal fun Downloads.onStopped(context: Context) {
    val (recoverable, abandoned) = synchronized(lock) {
        val ids = LinkedHashSet(pending.keys)
        ids += running.keys
        pending.clear()
        running.clear()
        val durable = recoverableDownloads(ids, pendingJobs)
        durable.forEach { job -> pending[job.videoId] = job.toSong() }
        durable to (ids - durable.map { it.videoId }.toSet())
    }
    if (recoverable.isNotEmpty()) {
        recoverable.forEach { job ->
            _active.update { it + (job.videoId to DownloadState.Queued) }
            DownloadSession.queued(job.toSong(), job.from)
        }
        scheduleRecovery(context.applicationContext)
        Log.d(TAG, "kept ${recoverable.size} interrupted download(s) for recovery")
    }
    abandoned.forEach { fail(it, "Download stopped — tap to retry") }
}

/** Fetch one track, start to finish. */
internal suspend fun Downloads.run(context: Context, song: Song) = withContext(Dispatchers.IO) {
    val id = song.videoId
    _active.update { it + (id to DownloadState.Running(0f)) }
    DownloadSession.running(id, 0f)

    try {
        val plan = prepare(context, song)
        DownloadSession.retitle(id, plan.track)
        transfer(context, song, plan)
    } catch (e: CancellationException) {
        clear(id)
        throw e
    } catch (e: Exception) {
        Log.w(TAG, "download failed for $id: ${e.message}", e)
        fail(id, e.friendly())
    }
}

/** Everything that has to be known before a byte can be asked for. */
internal suspend fun Downloads.prepare(context: Context, song: Song): Downloads.Prepared = withContext(Dispatchers.IO) {
    val track = song
    val quality = AppSettings.downloadQuality.value

    LOSSLESS_EXTENSIONS.firstNotNullOfOrNull { extension ->
        DownloadStore.existing(context, DownloadStore.fileNameFor(track, extension))
    }?.takeIf { uri -> isOwnedDownload(song.videoId, uri.toString(), _saved.value) }?.let { uri ->
        return@withContext Downloads.Prepared(song.videoId, track, route = null, alreadyAt = uri)
    }

    if (fromCache.remove(song.videoId)) {
        AudioCache.completeCopyOf(song.videoId)?.let(::cachedRoute)?.let { route ->
            Log.d(TAG, "downloading ${song.videoId} from the song cache as .${route.extension}")
            return@withContext Downloads.Prepared(song.videoId, track, route = route, alreadyAt = null)
        }
    }
    DownloadTestRoute.routeFor(context, track)?.let { route ->
        return@withContext Downloads.Prepared(song.videoId, track, route = route, alreadyAt = null)
    }
    val route = try {
        routeFor(context, track, quality)
    } catch (e: CancellationException) {
        throw e
    } catch (e: Exception) {
        AudioCache.completeCopyOf(song.videoId)?.let(::cachedRoute)
            ?.also { Log.w(TAG, "${song.videoId} could not be fetched (${e.message}); saving the cached copy") }
            ?: throw e
    }
    Log.d(TAG, "downloading ${song.videoId} as .${route.extension} (${route.describe}, ${quality.label})")
    Downloads.Prepared(song.videoId, track, route = route, alreadyAt = null)
}

/** A file's average bitrate from its size and running time, when both are known. */
internal fun Downloads.estimatedKbps(totalBytes: Long?, durationSec: Int?): Int? {
    if (totalBytes == null || durationSec == null || durationSec <= 0) return null
    return (totalBytes * 8 / 1000 / durationSec).toInt().takeIf { it > 0 }
}

/** A failure a user can read. */
private fun Exception.friendly(): String = storageFailureMessage(this) ?: when {
    (this is IllegalStateException || this is IllegalArgumentException) &&
        !message.isNullOrBlank() -> message!!
    else -> "Download failed — check your connection"
}

/** How long the source lookup may hold a download up before it goes to YouTube regardless. */
internal const val SOURCE_LOOKUP_MS = 85_000L

/** How far past [SOURCE_LOOKUP_MS] the outer backstop in [fromSources] waits. */
internal const val LOOKUP_BACKSTOP_MS = 15_000L

/** The extensions a file in Music can carry that say, on their own. */
private val LOSSLESS_EXTENSIONS = listOf("flac", "wav")

/** Why a download didn't start, when the reason is a setting rather than a fault. */
internal const val WIFI_ONLY_REFUSAL = "Downloads are set to Wi-Fi only"
