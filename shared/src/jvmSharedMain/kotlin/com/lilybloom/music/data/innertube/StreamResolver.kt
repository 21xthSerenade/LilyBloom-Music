package com.lilybloom.music.data.innertube

import com.lilybloom.music.data.MonotonicClock
import com.lilybloom.music.data.TrackLog
import com.lilybloom.music.data.Http
import com.lilybloom.music.data.NerdStats
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Deferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.async
import kotlinx.coroutines.delay
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import okhttp3.ConnectionPool
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import okhttp3.RequestBody.Companion.toRequestBody
import org.schabi.newpipe.extractor.MediaFormat
import org.schabi.newpipe.extractor.NewPipe
import org.schabi.newpipe.extractor.ServiceList
import org.schabi.newpipe.extractor.downloader.Downloader
import org.schabi.newpipe.extractor.downloader.Request
import org.schabi.newpipe.extractor.downloader.Response
import org.schabi.newpipe.extractor.exceptions.AccountTerminatedException
import org.schabi.newpipe.extractor.exceptions.AgeRestrictedContentException
import org.schabi.newpipe.extractor.exceptions.GeographicRestrictionException
import org.schabi.newpipe.extractor.exceptions.PaidContentException
import org.schabi.newpipe.extractor.exceptions.PrivateContentException
import org.schabi.newpipe.extractor.exceptions.ReCaptchaException
import org.schabi.newpipe.extractor.exceptions.SoundCloudGoPlusContentException
import org.schabi.newpipe.extractor.exceptions.UnsupportedContentInCountryException
import org.schabi.newpipe.extractor.exceptions.YoutubeMusicPremiumContentException
import org.schabi.newpipe.extractor.services.youtube.YoutubeJavaScriptPlayerManager
import org.schabi.newpipe.extractor.stream.AudioStream
import org.schabi.newpipe.extractor.stream.DeliveryMethod
import org.schabi.newpipe.extractor.stream.StreamType
import java.io.IOException
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.TimeUnit

/** Turns a videoId into a URL ExoPlayer can actually stream. InnerTubeX first. Its live-benchmarked
 * client catalog, cipher tiers and PoTokens decide which identity asks and unlock what it answers.
 * See [InnerTubeXResolver]. */
object StreamResolver {
    /** The bitrate ceiling in force — the phone's quality setting for the connection it is on. */
    @Volatile
    var maxKbps: () -> Int = { Int.MAX_VALUE }

    /**
     * Whether the listener says their account has YouTube Premium and wants
     * its higher Opus rung — see [InnerTubeXResolver.extract]'s `premium`.
     */
    @Volatile
    var premiumAudio: () -> Boolean = { false }

    /**
     * Drops the remembered stream URLs, so the next play of a track resolves
     * afresh — for a setting that changes which stream a resolve picks.
     */
    fun forgetResolved() {
        recent.clear()
    }

    private const val TAG = "LilyBloom Music"

    /** Past this, an extractor fetch is worth flagging rather than just noting. */
    private const val SLOW_FETCH_MS = 2000L

    /** See [OkHttpDownloader.execute] — the one request the extractor is not allowed to make. */
    private const val NEXT_ENDPOINT = "/youtubei/v1/next"

    /** Well-formed, empty, and over the library's fifty-character floor. */
    private const val EMPTY_NEXT_RESPONSE =
        """{"responseContext":{},"contents":{},"currentVideoEndpoint":{},"trackingParams":""}"""

    /** NewPipe needs a Downloader; reuse the app's single OkHttp client. */
    private class OkHttpDownloader : Downloader() {
        override fun execute(request: Request): Response {
            // The `next` endpoint answers "what plays after this" — related videos and the
            // autoplay queue. `fetchPage()` asks for it unconditionally while building a
            // StreamExtractor.
            if (NEXT_ENDPOINT in request.url()) {
                return Response(200, "OK", emptyMap(), EMPTY_NEXT_RESPONSE, request.url())
            }
            val builder = okhttp3.Request.Builder()
                .method(request.httpMethod(), request.dataToSend()?.toRequestBody())
                .url(request.url())

            var hasUserAgent = false
            request.headers().forEach { (name, values) ->
                if (name.equals("User-Agent", ignoreCase = true) && values.isNotEmpty()) {
                    hasUserAgent = true
                }
                when {
                    values.size > 1 -> {
                        builder.removeHeader(name)
                        values.forEach { builder.addHeader(name, it) }
                    }
                    values.size == 1 -> builder.header(name, values[0])
                }
            }
            if (!hasUserAgent) {
                // Chrome, not Firefox: NewPipe's own internal fetches — the player JS included —
                // go out under whatever this default is.
                builder.header(
                    "User-Agent",
                    "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 " +
                        "(KHTML, like Gecko) Chrome/141.0.0.0 Safari/537.36",
                )
            }

            // Every byte NewPipe fetches passes through here, and until this line none of it was
            // visible: an extraction that took thirty seconds reported thirty seconds, with
            // nothing to say whether that was one shaped watch page, a player POST.
            val requestStart = MonotonicClock.nowMs()
            val response = try {
                extractorClient.newCall(builder.build()).execute()
            } catch (e: Exception) {
                // The one that matters most, and the one a log written only on the way out never
                // sees: a request that times out or is torn down produces no line at all, so an
                // extraction killed by a single hung call looks like an extraction that was slow
                TrackLog.w(
                    TAG,
                    "extractor fetch FAILED after ${MonotonicClock.nowMs() - requestStart}ms " +
                        "${request.httpMethod()} ${request.url()}: ${e.javaClass.simpleName}: ${e.message}",
                )
                throw e
            }
            val took = MonotonicClock.nowMs() - requestStart
            if (took > SLOW_FETCH_MS) {
                TrackLog.w(TAG, "extractor fetch ${took}ms ${request.httpMethod()} ${request.url()}")
            } else {
                TrackLog.d(TAG, "extractor fetch ${took}ms ${request.httpMethod()} ${request.url()}")
            }
            if (response.code == 429) {
                response.close()
                throw ReCaptchaException("reCaptcha Challenge requested", request.url())
            }
            return Response(
                response.code,
                response.message,
                response.headers.toMultimap(),
                response.body?.string(),
                response.request.url.toString(),
            )
        }
    }

