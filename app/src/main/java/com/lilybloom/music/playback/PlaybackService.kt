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

/** Background playback via Media3. */
@UnstableApi
class PlaybackService : MediaLibraryService() {

    internal var mediaSession: MediaLibrarySession? = null

    /** Stable identity exposed to every MediaController; delegates change on handoff. */
    internal var sessionFacade: StableSessionPlayer? = null

    internal val searchRanked = ConcurrentHashMap<String, List<SearchResult>>()

    internal val searchEmptyAt = ConcurrentHashMap<String, Long>()

    internal val songCache = ConcurrentHashMap<String, Song>()

    /** [YtMusicRepository.home] cached briefly for Android Auto's browse tree. */
    /** [YtMusicRepository.recents] cached for Android Auto's browse tree. */
    internal var cachedRecents: Pair<Long, List<Song>>? = null

    internal var cachedRecentsCookie: String? = null

    internal val recentsMutex = Mutex()

    internal val RECENTS_CACHE_TTL_MS = 30_000L

    /** [YtMusicRepository.quickPicks] cached for Android Auto's browse tree. */
    internal var cachedQuickPicks: Pair<Long, List<Song>>? = null

    internal var cachedQuickPicksCookie: String? = null

    internal val quickPicksMutex = Mutex()

    internal val QUICK_PICKS_CACHE_TTL_MS = 60_000L

    @Volatile internal var quickPicksFailedAt = Long.MIN_VALUE / 2

    /** [YtMusicRepository.browseSongs] for Liked Music cached for Android Auto's browse tree. */
    internal var cachedLiked: Pair<Long, List<Song>>? = null

    internal var cachedLikedCookie: String? = null

    internal var cachedLikedPage: YtMusicRepository.SongPage? = null

    internal val autoBrowseContexts = LinkedHashMap<String, AutoBrowseContext>()

    /** Explore's categories, per account; YouTube changes them rarely. */
    @Volatile internal var cachedExplore: Pair<String?, List<com.lilybloom.music.data.model.MoodGenreSection>>? = null

    internal val likedMutex = Mutex()

    internal val LIKED_CACHE_TTL_MS = 60_000L

    internal var cachedHome: Pair<Long, com.lilybloom.music.data.model.HomeFeed>? = null

    internal var cachedHomeCookie: String? = null

    internal val homeMutex = Mutex()

    internal val HOME_CACHE_TTL_MS = 60_000L

    internal val HOME_NETWORK_TIMEOUT_MS = 2_500L

    internal var cachedPlaylistCards: Pair<Long, List<ShelfItem>>? = null

    internal var cachedPlaylistCookie: String? = null

    internal val playlistsMutex = Mutex()

    internal val PLAYLISTS_CACHE_TTL_MS = 60_000L

    internal val audioManager by lazy { getSystemService(AudioManager::class.java) }

    internal val bluetoothTracker by lazy { BluetoothAudioTracker(this) }

    internal var currentAudioInputFormat: Format? = null

    internal val outputDeviceCallback = object : AudioDeviceCallback() {
        override fun onAudioDevicesAdded(addedDevices: Array<AudioDeviceInfo>) {
            queueUndoRouteRevision++
            invalidateQueueUndo()
            AudioRouting.forget()
            resumeAfterBluetoothAudioConnects(addedDevices)
            requestOutputReconfiguration()
        }
        override fun onAudioDevicesRemoved(removedDevices: Array<AudioDeviceInfo>) {
            queueUndoRouteRevision++
            invalidateQueueUndo()
            if (removedDevices.any { it.id == AudioRouting.selectedId.value }) {
                AudioRouting.forget()
            }
            removedDevices.forEach { connectedBluetoothSinks.remove(it.id) }
            requestOutputReconfiguration()
        }
    }

    /** The player the session is on. */
    internal var player: ExoPlayer? = null

    /** Whether the listener intentionally paused playback. */
    internal var manuallyPaused: Boolean = false

    /** Bluetooth sinks already known to be connected. */
    internal val connectedBluetoothSinks = HashSet<Int>()

    /** The idle player. */
    internal var spare: ExoPlayer? = null

    internal var crossfade: CrossfadeController? = null

    /** What the players currently in hand were built for. */
    internal var configuredFloatOutput = false

    internal var outputReconfigureJob: Job? = null

