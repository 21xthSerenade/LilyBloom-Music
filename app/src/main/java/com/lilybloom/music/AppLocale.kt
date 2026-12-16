package com.lilybloom.music

import android.content.Context
import android.content.res.Configuration
import android.os.LocaleList
import java.util.Locale

/**
 * The chosen app language, persisted synchronously by the app itself.
 *
 * AppCompatDelegate.setApplicationLocales is asynchronous on some Android
 * versions, and the language change restarts the whole process immediately
 * after calling it. That race could kill the process before the new locale
 * was stored, leaving the bottom bar, Settings and every other app string
 * in the previous language while shared Compose resources moved on. A
 * synchronous commit here, applied in attachBaseContext before any string
 * resolves, makes the chosen language the only one that can render.
 */
object AppLocale {
    private const val PREFS = "app_locale"
    private const val KEY_TAG = "tag"

    fun storedTag(context: Context): String? =
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getString(KEY_TAG, null)

    fun store(context: Context, tag: String) {
        // commit(), not apply(): the process exits right after this.
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            .edit().putString(KEY_TAG, tag).commit()
    }

    fun wrap(base: Context): Context {
        val tag = storedTag(base) ?: return base
        val locale = Locale.forLanguageTag(tag)
        Locale.setDefault(locale)
        val config = Configuration(base.resources.configuration)
        config.setLocales(LocaleList(locale))
        config.setLayoutDirection(locale)
        return base.createConfigurationContext(config)
    }
}
