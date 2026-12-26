@file:OptIn(androidx.media3.common.util.UnstableApi::class)
package com.lilybloom.music.playback

import android.net.Uri
import androidx.media3.common.util.UnstableApi
import androidx.media3.datasource.cache.ContentMetadataMutations
import com.lilybloom.music.data.model.Song
import com.lilybloom.music.data.sources.SourceKind
import com.lilybloom.music.data.sources.SourceRegistry
import java.util.Locale

/** Whose file [servedUrl] is. */
internal fun AudioCache.originOf(uri: Uri, mediaId: String, servedUrl: String): AudioCache.Origin {
    val host = runCatching { Uri.parse(servedUrl).host }.getOrNull()?.lowercase(Locale.ROOT).orEmpty()
    if (host.endsWith("googlevideo.com") || host.endsWith("youtube.com")) return AudioCache.Origin.YOUTUBE
    if (host.endsWith("saavncdn.com") || host.endsWith("jiosaavn.com")) return AudioCache.Origin.JIOSAAVN
    val upgrade = QualityUpgrade.forcedStream(uri)
    val configId = when {
        upgrade != null -> upgrade.sourceConfigId
        uri.getQueryParameter("s") != null -> uri.getQueryParameter("s")
        else -> StreamChoice.of(mediaId)?.sourceConfigId
    }
    val kind = configId?.let { SourceRegistry.config(it)?.kind }
    return if (kind == SourceKind.JIOSAAVN) AudioCache.Origin.JIOSAAVN else AudioCache.Origin.OTHER
}

/** Writes what the folder shows about a track into [mutations]. */
internal fun AudioCache.describe(mutations: ContentMetadataMutations, song: Song?, uri: Uri?) {
    val title = song?.title?.takeIf { it.isNotBlank() } ?: uri?.getQueryParameter("n")
    val artist = song?.artist?.takeIf { it.isNotBlank() } ?: uri?.getQueryParameter("a")
    val album = song?.albumName?.takeIf { it.isNotBlank() } ?: uri?.getQueryParameter("l")
    val duration = song?.durationText
        ?: uri?.getQueryParameter("d")?.toIntOrNull()?.let { "%d:%02d".format(Locale.ROOT, it / 60, it % 60) }
    title?.takeIf { it.isNotBlank() }?.let { mutations.set(META_TITLE, it) }
    artist?.takeIf { it.isNotBlank() }?.let { mutations.set(META_ARTIST, it) }
    album?.takeIf { it.isNotBlank() }?.let { mutations.set(META_ALBUM, it) }
    duration?.takeIf { it.isNotBlank() }?.let { mutations.set(META_DURATION, it) }
    song?.thumbnailUrl?.takeIf { it.isNotBlank() }?.let { mutations.set(META_ART, it) }
}
