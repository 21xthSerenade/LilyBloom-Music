package com.lilybloom.music.data.settings

import com.lilybloom.music.data.lyrics.LyricMotionStyle
import com.lilybloom.music.data.lyrics.LyricsSource
import com.lilybloom.music.data.model.HomeLayout
import kotlinx.coroutines.flow.MutableStateFlow

/** The appearance, lyrics, library, account and Automix flows behind [AppSettings]. */
internal object AppSettingsState {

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

    /** Per-surface reduce-blur choices from the submenu; false keeps the blur. */
    val reduceBlurBottomBar = MutableStateFlow(false)
    val bubbleGlassAlive = MutableStateFlow(false)
    val reduceBlurDialog = MutableStateFlow(false)
    val reduceBlurMenu = MutableStateFlow(false)
    val reduceBlurTopBar = MutableStateFlow(false)
    val reduceBlurPopup = MutableStateFlow(false)
    val reduceBlurAurora = MutableStateFlow(false)

    /** Draws the player's glyphs and text, and the dark menus' rows. */
    val disableBlendEffects = MutableStateFlow(false)

    /** Real backdrop-sampled glass (blur, lens refraction) on the floating nav bar. */
    val liquidGlass = MutableStateFlow(false)

    /** Frosts the glass instead of refracting it. */
    val glassPerformance = MutableStateFlow(false)

    /** Glass Stage background from the current MV, then Canvas. */
    val glassStageVideoBackground = MutableStateFlow(false)
    val glassStageLiquidPanels = MutableStateFlow(false)

    /** Blurs what scrolls under the status bar and the top controls. */
    val progressiveBlur = MutableStateFlow(false)

    /** Blurs unfocused lyric lines, keeping the active line sharp. */
    val lyricsBlur = MutableStateFlow(true)

    /** Positive values delay synced lyrics; negative values bring them forward. */
    val lyricsOffsetMs = MutableStateFlow(0)

    /** How the sung line moves, one choice for the player, the fullscreen panel. */
    val lyricMotionStyle = MutableStateFlow(LyricMotionStyle.KaraokeSweep)

    /** How far the lyric video's code editor screen leans. */
    val lyricCodeTiltPercent = MutableStateFlow(AppSettings.DEFAULT_LYRIC_CODE_TILT_PERCENT)

    /** How strongly the lyric video's code editor screen is staged in depth. */
    val lyricCodeDepthPercent = MutableStateFlow(AppSettings.DEFAULT_LYRIC_CODE_DEPTH_PERCENT)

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

    /** Cover size in the portrait player; see CoverSize. */
    val coverSize = MutableStateFlow(CoverSize.MEDIUM)

    /** A listener-picked image standing in for every cover while enabled. */
    val customArtworkEnabled = MutableStateFlow(false)
    val customArtworkPath = MutableStateFlow("")

    /** Custom player layout choices, applied in the portrait player. */
    val seekBarStyle = MutableStateFlow(SeekBarStyle.WAVY)
    val volumeBarStyle = MutableStateFlow(VolumeBarStyle.GLASS)
    val transportIconStyle = MutableStateFlow(TransportIconStyle.DEFAULT)
    val playerTitleAlignment = MutableStateFlow(PlayerTitleAlignment.START)
    val playerTitleSize = MutableStateFlow(PlayerTitleSize.NORMAL)
    val artworkCornerStyle = MutableStateFlow(ArtworkCornerStyle.ROUNDED)
    val showShuffleRepeatButtons = MutableStateFlow(true)
    val showPlayerStats = MutableStateFlow(true)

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
    val audioCacheLimitBytes = MutableStateFlow(AppSettings.DEFAULT_CACHE_LIMIT_BYTES)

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
    val resonanceThresholdPercent = MutableStateFlow(AppSettings.DEFAULT_RESONANCE_THRESHOLD_PERCENT)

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
}
