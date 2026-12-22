package com.lilybloom.music.data

/** The pictures behind the artists in the "Open artist" picker. */
object ArtistPortraits {
    private const val CACHE_SIZE = 64

    private val cache = object : LinkedHashMap<String, String?>(CACHE_SIZE, 0.75f, true) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, String?>): Boolean =
            size > CACHE_SIZE
    }

    /** The portrait already known for [browseId], or null for a miss. */
    fun cached(browseId: String): String? = synchronized(cache) { cache[browseId] }

    /** The artist page's own header image for [browseId], looked up once. */
    suspend fun load(browseId: String): String? {
        synchronized(cache) {
            if (cache.containsKey(browseId)) return cache[browseId]
        }
        val page = YtMusicRepository.artistLanding(browseId)
        val url = if (page.isSuccess) page.getOrNull()?.thumbnailUrl else null
        if (page.isSuccess) {
            synchronized(cache) { cache[browseId] = url }
        }
        return url
    }
}
