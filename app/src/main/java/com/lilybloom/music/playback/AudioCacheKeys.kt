@file:OptIn(androidx.media3.common.util.UnstableApi::class)
package com.lilybloom.music.playback

import com.lilybloom.music.data.TrackLog
import androidx.media3.common.util.UnstableApi
import androidx.media3.database.StandaloneDatabaseProvider
import androidx.media3.datasource.DataSpec
import androidx.media3.datasource.cache.ContentMetadata
import androidx.media3.datasource.cache.SimpleCache
import com.lilybloom.music.data.sources.DeviceCodecs
import com.lilybloom.music.data.sources.SourceRegistry
import com.lilybloom.music.data.sources.SourceResolver
import java.io.File
import java.util.Locale

/** Moves a cache left in `cacheDir` by an older build to [dir], keeping every track in it. */
internal fun AudioCache.migrateFromCacheDir(legacy: File, dir: File, databaseProvider: StandaloneDatabaseProvider) {
    if (!legacy.isDirectory) return
    if (!dir.exists()) {
        dir.parentFile?.mkdirs()
        if (legacy.renameTo(dir)) {
            TrackLog.d(TAG, "moved the song cache out of the system-clearable cache directory")
            return
        }
    }
    runCatching { SimpleCache.delete(legacy, databaseProvider) }
        .onFailure { legacy.deleteRecursively() }
}

internal fun AudioCache.phoneKey(spec: androidx.media3.datasource.DataSpec): String =
    spec.uri.getQueryParameter("v")
        ?.let { videoId ->
            val rendition = QualityUpgrade.cacheTag(spec.uri)
            when {
                rendition != null -> "$videoId#$rendition"
                SourceResolver.canSubstituteForYouTube() ->
                    "$videoId#alt${atmosKeySuffix()}".let { completeSibling(videoId, it) ?: it }
                else -> completeSibling(videoId, videoId) ?: videoId
            }
        }
        ?: spec.uri.takeIf { it.authority == "source" }?.let { uri ->
            val source = uri.getQueryParameter("s")
            val track = uri.getQueryParameter("t")
            if (source != null && track != null) {
                val stereo = uri.getQueryParameter(SourceResolver.MIX_PARAM) == SourceResolver.MIX_STEREO
                val base = if (stereo) "$source|$track#stereo" else "$source|$track"
                QualityUpgrade.cacheTag(uri)?.let { "$base#$it" } ?: base
            } else {
                null
            }
        }
        ?: spec.key
        ?: spec.uri.toString()

/** The complete copy of [videoId] the cache holds under a sibling key, when [preferred]. */
internal fun AudioCache.completeSibling(videoId: String, preferred: String): String? {
    if (!this::cache.isInitialized) return null
    if (cache.getCachedSpans(preferred).isNotEmpty()) return null
    val siblings = listOf(videoId, "$videoId$ALT_SUFFIX", "$videoId$ALT_SUFFIX-noatmos")
        .filter { it != preferred }
    if (isOffline()) return siblings.firstOrNull { isComplete(it) }
    if (preferred != videoId) return null
    return siblings.firstOrNull { key -> isComplete(key) && isKeptOrigin(key) }
}

/** Whether [key]'s bytes came from YouTube or JioSaavn — see [Origin]. */
internal fun AudioCache.isKeptOrigin(key: String): Boolean = runCatching {
    val origin = cache.getContentMetadata(key).get(META_ORIGIN, null as String?)
    origin == AudioCache.Origin.YOUTUBE.name || origin == AudioCache.Origin.JIOSAAVN.name
}.getOrDefault(false)

/** Whether every byte of the entry [key] is on disk. */
internal fun AudioCache.isComplete(key: String): Boolean = runCatching {
    val length = ContentMetadata.getContentLength(cache.getContentMetadata(key))
    length > 0 && cache.isCached(key, 0, length)
}.getOrDefault(false)

/** Splits the `#alt` bucket in two along whatever this process currently believes about. */
internal fun AudioCache.atmosKeySuffix(): String =
    if (DeviceCodecs.atmosWanted) "" else "-noatmos"

/** Every cache key holding a rendition of [mediaId]; see [keyFactory]. */
internal fun AudioCache.keysOf(mediaId: String): List<String> {
    val base = cacheKeyBaseOf(mediaId)
    return cache.keys.filter { key ->
        key == base || key.startsWith("$base#") || key.startsWith("music-video:$mediaId:") ||
            runCatching { cache.getContentMetadata(key).get(META_MEDIA_ID, null as String?) }
                .getOrNull() == mediaId
    }
}

/** The container of the entry [key], from the magic at its very start. */
internal fun AudioCache.containerOf(key: String): Pair<String, String>? {
    val head = cache.getCachedSpans(key)
        .firstOrNull { it.position == 0L && it.isCached }
        ?.file
        ?.takeIf { it.exists() }
        ?: return null
    val magic = ByteArray(CONTAINER_MAGIC_BYTES)
    val read = runCatching { head.inputStream().use { it.read(magic) } }.getOrDefault(-1)
    if (read < magic.size) return null
    return cachedContainerOf(magic)
}

/** Whether the addon or module file under [key] is worth keeping once the queue has moved. */
internal fun AudioCache.keepsAddonCopy(key: String): Boolean =
    !key.contains("#hifi") && isComplete(key) && containerOf(key) != null

/** The part of a cache key that names the track, before any `#rendition`; see [keyFactory]. */
internal fun AudioCache.cacheKeyBaseOf(mediaId: String): String =
    SourceRegistry.parseTrackKey(mediaId)?.let { (source, track) -> "$source|$track" } ?: mediaId

internal fun AudioCache.formatBytes(bytes: Long): String {
    val mb = bytes / (1024.0 * 1024.0)
    return if (mb >= 1024) "%.1f GB".format(Locale.ROOT, mb / 1024) else "%.1f MB".format(Locale.ROOT, mb)
}
