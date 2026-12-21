package com.lilybloom.music

import android.content.ComponentName
import android.content.Context
import android.content.pm.PackageManager

/**
 * The home-screen icon choices. Each is an `<activity-alias>` in the manifest
 * carrying the launcher intent filter and the default LilyBloom Music label;
 * exactly one is enabled at a time, and [Lily1] is the one the manifest ships
 * enabled, so a fresh install always has a launcher entry.
 *
 * An alias label and icon are static manifest resources: a free-form name or
 * a picked image cannot be written onto the enabled alias at runtime. Those
 * live on the pinned home-screen shortcut instead (see [AppIdentity]); the
 * alias chosen here is never disabled to make room for it.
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
    Lily11("LauncherLily11", R.mipmap.ic_lily_11, R.string.app_icon_lily_11),
    Lily12("LauncherLily12", R.mipmap.ic_lily_12, R.string.app_icon_lily_12),
    Lily13("LauncherLily13", R.mipmap.ic_lily_13, R.string.app_icon_lily_13),
    Lily14("LauncherLily14", R.mipmap.ic_lily_14, R.string.app_icon_lily_14),
    Lily15("LauncherLily15", R.mipmap.ic_lily_15, R.string.app_icon_lily_15),
    Lily16("LauncherLily16", R.mipmap.ic_lily_16, R.string.app_icon_lily_16),
    Lily17("LauncherLily17", R.mipmap.ic_lily_17, R.string.app_icon_lily_17),
    Lily18("LauncherLily18", R.mipmap.ic_lily_18, R.string.app_icon_lily_18),
    Lily19("LauncherLily19", R.mipmap.ic_lily_19, R.string.app_icon_lily_19),
    Lily20("LauncherLily20", R.mipmap.ic_lily_20, R.string.app_icon_lily_20);

    private fun component(context: Context) =
        ComponentName(context.packageName, "com.lilybloom.music.$alias")

    companion object {
        fun current(context: Context): AppIcon {
            val pm = context.packageManager
            return entries.firstOrNull { icon ->
                when (pm.getComponentEnabledSetting(icon.component(context))) {
                    PackageManager.COMPONENT_ENABLED_STATE_ENABLED -> true
                    // Untouched since install, the manifest state stands:
                    // Lily1 ships enabled and every other alias disabled.
                    PackageManager.COMPONENT_ENABLED_STATE_DEFAULT -> icon == Lily1
                    else -> false
                }
            } ?: Lily1
        }

        /**
         * Enables [icon] before disabling the rest, so there is never a
         * moment with no launcher entry and exactly one alias ends active.
         * [PackageManager.DONT_KILL_APP] keeps the running app alive
         * through the switch; some launchers still take a moment to
         * redraw the entry afterwards.
         */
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