    /** One audio-processor set per player, because both carry per-sink state. */
    internal val spatialAudioProcessorA = SpatialAudioProcessor()

    internal val spatialAudioProcessorB = SpatialAudioProcessor()

    internal val equalizerProcessorA = EqualizerProcessor()

    internal val equalizerProcessorB = EqualizerProcessor()

    internal val transitionFilterA = TransitionFilterProcessor()

    internal val transitionFilterB = TransitionFilterProcessor()

    /** Loudness normalization, one per player like the other stages. */
    internal val loudnessA = LoudnessProcessor().apply { gainFor = { loudnessGainFor(it) } }

    internal val loudnessB = LoudnessProcessor().apply { gainFor = { loudnessGainFor(it) } }

    internal val karaokeA = KaraokeProcessor()

    internal val karaokeB = KaraokeProcessor()

    internal val karaokeMasks by lazy { KaraokeMasks(this) }

    internal var karaokeTrack: TrackMasks? = null

    internal var karaokeSilentTicks = 0

    internal var loudnessRetryJob: Job? = null

    /** The platform audio session currently advertised to system audio tools. */
    internal var advertisedAudioEffectSessionId: Int = C.AUDIO_SESSION_ID_UNSET

    /** Whether the format currently arriving at the active player's decoder is Dolby Atmos. */
    internal var activeTrackIsDolbyAtmos = false

    internal var activeFilter: TransitionFilterProcessor = transitionFilterA

    internal var spareFilter: TransitionFilterProcessor = transitionFilterB

    /** The song Karaoke was switched on for. */
    internal var karaokeSongId: String? = null

    /** Automix's DSP analyzer — see [com.lilybloom.music.playback.smart.TrackAnalyzer]. */
    internal val trackAnalyzer = com.lilybloom.music.playback.smart.TrackAnalyzer(this, AudioCache)

    /** Buzzes when playback pauses, resumes or moves to another track. */
    internal val playbackHaptics by lazy { hapticsFor(this) }

    /** Shared with the crossfade's tail player, so both read the same disk cache. */
    internal var mediaSourceFactory: DefaultMediaSourceFactory? = null

    /** Last sampled position of the playing track, in seconds. */
    internal var lastPositionSeconds = 0L

    /** When the current track was chosen, for the time-to-first-audio log. */
    internal var trackSelectedAt: Long? = null

    /** The last track that actually made a sound. */
    internal var audibleMediaId: String? = null

    /** How many tracks in a row have been skipped for a plain playback error. */
    internal var consecutiveErrorSkips = 0

    internal var scrobbleManager: ScrobbleManager? = null

    internal var listenBrainzSong: Song? = null

    internal var listenBrainzStartMs: Long = 0L

    internal var listenBrainzDurationMs: Long? = null

    /** The percentage-threshold scrobble timer for the current track. */
    internal var resonanceThresholdJob: Job? = null

    internal var resonanceCountedStartMs: Long = 0L

    /** The gateway connection publishing what's playing to Discord. */
    internal var discordRpc: DiscordRPC? = null

    /** The in-flight presence push. */
    internal var discordUpdateJob: Job? = null

    /** Whether a presence has been published and not yet taken down. */
    internal var discordPresenceUp = false

    internal val scope = CoroutineScope(Dispatchers.Main + SupervisorJob())

    /** Canonical context owner for the active local bounded album/playlist. */
    internal val boundedContextRegistry = ContextRegistry { snapshot ->
        scope.launch {
            val window = boundedContextWindow ?: return@launch
            if (snapshot.contextToken != boundedContextToken) return@launch
            window.extendTo(snapshot.songs.size)
            boundedContextRequest?.let { BoundedContextRequests.publish(it, snapshot) }
            player?.let({ saveBoundedContextSnapshot(it) })
            scheduleBoundedContextTopUp()
        }
    }

    internal var boundedContextWindow: QueueWindow? = null

    internal var boundedContextToken: String? = null

    internal var boundedContextSource: QueueSource? = null

    internal var boundedContextRequest: BoundedContextRequests.Request? = null

    internal var boundedCanonicalJob: Job? = null

    internal var boundedContinuationJob: Job? = null

    internal var boundedTopUpJob: Job? = null