    private val init by lazy { NewPipe.init(OkHttpDownloader()) }

    /** The extractor's own leash on [Http.client]. Everything NewPipe fetches — the watch page
     * above all — goes out through here, and [Http.client] sets no `callTimeout` at all. */
    private val extractorClient by lazy {
        Http.client.newBuilder()
            // Short, because a connection this app is *not* using is a connection going stale.
            .connectionPool(ConnectionPool(4, 30, TimeUnit.SECONDS))
            // And for the ones that go stale while held: HTTP/2 pings make the client notice a
            // dead peer itself, in seconds, instead of waiting out a response that is never
            // coming.
            .pingInterval(PING_INTERVAL_SECONDS, TimeUnit.SECONDS)
            .callTimeout(EXTRACTOR_TIMEOUT_SECONDS, TimeUnit.SECONDS)
            .build()
    }

    private const val PING_INTERVAL_SECONDS = 5L

    /** Sized so that giving up and trying again is cheaper than waiting. */
    private const val EXTRACTOR_TIMEOUT_SECONDS = 5L

    /**
     * @return a directly streamable URL that has been proven to serve bytes,
     *   or throws with a reason worth showing.
     *
     * Results are held briefly — see [recent]. Resolving is the slow part of
     * starting a track, and ExoPlayer asks again for every re-open: each seek
     * outside the buffer, and each range the cache fills in.
     */
    suspend fun resolve(videoId: String): String {
        init

        recent[videoId]
            ?.takeIf { MonotonicClock.nowMs() - it.at < URL_TTL_MS }
            ?.let { return it.url }

        // A verdict, not a failure: asking again cannot change the answer, so
        // every caller after the first is told so without a request being sent.
        // See [rememberUnplayable] for why this is the fix for "stuck loading".
        unplayableReason(videoId)?.let { throw PermanentlyUnplayableException(it) }

        val stream = coalescedResolve(videoId)

        // The container carries no bitrate field, so this is the only place the
        // real figure is ever known.
        NerdStats.onStreamPicked(videoId, stream.kbps)
        stream.loudnessDb?.let { loudness[videoId] = it }
        remember(videoId, stream.url)
        return stream.url
    }

    /** Per-track loudness, read once and kept for as long as the process runs. */
    private val loudness = ConcurrentHashMap<String, Double>()

    /** YouTube's own normalization figure for [videoId], or null when it has never resolved or
     * never carried one. */
    fun loudnessDbFor(videoId: String): Double? = loudness[videoId]

    /** A track this app cannot play, for a reason that will read the same in ten seconds — an age
     * gate no session gets past, a takedown, a region block. */
    class PermanentlyUnplayableException(reason: String) : IOException(reason)

    /** Tracks that have already failed for a reason retrying cannot fix, and until when. This is
     * the single change that turns the observed failure — a track that sits in BUFFERING for
     * minutes on end, hammering youtubei — back into a failure that happens once. */
    private val unplayable = ConcurrentHashMap<String, Verdict>()

    private class Verdict(val reason: String, val at: Long)

    private fun unplayableReason(videoId: String): String? {
        val entry = unplayable[videoId] ?: return null
        if (MonotonicClock.nowMs() - entry.at < UNPLAYABLE_TTL_MS) return entry.reason
        unplayable.remove(videoId)
        return null
    }

    private fun rememberUnplayable(videoId: String, reason: String) {
        if (unplayable.size > MAX_REMEMBERED) unplayable.clear()
        unplayable[videoId] = Verdict(reason, MonotonicClock.nowMs())
    }

    /** Forget every verdict recorded above. Signing in is the one event that can turn an age-gated
     * track playable, and signing out the one that can turn it back — so both have to clear this. */
    fun onSessionChanged() {
        InnerTubeXResolver.onSessionChanged()
        unplayable.clear()
        UploadedTracks.clear()
    }

