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

internal val explainedDownloadExclusions = java.util.Collections.synchronizedSet(mutableSetOf<String>())

/** UIKit's sheet curve: leaves at once, settles long — a sheet let go of, not pushed. */
internal val OnboardingDismissEasing = CubicBezierEasing(0.32f, 0.72f, 0f, 1f)

internal fun tween(durationMillis: Int) =
    androidx.compose.animation.core.tween<Float>(durationMillis)

@Composable
internal fun LibrarySort.localizedLabel(): String = when (this) {
    LibrarySort.DEFAULT -> stringResource(R.string.sort_default)
    LibrarySort.TITLE_ASC -> stringResource(R.string.sort_title_ascending)
    LibrarySort.TITLE_DESC -> stringResource(R.string.sort_title_descending)
}

/** The track-list sort menu, styled after the account switcher. */
@Composable
internal fun FrostedSortMenu(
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
internal fun FrostedFolderMenu(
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
internal fun FrostedMenuPanel(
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
internal fun FrostedMenuRow(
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
internal fun SongSort.localizedLabel(): String = when (this) {
    SongSort.DEFAULT -> stringResource(R.string.sort_default)
    SongSort.TRACK_NUMBER -> stringResource(R.string.sort_track_number)
    SongSort.TITLE_ASC -> stringResource(R.string.sort_title_ascending)
    SongSort.TITLE_DESC -> stringResource(R.string.sort_title_descending)
    SongSort.DATE_ADDED_ASC -> stringResource(R.string.sort_date_added_oldest)
    SongSort.DATE_ADDED_DESC -> stringResource(R.string.sort_date_added)
}

/** Whether this page id is one of the device folders. */
internal fun String?.isDeviceFolder(): Boolean =
    this != null && startsWith("local:") &&
        !startsWith(Downloads.PLAYLIST_PREFIX) && !startsWith(LocalGroups.PREFIX) &&
        !startsWith(OfflinePlaylists.PREFIX)

/** Whether [videoId] is the track playing, and is known to be playing YouTube's own copy. */
internal fun playingYouTubesOwn(videoId: String, controller: MediaController?): Boolean {
    val item = controller?.currentMediaItem?.takeIf { it.mediaId == videoId } ?: return false
    val uri = item.localConfiguration?.uri
    return QualityUpgrade.isKnownToBePlayingYouTubesOwn(
        videoId,
        uri?.let(QualityUpgrade::cacheTag),
        uri?.let(AudioCache::originOf),
    )
}

/** `M:SS`/`H:MM:SS`, the same shape [String?.durationMillis] parses back. */
internal fun formatDurationText(ms: Long): String {
    val totalSeconds = ms / 1000
    val minutes = totalSeconds / 60
    val seconds = totalSeconds % 60
    return "%d:%02d".format(Locale.ROOT, minutes, seconds)
}

/** How far short of the end a seek is allowed to land. */
internal const val SEEK_END_GUARD_MS = 1_000L

/** How far a detail page scrolls before its title moves up into the bar. */
internal val DETAIL_TITLE_DROP = 320.dp

/** How fast, a second, a mini-player pull has to be moving when the finger lifts to decide. */
internal val PLAYER_PULL_FLING_VELOCITY = 400.dp

/** M3's own scrim strength, which the player's dim stands in for. */
internal const val PLAYER_SCRIM_ALPHA = 0.32f

/** [content] in a recompose scope of its own. */
@Composable
internal fun Isolated(content: @Composable () -> Unit) = content()

/** Longer than the ⋯ menu's exit, so its panel keeps its frost on the way out. */
internal const val SNAPSHOT_RELEASE_DELAY_MS = 400L

/** The player sheet's shape: square, as [RectangleShape] was. */
internal object PlayerSheetShape : Shape {
    override fun createOutline(size: Size, layoutDirection: LayoutDirection, density: Density): Outline =
        Outline.Rectangle(Rect(0f, -size.height, size.width, size.height))
}

internal const val TAB_HOME = 0
internal const val TAB_EXPLORE = 1
internal const val TAB_RADIO = 2
internal const val TAB_LIBRARY = 3
internal const val TAB_SEARCH = 4

/** Smoothly scroll a LazyList back to the top with eased deceleration. */
internal suspend fun LazyListState.scrollToTopEased() {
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
internal fun Float?.orZero(): Float = this ?: 0f

/** The update sheet and its download / install actions. */
@Composable
internal fun UpdateDialogHost(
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
internal fun UpdateAvailableAction(version: String, onClick: () -> Unit) {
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
internal fun LastfmSignInHost(hazeState: HazeState, onClose: () -> Unit) {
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
internal fun collectAddonCeiling() = AppSettings.ceilingFor(
    wifi = AppSettings.audioQualityWifi.collectAsStateWithLifecycle().value,
    cellular = AppSettings.audioQualityCellular.collectAsStateWithLifecycle().value,
    metered = AppSettings.meteredConnection.collectAsStateWithLifecycle().value,
    override = AppSettings.streamCeilingOverride.collectAsStateWithLifecycle().value,
)

@Composable
internal fun HomeLayoutEditorHost(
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
internal fun homeSectionsFor(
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