    /** Coalesced bounded edits waiting for CrossfadeController settlement. */
    internal var boundedEditState = BoundedQueueEditState()

    internal val localBitrateCache = ConcurrentHashMap<String, Int>()

    /** [measuredStreamKbps]'s answers, keyed by rendition URI, and the ones still being read. */
    internal val measuredBitrateCache = ConcurrentHashMap<String, Int>()

    internal val measuringBitrate: MutableSet<String> = ConcurrentHashMap.newKeySet()

    /** The stream resolver the player's own data source runs. */
    internal var streamResolver: ResolvingDataSource.Resolver? = null

    /** What plays on a Cast receiver, when the music is on one. */
    internal val castPlayback = CastPlayback(
        scope = scope,
        localPlayer = { player },
        resolve = { resolveForCast(it) },
        say = { message -> Toast.makeText(applicationContext, message, Toast.LENGTH_SHORT).show() },
    )

    /** The LilyBloom Music watch app as the speaker. */
    internal val watchSpeaker by lazy {
        WearBridge.createSpeaker(this, scope, localPlayer = { player }, onChanged = { publishWidgetState() })
    }

    /** Every remote speaker, as the one the session player reports. */
    internal val speakers by lazy { Speakers(listOf(castPlayback, watchSpeaker)) }

    /** Binds playback to a Listen Together party, when there is one. */
    internal var partySync: PartySync? = null

    /** Commands exposed as the secondary buttons on the media notification. */
    internal val boundedContextCommand = SessionCommand(ACTION_START_BOUNDED_CONTEXT, Bundle.EMPTY)

    internal val clearBoundedContextCommand = SessionCommand(ACTION_CLEAR_BOUNDED_CONTEXT, Bundle.EMPTY)

    internal val favoriteCommand = SessionCommand(ACTION_TOGGLE_FAVORITE, Bundle.EMPTY)

    internal val autoplayCommand = SessionCommand(ACTION_TOGGLE_AUTOPLAY, Bundle.EMPTY)

    internal val shuffleCommand = SessionCommand(ACTION_TOGGLE_SHUFFLE, Bundle.EMPTY)

    internal val startStationCommand = SessionCommand(ACTION_START_STATION, Bundle.EMPTY)

    internal val partyStartCommand = SessionCommand(ACTION_PARTY_START, Bundle.EMPTY)

    internal val partyLeaveCommand = SessionCommand(ACTION_PARTY_LEAVE, Bundle.EMPTY)

    internal val revertToOriginalCommand = SessionCommand(ACTION_REVERT_TO_ORIGINAL, Bundle.EMPTY)

    internal val swapToVersionCommand = SessionCommand(ACTION_SWAP_TO_VERSION, Bundle.EMPTY)

    internal val beginRadioQueueCommand = SessionCommand(ACTION_BEGIN_RADIO_QUEUE, Bundle.EMPTY)

    internal val commitRadioQueueCommand = SessionCommand(ACTION_COMMIT_RADIO_QUEUE, Bundle.EMPTY)

    internal val upgradeQualityCommand = SessionCommand(ACTION_UPGRADE_QUALITY, Bundle.EMPTY)

    internal val swapVersionCommand = SessionCommand(ACTION_SWAP_VERSION, Bundle.EMPTY)

    internal val queueDragCommand = SessionCommand(ACTION_QUEUE_DRAG, Bundle.EMPTY)

    internal val queueMoveToUserCommand = SessionCommand(ACTION_QUEUE_MOVE_TO_USER, Bundle.EMPTY)

    internal val queueReplayHistoryCommand = SessionCommand(ACTION_QUEUE_REPLAY_HISTORY, Bundle.EMPTY)

    internal val queueMoveMutex = Mutex()

    internal val queueRemoveUndoCommand = SessionCommand(ACTION_QUEUE_REMOVE_WITH_UNDO, Bundle.EMPTY)

    internal val queueRemoveEntriesUndoCommand = SessionCommand(ACTION_QUEUE_REMOVE_ENTRIES_WITH_UNDO, Bundle.EMPTY)

    internal val queueClearUndoCommand = SessionCommand(ACTION_QUEUE_CLEAR_WITH_UNDO, Bundle.EMPTY)

    internal val queueUndoCommand = SessionCommand(ACTION_QUEUE_UNDO, Bundle.EMPTY)

