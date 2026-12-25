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


/** Session command used by both the player UI and the media notification. */

internal fun withoutUnreliablePlatformDecoders(selector: MediaCodecSelector) =
    MediaCodecSelector { mimeType, requiresSecureDecoder, requiresTunnelingDecoder ->
        if (mimeType == MimeTypes.AUDIO_ALAC && ffmpegDecodesAlac) {
            emptyList()
        } else {
            selector.getDecoderInfos(mimeType, requiresSecureDecoder, requiresTunnelingDecoder)
        }
    }

/** Asked once per process, and only when such a track is first looked at. */
internal val ffmpegDecodesAlac by lazy { FfmpegLibrary.supportsFormat(MimeTypes.AUDIO_ALAC) }

/** Every lyric setting the service's lyrics depend on, emitting once per real change. */
internal fun lyricsSettingChanges(
    synced: Flow<Boolean>,
    sources: Flow<Set<LyricsSource>>,
    order: Flow<List<LyricsSource>>,
    prioritizeSyllableSync: Flow<Boolean>,
): Flow<List<Any>> = combine(synced, sources, order, prioritizeSyllableSync) { s, src, o, p ->
    listOf(s, src, o, p)
}.distinctUntilChanged()

/** The session wrapper when present, because it routes pause to the active speaker. */
internal fun sleepPauseTarget(sessionPlayer: Player?, localPlayer: Player?): Player? = sessionPlayer ?: localPlayer

/** A valid index even when the player is empty. */
internal fun safeCurrentIndex(current: Int, count: Int): Int =
    if (count <= 0) 0 else current.coerceIn(0, count - 1)

/** Version swaps are local-only; a remote speaker would be left playing the old cut. */
internal fun shouldDeferVersionSwap(remoteSpeakerActive: Boolean): Boolean = remoteSpeakerActive

/** Delay before re-asking after a null lyrics result; null when attempts are spent. */
internal fun serviceLyricsRetryDelayMs(attempt: Int): Long? = when (attempt) {
    1 -> 15_000L
    2 -> 30_000L
    3 -> 60_000L
    else -> null
}

/** A checked-and-empty result may be asked again after this long. */
internal fun serviceLyricsRecheckDue(checkedAtMs: Long, nowMs: Long): Boolean =
    checkedAtMs > 0L && nowMs - checkedAtMs >= 300_000L

/** Releases old focus owners before starting the replacement player. */
internal fun retireThenStart(oldActive: ExoPlayer, oldSpare: ExoPlayer, newActive: ExoPlayer, playWhenReady: Boolean) {
    oldActive.release()
    oldSpare.release()
    newActive.playWhenReady = playWhenReady
}

/** Whether the user or the platform has granted [controller] media control. */
internal fun Context.holdsMediaControlGrant(controller: MediaSession.ControllerInfo): Boolean {
    if (controller.packageName in NotificationManagerCompat.getEnabledListenerPackages(this)) return true
    return listOf(
        "android.permission.MEDIA_CONTENT_CONTROL",
        "android.permission.STATUS_BAR_SERVICE",
    ).any { checkPermission(it, -1, controller.uid) == PackageManager.PERMISSION_GRANTED }
}

/** System/companion controllers that legitimately drive the media session. */
internal val TRUSTED_CONTROLLER_PACKAGES = setOf(
    "android",
    "com.android.systemui",
    "com.android.bluetooth",
    "com.google.android.gms",
    "com.google.android.googlequicksearchbox",
    "com.google.android.projection.gearhead",
    "com.google.android.wearable.app",
)

internal const val MOOD_PREFIX = "mood:"

/** [value] when it was cached for the account signed in now ([current]. */
internal fun <T> ofAccount(value: T?, cachedFor: String?, current: String?): T? = value.takeIf { cachedFor == current }

/** A car list row: [token] and [index] point into the in-memory list it was browsed from. */
internal data class AutoBrowseRowId(val token: String, val index: Int, val videoId: String?, val parentId: String?)

internal fun String.idPart() = java.net.URLEncoder.encode(this, "UTF-8")
internal fun String.fromIdPart() = takeIf { it.isNotEmpty() }?.let { java.net.URLDecoder.decode(it, "UTF-8") }

internal fun autoBrowseRowId(token: String, index: Int, videoId: String, parentId: String?): String =
    "auto-browse:$token:$index:${videoId.idPart()}:${parentId.orEmpty().idPart()}"

