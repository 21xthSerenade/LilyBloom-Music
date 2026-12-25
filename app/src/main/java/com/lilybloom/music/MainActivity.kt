package com.lilybloom.music

import android.Manifest
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.content.res.Configuration
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.view.KeyEvent
import android.view.View
import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AppCompatActivity
import androidx.core.content.ContextCompat
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.EnterExitState
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.MutableTransitionState
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.fadeIn
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.graphics.drawscope.ContentDrawScope
import androidx.compose.foundation.layout.windowInsetsTopHeight
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.grid.LazyGridState
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.gestures.animateScrollBy
import androidx.compose.foundation.LocalOverscrollFactory
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.ArrowUpward
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.CloudOff
import androidx.compose.material.icons.rounded.History
import androidx.compose.material.icons.rounded.IosShare
import androidx.compose.material.icons.rounded.MoreHoriz
import androidx.compose.material.icons.rounded.Person
import androidx.compose.material.icons.rounded.Sort
import androidx.compose.material.icons.rounded.Upgrade
import com.lilybloom.music.data.listentogether.ServerConnectionState
import com.lilybloom.music.ui.haptics.Haptic
import com.lilybloom.music.ui.haptics.rememberHaptics
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.ModalBottomSheetProperties
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.pulltorefresh.PullToRefreshState
import androidx.compose.material3.pulltorefresh.rememberPullToRefreshState
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.key
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.compose.runtime.setValue
import androidx.compose.runtime.produceState
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.RectangleShape
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.lilybloom.music.auth.DiscordLoginScreen
import com.lilybloom.music.auth.GoogleAccountSession
import com.lilybloom.music.auth.SpotifyLoginScreen
import com.lilybloom.music.auth.WebSessionMode
import com.lilybloom.music.auth.YtMusicLoginScreen
import com.lilybloom.music.data.AppUpdateChecker
import com.lilybloom.music.floating.FloatingGuideRequest
import com.lilybloom.music.floating.FloatingSettingsRequest
import com.lilybloom.music.floating.FloatingLyricsController
import com.lilybloom.music.floating.FloatingLyricsPreferences
import com.lilybloom.music.floating.FloatingPermissionPopup
import com.lilybloom.music.floating.FloatingToggleResult
import com.lilybloom.music.island.DynamicIslandController
import com.lilybloom.music.island.DynamicIslandNotificationListener
import com.lilybloom.music.lockscreen.AmbientFullScreen
import com.lilybloom.music.lockscreen.AmbientNotifications
import com.lilybloom.music.lockscreen.AmbientLockWatcher
import com.lilybloom.music.lockscreen.AmbientPermissionPopup
import com.lilybloom.music.lockscreen.AmbientPreferences
import com.lilybloom.music.widget.MediaWidget
import com.lilybloom.music.data.LocalMediaRepository
import com.lilybloom.music.data.listentogether.JamInviteLink
import com.lilybloom.music.data.listentogether.ListenTogether
import com.lilybloom.music.data.listentogether.partyQueueIndexOf
import com.lilybloom.music.data.NerdStats
import com.lilybloom.music.data.TrackLog
import com.lilybloom.music.data.innertube.InnertubeParser
import com.lilybloom.music.data.model.Account
import com.lilybloom.music.data.model.BrowseType
import com.lilybloom.music.data.model.DetailPage
import com.lilybloom.music.data.model.HomeLayout
import com.lilybloom.music.data.model.HomeSectionPref
import com.lilybloom.music.data.LocalGroup
import com.lilybloom.music.data.model.HomeShelf
import com.lilybloom.music.data.model.LibraryState
import com.lilybloom.music.data.model.MoodGenre
import com.lilybloom.music.data.stats.ReplayPeriod
import com.lilybloom.music.download.SavedCollection
import com.lilybloom.music.playback.PlayerState
import com.lilybloom.music.data.model.LikeStatus
import com.lilybloom.music.data.model.PlaybackSourceType
import com.lilybloom.music.data.model.SearchFilter
import com.lilybloom.music.data.model.SearchResult
import com.lilybloom.music.data.model.ShelfItem
import com.lilybloom.music.data.model.Song
import com.lilybloom.music.data.model.isUnresolvedSpotify
import com.lilybloom.music.data.model.openableArtists
import com.lilybloom.music.data.model.UiState
import com.lilybloom.music.data.model.withoutVideos
import com.lilybloom.music.data.model.UserPlaylist
import com.lilybloom.music.data.model.EntityType
import com.lilybloom.music.data.model.SearchHistoryEntity
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.withContext
import com.lilybloom.music.data.model.durationMillis
import com.lilybloom.music.data.scrobbling.LastFM
import com.lilybloom.music.data.scrobbling.ResonanceManager
import com.lilybloom.music.data.settings.AppSettings
import com.lilybloom.music.data.settings.BitPerfectMode
import com.lilybloom.music.ui.AddonBlockedAlert
import com.lilybloom.music.data.settings.LibrarySort
import com.lilybloom.music.ui.components.AccountProfileSelector
import com.lilybloom.music.ui.components.DacVolumeHud
import com.lilybloom.music.ui.components.DacVolumeKeys
import com.lilybloom.music.ui.components.LocalPlayingBarsMotion
import com.lilybloom.music.ui.components.handleDacVolumeKey
import com.lilybloom.music.ui.components.VolumeHud
import com.lilybloom.music.ui.navigation.AppDestination
import com.lilybloom.music.ui.navigation.AppRoute
import com.lilybloom.music.ui.lyricvideo.LyricVideoScreen
import com.lilybloom.music.ui.lyricvideo.prefetchLyricVideo
import com.lilybloom.music.ui.poster.PosterScreen
import com.lilybloom.music.ui.screens.EqualizerPresetPage
import com.lilybloom.music.ui.screens.SettingsChoicePage
import com.lilybloom.music.ui.components.SpotifyImportAlert
import com.lilybloom.music.ui.screens.WearOsScreen
import com.lilybloom.music.ui.screens.DriveBackupScreen
import com.lilybloom.music.ui.screens.DriveDevicesScreen
import com.lilybloom.music.ui.screens.DriveBackupAlerts
import com.lilybloom.music.ui.screens.DriveBackupAlertsHost
import com.lilybloom.music.ui.screens.AccountAndScrobblingScreen
import com.lilybloom.music.ui.screens.DiscordDialog
import com.lilybloom.music.ui.screens.DiscordDialogHost
import com.lilybloom.music.ui.screens.DiscordScreen
import com.lilybloom.music.ui.screens.EqualizerScreen
import com.lilybloom.music.ui.screens.HomeStreakCard
import com.lilybloom.music.ui.screens.LibraryStreakPanel
import com.lilybloom.music.ui.screens.HistoryScreen
import com.lilybloom.music.ui.screens.LibraryReplayEntry
import com.lilybloom.music.ui.screens.libraryDeviceItems
import com.lilybloom.music.ui.screens.SPOTIFY_BROWSE_ID
import com.lilybloom.music.ui.screens.libraryLinks
import com.lilybloom.music.ui.screens.CACHE_FOLDER_BROWSE_ID
import com.lilybloom.music.ui.screens.HISTORY_BROWSE_ID
import com.lilybloom.music.ui.screens.LYRIC_VIDEO_BROWSE_ID
import com.lilybloom.music.ui.screens.POSTER_BROWSE_ID
import com.lilybloom.music.ui.screens.ListenTogetherScreen
import com.lilybloom.music.ui.screens.PartyServerEditor
import com.lilybloom.music.ui.screens.SignatureApiEditor
import com.lilybloom.music.ui.components.GlobalProxyEditorAlert
import com.lilybloom.music.ui.components.SourceProxyEditorAlert
import com.lilybloom.music.ui.screens.SettingsCategory
import com.lilybloom.music.ui.screens.SettingsScreen
import com.lilybloom.music.ui.screens.SourceEditorAlert
import com.lilybloom.music.ui.screens.SourcesScreen
import com.lilybloom.music.data.sources.TrackMatcher
import com.lilybloom.music.ui.screens.SpotifyCanvasAuthScreen
import com.lilybloom.music.ui.screens.LibrarySpotifyPlaylists
import com.lilybloom.music.ui.screens.SpotifyLibraryScreen
import com.lilybloom.music.data.spotify.SPOTIFY_PAGE_PREFIX
import com.lilybloom.music.playback.AudioCache
import com.lilybloom.music.playback.LinkRequest
import com.lilybloom.music.playback.MusicLink
import com.lilybloom.music.playback.OriginalVersion
import com.lilybloom.music.playback.PlayerDeepLink
import com.lilybloom.music.playback.QueueBuilder
import com.lilybloom.music.playback.QueueCoordinator
import com.lilybloom.music.playback.QueueCoordinator.asQueueEntry
import com.lilybloom.music.playback.QueueShuffle
import com.lilybloom.music.ui.screens.isSpeedDialSource
import com.lilybloom.music.playback.QueueSource
import com.lilybloom.music.playback.cast.CastController
import com.lilybloom.music.data.model.QueueTier
import com.lilybloom.music.playback.autoplayEnabledFor
import com.lilybloom.music.playback.autoplaySectionStart
import com.lilybloom.music.playback.beginRadioQueue
import com.lilybloom.music.playback.commitRadioQueue
import com.lilybloom.music.playback.moveQueueEntryToUser
import com.lilybloom.music.playback.replayFromHistory
import com.lilybloom.music.playback.QueueScreenUndo
import com.lilybloom.music.playback.VersionTapAction
import com.lilybloom.music.playback.versionTapAction
import com.lilybloom.music.playback.removeQueueItemWithUndo
import com.lilybloom.music.playback.removeQueueEntriesWithUndo
import com.lilybloom.music.playback.clearUserQueueWithUndo
import com.lilybloom.music.playback.undoQueueEdit
import com.lilybloom.music.playback.fromAutoplay
import com.lilybloom.music.playback.hasYouTubeOriginal
import com.lilybloom.music.playback.loadAutoplayTracks
import com.lilybloom.music.playback.playSongs
import com.lilybloom.music.playback.BoundedQueuePlanner
import com.lilybloom.music.playback.playBoundedContext
import com.lilybloom.music.playback.contextEntryKey
import com.lilybloom.music.playback.toMediaItem
import com.lilybloom.music.playback.toSong
import com.lilybloom.music.playback.toDirectYouTubeMediaItem
import com.lilybloom.music.playback.toggleAutoplay
import com.lilybloom.music.playback.toggleShuffle
import com.lilybloom.music.playback.upgradeQuality
import com.lilybloom.music.playback.revertToOriginal
import com.lilybloom.music.playback.swapToVersion
import com.lilybloom.music.playback.smart.VersionAudioAligner
import com.lilybloom.music.download.DownloadSession
import com.lilybloom.music.download.DownloadStore
import com.lilybloom.music.download.MediaTagger
import com.lilybloom.music.download.DownloadTarget
import com.lilybloom.music.download.Downloads
import com.lilybloom.music.ui.components.BrowseActionsMenu
import com.lilybloom.music.ui.components.BrowseTarget
import com.lilybloom.music.ui.components.ArtistPickerDialog
import com.lilybloom.music.ui.components.ConfirmationAlert
import com.lilybloom.music.ui.components.InfoAlert
import com.lilybloom.music.ui.components.DownloadManagerPage
import com.lilybloom.music.data.PlaylistCoverStore
import com.lilybloom.music.ui.components.PlaylistCoverFlow
import com.lilybloom.music.ui.components.PlaylistCoverTarget
import com.lilybloom.music.ui.components.PlaylistPickerSheet
import com.lilybloom.music.ui.components.withPlaylistCover
import com.lilybloom.music.ui.components.withPlaylistCovers
import com.lilybloom.music.ui.components.QueuePlaylistPicker
import com.lilybloom.music.ui.components.ReorderPlaylistPage
import com.lilybloom.music.ui.components.LongPressOrigin
import com.lilybloom.music.ui.components.MenuAnchor
import com.lilybloom.music.ui.components.menuAnchor
import com.lilybloom.music.ui.components.IosMenuPopover
import com.lilybloom.music.ui.components.SongActionsMenu
import com.lilybloom.music.ui.components.HeldContextMenu
import com.lilybloom.music.ui.components.HeldItem
import androidx.media3.session.MediaController
import com.lilybloom.music.playback.QualityUpgrade
import com.lilybloom.music.playback.rememberMediaController
import com.lilybloom.music.playback.rememberPlayerState
import com.lilybloom.music.playback.setQueueDragActive
import com.lilybloom.music.ui.MainViewModel
import com.lilybloom.music.ui.navigation.AppNavigator
import com.lilybloom.music.ui.SearchSource
import com.lilybloom.music.ui.components.BottomFadeScrim
import com.lilybloom.music.ui.components.TopFadeBlur
import com.lilybloom.music.ui.components.FloatingBarsTapGuard
import com.lilybloom.music.ui.components.BottomTab
import com.lilybloom.music.ui.components.FLOATING_BAR_MAX_WIDTH
import com.lilybloom.music.ui.components.FloatingBottomBar
import com.lilybloom.music.ui.components.GlassNavBar
import com.lilybloom.music.ui.components.floatingtabbar.rememberFloatingTabBarScrollConnection
import com.lilybloom.music.ui.components.FrostedTopBar
import com.lilybloom.music.ui.components.LastfmLoginAlert
import com.lilybloom.music.ui.components.LocalAppBackdrop
import com.lilybloom.music.ui.components.LocalLiquidGlassEnabled
import com.lilybloom.music.ui.components.liquidGlass
import com.lilybloom.music.ui.components.rememberVisualPerformancePolicy
import com.lilybloom.music.ui.components.backdrop.backdrops.LayerBackdrop
import com.lilybloom.music.ui.components.backdrop.backdrops.layerBackdrop
import com.lilybloom.music.ui.components.backdrop.backdrops.rememberLayerBackdrop
import com.lilybloom.music.ui.components.backdrop.backdrops.rememberSnapshotBackdrop
import com.lilybloom.music.ui.components.backdrop.backdrops.snapshotBackdropSource
import com.lilybloom.music.ui.components.isGlassSupported
import com.lilybloom.music.data.sources.SourceConfig
import com.lilybloom.music.data.sources.SourceKind
import com.lilybloom.music.data.sources.SourceRegistry
import com.lilybloom.music.ui.components.ChoiceAlert
import com.lilybloom.music.ui.components.ListenBrainzTokenAlert
import com.lilybloom.music.ui.components.ResonanceLoginDialog
import com.lilybloom.music.ui.components.MiniPlayer
import com.lilybloom.music.ui.components.QueueActionNotice
import com.lilybloom.music.ui.components.QueueActionNoticeHost
import com.lilybloom.music.ui.components.RemoteBannerHost
import com.lilybloom.music.ui.components.TopBarAccountButton
import com.lilybloom.music.ui.icons.SfIcons
import com.lilybloom.music.ui.screens.SegmentedControl
import com.lilybloom.music.ui.components.SearchField
import com.lilybloom.music.sharedui.resources.Res as SharedRes
import com.lilybloom.music.sharedui.resources.search_hint
import com.lilybloom.music.sharedui.resources.search_addons_hint
import com.lilybloom.music.sharedui.resources.search_library_hint
import com.lilybloom.music.ui.components.TopBarDownloadButton
import com.lilybloom.music.ui.components.optimizedHazeEffect
import com.lilybloom.music.ui.components.topBarContentPadding
import com.lilybloom.music.ui.components.topBarHeight
import com.lilybloom.music.ui.components.AppLanguageDialog
import com.lilybloom.music.ui.components.TranslationLanguageDialog
import com.lilybloom.music.ui.components.HomeLayoutDialog
import com.lilybloom.music.ui.components.LyricsSourcesDialog
import com.lilybloom.music.ui.components.ServerEditorHost
import com.lilybloom.music.ui.components.IdentifySongHost
import com.lilybloom.music.ui.components.UpdateAvailableDialog
import com.lilybloom.music.ui.components.WebDavConflictAlert
import com.lilybloom.music.ui.components.FieldConfig
import com.lilybloom.music.ui.icons.LilyBloomIcons
import androidx.media3.common.Player
import com.lilybloom.music.data.YtMusicRepository
import com.lilybloom.music.data.TopPicks
import com.lilybloom.music.data.model.TopPick
import com.lilybloom.music.data.model.TopPickKind
import com.lilybloom.music.data.model.TopPickMood
import com.lilybloom.music.ui.screens.MoodGridPage
import com.lilybloom.music.ui.player.NowPlayingScreen
import com.lilybloom.music.ui.player.GlassStageHost
import com.lilybloom.music.ui.player.GlassStageUiState
import com.lilybloom.music.ui.player.LyricsTranslationStateHolder
import com.lilybloom.music.ui.player.PlaybackCommands
import com.lilybloom.music.ui.player.PlayerSurface
import com.lilybloom.music.ui.player.SurfacePlaybackSnapshot
import com.lilybloom.music.ui.player.surfaceDisplayedSong
import com.lilybloom.music.ui.player.versionPresentationFor
import com.lilybloom.music.data.lyrics.LyricsTranslation
import com.lilybloom.music.ui.player.rememberArtworkColors
import com.lilybloom.music.data.model.artworkAt
import com.lilybloom.music.ui.player.QueueAutoMixPill
import com.lilybloom.music.playback.audio.bitperfect.BitPerfectOutput
import com.lilybloom.music.ui.player.rememberMiniAutoMixArtwork
import com.lilybloom.music.ui.player.QueueBulkAction
import kotlinx.coroutines.CompletableDeferred
import com.lilybloom.music.ui.player.MixViewRequest
import com.lilybloom.music.ui.player.MusicVideoEngine
import com.lilybloom.music.ui.player.PlayerSheetMotion
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.compose.ui.window.DialogWindowProvider
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.Outline
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.Density
import androidx.compose.material3.SheetState
import androidx.compose.material3.SheetValue
import androidx.compose.material3.BottomSheetDefaults
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.unit.IntOffset
import androidx.compose.foundation.layout.offset
import com.lilybloom.music.ui.components.MiniPlayerPull
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.ui.layout.onSizeChanged
import com.lilybloom.music.ui.player.LocalPlayerDock
import com.lilybloom.music.ui.player.PlayerDock
import com.lilybloom.music.ui.screens.DetailScreen
import com.lilybloom.music.ui.screens.sortedForDetail
import com.lilybloom.music.ui.screens.ExploreScreen
import com.lilybloom.music.ui.screens.LocalFolder
import com.lilybloom.music.ui.screens.LocalFolderState
import com.lilybloom.music.ui.screens.LocalFolderTab
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.material3.HorizontalDivider
import androidx.compose.ui.graphics.vector.ImageVector
import com.lilybloom.music.ui.screens.localizedLabel
import com.lilybloom.music.data.LocalGroups
import com.lilybloom.music.data.OfflinePlaylists
import com.lilybloom.music.data.toGroup
import com.lilybloom.music.data.settings.LibraryViewType
import com.lilybloom.music.data.settings.LocalMusicSort
import com.lilybloom.music.ui.screens.HomeScreen
import com.lilybloom.music.ui.screens.MixesScreen
import com.lilybloom.music.ui.screens.LibraryGridPage
import com.lilybloom.music.ui.screens.LibraryScreen
import com.lilybloom.music.ui.screens.MoodGenrePlaylistsScreen
import com.lilybloom.music.ui.screens.SearchScreen
import com.lilybloom.music.data.settings.SongSort
import com.lilybloom.music.ui.onboarding.OnboardingScreen
import com.lilybloom.music.ui.splash.SplashAnimation
import com.lilybloom.music.ui.replay.ReplayScreen
import com.lilybloom.music.ui.replay.cards
import com.lilybloom.music.ui.replay.ReplayShareSheet
import com.lilybloom.music.ui.replay.ReplayStories
import com.lilybloom.music.ui.replay.ReplayStoryPage
import com.lilybloom.music.ui.replay.ReplayState
import com.lilybloom.music.ui.replay.rememberReplayState
import com.lilybloom.music.ui.theme.LilyBloomTheme
import com.lilybloom.music.ui.theme.lilyBackdropColors
import com.lilybloom.music.ui.theme.lilyGradientBackground
import com.lilybloom.music.ui.theme.rememberArtworkPalette
import com.lilybloom.music.data.canvas.AppleArtistArtRepository
import com.lilybloom.music.data.canvas.keyColors
import com.lilybloom.music.ui.theme.SystemBarIcons
import com.lilybloom.music.ui.theme.effectiveDarkTheme
import com.lilybloom.music.ui.utils.guardSheetFromContentTouches
import com.lilybloom.music.ui.utils.rememberIosOverscrollFactory
import com.lilybloom.music.ui.performance.resolvePerformanceRefreshRate
import dev.chrisbanes.haze.HazeState
import dev.chrisbanes.haze.hazeSource
import dev.chrisbanes.haze.materials.ExperimentalHazeMaterialsApi
import dev.chrisbanes.haze.materials.HazeMaterials
import kotlinx.coroutines.launch
import kotlinx.coroutines.delay
import java.util.Locale

/** A full first screen of a native YouTube Music radio before AutoPlay tops it up. */
/** How much of an artist page's header scrolls away before the top fade begins. */
private const val TOP_FADE_START = 0.55f

/** How much of the header's height the fade takes to reach full strength. */
private const val TOP_FADE_RAMP = 0.3f

private const val INITIAL_RADIO_TRACKS = 24

/** Duration of the smooth scroll-to-top animation in milliseconds. */
private const val SCROLL_TO_TOP_DURATION_MS = 550

/** Number of items above which we treat a list as "far" and do a bounded jump near the top. */
private const val FAR_LIST_THRESHOLD = 15

internal fun shouldSkipAfterDislike(
    previousStatus: LikeStatus,
    targetVideoId: String,
    currentVideoId: String?,
): Boolean = previousStatus != LikeStatus.DISLIKE && targetVideoId == currentVideoId

/** [shown] keeps [page]'s own order: every entry is the page's, in the page's sequence. */
internal fun inPageOrder(shown: List<String>, page: List<String>): Boolean {
    val rest = page.iterator()
    return shown.all { key -> rest.asSequence().any { it == key } }
}

/** The tracks a release page's own menu can act on as they stand. */
internal fun <T> loadedWhole(songs: List<T>, continuation: String?): List<T> =
    if (continuation == null) songs else emptyList()


class MainActivity : AppCompatActivity() {
    override fun attachBaseContext(newBase: android.content.Context) {
        super.attachBaseContext(com.lilybloom.music.AppLocale.wrap(newBase))
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            splashScreen.setOnExitAnimationListener { it.remove() }
        }
        enableEdgeToEdge()
        PlayerDeepLink.consume(intent)
        if (FloatingGuideRequest.consume(intent)) {
            FloatingLyricsController.setEnabled(this, true)
        }
        FloatingSettingsRequest.consume(intent)
        JamInviteLink.consume(intent)
        MusicLink.consume(intent)
        window.decorView.post {
            DynamicIslandController.ensureStarted(this)
            FloatingLyricsController.ensureStarted(this)
        }
        setContent {
            val theme by AppSettings.themeMode.collectAsStateWithLifecycle()
            val appFont by AppSettings.appFont.collectAsStateWithLifecycle()
            val highPerformance by AppSettings.highPerformanceMode.collectAsStateWithLifecycle()
            val liquidGlassEnabled by AppSettings.liquidGlass.collectAsStateWithLifecycle()
            val iosOverscrollFactory = rememberIosOverscrollFactory()
            val performanceRefreshRate by AppSettings.performanceRefreshRate.collectAsStateWithLifecycle()
            val composeView = LocalView.current
            LaunchedEffect(highPerformance, performanceRefreshRate, composeView) {
                applyPerformanceMode(highPerformance, performanceRefreshRate, composeView)
            }
            val effectiveDarkTheme = effectiveDarkTheme(theme, isSystemInDarkTheme())
            // System bars follow the effective theme from the first frame,
            // including while only the splash is showing.
            SystemBarIcons(dark = !effectiveDarkTheme)
            LilyBloomTheme(darkTheme = effectiveDarkTheme, font = appFont) {
                val windowBackground = MaterialTheme.colorScheme.background
                val paintBackdrop: ContentDrawScope.() -> Unit =
                    remember(windowBackground, effectiveDarkTheme) {
                        {
                            drawRect(
                                androidx.compose.ui.graphics.Brush.linearGradient(
                                    lilyBackdropColors(effectiveDarkTheme),
                                ),
                            )
                            drawContent()
                        }
                    }
                val appBackdrop = rememberLayerBackdrop(onDraw = paintBackdrop)
                CompositionLocalProvider(
                    LocalOverscrollFactory provides iosOverscrollFactory,
                    LocalLiquidGlassEnabled provides liquidGlassEnabled,
                    LocalAppBackdrop provides appBackdrop,
                ) {
                BoxWithConstraints(
                    Modifier
                        .fillMaxSize()
                        .background(windowBackground),
                ) {
                    var splashShown by rememberSaveable { mutableStateOf(true) }
                    var appStarted by rememberSaveable { mutableStateOf(false) }
                    if (appStarted || !splashShown) {
                        LilyBloomApp(
                            darkTheme = effectiveDarkTheme,
                            windowWidth = maxWidth,
                            windowHeight = maxHeight,
                            appBackdrop = appBackdrop,
                        )
                    }
                    val reduceAnimation by AppSettings.reduceAnimation
                        .collectAsStateWithLifecycle()
                    if (splashShown) {
                        SplashAnimation(
                            darkTheme = effectiveDarkTheme,
                            reduceAnimation = reduceAnimation,
                            onRevealStart = { appStarted = true },
                            onFinish = {
                                appStarted = true
                                splashShown = false
                            },
                        )
                    }
                }
                }
            }
        }
    }

    /** The volume keys move the DAC's own volume while direct USB output owns it. */
    override fun dispatchKeyEvent(event: KeyEvent): Boolean =
        handleDacVolumeKey(event) || super.dispatchKeyEvent(event)

    /** Requests a window refresh rate without forcing a display mode or resolution. */
    private fun applyPerformanceMode(enabled: Boolean, refreshRate: Int, composeView: View) {
        val supportedRefreshRate = composeView.display.resolvePerformanceRefreshRate(refreshRate)
        window.attributes = window.attributes.apply {
            preferredRefreshRate = if (enabled) supportedRefreshRate.toFloat() else 0f
        }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.VANILLA_ICE_CREAM) {
            window.setFrameRatePowerSavingsBalanced(!enabled)
            composeView.requestedFrameRate = if (enabled) {
                supportedRefreshRate.toFloat()
            } else {
                View.REQUESTED_FRAME_RATE_CATEGORY_DEFAULT
            }
        }
    }

    /** The other half of the relay. */
    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        PlayerDeepLink.consume(intent)
        if (FloatingGuideRequest.consume(intent)) {
            FloatingLyricsController.setEnabled(this, true)
        }
        FloatingSettingsRequest.consume(intent)
        JamInviteLink.consume(intent)
        MusicLink.consume(intent)
    }
}

/** The floating popup's gear reveals Settings; its composition opens the Floating sub-page. */
@Composable
private fun FloatingSettingsReveal(onReveal: () -> Unit) {
    val requested by FloatingSettingsRequest.pending.collectAsStateWithLifecycle()
    LaunchedEffect(requested) {
        if (requested) onReveal()
    }
}

