package com.lilybloom.music.ui.fonts

import android.content.Context
import android.graphics.Paint
import android.graphics.Typeface
import android.net.Uri
import android.os.Build
import android.provider.OpenableColumns
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.lilybloom.music.R
import com.lilybloom.music.ui.components.IosAlertPopup
import java.io.File
import java.security.MessageDigest
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * The listener's own font files, shared by every surface that sets lyrics
 * in type: the player, the Dynamic Island, the lyric video studio and the
 * poster studio. One store, one selection, so a font imported in one
 * place is the font the others offer and use.
 *
 * The on-disk convention every lane reads, whether or not it calls this
 * object: validated copies live in `filesDir/imported_fonts/`, and the
 * selection is the absolute path in SharedPreferences `imported_fonts`
 * under `selected_font_path` (absent or blank means no imported font is
 * selected and each surface keeps its own face). Display names ride in
 * the same preferences under `font_names` as `path<TAB>name` entries;
 * a file without one is named by its file name.
 *
 * Nothing here gates anything: any TTF or OTF the listener picks is
 * copied in, checked that it really is a font Android can set type in,
 * and offered everywhere. A file that is not a font is refused whole —
 * no half copy is left behind — and the caller says so in the app's
 * elegant popup rather than a system dialog.
 */

/** One imported font: where its validated copy lives, and what to call it. */
data class ImportedFont(val name: String, val path: String)

object ImportedFonts {

    /** The shared preferences file every lane reads the selection from. */
    const val PREFS_NAME = "imported_fonts"

    /** The selected font's absolute path, or absent for none. */
    const val KEY_SELECTED_PATH = "selected_font_path"

    /**
     * Which face is selected overall: a [BuiltInLyricFont] id, or
     * [CHOICE_IMPORTED] when the face is the file at [KEY_SELECTED_PATH].
     * Lanes read this first; the path alone only names the last imported
     * font picked. Absent means imported when a path is set, else the
     * app face, so a selection written before this key existed stands.
     */
    const val KEY_SELECTED_CHOICE = "selected_font_choice"

    /** [KEY_SELECTED_CHOICE]'s value when an imported file is selected. */
    const val CHOICE_IMPORTED = "imported"

    private const val KEY_NAMES = "font_names"
    private const val DIR_NAME = "imported_fonts"

    /**
     * A sanity stop, not a gate: a real text face is well under this, and
     * a file past it is a video or an archive picked by mistake, which
     * copying whole into app storage would only waste the listener's room.
     */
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

    /**
     * The selected path from preferences, refreshing [selectedPath] so a
     * selection another lane wrote straight to preferences is picked up.
     * A path whose file has gone reads as no selection.
     */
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

    /**
     * Select a face overall: a [BuiltInLyricFont] id, or [CHOICE_IMPORTED]
     * with the file at [importedPath]. This is the global Settings choice
     * the player follows; a mode's own dropdown may still override it
     * locally without rewriting it.
     */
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

    /**
     * Copy the picked file in and validate it. Returns the imported font,
     * or null when the file is not a usable TTF/OTF — wrong kind, too
     * large to be a face, unreadable, or bytes Android cannot set type
     * in. The copy is staged under a temporary name and only kept once
     * it proves itself, so a refused file leaves nothing behind. The
     * same font imported twice lands on the same copy, by content hash.
     */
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

    /**
     * Remove an imported font's copy. Removing the selected one clears
     * the selection, so no surface is left pointing at a file that is
     * gone; each falls back to its own face.
     */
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

    /**
     * The face at [path] as a platform [Typeface], or null when the file
     * is missing or Android cannot set type in it. Proven by measuring
     * real text, not just by the loader returning something: a broken
     * file can hand back the default face, which would silently set the
     * lyrics in the wrong type instead of saying the import failed.
     */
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

    /**
     * [typefaceFor] at a weight, with whether bold must be faked because
     * the file carries one cut and the system is too old to synthesize
     * the weight. Canvas painters use this; Compose uses [fontFamilyFor].
     */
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

    /**
     * The face at [path] as a Compose [FontFamily], or null when unusable.
     * The one file answers every weight, so a bold lyric line keeps the
     * imported face instead of falling back to a different family.
     */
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

