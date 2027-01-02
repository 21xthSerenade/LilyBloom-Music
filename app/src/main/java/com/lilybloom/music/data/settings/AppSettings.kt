package com.lilybloom.music.data.settings

import android.content.SharedPreferences
import androidx.media3.common.Player
import com.lilybloom.music.auth.AuthStore
import com.lilybloom.music.data.proxy.ProxyConfig
import com.lilybloom.music.data.proxy.ProxyProtocol
import com.lilybloom.music.playback.EqualizerPreset
import com.lilybloom.music.playback.SoundOctave
import com.lilybloom.music.playback.SoundRoom
import com.lilybloom.music.playback.SoundStyle
import com.lilybloom.music.ui.player.AutoMixArtworkPreferences
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.serialization.json.Json

/** App settings, backed by SharedPreferences and exposed as flows. */
object AppSettings : AppSettingsActions {

    internal lateinit var prefs: SharedPreferences

    /** Home's layout is a list of rows, so it is stored as JSON rather than prefs of its own. */
    internal val homeLayoutJson = Json { ignoreUnknownKeys = true }

    /** Encrypted store for Discord, WebDAV, SMB, proxy and other credentials. */
    internal lateinit var authStore: AuthStore

    internal val isPrefsInitialized: Boolean get() = ::prefs.isInitialized

    internal val isAuthStoreInitialized: Boolean get() = ::authStore.isInitialized

    /** Quality ceilings, one per kind of connection. */
    val audioQualityWifi = MutableStateFlow(AudioQuality.LOSSLESS)

    val audioQualityCellular = MutableStateFlow(AudioQuality.LOSSLESS)


    /** The app-wide proxy. */
    val proxyEnabled = MutableStateFlow(false)

    val proxyProtocol = MutableStateFlow(ProxyProtocol.HTTP)

    val proxyHost = MutableStateFlow("")

    val proxyPort = MutableStateFlow(0)

    val proxyUsername = MutableStateFlow("")

    val proxyPassword = MutableStateFlow("")

    val proxyConfig: ProxyConfig get() = proxyConfigImpl

    /** Allowed duration difference when replacing a playing stream with one from a source. */
    val upgradeLengthSlackSeconds = MutableStateFlow(DEFAULT_UPGRADE_LENGTH_SLACK_SECONDS)

    /** What a saved file should be, answered on its own terms. */
    val downloadQuality = MutableStateFlow(DownloadQuality.LOSSLESS)

    /** Refuse to start a download while the connection charges for data. */
    val wifiOnlyDownloads = MutableStateFlow(true)

    /** Keep ordinary downloads in Music/LilyBloom Music where other music apps can see them. */
    val exportDownloads = MutableStateFlow(false)

    /** Destination for new downloads; changing it never moves existing files. */
    val downloadLocation = MutableStateFlow(DownloadLocation.PRIVATE)

    /** Persisted SAF tree chosen for [DownloadLocation.CUSTOM_FOLDER], such as an SD card. */
    val customDownloadTreeUri = MutableStateFlow("")

    /** Display name captured when the custom download folder was chosen. */
    val customDownloadFolderName = MutableStateFlow("")

    /** Check the playlists downloaded whole for newly added songs and download them. */
    val syncDownloadedPlaylists = MutableStateFlow(false)

    /** Keep every liked song downloaded: the account's Liked Music is fetched whole once. */
    val downloadLikedSongs = MutableStateFlow(false)

    /** Whether the active network charges for data. `null` while offline. */
    val meteredConnection = MutableStateFlow<Boolean?>(null)

    val crossfadeSeconds = MutableStateFlow(0)

    /** Mix: off by default, last choice remembered. */
    val mixEnabled = MutableStateFlow(false)
    val mixMode = MutableStateFlow(MixMode.SAMBUNG)
    val mixDurationSeconds = MutableStateFlow(5)

    /** Lets Automix's analyzer decide the transition's timing and length from each track's. */
    val smartFadeEnabled = MutableStateFlow(false)

    /** LilyBloom Music's own haptic switch. */
    val hapticFeedbackEnabled = MutableStateFlow(true)

