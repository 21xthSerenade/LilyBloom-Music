package com.lilybloom.music.island

import android.content.Context
import android.content.Intent
import android.graphics.Typeface
import android.net.Uri
import android.os.Build
import android.provider.Settings
import java.io.File

/** The window path the island actually runs on after detection/override. */
enum class DynamicIslandResolvedHost { SYSTEM_OVERLAY, ACCESSIBILITY }

/**
 * Honest built-in island detection and the shared imported-font store.
 *
 * Android has no official API that reports "this phone has a built-in
 * Dynamic Island", so detection is a heuristic over facts the platform
 * does publish, never an invented capability:
 *
 * 1. The system feature list ([android.content.pm.PackageManager
 *    .getSystemAvailableFeatures]) is scanned for a feature name that
 *    mentions an island, capsule, now bar or live activity surface. A hit
 *    is the strongest signal available.
 * 2. The manufacturer/brand is matched against makers whose current
 *    skins ship a built-in island style surface (Samsung Now Bar, vivo /
 *    iQOO, OPPO / OnePlus / realme, HONOR, HUAWEI, Infinix / TECNO,
 *    Nothing). Motorola, Xiaomi / Redmi / POCO and Google are deliberately
 *    not in that set: their skins have no such surface, so they take the
 *    accessibility fallback.
 * 3. A display cutout on the status bar line is supporting evidence only;
 *    it never decides alone.
 *
 * When a built-in island is detected (or the listener forces System), the
 * island runs in a plain application overlay window and needs only the
 * draw-over-other-apps permission, no accessibility service. Otherwise it
 * runs in the accessibility overlay, the one window that may rest exactly
 * on the status bar line. The listener can override either way in
 * Settings; nothing is gated on the result.
 */
object DynamicIslandHost {

    /** What detection found, for the Settings row to show honestly. */
    data class Detection(
        val builtInIslandLikely: Boolean,
        val manufacturer: String,
        val matchedFeature: String?,
    )

    private val BUILT_IN_MANUFACTURERS = setOf(
        "samsung", "vivo", "iqoo", "oppo", "oneplus", "realme",
        "honor", "huawei", "infinix", "tecno", "nothing",
    )

    private val FEATURE_HINTS = listOf(
        "island", "capsule", "nowbar", "now_bar", "live_activity",
        "liveactivity", "dynamic_bar", "magic_capsule", "aqua_dynamics",
    )

    @Volatile
    private var cachedDetection: Detection? = null

    fun detect(context: Context): Detection {
        cachedDetection?.let { return it }
        val manufacturer = (Build.MANUFACTURER ?: "").trim()
        val brand = (Build.BRAND ?: "").trim()
        val matchedFeature = runCatching {
            context.packageManager.systemAvailableFeatures
                .mapNotNull { it.name?.lowercase() }
                .firstOrNull { name -> FEATURE_HINTS.any { hint -> hint in name } }
        }.getOrNull()
        val makerKnown = manufacturer.lowercase() in BUILT_IN_MANUFACTURERS ||
            brand.lowercase() in BUILT_IN_MANUFACTURERS
        // Samsung's Now Bar arrived with One UI 7 on Android 15; an older
        // Samsung has no built-in island surface to prefer.
        val samsungTooOld = manufacturer.equals("samsung", ignoreCase = true) &&
            Build.VERSION.SDK_INT < Build.VERSION_CODES.VANILLA_ICE_CREAM
        return Detection(
            builtInIslandLikely = matchedFeature != null || (makerKnown && !samsungTooOld),
            manufacturer = manufacturer.ifBlank { brand },
            matchedFeature = matchedFeature,
        ).also { cachedDetection = it }
    }

    /** The host for [mode] on this phone. */
    fun resolve(context: Context, mode: DynamicIslandHostMode): DynamicIslandResolvedHost =
        when (mode) {
            DynamicIslandHostMode.SYSTEM -> DynamicIslandResolvedHost.SYSTEM_OVERLAY
            DynamicIslandHostMode.ACCESSIBILITY -> DynamicIslandResolvedHost.ACCESSIBILITY
            DynamicIslandHostMode.AUTO ->
                if (detect(context).builtInIslandLikely) {
                    DynamicIslandResolvedHost.SYSTEM_OVERLAY
                } else {
                    DynamicIslandResolvedHost.ACCESSIBILITY
                }
        }

    /** Whether the plain system overlay path may draw right now. */
    fun canDrawSystemOverlay(context: Context): Boolean =
        runCatching { Settings.canDrawOverlays(context) }.getOrDefault(false)

    /** The system screen where draw-over-other-apps is granted. */
    fun systemOverlaySettingsIntent(context: Context): Intent =
        Intent(
            Settings.ACTION_MANAGE_OVERLAY_PERMISSION,
            Uri.parse("package:" + context.packageName),
        )
}

/**
 * The shared imported-font store convention: font files live in
 * filesDir/imported_fonts and the chosen one is recorded in the
 * "imported_fonts" SharedPreferences under "selected_font_path". The
 * island reads and writes exactly that, so a font imported anywhere in
 * the app is the same font here.
 */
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

    /**
     * Copies the picked document into the store after validating it: the
     * name must end in .ttf or .otf and the platform must load a real
     * typeface from the copied bytes. Returns the stored file, or null
     * when the pick is not a usable font; nothing is selected then.
     */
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

    /**
     * A typeface loaded from [file], or null when the file is not a font
     * the platform can read. [Typeface.createFromFile] throws on some
     * invalid files and quietly returns the default on others, so both
     * are treated as "not a font" here.
     */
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