    /**
     * The sfnt signature every TTF/OTF opens with: TrueType outlines
     * (0x00010000 or 'true'), PostScript outlines ('OTTO'), or the old
     * Apple kinds. A collection ('ttcf') is refused: which face inside
     * it the listener meant is not ours to guess.
     */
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

/**
 * One built-in lyric face: the app's bundled faces and the families
 * Android ships. [id] is what preferences and the modes store;
 * [familyName] is the platform family for the system faces, null for the
 * bundled ones, which resolve from resources instead.
 */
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

/**
 * A built-in face as a platform [Typeface] at [weight], with whether bold
 * must be faked. The bundled faces answer from resources; the system
 * families by name, falling back to the device sans where a family is
 * absent rather than failing the surface that asked.
 */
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

/**
 * The global lyric face as a Compose [FontFamily]: the imported file when
 * that is the choice, a built-in family otherwise, and null for the app
 * face, where each surface's own typography already is that face.
 */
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

/** The chosen row's colours, the studios' convention in both themes. */
private val FontSelectedBackground = Color.White
private val FontSelectedForeground = Color(0xFF111114)

/**
 * The lyric font dropdown as the app's elegant popup, shared by the
 * global Settings entry and each mode's own font choice: a search field,
 * every built-in face (the app's, the bundled serif, Android's system
 * families) and every imported TTF/OTF, each row previewing a lyric line
 * in its own type with the selected one checked, an import row that
 * opens the system file picker right here in the popup, and a remove
 * affordance per imported font. A file that is not a font answers with
 * the same popup saying so, never a system dialog.
 *
 * [selectedChoice] is a [BuiltInLyricFont] id or
 * [ImportedFonts.CHOICE_IMPORTED] with [selectedImportedPath] naming the
 * file. [onSelect] hears every pick; whether it becomes the global
 * choice or one mode's local override is the caller's call. Importing
 * always lands in the shared store and selects the new font here.
 * Removing the selected imported font falls back to the app face and
 * reports that pick.
 */
@Composable
fun LyricFontPickerPopup(
    title: String,
    selectedChoice: String,
    selectedImportedPath: String?,
    onSelect: (choiceId: String, importedPath: String?) -> Unit,
    onDismiss: () -> Unit,
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var fonts by remember { mutableStateOf(ImportedFonts.list(context)) }
    var choice by remember(selectedChoice) { mutableStateOf(selectedChoice) }
    var importedPath by remember(selectedImportedPath) { mutableStateOf(selectedImportedPath) }
    var importing by remember { mutableStateOf(false) }
    var invalid by remember { mutableStateOf(false) }
    var query by remember { mutableStateOf("") }

    fun pick(choiceId: String, path: String?) {
        choice = choiceId
        importedPath = path
        if (choiceId == ImportedFonts.CHOICE_IMPORTED && path != null) {
            // The last imported font picked is shared, whichever surface
            // picked it, so the global imported choice names this file.
            ImportedFonts.select(context, path)
        }
        onSelect(choiceId, path)
    }

    val picker = rememberLauncherForActivityResult(
        ActivityResultContracts.OpenDocument(),
    ) { uri ->
        if (uri == null) return@rememberLauncherForActivityResult
        importing = true
        scope.launch {
            val imported = ImportedFonts.import(context, uri)
            importing = false
            if (imported == null) {
                invalid = true
            } else {
                fonts = ImportedFonts.list(context)
                pick(ImportedFonts.CHOICE_IMPORTED, imported.path)
            }
        }
    }

    if (invalid) {
        FontProblemPopup(onDismiss = { invalid = false })
    }
    val needle = query.trim().lowercase()
    val builtIns = BuiltInLyricFonts.filter { font ->
        needle.isEmpty() ||
            context.getString(font.labelRes).lowercase().contains(needle) ||
            font.id.contains(needle)
    }
    val importedShown = fonts.filter { font ->
        needle.isEmpty() || font.name.lowercase().contains(needle)
    }
    IosAlertPopup(onDismiss = onDismiss, widthFraction = 0.88f) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(max = 620.dp)
                .padding(horizontal = 16.dp, vertical = 18.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Text(
                text = title,
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.Bold,
                color = MaterialTheme.colorScheme.onSurface,
            )
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(50))
                    .background(MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.65f))
                    .padding(horizontal = 14.dp, vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Icon(
                    imageVector = Icons.Rounded.Search,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.size(19.dp),
                )
                Box(modifier = Modifier.weight(1f)) {
                    if (query.isEmpty()) {
                        Text(
                            text = stringResource(R.string.font_search_hint),
                            style = MaterialTheme.typography.bodyLarge,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    BasicTextField(
                        value = query,
                        onValueChange = { query = it },
                        singleLine = true,
                        textStyle = TextStyle(
                            color = MaterialTheme.colorScheme.onSurface,
                            fontSize = MaterialTheme.typography.bodyLarge.fontSize,
                        ),
                        cursorBrush = SolidColor(MaterialTheme.colorScheme.onSurface),
                        modifier = Modifier.fillMaxWidth(),
                    )
                }
                if (query.isNotEmpty()) {
                    Box(
                        modifier = Modifier
                            .size(28.dp)
                            .clip(CircleShape)
                            .clickable(role = Role.Button) { query = "" },
                        contentAlignment = Alignment.Center,
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Close,
                            contentDescription = stringResource(R.string.close),
                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.size(16.dp),
                        )
                    }
                }
            }
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f, fill = false)
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                builtIns.forEach { font ->
                    FontChoiceRow(
                        label = stringResource(font.labelRes),
                        family = remember(font.id) { builtInFontFamily(context, font) },
                        selected = choice == font.id,
                        onSelect = { pick(font.id, null) },
                    )
                }
                importedShown.forEach { font ->
                    ImportedFontRow(
                        font = font,
                        selected = choice == ImportedFonts.CHOICE_IMPORTED &&
                            font.path == importedPath,
                        onSelect = { pick(ImportedFonts.CHOICE_IMPORTED, font.path) },
                        onDelete = {
                            val wasSelected =
                                choice == ImportedFonts.CHOICE_IMPORTED &&
                                    font.path == importedPath
                            ImportedFonts.delete(context, font.path)
                            fonts = ImportedFonts.list(context)
                            if (wasSelected) pick(BuiltInLyricFonts.first().id, null)
                        },
                    )
                }
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(14.dp))
                        .background(
                            MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.55f),
                        )
                        .clickable(role = Role.Button, enabled = !importing) {
                            picker.launch(
                                arrayOf(
                                    "font/ttf", "font/otf",
                                    "application/x-font-ttf", "application/x-font-otf",
                                    "application/octet-stream",
                                ),
                            )
                        }
                        .padding(horizontal = 14.dp, vertical = 12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    if (importing) {
                        CircularProgressIndicator(
                            modifier = Modifier.size(20.dp),
                            strokeWidth = 2.5.dp,
                            color = MaterialTheme.colorScheme.onSurface,
                        )
                    } else {
                        Icon(
                            imageVector = Icons.Rounded.Add,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.onSurface,
                            modifier = Modifier.size(20.dp),
                        )
                    }
                    Column {
                        Text(
                            text = stringResource(R.string.imported_font_import),
                            style = MaterialTheme.typography.bodyLarge,
                            fontWeight = FontWeight.SemiBold,
                            color = MaterialTheme.colorScheme.onSurface,
                        )
                        Text(
                            text = stringResource(R.string.imported_font_hint),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
            }
        }
    }
}