    internal val _autoMixArtwork = MutableStateFlow(AutoMixArtworkPreferences())

    val autoMixArtwork = _autoMixArtwork.asStateFlow()

    val sleepTimerFadeOut = MutableStateFlow(true)

    /** The CPU budget used by Beat This! and vocal analysis for Automix. */
    val automixPerformanceMode = MutableStateFlow(AutomixPerformanceMode.BALANCED)

    val skipSilence = MutableStateFlow(false)

    /** Requested PCM representation at the Android AudioTrack boundary. */
    val outputPcmMode = MutableStateFlow(OutputPcmMode.PCM_16)

    /** Prefer an attached USB audio output over the system's normal route. */
    val preferUsbDac = MutableStateFlow(false)

    /** Unprocessed output to a DAC; see [BitPerfectMode]. */
    val bitPerfectMode = MutableStateFlow(BitPerfectMode.OFF)

    /** Lets direct USB play to a DAC with no volume control LilyBloom Music can set. */
    val usbAllowFixedVolume = MutableStateFlow(false)

    /** Lets the exclusive output convert a track its DAC can't take as it is. */
    val convertForLimitedDac = MutableStateFlow(false)

    /** Level every track to the same loudness, using YouTube's own normalization figure for it. */
    val loudnessNormalization = MutableStateFlow(true)

    /** Skip loudness normalization while the active output is the phone's own speaker. */
    val loudnessOffOnSpeaker = MutableStateFlow(true)

    /** Whether a source offering a Dolby Atmos rendition is allowed to serve it. */
    val dolbyAtmos = MutableStateFlow(true)

    /** Play a YouTube-queued track straight from an addon ranked above YouTube. */
    val directSourceStream = MutableStateFlow(false)

    /** The listener's word that their YouTube account has Premium. */
    val youtubePremiumAudio = MutableStateFlow(false)

    /** Widens stereo output via [com.lilybloom.music.playback.SpatialAudioProcessor]. */
    val spatialAudio = MutableStateFlow(false)

    /** The app's own equaliser, master switch. */
    val equalizerEnabled = MutableStateFlow(false)

    /** Which tab is driving it. */
    val equalizerMode = MutableStateFlow(EqualizerMode.DYNAMIC)

    /** Tone pad, horizontal: warm at -5, bright at +5. */
    val equalizerToneX = MutableStateFlow(0)

    /** Tone pad, vertical: scooped at -5, mid-forward at +5. */
    val equalizerToneY = MutableStateFlow(0)

    /** Tone pad bandwidth: Broad when false, Focused when true. */
    val equalizerFocused = MutableStateFlow(false)

    /** Left/right trim, -1 hard left to +1 hard right. */
    val equalizerBalance = MutableStateFlow(0f)

    /** Tone tab tempo, in whole percent around 0: +10 plays a tenth faster at the same pitch. */
    val equalizerTempoPercent = MutableStateFlow(0)

    /** Tone tab pitch, in whole percent around 0, at the same tempo. */
    val equalizerPitchPercent = MutableStateFlow(0)

    /** Tone tab sample rate, in whole percent around 0. */
    val equalizerSampleRatePercent = MutableStateFlow(0)

    /** The manual tab's seven gains, in decibels, low to high. */
    val equalizerBands = MutableStateFlow(EqualizerPreset.FLAT.bands)

    /** Which preset the bands currently are, or [EqualizerPreset.CUSTOM]. */
    val equalizerPreset = MutableStateFlow(EqualizerPreset.FLAT)

    val playbackSpeed = MutableStateFlow(1.0f)

    /** The player sheet's "Gaya suara": a curve added to the equaliser's own. */
    val soundStyle = MutableStateFlow(SoundStyle.ORIGINAL)

    /** The player sheet's "Nada", in semitones either way of the original key. */
    val soundPitchSemitones = MutableStateFlow(0)

    /** The player sheet's "Oktaf", under [soundPitchSemitones]. */
    val soundOctave = MutableStateFlow(SoundOctave.ORIGINAL)

