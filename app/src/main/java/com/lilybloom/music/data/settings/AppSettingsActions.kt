package com.lilybloom.music.data.settings

import com.lilybloom.music.data.model.HomeLayout
import android.content.Context
import com.lilybloom.music.auth.AuthStore
import com.lilybloom.music.data.proxy.ProxyConfig
import com.lilybloom.music.data.lyrics.LyricMotionStyle
import com.lilybloom.music.data.lyrics.LyricsSource
import com.lilybloom.music.playback.EqualizerPreset
import com.lilybloom.music.playback.SoundOctave
import com.lilybloom.music.playback.SoundRoom
import com.lilybloom.music.playback.SoundStyle

/** The write side of [AppSettings], split out so the object itself stays small. */
interface AppSettingsActions {
    /** [effectiveAudioQuality] from values a caller already holds. */
    fun ceilingFor(
        wifi: AudioQuality,
        cellular: AudioQuality,
        metered: Boolean?,
        override: AudioQuality?,
    ): AudioQuality = AppSettings.ceilingForImpl(wifi, cellular, metered, override)

    /** [authStore] is the application's own, passed in rather than opened again. */
    fun init(context: Context, authStore: AuthStore) = AppSettings.initImpl(context, authStore)

    /** Re-reads every setting off disk. */
    fun reload() = AppSettings.reloadImpl()

    /** Saves the app-wide proxy and applies it to new connections. */
    fun setProxyConfig(config: ProxyConfig) = AppSettings.setProxyConfigImpl(config)

    /** Clears the app-wide proxy. */
    fun clearProxy() = setProxyConfig(ProxyConfig())

    /** True the first time this is called after [currentVersionCode] rises above whatever was. */
    fun consumeVersionUpdate(currentVersionCode: Int): Boolean = AppSettings.consumeVersionUpdateImpl(currentVersionCode)

    fun setAutoplay(value: Boolean) = AppSettings.setAutoplayImpl(value)

    fun setAutoPlayOnBluetoothConnection(value: Boolean) = AppSettings.setAutoPlayOnBluetoothConnectionImpl(value)

    fun setShuffleEnabled(value: Boolean) = AppSettings.setShuffleEnabledImpl(value)

    fun setRepeatMode(value: Int) = AppSettings.setRepeatModeImpl(value)

    fun setAudioQualityWifi(value: AudioQuality) = AppSettings.setAudioQualityWifiImpl(value)

    fun setAudioQualityCellular(value: AudioQuality) = AppSettings.setAudioQualityCellularImpl(value)


    fun setUpgradeLengthSlackSeconds(value: Int) = AppSettings.setUpgradeLengthSlackSecondsImpl(value)

    fun setDownloadQuality(value: DownloadQuality) = AppSettings.setDownloadQualityImpl(value)

    fun setWifiOnlyDownloads(value: Boolean) = AppSettings.setWifiOnlyDownloadsImpl(value)

    fun setCrossfadeSeconds(value: Int) = AppSettings.setCrossfadeSecondsImpl(value)

    fun setSmartFadeEnabled(value: Boolean) = AppSettings.setSmartFadeEnabledImpl(value)

    fun setMixEnabled(value: Boolean) = AppSettings.setMixEnabledImpl(value)

    fun setMixMode(value: MixMode) = AppSettings.setMixModeImpl(value)

    fun setMixDurationSeconds(value: Int) = AppSettings.setMixDurationSecondsImpl(value)

    fun setHapticFeedbackEnabled(value: Boolean) = AppSettings.setHapticFeedbackEnabledImpl(value)

    fun setAutoMixArtTransition(value: Boolean) = AppSettings.setAutoMixArtTransitionImpl(value)

    fun setAutoMixMiniPlayerTransition(value: Boolean) = AppSettings.setAutoMixMiniPlayerTransitionImpl(value)

    fun setSleepTimerFadeOut(value: Boolean) = AppSettings.setSleepTimerFadeOutImpl(value)

    fun setAutomixPerformanceMode(value: AutomixPerformanceMode) = AppSettings.setAutomixPerformanceModeImpl(value)

    fun setSkipSilence(value: Boolean) = AppSettings.setSkipSilenceImpl(value)

    fun setDolbyAtmos(value: Boolean) = AppSettings.setDolbyAtmosImpl(value)

    fun setDirectSourceStream(value: Boolean) = AppSettings.setDirectSourceStreamImpl(value)

