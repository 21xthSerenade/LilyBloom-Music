package com.lilybloom.music.data.settings

import com.lilybloom.music.data.model.HomeLayout
import com.lilybloom.music.data.webdav.update
import com.lilybloom.music.ui.components.VideoThumbnails
import com.lilybloom.music.ui.haptics.HapticsSettings
import android.content.Context
import android.content.SharedPreferences
import android.net.ConnectivityManager
import android.net.Network
import android.net.NetworkCapabilities
import androidx.media3.common.Player
import com.lilybloom.music.BuildConfig
import com.lilybloom.music.auth.AuthStore
import com.lilybloom.music.data.Http
import com.lilybloom.music.data.scrobbling.ScrobbleRetry
import com.lilybloom.music.data.canvas.SpotifyToken
import com.lilybloom.music.data.innertube.StreamResolver
import com.lilybloom.music.data.proxy.ProxyConfig
import com.lilybloom.music.data.proxy.ProxyProtocol
import com.lilybloom.music.data.lyrics.LyricMotionStyle
import com.lilybloom.music.data.lyrics.LyricsSource
import com.lilybloom.music.data.proxy.ProxyRouter
import com.lilybloom.music.data.sources.SourceKind
import com.lilybloom.music.playback.AutoMixVisualFeed
import com.lilybloom.music.playback.EqLayout
import com.lilybloom.music.playback.EqualizerPreset
import com.lilybloom.music.ui.player.AutoMixArtworkPreferences
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.serialization.json.Json

internal fun AppSettings.clampCacheLimit(value: Long): Long =
    if (value > MAX_CACHE_LIMIT_BYTES) UNLIMITED_CACHE_LIMIT_BYTES
    else value.coerceAtLeast(DEFAULT_CACHE_LIMIT_BYTES)

internal fun AppSettings.setShowCacheFolderImpl(value: Boolean) {
    showCacheFolder.value = value
    prefs.edit().putBoolean(KEY_SHOW_CACHE_FOLDER, value).apply()
}

internal fun AppSettings.setExportDownloadsImpl(value: Boolean) {
    setDownloadLocationImpl(if (value) DownloadLocation.MUSIC else DownloadLocation.PRIVATE)
}

internal fun AppSettings.setDownloadLocationImpl(value: DownloadLocation) {
    if (value == DownloadLocation.CUSTOM_FOLDER && customDownloadTreeUri.value.isBlank()) return
    downloadLocation.value = value
    exportDownloads.value = value.exportCompatible
    prefs.edit()
        .putString(KEY_DOWNLOAD_LOCATION, value.name)
        .putBoolean(KEY_EXPORT_DOWNLOADS, value.exportCompatible)
        .apply()
}

internal fun AppSettings.setCustomDownloadFolderImpl(uri: String, name: String) {
    if (uri.isBlank()) return
    customDownloadTreeUri.value = uri
    customDownloadFolderName.value = name
    downloadLocation.value = DownloadLocation.CUSTOM_FOLDER
    exportDownloads.value = true
    prefs.edit()
        .putString(KEY_CUSTOM_DOWNLOAD_TREE_URI, uri)
        .putString(KEY_CUSTOM_DOWNLOAD_FOLDER_NAME, name)
        .putString(KEY_DOWNLOAD_LOCATION, DownloadLocation.CUSTOM_FOLDER.name)
        .putBoolean(KEY_EXPORT_DOWNLOADS, true)
        .apply()
}

internal fun AppSettings.setSyncDownloadedPlaylistsImpl(value: Boolean) {
    syncDownloadedPlaylists.value = value
    prefs.edit().putBoolean(KEY_SYNC_DOWNLOADED_PLAYLISTS, value).apply()
}

internal fun AppSettings.setDownloadLikedSongsImpl(value: Boolean) {
    downloadLikedSongs.value = value
    prefs.edit().putBoolean(KEY_DOWNLOAD_LIKED_SONGS, value).apply()
}