/** Invite and floating-gear reveals, kept out of the app composition's method. */
@Composable
private fun RevealEffects(
    signedIn: Boolean,
    activeJamInviteCode: String?,
    onJamInvite: (String, String?) -> Unit,
    onFloatingSettings: () -> Unit,
    onSignedInInvite: () -> Unit,
) {
    val incomingJamInvite by JamInviteLink.pending.collectAsStateWithLifecycle()
    LaunchedEffect(incomingJamInvite) {
        val invite = incomingJamInvite ?: return@LaunchedEffect
        onJamInvite(invite.code, invite.serverUrl)
        JamInviteLink.handled()
    }
    FloatingSettingsReveal(onFloatingSettings)
    LaunchedEffect(signedIn, activeJamInviteCode) {
        if (signedIn && activeJamInviteCode != null) onSignedInInvite()
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun LilyBloomApp(
    darkTheme: Boolean,
    /** The width of the window this is laid out in — see the call site. */
    windowWidth: Dp,
    /** The window's height, measured the same way and for the same reason as [windowWidth]. */
    windowHeight: Dp,
    appBackdrop: LayerBackdrop,
    viewModel: MainViewModel = viewModel(),
) {
    val context = LocalContext.current
    val clipboard = LocalClipboardManager.current
    val hazeState = remember { HazeState() }
    val glassActive = LocalLiquidGlassEnabled.current && isGlassSupported()
    val reduceDynamicBlur by AppSettings.reduceDynamicBlur.collectAsStateWithLifecycle()
    val progressiveBlur by AppSettings.progressiveBlur.collectAsStateWithLifecycle()
    val glassSamplesBackdrop = glassActive && !reduceDynamicBlur
    // Root capture and ambient follow the same governor as every surface.
    val visualPolicy = rememberVisualPerformancePolicy()
    val navBarScroll = rememberFloatingTabBarScrollConnection()
    var selectedTab by rememberSaveable { mutableIntStateOf(0) }
    LaunchedEffect(selectedTab) {
        if (selectedTab == TAB_EXPLORE) viewModel.onExploreShown()
    }
    /** Whether the player's sheet is up. */
    var showNowPlaying by remember { mutableStateOf(false) }
    val identifySong = remember { mutableStateOf(false) }
    androidx.compose.runtime.SideEffect { VolumeHud.suppressed = showNowPlaying }
    val appForeground = com.lilybloom.music.ui.rememberIsForeground()
    val artworkMotion = appForeground && !showNowPlaying
    LaunchedEffect(appForeground) {
        if (appForeground) viewModel.refreshTopPicksIfStale()
    }
    val playerDock = remember { PlayerDock() }
    val playerSheetScope = rememberCoroutineScope()
    val playerSheetMotion = remember {
        PlayerSheetMotion(
            scope = playerSheetScope,
            dock = playerDock,
            shown = { showNowPlaying },
            setShown = { showNowPlaying = it },
        )
    }
    playerSheetMotion.windowInfo = LocalWindowInfo.current
    val coveredByPlayer by remember {
        derivedStateOf { showNowPlaying && playerDock.attached && playerDock.openFraction() >= 1f }
    }
    val reducePlayerMotion by AppSettings.reduceAnimation.collectAsStateWithLifecycle()
    val activeDock = playerDock.takeIf { !reducePlayerMotion }
    playerSheetMotion.flingVelocity = with(LocalDensity.current) { PLAYER_PULL_FLING_VELOCITY.toPx() }
    val dismissPlayer: () -> Unit = {
        if (reducePlayerMotion) showNowPlaying = false else playerSheetMotion.close()
    }
    val openPlayerRequested by PlayerDeepLink.pending.collectAsStateWithLifecycle()
    LaunchedEffect(openPlayerRequested) {
        if (openPlayerRequested) {
            showNowPlaying = true
            PlayerDeepLink.handled()
        }
    }
    FloatingGuideHost()
    /** What the in-app browser is open for, or null while it is closed. */
    var webSession by remember { mutableStateOf<WebSessionMode?>(null) }
    var replayLandingPage by rememberSaveable { mutableStateOf(ReplayStoryPage.INTRO) }
    var replayStory by rememberSaveable { mutableStateOf<ReplayStoryPage?>(null) }
    var showReplayShare by rememberSaveable { mutableStateOf(false) }
    /** Which story card the share sheet is for, or null for the whole Replay. */
    var replaySharePage by rememberSaveable { mutableStateOf<ReplayStoryPage?>(null) }
    var yearStoryOpen by rememberSaveable { mutableStateOf(false) }
    var showSpotifyCanvasAuth by remember { mutableStateOf(false) }

    var editingSource by remember { mutableStateOf<SourceConfig?>(null) }
    var editingSourceProxy by remember { mutableStateOf<SourceConfig?>(null) }
    var showProxyEditor by remember { mutableStateOf(false) }
    var choosingSourceQuality by remember { mutableStateOf<SourceConfig?>(null) }
    var confirmJioSaavn by remember { mutableStateOf(false) }
    var confirmBitPerfect by remember { mutableStateOf<BitPerfectMode?>(null) }
    var confirmFixedVolume by remember { mutableStateOf(false) }
    val driveAlerts = remember { DriveBackupAlerts() }
    /** An addon search row tapped while the quality setting skips its addon. */
    var blockedAddonSong by remember { mutableStateOf<com.lilybloom.music.data.model.Song?>(null) }
    /** An addon a download just went ahead without, and why. */
    var addonLeftOutOfDownload by remember {
        mutableStateOf<Pair<String, SourceRegistry.DownloadExclusion>?>(null)
    }
    var editingPartyServer by remember { mutableStateOf(false) }
    var editingSignatureApi by remember { mutableStateOf(false) }
    var librarySortMenuOpen by remember { mutableStateOf(false) }
    var showLyricsSources by remember { mutableStateOf(false) }
    var showHomeLayoutEditor by remember { mutableStateOf(false) }
    var showAppLanguage by remember { mutableStateOf(false) }
    var showTranslationLanguage by remember { mutableStateOf(false) }
    var showAccountSelector by remember { mutableStateOf(false) }
    var showListenBrainzLogin by remember { mutableStateOf(false) }
    var showLastfmLogin by remember { mutableStateOf(false) }
    var showResonanceLogin by remember { mutableStateOf(false) }
    var showWebDavEditor by remember { mutableStateOf(false) }
    var showSmbEditor by remember { mutableStateOf(false) }
    var showDiscordLogin by remember { mutableStateOf(false) }
    var showSpotifyLogin by remember { mutableStateOf(false) }
    var discordDialog by remember { mutableStateOf<DiscordDialog?>(null) }
    var songActions by remember { mutableStateOf<Song?>(null) }
    var showLyricsOffset by remember { mutableStateOf(false) }
    /** Whether the track menu that is up was opened from the player. */
    var menuFromPlayer by remember { mutableStateOf(false) }
    /** Whether the track menu was opened from a row in the player's queue. */
    var menuFromQueue by remember { mutableStateOf(false) }
    /** Whether the track menu was opened from the History screen. */
    var menuFromHistory by remember { mutableStateOf(false) }
    /** The row or card that was held to open the track menu. */
    var songMenuOrigin by remember { mutableStateOf<HeldItem?>(null) }
    /** The ⋮ or ⋯ the track menu was opened from, for [IosMenuPopover] to hang off. */
    var songMenuAnchor by remember { mutableStateOf<Rect?>(null) }
    /** A still of the player for its ⋯ menu to blur — see the player's sheet below. */
    val playerBackdrop = rememberSnapshotBackdrop()
    /** The player live instead, while it is a full-screen Spotify Canvas. */
    val livePlayerBackdrop = rememberLayerBackdrop()
    var playerLiveCanvas by remember { mutableStateOf(false) }
    /** The same for a ⋮ or ⋯ menu over a page: a still of everything under it. */
    val pageBackdrop = rememberSnapshotBackdrop()
    /** Holding a row anywhere but the player — the menu without the player's rows. */
    val openSongMenu: (Song) -> Unit = { song ->
        menuFromPlayer = false
        menuFromQueue = false
        songMenuOrigin = LongPressOrigin.consume()
        songMenuAnchor = MenuAnchor.consume()
        songActions = song
    }
    var linksLoading by remember { mutableStateOf(false) }
    var playlistTarget by remember { mutableStateOf<Song?>(null) }
    var artistPickerTarget by remember { mutableStateOf<Song?>(null) }
    var albumPlaylistTarget by remember { mutableStateOf<BrowseTarget?>(null) }
    var queuePlaylistSongs by remember { mutableStateOf<List<Song>?>(null) }
    var queuePlaylistCompletion by remember { mutableStateOf<CompletableDeferred<Boolean>?>(null) }
    var creatingPlaylist by remember { mutableStateOf(false) }
    var offlinePlaylistTarget by remember { mutableStateOf<Song?>(null) }
    var creatingOfflinePlaylist by remember { mutableStateOf(false) }
    var showSpotifyImportDialog by remember { mutableStateOf(false) }
    var browseActions by remember { mutableStateOf<BrowseTarget?>(null) }
    /** The card held to open [browseActions] — see [songMenuOrigin]. */
    var browseMenuOrigin by remember { mutableStateOf<HeldItem?>(null) }
    /** The ⋯ [browseActions] was opened from — see [songMenuAnchor]. */
    var browseMenuAnchor by remember { mutableStateOf<Rect?>(null) }
    /** Rename asked for from the menu, which hands it on to a sheet holding only the form. */
    var browseRenameInSheet by remember { mutableStateOf(false) }
    /** The playlist whose local cover is being changed, or null. */
    var coverTarget by remember { mutableStateOf<PlaylistCoverTarget?>(null) }
    var libraryCardMenu by remember { mutableStateOf<ShelfItem?>(null) }
    /** The playlist being rearranged, or null when the reorder page is shut. */
    var reorderTarget by remember { mutableStateOf<UserPlaylist?>(null) }
    /** Its entries as YouTube has them now — fetched fresh when the sheet opens. */
    var reorderEntries by remember { mutableStateOf<UiState<List<Song>>>(UiState.Loading) }
    var reorderSaving by remember { mutableStateOf(false) }
    /** An album or playlist: lifted when it was a hold, else hung off the ⋯ that was tapped. */
    val openBrowseMenu: (BrowseTarget) -> Unit = { target ->
        browseMenuOrigin = LongPressOrigin.consume()
        browseMenuAnchor = MenuAnchor.consume()
        browseRenameInSheet = false
        browseActions = target
    }
    val autoplay by AppSettings.autoplay.collectAsStateWithLifecycle()
    val partyState by ListenTogether.state.collectAsStateWithLifecycle()
    val autoplayEnabled = autoplayEnabledFor(partyState, autoplay)
    val partyServerStatus by ListenTogether.serverConnectionState.collectAsStateWithLifecycle()
    val listenBrainzToken by AppSettings.listenBrainzToken.collectAsStateWithLifecycle()
    var searchFocusRequested by remember { mutableStateOf(false) }
    val searchFieldFocus = remember { FocusRequester() }
    var playRequestGeneration by remember { mutableIntStateOf(0) }
    var activeRadioSeed by remember { mutableStateOf<Pair<String, String>?>(null) }

    val onboardingComplete by AppSettings.onboardingComplete.collectAsStateWithLifecycle()
    val onboardingShown = remember { MutableTransitionState(!onboardingComplete) }
    onboardingShown.targetState = !onboardingComplete
    val onboardingVisible = onboardingShown.currentState || onboardingShown.targetState

    val navigator = viewModel.navigator
    val detailStack by viewModel.detailStack.collectAsStateWithLifecycle()
    val topEntry = navigator.visibleEntry(detailStack.size)
    val artistShelfRoute = topEntry?.route as? AppRoute.ArtistShelf
    val visibleEntry = topEntry?.takeIf { artistShelfRoute == null }
    val detailActiveShelf = artistShelfRoute?.shelf
    /** The route on screen, or null when a release page or a tab is. */
    val route = visibleEntry?.route
    /** The release page at the top of its stack, whether or not a route covers it. */
    val topDetail = detailStack.lastOrNull()
    /** The release page on screen, or null when a route or a tab is. */
    val detail = topDetail?.takeIf { visibleEntry == null }
    LaunchedEffect(detail?.browseId) {
        if (reorderTarget?.browseId != detail?.browseId) reorderTarget = null
    }

    SystemBarIcons(
        dark = !darkTheme && !showNowPlaying && route != AppRoute.Replay && replayStory == null && !onboardingVisible,
    )

    val homeState by viewModel.home.collectAsStateWithLifecycle()
    val hideRecents by AppSettings.hideRecents.collectAsStateWithLifecycle()
    val hideHomeVideos by AppSettings.hideHomeVideos.collectAsStateWithLifecycle()
    val hideTopPicks by AppSettings.hideTopPicks.collectAsStateWithLifecycle()
    val hideHomeChips by AppSettings.hideHomeChips.collectAsStateWithLifecycle()
    val hideHomeMoods by AppSettings.hideHomeMoods.collectAsStateWithLifecycle()
    val homeLayout by AppSettings.homeLayout.collectAsStateWithLifecycle()
    val visibleHomeState = remember(homeState, hideHomeVideos, hideRecents) {
        val loaded = homeState as? UiState.Success
        if (loaded != null && (hideHomeVideos || hideRecents)) {
            var shelves = loaded.data
            if (hideRecents) shelves = shelves.filterNot { it.title == YtMusicRepository.RECENT_TITLE }
            if (hideHomeVideos) shelves = shelves.withoutVideos()
            UiState.Success(shelves)
        } else {
            homeState
        }
    }
    val homeLoadingMore by viewModel.homeLoadingMore.collectAsStateWithLifecycle()
    val homeChips by viewModel.homeChips.collectAsStateWithLifecycle()
    val selectedHomeChip by viewModel.selectedHomeChip.collectAsStateWithLifecycle()
    LaunchedEffect(hideHomeChips) {
        if (hideHomeChips && viewModel.selectedHomeChip.value != null) viewModel.selectHomeChip(null)
    }
    val homeChipFeed by viewModel.homeChipFeed.collectAsStateWithLifecycle()
    val homeChipLoadingMore by viewModel.homeChipLoadingMore.collectAsStateWithLifecycle()
    val visibleHomeChipFeed = remember(homeChipFeed, hideHomeVideos) {
        val loaded = homeChipFeed as? UiState.Success
        if (loaded != null && hideHomeVideos) UiState.Success(loaded.data.withoutVideos()) else homeChipFeed
    }
    val homeRecentlyPlayedLoading by viewModel.homeRecentlyPlayedLoading.collectAsStateWithLifecycle()
    val topPicks by viewModel.topPicks.collectAsStateWithLifecycle()
    val topPicksLoading by viewModel.topPicksLoading.collectAsStateWithLifecycle()

    var showUpdateDialog by remember { mutableStateOf(false) }
    val updateAvailable by viewModel.updateAvailable.collectAsStateWithLifecycle()
    val updateNotice = updateAvailable

    LaunchedEffect(updateNotice) {
        val update = updateNotice ?: return@LaunchedEffect
        if (AppUpdateChecker.shouldPrompt(context, update.version)) {
            AppUpdateChecker.markPrompted(context, update.version)
            showUpdateDialog = true
        }
    }
    val query by viewModel.query.collectAsStateWithLifecycle()
    val results by viewModel.results.collectAsStateWithLifecycle()
    val exploreState by viewModel.explore.collectAsStateWithLifecycle()
    val mixesState by viewModel.mixes.collectAsStateWithLifecycle()
    val selectedMoodGenre by viewModel.selectedMoodGenre.collectAsStateWithLifecycle()
    val moodGenreShelves by viewModel.moodGenreShelves.collectAsStateWithLifecycle()
    val libraryState by viewModel.library.collectAsStateWithLifecycle()
    val filter by viewModel.filter.collectAsStateWithLifecycle()
    val searchSource by viewModel.searchSource.collectAsStateWithLifecycle()
    val libraryResults by viewModel.libraryResults.collectAsStateWithLifecycle()
    val addonResults by viewModel.addonResults.collectAsStateWithLifecycle()
    val addonCeiling = collectAddonCeiling()
    val signedIn by viewModel.signedIn.collectAsStateWithLifecycle()
    var activeJamInviteCode by rememberSaveable { mutableStateOf<String?>(null) }
    var activeJamInviteServer by rememberSaveable { mutableStateOf<String?>(null) }
    RevealEffects(
        signedIn = signedIn,
        activeJamInviteCode = activeJamInviteCode,
        onJamInvite = { code, server ->
            activeJamInviteCode = code
            activeJamInviteServer = server
            dismissPlayer()
            replayStory = null
            showReplayShare = false
            webSession = null
            navigator.reset(AppRoute.Settings, AppRoute.ListenTogether)
        },
        onFloatingSettings = {
            dismissPlayer()
            replayStory = null
            showReplayShare = false
            webSession = null
            navigator.reset(AppRoute.Settings)
        },
        onSignedInInvite = {
            navigator.pushAll(AppRoute.Settings, AppRoute.ListenTogether)
        },
    )
    val account by viewModel.account.collectAsStateWithLifecycle()
    val selectedChannelName by viewModel.selectedChannelName.collectAsStateWithLifecycle()
    val googleAccounts by viewModel.googleAccounts.collectAsStateWithLifecycle()
    val activeAccountId by viewModel.activeAccountId.collectAsStateWithLifecycle()
    val activeProfileId by viewModel.activeProfileId.collectAsStateWithLifecycle()
    val historyState by viewModel.history.collectAsStateWithLifecycle()
    val lyricsSnapshotRaw by viewModel.lyricsSnapshot.collectAsStateWithLifecycle()
    val searchHistory by viewModel.searchHistory.collectAsStateWithLifecycle()
    val searchSuggestions by viewModel.suggestions.collectAsStateWithLifecycle()
    val searchLoadingMore by viewModel.searchLoadingMore.collectAsStateWithLifecycle()
    val searchScrollReset by viewModel.searchScrollReset.collectAsStateWithLifecycle()
    val releaseLibrary by viewModel.releaseLibrary.collectAsStateWithLifecycle()
    val isLocalDetail = detail?.browseId.isDeviceFolder()
    val isReleaseDetail = detail != null && !isLocalDetail && detail.type != BrowseType.ARTIST
    val detailSongSorts by AppSettings.detailSongSorts.collectAsStateWithLifecycle()
    val songSort = topDetail?.browseId?.let { detailSongSorts[it] } ?: SongSort.DEFAULT
    var songSortMenuOpen by remember { mutableStateOf(false) }
    val downloadedMusicSort by AppSettings.downloadedMusicSort.collectAsStateWithLifecycle()
    val localMusicSort by AppSettings.localMusicSort.collectAsStateWithLifecycle()
    val downloadedMusicViewType by AppSettings.downloadedMusicViewType.collectAsStateWithLifecycle()
    val localMusicViewType by AppSettings.localMusicViewType.collectAsStateWithLifecycle()
    val folderSortOf: (String) -> LocalMusicSort = { id ->
        if (id == "local:downloads") downloadedMusicSort else localMusicSort
    }
    val folderViewTypeOf: (String) -> LibraryViewType = { id ->
        if (id == "local:downloads") downloadedMusicViewType else localMusicViewType
    }
    var folderMenuOpen by remember { mutableStateOf(false) }
    var detailSearching by rememberSaveable(topDetail?.browseId) { mutableStateOf(false) }
    val likeStatuses by viewModel.likeStatuses.collectAsStateWithLifecycle()
    val offlineLiked by OfflinePlaylists.liked.collectAsStateWithLifecycle()
    val offlinePlaylists by OfflinePlaylists.playlists.collectAsStateWithLifecycle()
    val offlinePlaylistGroups = remember(offlinePlaylists) { offlinePlaylists.map { it.toGroup() } }
    val likeStatusOf: (Song) -> LikeStatus = { song ->
        val uri = song.localUri
        when {
            uri != null -> if (uri in offlineLiked) LikeStatus.LIKE else LikeStatus.INDIFFERENT
            else -> likeStatuses[song.videoId] ?: LikeStatus.INDIFFERENT
        }
    }
    val toggleLikeOf: (Song) -> Unit = { song ->
        if (song.localUri != null) OfflinePlaylists.toggleLike(song) else viewModel.toggleLike(song.videoId)
    }
    val pinnedToOriginal by OriginalVersion.pinned.collectAsStateWithLifecycle()
    val qualityUpgradesInFlight by NerdStats.racingLossless.collectAsStateWithLifecycle()
    val playlists by viewModel.playlists.collectAsStateWithLifecycle()
    val playlistsLoading by viewModel.playlistsLoading.collectAsStateWithLifecycle()
    val coverVersions by PlaylistCoverStore.versions.collectAsStateWithLifecycle()
    val libraryStateWithCovers = remember(libraryState, coverVersions) {
        libraryState.withPlaylistCovers()
    }

    val savedDownloads by Downloads.saved.collectAsStateWithLifecycle()
    val localMusicFolderUri by AppSettings.localMusicFolderUri.collectAsStateWithLifecycle()
    val filterNonMusicAudio by AppSettings.filterNonMusicAudio.collectAsStateWithLifecycle()
    val webdavUrl by AppSettings.webdavUrl.collectAsStateWithLifecycle()
    val smbHost by AppSettings.smbHost.collectAsStateWithLifecycle()
    val librarySort by AppSettings.librarySort.collectAsStateWithLifecycle()
    val savedCollections by Downloads.collections.collectAsStateWithLifecycle()
    val downloadedReleases = remember(savedCollections, savedDownloads) {
        Downloads.savedReleases()
    }
    val localPlaylists by com.lilybloom.music.data.spotify.LocalPlaylistStore.playlists.collectAsStateWithLifecycle()
    val localPlaylistSubtitles = localPlaylists.map { playlist ->
        stringResource(R.string.local_playlist_subtitle, playlist.songs.size)
    }
    val localPlaylistItems = remember(localPlaylists, localPlaylistSubtitles, coverVersions) {
        localPlaylists.mapIndexed { index, playlist ->
            ShelfItem(
                title = playlist.title,
                subtitle = localPlaylistSubtitles[index],
                thumbnailUrl = playlist.songs.firstOrNull { !it.thumbnailUrl.isNullOrBlank() }?.thumbnailUrl,
                videoId = null,
                browseId = playlist.browseId,
            ).withPlaylistCover()
        }
    }
    val downloadIdFor: (String?) -> String? = { id ->
        id?.let { Downloads.recordIdOf(it) ?: it }?.takeIf { it in savedCollections }
    }
    LaunchedEffect(savedDownloads, savedCollections, topDetail?.browseId) {
        val openPage = topDetail ?: return@LaunchedEffect
        val open = openPage.browseId
        val folder = LocalGroups.folderOf(open) ?: open
        if (openPage.songs !is UiState.Loading &&
            (folder == "local:downloads" || folder == CACHE_FOLDER_BROWSE_ID || Downloads.recordIdOf(open) != null ||
                com.lilybloom.music.data.spotify.LocalPlaylistStore.getPlaylist(open) != null)
        ) {
            viewModel.reloadLocalDetail(open)
        }
    }
    LaunchedEffect(topDetail?.browseId, offlinePlaylists) {
        val openPage = topDetail ?: return@LaunchedEffect
        if (openPage.songs !is UiState.Loading && OfflinePlaylists.isOfflinePlaylist(openPage.browseId)) {
            viewModel.reloadLocalDetail(openPage.browseId)
        }
    }
    LaunchedEffect(localMusicFolderUri, filterNonMusicAudio) {
        val open = topDetail?.browseId
        if (open == "local:all" || LocalGroups.folderOf(open) == "local:all") {
            viewModel.reloadLocalDetail(open!!)
        }
    }
    LaunchedEffect(webdavUrl) {
        if (topDetail?.browseId == com.lilybloom.music.data.webdav.WebDavConfig.BROWSE_ID) {
            viewModel.reloadLocalDetail(com.lilybloom.music.data.webdav.WebDavConfig.BROWSE_ID)
        }
    }
    LaunchedEffect(smbHost) {
        if (topDetail?.browseId == com.lilybloom.music.data.smb.SmbConfig.BROWSE_ID) {
            viewModel.reloadLocalDetail(com.lilybloom.music.data.smb.SmbConfig.BROWSE_ID)
        }
    }
    val controller = rememberMediaController()
    val player = rememberPlayerState(controller)

    val studioFullScreen = route is AppRoute.Poster || route is AppRoute.LyricVideo
    val roomFullScreen = route == AppRoute.ListenTogether && partyState.inParty
    var pausedByStudio by remember { mutableStateOf<String?>(null) }
    LaunchedEffect(studioFullScreen, controller) {
        val c = controller ?: return@LaunchedEffect
        if (studioFullScreen) {
            if (!partyState.controlsLocked && c.playWhenReady) {
                pausedByStudio = c.currentMediaItem?.mediaId
                c.pause()
            }
        } else if (pausedByStudio != null) {
            val stopped = pausedByStudio
            pausedByStudio = null
            if (c.currentMediaItem?.mediaId == stopped) c.play()
        }
    }
    val queueUndo by QueueScreenUndo.notice.collectAsStateWithLifecycle()
    DisposableEffect(controller) {
        MusicVideoEngine.attach(controller)
        onDispose { MusicVideoEngine.attach(null) }
    }
    val awaitingPartyStart by ListenTogether.awaitingStart.collectAsStateWithLifecycle()
    val playPauseBusy = player.isLoading || awaitingPartyStart
    val controlsLocked = partyState.controlsLocked
    var queueNotice by remember { mutableStateOf<QueueActionNotice?>(null) }
    var queueNoticeId by remember { mutableIntStateOf(0) }
    var queueUndoNotice by remember { mutableStateOf<QueueActionNotice?>(null) }
    LaunchedEffect(queueUndo) {
        queueUndoNotice = queueUndo?.let { notice ->
            queueNoticeId += 1
            QueueActionNotice(queueNoticeId, notice.message)
        }
    }
    val showQueueNotice: (String) -> Unit = { message ->
        queueNoticeId += 1
        queueNotice = QueueActionNotice(queueNoticeId, message)
    }
    LaunchedEffect(queueNotice?.id) {
        val shown = queueNotice ?: return@LaunchedEffect
        delay(3_000)
        if (queueNotice?.id == shown.id) queueNotice = null
    }
    val hostOnlyMessage = stringResource(R.string.listen_together_host_only_notice)
    val showHostOnlyNotice: () -> Unit = { showQueueNotice(hostOnlyMessage) }

    /** Whether the host has taken the music, and say so if they have. */
    val refusedByHost: () -> Boolean = {
        val locked = ListenTogether.state.value.controlsLocked
        if (locked) showHostOnlyNotice()
        locked
    }

    /** The one play/pause every surface presses. */
    val togglePlayPause: () -> Unit = {
        controller?.let { c ->
            val party = ListenTogether.state.value
            if (party.controlsLocked && !party.playback.isPlaying && !c.isPlaying) {
                showHostOnlyNotice()
            } else if (c.isPlaying) {
                c.pause()
            } else {
                c.play()
            }
        }
    }
    val shuffleEnabled by QueueShuffle.enabled.collectAsStateWithLifecycle()
    val versionContext = LocalContext.current
    val missingVersions = remember { mutableStateListOf<String>() }
    var convertedFromVideo by remember { mutableStateOf<Song?>(null) }
    var convertedAudioId by remember { mutableStateOf<String?>(null) }
    var switchingAudioVersion by remember { mutableStateOf(false) }
    var keepVideoId by remember { mutableStateOf<String?>(null) }
    var convertedFromAudio by remember { mutableStateOf<Song?>(null) }
    var convertedVideoId by remember { mutableStateOf<String?>(null) }
    var optimisticVersionSong by remember { mutableStateOf<Song?>(null) }
    var pendingVersionSourceId by remember { mutableStateOf<String?>(null) }
    var pendingVersionTargetId by remember { mutableStateOf<String?>(null) }
    var pendingVersionIsVideo by remember { mutableStateOf<Boolean?>(null) }
    var versionChecking by remember { mutableStateOf(false) }
    // Which surface asked for the switch; only it shows the optimistic row.
    var versionOrigin by remember { mutableStateOf<PlayerSurface?>(null) }
    // Surface-local UI state, retained while the other surface is up.
    val portraitLyricsState = remember { LyricsTranslationStateHolder() }
    val glassStageUiState = remember { GlassStageUiState() }

    val restoredPair by viewModel.versionPair.collectAsStateWithLifecycle()
    LaunchedEffect(
        restoredPair?.generation, player.song?.videoId, player.song?.queueEntryId,
    ) {
        val pair = restoredPair ?: return@LaunchedEffect
        val current = player.song ?: return@LaunchedEffect
        val currentId = current.videoId
        if (!pair.involves(currentId)) return@LaunchedEffect
        // The pair belongs to one queue entry; a duplicate row elsewhere
        // never inherits its artwork, labels, or return path.
        if (pair.original.queueEntryId == null ||
            pair.original.queueEntryId != current.queueEntryId
        ) {
            return@LaunchedEffect
        }
        if (currentId == pair.counterpartId && pair.original.isVideoOrigin) {
            convertedFromVideo = pair.original; convertedAudioId = currentId
        } else if (currentId == pair.counterpartId) {
            convertedFromAudio = pair.original; convertedVideoId = currentId
        }
    }
    val syncedLyricsEnabled by AppSettings.syncedLyrics.collectAsStateWithLifecycle()
    val lyricsSources by AppSettings.lyricsSources.collectAsStateWithLifecycle()
    val lyricsSourceOrder by AppSettings.lyricsSourceOrder.collectAsStateWithLifecycle()
    val prioritizeSyllableSync by AppSettings.prioritizeSyllableSync.collectAsStateWithLifecycle()
    var lyricsOwnerId by remember { mutableStateOf<String?>(null) }
    // Audio/Video pair identity, kept both ways so returning never refetches.
    val pairState by viewModel.versionPair.collectAsStateWithLifecycle()
    val lyricsPair = pairState?.let { it.original to it.counterpartId }
    // One gated snapshot for both surfaces; stale documents never draw.
    val lyricsSnapshot = lyricsSnapshotRaw.forPlaying(
        playingId = player.song?.videoId,
        playingEntryId = player.song?.queueEntryId,
        pairOriginalId = pairState?.original?.videoId,
        pairCounterpartId = pairState?.counterpartId,
        pairEntryId = pairState?.original?.queueEntryId,
    )
    val lyrics = lyricsSnapshot.lines
    val lyricsSource = lyricsSnapshot.source
    val lyricsChecked = lyricsSnapshot.checked
    val lyricsProviderStates = lyricsSnapshot.providerStates
    // Document identity, shared by both surfaces' sub-lyrics state.
    val lyricsIdentity = remember(lyrics) {
        lyrics?.takeIf { it.isNotEmpty() }
            ?.let { LyricsTranslation.subLyricsIdentity("", it) }
    }
    var lyricsSettingsKey by remember { mutableStateOf<String?>(null) }
    LaunchedEffect(
        player.song?.videoId, player.durationMs, syncedLyricsEnabled, lyricsSources,
        lyricsSourceOrder, prioritizeSyllableSync,
    ) {
        val song = player.song ?: return@LaunchedEffect
        val owner = lyricsOwnerId
        val settingsKey = "$syncedLyricsEnabled|$lyricsSources|" +
            "$lyricsSourceOrder|$prioritizeSyllableSync"
        // Same owner with lyrics in hand: duration ticks never refetch.
        if (owner == song.videoId && lyrics != null &&
            lyricsSettingsKey == settingsKey
        ) {
            return@LaunchedEffect
        }
        // Audio/Video pair: keep the same lyrics when timers align. The
        // pair is isolated to its queue entry, duplicates never share it.
        val pair = lyricsPair
        val pairSource = when {
            owner == null || owner == song.videoId -> null
            pair != null && pair.first.queueEntryId != null &&
                pair.first.queueEntryId == song.queueEntryId &&
                pair.first.videoId == owner && pair.second == song.videoId ->
                pair.first
            pair != null && pair.first.queueEntryId != null &&
                pair.first.queueEntryId == song.queueEntryId &&
                pair.second == owner && pair.first.videoId == song.videoId ->
                pair.first
            convertedFromAudio?.videoId == owner && convertedVideoId == song.videoId &&
                convertedFromAudio?.queueEntryId != null &&
                convertedFromAudio?.queueEntryId == song.queueEntryId ->
                convertedFromAudio
            convertedFromVideo?.videoId == owner && convertedAudioId == song.videoId &&
                convertedFromVideo?.queueEntryId != null &&
                convertedFromVideo?.queueEntryId == song.queueEntryId ->
                convertedFromVideo
            else -> null
        }
        if (pairSource != null && (lyrics != null || !lyricsChecked) &&
            lyricsSettingsKey == settingsKey
        ) {
            // One logical track: mode never refetches or resets lyrics,
            // including while the source cut's fetch is still in flight.
            lyricsOwnerId = song.videoId
            return@LaunchedEffect
        }
        // Claim ownership only once the load is accepted; a durationless
        // ask leaves the old owner in place so stale lines are never
        // mistaken for this track's, and the duration tick retries.
        val accepted = viewModel.loadLyrics(
            song.videoId,
            song.title,
            song.artist,
            player.durationMs.takeIf { ms -> ms > 0L } ?: song.durationMillis(),
            song.albumName,
            song.localUri,
            song.queueEntryId,
        )
        if (accepted) {
            lyricsOwnerId = song.videoId
            lyricsSettingsKey = settingsKey
        }
    }

    val (
        homeListState,
        exploreListState,
        moodGenreListState,
        libraryListState,
        historyListState,
        libraryShowAllGridState,
        moodsGridState,
        searchListState,
        mixesListState,
        currentListState,
        homePull,
        explorePull,
        libraryPull,
        mixesPull,
        refreshing,
        currentFeed,
        currentPull,
        scrolled,
        replayEntryId,
        replayListState,
        replayScrolled,
        detailListStates,
        detailListState,
        localFolderStates,
        pageStates,
        pageKeysSeen,
        detailScrolled,
        homeLabel,
        playLabel,
        exploreLabel,
        libraryLabel,
        radioLabel,
        searchLabel,
        historyLabel,
        replayLabel,
        queueLabel,
        sharedLinkLabel,
        openedFileLabel,
        tabs,
        scope,
    ) = rememberShellState(
        viewModel = viewModel,
        navigator = navigator,
        selectedTab = selectedTab,
        selectedMoodGenre = selectedMoodGenre,
        route = route,
        detail = detail,
        topDetail = topDetail,
        detailStack = detailStack,
        signedIn = signedIn,
        account = account,
        replayLandingPage = replayLandingPage,
    )

    fun uploadToWebDav(songs: List<Song>) {
        scope.launch {
            val summary = com.lilybloom.music.data.webdav.WebDavUploads.upload(context, songs)
            if (summary.total > 0) {
                showQueueNotice(
                    context.getString(
                        R.string.webdav_upload_summary,
                        summary.uploaded,
                        summary.skipped,
                        summary.failed,
                    ),
                )
            }
            if (summary.uploaded > 0 &&
                topDetail?.browseId == com.lilybloom.music.data.webdav.WebDavConfig.BROWSE_ID
            ) {
                viewModel.reloadLocalDetail(com.lilybloom.music.data.webdav.WebDavConfig.BROWSE_ID)
            }
        }
    }

    fun clearPendingVersion() {
        pendingVersionSourceId = null
        pendingVersionTargetId = null
        pendingVersionIsVideo = null
        versionChecking = false
        versionOrigin = null
    }

    fun versionAlignmentPending(fromId: String, targetId: String): Boolean =
        AppSettings.smartVersionAlignment.value &&
            VersionAudioAligner.getCachedOffsetMs(fromId, targetId) == null &&
            YtMusicRepository.versionTimeMap(fromId, targetId) == null

    /** Resolve and apply the catalogue release without replacing the video row up front. */
    suspend fun switchToMusicOnly(song: Song, pauseWhileResolving: Boolean, origin: PlayerSurface) {
        val c = controller ?: return
        val index = c.currentMediaItemIndex
        if (index !in 0 until c.mediaItemCount ||
            c.currentMediaItem?.mediaId != song.videoId ||
            switchingAudioVersion
        ) return

        val resumeAfterResolution = pauseWhileResolving && c.playWhenReady
        switchingAudioVersion = true
        versionOrigin = origin
        val cachedAudio = YtMusicRepository.cachedAudioVersion(song.videoId)
            ?.takeIf { it.videoId != song.videoId }
        pendingVersionSourceId = song.videoId
        pendingVersionTargetId = cachedAudio?.videoId
        pendingVersionIsVideo = false
        versionChecking = cachedAudio == null
        keepVideoId = null
        val holdUntilAligned = AppSettings.smartVersionAlignment.value
        if (holdUntilAligned) AppSettings.versionAlignmentInProgress.value = true
        if (pauseWhileResolving) c.pause()
        try {
            TrackLog.d("Player", "audio switch requested for '${song.title}'", song.videoId)
            val audio = runCatching { YtMusicRepository.resolveAudio(song) }.getOrNull()
            val stillCurrent = c.currentMediaItemIndex == index &&
                c.currentMediaItem?.mediaId == song.videoId

            if (audio == null || audio.videoId == song.videoId) {
                TrackLog.w("Player", "audio switch found no distinct official song", song.videoId)
                if (song.videoId !in missingVersions) missingVersions += song.videoId
                clearPendingVersion()
                if (stillCurrent) showQueueNotice(versionContext.getString(R.string.no_audio_version))
                if (stillCurrent && resumeAfterResolution) c.play()
                return
            }
            if (!stillCurrent) {
                TrackLog.d("Player", "audio switch discarded; listener changed track", song.videoId)
                clearPendingVersion()
                return
            }

            convertedFromVideo = song
            convertedAudioId = audio.videoId
            viewModel.rememberVersionPair(song, audio.videoId)
            TrackLog.d("Player", "audio switch applying '${audio.title}' (${audio.videoId})", song.videoId)
            val target = audio.copy(
                // Only the artwork mode changes; cover and labels stay.
                title = song.title,
                artist = song.artist,
                thumbnailUrl = song.thumbnailUrl,
                isVideoOrigin = true,
                queueTier = song.queueTier,
                queueEntryId = song.queueEntryId,
                setVideoId = song.setVideoId,
                feedbackToken = song.feedbackToken,
                radioName = song.radioName,
                playbackSource = song.playbackSource,
                playbackSourceType = song.playbackSourceType,
                playbackSourceId = song.playbackSourceId,
            )
            if (!holdUntilAligned ||
                VersionAudioAligner.getCachedOffsetMs(song.videoId, target.videoId) != null ||
                YtMusicRepository.versionTimeMap(song.videoId, target.videoId) != null
            ) {
                optimisticVersionSong = target
            }
            if (holdUntilAligned) AppSettings.versionAlignmentInProgress.value = false
            pendingVersionTargetId = target.videoId
            versionChecking = false
            c.swapToVersion(target)
        } finally {
            if (holdUntilAligned) AppSettings.versionAlignmentInProgress.value = false
            switchingAudioVersion = false
            versionChecking = false
        }
    }

    /** Resolve and apply the video version without replacing the audio row up front. */
    suspend fun switchToVideo(song: Song, pauseWhileResolving: Boolean, origin: PlayerSurface) {
        val c = controller ?: return
        val index = c.currentMediaItemIndex
        if (index !in 0 until c.mediaItemCount ||
            c.currentMediaItem?.mediaId != song.videoId ||
            switchingAudioVersion
        ) return

        if (YtMusicRepository.isVideoVersionMissing(song.videoId)) {
            if (song.videoId !in missingVersions) missingVersions += song.videoId
            showQueueNotice(versionContext.getString(R.string.no_video_version))
            return
        }
        val resumeAfterResolution = pauseWhileResolving && c.playWhenReady
        switchingAudioVersion = true
        versionOrigin = origin
        val cachedVideo = YtMusicRepository.cachedVideoVersion(song.videoId)
            ?.takeIf { it.videoId != song.videoId }
        pendingVersionSourceId = song.videoId
        pendingVersionTargetId = cachedVideo?.videoId
        pendingVersionIsVideo = true
        versionChecking = cachedVideo == null
        val holdUntilAligned = AppSettings.smartVersionAlignment.value
        if (holdUntilAligned) AppSettings.versionAlignmentInProgress.value = true
        if (pauseWhileResolving) c.pause()
        try {
            TrackLog.d("Player", "video switch requested for '${song.title}'", song.videoId)
            val video = runCatching { YtMusicRepository.resolveVideo(song) }.getOrNull()
            val stillCurrent = c.currentMediaItemIndex == index &&
                c.currentMediaItem?.mediaId == song.videoId

            if (video == null || video.videoId == song.videoId) {
                TrackLog.w("Player", "video switch found no distinct video", song.videoId)
                if (song.videoId !in missingVersions) missingVersions += song.videoId
                clearPendingVersion()
                if (stillCurrent) showQueueNotice(versionContext.getString(R.string.no_video_version))
                if (stillCurrent && resumeAfterResolution) c.play()
                return
            }
            if (!stillCurrent) {
                TrackLog.d("Player", "video switch discarded; listener changed track", song.videoId)
                clearPendingVersion()
                return
            }

            convertedFromAudio = song
            convertedVideoId = video.videoId
            viewModel.rememberVersionPair(song, video.videoId)
            TrackLog.d("Player", "video switch applying '${video.title}' (${video.videoId})", song.videoId)
            val target = video.copy(
                title = song.title,
                artist = song.artist,
                thumbnailUrl = song.thumbnailUrl,
                queueTier = song.queueTier,
                queueEntryId = song.queueEntryId,
                setVideoId = song.setVideoId,
                feedbackToken = song.feedbackToken,
                radioName = song.radioName,
                playbackSource = song.playbackSource,
                playbackSourceType = song.playbackSourceType,
                playbackSourceId = song.playbackSourceId,
            )
            if (!holdUntilAligned ||
                VersionAudioAligner.getCachedOffsetMs(song.videoId, target.videoId) != null ||
                YtMusicRepository.versionTimeMap(song.videoId, target.videoId) != null
            ) {
                optimisticVersionSong = target
            }
            if (holdUntilAligned) AppSettings.versionAlignmentInProgress.value = false
            pendingVersionTargetId = target.videoId
            versionChecking = false
            c.swapToVersion(target)
        } finally {
            if (holdUntilAligned) AppSettings.versionAlignmentInProgress.value = false
            switchingAudioVersion = false
            versionChecking = false
        }
    }

    /** Glass Stage uses the same original-row and cache paths as the song menu. */
    fun selectGlassVersion(displayed: Song, toVideo: Boolean) {
        val current = player.song ?: displayed
        when (
            versionTapAction(
                toVideo = toVideo,
                shownIsVideo = displayed.isVideo,
                playingIsVideo = current.isVideo,
                switching = switchingAudioVersion,
                checking = versionChecking,
                pendingTargetId = pendingVersionTargetId,
                playingId = current.videoId,
            )
        ) {
            VersionTapAction.Blocked, VersionTapAction.AlreadyThere -> return
            VersionTapAction.ClearLandedAndProceed -> clearPendingVersion()
            VersionTapAction.Proceed -> Unit
        }
        if (current.isVideo == toVideo) {
            // Playing row already is the asked version; only the shown
            // label was stale, so drop it instead of swapping again.
            if (versionOrigin == PlayerSurface.GlassStage) optimisticVersionSong = null
            return
        }
        if (partyState.inParty) {
            showQueueNotice(versionContext.getString(R.string.version_switch_in_party))
            return
        }
        val c = controller ?: return
        fun returnToOriginal(original: Song) {
            versionOrigin = PlayerSurface.GlassStage
            pendingVersionSourceId = current.videoId
            pendingVersionTargetId = original.videoId
            pendingVersionIsVideo = original.isVideo
            versionChecking = false
            if (!versionAlignmentPending(current.videoId, original.videoId)) {
                optimisticVersionSong = original
            }
            c.swapToVersion(original)
        }
        when {
            !toVideo && convertedFromVideo != null &&
                (convertedAudioId == displayed.videoId || convertedAudioId == current.videoId) -> {
                val original = convertedFromVideo!!
                keepVideoId = original.videoId
                // Pair stays until the swap lands or is refused.
                returnToOriginal(original)
            }
            toVideo && convertedFromAudio != null &&
                (convertedVideoId == displayed.videoId || convertedVideoId == current.videoId) -> {
                val original = convertedFromAudio!!
                returnToOriginal(original)
            }
            toVideo -> scope.launch {
                switchToVideo(current, pauseWhileResolving = false, PlayerSurface.GlassStage)
            }
            else -> scope.launch {
                switchToMusicOnly(current, pauseWhileResolving = false, PlayerSurface.GlassStage)
            }
        }
    }

    fun playFrom(
        allSongs: List<Song>,
        allIndex: Int,
        source: QueueSource,
        boundedContext: Boolean = false,
        continuationToken: String? = null,
    ) {
        if (allSongs.getOrNull(allIndex)?.isUnresolvedSpotify == true) return
        val songs = allSongs.filterNot { it.isUnresolvedSpotify }
        val index = songs.indexOf(allSongs.getOrNull(allIndex)).coerceAtLeast(0)
        playRequestGeneration++
        activeRadioSeed = null
        scope.launch {
            if (refusedByHost()) return@launch
            val c = controller ?: return@launch
            val currentTimeline = player.queue.takeIf { it.size == c.mediaItemCount }
                ?: (0 until c.mediaItemCount).map { c.getMediaItemAt(it).toSong() }
            val currentIndex = c.currentMediaItemIndex

            if (ListenTogether.state.value.inParty) {
                val selectedSong = songs.getOrNull(index) ?: return@launch
                val party = ListenTogether.state.value
                val partyQueue = party.queue.items
                val partyIndex = partyQueueIndexOf(party.queue, party.playback, party.playback.track?.videoId)
                val upcomingPartyTracks = if (partyIndex >= 0) {
                    partyQueue.drop(partyIndex + 1)
                } else {
                    emptyList()
                }
                val timeline = QueueCoordinator.buildPartyPlaybackQueue(
                    tappedSong = selectedSong,
                    source = source,
                    upcomingPartyTracks = upcomingPartyTracks,
                )
                c.playSongs(timeline, 0)
            } else {
                val bounded = boundedContext || songs.size > BoundedQueuePlanner.MAX_PHYSICAL_CONTEXT
                if (bounded && !CastController.state.value.casting) {
                    c.playBoundedContext(songs, index, source, continuationToken)
                } else {
                    val result = QueueCoordinator.buildContextQueue(
                        currentTimeline = currentTimeline,
                        currentIndex = currentIndex,
                        newContextSongs = songs,
                        selectedIndex = index,
                        contextSource = source,
                    )
                    c.playSongs(result.timeline, result.startIndex)
                }
            }
        }
    }
    val play: (List<Song>, Int) -> Unit = { songs, index ->
        val first = songs.getOrNull(index)
        val source = QueueSource(
            title = first?.playbackSource ?: first?.albumName ?: queueLabel,
            type = first?.playbackSourceType ?: PlaybackSourceType.QUEUE,
            id = first?.playbackSourceId,
        )
        playFrom(songs, index, source)
    }
    LaunchedEffect(Unit) {
        AppSettings.versionSwapRejected.collect { rejectedId ->
            if (rejectedId != null && rejectedId == pendingVersionTargetId) {
                // Service refused the swap: roll optimistic state back now.
                clearPendingVersion()
                optimisticVersionSong = null
                // A refused return keeps the pair; a refused first swap drops it.
                if (pairState?.original?.videoId != rejectedId) {
                    viewModel.clearVersionPair(rejectedId)
                }
                AppSettings.versionSwapRejected.value = null
            }
        }
    }
    LaunchedEffect(pendingVersionTargetId) {
        val targetId = pendingVersionTargetId ?: return@LaunchedEffect
        delay(90_000L)
        if (pendingVersionTargetId == targetId && player.song?.videoId != targetId) {
            clearPendingVersion()
        }
    }
    LaunchedEffect(player.song?.videoId, player.song?.queueEntryId) {
        val actualId = player.song?.videoId
        val actualEntryId = player.song?.queueEntryId
        if (pendingVersionTargetId != null &&
            (actualId == pendingVersionTargetId ||
                (actualId != pendingVersionSourceId && actualId != pendingVersionTargetId))
        ) {
            clearPendingVersion()
        }
        if (optimisticVersionSong?.videoId == player.song?.videoId ||
            (optimisticVersionSong != null && player.song?.videoId != convertedAudioId && player.song?.videoId != convertedVideoId && player.song?.videoId != keepVideoId)
        ) {
            optimisticVersionSong = null
        }
        if (activeRadioSeed?.first != player.song?.videoId) activeRadioSeed = null
        if (keepVideoId != player.song?.videoId) keepVideoId = null
        // A duplicate row with the same videoId is a different logical
        // track: the pair state of the old entry never carries over.
        if (player.song?.videoId != convertedAudioId ||
            (convertedFromVideo?.queueEntryId != null && actualEntryId != null &&
                convertedFromVideo?.queueEntryId != actualEntryId)
        ) {
            convertedFromVideo = null
            convertedAudioId = null
            switchingAudioVersion = false
        }
        if (player.song?.videoId != convertedVideoId ||
            (convertedFromAudio?.queueEntryId != null && actualEntryId != null &&
                convertedFromAudio?.queueEntryId != actualEntryId)
        ) {
            convertedFromAudio = null
            convertedVideoId = null
            switchingAudioVersion = false
        }
    }

    /** A song picked on its own — off a home card or a search hit. */
    val playRadio: (Song, QueueSource) -> Unit = { song, source ->
        playRequestGeneration++
        activeRadioSeed = null
        scope.launch {
            if (refusedByHost()) return@launch
            val c = controller ?: return@launch
            val currentTimeline = player.queue.takeIf { it.size == c.mediaItemCount }
                ?: (0 until c.mediaItemCount).map { c.getMediaItemAt(it).toSong() }
            val currentIndex = c.currentMediaItemIndex
            val oneOffQueue = QueueCoordinator.buildOneOffQueue(
                currentTimeline = currentTimeline,
                currentIndex = currentIndex,
                tappedSong = song,
                source = source,
            )
            c.playSongs(oneOffQueue, 0)
        }
    }

    /** Starts the explicit station offered by every song overflow menu. */
    val startRadio: (Song) -> Unit = { song ->
        val originalController = controller
        if (originalController != null && !refusedByHost()) {
            val request = ++playRequestGeneration
            val originalManualQueue = (0 until originalController.mediaItemCount)
                .map { originalController.getMediaItemAt(it) }
                .filterNot { it.fromAutoplay }
                .map { it.mediaId }
            scope.launch {
                val seed = song.copy(
                    radioName = song.title,
                    playbackSource = song.title,
                    playbackSourceType = PlaybackSourceType.SHARED_LINK,
                    playbackSourceId = song.videoId,
                )
                val related = loadAutoplayTracks(
                    existing = listOf(seed),
                    seedSong = seed,
                    limit = INITIAL_RADIO_TRACKS,
                ).getOrElse {
                    if (request == playRequestGeneration) {
                        Toast.makeText(context, R.string.couldnt_load_tracks, Toast.LENGTH_SHORT).show()
                    }
                    return@launch
                }
                if (related.isEmpty()) {
                    if (request == playRequestGeneration) {
                        Toast.makeText(context, R.string.couldnt_load_tracks, Toast.LENGTH_SHORT).show()
                    }
                    return@launch
                }
                val activeController = controller
                val activeManualQueue = (0 until activeController.mediaItemCount)
                    .map { activeController.getMediaItemAt(it) }
                    .filterNot { it.fromAutoplay }
                    .map { it.mediaId }
                if (request != playRequestGeneration || activeManualQueue != originalManualQueue) {
                    return@launch
                }
                activeController.beginRadioQueue()
                val currentIndex = activeController.currentMediaItemIndex
                val currentItem = activeController.currentMediaItem
                if (currentIndex >= 0 && currentItem?.mediaId == song.videoId) {
                    activeController.addMediaItems(currentIndex + 1, related.map { it.toMediaItem() })
                    val oldTail = currentIndex + 1 + related.size
                    if (oldTail < activeController.mediaItemCount) {
                        activeController.removeMediaItems(oldTail, activeController.mediaItemCount)
                    }
                    if (currentIndex > 0) activeController.removeMediaItems(0, currentIndex)
                    activeRadioSeed = song.videoId to song.title
                } else {
                    activeRadioSeed = null
                    activeController.playSongs(listOf(seed) + related, 0)
                }
                activeController.commitRadioQueue()
                Toast.makeText(
                    context,
                    context.getString(R.string.radio_started, song.title),
                    Toast.LENGTH_SHORT,
                ).show()
            }
        }
    }
    /** A Top Picks card: opens the release, or starts the station behind it. */
    val openTopPick: (TopPick, String) -> Unit = { pick, label ->
        val browseId = pick.browseId
        if (pick.kind == TopPickKind.LATEST_RELEASE && browseId != null) {
            viewModel.openDetail(
                browseId = browseId,
                title = pick.title,
                subtitle = pick.artistName.orEmpty(),
                thumbnailUrl = pick.images.firstOrNull(),
            )
        } else if (controller != null && !refusedByHost()) {
            val request = ++playRequestGeneration
            scope.launch {
                val songs = TopPicks.queue(pick).getOrNull().orEmpty()
                if (request != playRequestGeneration) return@launch
                val activeController = controller ?: return@launch
                if (songs.isEmpty()) {
                    Toast.makeText(context, R.string.couldnt_load_tracks, Toast.LENGTH_SHORT).show()
                    return@launch
                }
                val sourceId = pick.watch?.playlistId ?: pick.mood?.name
                val station = songs.map {
                    it.copy(
                        radioName = label,
                        playbackSource = label,
                        playbackSourceType = PlaybackSourceType.HOME,
                        playbackSourceId = sourceId,
                    )
                }
                activeRadioSeed = null
                activeController.beginRadioQueue()
                activeController.playSongs(station, 0)
                activeController.commitRadioQueue()
            }
        }
    }
    /** A Find Your Mood tile, on Home or on its Show all grid: that mood's station. */
    val playMood: (TopPickMood, String) -> Unit = { mood, title ->
        val hints = topPicks?.firstOrNull { it.kind == TopPickKind.MOOD }?.hints
        openTopPick(
            if (hints != null) TopPicks.moodStation(mood, hints) else TopPicks.moodStation(mood),
            title,
        )
    }
    val addToQueue: (Song) -> Unit = { song ->
        scope.launch {
            if (refusedByHost()) return@launch
            controller?.let {
                if (ListenTogether.state.value.inParty) {
                    val upcoming = (it.mediaItemCount - (it.currentMediaItemIndex + 1)).coerceAtLeast(0)
                    if (upcoming >= 25) {
                        showQueueNotice(context.getString(R.string.party_queue_full, 25))
                        return@launch
                    }
                }
                val current = it.currentMediaItem?.toSong()
                val timeline = player.queue.takeIf { q -> q.size == it.mediaItemCount }
                    ?: (0 until it.mediaItemCount).map { idx -> it.getMediaItemAt(idx).toSong() }
                val at = QueueCoordinator.findUserQueueInsertionIndex(
                    timeline = timeline,
                    currentIndex = it.currentMediaItemIndex,
                    isNext = false,
                )
                val queued = song.copy(
                    radioName = current?.radioName,
                    playbackSource = current?.playbackSource ?: queueLabel,
                    playbackSourceType = current?.playbackSourceType ?: PlaybackSourceType.QUEUE,
                    playbackSourceId = current?.playbackSourceId,
                ).asQueueEntry(QueueTier.USER_QUEUE)
                it.addMediaItem(at, queued.toMediaItem())
                showQueueNotice(context.getString(R.string.song_added_to_queue))
            }
        }
    }
    val playNext: (Song) -> Unit = { song ->
        scope.launch {
            if (refusedByHost()) return@launch
            controller?.let {
                if (ListenTogether.state.value.inParty) {
                    val upcoming = (it.mediaItemCount - (it.currentMediaItemIndex + 1)).coerceAtLeast(0)
                    if (upcoming >= 25) {
                        showQueueNotice(context.getString(R.string.party_queue_full, 25))
                        return@launch
                    }
                }
                val current = it.currentMediaItem?.toSong()
                val timeline = player.queue.takeIf { q -> q.size == it.mediaItemCount }
                    ?: (0 until it.mediaItemCount).map { idx -> it.getMediaItemAt(idx).toSong() }
                val at = QueueCoordinator.findUserQueueInsertionIndex(
                    timeline = timeline,
                    currentIndex = it.currentMediaItemIndex,
                    isNext = true,
                )
                val queued = song.copy(
                    radioName = current?.radioName,
                    playbackSource = current?.playbackSource ?: queueLabel,
                    playbackSourceType = current?.playbackSourceType ?: PlaybackSourceType.QUEUE,
                    playbackSourceId = current?.playbackSourceId,
                ).asQueueEntry(QueueTier.USER_QUEUE)
                it.addMediaItem(at, queued.toMediaItem())
                showQueueNotice(context.getString(R.string.song_will_play_next))
            }
        }
    }
    val onSongSwipe: (Song) -> Unit = { song ->
        if (AppSettings.swipeToPlayNext.value) playNext(song) else addToQueue(song)
    }

    /** Opens an artist or release page given its browse id — or, failing that, its name. */
    fun openByName(
        browseId: String?,
        name: String,
        subtitle: String?,
        type: BrowseType,
        artwork: String? = null,
    ) {
        if (browseId != null) {
            val credit = subtitle ?: context.getString(
                if (type == BrowseType.ARTIST) R.string.artist else R.string.album,
            )
            viewModel.openDetail(browseId, name, credit, artwork, type)
            return
        }
        scope.launch {
            val filter = if (type == BrowseType.ARTIST) {
                SearchFilter.ARTISTS
            } else {
                SearchFilter.ALBUMS
            }
            val query = listOfNotNull(name, subtitle).joinToString(" ")
            val hit = YtMusicRepository.search(query, filter).getOrNull()
                ?.filterIsInstance<SearchResult.Browse>()
                ?.firstOrNull()
                ?.item
            if (hit == null) {
                Toast.makeText(
                    context,
                    context.getString(R.string.couldnt_find, name),
                    Toast.LENGTH_SHORT,
                ).show()
            } else {
                viewModel.openDetail(
                    hit.browseId,
                    hit.title,
                    hit.subtitle,
                    hit.thumbnailUrl ?: artwork,
                    hit.type,
                )
            }
        }
    }

    /** A whole album, playlist or library list onto the queue in one go. */
    val queueSongs: (List<Song>, Boolean) -> Unit = { songs, next ->
        if (songs.isNotEmpty()) {
            scope.launch {
                if (refusedByHost()) return@launch
                val c = controller
                if (c == null || c.mediaItemCount == 0) {
                    play(songs, 0)
                } else {
                    val toAdd = if (ListenTogether.state.value.inParty) {
                        val upcoming = (c.mediaItemCount - (c.currentMediaItemIndex + 1)).coerceAtLeast(0)
                        val slotsLeft = (25 - upcoming).coerceAtLeast(0)
                        if (slotsLeft <= 0) {
                            showQueueNotice(context.getString(R.string.party_queue_full, 25))
                            return@launch
                        }
                        songs.take(slotsLeft)
                    } else {
                        songs
                    }
                    val timeline = player.queue.takeIf { q -> q.size == c.mediaItemCount }
                        ?: (0 until c.mediaItemCount).map { idx -> c.getMediaItemAt(idx).toSong() }
                    val at = QueueCoordinator.findUserQueueInsertionIndex(
                        timeline = timeline,
                        currentIndex = c.currentMediaItemIndex,
                        isNext = next,
                    )
                    val current = c.currentMediaItem?.toSong()
                    c.addMediaItems(
                        at,
                        toAdd.map {
                            it.copy(
                                radioName = current?.radioName,
                                playbackSource = current?.playbackSource ?: queueLabel,
                                playbackSourceType = current?.playbackSourceType
                                    ?: PlaybackSourceType.QUEUE,
                                playbackSourceId = current?.playbackSourceId,
                            ).asQueueEntry(QueueTier.USER_QUEUE).toMediaItem()
                        },
                    )
                    val message = context.resources.getQuantityString(
                        if (next) R.plurals.songs_will_play_next else R.plurals.songs_added_to_queue,
                        toAdd.size,
                        toAdd.size,
                    )
                    showQueueNotice(message)
                }
            }
        }
    }
    val addSongsToQueue: (List<Song>) -> Unit = { songs -> queueSongs(songs, false) }
    val playSongsNext: (List<Song>) -> Unit = { songs -> queueSongs(songs, true) }

    // ---- Links from outside the app ----
    ExternalLinksHost(
        controller = controller,
        viewModel = viewModel,
        navigator = navigator,
        dismissPlayer = dismissPlayer,
        playRadio = playRadio,
        playFrom = { songs, index, source -> playFrom(songs, index, source) },
        sharedLinkLabel = sharedLinkLabel,
        searchLabel = searchLabel,
        openedFileLabel = openedFileLabel,
        onOpenSearchTab = { selectedTab = TAB_SEARCH },
        onShowNowPlaying = { showNowPlaying = true },
    )

    // ---- Album / playlist menu ----

    /** Holding an album or playlist card, wherever one is drawn. */
    val onBrowseLongPress: (ShelfItem) -> Unit = { item ->
        val id = item.browseId
        val type = id?.let { viewModel.browseTypeOf(it) }
        if (id != null && type != BrowseType.ARTIST) {
            openBrowseMenu(
                BrowseTarget(
                    browseId = id,
                    title = item.title,
                    subtitle = item.subtitle,
                    thumbnailUrl = item.thumbnailUrl,
                    type = type ?: BrowseType.OTHER,
                    downloadId = downloadIdFor(id),
                ),
            )
        }
    }

    /** The track a song card stands for, or null if the card is a collection. */
    val shelfSong: (ShelfItem) -> Song? = { item ->
        item.videoId?.let { videoId ->
            Song(
                videoId = videoId,
                title = item.title,
                artist = InnertubeParser.artistFromSubtitle(item.subtitle),
                thumbnailUrl = item.thumbnailUrl,
                isVideo = item.isVideo,
            )
        }
    }

    /** Holding a card on a feed whose shelves mix tracks with collections. */
    val onShelfLongPress: (ShelfItem) -> Unit = { item ->
        val song = shelfSong(item)
        if (song != null) openSongMenu(song) else onBrowseLongPress(item)
    }

    /** Hands [action] the target's whole track list. */
    val withBrowseSongs: (BrowseTarget, (List<Song>) -> Unit) -> Unit = { target, action ->
        val stamp: (List<Song>) -> Unit = { songs ->
            action(
                songs.map { song ->
                    song.copy(
                        albumName = if (target.type == BrowseType.ALBUM) {
                            song.albumName ?: target.title
                        } else {
                            song.albumName
                        },
                        playbackSource = target.title,
                        playbackSourceType = PlaybackSourceType.BROWSE,
                        playbackSourceId = target.browseId,
                    )
                },
            )
        }
        when {
            target.songs.isNotEmpty() -> stamp(target.songs)
            target.browseId == null ->
                Toast.makeText(context, context.getString(R.string.no_tracks_here), Toast.LENGTH_SHORT).show()
            else -> viewModel.collectSongs(target.browseId, target.thumbnailUrl) { result ->
                result.fold(
                    onSuccess = stamp,
                    onFailure = {
                        val message = it.message ?: context.getString(R.string.couldnt_load_tracks)
                        Toast.makeText(context, message, Toast.LENGTH_SHORT).show()
                    },
                )
            }
        }
    }

    val (
        onSearchSourceChange,
        openLyricVideoStudio,
        onLibraryItemClick,
        startDownload,
        downloadFromCache,
        removeFromCache,
        downloadSong,
        performQueueBulkAction,
    ) = rememberDownloadActions(
        viewModel = viewModel,
        navigator = navigator,
        player = player,
        controller = controller,
        scope = scope,
        showQueueNotice = showQueueNotice,
        onAddonLeftOut = { addonLeftOutOfDownload = it },
        queuePlaylistSongs = { queuePlaylistSongs },
        onQueuePlaylistSongsChange = { queuePlaylistSongs = it },
        queuePlaylistCompletion = { queuePlaylistCompletion },
        onQueuePlaylistCompletionChange = { queuePlaylistCompletion = it },
    )

    val listPadding = PaddingValues(
        top = topBarContentPadding(),
        bottom = if (player.song != null) 210.dp else 140.dp,
    )

    val appleArtVersion by AppleArtistArtRepository.updates.collectAsStateWithLifecycle()
    val disableArtistVideo by AppSettings.disableArtistVideo.collectAsStateWithLifecycle()
    val detailApple = remember(topDetail?.browseId, topDetail?.type, appleArtVersion) {
        topDetail?.takeIf { it.type == BrowseType.ARTIST }
            ?.let { AppleArtistArtRepository.cached(it.browseId) }
    }
    val detailPalette = rememberArtworkPalette(
        imageUrl = detailApple?.heroUrl
            ?: PlaylistCoverStore.modelFor(topDetail?.browseId, topDetail?.thumbnailUrl),
        keyColors = if (disableArtistVideo) detailApple?.stillKeyColors else detailApple?.keyColors(),
    )

    val replayOpen = route == AppRoute.Replay || replayStory != null || showReplayShare ||
        (selectedTab == TAB_LIBRARY && detail == null && route == null)
    val replayPageOpen = replayEntryId != null || replayStory != null || showReplayShare
    val (replay, setReplayPeriod) = rememberReplayState(replayOpen, replayPageOpen)
    val replayYear = com.lilybloom.music.ui.replay.year.rememberReplayYear(
        active = selectedTab == TAB_HOME || yearStoryOpen,
    )
    val replayYearDescription = replayYear?.let {
        stringResource(R.string.replay_year_open, it.year.toString())
    }
    val replayYearBadge = remember(replayYear, replayYearDescription) {
        replayYear?.let { year ->
            com.lilybloom.music.ui.screens.ReplayYearBadge(
                year = year.year,
                artworkUrl = year.data.summary.songs.firstOrNull()?.song?.thumbnailUrl,
                contentDescription = replayYearDescription.orEmpty(),
                onOpen = { yearStoryOpen = true },
            )
        }
    }
    LaunchedEffect(yearStoryOpen) { if (yearStoryOpen) controller?.pause() }
    val replayCards = remember(replay.summary) {
        replay.summary?.takeUnless { it.isEmpty }?.cards(context).orEmpty()
    }

    val playerShowing = showNowPlaying
    var links by remember { mutableStateOf<Song?>(null) }
    LaunchedEffect(player.song?.videoId, playerShowing) {
        links = null
        linksLoading = false
        if (!playerShowing) return@LaunchedEffect
        val current = player.song ?: return@LaunchedEffect
        if (current.albumId != null && current.artistId != null && current.artists.isNotEmpty()) {
            return@LaunchedEffect
        }
        linksLoading = true
        links = YtMusicRepository.trackLinks(current.videoId).getOrNull()
        linksLoading = false
    }
    val auroraSongColors = rememberArtworkColors(player.song?.artworkAt(256)).colors
    val playerSong = player.song?.let { current ->
        val extra = links?.takeIf { it.videoId == current.videoId } ?: return@let current
        current.copy(
            artistId = current.artistId ?: extra.artistId,
            artists = if (current.artists.size >= extra.artists.size) {
                current.artists
            } else {
                extra.artists
            },
            artist = current.artist.ifBlank { extra.artist },
            albumId = current.albumId ?: extra.albumId,
            albumName = current.albumName ?: extra.albumName,
        )
    }
    LaunchedEffect(playerSong) {
        if (playerSong != null && songActions?.videoId == playerSong.videoId) {
            songActions = playerSong
        }
    }

    var showGlassStage by remember { mutableStateOf(false) }
    var glassStageDirect by remember { mutableStateOf(false) }
    LaunchedEffect(showNowPlaying) {
        if (showNowPlaying) {
            val lastMode = context.getSharedPreferences("glass_stage", android.content.Context.MODE_PRIVATE)
                .getString("last_mode", null)
            if (lastMode == "GlassStage") {
                glassStageDirect = true
                showGlassStage = true
            }
        }
    }
    val nowPlaying: @Composable (Song) -> Unit = { song ->
        // Each surface displays its own row; playback truth is shared.
        fun displayedFor(surface: PlayerSurface): Song {
            val effective = surfaceDisplayedSong(
                surface = surface,
                origin = versionOrigin,
                optimistic = optimisticVersionSong,
                fallback = song,
                convertedAudioId = convertedAudioId,
                convertedVideoId = convertedVideoId,
                keepVideoId = keepVideoId,
                cachedAudioId = YtMusicRepository.cachedAudioVersion(song.videoId)?.videoId,
                cachedVideoId = YtMusicRepository.cachedVideoVersion(song.videoId)?.videoId,
            )
            return activeRadioSeed
                ?.takeIf { (videoId, _) -> effective.radioName == null && videoId == effective.videoId }
                ?.let { (videoId, name) ->
                    effective.copy(
                        radioName = name,
                        playbackSource = name,
                        playbackSourceType = PlaybackSourceType.SHARED_LINK,
                        playbackSourceId = videoId,
                    )
                }
                ?: effective
        }
        val displayedSong = displayedFor(PlayerSurface.Portrait)
        val glassDisplayedSong = displayedFor(PlayerSurface.GlassStage)
        val commands = PlaybackCommands(
            playPause = { togglePlayPause() },
            next = { controller?.seekToNextMediaItem() },
            previous = { controller?.seekToPrevious() },
            seekFraction = { fraction ->
                controller?.let { c ->
                    val duration = c.duration
                    if (duration > 0) {
                        c.seekTo(
                            (fraction * duration).toLong()
                                .coerceIn(0L, (duration - SEEK_END_GUARD_MS).coerceAtLeast(0L)),
                        )
                    }
                }
            },
            jumpTo = { index ->
                controller?.let { c ->
                    c.seekTo(index, 0L)
                    c.play()
                }
            },
            toggleLike = { target -> toggleLikeOf(target) },
            selectVersion = { surface, displayed, toVideo ->
                if (surface == PlayerSurface.GlassStage) {
                    selectGlassVersion(displayed, toVideo)
                }
            },
        )
        val playedBy = partyState
            .takeIf {
                it.inParty && it.playback.track?.videoId == displayedSong.videoId
            }
            ?.playback
            ?.let { playback ->
                playback.startedByName?.takeIf(String::isNotBlank)
                    ?: partyState.members.firstOrNull {
                        it.memberId == playback.startedBy
                    }?.displayName?.takeIf(String::isNotBlank)
            }
        if (!showGlassStage) {
        NowPlayingScreen(
            song = displayedSong,
            playedBy = playedBy,
            accountName = account?.name,
            windowWidth = windowWidth,
            windowHeight = windowHeight,
            menuOpen = { songActions != null && menuFromPlayer && songMenuOrigin == null },
            onLiveCanvasChanged = { playerLiveCanvas = it },
            onArtworkLongPress = { glassStageDirect = false; showGlassStage = true },
            isPlaying = player.isPlaying,
            isLoading = playPauseBusy,
            position = player.position,
            durationMs = player.durationMs,
            audioVersionSwitching = switchingAudioVersion &&
                versionOrigin == PlayerSurface.Portrait,
            showVersionAligning = versionOrigin != PlayerSurface.GlassStage,
            qualityUpgraded = player.isQualityUpgraded,
            onPlayPause = commands.playPause,
            onNext = commands.next,
            onPrevious = commands.previous,
            previousRestarts = {
                controller?.let {
                    it.currentPosition > it.maxSeekToPreviousPosition || !it.hasPreviousMediaItem()
                } ?: true
            },
            currentPlaybackSong = { controller?.currentMediaItem?.toSong() },
            onBlockedControl = showHostOnlyNotice,
            onSeekFraction = commands.seekFraction,
            onSeek = { target ->
                controller?.let { player ->
                    val duration = player.duration
                    player.seekTo(
                        if (duration > 0) {
                            target.coerceIn(0L, (duration - SEEK_END_GUARD_MS).coerceAtLeast(0L))
                        } else {
                            target.coerceAtLeast(0L)
                        },
                    )
                }
            },
            queue = player.queue,
            queueIndex = player.queueIndex,
            hasPrevious = player.hasPrevious,
            hasNext = player.hasNext,
            repeatMode = if (partyState.inParty) {
                when (partyState.playback.repeatMode) {
                    "all" -> Player.REPEAT_MODE_ALL
                    "one" -> Player.REPEAT_MODE_ONE
                    else -> Player.REPEAT_MODE_OFF
                }
            } else {
                player.repeatMode
            },
            queueRepeatMode = player.queueRepeatMode,
            queuePresentationPending = player.queuePresentationPending,
            shuffleEnabled = shuffleEnabled,
            autoplayEnabled = autoplayEnabled,
            signedIn = signedIn,
            likeStatus = likeStatusOf(song),
            onToggleLike = { commands.toggleLike(song) },
            onToggleShuffle = { if (!refusedByHost()) controller?.toggleShuffle() },
            onCycleRepeat = {
                val party = ListenTogether.state.value
                if (party.inParty) {
                    // In a party the repeat button drives the party repeat,
                    // never the persisted local mode, which PartySync holds
                    // off so a track cannot loop behind the room's back.
                    if (!refusedByHost()) {
                        ListenTogether.setRepeat(
                            when (party.playback.repeatMode) {
                                "off" -> "all"
                                "all" -> "one"
                                else -> "off"
                            },
                        )
                    }
                } else {
                    controller?.let {
                        val next = when (it.repeatMode) {
                            Player.REPEAT_MODE_OFF -> Player.REPEAT_MODE_ALL
                            Player.REPEAT_MODE_ALL -> Player.REPEAT_MODE_ONE
                            else -> Player.REPEAT_MODE_OFF
                        }
                        AppSettings.setRepeatMode(next)
                        it.repeatMode = next
                    }
                }
            },
            onToggleAutoplay = {
                if (!refusedByHost()) controller?.toggleAutoplay()
            },
            queueAutoMixControl = { pillModifier ->
                val autoMix by AppSettings.smartFadeEnabled.collectAsStateWithLifecycle()
                val bitPerfectReady by BitPerfectOutput.ready.collectAsStateWithLifecycle()
                QueueAutoMixPill(
                    checked = autoMix,
                    enabled = !bitPerfectReady,
                    onToggle = {
                        if (!BitPerfectOutput.ready.value) {
                            AppSettings.setSmartFadeEnabled(!AppSettings.smartFadeEnabled.value)
                        }
                    },
                    modifier = pillModifier,
                )
            },
            onJumpTo = { index ->
                controller?.let { c ->
                    val historySong = player.queue.getOrNull(index)
                        ?.takeIf { index < c.currentMediaItemIndex }
                    if (historySong == null) {
                        c.seekTo(index, 0L)
                        c.play()
                    } else {
                        scope.launch {
                            if (!c.replayFromHistory(index, historySong)) c.seekTo(index, 0L)
                            c.play()
                        }
                    }
                }
            },
            onRemoveFromQueue = { index ->
                val queueSong = player.queue.getOrNull(index)
                val c = controller
                if (c != null && queueSong != null) scope.launch { c.removeQueueItemWithUndo(index, queueSong) }
            },
            onQueueSwipeToQueue = { index, queueSong -> controller?.moveQueueEntryToUser(index, queueSong) ?: false },
            onQueueBulkAction = performQueueBulkAction,
            onQueueRemoveEntries = { entries ->
                controller?.removeQueueEntriesWithUndo(entries)
                Unit
            },
            onQueueAddAllToPlaylist = { songs ->
                scope.launch { performQueueBulkAction(songs, QueueBulkAction.PLAYLIST) }
            },
            queueUndoNotice = { queueHaze ->
                QueueActionNoticeHost(
                    notice = queueUndoNotice,
                    hazeState = queueHaze,
                    modifier = Modifier.navigationBarsPadding(),
                    actionLabel = stringResource(R.string.queue_undo_action),
                    onAction = {
                        val token = queueUndo?.token
                        val c = controller
                        if (c != null && token != null) scope.launch { c.undoQueueEdit(token) }
                    },
                )
            },
            onMoveInQueue = { from, to -> controller?.moveMediaItem(from, to) },
            onQueueDragActiveChange = { active -> controller?.setQueueDragActive(active) },
            onQueueSongMenu = { _, queueSong ->
                menuFromQueue = true
                menuFromPlayer = true
                songMenuOrigin = LongPressOrigin.consume()
                songMenuAnchor = MenuAnchor.consume()
                songActions = queueSong
                if (!AppSettings.reduceDynamicBlur.value && !playerLiveCanvas) playerBackdrop.capture()
            },
            onOpenMenu = {
                menuFromQueue = false
                menuFromPlayer = true
                songMenuOrigin = null
                songMenuAnchor = MenuAnchor.consume()
                songActions = song
                if (!AppSettings.reduceDynamicBlur.value && !playerLiveCanvas) playerBackdrop.capture()
            },
            onOpenAlbum = { id ->
                dismissPlayer()
                viewModel.openDetail(
                    id,
                    song.albumName ?: song.title,
                    song.artist,
                    song.thumbnailUrl,
                    BrowseType.ALBUM,
                )
            },
            onOpenArtist = { id, name ->
                dismissPlayer()
                if (id != null) {
                    viewModel.openDetail(
                        id,
                        name,
                        context.getString(R.string.artist),
                        null,
                        BrowseType.ARTIST,
                    )
                } else {
                    scope.launch {
                        val found = YtMusicRepository.findArtistPageId(name).getOrNull()
                        if (found != null) {
                            viewModel.openDetail(
                                found,
                                name,
                                context.getString(R.string.artist),
                                null,
                                BrowseType.ARTIST,
                            )
                        } else {
                            Toast.makeText(
                                context,
                                context.getString(R.string.couldnt_find, name),
                                Toast.LENGTH_SHORT,
                            ).show()
                        }
                    }
                }
            },
            onOpenPlaybackSource = openSource@{
                val sourceType = displayedSong.playbackSourceType ?: PlaybackSourceType.QUEUE
                val sourceTitle = displayedSong.playbackSource
                    ?: displayedSong.albumName
                    ?: queueLabel
                val sourceId = displayedSong.playbackSourceId

                dismissPlayer()
                navigator.clear()

                when (sourceType) {
                    PlaybackSourceType.BROWSE -> {
                        val id = sourceId ?: return@openSource
                        viewModel.closeMoodGenre()
                        viewModel.openDetail(id, sourceTitle)
                    }
                    PlaybackSourceType.HOME -> {
                        viewModel.closeMoodGenre()
                        selectedTab = TAB_HOME
                    }
                    PlaybackSourceType.SEARCH -> {
                        viewModel.closeMoodGenre()
                        selectedTab = TAB_SEARCH
                    }
                    PlaybackSourceType.HISTORY -> {
                        navigator.push(AppRoute.History)
                        viewModel.loadHistory()
                    }
                    PlaybackSourceType.REPLAY -> {
                        replayLandingPage = ReplayStoryPage.INTRO
                        navigator.push(AppRoute.Replay)
                    }
                    PlaybackSourceType.EXPLORE -> selectedTab = TAB_EXPLORE
                    PlaybackSourceType.SHARED_LINK -> {
                        val id = sourceId ?: return@openSource
                        context.startActivity(
                            Intent(
                                Intent.ACTION_VIEW,
                                Uri.parse("https://music.youtube.com/watch?v=$id"),
                            ),
                        )
                    }
                    PlaybackSourceType.QUEUE -> Unit
                }
            },
            lyrics = lyrics,
            lyricsIdentity = lyricsIdentity,
            lyricsTranslationState = portraitLyricsState,
            lyricsSource = lyricsSource,
            lyricsProviderStates = lyricsProviderStates,
            onSelectLyricsProvider = viewModel::selectLyricsProvider,
            lyricsUnavailable = lyricsChecked && lyrics.isNullOrEmpty(),
            lyricsOffsetOpen = showLyricsOffset,
            onDismissLyricsOffset = { showLyricsOffset = false },
            onListenTogether = {
                dismissPlayer()
                navigator.pushAll(AppRoute.Settings, AppRoute.ListenTogether)
            },
            onClearQueue = {
                controller?.let { c ->
                    scope.launch { c.clearUserQueueWithUndo() }
                }
            },
        )
        } else {
            Box(Modifier.fillMaxSize().background(Color.Black))
        }
        if (showGlassStage) {
            // Separate full-screen window, not the player bottom sheet:
            // pulling from the top can only reveal the status bar.
            Dialog(
                onDismissRequest = { showGlassStage = false },
                properties = DialogProperties(
                    dismissOnBackPress = false,
                    dismissOnClickOutside = false,
                    usePlatformDefaultWidth = false,
                    decorFitsSystemWindows = false,
                ),
            ) {
            GlassStageHost(
                snapshot = SurfacePlaybackSnapshot(
                    surface = PlayerSurface.GlassStage,
                    song = glassDisplayedSong,
                    queue = player.queue,
                    queueIndex = player.queueIndex,
                    isPlaying = player.isPlaying,
                    position = player.position,
                    durationMs = player.durationMs,
                    liked = likeStatusOf(glassDisplayedSong) == LikeStatus.LIKE,
                    version = versionPresentationFor(
                        surface = PlayerSurface.GlassStage,
                        origin = versionOrigin,
                        pendingIsVideo = pendingVersionIsVideo,
                        pendingTargetId = pendingVersionTargetId,
                        playingId = player.song?.videoId,
                        checking = versionChecking,
                        buffering = player.isLoading,
                        bufferedPercentage = player.bufferedPercentage,
                    ),
                ),
                lyrics = lyrics,
                lyricsChecked = lyricsChecked,
                lyricsIdentity = lyricsIdentity,
                commands = commands,
                uiState = glassStageUiState,
                startActive = glassStageDirect,
                onClose = {
                    // Exit lands on the expanded Portrait player, not mini.
                    showGlassStage = false
                    glassStageDirect = false
                    if (reducePlayerMotion) showNowPlaying = true
                    else playerSheetMotion.open()
                },
                onClassic = {
                    showGlassStage = false
                    glassStageDirect = false
                    if (reducePlayerMotion) showNowPlaying = true
                    else playerSheetMotion.open()
                    (context as? android.app.Activity)?.requestedOrientation =
                        android.content.pm.ActivityInfo.SCREEN_ORIENTATION_LANDSCAPE
                },
            )
            }
        }
    }

    var appearanceSubPageBack by remember {
        mutableStateOf<Pair<Any, () -> Boolean>?>(null)
    }

    val canGoBack = navigator.entries.isNotEmpty() || detailStack.isNotEmpty() ||
        selectedMoodGenre != null || selectedTab != TAB_HOME
    val goBack: () -> Unit = {
        if (appearanceSubPageBack?.second?.invoke() != true &&
            !navigator.pop() && !viewModel.closeMoodGenre()
        ) {
            selectedTab = TAB_HOME
        }
    }

    Box(
        Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
            .drawWithContent {
                if (!coveredByPlayer) drawContent()
            },
    ) {
        BackHandler(enabled = canGoBack, onBack = goBack)
        val replayDrawable = replay.summary?.isEmpty == false
        BackHandler(enabled = replayDrawable && replayStory != null && !showReplayShare) { replayStory = null }
        BackHandler(enabled = replayDrawable && showReplayShare) { showReplayShare = false }
        BackHandler(enabled = showUpdateDialog) { showUpdateDialog = false }
        BackHandler(enabled = showListenBrainzLogin) { showListenBrainzLogin = false }
        BackHandler(enabled = showLastfmLogin) { showLastfmLogin = false }
        BackHandler(enabled = showResonanceLogin) { showResonanceLogin = false }
        BackHandler(enabled = discordDialog != null) { discordDialog = null }
        BackHandler(enabled = editingSource != null) { editingSource = null }
        BackHandler(enabled = choosingSourceQuality != null) { choosingSourceQuality = null }
        BackHandler(enabled = editingPartyServer) { editingPartyServer = false }
        BackHandler(enabled = editingSignatureApi) { editingSignatureApi = false }

        Row(
            Modifier
                .fillMaxSize()
                .snapshotBackdropSource(pageBackdrop, floor = MaterialTheme.colorScheme.background),
        ) {
            Box(Modifier.weight(1f).fillMaxHeight()) {
                AnimatedContent(
                    targetState = when {
                        visibleEntry != null -> AppDestination.Route(visibleEntry)
                        detail != null -> AppDestination.Release(detail.browseId)
                        else -> AppDestination.Tab(selectedTab)
                    },
                    contentKey = { it.key },
                    transitionSpec = {
                        val initial = initialState
                        val target = targetState
                        val tabSwap = initial is AppDestination.Tab && target is AppDestination.Tab
                        val libraryTab = AppDestination.Tab(TAB_LIBRARY)
                        fun AppDestination.isShowAll() =
                            (this as? AppDestination.Route)?.entry?.route is AppRoute.LibraryShowAll
                        val libraryShowAllSwap = (initial.isShowAll() && target == libraryTab) ||
                            (target.isShowAll() && initial == libraryTab)
                        val direction = when {
                            tabSwap -> (target as AppDestination.Tab).index
                                .compareTo((initial as AppDestination.Tab).index)
                            target is AppDestination.Release -> 1
                            initial is AppDestination.Release -> -1
                            else -> 0
                        }
                        if (reducePlayerMotion || libraryShowAllSwap) {
                            EnterTransition.None togetherWith ExitTransition.None
                        } else if (direction == 0) {
                            fadeIn(tween(250)) togetherWith fadeOut(tween(250))
                        } else {
                            (fadeIn(tween(250)) + slideInHorizontally(
                                animationSpec = tween(250, easing = FastOutSlowInEasing),
                                initialOffsetX = { direction * it / 10 },
                            )) togetherWith (fadeOut(tween(200)) + slideOutHorizontally(
                                animationSpec = tween(250, easing = FastOutSlowInEasing),
                                targetOffsetX = { -direction * it / 10 },
                            ))
                        }
                    },
                    modifier = Modifier
                        .fillMaxSize()
                        .hazeSource(hazeState)
                        .then(
                            if (glassActive) {
                                Modifier
                                    .then(
                                        if (glassSamplesBackdrop) {
                                            Modifier.layerBackdrop(
                                                appBackdrop,
                                                recordCadenceMs = visualPolicy.backdropRecordCadenceMs,
                                            )
                                        } else {
                                            Modifier
                                        },
                                    )
                                    .then(
                                        if (studioFullScreen) {
                                            Modifier
                                        } else {
                                            Modifier.nestedScroll(navBarScroll)
                                        },
                                    )
                            } else {
                                Modifier
                            },
                        )
                        .lilyGradientBackground(
                            darkTheme = darkTheme,
                            songColors = auroraSongColors,
                            animated = !reducePlayerMotion && !showNowPlaying && appForeground &&
                                visualPolicy.ambientAnimated,
                        ),
                    label = "content",
                ) { destination ->
                    val key = destination.key
                    val pageRoute = (destination as? AppDestination.Route)?.entry?.route
                    val live = (destination as? AppDestination.Release)?.let { release ->
                        detailStack.lastOrNull()?.takeIf { it.browseId == release.browseId }
                    }
                    val held = remember(key) { mutableStateOf(live) }
                    if (live != null) held.value = live
                    val page = held.value
                    val pageDetailListState = remember(key) {
                        detailListStates.getOrPut(key) { LazyListState() }
                    }
                    val pageContent: @Composable () -> Unit = {
                        if (
                            pageRoute == AppRoute.History || pageRoute is AppRoute.LibraryShowAll ||
                            pageRoute == AppRoute.Moods || pageRoute == AppRoute.Replay ||
                            pageRoute == AppRoute.Spotify || pageRoute == AppRoute.Discord ||
                            pageRoute == AppRoute.AccountScrobbling
                        ) {
                            LibraryRoutesPage(
                                pageRoute = pageRoute,
                                darkTheme = darkTheme,
                                auroraSongColors = auroraSongColors,
                                reducePlayerMotion = reducePlayerMotion,
                                showNowPlaying = showNowPlaying,
                                appForeground = appForeground,
                                historyState = historyState,
                                historyListState = historyListState,
                                player = player,
                                historyLabel = historyLabel,
                                onMenuFromHistory = { menuFromHistory = true },
                                openSongMenu = openSongMenu,
                                onSongSwipe = onSongSwipe,
                                viewModel = viewModel,
                                libraryShowAllGridState = libraryShowAllGridState,
                                onLibraryItemClick = onLibraryItemClick,
                                onBrowseLongPress = onBrowseLongPress,
                                onCreatingPlaylist = { creatingPlaylist = true },
                                moodsGridState = moodsGridState,
                                playMood = playMood,
                                replay = replay,
                                account = account,
                                setReplayPeriod = setReplayPeriod,
                                onReplayStoryChange = { replayStory = it },
                                playRadio = playRadio,
                                replayLabel = replayLabel,
                                openByName = { id, name, subtitle, type, artwork ->
                                    openByName(id, name, subtitle, type, artwork)
                                },
                                onReplaySharePageChange = { replaySharePage = it },
                                onShowReplayShare = { showReplayShare = true },
                                replayListState = replayListState,
                                replayLandingPage = replayLandingPage,
                                onShowSpotifyLogin = { showSpotifyLogin = true },
                                onShowSpotifyCanvasAuth = { showSpotifyCanvasAuth = true },
                                onShowDiscordLogin = { showDiscordLogin = true },
                                onDiscordDialogChange = { discordDialog = it },
                                signedIn = signedIn,
                                selectedChannelName = selectedChannelName,
                                navigator = navigator,
                                onWebSessionChange = { webSession = it },
                                onShowAccountSelector = { showAccountSelector = true },
                                onShowListenBrainzLogin = { showListenBrainzLogin = true },
                                onShowLastfmLogin = { showLastfmLogin = true },
                                onShowResonanceLogin = { showResonanceLogin = true },
                                onShowWebDavEditor = { showWebDavEditor = true },
                                onShowSmbEditor = { showSmbEditor = true },
                                playFrom = { songs, index, source -> playFrom(songs, index, source) },
                                onCollectionImageMenu = { libraryCardMenu = it },
                                contentPadding = listPadding,
                            )
                        } else if (
                            pageRoute == AppRoute.Sources || pageRoute == AppRoute.Downloads ||
                            pageRoute == AppRoute.WearOs || pageRoute == AppRoute.DriveBackup ||
                            pageRoute == AppRoute.DriveDevices ||
                            pageRoute == AppRoute.ListenTogether
                        ) {
                            ServiceRoutesPage(
                                pageRoute = pageRoute,
                                navigator = navigator,
                                signedIn = signedIn,
                                activeJamInviteCode = activeJamInviteCode,
                                activeJamInviteServer = activeJamInviteServer,
                                driveAlerts = driveAlerts,
                                contentPadding = listPadding,
                                onEditingSource = { editingSource = it },
                                onChoosingSourceQuality = { choosingSourceQuality = it },
                                onEditingSourceProxy = { editingSourceProxy = it },
                                onShowWebDavEditor = { showWebDavEditor = true },
                                onShowSmbEditor = { showSmbEditor = true },
                                onConfirmJioSaavn = { confirmJioSaavn = true },
                                onInviteHandled = {
                                    activeJamInviteCode = null
                                    activeJamInviteServer = null
                                },
                                onWebSessionChange = { webSession = it },
                                onEditingPartyServer = { editingPartyServer = true },
                            )
                        } else if (
                            pageRoute is AppRoute.Poster || pageRoute is AppRoute.LyricVideo ||
                            pageRoute == AppRoute.Equalizer ||
                            pageRoute == AppRoute.EqualizerPresets ||
                            pageRoute is AppRoute.SettingsChoice
                        ) {
                            StudioRoutesPage(
                                pageRoute = pageRoute,
                                playerSong = player.song,
                                recent = (historyState as? UiState.Success)?.data.orEmpty(),
                                library = (libraryState as? UiState.Success)?.data
                                    ?.let { it.likedSongs + it.librarySongs }
                                    .orEmpty(),
                                hazeState = hazeState,
                                navigator = navigator,
                                contentPadding = listPadding,
                                onConfirmBitPerfect = { confirmBitPerfect = it },
                            )
                        } else if (pageRoute == AppRoute.Settings || pageRoute is AppRoute.SettingsSection) {
                            SettingsRoutePage(
                                section = (pageRoute as? AppRoute.SettingsSection)?.category,
                                navigator = navigator,
                                viewModel = viewModel,
                                windowWidth = windowWidth,
                                signedIn = signedIn,
                                account = account,
                                contentPadding = listPadding,
                                onAppearanceSubPageBackChange = { token, handler ->
                                    appearanceSubPageBack =
                                        nextAppearanceBack(appearanceSubPageBack, token, handler)
                                },
                                onWebSessionChange = { webSession = it },
                                onReplayLandingPageChange = { replayLandingPage = it },
                                onShowLyricsSources = { showLyricsSources = true },
                                onShowHomeLayoutEditor = { showHomeLayoutEditor = true },
                                onShowTranslationLanguage = { showTranslationLanguage = true },
                                onShowSpotifyCanvasAuth = { showSpotifyCanvasAuth = true },
                                onShowAppLanguage = { showAppLanguage = true },
                                onEditingSignatureApi = { editingSignatureApi = true },
                                onShowProxyEditor = { showProxyEditor = true },
                                onConfirmBitPerfect = { confirmBitPerfect = it },
                                onConfirmFixedVolume = { confirmFixedVolume = true },
                            )
                        } else if (page != null) {
                            DetailRoutePage(
                                page = page,
                                onCollectionImageMenu = { libraryCardMenu = it },
                                savedCollections = savedCollections,
                                localFolderStates = localFolderStates,
                                folderSortOf = folderSortOf,
                                folderViewTypeOf = folderViewTypeOf,
                                viewModel = viewModel,
                                openBrowseMenu = openBrowseMenu,
                                scope = scope,
                                webdavUrl = webdavUrl,
                                uploadToWebDav = ::uploadToWebDav,
                                downloadFromCache = downloadFromCache,
                                removeFromCache = removeFromCache,
                                offlinePlaylistGroups = offlinePlaylistGroups,
                                onCreatingOfflinePlaylist = { creatingOfflinePlaylist = true },
                                refusedByHost = refusedByHost,
                                playFrom = { songs, index, source, bounded, token ->
                                    playFrom(songs, index, source, bounded, token)
                                },
                                reorderTarget = reorderTarget,
                                onReorderTargetChange = { reorderTarget = it },
                                player = player,
                                pageDetailListState = pageDetailListState,
                                detailActiveShelf = detailActiveShelf,
                                navigator = navigator,
                                openSongMenu = openSongMenu,
                                onSongSwipe = onSongSwipe,
                                playRadio = playRadio,
                                shelfSong = shelfSong,
                                onShelfLongPress = onShelfLongPress,
                                detailSearching = detailSearching,
                                detail = detail,
                                onDetailSearchingChange = { detailSearching = it },
                                signedIn = signedIn,
                                releaseLibrary = releaseLibrary,
                                songSort = songSort,
                                openLyricVideoStudio = openLyricVideoStudio,
                                reorderEntries = reorderEntries,
                                reorderSaving = reorderSaving,
                                onReorderSavingChange = { reorderSaving = it },
                                showQueueNotice = showQueueNotice,
                                contentPadding = listPadding,
                            )
                        } else when ((destination as? AppDestination.Tab)?.index ?: selectedTab) {
                            TAB_HOME -> HomeScreen(
                                state = if (selectedHomeChip != null) visibleHomeChipFeed else visibleHomeState,
                                listState = homeListState,
                                currentSong = player.song,
                                isPlaying = player.isPlaying,
                                title = stringResource(R.string.listen_now),
                                streak = { HomeStreakCard(onOpenLibrary = { selectedTab = TAB_LIBRARY }) },
                                signedIn = signedIn,
                                onSignIn = { webSession = WebSessionMode.SIGN_IN },
                                onItemClick = { item, shelfTitle ->
                                    val song = shelfSong(item)
                                    val browseId = item.browseId
                                    when {
                                        song != null -> playRadio(
                                            song,
                                            QueueSource(shelfTitle, PlaybackSourceType.HOME),
                                        )
                                        browseId != null -> viewModel.openDetail(
                                            browseId = browseId,
                                            title = item.title,
                                            subtitle = item.subtitle,
                                            thumbnailUrl = item.thumbnailUrl,
                                        )
                                    }
                                },
                                onItemLongPress = onShelfLongPress,
                                onRetry = {
                                    selectedHomeChip?.let(viewModel::selectHomeChip) ?: viewModel.loadHome()
                                },
                                refreshing = MainViewModel.Feed.HOME in refreshing,
                                onRefresh = { viewModel.refresh(MainViewModel.Feed.HOME) },
                                pullState = homePull,
                                contentPadding = listPadding,
                                onLoadMore = if (selectedHomeChip != null) viewModel::loadMoreHomeChip else viewModel::loadMoreHome,
                                loadingMore = if (selectedHomeChip != null) homeChipLoadingMore else homeLoadingMore,
                                chips = homeChips,
                                selectedChip = selectedHomeChip,
                                onChipSelect = if (hideHomeChips) null else { chip ->
                                    viewModel.selectHomeChip(chip)
                                    scope.launch { homeListState.scrollToItem(0) }
                                },
                                recentlyPlayedLoading = homeRecentlyPlayedLoading && !hideRecents,
                                topPicks = topPicks,
                                topPicksLoading = topPicksLoading,
                                listenerName = account?.name,
                                onTopPickClick = openTopPick.takeUnless { hideTopPicks },
                                onMoodClick = playMood.takeUnless { hideHomeMoods },
                                onMoodsShowAll = { navigator.push(AppRoute.Moods) },
                                artworkMotion = artworkMotion,
                                replayYear = replayYearBadge,
                                homeLayout = homeLayout,
                                onTopPickLongPress = { pick ->
                                    pick.browseId?.let { browseId ->
                                        onShelfLongPress(
                                            ShelfItem(
                                                title = pick.title,
                                                subtitle = pick.artistName.orEmpty(),
                                                thumbnailUrl = pick.images.firstOrNull(),
                                                videoId = null,
                                                browseId = browseId,
                                            ),
                                        )
                                    }
                                },
                            )
                            TAB_EXPLORE -> selectedMoodGenre?.let { category ->
                                MoodGenrePlaylistsScreen(
                                    title = category.title,
                                    state = moodGenreShelves,
                                    listState = moodGenreListState,
                                    onItemClick = { item ->
                                        item.videoId?.let { videoId ->
                                            playRadio(
                                                Song(
                                                    videoId = videoId,
                                                    title = item.title,
                                                    artist = InnertubeParser.artistFromSubtitle(item.subtitle),
                                                    thumbnailUrl = item.thumbnailUrl,
                                                    isVideo = item.isVideo,
                                                ),
                                                QueueSource(
                                                    category.title,
                                                    PlaybackSourceType.EXPLORE,
                                                    category.browseId,
                                                ),
                                            )
                                        } ?: item.browseId?.let { browseId ->
                                            viewModel.openDetail(
                                                browseId = browseId,
                                                title = item.title,
                                                subtitle = item.subtitle,
                                                thumbnailUrl = item.thumbnailUrl,
                                            )
                                        }
                                    },
                                    onRetry = { viewModel.openMoodGenre(category) },
                                    contentPadding = listPadding,
                                )
                            } ?: ExploreScreen(
                                state = exploreState,
                                listState = exploreListState,
                                onCategoryClick = viewModel::openMoodGenre,
                                onRetry = viewModel::loadExplore,
                                refreshing = MainViewModel.Feed.EXPLORE in refreshing,
                                onRefresh = { viewModel.refresh(MainViewModel.Feed.EXPLORE) },
                                pullState = explorePull,
                                contentPadding = listPadding,
                            )
                            TAB_SEARCH -> SearchScreen(
                                query = query,
                                onQueryChange = viewModel::onQueryChange,
                                filter = filter,
                                currentSong = player.song,
                                isPlaying = player.isPlaying,
                                onFilterChange = viewModel::onFilterChange,
                                results = results,
                                loadingMore = searchLoadingMore,
                                onLoadMore = viewModel::loadMoreSearchResults,
                                listState = searchListState,
                                scrollResetTrigger = searchScrollReset,
                                focusRequested = searchFocusRequested,
                                onFocusHandled = { searchFocusRequested = false },
                                onSongClick = { songs, index ->
                                    songs.getOrNull(index)?.let { song ->
                                        viewModel.recordEntity(SearchHistoryEntity(
                                            id = song.videoId,
                                            title = song.title,
                                            subtitle = song.artist.ifEmpty { "" },
                                            artworkUrl = song.thumbnailUrl,
                                            entityType = EntityType.TRACK,
                                        ))
                                        playRadio(song, QueueSource(searchLabel, PlaybackSourceType.SEARCH))
                                    }
                                },
                                onSongLongPress = openSongMenu,
                                onSongSwipe = onSongSwipe,
                                onTopResultPlay = { song ->
                                    viewModel.recordEntity(SearchHistoryEntity(
                                        id = song.videoId,
                                        title = song.title,
                                        subtitle = song.artist.ifEmpty { "" },
                                        artworkUrl = song.thumbnailUrl,
                                        entityType = EntityType.TRACK,
                                    ))
                                    playRadio(song, QueueSource(searchLabel, PlaybackSourceType.SEARCH))
                                },
                                onTopResultPlaylist = { song ->
                                    viewModel.recordEntity(SearchHistoryEntity(
                                        id = song.videoId,
                                        title = song.title,
                                        subtitle = song.artist.ifEmpty { "" },
                                        artworkUrl = song.thumbnailUrl,
                                        entityType = EntityType.TRACK,
                                    ))
                                    viewModel.loadPlaylists()
                                    playlistTarget = song
                                },
                                onBrowseClick = { item ->
                                    viewModel.recordEntity(SearchHistoryEntity(
                                        id = item.browseId ?: "",
                                        title = item.title,
                                        subtitle = item.subtitle.ifBlank { "" },
                                        artworkUrl = item.thumbnailUrl,
                                        entityType = when (item.type) {
                                            BrowseType.ALBUM -> EntityType.ALBUM
                                            BrowseType.ARTIST -> EntityType.ARTIST
                                            BrowseType.PLAYLIST -> EntityType.PLAYLIST
                                            BrowseType.OTHER -> EntityType.OTHER
                                        },
                                    ))
                                    viewModel.openDetail(
                                        browseId = item.browseId,
                                        title = item.title,
                                        subtitle = item.subtitle,
                                        thumbnailUrl = item.thumbnailUrl,
                                        type = item.type,
                                    )
                                },
                                onBrowseLongPress = { item ->
                                    if (item.type != BrowseType.ARTIST) {
                                        openBrowseMenu(
                                            BrowseTarget(
                                                browseId = item.browseId,
                                                title = item.title,
                                                subtitle = item.subtitle,
                                                thumbnailUrl = item.thumbnailUrl,
                                                type = item.type,
                                                downloadId = downloadIdFor(item.browseId),
                                            ),
                                        )
                                    }
                                },
                                history = searchHistory,
                                suggestions = searchSuggestions,
                                typeaheadResults = viewModel.typeaheadResults.collectAsStateWithLifecycle().value,
                                onSubmit = viewModel::submitSearch,
                                onSuggestionClick = viewModel::searchFor,
                                onHistoryClick = { entity ->
                                    when (entity.entityType) {
                                        EntityType.TRACK -> {
                                            // Play the track by its video id
                                            playRadio(
                                                com.lilybloom.music.data.model.Song(
                                                    videoId = entity.id,
                                                    title = entity.title,
                                                    artist = entity.subtitle,
                                                    thumbnailUrl = entity.artworkUrl,
                                                ),
                                                QueueSource(entity.title, PlaybackSourceType.SEARCH),
                                            )
                                        }
                                        EntityType.ALBUM, EntityType.ARTIST, EntityType.PLAYLIST, EntityType.OTHER -> {
                                            viewModel.openDetail(
                                                browseId = entity.id,
                                                title = entity.title,
                                                subtitle = entity.subtitle,
                                                thumbnailUrl = entity.artworkUrl,
                                            )
                                        }
                                    }
                                },
                                onHistoryRemove = viewModel::removeSearch,
                                onHistoryClear = viewModel::clearSearchHistory,
                                onTypeaheadLongPress = openSongMenu,
                                contentPadding = listPadding,
                                topPadding = topBarHeight() + 4.dp,
                                showField = false,
                                sourceSwitcher = {
                                    SegmentedControl(
                                        options = listOf(
                                            stringResource(R.string.search_source_youtube),
                                            stringResource(R.string.library),
                                            stringResource(R.string.search_source_addons),
                                        ),
                                        selectedIndex = searchSource.ordinal,
                                        onSelect = { index -> onSearchSourceChange(SearchSource.entries[index]) },
                                    )
                                },
                                searchingLibrary = searchSource == SearchSource.LIBRARY,
                                libraryResults = libraryResults,
                                searchingAddons = searchSource == SearchSource.ADDONS,
                                addonResults = addonResults,
                                isBlocked = { song ->
                                    val configId = SourceRegistry.parseTrackKey(song.videoId)?.first
                                    !SourceRegistry.permitsForPlayback(configId, addonCeiling)
                                },
                                onBlockedSongClick = { song -> blockedAddonSong = song },
                                addonHistory =viewModel.addonSearchHistory.collectAsStateWithLifecycle().value,
                                onAddonHistoryClick = { term ->
                                    viewModel.onQueryChange(term)
                                    viewModel.submitSearch()
                                },
                                onAddonHistoryRemove = viewModel::removeAddonSearch,
                                onAddonHistoryClear = viewModel::clearAddonSearchHistory,
                                onIdentifySong = { identifySong.value = true },
                                onLibrarySongClick = { songs, index ->
                                    playFrom(
                                        songs,
                                        index,
                                        if (searchSource == SearchSource.ADDONS) {
                                            QueueSource(
                                                context.getString(R.string.search_source_addons),
                                                PlaybackSourceType.BROWSE,
                                                "addons:search",
                                            )
                                        } else {
                                            QueueSource(
                                                context.getString(R.string.local_music),
                                                PlaybackSourceType.BROWSE,
                                                "local:all",
                                            )
                                        },
                                    )
                                },
                            )
                            TAB_RADIO -> MixesScreen(
                                title = radioLabel,
                                state = mixesState,
                                signedIn = signedIn,
                                listState = mixesListState,
                                onItemClick = { item ->
                                    item.browseId?.let { browseId ->
                                        viewModel.openDetail(
                                            browseId = browseId,
                                            title = item.title,
                                            subtitle = item.subtitle,
                                            thumbnailUrl = item.thumbnailUrl,
                                        )
                                    }
                                },
                                onItemLongPress = onShelfLongPress,
                                onRetry = viewModel::loadMixes,
                                onSignIn = { webSession = WebSessionMode.SIGN_IN },
                                refreshing = MainViewModel.Feed.MIXES in refreshing,
                                onRefresh = { viewModel.refresh(MainViewModel.Feed.MIXES) },
                                pullState = mixesPull,
                                contentPadding = listPadding,
                            )
                            else -> LibraryScreen(
                                signedIn = signedIn,
                                state = libraryState,
                                listState = libraryListState,
                                onShelfItemClick = onLibraryItemClick,
                                onShelfItemLongPress = onBrowseLongPress,
                                onNewPlaylist = { creatingPlaylist = true },
                                onImportSpotifyPlaylist = { showSpotifyImportDialog = true },
                                onShowAll = { shelf -> navigator.push(AppRoute.LibraryShowAll(shelf)) },
                                streak = { LibraryStreakPanel() },
                                spotifyPlaylists = {
                                    LibrarySpotifyPlaylists(
                                        onOpenPlaylist = { playlist ->
                                            viewModel.openDetail(
                                                browseId = SPOTIFY_PAGE_PREFIX + playlist.id,
                                                title = playlist.name,
                                                subtitle = playlist.owner
                                                    ?: context.getString(R.string.spotify),
                                                thumbnailUrl = playlist.imageUrl,
                                                type = BrowseType.PLAYLIST,
                                            )
                                        },
                                        onShowAll = { navigator.push(AppRoute.Spotify) },
                                        refreshing = MainViewModel.Feed.LIBRARY in refreshing,
                                    )
                                },
                                replay = {
                                    LibraryReplayEntry(
                                        cards = replayCards,
                                        loading = replay.loading,
                                        holder = account?.name.orEmpty(),
                                        memberSince = replay.memberSince,
                                        onOpenReplay = { page ->
                                            replayLandingPage = page
                                            navigator.push(AppRoute.Replay)
                                        },
                                    )
                                },
                                onSignIn = { webSession = WebSessionMode.SIGN_IN },
                                onRetry = viewModel::loadLibrary,
                                refreshing = MainViewModel.Feed.LIBRARY in refreshing,
                                onRefresh = { viewModel.refresh(MainViewModel.Feed.LIBRARY) },
                                pullState = libraryPull,
                                contentPadding = listPadding,
                                links = libraryLinks(
                                    historyCount = (historyState as? UiState.Success)?.data?.size,
                                ),
                                deviceItems = libraryDeviceItems(downloadedReleases)
                                    .map { it.withPlaylistCover() } + localPlaylistItems,
                            )
                        }
                    }
                    val barsMotion = artworkMotion && transition.targetState == EnterExitState.Visible
                    CompositionLocalProvider(LocalPlayingBarsMotion provides barsMotion) {
                        if (destination is AppDestination.Tab) {
                            pageContent()
                        } else {
                            pageKeysSeen += key
                            pageStates.SaveableStateProvider(key, pageContent)
                        }
                    }
                }

                val isDetailVisible = detail != null &&
                    (detail.type == BrowseType.ALBUM ||
                        detail.type == BrowseType.PLAYLIST ||
                        detail.type == BrowseType.ARTIST) &&
                    !isLocalDetail
                val chromePageColor = if (isDetailVisible) {
                    detailPalette.background
                } else {
                    MaterialTheme.colorScheme.background
                }
                TopChromeHost(
                    route = route,
                    detail = detail,
                    isDetailVisible = isDetailVisible,
                    detailListStates = detailListStates,
                    homeListState = homeListState,
                    selectedTab = selectedTab,
                    reduceDynamicBlur = reduceDynamicBlur,
                    glassActive = glassActive,
                    progressiveBlur = progressiveBlur,
                    chromePageColor = chromePageColor,
                    hazeState = hazeState,
                    detailActiveShelf = detailActiveShelf,
                    selectedMoodGenre = selectedMoodGenre,
                    tabs = tabs,
                    replayScrolled = replayScrolled,
                    detailScrolled = detailScrolled,
                    scrolled = scrolled,
                    currentFeed = currentFeed,
                    refreshing = refreshing,
                    currentPull = currentPull,
                    goBack = goBack,
                    searchFocusRequested = searchFocusRequested,
                    onSearchFocusRequestedChange = { searchFocusRequested = it },
                    searchFieldFocus = searchFieldFocus,
                    query = query,
                    viewModel = viewModel,
                    searchSource = searchSource,
                    partyServerStatus = partyServerStatus,
                    updateNotice = updateNotice,
                    onShowUpdateDialog = { showUpdateDialog = true },
                    navigator = navigator,
                    librarySortMenuOpen = librarySortMenuOpen,
                    onLibrarySortMenuOpenChange = { librarySortMenuOpen = it },
                    librarySort = librarySort,
                    isReleaseDetail = isReleaseDetail,
                    isLocalDetail = isLocalDetail,
                    detailSearching = detailSearching,
                    onDetailSearchingChange = { detailSearching = it },
                    onFolderMenuOpen = { folderMenuOpen = true },
                    onSongSortMenuOpen = { songSortMenuOpen = true },
                    openBrowseMenu = openBrowseMenu,
                    downloadIdFor = downloadIdFor,
                    songSort = songSort,
                    account = account,
                    signedIn = signedIn,
                    onShowAccountSelector = { showAccountSelector = true },
                )

                if (!studioFullScreen && !roomFullScreen) BottomFadeScrim(
                    withMiniPlayer = player.song != null,
                    pageColor = chromePageColor,
                    modifier = Modifier.align(Alignment.BottomCenter),
                )

                val floatingBarsHeight = remember { mutableIntStateOf(0) }
                if (!studioFullScreen && !roomFullScreen) FloatingBarsTapGuard(
                    barsHeight = { floatingBarsHeight.intValue },
                    modifier = Modifier.align(Alignment.BottomCenter),
                )

                val onTabSelected: (Int) -> Unit = { index ->
                    navigator.clear()
                    viewModel.closeMoodGenre()
                    selectedTab = index

                    if (index == TAB_SEARCH) {
                        viewModel.onQueryChange("")
                        searchFocusRequested = true
                    }
                }

                val haptics = rememberHaptics()
                val scrollScope = rememberCoroutineScope()
                var scrollJob by remember { mutableStateOf<Job?>(null) }
                /** Scroll the current tab's list back to top when the active tab is tapped (excludes. */
                val onActiveTabTap: () -> Unit = fun() {
                    if (route != null || detail != null || selectedMoodGenre != null) return
                    if (selectedTab == TAB_SEARCH) return
                    haptics.play(Haptic.Select)
                    scrollJob?.cancel()
                    scrollJob = scrollScope.launch {
                        currentListState.scrollToTopEased()
                    }
                }

                val miniArtwork = rememberMiniAutoMixArtwork(player.song, player.queue, player.queueIndex)
                if (studioFullScreen || roomFullScreen) {
                } else if (glassActive) Column(
                    modifier = Modifier
                        .align(Alignment.BottomCenter)
                        .widthIn(max = FLOATING_BAR_MAX_WIDTH)
                        .fillMaxWidth()
                        .onSizeChanged { floatingBarsHeight.intValue = it.height },
                ) {
                    QueueActionNoticeHost(queueNotice)
                    GlassNavBar(
                        tabs = tabs,
                        selectedIndex = selectedTab,
                        onTabSelected = onTabSelected,
                        scrollConnection = navBarScroll,
                        song = player.song,
                        isPlaying = player.isPlaying,
                        isLoading = playPauseBusy,
                        animationsActive = !showNowPlaying,
                        onPlayPause = {
                            togglePlayPause()
                        },
                        onNext = { controller?.seekToNextMediaItem() },
                        onPrevious = { controller?.seekToPrevious() },
                        onExpand = if (reducePlayerMotion) {
                            { showNowPlaying = true }
                        } else {
                            playerSheetMotion::open
                        },
                        controlsLocked = controlsLocked,
                        onBlockedControl = showHostOnlyNotice,
                        dock = activeDock,
                        pull = playerSheetMotion.takeIf { !reducePlayerMotion },
                        modifier = Modifier.fillMaxWidth(),
                        onActiveTabTap = onActiveTabTap,
                        autoMixArtwork = miniArtwork,
                    )
                } else Column(
                    modifier = Modifier
                        .align(Alignment.BottomCenter)
                        .widthIn(max = FLOATING_BAR_MAX_WIDTH)
                        .fillMaxWidth()
                        .onSizeChanged { floatingBarsHeight.intValue = it.height },
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    QueueActionNoticeHost(queueNotice)
                    player.song?.let { song ->
                        MiniPlayer(
                            song = song,
                            isPlaying = player.isPlaying,
                            isLoading = playPauseBusy,
                            animationsActive = !showNowPlaying,
                            hazeState = hazeState,
                            onPlayPause = {
                                togglePlayPause()
                            },
                            onNext = { controller?.seekToNextMediaItem() },
                            onPrevious = { controller?.seekToPrevious() },
                            onExpand = if (reducePlayerMotion) {
                                { showNowPlaying = true }
                            } else {
                                playerSheetMotion::open
                            },
                            controlsLocked = controlsLocked,
                            onBlockedControl = showHostOnlyNotice,
                            dock = activeDock,
                            pull = playerSheetMotion.takeIf { !reducePlayerMotion },
                            modifier = Modifier.fillMaxWidth(),
                            autoMixArtwork = miniArtwork,
                        )
                        Spacer(Modifier.height(8.dp))
                    }
                    FloatingBottomBar(
                        tabs = tabs,
                        selectedIndex = selectedTab,
                        hazeState = hazeState,
                        onTabSelected = onTabSelected,
                        onActiveTabTap = onActiveTabTap,
                    )
                }
            }

        }

        RemoteBannerHost(
            Modifier.align(Alignment.TopCenter),
            enabled = !showUpdateDialog,
        )

        val playerRaised = showNowPlaying && playerSong != null

        Isolated {
            val pageMenuUp =
                (songActions != null && songMenuOrigin == null && !(menuFromPlayer && playerRaised)) ||
                    (browseActions != null && browseMenuOrigin == null && !browseRenameInSheet)
            LaunchedEffect(pageMenuUp, reduceDynamicBlur) {
                if (pageMenuUp && !reduceDynamicBlur && isGlassSupported()) {
                    pageBackdrop.capture()
                } else {
                    delay(SNAPSHOT_RELEASE_DELAY_MS)
                    pageBackdrop.release()
                }
            }
        }

        val songMenuBody: @Composable (Song) -> Unit = { heldSong ->
            val fromPlayer = menuFromPlayer
            val fromQueue = menuFromQueue
            val needsLinks = (!fromPlayer || fromQueue) && heldSong.localUri == null &&
                heldSong.videoId.isNotBlank() &&
                (heldSong.albumId == null || heldSong.artistId == null)
            var menuLinks by remember(heldSong.videoId) { mutableStateOf<Song?>(null) }
            var menuLinksLoading by remember(heldSong.videoId) { mutableStateOf(needsLinks) }
            LaunchedEffect(heldSong.videoId, needsLinks) {
                if (!needsLinks) return@LaunchedEffect
                menuLinksLoading = true
                menuLinks = YtMusicRepository.trackLinks(heldSong.videoId).getOrNull()
                menuLinksLoading = false
            }
            val song = menuLinks?.takeIf { needsLinks && it.videoId == heldSong.videoId }?.let { extra ->
                heldSong.copy(
                    artistId = heldSong.artistId ?: extra.artistId,
                    artists = if (heldSong.artists.size >= extra.artists.size) {
                        heldSong.artists
                    } else {
                        extra.artists
                    },
                    artist = heldSong.artist.ifBlank { extra.artist },
                    albumId = heldSong.albumId ?: extra.albumId,
                    albumName = heldSong.albumName ?: extra.albumName,
                )
            } ?: heldSong
            val share: () -> Unit = {
                val sendIntent = Intent(Intent.ACTION_SEND).apply {
                    type = "text/plain"
                    putExtra(Intent.EXTRA_TEXT, "https://music.youtube.com/watch?v=${song.videoId}")
                }
                context.startActivity(Intent.createChooser(sendIntent, song.title))
                songActions = null
            }
            val openPage: (String, String, String, BrowseType) -> Unit = { id, title, sub, type ->
                songActions = null
                dismissPlayer()
                val art = song.thumbnailUrl.takeUnless { type == BrowseType.ARTIST }
                viewModel.openDetail(id, title, sub, art, type)
            }
            val versionEffectiveSong = surfaceDisplayedSong(
                surface = PlayerSurface.Portrait,
                origin = versionOrigin,
                optimistic = optimisticVersionSong,
                fallback = song,
                convertedAudioId = convertedAudioId,
                convertedVideoId = convertedVideoId,
                keepVideoId = keepVideoId,
                cachedAudioId = YtMusicRepository.cachedAudioVersion(song.videoId)?.videoId,
                cachedVideoId = YtMusicRepository.cachedVideoVersion(song.videoId)?.videoId,
            )
            fun versionAlignmentPending(targetId: String): Boolean =
                AppSettings.smartVersionAlignment.value &&
                    VersionAudioAligner.getCachedOffsetMs(song.videoId, targetId) == null &&
                    YtMusicRepository.versionTimeMap(song.videoId, targetId) == null
            val menuIsAudioVersion = if (versionEffectiveSong !== song) {
                !versionEffectiveSong.isVideo
            } else {
                !song.isVideo && convertedVideoId != song.videoId
            }
            val onToggleVersion: (() -> Unit)? = if (
                controller?.currentMediaItem?.mediaId == song.videoId
            ) {
                toggle@{
                    songActions = null
                    if (partyState.inParty) {
                        showQueueNotice(versionContext.getString(R.string.version_switch_in_party))
                        return@toggle
                    }
                    if (switchingAudioVersion || pendingVersionTargetId != null) return@toggle
                    val c = controller
                    val original = convertedFromVideo
                    val originalAudio = convertedFromAudio
                    when {
                        c == null -> Unit
                        original != null && (
                            convertedAudioId == song.videoId ||
                                convertedAudioId == versionEffectiveSong.videoId ||
                                convertedAudioId == optimisticVersionSong?.videoId
                            ) -> {
                            keepVideoId = original.videoId
                            versionOrigin = PlayerSurface.Portrait
                            pendingVersionSourceId = song.videoId
                            pendingVersionTargetId = original.videoId
                            pendingVersionIsVideo = original.isVideo
                            versionChecking = false
                            if (!versionAlignmentPending(original.videoId)) optimisticVersionSong = original
                            c.swapToVersion(original)
                        }
                        originalAudio != null && (
                            convertedVideoId == song.videoId ||
                                convertedVideoId == versionEffectiveSong.videoId ||
                                convertedVideoId == optimisticVersionSong?.videoId
                            ) -> {
                            versionOrigin = PlayerSurface.Portrait
                            pendingVersionSourceId = song.videoId
                            pendingVersionTargetId = originalAudio.videoId
                            pendingVersionIsVideo = originalAudio.isVideo
                            versionChecking = false
                            if (!versionAlignmentPending(originalAudio.videoId)) optimisticVersionSong = originalAudio
                            c.swapToVersion(originalAudio)
                        }
                        versionEffectiveSong.isVideo || song.isVideo -> {
                            val cached = YtMusicRepository.cachedAudioVersion(song.videoId)
                                ?: YtMusicRepository.cachedAudioVersion(versionEffectiveSong.videoId)
                            if (cached != null && cached.videoId != song.videoId &&
                                !versionAlignmentPending(cached.videoId)
                            ) {
                                versionOrigin = PlayerSurface.Portrait
                                optimisticVersionSong = cached.copy(
                                    isVideoOrigin = true,
                                    queueTier = song.queueTier,
                                    queueEntryId = song.queueEntryId,
                                    radioName = song.radioName,
                                    playbackSource = song.playbackSource,
                                    playbackSourceType = song.playbackSourceType,
                                    playbackSourceId = song.playbackSourceId,
                                )
                            }
                            scope.launch { switchToMusicOnly(song, pauseWhileResolving = false, PlayerSurface.Portrait) }
                        }
                        else -> {
                            val cached = YtMusicRepository.cachedVideoVersion(song.videoId)
                                ?: YtMusicRepository.cachedVideoVersion(versionEffectiveSong.videoId)
                            if (cached != null && cached.videoId != song.videoId &&
                                !versionAlignmentPending(cached.videoId)
                            ) {
                                versionOrigin = PlayerSurface.Portrait
                                optimisticVersionSong = cached.copy(
                                    queueTier = song.queueTier,
                                    queueEntryId = song.queueEntryId,
                                    radioName = song.radioName,
                                    playbackSource = song.playbackSource,
                                    playbackSourceType = song.playbackSourceType,
                                    playbackSourceId = song.playbackSourceId,
                                )
                            }
                            scope.launch { switchToVideo(song, pauseWhileResolving = false, PlayerSurface.Portrait) }
                        }
                    }
                }
            } else {
                null
            }
            LaunchedEffect(song.videoId) { viewModel.loadSongMenu(song.videoId) }
            val editable = viewModel.editablePlaylist(detail?.browseId)
                ?.takeIf { !fromPlayer && song.setVideoId != null }
            val automixOn by AppSettings.smartFadeEnabled.collectAsStateWithLifecycle()
            remember(context) { AmbientPreferences.isEnabled(context) }
            val ambientOn by AmbientPreferences.enabled.collectAsStateWithLifecycle()
            remember(context) { FloatingLyricsPreferences.isEnabled(context) }
            val floatingOn by
                FloatingLyricsPreferences.enabled.collectAsStateWithLifecycle()
            var showAmbientGuide by remember { mutableStateOf(false) }
            var ambientGuideAwaitingReturn by remember { mutableStateOf(false) }
            var ambientGuideTick by remember { mutableStateOf(0) }
            val ambientLifecycleOwner = LocalLifecycleOwner.current
            DisposableEffect(ambientLifecycleOwner, context) {
                val observer = LifecycleEventObserver { _, event ->
                    if (event == Lifecycle.Event.ON_RESUME &&
                        ambientGuideAwaitingReturn
                    ) {
                        ambientGuideAwaitingReturn = false
                        ambientGuideTick++
                        if (AmbientPreferences.isEnabled(context)) {
                            showAmbientGuide = true
                        }
                    }
                }
                ambientLifecycleOwner.lifecycle.addObserver(observer)
                onDispose {
                    ambientLifecycleOwner.lifecycle.removeObserver(observer)
                }
            }
            if (showAmbientGuide) {
                val ambientBlocked = remember(ambientGuideTick) {
                    AmbientFullScreen.blocked(context)
                }
                val ambientAccessibility = remember(ambientGuideTick) {
                    AmbientLockWatcher.isServiceEnabled(context)
                }
                val ambientNotifications = remember(ambientGuideTick) {
                    AmbientNotifications.isAccessEnabled(context)
                }
                val ambientAlerts = ambientBlocked ==
                    AmbientFullScreen.Blocked.NONE ||
                    ambientBlocked ==
                    AmbientFullScreen.Blocked.FULL_SCREEN_NOT_ALLOWED
                val ambientFullScreen = ambientBlocked !=
                    AmbientFullScreen.Blocked.FULL_SCREEN_NOT_ALLOWED &&
                    AmbientFullScreen.canUse(context)
                AmbientPermissionPopup(
                    blocked = ambientBlocked,
                    fullScreenGranted = ambientFullScreen,
                    onOpenSettings = {
                        val intent = when {
                            !ambientAlerts ->
                                AmbientFullScreen.channelSettingsIntent(context)
                            !ambientFullScreen ->
                                AmbientFullScreen.settingsIntent(context)
                                    ?: AmbientFullScreen
                                        .channelSettingsIntent(context)
                            else -> null
                        }
                        if (intent == null) {
                            showAmbientGuide = false
                            ambientGuideAwaitingReturn = false
                            songActions = null
                        } else {
                            showAmbientGuide = false
                            ambientGuideAwaitingReturn = true
                            val opened = runCatching {
                                context.startActivity(intent)
                            }.isSuccess
                            if (!opened) {
                                ambientGuideAwaitingReturn = false
                                showAmbientGuide = true
                            }
                        }
                    },
                    onDismiss = {
                        showAmbientGuide = false
                        ambientGuideAwaitingReturn = false
                    },
                )
            }
            val cacheVersion by AudioCache.contentsChanged.collectAsStateWithLifecycle()
            val inCache by produceState(false, song.videoId, cacheVersion) {
                value = song.localUri == null &&
                    withContext(Dispatchers.IO) { AudioCache.holds(song.videoId) }
            }
            SongActionsMenu(
                song = song,
                fromQueue = fromQueue,
                signedIn = signedIn,
                likeStatus = likeStatusOf(song),
                onPlayNext = { playNext(song); songActions = null },
                onAddToQueue = { addToQueue(song); songActions = null },
                onStartRadio = { startRadio(song); songActions = null },
                onDownload = {
                    if (!fromPlayer && detail?.browseId == CACHE_FOLDER_BROWSE_ID) {
                        downloadFromCache(listOf(song))
                    } else {
                        downloadSong(song)
                    }
                },
                onUploadToWebDav =
                    if (com.lilybloom.music.data.webdav.WebDavConfig.isConfigured(webdavUrl) &&
                        com.lilybloom.music.data.webdav.WebDavUploads.isUploadable(song)
                    ) {
                        {
                            songActions = null
                            uploadToWebDav(listOf(song))
                        }
                    } else {
                        null
                    },
                onToggleLike = { commands.toggleLike(song) },
                onToggleDislike = {
                    val previousStatus = viewModel.toggleDislike(song.videoId)
                    if (
                        previousStatus != null &&
                        shouldSkipAfterDislike(
                            previousStatus = previousStatus,
                            targetVideoId = song.videoId,
                            currentVideoId = player.song?.videoId,
                        )
                    ) {
                        controller?.seekToNextMediaItem()
                    }
                },
                onAddToPlaylist = {
                    songActions = null
                    if (song.localUri != null && (song.videoId.startsWith("content://") || song.videoId.startsWith("file://"))) {
                        offlinePlaylistTarget = song
                    } else {
                        viewModel.loadPlaylists()
                        playlistTarget = song
                    }
                },
                onRemoveFromPlaylist = editable?.let {
                    {
                        songActions = null
                        viewModel.removeFromPlaylist(it.browseId, song)
                    }
                } ?: detail?.browseId
                    ?.takeIf { !fromPlayer && song.localUri != null && OfflinePlaylists.isOfflinePlaylist(it) }
                    ?.let { id ->
                        {
                            songActions = null
                            OfflinePlaylists.remove(id, song)
                        }
                    } ?: detail?.browseId
                    ?.takeIf { id -> !fromPlayer && localPlaylists.any { it.browseId == id } }
                    ?.let { id ->
                        {
                            songActions = null
                            com.lilybloom.music.data.spotify.LocalPlaylistStore.removeSong(id, song)
                            viewModel.reloadLocalDetail(id)
                        }
                    },
                onRemoveFromCache = if (inCache) {
                    {
                        songActions = null
                        removeFromCache(listOf(song))
                    }
                } else {
                    null
                },
                onRemoveFromHistory = song.feedbackToken?.takeIf { menuFromHistory }?.let { token ->
                    {
                        songActions = null
                        viewModel.removeFromHistory(token, onFailure = {
                            Toast.makeText(context, R.string.remove_from_history_failed, Toast.LENGTH_SHORT).show()
                        })
                    }
                },
                onOpenAlbum = { id ->
                    openPage(
                        id,
                        song.albumName ?: song.title,
                        song.artist,
                        BrowseType.ALBUM,
                    )
                },
                onOpenArtist = { credited ->
                    if (credited.size > 1) {
                        songActions = null
                        artistPickerTarget = song
                    } else {
                        credited.firstOrNull()?.let { only ->
                            only.browseId?.let { id ->
                                openPage(id, only.name, context.getString(R.string.artist), BrowseType.ARTIST)
                            }
                        }
                    }
                },
                resolvingLinks = if (fromPlayer && !fromQueue) linksLoading else needsLinks && menuLinksLoading,
                showSleepTimer = fromPlayer && !fromQueue,
                onRollbackToOriginal = if (fromPlayer &&
                    song.hasYouTubeOriginal() &&
                    song.localUri == null &&
                    song.videoId !in pinnedToOriginal &&
                    !playingYouTubesOwn(song.videoId, controller) &&
                    controller?.currentMediaItem?.mediaId == song.videoId
                ) {
                    {
                        controller?.revertToOriginal()
                        songActions = null
                    }
                } else {
                    null
                },
                onUpgradeQuality = if (fromPlayer &&
                    (
                        song.videoId in pinnedToOriginal ||
                            playingYouTubesOwn(song.videoId, controller)
                        ) &&
                    song.localUri == null &&
                    controller?.currentMediaItem?.mediaId == song.videoId
                ) {
                    {
                        controller.upgradeQuality()
                        songActions = null
                    }
                } else {
                    null
                },
                upgradeQualityInProgress = fromPlayer && song.videoId in qualityUpgradesInFlight,
                onToggleAudioVersion = onToggleVersion,
                isAudioVersion = menuIsAudioVersion,
                audioVersionMissing = song.videoId in missingVersions,
                onShare = share.takeIf { song.videoId.isNotBlank() },
                onCopyLog = if (fromPlayer && !fromQueue) {
                    {
                        songActions = null
                        scope.launch {
                            val text = TrackLog.forTrack(song, NerdStats.current.value)
                            clipboard.setText(AnnotatedString(text))
                            Toast.makeText(
                                context,
                                context.resources.getQuantityString(
                                    R.plurals.log_copied_line_count,
                                    text.lineSequence().count(),
                                    text.lineSequence().count(),
                                ),
                                Toast.LENGTH_SHORT,
                            ).show()
                        }
                    }
                } else {
                    null
                },
                onLyricsOffset = if (fromPlayer && !fromQueue) {
                    {
                        songActions = null
                        showLyricsOffset = true
                    }
                } else {
                    null
                },
                onOpenEqualizer = if (fromPlayer && !fromQueue) {
                    {
                        songActions = null
                        dismissPlayer()
                        navigator.push(AppRoute.Equalizer)
                    }
                } else {
                    null
                },
                onOpenPoster = if (fromPlayer && !fromQueue) {
                    {
                        songActions = null
                        dismissPlayer()
                        navigator.push(AppRoute.Poster(song))
                        viewModel.loadHistory()
                    }
                } else {
                    null
                },
                onOpenLyricVideo = if (fromPlayer && !fromQueue) {
                    {
                        songActions = null
                        val durationMs = controller?.duration?.takeIf { it > 0L }
                            ?: song.durationMillis()
                        val positionMs = controller?.currentPosition?.coerceAtLeast(0L) ?: 0L
                        dismissPlayer()
                        openLyricVideoStudio(song, durationMs, positionMs)
                    }
                } else {
                    null
                },
                onAutomixOverview = if (fromPlayer && !fromQueue && automixOn) {
                    {
                        songActions = null
                        MixViewRequest.open = true
                    }
                } else {
                    null
                },
                ambientEnabled = if (fromPlayer && !fromQueue) ambientOn else null,
                onToggleAmbient = if (fromPlayer && !fromQueue) {
                    {
                        val turningOn = !ambientOn
                        AmbientPreferences.setEnabled(context, turningOn)
                        MediaWidget.refresh(context)
                        if (turningOn) {
                            AmbientFullScreen.ensureChannel(context)
                            val blockedNow = AmbientFullScreen.blocked(context)
                            val alertsNow = blockedNow ==
                                AmbientFullScreen.Blocked.NONE ||
                                blockedNow == AmbientFullScreen.Blocked
                                    .FULL_SCREEN_NOT_ALLOWED
                            val fullScreenNow = blockedNow !=
                                AmbientFullScreen.Blocked
                                    .FULL_SCREEN_NOT_ALLOWED &&
                                AmbientFullScreen.canUse(context)
                            if (!alertsNow || !fullScreenNow) {
                                ambientGuideTick++
                                showAmbientGuide = true
                            }
                        } else {
                            AmbientFullScreen.cancel(context)
                        }
                    }
                } else {
                    null
                },
                floatingEnabled = if (fromPlayer && !fromQueue) floatingOn else null,
                onToggleFloating = if (fromPlayer && !fromQueue) {
                    {
                        val result = FloatingLyricsController.toggle(context)
                        if (result == FloatingToggleResult.NEEDS_PERMISSION) {
                            FloatingGuideRequest.request()
                        }
                    }
                } else {
                    null
                },
            )
        }
        // ---- Now Playing ----
        if (playerRaised) {
            val keepScreenOn by AppSettings.keepScreenOn.collectAsStateWithLifecycle()
            val sheetDensity = LocalDensity.current
            val confirmSheetValue: (SheetValue) -> Boolean = { value ->
                if (value == SheetValue.Hidden && !reducePlayerMotion) {
                    playerSheetMotion.close()
                    false
                } else {
                    true
                }
            }
            val nowPlayingSheetState = rememberSaveable(
                saver = SheetState.Saver(
                    skipPartiallyExpanded = true,
                    confirmValueChange = confirmSheetValue,
                    density = sheetDensity,
                    skipHiddenState = false,
                ),
            ) {
                SheetState(
                    skipPartiallyExpanded = true,
                    density = sheetDensity,
                    initialValue = if (playerSheetMotion.holding) SheetValue.Expanded else SheetValue.Hidden,
                    confirmValueChange = confirmSheetValue,
                )
            }
            DisposableEffect(nowPlayingSheetState) {
                playerSheetMotion.sheet = nowPlayingSheetState
                playerDock.sheetOffset = playerSheetMotion::position
                onDispose {
                    playerDock.sheetOffset = null
                    playerSheetMotion.onSheetGone()
                }
            }
            ModalBottomSheet(
                onDismissRequest = { showNowPlaying = false },
                sheetState = nowPlayingSheetState,
                scrimColor = if (reducePlayerMotion) BottomSheetDefaults.ScrimColor else Color.Transparent,
                shape = PlayerSheetShape,
                containerColor = Color.Transparent,
                dragHandle = null,
                contentWindowInsets = { WindowInsets(0, 0, 0, 0) },
                sheetMaxWidth = Dp.Unspecified,
                properties = ModalBottomSheetProperties(shouldDismissOnBackPress = reducePlayerMotion),
            ) {
                val playerView = LocalView.current
                DisposableEffect(playerView, keepScreenOn) {
                    playerView.keepScreenOn = keepScreenOn
                    onDispose { playerView.keepScreenOn = false }
                }
                BackHandler(enabled = !reducePlayerMotion) { playerSheetMotion.close() }
                val sheetWindow = (LocalView.current.parent as? DialogWindowProvider)?.window
                DacVolumeKeys()
                DisposableEffect(sheetWindow, reducePlayerMotion) {
                    if (!reducePlayerMotion) playerSheetMotion.attachWindow(sheetWindow)
                    onDispose { }
                }
                val playerMenuHaze = remember { HazeState() }
                Box(
                    Modifier
                        .offset { IntOffset(0, playerSheetMotion.contentOffsetPx()) }
                        .drawBehind {
                            val open = playerDock.openFraction()
                            if (!reducePlayerMotion && open > 0f && !(open >= 1f && playerDock.attached)) {
                                val top = playerSheetMotion.position().takeUnless { it.isNaN() } ?: 0f
                                drawRect(
                                    color = Color.Black.copy(alpha = PLAYER_SCRIM_ALPHA * open),
                                    topLeft = Offset(0f, -top.toInt().toFloat()),
                                    size = Size(size.width, size.height),
                                )
                            }
                        }
                        .guardSheetFromContentTouches(nowPlayingSheetState)
                        .onSizeChanged {
                            playerDock.sheetTravel = it.height.toFloat()
                            playerSheetMotion.laidOut = true
                        },
                ) {
                    val playerMenuUp = songActions != null && songMenuOrigin == null && menuFromPlayer
                    LaunchedEffect(playerMenuUp, reduceDynamicBlur) {
                        if (!playerMenuUp || reduceDynamicBlur) {
                            delay(SNAPSHOT_RELEASE_DELAY_MS)
                            playerBackdrop.release()
                        }
                    }
                    Box(
                        when {
                            reduceDynamicBlur -> Modifier
                            playerLiveCanvas -> Modifier.layerBackdrop(livePlayerBackdrop)
                            else -> Modifier.snapshotBackdropSource(playerBackdrop)
                        }.then(
                            if (reduceDynamicBlur) Modifier else Modifier.hazeSource(playerMenuHaze),
                        ),
                    ) {
                        CompositionLocalProvider(LocalPlayerDock provides activeDock) {
                            nowPlaying(playerSong)
                        }
                    }
                    IosMenuPopover(
                        item = songActions?.takeIf { songMenuOrigin == null && menuFromPlayer },
                        anchor = songMenuAnchor,
                        onDismiss = { songActions = null },
                        backdrop = if (playerLiveCanvas) livePlayerBackdrop else playerBackdrop,
                    ) { song ->
                        songMenuBody(song)
                    }
                    HeldContextMenu(
                        item = songActions?.takeIf { menuFromPlayer },
                        held = songMenuOrigin,
                        hazeState = playerMenuHaze,
                        inPlayerSheet = true,
                        preview = if (menuFromQueue) {
                            { song -> com.lilybloom.music.ui.player.QueueSongPreview(song) }
                        } else null,
                        onDismiss = { songActions = null },
                        onPreviewClick = { song ->
                            song.albumId?.let { id ->
                                songActions = null
                                dismissPlayer()
                                viewModel.openDetail(id, song.albumName ?: song.title, song.artist, song.thumbnailUrl, BrowseType.ALBUM)
                            }
                        },
                    ) { song ->
                        songMenuBody(song)
                    }
                }
            }
        }

        replayStory?.let { start ->
            replay.summary?.takeUnless { it.isEmpty }?.let { summary ->
                ReplayStories(
                    summary = summary,
                    start = start,
                    onClose = { replayStory = null },
                    onShare = { card ->
                        replaySharePage = card
                        showReplayShare = true
                    },
                    paused = showReplayShare,
                )
            }
        }

        // ---- Share the Replay ----
        if (showReplayShare) {
            replay.summary?.takeUnless { it.isEmpty }?.let { summary ->
                ModalBottomSheet(
                    onDismissRequest = { showReplayShare = false },
                    sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
                    containerColor = MaterialTheme.colorScheme.background,
                ) {
                    ReplayShareSheet(
                        summary = summary,
                        holder = account?.name.orEmpty(),
                        memberSince = replay.memberSince,
                        page = replaySharePage,
                        onDismiss = { showReplayShare = false },
                    )
                }
            }
        }

        com.lilybloom.music.ui.replay.year.ReplayYearHost(
            year = replayYear,
            open = yearStoryOpen,
            onClose = { yearStoryOpen = false },
        )

        Isolated {
            HeldContextMenu(
                item = songActions?.takeUnless { menuFromPlayer && playerRaised },
                held = songMenuOrigin,
                hazeState = hazeState,
                onDismiss = { songActions = null },
                preview = if (menuFromQueue) {
                    { song -> com.lilybloom.music.ui.player.QueueSongPreview(song) }
                } else null,
                onPreviewClick = { song ->
                    song.albumId?.let { id ->
                        songActions = null
                        dismissPlayer()
                        viewModel.openDetail(id, song.albumName ?: song.title, song.artist, song.thumbnailUrl, BrowseType.ALBUM)
                    }
                },
            ) { song ->
                songMenuBody(song)
            }
            LaunchedEffect(playerRaised) {
                if (!playerRaised && menuFromPlayer) songActions = null
            }
            IosMenuPopover(
                item = songActions?.takeIf { songMenuOrigin == null && !(menuFromPlayer && playerRaised) },
                anchor = songMenuAnchor,
                onDismiss = { songActions = null },
                backdrop = pageBackdrop,
                hazeState = hazeState,
            ) { song ->
                songMenuBody(song)
            }
            LaunchedEffect(songActions == null) {
                if (songActions == null) {
                    songMenuOrigin = null
                    songMenuAnchor = null
                    menuFromQueue = false
                    menuFromHistory = false
                }
            }
        }

        queuePlaylistSongs?.let { targets ->
            val completion = queuePlaylistCompletion
            val finish: (Boolean) -> Unit = { completed ->
                completion?.complete(completed)
                if (queuePlaylistCompletion === completion) queuePlaylistSongs = null
            }
            key(completion) {
                QueuePlaylistPicker(
                    songs = targets,
                    viewModel = viewModel,
                    onNotice = { message -> Toast.makeText(context, message, Toast.LENGTH_LONG).show() },
                    onComplete = { finish(true) },
                    onDismiss = { finish(false) },
                )
            }
        }

        artistPickerTarget?.let { target ->
            ArtistPickerDialog(
                song = target,
                artists = target.openableArtists(),
                onDismiss = { artistPickerTarget = null },
                onPick = { artist ->
                    artistPickerTarget = null
                    artist.browseId?.let { id ->
                        dismissPlayer()
                        viewModel.openDetail(
                            browseId = id,
                            title = artist.name,
                            subtitle = context.getString(R.string.artist),
                            thumbnailUrl = null,
                            type = BrowseType.ARTIST,
                        )
                    }
                },
            )
        }

        if (playlistTarget != null || creatingPlaylist) {
            val target = playlistTarget
            val dismiss = {
                playlistTarget = null
                creatingPlaylist = false
            }
            PlaylistPickerSheet(
                playlists = playlists,
                loading = playlistsLoading,
                song = target,
                startCreating = target == null,
                onDismiss = dismiss,
                onAdd = { picked ->
                    target?.let { song ->
                        viewModel.addToPlaylists(picked, song) { added, alreadyThere, failed ->
                            showQueueNotice(
                                when {
                                    added > 1 -> context.resources.getQuantityString(
                                        R.plurals.added_to_playlists_notice, added, added,
                                    )
                                    added == 1 -> context.getString(R.string.song_added_to_playlist)
                                    alreadyThere > 0 && failed == 0 ->
                                        context.getString(R.string.song_already_in_playlist)
                                    else -> context.getString(R.string.failed)
                                },
                            )
                        }
                    }
                },
                onCreate = { title, privacy ->
                    viewModel.createPlaylist(title, privacy, target)
                },
            )
        }

        albumPlaylistTarget?.let { target ->
            PlaylistPickerSheet(
                playlists = playlists,
                loading = playlistsLoading,
                song = target.songs.firstOrNull(),
                headerTitle = target.title,
                onDismiss = { albumPlaylistTarget = null },
                onAdd = { picked ->
                    viewModel.addSongsToPlaylists(picked, target.songs) { added, alreadyThere, failed ->
                        showQueueNotice(
                            when {
                                added > 0 -> context.getString(R.string.song_added_to_playlist)
                                alreadyThere > 0 && failed == 0 -> context.getString(R.string.song_already_in_playlist)
                                else -> context.getString(R.string.failed)
                            },
                        )
                    }
                },
                onCreate = { title, privacy ->
                    viewModel.createPlaylistWithVideoIds(
                        title = title,
                        privacy = privacy,
                        videoIds = target.songs.map { it.videoId },
                        songs = target.songs,
                    )
                },
            )
        }

        if (offlinePlaylistTarget != null || creatingOfflinePlaylist) {
            val target = offlinePlaylistTarget
            val dismiss = {
                offlinePlaylistTarget = null
                creatingOfflinePlaylist = false
            }
            val choices = remember(offlinePlaylists) {
                offlinePlaylists.map { playlist ->
                    UserPlaylist(
                        playlistId = playlist.id,
                        title = playlist.title,
                        subtitle = context.resources.getQuantityString(
                            R.plurals.song_count_plural,
                            playlist.songs.size,
                            playlist.songs.size,
                        ),
                        thumbnailUrl = playlist.songs.firstNotNullOfOrNull { it.thumbnailUrl }
                            .takeUnless { playlist.isLiked },
                    )
                }
            }
            PlaylistPickerSheet(
                playlists = choices,
                loading = false,
                song = target,
                startCreating = target == null,
                offline = true,
                onDismiss = dismiss,
                onAdd = { picked ->
                    target?.let { song ->
                        val result = OfflinePlaylists.add(picked.mapTo(HashSet()) { it.playlistId }, listOf(song))
                        showQueueNotice(
                            when {
                                result.added > 1 -> context.resources.getQuantityString(
                                    R.plurals.added_to_playlists_notice, result.added, result.added,
                                )
                                result.added == 1 -> context.getString(R.string.song_added_to_playlist)
                                result.alreadyThere > 0 -> context.getString(R.string.song_already_in_playlist)
                                else -> context.getString(R.string.failed)
                            },
                        )
                    }
                },
                onCreate = { title, _ ->
                    OfflinePlaylists.create(title, listOfNotNull(target))
                    if (target != null) showQueueNotice(context.getString(R.string.song_added_to_playlist))
                },
            )
        }

        if (showSpotifyImportDialog) {
            BackHandler { showSpotifyImportDialog = false }
            SpotifyImportAlert(
                hazeState = hazeState,
                signedIn = signedIn,
                onImported = { title, privacy, songs ->
                    viewModel.createPlaylistWithVideoIds(
                        title,
                        privacy,
                        songs.map { it.videoId },
                        songs,
                    ) { browseId, pTitle, savedLocally ->
                        showQueueNotice(
                            context.getString(
                                if (savedLocally && signedIn) R.string.spotify_import_local_fallback
                                else R.string.spotify_import_done,
                                pTitle,
                            ),
                        )
                        browseId?.let { id ->
                            viewModel.openDetail(id, pTitle, "${songs.size} songs", songs.firstOrNull()?.thumbnailUrl)
                        }
                    }
                },
                onDismiss = { showSpotifyImportDialog = false },
            )
        }

        val browseMenuBody: @Composable (BrowseTarget) -> Unit = { target ->
            val act: ((List<Song>) -> Unit) -> () -> Unit = { action ->
                {
                    browseActions = null
                    withBrowseSongs(target, action)
                }
            }
            LaunchedEffect(target.browseId) {
                viewModel.resolvePlaylistOwnership(target.browseId)
            }
            val ownedPlaylists by viewModel.playlistOwned.collectAsStateWithLifecycle()
            val playlist = target.browseId
                ?.takeIf { signedIn && ownedPlaylists[it] == true }
                ?.let { id -> playlists.firstOrNull { it.browseId == id } }
            val remote = target.browseId?.startsWith("local:") == false
            val downloadable = remote ||
                target.browseId?.startsWith("local:playlist:sp_local_") == true
            val pinnedPlaylists by AppSettings.pinnedPlaylists.collectAsStateWithLifecycle()
            val pinnableId = target.browseId?.takeIf {
                target.type == BrowseType.PLAYLIST &&
                    !it.startsWith(OfflinePlaylists.PREFIX) && !it.startsWith(LocalGroups.PREFIX)
            }
            val offlineEditable = OfflinePlaylists.get(target.browseId)?.takeUnless { it.isLiked }
            val importEditable = localPlaylists.firstOrNull { it.browseId == target.browseId }
            BrowseActionsMenu(
                target = target.copy(
                    playlist = playlist ?: offlineEditable?.let {
                        UserPlaylist(playlistId = it.id, title = it.title, subtitle = "", thumbnailUrl = null)
                    } ?: importEditable?.let {
                        UserPlaylist(playlistId = it.id, title = it.title, subtitle = "", thumbnailUrl = null)
                    },
                ),
                onRenameInSheet = {
                    browseRenameInSheet = true
                    browseMenuOrigin = null
                },
                startRenaming = browseRenameInSheet,
                onPlayNext = act(playSongsNext),
                onAddToQueue = act(addSongsToQueue),
                onPlay = act { songs ->
                    QueueShuffle.disableForNextQueue()
                    play(songs, 0)
                }.takeIf { target.fromCard },
                onShuffle = act { songs ->
                    QueueShuffle.enableForNextQueue()
                    play(songs, songs.indices.random())
                }.takeIf { target.fromCard },
                onAddToPlaylists = if (target.type == BrowseType.ALBUM && target.browseId != null && signedIn) {
                    {
                        browseActions = null
                        viewModel.loadPlaylists()
                        withBrowseSongs(target) { songs ->
                            if (songs.isNotEmpty()) albumPlaylistTarget = target.copy(songs = songs)
                        }
                    }
                } else {
                    null
                },
                onOpen = target.browseId
                    ?.takeIf { target.fromCard }
                    ?.let { id ->
                        {
                            browseActions = null
                            viewModel.openDetail(
                                browseId = id,
                                title = target.title,
                                subtitle = target.subtitle,
                                thumbnailUrl = target.thumbnailUrl,
                                type = target.type,
                            )
                        }
                    },
                onDownloadAll = act { songs ->
                    startDownload(
                        songs,
                        target.browseId
                            ?.takeIf { target.type != BrowseType.ARTIST }
                            ?.let { id ->
                                DownloadTarget(
                                    id = id,
                                    title = target.title,
                                    subtitle = target.subtitle,
                                    thumbnailUrl = target.thumbnailUrl,
                                    playlist = target.type == BrowseType.PLAYLIST,
                                )
                            },
                    )
                }.takeIf { downloadable },
                onShare = target.browseId
                    ?.takeIf { remote && (target.type == BrowseType.ALBUM || target.type == BrowseType.PLAYLIST) }
                    ?.let { id ->
                        {
                            val url = if (target.type == BrowseType.PLAYLIST) {
                                "https://music.youtube.com/playlist?list=${id.removePrefix("VL")}"
                            } else {
                                "https://music.youtube.com/browse/$id"
                            }
                            val sendIntent = Intent(Intent.ACTION_SEND).apply {
                                type = "text/plain"
                                putExtra(Intent.EXTRA_TEXT, url)
                            }
                            context.startActivity(Intent.createChooser(sendIntent, target.title))
                            browseActions = null
                        }
                    },
                isPinned = pinnableId != null && pinnableId in pinnedPlaylists,
                onTogglePin = pinnableId?.let { id ->
                    {
                        val nowPinned = AppSettings.togglePinnedPlaylist(id)
                        if (!nowPinned && id !in pinnedPlaylists) {
                            Toast.makeText(
                                context,
                                context.getString(
                                    R.string.pinned_playlist_limit,
                                    AppSettings.MAX_PINNED_PLAYLISTS,
                                ),
                                Toast.LENGTH_SHORT,
                            ).show()
                        }
                        browseActions = null
                    }
                },
                onRename = playlist?.let { p ->
                    { name: String ->
                        browseActions = null
                        viewModel.renamePlaylist(p, name)
                    }
                } ?: offlineEditable?.let { p ->
                    { name: String ->
                        browseActions = null
                        OfflinePlaylists.rename(p.browseId, name)
                        viewModel.retitleDetail(p.browseId, name.trim())
                    }
                } ?: importEditable?.let { p ->
                    { name: String ->
                        browseActions = null
                        com.lilybloom.music.data.spotify.LocalPlaylistStore.renamePlaylist(p.browseId, name.trim())
                        viewModel.retitleDetail(p.browseId, name.trim())
                    }
                },
                onReorder = playlist?.let { p ->
                    {
                        browseActions = null
                        if (detail?.browseId != p.browseId) {
                            viewModel.openDetail(
                                browseId = p.browseId,
                                title = p.title,
                                subtitle = p.subtitle,
                                thumbnailUrl = p.thumbnailUrl,
                                type = BrowseType.PLAYLIST,
                            )
                        }
                        detailSearching = false
                        reorderTarget = p
                        reorderEntries = UiState.Loading
                        reorderSaving = false
                        viewModel.loadPlaylistEntries(p) { result ->
                            if (reorderTarget != p) return@loadPlaylistEntries
                            reorderEntries = result.fold(
                                onSuccess = { UiState.Success(it) },
                                onFailure = { UiState.Error(context.getString(R.string.failed)) },
                            )
                        }
                    }
                },
                onChangeCover = target.browseId
                    ?.takeIf { playlist != null || offlineEditable != null || importEditable != null }
                    ?.let { browseId ->
                        {
                            browseActions = null
                            coverTarget = PlaylistCoverTarget(
                                rawId = browseId,
                                title = target.title,
                                fallbackThumbnailUrl = target.thumbnailUrl,
                            )
                        }
                    },
                onDelete = playlist?.let { p ->
                    {
                        browseActions = null
                        viewModel.deletePlaylist(p)
                        scope.launch { PlaylistCoverStore.reset(context, p.browseId) }
                    }
                } ?: offlineEditable?.let { p ->
                    {
                        browseActions = null
                        if (detail?.browseId == p.browseId) viewModel.closeDetail()
                        OfflinePlaylists.delete(p.browseId)
                        scope.launch { PlaylistCoverStore.reset(context, p.browseId) }
                    }
                } ?: importEditable?.let { p ->
                    {
                        browseActions = null
                        if (detail?.browseId == p.browseId) viewModel.closeDetail()
                        com.lilybloom.music.data.spotify.LocalPlaylistStore.deletePlaylist(p.browseId)
                        scope.launch { PlaylistCoverStore.reset(context, p.browseId) }
                    }
                },
                onDeleteDownload = target.downloadId?.let { id ->
                    {
                        browseActions = null
                        scope.launch { Downloads.deleteCollection(context, id) }
                    }
                },
            )
        }
        Isolated {
            browseActions?.takeIf { browseRenameInSheet }?.let { target ->
                ModalBottomSheet(
                    onDismissRequest = { browseActions = null },
                    containerColor = MaterialTheme.colorScheme.background,
                ) {
                    browseMenuBody(target)
                }
            }
            HeldContextMenu(
                item = browseActions,
                held = browseMenuOrigin,
                hazeState = hazeState,
                onDismiss = { browseActions = null },
                onPreviewClick = { target ->
                    target.browseId?.let { id ->
                        browseActions = null
                        viewModel.openDetail(
                            browseId = id,
                            title = target.title,
                            subtitle = target.subtitle,
                            thumbnailUrl = target.thumbnailUrl,
                            type = target.type,
                        )
                    }
                },
            ) { target ->
                browseMenuBody(target)
            }
            IosMenuPopover(
                item = browseActions?.takeIf { browseMenuOrigin == null && !browseRenameInSheet },
                anchor = browseMenuAnchor,
                onDismiss = { browseActions = null },
                backdrop = pageBackdrop,
                hazeState = hazeState,
            ) { target ->
                browseMenuBody(target)
            }
            LaunchedEffect(browseActions == null) {
                if (browseActions == null) {
                    browseMenuOrigin = null
                    browseMenuAnchor = null
                    browseRenameInSheet = false
                }
            }
        }

        libraryCardMenu?.let { item ->
            val shape = RoundedCornerShape(24.dp)
            Dialog(onDismissRequest = { libraryCardMenu = null }) {
                Column(
                    Modifier
                        .width(300.dp)
                        .then(
                            if (LocalLiquidGlassEnabled.current) Modifier.liquidGlass(shape)
                            else Modifier.background(MaterialTheme.colorScheme.surface, shape),
                        )
                        .padding(10.dp),
                ) {
                    Text(
                        text = item.title,
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.SemiBold,
                        color = MaterialTheme.colorScheme.onSurface,
                        modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp),
                    )
                    Text(
                        text = stringResource(R.string.change_image),
                        style = MaterialTheme.typography.bodyLarge,
                        color = MaterialTheme.colorScheme.onSurface,
                        modifier = Modifier.fillMaxWidth().clickable {
                            libraryCardMenu = null
                            coverTarget = PlaylistCoverTarget(
                                rawId = item.browseId.orEmpty(),
                                title = item.title,
                                fallbackThumbnailUrl = null,
                                heading = context.getString(R.string.library_card_image),
                            )
                        }.padding(horizontal = 14.dp, vertical = 13.dp),
                    )
                    if (PlaylistCoverStore.hasCover(item.browseId)) {
                        Text(
                            text = stringResource(R.string.use_default_cover),
                            style = MaterialTheme.typography.bodyLarge,
                            color = MaterialTheme.colorScheme.onSurface,
                            modifier = Modifier.fillMaxWidth().clickable {
                                libraryCardMenu = null
                                scope.launch {
                                    PlaylistCoverStore.reset(context, item.browseId)
                                    showQueueNotice(context.getString(R.string.playlist_cover_reset))
                                }
                            }.padding(horizontal = 14.dp, vertical = 13.dp),
                        )
                    }
                }
            }
        }

        coverTarget?.let { target ->
            PlaylistCoverFlow(
                target = target,
                onDismiss = { coverTarget = null },
                onNotice = showQueueNotice,
            )
        }

        RootOverlaysHost(
            onboardingShown = onboardingShown,
            signedIn = signedIn,
            account = account,
            webSession = webSession,
            onWebSessionChange = { webSession = it },
            googleAccounts = googleAccounts,
            activeAccountId = activeAccountId,
            viewModel = viewModel,
            navigator = navigator,
            onSelectedTabChange = { selectedTab = it },
            showUpdateDialog = showUpdateDialog,
            onShowUpdateDialogChange = { showUpdateDialog = it },
            onboardingComplete = onboardingComplete,
            updateNotice = updateNotice,
            hazeState = hazeState,
            showLyricsSources = showLyricsSources,
            onShowLyricsSourcesChange = { showLyricsSources = it },
            showHomeLayoutEditor = showHomeLayoutEditor,
            onShowHomeLayoutEditorChange = { showHomeLayoutEditor = it },
            visibleHomeState = visibleHomeState,
            hideTopPicks = hideTopPicks,
            hideHomeMoods = hideHomeMoods,
            songSortMenuOpen = songSortMenuOpen,
            onSongSortMenuOpenChange = { songSortMenuOpen = it },
            songSort = songSort,
            detail = detail,
            folderMenuOpen = folderMenuOpen,
            onFolderMenuOpenChange = { folderMenuOpen = it },
            folderSortOf = folderSortOf,
            folderViewTypeOf = folderViewTypeOf,
            showAccountSelector = showAccountSelector,
            onShowAccountSelectorChange = { showAccountSelector = it },
            activeProfileId = activeProfileId,
            showAppLanguage = showAppLanguage,
            onShowAppLanguageChange = { showAppLanguage = it },
            showTranslationLanguage = showTranslationLanguage,
            onShowTranslationLanguageChange = { showTranslationLanguage = it },
            showListenBrainzLogin = showListenBrainzLogin,
            onShowListenBrainzLoginChange = { showListenBrainzLogin = it },
            listenBrainzToken = listenBrainzToken,
            showResonanceLogin = showResonanceLogin,
            onShowResonanceLoginChange = { showResonanceLogin = it },
            showLastfmLogin = showLastfmLogin,
            onShowLastfmLoginChange = { showLastfmLogin = it },
            showWebDavEditor = showWebDavEditor,
            onShowWebDavEditorChange = { showWebDavEditor = it },
            showSmbEditor = showSmbEditor,
            onShowSmbEditorChange = { showSmbEditor = it },
            showDiscordLogin = showDiscordLogin,
            onShowDiscordLoginChange = { showDiscordLogin = it },
            showSpotifyLogin = showSpotifyLogin,
            onShowSpotifyLoginChange = { showSpotifyLogin = it },
            showSpotifyCanvasAuth = showSpotifyCanvasAuth,
            onShowSpotifyCanvasAuthChange = { showSpotifyCanvasAuth = it },
            discordDialog = discordDialog,
            onDiscordDialogChange = { discordDialog = it },
            editingPartyServer = editingPartyServer,
            onEditingPartyServerChange = { editingPartyServer = it },
            editingSignatureApi = editingSignatureApi,
            onEditingSignatureApiChange = { editingSignatureApi = it },
            editingSource = editingSource,
            onEditingSourceChange = { editingSource = it },
            scope = scope,
            showProxyEditor = showProxyEditor,
            onShowProxyEditorChange = { showProxyEditor = it },
            editingSourceProxy = editingSourceProxy,
            onEditingSourceProxyChange = { editingSourceProxy = it },
            choosingSourceQuality = choosingSourceQuality,
            onChoosingSourceQualityChange = { choosingSourceQuality = it },
            confirmJioSaavn = confirmJioSaavn,
            onConfirmJioSaavnChange = { confirmJioSaavn = it },
            confirmBitPerfect = confirmBitPerfect,
            onConfirmBitPerfectChange = { confirmBitPerfect = it },
            driveAlerts = driveAlerts,
            confirmFixedVolume = confirmFixedVolume,
            onConfirmFixedVolumeChange = { confirmFixedVolume = it },
            blockedAddonSong = blockedAddonSong,
            onBlockedAddonSongChange = { blockedAddonSong = it },
            addonLeftOutOfDownload = addonLeftOutOfDownload,
            onAddonLeftOutOfDownloadChange = { addonLeftOutOfDownload = it },
            inOwnWindow = playerRaised || songActions != null || browseActions != null,
        )

        IdentifySongHost(identifySong, hazeState, viewModel::searchFor)
    }
}




/** The shell's hoisted scroll, pull-to-refresh. */
@OptIn(ExperimentalMaterial3Api::class)
private data class ShellState(
    val homeListState: LazyListState,
    val exploreListState: LazyListState,
    val moodGenreListState: LazyListState,
    val libraryListState: LazyListState,
    val historyListState: LazyListState,
    val libraryShowAllGridState: LazyGridState,
    val moodsGridState: LazyGridState,
    val searchListState: LazyListState,
    val mixesListState: LazyListState,
    val currentListState: LazyListState,
    val homePull: PullToRefreshState,
    val explorePull: PullToRefreshState,
    val libraryPull: PullToRefreshState,
    val mixesPull: PullToRefreshState,
    val refreshing: Set<MainViewModel.Feed>,
    val currentFeed: MainViewModel.Feed?,
    val currentPull: PullToRefreshState?,
    val scrolled: Boolean,
    val replayEntryId: Long?,
    val replayListState: LazyListState,
    val replayScrolled: Boolean,
    val detailListStates: MutableMap<String, LazyListState>,
    val detailListState: LazyListState,
    val localFolderStates: MutableMap<String, LocalFolderState>,
    val pageStates: androidx.compose.runtime.saveable.SaveableStateHolder,
    val pageKeysSeen: MutableSet<String>,
    val detailScrolled: Boolean,
    val homeLabel: String,
    val playLabel: String,
    val exploreLabel: String,
    val libraryLabel: String,
    val radioLabel: String,
    val searchLabel: String,
    val historyLabel: String,
    val replayLabel: String,
    val queueLabel: String,
    val sharedLinkLabel: String,
    val openedFileLabel: String,
    val tabs: List<BottomTab>,
    val scope: CoroutineScope,
)

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun rememberShellState(
    viewModel: MainViewModel,
    navigator: AppNavigator,
    selectedTab: Int,
    selectedMoodGenre: MoodGenre?,
    route: AppRoute?,
    detail: DetailPage?,
    topDetail: DetailPage?,
    detailStack: List<DetailPage>,
    signedIn: Boolean,
    account: Account?,
    replayLandingPage: ReplayStoryPage,
): ShellState {
    val homeListState = rememberLazyListState()
    val exploreListState = rememberLazyListState()
    val moodGenreListState = rememberLazyListState()
    val libraryListState = rememberLazyListState()
    val historyListState = rememberLazyListState()
    val libraryShowAllGridState = rememberLazyGridState()
    val moodsGridState = rememberLazyGridState()
    val searchListState = rememberLazyListState()
    val mixesListState = rememberLazyListState()
    val currentListState = when (selectedTab) {
        TAB_HOME -> homeListState
        TAB_EXPLORE -> if (selectedMoodGenre == null) exploreListState else moodGenreListState
        TAB_RADIO -> mixesListState
        TAB_LIBRARY -> libraryListState
        else -> searchListState
    }

    val homePull = rememberPullToRefreshState()
    val explorePull = rememberPullToRefreshState()
    val libraryPull = rememberPullToRefreshState()
    val mixesPull = rememberPullToRefreshState()
    val refreshing by viewModel.refreshing.collectAsStateWithLifecycle()
    val currentFeed = when {
        route != null || detail != null -> null
        selectedTab == TAB_HOME -> MainViewModel.Feed.HOME
        selectedTab == TAB_EXPLORE -> MainViewModel.Feed.EXPLORE
        selectedTab == TAB_LIBRARY -> MainViewModel.Feed.LIBRARY
        selectedTab == TAB_RADIO -> MainViewModel.Feed.MIXES
        else -> null
    }
    LaunchedEffect(currentFeed) {
        if (currentFeed == MainViewModel.Feed.HOME) viewModel.onHomeShown()
        if (currentFeed == MainViewModel.Feed.LIBRARY) viewModel.onLibraryShown()
    }
    LaunchedEffect(currentFeed, signedIn, account) {
        if (currentFeed == MainViewModel.Feed.MIXES) viewModel.onMixesShown()
    }

    val currentPull = when (currentFeed) {
        MainViewModel.Feed.HOME -> homePull
        MainViewModel.Feed.EXPLORE -> explorePull
        MainViewModel.Feed.LIBRARY -> libraryPull
        MainViewModel.Feed.MIXES -> mixesPull
        null -> null
    }
    val scrolled by remember(currentListState) {
        derivedStateOf {
            currentListState.firstVisibleItemIndex > 0 ||
                currentListState.firstVisibleItemScrollOffset > 24
        }
    }

    val replayEntryId = navigator.entries.lastOrNull { it.route == AppRoute.Replay }?.id
    val replayListState = remember(replayEntryId, replayLandingPage) { LazyListState() }
    val replayScrolled by remember(replayListState) {
        derivedStateOf {
            replayListState.firstVisibleItemIndex > 0 ||
                replayListState.firstVisibleItemScrollOffset > 24
        }
    }

    val detailListStates = remember { mutableMapOf<String, LazyListState>() }
    val detailListState = topDetail?.browseId?.let { browseId ->
        detailListStates.getOrPut(browseId) { LazyListState() }
    } ?: remember { LazyListState() }
    val localFolderStates = remember { mutableMapOf<String, LocalFolderState>() }
    LaunchedEffect(detailStack.map { it.browseId }) {
        val open = detailStack.mapTo(HashSet()) { it.browseId }
        detailListStates.keys.retainAll(open)
        localFolderStates.keys.retainAll(open)
    }
    val pageStates = rememberSaveableStateHolder()
    val pageKeysSeen = remember { mutableSetOf<String>() }
    val livePageKeys = navigator.entries.map { AppDestination.Route(it).key } +
        detailStack.map { AppDestination.Release(it.browseId).key }
    LaunchedEffect(livePageKeys) {
        val gone = pageKeysSeen.filter { it !in livePageKeys }
        gone.forEach(pageStates::removeState)
        pageKeysSeen.removeAll(gone.toSet())
    }
    val detailTitleDrop = with(LocalDensity.current) { DETAIL_TITLE_DROP.toPx() }
    val detailScrolled by remember(detailListState, detailTitleDrop) {
        derivedStateOf {
            detailListState.firstVisibleItemIndex > 0 ||
                detailListState.firstVisibleItemScrollOffset > detailTitleDrop
        }
    }

    val homeLabel = stringResource(R.string.home)
    val playLabel = stringResource(R.string.play)
    val exploreLabel = stringResource(R.string.explore)
    val libraryLabel = stringResource(R.string.library)
    val radioLabel = stringResource(R.string.radio)
    val searchLabel = stringResource(R.string.search)
    val historyLabel = stringResource(R.string.history)
    val replayLabel = stringResource(R.string.replay)
    val queueLabel = stringResource(R.string.queue)
    val sharedLinkLabel = stringResource(R.string.shared_link)
    val openedFileLabel = stringResource(R.string.opened_file)
    val tabs = remember(homeLabel, exploreLabel, radioLabel, libraryLabel, searchLabel) {
        listOf(
            BottomTab(homeLabel, LilyBloomIcons.Home),
            BottomTab(exploreLabel, LilyBloomIcons.TabExplore),
            BottomTab(radioLabel, LilyBloomIcons.TabRadio),
            BottomTab(libraryLabel, LilyBloomIcons.TabLibrary),
            BottomTab(searchLabel, LilyBloomIcons.TabSearch),
        )
    }

    val scope = rememberCoroutineScope()

    return ShellState(
        homeListState = homeListState,
        exploreListState = exploreListState,
        moodGenreListState = moodGenreListState,
        libraryListState = libraryListState,
        historyListState = historyListState,
        libraryShowAllGridState = libraryShowAllGridState,
        moodsGridState = moodsGridState,
        searchListState = searchListState,
        mixesListState = mixesListState,
        currentListState = currentListState,
        homePull = homePull,
        explorePull = explorePull,
        libraryPull = libraryPull,
        mixesPull = mixesPull,
        refreshing = refreshing,
        currentFeed = currentFeed,
        currentPull = currentPull,
        scrolled = scrolled,
        replayEntryId = replayEntryId,
        replayListState = replayListState,
        replayScrolled = replayScrolled,
        detailListStates = detailListStates,
        detailListState = detailListState,
        localFolderStates = localFolderStates,
        pageStates = pageStates,
        pageKeysSeen = pageKeysSeen,
        detailScrolled = detailScrolled,
        homeLabel = homeLabel,
        playLabel = playLabel,
        exploreLabel = exploreLabel,
        libraryLabel = libraryLabel,
        radioLabel = radioLabel,
        searchLabel = searchLabel,
        historyLabel = historyLabel,
        replayLabel = replayLabel,
        queueLabel = queueLabel,
        sharedLinkLabel = sharedLinkLabel,
        openedFileLabel = openedFileLabel,
        tabs = tabs,
        scope = scope,
    )
}

/** Downloading and the actions that hang off it: the two permission launchers. */
private data class DownloadActions(
    val onSearchSourceChange: (SearchSource) -> Unit,
    val openLyricVideoStudio: (Song, Long, Long) -> Unit,
    val onLibraryItemClick: (ShelfItem) -> Unit,
    val startDownload: (List<Song>, DownloadTarget?) -> Unit,
    val downloadFromCache: (List<Song>) -> Unit,
    val removeFromCache: (List<Song>) -> Unit,
    val downloadSong: (Song) -> Unit,
    val performQueueBulkAction: suspend (List<Song>, QueueBulkAction) -> Boolean,
)

@Composable
private fun rememberDownloadActions(
    viewModel: MainViewModel,
    navigator: AppNavigator,
    player: PlayerState,
    controller: MediaController?,
    scope: CoroutineScope,
    showQueueNotice: (String) -> Unit,
    onAddonLeftOut: (Pair<String, SourceRegistry.DownloadExclusion>) -> Unit,
    queuePlaylistSongs: () -> List<Song>?,
    onQueuePlaylistSongsChange: (List<Song>?) -> Unit,
    queuePlaylistCompletion: () -> CompletableDeferred<Boolean>?,
    onQueuePlaylistCompletionChange: (CompletableDeferred<Boolean>?) -> Unit,
): DownloadActions {
    val context = LocalContext.current
    var downloadPending by remember { mutableStateOf<List<Song>>(emptyList()) }
    /** What the pending batch was asked for as, held alongside it for the same reason. */
    var downloadPendingFrom by remember { mutableStateOf<DownloadTarget?>(null) }
    val notifyPermission = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission(),
    ) { }
    val storagePermission = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission(),
    ) { granted ->
        val songs = downloadPending
        val from = downloadPendingFrom
        downloadPending = emptyList()
        downloadPendingFrom = null
        when {
            songs.isEmpty() -> Unit
            granted -> {
                songs.forEach { Downloads.enqueue(context, it, from?.title) }
                if (from != null) Downloads.markRequested(from.id, songs.map { it.videoId })
            }
            else -> Toast
                .makeText(context, context.getString(R.string.storage_required_save), Toast.LENGTH_SHORT)
                .show()
        }
    }
    val mediaPermissionLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission(),
    ) { granted ->
        if (granted) {
            viewModel.reloadLocalDetail("local:all")
            viewModel.reloadLocalDetail("local:downloads")
            viewModel.loadLibrarySongs()
        } else {
            Toast.makeText(context, context.getString(R.string.storage_required_read), Toast.LENGTH_SHORT).show()
        }
    }
    val mediaPermission = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
        Manifest.permission.READ_MEDIA_AUDIO
    } else {
        Manifest.permission.READ_EXTERNAL_STORAGE
    }
    val onSearchSourceChange: (SearchSource) -> Unit = { source ->
        if (source == SearchSource.LIBRARY && !LocalMediaRepository.hasStoragePermission(context)) {
            mediaPermissionLauncher.launch(mediaPermission)
        }
        viewModel.setSearchSource(source)
    }
    val openLyricVideoStudio: (Song, Long, Long) -> Unit = { song, durationMs, positionMs ->
        prefetchLyricVideo(context, listOf(song))
        navigator.push(AppRoute.LyricVideo(song, durationMs, positionMs))
    }
    val onLibraryItemClick: (ShelfItem) -> Unit = { item ->
        item.browseId?.let { id ->
            if (id == SPOTIFY_BROWSE_ID) {
                navigator.push(AppRoute.Spotify)
                return@let
            }
            if (id == POSTER_BROWSE_ID) {
                navigator.push(AppRoute.Poster(player.song))
                viewModel.loadHistory()
                return@let
            }
            if (id == LYRIC_VIDEO_BROWSE_ID) {
                val song = player.song
                if (song != null) {
                    openLyricVideoStudio(
                        song,
                        controller?.duration?.takeIf { it > 0L } ?: song.durationMillis(),
                        controller?.currentPosition?.coerceAtLeast(0L) ?: 0L,
                    )
                } else {
                    Toast.makeText(
                        context,
                        R.string.lyric_video_library_no_song,
                        Toast.LENGTH_SHORT,
                    ).show()
                }
                return@let
            }
            if (id == HISTORY_BROWSE_ID) {
                navigator.push(AppRoute.History)
                viewModel.loadHistory()
                return@let
            }
            if ((id == "local:all" || id == "local:downloads") && !LocalMediaRepository.hasStoragePermission(context)) {
                mediaPermissionLauncher.launch(mediaPermission)
            }
            viewModel.openDetail(
                browseId = id,
                title = item.title,
                subtitle = item.subtitle,
                thumbnailUrl = item.thumbnailUrl,
            )
        }
    }
    val startDownload: (List<Song>, DownloadTarget?) -> Unit = { requested, from ->
        val saved = Downloads.saved.value
        val songs = requested
            .filter { it.videoId !in saved }
            .map { song ->
                val cover = from?.thumbnailUrl
                if (song.thumbnailUrl.isNullOrBlank() && !cover.isNullOrBlank()) {
                    song.copy(thumbnailUrl = cover)
                } else {
                    song
                }
            }
        val blocked = songs.isNotEmpty() && !AppSettings.downloadsAllowedNow &&
            songs.none { Downloads.servableFromCache(it.videoId) }
        if (songs.isNotEmpty() && !blocked) {
            val needsStorage = AppSettings.exportDownloads.value && DownloadStore.needsLegacyPermission() &&
                ContextCompat.checkSelfPermission(
                    context,
                    Manifest.permission.WRITE_EXTERNAL_STORAGE,
                ) != PackageManager.PERMISSION_GRANTED

            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
                ContextCompat.checkSelfPermission(
                    context,
                    Manifest.permission.POST_NOTIFICATIONS,
                ) != PackageManager.PERMISSION_GRANTED
            ) {
                notifyPermission.launch(Manifest.permission.POST_NOTIFICATIONS)
            }

            if (needsStorage) {
                downloadPending = songs
                downloadPendingFrom = from
                storagePermission.launch(Manifest.permission.WRITE_EXTERNAL_STORAGE)
            } else {
                songs.forEach { Downloads.enqueue(context, it, from?.title) }
                if (from != null) Downloads.markRequested(from.id, songs.map { it.videoId })
            }
            if (!songs.all { Downloads.servableFromCache(it.videoId) }) {
                SourceRegistry.addonsLeftOutOfDownloads()
                    .firstOrNull { (config, why) -> explainedDownloadExclusions.add("${config.id}:$why") }
                    ?.let { (config, why) -> onAddonLeftOut(config.displayName to why) }
            }
        }
        if (from != null && !blocked) {
            Downloads.rememberCollection(from, requested)
            if (!from.thumbnailUrl.isNullOrBlank()) {
                scope.launch(Dispatchers.IO) {
                    MediaTagger.cacheArtwork(context.applicationContext, from.thumbnailUrl)
                        ?.let { Downloads.rememberCollectionArtwork(from.id, it) }
                }
            }
        }
        when {
            blocked -> Toast.makeText(
                context,
                context.getString(R.string.wifi_only_download_refusal),
                Toast.LENGTH_LONG,
            ).show()
            requested.size > 1 -> {
                val message = if (songs.isEmpty()) {
                    context.getString(R.string.already_downloaded)
                } else {
                    context.resources.getQuantityString(
                        R.plurals.downloading_song_count,
                        songs.size,
                        songs.size,
                    )
                }
                Toast.makeText(context, message, Toast.LENGTH_SHORT).show()
            }
        }
    }
    val downloadFromCache: (List<Song>) -> Unit = { songs ->
        val cleaned = songs.map { it.copy(downloadFormat = null, localDateAddedSeconds = null) }
        Downloads.preferCachedCopy(cleaned.map { it.videoId })
        startDownload(cleaned, null)
    }
    val removedFromCacheMessage = stringResource(R.string.removed_from_cache)
    val removeFromCache: (List<Song>) -> Unit = { songs ->
        scope.launch {
            val removed = songs.sumOf { AudioCache.remove(it.videoId) }
            if (removed > 0) showQueueNotice(removedFromCacheMessage)
        }
    }
    /** One track on its own, which is never a release. */
    val downloadSong: (Song) -> Unit = { song ->
        val withDuration = if (song.durationMillis() <= 0L &&
            player.song?.videoId == song.videoId && player.durationMs > 0L
        ) {
            song.copy(durationText = formatDurationText(player.durationMs))
        } else {
            song
        }
        startDownload(listOf(withDuration), null)
    }

    val performQueueBulkAction: suspend (List<Song>, QueueBulkAction) -> Boolean = { songs, action ->
        try {
            when (action) {
                QueueBulkAction.PLAYLIST -> if (queuePlaylistSongs() != null) false else {
                    val completion = CompletableDeferred<Boolean>()
                    onQueuePlaylistCompletionChange(completion)
                    onQueuePlaylistSongsChange(songs)
                    try {
                        completion.await()
                    } finally {
                        if (queuePlaylistCompletion() === completion) {
                            onQueuePlaylistCompletionChange(null)
                            onQueuePlaylistSongsChange(null)
                        }
                    }
                }
                QueueBulkAction.DOWNLOAD -> {
                    val requested = songs.filter { it.localUri == null }.distinctBy { it.videoId }
                    if (requested.isEmpty()) {
                        Toast.makeText(context, R.string.already_downloaded, Toast.LENGTH_SHORT).show()
                    } else startDownload(requested, null)
                    true
                }
            }
        } catch (cancelled: kotlinx.coroutines.CancellationException) {
            throw cancelled
        } catch (_: Exception) {
            Toast.makeText(context, R.string.failed, Toast.LENGTH_SHORT).show()
            false
        }
    }

    return DownloadActions(
        onSearchSourceChange = onSearchSourceChange,
        openLyricVideoStudio = openLyricVideoStudio,
        onLibraryItemClick = onLibraryItemClick,
        startDownload = startDownload,
        downloadFromCache = downloadFromCache,
        removeFromCache = removeFromCache,
        downloadSong = downloadSong,
        performQueueBulkAction = performQueueBulkAction,
    )
}