    fun setYoutubePremiumAudio(value: Boolean) = AppSettings.setYoutubePremiumAudioImpl(value)

    fun setSpatialAudio(value: Boolean) = AppSettings.setSpatialAudioImpl(value)

    fun setEqualizerEnabled(value: Boolean) = AppSettings.setEqualizerEnabledImpl(value)

    fun setEqualizerMode(value: EqualizerMode) = AppSettings.setEqualizerModeImpl(value)

    fun setEqualizerTone(x: Int, y: Int) = AppSettings.setEqualizerToneImpl(x, y)

    fun setEqualizerFocused(value: Boolean) = AppSettings.setEqualizerFocusedImpl(value)

    fun setEqualizerBalance(value: Float) = AppSettings.setEqualizerBalanceImpl(value)

    fun setEqualizerTempoPercent(value: Int) = AppSettings.setEqualizerTempoPercentImpl(value)

    fun setEqualizerPitchPercent(value: Int) = AppSettings.setEqualizerPitchPercentImpl(value)

    fun setEqualizerSampleRatePercent(value: Int) = AppSettings.setEqualizerSampleRatePercentImpl(value)

    /** Every Tone tab control back to centre, balance included: it is shown there. */
    fun resetEqualizerToneControls() = AppSettings.resetEqualizerToneControlsImpl()

    /** Writes the manual tab's seven gains, and renames the preset row to suit. */
    fun setEqualizerBands(values: List<Float>) = AppSettings.setEqualizerBandsImpl(values)

    /** Applies a preset's curve. */
    fun setEqualizerPreset(preset: EqualizerPreset) = AppSettings.setEqualizerPresetImpl(preset)

    fun setKaraokeLevel(stem: com.lilybloom.music.ui.player.KaraokeStem, value: Float) = AppSettings.setKaraokeLevelImpl(stem, value)

    fun setPlaybackSpeed(value: Float) = AppSettings.setPlaybackSpeedImpl(value)

    fun setSoundStyle(value: SoundStyle) = AppSettings.setSoundStyleImpl(value)

    fun setSoundPitchSemitones(value: Int) = AppSettings.setSoundPitchSemitonesImpl(value)

    fun setSoundOctave(value: SoundOctave) = AppSettings.setSoundOctaveImpl(value)

    fun setSoundRoom(value: SoundRoom) = AppSettings.setSoundRoomImpl(value)

    /** Every player-sheet effect back to original; lyric offset is not an effect. */
    fun resetSoundEffects() = AppSettings.resetSoundEffectsImpl()

    fun setShowNerdStats(value: Boolean) = AppSettings.setShowNerdStatsImpl(value)

    fun setShowBestPart(value: Boolean) = AppSettings.setShowBestPartImpl(value)

    fun setShowListenTogetherButton(value: Boolean) = AppSettings.setShowListenTogetherButtonImpl(value)

    fun setKeepScreenOn(value: Boolean) = AppSettings.setKeepScreenOnImpl(value)

    fun setThemeMode(value: ThemeMode) = AppSettings.setThemeModeImpl(value)

    fun setAppFont(value: AppFont) = AppSettings.setAppFontImpl(value)

    fun setReduceAnimation(value: Boolean) = AppSettings.setReduceAnimationImpl(value)

    fun setOnboardingComplete() = AppSettings.setOnboardingCompleteImpl()

    fun setStopOnTaskRemoved(value: Boolean) = AppSettings.setStopOnTaskRemovedImpl(value)

    fun setHidePlayerHandle(value: Boolean) = AppSettings.setHidePlayerHandleImpl(value)

    fun setHideStatusBarInPlayer(value: Boolean) = AppSettings.setHideStatusBarInPlayerImpl(value)

    fun setHideSongStatus(value: Boolean) = AppSettings.setHideSongStatusImpl(value)

    fun setHideLyricsPreview(value: Boolean) = AppSettings.setHideLyricsPreviewImpl(value)

    fun setShowPlayerVolume(value: Boolean) = AppSettings.setShowPlayerVolumeImpl(value)

    fun setLyricsCardLogo(value: Boolean) = AppSettings.setLyricsCardLogoImpl(value)

    fun setShowQueueHistory(value: Boolean) = AppSettings.setShowQueueHistoryImpl(value)

    fun setSwipeToPlayNext(value: Boolean) = AppSettings.setSwipeToPlayNextImpl(value)

