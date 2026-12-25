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

/** App settings, backed by SharedPreferences and exposed as flows. */
object AppSettings {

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

    val proxyConfig: ProxyConfig
        get() = ProxyConfig(
            enabled = proxyEnabled.value,
            protocol = proxyProtocol.value,
            host = proxyHost.value,
            port = proxyPort.value,
            username = proxyUsername.value,
            password = proxyPassword.value,
        )

    /** Allowed duration difference when replacing a playing stream with one from a source. */
    val upgradeLengthSlackSeconds = MutableStateFlow(DEFAULT_UPGRADE_LENGTH_SLACK_SECONDS)

    /** What a saved file should be, answered on its own terms. */
    val downloadQuality = MutableStateFlow(DownloadQuality.LOSSLESS)

    /** Refuse to start a download while the connection charges for data. */
    val wifiOnlyDownloads = MutableStateFlow(true)

    /** Keep ordinary downloads in Music/LilyBloom Music where other music apps can see them. */
    val exportDownloads = MutableStateFlow(false)

    /** Check the playlists downloaded whole for newly added songs and download them. */
    val syncDownloadedPlaylists = MutableStateFlow(false)

    /** Keep every liked song downloaded: the account's Liked Music is fetched whole once. */
    val downloadLikedSongs = MutableStateFlow(false)

    /** Whether the active network charges for data. `null` while offline. */
    val meteredConnection = MutableStateFlow<Boolean?>(null)

    val crossfadeSeconds = MutableStateFlow(0)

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

    /** Swiping a song row plays it next instead of adding it to the end of the queue. */
    val swipeToPlayNext = MutableStateFlow(false)

    /** Once a song has been suggested or played this session, AutoPlay won't offer it again. */
    val dontRepeatSuggestions = MutableStateFlow(false)

    /** Music videos are replaced by their audio track. */
    val preferMusicOnly = MutableStateFlow(false)

    /** Home's Recents shelf. */
    val hideRecents = MutableStateFlow(false)

    /** Music videos come off the Home feed, along with any shelf left with nothing else on it. */
    val hideHomeVideos = MutableStateFlow(false)

    /** Home's Top Picks for You shelf. */
    val hideTopPicks = MutableStateFlow(false)

    /** Speed dial on Home: YouTube's Listen again. */
    val homeSpeedDial = MutableStateFlow(false)

    /** Home's row of category chips (Podcasts, Romance, Relax…) at the top of the feed. */
    val hideHomeChips = MutableStateFlow(false)

    /** Home's Find Your Mood shelf. */
    val hideHomeMoods = MutableStateFlow(false)

    /** The listener's own order and visibility for Home's rows. */
    val homeLayout = MutableStateFlow(HomeLayout.Default)

    /** Music videos are square wherever they show. */
    val squareVideoThumbnails = MutableStateFlow(false)

    /** Analyzes audio waveform/envelope to align matching playback moment between versions. */
    val smartVersionAlignment = MutableStateFlow(true)

    /** Drops haze blur (status bar, mini player, bottom fade. */
    val reduceDynamicBlur = MutableStateFlow(false)

    /** Draws the player's glyphs and text, and the dark menus' rows. */
    val disableBlendEffects = MutableStateFlow(false)

    /** Real backdrop-sampled glass (blur, lens refraction) on the floating nav bar. */
    val liquidGlass = MutableStateFlow(false)

    /** Frosts the glass instead of refracting it. */
    val glassPerformance = MutableStateFlow(false)

    /** Blurs what scrolls under the status bar and the top controls. */
    val progressiveBlur = MutableStateFlow(false)

    /** Blurs unfocused lyric lines, keeping the active line sharp. */
    val lyricsBlur = MutableStateFlow(true)

    /** Positive values delay synced lyrics; negative values bring them forward. */
    val lyricsOffsetMs = MutableStateFlow(0)

    /** How the sung line moves, one choice for the player, the fullscreen panel. */
    val lyricMotionStyle = MutableStateFlow(LyricMotionStyle.KaraokeSweep)

    /** How far the lyric video's code editor screen leans. */
    val lyricCodeTiltPercent = MutableStateFlow(DEFAULT_LYRIC_CODE_TILT_PERCENT)

    /** How strongly the lyric video's code editor screen is staged in depth. */
    val lyricCodeDepthPercent = MutableStateFlow(DEFAULT_LYRIC_CODE_DEPTH_PERCENT)

