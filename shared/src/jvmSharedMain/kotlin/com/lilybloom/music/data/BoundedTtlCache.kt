package com.lilybloom.music.data

/** Least-recently-used cache with a hard size cap and per-entry expiry. */
class BoundedTtlCache<K, V>(
    private val maxEntries: Int,
    private val nowMs: () -> Long = System::currentTimeMillis,
) {
    private class Entry<V>(val value: V, val expiresAtMs: Long)

    private val entries = object : LinkedHashMap<K, Entry<V>>(16, 0.75f, true) {
        override fun removeEldestEntry(eldest: Map.Entry<K, Entry<V>>) = size > maxEntries
    }

    init {
        require(maxEntries > 0) { "maxEntries must be positive" }
    }

    @Synchronized
    fun get(key: K): V? {
        val entry = entries[key] ?: return null
        if (nowMs() >= entry.expiresAtMs) {
            entries.remove(key)
            return null
        }
        return entry.value
    }

    @Synchronized
    fun put(key: K, value: V, ttlMs: Long) {
        if (ttlMs <= 0L) {
            entries.remove(key)
            return
        }
        entries[key] = Entry(value, nowMs() + ttlMs)
    }

    @Synchronized
    fun remove(key: K) {
        entries.remove(key)
    }

    @Synchronized
    fun clear() {
        entries.clear()
    }

    @Synchronized
    fun size(): Int {
        val now = nowMs()
        entries.entries.removeAll { now >= it.value.expiresAtMs }
        return entries.size
    }
}

/** Why a version lookup came back empty, and how long that answer may be reused. */
enum class VersionLookupMiss(val ttlMs: Long) {
    /**
     * A completed search found no counterpart. Search ranking moves,
     * so a miss is only trusted briefly before asking again.
     */
    NOT_FOUND(15 * 60_000L),

    /** Signed out or rejected: pairing data was unavailable, not absent. */
    AUTH_UNAVAILABLE(5 * 60_000L),

    /** Network, timeout, rate limit, or parser failure: retry soon. */
    TRANSIENT(60_000L),
}

/** Classifies a lookup failure message; cancellation is handled by callers. */
fun versionLookupMissFor(failure: Throwable?): VersionLookupMiss {
    val message = failure?.message.orEmpty()
    return when {
        failure == null -> VersionLookupMiss.NOT_FOUND
        message.contains("401") || message.contains("403") ||
            message.contains("unauthorized", ignoreCase = true) ||
            message.contains("forbidden", ignoreCase = true) ||
            message.contains("sign in", ignoreCase = true) ||
            message.contains("signed out", ignoreCase = true) ->
            VersionLookupMiss.AUTH_UNAVAILABLE
        else -> VersionLookupMiss.TRANSIENT
    }
}