    fun setDontRepeatSuggestions(value: Boolean) = AppSettings.setDontRepeatSuggestionsImpl(value)

    fun setPreferMusicOnly(value: Boolean) = AppSettings.setPreferMusicOnlyImpl(value)

    fun setHideRecents(value: Boolean) = AppSettings.setHideRecentsImpl(value)

    fun setHideHomeVideos(value: Boolean) = AppSettings.setHideHomeVideosImpl(value)

    fun setKaraokeFeature(value: Boolean) = AppSettings.setKaraokeFeatureImpl(value)

    fun setHomeSpeedDial(value: Boolean) = AppSettings.setHomeSpeedDialImpl(value)

    fun setHideTopPicks(value: Boolean) = AppSettings.setHideTopPicksImpl(value)

    fun setHideHomeChips(value: Boolean) = AppSettings.setHideHomeChipsImpl(value)

    fun setHideHomeMoods(value: Boolean) = AppSettings.setHideHomeMoodsImpl(value)

    /** Saves the listener's Home order and visibility. */
    fun setHomeLayout(layout: HomeLayout) = AppSettings.setHomeLayoutImpl(layout)

    fun resetHomeLayout() = setHomeLayout(HomeLayout.Default)

    fun setSquareVideoThumbnails(value: Boolean) = AppSettings.setSquareVideoThumbnailsImpl(value)

    fun setSmartVersionAlignment(value: Boolean) = AppSettings.setSmartVersionAlignmentImpl(value)

    fun setDisableBlendEffects(value: Boolean) = AppSettings.setDisableBlendEffectsImpl(value)

    fun setReduceDynamicBlur(value: Boolean) = AppSettings.setReduceDynamicBlurImpl(value)

    fun setLiquidGlass(value: Boolean) = AppSettings.setLiquidGlassImpl(value)

    fun setGlassPerformance(value: Boolean) = AppSettings.setGlassPerformanceImpl(value)
    fun setReduceBlurBottomBar(value: Boolean) = AppSettings.setReduceBlurBottomBarImpl(value)
    fun setBubbleGlassAlive(value: Boolean) = AppSettings.setBubbleGlassAliveImpl(value)
    fun setReduceBlurDialog(value: Boolean) = AppSettings.setReduceBlurDialogImpl(value)
    fun setReduceBlurMenu(value: Boolean) = AppSettings.setReduceBlurMenuImpl(value)
    fun setReduceBlurTopBar(value: Boolean) = AppSettings.setReduceBlurTopBarImpl(value)
    fun setReduceBlurPopup(value: Boolean) = AppSettings.setReduceBlurPopupImpl(value)
    fun setReduceBlurAurora(value: Boolean) = AppSettings.setReduceBlurAuroraImpl(value)
    fun setGlassStageVideoBackground(value: Boolean) =
        AppSettings.setGlassStageVideoBackgroundImpl(value)
    fun setGlassStageLiquidPanels(value: Boolean) =
        AppSettings.setGlassStageLiquidPanelsImpl(value)

    fun setProgressiveBlur(value: Boolean) = AppSettings.setProgressiveBlurImpl(value)

    fun setHighPerformanceMode(value: Boolean) = AppSettings.setHighPerformanceModeImpl(value)

    fun setPerformanceRefreshRate(value: Int) = AppSettings.setPerformanceRefreshRateImpl(value)

    fun setLyricsBlur(value: Boolean) = AppSettings.setLyricsBlurImpl(value)

    fun setLyricsOffsetMs(value: Int) = AppSettings.setLyricsOffsetMsImpl(value)

    fun setLyricMotionStyle(value: LyricMotionStyle) = AppSettings.setLyricMotionStyleImpl(value)

    /** The code screen's lean, -100..100; 0 is upright. */
    fun setLyricCodeTiltPercent(value: Int) = AppSettings.setLyricCodeTiltPercentImpl(value)

    /** The code screen's depth, -100..100; 0 is flat, negative mirrors. */
    fun setLyricCodeDepthPercent(value: Int) = AppSettings.setLyricCodeDepthPercentImpl(value)

    /** The code camera style, persisted for the next studio visit. */
    fun setLyricCodeCamera(value: com.lilybloom.music.ui.lyricvideo.LyricCodeCamera) = AppSettings.setLyricCodeCameraImpl(value)

    /** Blank restores "follow the app language"; see [translationLanguage]. */
    fun setTranslationLanguage(value: String) = AppSettings.setTranslationLanguageImpl(value)

