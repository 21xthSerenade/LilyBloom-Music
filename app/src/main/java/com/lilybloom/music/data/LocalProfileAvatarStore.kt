package com.lilybloom.music.data

import android.content.Context
import android.graphics.Bitmap
import java.io.File
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.withContext

/** The optional LilyBloom-only profile picture kept on this device. */
object LocalProfileAvatarStore {
    private const val DIR_NAME = "local_profile"
    private const val FILE_PREFIX = "avatar-"
    private val lock = Any()
    private var dir: File? = null

    private val _version = MutableStateFlow<Long?>(null)
    val version: StateFlow<Long?> = _version.asStateFlow()

    fun init(context: Context) {
        synchronized(lock) {
            if (dir != null) return
            val folder = File(context.applicationContext.filesDir, DIR_NAME)
            dir = folder
            val found = folder.listFiles()
                ?.mapNotNull { file ->
                    if (!file.name.startsWith(FILE_PREFIX) || !file.name.endsWith(".jpg")) {
                        if (file.name.endsWith(".tmp")) file.delete()
                        null
                    } else {
                        file.name.removePrefix(FILE_PREFIX).removeSuffix(".jpg").toLongOrNull()
                            ?.let { version -> version to file }
                    }
                }
                ?.maxByOrNull { it.first }
            folder.listFiles()
                ?.filter { it.name.startsWith(FILE_PREFIX) && it != found?.second }
                ?.forEach { it.delete() }
            _version.value = found?.first
        }
    }

    fun model(context: Context): String? {
        init(context)
        val version = _version.value ?: return null
        val file = dir?.let { File(it, "$FILE_PREFIX$version.jpg") } ?: return null
        return if (file.isFile) "file://${file.absolutePath}" else null
    }

    suspend fun save(context: Context, bitmap: Bitmap): Boolean {
        init(context)
        return withContext(Dispatchers.IO) {
            synchronized(lock) {
                val folder = dir ?: return@synchronized false
                runCatching {
                    folder.mkdirs()
                    val previous = _version.value ?: 0L
                    val version = maxOf(System.currentTimeMillis(), previous + 1)
                    val temp = File(folder, "$FILE_PREFIX$version.tmp")
                    temp.outputStream().use { out ->
                        check(bitmap.compress(Bitmap.CompressFormat.JPEG, 92, out))
                    }
                    val target = File(folder, "$FILE_PREFIX$version.jpg")
                    check(temp.renameTo(target)) { "profile avatar rename failed" }
                    folder.listFiles()
                        ?.filter { it.name.startsWith(FILE_PREFIX) && it != target }
                        ?.forEach { it.delete() }
                    _version.value = version
                    true
                }.getOrElse {
                    folder.listFiles()
                        ?.filter { it.name.startsWith(FILE_PREFIX) && it.name.endsWith(".tmp") }
                        ?.forEach { it.delete() }
                    false
                }
            }
        }
    }

    suspend fun reset(context: Context): Boolean {
        init(context)
        return withContext(Dispatchers.IO) {
            synchronized(lock) {
                val existed = _version.value != null
                dir?.listFiles()
                    ?.filter { it.name.startsWith(FILE_PREFIX) }
                    ?.forEach { it.delete() }
                _version.value = null
                existed
            }
        }
    }
}