    private const val UNPLAYABLE_TTL_MS = 10 * 60 * 1000L

    /**
     * One walk per videoId at a time.
     *
     * [AudioCache]'s read-ahead resolves the queued track before it is
     * reached, to warm the cache; if the queue advances faster than that
     * walk finishes, playback calls [resolve] for the same track a second
     * time before the first walk has populated [recent]. Left alone, that is
     * two full client walks in flight for the same track at once, each
     * paying for the other's requests — round trips measured elsewhere in
     * this file at ~250ms stretched past 3s under exactly this contention.
     * A second caller for a videoId already being resolved waits on the
     * first walk instead of starting its own.
     *
     * Parented to [resolverScope] rather than the caller's own coroutine, so
     * that a caller giving up on its own timeout — see
     * [PlaybackService][com.lilybloom.music.playback.PlaybackService] —
     * cancels only its own wait, not the walk a second caller may still be
     * waiting on. Being parented elsewhere is also why the walk has to be told
     * whose it is — [TrackLog.about] — rather than inheriting it: this is the
     * single largest producer of lines in the log, and every one of them was
     * previously filed against whatever happened to be playing while the walk
     * ran, which for read-ahead is the track before this one.
     */    private suspend fun coalescedResolve(videoId: String): Stream {
        inFlight[videoId]?.let { return it.await() }
        // Started lazily so that losing the race below costs nothing: the walk
        // that gets discarded has not run a line, so cancelling it fires no
        // requests and leaves no half-finished deferred behind.
        val walk = resolverScope.async(TrackLog.about(videoId), start = CoroutineStart.LAZY) {
            resolveUncached(videoId)
        }
        val running = inFlight.putIfAbsent(videoId, walk)
        if (running != null) {
            walk.cancel()
            return running.await()
        }
        // Unregistered by the walk's own completion rather than by the awaiter, which is the
        // difference between coalescing and only appearing to.
        walk.invokeOnCompletion { inFlight.remove(videoId, walk) }
        walk.start()
        return walk.await()
    }

    private val inFlight = ConcurrentHashMap<String, Deferred<Stream>>()

    private val resolverScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    private suspend fun resolveUncached(videoId: String): Stream {
        val resolveStart = MonotonicClock.nowMs()
        val stream = try {
            timed("$videoId InnerTubeX") { innerTubeXStreamAllowingUploads(videoId) }
                ?.let { found ->
                    // A live broadcast's adaptive URL is one window of a stream
                    // that keeps growing: it plays the few seconds that exist
                    // and then ends. Live is played from its HLS playlist.
                    if (!isLiveUrl(found.url)) found
                    else timed("$videoId live HLS") { liveHlsStream(videoId) } ?: found
                }
                ?: run {
                    TrackLog.w(TAG, "InnerTubeX found no usable stream for $videoId; falling back to extraction")
                    timed("$videoId newPipeStream") { newPipeStream(videoId, ::pickForQuality) }
                }
        } catch (e: CancellationException) {
            throw e
        } catch (e: LinkageError) {
            // Every strategy above either runs third-party extraction code or drives YouTube's
            // player JavaScript, so any of them can turn out to have been compiled against an API
            // this OS version does not carry.
            TrackLog.w(
                TAG,
                "resolve hit a linkage failure for $videoId after " +
                    "${MonotonicClock.nowMs() - resolveStart}ms: ${e.javaClass.name}: ${e.message}",
                e,
            )
            throw IOException("Stream resolution cannot run on this device: $e", e)
        } catch (e: Exception) {
            // The one path out of here that said nothing at all. A resolve that throws is handed
            // to ExoPlayer as a load error, which retries it on a backoff of its own.
            TrackLog.w(
                TAG,
                "resolve failed for $videoId after ${MonotonicClock.nowMs() - resolveStart}ms: " +
                    "${e.javaClass.name}: ${e.message}",
                e,
            )
            // Recorded before it is rethrown, so the retries stacked above this
            // — ExoPlayer's, the service's, read-ahead's — are answered from
            // memory instead of each one asking InnerTubeX and extracting three
            // times against a refusal that is never going to soften.
            permanentReason(e)?.let { reason ->
                rememberUnplayable(videoId, reason)
                TrackLog.w(TAG, "$videoId is not playable: $reason; not asking again for 10 minutes")
                throw PermanentlyUnplayableException(reason)
            }
            throw e
        }
        TrackLog.d(TAG, "TIMING $videoId total resolve: ${MonotonicClock.nowMs() - resolveStart}ms")
        return stream
    }

