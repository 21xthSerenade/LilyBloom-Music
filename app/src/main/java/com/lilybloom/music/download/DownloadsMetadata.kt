package com.lilybloom.music.download

import android.content.Context
import android.media.MediaMetadataRetriever
import android.net.Uri
import com.lilybloom.music.data.DebugLog as Log
import com.lilybloom.music.data.model.Song
import com.lilybloom.music.data.sources.StreamFormat
import java.util.Locale

/** The badge of the stored offline package, not of the manifest it was fetched as. */
internal fun offlinePackageBadge(dash: Boolean): String {
    @Suppress("UNUSED_PARAMETER")
    val sourceWasDash = dash
    return "HLS"
}

/** True when the id has a saved record whose file still exists. */
internal fun alreadyDownloaded(saved: Map<String, String>, id: String, exists: (String) -> Boolean): Boolean =
    saved[id]?.let(exists) == true

/** True only when [uri] is the file already recorded for [videoId]. */
internal fun isOwnedDownload(videoId: String, uri: String, saved: Map<String, String>): Boolean =
    saved[videoId] == uri

@kotlinx.serialization.Serializable
internal data class SavedSongMetadata(
    val videoId: String,
    val title: String,
    val artist: String,
    val thumbnailUrl: String? = null,
    val durationText: String? = null,
    /** What release this track is off, when the row it was downloaded from knew. */
    val albumName: String? = null,
    val uri: String,
    val downloadFormat: String? = null,
    /** Stable creation time for downloads that MediaStore does not index. */
    val dateAddedSeconds: Long? = null,
)

/** Dates for a downloaded file-backed row. */
internal fun resolvedDownloadDates(
    persistedAddedSeconds: Long?,
    fileModifiedMillis: Long?,
): Pair<Long?, Long?> {
    val modifiedSeconds = fileModifiedMillis?.takeIf { it > 0 }?.div(1_000)
    return (persistedAddedSeconds ?: modifiedSeconds) to modifiedSeconds
}

/** Premium source labels used in LilyBloom Music's Downloads list. */
internal fun StreamFormat.downloadBadge(): String? = when {
    isDolbyAtmos -> "DOLBY"
    codec.equals("flac", ignoreCase = true) || codec.equals("x-flac", ignoreCase = true) -> "FLAC"
    else -> null
}

/** YouTube does not expose a named quality tier once the resolved file has been saved. */
internal fun youtubeDownloadBadge(extension: String, kbps: Int): String? {
    if (kbps <= 0) return null
    val codec = if (extension.equals("m4a", ignoreCase = true)) "AAC" else "OPUS"
    return "$codec · $kbps kbps"
}

/** Recover display metadata for private YouTube downloads made before it was persisted. */
internal fun legacyYoutubeDownloadBadge(context: Context, uri: Uri): String? {
    if (!uri.lastPathSegment.orEmpty().substringBefore('?').endsWith(".webm", ignoreCase = true)) {
        return null
    }
    val bitsPerSecond = runCatching {
        val retriever = MediaMetadataRetriever()
        try {
            retriever.setDataSource(context, uri)
            retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_BITRATE)?.toLongOrNull()
        } finally {
            retriever.release()
        }
    }.getOrNull() ?: return null
    val kbps = ((bitsPerSecond + 500L) / 1_000L).toInt()
    return youtubeDownloadBadge("webm", kbps)
}

/** What a batch download was asked for as a whole. */
data class DownloadTarget(
    /** What this release is filed under: its browse id where it has one. */
    val id: String,
    val title: String,
    val subtitle: String = "",
    val thumbnailUrl: String? = null,
    /** Playlists and albums are grouped alike but not billed alike. */
    val playlist: Boolean = false,
)

/** A release the record says was downloaded whole, as it is written down. */
@kotlinx.serialization.Serializable
data class SavedCollection(
    val id: String,
    val title: String,
    val subtitle: String = "",
    val thumbnailUrl: String? = null,
    val playlist: Boolean = false,
    /** In the order the page listed them, which is the order to play them in. */
    val videoIds: List<String> = emptyList(),
)

/** A [SavedCollection] with its surviving tracks attached, ready to draw. */
data class DownloadedCollection(
    val id: String,
    val title: String,
    val subtitle: String,
    val thumbnailUrl: String?,
    val playlist: Boolean,
    val songs: List<Song>,
)


/** Whether [this], or anything it was caused by. */
internal fun Throwable.isOutOfSpace(): Boolean {
    var cause: Throwable? = this
    val seen = HashSet<Throwable>()
    while (cause != null && seen.add(cause)) {
        val message = cause.message?.lowercase(Locale.ROOT).orEmpty()
        if (message.contains("enospc") ||
            message.contains("no space left") ||
            message.contains("not enough space")
        ) {
            return true
        }
        cause = cause.cause
    }
    return false
}

/** What to tell the listener about [failure], or null when it is not a storage fault. */
internal fun storageFailureMessage(failure: Throwable): String? =
    if (failure.isOutOfSpace()) "Not enough free storage to finish this download" else null

/** How long after asking for the service a recovery run still treats it as starting. */
internal const val SERVICE_START_GRACE_MS = 15_000L

/** Whether a recovery run should stand down: the service is alive in this process. */
internal fun shouldSkipRecovery(serviceAlive: Boolean, requestedAtMs: Long, nowMs: Long): Boolean =
    serviceAlive || (requestedAtMs > 0L && nowMs - requestedAtMs in 0 until SERVICE_START_GRACE_MS)
