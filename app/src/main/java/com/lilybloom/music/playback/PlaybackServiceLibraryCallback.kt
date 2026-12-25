package com.lilybloom.music.playback

import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.media.AudioDeviceCallback
import android.media.AudioDeviceInfo
import android.media.AudioFormat
import android.media.AudioManager
import android.media.MediaMetadataRetriever
import android.media.audiofx.AudioEffect
import android.net.Uri
import android.widget.Toast
import android.os.Bundle
import android.os.Handler
import android.os.SystemClock
import com.lilybloom.music.data.TelemetryProvenance
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import android.util.Log
import androidx.media3.common.AudioAttributes
import androidx.media3.common.C
import androidx.media3.common.DeviceInfo
import androidx.media3.common.FlagSet
import androidx.media3.common.ForwardingPlayer
import androidx.media3.common.Format
import androidx.media3.common.MediaItem
import androidx.media3.common.MimeTypes
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.common.Timeline
import androidx.core.net.toUri
import androidx.core.app.NotificationManagerCompat
import androidx.media3.common.MediaMetadata
import androidx.media3.common.PlaybackParameters
import androidx.media3.common.audio.AudioProcessor
import androidx.media3.common.audio.SonicAudioProcessor
import androidx.media3.common.util.UnstableApi
import androidx.media3.decoder.ffmpeg.FfmpegAudioRenderer
import androidx.media3.decoder.ffmpeg.FfmpegLibrary
import androidx.media3.datasource.DefaultDataSource
import androidx.media3.datasource.ResolvingDataSource
import androidx.media3.datasource.okhttp.OkHttpDataSource
import androidx.media3.exoplayer.DecoderReuseEvaluation
import androidx.media3.exoplayer.DefaultLoadControl
import androidx.media3.exoplayer.DefaultRenderersFactory
import androidx.media3.exoplayer.Renderer
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.source.ShuffleOrder
import androidx.media3.exoplayer.analytics.AnalyticsListener
import androidx.media3.exoplayer.audio.AudioRendererEventListener
import androidx.media3.exoplayer.audio.AudioSink
import androidx.media3.exoplayer.audio.DefaultAudioSink
import androidx.media3.exoplayer.audio.SilenceSkippingAudioProcessor
import androidx.media3.exoplayer.mediacodec.MediaCodecSelector
import androidx.media3.exoplayer.mediacodec.MediaCodecUtil
import androidx.media3.exoplayer.source.DefaultMediaSourceFactory
import androidx.media3.datasource.DataSource
import androidx.media3.datasource.DataSpec
import androidx.media3.datasource.TransferListener
import androidx.media3.exoplayer.upstream.BandwidthMeter
import androidx.media3.exoplayer.upstream.DefaultBandwidthMeter
import androidx.media3.exoplayer.upstream.DefaultLoadErrorHandlingPolicy
import androidx.media3.exoplayer.upstream.LoadErrorHandlingPolicy
import androidx.media3.session.CommandButton
import androidx.media3.session.DefaultMediaNotificationProvider
import androidx.media3.session.LibraryResult
import androidx.media3.session.MediaConstants
import androidx.media3.session.MediaLibraryService
import androidx.media3.session.MediaLibraryService.MediaLibrarySession
import androidx.media3.session.MediaLibraryService.LibraryParams
import androidx.media3.session.MediaNotification
import androidx.media3.session.MediaSession
import androidx.media3.session.MediaSessionService
import androidx.media3.session.SessionCommand
import androidx.media3.session.SessionError
import androidx.media3.session.SessionResult
import com.google.common.collect.ImmutableList
import com.google.common.util.concurrent.Futures
import com.google.common.util.concurrent.ListenableFuture
import kotlinx.coroutines.guava.await
import kotlinx.coroutines.guava.future
import com.lilybloom.music.playback.audio.DspChain
import com.lilybloom.music.playback.cast.CastController
import com.lilybloom.music.playback.cast.CastPlayback
import com.lilybloom.music.playback.cast.CastSink
import com.lilybloom.music.playback.cast.RemoteSpeaker
import com.lilybloom.music.playback.cast.Speakers
import com.lilybloom.music.playback.cast.CastStream
import com.lilybloom.music.playback.audio.PrecisionAudioSink
import com.lilybloom.music.playback.dsd.DsdExtractorsFactory
import com.lilybloom.music.playback.audio.DirectAudioProbe
import com.lilybloom.music.playback.audio.OutputNegotiator
import com.lilybloom.music.playback.audio.PcmEncoding
import com.lilybloom.music.playback.audio.SourceDescriptor
import com.lilybloom.music.playback.audio.bitperfect.AndroidIdleReleaseScheduler
import com.lilybloom.music.playback.audio.bitperfect.BitPerfectAudioSink
import com.lilybloom.music.playback.audio.bitperfect.BitPerfectOutput
import com.lilybloom.music.playback.audio.bitperfect.BitPerfectRoutingSink
import com.lilybloom.music.playback.audio.bitperfect.DacVolume
import com.lilybloom.music.playback.audio.bitperfect.usb.UsbDirectDevices
import com.lilybloom.music.playback.audio.bluetooth.BluetoothAudioTracker
import com.lilybloom.music.playback.audio.bluetooth.BluetoothTelemetry
import com.lilybloom.music.MainActivity
import com.lilybloom.music.data.listentogether.ListenTogether
import com.lilybloom.music.data.listentogether.partyQueueIndexOf
import com.lilybloom.music.data.listentogether.partyUpcomingAfter
import com.lilybloom.music.R
import com.lilybloom.music.data.LocalMediaRepository
import com.lilybloom.music.data.OfflinePlaylists
import com.lilybloom.music.data.canvas.CanvasRepository
import com.lilybloom.music.data.innertube.InnertubeParser
import com.lilybloom.music.data.YtMusicRepository
import com.lilybloom.music.data.lyrics.EmbeddedLyrics
import com.lilybloom.music.data.lyrics.LyricLine
import com.lilybloom.music.data.lyrics.LyricsRepository
import com.lilybloom.music.data.lyrics.LyricsSource
import com.lilybloom.music.data.lyrics.LyricTimelineMapping
import com.lilybloom.music.data.lyrics.lyricActiveLineIndex
import com.lilybloom.music.data.lyrics.lyricLineActivationMs
import com.lilybloom.music.data.lyrics.lyricTimelinePositionMs
import com.lilybloom.music.data.lyrics.lyricWordPositionMs
import com.lilybloom.music.data.model.NOTIFICATION_ART_PX
import com.lilybloom.music.data.model.PlaybackSourceType
import com.lilybloom.music.data.model.QueueEntryIdentity
import com.lilybloom.music.data.model.SearchFilter
import com.lilybloom.music.data.model.SearchResult
import com.lilybloom.music.data.model.BrowseItem
import com.lilybloom.music.data.model.BrowseType
import com.lilybloom.music.data.model.ShelfItem
import com.lilybloom.music.data.model.artworkAt
import com.lilybloom.music.data.model.durationMillis
import com.lilybloom.music.data.model.youTubeThumbnailFallback
import com.lilybloom.music.data.model.QueueTier
import com.lilybloom.music.data.sources.SourceRegistry
import com.lilybloom.music.download.Downloads
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.CopyOnWriteArraySet
import java.util.concurrent.atomic.AtomicLong
import com.lilybloom.music.data.Http
import com.lilybloom.music.auth.SignedIn
import com.lilybloom.music.data.LikeState
import com.lilybloom.music.data.NerdStats
import com.lilybloom.music.data.TrackLog
import com.lilybloom.music.data.discord.DiscordRPC
import com.lilybloom.music.data.discord.discordAudioQualityLine
import com.lilybloom.music.data.innertube.PlaybackTracker
import com.lilybloom.music.data.stats.ListeningRecorder
import com.lilybloom.music.data.innertube.PlayerClient
import com.lilybloom.music.data.innertube.StreamResolver
import com.lilybloom.music.data.model.LikeStatus
import com.lilybloom.music.data.model.Song
import com.lilybloom.music.data.model.isUnresolvedSpotify
import com.lilybloom.music.data.remote.RemoteArtworkStore
import com.lilybloom.music.data.scrobbling.LastFM
import com.lilybloom.music.data.scrobbling.ListenBrainzManager
import com.lilybloom.music.data.scrobbling.ResonanceManager
import com.lilybloom.music.data.scrobbling.ScrobbleRetry
import com.lilybloom.music.data.scrobbling.ScrobbleManager
import com.lilybloom.music.data.settings.AppSettings
import com.lilybloom.music.data.settings.AudioQuality
import com.lilybloom.music.data.settings.BitPerfectMode
import com.lilybloom.music.data.settings.permits
import com.lilybloom.music.data.settings.EqualizerMode
import com.lilybloom.music.data.settings.OutputPcmMode
import com.lilybloom.music.data.sources.SourceKind
import com.lilybloom.music.data.sources.SourceResolver
import com.lilybloom.music.data.sources.SourceStream
import com.lilybloom.music.data.sources.StreamFormat
import com.lilybloom.music.data.sources.TrackMatcher
import com.lilybloom.music.data.ArtworkPrefetch
import com.lilybloom.music.data.model.PLAYER_ART_PX
import com.lilybloom.music.playback.smart.AutomixAnalysisSource
import com.lilybloom.music.playback.smart.VersionAudioAligner
import com.lilybloom.music.ui.player.KaraokeStatus
import com.lilybloom.music.ui.haptics.Haptic
import com.lilybloom.music.ui.haptics.hapticsFor
import com.lilybloom.music.ui.player.discardBlockedAutoMixAmbient
import com.lilybloom.music.ui.player.prefetchAutoMixArtwork
import com.lilybloom.music.lockscreen.AmbientFullScreen
import com.lilybloom.music.widget.MediaWidget
import com.lilybloom.music.widget.MediaWidgetSnapshot
import com.lilybloom.music.wear.WearBridge
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Deferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.cancel
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.collect
import kotlinx.coroutines.flow.combine
import com.lilybloom.music.playback.karaoke.KaraokeMasks
import com.lilybloom.music.playback.karaoke.TrackMasks
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.drop
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.selects.select
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeout
import kotlinx.coroutines.withTimeoutOrNull
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.pow
import kotlin.math.sin
import kotlin.math.sqrt
import kotlin.math.roundToInt
import kotlin.random.Random
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.TimeoutCancellationException
import java.util.Locale
import java.util.UUID