internal fun parseAutoBrowseRowId(id: String): AutoBrowseRowId? {
    val parts = id.split(':')
    if (parts.size !in setOf(3, 5) || parts[0] != "auto-browse") return null
    val index = parts[2].toIntOrNull() ?: return null
    return AutoBrowseRowId(parts[1], index, parts.getOrNull(3)?.fromIdPart(), parts.getOrNull(4)?.fromIdPart())
}

/** A Shuffle row: the list it shuffles, and that list's browse id to load it again by. */
internal fun autoShuffleId(token: String, parentId: String?): String =
    "auto-shuffle:$token:${parentId.orEmpty().idPart()}"

internal fun parseAutoShuffleId(id: String): Pair<String, String?>? {
    val parts = id.split(':')
    if (parts.size !in 2..3 || parts[0] != "auto-shuffle") return null
    return parts[1] to parts.getOrNull(2)?.fromIdPart()
}

/** A mood or genre category's car id; its params token is base64, which never holds '|'. */
internal fun moodMediaId(browseId: String, params: String?): String = "$MOOD_PREFIX$browseId|${params.orEmpty()}"

/** [moodMediaId]'s browse id and params (null when it had none); null for any other id. */
internal fun parseMoodMediaId(id: String): Pair<String, String?>? {
    if (!id.startsWith(MOOD_PREFIX)) return null
    val browseId = id.removePrefix(MOOD_PREFIX).substringBefore('|', missingDelimiterValue = "")
    if (browseId.isEmpty()) return null
    return browseId to id.substringAfter('|').ifEmpty { null }
}

/** Where a shuffled list starts: any row that plays, at random; null when none does. */
internal fun shuffleStartIndex(songs: List<Song>, random: kotlin.random.Random = kotlin.random.Random): Int? =
    songs.indices.filter { !songs[it].isUnresolvedSpotify }.randomOrNull(random)

/** Whether an offline song answers a spoken or typed [query]. */
internal fun offlineQueryMatches(query: String, title: String, artist: String): Boolean {
    val words = query.foldForMatch().split(MATCH_SEPARATORS).filter { it.isNotEmpty() }
    val needles = words.filter { it.length > 2 }.ifEmpty { words }
    if (needles.isEmpty()) return false
    val haystack = "$title $artist".foldForMatch()
    val haystackWords = haystack.split(MATCH_SEPARATORS)
    return needles.all { needle ->
        if (needle.writtenWithoutSpaces()) needle in haystack else haystackWords.any { it.startsWith(needle) }
    }
}

/** How well an offline song answers [query], for ordering matches. */
internal fun offlineMatchScore(query: String, title: String, artist: String): Int {
    val words = query.foldForMatch().split(MATCH_SEPARATORS).filter { it.isNotEmpty() }
    val haystackWords = "$title $artist".foldForMatch().split(MATCH_SEPARATORS)
    val wordHits = words.count { word -> haystackWords.any { it.startsWith(word) } }
    val titleWords = title.foldForMatch().split(MATCH_SEPARATORS).filter { it.isNotEmpty() }.joinToString(" ")
    val asked = words.joinToString(" ")
    val titleIsAsked = titleWords.isNotEmpty() && (asked == titleWords || asked.startsWith("$titleWords "))
    return wordHits + if (titleIsAsked) 1 else 0
}

internal val MATCH_SEPARATORS = Regex("[\\s\\p{P}]+")
internal val COMBINING_MARKS = Regex("\\p{Mn}+")
internal val UNSPACED_SCRIPTS = setOf(
    Character.UnicodeScript.HAN, Character.UnicodeScript.HIRAGANA, Character.UnicodeScript.KATAKANA,
    Character.UnicodeScript.THAI, Character.UnicodeScript.LAO, Character.UnicodeScript.KHMER,
    Character.UnicodeScript.MYANMAR,
)

/** Lowercase with accents dropped, so "beyonce" finds "Beyoncé". */
internal fun String.foldForMatch(): String =
    java.text.Normalizer.normalize(lowercase(Locale.ROOT), java.text.Normalizer.Form.NFD)
        .replace(COMBINING_MARKS, "")

internal fun String.writtenWithoutSpaces(): Boolean = any { Character.UnicodeScript.of(it.code) in UNSPACED_SCRIPTS }

/** Only this app, its system media surfaces, the automotive/assistant controllers. */
internal fun isControllerAllowed(
    packageName: String,
    ownPackage: String,
    trusted: Boolean,
    automotive: Boolean,
    autoCompanion: Boolean,
    mediaControlGranted: Boolean = false,
): Boolean = packageName == ownPackage ||
    trusted ||
    mediaControlGranted ||
    automotive ||
    autoCompanion ||
    packageName in TRUSTED_CONTROLLER_PACKAGES