    /** The player sheet's "Ruang": how much room the reverb stage adds. */
    val soundRoom = MutableStateFlow(SoundRoom.HENING)

    /** Karaoke is on. */
    val karaokeEnabled = MutableStateFlow(false)

    /** Karaoke offered at all (Settings, in beta): without it the lyrics view has no mic. */
    val karaokeFeature = MutableStateFlow(false)

    /** Karaoke's four levels (vocals, drums, bass, other). */
    val karaokeMix = MutableStateFlow(com.lilybloom.music.ui.player.KaraokeMix())

    /** What Karaoke is doing, for the button; written by the playback service. */
    val karaokeStatus = MutableStateFlow(com.lilybloom.music.ui.player.KaraokeStatus.Off)

    /** Karaoke could not start safely: the UI shows a popup once; music keeps playing. */
    val karaokeFailureNotice = MutableStateFlow(false)

    val themeMode = MutableStateFlow(ThemeMode.DARK)

    val appFont = MutableStateFlow(AppFont.DEFAULT)

    /** Keep playing similar music once the queue runs out. */
    val autoplay = MutableStateFlow(true)

    /** Automatically resume playback when a Bluetooth audio device connects. */
    val autoPlayOnBluetoothConnection = MutableStateFlow(false)

    /** Whether the queue is held in shuffled order (Mix button). */
    val shuffleEnabled = MutableStateFlow(false)

    /** Repeat mode for the player — Off, All, or One. */
    val repeatMode = MutableStateFlow(Player.REPEAT_MODE_OFF)

    /** Put the playing track's codec, bitrate and sample rate on the player. */
    val showNerdStats = MutableStateFlow(false)

    /** The "Best Part" button on the player's artwork. */
    val showBestPart = MutableStateFlow(true)

    /** Show the output / Listen Together pill under the player's transport. */
    val showListenTogetherButton = MutableStateFlow(false)

    /** Keep the screen awake while the Now Playing sheet is open. */
    val keepScreenOn = MutableStateFlow(false)

    /** Freezes the main player's mesh gradient instead of letting it drift/crossfade. */
    val reduceAnimation = MutableStateFlow(false)

    /** Whether the welcome pages (party name, then YouTube sign-in) have been through. */
    val onboardingComplete = MutableStateFlow(false)

    /** Requests a sustained high-refresh UI. */
    val highPerformanceMode = MutableStateFlow(false)

    /** Preferred UI refresh rate while [highPerformanceMode] is enabled. */
    val performanceRefreshRate = MutableStateFlow(DEFAULT_PERFORMANCE_REFRESH_RATE)

    /** Stop playback when the app is swiped away from the recent apps screen. */
    val stopOnTaskRemoved = MutableStateFlow(false)

    /** Hides the drag handle at the top of the main player; dragging down still closes it. */
    val hidePlayerHandle = MutableStateFlow(false)

    /** Hides the device status bar (clock, battery. */
    val hideStatusBarInPlayer = MutableStateFlow(false)

    /** Hides the "Playing from" / "Played by" caption at the top of the main player. */
    val hideSongStatus = MutableStateFlow(false)

    /** Hides the lyrics preview strip on the main and mini player screens. */
    val hideLyricsPreview = MutableStateFlow(false)

    /** Shows the volume slider on the main player. */
    val showPlayerVolume = MutableStateFlow(true)

    /** Draws the LilyBloom Music mark at the top of a shared lyrics card. */
    val lyricsCardLogo = MutableStateFlow(true)

    val showQueueHistory = MutableStateFlow(false)

