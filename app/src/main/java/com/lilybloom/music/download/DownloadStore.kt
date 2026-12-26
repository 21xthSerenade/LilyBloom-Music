package com.lilybloom.music.download

import android.content.ContentValues
import android.content.Context
import android.media.MediaScannerConnection
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.os.StatFs
import android.provider.MediaStore
import com.lilybloom.music.data.DebugLog as Log
import com.lilybloom.music.data.settings.AppSettings
import com.lilybloom.music.data.settings.DownloadLocation
import android.provider.DocumentsContract
import androidx.annotation.RequiresApi
import com.lilybloom.music.data.model.Song
import java.io.File
import java.io.OutputStream
import java.util.Locale

/** Where a downloaded track goes, and how it gets there. */
object DownloadStore {

    private const val TAG = "LilyBloom Music"

    /** The subfolder of Music that everything lands in. */
    const val FOLDER = "LilyBloom Music"

    private val relativePath = "${Environment.DIRECTORY_MUSIC}/$FOLDER"

    /** Whether saving needs `WRITE_EXTERNAL_STORAGE` asked for at runtime. */
    fun needsLegacyPermission(): Boolean = Build.VERSION.SDK_INT < Build.VERSION_CODES.Q

    private val nameLock = Any()
    private val reservedNames = HashSet<String>()

    /** First `Name (n).ext` not already present in the download folder. */
    fun nextAvailableName(context: Context, name: String): String = nextAvailableName(name) { existing(context, it) != null }

    /** Reserve a destination name and begin writing it, atomically. */
    fun reserveAndBegin(context: Context, baseName: String, mimeType: String): Pending = synchronized(nameLock) {
        val dot = baseName.lastIndexOf('.')
        val stem = if (dot > 0) baseName.substring(0, dot) else baseName
        val extension = if (dot > 0) baseName.substring(dot) else ""
        var candidate = baseName
        var suffix = 2
        while (candidate in reservedNames || existing(context, candidate) != null) {
            candidate = "$stem (${suffix++})$extension"
        }
        reservedNames += candidate
        try {
            begin(context, candidate, mimeType).also { pending ->
                pending.releaseReservation = { synchronized(nameLock) { reservedNames.remove(candidate) } }
            }
        } catch (t: Throwable) {
            reservedNames.remove(candidate)
            throw t
        }
    }

    /** Distinct from a network failure: a full device must say so. */
    internal fun requireFreeSpace(availableBytes: Long, minimumBytes: Long) {
        if (availableBytes < minimumBytes) {
            throw InsufficientSpaceException(
                "Not enough free storage — ${minimumBytes / (1024 * 1024)} MB is required before downloading",
            )
        }
    }

    /** Extra room a transfer must leave beside the bytes it still has to write. */
    internal const val TRANSFER_HEADROOM_BYTES = 8L * 1024 * 1024

    /** Whether a transfer with [remainingBytes] still to write fits in [availableBytes]. */
    internal fun transferFits(availableBytes: Long, remainingBytes: Long?): Boolean {
        val remaining = (remainingBytes ?: 0L).coerceAtLeast(0L)
        return availableBytes >= remaining + TRANSFER_HEADROOM_BYTES
    }

    /** Free space on the volume downloads are currently being written to. */
    fun availableBytes(context: Context): Long =
        if (AppSettings.downloadLocation.value == DownloadLocation.CUSTOM_FOLDER) {
            DownloadStoreSaf.availableBytes(context)
        } else {
            StatFs(freeSpacePath(context)).availableBytes
        }

    /** Fail a transfer that cannot finish, before it writes the bytes it would have to throw. */
    fun requireTransferSpace(context: Context, remainingBytes: Long?) {
        val available = availableBytes(context)
        if (transferFits(available, remainingBytes)) return
        val needed = ((remainingBytes ?: 0L).coerceAtLeast(0L) + TRANSFER_HEADROOM_BYTES) / (1024 * 1024)
        throw InsufficientSpaceException(
            "Not enough free storage to finish this download — $needed MB still to write",
        )
    }

