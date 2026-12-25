package com.lilybloom.music.ui.player

import android.content.Context
import androidx.media3.common.util.UnstableApi
import androidx.media3.datasource.DataSource
import androidx.media3.datasource.cache.CacheDataSource
import androidx.media3.datasource.cache.CacheKeyFactory
import com.lilybloom.music.playback.AudioCache
import java.io.File

/** Music-video bytes share the song cache pool and its size limit. */
@UnstableApi
internal object MusicVideoCache {
    @Synchronized
    fun init(context: Context) {
        val legacy = File(context.applicationContext.noBackupFilesDir, "music_video_cache")
        if (legacy.exists()) legacy.deleteRecursively()
    }

    fun dataSourceFactory(
        upstream: DataSource.Factory,
        videoId: String,
        height: Int,
        segmented: Boolean = true,
    ): DataSource.Factory {
        val diskCache = AudioCache.sharedCache() ?: return upstream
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