    val swipeToPlayNext get() = AppSettingsState.swipeToPlayNext
    val dontRepeatSuggestions get() = AppSettingsState.dontRepeatSuggestions
    val preferMusicOnly get() = AppSettingsState.preferMusicOnly
    val hideRecents get() = AppSettingsState.hideRecents
    val hideHomeVideos get() = AppSettingsState.hideHomeVideos
    val hideTopPicks get() = AppSettingsState.hideTopPicks
    val homeSpeedDial get() = AppSettingsState.homeSpeedDial
    val hideHomeChips get() = AppSettingsState.hideHomeChips
    val hideHomeMoods get() = AppSettingsState.hideHomeMoods
    val homeLayout get() = AppSettingsState.homeLayout
    val squareVideoThumbnails get() = AppSettingsState.squareVideoThumbnails
    val smartVersionAlignment get() = AppSettingsState.smartVersionAlignment
    val reduceDynamicBlur get() = AppSettingsState.reduceDynamicBlur
    val reduceBlurBottomBar get() = AppSettingsState.reduceBlurBottomBar
    val bubbleGlassAlive get() = AppSettingsState.bubbleGlassAlive
    val reduceBlurDialog get() = AppSettingsState.reduceBlurDialog
    val reduceBlurMenu get() = AppSettingsState.reduceBlurMenu
    val reduceBlurTopBar get() = AppSettingsState.reduceBlurTopBar
    val reduceBlurPopup get() = AppSettingsState.reduceBlurPopup
    val reduceBlurAurora get() = AppSettingsState.reduceBlurAurora
    val disableBlendEffects get() = AppSettingsState.disableBlendEffects
    val liquidGlass get() = AppSettingsState.liquidGlass
    val glassPerformance get() = AppSettingsState.glassPerformance
    val glassStageVideoBackground get() = AppSettingsState.glassStageVideoBackground
    val glassStageLiquidPanels get() = AppSettingsState.glassStageLiquidPanels
    val progressiveBlur get() = AppSettingsState.progressiveBlur
    val lyricsBlur get() = AppSettingsState.lyricsBlur
    val lyricsOffsetMs get() = AppSettingsState.lyricsOffsetMs
    val lyricMotionStyle get() = AppSettingsState.lyricMotionStyle
    val lyricCodeTiltPercent get() = AppSettingsState.lyricCodeTiltPercent
    val lyricCodeDepthPercent get() = AppSettingsState.lyricCodeDepthPercent
    val lyricCodeCamera get() = AppSettingsState.lyricCodeCamera
    val translationLanguage get() = AppSettingsState.translationLanguage
    val animatedCanvas get() = AppSettingsState.animatedCanvas
    val disableArtistVideo get() = AppSettingsState.disableArtistVideo
    val canvasOverCellular get() = AppSettingsState.canvasOverCellular
    val disableSpotifyCanvas get() = AppSettingsState.disableSpotifyCanvas
    val spotifyCanvasAutoHide get() = AppSettingsState.spotifyCanvasAutoHide
    val prioritizeSpotifyCanvas get() = AppSettingsState.prioritizeSpotifyCanvas
    val effectiveSpotifyCanvasAutoHide get() = AppSettingsState.effectiveSpotifyCanvasAutoHide
    val effectivePrioritizeSpotifyCanvas get() = AppSettingsState.effectivePrioritizeSpotifyCanvas
    val signatureApiEnabled get() = AppSettingsState.signatureApiEnabled
    val signatureApiUrl get() = AppSettingsState.signatureApiUrl
    val fullBleedArtwork get() = AppSettingsState.fullBleedArtwork
    val coverSize get() = AppSettingsState.coverSize
    val customArtworkEnabled get() = AppSettingsState.customArtworkEnabled
    val customArtworkPath get() = AppSettingsState.customArtworkPath
    val seekBarStyle get() = AppSettingsState.seekBarStyle
    val volumeBarStyle get() = AppSettingsState.volumeBarStyle
    val transportIconStyle get() = AppSettingsState.transportIconStyle
    val playerTitleAlignment get() = AppSettingsState.playerTitleAlignment
    val playerTitleSize get() = AppSettingsState.playerTitleSize
    val artworkCornerStyle get() = AppSettingsState.artworkCornerStyle
    val showShuffleRepeatButtons get() = AppSettingsState.showShuffleRepeatButtons
    val showPlayerStats get() = AppSettingsState.showPlayerStats
    val vinylArtwork get() = AppSettingsState.vinylArtwork
    val vinylBeatPulse get() = AppSettingsState.vinylBeatPulse
    val vinylRingShine get() = AppSettingsState.vinylRingShine
    val vinylArtworkGlow get() = AppSettingsState.vinylArtworkGlow
    val vinylRippleRings get() = AppSettingsState.vinylRippleRings
    val fullBleedDetailArtwork get() = AppSettingsState.fullBleedDetailArtwork
    val showTotalDuration get() = AppSettingsState.showTotalDuration
    val playerTheme get() = AppSettingsState.playerTheme
    val lastPlayerScreen get() = AppSettingsState.lastPlayerScreen
    val syncedLyrics get() = AppSettingsState.syncedLyrics
    val lyricsSources get() = AppSettingsState.lyricsSources
    val lyricsSourceOrder get() = AppSettingsState.lyricsSourceOrder
    val prioritizeSyllableSync get() = AppSettingsState.prioritizeSyllableSync
    val audioCacheLimitBytes get() = AppSettingsState.audioCacheLimitBytes
    val showCacheFolder get() = AppSettingsState.showCacheFolder
    val replayGenres get() = AppSettingsState.replayGenres
    val filterNonMusicAudio get() = AppSettingsState.filterNonMusicAudio
    val localMusicSort get() = AppSettingsState.localMusicSort
    val downloadedMusicSort get() = AppSettingsState.downloadedMusicSort
    val localMusicViewType get() = AppSettingsState.localMusicViewType
    val downloadedMusicViewType get() = AppSettingsState.downloadedMusicViewType
    val librarySort get() = AppSettingsState.librarySort
    val detailSongSorts get() = AppSettingsState.detailSongSorts
    val localMusicFolderUri get() = AppSettingsState.localMusicFolderUri
    val webdavUrl get() = AppSettingsState.webdavUrl
    val webdavUsername get() = AppSettingsState.webdavUsername
    val webdavPassword get() = AppSettingsState.webdavPassword
    val smbHost get() = AppSettingsState.smbHost
    val smbShare get() = AppSettingsState.smbShare
    val smbBasePath get() = AppSettingsState.smbBasePath
    val smbUsername get() = AppSettingsState.smbUsername
    val smbPassword get() = AppSettingsState.smbPassword
    val pinnedPlaylists get() = AppSettingsState.pinnedPlaylists