    /** How the lyric video's code camera moves, persisted by name. */
    val lyricCodeCamera = MutableStateFlow(
        com.lilybloom.music.ui.lyricvideo.LyricCodeCamera.FLEXIBLE,
    )

    /** Which language the lyrics translate button translates *into*. */
    val translationLanguage = MutableStateFlow("")

    /** Plays a looping video behind the cover art on the player when one is published for the. */
    val animatedCanvas = MutableStateFlow(true)

    val disableArtistVideo = MutableStateFlow(false)

    /** Whether [animatedCanvas] is allowed to actually stream on a metered connection. */
    val canvasOverCellular = MutableStateFlow(false)

    val disableSpotifyCanvas = MutableStateFlow(false)

    /** Automatically collapses the lower controls after Spotify Canvas settles. */
    val spotifyCanvasAutoHide = MutableStateFlow(true)

    /** Tries Spotify before Apple Music and the other animated-art providers. */
    val prioritizeSpotifyCanvas = MutableStateFlow(false)

    val effectiveSpotifyCanvasAutoHide = MutableStateFlow(true)

    val effectivePrioritizeSpotifyCanvas = MutableStateFlow(false)

    /** Secondary artist art: a user-hosted artist-signature API used only when Apple Music has. */
    val signatureApiEnabled = MutableStateFlow(false)

    val signatureApiUrl = MutableStateFlow("")

    /** Blows the player's cover art out to a full-bleed banner running off the top of the. */
    val fullBleedArtwork = MutableStateFlow(false)

    /** The player's sleeve as a vinyl record: circular, grooved. */
    val vinylArtwork = MutableStateFlow(false)

    /** Optional effects for the vinyl sleeve, each its own switch and all off by default. */
    /** The disc pulses gently, like a beat, while the track plays. */
    val vinylBeatPulse = MutableStateFlow(false)

    /** A highlight travels around the disc's glossy outer ring. */
    val vinylRingShine = MutableStateFlow(false)

    /** A soft glow in the artwork's dominant colour sits behind the disc. */
    val vinylArtworkGlow = MutableStateFlow(false)

    /** Rings ripple out from the disc's edge while the track plays. */
    val vinylRippleRings = MutableStateFlow(false)

    /** The album and playlist page's answer to [fullBleedArtwork]. */
    val fullBleedDetailArtwork = MutableStateFlow(false)

    /** Shows the track's total duration at the end of the player scrubber. */
    val showTotalDuration = MutableStateFlow(false)

    /** What the main player stands on below the artwork. */
    val playerTheme = MutableStateFlow(PlayerTheme.DEFAULT)

    /** Restores the expanded player to the surface the listener left open. */
    val lastPlayerScreen = MutableStateFlow(LastPlayerScreen.MAIN)

    /** Time-synced lyrics on the player, lit up as they are sung. */
    val syncedLyrics = MutableStateFlow(true)

    /** The databases [syncedLyrics] may ask. */
    val lyricsSources = MutableStateFlow(LyricsSource.offered.toSet())

    /** The order [lyricsSources] are asked in — see. */
    val lyricsSourceOrder = MutableStateFlow<List<LyricsSource>>(LyricsSource.offered)

    /** Off, the highest-priority source to answer at all is taken as the lyrics. */
    val prioritizeSyllableSync = MutableStateFlow(false)

    /** Disk budget for cached audio. */
    val audioCacheLimitBytes = MutableStateFlow(DEFAULT_CACHE_LIMIT_BYTES)

    /** Whether Library's "On device" shelf carries the Cached songs folder. */
    val showCacheFolder = MutableStateFlow(true)

    /** Whether Replay may work out a genre chart. */
    val replayGenres = MutableStateFlow(true)

    /** Hides short clips, recorder output and non-music formats from Local Music. */
    val filterNonMusicAudio = MutableStateFlow(true)

    val localMusicSort = MutableStateFlow(LocalMusicSort.TITLE_ASC)

    val downloadedMusicSort = MutableStateFlow(LocalMusicSort.TITLE_ASC)

    val localMusicViewType = MutableStateFlow(LibraryViewType.LIST)

    val downloadedMusicViewType = MutableStateFlow(LibraryViewType.LIST)

    /** Layout used by the Recents shelf on Play; compact tracks are the default. */
    val librarySort = MutableStateFlow(LibrarySort.DEFAULT)

