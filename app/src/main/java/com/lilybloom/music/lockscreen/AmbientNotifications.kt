package com.lilybloom.music.lockscreen

import android.content.Context
import android.content.SharedPreferences
import com.lilybloom.music.island.DynamicIslandNotificationListener

/**
 * Which other apps currently have a notification up, for the row of
 * icons at the foot of the ambient lock-screen player.
 *
 * Fed by [DynamicIslandNotificationListener] — the same optional
 * notification access the island already asks for, so the listener
 * grants it once for both. Only package names are kept, in posting
 * order: no notification text, sender or content is read or stored,
 * and the icons themselves are loaded from PackageManager when the
 * ambient screen draws. Without the access nothing is published, the
 * row simply is not there, and the player works exactly the same —
 * the permission is an extra, never a gate.
 */
object AmbientNotifications {

    private const val PREFS_NAME = "lilybloom_ambient_notifications"
    private const val KEY_PACKAGES = "packages"

    /** Most icons the foot of the player carries before it crowds. */
    const val MAX_ICONS = 8

    fun prefs(context: Context): SharedPreferences =
        context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

    /** Packages with a live notification, oldest first, capped. */
    fun load(context: Context): List<String> =
        prefs(context).getString(KEY_PACKAGES, null)
            ?.split('\n')
            ?.filter { it.isNotBlank() }
            .orEmpty()

    /**
     * Replaces the list. Called by the listener on every post, removal
     * and (re)connect, with the system's own active set, so a missed
     * event corrects itself on the next one.
     */
    fun publish(context: Context, packages: List<String>) {
        val cleaned = packages.distinct().take(MAX_ICONS)
        prefs(context).edit()
            .putString(KEY_PACKAGES, cleaned.joinToString("\n"))
            .apply()
    }

    /** Whether the optional notification access is granted. */
    fun isAccessEnabled(context: Context): Boolean =
        DynamicIslandNotificationListener.isEnabled(context)
}
