package com.lilybloom.music.data

import com.lilybloom.music.data.proxy.ProxyRouter
import okhttp3.ConnectionPool
import okhttp3.Dispatcher
import okhttp3.Dns
import okhttp3.OkHttpClient
import okhttp3.ResponseBody
import okio.Buffer
import okio.BufferedSource
import okio.ForwardingSource
import okio.Source
import okio.buffer
import java.net.ConnectException
import java.net.Inet4Address
import java.net.InetAddress
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.SynchronousQueue
import java.util.concurrent.ThreadFactory
import java.util.concurrent.ThreadPoolExecutor
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicInteger
import java.util.concurrent.atomic.AtomicLong

/**
 * One shared OkHttp transport for the whole app, with a WebDAV-authenticated
 * wrapper for the configured WebDAV server. Both clients share the dispatcher,
 * connection pool and DNS. Callers talking to third-party source endpoints use
 * [transportClient], so a hostname match cannot attach the WebDAV credential.
 *
 * Sharing matters: googlevideo binds a stream URL to the connection context of
 * the `player` request that minted it. If Innertube and ExoPlayer used
 * separate HTTP stacks they could resolve to different addresses (v4 vs v6)
 * and the media fetch would come back 403. Sharing the transport keeps DNS,
 * address family and connection pooling identical for both.
 *
 * That sharing has a cost the defaults don't budget for. Every request the
 * app makes — [Innertube]'s player/browse calls, NewPipe's own signature and
 * `next`-endpoint fetches, [ChunkedDataSource][com.lilybloom.music.playback.ChunkedDataSource]
 * and [AudioCache][com.lilybloom.music.playback.AudioCache]'s multi-megabyte
 * chunk downloads, and every [StreamResolver] probe — funnels through this
 * transport, and OkHttp's stock [Dispatcher] allows only 5 requests in
 * flight to a single host at a time. A track streaming while its successor
 * pre-caches is two or three of those requests already; a resolve running
 * alongside them queues behind whichever is occupying the rest — invisibly,
 * since a request stuck in OkHttp's queue and a slow server both just look
 * like a request that took several extra seconds. Sized well past anything
 * this app actually drives concurrently, so the queue is never the reason a
 * request was slow.
 */
object Http {

    // ---- Temporary data-usage instrumentation --------------------------
    //
    // Added to answer, with real numbers instead of code-reading, which of
    // this app's network callers actually account for the reported data
    // usage (issue #48): every request funnels through this one client, so
    // a network interceptor here sees every byte the app receives,
    // regardless of which subsystem asked for it. Categorised by host —
    // googlevideo.com is YouTube's own audio bytes (and StreamResolver's
    // probes, distinguishable by their small actual read against a 2MB
    // Range ask), a canvas provider's CDN is motion artwork, youtube.com /
    // youtubei is API/extraction traffic. Grep logcat for "BCDataUsage"
    // during a play session; each line is one response with its actual
    // transferred bytes and the running total for its host.
    //
    // Left in place rather than deleted — the investigation this served is
    // not the last one this app will need — but off by default: flip to
    // true only while actively measuring. Wrapping every response body in a
    // counting source and writing a log line per request is not free, and
    // paying that on every install for a question already answered is the
    // wrong trade.
    private const val USAGE_LOGGING_ENABLED = false
    private const val USAGE_TAG = "BCDataUsage"
    private val usageTotals = ConcurrentHashMap<String, AtomicLong>()

    private class CountingSource(source: Source, private val onClose: (Long) -> Unit) :
        ForwardingSource(source) {
        private var bytes = 0L
        override fun read(sink: Buffer, byteCount: Long): Long {
            val read = super.read(sink, byteCount)
            if (read > 0) bytes += read
            return read
        }
        override fun close() {
            super.close()
            onClose(bytes)
        }
    }

    private class CountedBody(
        private val delegate: ResponseBody,
        private val counted: BufferedSource,
    ) : ResponseBody() {
        override fun contentType() = delegate.contentType()
        override fun contentLength() = delegate.contentLength()
        override fun source() = counted
    }

    private val usageInterceptor = okhttp3.Interceptor { chain ->
        val request = chain.request()
        val response = chain.proceed(request)
        val body = response.body
        if (body == null) {
            response
        } else {
            val host = request.url.host
            val range = request.header("Range")
            val counting = CountingSource(body.source()) { bytes ->
                val total = usageTotals.computeIfAbsent(host) { AtomicLong() }.addAndGet(bytes)
                DebugLog.d(
                    USAGE_TAG,
                    "$host ${request.method} ${request.url.encodedPath} " +
                        "range=$range status=${response.code} bytes=$bytes total[$host]=$total",
                )
            }.buffer()
            response.newBuilder().body(CountedBody(body, counting)).build()
        }
    }
    // ---- End temporary instrumentation ----------------------------------

