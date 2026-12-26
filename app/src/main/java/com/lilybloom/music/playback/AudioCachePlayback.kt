@file:OptIn(androidx.media3.common.util.UnstableApi::class)
package com.lilybloom.music.playback

import android.net.Uri
import androidx.media3.datasource.DataSource
import androidx.media3.datasource.DataSpec
import androidx.media3.datasource.cache.CacheDataSource
import com.lilybloom.music.playback.smart.AutomixAnalysisSource

/** Wraps [upstream] so everything played is written to disk on the way through. */
internal fun AudioCache.playbackFactoryImpl(upstream: DataSource.Factory): DataSource.Factory = DataSource.Factory {
    val cacheDs = cacheFactory(upstream).createDataSource()
    val upstreamDs = upstream.createDataSource()
    object : DataSource {
        private var activeDs: DataSource = cacheDs

        override fun addTransferListener(transferListener: androidx.media3.datasource.TransferListener) {
            cacheDs.addTransferListener(transferListener)
            upstreamDs.addTransferListener(transferListener)
        }

        override fun open(dataSpec: DataSpec): Long {
            val scheme = dataSpec.uri.scheme
            activeDs = if (scheme == "file" || scheme == "content") {
                upstreamDs
            } else {
                settleDirectEntry(dataSpec.uri)
                cacheDs
            }
            return activeDs.open(dataSpec)
        }

        override fun read(buffer: ByteArray, offset: Int, length: Int): Int =
            activeDs.read(buffer, offset, length)

        override fun getUri(): Uri? = activeDs.uri

        override fun close() {
            activeDs.close()
        }
    }
}

/** A reader over [videoId]'s YouTube Opus, for the lyrics share video to cut the song's. */
internal fun AudioCache.opusShareSourceImpl(videoId: String): Pair<DataSource.Factory, Uri>? {
    if (!this::cache.isInitialized) return null
    val upstream = upstreamFactory ?: return null
    val factory = CacheDataSource.Factory()
        .setCache(cache)
        .setUpstreamDataSourceFactory(upstream)
        .setCacheKeyFactory { videoId }
        .setFlags(CacheDataSource.FLAG_IGNORE_CACHE_ON_ERROR)
    return factory to Uri.parse(AutomixAnalysisSource.opusUri(videoId))
}