    fun setSyncedLyrics(value: Boolean) = AppSettings.setSyncedLyricsImpl(value)

    fun setLyricsSources(value: Set<LyricsSource>) = AppSettings.setLyricsSourcesImpl(value)

    fun setLyricsSourceOrder(value: List<LyricsSource>) = AppSettings.setLyricsSourceOrderImpl(value)

    fun setPrioritizeSyllableSync(value: Boolean) = AppSettings.setPrioritizeSyllableSyncImpl(value)

    /** Puts the source list, its order and [prioritizeSyllableSync] back the way a fresh. */
    fun resetLyricsSourceSettings() = AppSettings.resetLyricsSourceSettingsImpl()

    fun setAnimatedCanvas(value: Boolean) = AppSettings.setAnimatedCanvasImpl(value)

    fun setDisableArtistVideo(value: Boolean) = AppSettings.setDisableArtistVideoImpl(value)

    fun setCanvasOverCellular(value: Boolean) = AppSettings.setCanvasOverCellularImpl(value)

    fun setDisableSpotifyCanvas(value: Boolean) = AppSettings.setDisableSpotifyCanvasImpl(value)

    fun setSpotifyCanvasAutoHide(value: Boolean) = AppSettings.setSpotifyCanvasAutoHideImpl(value)

    fun setPrioritizeSpotifyCanvas(value: Boolean) = AppSettings.setPrioritizeSpotifyCanvasImpl(value)

    fun setSignatureApiEnabled(value: Boolean) = AppSettings.setSignatureApiEnabledImpl(value)

    /** Normalizes (trim + strip trailing slash); blank forgets the provider. */
    fun setSignatureApiUrl(value: String) = AppSettings.setSignatureApiUrlImpl(value)

    fun setFullBleedArtwork(value: Boolean) = AppSettings.setFullBleedArtworkImpl(value)

    fun setCoverSize(value: CoverSize) = AppSettings.setCoverSizeImpl(value)

    fun setCustomArtworkEnabled(value: Boolean) = AppSettings.setCustomArtworkEnabledImpl(value)

    fun setCustomArtworkPath(value: String) = AppSettings.setCustomArtworkPathImpl(value)

    fun setSeekBarStyle(value: SeekBarStyle) = AppSettings.setSeekBarStyleImpl(value)

    fun setVolumeBarStyle(value: VolumeBarStyle) = AppSettings.setVolumeBarStyleImpl(value)

    fun setTransportIconStyle(value: TransportIconStyle) =
        AppSettings.setTransportIconStyleImpl(value)

    fun setPlayerTitleAlignment(value: PlayerTitleAlignment) =
        AppSettings.setPlayerTitleAlignmentImpl(value)

    fun setPlayerTitleSize(value: PlayerTitleSize) = AppSettings.setPlayerTitleSizeImpl(value)

    fun setArtworkCornerStyle(value: ArtworkCornerStyle) =
        AppSettings.setArtworkCornerStyleImpl(value)

    fun setShowShuffleRepeatButtons(value: Boolean) =
        AppSettings.setShowShuffleRepeatButtonsImpl(value)

    fun setShowPlayerStats(value: Boolean) = AppSettings.setShowPlayerStatsImpl(value)

    fun setVinylArtwork(value: Boolean) = AppSettings.setVinylArtworkImpl(value)

    fun setVinylBeatPulse(value: Boolean) = AppSettings.setVinylBeatPulseImpl(value)

    fun setVinylRingShine(value: Boolean) = AppSettings.setVinylRingShineImpl(value)

    fun setVinylArtworkGlow(value: Boolean) = AppSettings.setVinylArtworkGlowImpl(value)

    fun setVinylRippleRings(value: Boolean) = AppSettings.setVinylRippleRingsImpl(value)

    fun setFullBleedDetailArtwork(value: Boolean) = AppSettings.setFullBleedDetailArtworkImpl(value)

    fun setShowTotalDuration(value: Boolean) = AppSettings.setShowTotalDurationImpl(value)

    fun setPlayerTheme(value: PlayerTheme) = AppSettings.setPlayerThemeImpl(value)

    fun setLastPlayerScreen(value: LastPlayerScreen) = AppSettings.setLastPlayerScreenImpl(value)

    /** Clamped to [DEFAULT_CACHE_LIMIT_BYTES]..[MAX_CACHE_LIMIT_BYTES]. */
    fun setAudioCacheLimitBytes(value: Long) = AppSettings.setAudioCacheLimitBytesImpl(value)