/** The floating lyrics permission guide, asked for from outside the composition. */
@Composable
private fun FloatingGuideHost() {
    val context = LocalContext.current
    var showFloatingGuide by remember { mutableStateOf(false) }
    var floatingGuideAwaitingReturn by remember { mutableStateOf(false) }
    var floatingPermissionGranted by remember {
        mutableStateOf(FloatingLyricsController.canDrawOverlays(context))
    }
    val floatingGuideRequested by
        FloatingGuideRequest.pending.collectAsStateWithLifecycle()
    LaunchedEffect(floatingGuideRequested) {
        if (floatingGuideRequested) {
            floatingPermissionGranted =
                FloatingLyricsController.canDrawOverlays(context)
            showFloatingGuide = true
            FloatingGuideRequest.handled()
        }
    }
    val floatingLifecycleOwner = LocalLifecycleOwner.current
    DisposableEffect(floatingLifecycleOwner, context) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) {
                floatingPermissionGranted =
                    FloatingLyricsController.onPermissionMaybeGranted(context)
                if (floatingGuideAwaitingReturn) {
                    floatingGuideAwaitingReturn = false
                    if (FloatingLyricsPreferences.isEnabled(context)) {
                        showFloatingGuide = true
                    }
                }
            }
        }
        floatingLifecycleOwner.lifecycle.addObserver(observer)
        onDispose { floatingLifecycleOwner.lifecycle.removeObserver(observer) }
    }
    if (showFloatingGuide) {
        FloatingPermissionPopup(
            permissionGranted = floatingPermissionGranted,
            onOpenSettings = {
                if (floatingPermissionGranted) {
                    showFloatingGuide = false
                } else {
                    showFloatingGuide = false
                    floatingGuideAwaitingReturn = true
                    val opened = runCatching {
                        context.startActivity(
                            FloatingLyricsController.overlaySettingsIntent(context),
                        )
                    }.isSuccess
                    if (!opened) {
                        floatingGuideAwaitingReturn = false
                        showFloatingGuide = true
                    }
                }
            },
            onDismiss = {
                showFloatingGuide = false
                floatingGuideAwaitingReturn = false
            },
        )
    }
}