/**
 * The imported-only form of [LyricFontPickerPopup], for a surface that
 * only offers the listener's own faces. Selecting writes the shared
 * selection at once; [onSelected] hears the path, or null after the
 * selected font is removed and the app face takes over.
 */
@Composable
fun ImportedFontPickerPopup(
    onDismiss: () -> Unit,
    onSelected: (String?) -> Unit = {},
) {
    val context = LocalContext.current
    LyricFontPickerPopup(
        title = stringResource(R.string.imported_font_title),
        selectedChoice = ImportedFonts.refreshChoice(context),
        selectedImportedPath = ImportedFonts.refreshSelected(context),
        onSelect = { choiceId, path ->
            ImportedFonts.selectChoice(context, choiceId, path)
            onSelected(if (choiceId == ImportedFonts.CHOICE_IMPORTED) path else null)
        },
        onDismiss = onDismiss,
    )
}

/** One built-in face in the picker: its name, and a lyric line in it. */
@Composable
private fun FontChoiceRow(
    label: String,
    family: FontFamily,
    selected: Boolean,
    onSelect: () -> Unit,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(14.dp))
            .background(
                if (selected) {
                    FontSelectedBackground
                } else {
                    MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.55f)
                },
            )
            .border(
                width = 1.dp,
                color = if (selected) {
                    MaterialTheme.colorScheme.outlineVariant
                } else {
                    Color.Transparent
                },
                shape = RoundedCornerShape(14.dp),
            )
            .clickable(role = Role.RadioButton, onClick = onSelect)
            .padding(horizontal = 14.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = label,
                style = MaterialTheme.typography.bodyLarge,
                fontWeight = if (selected) FontWeight.Bold else FontWeight.SemiBold,
                color = if (selected) {
                    FontSelectedForeground
                } else {
                    MaterialTheme.colorScheme.onSurface
                },
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Text(
                text = stringResource(R.string.font_preview_sample),
                style = MaterialTheme.typography.bodyMedium.copy(fontFamily = family),
                color = if (selected) {
                    FontSelectedForeground.copy(alpha = 0.72f)
                } else {
                    MaterialTheme.colorScheme.onSurfaceVariant
                },
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
        if (selected) {
            Icon(
                imageVector = Icons.Rounded.Check,
                contentDescription = null,
                tint = FontSelectedForeground,
                modifier = Modifier.size(20.dp),
            )
        }
    }
}

