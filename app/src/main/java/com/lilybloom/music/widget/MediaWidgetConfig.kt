package com.lilybloom.music.widget

import android.content.Context
import android.content.SharedPreferences

/** How a widget instance draws its cover. */
internal enum class WidgetStyle {
    /** As shipped: artwork, with the vinyl disc on the large layout. */
    AUTO,

    /** Full-bleed sharp artwork, no disc. */
    ARTWORK,

    /** The sleeve as a vinyl disc over the artwork, at any size. */
    VINYL,

    /** No cover at all: the placeholder gradient and the transport. */
    MINIMAL,

    /** Frosted artwork everywhere, thick glass band, soft ink. */
    LIQUID_GLASS,

    /** Full artwork as a poster: big title, no band, bare transport. */
    POSTER,

    /** Near-black ambient player: dim art, lyric first, bare transport. */
    AMBIENT,
}

/** The glass band's tint. */
internal enum class WidgetGlass {
    /** Follow the system light/dark mode. */
    AUTO,

    /** Smoked glass with light text, whatever the system mode. */
    DARK,

    /** Frosted glass with dark text, whatever the system mode. */
    LIGHT,

    /** Barely-there scrim, no glass sheet; text follows the system. */
    CLEAR,
}

/** Which layout a widget instance draws, against its measured size. */
internal enum class WidgetVariant {
    AUTO,
    COMPACT,
    WIDE,
    LARGE,
}

/**
 * One widget instance's choices, made on the configuration screen the
 * launcher shows at placement (and again on reconfigure, where the host
 * supports it) — see [MediaWidgetConfigActivity].
 *
 * Defaults reproduce the widget exactly as it shipped before the
 * configuration screen existed, so an instance placed earlier, or one
 * whose host never showed the screen, looks and behaves as it always
 * did. Nothing here is a gate: every option is a look or a button the
 * listener may add or remove, and the transport itself is never
 * configurable away.
 */
internal data class MediaWidgetConfig(
    val style: WidgetStyle = WidgetStyle.AUTO,
    val glass: WidgetGlass = WidgetGlass.AUTO,
    val variant: WidgetVariant = WidgetVariant.AUTO,
    val showLyrics: Boolean = true,
    val showLike: Boolean = true,
    val showAmbient: Boolean = true,
    /** The 4×1 capsule ships with Shuffle; the other widgets opt in. */
    val showShuffle: Boolean = false,
    /**
     * Whether this instance has been through the configuration screen.
     * The capsule's ambient button is opt-in there, so "never configured"
     * and "configured, button kept" must not read the same.
     */
    val configured: Boolean = false,
) {
    companion object {
        private const val PREFS_NAME = "lilybloom_widget_config"

        /**
         * [pill] picks the defaults of the 4×1 capsule, which ships with
         * Shuffle and without a lyric line, against the other widgets,
         * which ship the other way round. An instance that has been
         * through the configuration screen has every choice stored, so
         * the defaults only speak for widgets placed before it existed.
         */
        fun load(context: Context, widgetId: Int, pill: Boolean = false): MediaWidgetConfig {
            val prefs = prefs(context)
            fun <T : Enum<T>> enum(key: String, values: Array<T>, fallback: T): T =
                prefs.getString("$widgetId.$key", null)
                    ?.let { name -> values.firstOrNull { it.name == name } }
                    ?: fallback
            return MediaWidgetConfig(
                style = enum("style", WidgetStyle.entries.toTypedArray(), WidgetStyle.AUTO),
                glass = enum("glass", WidgetGlass.entries.toTypedArray(), WidgetGlass.AUTO),
                variant = enum("variant", WidgetVariant.entries.toTypedArray(), WidgetVariant.AUTO),
                showLyrics = prefs.getBoolean("$widgetId.lyrics", !pill),
                showLike = prefs.getBoolean("$widgetId.like", true),
                showAmbient = prefs.getBoolean("$widgetId.ambient", true),
                showShuffle = prefs.getBoolean("$widgetId.shuffle", pill),
                configured = prefs.getBoolean("$widgetId.configured", false),
            )
        }

        fun save(context: Context, widgetId: Int, config: MediaWidgetConfig) {
            prefs(context).edit()
                .putString("$widgetId.style", config.style.name)
                .putString("$widgetId.glass", config.glass.name)
                .putString("$widgetId.variant", config.variant.name)
                .putBoolean("$widgetId.lyrics", config.showLyrics)
                .putBoolean("$widgetId.like", config.showLike)
                .putBoolean("$widgetId.ambient", config.showAmbient)
                .putBoolean("$widgetId.shuffle", config.showShuffle)
                .putBoolean("$widgetId.configured", true)
                .apply()
        }

        /** A removed widget's choices go with it; ids are reused. */
        fun delete(context: Context, widgetId: Int) {
            val editor = prefs(context).edit()
            for (key in KEYS) editor.remove("$widgetId.$key")
            editor.apply()
        }

        private val KEYS = listOf("style", "glass", "variant", "lyrics", "like", "ambient", "shuffle", "configured")

        private fun prefs(context: Context): SharedPreferences =
            context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
    }
}
