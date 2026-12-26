package com.lilybloom.music.ui.fonts

import android.content.Context
import android.graphics.Paint
import android.graphics.Typeface
import android.net.Uri
import android.os.Build
import android.provider.OpenableColumns
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import com.lilybloom.music.R
import java.io.File
import java.security.MessageDigest
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.withContext

/** The listener's own font files, shared by every surface that sets lyrics in type. */

/** One imported font: where its validated copy lives, and what to call it. */
data class ImportedFont(val name: String, val path: String)

object ImportedFonts {

    /** The shared preferences file every lane reads the selection from. */
    const val PREFS_NAME = "imported_fonts"

    /** The selected font's absolute path, or absent for none. */
    const val KEY_SELECTED_PATH = "selected_font_path"

    /** Which face is selected overall: a [BuiltInLyricFont] id. */
    const val KEY_SELECTED_CHOICE = "selected_font_choice"

    /** [KEY_SELECTED_CHOICE]'s value when an imported file is selected. */
    const val CHOICE_IMPORTED = "imported"

    private const val KEY_NAMES = "font_names"
    private const val DIR_NAME = "imported_fonts"

    /** A sanity stop, not a gate: a real text face is well under this. */
    private const val MAX_FONT_BYTES = 32L * 1024 * 1024

    private val selected = MutableStateFlow<String?>(null)

    /** The selection as it changes, for surfaces already on screen. */
    val selectedPath: StateFlow<String?> = selected.asStateFlow()

    private val choice = MutableStateFlow<String?>(null)

    /** The overall choice as it changes; see [KEY_SELECTED_CHOICE]. */
    val selectedChoice: StateFlow<String?> = choice.asStateFlow()

    private fun prefs(context: Context) =
        context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

    /** Where validated copies live: `filesDir/imported_fonts/`. */
    fun directory(context: Context): File =
        File(context.applicationContext.filesDir, DIR_NAME).apply { mkdirs() }

    /** The selected path from preferences, refreshing [selectedPath] so a selection another. */
    fun refreshSelected(context: Context): String? {
        val path = prefs(context).getString(KEY_SELECTED_PATH, null)
            ?.takeIf { it.isNotBlank() && File(it).isFile }
        selected.value = path
        choice.value = prefs(context).getString(KEY_SELECTED_CHOICE, null)
            ?.takeIf { it.isNotBlank() }
            ?: if (path != null) CHOICE_IMPORTED else BuiltInLyricFonts.first().id
        return path
    }

    /** The overall selected choice id, refreshing both flows. */
    fun refreshChoice(context: Context): String {
        refreshSelected(context)
        return choice.value ?: BuiltInLyricFonts.first().id
    }

    /** Select a face overall: a [BuiltInLyricFont] id. */
    fun selectChoice(context: Context, choiceId: String, importedPath: String? = null) {
        val app = context.applicationContext
        if (choiceId == CHOICE_IMPORTED) {
            val kept = importedPath?.takeIf { File(it).isFile } ?: refreshSelected(app)
            if (kept == null) return
            prefs(app).edit()
                .putString(KEY_SELECTED_CHOICE, CHOICE_IMPORTED)
                .putString(KEY_SELECTED_PATH, kept)
                .apply()
            selected.value = kept
            choice.value = CHOICE_IMPORTED
        } else {
            prefs(app).edit().putString(KEY_SELECTED_CHOICE, choiceId).apply()
            choice.value = choiceId
        }
    }

    /** Select [path] everywhere, or clear the selection with null. */
    fun select(context: Context, path: String?) {
        val kept = path?.takeIf { File(it).isFile }
        prefs(context).edit().apply {
            if (kept == null) {
                remove(KEY_SELECTED_PATH)
                if (prefs(context).getString(KEY_SELECTED_CHOICE, null) == CHOICE_IMPORTED) {
                    putString(KEY_SELECTED_CHOICE, BuiltInLyricFonts.first().id)
                }
            } else {
                putString(KEY_SELECTED_PATH, kept)
            }
        }.apply()
        selected.value = kept
        if (kept == null) refreshSelected(context)
    }

