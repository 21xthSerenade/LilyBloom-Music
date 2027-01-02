package com.lilybloom.music.wear

import android.content.Context
import android.graphics.Bitmap
import android.media.AudioManager
import android.util.Log
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.toArgb
import androidx.media3.common.Player
import coil3.SingletonImageLoader
import coil3.request.ImageRequest
import coil3.request.SuccessResult
import coil3.request.allowHardware
import coil3.toBitmap
import com.google.android.gms.tasks.Tasks
import com.google.android.gms.wearable.Asset
import com.google.android.gms.wearable.CapabilityClient
import com.google.android.gms.wearable.DataMap
import com.google.android.gms.wearable.Node
import kotlinx.coroutines.flow.update
import com.google.android.gms.wearable.PutDataMapRequest
import com.google.android.gms.wearable.Wearable
import com.lilybloom.music.data.model.NOTIFICATION_ART_PX
import com.lilybloom.music.data.model.ROW_ART_PX
import com.lilybloom.music.data.model.artworkAt
import com.lilybloom.music.data.settings.AppSettings
import com.lilybloom.music.ui.player.artworkMeshColors
import com.lilybloom.music.widget.MediaWidgetSnapshot
import androidx.media3.datasource.DataSource
import com.google.android.gms.wearable.ChannelClient
import com.lilybloom.music.playback.AudioRouting
import androidx.media3.exoplayer.ExoPlayer
import com.lilybloom.music.playback.cast.RemoteSpeaker
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.util.concurrent.Executors
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import java.io.ByteArrayOutputStream
import java.util.concurrent.TimeUnit
import com.lilybloom.music.data.listentogether.ListenTogether
import com.lilybloom.music.data.lyrics.EmbeddedLyrics
import com.lilybloom.music.data.lyrics.LyricLine
import com.lilybloom.music.data.lyrics.LyricsRepository
import com.lilybloom.music.data.lyrics.lyricActiveLineIndex
import com.lilybloom.music.data.lyrics.lyricWordPositionMs
import com.lilybloom.music.wear.WearProtocol as P


/** Tells the watch app what is playing. */
object WearBridge {

    internal const val TAG = "LilyBloomWear"

    /** Coalesces the bursts the player reports in — play is two or three callbacks in a row. */
    private const val COALESCE_MS = 120L

    /** Rows of Up Next sent with a thumbnail. */
    private const val QUEUE_ART_ROWS = 12

    /** Rows of Up Next sent at all. */
    private const val QUEUE_AHEAD = 40

    /** How often the sung line is re-read while a watch is reachable. */
    private const val LYRIC_TICK_MS = 1_000L

    /** One line, short: the party item stays a few hundred bytes. */
    private const val LYRIC_MAX_CHARS = 120

    private class Playing(
        val snapshot: MediaWidgetSnapshot,
        val album: String?,
        val playing: Boolean,
        val advancing: Boolean,
        val positionMs: Long,
        val positionAt: Long,
        val durationMs: Long,
        val speed: Float,
        val repeatMode: Int,
    )

    private class Art(val url: String, val asset: Asset, val colors: ArrayList<Int>)

    /** One row of Up Next, read off the session by [WearCommandService]. */
    internal class QueueRow(val index: Int, val title: String, val artist: String, val artworkUrl: String?)

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val lock = Any()

    @Volatile private var last: Playing? = null
    @Volatile private var art: Art? = null

    /** Null until asked. */
    @Volatile private var watchReachable: Boolean? = null
    @Volatile private var listening = false
    private var flushJob: Job? = null

    /** Called by the playback service with the snapshot it just gave the widgets. */
    internal fun publish(context: Context, snapshot: MediaWidgetSnapshot, player: Player, playing: Boolean?) {
        last = Playing(
            snapshot = snapshot,
            album = player.currentMediaItem?.mediaMetadata?.albumTitle?.toString(),
            playing = playing ?: player.playWhenReady,
            advancing = playing != false && player.isPlaying,
            positionMs = player.currentPosition.coerceAtLeast(0L),
            positionAt = System.currentTimeMillis(),
            durationMs = player.duration.coerceAtLeast(0L),
            speed = player.playbackParameters.speed,
            repeatMode = player.repeatMode,
        )
        schedule(context.applicationContext)
    }

    /** The playhead moved by itself (a seek) or the repeat mode changed; the track did not. */
    internal fun republish(context: Context, player: Player) {
        val previous = last ?: return
        publish(context, previous.snapshot, player, null)
    }

    // ---- Called from WearCommandService ----