    internal var queueUndoEdit: QueueUndoEdit? = null

    internal var queueUndoExpiryJob: Job? = null

    internal var queueUndoRestoreBatch: QueueUndoRestoreBatch? = null

    internal var queueUndoRouteRevision = 0L

    internal var queueUndoInvalidationRevision = 0L

    internal var queueUndoMutationSettled: CompletableDeferred<Unit>? = null

    internal var favoriteActionJob: Job? = null

    internal var stationActionJob: Job? = null

    internal var autoplayLoadJob: Job? = null

    /** Rate limit for listener-requested retries; automatic upgrades do not touch it. */
    internal val manualUpgradeThrottle = ManualUpgradeThrottle(MANUAL_UPGRADE_COOLDOWN_MS)

    /** The upcoming ids read-ahead was last asked to warm. */
    internal var preferredPrefetchRequest: List<String>? = null

    /** Neighbour covers being warmed; cancelled when the queue moves on. */
    internal var artworkPrefetchJob: Job? = null

    internal var artworkPrefetchKey: String? = null

    /** Neighbour lyrics being warmed into the shared repository cache. */
    internal var lyricsPrefetchJob: Job? = null

    internal var autoplaySeed: String? = null

    /** Index in the live queue represented by entry zero of the persisted window. */
    internal var persistedQueueStart = 0

    /** What AutoPlay had queued when repeat-all was switched on. */
    internal var repeatAllStash: List<MediaItem> = emptyList()

    /** The track that was playing when [repeatAllStash] was taken. */
    internal var repeatAllStashSeed: String? = null

    /** The last repeat mode seen, so [onRepeatModeChanged] can tell which direction the change. */
    internal var lastRepeatMode = Player.REPEAT_MODE_OFF

    /** Every song AutoPlay has offered or played this service instance. */
    internal val sessionSongHistory = mutableListOf<Song>()

    internal var serviceLyricsJob: Job? = null

    internal var serviceLyrics: List<LyricLine>? = null

    /** The song [serviceLyrics] belong to: the previous track's lines never time against the. */
    internal var serviceLyricsFor: String? = null

    /** Cut the held lines were fetched for, when ownership crossed a version pair. */
    internal var serviceLyricsPairFrom: String? = null

    /** Track [serviceLyricsJob] is fetching for, so a swap mid-flight keeps it. */
    internal var serviceLyricsJobFor: String? = null

    /** Settings the held or checked lines were fetched under. */
    internal var serviceLyricsKey: String? = null

    /** Null-result retries: a network miss is not "checked forever". */
    internal var serviceLyricsRetryJob: Job? = null

    internal var serviceLyricsAttempts = 0

    internal var serviceLyricsAttemptFor: String? = null

    internal var serviceLyricsCheckedAtMs = 0L

    internal var lastPublishedSubtitle: String? = null

    /** The lyric line the home-screen widgets and ambient display show. */
    internal var widgetLyricLine: String = ""

    internal var widgetLyricFor: String? = null

    internal var lyricsTickerJob: Job? = null

    /** Everything the service books against the player it is currently on. */
    internal val playbackListener: Player.Listener = createPlaybackListener()

    /** Registered alongside [playbackListener], and moved with it. */
    internal val formatListener: AnalyticsListener = createAnalyticsListener()

    override fun onCreate() {
        super.onCreate()
        createService()
    }

    /** The active deck's wrapper, behind the session's stable facade. */
    internal val activeSessionPlayer: SessionPlayer?
        get() = sessionFacade?.current as? SessionPlayer

    internal var autoMixArtworkJob: Job? = null

    internal var autoMixArtworkGeneration: Long? = null

    /** Whether this phone is in a car: projecting to Android Auto. */
    @Volatile internal var inCar = false

    internal val carConnectionReceiver = object : android.content.BroadcastReceiver() {
        override fun onReceive(context: Context, intent: Intent) = refreshCarConnection()
    }

    /** The track ambient was last auto-opened for in this lock. */
    @Volatile internal var ambientFiredFor: String? = null

