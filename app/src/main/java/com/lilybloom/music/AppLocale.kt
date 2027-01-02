package com.lilybloom.music

import android.content.Context
import android.content.res.Configuration
import android.os.LocaleList
import java.util.Locale

/** The chosen app language, persisted synchronously by the app itself. */
object AppLocale {
    private const val PREFS = "app_locale"
    private const val KEY_TAG = "tag"

    fun storedTag(context: Context): String? =
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getString(KEY_TAG, null)

    fun store(context: Context, tag: String) {
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            .edit().putString(KEY_TAG, tag).commit()
    }

    fun wrap(base: Context): Context {
        val stored = storedTag(base) ?: return base
        val tag = if (stored == com.lilybloom.music.data.LocaleTags.FOLLOW_SYSTEM) {
            val locales = base.resources.configuration.locales
            com.lilybloom.music.data.LocaleTags.resolveSystemTag(
                (0 until locales.size()).map { locales.get(it).toLanguageTag() },
            )
        } else {
            com.lilybloom.music.data.LocaleTags.supportedAppTag(stored) ?: "en"
        }
        val locale = Locale.forLanguageTag(tag)
        Locale.setDefault(locale)
        val config = Configuration(base.resources.configuration)
        config.setLocales(LocaleList(locale))
        config.setLayoutDirection(locale)
        return base.createConfigurationContext(config)
    }
}