    /** What the file is called: `Artist - Title.ext`. */
    fun fileNameFor(song: Song, extension: String): String {
        val artist = sanitise(song.artist)
        val title = sanitise(song.title)
        val stem = when {
            artist.isEmpty() -> title
            title.isEmpty() -> artist
            else -> "$artist - $title"
        }.ifEmpty { song.videoId }
        return "${stem.take(MAX_STEM_CHARS).trimEnd()}.$extension"
    }

    /** Everything a FAT32 volume, the media store or a shell would each object to for its own. */
    private fun sanitise(raw: String): String = raw
        .replace(ILLEGAL, " ")
        .replace(WHITESPACE, " ")
        .trim()
        .trim('.')

    private val ILLEGAL = Regex("""[\\/:*?"<>|\x00-\x1F]""")
    private val WHITESPACE = Regex("""\s+""")

    /** Long enough for anything real, short of the 255-byte filename ceiling. */
    private const val MAX_STEM_CHARS = 120

    /** Name allocation that never overwrites an unrelated recording. */
internal fun nextAvailableName(name: String, taken: (String) -> Boolean): String {
    val dot = name.lastIndexOf('.')
    val stem = if (dot > 0) name.substring(0, dot) else name
    val extension = if (dot > 0) name.substring(dot) else ""
    var suffix = 2
    while (true) {
        val candidate = "$stem ($suffix)$extension"
        if (!taken(candidate)) return candidate
        suffix++
    }
}

/** Free space required before starting a new download. */
    private const val MIN_FREE_BYTES = 64L * 1024 * 1024

    class InsufficientSpaceException(message: String) : IllegalStateException(message)

    /** What a file of some codec is called and what the store is told it is. */
    class Storable(val extension: String, val mimeType: String)

    /** How to file a track of [codec], or null if this device won't have it. */
    fun storable(codec: String?): Storable? = when (codec?.lowercase(Locale.ROOT)?.trim()) {
        "flac", "x-flac" -> Storable("flac", "audio/flac")
        "wav", "x-wav", "wave" -> Storable("wav", "audio/x-wav")
        "alac", "m4a", "mp4", "eac3-joc", "ec3-joc", "dolby-atmos" -> Storable("m4a", "audio/mp4")
        else -> null
    }

