package com.lilybloom.music.ui.player

import android.content.Context
import androidx.media3.common.util.UnstableApi
import androidx.media3.datasource.DataSource
import androidx.media3.datasource.cache.CacheDataSource
import androidx.media3.datasource.cache.CacheKeyFactory
import com.lilybloom.music.data.settings.AppSettings
import com.lilybloom.music.playback.AudioCache
import java.io.File

/** Music-video bytes share the song cache pool under an explicit quota. */
@UnstableApi
internal object MusicVideoCache {
    @Synchronized
    fun init(context: Context) {
        val legacy = File(context.applicationContext.noBackupFilesDir, "music_video_cache")
        if (legacy.exists()) legacy.deleteRecursively()
    }

    /**
     * Evicts oldest other videos until video bytes fit the quota. The active
     * video is kept even if it alone exceeds it; the next load evicts it.
     * Call off the main thread.
     */
    /** Last eviction scan; the pool evictor still bounds total bytes. */
    @Volatile
    private var lastEvictAtMs = 0L

    @Volatile
    private var lastEvictQuota = -1L

    fun evictOverQuota(activeVideoId: String) {
        val diskCache = AudioCache.sharedCache() ?: return
        val quota = VideoLifecyclePolicy.videoCacheQuotaBytes(
            AppSettings.audioCacheLimitBytes.value,
        )
        // Scanning every cache key on each load stalls rapid skips; the
        // sub-quota may overshoot briefly, the pool cap never does. A
        // shrunken quota always rescans.
        val now = System.currentTimeMillis()
        if (quota >= lastEvictQuota && now - lastEvictAtMs < EVICT_THROTTLE_MS) {
            return
        }
        lastEvictAtMs = now
        lastEvictQuota = quota
        runCatching {
            val keepPrefix = "music-video:$activeVideoId:"
            val entries = ArrayList<Triple<String, Long, Long>>()
            var activeBytes = 0L
            // One pass over the keys, active and evictable together.
            for (key in diskCache.keys) {
                if (!key.startsWith("music-video:")) continue
                val spans = diskCache.getCachedSpans(key)
                val bytes = spans.fold(0L) { total, span -> total + span.length }
                if (key.startsWith(keepPrefix)) {
                    // Active bytes count toward the quota, never evicted.
                    activeBytes += bytes
                } else {
                    entries += Triple(
                        key,
                        bytes,
                        spans.maxOfOrNull { it.lastTouchTimestamp } ?: 0L,
                    )
                }
            }
            val evict = VideoLifecyclePolicy.cacheEvictions(
                entries, (quota - activeBytes).coerceAtLeast(0L),
            )
            evict.forEach { diskCache.removeResource(it) }
        }
    }

    private const val EVICT_THROTTLE_MS = 60_000L

    fun dataSourceFactory(
        upstream: DataSource.Factory,
        videoId: String,
        height: Int,
        segmented: Boolean = true,
        profileId: String = "",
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
            "music-video:$videoId:${height}p:$profileId:$segment"
        }
        return CacheDataSource.Factory()
            .setCache(diskCache)
            .setUpstreamDataSourceFactory(upstream)
            .setCacheKeyFactory(keyFactory)
            .setFlags(CacheDataSource.FLAG_IGNORE_CACHE_ON_ERROR)
    }
}
