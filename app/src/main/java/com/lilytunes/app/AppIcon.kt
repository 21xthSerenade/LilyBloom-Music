package com.lilytunes.app

import android.content.ComponentName
import android.content.Context
import android.content.pm.PackageManager

/**
 * The home-screen icon choices. Each is an `<activity-alias>` in the manifest
 * carrying the launcher intent filter; exactly one is enabled at a time.
 *
 * The glass icons are adaptive icons whose foreground already holds the finished
 * icon in its own shape (Apple squircle, Samsung squircle or Pixel circle), so
 * [previewRes] — that foreground — shows the variant as designed rather than
 * through the device's launcher mask. The first two keep yesterday's alias
 * names so a choice made before the update stays enabled.
 */
enum class AppIcon(val alias: String, val iconRes: Int, val labelRes: Int, val previewRes: Int? = null) {
    Lily1("LauncherLily1", R.mipmap.ic_lily_1, R.string.app_icon_lily_1),
    Lily2("LauncherLily2", R.mipmap.ic_lily_2, R.string.app_icon_lily_2),
    Lily3("LauncherLily3", R.mipmap.ic_lily_3, R.string.app_icon_lily_3),
    Lily4("LauncherLily4", R.mipmap.ic_lily_4, R.string.app_icon_lily_4),
    Lily5("LauncherLily5", R.mipmap.ic_lily_5, R.string.app_icon_lily_5),
    Lily6("LauncherLily6", R.mipmap.ic_lily_6, R.string.app_icon_lily_6),
    Lily7("LauncherLily7", R.mipmap.ic_lily_7, R.string.app_icon_lily_7),
    Lily8("LauncherLily8", R.mipmap.ic_lily_8, R.string.app_icon_lily_8),
    Lily9("LauncherLily9", R.mipmap.ic_lily_9, R.string.app_icon_lily_9),
    Lily10("LauncherLily10", R.mipmap.ic_lily_10, R.string.app_icon_lily_10),
    Lily11("LauncherLily11", R.mipmap.ic_lily_11, R.string.app_icon_lily_11);

    private fun component(context: Context) =
        ComponentName(context.packageName, "com.lilytunes.app.$alias")

    companion object {
        fun current(context: Context): AppIcon {
            val pm = context.packageManager
            return entries.firstOrNull {
                pm.getComponentEnabledSetting(it.component(context)) ==
                    PackageManager.COMPONENT_ENABLED_STATE_ENABLED
            } ?: Lily1
        }

        /** Enables [icon] before disabling the rest so there is never a moment with no launcher entry. */
        fun apply(context: Context, icon: AppIcon) {
            val pm = context.packageManager
            pm.setComponentEnabledSetting(
                icon.component(context),
                PackageManager.COMPONENT_ENABLED_STATE_ENABLED,
                PackageManager.DONT_KILL_APP,
            )
            entries.filter { it != icon }.forEach {
                pm.setComponentEnabledSetting(
                    it.component(context),
                    PackageManager.COMPONENT_ENABLED_STATE_DISABLED,
                    PackageManager.DONT_KILL_APP,
                )
            }
        }
    }
}