    /** A message from a watch is proof one is reachable. */
    internal fun onWatchSeen(context: Context) {
        watchReachable = true
        ensureListening(context.applicationContext)
        ensurePartyWatching(context.applicationContext)
    }

    /** Answers a watch app that just opened. */
    internal fun sync(context: Context) {
        val app = context.applicationContext
        if (last == null) {
            val saved = MediaWidgetSnapshot.load(app)
            if (saved.hasTrack) {
                last = Playing(
                    snapshot = saved,
                    album = null,
                    playing = false,
                    advancing = false,
                    positionMs = 0L,
                    positionAt = System.currentTimeMillis(),
                    durationMs = 0L,
                    speed = 1f,
                    repeatMode = AppSettings.repeatMode.value,
                )
            }
        }
        ensurePartyWatching(app)
        scope.launch { flush(app); publishParty(app, force = true) }
    }

    /** The phone's own media volume, a few steps at a time, as the crown turns. */
    internal fun adjustVolume(context: Context, steps: Int) {
        val app = context.applicationContext
        val audio = app.getSystemService(AudioManager::class.java) ?: return
        val max = audio.getStreamMaxVolume(AudioManager.STREAM_MUSIC)
        val target = (audio.getStreamVolume(AudioManager.STREAM_MUSIC) + steps).coerceIn(0, max)
        runCatching { audio.setStreamVolume(AudioManager.STREAM_MUSIC, target, 0) }
        schedule(app)
    }

    internal fun publishQueue(context: Context, rows: List<QueueRow>, currentIndex: Int, currentMediaId: String?) {
        val app = context.applicationContext
        val request = PutDataMapRequest.create(P.PATH_QUEUE)
        val items = ArrayList<DataMap>(rows.size)
        rows.forEachIndexed { position, row ->
            items += DataMap().apply {
                putInt(P.KEY_INDEX, row.index)
                putString(P.KEY_TITLE, row.title)
                putString(P.KEY_ARTIST, row.artist)
                if (position < QUEUE_ART_ROWS) {
                    runBlocking { loadBitmap(app, row.artworkUrl, ROW_ART_PX, P.ROW_ART_PX) }
                        ?.let { putAsset(P.KEY_ART, Asset.createFromBytes(it.jpeg(80))) }
                }
            }
        }
        request.dataMap.apply {
            putDataMapArrayList(P.KEY_ITEMS, items)
            putInt(P.KEY_CURRENT_INDEX, currentIndex)
            putString(P.KEY_QUEUE_MEDIA_ID, currentMediaId.orEmpty())
            putLong(P.KEY_POSITION_AT, System.currentTimeMillis())
        }
        put(app, request)
    }

    internal val queueAhead get() = QUEUE_AHEAD

    // ---- Playing on the watch ----

    private val _watchSession = MutableStateFlow(false)

    /** True while the watch is playing the queue itself. */
    val watchSession: StateFlow<Boolean> = _watchSession.asStateFlow()

    @Volatile internal var streams: DataSource.Factory? = null

    /** The playback service's own source chain — resolver, cache, SMB, local files. */
    fun attachStreams(factory: DataSource.Factory?) {
        streams = factory
    }

    /** Every output the phone could play through, as its own player lists them. */
    // ---- The watch as the speaker ----

    private val _watchOutput = MutableStateFlow(WatchOutputState())

    /** The watch as a row in the phone's output sheet. */
    val watchOutput: StateFlow<WatchOutputState> = _watchOutput.asStateFlow()

    private fun onWatchNodes(nodes: Set<Node>) {
        val node = nodes.firstOrNull { it.isNearby } ?: nodes.firstOrNull()
        watchNode = node?.id ?: watchNode
        _watchOutput.update { it.copy(available = node != null, name = node?.displayName ?: it.name) }
    }

    /** Asks again which watch is in reach — the output sheet opening. */
    fun refreshWatchOutput(context: Context) {
        val app = context.applicationContext
        scope.launch {
            watchReachable = null
            isWatchReachable(app)
        }
    }

    /** Make the watch the speaker, from the phone. */
    fun selectWatchOutput() {
        speaker?.start()
    }

    /** Take the music back from the watch onto this phone, playing on if it was. */
    fun leaveWatchOutput() {
        speaker?.stop(resumeHere = true)
    }

    /** The output sheet's slider while the watch is the speaker. */
    fun setWatchVolume(fraction: Float) {
        speaker?.setVolume(fraction)
    }

    internal fun onSpeakerChanged(speaker: WatchSpeaker) {
        val volume = speaker.watchVolume?.let { (level, max) -> level.toFloat() / max } ?: 0f
        _watchOutput.update { it.copy(active = speaker.active, volume = volume) }
    }

