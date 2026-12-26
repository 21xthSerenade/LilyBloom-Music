package com.lilybloom.music.data

import com.lilybloom.music.data.DebugLog as Log
import com.lilybloom.music.data.innertube.Innertube
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

internal suspend fun <T> YtMusicRepository.call(label: String, block: suspend () -> T): Result<T> =
    withContext(Dispatchers.IO) {
        runCatching { block() }.recoverCatching { failure ->
            val rejected = failure.message?.contains("401") == true ||
                failure.message?.contains("403") == true ||
                failure.message?.contains("rejected", true) == true
            if (!rejected || Innertube.cookie == null) throw failure
            Log.w(TAG, "$label rejected; refreshing active session context once")
            Innertube.refreshSessionScope()
            block()
        }
            .onFailure { if (it is CancellationException) throw it }
            .onSuccess { Log.d(TAG, "$label ok") }
            .onFailure { Log.w(TAG, "$label failed: ${it.message}") }
    }
