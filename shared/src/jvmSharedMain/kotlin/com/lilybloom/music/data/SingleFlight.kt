package com.lilybloom.music.data

import java.util.concurrent.ConcurrentHashMap
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Deferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.async

/**
 * One run per key at a time: concurrent callers share the first run's
 * result instead of repeating its network work. A caller leaving early
 * does not cancel the shared run for the others.
 */
class SingleFlight<K, V> {

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val inFlight = ConcurrentHashMap<K, Deferred<V>>()

    suspend fun run(key: K, block: suspend () -> V): V {
        inFlight[key]?.let { return it.await() }
        val walk = scope.async(start = CoroutineStart.LAZY) { block() }
        val running = inFlight.putIfAbsent(key, walk)
        if (running != null) {
            walk.cancel()
            return running.await()
        }
        walk.invokeOnCompletion { inFlight.remove(key, walk) }
        walk.start()
        return walk.await()
    }
}