    /** The uri of a file already saved under this name, or null. */
    fun existing(context: Context, name: String): Uri? = when (AppSettings.downloadLocation.value) {
        DownloadLocation.PRIVATE ->
            privateFile(context, name).takeIf { it.exists() }?.let(Uri::fromFile)
        DownloadLocation.CUSTOM_FOLDER -> DownloadStoreSaf.existing(context, name)
        DownloadLocation.MUSIC -> if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            mediaStoreEntry(context, name)
        } else {
            legacyFile(name).takeIf { it.exists() }?.let(Uri::fromFile)
        }
    }

    @RequiresApi(Build.VERSION_CODES.Q)
    private fun mediaStoreEntry(context: Context, name: String): Uri? = runCatching {
        // Exactly this folder on internal storage. A LIKE match also found
        // the SD card's copy and "LilyBloom Music Backup", and adopting one
        // of those as the internal download duplicated the track.
        context.contentResolver.query(
            MediaStore.Audio.Media.EXTERNAL_CONTENT_URI,
            arrayOf(MediaStore.MediaColumns._ID),
            "${MediaStore.MediaColumns.DISPLAY_NAME} = ? COLLATE NOCASE AND " +
                "(${MediaStore.MediaColumns.RELATIVE_PATH} = ? OR " +
                "${MediaStore.MediaColumns.RELATIVE_PATH} = ?) AND " +
                "${MediaStore.MediaColumns.VOLUME_NAME} = ?",
            arrayOf(name, "$relativePath/", relativePath, MediaStore.VOLUME_EXTERNAL_PRIMARY),
            "${MediaStore.MediaColumns._ID} ASC",
        )?.use { cursor ->
            if (!cursor.moveToFirst()) return@use null
            MediaStore.Audio.Media.EXTERNAL_CONTENT_URI.buildUpon()
                .appendPath(cursor.getLong(0).toString())
                .build()
        }
    }.onFailure { Log.w(TAG, "media store lookup failed for $name: ${it.message}") }.getOrNull()

    /** Whether [uri] still names a file that is there. */
    fun exists(context: Context, uri: Uri): Boolean = runCatching {
        if (uri.scheme == "file") return uri.path?.let { File(it).exists() } == true
        context.contentResolver.openFileDescriptor(uri, "r")?.use { true } == true
    }.getOrDefault(false)

    fun delete(context: Context, uri: Uri): Boolean = runCatching {
        if (uri.scheme == "file") {
            uri.path?.let { path ->
                val file = File(path)
                if (file.name == "playlist.m3u8" && file.parentFile?.parentFile?.name == "offline-hls") {
                    file.parentFile?.deleteRecursively() == true
                } else file.delete()
            } == true
        } else if (DocumentsContract.isDocumentUri(context, uri)) {
            DocumentsContract.deleteDocument(context.contentResolver, uri)
        } else {
            context.contentResolver.delete(uri, null, null) > 0
        }
    }.onFailure { Log.w(TAG, "could not delete $uri: ${it.message}") }.getOrDefault(false)

    /** A destination that exists but is not yet a file anyone else can see. */
    class Pending internal constructor(
        private val context: Context,
        val uri: Uri,
        val name: String,
        /** Set on the legacy path only: the `.part` file being written. */
        private val part: File?,
        /** Set on the legacy path only: what [part] is renamed to. */
        private val target: File?,
        private val safPartUri: Uri? = null,
        private val safParentUri: Uri? = null,
        private val safMimeType: String? = null,
    ) {
        internal var releaseReservation: (() -> Unit)? = null
        private var reservationReleased = false

        private fun releaseOnce() {
            if (reservationReleased) return
            reservationReleased = true
            releaseReservation?.invoke()
            releaseReservation = null
        }
        /** The bytes being built, whether this is a MediaStore row or a legacy `.part` file. */
        val tagUri: Uri get() = safPartUri ?: part?.let(Uri::fromFile) ?: uri

        fun openStream(): OutputStream =
            part?.outputStream()
                ?: context.contentResolver.openOutputStream(safPartUri ?: uri, "wt")
                ?: error("Could not open $name for writing")

        /** @return the uri the finished file can be reached at. */
        fun commit(): Uri {
            try {
                return commitNow()
            } finally {
                releaseOnce()
            }
        }

        private fun commitNow(): Uri {
            if (safPartUri != null && safParentUri != null && safMimeType != null) {
                return DownloadStoreSaf.commit(context, safParentUri, safPartUri, name, safMimeType)
            }
            if (part != null && target != null) {
                if (!part.renameTo(target)) error("Could not finish writing $name")
                MediaScannerConnection.scanFile(
                    context,
                    arrayOf(target.absolutePath),
                    null,
                    null,
                )
                return Uri.fromFile(target)
            }
            context.contentResolver.update(
                uri,
                ContentValues().apply { put(MediaStore.MediaColumns.IS_PENDING, 0) },
                null,
                null,
            )
            return uri
        }

        fun abort() {
            try {
                safPartUri?.let { DownloadStoreSaf.abort(context, it) }
                part?.delete()
                if (part == null && safPartUri == null) {
                    runCatching { context.contentResolver.delete(uri, null, null) }
                }
            } finally {
                releaseOnce()
            }
        }
    }

    /** Reserve [name] and return somewhere to write it. */
    fun begin(context: Context, name: String, mimeType: String): Pending {
        requireFreeSpace(availableBytes(context), MIN_FREE_BYTES)
        if (AppSettings.downloadLocation.value == DownloadLocation.CUSTOM_FOLDER) {
            return DownloadStoreSaf.begin(context, name, mimeType)
        }
        if (AppSettings.downloadLocation.value == DownloadLocation.PRIVATE) {
            val target = privateFile(context, name)
            val folder = target.parentFile ?: error("No download folder")
            if (!folder.exists() && !folder.mkdirs()) error("Could not create ${folder.path}")
            val part = File(folder, ".$name.part")
            part.delete()
            return Pending(context, Uri.fromFile(target), name, part = part, target = target)
        }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            val values = ContentValues().apply {
                put(MediaStore.MediaColumns.DISPLAY_NAME, name)
                put(MediaStore.MediaColumns.MIME_TYPE, mimeType)
                put(MediaStore.MediaColumns.RELATIVE_PATH, relativePath)
                put(MediaStore.MediaColumns.IS_PENDING, 1)
            }
            val uri = runCatching {
                context.contentResolver.insert(MediaStore.Audio.Media.EXTERNAL_CONTENT_URI, values)
            }.getOrElse { cause ->
                Log.w(TAG, "the media store refused $mimeType for $name: ${cause.message}")
                error("Android won't store ${name.substringAfterLast('.', mimeType)} files in Music")
            } ?: error("Could not create $name in Music")
            return Pending(context, uri, name, part = null, target = null)
        }

        val target = legacyFile(name)
        val folder = target.parentFile ?: error("No Music folder on this device")
        if (!folder.exists() && !folder.mkdirs()) error("Could not create ${folder.path}")
        val part = File(folder, "$name.part")
        part.delete()
        return Pending(context, Uri.fromFile(target), name, part = part, target = target)
    }

    @Suppress("DEPRECATION")
    private fun legacyFile(name: String) = File(
        File(Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_MUSIC), FOLDER),
        name,
    )

    /** The volume a download is about to be written to. */
    /** Where offline HLS and DASH packages live — one directory each. */
    private fun packageRoot(context: Context): File = File(context.filesDir, "offline-hls")

    /** A package directory younger than this is assumed to be a download that is still running. */
    internal const val ORPHAN_MIN_AGE_MS = 24L * 60 * 60 * 1000L

    /** Package directories that no record points at and that are too old to be a download in. */
    internal fun orphanedPackages(
        root: File,
        referenced: Set<String>,
        nowMillis: Long,
        minAgeMillis: Long = ORPHAN_MIN_AGE_MS,
    ): List<File> {
        val entries = root.listFiles() ?: return emptyList()
        return entries.filter { entry ->
            entry.isDirectory &&
                entry.name !in referenced &&
                nowMillis - entry.lastModified() >= minAgeMillis
        }
    }

    /** Delete [packages] and everything inside them. */
    internal fun removePackages(packages: List<File>): Int =
        packages.count { it.deleteRecursively() }

    /** Remove the packages [orphanedPackages] names, and everything inside them. */
    fun reclaimOrphanedPackages(
        context: Context,
        referenced: Set<String>,
        nowMillis: Long = System.currentTimeMillis(),
        minAgeMillis: Long = ORPHAN_MIN_AGE_MS,
    ): Int {
        val orphans = orphanedPackages(packageRoot(context), referenced, nowMillis, minAgeMillis)
        val removed = removePackages(orphans)
        if (removed > 0) Log.d(TAG, "reclaimed $removed orphaned offline packages")
        return removed
    }

    private fun freeSpacePath(context: Context): String =
        if (AppSettings.downloadLocation.value == DownloadLocation.MUSIC) {
            @Suppress("DEPRECATION")
            Environment.getExternalStorageDirectory().path
        } else {
            context.filesDir.path
        }

    private fun privateFile(context: Context, name: String) =
        File(File(context.filesDir, "downloads"), name)
}