    /**
     * Adds the WebDAV Basic credential to requests aimed at the configured
     * server, so both PROPFIND listings and ExoPlayer's media fetches (which
     * share this client via OkHttpDataSource) authenticate the same way.
     *
     * Read off [com.lilybloom.music.data.webdav.WebDavAuth] rather than prefs
     * so the network layer never touches storage: AppSettings publishes here.
     */
    private val webDavInterceptor = okhttp3.Interceptor { chain ->
        val request = chain.request()
        if (request.header("Authorization") == null &&
            com.lilybloom.music.data.webdav.WebDavAuth.shouldAuthorize(request.url.host)
        ) {
            val header = com.lilybloom.music.data.webdav.WebDavAuth.authHeader
            if (!header.isNullOrBlank()) {
                return@Interceptor chain.proceed(
                    request.newBuilder().header("Authorization", header).build(),
                )
            }
        }
        chain.proceed(request)
    }

    /**
     * The resolver every client derived from this transport shares, and the
     * switch behind the IPv4 fallback.
     *
     * Some networks answer with IPv6 addresses whose route then refuses the
     * connection — the stream resolve or the googlevideo fetch dies with
     * `Connection refused` while IPv4 would have worked. Upstream BitChord
     * retries those over IPv4 (v1.11.1); this is LilyBloom's own version of
     * that behaviour. Rather than a second client for the retry — which
     * would put the minting `player` request and the media fetch on
     * different transports, the mismatch the header warns about — the shared
     * resolver itself stops handing out IPv6 answers for a bounded window,
     * so the retried resolve and every fetch after it agree on the family.
     */
    private val ipv4FallbackDns = Ipv4FallbackDns()

    private val baseClient: OkHttpClient = OkHttpClient.Builder()
        .connectTimeout(20, TimeUnit.SECONDS)
        .readTimeout(30, TimeUnit.SECONDS)
        .retryOnConnectionFailure(true)
        .dispatcher(Dispatcher().apply { maxRequestsPerHost = 16 })
        .connectionPool(ConnectionPool(16, 5, TimeUnit.MINUTES))
        // One resolver for the whole transport, so the IPv4 fallback moves
        // resolve, probe and media fetch together — the address-family
        // match this file's header is about.
        .dns(ipv4FallbackDns)
        // The selector is asked once per connection, so a proxy change takes
        // effect for new connections without rebuilding every client that was
        // derived from this one.
        .proxySelector(ProxyRouter.selector)
        .proxyAuthenticator(ProxyRouter.proxyAuthenticator)
        .addInterceptor(ProxyRouter.failClosedInterceptor)
        .apply { if (USAGE_LOGGING_ENABLED) addNetworkInterceptor(usageInterceptor) }
        .build()

    /**
     * Shared transport without ambient WebDAV credentials.
     *
     * Untrusted and third-party endpoints must use this client. A hostname that
     * happens to match the configured WebDAV server must not receive its Basic
     * credential just because another subsystem is making the request.
     */
    val transportClient: OkHttpClient = baseClient

    /**
     * The shared client plus the WebDAV credential for requests aimed at the
     * configured server. WebDAV listings, its media fetches and WebDAV cover
     * loads use this client; addon and module endpoints use [transportClient].
     */
    val client: OkHttpClient = baseClient.newBuilder()
        .addInterceptor(webDavInterceptor)
        .build()

    /**
     * A dispatcher whose executor belongs to one subsystem alone.
     *
     * Ktor's OkHttp engine builds its client from the preconfigured one and
     * closing that Ktor client shuts its dispatcher's executor down. When
     * every engine shared the one dispatcher above, closing any of them —
     * a Discord presence teardown, a one-shot user-info lookup — left every
     * later async call in the app failing with OkHttp's raw
     * "executor rejected": search, Home and playback resolution all dead
     * until the process restarted, while synchronous calls kept working and
     * made the app look half alive. Each Ktor engine therefore gets its own
     * dispatcher through its engine config, so a close can only ever stop
     * its own subsystem.
     *
     * Bounded, unlike OkHttp's stock cached pool: the dispatcher itself
     * queues async calls past [maxRequests], so the executor never needs
     * more threads than that, and a named pool makes a thread dump say
     * which subsystem is busy.
     */
    fun isolatedDispatcher(
        name: String,
        maxRequests: Int = 64,
        maxRequestsPerHost: Int = 16,
    ): Dispatcher {
        val counter = AtomicInteger()
        val factory = ThreadFactory { runnable ->
            Thread(runnable, "LilyBloom-$name-${counter.incrementAndGet()}").apply {
                isDaemon = true
            }
        }
        val executor = ThreadPoolExecutor(
            0,
            maxRequests,
            60L,
            TimeUnit.SECONDS,
            SynchronousQueue(),
            factory,
        )
        return Dispatcher(executor).apply {
            this.maxRequests = maxRequests
            this.maxRequestsPerHost = maxRequestsPerHost
        }
    }