    @Volatile internal var speaker: WatchSpeaker? = null
        private set

    /** Built by the playback service; [WatchSpeaker] is the receiver it reports while active. */
    fun createSpeaker(
        context: Context,
        scope: CoroutineScope,
        localPlayer: () -> ExoPlayer?,
        onChanged: () -> Unit,
    ): RemoteSpeaker = WatchSpeaker(context.applicationContext, localPlayer, onChanged).also { speaker = it }

    /** The service is going: the watch stops and the speaker with it. */
    fun releaseSpeaker() {
        speaker?.takeIf { it.active }?.stop(resumeHere = false)
        speaker = null
    }

    internal fun setWatchSession(active: Boolean) {
        _watchSession.value = active
    }

    @Volatile private var watchNode: String? = null

    /** A message to the watch app, with whether it got there. */
    internal fun sendToWatch(context: Context, path: String, payload: ByteArray, result: (Boolean) -> Unit) {
        val app = context.applicationContext
        scope.launch {
            repeat(2) {
                val node = watchNode ?: runCatching {
                    Tasks.await(
                        Wearable.getCapabilityClient(app).getCapability(P.CAPABILITY_WATCH, CapabilityClient.FILTER_REACHABLE),
                        5, TimeUnit.SECONDS,
                    ).nodes.let { nodes -> (nodes.firstOrNull { it.isNearby } ?: nodes.firstOrNull())?.id }
                }.getOrNull()?.also { watchNode = it }
                if (node != null) {
                    val sent = runCatching {
                        Tasks.await(Wearable.getMessageClient(app).sendMessage(node, path, payload), 10, TimeUnit.SECONDS)
                    }.isSuccess
                    if (sent) return@launch result(true)
                }
                watchNode = null
            }
            result(false)
        }
    }

    internal fun publishOutputs(context: Context) {
        val app = context.applicationContext
        val audio = app.getSystemService(AudioManager::class.java) ?: return
        val request = PutDataMapRequest.create(P.PATH_OUTPUTS)
        request.dataMap.apply {
            putDataMapArrayList(
                P.KEY_OUTPUTS,
                AudioRouting.outputs(audio).mapTo(ArrayList()) { d ->
                    DataMap().apply {
                        putInt(P.KEY_OUTPUT_ID, d.id)
                        putString(P.KEY_OUTPUT_NAME, d.name)
                        putString(P.KEY_OUTPUT_KIND, d.kind.name)
                        putBoolean(P.KEY_OUTPUT_ACTIVE, d.isActive && speaker?.active != true)
                    }
                },
            )
            putBoolean(P.KEY_WATCH_SPEAKER, speaker?.active == true)
            putLong(P.KEY_POSITION_AT, System.currentTimeMillis())
        }
        scope.launch { put(app, request) }
    }

    internal val streamPool = Executors.newCachedThreadPool()

    internal fun serveStream(context: Context, channel: ChannelClient.Channel, ensureService: () -> Unit) =
        serveStreamImpl(context, channel, ensureService)

    internal const val STREAM_BUFFER = 32 * 1024

    // ---- Party + lyrics ----

    @Volatile private var partyWatching = false
    @Volatile private var lyricForMediaId: String? = null
    @Volatile private var lyricLines: List<LyricLine>? = null
    @Volatile private var lyricPair: Pair<String, String> = "" to ""
    @Volatile private var lastPartyPayload: String? = null

    /** Follows the room and the sung line while a watch is around; both are tiny strings. */
    private fun ensurePartyWatching(app: Context) {
        synchronized(lock) {
            if (partyWatching) return
            partyWatching = true
        }
        scope.launch {
            ListenTogether.state.collect { publishParty(app) }
        }
        scope.launch {
            while (true) {
                delay(LYRIC_TICK_MS)
                if (watchReachable != true) continue
                refreshLyricPair(app)
            }
        }
    }

