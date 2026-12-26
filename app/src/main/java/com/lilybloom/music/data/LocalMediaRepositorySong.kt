package com.lilybloom.music.data

import android.Manifest
import android.content.ContentUris
import android.content.Context
import android.content.pm.PackageManager
import android.database.Cursor
import android.media.MediaMetadataRetriever
import android.net.Uri
import android.os.Build
import android.provider.DocumentsContract
import android.provider.MediaStore
import android.provider.OpenableColumns
import com.lilybloom.music.data.DebugLog as Log
import androidx.core.content.ContextCompat
import com.lilybloom.music.data.model.Song
import com.lilybloom.music.data.settings.AppSettings
import com.lilybloom.music.download.DownloadStore
import com.lilybloom.music.download.Downloads
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.util.Locale

/** A song built from a file in the downloads folder the app has no record of. */
internal fun LocalMediaRepository.buildSongFromUriImpl(
    context: Context,
    uriStr: String,
    fileName: String,
    scanned: LocalMediaRepository.ScannedTags? = null,
): Song {
    var title = fileName.substringBeforeLast(".")
    var artist = "Unknown Artist"
    var albumName: String? = null
    var durationText: String? = null
    var trackNumber: Int? = null
    var embeddedArt: String? = null

    runCatching {
        val retriever = MediaMetadataRetriever()
        try {
            retriever.setDataSource(context, Uri.parse(uriStr))
            val metaTitle = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_TITLE)
            val metaArtist = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_ARTIST)
            val metaAlbum = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_ALBUM)
            val metaDur = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION)?.toLongOrNull()
            val metaTrack = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_CD_TRACK_NUMBER)

            if (!metaTitle.isNullOrBlank()) title = metaTitle
            if (!metaArtist.isNullOrBlank()) artist = metaArtist
            albumName = metaAlbum.cleanTag()
            if (metaDur != null && metaDur > 0) durationText = formatDuration(metaDur)
            trackNumber = trackNumberFromTag(metaTrack)
            if (scanned?.artworkUrl == null) {
                embeddedArt = cachedEmbeddedArt(File(context.cacheDir, EMBEDDED_ART_DIR), uriStr, retriever.embeddedPicture)
            }
        } finally {
            retriever.release()
        }
    }

    return Song(
        videoId = uriStr,
        title = title,
        artist = artist,
        thumbnailUrl = scanned?.artworkUrl ?: embeddedArt,
        durationText = durationText,
        albumName = albumName ?: scanned?.albumName,
        localUri = uriStr,
        localDateAddedSeconds = scanned?.dateAddedSeconds,
        localDateModifiedSeconds = scanned?.dateModifiedSeconds,
        trackNumber = trackNumber,
        sourceQuality = localSourceQuality(fileName),
    )
}

internal fun LocalMediaRepository.formatDurationImpl(ms: Long): String {
    val totalSecs = ms / 1000
    val minutes = totalSecs / 60
    val secs = totalSecs % 60
    return String.format(Locale.ROOT, "%d:%02d", minutes, secs)
}
