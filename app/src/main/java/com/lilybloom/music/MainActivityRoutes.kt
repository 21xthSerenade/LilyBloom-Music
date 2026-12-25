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

internal data class ShellState(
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
internal fun rememberShellState(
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
internal data class DownloadActions(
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
internal fun rememberDownloadActions(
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
internal fun FloatingGuideHost() {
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
internal fun ExternalLinksHost(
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
internal fun LibraryRoutesPage(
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
internal fun DetailRoutePage(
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
internal fun BoxScope.TopChromeHost(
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
internal fun ServiceRoutesPage(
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
internal fun StudioRoutesPage(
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
internal fun nextAppearanceBack(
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
internal fun SettingsRoutePage(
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
internal fun RootOverlaysHost(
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
