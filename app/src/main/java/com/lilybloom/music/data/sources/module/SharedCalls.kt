package com.lilybloom.music.data.sources.module

import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Deferred
import kotlinx.coroutines.async
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import java.util.concurrent.ConcurrentHashMap

/** One in-flight-or-recent answer per key, shared by everyone who asks for it. */
internal class SharedCalls<T>(
    private val ttlMs: Long,
    private val scope: CoroutineScope,
    /** Where a reuse is reported, so a log still shows one line per question asked. */
    private val log: (String) -> Unit = {},
    private val now: () -> Long = System::currentTimeMillis,
) {

    /** The work behind one key, and when it was started. */
    private class Pending<T>(val work: Deferred<Result<T>>, val startedAtMs: Long)

    private val entries = ConcurrentHashMap<String, Pending<T>>()

    /** Held across the lookup *and* the insert. */
    private val lock = Mutex()

    suspend fun get(key: String, describe: () -> String, produce: suspend () -> Result<T>): Result<T> {
        val entry = lock.withLock {
            val live = entries[key]?.takeIf { it.work.isActive || now() - it.startedAtMs < ttlMs }
            if (live != null) {
                log(describe() + if (live.work.isActive) " — ALREADY RUNNING" else " — CACHE HIT")
                live
            } else {
                if (entries.size >= MAX_ENTRIES) prune()
                Pending(scope.async { produce() }, now()).also { entries[key] = it }
            }
        }
        return entry.work.await().also { result ->
            if (result.isFailure) entries.remove(key, entry)
        }
    }

    /** Everything held, dropped — the configuration it was all about is gone. */
    fun clear() = entries.clear()

    /** Drops answers that have already completed while preserving work still in flight. */
    fun clearCompleted() {
        entries.entries.removeIf { !it.value.work.isActive }
    }

    /** For tests and diagnostics: how many answers are being held. */
    internal fun size() = entries.size

    private fun prune() {
        val at = now()
        entries.entries.removeIf { !it.value.work.isActive && at - it.value.startedAtMs >= ttlMs }
        if (entries.size >= MAX_ENTRIES) {
            entries.entries
                .filterNot { it.value.work.isActive }
                .minByOrNull { it.value.startedAtMs }
                ?.let { entries.remove(it.key, it.value) }
        }
    }

    private companion object {
        /** How many answers to hold. */
        const val MAX_ENTRIES = 128
    }
}
