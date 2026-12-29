package com.lilybloom.music.data

import com.lilybloom.music.data.proxy.ProxyRouter
import okhttp3.ConnectionPool
import okhttp3.Dispatcher
import okhttp3.OkHttpClient
import okhttp3.ResponseBody
import okio.Buffer
import okio.BufferedSource
import okio.ForwardingSource
import okio.Source
import okio.buffer
import java.net.ConnectException
import java.util.concurrent.AbstractExecutorService
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.ExecutorService
import java.util.concurrent.Executors
import java.util.concurrent.SynchronousQueue
import java.util.concurrent.ThreadFactory
import java.util.concurrent.ThreadPoolExecutor
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicInteger
import java.util.concurrent.atomic.AtomicLong

/** One shared OkHttp transport for the whole app. */
object Http {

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

    /** Adds the WebDAV Basic credential to requests aimed at the configured server. */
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

    private val connectionEvictor = Executors.newSingleThreadExecutor { task ->
        Thread(task, "LilyBloom-connection-evictor").apply { isDaemon = true }
    }

    /** Dispatcher pool that derived Ktor clients cannot shut down. */
    private class ProcessLifetimeExecutor(
        private val delegate: ExecutorService,
    ) : AbstractExecutorService() {
        override fun execute(command: Runnable) = delegate.execute(command)
        override fun shutdown() = Unit
        override fun shutdownNow(): MutableList<Runnable> = mutableListOf()
        override fun isShutdown() = false
        override fun isTerminated() = false
        override fun awaitTermination(timeout: Long, unit: TimeUnit) = false
    }

    private val dispatcherExecutor: ExecutorService = ProcessLifetimeExecutor(
        ThreadPoolExecutor(0, Int.MAX_VALUE, 60, TimeUnit.SECONDS, SynchronousQueue()) { task ->
            Thread(task, "OkHttp Dispatcher").apply { isDaemon = false }
        },
    )

    private val baseClient: OkHttpClient = OkHttpClient.Builder()
        .connectTimeout(20, TimeUnit.SECONDS)
        .readTimeout(30, TimeUnit.SECONDS)
        .retryOnConnectionFailure(true)
        .dispatcher(Dispatcher(dispatcherExecutor).apply { maxRequestsPerHost = 16 })
        .connectionPool(ConnectionPool(16, 5, TimeUnit.MINUTES))
        .dns(YouTubeAddressFamily.dns)
        .addInterceptor(YouTubeAddressFamily.connectGuard)
        .proxySelector(ProxyRouter.selector)
        .proxyAuthenticator(ProxyRouter.proxyAuthenticator)
        .addInterceptor(ProxyRouter.failClosedInterceptor)
        .apply { if (USAGE_LOGGING_ENABLED) addNetworkInterceptor(usageInterceptor) }
        .build()

    /** Shared transport without ambient WebDAV credentials. */
    val transportClient: OkHttpClient = baseClient

    /** The shared client plus the WebDAV credential for requests aimed at the configured. */
    val client: OkHttpClient = baseClient.newBuilder()
        .addInterceptor(webDavInterceptor)
        .build()

    /** A dispatcher whose executor belongs to one subsystem alone. */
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

    /** Spotify's own transport: its own dispatcher and connection pool. */
    val spotifyClient: OkHttpClient = baseClient.newBuilder()
        .dispatcher(isolatedDispatcher("spotify", maxRequests = 32, maxRequestsPerHost = 8))
        .connectionPool(ConnectionPool(8, 5, TimeUnit.MINUTES))
        .build()

    /** Whether [error] is a refused connection, however many layers wrapped it on the way up. */
    fun isConnectionRefused(error: Throwable): Boolean {
        var cause: Throwable? = error
        while (cause != null) {
            if (cause is ConnectException) return true
            if (cause.message?.contains("connection refused", ignoreCase = true) == true) return true
            cause = cause.cause
        }
        return false
    }

    /** Drops pooled connections after a proxy change. */
    fun evictConnections() {
        connectionEvictor.execute { client.connectionPool.evictAll() }
    }
}
