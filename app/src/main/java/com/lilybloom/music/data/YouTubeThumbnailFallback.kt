package com.lilybloom.music.data

import coil3.intercept.Interceptor
import coil3.network.HttpException
import coil3.request.ErrorResult
import coil3.request.ImageResult
import com.lilybloom.music.data.model.youTubeThumbnailFallback
import java.util.concurrent.ConcurrentHashMap

/** Falls back to a YouTube video's `hqdefault` when the larger cover
 * [artworkAt][com.lilybloom.music.data.model.artworkAt] asked for isn't there. */
class YouTubeThumbnailFallback : Interceptor {
    override suspend fun intercept(chain: Interceptor.Chain): ImageResult {
        val request = chain.request
        val url = request.data as? String ?: return chain.proceed()
        val fallback = youTubeThumbnailFallback(url) ?: return chain.proceed()
        if (url !in missing) {
            val result = chain.proceed()
            if (result !is ErrorResult) return result
            // Only YouTube saying the size doesn't exist is worth remembering.
            // A dropped connection falls back this once, and the large copy is
            // tried again next time rather than given up on until a restart.
            if ((result.throwable as? HttpException)?.response?.code == 404) missing.add(url)
        }
        return chain.withRequest(request.newBuilder().data(fallback).build()).proceed()
    }

    private companion object {
        val missing: MutableSet<String> = ConcurrentHashMap.newKeySet()
    }
}