    /** Each album/playlist page's track-list order, keyed by browse id. */
    val detailSongSorts = MutableStateFlow<Map<String, SongSort>>(emptyMap())

    /** Empty means every MediaStore folder; otherwise this is a persisted SAF tree URI. */
    val localMusicFolderUri = MutableStateFlow("")

    /** Remote music library over WebDAV (e.g. */
    val webdavUrl = MutableStateFlow("")

    val webdavUsername = MutableStateFlow("")

    val webdavPassword = MutableStateFlow("")

    /** Remote music library on an SMB file share (a NAS, a Windows box). */
    val smbHost = MutableStateFlow("")

    val smbShare = MutableStateFlow("")

    val smbBasePath = MutableStateFlow("")

    val smbUsername = MutableStateFlow("")

    val smbPassword = MutableStateFlow("")

    /** Browse ids of the playlists pinned to the top of the Library tab. */
    val pinnedPlaylists = MutableStateFlow<List<String>>(emptyList())

    /** How many playlists [pinnedPlaylists] can hold at once. */
    const val MAX_PINNED_PLAYLISTS = 5

    /** One release gate shared by the settings UI and the playback service. */
    val scrobblingAvailable = true

    val lastfmEnabled = MutableStateFlow(false)

    val lastfmUsername = MutableStateFlow("")

    val lastfmSessionKey = MutableStateFlow("")

    val lastfmApiKey = MutableStateFlow("")

    val lastfmSecret = MutableStateFlow("")

    val lastfmEndpoint = MutableStateFlow("")

    val lastfmScrobbleEnabled = MutableStateFlow(false)

    val lastfmNowPlaying = MutableStateFlow(false)

    val lastfmPrimaryArtistOnly = MutableStateFlow(false)

    val scrobbleMinDuration = MutableStateFlow(30)

    val scrobbleDelayPercent = MutableStateFlow(0.5f)

    val scrobbleDelaySeconds = MutableStateFlow(180)

    val listenBrainzEnabled = MutableStateFlow(false)

    val listenBrainzToken = MutableStateFlow("")

    val listenBrainzPrimaryArtistOnly = MutableStateFlow(false)

    /** Self-hosted Resonance scrobbling. */
    val resonanceEnabled = MutableStateFlow(false)

    val resonanceServer = MutableStateFlow("")

    val resonanceUsername = MutableStateFlow("")

    val resonanceApiKey = MutableStateFlow("")

    val resonancePrimaryArtistOnly = MutableStateFlow(false)

    /** How much of a track must play before it counts as a Resonance listen. */
    val resonanceThresholdPercent = MutableStateFlow(DEFAULT_RESONANCE_THRESHOLD_PERCENT)

    val spotifySpdcToken = MutableStateFlow("")

    /** The connected Discord account's token, mirrored out of [AuthStore] so. */
    val discordToken = MutableStateFlow("")

    /** Who the token belongs to, cached at login. */
    val discordUsername = MutableStateFlow("")

    val discordName = MutableStateFlow("")

    val discordAvatar = MutableStateFlow("")

    val discordRpcEnabled = MutableStateFlow(true)

    /** Put the track title on the bold profile line, in place of the artist. */
    val discordUseDetails = MutableStateFlow(false)

    /** Show measured Hi-Res, Lossless, or Dolby specs on the presence card. */
    val discordShowAudioQuality = MutableStateFlow(true)

    /** Reveals the presence-shape controls: status, activity type/name, buttons. */
    val discordAdvancedMode = MutableStateFlow(false)

    val discordStatus = MutableStateFlow("online")

    val discordActivityType = MutableStateFlow("listening")

    /** Overrides the "Listening to _" line; empty means the app's own name. */
    val discordActivityName = MutableStateFlow("")

    val discordButton1Text = MutableStateFlow("")

    val discordButton1Visible = MutableStateFlow(true)

    val discordButton2Text = MutableStateFlow("")

    val discordButton2Visible = MutableStateFlow(true)

    /** The notice about what connecting an account actually does has been read. */
    val discordInfoDismissed = MutableStateFlow(false)

    /** Published by PlaybackService so the UI can open the system equalizer. */
    val audioSessionId = MutableStateFlow(0)

    /** True only while a Automix transition that is actually *mixing* is audible. */
    val smartMixInProgress = MutableStateFlow(false)

    /** The Automix blend in flight — its progress and the beat it runs on. */
    val smartMixBlend = MutableStateFlow<MixBlend?>(null)

