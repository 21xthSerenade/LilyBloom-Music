package com.lilybloom.music.data.scrobbling

import android.content.Context
import androidx.work.CoroutineWorker
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import com.lilybloom.music.data.DebugLog as Log
import java.io.IOException

/** WorkManager's wake-up call for a queue that still has listens in it. */
class ScrobbleRetryWorker(
    appContext: Context,
    params: WorkerParameters,
) : CoroutineWorker(appContext, params) {
    override suspend fun doWork(): Result {
        ScrobbleRetry.install(applicationContext)
        return try {
            ScrobbleRetry.flush()
            if (ScrobbleRetry.pendingCount() > 0) Result.retry() else Result.success()
        } catch (cancellation: kotlinx.coroutines.CancellationException) {
            throw cancellation
        } catch (failure: IOException) {
            Result.retry()
        }
    }
}