    /** Every imported font on disk, named, oldest first. */
    fun list(context: Context): List<ImportedFont> {
        val names = prefs(context).getStringSet(KEY_NAMES, emptySet()).orEmpty()
            .mapNotNull { entry ->
                val tab = entry.indexOf('\t')
                if (tab <= 0) null else entry.substring(0, tab) to entry.substring(tab + 1)
            }
            .toMap()
        return directory(context).listFiles()
            .orEmpty()
            .filter { it.isFile && isFontFileName(it.name) }
            .sortedBy { it.lastModified() }
            .map { file ->
                ImportedFont(
                    name = names[file.absolutePath]?.takeIf { it.isNotBlank() }
                        ?: file.nameWithoutExtension,
                    path = file.absolutePath,
                )
            }
    }

    /** Copy the picked file in and validate it. */
    suspend fun import(context: Context, uri: Uri): ImportedFont? = withContext(Dispatchers.IO) {
        val app = context.applicationContext
        val displayName = queryDisplayName(app, uri)
        val extension = displayName?.substringAfterLast('.', "")?.lowercase()
            ?.takeIf { it == "ttf" || it == "otf" }
            ?: extensionForMime(app.contentResolver.getType(uri))
            ?: return@withContext null
        val dir = directory(app)
        val staged = File(dir, "importing-${System.nanoTime()}.tmp")
        try {
            val digest = MessageDigest.getInstance("SHA-256")
            var total = 0L
            val input = app.contentResolver.openInputStream(uri) ?: return@withContext null
            input.use { stream ->
                staged.outputStream().use { sink ->
                    val buffer = ByteArray(64 * 1024)
                    while (true) {
                        val read = stream.read(buffer)
                        if (read < 0) break
                        total += read
                        if (total > MAX_FONT_BYTES) return@withContext null
                        digest.update(buffer, 0, read)
                        sink.write(buffer, 0, read)
                    }
                }
            }
            if (total == 0L || !hasFontMagic(staged)) return@withContext null
            if (typefaceFor(staged.absolutePath) == null) return@withContext null
            val hash = digest.digest().joinToString("") { "%02x".format(it) }.take(16)
            val base = (displayName?.substringBeforeLast('.') ?: "font")
                .replace(Regex("[^A-Za-z0-9 _-]"), "").trim()
                .ifBlank { "font" }
                .take(48)
            val target = File(dir, "$base-$hash.$extension")
            if (target.isFile) {
                staged.delete()
            } else if (!staged.renameTo(target)) {
                staged.copyTo(target, overwrite = true)
                staged.delete()
            }
            val name = displayName?.substringBeforeLast('.')?.trim()?.takeIf { it.isNotBlank() }
                ?: base
            rememberName(app, target.absolutePath, name)
            ImportedFont(name = name, path = target.absolutePath)
        } catch (error: Throwable) {
            null
        } finally {
            if (staged.exists()) staged.delete()
        }
    }

    /** Remove an imported font's copy. */
    fun delete(context: Context, path: String) {
        val app = context.applicationContext
        if (refreshSelected(app) == path) select(app, null)
        runCatching { File(path).delete() }
        val names = prefs(app).getStringSet(KEY_NAMES, emptySet()).orEmpty()
            .filterNot { it.startsWith("$path\t") }
            .toSet()
        prefs(app).edit().putStringSet(KEY_NAMES, names).apply()
        typefaceCache.remove(path)
        familyCache.remove(path)
    }

    private val typefaceCache = mutableMapOf<String, Typeface?>()
    private val familyCache = mutableMapOf<String, FontFamily?>()

    /** The face at [path] as a platform [Typeface]. */
    fun typefaceFor(path: String?): Typeface? {
        if (path.isNullOrBlank()) return null
        synchronized(typefaceCache) {
            if (typefaceCache.containsKey(path)) return typefaceCache[path]
        }
        val face = runCatching {
            val file = File(path)
            if (!file.isFile || !hasFontMagic(file)) return@runCatching null
            val loaded = Typeface.createFromFile(file) ?: return@runCatching null
            val paint = Paint().apply { typeface = loaded; textSize = 32f }
            if (paint.measureText("LilyBloom") <= 0f) null else loaded
        }.getOrNull()
        synchronized(typefaceCache) { typefaceCache[path] = face }
        return face
    }