    /** The Automix blend in flight laid out for the mix popup, or null between blends. */
    val smartMixView = MutableStateFlow<MixTransitionView?>(null)

    /** How far through [smartMixView]'s blend playback is, 0..1. */
    val smartMixProgress = MutableStateFlow(0f)

    /** The *next* Automix transition laid out for the mix popup. */
    val smartMixPreview = MutableStateFlow<MixTransitionView?>(null)

    /** The mix popup is up. */
    val mixViewOpen = MutableStateFlow(false)

    /** True while a version switch is fetching and analysing the other cut before playback. */
    val versionAlignmentInProgress = MutableStateFlow(false)

    /** Target id of a version swap the service refused, for UI rollback. */
    val versionSwapRejected = MutableStateFlow<String?>(null)

    /** The same refusal with its swap generation, so a stale one cannot roll back a newer swap. */
    val versionSwapRejection =
        MutableStateFlow<com.lilybloom.music.playback.VersionSwapRejection?>(null)

    /** How much of the *upcoming* transition has been analysed, for stats for nerds. */
    val smartAnalysis = MutableStateFlow(SmartAnalysis())

    /** Automix's detailed line for stats for nerds: each song's analysis while it waits. */
    val automixDetail = MutableStateFlow<String?>(null)

    /** The phone is too hot for Automix to start analysing; see TrackAnalyzer's `overheated`. */
    val automixCooling = MutableStateFlow(false)

    /** Where on the *playing* track the next transition is planned to happen. */
    val smartTransitionWindow = MutableStateFlow<TransitionWindow?>(null)

    /** A temporary cap on [effectiveAudioQuality]. */
    val streamCeilingOverride = MutableStateFlow<AudioQuality?>(null)

    /** The ceiling that applies to a stream started right now. */
    val effectiveAudioQuality: AudioQuality
        get() = ceilingFor(
            wifi = audioQualityWifi.value,
            cellular = audioQualityCellular.value,
            metered = meteredConnection.value,
            override = streamCeilingOverride.value,
        )

    /** [effectiveAudioQuality] from values a caller already holds. */
    fun ceilingFor(
        wifi: AudioQuality,
        cellular: AudioQuality,
        metered: Boolean?,
        override: AudioQuality?,
    ): AudioQuality = ceilingForImpl(wifi, cellular, metered, override)

    /** Whether a download may start on the connection in hand. */
    val downloadsAllowedNow: Boolean
        get() = !wifiOnlyDownloads.value || meteredConnection.value != true

    /** [authStore] is the application's own, passed in rather than opened again. */
    fun init(context: Context, authStore: AuthStore) = initImpl(context, authStore)

    /** Re-reads every setting off disk. */
    fun reload() = reloadImpl()

    /** Saves the app-wide proxy and applies it to new connections. */
    fun setProxyConfig(config: ProxyConfig) = setProxyConfigImpl(config)

    /** Clears the app-wide proxy. */
    fun clearProxy() = setProxyConfig(ProxyConfig())

    /** True the first time this is called after [currentVersionCode] rises above whatever was. */
    fun consumeVersionUpdate(currentVersionCode: Int): Boolean = consumeVersionUpdateImpl(currentVersionCode)

    fun setAutoplay(value: Boolean) = setAutoplayImpl(value)

    fun setAutoPlayOnBluetoothConnection(value: Boolean) = setAutoPlayOnBluetoothConnectionImpl(value)

    fun setShuffleEnabled(value: Boolean) = setShuffleEnabledImpl(value)

    fun setRepeatMode(value: Int) = setRepeatModeImpl(value)

    fun setAudioQualityWifi(value: AudioQuality) = setAudioQualityWifiImpl(value)

    fun setAudioQualityCellular(value: AudioQuality) = setAudioQualityCellularImpl(value)

    fun setUpgradeLengthSlackSeconds(value: Int) = setUpgradeLengthSlackSecondsImpl(value)

    fun setDownloadQuality(value: DownloadQuality) = setDownloadQualityImpl(value)

    fun setWifiOnlyDownloads(value: Boolean) = setWifiOnlyDownloadsImpl(value)

    fun setCrossfadeSeconds(value: Int) = setCrossfadeSecondsImpl(value)

    fun setSmartFadeEnabled(value: Boolean) = setSmartFadeEnabledImpl(value)

