package com.lilybloom.music.lockscreen

import android.content.Context
import android.content.SharedPreferences
import com.lilybloom.music.island.DynamicIslandNotificationListener

/** Which other apps currently have a notification up. */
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

    /** Replaces the list. */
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
