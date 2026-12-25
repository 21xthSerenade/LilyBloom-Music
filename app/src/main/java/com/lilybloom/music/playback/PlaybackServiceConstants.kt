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

/** How often Karaoke's masks hear the playhead and its button its status. */
internal const val KARAOKE_TICK_MS = 250L

internal const val MEDIA_ROOT_ID = "root"
internal const val MEDIA_RECENTS_ID = "recents"
internal const val MEDIA_QUICK_PICKS_ID = "quick_picks"
internal const val MEDIA_PLAYLISTS_ID = "playlists"
internal const val MEDIA_MORE_ID = "more"
internal const val MEDIA_LIKED_ID = "liked"
internal const val MEDIA_RESUME_ID = "resume"
/** A song list's Shuffle row: this prefix and the list's browse-context token. */
internal const val AUTO_SHUFFLE_PREFIX = "auto-shuffle:"
/** Rows per page that carry their cover inline; a car's first screens, not a whole library. */
internal const val INLINE_COVERS = 20
/** Fills a grid tile at 160 and 240 dpi: Android Auto draws a 256px cover short of a 166px. */
internal const val INLINE_COVER_PX = 320
internal const val INLINE_COVER_TIMEOUT_MS = 1_500L
/** Library's Explore: YouTube's moods & genres. */
internal const val MEDIA_EXPLORE_ID = "explore"
/** androidx.car.app's car-connection contract: provider, column, "not connected". */
internal val CAR_CONNECTION_URI: Uri = Uri.parse("content://androidx.car.app.connection")
internal const val CAR_CONNECTION_STATE = "CarConnectionState"
internal const val CAR_CONNECTION_NONE = 0
internal const val CAR_CONNECTION_UPDATED = "androidx.car.app.connection.action.CAR_CONNECTION_UPDATED"
/** Android Auto's root hint: the pixel size it draws browse artwork at. */
internal const val MEDIA_ART_SIZE_HINT = "android.media.extras.MEDIA_ART_SIZE_HINT_PIXELS"
/** Android Auto's own version of that hint, which is what it actually sends. */
internal const val AUTO_BROWSER_ICON_SIZE = "com.google.android.gms.car.media.BrowserIconSize"
/** Android Auto's section header for consecutive browse rows. */
internal const val CONTENT_STYLE_GROUP_TITLE = "android.media.browse.CONTENT_STYLE_GROUP_TITLE_HINT"
internal const val MEDIA_PARTY_ID = "party"
internal const val MEDIA_PARTY_LISTENERS_ID = "party_listeners"
internal const val PARTY_LEAVE_CONFIRM_MS = 4_000L
internal const val PARTY_LOCKED_REPORT_INTERVAL_MS = 5_000L
internal const val SIGN_IN_PROMPT_INTERVAL_MS = 60_000L
/** How long a failed fetch is trusted before trying again. */
internal const val FAILURE_MEMO_MS = 15_000L
/** See [scheduleForeignCachePurge]: comfortably past the longest crossfade. */
internal const val FOREIGN_CACHE_PURGE_DELAY_MS = 30_000L
/** How many upcoming tracks [scheduleForeignCachePurge] leaves alone for read-ahead and. */
internal const val FOREIGN_CACHE_KEEP_AHEAD = 3
internal const val MEDIA_DOWNLOADS_ID = "downloads"
internal const val MEDIA_LOCAL_MUSIC_ID = "local_music"
internal const val MAX_AUTO_PAGE_SIZE = 50
internal const val MAX_AUTO_SEARCH_QUERY_CHARS = 200
internal const val MAX_AUTO_SEARCH_CACHE_ENTRIES = 20