    fun setHapticFeedbackEnabled(value: Boolean) = setHapticFeedbackEnabledImpl(value)

    fun setAutoMixArtTransition(value: Boolean) = setAutoMixArtTransitionImpl(value)

    fun setAutoMixMiniPlayerTransition(value: Boolean) = setAutoMixMiniPlayerTransitionImpl(value)

    fun setSleepTimerFadeOut(value: Boolean) = setSleepTimerFadeOutImpl(value)

    fun setAutomixPerformanceMode(value: AutomixPerformanceMode) = setAutomixPerformanceModeImpl(value)

    fun setSkipSilence(value: Boolean) = setSkipSilenceImpl(value)

    fun setDolbyAtmos(value: Boolean) = setDolbyAtmosImpl(value)

    fun setDirectSourceStream(value: Boolean) = setDirectSourceStreamImpl(value)

    fun setYoutubePremiumAudio(value: Boolean) = setYoutubePremiumAudioImpl(value)

    fun setSpatialAudio(value: Boolean) = setSpatialAudioImpl(value)

    fun setEqualizerEnabled(value: Boolean) = setEqualizerEnabledImpl(value)

    fun setEqualizerMode(value: EqualizerMode) = setEqualizerModeImpl(value)

    fun setEqualizerTone(x: Int, y: Int) = setEqualizerToneImpl(x, y)

    fun setEqualizerFocused(value: Boolean) = setEqualizerFocusedImpl(value)

    fun setEqualizerBalance(value: Float) = setEqualizerBalanceImpl(value)

    fun setEqualizerTempoPercent(value: Int) = setEqualizerTempoPercentImpl(value)

    fun setEqualizerPitchPercent(value: Int) = setEqualizerPitchPercentImpl(value)

    fun setEqualizerSampleRatePercent(value: Int) = setEqualizerSampleRatePercentImpl(value)

    /** Every Tone tab control back to centre, balance included: it is shown there. */
    fun resetEqualizerToneControls() = resetEqualizerToneControlsImpl()

    /** Writes the manual tab's seven gains, and renames the preset row to suit. */
    fun setEqualizerBands(values: List<Float>) = setEqualizerBandsImpl(values)

    /** Applies a preset's curve. */
    fun setEqualizerPreset(preset: EqualizerPreset) = setEqualizerPresetImpl(preset)

    fun setKaraokeLevel(stem: com.lilybloom.music.ui.player.KaraokeStem, value: Float) = setKaraokeLevelImpl(stem, value)

    fun setPlaybackSpeed(value: Float) = setPlaybackSpeedImpl(value)

    fun setShowNerdStats(value: Boolean) = setShowNerdStatsImpl(value)

    fun setShowBestPart(value: Boolean) = setShowBestPartImpl(value)

    fun setShowListenTogetherButton(value: Boolean) = setShowListenTogetherButtonImpl(value)

    fun setKeepScreenOn(value: Boolean) = setKeepScreenOnImpl(value)

    fun setThemeMode(value: ThemeMode) = setThemeModeImpl(value)

    fun setAppFont(value: AppFont) = setAppFontImpl(value)

    fun setReduceAnimation(value: Boolean) = setReduceAnimationImpl(value)

    fun setOnboardingComplete() = setOnboardingCompleteImpl()

    fun setStopOnTaskRemoved(value: Boolean) = setStopOnTaskRemovedImpl(value)

    fun setHidePlayerHandle(value: Boolean) = setHidePlayerHandleImpl(value)

    fun setHideStatusBarInPlayer(value: Boolean) = setHideStatusBarInPlayerImpl(value)

    fun setHideSongStatus(value: Boolean) = setHideSongStatusImpl(value)

    fun setHideLyricsPreview(value: Boolean) = setHideLyricsPreviewImpl(value)

    fun setShowPlayerVolume(value: Boolean) = setShowPlayerVolumeImpl(value)

    fun setLyricsCardLogo(value: Boolean) = setLyricsCardLogoImpl(value)

    fun setShowQueueHistory(value: Boolean) = setShowQueueHistoryImpl(value)

    fun setSwipeToPlayNext(value: Boolean) = setSwipeToPlayNextImpl(value)

    fun setDontRepeatSuggestions(value: Boolean) = setDontRepeatSuggestionsImpl(value)

    fun setPreferMusicOnly(value: Boolean) = setPreferMusicOnlyImpl(value)

    fun setHideRecents(value: Boolean) = setHideRecentsImpl(value)