/** Links from outside the app: a YouTube Music link tapped elsewhere. */
@Composable
private fun ExternalLinksHost(
    controller: MediaController?,
    viewModel: MainViewModel,
    navigator: AppNavigator,
    dismissPlayer: () -> Unit,
    playRadio: (Song, QueueSource) -> Unit,
    playFrom: (List<Song>, Int, QueueSource) -> Unit,
    sharedLinkLabel: String,
    searchLabel: String,
    openedFileLabel: String,
    onOpenSearchTab: () -> Unit,
    onShowNowPlaying: () -> Unit,
) {
    val context = LocalContext.current
    /** A YouTube Music link tapped elsewhere on the device. */
    val linkRequest by MusicLink.pending.collectAsStateWithLifecycle()
    LaunchedEffect(linkRequest, controller) {
        val request = linkRequest ?: return@LaunchedEffect
        val session = controller ?: return@LaunchedEffect
        when (request) {
            is LinkRequest.Track -> {
                val song = YtMusicRepository.trackLinks(request.videoId).getOrNull()
                if (song == null) {
                    Toast.makeText(
                        context,
                        context.getString(R.string.couldnt_open_link),
                        Toast.LENGTH_SHORT,
                    ).show()
                } else {
                    playRadio(
                        song,
                        QueueSource(sharedLinkLabel, PlaybackSourceType.SHARED_LINK, song.videoId),
                    )
                }
            }
            is LinkRequest.Page -> {
                dismissPlayer()
                viewModel.openDetail(request.browseId, title = "")
            }
            is LinkRequest.Search -> {
                val songs = if (!request.play) null else {
                    YtMusicRepository.search(request.query, SearchFilter.SONGS).getOrNull()
                        ?.filterIsInstance<SearchResult.Track>()
                }
                val top = songs?.firstOrNull()?.song
                if (top != null) {
                    playRadio(top, QueueSource(searchLabel, PlaybackSourceType.SEARCH))
                } else {
                    dismissPlayer()
                    navigator.clear()
                    onOpenSearchTab()
                    viewModel.searchFor(request.query)
                }
            }
            LinkRequest.Resume -> if (session.mediaItemCount > 0) session.play()
            is LinkRequest.LocalFile -> {
                runCatching {
                    context.contentResolver.takePersistableUriPermission(
                        request.uri,
                        Intent.FLAG_GRANT_READ_URI_PERMISSION,
                    )
                }
                val song = LocalMediaRepository.songFromUri(context, request.uri)
                playFrom(
                    listOf(song),
                    0,
                    QueueSource(openedFileLabel, PlaybackSourceType.SHARED_LINK, song.localUri),
                )
                onShowNowPlaying()
            }
        }
        MusicLink.handled()
    }
}