// Android Auto Content Style Hints
internal const val EXTRA_CONTENT_STYLE_SUPPORTED = "android.media.browse.extra.CONTENT_STYLE_SUPPORTED"
internal const val EXTRA_CONTENT_STYLE_SUPPORTED_AX = "androidx.media.contentstyle.CONTENT_STYLE_SUPPORTED"
internal const val EXTRA_CONTENT_STYLE_BROWSABLE_HINT = "android.media.browse.extra.CONTENT_STYLE_BROWSABLE_HINT"
internal const val EXTRA_CONTENT_STYLE_PLAYABLE_HINT = "android.media.browse.extra.CONTENT_STYLE_PLAYABLE_HINT"
internal const val EXTRA_CONTENT_STYLE_BROWSABLE_HINT_AX = "androidx.media.contentstyle.CONTENT_STYLE_BROWSABLE_HINT"
internal const val EXTRA_CONTENT_STYLE_PLAYABLE_HINT_AX = "androidx.media.contentstyle.CONTENT_STYLE_PLAYABLE_HINT"
internal const val EXTRA_CONTENT_STYLE_BROWSABLE_HINT_LEGACY = "androidx.media.utils.CONTENT_STYLE_BROWSABLE_HINT"
internal const val EXTRA_CONTENT_STYLE_PLAYABLE_HINT_LEGACY = "androidx.media.utils.CONTENT_STYLE_PLAYABLE_HINT"
internal const val CONTENT_STYLE_LIST_ITEM_HINT_VALUE = 1
internal const val CONTENT_STYLE_GRID_ITEM_HINT_VALUE = 4
/** Shared by both players. */
internal val AUDIO_ATTRIBUTES: AudioAttributes = AudioAttributes.Builder()
    .setUsage(C.USAGE_MEDIA)
    .setContentType(C.AUDIO_CONTENT_TYPE_MUSIC)
    .build()

/** Length of a FLAC STREAMINFO block, which the format fixes at 34 bytes. */
internal const val STREAM_INFO_BYTES = 34

internal const val CHANNEL_ID = "lilybloom_playback_v3"
internal const val LEGACY_CHANNEL_ID = "lilybloom_playback"
internal const val LEGACY_CHANNEL_ID_V2 = "lilybloom_playback_v2"
internal const val SESSION_ID = "LilyBloomPlayback"

/** How often played-seconds are sampled off the player. */
internal const val PROGRESS_SAMPLE_MS = 5_000L

/** How often [driveDirectWindow] checks whether the next track's window has opened. */
internal const val DIRECT_WINDOW_STEP_MS = 500L

/** How long the playhead has to run on its own after a seek before the direct window may. */
internal const val SEEK_SETTLE_MS = 2_000L

/** Floor on the speed the window divides by, so a near-zero speed cannot stretch it to. */
internal const val MIN_WINDOW_SPEED = 0.25f

/** Bounds on a track's normalization gain, in millibels. */
internal const val MIN_LOUDNESS_GAIN_MB = -1500
internal const val MAX_LOUDNESS_GAIN_MB = 300

/** How long [scheduleLoudnessRetry] waits for a still-resolving figure. */
internal const val LOUDNESS_RETRY_MS = 6_000L

/** How long [scheduleResonanceThreshold] waits before looking again when the track's. */
internal const val RESONANCE_THRESHOLD_RETRY_MS = 10_000L

/** How long a Discord teardown may spend clearing the presence before the socket is closed. */
internal const val DISCORD_TEARDOWN_TIMEOUT_MS = 3_000L

/** Upper bound per range; [PlayerClient.rangeBytesFor] narrows it per client. */
internal const val STREAM_CHUNK_BYTES = 1L * 1024 * 1024

/** Shortest gap "skip silence" is allowed to touch. */
internal const val MIN_SILENCE_US = 1_000_000L

/** How long the loop mix waits for a song's synced lyrics before planning on the vocal. */
internal const val LOOP_MIX_LYRICS_TIMEOUT_MS = 10_000L

/** Past any song, so the byte ceiling is what stops loading. */
internal const val FAR_BUFFER_MS = 15 * 60 * 1000

/** ~6 minutes at 160kbps: a whole track, for all but the longest. */
internal const val FAR_BUFFER_BYTES = 8 * 1024 * 1024