    /** A probed stream from [InnerTubeXResolver], or null to fall through to extraction. A client
     * whose URL fails the probe is skipped and InnerTubeX asked again, up to [INNERTUBEX_ATTEMPTS]
     * times, since its catalog has further clients behind it. */
    private suspend fun innerTubeXStream(
        videoId: String,
        maxKbps: Int = maxKbps(),
        requireM4a: Boolean = false,
        uploaded: Boolean = false,
        escalateToUpload: Boolean = true,
        playRefusedUpload: Boolean = false,
    ): Stream? {
        val skip = mutableSetOf<String>()
        // One extra ask, spent only when a probe is refused at the
        // connection and arming the IPv4 fallback is what changed — see
        // [Http.noteConnectionRefused]. Bounded by construction: the flag
        // is spent once, and arming itself is once per window.
        var ipv4RetrySpent = false
        var attempt = 0
        while (attempt < INNERTUBEX_ATTEMPTS) {
            attempt++
            val found = try {
                InnerTubeXResolver.extract(videoId, maxKbps, skip, requireM4a, uploaded, premiumAudio())
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                TrackLog.w(TAG, "InnerTubeX failed for $videoId: ${e.javaClass.simpleName}: ${e.message}")
                return null
            } ?: return null
            val verdict = timed("$videoId InnerTubeX ${found.profileId} probe") { probe(found.url) }
            if (verdict == Probe.OK) {
                TrackLog.d(TAG, "resolved $videoId via InnerTubeX ${found.profileId} @ ${found.kbps}kbps")
                return Stream(found.url, found.kbps, found.mimeType, found.loudnessDb)
            }
            TrackLog.w(TAG, "InnerTubeX ${found.profileId} minted an unusable URL for $videoId: $verdict")

            if (verdict == Probe.CONNECTION_REFUSED && !ipv4RetrySpent && Http.noteConnectionRefused()) {
                // The connection was refused, not the client: benching this profile would punish
                // it for the network's broken IPv6 route. Arm IPv4 and ask again — a fresh mint,
                // since the URL has to be issued over the family it will be fetched over.
                ipv4RetrySpent = true
                attempt--
                TrackLog.w(TAG, "stream connection refused for $videoId; retrying resolve over IPv4")
                continue
            }

            if (playRefusedUpload && uploaded && verdict == Probe.REFUSED) {
                TrackLog.w(TAG, "playing $videoId's upload stream despite the probe: it is the only copy")
                return Stream(found.url, found.kbps, found.mimeType, found.loudnessDb)
            }
            skip += found.profileId

            if (escalateToUpload && attempt == 1 && !uploaded &&
                verdict == Probe.REFUSED && !Innertube.cookie.isNullOrBlank()
            ) {
                askAsUpload(videoId, maxKbps, requireM4a)?.let { return it }
            }
        }
        return null
    }

    /** One ask for [videoId] as the user's own upload; a hit is remembered in [UploadedTracks]. */
    private suspend fun askAsUpload(videoId: String, maxKbps: Int, requireM4a: Boolean): Stream? {
        TrackLog.d(TAG, "first stream for $videoId was refused; asking as an upload")
        val found = try {
            InnerTubeXResolver.extract(videoId, maxKbps, emptySet(), requireM4a, uploaded = true, premium = premiumAudio())
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            TrackLog.w(TAG, "asking for $videoId as an upload failed: ${e.javaClass.simpleName}: ${e.message}")
            return null
        }
        if (found == null) {
            TrackLog.w(TAG, "no stream for $videoId when asked as an upload")
            return null
        }
        val verdict = timed("$videoId InnerTubeX ${found.profileId} upload probe") { probe(found.url) }
        if (verdict != Probe.OK) {
            TrackLog.w(TAG, "InnerTubeX ${found.profileId} as an upload for $videoId: $verdict")
            return null
        }
        TrackLog.d(TAG, "resolved $videoId as an upload via InnerTubeX ${found.profileId} @ ${found.kbps}kbps")
        UploadedTracks.mark(videoId)
        return Stream(found.url, found.kbps, found.mimeType, found.loudnessDb)
    }

    /** [innerTubeXStream], asked as an upload from the start when the track is known to be one. */
    private suspend fun innerTubeXStreamAllowingUploads(
        videoId: String,
        maxKbps: Int = maxKbps(),
        requireM4a: Boolean = false,
    ): Stream? {
        val known = UploadedTracks.contains(videoId)
        if (known) {
            innerTubeXStream(videoId, maxKbps, requireM4a, uploaded = true, playRefusedUpload = true)
                ?.let { return it }
            TrackLog.w(TAG, "$videoId is marked as an upload but did not resolve as one; trying an ordinary ask")
            return innerTubeXStream(videoId, maxKbps, requireM4a, uploaded = false, escalateToUpload = false)
        }
        return innerTubeXStream(videoId, maxKbps, requireM4a)
    }

    /** The headers a media fetch for [url] must carry to match whoever minted it. */
    fun mediaHeadersFor(url: String): Map<String, String> =
        InnerTubeXResolver.headersFor(url) ?: PlayerClient.forStreamUrl(url).mediaHeaders()

    private const val INNERTUBEX_ATTEMPTS = 3