/** Handles browsing and content resolution for Android Auto and other MediaBrowser clients. */
internal fun PlaybackService.createMediaLibraryCallback(): MediaLibrarySession.Callback = object : MediaLibrarySession.Callback {

    /** A song tapped in the car's queue plays, as it does in every other car music app. */
    override fun onPlayerInteractionFinished(
        session: MediaSession,
        controllerInfo: MediaSession.ControllerInfo,
        playerCommands: Player.Commands,
    ) {
        if (playerCommands.contains(Player.COMMAND_SEEK_TO_MEDIA_ITEM) &&
            (session.isAutoCompanionController(controllerInfo) || session.isAutomotiveController(controllerInfo)) &&
            !session.player.playWhenReady
        ) {
            session.player.play()
        }
    }

    override fun onConnect(
        session: MediaSession,
        controller: MediaSession.ControllerInfo,
    ): MediaSession.ConnectionResult {
        if (!isControllerAllowed(
                packageName = controller.packageName,
                ownPackage = packageName,
                trusted = controller.isTrusted,
                automotive = session.isAutomotiveController(controller),
                autoCompanion = session.isAutoCompanionController(controller),
                mediaControlGranted = holdsMediaControlGrant(controller),
            )
        ) {
            return MediaSession.ConnectionResult.reject()
        }
        val sessionCommands = MediaSession.ConnectionResult.DEFAULT_SESSION_AND_LIBRARY_COMMANDS
            .buildUpon()
            .add(favoriteCommand)
            .add(boundedContextCommand)
            .add(clearBoundedContextCommand)
            .add(autoplayCommand)
            .add(shuffleCommand)
            .add(startStationCommand)
            .add(partyStartCommand)
            .add(partyLeaveCommand)
            .add(revertToOriginalCommand)
            .add(swapToVersionCommand)
            .add(beginRadioQueueCommand)
            .add(commitRadioQueueCommand)
            .add(upgradeQualityCommand)
            .add(swapVersionCommand)
            .add(queueDragCommand)
            .add(queueMoveToUserCommand)
            .add(queueReplayHistoryCommand)
            .add(queueRemoveUndoCommand)
            .add(queueRemoveEntriesUndoCommand)
            .add(queueClearUndoCommand)
            .add(queueUndoCommand)
            .build()
        return MediaSession.ConnectionResult.AcceptedResultBuilder(session, controller)
            .setAvailablePlayerCommands(MediaSession.ConnectionResult.DEFAULT_PLAYER_COMMANDS)
            .setAvailableSessionCommands(sessionCommands)
            .build()
    }

    override fun onCustomCommand(
        session: MediaSession,
        controller: MediaSession.ControllerInfo,
        customCommand: SessionCommand,
        args: Bundle,
    ): ListenableFuture<SessionResult> {
        when (customCommand.customAction) {
            ACTION_QUEUE_REMOVE_WITH_UNDO, ACTION_QUEUE_REMOVE_ENTRIES_WITH_UNDO,
            ACTION_QUEUE_CLEAR_WITH_UNDO, ACTION_QUEUE_UNDO -> {
                val editArgs = Bundle(args)
                return scope.future {
                    queueMoveMutex.withLock {
                        val success = when (customCommand.customAction) {
                            ACTION_QUEUE_UNDO -> undoQueueEdit(editArgs)
                            ACTION_QUEUE_REMOVE_ENTRIES_WITH_UNDO ->
                                removeQueueEntriesWithUndo(editArgs)
                            else -> removeQueueWithUndo(
                                editArgs,
                                customCommand.customAction == ACTION_QUEUE_CLEAR_WITH_UNDO,
                            )
                        }
                        SessionResult(if (success) SessionResult.RESULT_SUCCESS else SessionError.ERROR_INVALID_STATE)
                    }
                }
            }
            ACTION_QUEUE_MOVE_TO_USER -> {
                val moveArgs = Bundle(args)
                return scope.future {
                    queueMoveMutex.withLock {
                        SessionResult(
                            if (moveQueueEntryToUser(moveArgs)) SessionResult.RESULT_SUCCESS
                            else SessionError.ERROR_INVALID_STATE,
                        )
                    }
                }
            }
            ACTION_QUEUE_REPLAY_HISTORY -> {
                val replayArgs = Bundle(args)
                return scope.future {
                    queueMoveMutex.withLock {
                        SessionResult(
                            if (replayFromHistory(replayArgs)) SessionResult.RESULT_SUCCESS
                            else SessionError.ERROR_INVALID_STATE,
                        )
                    }
                }
            }
            ACTION_START_BOUNDED_CONTEXT -> startBoundedContext(args)
            ACTION_CLEAR_BOUNDED_CONTEXT -> clearBoundedContext()
            ACTION_TOGGLE_AUTOPLAY -> toggleAutoplayFromNotification()
            ACTION_TOGGLE_SHUFFLE -> toggleShuffleFromSession()
            ACTION_START_STATION -> startStationFromSession()
            ACTION_PARTY_START -> startPartyFromCar()
            ACTION_PARTY_LEAVE -> leavePartyFromCar()
            ACTION_REVERT_TO_ORIGINAL -> revertCurrentToOriginal()
            ACTION_SWAP_TO_VERSION -> swapCurrentToVersion(args)
            ACTION_BEGIN_RADIO_QUEUE -> beginRadioQueue()
            ACTION_COMMIT_RADIO_QUEUE -> player?.let({ saveQueueSnapshotImmediately(it) })
            ACTION_UPGRADE_QUALITY -> upgradeQualityNow()
            ACTION_SWAP_VERSION -> {
                val bundle = args.getBundle(EXTRA_SWAP_MEDIA_ITEM)
                if (bundle != null) {
                    val targetSong = songFromBundle(bundle)
                    val accepted = smoothSwapCurrentTrackVersion(targetSong.toMediaItem())
                    if (accepted) {
                        if (targetSong.isVideo) {
                            MusicOnlyPlayback.keep(targetSong.videoId)
                        } else {
                            session.player.currentMediaItem?.mediaId?.let(MusicOnlyPlayback::letGo)
                        }
                    } else {
                        publishSwapRejection(
                            targetSong.videoId, versionSwapGeneration, "refused",
                        )
                    }
                }
            }
            ACTION_QUEUE_DRAG -> {
                if (args.getBoolean(EXTRA_QUEUE_DRAG_ACTIVE, false)) {
                    partySync?.beginQueueDrag()
                } else {
                    partySync?.endQueueDrag()
                }
            }
            ACTION_TOGGLE_FAVORITE -> session.player.currentMediaItem
                ?.takeIf({ canLike(it) })
                ?.let { item ->
                    val song = item.toSong()
                    if (song.localUri != null) {
                        OfflinePlaylists.toggleLike(song)
                    } else {
                        toggleFavoriteFromNotification(item.mediaId)
                    }
                }
            else -> return Futures.immediateFuture(
                SessionResult(SessionError.ERROR_NOT_SUPPORTED),
            )
        }
        return Futures.immediateFuture(SessionResult(SessionResult.RESULT_SUCCESS))
    }

    override fun onGetLibraryRoot(
        session: MediaLibrarySession,
        browser: MediaSession.ControllerInfo,
        params: LibraryParams?,
    ): ListenableFuture<LibraryResult<MediaItem>> {
        val isRecent = params?.isRecent == true ||
            params?.extras?.getBoolean("android.service.media.extra.RECENT") == true ||
            params?.extras?.getBoolean("androidx.media.MediaBrowserCompat.EXTRA_RECENT") == true

        val rootId = if (isRecent) MEDIA_RESUME_ID else MEDIA_ROOT_ID
        (params?.extras?.getInt(MEDIA_ART_SIZE_HINT, 0)?.takeIf { it > 0 }
            ?: params?.extras?.getInt(AUTO_BROWSER_ICON_SIZE, 0)?.takeIf { it > 0 })?.let {
            CarArtwork.sizePx = it.coerceIn(NOTIFICATION_ART_PX, CarArtwork.MAX_SIZE_PX)
        }
        val rootExtras = buildContentStyleBundle(
            CONTENT_STYLE_GRID_ITEM_HINT_VALUE,
            CONTENT_STYLE_LIST_ITEM_HINT_VALUE,
        )
        val rootItem = MediaItem.Builder()
            .setMediaId(rootId)
            .setMediaMetadata(
                MediaMetadata.Builder()
                    .setTitle(getString(R.string.app_name))
                    .setIsBrowsable(true)
                    .setIsPlayable(false)
                    .setMediaType(MediaMetadata.MEDIA_TYPE_FOLDER_MIXED)
                    .setExtras(rootExtras)
                    .build(),
            )
            .build()
        val rootParams = LibraryParams.Builder()
            .setExtras(rootExtras)
            .setRecent(isRecent)
            .build()
        if (!isRecent) scope.launch(Dispatchers.IO) {
            try {
                cachedHomeFeed()
                cachedQuickPicksSongs()
            } catch (_: Exception) {}
        }

        return Futures.immediateFuture(LibraryResult.ofItem(rootItem, rootParams))
    }

    override fun onGetChildren(
        session: MediaLibrarySession,
        browser: MediaSession.ControllerInfo,
        parentId: String,
        page: Int,
        pageSize: Int,
        params: LibraryParams?,
    ): ListenableFuture<LibraryResult<ImmutableList<MediaItem>>> = scope.future(Dispatchers.IO) {
        val isGridFolder = parentId == MEDIA_ROOT_ID || parentId == MEDIA_PLAYLISTS_ID || parentId == MEDIA_PARTY_ID ||
            parseMoodMediaId(parentId) != null
        val items: List<MediaItem> = when (parentId) {
            MEDIA_ROOT_ID -> listOf(
                createFolderItem(MEDIA_QUICK_PICKS_ID, getString(R.string.shelf_quick_picks), mediaType = MediaMetadata.MEDIA_TYPE_FOLDER_PLAYLISTS),
                createFolderItem(MEDIA_RECENTS_ID, getString(R.string.shelf_recents), mediaType = MediaMetadata.MEDIA_TYPE_FOLDER_PLAYLISTS),
                createFolderItem(MEDIA_LIKED_ID, getString(R.string.auto_liked), mediaType = MediaMetadata.MEDIA_TYPE_FOLDER_PLAYLISTS),
                createFolderItem(MEDIA_MORE_ID, getString(R.string.library), mediaType = MediaMetadata.MEDIA_TYPE_FOLDER_MIXED),
            )
            MEDIA_MORE_ID -> listOfNotNull(
                partyFolderItem(),
                createFolderItem(MEDIA_PLAYLISTS_ID, getString(R.string.playlists), mediaType = MediaMetadata.MEDIA_TYPE_FOLDER_PLAYLISTS, isGrid = true),
                createFolderItem(MEDIA_EXPLORE_ID, getString(R.string.explore), mediaType = MediaMetadata.MEDIA_TYPE_FOLDER_MIXED),
                createFolderItem(MEDIA_DOWNLOADS_ID, getString(R.string.downloads), mediaType = MediaMetadata.MEDIA_TYPE_FOLDER_MIXED),
                createFolderItem(MEDIA_LOCAL_MUSIC_ID, getString(R.string.local_music), mediaType = MediaMetadata.MEDIA_TYPE_FOLDER_MIXED),
            )
            MEDIA_PARTY_ID -> partyItems()
            MEDIA_PARTY_LISTENERS_ID -> if (ListenTogether.state.value.inParty) partyListeners()
                else listOf(createInfoItem("msg:party_ended", getString(R.string.auto_party_ended)))
            MEDIA_EXPLORE_ID -> {
                val sections = cachedExploreSections()
                when {
                    sections == null -> listOf(loadFailedItem(parentId))
                    sections.none { it.items.isNotEmpty() } -> listOf(createInfoItem("msg:empty_explore", getString(R.string.nothing_to_explore)))
                    else -> sections.flatMap { section ->
                        section.items.map { mood ->
                            createFolderItem(moodMediaId(mood.browseId, mood.params), mood.title, mediaType = MediaMetadata.MEDIA_TYPE_FOLDER_PLAYLISTS, isGrid = true)
                                .inGroup(section.title)
                        }
                    }
                }
            }
            MEDIA_RESUME_ID -> listOfNotNull(resumeItem())
            MEDIA_RECENTS_ID -> if (com.lilybloom.music.data.innertube.Innertube.identity == null) {
                listOf(createLoginPromptItem()).also { promptSignIn() }
            } else {
                val snapshot = snapshotRecents()
                val songs = if (snapshot.isNotEmpty()) {
                    if (!isRecentsFresh()) {
                        refreshFolderInBackground(session, browser, parentId, params) {
                            cachedRecentsSongs()?.size ?: 0
                        }
                    }
                    snapshot
                } else {
                    val asked = com.lilybloom.music.data.innertube.Innertube.identity
                    cachedRecentsSongs() ?: if (asked != com.lilybloom.music.data.innertube.Innertube.identity && com.lilybloom.music.data.innertube.Innertube.identity != null) cachedRecentsSongs() else null
                }
                songs?.forEach { songCache[it.videoId] = it }
                if (songs == null && com.lilybloom.music.data.innertube.Innertube.identity == null) listOf(createLoginPromptItem()).also { promptSignIn() }
                else if (songs == null) listOf(loadFailedItem(parentId)) else if (songs.isNotEmpty()) autoBrowseItems(songs, QueueSource(getString(R.string.shelf_recents), PlaybackSourceType.BROWSE, parentId)) else listOf(
                    createInfoItem(
                        "msg:empty_recents",
                        getString(R.string.auto_empty_recents_title),
                        getString(R.string.auto_empty_recents_subtitle),
                    ),
                )
            }
            MEDIA_QUICK_PICKS_ID -> {
                val snapshot = snapshotQuickPicks()
                val songs = if (snapshot.isNotEmpty()) {
                    if (!isQuickPicksFresh()) {
                        refreshFolderInBackground(session, browser, parentId, params) {
                            cachedQuickPicksSongs()?.size ?: 0
                        }
                    }
                    snapshot
                } else {
                    val asked = com.lilybloom.music.data.innertube.Innertube.identity
                    val fetched = cachedQuickPicksSongs() ?: if (asked != com.lilybloom.music.data.innertube.Innertube.identity) cachedQuickPicksSongs() else null
                    if (fetched == null) {
                        refreshFolderInBackground(session, browser, parentId, params) {
                            delay(FAILURE_MEMO_MS)
                            cachedQuickPicksSongs()?.size ?: 0
                        }
                    }
                    fetched.orEmpty().ifEmpty {
                        snapshotHome()?.shelves?.flatMap { it.items }
                            ?.mapNotNull { it.toSongOrNull() }
                            ?.distinctBy { it.videoId }
                            .orEmpty()
                    }.ifEmpty {
                        Downloads.getDownloadedSongs(this@createMediaLibraryCallback).take(MAX_AUTO_PAGE_SIZE)
                    }
                }
                songs.forEach { songCache[it.videoId] = it }
                if (songs.isNotEmpty()) autoBrowseItems(songs, QueueSource(getString(R.string.shelf_quick_picks), PlaybackSourceType.BROWSE, parentId)) else listOf(loadFailedItem(parentId))
            }
            MEDIA_LIKED_ID -> {
                if (com.lilybloom.music.data.innertube.Innertube.identity == null) {
                    listOf(createLoginPromptItem()).also { promptSignIn() }
                } else {
                    val snapshot = snapshotLiked()
                    var page = cachedLikedPage
                    var pageCookie = cachedLikedCookie
                    val songs = if (snapshot.isNotEmpty()) {
                        if (!isLikedFresh()) {
                            refreshFolderInBackground(session, browser, parentId, params) {
                                cachedLikedSongs()?.size ?: 0
                            }
                        }
                        snapshot
                    } else {
                        val asked = com.lilybloom.music.data.innertube.Innertube.identity
                        (cachedLikedSongs() ?: if (asked != com.lilybloom.music.data.innertube.Innertube.identity && com.lilybloom.music.data.innertube.Innertube.identity != null) cachedLikedSongs() else null).also {
                            page = cachedLikedPage
                            pageCookie = cachedLikedCookie
                        }
                    }
                    songs?.forEach { songCache[it.videoId] = it }
                    if (songs == null && com.lilybloom.music.data.innertube.Innertube.identity == null) {
                        listOf(createLoginPromptItem()).also { promptSignIn() }
                    } else if (songs == null) {
                        listOf(loadFailedItem(parentId))
                    } else if (songs.isNotEmpty()) {
                        if (pageCookie != com.lilybloom.music.data.innertube.Innertube.identity) listOf(unavailableItem(parentId))
                        else autoBrowseItems(
                            page?.songs ?: songs,
                            QueueSource(getString(R.string.auto_liked), PlaybackSourceType.BROWSE, YtMusicRepository.LIKED_MUSIC),
                            page?.continuation,
                            pageCookie,
                            withShuffle = true,
                        )
                    } else {
                        listOf(
                            createInfoItem(
                                "msg:empty_liked",
                                getString(R.string.auto_empty_liked_title),
                                getString(R.string.auto_empty_liked_subtitle),
                            ),
                        )
                    }
                }
            }
            MEDIA_DOWNLOADS_ID -> {
                val downloaded = Downloads.getDownloadedSongs(this@createMediaLibraryCallback)
                downloaded.forEach { songCache[it.videoId] = it }
                if (downloaded.isNotEmpty()) autoBrowseItems(downloaded, QueueSource(getString(R.string.downloads), PlaybackSourceType.BROWSE, parentId), cookie = null, withShuffle = true) else listOf(
                    createInfoItem(
                        "msg:empty_downloads",
                        getString(R.string.auto_empty_offline_title),
                        getString(R.string.auto_empty_offline_subtitle),
                    ),
                )
            }
            MEDIA_PLAYLISTS_ID -> {
                if (com.lilybloom.music.data.innertube.Innertube.identity == null) {
                    listOf(createLoginPromptItem()).also { promptSignIn() }
                } else {
                    val snapshot = snapshotPlaylistCards()
                    val playlists = if (snapshot.isNotEmpty()) {
                        if (!isPlaylistsFresh()) {
                            refreshFolderInBackground(session, browser, parentId, params) {
                                cachedPlaylistCards()?.size ?: 0
                            }
                        }
                        snapshot
                    } else {
                        val asked = com.lilybloom.music.data.innertube.Innertube.identity
                        cachedPlaylistCards() ?: if (asked != com.lilybloom.music.data.innertube.Innertube.identity && com.lilybloom.music.data.innertube.Innertube.identity != null) cachedPlaylistCards() else null
                    }
                    if (playlists == null && com.lilybloom.music.data.innertube.Innertube.identity == null) {
                        listOf(createLoginPromptItem()).also { promptSignIn() }
                    } else if (playlists == null) {
                        listOf(loadFailedItem(parentId))
                    } else if (playlists.any { !it.isLikedMusic() }) {
                        playlists.filterNot { it.isLikedMusic() }.map({ shelfToGridPlaylistItem(it) })
                    } else {
                        listOf(createInfoItem("msg:empty_playlists", getString(R.string.auto_empty_playlists_title)))
                    }
                }
            }
            MEDIA_LOCAL_MUSIC_ID -> {
                val local = LocalMediaRepository.getLocalMusic(this@createMediaLibraryCallback)
                local.forEach { songCache[it.videoId] = it }
                if (local.isNotEmpty()) {
                    autoBrowseItems(local, QueueSource(getString(R.string.local_music), PlaybackSourceType.BROWSE, parentId), cookie = null, withShuffle = true)
                } else if (!LocalMediaRepository.hasStoragePermission(this@createMediaLibraryCallback)) {
                    listOf(
                        createInfoItem(
                            "msg:local_permission",
                            getString(R.string.auto_local_permission_title),
                            getString(R.string.auto_local_permission_subtitle),
                        ),
                    )
                } else {
                    listOf(
                        createInfoItem(
                            "msg:empty_local",
                            getString(R.string.no_local_audio_found),
                        ),
                    )
                }
            }
            else -> {
                when {
                    parseMoodMediaId(parentId) != null -> {
                        val (browseId, moodParams) = parseMoodMediaId(parentId)!!
                        val shelves = withTimeoutOrNull(4000L) { YtMusicRepository.moodGenreShelves(browseId, moodParams).getOrNull() }
                        val rows = shelves?.flatMap { shelf ->
                            shelf.items.filter { it.browseId != null }.map { shelfToGridPlaylistItem(it.copy(subtitle = "")).inGroup(shelf.title) }
                        }
                        when {
                            rows == null -> listOf(loadFailedItem(parentId))
                            rows.isEmpty() -> listOf(createInfoItem("msg:empty|$parentId", getString(R.string.nothing_to_explore)))
                            else -> rows
                        }
                    }
                    parentId.startsWith("playlist:") || parentId.startsWith("browse:") -> {
                        val id = parentId.substringAfter(':')
                        val browseId = if (parentId.startsWith("playlist:")) "VL$id" else id
                        val cookie = com.lilybloom.music.data.innertube.Innertube.identity
                        val (songPage, artistName) = browsePage(id, browseId)
                        val rows = songPage?.let {
                            it.songs.forEach { song -> songCache[song.videoId] = song }
                            val source = QueueSource(
                                artistName ?: it.header?.title ?: getString(R.string.playlists),
                                PlaybackSourceType.BROWSE,
                                browseId,
                            )
                            autoBrowseItems(it.songs, source, it.continuation, cookie, withShuffle = true).let { rows ->
                                if (artistName == null) rows else rows.map { row ->
                                    val index = parseAutoBrowseRowId(row.mediaId)?.index
                                    index?.let { i -> row.onArtistPage(it.songs[i], artistName) } ?: row
                                }
                            }
                        }
                        when {
                            rows == null -> listOf(loadFailedItem(parentId))
                            rows.isEmpty() -> listOf(
                                createInfoItem(
                                    "msg:empty|$parentId",
                                    getString(if (parentId.startsWith("playlist:")) R.string.spotify_empty_tracks else R.string.no_results),
                                ),
                            )
                            else -> rows
                        }
                    }
                    else -> {
                        val cachedSong = songCache[parentId]
                        if (cachedSong != null) {
                            listOf(cachedSong.toMediaItem())
                        } else {
                            listOf(unavailableItem(parentId))
                        }
                    }
                }
            }
        }
        val returnParams = LibraryParams.Builder().setExtras(
            buildContentStyleBundle(
                if (isGridFolder) CONTENT_STYLE_GRID_ITEM_HINT_VALUE else CONTENT_STYLE_LIST_ITEM_HINT_VALUE,
                playableStyleFor(parentId),
            ),
        ).build()
        LibraryResult.ofItemList(ImmutableList.copyOf(withInlineCovers(paginate(items, page, pageSize)).map { forCar(it) }), returnParams)
    }

    override fun onGetItem(
        session: MediaLibrarySession,
        browser: MediaSession.ControllerInfo,
        mediaId: String,
    ): ListenableFuture<LibraryResult<MediaItem>> = scope.future(Dispatchers.IO) {
        if (mediaId.startsWith(AUTO_SHUFFLE_PREFIX)) {
            return@future LibraryResult.ofItem(shuffleRow(mediaId), null)
        }
        if (mediaId.startsWith("auto-browse:")) {
            val selection = runCatching { autoBrowseSelection(mediaId) }.getOrNull()
            if (selection != null) {
                val (context, index) = selection
                return@future LibraryResult.ofItem(
                    forCar(context.page.songs[index].toMediaItem().buildUpon().setMediaId(mediaId).build()), null,
                )
            }
        }
        val item = when (mediaId) {
            MEDIA_ROOT_ID -> MediaItem.Builder()
                .setMediaId(MEDIA_ROOT_ID)
                .setMediaMetadata(
                    MediaMetadata.Builder()
                        .setTitle(getString(R.string.app_name))
                        .setIsBrowsable(true)
                        .setIsPlayable(false)
                        .setMediaType(MediaMetadata.MEDIA_TYPE_FOLDER_MIXED)
                        .build(),
                ).build()
            MEDIA_RECENTS_ID -> createFolderItem(MEDIA_RECENTS_ID, getString(R.string.shelf_recents), mediaType = MediaMetadata.MEDIA_TYPE_FOLDER_PLAYLISTS)
            MEDIA_QUICK_PICKS_ID -> createFolderItem(MEDIA_QUICK_PICKS_ID, getString(R.string.shelf_quick_picks), mediaType = MediaMetadata.MEDIA_TYPE_FOLDER_PLAYLISTS)
            MEDIA_PLAYLISTS_ID -> createFolderItem(MEDIA_PLAYLISTS_ID, getString(R.string.playlists), mediaType = MediaMetadata.MEDIA_TYPE_FOLDER_PLAYLISTS, isGrid = true)
            MEDIA_EXPLORE_ID -> createFolderItem(MEDIA_EXPLORE_ID, getString(R.string.explore), mediaType = MediaMetadata.MEDIA_TYPE_FOLDER_MIXED)
            MEDIA_MORE_ID -> createFolderItem(MEDIA_MORE_ID, getString(R.string.library), mediaType = MediaMetadata.MEDIA_TYPE_FOLDER_MIXED)
            MEDIA_LIKED_ID -> createFolderItem(MEDIA_LIKED_ID, getString(R.string.auto_liked), mediaType = MediaMetadata.MEDIA_TYPE_FOLDER_PLAYLISTS)
            MEDIA_DOWNLOADS_ID -> createFolderItem(MEDIA_DOWNLOADS_ID, getString(R.string.downloads))
            MEDIA_LOCAL_MUSIC_ID -> createFolderItem(MEDIA_LOCAL_MUSIC_ID, getString(R.string.local_music))
            "msg:login_required" -> createLoginPromptItem()
            MEDIA_RESUME_ID -> resumeItem() ?: unavailableItem(mediaId)
            MEDIA_PARTY_ID -> partyFolderItem() ?: unavailableItem(mediaId)
            MEDIA_PARTY_LISTENERS_ID -> partyInviteTile() ?: unavailableItem(mediaId)
            else -> {
                if (mediaId.startsWith("msg:")) {
                    createInfoItem(
                        mediaId,
                        getString(R.string.auto_unavailable_title),
                        getString(R.string.auto_unavailable_subtitle),
                    )
                } else {
                    val cached = songCache[mediaId]
                    if (cached != null) {
                        cached.toMediaItem()
                    } else if (mediaId.startsWith("playlist:") || mediaId.startsWith("browse:")) {
                        val browseId = mediaId.substringAfter(':')
                        searchRanked.values.asSequence().flatten().mapNotNull { (it as? SearchResult.Browse)?.item }.firstOrNull { it.browseId == browseId }
                            ?.let({ browseItemToGridItem(it) })
                            ?: snapshotPlaylistCards().map({ shelfToGridPlaylistItem(it) }).firstOrNull { it.mediaId == mediaId }
                            ?: createGridPlaylistItem(
                            mediaId = mediaId,
                            title = getString(if (mediaId.contains("MPREb_")) R.string.song_info_album else R.string.playlists),
                            mediaType = if (mediaId.contains("MPREb_")) MediaMetadata.MEDIA_TYPE_FOLDER_ALBUMS else MediaMetadata.MEDIA_TYPE_FOLDER_PLAYLISTS,
                        )
                    } else if (parseMoodMediaId(mediaId) != null) {
                        val title = cachedExplore?.second?.flatMap { it.items }
                            ?.firstOrNull { moodMediaId(it.browseId, it.params) == mediaId }?.title
                        createFolderItem(mediaId, title ?: getString(R.string.explore), mediaType = MediaMetadata.MEDIA_TYPE_FOLDER_PLAYLISTS, isGrid = true)
                    } else {
                        unavailableItem(mediaId)
                    }
                }
            }
        }
        LibraryResult.ofItem(forCar(item), null)
    }

    override fun onPlaybackResumption(
        mediaSession: MediaSession,
        controller: MediaSession.ControllerInfo,
        isForPlayback: Boolean,
    ): ListenableFuture<MediaSession.MediaItemsWithStartPosition> = scope.future(Dispatchers.IO) {
        val fromQueue = withContext(Dispatchers.Main) {
            val activePlayer = player
            if (activePlayer == null || activePlayer.mediaItemCount == 0) return@withContext null
            val count = activePlayer.mediaItemCount
            val currentIndex = activePlayer.currentMediaItemIndex.coerceIn(0, count - 1)
            val window = LastPlayed.window(count, currentIndex)
            MediaSession.MediaItemsWithStartPosition(
                ImmutableList.copyOf(window.map { activePlayer.getMediaItemAt(it) }),
                currentIndex - window.first,
                activePlayer.currentPosition.coerceAtLeast(0L),
            )
        }
        if (fromQueue != null) return@future fromQueue

        val downloaded = Downloads.getDownloadedSongs(this@createMediaLibraryCallback)
        if (downloaded.isNotEmpty()) {
            val items = downloaded.take(BoundedQueuePlanner.MAX_PHYSICAL_CONTEXT).map { it.toMediaItem() }
            return@future MediaSession.MediaItemsWithStartPosition(
                ImmutableList.copyOf(items),
                0,
                0L,
            )
        }

        // 3. Fallback to device local music
        val localSongs = LocalMediaRepository.getLocalMusic(this@createMediaLibraryCallback)
        if (localSongs.isNotEmpty()) {
            val items = localSongs.take(BoundedQueuePlanner.MAX_PHYSICAL_CONTEXT).map { it.toMediaItem() }
            return@future MediaSession.MediaItemsWithStartPosition(
                ImmutableList.copyOf(items),
                0,
                0L,
            )
        }

        val fallbackSongs = if (!isForPlayback) emptyList() else try {
            withTimeoutOrNull(2500L) {
                cachedHomeFeed()?.shelves?.flatMap { shelf ->
                    shelf.items.mapNotNull { it.toSongOrNull()?.toMediaItem() }
                }?.distinctBy { it.mediaId }
            } ?: emptyList()
        } catch (_: Exception) {
            emptyList()
        }

        if (fallbackSongs.isNotEmpty()) {
            return@future MediaSession.MediaItemsWithStartPosition(
                ImmutableList.copyOf(fallbackSongs),
                0,
                0L,
            )
        }

        MediaSession.MediaItemsWithStartPosition(
            ImmutableList.of(),
            0,
            0L,
        )
    }

    override fun onSearch(
        session: MediaLibrarySession,
        browser: MediaSession.ControllerInfo,
        query: String,
        params: LibraryParams?,
    ): ListenableFuture<LibraryResult<Void>> = scope.future(Dispatchers.IO) {
        val ranked = searchAll(query)
        storeSearchResults(query, ranked)
        val count = ranked.size.coerceAtLeast(1)
        withContext(Dispatchers.Main) { session.notifySearchResultChanged(browser, query, count, params) }
        LibraryResult.ofVoid(params)
    }

    override fun onGetSearchResult(
        session: MediaLibrarySession,
        browser: MediaSession.ControllerInfo,
        query: String,
        page: Int,
        pageSize: Int,
        params: LibraryParams?,
    ): ListenableFuture<LibraryResult<ImmutableList<MediaItem>>> = scope.future(Dispatchers.IO) {
        val justEmpty = SystemClock.elapsedRealtime() - (searchEmptyAt[query] ?: Long.MIN_VALUE / 2) < FAILURE_MEMO_MS
        val ranked = searchRanked[query]
            ?: if (justEmpty) emptyList() else searchAll(query).also { storeSearchResults(query, it) }
        val items = searchItems(query, ranked)
        LibraryResult.ofItemList(ImmutableList.copyOf(withInlineCovers(paginate(items, page, pageSize)).map { forCar(it) }), params)
    }

    override fun onSetMediaItems(
        mediaSession: MediaSession,
        controller: MediaSession.ControllerInfo,
        mediaItems: List<MediaItem>,
        startIndex: Int,
        startPositionMs: Long,
    ): ListenableFuture<MediaSession.MediaItemsWithStartPosition> = scope.future(Dispatchers.IO) {
        try {
            setMediaItemsFor(mediaSession, controller, mediaItems, startIndex, startPositionMs)
        } catch (e: kotlin.coroutines.cancellation.CancellationException) {
            throw e
        } catch (e: PlayedInPlaceException) {
            throw e
        } catch (e: Exception) {
            if (e is PartyLockedException) {
                reportPartyLocked()
                throw e
            }
            reportCarError(
                getString(
                    when (e) {
                        is ExpiredBrowseContextException -> R.string.auto_unavailable_subtitle
                        is NothingToPlayException -> R.string.no_results
                        else -> R.string.auto_unavailable_title
                    },
                ),
            )
            throw e
        }
    }

    private suspend fun setMediaItemsFor(
        mediaSession: MediaSession,
        controller: MediaSession.ControllerInfo,
        mediaItems: List<MediaItem>,
        startIndex: Int,
        startPositionMs: Long,
    ): MediaSession.MediaItemsWithStartPosition {
        val selected = (if (startIndex in mediaItems.indices) mediaItems[startIndex] else null)
            ?: mediaItems.singleOrNull()
            ?: mediaItems.firstOrNull { it.mediaId.startsWith("auto-browse:") || it.mediaId.startsWith(AUTO_SHUFFLE_PREFIX) }
        if (selected?.mediaId == MEDIA_RESUME_ID ||
            (
                mediaItems.size == 1 && selected?.mediaId.isNullOrEmpty() &&
                    selected?.requestMetadata?.searchQuery.isNullOrBlank() &&
                    selected?.requestMetadata?.mediaUri == null && selected?.localConfiguration == null
                )
        ) {
            val restarted = withContext(Dispatchers.Main) {
                val active = mediaSession.player
                if (active.mediaItemCount == 0) return@withContext null
                if (active.playbackState == Player.STATE_ENDED && selected?.mediaId != MEDIA_RESUME_ID) {
                    restartEndedContext()?.let { return@withContext it }
                    active.seekToDefaultPosition(0)
                }
                androidx.media3.common.util.Util.handlePlayButtonAction(active)
                throw PlayedInPlaceException()
            }
            if (restarted != null) return restarted
            return onPlaybackResumption(mediaSession, controller, isForPlayback = true).await()
                .also { if (it.mediaItems.isEmpty()) throw NothingToPlayException() }
        }
        if (controller.packageName != packageName && ListenTogether.state.value.controlsLocked) {
            throw PartyLockedException()
        }
        val shuffleAll = selected?.mediaId?.startsWith(AUTO_SHUFFLE_PREFIX) == true
        if (selected?.mediaId?.startsWith("auto-browse:") == true || shuffleAll) {
            val (context, index) = try {
                if (shuffleAll) autoShuffleSelection(selected!!.mediaId) else autoBrowseSelection(selected!!.mediaId)
            } catch (expired: ExpiredBrowseContextException) {
                val fresh = refreshedRow(mediaSession, controller, selected!!.mediaId) ?: throw expired
                return setMediaItemsFor(mediaSession, controller, listOf(fresh), 0, startPositionMs)
            }
            require(!context.page.songs[index].isUnresolvedSpotify) { "Selected track is unavailable" }
            val bounded = withContext(Dispatchers.Main) {
                if (context.cookie != null && context.cookie != com.lilybloom.music.data.innertube.Innertube.identity) throw ExpiredBrowseContextException()
                if (shuffleAll) QueueShuffle.enableForNextQueue()
                if (CastController.state.value.casting || castPlayback.active) return@withContext null
                val token = BoundedContextRequests.put(
                    BoundedContextRequests.Request(
                        songs = context.page.songs,
                        startIndex = index,
                        source = context.source,
                        continuationToken = context.page.continuation,
                        shuffle = QueueShuffle.enabled.value,
                    ),
                )
                val request = checkNotNull(BoundedContextRequests.take(token))
                val result = prepareBoundedContext(request)
                if (result == null) {
                    BoundedContextRequests.discard(token)
                    error("Player unavailable or browse context contains no playable tracks")
                }
                MediaSession.MediaItemsWithStartPosition(
                    result.mediaItems, result.startIndex, startPositionMs.coerceAtLeast(0L),
                )
            }
            if (bounded != null) return bounded
            val songs = context.page.songs
            val castIndex = if (shuffleAll) 0 else (0 until index).count { !songs[it].isUnresolvedSpotify }
            val items = songs.filterNot { it.isUnresolvedSpotify }.map { it.toMediaItem() }
                .let { if (shuffleAll) it.shuffled() else it }
            withContext(Dispatchers.Main) { clearBoundedContext() }
            return MediaSession.MediaItemsWithStartPosition(
                ImmutableList.copyOf(items), castIndex, startPositionMs.coerceAtLeast(0L),
            )
        }
        val resolved = resolveMediaItems(mediaItems)
        if (resolved.isEmpty()) throw NothingToPlayException()
        if (controller.packageName != packageName) {
            withContext(Dispatchers.Main) { clearBoundedContext() }
        }
        val validIndex = startIndex.coerceIn(0, (resolved.size - 1).coerceAtLeast(0))
        return MediaSession.MediaItemsWithStartPosition(
            ImmutableList.copyOf(resolved),
            validIndex,
            startPositionMs.coerceAtLeast(0L),
        )
    }

    override fun onAddMediaItems(
        mediaSession: MediaSession,
        controller: MediaSession.ControllerInfo,
        mediaItems: List<MediaItem>,
    ): ListenableFuture<List<MediaItem>> = scope.future(Dispatchers.IO) {
        resolveMediaItems(mediaItems).also {
            if (it.isEmpty() && mediaItems.isNotEmpty()) {
                val first = mediaItems.first()
                reportCarError(
                    getString(
                        when {
                            !first.requestMetadata.searchQuery.isNullOrBlank() -> R.string.no_results
                            first.mediaId.startsWith("playlist:") || first.mediaId.startsWith("browse:") ->
                                R.string.auto_empty_playlists_subtitle
                            else -> R.string.auto_unavailable_subtitle
                        },
                    ),
                )
            }
        }
    }

    private fun autoBrowseSelection(mediaId: String): Pair<AutoBrowseContext, Int> {
        val row = requireNotNull(parseAutoBrowseRowId(mediaId)) { "Invalid browse id" }
        val context = synchronized(autoBrowseContexts) { autoBrowseContexts[row.token] }
        if (context == null) throw ExpiredBrowseContextException()
        if (context.cookie != null && context.cookie != com.lilybloom.music.data.innertube.Innertube.identity) throw ExpiredBrowseContextException()
        val index = row.index
        require(index in context.page.songs.indices) { "Invalid browse index" }
        return context to index
    }

    /** [mediaId]'s row again, from its list loaded afresh under the account signed in now. */
    private suspend fun refreshedRow(session: MediaSession, controller: MediaSession.ControllerInfo, mediaId: String): MediaItem? {
        val library = session as? MediaLibrarySession ?: return null
        val shuffle = parseAutoShuffleId(mediaId)
        val row = parseAutoBrowseRowId(mediaId)
        val rows = (shuffle?.second ?: row?.parentId)?.let { parent ->
            runCatching { onGetChildren(library, controller, parent, 0, Int.MAX_VALUE, null).await().value }.getOrNull()
        }.orEmpty()
        if (shuffle != null) return rows.firstOrNull { parseAutoShuffleId(it.mediaId) != null }
        val videoId = row?.videoId ?: return null
        return rows.firstOrNull { parseAutoBrowseRowId(it.mediaId)?.videoId == videoId }
            ?: songCache[videoId]?.toMediaItem()
    }

    /** A Shuffle row's list, and the random song it starts from. */
    private fun autoShuffleSelection(mediaId: String): Pair<AutoBrowseContext, Int> {
        val token = requireNotNull(parseAutoShuffleId(mediaId)) { "Invalid shuffle id" }.first
        val context = synchronized(autoBrowseContexts) { autoBrowseContexts[token] }
            ?: throw ExpiredBrowseContextException()
        if (context.cookie != null && context.cookie != com.lilybloom.music.data.innertube.Innertube.identity) throw ExpiredBrowseContextException()
        val index = shuffleStartIndex(context.page.songs) ?: throw NothingToPlayException()
        return context to index
    }

    private suspend fun resolveMediaItems(mediaItems: List<MediaItem>): List<MediaItem> {
        val resolved = mutableListOf<MediaItem>()
        for (item in mediaItems) {
            val id = item.mediaId
            val searchQuery = item.requestMetadata.searchQuery
            when {
                id.startsWith("auto-browse:") -> {
                    val selection = runCatching { autoBrowseSelection(id) }.getOrNull()
                    if (selection != null) {
                        val (context, index) = selection
                        resolved.add(context.page.songs[index].toMediaItem())
                    }
                }
                !searchQuery.isNullOrBlank() -> {
                    resolved.addAll(voiceSongs(searchQuery).map { it.toMediaItem() })
                }
                id.startsWith("playlist:") -> {
                    val playlistId = id.removePrefix("playlist:")
                    val songs = try {
                        withTimeoutOrNull(3000L) {
                            YtMusicRepository.browseSongs("VL$playlistId").getOrNull()?.songs
                                ?: YtMusicRepository.browseSongs(playlistId).getOrNull()?.songs
                        } ?: emptyList()
                    } catch (_: Exception) {
                        emptyList()
                    }
                    songs.forEach { songCache[it.videoId] = it }
                    resolved.addAll(songs.map { it.toMediaItem() })
                }
                id.startsWith("browse:") -> {
                    val browseId = id.removePrefix("browse:")
                    val songs = try {
                        withTimeoutOrNull(3000L) {
                            YtMusicRepository.browseSongs(browseId).getOrNull()?.songs
                        } ?: emptyList()
                    } catch (_: Exception) {
                        emptyList()
                    }
                    songs.forEach { songCache[it.videoId] = it }
                    resolved.addAll(songs.map { it.toMediaItem() })
                }
                id == MEDIA_RESUME_ID -> {
                    LastPlayed.load()?.let { resolved.add(it.songs[it.index].toMediaItem()) }
                }
                id == MEDIA_ROOT_ID || id == MEDIA_RECENTS_ID -> {
                    val songs = cachedRecentsSongs().orEmpty()
                    resolved.addAll(songs.map { it.toMediaItem() })
                }
                id == MEDIA_QUICK_PICKS_ID -> {
                    val songs = cachedQuickPicksSongs().orEmpty()
                    resolved.addAll(songs.map { it.toMediaItem() })
                }
                id == MEDIA_LIKED_ID -> {
                    val songs = cachedLikedSongs().orEmpty()
                    if (songs.isNotEmpty()) {
                        resolved.addAll(songs.map { it.toMediaItem() })
                    }
                }
                id == MEDIA_DOWNLOADS_ID -> {
                    val downloaded = Downloads.getDownloadedSongs(this@createMediaLibraryCallback)
                    downloaded.forEach { songCache[it.videoId] = it }
                    resolved.addAll(downloaded.map { it.toMediaItem() })
                }
                id == MEDIA_PLAYLISTS_ID -> {
                    val songs = try {
                        withTimeoutOrNull(2500L) {
                            val playlists = YtMusicRepository.userPlaylists().getOrNull() ?: emptyList()
                            val first = playlists.firstOrNull()
                            if (first != null) {
                                YtMusicRepository.browseSongs("VL${first.playlistId}").getOrNull()?.songs
                                    ?: YtMusicRepository.browseSongs(first.playlistId).getOrNull()?.songs
                            } else null
                        } ?: emptyList()
                    } catch (_: Exception) {
                        emptyList()
                    }
                    songs.forEach { songCache[it.videoId] = it }
                    resolved.addAll(songs.map { it.toMediaItem() })
                }
                id == MEDIA_LOCAL_MUSIC_ID -> {
                    val local = LocalMediaRepository.getLocalMusic(this@createMediaLibraryCallback)
                    local.forEach { songCache[it.videoId] = it }
                    resolved.addAll(local.map { it.toMediaItem() })
                }
                item.mediaMetadata.extras?.getString(EXTRA_QUEUE_ENTRY_ID) != null -> {
                    resolved.add(if (item.localConfiguration != null) item else item.toSong().toMediaItem())
                }
                songCache.containsKey(id) -> {
                    resolved.add(songCache[id]!!.toMediaItem())
                }
                item.localConfiguration != null -> {
                    resolved.add(item)
                }
                item.requestMetadata.mediaUri != null -> {
                    val uri = item.requestMetadata.mediaUri!!
                    val videoId = uri.getQueryParameter("v") ?: uri.lastPathSegment.orEmpty()
                    if (videoId.isNotEmpty() && !videoId.startsWith("http")) {
                        val cached = songCache[videoId]
                        if (cached != null) {
                            resolved.add(cached.toMediaItem())
                        } else {
                            resolved.add(Song(videoId = videoId, title = item.mediaMetadata.title?.toString() ?: videoId, artist = item.mediaMetadata.artist?.toString() ?: getString(R.string.unknown_artist), thumbnailUrl = null).toMediaItem())
                        }
                    } else {
                        resolved.add(item.buildUpon().setUri(uri).build())
                    }
                }
                else -> {
                    val cached = songCache[id]
                    if (cached != null) {
                        resolved.add(cached.toMediaItem())
                    } else {
                        val song = item.toSong()
                        resolved.add(song.toMediaItem())
                    }
                }
            }
        }
        return resolved
    }
}