    fun setHideHomeVideos(value: Boolean) = setHideHomeVideosImpl(value)

    fun setKaraokeFeature(value: Boolean) = setKaraokeFeatureImpl(value)

    fun setHomeSpeedDial(value: Boolean) = setHomeSpeedDialImpl(value)

    fun setHideTopPicks(value: Boolean) = setHideTopPicksImpl(value)

    fun setHideHomeChips(value: Boolean) = setHideHomeChipsImpl(value)

    fun setHideHomeMoods(value: Boolean) = setHideHomeMoodsImpl(value)

    /** Saves the listener's Home order and visibility. */
    fun setHomeLayout(layout: HomeLayout) = setHomeLayoutImpl(layout)

    fun resetHomeLayout() = setHomeLayout(HomeLayout.Default)

    fun setSquareVideoThumbnails(value: Boolean) = setSquareVideoThumbnailsImpl(value)

    fun setSmartVersionAlignment(value: Boolean) = setSmartVersionAlignmentImpl(value)

    fun setDisableBlendEffects(value: Boolean) = setDisableBlendEffectsImpl(value)

    fun setReduceDynamicBlur(value: Boolean) = setReduceDynamicBlurImpl(value)

    fun setLiquidGlass(value: Boolean) = setLiquidGlassImpl(value)

    fun setGlassPerformance(value: Boolean) = setGlassPerformanceImpl(value)

    fun setProgressiveBlur(value: Boolean) = setProgressiveBlurImpl(value)

    fun setHighPerformanceMode(value: Boolean) = setHighPerformanceModeImpl(value)

    fun setPerformanceRefreshRate(value: Int) = setPerformanceRefreshRateImpl(value)

    fun setLyricsBlur(value: Boolean) = setLyricsBlurImpl(value)

    fun setLyricsOffsetMs(value: Int) = setLyricsOffsetMsImpl(value)

    fun setLyricMotionStyle(value: LyricMotionStyle) = setLyricMotionStyleImpl(value)

    /** The code screen's lean, -100..100; 0 is upright. */
    fun setLyricCodeTiltPercent(value: Int) = setLyricCodeTiltPercentImpl(value)

    /** The code screen's depth, -100..100; 0 is flat, negative mirrors. */
    fun setLyricCodeDepthPercent(value: Int) = setLyricCodeDepthPercentImpl(value)

    /** The code camera style, persisted for the next studio visit. */
    fun setLyricCodeCamera(
        value: com.lilybloom.music.ui.lyricvideo.LyricCodeCamera,
    ) = setLyricCodeCameraImpl(value)

    /** Blank restores "follow the app language"; see [translationLanguage]. */
    fun setTranslationLanguage(value: String) = setTranslationLanguageImpl(value)

    fun setSyncedLyrics(value: Boolean) = setSyncedLyricsImpl(value)

    fun setLyricsSources(value: Set<LyricsSource>) = setLyricsSourcesImpl(value)

    fun setLyricsSourceOrder(value: List<LyricsSource>) = setLyricsSourceOrderImpl(value)

    fun setPrioritizeSyllableSync(value: Boolean) = setPrioritizeSyllableSyncImpl(value)

    /** Puts the source list, its order and [prioritizeSyllableSync] back the way a fresh. */
    fun resetLyricsSourceSettings() = resetLyricsSourceSettingsImpl()

    fun setAnimatedCanvas(value: Boolean) = setAnimatedCanvasImpl(value)

    fun setDisableArtistVideo(value: Boolean) = setDisableArtistVideoImpl(value)

    fun setCanvasOverCellular(value: Boolean) = setCanvasOverCellularImpl(value)

    fun setDisableSpotifyCanvas(value: Boolean) = setDisableSpotifyCanvasImpl(value)

    fun setSpotifyCanvasAutoHide(value: Boolean) = setSpotifyCanvasAutoHideImpl(value)

    fun setPrioritizeSpotifyCanvas(value: Boolean) = setPrioritizeSpotifyCanvasImpl(value)

    fun setSignatureApiEnabled(value: Boolean) = setSignatureApiEnabledImpl(value)

    /** Normalizes (trim + strip trailing slash); blank forgets the provider. */
    fun setSignatureApiUrl(value: String) = setSignatureApiUrlImpl(value)

    fun setFullBleedArtwork(value: Boolean) = setFullBleedArtworkImpl(value)