/** A short nudge backwards, and no more: this shares the byte ceiling above with the. */
internal const val BACK_BUFFER_MS = 30 * 1000

/** Enough to cover the decoder's own latency, not seconds of dead air. */
internal const val START_PLAYBACK_MS = 500

/** More room after a stall than at the start — see the load control. */
internal const val RESUME_PLAYBACK_MS = 2_000

/** Outer cap on stream resolution. */
internal const val RESOLVE_TIMEOUT_MS = 120_000L

/** Cap on offering a YouTube track to a higher-ranked source. */
internal const val SUBSTITUTE_TIMEOUT_MS = 20_000L

/** How much of a track has to be left for a mid-track quality swap to be worth the break. */
internal const val UPGRADE_MIN_REMAINING_MS = 20_000L

/** Minimum interval between accepted listener-requested quality retries. */
internal const val MANUAL_UPGRADE_COOLDOWN_MS = 30_000L

/** How often to recheck [CrossfadeController.isTransitioning] while an upgrade waits on. */
internal const val UPGRADE_CROSSFADE_POLL_MS = 250L

/** Longest an upgrade waits on a crossfade before giving up and checking once more. */
internal const val UPGRADE_CROSSFADE_WAIT_TIMEOUT_MS = 20_000L

/** How long a transition has to have been over before an upgrade may cut into the track it. */
internal const val UPGRADE_AFTER_CROSSFADE_MS = 5_000L

/** How long a replacement gets to report a length before it is disbelieved. */
internal const val UPGRADE_PROVE_MS = 10_000L
internal const val UPGRADE_PROVE_STEP_MS = 200L

/** How long an upgrade gets to prove itself before the swap is dropped. */
internal const val UPGRADE_AUDITION_MS = 25_000L

/** How far past the listener an upgrade has to be buffered before it is allowed to take. */
internal const val UPGRADE_PREBUFFER_MS = 12_000L

/** How much of the upgraded file's opening is fetched before the audition starts. */
internal const val UPGRADE_HEADER_BYTES = 1L * 1024 * 1024

/** Loaded media bytes an audition needs before its buffered position is believed. */
internal const val MIN_PROVEN_LOAD_BYTES = UPGRADE_HEADER_BYTES

/** Opening fetched after an upgrade so the track stays analysable. */
internal const val ANALYSIS_HEAD_BYTES = 4L * 1024 * 1024

/** The audition's own buffer, in time and in bytes. */
internal const val AUDITION_BUFFER_MS = 40_000

internal const val AUDITION_BUFFER_BYTES = 24 * 1024 * 1024

/** The pause between releasing the audition player and swapping onto what it cached. */
internal const val AUDITION_RELEASE_MS = 250L

/** How long the second look waits for the playing track to report its own length before. */
internal const val DURATION_SETTLE_MS = 8_000L

/** How many times one track is picked up off the floor — see [recoverFrom]. */
internal const val MAX_RECOVERIES = 2

/** How many tracks in a row may be skipped for a plain playback error before the queue is. */
internal const val MAX_CONSECUTIVE_SKIPS = 4

/** How far into an exception's causes a resolver verdict is looked for. */
internal const val PERMANENT_CAUSE_DEPTH = 8

/** The pause before a retry. */
internal const val RECOVERY_DELAY_MS = 350L

/** Avoid hammering the radio endpoint while an empty AutoPlay queue heals. */
internal const val AUTOPLAY_EMPTY_REFRESH_DELAY_MS = 2_000L

/** One quick fresh request first; then the watchdog below. */
internal const val MAX_AUTOPLAY_EMPTY_REFRESHES = 1

/** With nothing after the playing song, AutoPlay asks again this often (seeding from. */
internal const val AUTOPLAY_WATCHDOG_MS = 15_000L

/** How long AutoPlay waits for the party to echo back the tracks it just sent. */
internal const val PARTY_QUEUE_ECHO_TIMEOUT_MS = 5_000L
