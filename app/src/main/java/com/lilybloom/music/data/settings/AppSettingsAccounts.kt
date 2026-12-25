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

internal fun AppSettings.setLastfmEnabledImpl(value: Boolean) {
    lastfmEnabled.value = value
    prefs.edit().putBoolean(KEY_LASTFM_ENABLED, value).apply()
}

internal fun AppSettings.setLastfmUsernameImpl(value: String) {
    lastfmUsername.value = value
    prefs.edit().putString(KEY_LASTFM_USERNAME, value).apply()
}

internal fun AppSettings.setLastfmSessionKeyImpl(value: String) {
    lastfmSessionKey.value = value
    putSecret(KEY_LASTFM_SESSION_KEY, value)
    if (value.isBlank()) ScrobbleRetry.clearLastFm()
}

internal fun AppSettings.setLastfmApiKeyImpl(value: String) {
    lastfmApiKey.value = value
    putSecret(KEY_LASTFM_API_KEY, value)
}

internal fun AppSettings.setLastfmSecretImpl(value: String) {
    lastfmSecret.value = value
    putSecret(KEY_LASTFM_SECRET, value)
}

internal fun AppSettings.setLastfmEndpointImpl(value: String) {
    lastfmEndpoint.value = value
    prefs.edit().putString(KEY_LASTFM_ENDPOINT, value).apply()
}

internal fun AppSettings.setSpotifySpdcTokenImpl(value: String) {
    spotifySpdcToken.value = value
    putSecret(KEY_SPOTIFY_SPDC_TOKEN, value)
    SpotifyToken.invalidate()
}

internal fun AppSettings.setLastfmScrobbleEnabledImpl(value: Boolean) {
    lastfmScrobbleEnabled.value = value
    if (!value) lastfmNowPlaying.value = false
    prefs.edit()
        .putBoolean(KEY_LASTFM_SCROBBLE_ENABLED, value)
        .putBoolean(KEY_LASTFM_NOW_PLAYING, if (value) lastfmNowPlaying.value else false)
        .apply()
}

internal fun AppSettings.setLastfmNowPlayingImpl(value: Boolean) {
    if (!lastfmScrobbleEnabled.value && value) return
    lastfmNowPlaying.value = value
    prefs.edit().putBoolean(KEY_LASTFM_NOW_PLAYING, value).apply()
}

internal fun AppSettings.setLastfmPrimaryArtistOnlyImpl(value: Boolean) {
    lastfmPrimaryArtistOnly.value = value
    prefs.edit().putBoolean(KEY_LASTFM_PRIMARY_ARTIST_ONLY, value).apply()
}

internal fun AppSettings.setScrobbleMinDurationImpl(value: Int) {
    scrobbleMinDuration.value = value
    prefs.edit().putInt(KEY_SCROBBLE_MIN_DURATION, value).apply()
}

internal fun AppSettings.setScrobbleDelayPercentImpl(value: Float) {
    scrobbleDelayPercent.value = value
    prefs.edit().putFloat(KEY_SCROBBLE_DELAY_PERCENT, value).apply()
}

internal fun AppSettings.setScrobbleDelaySecondsImpl(value: Int) {
    scrobbleDelaySeconds.value = value
    prefs.edit().putInt(KEY_SCROBBLE_DELAY_SECONDS, value).apply()
}

internal fun AppSettings.setListenBrainzEnabledImpl(value: Boolean) {
    listenBrainzEnabled.value = value
    prefs.edit().putBoolean(KEY_LISTENBRAINZ_ENABLED, value).apply()
}

internal fun AppSettings.setListenBrainzTokenImpl(value: String) {
    listenBrainzToken.value = value
    putSecret(KEY_LISTENBRAINZ_TOKEN, value)
    if (value.isBlank()) ScrobbleRetry.clearListenBrainz()
}

internal fun AppSettings.setListenBrainzPrimaryArtistOnlyImpl(value: Boolean) {
    listenBrainzPrimaryArtistOnly.value = value
    prefs.edit().putBoolean(KEY_LISTENBRAINZ_PRIMARY_ARTIST_ONLY, value).apply()
}

