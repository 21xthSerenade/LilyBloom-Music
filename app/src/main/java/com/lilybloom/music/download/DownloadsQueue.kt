package com.lilybloom.music.download

import android.os.SystemClock
import android.content.Context
import android.content.Intent
import com.lilybloom.music.data.DebugLog as Log
import androidx.core.content.ContextCompat
import androidx.work.BackoffPolicy
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.ExistingWorkPolicy
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.OutOfQuotaPolicy
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import com.lilybloom.music.data.model.Song
import com.lilybloom.music.data.settings.AppSettings
import kotlinx.coroutines.flow.update
import java.util.concurrent.TimeUnit

internal fun Downloads.persistPendingLocked() {
    if (!isPrefsInitialized) return
    prefs.edit()
        .putString(KEY_PENDING_JOBS, DownloadJobCodec.encode(pendingJobs.values))
        .commit()
    if (pendingJobs.isEmpty()) {
        appContext?.let { context ->
            runCatching { WorkManager.getInstance(context).cancelUniqueWork(RECOVERY_PERIODIC_WORK) }
        }
    }
}

internal fun Downloads.scheduleRecovery(context: Context) {
    runCatching {
        val work = WorkManager.getInstance(context)
        work.enqueueUniqueWork(
            RECOVERY_WORK,
            ExistingWorkPolicy.REPLACE,
            OneTimeWorkRequestBuilder<DownloadRecoveryWorker>()
                .setExpedited(OutOfQuotaPolicy.RUN_AS_NON_EXPEDITED_WORK_REQUEST)
                .setBackoffCriteria(BackoffPolicy.LINEAR, 10, TimeUnit.SECONDS)
                .build(),
        )
        work.enqueueUniquePeriodicWork(
            RECOVERY_PERIODIC_WORK,
            ExistingPeriodicWorkPolicy.KEEP,
            PeriodicWorkRequestBuilder<DownloadRecoveryWorker>(15, TimeUnit.MINUTES).build(),
        )
    }.onFailure { Log.w(TAG, "could not schedule download recovery: ${it.message}") }
}

internal fun Downloads.enqueueNow(app: Context, song: Song, from: String?) {
    val id = song.videoId
    if (alreadyDownloaded(_saved.value, id) { DownloadStore.exists(app, it.toUri()) }) return
    // Already downloaded onto storage that is not reachable right now:
    // fetching a second copy elsewhere would orphan the first when the card
    // comes back, so say why instead.
    val recorded = _saved.value[id]
    if (recorded != null && DownloadStoreSaf.isUnavailable(app, recorded.toUri())) {
        if (_active.value[id] !is DownloadState.Running) {
            DownloadSession.queued(song, from)
            fail(id, "Already downloaded — its storage is unavailable. Reinsert the SD card")
        }
        return
    }
    if (!AppSettings.downloadsAllowedNow && !servableFromCache(id)) {
        val inFlight = _active.value[id]
        if (inFlight !is DownloadState.Queued && inFlight !is DownloadState.Running) {
            DownloadSession.queued(song, from)
            fail(id, WIFI_ONLY_REFUSAL)
        }
        return
    }
    synchronized(lock) {
        if (id in pending || id in running) return
        pending[id] = song
        pendingJobs[id] = PendingDownload.from(song, from)
        persistPendingLocked()
    }
    _active.update { it + (id to DownloadState.Queued) }
    DownloadSession.queued(song, from)
    serviceStartRequestedAtMs = SystemClock.elapsedRealtime()
    scheduleRecovery(app)

    runCatching {
        ContextCompat.startForegroundService(app, Intent(app, DownloadService::class.java))
    }.onFailure {
        serviceStartRequestedAtMs = 0L
        Log.w(TAG, "could not start the download service: ${it.message}")
        synchronized(lock) {
            pending.remove(id)
            pendingJobs.remove(id)
            persistPendingLocked()
        }
        fail(id, "Downloads can't start right now")
    }
}

/** Back to "not downloaded" — used for success, where [saved] takes over. */
internal fun Downloads.clear(videoId: String) {
    synchronized(lock) {
        pendingJobs.remove(videoId)
        persistPendingLocked()
    }
    _active.update { it - videoId }
}

internal fun Downloads.fail(videoId: String, reason: String) {
    synchronized(lock) {
        pendingJobs.remove(videoId)
        persistPendingLocked()
    }
    _active.update { it + (videoId to DownloadState.Failed(reason)) }
    DownloadSession.failed(videoId, reason)
}