    fun setShowCacheFolder(value: Boolean) = AppSettings.setShowCacheFolderImpl(value)

    fun setLastfmEnabled(value: Boolean) = AppSettings.setLastfmEnabledImpl(value)

    fun setLastfmUsername(value: String) = AppSettings.setLastfmUsernameImpl(value)

    fun setLastfmSessionKey(value: String) = AppSettings.setLastfmSessionKeyImpl(value)

    fun setLastfmApiKey(value: String) = AppSettings.setLastfmApiKeyImpl(value)

    fun setLastfmSecret(value: String) = AppSettings.setLastfmSecretImpl(value)

    fun setLastfmEndpoint(value: String) = AppSettings.setLastfmEndpointImpl(value)

    fun setSpotifySpdcToken(value: String) = AppSettings.setSpotifySpdcTokenImpl(value)

    fun setLastfmScrobbleEnabled(value: Boolean) = AppSettings.setLastfmScrobbleEnabledImpl(value)

    fun setLastfmNowPlaying(value: Boolean) = AppSettings.setLastfmNowPlayingImpl(value)

    fun setOutputPcmMode(value: OutputPcmMode) = AppSettings.setOutputPcmModeImpl(value)

    fun setPreferUsbDac(value: Boolean) = AppSettings.setPreferUsbDacImpl(value)

    fun setBitPerfectMode(value: BitPerfectMode) = AppSettings.setBitPerfectModeImpl(value)

    fun setUsbAllowFixedVolume(value: Boolean) = AppSettings.setUsbAllowFixedVolumeImpl(value)

    fun setConvertForLimitedDac(value: Boolean) = AppSettings.setConvertForLimitedDacImpl(value)

    fun setLoudnessOffOnSpeaker(value: Boolean) = AppSettings.setLoudnessOffOnSpeakerImpl(value)

    fun setLoudnessNormalization(value: Boolean) = AppSettings.setLoudnessNormalizationImpl(value)

    fun setExportDownloads(value: Boolean) = AppSettings.setExportDownloadsImpl(value)

    fun setDownloadLocation(value: DownloadLocation) = AppSettings.setDownloadLocationImpl(value)

    fun setCustomDownloadFolder(uri: String, name: String) =
        AppSettings.setCustomDownloadFolderImpl(uri, name)

    fun setSyncDownloadedPlaylists(value: Boolean) = AppSettings.setSyncDownloadedPlaylistsImpl(value)

    fun setDownloadLikedSongs(value: Boolean) = AppSettings.setDownloadLikedSongsImpl(value)

    fun setLastfmPrimaryArtistOnly(value: Boolean) = AppSettings.setLastfmPrimaryArtistOnlyImpl(value)

    fun setScrobbleMinDuration(value: Int) = AppSettings.setScrobbleMinDurationImpl(value)

    fun setScrobbleDelayPercent(value: Float) = AppSettings.setScrobbleDelayPercentImpl(value)

    fun setScrobbleDelaySeconds(value: Int) = AppSettings.setScrobbleDelaySecondsImpl(value)

    fun setListenBrainzEnabled(value: Boolean) = AppSettings.setListenBrainzEnabledImpl(value)

    fun setListenBrainzToken(value: String) = AppSettings.setListenBrainzTokenImpl(value)

    fun setListenBrainzPrimaryArtistOnly(value: Boolean) = AppSettings.setListenBrainzPrimaryArtistOnlyImpl(value)

    fun setResonanceEnabled(value: Boolean) = AppSettings.setResonanceEnabledImpl(value)

    fun setResonanceServer(value: String) = AppSettings.setResonanceServerImpl(value)

    fun setResonanceUsername(value: String) = AppSettings.setResonanceUsernameImpl(value)

    fun setResonanceApiKey(value: String) = AppSettings.setResonanceApiKeyImpl(value)

    fun setResonancePrimaryArtistOnly(value: Boolean) = AppSettings.setResonancePrimaryArtistOnlyImpl(value)

    /** Forgets the Resonance destination entirely: server, user and key. */
    fun clearResonance() = AppSettings.clearResonanceImpl()

    fun setResonanceThresholdPercent(value: Int) = AppSettings.setResonanceThresholdPercentImpl(value)

    /** Writes through to the encrypted store; pass "" to disconnect. */
    fun setDiscordToken(value: String) = AppSettings.setDiscordTokenImpl(value)