    private suspend fun refreshLyricPair(app: Context) {
        val now = last ?: return
        val mediaId = now.snapshot.mediaId ?: run {
            if (lyricPair != ("" to "")) { lyricPair = "" to ""; publishParty(app) }
            return
        }
        if (lyricForMediaId != mediaId) {
            lyricForMediaId = mediaId
            lyricLines = null
            lyricPair = "" to ""
            val snapshot = now.snapshot
            lyricLines = runCatching {
                val embedded = snapshot.localUri?.let { EmbeddedLyrics.forUri(app, it) }
                when {
                    embedded != null && EmbeddedLyrics.isSynced(embedded) -> embedded
                    !AppSettings.syncedLyrics.value -> embedded
                    snapshot.lyricsDurationMs <= 0L -> embedded
                    else -> LyricsRepository.lyrics(
                        videoId = mediaId,
                        title = snapshot.title,
                        artist = snapshot.artist,
                        durationMs = snapshot.lyricsDurationMs,
                        album = snapshot.albumName,
                        sources = AppSettings.lyricsSources.value,
                        order = AppSettings.lyricsSourceOrder.value,
                        prioritizeSyllableSync = AppSettings.prioritizeSyllableSync.value,
                    )?.lines ?: embedded
                }
            }.getOrNull()
            if (lyricForMediaId != mediaId) return
        }
        val lines = lyricLines
        val pair = if (lines.isNullOrEmpty() || lines.none { it.timeMs > 0L }) {
            // The snapshot's own line still serves when no synced document was found.
            now.snapshot.lyricLine.take(LYRIC_MAX_CHARS) to ""
        } else {
            val position = if (now.advancing) {
                now.positionMs +
                    ((System.currentTimeMillis() - now.positionAt).coerceAtLeast(0L) * now.speed).toLong()
            } else {
                now.positionMs
            }
            val at = lyricWordPositionMs(position, AppSettings.lyricsOffsetMs.value)
            val index = lyricActiveLineIndex(lines, at, { it.timeMs }, { it.text.isNotBlank() })
            if (index < 0) {
                "" to lines.firstOrNull { it.text.isNotBlank() }?.text.orEmpty()
            } else {
                lines[index].text to
                    lines.drop(index + 1).firstOrNull { it.text.isNotBlank() }?.text.orEmpty()
            }
        }.let { it.first.take(LYRIC_MAX_CHARS) to it.second.take(LYRIC_MAX_CHARS) }
        if (pair != lyricPair) {
            lyricPair = pair
            publishParty(app)
        }
    }

    private fun publishParty(app: Context, force: Boolean = false) {
        if (watchReachable != true && !force) return
        val party = ListenTogether.state.value
        val payload = listOf(
            party.code.orEmpty(), party.members.size, party.maxMembers,
            party.you?.isHost == true, party.you?.isCoHost == true,
            party.hostOnlyControl, party.playback.skipVotes,
            lyricPair.first, lyricPair.second,
        ).joinToString("|")
        if (!force && payload == lastPartyPayload) return
        lastPartyPayload = payload
        val request = PutDataMapRequest.create(P.PATH_PARTY)
        request.dataMap.apply {
            putString(P.KEY_PARTY_CODE, party.code.orEmpty())
            putInt(P.KEY_PARTY_MEMBERS, party.members.size)
            putInt(P.KEY_PARTY_MAX_MEMBERS, party.maxMembers)
            putBoolean(P.KEY_PARTY_IS_HOST, party.you?.isHost == true)
            putBoolean(P.KEY_PARTY_IS_COHOST, party.you?.isCoHost == true)
            putBoolean(P.KEY_PARTY_HOST_ONLY, party.hostOnlyControl)
            putInt(P.KEY_PARTY_SKIP_VOTES, party.playback.skipVotes)
            putString(P.KEY_LYRIC_LINE, lyricPair.first)
            putString(P.KEY_LYRIC_NEXT, lyricPair.second)
            putLong(P.KEY_POSITION_AT, System.currentTimeMillis())
        }
        put(app, request)
    }

    // ---- Internals ----

    private fun schedule(app: Context) {
        synchronized(lock) {
            flushJob?.cancel()
            flushJob = scope.launch {
                delay(COALESCE_MS)
                if (isWatchReachable(app)) flush(app)
            }
        }
    }