    /** [typefaceFor] at a weight, with whether bold must be faked because the file carries one. */
    fun typefaceFor(path: String?, weight: Int): Pair<Typeface, Boolean>? {
        val base = typefaceFor(path) ?: return null
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            Typeface.create(base, weight.coerceIn(1, 1000), false) to false
        } else {
            val bold = weight >= 600
            Typeface.create(base, if (bold) Typeface.BOLD else Typeface.NORMAL) to
                (weight >= 800)
        }
    }

    /** The face at [path] as a Compose [FontFamily], or null when unusable. */
    fun fontFamilyFor(path: String?): FontFamily? {
        if (path.isNullOrBlank() || typefaceFor(path) == null) return null
        synchronized(familyCache) {
            if (familyCache.containsKey(path)) return familyCache[path]
        }
        val family = runCatching {
            val file = File(path)
            FontFamily(
                Font(file, FontWeight.W400),
                Font(file, FontWeight.W500),
                Font(file, FontWeight.W600),
                Font(file, FontWeight.W700),
                Font(file, FontWeight.W800),
            )
        }.getOrNull()
        synchronized(familyCache) { familyCache[path] = family }
        return family
    }

    /** The selected font's [Typeface], or null when none is selected. */
    fun selectedTypeface(context: Context): Typeface? =
        typefaceFor(refreshSelected(context))

    /** The selected font's [FontFamily], or null when none is selected. */
    fun selectedFontFamily(context: Context): FontFamily? =
        fontFamilyFor(refreshSelected(context))

    private fun rememberName(context: Context, path: String, name: String) {
        val names = prefs(context).getStringSet(KEY_NAMES, emptySet()).orEmpty()
            .filterNot { it.startsWith("$path\t") }
            .toSet() + "$path\t$name"
        prefs(context).edit().putStringSet(KEY_NAMES, names).apply()
    }

    private fun queryDisplayName(context: Context, uri: Uri): String? = runCatching {
        context.contentResolver.query(
            uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null,
        )?.use { cursor ->
            if (cursor.moveToFirst()) {
                val index = cursor.getColumnIndex(OpenableColumns.DISPLAY_NAME)
                if (index >= 0) cursor.getString(index) else null
            } else {
                null
            }
        }
    }.getOrNull()

    private fun extensionForMime(mime: String?): String? = when (mime?.lowercase()) {
        "font/ttf", "application/x-font-ttf", "application/font-sfnt" -> "ttf"
        "font/otf", "application/x-font-otf" -> "otf"
        else -> null
    }

    private fun isFontFileName(name: String): Boolean {
        val lower = name.lowercase()
        return lower.endsWith(".ttf") || lower.endsWith(".otf")
    }

    /** The sfnt signature every TTF/OTF opens with: TrueType outlines (0x00010000 or 'true'). */
    private fun hasFontMagic(file: File): Boolean = runCatching {
        val head = ByteArray(4)
        file.inputStream().use { stream ->
            if (stream.read(head) < 4) return@runCatching false
        }
        val tag = String(head, Charsets.US_ASCII)
        tag == "OTTO" || tag == "true" || tag == "typ1" ||
            (head[0].toInt() == 0 && head[1].toInt() == 1 &&
                head[2].toInt() == 0 && head[3].toInt() == 0)
    }.getOrDefault(false)
}

/** One built-in lyric face: the app's bundled faces and the families Android ships. */
data class BuiltInLyricFont(
    val id: String,
    val labelRes: Int,
    val familyName: String?,
)

/** Every built-in lyric face on offer, app and serif first. */
val BuiltInLyricFonts: List<BuiltInLyricFont> = listOf(
    BuiltInLyricFont("app", R.string.lyric_video_font_app, null),
    BuiltInLyricFont("serif", R.string.lyric_video_font_serif, null),
    BuiltInLyricFont("system", R.string.lyric_video_font_system, "sans-serif"),
    BuiltInLyricFont("sans-light", R.string.lyric_video_font_sans_light, "sans-serif-light"),
    BuiltInLyricFont("sans-medium", R.string.lyric_video_font_sans_medium, "sans-serif-medium"),
    BuiltInLyricFont("condensed", R.string.lyric_video_font_condensed, "sans-serif-condensed"),
    BuiltInLyricFont(
        "condensed-light", R.string.lyric_video_font_condensed_light,
        "sans-serif-condensed-light",
    ),
    BuiltInLyricFont("system-serif", R.string.lyric_video_font_system_serif, "serif"),
    BuiltInLyricFont("mono", R.string.lyric_video_font_mono, "monospace"),
    BuiltInLyricFont("cursive", R.string.lyric_video_font_cursive, "cursive"),
    BuiltInLyricFont("casual", R.string.lyric_video_font_casual, "casual"),
    BuiltInLyricFont("small-caps", R.string.lyric_video_font_small_caps, "sans-serif-smallcaps"),
)

