package com.lilybloom.music.data

import coil3.intercept.Interceptor
import coil3.network.HttpException
import coil3.request.ErrorResult
import coil3.request.ImageResult
import com.lilybloom.music.data.model.youTubeThumbnailFallback
import com.lilybloom.music.data.model.youTubeThumbnailMissingKey

/** Falls back to a YouTube video's `hqdefault` when the larger cover is absent. */
class YouTubeThumbnailFallback : Interceptor {
    override suspend fun intercept(chain: Interceptor.Chain): ImageResult {
        val request = chain.request
        val url = request.data as? String ?: return chain.proceed()
        val fallback = youTubeThumbnailFallback(url) ?: return chain.proceed()
        val key = youTubeThumbnailMissingKey(url)
        if (!missing.contains(key)) {
            val result = chain.proceed()
            if (result !is ErrorResult) return result
            // Only a proven absence falls back; a transient failure keeps the
            // larger rendition for the retry path instead of caching a small one.
            if ((result.throwable as? HttpException)?.response?.code != 404) return result
            missing.add(key)
        }
        return chain.withRequest(request.newBuilder().data(fallback).build()).proceed()
    }

    private companion object {
        /** Renditions proven absent, least-recently-used and capped. */
        val missing = MissingRenditions()

        private class MissingRenditions {
            private val entries = object : LinkedHashMap<String, Unit>(16, 0.75f, true) {
                override fun removeEldestEntry(eldest: Map.Entry<String, Unit>) = size > 512
            }

            @Synchronized
            fun contains(key: String): Boolean = entries.containsKey(key)

            @Synchronized
            fun add(key: String) {
                entries[key] = Unit
            }
        }
    }
}