/** History, library show-all, moods, Replay, Spotify. */
@Composable
private fun LibraryRoutesPage(
    pageRoute: AppRoute?,
    darkTheme: Boolean,
    auroraSongColors: List<Color>,
    reducePlayerMotion: Boolean,
    showNowPlaying: Boolean,
    appForeground: Boolean,
    historyState: UiState<List<Song>>,
    historyListState: LazyListState,
    player: PlayerState,
    historyLabel: String,
    onMenuFromHistory: () -> Unit,
    openSongMenu: (Song) -> Unit,
    onSongSwipe: (Song) -> Unit,
    viewModel: MainViewModel,
    libraryShowAllGridState: LazyGridState,
    onLibraryItemClick: (ShelfItem) -> Unit,
    onBrowseLongPress: (ShelfItem) -> Unit,
    onCreatingPlaylist: () -> Unit,
    moodsGridState: LazyGridState,
    playMood: (TopPickMood, String) -> Unit,
    replay: ReplayState,
    account: Account?,
    setReplayPeriod: (ReplayPeriod) -> Unit,
    onReplayStoryChange: (ReplayStoryPage?) -> Unit,
    playRadio: (Song, QueueSource) -> Unit,
    replayLabel: String,
    openByName: (String?, String, String?, BrowseType, String?) -> Unit,
    onReplaySharePageChange: (ReplayStoryPage?) -> Unit,
    onShowReplayShare: () -> Unit,
    replayListState: LazyListState,
    replayLandingPage: ReplayStoryPage,
    onShowSpotifyLogin: () -> Unit,
    onShowSpotifyCanvasAuth: () -> Unit,
    onShowDiscordLogin: () -> Unit,
    onDiscordDialogChange: (DiscordDialog?) -> Unit,
    signedIn: Boolean,
    selectedChannelName: String?,
    navigator: AppNavigator,
    onWebSessionChange: (WebSessionMode?) -> Unit,
    onShowAccountSelector: () -> Unit,
    onShowListenBrainzLogin: () -> Unit,
    onShowLastfmLogin: () -> Unit,
    onShowResonanceLogin: () -> Unit,
    onShowWebDavEditor: () -> Unit,
    onShowSmbEditor: () -> Unit,
    playFrom: (List<Song>, Int, QueueSource) -> Unit,
    onCollectionImageMenu: (ShelfItem) -> Unit,
    contentPadding: PaddingValues,
) {
    val context = LocalContext.current
    val listPadding = contentPadding
    if (pageRoute == AppRoute.History) {
        // Outer content already draws the ambient background.
        Box(Modifier.fillMaxSize()) {
        HistoryScreen(
            state = historyState,
            listState = historyListState,
            currentSong = player.song,
            isPlaying = player.isPlaying,
            onSongClick = { songs, index ->
                playFrom(songs, index, QueueSource(historyLabel, PlaybackSourceType.HISTORY))
            },
            onSongLongPress = { song ->
                onMenuFromHistory()
                openSongMenu(song)
            },
            onSongSwipe = onSongSwipe,
            onPlay = { songs ->
                if (songs.isNotEmpty()) {
                    QueueShuffle.disableForNextQueue()
                    playFrom(songs, 0, QueueSource(historyLabel, PlaybackSourceType.HISTORY))
                }
            },
            onShuffle = { songs ->
                if (songs.isNotEmpty()) {
                    QueueShuffle.enableForNextQueue()
                    playFrom(
                        songs, songs.indices.random(),
                        QueueSource(historyLabel, PlaybackSourceType.HISTORY),
                    )
                }
            },
            onArtistClick = { id, name ->
                openByName(id, name, null, BrowseType.ARTIST, null)
            },
            onCollectionImageMenu = {
                onCollectionImageMenu(
                    ShelfItem(
                        title = historyLabel,
                        subtitle = context.getString(R.string.listening_history),
                        thumbnailUrl = null,
                        videoId = null,
                        browseId = HISTORY_BROWSE_ID,
                    ),
                )
            },
            contentPadding = listPadding,
        )
        }
    } else if (pageRoute is AppRoute.LibraryShowAll) {
        val coverVersions by PlaylistCoverStore.versions.collectAsStateWithLifecycle()
        val shelfWithCovers = remember(pageRoute.shelf, coverVersions) {
            pageRoute.shelf.withPlaylistCovers()
        }
        shelfWithCovers.let { shelf ->
            LibraryGridPage(
                shelf = shelf,
                gridState = libraryShowAllGridState,
                onItemClick = onLibraryItemClick,
                onItemLongPress = onBrowseLongPress,
                onNewPlaylist = if (shelf.title == YtMusicRepository.PLAYLISTS_SHELF) {
                    { onCreatingPlaylist() }
                } else {
                    null
                },
                contentPadding = listPadding,
            )
        }
    } else if (pageRoute == AppRoute.Moods) {
        MoodGridPage(
            gridState = moodsGridState,
            onClick = playMood,
            contentPadding = listPadding,
        )
    } else if (pageRoute == AppRoute.Replay) {
        ReplayScreen(
            state = replay,
            holder = account?.name.orEmpty(),
            onPeriodChange = setReplayPeriod,
            onOpenStory = { onReplayStoryChange(it) },
            onPlaySong = { song ->
                playRadio(song, QueueSource(replayLabel, PlaybackSourceType.REPLAY))
            },
            onOpenArtist = { id, name ->
                openByName(id, name, null, BrowseType.ARTIST, null)
            },
            onOpenAlbum = { id, title, artist, art ->
                openByName(id, title, artist, BrowseType.ALBUM, art)
            },
            onShare = {
                onReplaySharePageChange(null)
                onShowReplayShare()
            },
            contentPadding = listPadding,
            listState = replayListState,
            landingPage = replayLandingPage,
        )
    } else if (pageRoute == AppRoute.Spotify) {
        SpotifyLibraryScreen(
            onOpenPlaylist = { playlist ->
                viewModel.openDetail(
                    browseId = SPOTIFY_PAGE_PREFIX + playlist.id,
                    title = playlist.name,
                    subtitle = playlist.owner ?: context.getString(R.string.spotify),
                    thumbnailUrl = playlist.imageUrl,
                    type = BrowseType.PLAYLIST,
                )
            },
            onOpenLogin = { onShowSpotifyLogin() },
            onOpenTokenSetup = { onShowSpotifyCanvasAuth() },
            contentPadding = listPadding,
        )
    } else if (pageRoute == AppRoute.Discord) {
        DiscordScreen(
            song = player.song,
            positionMs = player.position.positionMs,
            durationMs = player.durationMs,
            onOpenLogin = { onShowDiscordLogin() },
            onOpenDialog = { onDiscordDialogChange(it) },
            contentPadding = listPadding,
        )
    } else if (pageRoute == AppRoute.AccountScrobbling) {
        val libraryState by viewModel.library.collectAsStateWithLifecycle()
        val likeStatuses by viewModel.likeStatuses.collectAsStateWithLifecycle()
        val accountPlaylists by viewModel.playlists.collectAsStateWithLifecycle()
        val accountPlaylistsLoading by viewModel.playlistsLoading.collectAsStateWithLifecycle()
        AccountAndScrobblingScreen(
            signedIn = signedIn,
            account = account,
            channelName = selectedChannelName,
            likedCount = when {
                !signedIn -> 0
                libraryState is UiState.Success ->
                    likeStatuses.values.count { it == LikeStatus.LIKE }
                else -> null
            },
            playlistCount = when {
                !signedIn -> 0
                accountPlaylistsLoading && accountPlaylists.isEmpty() -> null
                else -> accountPlaylists.size
            },
            onSignIn = {
                navigator.clear()
                onWebSessionChange(WebSessionMode.SIGN_IN)
            },
            onSwitchChannel = {
                viewModel.loadChannels()
                onShowAccountSelector()
            },
            onSignOut = { viewModel.signOut() },
            onOpenListenBrainzLogin = { onShowListenBrainzLogin() },
            onOpenLastfmLogin = { onShowLastfmLogin() },
            onOpenResonanceLogin = { onShowResonanceLogin() },
            onOpenDiscord = { navigator.push(AppRoute.Discord) },
            onOpenSpotify = { navigator.push(AppRoute.Spotify) },
            onOpenWebDav = onShowWebDavEditor,
            onOpenSmb = onShowSmbEditor,
            contentPadding = listPadding,
        )
    }
}