    fun setVinylArtwork(value: Boolean) = setVinylArtworkImpl(value)

    fun setVinylBeatPulse(value: Boolean) = setVinylBeatPulseImpl(value)

    fun setVinylRingShine(value: Boolean) = setVinylRingShineImpl(value)

    fun setVinylArtworkGlow(value: Boolean) = setVinylArtworkGlowImpl(value)

    fun setVinylRippleRings(value: Boolean) = setVinylRippleRingsImpl(value)

    fun setFullBleedDetailArtwork(value: Boolean) = setFullBleedDetailArtworkImpl(value)

    fun setShowTotalDuration(value: Boolean) = setShowTotalDurationImpl(value)

    fun setPlayerTheme(value: PlayerTheme) = setPlayerThemeImpl(value)

    fun setLastPlayerScreen(value: LastPlayerScreen) = setLastPlayerScreenImpl(value)

    /** Clamped to [DEFAULT_CACHE_LIMIT_BYTES]..[MAX_CACHE_LIMIT_BYTES]. */
    fun setAudioCacheLimitBytes(value: Long) = setAudioCacheLimitBytesImpl(value)

    fun setShowCacheFolder(value: Boolean) = setShowCacheFolderImpl(value)

    fun setLastfmEnabled(value: Boolean) = setLastfmEnabledImpl(value)

    fun setLastfmUsername(value: String) = setLastfmUsernameImpl(value)

    fun setLastfmSessionKey(value: String) = setLastfmSessionKeyImpl(value)

    fun setLastfmApiKey(value: String) = setLastfmApiKeyImpl(value)

    fun setLastfmSecret(value: String) = setLastfmSecretImpl(value)

    fun setLastfmEndpoint(value: String) = setLastfmEndpointImpl(value)

    fun setSpotifySpdcToken(value: String) = setSpotifySpdcTokenImpl(value)

    fun setLastfmScrobbleEnabled(value: Boolean) = setLastfmScrobbleEnabledImpl(value)

    fun setLastfmNowPlaying(value: Boolean) = setLastfmNowPlayingImpl(value)

    fun setOutputPcmMode(value: OutputPcmMode) = setOutputPcmModeImpl(value)

    fun setPreferUsbDac(value: Boolean) = setPreferUsbDacImpl(value)

    fun setBitPerfectMode(value: BitPerfectMode) = setBitPerfectModeImpl(value)

    fun setUsbAllowFixedVolume(value: Boolean) = setUsbAllowFixedVolumeImpl(value)

    fun setConvertForLimitedDac(value: Boolean) = setConvertForLimitedDacImpl(value)

    fun setLoudnessOffOnSpeaker(value: Boolean) = setLoudnessOffOnSpeakerImpl(value)

    fun setLoudnessNormalization(value: Boolean) = setLoudnessNormalizationImpl(value)

    fun setExportDownloads(value: Boolean) = setExportDownloadsImpl(value)

    fun setSyncDownloadedPlaylists(value: Boolean) = setSyncDownloadedPlaylistsImpl(value)

    fun setDownloadLikedSongs(value: Boolean) = setDownloadLikedSongsImpl(value)

    fun setLastfmPrimaryArtistOnly(value: Boolean) = setLastfmPrimaryArtistOnlyImpl(value)

    fun setScrobbleMinDuration(value: Int) = setScrobbleMinDurationImpl(value)

    fun setScrobbleDelayPercent(value: Float) = setScrobbleDelayPercentImpl(value)

    fun setScrobbleDelaySeconds(value: Int) = setScrobbleDelaySecondsImpl(value)

    fun setListenBrainzEnabled(value: Boolean) = setListenBrainzEnabledImpl(value)

    fun setListenBrainzToken(value: String) = setListenBrainzTokenImpl(value)

    fun setListenBrainzPrimaryArtistOnly(value: Boolean) = setListenBrainzPrimaryArtistOnlyImpl(value)

    fun setResonanceEnabled(value: Boolean) = setResonanceEnabledImpl(value)

    fun setResonanceServer(value: String) = setResonanceServerImpl(value)

    fun setResonanceUsername(value: String) = setResonanceUsernameImpl(value)

    fun setResonanceApiKey(value: String) = setResonanceApiKeyImpl(value)

    fun setResonancePrimaryArtistOnly(value: Boolean) = setResonancePrimaryArtistOnlyImpl(value)

    /** Forgets the Resonance destination entirely: server, user and key. */
    fun clearResonance() = clearResonanceImpl()

