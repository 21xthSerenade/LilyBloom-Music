package com.lilybloom.music.data.settings

import android.content.Context
import android.net.ConnectivityManager
import android.net.Network
import android.net.NetworkCapabilities

internal fun AppSettings.consumeVersionUpdateImpl(currentVersionCode: Int): Boolean {
    val last = prefs.getInt(KEY_LAST_VERSION_CODE, currentVersionCode)
    if (last != currentVersionCode) {
        prefs.edit().putInt(KEY_LAST_VERSION_CODE, currentVersionCode).apply()
    }
    return currentVersionCode > last
}

/** A ceiling saved when there was only one applies to both connections. */
internal fun AppSettings.migrateSingleQuality() {
    val legacy = prefs.getString(KEY_QUALITY_LEGACY, null) ?: return
    prefs.edit()
        .putString(KEY_QUALITY_WIFI, legacy)
        .putString(KEY_QUALITY_CELLULAR, legacy)
        .remove(KEY_QUALITY_LEGACY)
        .apply()
}

internal fun AppSettings.readQuality(key: String): AudioQuality {
    val stored = prefs.getString(key, null) ?: return AudioQuality.LOSSLESS
    return runCatching { AudioQuality.valueOf(stored) }.getOrDefault(AudioQuality.LOSSLESS)
}

/** Write down what the download path was already doing. */
internal fun AppSettings.migrateDownloadQuality() {
    if (prefs.contains(KEY_QUALITY_DOWNLOAD)) return
    prefs.edit().putString(KEY_QUALITY_DOWNLOAD, DownloadQuality.LOSSLESS.name).apply()
}

internal fun AppSettings.readDownloadQuality(): DownloadQuality {
    val stored = prefs.getString(KEY_QUALITY_DOWNLOAD, null) ?: return DownloadQuality.LOSSLESS
    return runCatching { DownloadQuality.valueOf(stored) }.getOrDefault(DownloadQuality.LOSSLESS)
}

/** Track the active network so [effectiveAudioQuality] can answer without touching. */
internal fun AppSettings.watchConnection(context: Context) {
    val manager = context.getSystemService(ConnectivityManager::class.java) ?: return
    val refresh = {
        meteredConnection.value = runCatching {
            if (manager.activeNetwork == null) null else manager.isActiveNetworkMetered
        }.getOrNull()
    }
    refresh()
    runCatching {
        manager.registerDefaultNetworkCallback(
            object : ConnectivityManager.NetworkCallback() {
                override fun onAvailable(network: Network) = refresh()
                override fun onLost(network: Network) = refresh()
                override fun onCapabilitiesChanged(
                    network: Network,
                    capabilities: NetworkCapabilities,
                ) = refresh()
            },
        )
    }
}

internal fun AppSettings.importPrefsImpl(values: Map<String, Any?>) {
    if (!isPrefsInitialized) return
    val kept = prefs.all.filterKeys { it in SECRETS || it in DEVICE_LOCAL }
    prefs.edit().apply {
        clear()
        val incoming = values.filterKeys { it !in SECRETS && it !in DEVICE_LOCAL }
        (kept + incoming).forEach { (key, value) ->
            when (value) {
                is Boolean -> putBoolean(key, value)
                is Int -> putInt(key, value)
                is Long -> putLong(key, value)
                is Float -> putFloat(key, value)
                is String -> putString(key, value)
                is Set<*> -> putStringSet(key, value.filterIsInstance<String>().toSet())
                else -> Unit
            }
        }
    }.apply()
    reload()
}

/**
 * Preferences an export must not carry — credentials, not configuration.
 * See [exportPrefs].
 */

internal val SECRETS = setOf(
    KEY_LASTFM_SESSION_KEY,
    KEY_LASTFM_API_KEY,
    KEY_LASTFM_SECRET,
    KEY_LISTENBRAINZ_TOKEN,
    KEY_RESONANCE_API_KEY,
    KEY_SPOTIFY_SPDC_TOKEN,
    KEY_PROXY_PASSWORD,
)

/** Preferences that describe *this device* rather than this configuration. */
internal val DEVICE_LOCAL = setOf(
    "downloaded_tracks",
    "downloaded_tracks_metadata",
    "downloaded_collections",
    KEY_LOCAL_MUSIC_FOLDER_URI,
    KEY_LAST_VERSION_CODE,
    KEY_ONBOARDING_COMPLETE,
)