/** A release page — album, artist, playlist or device folder — with its reorder list. */
@Composable
private fun DetailRoutePage(
    page: DetailPage,
    onCollectionImageMenu: (ShelfItem) -> Unit,
    savedCollections: Map<String, SavedCollection>,
    localFolderStates: MutableMap<String, LocalFolderState>,
    folderSortOf: (String) -> LocalMusicSort,
    folderViewTypeOf: (String) -> LibraryViewType,
    viewModel: MainViewModel,
    openBrowseMenu: (BrowseTarget) -> Unit,
    scope: CoroutineScope,
    webdavUrl: String,
    uploadToWebDav: (List<Song>) -> Unit,
    downloadFromCache: (List<Song>) -> Unit,
    removeFromCache: (List<Song>) -> Unit,
    offlinePlaylistGroups: List<LocalGroup>,
    onCreatingOfflinePlaylist: () -> Unit,
    refusedByHost: () -> Boolean,
    playFrom: (List<Song>, Int, QueueSource, Boolean, String?) -> Unit,
    reorderTarget: UserPlaylist?,
    onReorderTargetChange: (UserPlaylist?) -> Unit,
    player: PlayerState,
    pageDetailListState: LazyListState,
    detailActiveShelf: HomeShelf?,
    navigator: AppNavigator,
    openSongMenu: (Song) -> Unit,
    onSongSwipe: (Song) -> Unit,
    playRadio: (Song, QueueSource) -> Unit,
    shelfSong: (ShelfItem) -> Song?,
    onShelfLongPress: (ShelfItem) -> Unit,
    detailSearching: Boolean,
    detail: DetailPage?,
    onDetailSearchingChange: (Boolean) -> Unit,
    signedIn: Boolean,
    releaseLibrary: Map<String, LibraryState>,
    songSort: SongSort,
    openLyricVideoStudio: (Song, Long, Long) -> Unit,
    reorderEntries: UiState<List<Song>>,
    reorderSaving: Boolean,
    onReorderSavingChange: (Boolean) -> Unit,
    showQueueNotice: (String) -> Unit,
    contentPadding: PaddingValues,
) {
    val context = LocalContext.current
    val listPadding = contentPadding
    val folder = if (page.browseId.isDeviceFolder()) {
        val isDownloads = page.browseId == "local:downloads"
        val isCache = page.browseId == CACHE_FOLDER_BROWSE_ID
        val isDevice = page.browseId == "local:all"
        val folderSongs = (page.songs as? UiState.Success)?.data.orEmpty()
        val downloadCollections = remember(folderSongs, savedCollections, isDownloads) {
            if (isDownloads) Downloads.collectionsAmong(folderSongs) else emptyList()
        }
        LocalFolder(
            state = localFolderStates.getOrPut(page.browseId) { LocalFolderState() },
            sort = folderSortOf(page.browseId),
            viewType = folderViewTypeOf(page.browseId),
            collections = downloadCollections,
            selectable = isDownloads || isCache,
            onOpenGroup = viewModel::openLocalGroup,
            onGroupLongPress = { group ->
                openBrowseMenu(
                    BrowseTarget(
                        browseId = group.browseId,
                        title = group.title,
                        subtitle = group.subtitle,
                        thumbnailUrl = group.thumbnailUrl,
                        type = group.type,
                        songs = group.songs,
                        downloadId = group.downloadId,
                    ),
                )
            },
            onDelete = if (isDownloads) {
                { selected ->
                    scope.launch {
                        selected.forEach { song -> Downloads.delete(context, song.videoId) }
                    }
                }
            } else {
                null
            },
            onUpload = if (isDownloads &&
                com.lilybloom.music.data.webdav.WebDavConfig.isConfigured(webdavUrl)
            ) {
                { selected -> uploadToWebDav(selected) }
            } else {
                null
            },
            onDownload = if (isCache) downloadFromCache else null,
            onRemoveFromCache = if (isCache) removeFromCache else null,
            tabs = when {
                isDevice -> LocalFolderTab.DEVICE
                isCache -> LocalFolderTab.CACHE
                else -> LocalFolderTab.BASIC
            },
            playlists = if (isDevice) offlinePlaylistGroups else emptyList(),
            onCreatePlaylist = if (isDevice) ({ onCreatingOfflinePlaylist() }) else null,
        )
    } else {
        null
    }
    val withAlbum: (Song) -> Song = { song ->
        if (page.type == BrowseType.ALBUM) {
            song.copy(albumName = song.albumName ?: page.title)
        } else {
            song
        }
    }
    fun playDetailSongs(songs: List<Song>, index: Int) {
        if (ListenTogether.state.value.controlsLocked) {
            refusedByHost()
            return
        }
        val source = QueueSource(
            page.title,
            PlaybackSourceType.BROWSE,
            page.browseId,
        )
        val selected = songs.getOrNull(index)
        val pageKeys =
            (page.songs as? UiState.Success)?.data.orEmpty().map { it.contextEntryKey() }
        val pageSongKeys = pageKeys.toHashSet()
        val useBounded =
            (page.type == BrowseType.ALBUM || page.type == BrowseType.PLAYLIST) &&
                selected?.contextEntryKey()?.let(pageSongKeys::contains) == true &&
                inPageOrder(songs.map { it.contextEntryKey() }, pageKeys) &&
                !CastController.state.value.casting
        val latestPage = if (useBounded) {
            viewModel.takePlaybackContext(page.browseId)
        } else {
            null
        }
        val latestSongs = latestPage
            ?.let { (it.songs as? UiState.Success)?.data.orEmpty() }
            ?.map(withAlbum)
            ?.takeIf { it.isNotEmpty() }
        val queue = latestSongs ?: songs.map(withAlbum)
        if (queue.isEmpty()) return
        val queueIndex = selected?.let { tapped ->
            queue.indexOfFirst { it.contextEntryKey() == tapped.contextEntryKey() }
        }?.takeIf { it >= 0 } ?: index
        playFrom(
            queue,
            queueIndex.coerceIn(queue.indices),
            source,
            useBounded,
            latestPage?.continuation ?: page.continuation,
        )
    }
    val reordering = reorderTarget?.takeIf { it.browseId == page.browseId }
    val coverVersions by PlaylistCoverStore.versions.collectAsStateWithLifecycle()
    val pageWithCover = remember(page, coverVersions) {
        page.copy(
            thumbnailUrl = PlaylistCoverStore.modelFor(page.browseId, page.thumbnailUrl),
        )
    }
    DetailScreen(
        page = pageWithCover,
        onCollectionImageMenu = if (page.browseId in PlaylistCoverStore.LIBRARY_CARD_IDS) {
            {
                onCollectionImageMenu(
                    ShelfItem(
                        title = page.title,
                        subtitle = page.subtitle,
                        thumbnailUrl = null,
                        videoId = null,
                        browseId = page.browseId,
                    ),
                )
            }
        } else {
            null
        },
        currentSong = player.song,
        isPlaying = player.isPlaying,
        listState = pageDetailListState,
        activeShelf = detailActiveShelf,
        onActiveShelfChange = { shelf ->
            if (shelf != null) navigator.push(AppRoute.ArtistShelf(page.browseId, shelf))
            else navigator.pop()
        },
        onSongClick = ::playDetailSongs,
        onSongLongPress = { openSongMenu(withAlbum(it)) },
        onSongSwipe = { onSongSwipe(withAlbum(it)) },
        onPlay = { songs ->
            if (songs.isNotEmpty()) {
                QueueShuffle.disableForNextQueue()
                playDetailSongs(songs, 0)
            }
        },
        onShuffle = { songs ->
            if (songs.isNotEmpty()) {
                QueueShuffle.enableForNextQueue()
                playDetailSongs(songs, songs.indices.random())
            }
        },
        onSectionItemClick = { item ->
            val video = shelfSong(item)?.takeIf { item.browseId == null }
            if (video != null) {
                playRadio(video, QueueSource(page.title, PlaybackSourceType.BROWSE, page.browseId))
            } else {
                item.browseId?.let { id ->
                    viewModel.openDetail(
                        browseId = id,
                        title = item.title,
                        subtitle = item.subtitle,
                        thumbnailUrl = item.thumbnailUrl,
                        type = BrowseType.ALBUM,
                    )
                }
            }
        },
        onSectionItemLongPress = onShelfLongPress,
        searching = detailSearching && page.browseId == detail?.browseId,
        onSearchingChange = { onDetailSearchingChange(it) },
        onArtistClick = { id, name ->
            viewModel.openDetail(id, name, "Artist", null, BrowseType.ARTIST)
        },
        onAddSuggested = { song -> viewModel.addSuggestedSong(page.browseId, song) },
        onToggleLibrary = if (signedIn) {
            { viewModel.toggleLibrary(page.browseId) }
        } else {
            null
        },
        onToggleSubscription = if (signedIn) {
            { viewModel.toggleSubscription(page.browseId) }
        } else {
            null
        },
        releaseLibrary = releaseLibrary,
        onLoadReleaseLibrary = viewModel::loadReleaseLibrary,
        onToggleReleaseLibrary = if (signedIn) {
            viewModel::toggleReleaseLibrary
        } else {
            null
        },
        songSort = songSort,
        folder = folder,
        onOpenPoster = { picked ->
            navigator.push(AppRoute.Poster(seeds = picked))
            viewModel.loadHistory()
        },
        onOpenLyricVideo = { picked ->
            openLyricVideoStudio(picked, picked.durationMillis(), 0L)
        },
        contentPadding = listPadding,
        reorder = if (reordering != null) {
            { palette ->
                ReorderPlaylistPage(
                    playlist = reordering,
                    entries = reorderEntries,
                    saving = reorderSaving,
                    palette = palette,
                    contentPadding = PaddingValues(
                        bottom = listPadding.calculateBottomPadding(),
                    ),
                    onClose = { onReorderTargetChange(null) },
                    onSave = { reordered ->
                        val original = (reorderEntries as? UiState.Success)?.data.orEmpty()
                        onReorderSavingChange(true)
                        viewModel.reorderPlaylist(reordering, original, reordered) { saved ->
                            onReorderSavingChange(false)
                            showQueueNotice(
                                context.getString(
                                    if (saved) R.string.playlist_reordered else R.string.reorder_failed,
                                ),
                            )
                            if (saved && reorderTarget == reordering) onReorderTargetChange(null)
                        }
                    },
                )
            }
        } else {
            null
        },
    )
}