    /** How many playlists [pinnedPlaylists] can hold at once. */
    const val MAX_PINNED_PLAYLISTS = 5
    val scrobblingAvailable get() = AppSettingsState.scrobblingAvailable
    val lastfmEnabled get() = AppSettingsState.lastfmEnabled
    val lastfmUsername get() = AppSettingsState.lastfmUsername
    val lastfmSessionKey get() = AppSettingsState.lastfmSessionKey
    val lastfmApiKey get() = AppSettingsState.lastfmApiKey
    val lastfmSecret get() = AppSettingsState.lastfmSecret
    val lastfmEndpoint get() = AppSettingsState.lastfmEndpoint
    val lastfmScrobbleEnabled get() = AppSettingsState.lastfmScrobbleEnabled
    val lastfmNowPlaying get() = AppSettingsState.lastfmNowPlaying
    val lastfmPrimaryArtistOnly get() = AppSettingsState.lastfmPrimaryArtistOnly
    val scrobbleMinDuration get() = AppSettingsState.scrobbleMinDuration
    val scrobbleDelayPercent get() = AppSettingsState.scrobbleDelayPercent
    val scrobbleDelaySeconds get() = AppSettingsState.scrobbleDelaySeconds
    val listenBrainzEnabled get() = AppSettingsState.listenBrainzEnabled
    val listenBrainzToken get() = AppSettingsState.listenBrainzToken
    val listenBrainzPrimaryArtistOnly get() = AppSettingsState.listenBrainzPrimaryArtistOnly
    val resonanceEnabled get() = AppSettingsState.resonanceEnabled
    val resonanceServer get() = AppSettingsState.resonanceServer
    val resonanceUsername get() = AppSettingsState.resonanceUsername
    val resonanceApiKey get() = AppSettingsState.resonanceApiKey
    val resonancePrimaryArtistOnly get() = AppSettingsState.resonancePrimaryArtistOnly
    val resonanceThresholdPercent get() = AppSettingsState.resonanceThresholdPercent
    val spotifySpdcToken get() = AppSettingsState.spotifySpdcToken
    val discordToken get() = AppSettingsState.discordToken
    val discordUsername get() = AppSettingsState.discordUsername
    val discordName get() = AppSettingsState.discordName
    val discordAvatar get() = AppSettingsState.discordAvatar
    val discordRpcEnabled get() = AppSettingsState.discordRpcEnabled
    val discordUseDetails get() = AppSettingsState.discordUseDetails
    val discordShowAudioQuality get() = AppSettingsState.discordShowAudioQuality
    val discordAdvancedMode get() = AppSettingsState.discordAdvancedMode
    val discordStatus get() = AppSettingsState.discordStatus
    val discordActivityType get() = AppSettingsState.discordActivityType
    val discordActivityName get() = AppSettingsState.discordActivityName
    val discordButton1Text get() = AppSettingsState.discordButton1Text
    val discordButton1Visible get() = AppSettingsState.discordButton1Visible
    val discordButton2Text get() = AppSettingsState.discordButton2Text
    val discordButton2Visible get() = AppSettingsState.discordButton2Visible
    val discordInfoDismissed get() = AppSettingsState.discordInfoDismissed
    val audioSessionId get() = AppSettingsState.audioSessionId
    val smartMixInProgress get() = AppSettingsState.smartMixInProgress
    val smartMixBlend get() = AppSettingsState.smartMixBlend
    val smartMixView get() = AppSettingsState.smartMixView
    val smartMixProgress get() = AppSettingsState.smartMixProgress
    val smartMixPreview get() = AppSettingsState.smartMixPreview
    val mixViewOpen get() = AppSettingsState.mixViewOpen
    val versionAlignmentInProgress get() = AppSettingsState.versionAlignmentInProgress
    val versionSwapRejected get() = AppSettingsState.versionSwapRejected
    val versionSwapRejection get() = AppSettingsState.versionSwapRejection
    val smartAnalysis get() = AppSettingsState.smartAnalysis
    val automixDetail get() = AppSettingsState.automixDetail
    val automixCooling get() = AppSettingsState.automixCooling
    val smartTransitionWindow get() = AppSettingsState.smartTransitionWindow
    val streamCeilingOverride get() = AppSettingsState.streamCeilingOverride

