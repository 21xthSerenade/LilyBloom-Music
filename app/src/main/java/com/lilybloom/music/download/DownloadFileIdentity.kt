package com.lilybloom.music.download

import java.io.ByteArrayOutputStream
import java.util.Locale

/**
 * One physical file, however Android chose to name it.
 *
 * A download written through the Storage Access Framework is recorded under a
 * `com.android.externalstorage.documents` uri, while the media scanner indexes
 * the very same bytes under a `content://media/...` uri. Comparing uri strings
 * therefore shows the track twice. These keys reduce a SAF document id, a
 * MediaStore row and a plain path to the volume plus the path on it, which is
 * the part all three spellings agree on. Pure string work, so it is testable
 * without a device.
 */
internal object DownloadFileIdentity {

    private const val EXTERNAL_STORAGE_AUTHORITY = "com.android.externalstorage.documents"

    /** The key for a recorded uri, or null when the uri carries no path to compare. */
    fun keyForUri(uri: String): String? {
        val trimmed = uri.trim()
        return when {
            trimmed.startsWith("file://") -> keyForPath(percentDecode(trimmed.removePrefix("file://")))
            trimmed.startsWith("content://") -> keyForContentUri(trimmed)
            trimmed.startsWith("/") -> keyForPath(trimmed)
            else -> null
        }
    }

    /** The key for one MediaStore row: its volume, folder and file name. */
    fun keyForMediaStore(volumeName: String?, relativePath: String?, displayName: String?): String? {
        val name = displayName?.trim()?.takeIf { it.isNotEmpty() } ?: return null
        // A bare name matches every same-named file on the device.
        if (volumeName.isNullOrBlank() && relativePath.isNullOrBlank()) return null
        val folder = relativePath.orEmpty().trim().trim('/')
        val path = listOf(folder, name).filter { it.isNotEmpty() }.joinToString("/")
        return key(normalizeVolume(volumeName), path)
    }

    /** The key for an absolute path such as MediaStore's `DATA` column. */
    fun keyForPath(path: String?): String? {
        val clean = path?.trim()?.replace('\\', '/')?.takeIf { it.isNotEmpty() } ?: return null
        val segments = clean.split('/').filter { it.isNotEmpty() }
        if (segments.size < 2 || segments[0] != "storage") return null
        return when {
            segments[1] == "emulated" && segments.getOrNull(2) == "0" ->
                key("primary", segments.drop(3).joinToString("/"))
            segments[1] == "self" && segments.getOrNull(2) == "primary" ->
                key("primary", segments.drop(3).joinToString("/"))
            else -> key(segments[1], segments.drop(2).joinToString("/"))
        }
    }

    /** The volume a document id or path sits on, lower-cased; `primary` for internal storage. */
    fun volumeOfDocumentId(documentId: String?): String? {
        val id = documentId?.trim()?.takeIf { it.isNotEmpty() } ?: return null
        val colon = id.indexOf(':')
        if (colon <= 0) return null
        val volume = id.substring(0, colon)
        if (volume.contains('/')) return null
        return normalizeVolume(volume)
    }

    /** The volume an absolute path sits on, or null when the path is not on a named volume. */
    fun volumeOfPath(path: String?): String? {
        val clean = path?.trim()?.replace('\\', '/') ?: return null
        val segments = clean.split('/').filter { it.isNotEmpty() }
        if (segments.size < 2 || segments[0] != "storage") return null
        return when {
            segments[1] == "emulated" || segments[1] == "self" -> "primary"
            else -> normalizeVolume(segments[1])
        }
    }

    /**
     * Whether a MediaStore `RELATIVE_PATH` is the downloads folder itself.
     *
     * The scanner query can only pre-filter with `LIKE`, which also matches
     * `Music/LilyBloom Music Backup` and the nested folder an older build
     * could create. The last two segments decide, and a path that contains
     * the pair twice is that nested copy, not another download.
     */
    fun isDownloadFolder(relativePath: String?): Boolean {
        val segments = relativePath.orEmpty()
            .split('/')
            .map { it.trim().lowercase(Locale.ROOT) }
            .filter { it.isNotEmpty() }
        if (segments.size < 2) return false
        if (segments.takeLast(2) != listOf("music", "lilybloom music")) return false
        var occurrences = 0
        for (index in 0 until segments.size - 1) {
            if (segments[index] == "music" && segments[index + 1] == "lilybloom music") occurrences++
        }
        return occurrences == 1
    }

    private fun keyForContentUri(uri: String): String? {
        val rest = uri.removePrefix("content://")
        val authority = rest.substringBefore('/')
        val segments = rest.substringAfter('/', "")
            .split('/')
            .filter { it.isNotEmpty() }
            .map(::percentDecode)
        if (segments.isEmpty()) return null
        // .../tree/<tree id>/document/<document id>, or a plain .../document/<id>.
        val documentIndex = segments.lastIndexOf("document")
        val documentId = (if (documentIndex >= 0) {
            segments.getOrNull(documentIndex + 1)
        } else if (segments.firstOrNull() == "tree") {
            segments.getOrNull(1)
        } else {
            null
        }) ?: return null
        if (authority == EXTERNAL_STORAGE_AUTHORITY) {
            val volume = volumeOfDocumentId(documentId) ?: return null
            val path = documentId.substringAfter(':', "")
            return key(volume, path)
        }
        // Another documents provider: the same document reached through a
        // different tree is still the same document.
        return "${authority.lowercase(Locale.ROOT)}|${documentId.lowercase(Locale.ROOT)}"
    }

    private fun key(volume: String?, path: String): String? {
        val cleanPath = path.trim().trim('/').lowercase(Locale.ROOT)
        if (cleanPath.isEmpty()) return null
        return "${volume?.lowercase(Locale.ROOT) ?: "?"}|$cleanPath"
    }

    private fun normalizeVolume(volume: String?): String? = when (
        val clean = volume?.trim()?.lowercase(Locale.ROOT)?.takeIf { it.isNotEmpty() }
    ) {
        null -> null
        "external_primary", "primary" -> "primary"
        else -> clean
    }

    /** Percent-decoding that leaves `+` alone: it is a literal in a file name. */
    private fun percentDecode(value: String): String {
        if ('%' !in value) return value
        val bytes = ByteArrayOutputStream(value.length)
        var index = 0
        while (index < value.length) {
            val hex = if (value[index] == '%' && index + 2 < value.length) {
                value.substring(index + 1, index + 3).toIntOrNull(16)
            } else {
                null
            }
            if (hex != null) {
                bytes.write(hex)
                index += 3
            } else {
                bytes.write(value[index].toString().toByteArray(Charsets.UTF_8))
                index++
            }
        }
        return bytes.toString(Charsets.UTF_8.name())
    }
}
