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

/** Honest built-in island detection and the shared imported-font store. */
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
        DynamicIslandResolvedHost.SYSTEM_OVERLAY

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