/** One imported font in the picker, set in its own face. */
@Composable
private fun ImportedFontRow(
    font: ImportedFont,
    selected: Boolean,
    onSelect: () -> Unit,
    onDelete: () -> Unit,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(14.dp))
            .background(
                if (selected) {
                    FontSelectedBackground
                } else {
                    MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.55f)
                },
            )
            .border(
                width = 1.dp,
                color = if (selected) {
                    MaterialTheme.colorScheme.outlineVariant
                } else {
                    Color.Transparent
                },
                shape = RoundedCornerShape(14.dp),
            )
            .clickable(role = Role.RadioButton, onClick = onSelect)
            .padding(start = 14.dp, end = 6.dp, top = 8.dp, bottom = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = font.name,
                style = MaterialTheme.typography.bodyLarge,
                fontWeight = if (selected) FontWeight.Bold else FontWeight.SemiBold,
                color = if (selected) {
                    FontSelectedForeground
                } else {
                    MaterialTheme.colorScheme.onSurface
                },
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Text(
                text = stringResource(R.string.font_preview_sample),
                style = MaterialTheme.typography.bodyMedium.copy(
                    fontFamily = remember(font.path) {
                        ImportedFonts.fontFamilyFor(font.path)
                    },
                ),
                color = if (selected) {
                    FontSelectedForeground.copy(alpha = 0.72f)
                } else {
                    MaterialTheme.colorScheme.onSurfaceVariant
                },
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
        if (selected) {
            Icon(
                imageVector = Icons.Rounded.Check,
                contentDescription = null,
                tint = FontSelectedForeground,
                modifier = Modifier.size(20.dp),
            )
        }
        Box(
            modifier = Modifier
                .size(36.dp)
                .clip(CircleShape)
                .clickable(role = Role.Button, onClick = onDelete),
            contentAlignment = Alignment.Center,
        ) {
            Icon(
                imageVector = Icons.Rounded.Close,
                contentDescription = stringResource(R.string.remove),
                tint = if (selected) {
                    FontSelectedForeground.copy(alpha = 0.62f)
                } else {
                    MaterialTheme.colorScheme.onSurfaceVariant
                },
                modifier = Modifier.size(18.dp),
            )
        }
    }
}

/** The elegant word that a picked file was not a font, and nothing was kept. */
@Composable
fun FontProblemPopup(onDismiss: () -> Unit) {
    IosAlertPopup(onDismiss = onDismiss) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 20.dp, vertical = 20.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Text(
                text = stringResource(R.string.imported_font_title),
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.Bold,
                color = MaterialTheme.colorScheme.onSurface,
            )
            Text(
                text = stringResource(R.string.imported_font_invalid),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Box(
                modifier = Modifier
                    .clip(RoundedCornerShape(50))
                    .background(FontSelectedBackground)
                    .border(
                        width = 1.dp,
                        color = MaterialTheme.colorScheme.outlineVariant,
                        shape = RoundedCornerShape(50),
                    )
                    .clickable(role = Role.Button, onClick = onDismiss)
                    .padding(horizontal = 22.dp, vertical = 10.dp),
            ) {
                Text(
                    text = stringResource(R.string.close),
                    style = MaterialTheme.typography.labelLarge,
                    fontWeight = FontWeight.Bold,
                    color = FontSelectedForeground,
                )
            }
        }
    }
}
