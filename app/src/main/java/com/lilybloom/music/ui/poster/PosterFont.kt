package com.lilybloom.music.ui.poster

import android.content.Context
import android.graphics.Typeface
import android.net.Uri
import android.provider.OpenableColumns
import androidx.core.content.res.ResourcesCompat
import com.lilybloom.music.R
import java.io.File
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * Imported type for the poster: a TTF or OTF the user picks, copied into
 * the app's own storage and applied by the renderer to preview and export
 * alike.
 *
 * The storage is a shared convention, not this studio's private corner:
 * files live in filesDir/imported_fonts and the chosen one is named by
 * the 'selected_font_path' key of the 'imported_fonts' preferences, so a
 * font imported here is the selected imported font everywhere the app
 * offers one, and one selected elsewhere is offered here.
 */

internal const val IMPORTED_FONTS_DIR = "imported_fonts"
internal const val IMPORTED_FONTS_PREFS = "imported_fonts"
internal const val SELECTED_FONT_PATH_KEY = "selected_font_path"

/** A font file larger than this is not a font this studio will hold. */
private const val MAX_FONT_BYTES = 64L * 1024L * 1024L

internal fun importedFontsDir(context: Context): File =
    File(context.filesDir, IMPORTED_FONTS_DIR).apply { mkdirs() }

/** Every imported font file held, oldest first, for the picker. */
internal fun importedFontFiles(context: Context): List<File> =
    importedFontsDir(context)
        .listFiles { file ->
            file.isFile && (file.extension.equals("ttf", true) ||
                file.extension.equals("otf", true))
        }
        ?.sortedBy { it.lastModified() }
        .orEmpty()

/** The shared selected imported font, when it still exists on disk. */
internal fun selectedImportedFont(context: Context): File? {
    val path = context.getSharedPreferences(IMPORTED_FONTS_PREFS, Context.MODE_PRIVATE)
        .getString(SELECTED_FONT_PATH_KEY, null) ?: return null
    return File(path).takeIf { it.isFile }
}

/** Records [file] as the shared selected imported font, or clears it. */
internal fun selectImportedFont(context: Context, file: File?) {
    context.getSharedPreferences(IMPORTED_FONTS_PREFS, Context.MODE_PRIVATE)
        .edit()
        .apply {
            if (file == null) remove(SELECTED_FONT_PATH_KEY)
            else putString(SELECTED_FONT_PATH_KEY, file.absolutePath)
        }
        .apply()
}

/**
 * The typeface for an imported file, or null when the file cannot be read
 * as a font. A file the platform silently answers with the default face
 * counts as unreadable, so a broken import is refused instead of quietly
 * typesetting the poster in the wrong face.
 */
internal fun importedTypeface(file: File): Typeface? {
    if (!file.isFile || file.length() == 0L) return null
    val face = runCatching { Typeface.createFromFile(file) }.getOrNull() ?: return null
    return face.takeIf { it != Typeface.DEFAULT }
}

/**
 * Validates the picked document as a TTF or OTF and copies it into
 * imported storage, returning the held file. Validation is threefold and
 * all of it must pass: the name carries a .ttf or .otf extension, the
 * opening bytes carry a TrueType or OpenType signature, and the platform
 * can build a real typeface from the copy. A refused pick leaves nothing
 * behind in storage.
 */
