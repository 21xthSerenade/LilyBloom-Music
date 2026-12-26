package com.lilybloom.music.download

import android.net.Uri
import com.lilybloom.music.data.DebugLog as Log
import com.lilybloom.music.data.model.Song
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.flow.updateAndGet
import kotlinx.serialization.builtins.serializer
import java.io.File

internal fun Downloads.forget(videoId: String) {
    record(saved = { it - videoId }, meta = { it - videoId })
}

/**
 * Drop every record naming [uri].
 *
 * One file is recorded under both the id that was asked for and the id that
 * was fetched, so forgetting a single id left the other pointing at a file
 * that no longer exists.
 */
internal fun Downloads.forgetUri(uri: String) {
    record(
        saved = { current -> current.filterValues { it != uri } },
        meta = { current -> current.filterValues { it.uri != uri } },
    )
}

internal fun Downloads.isLocalArtwork(url: String): Boolean =
    url.startsWith("file:") || url.startsWith("content:")

internal fun Downloads.recordCollections(update: (Map<String, SavedCollection>) -> Map<String, SavedCollection>) {
    synchronized(collectionLock) {
        val map = update(_collections.value)
        _collections.value = map
        if (isPrefsInitialized) {
            prefs.edit()
                .putString(KEY_SAVED_COLLECTIONS, json.encodeToString(collectionSerializer, map))
                .apply()
        }
    }
}

/** Record one file under every id it could be asked about. */
internal fun Downloads.remember(
    asked: Song,
    fetched: Song,
    uri: Uri,
    downloadFormat: String? = null,
    artworkUri: String? = null,
) {
    val ids = setOf(asked.videoId, fetched.videoId)
    val fileModifiedMillis = uri.takeIf { it.scheme == "file" }
        ?.path
        ?.let(::File)
        ?.lastModified()
        ?.takeIf { it > 0 }
    val existingAdded = ids.firstNotNullOfOrNull { _savedMetadata.value[it]?.dateAddedSeconds }
    val dateAddedSeconds = resolvedDownloadDates(existingAdded, fileModifiedMillis).first
        ?: System.currentTimeMillis() / 1_000
    val savedArtwork = uri.takeIf { it.scheme == "file" && it.lastPathSegment == "playlist.m3u8" }
        ?.path?.let(::File)?.parentFile
        ?.listFiles()?.firstOrNull { it.nameWithoutExtension == "cover" }
        ?.let(Uri::fromFile)?.toString()
    val album = fetched.albumName?.takeIf { it.isNotBlank() }
        ?: asked.albumName?.takeIf { it.isNotBlank() }
    val metaAsked = SavedSongMetadata(
        videoId = asked.videoId,
        title = asked.title,
        artist = asked.artist,
        thumbnailUrl = savedArtwork ?: artworkUri ?: asked.thumbnailUrl,
        durationText = asked.durationText,
        albumName = album,
        uri = uri.toString(),
        downloadFormat = downloadFormat,
        dateAddedSeconds = dateAddedSeconds,
    )
    val metaFetched = SavedSongMetadata(
        videoId = fetched.videoId,
        title = fetched.title,
        artist = fetched.artist,
        thumbnailUrl = savedArtwork ?: artworkUri ?: fetched.thumbnailUrl,
        durationText = fetched.durationText,
        albumName = album,
        uri = uri.toString(),
        downloadFormat = downloadFormat,
        dateAddedSeconds = dateAddedSeconds,
    )
    // Every alias of the file this replaces follows it to the new uri, or
    // the alias left behind points at a file that no longer exists.
    val previousUris = ids.mapNotNull { _saved.value[it] }.toSet() - uri.toString()
    record(
        saved = { current ->
            current.mapValues { (_, saved) ->
                if (saved in previousUris) uri.toString() else saved
            } + ids.associateWith { id -> uri.toString() }
        },
        meta = { current ->
            current.mapValues { (_, meta) ->
                if (meta.uri in previousUris) meta.copy(uri = uri.toString()) else meta
            } + mapOf(asked.videoId to metaAsked, fetched.videoId to metaFetched)
        },
    )
}

/** Apply [saved] and [meta] to the two records and write the result down. */
internal fun Downloads.record(
    saved: (Map<String, String>) -> Map<String, String>,
    meta: (Map<String, SavedSongMetadata>) -> Map<String, SavedSongMetadata>,
) {
    val savedMap = _saved.updateAndGet(saved)
    val metaMap = _savedMetadata.updateAndGet(meta)
    if (!isPrefsInitialized) return
    synchronized(recordLock) {
        prefs.edit()
            .putString(KEY_SAVED, json.encodeToString(serializer, savedMap))
            .putString(KEY_SAVED_METADATA, json.encodeToString(metadataSerializer, metaMap))
            .apply()
    }
}
