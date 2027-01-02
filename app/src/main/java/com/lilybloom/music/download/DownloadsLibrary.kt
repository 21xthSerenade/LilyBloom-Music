package com.lilybloom.music.download

import android.content.Context
import com.lilybloom.music.data.model.Song
import java.io.File
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/** Returns all downloaded songs whose files still exist on disk. */
internal suspend fun Downloads.getDownloadedSongsImpl(context: Context): List<Song> = withContext(Dispatchers.IO) {
    val metaMap = _savedMetadata.value
    val result = mutableListOf<Song>()
    // One file can be recorded under a SAF uri and a MediaStore uri; the
    // physical key is what makes those the same row.
    val seenFiles = mutableSetOf<String>()
    val migratedAddedByUri = mutableMapOf<String, Long>()
    val migratedFormatByUri = mutableMapOf<String, String>()

    for ((_, meta) in metaMap) {
        val fileKey = DownloadFileIdentity.keyForUri(meta.uri) ?: meta.uri
        if (fileKey in seenFiles) continue
        val uri = meta.uri.toUri()
        if (DownloadStore.exists(context, uri)) {
            seenFiles.add(fileKey)
            val fileModifiedMillis = uri.takeIf { it.scheme == "file" }
                ?.path
                ?.let(::File)
                ?.lastModified()
                ?.takeIf { it > 0 }
            val (dateAddedSeconds, dateModifiedSeconds) = resolvedDownloadDates(
                persistedAddedSeconds = meta.dateAddedSeconds,
                fileModifiedMillis = fileModifiedMillis,
            )
            if (meta.dateAddedSeconds == null && dateAddedSeconds != null) {
                migratedAddedByUri[meta.uri] = dateAddedSeconds
            }
            val downloadFormat = meta.downloadFormat
                ?: legacyYoutubeDownloadBadge(context, uri)?.also {
                    migratedFormatByUri[meta.uri] = it
                }
            result.add(
                Song(
                    videoId = meta.videoId,
                    title = meta.title,
                    artist = meta.artist,
                    thumbnailUrl = meta.thumbnailUrl,
                    durationText = meta.durationText,
                    albumName = meta.albumName,
                    localUri = meta.uri,
                    downloadFormat = downloadFormat,
                    localDateAddedSeconds = dateAddedSeconds,
                    localDateModifiedSeconds = dateModifiedSeconds,
                )
            )
        } else if (!DownloadStoreSaf.isUnavailable(context, uri)) {
            forgetUri(meta.uri)
        }
    }
    if (migratedAddedByUri.isNotEmpty() || migratedFormatByUri.isNotEmpty()) {
        record(
            saved = { it },
            meta = { current ->
                current.mapValues { (_, saved) ->
                    saved.copy(
                        dateAddedSeconds = saved.dateAddedSeconds
                            ?: migratedAddedByUri[saved.uri],
                        downloadFormat = saved.downloadFormat
                            ?: migratedFormatByUri[saved.uri],
                    )
                }
            },
        )
    }
    result
}

/** Returns the available files for one downloaded collection, in its saved running order. */
internal suspend fun Downloads.getCollectionSongsImpl(context: Context, collectionId: String): List<Song> =
    withContext(Dispatchers.IO) {
        val record = _collections.value[collectionId] ?: return@withContext emptyList()
        val metadata = _savedMetadata.value
        val saved = _saved.value
        val metadataByUri = metadata.values.associateBy { it.uri }
        val seenFiles = HashSet<String>()

        record.videoIds.mapNotNull { videoId ->
            val uriString = saved[videoId] ?: metadata[videoId]?.uri ?: return@mapNotNull null
            val fileKey = DownloadFileIdentity.keyForUri(uriString) ?: uriString
            if (fileKey in seenFiles) return@mapNotNull null
            val uri = uriString.toUri()
            if (!DownloadStore.exists(context, uri)) {
                if (!DownloadStoreSaf.isUnavailable(context, uri)) {
                    forgetUri(uriString)
                }
                return@mapNotNull null
            }
            seenFiles.add(fileKey)

            val meta = metadata[videoId] ?: metadataByUri[uriString] ?: return@mapNotNull null
            val fileModifiedMillis = uri.takeIf { it.scheme == "file" }
                ?.path
                ?.let(::File)
                ?.lastModified()
                ?.takeIf { it > 0 }
            val (dateAddedSeconds, dateModifiedSeconds) = resolvedDownloadDates(
                persistedAddedSeconds = meta.dateAddedSeconds,
                fileModifiedMillis = fileModifiedMillis,
            )
            Song(
                videoId = videoId,
                title = meta.title,
                artist = meta.artist,
                thumbnailUrl = meta.thumbnailUrl,
                durationText = meta.durationText,
                albumName = meta.albumName,
                localUri = uriString,
                downloadFormat = meta.downloadFormat ?: legacyYoutubeDownloadBadge(context, uri),
                localDateAddedSeconds = dateAddedSeconds,
                localDateModifiedSeconds = dateModifiedSeconds,
            )
        }
    }