    /** The ceiling that applies to a stream started right now. */
    val effectiveAudioQuality: AudioQuality get() = effectiveAudioQualityImpl

    /** Whether a download may start on the connection in hand. */
    val downloadsAllowedNow: Boolean get() = downloadsAllowedNowImpl

    const val DEFAULT_RESONANCE_THRESHOLD_PERCENT = 45

    const val MIN_RESONANCE_THRESHOLD_PERCENT = 10

    const val MAX_RESONANCE_THRESHOLD_PERCENT = 100

    const val DEFAULT_CACHE_LIMIT_BYTES = 512L * 1024 * 1024

    const val MAX_CACHE_LIMIT_BYTES = 10L * 1024 * 1024 * 1024

    /** The cache limit with no ceiling: only free storage bounds it. */
    const val UNLIMITED_CACHE_LIMIT_BYTES = Long.MAX_VALUE

    const val MIN_LYRICS_OFFSET_MS = -5_000

    const val MAX_LYRICS_OFFSET_MS = 5_000

    const val DEFAULT_UPGRADE_LENGTH_SLACK_SECONDS = 5

    const val MIN_UPGRADE_LENGTH_SLACK_SECONDS = 0

    const val MAX_UPGRADE_LENGTH_SLACK_SECONDS = 10

    /** The code screen opens leaning this far, before any slider move. */
    const val DEFAULT_LYRIC_CODE_TILT_PERCENT = 55

    /** The code screen opens staged this deep, before any slider move. */
    const val DEFAULT_LYRIC_CODE_DEPTH_PERCENT = 55
}
