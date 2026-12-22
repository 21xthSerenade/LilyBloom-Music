package com.lilybloom.music.data

/** The pictures behind the artists in the "Open artist" picker.
 * [com.lilybloom.music.data.model.Song.artists] carries names and channels but no pictures, so the
 * picker asks each artist's own page for its header image the first time that artist is offered. */
object ArtistPortraits {
    private const val CACHE_SIZE = 64

    private val cache = object : LinkedHashMap<String, String?>(CACHE_SIZE, 0.75f, true) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, String?>): Boolean =
            size > CACHE_SIZE
    }

    /** The portrait already known for [browseId], or null for a miss. */
    fun cached(browseId: String): String? = synchronized(cache) { cache[browseId] }

    /** The artist page's own header image for [browseId], looked up once. Returns null when the
     * page has no image, the lookup fails, or it is already known to have none. Never throws: the
     * picker draws a placeholder while this is missing. */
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