/** A built-in face as a platform [Typeface] at [weight], with whether bold must be faked. */
fun builtInTypeface(
    context: Context,
    font: BuiltInLyricFont,
    weight: Int,
): Pair<Typeface, Boolean> {
    fun bundled(id: Int): Typeface? = runCatching {
        androidx.core.content.res.ResourcesCompat.getFont(context, id)
    }.getOrNull()
    return when (font.id) {
        "app" -> {
            val id = when {
                weight <= 400 -> R.font.sf_pro_display_regular
                weight <= 500 -> R.font.sf_pro_display_medium
                weight <= 600 -> R.font.sf_pro_display_semibold
                weight <= 700 -> R.font.sf_pro_display_bold
                else -> R.font.sf_pro_display_heavy
            }
            (bundled(id) ?: Typeface.DEFAULT_BOLD) to false
        }
        "serif" -> when {
            weight <= 400 -> (bundled(R.font.cormorant_garamond_regular)
                ?: Typeface.SERIF) to false
            weight <= 500 -> (bundled(R.font.cormorant_garamond_regular)
                ?: Typeface.SERIF) to true
            weight <= 700 -> (bundled(R.font.cormorant_garamond_bold)
                ?: Typeface.SERIF) to false
            else -> (bundled(R.font.cormorant_garamond_bold) ?: Typeface.SERIF) to true
        }
        else -> {
            val family = font.familyName ?: "sans-serif"
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
                Typeface.create(Typeface.create(family, Typeface.NORMAL), weight.coerceIn(1, 1000), false) to false
            } else {
                val bold = weight >= 600
                Typeface.create(family, if (bold) Typeface.BOLD else Typeface.NORMAL) to
                    (weight >= 800)
            }
        }
    }
}

/** A built-in face as a Compose [FontFamily], for previews and the player. */
fun builtInFontFamily(context: Context, font: BuiltInLyricFont): FontFamily =
    when (font.id) {
        "app" -> FontFamily(
            Font(R.font.sf_pro_display_regular, FontWeight.W400),
            Font(R.font.sf_pro_display_medium, FontWeight.W500),
            Font(R.font.sf_pro_display_semibold, FontWeight.W600),
            Font(R.font.sf_pro_display_bold, FontWeight.W700),
            Font(R.font.sf_pro_display_heavy, FontWeight.W800),
        )
        "serif" -> FontFamily(
            Font(R.font.cormorant_garamond_regular, FontWeight.W400),
            Font(R.font.cormorant_garamond_bold, FontWeight.W700),
        )
        else -> FontFamily(builtInTypeface(context, font, 400).first)
    }

/** The global lyric face as a Compose [FontFamily]. */
fun ImportedFonts.globalFontFamily(context: Context): FontFamily? =
    when (val id = refreshChoice(context)) {
        CHOICE_IMPORTED -> fontFamilyFor(refreshSelected(context))
        "app" -> null
        else -> BuiltInLyricFonts.firstOrNull { it.id == id }
            ?.let { builtInFontFamily(context, it) }
    }

/** The global lyric face as a [Typeface] at [weight], for canvas painters. */
fun ImportedFonts.globalTypeface(
    context: Context,
    weight: Int,
): Pair<Typeface, Boolean> {
    val id = refreshChoice(context)
    if (id == CHOICE_IMPORTED) {
        typefaceFor(refreshSelected(context), weight)?.let { return it }
    }
    val font = BuiltInLyricFonts.firstOrNull { it.id == id } ?: BuiltInLyricFonts.first()
    return builtInTypeface(context, font, weight)
}