internal suspend fun importPosterFont(context: Context, uri: Uri): File? =
    withContext(Dispatchers.IO) {
        runCatching {
            val resolver = context.contentResolver
            var displayName: String? = null
            var declaredSize = -1L
            resolver.query(uri, null, null, null, null)?.use { cursor ->
                if (cursor.moveToFirst()) {
                    val nameIndex = cursor.getColumnIndex(OpenableColumns.DISPLAY_NAME)
                    if (nameIndex >= 0) displayName = cursor.getString(nameIndex)
                    val sizeIndex = cursor.getColumnIndex(OpenableColumns.SIZE)
                    if (sizeIndex >= 0 && !cursor.isNull(sizeIndex)) {
                        declaredSize = cursor.getLong(sizeIndex)
                    }
                }
            }
            val rawName = displayName?.substringAfterLast('/')?.trim().orEmpty()
            val extension = rawName.substringAfterLast('.', "").lowercase()
            if (extension != "ttf" && extension != "otf") return@runCatching null
            if (declaredSize > MAX_FONT_BYTES) return@runCatching null

            val stem = rawName.substringBeforeLast('.')
                .replace(Regex("[^A-Za-z0-9._-]+"), "_")
                .trim('_', '.')
                .ifBlank { "imported-font" }
                .take(80)
            val dir = importedFontsDir(context)
            var target = File(dir, "$stem.$extension")
            var suffix = 2
            while (target.exists()) {
                target = File(dir, "$stem-$suffix.$extension")
                suffix++
            }
            val staging = File(dir, ".${target.name}.part")
            try {
                var copied = 0L
                val signature = ByteArray(4)
                var signatureRead = 0
                resolver.openInputStream(uri)?.use { input ->
                    staging.outputStream().use { output ->
                        val buffer = ByteArray(64 * 1024)
                        while (true) {
                            val read = input.read(buffer)
                            if (read < 0) break
                            if (signatureRead < signature.size) {
                                val take = minOf(signature.size - signatureRead, read)
                                buffer.copyInto(signature, signatureRead, 0, take)
                                signatureRead += take
                            }
                            copied += read
                            if (copied > MAX_FONT_BYTES) return@runCatching null
                            output.write(buffer, 0, read)
                        }
                    }
                } ?: return@runCatching null
                if (copied == 0L || !hasFontSignature(signature, extension)) {
                    return@runCatching null
                }
                if (importedTypeface(staging) == null) return@runCatching null
                if (!staging.renameTo(target)) {
                    staging.copyTo(target, overwrite = false)
                    staging.delete()
                }
                target
            } finally {
                if (staging.exists()) staging.delete()
            }
        }.getOrNull()
    }

/** TrueType and OpenType opening signatures, matched to the extension. */
private fun hasFontSignature(signature: ByteArray, extension: String): Boolean {
    if (signature.size < 4) return false
    val tag = String(signature, Charsets.US_ASCII)
    return when (extension) {
        // 'OTTO' is CFF-flavoured OpenType; a .otf may also carry TrueType
        // outlines under the plain TrueType signature.
        "otf" -> tag == "OTTO" || isTrueTypeSignature(signature, tag)
        else -> isTrueTypeSignature(signature, tag)
    }
}

private fun isTrueTypeSignature(signature: ByteArray, tag: String): Boolean =
    (signature[0].toInt() == 0 && signature[1].toInt() == 1 &&
        signature[2].toInt() == 0 && signature[3].toInt() == 0) ||
        tag == "true" || tag == "typ1"

/**
 * The typeface for a built-in or imported choice, for the renderer's card
 * type and the font popup's sample lines alike, so the sample a choice is
 * picked by is set in the very face the poster will carry. Null only when
 * the face cannot be read at all — an imported file gone or broken — and
 * the caller falls back to the app face, never to a silent substitute
 * wearing the chosen name.
 */
internal fun posterTypeface(
    context: Context,
    font: PosterFont,
    importedPath: String?,
    bold: Boolean,
): Typeface? {
    fun bundled(id: Int): Typeface? =
        runCatching { ResourcesCompat.getFont(context, id) }.getOrNull()
    fun family(name: String): Typeface =
        Typeface.create(name, if (bold) Typeface.BOLD else Typeface.NORMAL)
    return when (font) {
        PosterFont.APP -> bundled(
            if (bold) R.font.sf_pro_display_semibold else R.font.sf_pro_display_regular,
        )
        PosterFont.SERIF -> bundled(
            if (bold) R.font.cormorant_garamond_bold else R.font.cormorant_garamond_regular,
        )
        PosterFont.SYSTEM_SANS -> family("sans-serif")
        PosterFont.SYSTEM_LIGHT -> family("sans-serif-light")
        PosterFont.SYSTEM_MEDIUM -> family("sans-serif-medium")
        PosterFont.SYSTEM_BLACK -> family("sans-serif-black")
        PosterFont.SYSTEM_SERIF -> family("serif")
        PosterFont.MONO -> family("monospace")
        PosterFont.CONDENSED -> family("sans-serif-condensed")
        PosterFont.CURSIVE -> family("cursive")
        PosterFont.CASUAL -> family("casual")
        PosterFont.IMPORTED -> importedPath
            ?.let { importedTypeface(File(it)) }
            ?.let { if (bold) Typeface.create(it, Typeface.BOLD) else it }
    }
}