    fun setDiscordAccount(username: String, name: String, avatar: String?) = AppSettings.setDiscordAccountImpl(username, name, avatar)

    fun setDiscordRpcEnabled(value: Boolean) = AppSettings.setDiscordRpcEnabledImpl(value)

    fun setDiscordUseDetails(value: Boolean) = AppSettings.setDiscordUseDetailsImpl(value)

    fun setDiscordShowAudioQuality(value: Boolean) = AppSettings.setDiscordShowAudioQualityImpl(value)

    fun setDiscordAdvancedMode(value: Boolean) = AppSettings.setDiscordAdvancedModeImpl(value)

    fun setDiscordStatus(value: String) = AppSettings.setDiscordStatusImpl(value)

    fun setDiscordActivityType(value: String) = AppSettings.setDiscordActivityTypeImpl(value)

    fun setDiscordActivityName(value: String) = AppSettings.setDiscordActivityNameImpl(value)

    fun setDiscordButton1Text(value: String) = AppSettings.setDiscordButton1TextImpl(value)

    fun setDiscordButton1Visible(value: Boolean) = AppSettings.setDiscordButton1VisibleImpl(value)

    fun setDiscordButton2Text(value: String) = AppSettings.setDiscordButton2TextImpl(value)

    fun setDiscordButton2Visible(value: Boolean) = AppSettings.setDiscordButton2VisibleImpl(value)

    fun setDiscordInfoDismissed(value: Boolean) = AppSettings.setDiscordInfoDismissedImpl(value)

    fun setReplayGenres(value: Boolean) = AppSettings.setReplayGenresImpl(value)

    fun setFilterNonMusicAudio(value: Boolean) = AppSettings.setFilterNonMusicAudioImpl(value)

    fun setLocalMusicSort(value: LocalMusicSort) = AppSettings.setLocalMusicSortImpl(value)

    fun setDownloadedMusicSort(value: LocalMusicSort) = AppSettings.setDownloadedMusicSortImpl(value)

    fun setLibrarySort(value: LibrarySort) = AppSettings.setLibrarySortImpl(value)

    fun setDetailSongSort(browseId: String, value: SongSort) = AppSettings.setDetailSongSortImpl(browseId, value)

    fun setLocalMusicViewType(value: LibraryViewType) = AppSettings.setLocalMusicViewTypeImpl(value)

    fun setDownloadedMusicViewType(value: LibraryViewType) = AppSettings.setDownloadedMusicViewTypeImpl(value)

    fun setLocalMusicFolderUri(value: String) = AppSettings.setLocalMusicFolderUriImpl(value)

    fun setWebDavUrl(value: String) = AppSettings.setWebDavUrlImpl(value)

    fun setWebDavUsername(value: String) = AppSettings.setWebDavUsernameImpl(value)

    /** Writes through to the encrypted store; pass "" to forget. */
    fun setWebDavPassword(value: String) = AppSettings.setWebDavPasswordImpl(value)

    fun clearWebDav() = AppSettings.clearWebDavImpl()

    fun setSmbHost(value: String) = AppSettings.setSmbHostImpl(value)

    fun setSmbShare(value: String) = AppSettings.setSmbShareImpl(value)

    fun setSmbBasePath(value: String) = AppSettings.setSmbBasePathImpl(value)

    fun setSmbUsername(value: String) = AppSettings.setSmbUsernameImpl(value)

    /** Writes through to the encrypted store; pass "" to forget. */
    fun setSmbPassword(value: String) = AppSettings.setSmbPasswordImpl(value)

    fun clearSmb() = AppSettings.clearSmbImpl()

    /** Pins or unpins [browseId], returning whether it is pinned afterwards. */
    fun togglePinnedPlaylist(browseId: String): Boolean = AppSettings.togglePinnedPlaylistImpl(browseId)

    /** Forgets the account: token and cached profile. */
    fun clearDiscordAccount() = AppSettings.clearDiscordAccountImpl()

    /** Every stored preference, for an export. */
    fun exportPrefs(): Map<String, Any?> = AppSettings.exportPrefsImpl()

    /** Replaces the preference file with [values] and re-reads it. */
    fun importPrefs(values: Map<String, Any?>) = AppSettings.importPrefsImpl(values)

    fun normalizeSignatureApiUrl(raw: String): String = AppSettings.normalizeSignatureApiUrlImpl(raw)
}