    private suspend fun flush(app: Context) {
        val now = last
        val request = PutDataMapRequest.create(P.PATH_NOW_PLAYING)
        val map = request.dataMap
        if (now == null || !now.snapshot.hasTrack) {
            map.putBoolean(P.KEY_HAS_TRACK, false)
        } else {
            val s = now.snapshot
            map.putBoolean(P.KEY_HAS_TRACK, true)
            map.putString(P.KEY_MEDIA_ID, s.mediaId.orEmpty())
            map.putString(P.KEY_TITLE, s.title)
            map.putString(P.KEY_ARTIST, s.artist)
            map.putString(P.KEY_ALBUM, now.album.orEmpty())
            map.putBoolean(P.KEY_PLAYING, now.playing)
            map.putBoolean(P.KEY_ADVANCING, now.advancing)
            map.putLong(P.KEY_POSITION_MS, now.positionMs)
            map.putLong(P.KEY_POSITION_AT, now.positionAt)
            map.putLong(P.KEY_DURATION_MS, now.durationMs)
            map.putFloat(P.KEY_SPEED, now.speed)
            map.putBoolean(P.KEY_HAS_PREVIOUS, s.hasPrevious)
            map.putBoolean(P.KEY_HAS_NEXT, s.hasNext)
            map.putBoolean(P.KEY_LIKED, s.isLiked)
            map.putBoolean(P.KEY_CAN_LIKE, s.canLike)
            map.putBoolean(P.KEY_SHUFFLE, s.shuffleEnabled)
            map.putInt(P.KEY_REPEAT, now.repeatMode)
            artworkFor(app, s.artworkUrl)?.let { cover ->
                map.putAsset(P.KEY_ART, cover.asset)
                map.putString(P.KEY_ART_ID, cover.url)
                map.putIntegerArrayList(P.KEY_COLORS, cover.colors)
            }
        }
        map.putBoolean(P.KEY_HAPTIC_FEEDBACK, AppSettings.hapticFeedbackEnabled.value)
        map.putBoolean(P.KEY_WATCH_SPEAKER, speaker?.active == true)
        val watchVolume = speaker?.watchVolume
        if (watchVolume != null) {
            map.putInt(P.KEY_VOLUME, watchVolume.first)
            map.putInt(P.KEY_VOLUME_MAX, watchVolume.second)
        } else {
            app.getSystemService(AudioManager::class.java)?.let { audio ->
                map.putInt(P.KEY_VOLUME, audio.getStreamVolume(AudioManager.STREAM_MUSIC))
                map.putInt(P.KEY_VOLUME_MAX, audio.getStreamMaxVolume(AudioManager.STREAM_MUSIC))
            }
        }
        put(app, request)
    }

    private fun put(app: Context, request: PutDataMapRequest) {
        val task = Wearable.getDataClient(app).putDataItem(request.asPutDataRequest().setUrgent())
        runCatching { Tasks.await(task, 10, TimeUnit.SECONDS) }
            .onFailure { Log.w(TAG, "put ${request.uri.path} failed: ${it.message}") }
    }

    private suspend fun artworkFor(app: Context, url: String?): Art? {
        if (url.isNullOrBlank()) return null
        art?.takeIf { it.url == url }?.let { return it }
        val bitmap = loadBitmap(app, url, NOTIFICATION_ART_PX, P.ART_PX) ?: return null
        val colors = artworkMeshColors(bitmap.asImageBitmap()).mapTo(ArrayList()) { it.toArgb() }
        return Art(url, Asset.createFromBytes(bitmap.jpeg(85)), colors).also { art = it }
    }

    /** Through the app's own size ladder ([ladderPx]). */
    private suspend fun loadBitmap(app: Context, url: String?, ladderPx: Int, px: Int): Bitmap? {
        if (url.isNullOrBlank()) return null
        val request = ImageRequest.Builder(app)
            .data(url.artworkAt(ladderPx) ?: url)
            .size(px)
            .allowHardware(false)
            .build()
        val result = runCatching { SingletonImageLoader.get(app).execute(request) }.getOrNull()
        val bitmap = (result as? SuccessResult)?.image?.toBitmap() ?: return null
        val side = minOf(bitmap.width, bitmap.height)
        val square = if (bitmap.width == bitmap.height) bitmap else Bitmap.createBitmap(
            bitmap, (bitmap.width - side) / 2, (bitmap.height - side) / 2, side, side,
        )
        return if (side > px) Bitmap.createScaledBitmap(square, px, px, true) else square
    }

    private fun Bitmap.jpeg(quality: Int): ByteArray =
        ByteArrayOutputStream().also { compress(Bitmap.CompressFormat.JPEG, quality, it) }.toByteArray()

    private fun isWatchReachable(app: Context): Boolean {
        watchReachable?.let { return it }
        val nodes = runCatching {
            Tasks.await(
                Wearable.getCapabilityClient(app)
                    .getCapability(P.CAPABILITY_WATCH, CapabilityClient.FILTER_REACHABLE),
                5, TimeUnit.SECONDS,
            ).nodes
        }.getOrDefault(emptySet())
        val reachable = nodes.isNotEmpty()
        watchReachable = reachable
        onWatchNodes(nodes)
        ensureListening(app)
        return reachable
    }

    private fun ensureListening(app: Context) {
        if (listening) return
        listening = true
        runCatching {
            Wearable.getCapabilityClient(app).addListener(
                { info ->
                    val reachable = info.nodes.isNotEmpty()
                    onWatchNodes(info.nodes)
                    val arrived = reachable && watchReachable != true
                    watchReachable = reachable
                    if (arrived) schedule(app)
                },
                P.CAPABILITY_WATCH,
            )
        }
    }
}
