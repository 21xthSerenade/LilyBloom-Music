package com.lilybloom.music.data

import android.content.Context
import android.util.Log
import coil3.Extras
import coil3.SingletonImageLoader
import coil3.decode.DataSource
import coil3.getExtra
import coil3.intercept.Interceptor
import coil3.memory.MemoryCache
import coil3.request.ErrorResult
import coil3.request.ImageRequest
import coil3.request.ImageResult
import coil3.request.SuccessResult
import com.lilybloom.music.data.model.PLAYER_ART_MEMORY_CACHE_KEY_EXTRA
import com.lilybloom.music.data.model.PLAYER_ART_PX
import java.util.ArrayDeque
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

/** Neighbour artwork, fetched before it is drawn. */
object ArtworkPrefetch {

    /** Marks a request as a prefetch for [ArtworkGateInterceptor]. */
    internal val PREFETCH_KEY = Extras.Key<Boolean>(default = false)

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    /** `url|px` already fetched or in flight, oldest first. */
    private val seen = LinkedHashSet<String>()

    /** Warms [urls] (already sized by the caller through the artwork ladder) at [px]. */
    fun enqueue(context: Context, urls: List<String?>, px: Int): Job {
        val wanted = urls.filterNotNull().filter { it.isNotBlank() }.distinct()
        return scope.launch {
            val loader = SingletonImageLoader.get(context)
            for (url in wanted) {
                val key = "$url|$px"
                val fresh = synchronized(seen) {
                    if (!seen.add(key)) {
                        false
                    } else {
                        while (seen.size > MAX_REMEMBERED) {
                            seen.remove(seen.first())
                        }
                        true
                    }
                }
                if (!fresh) continue
                val request = ImageRequest.Builder(context)
                    .data(url)
                    .size(px)
                    .apply {
                        extras.set(PREFETCH_KEY, true)
                        if (px == PLAYER_ART_PX) {
                            memoryCacheKeyExtra(
                                PLAYER_ART_MEMORY_CACHE_KEY_EXTRA,
                                px.toString(),
                            )
                        }
                    }
                    .build()
                val result = runCatching { loader.execute(request) }.getOrNull()
                if (result !is SuccessResult) {
                    synchronized(seen) { seen.remove(key) }
                }
            }
        }
    }

    private const val MAX_REMEMBERED = 512
}
