package com.lilybloom.music.data

import android.content.Context
import android.graphics.Bitmap
import java.io.File
import java.security.MessageDigest
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.withContext

/** Custom playlist covers, kept on this device only. */
object PlaylistCoverStore {

    /** The folder under `filesDir` the covers live in. */
    const val DIR_NAME = "playlist_covers"

    val LIBRARY_CARD_IDS = setOf("local:downloads", "local:all", "local:cache", "app:history")

    private val lock = Any()
    private var dir: File? = null

    /** Cover version by id hash; a playlist with no entry has no custom cover. */
    private val _versions = MutableStateFlow<Map<String, Long>>(emptyMap())
    val versions: StateFlow<Map<String, Long>> = _versions.asStateFlow()

    /** The stable identity a cover is keyed by, from any of the ids a playlist surface carries. */
    fun normalizedKey(rawId: String?): String? {
        val id = rawId?.trim()?.takeIf { it.isNotEmpty() } ?: return null
        return when {
            id.startsWith(OfflinePlaylists.PREFIX) -> {
                val rest = id.removePrefix(OfflinePlaylists.PREFIX)
                if (rest.isBlank() || rest == OfflinePlaylists.LIKED_ID) null else "offline:$rest"
            }
            id.startsWith("local:playlist:") -> {
                val rest = id.removePrefix("local:playlist:")
                when {
                    rest.startsWith("sp_local_") -> "import:$rest"
                    rest.startsWith("VL") && rest.length > 2 && ':' !in rest ->
                        "yt:" + rest.removePrefix("VL")
                    else -> null
                }
            }
            id in LIBRARY_CARD_IDS -> "library:$id"
            id.startsWith("VL") && id.length > 2 && ':' !in id -> "yt:" + id.removePrefix("VL")
            else -> null
        }
    }

    /** Points the store at [context]'s files and reads what covers exist. */
    fun init(context: Context) {
        synchronized(lock) {
            if (dir != null) return
            val folder = File(context.applicationContext.filesDir, DIR_NAME)
            dir = folder
            val found = HashMap<String, Long>()
            folder.listFiles()?.forEach { file ->
                val match = FILE_NAME.matchEntire(file.name)
                if (match == null) {
                    // A leftover temp file from an interrupted save.
                    if (file.name.endsWith(".tmp")) file.delete()
                    return@forEach
                }
                val hash = match.groupValues[1]
                val version = match.groupValues[2].toLongOrNull() ?: return@forEach
                val kept = found[hash]
                if (kept == null || version > kept) {
                    if (kept != null) File(folder, "$hash-$kept.jpg").delete()
                    found[hash] = version
                } else {
                    file.delete()
                }
            }
            _versions.value = found
        }
    }

    /** Whether the playlist [rawId] names has a custom cover right now. */
    fun hasCover(rawId: String?): Boolean {
        val hash = normalizedKey(rawId)?.let(::hashOf) ?: return false
        return hash in _versions.value
    }

    /** The image model a surface should draw for the playlist [rawId] names: its custom cover as a `file://` string when one exists. */
    fun modelFor(rawId: String?, fallback: String?): String? {
        val hash = normalizedKey(rawId)?.let(::hashOf) ?: return fallback
        val version = _versions.value[hash]
        val folder = dir
        if (version != null && folder != null) {
            val file = File(folder, "$hash-$version.jpg")
            if (file.isFile) return "file://${file.absolutePath}"
        }
        return fallback?.takeUnless { "/$DIR_NAME/" in it }
    }

    /** Saves [bitmap] (already cropped square by the editor) as the cover of the playlist [rawId] names, replacing and deleting any previous cover. */
    suspend fun save(context: Context, rawId: String?, bitmap: Bitmap): Boolean {
        val hash = normalizedKey(rawId)?.let(::hashOf) ?: return false
        init(context)
        return withContext(Dispatchers.IO) {
            synchronized(lock) {
                val folder = dir ?: return@synchronized false
                runCatching {
                    folder.mkdirs()
                    val previous = _versions.value[hash] ?: 0L
                    val version = maxOf(System.currentTimeMillis(), previous + 1)
                    val temp = File(folder, "$hash-$version.tmp")
                    temp.outputStream().use { out ->
                        check(bitmap.compress(Bitmap.CompressFormat.JPEG, 90, out))
                    }
                    val target = File(folder, "$hash-$version.jpg")
                    check(temp.renameTo(target)) { "cover rename failed" }
                    folder.listFiles()
                        ?.filter { it.name.startsWith("$hash-") && it != target }
                        ?.forEach { it.delete() }
                    _versions.value = _versions.value + (hash to version)
                    true
                }.getOrElse {
                    folder.listFiles()
                        ?.filter { file -> file.name.startsWith("$hash-") && file.name.endsWith(".tmp") }
                        ?.forEach { file -> file.delete() }
                    false
                }
            }
        }
    }

    /** Takes the custom cover off the playlist [rawId] names and deletes its file, so the surface falls back to the default artwork. */
    suspend fun reset(context: Context, rawId: String?): Boolean {
        val hash = normalizedKey(rawId)?.let(::hashOf) ?: return false
        init(context)
        return withContext(Dispatchers.IO) {
            synchronized(lock) {
                val existed = hash in _versions.value
                dir?.listFiles()
                    ?.filter { it.name.startsWith("$hash-") }
                    ?.forEach { it.delete() }
                if (existed) _versions.value = _versions.value - hash
                existed
            }
        }
    }

    private fun hashOf(normalizedKey: String): String =
        MessageDigest.getInstance("SHA-256")
            .digest(normalizedKey.toByteArray(Charsets.UTF_8))
            .joinToString("") { "%02x".format(it) }

    private val FILE_NAME = Regex("""([0-9a-f]{64})-(\d+)\.jpg""")
}