internal fun AppSettings.setResonanceEnabledImpl(value: Boolean) {
    resonanceEnabled.value = value
    prefs.edit().putBoolean(KEY_RESONANCE_ENABLED, value).apply()
}

internal fun AppSettings.setResonanceServerImpl(value: String) {
    val normalized = value.trim().trimEnd('/')
    resonanceServer.value = normalized
    prefs.edit().putString(KEY_RESONANCE_SERVER, normalized).apply()
}

internal fun AppSettings.setResonanceUsernameImpl(value: String) {
    val normalized = value.trim()
    resonanceUsername.value = normalized
    prefs.edit().putString(KEY_RESONANCE_USERNAME, normalized).apply()
}

internal fun AppSettings.setResonanceApiKeyImpl(value: String) {
    resonanceApiKey.value = value
    putSecret(KEY_RESONANCE_API_KEY, value)
    if (value.isBlank()) ScrobbleRetry.clearResonance()
}

internal fun AppSettings.setResonancePrimaryArtistOnlyImpl(value: Boolean) {
    resonancePrimaryArtistOnly.value = value
    prefs.edit().putBoolean(KEY_RESONANCE_PRIMARY_ARTIST_ONLY, value).apply()
}

internal fun AppSettings.clearResonanceImpl() {
    setResonanceEnabled(false)
    setResonanceServer("")
    setResonanceUsername("")
    setResonanceApiKey("")
}

internal fun AppSettings.setResonanceThresholdPercentImpl(value: Int) {
    val clamped = value.coerceIn(MIN_RESONANCE_THRESHOLD_PERCENT, MAX_RESONANCE_THRESHOLD_PERCENT)
    resonanceThresholdPercent.value = clamped
    prefs.edit().putInt(KEY_RESONANCE_THRESHOLD_PERCENT, clamped).apply()
}

internal fun AppSettings.setDiscordTokenImpl(value: String) {
    discordToken.value = value
    authStore.discordToken = value.ifEmpty { null }
}

internal fun AppSettings.setDiscordAccountImpl(username: String, name: String, avatar: String?) {
    discordUsername.value = username
    discordName.value = name
    discordAvatar.value = avatar.orEmpty()
    prefs.edit()
        .putString(KEY_DISCORD_USERNAME, username)
        .putString(KEY_DISCORD_NAME, name)
        .putString(KEY_DISCORD_AVATAR, avatar.orEmpty())
        .apply()
}

internal fun AppSettings.setDiscordRpcEnabledImpl(value: Boolean) {
    discordRpcEnabled.value = value
    prefs.edit().putBoolean(KEY_DISCORD_RPC_ENABLED, value).apply()
}

internal fun AppSettings.setDiscordUseDetailsImpl(value: Boolean) {
    discordUseDetails.value = value
    prefs.edit().putBoolean(KEY_DISCORD_USE_DETAILS, value).apply()
}

internal fun AppSettings.setDiscordShowAudioQualityImpl(value: Boolean) {
    discordShowAudioQuality.value = value
    prefs.edit().putBoolean(KEY_DISCORD_SHOW_AUDIO_QUALITY, value).apply()
}

internal fun AppSettings.setDiscordAdvancedModeImpl(value: Boolean) {
    discordAdvancedMode.value = value
    prefs.edit().putBoolean(KEY_DISCORD_ADVANCED_MODE, value).apply()
}

internal fun AppSettings.setDiscordStatusImpl(value: String) {
    discordStatus.value = value
    prefs.edit().putString(KEY_DISCORD_STATUS, value).apply()
}

internal fun AppSettings.setDiscordActivityTypeImpl(value: String) {
    discordActivityType.value = value
    prefs.edit().putString(KEY_DISCORD_ACTIVITY_TYPE, value).apply()
}

internal fun AppSettings.setDiscordActivityNameImpl(value: String) {
    discordActivityName.value = value
    prefs.edit().putString(KEY_DISCORD_ACTIVITY_NAME, value).apply()
}

internal fun AppSettings.setDiscordButton1TextImpl(value: String) {
    discordButton1Text.value = value
    prefs.edit().putString(KEY_DISCORD_BUTTON_1_TEXT, value).apply()
}

