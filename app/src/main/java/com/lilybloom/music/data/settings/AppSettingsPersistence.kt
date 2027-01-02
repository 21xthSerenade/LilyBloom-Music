package com.lilybloom.music.data.settings

import com.lilybloom.music.data.model.HomeLayout
import com.lilybloom.music.data.webdav.update
import com.lilybloom.music.ui.components.VideoThumbnails
import com.lilybloom.music.ui.haptics.HapticsSettings
import android.content.Context
import androidx.media3.common.Player
import com.lilybloom.music.BuildConfig
import com.lilybloom.music.auth.AuthStore
import com.lilybloom.music.data.Http
import com.lilybloom.music.data.proxy.ProxyConfig
import com.lilybloom.music.data.proxy.ProxyProtocol
import com.lilybloom.music.data.lyrics.LyricMotionStyle
import com.lilybloom.music.data.proxy.ProxyRouter
import com.lilybloom.music.playback.EqLayout
import com.lilybloom.music.playback.EqualizerPreset
import com.lilybloom.music.playback.SOUND_PITCH_SEMITONES
import com.lilybloom.music.playback.SoundOctave
import com.lilybloom.music.playback.SoundRoom
import com.lilybloom.music.playback.SoundStyle
import com.lilybloom.music.playback.clampSoundSpeed
import com.lilybloom.music.ui.player.AutoMixArtworkPreferences

internal fun AppSettings.ceilingForImpl(
    wifi: AudioQuality,
    cellular: AudioQuality,
    metered: Boolean?,
    override: AudioQuality?,
): AudioQuality {
    val chosen = if (metered == true) cellular else wifi
    val cap = override ?: return chosen
    return if (chosen.ordinal > cap.ordinal) cap else chosen
}

internal fun AppSettings.initImpl(context: Context, authStore: AuthStore) {
    prefs = context.getSharedPreferences("lilybloom_settings", Context.MODE_PRIVATE)
    this.authStore = authStore
    moveSecretsOutOfSettings()
    com.lilybloom.music.data.spotify.LocalPlaylistStore.init(context)
    com.lilybloom.music.data.PlaylistCoverStore.init(context)
    com.lilybloom.music.data.OfflinePlaylists.init(
        context,
        likedTitle = context.getString(com.lilybloom.music.R.string.auto_liked),
    )
    readAll()
    watchConnection(context)
}

internal fun AppSettings.reloadImpl() {
    if (!isPrefsInitialized) return
    readAll()
}

internal fun AppSettings.setProxyConfigImpl(config: ProxyConfig) {
    if (!isPrefsInitialized) return
    val normalized = config.normalized()
    val previous = proxyConfig
    proxyEnabled.value = normalized.enabled
    proxyProtocol.value = normalized.protocol
    proxyHost.value = normalized.host
    proxyPort.value = normalized.port
    proxyUsername.value = normalized.username
    proxyPassword.value = normalized.password
    putSecret(KEY_PROXY_PASSWORD, normalized.password)
    prefs.edit()
        .putBoolean(KEY_PROXY_ENABLED, normalized.enabled)
        .putString(KEY_PROXY_PROTOCOL, normalized.protocol.name)
        .putString(KEY_PROXY_HOST, normalized.host)
        .putInt(KEY_PROXY_PORT, normalized.port)
        .putString(KEY_PROXY_USERNAME, normalized.username)
        .apply()
    ProxyRouter.setGlobal(normalized)
    if (previous != normalized) Http.evictConnections()
}

/** Credentials ([SECRETS]) live in [authStore]'s encrypted file. */
internal fun AppSettings.moveSecretsOutOfSettings() {
    val stale = SECRETS.filter { prefs.contains(it) }
    if (stale.isEmpty()) return
    stale.forEach { key ->
        val value = prefs.getString(key, null)
        if (!value.isNullOrEmpty() && !authStore.hasSettingSecret(key)) {
            authStore.setSettingSecret(key, value)
        }
    }
    prefs.edit().apply { stale.forEach { remove(it) } }.apply()
}

internal fun AppSettings.secret(key: String): String = authStore.settingSecret(key).orEmpty()

internal fun AppSettings.putSecret(key: String, value: String) = authStore.setSettingSecret(key, value)