    /** Logs how long [block] took, whatever it returns — a timing probe, not a control flow change. */
    private suspend inline fun <T> timed(label: String, block: suspend () -> T): T {
        val start = MonotonicClock.nowMs()
        return block().also { TrackLog.d(TAG, "TIMING $label: ${MonotonicClock.nowMs() - start}ms") }
    }

    /** A resolved stream: the URL, and what the format behind it turned out to be. Playback only
     * ever needs the URL; a download needs the rest of it to name the file and declare its type. */
    class Stream(val url: String, val kbps: Int, val mimeType: String, val loudnessDb: Double? = null) {

        /** The container these bytes are actually in, which is not always what names them. Nothing
         * here transcodes or remuxes — what googlevideo sends is what lands on disk — so the
         * extension has to describe the bytes rather than the codec inside them. */
        val downloadExtension: String
            get() = when {
                "mp4" in mimeType || "m4a" in mimeType -> "m4a"
                else -> "webm"
            }

        /** What the media store should be told this file is. */
        val downloadMimeType: String
            get() = if (downloadExtension == "m4a") "audio/mp4" else "audio/webm"
    }

    /** As [resolve], but for a file being kept rather than a stream being heard: the best format
     * the *download* setting allows, and no connection has a say. */
    suspend fun resolveForDownload(
        videoId: String,
        maxKbps: Int,
        requireM4a: Boolean = false,
    ): Stream {
        val stream = downloadStream(videoId, maxKbps, requireM4a)
        val allowed = if (requireM4a) setOf("m4a") else setOf("m4a", "webm")
        check(stream.downloadExtension in allowed) {
            "Can't save ${stream.mimeType} — try again"
        }
        return stream
    }

    private suspend fun downloadStream(videoId: String, maxKbps: Int, requireM4a: Boolean): Stream =
        withContext(TrackLog.about(videoId)) {
            init

            // Whether any client offered AAC at all, as distinct from whether one could be turned
            // into a working URL.
            var offered = false

            // InnerTubeX hands back its best rung of the container asked for, and
            // has no ceiling of its own. Within the setting's ceiling it is the
            // answer; above it (best Opus over Standard's 128kbps) extraction
            // below can pick the lower rung, and this is kept as the fallback.
            val found = innerTubeXStreamAllowingUploads(videoId, maxKbps, requireM4a)
                ?.takeIf { if (requireM4a) it.downloadExtension == "m4a" else it.downloadExtension == "webm" }
            if (found != null) {
                offered = true
                if (found.kbps <= maxKbps) return@withContext found
                TrackLog.d(TAG, "InnerTubeX's ${found.kbps}kbps is over the ${maxKbps}kbps download ceiling for $videoId")
            }

            // The failsafe changes how the URL is found, not which container the
            // destination can accept.
            val format = if (requireM4a) "MP4" else "Opus"
            if (found == null) TrackLog.w(TAG, "InnerTubeX found no usable $format for $videoId; extracting")
            runCatching {
                newPipeStream(videoId) { candidates ->
                    // Capped the same way as the player-response selection, off
                    // the same setting, or the failsafe would quietly hand back
                    // a rendition the user said they didn't want to keep.
                    val matching = candidates.filter {
                        if (requireM4a) it.second.isM4a else it.second.isWebmOpus
                    }
                    underCeiling(matching, maxKbps)
                        ?.also { offered = true }
                }
            }.onSuccess { return@withContext it }
                .onFailure { TrackLog.w(TAG, "extraction found no $format for $videoId: ${it.message}") }

            // A rung above the ceiling beats no download at all; extraction does the same.
            found?.let { return@withContext it }
            if (offered) error("Couldn't reach a downloadable copy just now — try again")
            error("No downloadable audio for this track")
        }

    // ---- Format selection ---------------------------------------------------

    /** Highest stream at or under the ceiling set for the connection in use; if everything is above
     * it (e.g. Low on a track that only has 130kbps+), take the cheapest available rather than
     * failing. */
    private fun <T> pickForQuality(candidates: List<Pair<Int, T>>): T? =
        underCeiling(candidates, maxKbps())

    /** Highest of [candidates] at or under [maxKbps]; if everything is above it — Standard on a
     * track whose AAC ladder starts at 256, say — the cheapest available, because a rung over
     * budget still beats no audio at all. */
    private fun <T> underCeiling(candidates: List<Pair<Int, T>>, maxKbps: Int): T? {
        if (candidates.isEmpty()) return null
        val withinBudget = candidates.filter { it.first <= maxKbps }
        return (withinBudget.maxByOrNull { it.first } ?: candidates.minByOrNull { it.first })
            ?.second
    }

    // ---- Player JavaScript ----------------------------------------------------

    /** Guards every call into [YoutubeJavaScriptPlayerManager]. Its player-JS cache, including a
     * *failed* parse's exception, lives in static fields with no synchronization, shared by the
     * whole process. */
    private val jsPlayerMutex = Mutex()

    private suspend fun <T> jsPlayerManager(block: () -> T): T = jsPlayerMutex.withLock { block() }