/** The top scroll-edge fade and the frosted top bar over it. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun BoxScope.TopChromeHost(
    route: AppRoute?,
    detail: DetailPage?,
    isDetailVisible: Boolean,
    detailListStates: MutableMap<String, LazyListState>,
    homeListState: LazyListState,
    selectedTab: Int,
    reduceDynamicBlur: Boolean,
    glassActive: Boolean,
    progressiveBlur: Boolean,
    chromePageColor: Color,
    hazeState: HazeState,
    detailActiveShelf: HomeShelf?,
    selectedMoodGenre: MoodGenre?,
    tabs: List<BottomTab>,
    replayScrolled: Boolean,
    detailScrolled: Boolean,
    scrolled: Boolean,
    currentFeed: MainViewModel.Feed?,
    refreshing: Set<MainViewModel.Feed>,
    currentPull: PullToRefreshState?,
    goBack: () -> Unit,
    searchFocusRequested: Boolean,
    onSearchFocusRequestedChange: (Boolean) -> Unit,
    searchFieldFocus: FocusRequester,
    query: String,
    viewModel: MainViewModel,
    searchSource: SearchSource,
    partyServerStatus: ServerConnectionState,
    updateNotice: AppUpdateChecker.UpdateInfo?,
    onShowUpdateDialog: () -> Unit,
    navigator: AppNavigator,
    librarySortMenuOpen: Boolean,
    onLibrarySortMenuOpenChange: (Boolean) -> Unit,
    librarySort: LibrarySort,
    isReleaseDetail: Boolean,
    isLocalDetail: Boolean,
    detailSearching: Boolean,
    onDetailSearchingChange: (Boolean) -> Unit,
    onFolderMenuOpen: () -> Unit,
    onSongSortMenuOpen: () -> Unit,
    openBrowseMenu: (BrowseTarget) -> Unit,
    downloadIdFor: (String?) -> String?,
    songSort: SongSort,
    account: Account?,
    signedIn: Boolean,
    onShowAccountSelector: () -> Unit,
) {
    val context = LocalContext.current
    val partyState by ListenTogether.state.collectAsStateWithLifecycle()
    val partyUnread by ListenTogether.unreadChatCount.collectAsStateWithLifecycle()
    if (route == AppRoute.ListenTogether && partyState.inParty) return
    val artistListState = detail
        ?.takeIf { isDetailVisible && it.type == BrowseType.ARTIST }
        ?.let { detailListStates.getOrPut(it.browseId) { LazyListState() } }
    val homeHeadingVisible = route == null && detail == null && selectedTab == TAB_HOME
    val headerListState = artistListState ?: homeListState.takeIf { homeHeadingVisible }
    val fadeStart = if (artistListState != null) TOP_FADE_START else 0f
    val fadeRamp = if (artistListState != null) TOP_FADE_RAMP else 1f
    val topFadeAlpha by remember(headerListState, fadeStart, fadeRamp) {
        derivedStateOf {
            val list = headerListState ?: return@derivedStateOf 1f
            if (list.firstVisibleItemIndex > 0) return@derivedStateOf 1f
            val header = list.layoutInfo.visibleItemsInfo
                .firstOrNull { it.index == 0 }?.size?.toFloat()
                ?: return@derivedStateOf 0f
            ((list.firstVisibleItemScrollOffset - header * fadeStart) /
                (header * fadeRamp)).coerceIn(0f, 1f)
        }
    }
    if (route is AppRoute.Poster || route is AppRoute.LyricVideo) {
    } else if (reduceDynamicBlur || !glassActive || !progressiveBlur) {
        BottomFadeScrim(
            pageColor = chromePageColor,
            modifier = Modifier
                .align(Alignment.TopCenter)
                .rotate(180f)
                .graphicsLayer { alpha = topFadeAlpha },
        )
    } else if (topFadeAlpha > 0f) {
        TopFadeBlur(
            hazeState = hazeState,
            pageColor = chromePageColor,
            modifier = Modifier
                .align(Alignment.TopCenter)
                .graphicsLayer { alpha = topFadeAlpha },
        )
    }

    FrostedTopBar(
        title = when (route) {
            AppRoute.Spotify -> stringResource(R.string.spotify)
            AppRoute.Downloads -> stringResource(R.string.downloads)
            AppRoute.Discord -> "Discord"
            AppRoute.History -> stringResource(R.string.history)
            is AppRoute.LibraryShowAll -> route.shelf.title
            is AppRoute.ArtistShelf -> route.shelf.title
            AppRoute.Moods -> stringResource(R.string.find_your_mood)
            AppRoute.AccountScrobbling -> stringResource(R.string.profile_title)
            AppRoute.Sources -> stringResource(R.string.sources)
            AppRoute.ListenTogether -> stringResource(R.string.listen_together)
            AppRoute.WearOs -> stringResource(R.string.wear_os_page_title)
            AppRoute.DriveBackup -> stringResource(R.string.drive_backup_title)
            AppRoute.DriveDevices -> stringResource(R.string.drive_devices_title)
            is AppRoute.Poster -> stringResource(R.string.poster_title)
            is AppRoute.LyricVideo -> stringResource(R.string.lyric_video_title)
            AppRoute.Equalizer -> stringResource(R.string.equalizer)
            AppRoute.Settings -> stringResource(R.string.settings)
            is AppRoute.SettingsSection -> stringResource(route.category.title)
            is AppRoute.SettingsChoice -> stringResource(route.choice.title)
            AppRoute.EqualizerPresets -> stringResource(R.string.equalizer_preset)
            AppRoute.Replay -> stringResource(R.string.replay)
            null -> when {
                detail != null && detailActiveShelf != null -> detailActiveShelf?.title.orEmpty()
                detail != null -> detail.title
                selectedMoodGenre != null -> selectedMoodGenre?.title.orEmpty()
                else -> tabs[selectedTab].let {
                    if (it.label == "Play") stringResource(R.string.listen_now) else it.label
                }
            }
        },
        transparentBackdrop = true,
        artworkPageChrome = true,
        backButtonHazeState = hazeState,
        trailingTitle = if (detail != null && detailActiveShelf != null) detail.title else null,
        scrolled = {
            when {
                route == AppRoute.Replay -> replayScrolled
                route != null -> true
                detail != null && detailActiveShelf != null -> true
                detail != null -> detailScrolled
                selectedMoodGenre != null -> true
                else -> scrolled || selectedTab == TAB_SEARCH
            }
        },
        refreshing = currentFeed != null && currentFeed in refreshing,
        pullFraction = { currentPull?.distanceFraction ?: 0f },
        onBack = when {
            route != null || detail != null || selectedMoodGenre != null -> goBack
            else -> null
        },
        modifier = Modifier.align(Alignment.TopCenter),
        accessory = if (
            selectedTab == TAB_SEARCH && route == null && detail == null && selectedMoodGenre == null
        ) {
            {
                val keyboard = LocalSoftwareKeyboardController.current
                LaunchedEffect(searchFocusRequested) {
                    if (searchFocusRequested) {
                        searchFieldFocus.requestFocus()
                        keyboard?.show()
                        onSearchFocusRequestedChange(false)
                    }
                }
                SearchField(
                    query = query,
                    onQueryChange = viewModel::onQueryChange,
                    onSubmit = viewModel::submitSearch,
                    focusRequester = searchFieldFocus,
                    placeholder = org.jetbrains.compose.resources.stringResource(
                        if (searchSource == SearchSource.LIBRARY) {
                            SharedRes.string.search_library_hint
                        } else if (searchSource == SearchSource.ADDONS) {
                            SharedRes.string.search_addons_hint
                        } else {
                            SharedRes.string.search_hint
                        },
                    ),
                )
            }
        } else null,
        actions = {
            if (route == AppRoute.ListenTogether) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier.padding(horizontal = 8.dp),
                ) {
                    when (val state = partyServerStatus) {
                        is ServerConnectionState.CustomFallback -> {
                            Icon(
                                Icons.Rounded.CloudOff,
                                contentDescription = stringResource(R.string.listen_together_top_bar_fallback, stringResource(R.string.listen_together_ping, state.latencyMs)),
                                tint = MaterialTheme.colorScheme.error,
                                modifier = Modifier.size(14.dp),
                            )
                            Spacer(Modifier.width(4.dp))
                            Text(
                                text = stringResource(R.string.listen_together_ping, state.latencyMs),
                                style = MaterialTheme.typography.labelMedium,
                                color = MaterialTheme.colorScheme.error,
                                maxLines = 1,
                            )
                        }
                        is ServerConnectionState.CustomOnline -> {
                            Text(
                                text = stringResource(R.string.listen_together_ping, state.latencyMs),
                                style = MaterialTheme.typography.labelMedium,
                                color = MaterialTheme.colorScheme.onSurface,
                                maxLines = 1,
                            )
                        }
                        is ServerConnectionState.DefaultOnline -> {
                            Text(
                                text = stringResource(R.string.listen_together_ping, state.latencyMs),
                                style = MaterialTheme.typography.labelMedium,
                                color = MaterialTheme.colorScheme.onSurface,
                                maxLines = 1,
                            )
                        }
                        ServerConnectionState.Checking -> {
                            Text(
                                text = stringResource(R.string.listen_together_server_checking),
                                style = MaterialTheme.typography.labelMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                maxLines = 1,
                            )
                        }
                        ServerConnectionState.Offline -> {
                            Text(
                                text = stringResource(R.string.listen_together_server_offline_dash),
                                style = MaterialTheme.typography.labelMedium,
                                color = MaterialTheme.colorScheme.error,
                                maxLines = 1,
                            )
                        }
                    }
                }
            }
            if (route == null && detail == null && selectedTab == TAB_HOME) {
                updateNotice?.let { update ->
                    UpdateAvailableAction(
                        version = update.version,
                        onClick = { onShowUpdateDialog() },
                    )
                }
            }
            if (!(route != null && AppRoute.Settings in navigator) &&
                route !is AppRoute.Poster && route !is AppRoute.LyricVideo
            ) {
                if (route == null && detail == null && selectedTab == TAB_LIBRARY) {
                    IconButton(
                        onClick = {
                            navigator.push(AppRoute.History)
                            viewModel.loadHistory()
                        },
                    ) {
                        Icon(
                            Icons.Rounded.History,
                            contentDescription = stringResource(R.string.listening_history),
                            tint = MaterialTheme.colorScheme.onSurface,
                        )
                    }
                }
                if (route is AppRoute.LibraryShowAll) {
                    Box {
                        IconButton(onClick = { onLibrarySortMenuOpenChange(true) }) {
                            Icon(
                                Icons.Rounded.Sort,
                                contentDescription = stringResource(R.string.sort_library),
                                tint = MaterialTheme.colorScheme.onSurface,
                            )
                        }
                        DropdownMenu(
                            expanded = librarySortMenuOpen,
                            onDismissRequest = { onLibrarySortMenuOpenChange(false) },
                        ) {
                            LibrarySort.entries.forEach { option ->
                                DropdownMenuItem(
                                    text = { Text(option.localizedLabel()) },
                                    trailingIcon = if (option == librarySort) {
                                        { Icon(Icons.Rounded.Check, contentDescription = null) }
                                    } else null,
                                    onClick = {
                                        AppSettings.setLibrarySort(option)
                                        onLibrarySortMenuOpenChange(false)
                                    },
                                )
                            }
                        }
                    }
                }
                if ((isReleaseDetail || isLocalDetail) && detail != null) {
                    val releaseSongs = (detail.songs as? UiState.Success)?.data.orEmpty()
                    if (releaseSongs.isNotEmpty()) {
                        IconButton(onClick = { onDetailSearchingChange(!detailSearching) }) {
                            Icon(
                                if (detailSearching) Icons.Rounded.Close else LilyBloomIcons.Search,
                                contentDescription = stringResource(
                                    if (detailSearching) R.string.close_search else R.string.search_this_list,
                                ),
                                tint = MaterialTheme.colorScheme.onSurface,
                            )
                        }
                    }
                    IconButton(
                        onClick = { if (isLocalDetail) onFolderMenuOpen() else onSongSortMenuOpen() },
                    ) {
                        Icon(
                            Icons.Rounded.Sort,
                            contentDescription = stringResource(
                                if (isLocalDetail) R.string.sort_music else R.string.sort_songs,
                            ),
                            tint = MaterialTheme.colorScheme.onSurface,
                        )
                    }
                    if (isReleaseDetail && releaseSongs.isNotEmpty()) {
                        val openReleaseMenu = {
                                openBrowseMenu(BrowseTarget(
                                    browseId = detail.browseId,
                                    title = detail.title,
                                    subtitle = detail.subtitle,
                                    thumbnailUrl = detail.thumbnailUrl,
                                    type = detail.type,
                                    songs = loadedWhole(releaseSongs, detail.continuation).sortedForDetail(songSort).map { song ->
                                        if (detail.type == BrowseType.ALBUM) {
                                            song.copy(albumName = song.albumName ?: detail.title)
                                        } else {
                                            song
                                        }
                                    },
                                    fromCard = false,
                                    downloadId = downloadIdFor(detail.browseId),
                                ))
                        }
                        IconButton(
                            modifier = Modifier.menuAnchor(onHold = openReleaseMenu),
                            onClick = openReleaseMenu,
                        ) {
                            Icon(
                                Icons.Rounded.MoreHoriz,
                                contentDescription = stringResource(R.string.more),
                                tint = MaterialTheme.colorScheme.onSurface,
                            )
                        }
                    }
                }
                if (detail != null && !isLocalDetail && detail.type == BrowseType.ARTIST &&
                    detailActiveShelf == null && detail.browseId.startsWith("UC")
                ) {
                    IconButton(
                        onClick = {
                            val sendIntent = Intent(Intent.ACTION_SEND).apply {
                                type = "text/plain"
                                putExtra(
                                    Intent.EXTRA_TEXT,
                                    "https://music.youtube.com/channel/${detail.browseId}",
                                )
                            }
                            context.startActivity(Intent.createChooser(sendIntent, detail.title))
                        },
                    ) {
                        Icon(
                            Icons.Rounded.IosShare,
                            contentDescription = stringResource(R.string.share),
                            tint = MaterialTheme.colorScheme.onSurface,
                        )
                    }
                }
                if (route != AppRoute.Downloads && route !is AppRoute.Poster) {
                    TopBarDownloadButton(onClick = { navigator.push(AppRoute.Downloads) })
                }
                if (!isReleaseDetail) {
                    val accountButton: @Composable () -> Unit = {
                        TopBarAccountButton(
                            account = account,
                            onClick = {
                                if (signedIn) {
                                    viewModel.loadChannels()
                                    onShowAccountSelector()
                                } else navigator.push(AppRoute.Settings)
                            },
                            onSwipeProfile = { forward -> viewModel.stepProfile(forward) },
                        )
                    }
                    if (route == null && detail == null && selectedTab == TAB_HOME && partyState.inParty) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            modifier = Modifier
                                .clip(CircleShape)
                                .background(MaterialTheme.colorScheme.surfaceVariant)
                                .padding(start = 4.dp),
                        ) {
                            Box {
                                IconButton(onClick = { navigator.push(AppRoute.ListenTogether) }) {
                                    Icon(
                                        SfIcons.Groups,
                                        contentDescription = stringResource(R.string.listen_together_back_to_room),
                                        tint = MaterialTheme.colorScheme.onSurface,
                                    )
                                }
                                if (partyUnread > 0) {
                                    Box(
                                        Modifier.align(Alignment.TopEnd)
                                            .clip(CircleShape)
                                            .background(MaterialTheme.colorScheme.error)
                                            .padding(horizontal = 5.dp, vertical = 1.dp),
                                    ) {
                                        Text(
                                            text = partyUnread.coerceAtMost(99).toString(),
                                            style = MaterialTheme.typography.labelSmall,
                                            color = MaterialTheme.colorScheme.onError,
                                        )
                                    }
                                }
                            }
                            accountButton()
                        }
                    } else {
                        accountButton()
                    }
                }
            }
        },
    )
}

/** Sources, downloads, Wear OS, Drive backup and Listen Together routes. */
@Composable
private fun ServiceRoutesPage(
    pageRoute: AppRoute,
    navigator: AppNavigator,
    signedIn: Boolean,
    activeJamInviteCode: String?,
    activeJamInviteServer: String?,
    driveAlerts: DriveBackupAlerts,
    contentPadding: PaddingValues,
    onEditingSource: (SourceConfig?) -> Unit,
    onChoosingSourceQuality: (SourceConfig?) -> Unit,
    onEditingSourceProxy: (SourceConfig?) -> Unit,
    onShowWebDavEditor: () -> Unit,
    onShowSmbEditor: () -> Unit,
    onConfirmJioSaavn: () -> Unit,
    onInviteHandled: () -> Unit,
    onWebSessionChange: (WebSessionMode?) -> Unit,
    onEditingPartyServer: () -> Unit,
) {
    if (pageRoute == AppRoute.Sources) {
        SourcesScreen(
            contentPadding = contentPadding,
            onEditSource = onEditingSource,
            onChooseSourceQuality = onChoosingSourceQuality,
            onEditSourceProxy = onEditingSourceProxy,
            onEditWebDav = onShowWebDavEditor,
            onEditSmb = onShowSmbEditor,
            onConfirmJioSaavn = onConfirmJioSaavn,
        )
    } else if (pageRoute == AppRoute.Downloads) {
        DownloadManagerPage(
            onCleared = { navigator.pop() },
            contentPadding = contentPadding,
        )
    } else if (pageRoute == AppRoute.WearOs) {
        WearOsScreen(contentPadding = contentPadding)
    } else if (pageRoute == AppRoute.DriveBackup) {
        DriveBackupScreen(
            contentPadding = contentPadding,
            onOpenDevices = { navigator.push(AppRoute.DriveDevices) },
            onConfirmDisconnect = { driveAlerts.disconnect = true },
            onConfirmRemove = { driveAlerts.remove = it },
            onRename = { driveAlerts.renaming = it },
        )
    } else if (pageRoute == AppRoute.DriveDevices) {
        DriveDevicesScreen(
            contentPadding = contentPadding,
            onConfirmRestore = { driveAlerts.restore = it },
            onDone = { navigator.pop() },
        )
    } else if (pageRoute == AppRoute.ListenTogether) {
        ListenTogetherScreen(
            signedIn = signedIn,
            inviteCode = activeJamInviteCode,
            inviteServer = activeJamInviteServer,
            onInviteHandled = onInviteHandled,
            onSignIn = {
                navigator.clear()
                onWebSessionChange(WebSessionMode.SIGN_IN)
            },
            onBack = { navigator.pop() },
            contentPadding = contentPadding,
            onEditServer = onEditingPartyServer,
        )
    }
}

/** Poster, lyric-video, equalizer and settings-choice routes. */
@Composable
private fun StudioRoutesPage(
    pageRoute: AppRoute,
    playerSong: Song?,
    recent: List<Song>,
    library: List<Song>,
    hazeState: HazeState,
    navigator: AppNavigator,
    contentPadding: PaddingValues,
    onConfirmBitPerfect: (BitPerfectMode) -> Unit,
) {
    if (pageRoute is AppRoute.Poster) {
        PosterScreen(
            seed = pageRoute.seed ?: playerSong,
            seeds = pageRoute.seeds,
            recent = recent,
            library = library,
            // The studio is full-screen: no room is reserved under it for the tab bar and mini
            // player, which are not drawn while it is up — that reserved band was the empty block
            // cutting the export and share buttons off.
            contentPadding = PaddingValues(
                top = topBarHeight() + 4.dp,
                bottom = WindowInsets.navigationBars
                    .asPaddingValues()
                    .calculateBottomPadding(),
            ),
        )
    } else if (pageRoute is AppRoute.LyricVideo) {
        LyricVideoScreen(
            song = pageRoute.song,
            durationMs = pageRoute.durationMs,
            positionMs = pageRoute.positionMs,
            hazeState = hazeState,
            contentPadding = PaddingValues(
                top = topBarHeight() + 4.dp,
            ),
            onClose = { navigator.pop() },
        )
    } else if (pageRoute == AppRoute.Equalizer) {
        EqualizerScreen(
            contentPadding = contentPadding,
            onOpenPresets = { navigator.push(AppRoute.EqualizerPresets) },
        )
    } else if (pageRoute == AppRoute.EqualizerPresets) {
        EqualizerPresetPage(
            onChosen = { navigator.pop() },
            contentPadding = contentPadding,
        )
    } else if (pageRoute is AppRoute.SettingsChoice) {
        SettingsChoicePage(
            choice = pageRoute.choice,
            onChosen = { navigator.pop() },
            onConfirmBitPerfect = onConfirmBitPerfect,
            contentPadding = contentPadding,
        )
    }
}

/** Next registered Appearance sub-page back handler, or null when cleared. */
private fun nextAppearanceBack(
    current: Pair<Any, () -> Boolean>?,
    token: Any,
    handler: (() -> Boolean)?,
): Pair<Any, () -> Boolean>? = when {
    handler != null -> token to handler
    current?.first == token -> null
    else -> current
}

/** The Settings route, main page and category pages alike. */
@Composable
private fun SettingsRoutePage(
    section: SettingsCategory?,
    navigator: AppNavigator,
    viewModel: MainViewModel,
    windowWidth: Dp,
    signedIn: Boolean,
    account: Account?,
    contentPadding: PaddingValues,
    onAppearanceSubPageBackChange: (Any, (() -> Boolean)?) -> Unit,
    onWebSessionChange: (WebSessionMode?) -> Unit,
    onReplayLandingPageChange: (ReplayStoryPage) -> Unit,
    onShowLyricsSources: () -> Unit,
    onShowHomeLayoutEditor: () -> Unit,
    onShowTranslationLanguage: () -> Unit,
    onShowSpotifyCanvasAuth: () -> Unit,
    onShowAppLanguage: () -> Unit,
    onEditingSignatureApi: () -> Unit,
    onShowProxyEditor: () -> Unit,
    onConfirmBitPerfect: (BitPerfectMode) -> Unit,
    onConfirmFixedVolume: () -> Unit,
) {
    SettingsScreen(
        section = section,
        onOpenSection = { navigator.push(AppRoute.SettingsSection(it)) },
        onAppearanceSubPageBackChange = onAppearanceSubPageBackChange,
        onOpenChoice = { navigator.push(AppRoute.SettingsChoice(it)) },
        windowWidth = windowWidth,
        signedIn = signedIn,
        account = account,
        onSignIn = {
            navigator.clear()
            onWebSessionChange(WebSessionMode.SIGN_IN)
        },
        onSignOut = { viewModel.signOut() },
        onAccountScrobbling = { navigator.push(AppRoute.AccountScrobbling) },
        onEqualizer = { navigator.push(AppRoute.Equalizer) },
        onOpenReplay = {
            onReplayLandingPageChange(ReplayStoryPage.INTRO)
            navigator.push(AppRoute.Replay)
        },
        onDriveBackup = { navigator.push(AppRoute.DriveBackup) },
        onLyricsSources = onShowLyricsSources,
        onCustomizeHome = onShowHomeLayoutEditor,
        onTranslationLanguage = onShowTranslationLanguage,
        onSources = { navigator.push(AppRoute.Sources) },
        onListenTogether = { navigator.push(AppRoute.ListenTogether) },
        onWearOs = { navigator.push(AppRoute.WearOs) },
        onSpotifyCanvasAuth = onShowSpotifyCanvasAuth,
        onAppLanguage = onShowAppLanguage,
        onEditSignatureApi = onEditingSignatureApi,
        onEditProxy = onShowProxyEditor,
        onConfirmBitPerfect = onConfirmBitPerfect,
        onConfirmFixedVolume = onConfirmFixedVolume,
        contentPadding = contentPadding,
    )
}