    /**
     * Spotify's own transport: its own dispatcher and connection pool, so
     * connecting an account, paging a library, matching a playlist and
     * fetching canvases can never occupy the connections or the executor
     * that YouTube Music search and playback resolve through. Same proxy
     * routing and timeouts as [transportClient], no WebDAV credential.
     */
    val spotifyClient: OkHttpClient = baseClient.newBuilder()
        .dispatcher(isolatedDispatcher("spotify", maxRequests = 32, maxRequestsPerHost = 8))
        .connectionPool(ConnectionPool(8, 5, TimeUnit.MINUTES))
        .build()

    /** Whether the shared resolver is currently handing out IPv4 answers only. */
    val isForcingIpv4: Boolean get() = ipv4FallbackDns.isForcing

    /**
     * A YouTube stream connection was refused: force IPv4 for the next
     * [IPV4_FALLBACK_WINDOW_MS] and drop pooled sockets, which were opened
     * to whatever family DNS handed out before and would bypass the switch.
     *
     * @return true when this call armed the fallback, which is the caller's
     *   signal that one retry is worth making. False when IPv4 was already
     *   forced — the refusal then happened *on* IPv4, retrying the same way
     *   cannot help, and the honest error is the one already in hand. That
     *   is also what bounds the retry: it can only be armed once per window,
     *   however many layers above ask.
     */
    fun noteConnectionRefused(): Boolean {
        if (!ipv4FallbackDns.arm(IPV4_FALLBACK_WINDOW_MS)) return false
        evictConnections()
        DebugLog.w(TAG, "connection refused; forcing IPv4 for ${IPV4_FALLBACK_WINDOW_MS / 60_000} minutes")
        return true
    }

    /**
     * Whether [error] is a refused connection, however many layers wrapped
     * it on the way up — OkHttp throws [ConnectException] bare, Ktor and
     * Media3 wrap it, and InnerTubeX may carry it as a cause. The message
     * check covers wrappers that kept the words but dropped the type.
     */
    fun isConnectionRefused(error: Throwable): Boolean {
        var cause: Throwable? = error
        while (cause != null) {
            if (cause is ConnectException) return true
            if (cause.message?.contains("connection refused", ignoreCase = true) == true) return true
            cause = cause.cause
        }
        return false
    }

    private const val TAG = "LilyBloom Music"

    /**
     * How long IPv4 stays forced after a refusal. Long enough that a whole
     * listening session on a broken-IPv6 network does not re-pay the refusal
     * per track; short enough that moving to a healthy network heals itself
     * without a restart. The next refusal after it lapses re-arms it.
     */
    private const val IPV4_FALLBACK_WINDOW_MS = 10 * 60 * 1000L

    /**
     * Drops pooled connections after a proxy change.
     *
     * A kept-alive socket was opened through the old route; reusing it would
     * quietly send the next request around the proxy the user just selected.
     */
    fun evictConnections() {
        client.connectionPool.evictAll()
    }
}

/**
 * [Dns] that can be told to hand out IPv4 answers only, for a bounded
 * window — see [Http.noteConnectionRefused] for why, and why it lives on
 * the shared transport rather than on a retry-only client.
 *
 * A name with no IPv4 answer at all keeps its IPv6 answers: forcing must
 * never turn a reachable host into an unreachable one, and the refusal that
 * armed this was about the route, not about every host on the internet.
 * Filtering a lookup's answers is the whole cost, and only while armed.
 */
internal class Ipv4FallbackDns(
    private val system: Dns = Dns.SYSTEM,
    private val nowMs: () -> Long = { MonotonicClock.nowMs() },
) : Dns {

    @Volatile
    private var forceUntilMs = Long.MIN_VALUE

    val isForcing: Boolean get() = nowMs() < forceUntilMs

    /**
     * Force IPv4 for [windowMs] from now.
     *
     * @return false, changing nothing, when already forcing: a refusal on
     *   IPv4 is not evidence for more IPv4, and extending the window on
     *   every failure would make the fallback permanent on a network that
     *   is simply down.
     */
    fun arm(windowMs: Long): Boolean {
        synchronized(this) {
            if (isForcing) return false
            forceUntilMs = nowMs() + windowMs
            return true
        }
    }

    override fun lookup(hostname: String): List<InetAddress> {
        val addresses = system.lookup(hostname)
        if (!isForcing) return addresses
        val ipv4 = addresses.filterIsInstance<Inet4Address>()
        return ipv4.ifEmpty { addresses }
    }
}
