package com.lilybloom.music.island

import android.content.Context
import android.content.Intent
import android.graphics.Typeface
import android.net.Uri
import android.os.Build
import android.provider.Settings
import java.io.File

/** The shared imported-font store convention. */
object IslandImportedFont {

    private const val PREFS_NAME = "imported_fonts"
    private const val KEY_SELECTED_PATH = "selected_font_path"
    private const val DIR_NAME = "imported_fonts"

    fun directory(context: Context): File =
        File(context.filesDir, DIR_NAME).apply { mkdirs() }

    /** The selected imported font file, when the recorded path still exists. */
    fun selectedFile(context: Context): File? {
        val path = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .getString(KEY_SELECTED_PATH, null) ?: return null
        return File(path).takeIf { it.isFile }
    }

    fun select(context: Context, file: File) {
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .edit().putString(KEY_SELECTED_PATH, file.absolutePath).apply()
    }

    /** Clears the selection and removes the file when it is ours. */
    fun clear(context: Context) {
        val file = selectedFile(context)
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .edit().remove(KEY_SELECTED_PATH).apply()
        if (file != null && file.parentFile == directory(context)) {
            runCatching { file.delete() }
        }
    }

    /** Copies the picked document into the store after validating it. */
    fun importFrom(context: Context, uri: Uri, displayName: String?): File? {
        val name = (displayName ?: uri.lastPathSegment ?: "font")
            .substringAfterLast('/')
        val extension = name.substringAfterLast('.', "").lowercase()
        if (extension != "ttf" && extension != "otf") return null
        val safeName = name.replace(Regex("[^A-Za-z0-9._-]"), "_")
            .ifBlank { "imported_font.$extension" }
        val target = File(directory(context), safeName)
        val copied = runCatching {
            context.contentResolver.openInputStream(uri)?.use { input ->
                target.outputStream().use { output -> input.copyTo(output) }
            } ?: return null
            target.length() > 0L
        }.getOrDefault(false)
        if (!copied || typefaceFromFile(target) == null) {
            runCatching { target.delete() }
            return null
        }
        select(context, target)
        return target
    }

    /** A typeface loaded from [file], or null when the file is not a font the platform can. */
    fun typefaceFromFile(file: File): Typeface? {
        if (!file.isFile) return null
        val loaded = runCatching { Typeface.createFromFile(file) }.getOrNull()
            ?: return null
        return loaded.takeIf { it != Typeface.DEFAULT }
    }

    /** The selected imported typeface, cached by path and modification time. */
    @Volatile
    private var cachedKey: String? = null

    @Volatile
    private var cachedTypeface: Typeface? = null

    fun selectedTypeface(context: Context): Typeface? {
        val file = selectedFile(context) ?: return null
        val key = file.absolutePath + "@" + file.lastModified()
        if (key == cachedKey) return cachedTypeface
        val loaded = typefaceFromFile(file)
        cachedKey = key
        cachedTypeface = loaded
        return loaded
    }
}