internal fun AppSettings.readAll() {
    proxyEnabled.value = prefs.getBoolean(KEY_PROXY_ENABLED, false)
    proxyProtocol.value = runCatching {
        ProxyProtocol.valueOf(prefs.getString(KEY_PROXY_PROTOCOL, null).orEmpty())
    }.getOrDefault(ProxyProtocol.HTTP)
    proxyHost.value = prefs.getString(KEY_PROXY_HOST, "").orEmpty()
    proxyPort.value = prefs.getInt(KEY_PROXY_PORT, 0)
    proxyUsername.value = prefs.getString(KEY_PROXY_USERNAME, "").orEmpty()
    proxyPassword.value = secret(KEY_PROXY_PASSWORD)
    ProxyRouter.setGlobal(proxyConfig)

    migrateSingleQuality()
    audioQualityWifi.value = readQuality(KEY_QUALITY_WIFI)
    audioQualityCellular.value = readQuality(KEY_QUALITY_CELLULAR)
    upgradeLengthSlackSeconds.value = prefs.getInt(
        KEY_UPGRADE_LENGTH_SLACK_SECONDS,
        DEFAULT_UPGRADE_LENGTH_SLACK_SECONDS,
    ).coerceIn(MIN_UPGRADE_LENGTH_SLACK_SECONDS, MAX_UPGRADE_LENGTH_SLACK_SECONDS)
    migrateDownloadQuality()
    downloadQuality.value = readDownloadQuality()
    wifiOnlyDownloads.value = prefs.getBoolean(KEY_WIFI_ONLY_DOWNLOADS, true)
    val legacyExportDownloads = prefs.getBoolean(KEY_EXPORT_DOWNLOADS, false)
    downloadLocation.value = DownloadLocation.fromPersisted(
        prefs.getString(KEY_DOWNLOAD_LOCATION, null),
        legacyExportDownloads,
    )
    customDownloadTreeUri.value = prefs.getString(KEY_CUSTOM_DOWNLOAD_TREE_URI, "").orEmpty()
    customDownloadFolderName.value = prefs.getString(KEY_CUSTOM_DOWNLOAD_FOLDER_NAME, "").orEmpty()
    if (downloadLocation.value == DownloadLocation.CUSTOM_FOLDER &&
        customDownloadTreeUri.value.isBlank()
    ) {
        downloadLocation.value = DownloadLocation.PRIVATE
    }
    exportDownloads.value = downloadLocation.value.exportCompatible
    syncDownloadedPlaylists.value = prefs.getBoolean(KEY_SYNC_DOWNLOADED_PLAYLISTS, false)
    downloadLikedSongs.value = prefs.getBoolean(KEY_DOWNLOAD_LIKED_SONGS, false)
    crossfadeSeconds.value = prefs.getInt(KEY_CROSSFADE, 0)
    smartFadeEnabled.value = prefs.getBoolean(KEY_SMART_FADE, false)
    mixEnabled.value = prefs.getBoolean(KEY_MIX_ENABLED, false)
    mixMode.value = runCatching {
        MixMode.valueOf(prefs.getString(KEY_MIX_MODE, null) ?: MixMode.SAMBUNG.name)
    }.getOrDefault(MixMode.SAMBUNG)
    mixDurationSeconds.value =
        prefs.getInt(KEY_MIX_DURATION, 5).takeIf { it in setOf(3, 5, 8, 12) } ?: 5
    hapticFeedbackEnabled.value = prefs.getBoolean(KEY_HAPTIC_FEEDBACK, true)
    HapticsSettings.enabled = hapticFeedbackEnabled.value
    _autoMixArtwork.value = AutoMixArtworkPreferences(
        artTransition = prefs.getBoolean(KEY_AUTOMIX_ART_TRANSITION, false),
        miniPlayerTransition = prefs.getBoolean(KEY_AUTOMIX_MINI_ART_TRANSITION, false),
    )
    sleepTimerFadeOut.value = prefs.getBoolean(KEY_SLEEP_TIMER_FADE_OUT, true)
    automixPerformanceMode.value = runCatching {
        AutomixPerformanceMode.valueOf(
            prefs.getString(KEY_AUTOMIX_PERFORMANCE_MODE, null) ?: AutomixPerformanceMode.BALANCED.name,
        )
    }.getOrDefault(AutomixPerformanceMode.BALANCED)
    skipSilence.value = prefs.getBoolean(KEY_SKIP_SILENCE, false)
    outputPcmMode.value = runCatching {
        OutputPcmMode.valueOf(
            prefs.getString(KEY_OUTPUT_PCM_MODE, OutputPcmMode.PCM_16.name)
                ?: OutputPcmMode.PCM_16.name,
        )
    }.getOrDefault(OutputPcmMode.PCM_16)
    preferUsbDac.value = prefs.getBoolean(KEY_PREFER_USB_DAC, false)
    bitPerfectMode.value = runCatching {
        BitPerfectMode.valueOf(prefs.getString(KEY_BIT_PERFECT_MODE, null) ?: BitPerfectMode.OFF.name)
    }.getOrDefault(BitPerfectMode.OFF)
    usbAllowFixedVolume.value = prefs.getBoolean(KEY_USB_ALLOW_FIXED_VOLUME, false)
    convertForLimitedDac.value = prefs.getBoolean(KEY_CONVERT_FOR_LIMITED_DAC, false)
    loudnessNormalization.value = prefs.getBoolean(KEY_LOUDNESS_NORMALIZATION, true)
    loudnessOffOnSpeaker.value = prefs.getBoolean(KEY_LOUDNESS_OFF_ON_SPEAKER, true)
    dolbyAtmos.value = prefs.getBoolean(KEY_DOLBY_ATMOS, true)
    directSourceStream.value = prefs.getBoolean(KEY_DIRECT_SOURCE_STREAM, false)
    youtubePremiumAudio.value = prefs.getBoolean(KEY_YOUTUBE_PREMIUM_AUDIO, false)
    spatialAudio.value = prefs.getBoolean(KEY_SPATIAL_AUDIO, false)
    equalizerEnabled.value = prefs.getBoolean(KEY_EQ_ENABLED, false)
    equalizerMode.value = runCatching {
        EqualizerMode.valueOf(prefs.getString(KEY_EQ_MODE, null) ?: EqualizerMode.DYNAMIC.name)
    }.getOrDefault(EqualizerMode.DYNAMIC)
    equalizerToneX.value = prefs.getInt(KEY_EQ_TONE_X, 0).coerceIn(-EqLayout.TONE_STEPS, EqLayout.TONE_STEPS)
    equalizerToneY.value = prefs.getInt(KEY_EQ_TONE_Y, 0).coerceIn(-EqLayout.TONE_STEPS, EqLayout.TONE_STEPS)
    equalizerFocused.value = prefs.getBoolean(KEY_EQ_FOCUSED, false)
    equalizerBalance.value = prefs.getFloat(KEY_EQ_BALANCE, 0f).coerceIn(-1f, 1f)
    equalizerTempoPercent.value =
        prefs.getInt(KEY_EQ_TEMPO_PERCENT, 0).coerceIn(-EqLayout.TONE_PERCENT_RANGE, EqLayout.TONE_PERCENT_RANGE)
    equalizerPitchPercent.value =
        prefs.getInt(KEY_EQ_PITCH_PERCENT, 0).coerceIn(-EqLayout.TONE_PERCENT_RANGE, EqLayout.TONE_PERCENT_RANGE)
    equalizerSampleRatePercent.value =
        prefs.getInt(KEY_EQ_SAMPLE_RATE_PERCENT, 0)
            .coerceIn(-EqLayout.TONE_PERCENT_RANGE, EqLayout.TONE_PERCENT_RANGE)
    equalizerBands.value = readEqualizerBands()
    equalizerPreset.value = EqualizerPreset.matching(equalizerBands.value)
    playbackSpeed.value = clampSoundSpeed(prefs.getFloat(KEY_SPEED, 1.0f))
    soundStyle.value = runCatching {
        SoundStyle.valueOf(prefs.getString(KEY_SOUND_STYLE, null) ?: SoundStyle.ORIGINAL.name)
    }.getOrDefault(SoundStyle.ORIGINAL)
    soundPitchSemitones.value = prefs.getInt(KEY_SOUND_PITCH_SEMITONES, 0)
        .coerceIn(-SOUND_PITCH_SEMITONES, SOUND_PITCH_SEMITONES)
    soundOctave.value = runCatching {
        SoundOctave.valueOf(prefs.getString(KEY_SOUND_OCTAVE, null) ?: SoundOctave.ORIGINAL.name)
    }.getOrDefault(SoundOctave.ORIGINAL)
    soundRoom.value = runCatching {
        SoundRoom.valueOf(prefs.getString(KEY_SOUND_ROOM, null) ?: SoundRoom.HENING.name)
    }.getOrDefault(SoundRoom.HENING)
    karaokeMix.value = com.lilybloom.music.ui.player.KaraokeMix(
        vocals = prefs.getFloat(KEY_KARAOKE_LEVEL, 0.2f).coerceIn(0f, 1f),
        drums = prefs.getFloat(KEY_KARAOKE_DRUMS, 1f).coerceIn(0f, 1f),
        bass = prefs.getFloat(KEY_KARAOKE_BASS, 1f).coerceIn(0f, 1f),
        other = prefs.getFloat(KEY_KARAOKE_OTHER, 1f).coerceIn(0f, 1f),
    )
    themeMode.value = runCatching {
        ThemeMode.valueOf(prefs.getString(KEY_THEME, null) ?: "DARK")
    }.getOrDefault(ThemeMode.DARK)
    appFont.value = runCatching {
        AppFont.valueOf(prefs.getString(KEY_APP_FONT, null) ?: AppFont.DEFAULT.name)
    }.getOrDefault(AppFont.DEFAULT)
    autoplay.value = prefs.getBoolean(KEY_AUTOPLAY, true)
    autoPlayOnBluetoothConnection.value = prefs.getBoolean(KEY_AUTO_PLAY_ON_BLUETOOTH_CONNECTION, false)
    shuffleEnabled.value = prefs.getBoolean(KEY_SHUFFLE_ENABLED, false)
    repeatMode.value = prefs.getInt(KEY_REPEAT_MODE, Player.REPEAT_MODE_OFF)
    showNerdStats.value = prefs.getBoolean(KEY_NERD_STATS, false)
    showBestPart.value = prefs.getBoolean(KEY_BEST_PART, true)
    showListenTogetherButton.value = prefs.getBoolean(KEY_LISTEN_TOGETHER_BUTTON, false)
    keepScreenOn.value = prefs.getBoolean(KEY_KEEP_SCREEN_ON, false)
    reduceAnimation.value = prefs.getBoolean(KEY_REDUCE_ANIMATION, false)
    onboardingComplete.value = prefs.getBoolean(KEY_ONBOARDING_COMPLETE, false)
    highPerformanceMode.value = prefs.getBoolean(KEY_HIGH_PERFORMANCE_MODE, false)
    performanceRefreshRate.value = normalizePerformanceRefreshRate(
        prefs.getInt(KEY_PERFORMANCE_REFRESH_RATE, DEFAULT_PERFORMANCE_REFRESH_RATE),
    )
    stopOnTaskRemoved.value = prefs.getBoolean(KEY_STOP_ON_TASK_REMOVED, false)
    hidePlayerHandle.value = prefs.getBoolean(KEY_HIDE_PLAYER_HANDLE, false)
    hideStatusBarInPlayer.value = prefs.getBoolean(KEY_HIDE_STATUS_BAR_IN_PLAYER, false)
    hideSongStatus.value = prefs.getBoolean(KEY_HIDE_SONG_STATUS, false)
    hideLyricsPreview.value = prefs.getBoolean(KEY_HIDE_LYRICS_PREVIEW, false)
    showPlayerVolume.value = prefs.getBoolean(KEY_SHOW_PLAYER_VOLUME, true)
    lyricsCardLogo.value = prefs.getBoolean(KEY_LYRICS_CARD_LOGO, true)
    showQueueHistory.value = prefs.getBoolean(KEY_SHOW_QUEUE_HISTORY, false)
    swipeToPlayNext.value = prefs.getBoolean(KEY_SWIPE_TO_PLAY_NEXT, false)
    dontRepeatSuggestions.value = prefs.getBoolean(KEY_DONT_REPEAT_SUGGESTIONS, false)
    preferMusicOnly.value = prefs.getBoolean(KEY_PREFER_MUSIC_ONLY, false)
    hideRecents.value = prefs.getBoolean(KEY_HIDE_RECENTS, false)
    hideHomeVideos.value = prefs.getBoolean(KEY_HIDE_HOME_VIDEOS, false)
    hideTopPicks.value = prefs.getBoolean(KEY_HIDE_TOP_PICKS, false)
    homeSpeedDial.value = prefs.getBoolean(KEY_HOME_SPEED_DIAL, false)
    karaokeFeature.value = prefs.getBoolean(KEY_KARAOKE_FEATURE, false)
    hideHomeChips.value = prefs.getBoolean(KEY_HIDE_HOME_CHIPS, false)
    hideHomeMoods.value = prefs.getBoolean(KEY_HIDE_HOME_MOODS, false)
    homeLayout.value = prefs.getString(KEY_HOME_LAYOUT, null)
        ?.let { stored ->
            runCatching { homeLayoutJson.decodeFromString(HomeLayout.serializer(), stored) }.getOrNull()
        }
        ?: HomeLayout.Default
    squareVideoThumbnails.value = prefs.getBoolean(KEY_SQUARE_VIDEO_THUMBNAILS, false)
    VideoThumbnails.square = squareVideoThumbnails.value
    smartVersionAlignment.value = prefs.getBoolean(KEY_SMART_VERSION_ALIGNMENT, true)
    reduceDynamicBlur.value = prefs.getBoolean(KEY_REDUCE_BLUR, false)
    reduceBlurBottomBar.value = prefs.getBoolean(KEY_REDUCE_BLUR_BOTTOM_BAR, false)
    bubbleGlassAlive.value = prefs.getBoolean(KEY_BUBBLE_GLASS_ALIVE, false)
    reduceBlurDialog.value = prefs.getBoolean(KEY_REDUCE_BLUR_DIALOG, false)
    reduceBlurMenu.value = prefs.getBoolean(KEY_REDUCE_BLUR_MENU, false)
    reduceBlurTopBar.value = prefs.getBoolean(KEY_REDUCE_BLUR_TOP_BAR, false)
    reduceBlurPopup.value = prefs.getBoolean(KEY_REDUCE_BLUR_POPUP, false)
    reduceBlurAurora.value = prefs.getBoolean(KEY_REDUCE_BLUR_AURORA, false)
    disableBlendEffects.value = prefs.getBoolean(KEY_DISABLE_BLEND_EFFECTS, false)
    liquidGlass.value = prefs.getBoolean(KEY_LIQUID_GLASS, false)
    glassPerformance.value = prefs.getBoolean(KEY_GLASS_PERFORMANCE, false)
    glassStageVideoBackground.value =
        prefs.getBoolean(KEY_GLASS_STAGE_VIDEO_BACKGROUND, false)
    glassStageLiquidPanels.value =
        prefs.getBoolean(KEY_GLASS_STAGE_LIQUID_PANELS, false)
    progressiveBlur.value = prefs.getBoolean(KEY_PROGRESSIVE_BLUR, false)
    lyricsBlur.value = prefs.getBoolean(KEY_LYRICS_BLUR, true)
    // The offset sign used to run against the LRC convention
    // (positive delayed); flip the stored value once so the same
    // slider position keeps the same timing under the new sign.
    val storedOffsetMs = prefs.getInt(KEY_LYRICS_OFFSET_MS, 0)
        .coerceIn(MIN_LYRICS_OFFSET_MS, MAX_LYRICS_OFFSET_MS)
    lyricsOffsetMs.value = if (prefs.getBoolean(KEY_LYRICS_OFFSET_LRC_SIGN, false)) {
        storedOffsetMs
    } else {
        (-storedOffsetMs).also { flipped ->
            prefs.edit()
                .putInt(KEY_LYRICS_OFFSET_MS, flipped)
                .putBoolean(KEY_LYRICS_OFFSET_LRC_SIGN, true)
                .apply()
        }
    }
    lyricMotionStyle.value =
        LyricMotionStyle.fromName(prefs.getString(KEY_LYRIC_MOTION_STYLE, null))
    lyricCodeTiltPercent.value = prefs.getInt(
        KEY_LYRIC_CODE_TILT_PERCENT, DEFAULT_LYRIC_CODE_TILT_PERCENT,
    ).coerceIn(-100, 100)
    lyricCodeDepthPercent.value = prefs.getInt(
        KEY_LYRIC_CODE_DEPTH_PERCENT, DEFAULT_LYRIC_CODE_DEPTH_PERCENT,
    ).coerceIn(-100, 100)
    lyricCodeCamera.value =
        com.lilybloom.music.ui.lyricvideo.LyricCodeCamera.fromName(
            prefs.getString(KEY_LYRIC_CODE_CAMERA, null),
        )
    translationLanguage.value = prefs.getString(KEY_TRANSLATION_LANGUAGE, "")
        .orEmpty()
        .takeUnless { it == "iw" || it == "he" }
        .orEmpty()
    if (highPerformanceMode.value) {
        reduceAnimation.value = false
        reduceDynamicBlur.value = false
    }
    animatedCanvas.value = prefs.getBoolean(KEY_ANIMATED_CANVAS, true)
    disableArtistVideo.value = prefs.getBoolean(KEY_DISABLE_ARTIST_VIDEO, false)
    canvasOverCellular.value = prefs.getBoolean(KEY_CANVAS_OVER_CELLULAR, false)
    disableSpotifyCanvas.value = prefs.getBoolean(KEY_DISABLE_SPOTIFY_CANVAS, false)
    spotifyCanvasAutoHide.value = prefs.getBoolean(KEY_SPOTIFY_CANVAS_AUTO_HIDE, true)
    prioritizeSpotifyCanvas.value = prefs.getBoolean(KEY_PRIORITIZE_SPOTIFY_CANVAS, false)
    updateEffectiveSpotifyCanvasSettings()
    signatureApiEnabled.value = prefs.getBoolean(KEY_SIGNATURE_API_ENABLED, false)
    signatureApiUrl.value = normalizeSignatureApiUrl(prefs.getString(KEY_SIGNATURE_API_URL, "").orEmpty())
    fullBleedArtwork.value = prefs.getBoolean(KEY_FULL_BLEED_ARTWORK, false)
    coverSize.value = runCatching {
        CoverSize.valueOf(prefs.getString(KEY_COVER_SIZE, null).orEmpty())
    }.getOrDefault(CoverSize.MEDIUM)
    customArtworkEnabled.value = prefs.getBoolean(KEY_CUSTOM_ARTWORK_ENABLED, false)
    customArtworkPath.value = prefs.getString(KEY_CUSTOM_ARTWORK_PATH, "").orEmpty()
    seekBarStyle.value = runCatching {
        SeekBarStyle.valueOf(prefs.getString(KEY_SEEK_BAR_STYLE, null).orEmpty())
    }.getOrDefault(SeekBarStyle.WAVY)
    volumeBarStyle.value = runCatching {
        VolumeBarStyle.valueOf(prefs.getString(KEY_VOLUME_BAR_STYLE, null).orEmpty())
    }.getOrDefault(VolumeBarStyle.GLASS)
    transportIconStyle.value = runCatching {
        TransportIconStyle.valueOf(prefs.getString(KEY_TRANSPORT_ICON_STYLE, null).orEmpty())
    }.getOrDefault(TransportIconStyle.DEFAULT)
    playerTitleAlignment.value = runCatching {
        PlayerTitleAlignment.valueOf(prefs.getString(KEY_PLAYER_TITLE_ALIGNMENT, null).orEmpty())
    }.getOrDefault(PlayerTitleAlignment.START)
    playerTitleSize.value = runCatching {
        PlayerTitleSize.valueOf(prefs.getString(KEY_PLAYER_TITLE_SIZE, null).orEmpty())
    }.getOrDefault(PlayerTitleSize.NORMAL)
    artworkCornerStyle.value = runCatching {
        ArtworkCornerStyle.valueOf(prefs.getString(KEY_ARTWORK_CORNER_STYLE, null).orEmpty())
    }.getOrDefault(ArtworkCornerStyle.ROUNDED)
    showShuffleRepeatButtons.value = prefs.getBoolean(KEY_SHOW_SHUFFLE_REPEAT_BUTTONS, true)
    showPlayerStats.value = prefs.getBoolean(KEY_SHOW_PLAYER_STATS, true)
    vinylArtwork.value = prefs.getBoolean(KEY_VINYL_ARTWORK, false)
    vinylBeatPulse.value = prefs.getBoolean(KEY_VINYL_BEAT_PULSE, false)
    vinylRingShine.value = prefs.getBoolean(KEY_VINYL_RING_SHINE, false)
    vinylArtworkGlow.value = prefs.getBoolean(KEY_VINYL_ARTWORK_GLOW, false)
    vinylRippleRings.value = prefs.getBoolean(KEY_VINYL_RIPPLE_RINGS, false)
    fullBleedDetailArtwork.value = prefs.getBoolean(KEY_FULL_BLEED_DETAIL_ARTWORK, false)
    showTotalDuration.value = prefs.getBoolean(KEY_SHOW_TOTAL_DURATION, false)
    playerTheme.value = runCatching {
        PlayerTheme.valueOf(prefs.getString(KEY_PLAYER_THEME, null).orEmpty())
    }.getOrElse {
        if (prefs.getBoolean(KEY_LEGACY_MESH_GRADIENT, false)) PlayerTheme.LEGACY else PlayerTheme.DEFAULT
    }
    lastPlayerScreen.value = runCatching {
        LastPlayerScreen.valueOf(
            prefs.getString(KEY_LAST_PLAYER_SCREEN, null) ?: LastPlayerScreen.MAIN.name,
        )
    }.getOrDefault(LastPlayerScreen.MAIN)
    syncedLyrics.value = prefs.getBoolean(KEY_SYNCED_LYRICS, true)
    lyricsSources.value = readLyricsSources()
    lyricsSourceOrder.value = readLyricsSourceOrder()
    prioritizeSyllableSync.value = prefs.getBoolean(KEY_PRIORITIZE_SYLLABLE_SYNC, false)
    audioCacheLimitBytes.value = clampCacheLimit(prefs.getLong(KEY_CACHE_LIMIT, DEFAULT_CACHE_LIMIT_BYTES))
    showCacheFolder.value = prefs.getBoolean(KEY_SHOW_CACHE_FOLDER, true)
    lastfmEnabled.value = prefs.getBoolean(KEY_LASTFM_ENABLED, false)
    lastfmUsername.value = prefs.getString(KEY_LASTFM_USERNAME, "").orEmpty()
    lastfmSessionKey.value = secret(KEY_LASTFM_SESSION_KEY)
    lastfmApiKey.value = secret(KEY_LASTFM_API_KEY).ifBlank { BuildConfig.LASTFM_API_KEY }
    lastfmSecret.value = secret(KEY_LASTFM_SECRET).ifBlank { BuildConfig.LASTFM_SECRET }
    lastfmEndpoint.value = prefs.getString(KEY_LASTFM_ENDPOINT, "").orEmpty()
    lastfmScrobbleEnabled.value = prefs.getBoolean(KEY_LASTFM_SCROBBLE_ENABLED, false)
    lastfmNowPlaying.value = prefs.getBoolean(KEY_LASTFM_NOW_PLAYING, false) && lastfmScrobbleEnabled.value
    lastfmPrimaryArtistOnly.value = prefs.getBoolean(KEY_LASTFM_PRIMARY_ARTIST_ONLY, false)
    scrobbleMinDuration.value = prefs.getInt(KEY_SCROBBLE_MIN_DURATION, 30)
    scrobbleDelayPercent.value = prefs.getFloat(KEY_SCROBBLE_DELAY_PERCENT, 0.5f)
    scrobbleDelaySeconds.value = prefs.getInt(KEY_SCROBBLE_DELAY_SECONDS, 180)
    listenBrainzEnabled.value = prefs.getBoolean(KEY_LISTENBRAINZ_ENABLED, false)
    listenBrainzToken.value = secret(KEY_LISTENBRAINZ_TOKEN)
    listenBrainzPrimaryArtistOnly.value = prefs.getBoolean(KEY_LISTENBRAINZ_PRIMARY_ARTIST_ONLY, false)
    resonanceEnabled.value = prefs.getBoolean(KEY_RESONANCE_ENABLED, false)
    resonanceServer.value = prefs.getString(KEY_RESONANCE_SERVER, "").orEmpty()
    resonanceUsername.value = prefs.getString(KEY_RESONANCE_USERNAME, "").orEmpty()
    resonanceApiKey.value = secret(KEY_RESONANCE_API_KEY)
    resonancePrimaryArtistOnly.value = prefs.getBoolean(KEY_RESONANCE_PRIMARY_ARTIST_ONLY, false)
    resonanceThresholdPercent.value =
        prefs.getInt(KEY_RESONANCE_THRESHOLD_PERCENT, DEFAULT_RESONANCE_THRESHOLD_PERCENT)
            .coerceIn(MIN_RESONANCE_THRESHOLD_PERCENT, MAX_RESONANCE_THRESHOLD_PERCENT)
    spotifySpdcToken.value = secret(KEY_SPOTIFY_SPDC_TOKEN)
    replayGenres.value = prefs.getBoolean(KEY_REPLAY_GENRES, true)
    filterNonMusicAudio.value = prefs.getBoolean(KEY_FILTER_NON_MUSIC_AUDIO, true)
    localMusicSort.value = readLocalMusicSort(KEY_LOCAL_MUSIC_SORT)
    downloadedMusicSort.value = readLocalMusicSort(KEY_DOWNLOADED_MUSIC_SORT)
    localMusicViewType.value = readLibraryViewType(KEY_LOCAL_MUSIC_VIEW_TYPE)
    downloadedMusicViewType.value = readLibraryViewType(KEY_DOWNLOADED_MUSIC_VIEW_TYPE)
    librarySort.value = prefs.getString(KEY_LIBRARY_SORT, null)
        ?.let { saved -> LibrarySort.entries.firstOrNull { it.name == saved } }
        ?: LibrarySort.DEFAULT
    detailSongSorts.value = readDetailSongSorts()
    localMusicFolderUri.value = prefs.getString(KEY_LOCAL_MUSIC_FOLDER_URI, "").orEmpty()
    webdavUrl.value = prefs.getString(KEY_WEBDAV_URL, "").orEmpty()
    webdavUsername.value = prefs.getString(KEY_WEBDAV_USERNAME, "").orEmpty()
    webdavPassword.value = authStore.webdavPassword.orEmpty()
    smbHost.value = prefs.getString(KEY_SMB_HOST, "").orEmpty()
    smbShare.value = prefs.getString(KEY_SMB_SHARE, "").orEmpty()
    smbBasePath.value = prefs.getString(KEY_SMB_BASE_PATH, "").orEmpty()
    smbUsername.value = prefs.getString(KEY_SMB_USERNAME, "").orEmpty()
    smbPassword.value = authStore.smbPassword.orEmpty()
    com.lilybloom.music.data.smb.SmbAuth.update(
        smbHost.value,
        smbShare.value,
        smbBasePath.value,
        smbUsername.value,
        smbPassword.value,
    )
    com.lilybloom.music.data.webdav.WebDavAuth.update(
        webdavUrl.value,
        webdavUsername.value,
        webdavPassword.value,
    )
    pinnedPlaylists.value = readPinnedPlaylists()
    discordToken.value = authStore.discordToken.orEmpty()
    discordUsername.value = prefs.getString(KEY_DISCORD_USERNAME, "").orEmpty()
    discordName.value = prefs.getString(KEY_DISCORD_NAME, "").orEmpty()
    discordAvatar.value = prefs.getString(KEY_DISCORD_AVATAR, "").orEmpty()
    discordRpcEnabled.value = prefs.getBoolean(KEY_DISCORD_RPC_ENABLED, true)
    discordUseDetails.value = prefs.getBoolean(KEY_DISCORD_USE_DETAILS, false)
    discordShowAudioQuality.value = prefs.getBoolean(KEY_DISCORD_SHOW_AUDIO_QUALITY, true)
    discordAdvancedMode.value = prefs.getBoolean(KEY_DISCORD_ADVANCED_MODE, false)
    discordStatus.value = prefs.getString(KEY_DISCORD_STATUS, "online").orEmpty()
    discordActivityType.value = prefs.getString(KEY_DISCORD_ACTIVITY_TYPE, "listening").orEmpty()
    discordActivityName.value = prefs.getString(KEY_DISCORD_ACTIVITY_NAME, "").orEmpty()
    discordButton1Text.value = prefs.getString(KEY_DISCORD_BUTTON_1_TEXT, "").orEmpty()
    discordButton1Visible.value = prefs.getBoolean(KEY_DISCORD_BUTTON_1_VISIBLE, true)
    discordButton2Text.value = prefs.getString(KEY_DISCORD_BUTTON_2_TEXT, "").orEmpty()
    discordButton2Visible.value = prefs.getBoolean(KEY_DISCORD_BUTTON_2_VISIBLE, true)
    discordInfoDismissed.value = prefs.getBoolean(KEY_DISCORD_INFO_DISMISSED, false)
}

internal val AppSettings.proxyConfigImpl: ProxyConfig
    get() = ProxyConfig(
        enabled = proxyEnabled.value,
        protocol = proxyProtocol.value,
        host = proxyHost.value,
        port = proxyPort.value,
        username = proxyUsername.value,
        password = proxyPassword.value,
    )

internal val AppSettings.effectiveAudioQualityImpl: AudioQuality
    get() = ceilingFor(
        wifi = audioQualityWifi.value,
        cellular = audioQualityCellular.value,
        metered = meteredConnection.value,
        override = streamCeilingOverride.value,
    )

internal val AppSettings.downloadsAllowedNowImpl: Boolean
    get() = !wifiOnlyDownloads.value || meteredConnection.value != true