internal fun AppSettings.setDiscordButton1VisibleImpl(value: Boolean) {
    discordButton1Visible.value = value
    prefs.edit().putBoolean(KEY_DISCORD_BUTTON_1_VISIBLE, value).apply()
}

internal fun AppSettings.setDiscordButton2TextImpl(value: String) {
    discordButton2Text.value = value
    prefs.edit().putString(KEY_DISCORD_BUTTON_2_TEXT, value).apply()
}

internal fun AppSettings.setDiscordButton2VisibleImpl(value: Boolean) {
    discordButton2Visible.value = value
    prefs.edit().putBoolean(KEY_DISCORD_BUTTON_2_VISIBLE, value).apply()
}

internal fun AppSettings.setDiscordInfoDismissedImpl(value: Boolean) {
    discordInfoDismissed.value = value
    prefs.edit().putBoolean(KEY_DISCORD_INFO_DISMISSED, value).apply()
}

internal fun AppSettings.setReplayGenresImpl(value: Boolean) {
    replayGenres.value = value
    prefs.edit().putBoolean(KEY_REPLAY_GENRES, value).apply()
}

internal fun AppSettings.setFilterNonMusicAudioImpl(value: Boolean) {
    filterNonMusicAudio.value = value
    prefs.edit().putBoolean(KEY_FILTER_NON_MUSIC_AUDIO, value).apply()
}

internal fun AppSettings.setLocalMusicSortImpl(value: LocalMusicSort) {
    localMusicSort.value = value
    prefs.edit().putString(KEY_LOCAL_MUSIC_SORT, value.name).apply()
}

internal fun AppSettings.setDownloadedMusicSortImpl(value: LocalMusicSort) {
    downloadedMusicSort.value = value
    prefs.edit().putString(KEY_DOWNLOADED_MUSIC_SORT, value.name).apply()
}

internal fun AppSettings.setLibrarySortImpl(value: LibrarySort) {
    librarySort.value = value
    prefs.edit().putString(KEY_LIBRARY_SORT, value.name).apply()
}

internal fun AppSettings.setDetailSongSortImpl(browseId: String, value: SongSort) {
    detailSongSorts.value = detailSongSorts.value + (browseId to value)
    prefs.edit().putString(
        KEY_DETAIL_SONG_SORTS,
        detailSongSorts.value.entries.joinToString(",") { (id, sort) -> "$id=${sort.name}" },
    ).apply()
}

internal fun AppSettings.setLocalMusicViewTypeImpl(value: LibraryViewType) {
    localMusicViewType.value = value
    prefs.edit().putString(KEY_LOCAL_MUSIC_VIEW_TYPE, value.name).apply()
}

internal fun AppSettings.setDownloadedMusicViewTypeImpl(value: LibraryViewType) {
    downloadedMusicViewType.value = value
    prefs.edit().putString(KEY_DOWNLOADED_MUSIC_VIEW_TYPE, value.name).apply()
}

internal fun AppSettings.setLocalMusicFolderUriImpl(value: String) {
    localMusicFolderUri.value = value
    prefs.edit().putString(KEY_LOCAL_MUSIC_FOLDER_URI, value).apply()
}

internal fun AppSettings.setWebDavUrlImpl(value: String) {
    val normalized = value.trim().trimEnd('/')
    webdavUrl.value = normalized
    prefs.edit().putString(KEY_WEBDAV_URL, normalized).apply()
    publishWebDavAuth()
}

internal fun AppSettings.setWebDavUsernameImpl(value: String) {
    val normalized = value.trim()
    webdavUsername.value = normalized
    prefs.edit().putString(KEY_WEBDAV_USERNAME, normalized).apply()
    publishWebDavAuth()
}

internal fun AppSettings.setWebDavPasswordImpl(value: String) {
    webdavPassword.value = value
    authStore.webdavPassword = value.ifEmpty { null }
    publishWebDavAuth()
}

internal fun AppSettings.clearWebDavImpl() {
    setWebDavUrl("")
    setWebDavUsername("")
    setWebDavPassword("")
}