    /** YouTube's current player revision, as the number a client quotes to prove it is running that
     * player. */
    suspend fun signatureTimestamp(videoId: String): Int? {
        cachedSignatureTimestamp?.let { return it }
        // NewPipe fetches the player script through the downloader [init] installs. Every other
        // caller has already been through [resolve] or [downloadStream] by the time it gets here,
        // which hid that this one never touched it.
        init
        return runCatching {
            jsPlayerManager { YoutubeJavaScriptPlayerManager.getSignatureTimestamp(videoId) }
        }
            .onFailure { TrackLog.w(TAG, "no signature timestamp: ${it.message}") }
            .getOrNull()
            ?.also { cachedSignatureTimestamp = it }
    }

    @Volatile
    private var cachedSignatureTimestamp: Int? = null

    // ---- Validation ---------------------------------------------------------

    private enum class Probe {
        /** Served media bytes; safe to play and to cache. */
        OK,

        /** Answered, but refused this request — the client is the problem. */
        REFUSED,

        /** Never got an answer worth interpreting; blame nothing in particular. */
        UNREACHABLE,

        /** The connection itself was refused before any answer — the shape a broken IPv6 route
         * takes. Distinct from [UNREACHABLE] because it has a specific remedy worth one retry:
         * force IPv4 and re-resolve. See [Http.noteConnectionRefused]. */
        CONNECTION_REFUSED,
    }

    /** Read the end of a URL before trusting it. This is the whole difference between a track that
     * fails and a track that fails *visibly and instantly*. */
    private fun probe(url: String): Probe {
        val length = url.toHttpUrlOrNull()?.queryParameter("clen")?.toLongOrNull()
        val start = if (length != null && length > AUTH_BOUNDARY_BYTES + PROBE_READ_BYTES) AUTH_BOUNDARY_BYTES else 0L
        // A host with no range cap of its own reports Long.MAX_VALUE, which
        // must not be added to [start]: that overflowed into a negative end
        // and a 416 read as a refusal. Its real fetch asks for the rest of
        // the file, so the probe does too.
        val window = PlayerClient.rangeBytesFor(url)
        val range = when {
            window != Long.MAX_VALUE -> "bytes=$start-${minOf(start + window, length ?: Long.MAX_VALUE) - 1}"
            length != null -> "bytes=$start-${length - 1}"
            else -> "bytes=$start-"
        }
        val builder = okhttp3.Request.Builder().url(url)
            .header("Range", range)
        val sentHeaders = mediaHeadersFor(url)
        sentHeaders.forEach { (name, value) -> builder.header(name, value) }
        return try {
            prober.newCall(builder.build()).execute().use { response ->
                val contentType = response.header("Content-Type")
                val verdict = when {
                    response.code in REFUSAL_CODES -> Probe.REFUSED
                    response.code !in 200..299 && response.code != 416 -> Probe.UNREACHABLE
                    // A refusal dressed as a success: an error page, or the
                    // consent/captcha interstitial, rather than audio.
                    contentType?.startsWith("audio/") != true -> Probe.REFUSED
                    // Headers can arrive long before a body that never does —
                    // exactly the shaping this whole path exists to sidestep.
                    // Insisting on the bytes is the point: a trickle that
                    // yields its first byte and stalls is a failure too.
                    response.body?.source()?.request(PROBE_READ_BYTES) != true -> Probe.UNREACHABLE
                    else -> Probe.OK
                }
                if (verdict != Probe.OK) {
                    TrackLog.w(
                        TAG,
                        "probe $verdict: HTTP ${response.code} type=$contentType " +
                            "range=$range ${describeMediaUrl(url)} " +
                            "sent=${sentHeaders.keys.sorted()}",
                    )
                }
                verdict
            }
        } catch (e: Exception) {
            TrackLog.w(TAG, "probe failed: ${e.message}")
            if (Http.isConnectionRefused(e)) Probe.CONNECTION_REFUSED else Probe.UNREACHABLE
        }
    }

    private val REFUSAL_CODES = setOf(403, 404, 410)

    /** A stream URL reduced to what describes it and nothing that could be replayed. */
    private fun describeMediaUrl(url: String): String {
        val parsed = url.toHttpUrlOrNull() ?: return "url=unparseable"
        return "host=${parsed.host} path=${parsed.encodedPath} " +
            "c=${parsed.queryParameter("c")} itag=${parsed.queryParameter("itag")} " +
            "mime=${parsed.queryParameter("mime")} clen=${parsed.queryParameter("clen")} " +
            "pot=${parsed.queryParameter("pot") != null}"
    }

    /** The probe's own client: the app's, but on a short leash. [Http.client]'s 30-second read
     * timeout is right for a stream being consumed as it arrives and far too patient for a yes/no
     * question. */
    private val prober by lazy {
        Http.client.newBuilder()
            .callTimeout(PROBE_TIMEOUT_SECONDS, TimeUnit.SECONDS)
            .build()
    }

    private const val PROBE_TIMEOUT_SECONDS = 6L

