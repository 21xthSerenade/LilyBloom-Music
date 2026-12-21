package com.lilybloom.music

import android.content.Context
import android.content.Intent
import android.content.pm.ShortcutInfo
import android.content.pm.ShortcutManager
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Matrix
import android.graphics.drawable.Icon
import android.media.ExifInterface
import android.net.Uri
import java.io.File
import java.io.FileOutputStream
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * The listener's own name and image for the app, and the honest limits
 * Android puts on both.
 *
 * An `<activity-alias>` carries a static `android:label` and
 * `android:icon` from the manifest; there is no API to give the enabled
 * alias an arbitrary runtime label or an image the listener picked. The
 * twenty built-in icons therefore stay alias choices (see [AppIcon]),
 * which is the one part that really does change the original launcher
 * entry, and the default name stays LilyBloom Music there.
 *
 * A free-form name and a picked image can still reach the home screen
 * through the platform's pinned-shortcut API: a [ShortcutInfo] carries
 * an arbitrary short label and an arbitrary bitmap, and the launcher
 * asks the listener to confirm placing it. That shortcut is an
 * addition, never a replacement — the enabled alias is left exactly as
 * it was, so the original entry cannot be lost by using this. When a
 * shortcut this app pinned is already on the home screen, changing the
 * name or image updates that same shortcut in place instead of asking
 * for a second one.
 */
object AppIdentity {

    /** Longest custom name kept; launchers truncate well before this. */
    const val MAX_NAME_LENGTH = 30

    private const val PREFS = "app_identity"
    private const val KEY_CUSTOM_NAME = "custom_name"
    private const val KEY_USE_CUSTOM_IMAGE = "use_custom_image"
    private const val SHORTCUT_ID = "custom_identity"
    private const val IMAGE_DIR = "app_identity"
    private const val IMAGE_FILE = "custom_icon.png"

    /** Side of the stored square image; ample for every launcher density. */
    private const val IMAGE_SIDE = 512