internal fun AppSettings.setSmbHostImpl(value: String) {
    val normalized = value.trim()
    smbHost.value = normalized
    prefs.edit().putString(KEY_SMB_HOST, normalized).apply()
    publishSmbAuth()
}

internal fun AppSettings.setSmbShareImpl(value: String) {
    val normalized = value.trim().trim('/')
    smbShare.value = normalized
    prefs.edit().putString(KEY_SMB_SHARE, normalized).apply()
    publishSmbAuth()
}

internal fun AppSettings.setSmbBasePathImpl(value: String) {
    val normalized = value.trim().trim('/')
    smbBasePath.value = normalized
    prefs.edit().putString(KEY_SMB_BASE_PATH, normalized).apply()
    publishSmbAuth()
}

internal fun AppSettings.setSmbUsernameImpl(value: String) {
    val normalized = value.trim()
    smbUsername.value = normalized
    prefs.edit().putString(KEY_SMB_USERNAME, normalized).apply()
    publishSmbAuth()
}

internal fun AppSettings.setSmbPasswordImpl(value: String) {
    smbPassword.value = value
    authStore.smbPassword = value.ifEmpty { null }
    publishSmbAuth()
}

internal fun AppSettings.clearSmbImpl() {
    setSmbHost("")
    setSmbShare("")
    setSmbBasePath("")
    setSmbUsername("")
    setSmbPassword("")
}

internal fun AppSettings.publishSmbAuth() {
    if (!this::prefs.isInitialized || !this::authStore.isInitialized) return
    com.lilybloom.music.data.smb.SmbAuth.update(
        smbHost.value,
        smbShare.value,
        smbBasePath.value,
        smbUsername.value,
        smbPassword.value,
    )
}

internal fun AppSettings.publishWebDavAuth() {
    if (!this::prefs.isInitialized || !this::authStore.isInitialized) return
    com.lilybloom.music.data.webdav.WebDavAuth.update(
        webdavUrl.value,
        webdavUsername.value,
        webdavPassword.value,
    )
}

internal fun AppSettings.readLocalMusicSort(key: String): LocalMusicSort =
    prefs.getString(key, null)
        ?.let { saved -> LocalMusicSort.entries.firstOrNull { it.name == saved } }
        ?: LocalMusicSort.TITLE_ASC

internal fun AppSettings.readLibraryViewType(key: String): LibraryViewType =
    prefs.getString(key, null)
        ?.let { saved -> LibraryViewType.entries.firstOrNull { it.name == saved } }
        ?: LibraryViewType.LIST

internal fun AppSettings.togglePinnedPlaylistImpl(browseId: String): Boolean {
    val current = pinnedPlaylists.value
    val updated = when {
        browseId in current -> current - browseId
        current.size >= MAX_PINNED_PLAYLISTS -> return false
        else -> current + browseId
    }
    pinnedPlaylists.value = updated
    prefs.edit().putString(KEY_PINNED_PLAYLISTS, updated.joinToString(",")).apply()
    return browseId in updated
}

internal fun AppSettings.readDetailSongSorts(): Map<String, SongSort> =
    prefs.getString(KEY_DETAIL_SONG_SORTS, null)
        ?.split(",")
        ?.mapNotNull { entry ->
            val id = entry.substringBefore('=', "")
            val sort = SongSort.entries.firstOrNull { it.name == entry.substringAfter('=', "") }
            if (id.isBlank() || sort == null) null else id to sort
        }
        ?.toMap()
        ?: emptyMap()

internal fun AppSettings.readPinnedPlaylists(): List<String> {
    val stored = prefs.getString(KEY_PINNED_PLAYLISTS, null) ?: return emptyList()
    return stored.split(",").filter { it.isNotBlank() }
}

internal fun AppSettings.clearDiscordAccountImpl() {
    setDiscordToken("")
    setDiscordAccount("", "", null)
}

internal fun AppSettings.exportPrefsImpl(): Map<String, Any?> {
    if (!this::prefs.isInitialized) return emptyMap()
    return prefs.all.filterKeys { it !in SECRETS && it !in DEVICE_LOCAL }
}