    /** Where googlevideo stops authorising some clients' URLs (InnerTubeX: "CDN 403 after 1 MiB"). */
    private const val AUTH_BOUNDARY_BYTES = 1024L * 1024

    /** How much of the answer must actually arrive, to catch a stalled body. */
    private const val PROBE_READ_BYTES = 16L * 1024

    /** The real media fetch was refused at the connection, mid-playback or on open — the same
     * broken-route shape [probe] reports, arriving too late for the probe to have seen it. */
    fun onPlaybackConnectionRefused(url: String) {
        if (url.toHttpUrlOrNull()?.host?.endsWith("googlevideo.com") != true) return
        if (!Http.noteConnectionRefused()) return
        TrackLog.w(TAG, "media fetch connection refused; forcing IPv4 and re-resolving")
        recent.entries.firstOrNull { it.value.url == url }?.let { recent.remove(it.key) }
    }

    /** A URL that [probe] cleared has been refused while actually playing. [probe] runs before
     * playback and not again, so without this [recent] would keep handing back the same dead URL
     * for the rest of its TTL and every replay would fail the same way. */
    fun onPlaybackRefused(url: String, responseCode: Int) {
        if (responseCode !in REFUSAL_CODES) return
        // Only googlevideo's URLs say anything about the client that minted
        // them. A module's stream URL answering 404 is that server's business,
        // and must not bench a YouTube client.
        if (url.toHttpUrlOrNull()?.host?.endsWith("googlevideo.com") != true) return
        val videoId = InnerTubeXResolver.onRefused(url)
            // The map is a latency cache of a few dozen entries, so finding the
            // way back from a URL costs nothing worth measuring.
            ?: recent.entries.firstOrNull { it.value.url == url }?.key
            ?: return
        recent.remove(videoId)
    }

    // ---- Failsafe -----------------------------------------------------------

    /** NewPipe's full extractor, kept for the case where every player client has been turned away —
     * it re-derives everything itself and is updated upstream when YouTube changes, so it works
     * when nothing else does. */
    private suspend fun newPipeStream(
        videoId: String,
        select: (List<Pair<Int, AudioStream>>) -> AudioStream?,
    ): Stream {
        var failure: Exception? = null
        repeat(EXTRACTION_ATTEMPTS) { attempt ->
            if (attempt > 0) delay(EXTRACTION_RETRY_MS * attempt)
            try {
                return extractStream(videoId, select)
            } catch (e: CancellationException) {
                throw e
            } catch (e: LinkageError) {
                // Not a failed extraction — a method or class the extractor was compiled against
                // that this OS version does not have, which is the same answer every time and so
                // is not worth the remaining attempts.
                throw IOException("Extractor cannot run on this device: $e", e)
            } catch (e: Exception) {
                // A verdict about the content, not about this minute. There was no classification
                // here at all, so the most expensive retry in the app was spent on the one class
                // of failure that cannot benefit from it: an age-restricted track threw.
                permanentReason(e)?.let { reason ->
                    TrackLog.w(TAG, "extraction will not succeed for $videoId: $reason")
                    throw e
                }
                // Worth another go rather than worth giving up on: the common
                // failure here is a shaped or cut-off watch page, which is a
                // fact about this minute rather than about the track, and this
                // is the last thing standing between the listener and silence.
                TrackLog.w(
                    TAG,
                    "extraction attempt ${attempt + 1} of $EXTRACTION_ATTEMPTS failed for $videoId: ${e.message}",
                )
                failure = e
            }
        }
        throw failure ?: IllegalStateException("Track unavailable: no audio streams")
    }

    /**
     * Whether [url] is a window onto a live broadcast. googlevideo marks those
     * with `live=1` and `source=yt_live_broadcast`; a finished video has neither.
     */
    fun isLiveUrl(url: String): Boolean {
        val parsed = url.toHttpUrlOrNull() ?: return false
        return parsed.queryParameter("live") == "1" ||
            parsed.queryParameter("source") == "yt_live_broadcast"
    }

    /** The HLS playlist of a live broadcast, or null when [videoId] is not live or has none. Media3
     * plays it through `HlsMediaSource` — the `.m3u8` ending is what
     * [com.lilybloom.music.playback.StreamContainer.manifestMimeOf] reads. */
    private suspend fun liveHlsStream(videoId: String): Stream? = try {
        extractionGate.withLock {
            withContext(Dispatchers.IO) {
                val extractor = ServiceList.YouTube.getStreamExtractor(
                    "https://www.youtube.com/watch?v=$videoId",
                )
                extractor.fetchPage()
                val live = extractor.streamType == StreamType.LIVE_STREAM ||
                    extractor.streamType == StreamType.AUDIO_LIVE_STREAM
                extractor.hlsUrl.takeIf { live && it.isNotBlank() }?.let {
                    TrackLog.d(TAG, "live stream $videoId served from its HLS playlist")
                    Stream(url = it, kbps = 0, mimeType = "application/x-mpegURL")
                }
            }
        }
    } catch (e: CancellationException) {
        throw e
    } catch (e: Exception) {
        TrackLog.w(TAG, "live HLS lookup failed for $videoId: ${e.message}")
        null
    }