    internal val ambientScreenReceiver = object : android.content.BroadcastReceiver() {
        override fun onReceive(context: Context, intent: Intent) {
            when (intent.action) {
                Intent.ACTION_USER_PRESENT -> {
                    ambientFiredFor = null
                    AmbientFullScreen.cancel(context)
                }
                Intent.ACTION_SCREEN_OFF -> {
                    ambientFiredFor = null
                    postAmbient(context, screenOff = true)
                }
                Intent.ACTION_SCREEN_ON -> {
                    if (AmbientFullScreen.isLocked(context)) {
                        if (!AmbientFullScreen.isShowing) ambientFiredFor = null
                        postAmbient(context, screenOff = false)
                    }
                }
            }
        }
    }

    /** What [refreshCustomLayouts] last published. */
    internal var publishedButtons: List<CommandButton>? = null

    internal var publishedButtonsSession: MediaSession? = null

    internal var publishedButtonsController: MediaSession.ControllerInfo? = null

    internal var versionSwapJob: Job? = null

    internal var versionSwapGeneration = 0

    /** Fetches the other cut's opening and measures its offset against the playing one. */
    /** One measurement per pair, shared by every caller that asks for it. */
    internal val versionAlignmentMeasurements = ConcurrentHashMap<Pair<String, String>, Deferred<Long?>>()

    /** One party top-up at a time; see [topUpPartyAutoplay]. */
    internal val partyAutoplayLock = Mutex()

    /** AutoPlay tracks ahead of the current one as of the last queue edit. */
    internal var autoplayAheadSeen = 0

    /** The background hunt for a better copy of whatever is playing. */
    internal var upgradeJob: Job? = null

    /** Which track [upgradeJob] is hunting for — see [lookForBetterCopy]. */
    internal var upgradeFor: String? = null

    /** How many times each track has been picked up off the floor. */
    internal val recoveries = mutableMapOf<String, Int>()

    /** The track [recoverFrom] is about to seek-and-prepare. */
    internal var retryingMediaId: String? = null

    /** The track whose item this service is about to replace under it. */
    internal var swappingMediaId: String? = null

    /** When the audio was last cut for a quality swap. */
    internal var swapCutAt: Long? = null

    /** The track [ExoPlayer.getAudioFormat] is currently describing. `audioFormat` is a. */
    internal var audioFormatFor: String? = null

    /** User-selected duration tolerance, exposed in seconds and applied here in milliseconds. */
    internal val upgradeLengthSlackMs: Long
        get() = AppSettings.upgradeLengthSlackSeconds.value * 1_000L

    internal var foreignCachePurgeJob: Job? = null

    /** Audio-version lookups running for "Replace music videos with tracks", by video id. */
    internal val musicOnlyLookups = HashMap<String, Job>()

    /** The playback URI [checkSubstituteLength] last measured. */
    internal var lengthCheckedUri: String? = null

    /** When the listener last seeked, so [driveDirectWindow] can tell a scrub from playback. */
    internal var lastSeekAt = 0L

    /** Runs [body] against both players, in whichever roles they currently hold. */
    internal inline fun eachPlayer(body: (ExoPlayer) -> Unit) {
        player?.let(body)
        spare?.let(body)
    }

    // Version-pair gain when one cut has no loudness reading.
    internal val versionPairGainMb = ConcurrentHashMap<String, Int>()

    override fun onGetSession(controllerInfo: MediaSession.ControllerInfo): MediaLibrarySession? =
        mediaSession

    /** Called by Android when the user swipes this app's task away from the recent apps screen. */
    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        super.onStartCommand(intent, flags, startId)
        return START_STICKY
    }

    override fun onTaskRemoved(rootIntent: Intent?) {
        super.onTaskRemoved(rootIntent)
        if (AppSettings.stopOnTaskRemoved.value) {
            crossfade?.cancelAutoMixVisual()
            if (castPlayback.active) CastController.disconnect(resumeHere = false)
            eachPlayer { it.stop() }
            stopSelf()
        }
    }

    override fun onDestroy() {
        destroyService()
        super.onDestroy()
    }

    internal val browsePages = ShortLivedCache<String, Pair<YtMusicRepository.SongPage, String?>>(
        ttlMs = 60_000L,
        maxEntries = 8,
        now = SystemClock::elapsedRealtime,
    )

    internal var partyStartJob: Job? = null

    internal var partyLeaveArmedUntil = 0L

    @Volatile internal var lastSignInPromptAt = Long.MIN_VALUE / 2

    internal var lastPartyLockedReportAt = Long.MIN_VALUE / 2
}