    private fun prefs(context: Context) =
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)

    /**
     * The custom name, or null when the default stands. A name that is
     * blank, or the default name typed back in, is no custom name at
     * all, so resetting and retyping the default behave the same.
     */
    fun customName(context: Context): String? {
        val stored = prefs(context).getString(KEY_CUSTOM_NAME, null)
            ?.trim()
            ?.take(MAX_NAME_LENGTH)
            ?.takeIf { it.isNotEmpty() }
            ?: return null
        return stored.takeUnless { it == context.getString(R.string.app_name) }
    }

    fun setCustomName(context: Context, name: String?) {
        val cleaned = name?.trim()?.take(MAX_NAME_LENGTH)?.takeIf { it.isNotEmpty() }
        prefs(context).edit().apply {
            if (cleaned == null || cleaned == context.getString(R.string.app_name)) {
                remove(KEY_CUSTOM_NAME)
            } else {
                putString(KEY_CUSTOM_NAME, cleaned)
            }
        }.apply()
        refreshPinnedShortcut(context)
    }

    /** What the shortcut is called: the custom name, else LilyBloom Music. */
    fun displayName(context: Context): String =
        customName(context) ?: context.getString(R.string.app_name)

    /** Whether the picked image, rather than a built-in icon, fronts the shortcut. */
    fun usesCustomImage(context: Context): Boolean =
        prefs(context).getBoolean(KEY_USE_CUSTOM_IMAGE, false) && customImageFile(context).isFile

    fun setUsesCustomImage(context: Context, use: Boolean) {
        prefs(context).edit().putBoolean(KEY_USE_CUSTOM_IMAGE, use).apply()
        refreshPinnedShortcut(context)
    }

    fun customImageFile(context: Context): File =
        File(File(context.filesDir, IMAGE_DIR), IMAGE_FILE)

    /**
     * Stores [uri] as the custom image: decoded upright (EXIF honoured),
     * centre-cropped square and bounded to [IMAGE_SIDE], written beside
     * the old one and renamed over it so a failed write keeps the image
     * that was already chosen. Returns false when the picked file is not
     * a decodable image; nothing is changed then.
     */
    suspend fun saveCustomImage(context: Context, uri: Uri): Boolean =
        withContext(Dispatchers.IO) {
            runCatching {
                val bitmap = decodeUpright(context, uri) ?: return@runCatching false
                val side = minOf(bitmap.width, bitmap.height)
                val square = Bitmap.createBitmap(
                    bitmap,
                    (bitmap.width - side) / 2,
                    (bitmap.height - side) / 2,
                    side,
                    side,
                )
                val scaled = if (side == IMAGE_SIDE) {
                    square
                } else {
                    Bitmap.createScaledBitmap(square, IMAGE_SIDE, IMAGE_SIDE, true)
                }
                val target = customImageFile(context)
                target.parentFile?.mkdirs()
                val staging = File(target.parentFile, "$IMAGE_FILE.tmp")
                FileOutputStream(staging).use { out ->
                    check(scaled.compress(Bitmap.CompressFormat.PNG, 100, out))
                }
                check(staging.renameTo(target)) { "could not store the custom image" }
                true
            }.getOrDefault(false)
        }

    /** Decodes [uri] at a bounded size with its EXIF orientation applied. */
    private fun decodeUpright(context: Context, uri: Uri): Bitmap? {
        val resolver = context.contentResolver
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        resolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it, null, bounds) }
        if (bounds.outWidth <= 0 || bounds.outHeight <= 0) return null
        // Sample by powers of two while the shorter side stays at or
        // above twice the stored side, so the crop keeps clean edges.
        var sample = 1
        while (minOf(bounds.outWidth, bounds.outHeight) / (sample * 2) >= IMAGE_SIDE * 2) {
            sample *= 2
        }
        val options = BitmapFactory.Options().apply {
            inSampleSize = sample
            inPreferredConfig = Bitmap.Config.ARGB_8888
            inScaled = false
        }
        val bitmap = resolver.openInputStream(uri)?.use {
            BitmapFactory.decodeStream(it, null, options)
        } ?: return null
        val orientation = runCatching {
            resolver.openInputStream(uri)?.use { stream ->
                ExifInterface(stream).getAttributeInt(
                    ExifInterface.TAG_ORIENTATION,
                    ExifInterface.ORIENTATION_NORMAL,
                )
            }
        }.getOrNull() ?: ExifInterface.ORIENTATION_NORMAL
        val matrix = Matrix()
        when (orientation) {
            ExifInterface.ORIENTATION_ROTATE_90 -> matrix.postRotate(90f)
            ExifInterface.ORIENTATION_ROTATE_180 -> matrix.postRotate(180f)
            ExifInterface.ORIENTATION_ROTATE_270 -> matrix.postRotate(270f)
            ExifInterface.ORIENTATION_FLIP_HORIZONTAL -> matrix.postScale(-1f, 1f)
            ExifInterface.ORIENTATION_FLIP_VERTICAL -> matrix.postScale(1f, -1f)
            ExifInterface.ORIENTATION_TRANSPOSE -> {
                matrix.postRotate(90f)
                matrix.postScale(-1f, 1f)
            }
            ExifInterface.ORIENTATION_TRANSVERSE -> {
                matrix.postRotate(270f)
                matrix.postScale(-1f, 1f)
            }
        }
        if (matrix.isIdentity) return bitmap
        return Bitmap.createBitmap(bitmap, 0, 0, bitmap.width, bitmap.height, matrix, true)
    }

    /** The stored custom image as a bitmap, for previews and the shortcut. */
    fun customImageBitmap(context: Context): Bitmap? {
        val file = customImageFile(context)
        if (!file.isFile) return null
        return runCatching { BitmapFactory.decodeFile(file.absolutePath) }.getOrNull()
    }

    private fun shortcutManager(context: Context): ShortcutManager? =
        context.getSystemService(ShortcutManager::class.java)

    /** Whether this launcher accepts pinned shortcuts from apps at all. */
    fun pinSupported(context: Context): Boolean =
        runCatching { shortcutManager(context)?.isRequestPinShortcutSupported == true }
            .getOrDefault(false)

    /** Whether the custom shortcut is already placed on the home screen. */
    fun isPinned(context: Context): Boolean = runCatching {
        shortcutManager(context)?.pinnedShortcuts?.any { it.id == SHORTCUT_ID } == true
    }.getOrDefault(false)

    /**
     * The shortcut as it should look right now: the custom name (or the
     * default), the picked image or the built-in icon currently enabled,
     * opening [MainActivity] directly so it keeps working whichever
     * alias is enabled later.
     */
    private fun shortcutInfo(context: Context): ShortcutInfo {
        val icon = if (usesCustomImage(context)) {
            customImageBitmap(context)?.let { Icon.createWithBitmap(it) }
        } else {
            null
        } ?: Icon.createWithResource(context, AppIcon.current(context).iconRes)
        val intent = Intent(context, MainActivity::class.java).apply {
            action = Intent.ACTION_MAIN
            addCategory(Intent.CATEGORY_LAUNCHER)
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP
        }
        return ShortcutInfo.Builder(context, SHORTCUT_ID)
            .setShortLabel(displayName(context))
            .setLongLabel(displayName(context))
            .setIcon(icon)
            .setIntent(intent)
            .build()
    }

    sealed interface PinResult {
        /** The launcher was asked; it shows its own confirmation. */
        data object Requested : PinResult

        /** The placed shortcut was updated in place. */
        data object Updated : PinResult

        /** This launcher does not accept pinned shortcuts from apps. */
        data object Unsupported : PinResult
    }

    /**
     * Places the custom shortcut, or updates it when it is already
     * placed. The enabled launcher alias is never touched here.
     */
    fun pinOrUpdate(context: Context): PinResult {
        val manager = shortcutManager(context) ?: return PinResult.Unsupported
        if (isPinned(context)) {
            val updated = runCatching {
                manager.updateShortcuts(listOf(shortcutInfo(context)))
            }.getOrDefault(false)
            return if (updated) PinResult.Updated else PinResult.Unsupported
        }
        if (!pinSupported(context)) return PinResult.Unsupported
        val requested = runCatching {
            manager.requestPinShortcut(shortcutInfo(context), null)
        }.getOrDefault(false)
        return if (requested) PinResult.Requested else PinResult.Unsupported
    }

    /**
     * Brings an already-placed shortcut along when the name or image
     * changes. A shortcut that was never placed stays unplaced: saving
     * a name is not a request to add anything to the home screen.
     */
    private fun refreshPinnedShortcut(context: Context) {
        if (!isPinned(context)) return
        runCatching {
            shortcutManager(context)?.updateShortcuts(listOf(shortcutInfo(context)))
        }
    }
}