    /** Why [e] means "never", or null if it only means "not just now". */
    private fun permanentReason(e: Throwable): String? = when (e) {
        is PermanentlyUnplayableException -> e.message ?: "This track cannot be played"
        // The whole reason this function exists — see [newPipeStream].
        is AgeRestrictedContentException ->
            if (Innertube.cookie == null) {
                "This track is age-restricted. Sign in to YouTube to play it."
            } else {
                "YouTube will not serve this age-restricted track to this app."
            }
        is GeographicRestrictionException -> "This track isn't available in your country"
        is UnsupportedContentInCountryException -> "This track isn't available in your country"
        is PaidContentException -> "This track is paid content"
        is YoutubeMusicPremiumContentException -> "This track needs YouTube Music Premium"
        is PrivateContentException -> "This track is private"
        is AccountTerminatedException -> "The channel behind this track was terminated"
        is SoundCloudGoPlusContentException -> "This track needs SoundCloud Go+"
        // ExoPlayer and the coroutine machinery both wrap freely, and the
        // classification has to survive being wrapped or it never fires: the
        // failure that reaches [resolveUncached] arrives as whatever the last
        // layer chose to throw it as.
        else -> e.cause?.takeIf { it !== e }?.let(::permanentReason)
    }

    /** How many times the watch page is worth asking for before giving up. */
    private const val EXTRACTION_ATTEMPTS = 3

    /** Multiplied by the attempt number, so the wait grows if the first retry doesn't take. */
    private const val EXTRACTION_RETRY_MS = 1000L

    /** One extraction at a time, across the whole app. Extraction is not the network-bound step it
     * looks like. */
    private val extractionGate = Mutex()

    private suspend fun extractStream(
        videoId: String,
        select: (List<Pair<Int, AudioStream>>) -> AudioStream?,
    ): Stream = extractionGate.withLock {
        withContext(Dispatchers.IO) {
            val waited = MonotonicClock.nowMs()
            val extractor = ServiceList.YouTube.getStreamExtractor(
                "https://www.youtube.com/watch?v=$videoId",
            )
            extractor.fetchPage()
            val candidates = extractor.audioStreams
                // Progressive only — DASH/HLS entries carry a manifest, not a URL.
                .filter {
                    !it.content.isNullOrBlank() &&
                        it.deliveryMethod == DeliveryMethod.PROGRESSIVE_HTTP
                }
            val stream = select(candidates.map { it.averageBitrate to it })
                ?: error("Track unavailable: no audio streams")
            TrackLog.d(
                TAG,
                "NewPipe picked ${stream.format?.name} @ ${stream.averageBitrate}kbps " +
                    "(extraction held the gate ${MonotonicClock.nowMs() - waited}ms)",
            )
            // stream.content is already playable, not raw: YoutubeStreamExtractor
            // resolves the signature cipher and the `n` parameter itself while
            // building audioStreams, so it is handed on as-is.
            Stream(
                url = stream.content,
                kbps = stream.averageBitrate,
                mimeType = stream.mime,
            )
        }
    }

    /** The container, which is all NewPipe's mime type reports. `MediaFormat.WEBMA_OPUS` — what
     * YouTube's Opus arrives as — carries the mime type `audio/webm`, identical to the
     * Vorbis-in-WebM entry beside it. */
    private val AudioStream.mime: String get() = format?.mimeType.orEmpty()

    /** Whether these bytes are AAC in MP4, asked of the format rather than its name. */
    private val AudioStream.isM4a: Boolean
        get() = format == MediaFormat.M4A

    private val AudioStream.isWebmOpus: Boolean
        get() = format == MediaFormat.WEBMA_OPUS

    // ---- Cache --------------------------------------------------------------

    /** How many bytes the whole track is, or null if the URL doesn't say. Every progressive
     * googlevideo URL carries the figure as `clen`. */
    suspend fun contentLength(videoId: String): Long? =
        resolve(videoId).toHttpUrlOrNull()?.queryParameter("clen")?.toLongOrNull()

    private class Resolved(val url: String, val at: Long)

    /** Stream URLs already resolved, by videoId — and, since [resolve] only ever stores one that
     * has served bytes, already known good rather than merely recent. */
    private val recent = ConcurrentHashMap<String, Resolved>()

    private const val URL_TTL_MS = 20 * 60 * 1000L

    /** Enough for the queue in hand; this is a latency cache, not a store. */
    private const val MAX_REMEMBERED = 32

    private fun remember(videoId: String, url: String) {
        if (recent.size >= MAX_REMEMBERED) {
            val cutoff = MonotonicClock.nowMs() - URL_TTL_MS
            recent.entries.removeAll { it.value.at < cutoff }
            if (recent.size >= MAX_REMEMBERED) recent.clear()
        }
        recent[videoId] = Resolved(url, MonotonicClock.nowMs())
    }
}