    fun setResonanceThresholdPercent(value: Int) = setResonanceThresholdPercentImpl(value)

    /** Writes through to the encrypted store; pass "" to disconnect. */
    fun setDiscordToken(value: String) = setDiscordTokenImpl(value)

    fun setDiscordAccount(username: String, name: String, avatar: String?) = setDiscordAccountImpl(username, name, avatar)

    fun setDiscordRpcEnabled(value: Boolean) = setDiscordRpcEnabledImpl(value)

    fun setDiscordUseDetails(value: Boolean) = setDiscordUseDetailsImpl(value)

    fun setDiscordShowAudioQuality(value: Boolean) = setDiscordShowAudioQualityImpl(value)

    fun setDiscordAdvancedMode(value: Boolean) = setDiscordAdvancedModeImpl(value)

    fun setDiscordStatus(value: String) = setDiscordStatusImpl(value)

    fun setDiscordActivityType(value: String) = setDiscordActivityTypeImpl(value)

    fun setDiscordActivityName(value: String) = setDiscordActivityNameImpl(value)

    fun setDiscordButton1Text(value: String) = setDiscordButton1TextImpl(value)

    fun setDiscordButton1Visible(value: Boolean) = setDiscordButton1VisibleImpl(value)

    fun setDiscordButton2Text(value: String) = setDiscordButton2TextImpl(value)

    fun setDiscordButton2Visible(value: Boolean) = setDiscordButton2VisibleImpl(value)

    fun setDiscordInfoDismissed(value: Boolean) = setDiscordInfoDismissedImpl(value)

    fun setReplayGenres(value: Boolean) = setReplayGenresImpl(value)

    fun setFilterNonMusicAudio(value: Boolean) = setFilterNonMusicAudioImpl(value)

    fun setLocalMusicSort(value: LocalMusicSort) = setLocalMusicSortImpl(value)

    fun setDownloadedMusicSort(value: LocalMusicSort) = setDownloadedMusicSortImpl(value)

    fun setLibrarySort(value: LibrarySort) = setLibrarySortImpl(value)

    fun setDetailSongSort(browseId: String, value: SongSort) = setDetailSongSortImpl(browseId, value)

    fun setLocalMusicViewType(value: LibraryViewType) = setLocalMusicViewTypeImpl(value)

    fun setDownloadedMusicViewType(value: LibraryViewType) = setDownloadedMusicViewTypeImpl(value)

    fun setLocalMusicFolderUri(value: String) = setLocalMusicFolderUriImpl(value)

    fun setWebDavUrl(value: String) = setWebDavUrlImpl(value)

    fun setWebDavUsername(value: String) = setWebDavUsernameImpl(value)

    /** Writes through to the encrypted store; pass "" to forget. */
    fun setWebDavPassword(value: String) = setWebDavPasswordImpl(value)

    fun clearWebDav() = clearWebDavImpl()

    fun setSmbHost(value: String) = setSmbHostImpl(value)

    fun setSmbShare(value: String) = setSmbShareImpl(value)

    fun setSmbBasePath(value: String) = setSmbBasePathImpl(value)

    fun setSmbUsername(value: String) = setSmbUsernameImpl(value)

    /** Writes through to the encrypted store; pass "" to forget. */
    fun setSmbPassword(value: String) = setSmbPasswordImpl(value)

    fun clearSmb() = clearSmbImpl()

    /** Pins or unpins [browseId], returning whether it is pinned afterwards. */
    fun togglePinnedPlaylist(browseId: String): Boolean = togglePinnedPlaylistImpl(browseId)

    /** Forgets the account: token and cached profile. */
    fun clearDiscordAccount() = clearDiscordAccountImpl()

    /** Every stored preference, for an export. */
    fun exportPrefs(): Map<String, Any?> = exportPrefsImpl()

    /** Replaces the preference file with [values] and re-reads it. */
    fun importPrefs(values: Map<String, Any?>) = importPrefsImpl(values)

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

    fun normalizeSignatureApiUrl(raw: String): String =
        raw.trim().trimEnd('/').take(500)

    /** The code screen opens leaning this far, before any slider move. */
    const val DEFAULT_LYRIC_CODE_TILT_PERCENT = 55

    /** The code screen opens staged this deep, before any slider move. */
    const val DEFAULT_LYRIC_CODE_DEPTH_PERCENT = 55
}