/** Everything drawn over the whole window at the root. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun RootOverlaysHost(
    onboardingShown: MutableTransitionState<Boolean>,
    signedIn: Boolean,
    account: Account?,
    webSession: WebSessionMode?,
    onWebSessionChange: (WebSessionMode?) -> Unit,
    googleAccounts: List<GoogleAccountSession>,
    activeAccountId: String?,
    viewModel: MainViewModel,
    navigator: AppNavigator,
    onSelectedTabChange: (Int) -> Unit,
    showUpdateDialog: Boolean,
    onShowUpdateDialogChange: (Boolean) -> Unit,
    onboardingComplete: Boolean,
    updateNotice: AppUpdateChecker.UpdateInfo?,
    hazeState: HazeState,
    showLyricsSources: Boolean,
    onShowLyricsSourcesChange: (Boolean) -> Unit,
    showHomeLayoutEditor: Boolean,
    onShowHomeLayoutEditorChange: (Boolean) -> Unit,
    visibleHomeState: UiState<List<HomeShelf>>,
    hideTopPicks: Boolean,
    hideHomeMoods: Boolean,
    songSortMenuOpen: Boolean,
    onSongSortMenuOpenChange: (Boolean) -> Unit,
    songSort: SongSort,
    detail: DetailPage?,
    folderMenuOpen: Boolean,
    onFolderMenuOpenChange: (Boolean) -> Unit,
    folderSortOf: (String) -> LocalMusicSort,
    folderViewTypeOf: (String) -> LibraryViewType,
    showAccountSelector: Boolean,
    onShowAccountSelectorChange: (Boolean) -> Unit,
    activeProfileId: String?,
    showAppLanguage: Boolean,
    onShowAppLanguageChange: (Boolean) -> Unit,
    showTranslationLanguage: Boolean,
    onShowTranslationLanguageChange: (Boolean) -> Unit,
    showListenBrainzLogin: Boolean,
    onShowListenBrainzLoginChange: (Boolean) -> Unit,
    listenBrainzToken: String,
    showResonanceLogin: Boolean,
    onShowResonanceLoginChange: (Boolean) -> Unit,
    showLastfmLogin: Boolean,
    onShowLastfmLoginChange: (Boolean) -> Unit,
    showWebDavEditor: Boolean,
    onShowWebDavEditorChange: (Boolean) -> Unit,
    showSmbEditor: Boolean,
    onShowSmbEditorChange: (Boolean) -> Unit,
    showDiscordLogin: Boolean,
    onShowDiscordLoginChange: (Boolean) -> Unit,
    showSpotifyLogin: Boolean,
    onShowSpotifyLoginChange: (Boolean) -> Unit,
    showSpotifyCanvasAuth: Boolean,
    onShowSpotifyCanvasAuthChange: (Boolean) -> Unit,
    discordDialog: DiscordDialog?,
    onDiscordDialogChange: (DiscordDialog?) -> Unit,
    editingPartyServer: Boolean,
    onEditingPartyServerChange: (Boolean) -> Unit,
    editingSignatureApi: Boolean,
    onEditingSignatureApiChange: (Boolean) -> Unit,
    editingSource: SourceConfig?,
    onEditingSourceChange: (SourceConfig?) -> Unit,
    scope: CoroutineScope,
    showProxyEditor: Boolean,
    onShowProxyEditorChange: (Boolean) -> Unit,
    editingSourceProxy: SourceConfig?,
    onEditingSourceProxyChange: (SourceConfig?) -> Unit,
    choosingSourceQuality: SourceConfig?,
    onChoosingSourceQualityChange: (SourceConfig?) -> Unit,
    confirmJioSaavn: Boolean,
    onConfirmJioSaavnChange: (Boolean) -> Unit,
    confirmBitPerfect: BitPerfectMode?,
    onConfirmBitPerfectChange: (BitPerfectMode?) -> Unit,
    driveAlerts: DriveBackupAlerts,
    confirmFixedVolume: Boolean,
    onConfirmFixedVolumeChange: (Boolean) -> Unit,
    blockedAddonSong: Song?,
    onBlockedAddonSongChange: (Song?) -> Unit,
    addonLeftOutOfDownload: Pair<String, SourceRegistry.DownloadExclusion>?,
    onAddonLeftOutOfDownloadChange: (Pair<String, SourceRegistry.DownloadExclusion>?) -> Unit,
    inOwnWindow: Boolean,
) {
    AnimatedVisibility(
        visibleState = onboardingShown,
        enter = EnterTransition.None,
        exit = slideOutVertically(
            tween<IntOffset>(durationMillis = 560, easing = OnboardingDismissEasing),
        ) { it },
    ) {
        OnboardingScreen(
            signedIn = signedIn,
            initialName = remember {
                ListenTogether.nickname().ifBlank { account?.name.orEmpty() }
            },
            onNameChosen = ListenTogether::setNickname,
            onSignIn = { onWebSessionChange(WebSessionMode.SIGN_IN) },
            onFinish = AppSettings::setOnboardingComplete,
        )
    }

    // ---- Google sign-in (full screen WebView) ----
    webSession?.let { mode ->
        BackHandler { onWebSessionChange(null) }
        var captureRequest by remember(mode) { mutableIntStateOf(0) }
        var captureFailed by remember(mode) { mutableStateOf(false) }
        var pageReady by remember(mode) { mutableStateOf(false) }
        var confirmingProfile by remember(mode) { mutableStateOf(false) }
        Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
            Column(Modifier.fillMaxSize()) {
                Row(
                    Modifier
                        .fillMaxWidth()
                        .statusBarsPadding()
                        .padding(horizontal = 8.dp, vertical = 4.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    IconButton(onClick = { onWebSessionChange(null) }) {
                        Icon(
                            Icons.Rounded.Close,
                            contentDescription = stringResource(R.string.close),
                            tint = MaterialTheme.colorScheme.onBackground,
                        )
                    }
                    Column(Modifier.weight(1f)) {
                        Text(
                            text = when (mode) {
                                WebSessionMode.SIGN_IN -> stringResource(R.string.sign_in_youtube_music)
                                WebSessionMode.SWITCH_CHANNEL -> stringResource(R.string.choose_profile)
                            },
                            style = MaterialTheme.typography.titleMedium,
                            color = MaterialTheme.colorScheme.onBackground,
                        )
                        if (pageReady) {
                            Text(
                                text = if (captureFailed) {
                                     stringResource(R.string.profile_unavailable)
                                 } else {
                                     stringResource(R.string.switch_profile_hint)
                                },
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                maxLines = 2,
                            )
                        }
                    }
                    if (pageReady) {
                        TextButton(onClick = {
                            captureFailed = false
                            confirmingProfile = true
                            captureRequest++
                        }, enabled = !confirmingProfile) {
                            Text(
                                if (confirmingProfile) stringResource(R.string.checking)
                                else stringResource(R.string.use_this_profile),
                            )
                        }
                    }
                }
                YtMusicLoginScreen(
                    mode = mode,
                    initialCookie = if (mode == WebSessionMode.SWITCH_CHANNEL) {
                        googleAccounts.firstOrNull { it.accountId == activeAccountId }?.cookie
                    } else null,
                    captureRequest = captureRequest,
                    onPageReady = { pageReady = it },
                    onCaptureUnavailable = {
                        confirmingProfile = false
                        captureFailed = true
                    },
                    onCaptured = { session ->
                        viewModel.onWebSession(session, mode) { accepted ->
                            confirmingProfile = false
                            if (accepted) {
                                onWebSessionChange(null)
                                if (mode == WebSessionMode.SIGN_IN) {
                                    navigator.clear()
                                    onSelectedTabChange(TAB_LIBRARY)
                                }
                            } else {
                                captureFailed = true
                            }
                        }
                    },
                )
            }
        }
    }

    if (showUpdateDialog && onboardingComplete) {
        updateNotice?.let { update ->
            UpdateDialogHost(update, hazeState, onClose = { onShowUpdateDialogChange(false) })
        }
    }

    if (showLyricsSources) {
        BackHandler { onShowLyricsSourcesChange(false) }
        LyricsSourcesDialog(
            hazeState = hazeState,
            onDismiss = { onShowLyricsSourcesChange(false) },
        )
    }

    if (showHomeLayoutEditor) {
        HomeLayoutEditorHost(
            state = visibleHomeState,
            includeTopPicks = !hideTopPicks,
            includeMoods = !hideHomeMoods,
            hazeState = hazeState,
            onDismiss = { onShowHomeLayoutEditorChange(false) },
        )
    }

    if (songSortMenuOpen) {
        BackHandler { onSongSortMenuOpenChange(false) }
        FrostedSortMenu(
            hazeState = hazeState,
            selected = songSort,
            offerTrackNumber = (detail?.songs as? UiState.Success)?.data
                .orEmpty()
                .any { it.trackNumber != null },
            onSelect = { option ->
                detail?.browseId?.let { AppSettings.setDetailSongSort(it, option) }
                onSongSortMenuOpenChange(false)
            },
            onFlipDateDirection = {
                detail?.browseId?.let { browseId ->
                    val next = when (songSort) {
                        SongSort.DATE_ADDED_DESC -> SongSort.DATE_ADDED_ASC
                        SongSort.DATE_ADDED_ASC -> SongSort.DATE_ADDED_DESC
                        else -> SongSort.DATE_ADDED_DESC
                    }
                    AppSettings.setDetailSongSort(browseId, next)
                }
            },
            onDismiss = { onSongSortMenuOpenChange(false) },
        )
    }

    val menuFolder = detail?.browseId?.takeIf { it.isDeviceFolder() }
    if (folderMenuOpen && menuFolder != null) {
        BackHandler { onFolderMenuOpenChange(false) }
        val downloadsFolder = menuFolder == "local:downloads"
        val viewType = folderViewTypeOf(menuFolder)
        FrostedFolderMenu(
            hazeState = hazeState,
            sort = folderSortOf(menuFolder),
            viewType = viewType,
            onSort = { option ->
                if (downloadsFolder) AppSettings.setDownloadedMusicSort(option)
                else AppSettings.setLocalMusicSort(option)
                onFolderMenuOpenChange(false)
            },
            onToggleViewType = {
                val next = if (viewType == LibraryViewType.GRID) LibraryViewType.LIST else LibraryViewType.GRID
                if (downloadsFolder) AppSettings.setDownloadedMusicViewType(next)
                else AppSettings.setLocalMusicViewType(next)
                onFolderMenuOpenChange(false)
            },
            onDismiss = { onFolderMenuOpenChange(false) },
        )
    }

    if (showAccountSelector) {
        BackHandler { onShowAccountSelectorChange(false) }
        AccountProfileSelector(
            accounts = googleAccounts,
            activeAccountId = activeAccountId,
            activeProfileId = activeProfileId,
            hazeState = hazeState,
            onSelect = { selected, profile -> viewModel.selectProfile(selected.accountId, profile.profileId) },
            onAddAccount = {
                onShowAccountSelectorChange(false)
                onWebSessionChange(WebSessionMode.SIGN_IN)
            },
            onRemoveAccount = { selected ->
                viewModel.removeAccount(selected.accountId)
                onShowAccountSelectorChange(false)
            },
            onOpenSettings = {
                onShowAccountSelectorChange(false)
                navigator.push(AppRoute.Settings)
            },
            onDismiss = { onShowAccountSelectorChange(false) },
        )
    }

    if (showAppLanguage) {
        BackHandler { onShowAppLanguageChange(false) }
        AppLanguageDialog(
            hazeState = hazeState,
            onDismiss = { onShowAppLanguageChange(false) },
        )
    }

    if (showTranslationLanguage) {
        BackHandler { onShowTranslationLanguageChange(false) }
        TranslationLanguageDialog(
            hazeState = hazeState,
            onDismiss = { onShowTranslationLanguageChange(false) },
        )
    }

    if (showListenBrainzLogin) {
        var tokenInput by remember { mutableStateOf(listenBrainzToken) }
        ListenBrainzTokenAlert(
            hazeState = hazeState,
            tokenInput = tokenInput,
            onTokenInputChange = { tokenInput = it },
            onSave = {
                AppSettings.setListenBrainzToken(tokenInput.trim())
                onShowListenBrainzLoginChange(false)
            },
            onDismiss = { onShowListenBrainzLoginChange(false) },
        )
    }

    if (showResonanceLogin) {
        ResonanceLoginDialog(
            hazeState = hazeState,
            onClose = { onShowResonanceLoginChange(false) },
        )
    }

    if (showLastfmLogin) {
        LastfmSignInHost(hazeState = hazeState, onClose = { onShowLastfmLoginChange(false) })
    }

    if (showWebDavEditor) {
        BackHandler { onShowWebDavEditorChange(false) }
        ServerEditorHost(
            hazeState = hazeState,
            title = stringResource(R.string.webdav),
            description = stringResource(R.string.webdav_description),
            fields = listOf(
                FieldConfig(
                    initial = AppSettings.webdavUrl.value,
                    placeholder = stringResource(R.string.webdav_server_url_hint),
                    keyboardType = KeyboardType.Uri,
                ),
                FieldConfig(
                    initial = AppSettings.webdavUsername.value,
                    placeholder = stringResource(R.string.username),
                ),
                FieldConfig(
                    initial = AppSettings.webdavPassword.value,
                    placeholder = stringResource(R.string.password),
                    keyboardType = KeyboardType.Password,
                    isPassword = true,
                ),
            ),
            canSubmit = { it[0].isNotBlank() },
            testFailedRes = R.string.webdav_test_failed,
            onTest = { (url, username, password) ->
                com.lilybloom.music.data.webdav.WebDavRepository.testConnection(
                    url.trim(),
                    username.trim(),
                    password,
                )
            },
            onSave = { (url, username, password) ->
                AppSettings.setWebDavUrl(url.trim())
                AppSettings.setWebDavUsername(username.trim())
                AppSettings.setWebDavPassword(password)
                onShowWebDavEditorChange(false)
            },
            onDismiss = { onShowWebDavEditorChange(false) },
        )
    }

    if (showSmbEditor) {
        BackHandler { onShowSmbEditorChange(false) }
        ServerEditorHost(
            hazeState = hazeState,
            title = stringResource(R.string.smb),
            description = stringResource(R.string.smb_description),
            fields = listOf(
                FieldConfig(
                    initial = AppSettings.smbHost.value,
                    placeholder = stringResource(R.string.smb_server_hint),
                    keyboardType = KeyboardType.Uri,
                ),
                FieldConfig(
                    initial = AppSettings.smbShare.value,
                    placeholder = stringResource(R.string.smb_share_hint),
                ),
                FieldConfig(
                    initial = AppSettings.smbBasePath.value,
                    placeholder = stringResource(R.string.smb_folder_hint),
                ),
                FieldConfig(
                    initial = AppSettings.smbUsername.value,
                    placeholder = stringResource(R.string.username),
                ),
                FieldConfig(
                    initial = AppSettings.smbPassword.value,
                    placeholder = stringResource(R.string.password),
                    keyboardType = KeyboardType.Password,
                    isPassword = true,
                ),
            ),
            canSubmit = { it[0].isNotBlank() && it[1].isNotBlank() },
            testFailedRes = R.string.smb_test_failed,
            onTest = { (host, share, folder, username, password) ->
                com.lilybloom.music.data.smb.SmbRepository.testConnection(
                    host.trim(),
                    share.trim(),
                    folder.trim(),
                    username.trim(),
                    password,
                )
            },
            onSave = { (host, share, folder, username, password) ->
                AppSettings.setSmbHost(host.trim())
                AppSettings.setSmbShare(share.trim())
                AppSettings.setSmbBasePath(folder.trim())
                AppSettings.setSmbUsername(username.trim())
                AppSettings.setSmbPassword(password)
                onShowSmbEditorChange(false)
            },
            onDismiss = { onShowSmbEditorChange(false) },
        )
    }

    val uploadConflict by com.lilybloom.music.data.webdav.WebDavUploads.conflict.collectAsStateWithLifecycle()
    uploadConflict?.let { req ->
        var applyToAll by remember(req) { mutableStateOf(false) }
        val answer: (com.lilybloom.music.data.webdav.WebDavUploads.Choice) -> Unit = { choice ->
            req.answer.complete(
                com.lilybloom.music.data.webdav.WebDavUploads.Resolution(choice, applyToAll),
            )
        }
        BackHandler { answer(com.lilybloom.music.data.webdav.WebDavUploads.Choice.SKIP) }
        WebDavConflictAlert(
            hazeState = hazeState,
            fileName = req.fileName,
            showApplyToAll = req.remaining > 0,
            applyToAll = applyToAll,
            onApplyToAllChange = { applyToAll = it },
            onOverwrite = { answer(com.lilybloom.music.data.webdav.WebDavUploads.Choice.OVERWRITE) },
            onKeepBoth = { answer(com.lilybloom.music.data.webdav.WebDavUploads.Choice.KEEP_BOTH) },
            onSkip = { answer(com.lilybloom.music.data.webdav.WebDavUploads.Choice.SKIP) },
            onDismiss = { answer(com.lilybloom.music.data.webdav.WebDavUploads.Choice.SKIP) },
        )
    }

    // ---- Discord sign-in (full screen WebView) ----
    if (showDiscordLogin) {
        BackHandler { onShowDiscordLoginChange(false) }
        Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
            Column(Modifier.fillMaxSize()) {
                Row(
                    Modifier
                        .fillMaxWidth()
                        .statusBarsPadding()
                        .padding(horizontal = 8.dp, vertical = 4.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    IconButton(onClick = { onShowDiscordLoginChange(false) }) {
                        Icon(
                            Icons.Rounded.Close,
                            contentDescription = stringResource(R.string.close),
                            tint = MaterialTheme.colorScheme.onBackground,
                        )
                    }
                    Text(
                        "Sign in to Discord",
                        style = MaterialTheme.typography.titleMedium,
                        color = MaterialTheme.colorScheme.onBackground,
                    )
                }
                DiscordLoginScreen(
                    onTokenCaptured = { token ->
                        AppSettings.setDiscordToken(token)
                        onShowDiscordLoginChange(false)
                    },
                )
            }
        }
    }

    if (showSpotifyLogin) {
        BackHandler { onShowSpotifyLoginChange(false) }
        Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
            Column(Modifier.fillMaxSize()) {
                Row(
                    Modifier
                        .fillMaxWidth()
                        .statusBarsPadding()
                        .padding(horizontal = 8.dp, vertical = 4.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    IconButton(onClick = { onShowSpotifyLoginChange(false) }) {
                        Icon(
                            Icons.Rounded.Close,
                            contentDescription = stringResource(R.string.close),
                            tint = MaterialTheme.colorScheme.onBackground,
                        )
                    }
                    Text(
                        stringResource(R.string.spotify_sign_in),
                        style = MaterialTheme.typography.titleMedium,
                        color = MaterialTheme.colorScheme.onBackground,
                    )
                }
                SpotifyLoginScreen(
                    modifier = Modifier.navigationBarsPadding(),
                    onConnected = { token ->
                        AppSettings.setSpotifySpdcToken(token)
                        onShowSpotifyLoginChange(false)
                    },
                )
            }
        }
    }

    if (showSpotifyCanvasAuth) {
        BackHandler { onShowSpotifyCanvasAuthChange(false) }
        SpotifyCanvasAuthScreen(
            onNavigateUp = { onShowSpotifyCanvasAuthChange(false) }
        )
    }

    discordDialog?.let { which ->
        DiscordDialogHost(
            which = which,
            hazeState = hazeState,
            onDismiss = { onDiscordDialogChange(null) },
        )
    }

    if (editingPartyServer) {
        PartyServerEditor(
            hazeState = hazeState,
            onDismiss = { onEditingPartyServerChange(false) },
        )
    }

    if (editingSignatureApi) {
        SignatureApiEditor(
            hazeState = hazeState,
            onDismiss = { onEditingSignatureApiChange(false) },
        )
    }

    editingSource?.let { config ->
        SourceEditorAlert(
            hazeState = hazeState,
            config = config,
            onDismiss = { onEditingSourceChange(null) },
            onSaved = { onEditingSourceChange(null) },
            onDelete = {
                SourceRegistry.remove(config.id)
                onEditingSourceChange(null)
            },
            scope = scope,
        )
    }

    if (showProxyEditor) {
        GlobalProxyEditorAlert(
            hazeState = hazeState,
            onDismiss = { onShowProxyEditorChange(false) },
        )
    }

    editingSourceProxy?.let { config ->
        SourceProxyEditorAlert(
            hazeState = hazeState,
            config = config,
            onDismiss = { onEditingSourceProxyChange(null) },
            onSaved = { onEditingSourceProxyChange(null) },
        )
    }

    choosingSourceQuality?.let { config ->
        ChoiceAlert(
            hazeState = hazeState,
            title = stringResource(R.string.audio_quality),
            message = null,
            options = config.qualityOptions,
            selected = config.activeQuality,
            label = { it?.label.orEmpty() },
            onSelect = { option ->
                SourceRegistry.config(config.id)?.let {
                    SourceRegistry.update(it.copy(pickedQuality = option?.value))
                }
                onChoosingSourceQualityChange(null)
            },
            onDismiss = { onChoosingSourceQualityChange(null) },
        )
    }

    if (confirmJioSaavn) {
        ConfirmationAlert(
            hazeState = hazeState,
            title = stringResource(R.string.enable_jiosaavn),
            description = stringResource(R.string.jiosaavn_mismatch_warning),
            confirmLabel = stringResource(R.string.enable_anyway),
            onConfirm = {
                SourceRegistry.configs.value
                    .firstOrNull { it.kind == SourceKind.JIOSAAVN }
                    ?.let { SourceRegistry.setEnabled(it.id, true) }
                onConfirmJioSaavnChange(false)
            },
            onDismiss = { onConfirmJioSaavnChange(false) },
        )
    }

    confirmBitPerfect?.let { mode ->
        ConfirmationAlert(
            hazeState = hazeState,
            title = stringResource(R.string.bit_perfect_confirm_title),
            description = stringResource(R.string.bit_perfect_confirm_message),
            confirmLabel = stringResource(R.string.enable),
            onConfirm = {
                AppSettings.setBitPerfectMode(mode)
                onConfirmBitPerfectChange(null)
            },
            onDismiss = { onConfirmBitPerfectChange(null) },
        )
    }

    DriveBackupAlertsHost(
        alerts = driveAlerts,
        hazeState = hazeState,
        onRestoreStarted = { if (navigator.visibleRoute() == AppRoute.DriveDevices) navigator.pop() },
    )

    if (confirmFixedVolume) {
        ConfirmationAlert(
            hazeState = hazeState,
            title = stringResource(R.string.usb_allow_fixed_volume_confirm_title),
            description = stringResource(R.string.usb_allow_fixed_volume_confirm_message),
            confirmLabel = stringResource(R.string.enable),
            onConfirm = {
                AppSettings.setUsbAllowFixedVolume(true)
                onConfirmFixedVolumeChange(false)
            },
            onDismiss = { onConfirmFixedVolumeChange(false) },
        )
    }

    DacVolumeHud(hazeState)

    blockedAddonSong?.let { song ->
        AddonBlockedAlert(
            hazeState = hazeState,
            song = song,
            onDismiss = { onBlockedAddonSongChange(null) },
        )
    }

    addonLeftOutOfDownload?.let { (addon, why) ->
        InfoAlert(
            hazeState = hazeState,
            title = stringResource(R.string.download_addon_left_out_title, addon),
            description = when (why) {
                SourceRegistry.DownloadExclusion.DOWNLOADS_NOT_ALLOWED ->
                    stringResource(R.string.download_addon_not_allowed, addon)
                SourceRegistry.DownloadExclusion.NEEDS_LOSSLESS_OUTPUT ->
                    stringResource(R.string.download_addon_needs_lossless_output, addon)
            },
            onDismiss = { onAddonLeftOutOfDownloadChange(null) },
            inOwnWindow = inOwnWindow,
        )
    }
}

/** The addon exclusions already explained this session, as `configId:reason`. */
private val explainedDownloadExclusions = java.util.Collections.synchronizedSet(mutableSetOf<String>())

/** UIKit's sheet curve: leaves at once, settles long — a sheet let go of, not pushed. */
private val OnboardingDismissEasing = CubicBezierEasing(0.32f, 0.72f, 0f, 1f)

private fun tween(durationMillis: Int) =
    androidx.compose.animation.core.tween<Float>(durationMillis)

@Composable
private fun LibrarySort.localizedLabel(): String = when (this) {
    LibrarySort.DEFAULT -> stringResource(R.string.sort_default)
    LibrarySort.TITLE_ASC -> stringResource(R.string.sort_title_ascending)
    LibrarySort.TITLE_DESC -> stringResource(R.string.sort_title_descending)
}

/** The track-list sort menu, styled after the account switcher. */
@Composable
private fun FrostedSortMenu(
    hazeState: HazeState,
    selected: SongSort,
    offerTrackNumber: Boolean,
    onSelect: (SongSort) -> Unit,
    onFlipDateDirection: () -> Unit,
    onDismiss: () -> Unit,
) {
    FrostedMenuPanel(hazeState = hazeState, onDismiss = onDismiss) {
        val dateActive = selected == SongSort.DATE_ADDED_ASC ||
            selected == SongSort.DATE_ADDED_DESC
        val arrowRotation by animateFloatAsState(
            targetValue = if (selected == SongSort.DATE_ADDED_ASC) 180f else 0f,
            animationSpec = tween(durationMillis = 200),
            label = "dateAddedArrow",
        )
        Row(
            Modifier
                .fillMaxWidth()
                .heightIn(min = 48.dp)
                .clickable(role = Role.Button) { onFlipDateDirection() }
                .padding(horizontal = 20.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                stringResource(R.string.sort_date_added_toggle),
                style = MaterialTheme.typography.bodyLarge,
                modifier = Modifier.weight(1f),
            )
            if (dateActive) {
                Icon(
                    Icons.Rounded.ArrowUpward,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.rotate(arrowRotation),
                )
            }
        }
        SongSort.entries
            .filter { it != SongSort.DATE_ADDED_ASC && it != SongSort.DATE_ADDED_DESC }
            .filter { offerTrackNumber || it != SongSort.TRACK_NUMBER }
            .forEach { option ->
                FrostedMenuRow(
                    label = option.localizedLabel(),
                    checked = option == selected,
                    onClick = { onSelect(option) },
                )
            }
    }
}

/** A device folder's menu, off the same button: list or grid for its tabs. */
@Composable
private fun FrostedFolderMenu(
    hazeState: HazeState,
    sort: LocalMusicSort,
    viewType: LibraryViewType,
    onSort: (LocalMusicSort) -> Unit,
    onToggleViewType: () -> Unit,
    onDismiss: () -> Unit,
) {
    FrostedMenuPanel(hazeState = hazeState, onDismiss = onDismiss) {
        val grid = viewType == LibraryViewType.GRID
        FrostedMenuRow(
            label = stringResource(if (grid) R.string.switch_to_list_view else R.string.switch_to_grid_view),
            checked = false,
            onClick = onToggleViewType,
            icon = if (grid) LilyBloomIcons.ListView else LilyBloomIcons.GridView,
        )
        HorizontalDivider(
            modifier = Modifier.padding(vertical = 4.dp),
            thickness = 0.5.dp,
            color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f),
        )
        LocalMusicSort.entries.forEach { option ->
            FrostedMenuRow(
                label = option.localizedLabel(),
                checked = option == sort,
                onClick = { onSort(option) },
            )
        }
    }
}

/** The scrim and frosted panel both top-bar menus are drawn on. */
@OptIn(ExperimentalHazeMaterialsApi::class)
@Composable
private fun FrostedMenuPanel(
    hazeState: HazeState,
    onDismiss: () -> Unit,
    content: @Composable ColumnScope.() -> Unit,
) {
    val reduceDynamicBlur by AppSettings.reduceDynamicBlur.collectAsStateWithLifecycle()
    val shape = MaterialTheme.shapes.extraLarge
    Box(
        Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.scrim.copy(alpha = .48f))
            .clickable(onClick = onDismiss),
        contentAlignment = Alignment.TopEnd,
    ) {
        Surface(
            color = Color.Transparent,
            contentColor = MaterialTheme.colorScheme.onSurface,
            shape = shape,
            modifier = Modifier
                .padding(top = 56.dp, end = 20.dp)
                .width(IntrinsicSize.Max)
                .clip(shape)
                .then(
                    if (reduceDynamicBlur) {
                        Modifier.background(MaterialTheme.colorScheme.surface)
                    } else {
                        Modifier.optimizedHazeEffect(
                            state = hazeState,
                            style = HazeMaterials.thin(MaterialTheme.colorScheme.surface),
                        )
                    },
                )
                .clickable(onClick = {}),
        ) {
            Column(Modifier.padding(vertical = 8.dp), content = content)
        }
    }
}

/** One option on a frosted menu: its label, and a tick or [icon] at the end. */
@Composable
private fun FrostedMenuRow(
    label: String,
    checked: Boolean,
    onClick: () -> Unit,
    icon: ImageVector? = null,
) {
    Row(
        Modifier
            .fillMaxWidth()
            .heightIn(min = 44.dp)
            .clickable(role = Role.Button, onClick = onClick)
            .padding(horizontal = 20.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            label,
            style = MaterialTheme.typography.bodyLarge,
            modifier = Modifier.weight(1f),
        )
        if (checked) {
            Icon(
                Icons.Rounded.Check,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.primary,
            )
        } else if (icon != null) {
            Spacer(Modifier.width(16.dp))
            Icon(
                icon,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.size(20.dp),
            )
        }
    }
}

@Composable
private fun SongSort.localizedLabel(): String = when (this) {
    SongSort.DEFAULT -> stringResource(R.string.sort_default)
    SongSort.TRACK_NUMBER -> stringResource(R.string.sort_track_number)
    SongSort.TITLE_ASC -> stringResource(R.string.sort_title_ascending)
    SongSort.TITLE_DESC -> stringResource(R.string.sort_title_descending)
    SongSort.DATE_ADDED_ASC -> stringResource(R.string.sort_date_added_oldest)
    SongSort.DATE_ADDED_DESC -> stringResource(R.string.sort_date_added)
}

/** Whether this page id is one of the device folders. */
private fun String?.isDeviceFolder(): Boolean =
    this != null && startsWith("local:") &&
        !startsWith(Downloads.PLAYLIST_PREFIX) && !startsWith(LocalGroups.PREFIX) &&
        !startsWith(OfflinePlaylists.PREFIX)

/** Whether [videoId] is the track playing, and is known to be playing YouTube's own copy. */
private fun playingYouTubesOwn(videoId: String, controller: MediaController?): Boolean {
    val item = controller?.currentMediaItem?.takeIf { it.mediaId == videoId } ?: return false
    val uri = item.localConfiguration?.uri
    return QualityUpgrade.isKnownToBePlayingYouTubesOwn(
        videoId,
        uri?.let(QualityUpgrade::cacheTag),
        uri?.let(AudioCache::originOf),
    )
}

/** `M:SS`/`H:MM:SS`, the same shape [String?.durationMillis] parses back. */
private fun formatDurationText(ms: Long): String {
    val totalSeconds = ms / 1000
    val minutes = totalSeconds / 60
    val seconds = totalSeconds % 60
    return "%d:%02d".format(Locale.ROOT, minutes, seconds)
}

/** How far short of the end a seek is allowed to land. */
private const val SEEK_END_GUARD_MS = 1_000L

/** How far a detail page scrolls before its title moves up into the bar. */
private val DETAIL_TITLE_DROP = 320.dp

/** How fast, a second, a mini-player pull has to be moving when the finger lifts to decide. */
private val PLAYER_PULL_FLING_VELOCITY = 400.dp

/** M3's own scrim strength, which the player's dim stands in for. */
private const val PLAYER_SCRIM_ALPHA = 0.32f

/** [content] in a recompose scope of its own. */
@Composable
private fun Isolated(content: @Composable () -> Unit) = content()

/** Longer than the ⋯ menu's exit, so its panel keeps its frost on the way out. */
private const val SNAPSHOT_RELEASE_DELAY_MS = 400L

/** The player sheet's shape: square, as [RectangleShape] was. */
private object PlayerSheetShape : Shape {
    override fun createOutline(size: Size, layoutDirection: LayoutDirection, density: Density): Outline =
        Outline.Rectangle(Rect(0f, -size.height, size.width, size.height))
}

private const val TAB_HOME = 0
private const val TAB_EXPLORE = 1
private const val TAB_RADIO = 2
private const val TAB_LIBRARY = 3
private const val TAB_SEARCH = 4

/** Smoothly scroll a LazyList back to the top with eased deceleration. */
private suspend fun LazyListState.scrollToTopEased() {
    val firstIndex = this.firstVisibleItemIndex
    val scrollOffset = this.firstVisibleItemScrollOffset
    if (firstIndex == 0 && scrollOffset == 0) return

    val visibleItems = this.layoutInfo.visibleItemsInfo
    if (visibleItems.isEmpty()) return

    val avgHeight: Float = visibleItems.sumOf { it.size }.toFloat() / visibleItems.size
    val estimatedDistance: Float = avgHeight * firstIndex + scrollOffset

    if (firstIndex > FAR_LIST_THRESHOLD) {
        val targetIndex = firstIndex - FAR_LIST_THRESHOLD.coerceAtMost(firstIndex)
        this.scrollToItem(targetIndex)
        kotlinx.coroutines.delay(16L)
        val remainingOffset: Float = this.firstVisibleItemScrollOffset.toFloat() +
            visibleItems.getOrNull(0)?.size?.toFloat().orZero()
        if (remainingOffset > 0) {
            this.animateScrollBy(
                value = -remainingOffset,
                animationSpec = tween(SCROLL_TO_TOP_DURATION_MS, easing = FastOutSlowInEasing),
            )
        }
    } else {
        if (estimatedDistance > 0) {
            this.animateScrollBy(
                value = -estimatedDistance,
                animationSpec = tween(SCROLL_TO_TOP_DURATION_MS, easing = FastOutSlowInEasing),
            )
        }
    }
    if (this.firstVisibleItemIndex != 0 || this.firstVisibleItemScrollOffset != 0) {
        this.animateScrollToItem(0)
    }
}

/** Safely converts a nullable Float to non-null, defaulting to 0f for null. */
private fun Float?.orZero(): Float = this ?: 0f

/** The update sheet and its download / install actions. */
@Composable
private fun UpdateDialogHost(
    update: AppUpdateChecker.UpdateInfo,
    hazeState: HazeState,
    onClose: () -> Unit,
) {
    val context = LocalContext.current
    UpdateAvailableDialog(
        version = update.version,
        notes = update.notes,
        hazeState = hazeState,
        onDismiss = onClose,
        onDownload = {
            if (update.apkUrl != null) {
                AppUpdateChecker.startDownload(context)
            } else {
                context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(update.releaseUrl)))
                onClose()
            }
        },
        onCancelDownload = {
            AppUpdateChecker.cancelDownload()
        },
        onInstall = {
            val ready = AppUpdateChecker.download.value as? AppUpdateChecker.DownloadState.Ready
            ready?.let { AppUpdateChecker.installApk(context, it.file) }
        },
        onOpenReleasePage = {
            AppUpdateChecker.resetDownload()
            context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(update.releaseUrl)))
            onClose()
        },
    )
}

/** The top bar's update button. */
@Composable
private fun UpdateAvailableAction(version: String, onClick: () -> Unit) {
    val download by AppUpdateChecker.download.collectAsStateWithLifecycle()
    val downloading = download as? AppUpdateChecker.DownloadState.Downloading
    IconButton(onClick = onClick) {
        if (downloading != null) {
            val percent = (downloading.fraction * 100).toInt()
            Box(contentAlignment = Alignment.Center) {
                CircularProgressIndicator(
                    progress = { downloading.fraction },
                    modifier = Modifier.size(26.dp),
                    strokeWidth = 2.5.dp,
                    color = MaterialTheme.colorScheme.primary,
                    trackColor = MaterialTheme.colorScheme.primary.copy(alpha = 0.2f),
                )
                Text(
                    text = "$percent",
                    fontSize = 9.sp,
                    color = MaterialTheme.colorScheme.primary,
                )
            }
        } else {
            Icon(
                Icons.Rounded.Upgrade,
                contentDescription = stringResource(R.string.update_available, version),
                tint = MaterialTheme.colorScheme.primary,
            )
        }
    }
}

/** The Last.fm sign-in alert and the web-auth flow behind it. */
@Composable
private fun LastfmSignInHost(hazeState: HazeState, onClose: () -> Unit) {
    val context = LocalContext.current
    val loginScope = rememberCoroutineScope()
    var lastfmToken by remember { mutableStateOf<String?>(null) }
    var lastfmError by remember { mutableStateOf<String?>(null) }
    var lastfmStarting by remember { mutableStateOf(false) }
    fun openLastfmPage(token: String) {
        runCatching {
            context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(LastFM.getAuthUrl(token))))
        }.onFailure { lastfmError = it.message ?: context.getString(R.string.login_failed) }
    }
    LastfmLoginAlert(
        hazeState = hazeState,
        waiting = lastfmToken != null,
        error = lastfmError,
        onSignIn = {
            lastfmError = null
            lastfmToken?.let { openLastfmPage(it); return@LastfmLoginAlert }
            if (lastfmStarting) return@LastfmLoginAlert
            lastfmStarting = true
            loginScope.launch {
                val token = runCatching {
                    LastFM.initialize(
                        apiKey = AppSettings.lastfmApiKey.value,
                        secret = AppSettings.lastfmSecret.value,
                    )
                    LastFM.getToken().getOrThrow().token
                }.getOrElse { e ->
                    lastfmError = e.message ?: context.getString(R.string.login_failed)
                    lastfmStarting = false
                    return@launch
                }
                lastfmStarting = false
                lastfmToken = token
                openLastfmPage(token)
                LastFM.awaitSession(token)
                    .onSuccess { auth ->
                        AppSettings.setLastfmSessionKey(auth.session.key)
                        AppSettings.setLastfmUsername(auth.session.name)
                        AppSettings.setLastfmEnabled(true)
                        onClose()
                    }
                    .onFailure { e ->
                        lastfmToken = null
                        lastfmError =
                            if ((e as? LastFM.LastFmException)?.code == LastFM.ERROR_TOKEN_EXPIRED) {
                                context.getString(R.string.lastfm_sign_in_expired)
                            } else {
                                e.message ?: context.getString(R.string.login_failed)
                            }
                    }
            }
        },
        onDismiss = { onClose() },
    )
}

/** [HomeLayoutDialog] with the rows it edits, worked out only while it is open. */
/** The stream ceiling addon rows in search are dimmed against. */
@Composable
private fun collectAddonCeiling() = AppSettings.ceilingFor(
    wifi = AppSettings.audioQualityWifi.collectAsStateWithLifecycle().value,
    cellular = AppSettings.audioQualityCellular.collectAsStateWithLifecycle().value,
    metered = AppSettings.meteredConnection.collectAsStateWithLifecycle().value,
    override = AppSettings.streamCeilingOverride.collectAsStateWithLifecycle().value,
)

@Composable
private fun HomeLayoutEditorHost(
    state: UiState<List<HomeShelf>>,
    includeTopPicks: Boolean,
    includeMoods: Boolean,
    hazeState: HazeState,
    onDismiss: () -> Unit,
) {
    val topPicksTitle = stringResource(R.string.home_section_top_picks)
    val moodsTitle = stringResource(R.string.find_your_mood)
    val recentsTitle = stringResource(R.string.shelf_recents)
    val speedDialTitle = stringResource(R.string.speed_dial)
    val speedDial by AppSettings.homeSpeedDial.collectAsStateWithLifecycle()
    val sections = remember(state, includeTopPicks, includeMoods, speedDial, topPicksTitle, moodsTitle, recentsTitle, speedDialTitle) {
        homeSectionsFor(
            state = state,
            topPicksTitle = topPicksTitle,
            moodsTitle = moodsTitle,
            recentsTitle = recentsTitle,
            includeTopPicks = includeTopPicks,
            includeMoods = includeMoods,
            speedDialTitle = speedDialTitle.takeIf { speedDial },
        )
    }
    BackHandler(onBack = onDismiss)
    HomeLayoutDialog(sections = sections, hazeState = hazeState, onDismiss = onDismiss)
}

/** The Home rows as the feed would draw them, for [HomeLayoutDialog]. */
private fun homeSectionsFor(
    state: UiState<List<HomeShelf>>,
    topPicksTitle: String,
    moodsTitle: String,
    recentsTitle: String,
    includeTopPicks: Boolean,
    includeMoods: Boolean,
    /** Speed dial's title while it is switched on, else null. */
    speedDialTitle: String? = null,
): List<HomeSectionPref> = buildList {
    if (includeTopPicks) add(HomeSectionPref(HomeLayout.TOP_PICKS, topPicksTitle))
    val shelves = (state as? UiState.Success)?.data.orEmpty()
    val speedDialShelf = speedDialTitle?.let {
        shelves.firstOrNull { shelf -> isSpeedDialSource(shelf.title) && shelf.items.isNotEmpty() }
    }
    shelves.forEachIndexed { index, shelf ->
        val key = HomeLayout.keyForShelf(shelf.title, YtMusicRepository.RECENT_TITLE)
        val title = when {
            key == HomeLayout.RECENTS -> recentsTitle
            shelf === speedDialShelf -> speedDialTitle
            else -> shelf.title
        }
        add(HomeSectionPref(key, title))
        if (index == 0 && includeMoods) {
            add(HomeSectionPref(HomeLayout.FIND_YOUR_MOOD, moodsTitle))
        }
    }
    if (shelves.isEmpty() && includeMoods) {
        add(HomeSectionPref(HomeLayout.FIND_YOUR_MOOD, moodsTitle))
    }
}.distinctBy { it.key }
