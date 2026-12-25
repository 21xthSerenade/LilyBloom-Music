package com.lilybloom.music.ui.player

import android.content.Context
import androidx.media3.common.util.UnstableApi
import androidx.media3.database.StandaloneDatabaseProvider
import androidx.media3.datasource.DataSource
import androidx.media3.datasource.cache.CacheDataSource
import androidx.media3.datasource.cache.CacheKeyFactory
import androidx.media3.datasource.cache.LeastRecentlyUsedCacheEvictor
import androidx.media3.datasource.cache.SimpleCache
import java.io.File

/** Disk cache for music-video picture bytes, keyed by stable video identity. */
@UnstableApi
internal object MusicVideoCache {
    private const val CACHE_LIMIT_BYTES = 300L * 1024 * 1024
    private var cache: SimpleCache? = null

    @Synchronized
    fun init(context: Context) {
        if (cache != null) return
        val app = context.applicationContext
        cache = runCatching {
            SimpleCache(
                File(app.noBackupFilesDir, "music_video_cache"),
                LeastRecentlyUsedCacheEvictor(CACHE_LIMIT_BYTES),
                StandaloneDatabaseProvider(app),
            )
        }.getOrNull()
    }

    fun dataSourceFactory(
        upstream: DataSource.Factory,
        videoId: String,
        height: Int,
        segmented: Boolean = true,
    ): DataSource.Factory {
        val diskCache = cache ?: return upstream
        val keyFactory = CacheKeyFactory { spec ->
            val uri = spec.uri
            val segment = if (segmented) {
                listOfNotNull(
                    uri.lastPathSegment?.takeIf { it.isNotBlank() },
                    uri.getQueryParameter("itag")?.let { "itag$it" },
                    uri.getQueryParameter("sq")?.let { "sq$it" },
                ).joinToString("-").ifBlank { "stream" }
            } else {
                uri.getQueryParameter("itag")?.let { "itag$it" } ?: "stream"
            }
            "music-video:$videoId:${height}p:$segment"
        }
        return CacheDataSource.Factory()
            .setCache(diskCache)
            .setUpstreamDataSourceFactory(upstream)
            .setCacheKeyFactory(keyFactory)
            .setFlags(CacheDataSource.FLAG_IGNORE_CACHE_ON_ERROR)
    }
}
