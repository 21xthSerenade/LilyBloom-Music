package com.lilybloom.music.data.sources.module

import android.util.Log
import com.lilybloom.music.data.TrackLog
import com.lilybloom.music.data.sources.readBounded
import com.lilybloom.music.data.Http
import com.lilybloom.music.data.proxy.ProxyRouter
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.async
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import kotlinx.serialization.json.putJsonObject
import okhttp3.Request

/** A module/index URL with its host hidden, for logging. These URLs point at the module index the
 * build secret supplies — [SourceRegistry][com.lilybloom.music.data.sources.SourceRegistry] never
 * shows it on screen (see the sources settings screen). */
internal fun redactModuleUrl(url: String): String =
    runCatching {
        val uri = java.net.URI(url)
        "${uri.scheme}://***${uri.rawPath.orEmpty()}"
    }.getOrDefault("***")

/** Fetches a module index, downloads and loads module JS, and calls the module's exported
 * search/stream functions. */
class ModuleManager(private val sourceId: String) {

    private val json = Json {
        isLenient = true
        ignoreUnknownKeys = true
        explicitNulls = false
    }

    /** JS engines, keyed by module id. Delegates to [QuickJsExecutor]'s LRU pool. */
    private val loadedModules = java.util.concurrent.ConcurrentHashMap<String, LoadedModule>()

    data class LoadedModule(
        val module: SpineModule,
        val jsCode: String,
        val baseUrl: String,
    )

    // ── Sharing one answer between every caller that wants it ──────────────

    /** Where every module call this class makes is started, deliberately *not* the caller's scope,
     * and why the losers of a race no longer cost the module's server a wasted answer. See
     * [SharedCalls]. */
    private val calls = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    /** A cache key from its parts, each one length-prefixed. Not a separator character, because
     * there isn't a safe one: a query is arbitrary user-adjacent text and a track id is whatever
     * the module's backend uses. */
    private fun keyOf(vararg parts: String) = parts.joinToString("|") { "${it.length}:$it" }

    private val loads = SharedCalls<LoadedModule>(ttlMs = 0, scope = calls, log = ::logReuse)
    private val searches = SharedCalls<ModuleSearchResponse>(SEARCH_TTL_MS, calls, ::logReuse)
    private val streams = SharedCalls<ModuleStreamResponse>(STREAM_TTL_MS, calls, ::logReuse)

    private fun logReuse(line: String) = TrackLog.d(TAG, line)

    // ── Index ─────────────────────────────────────────────────────────────

    private class CachedIndex(val modules: List<SpineModule>, val fetchedAtMs: Long)

    /** Parsed indexes, keyed by source URL. Substituting one track asks for the index twice — once
     * to search, once to turn the match into a stream URL — and every track after it asks again. */
    private val indexCache = mutableMapOf<String, CachedIndex>()
    private val indexLock = Mutex()

    /** GETs [sourceUrl], parses every `"category:*"` key, returns all modules. Served from
     * [indexCache] while an earlier answer is still inside [INDEX_TTL_MS]. */
    suspend fun fetchIndex(sourceUrl: String): Result<List<SpineModule>> =
        withContext(Dispatchers.IO) {
            indexLock.withLock {
                val cached = indexCache[sourceUrl]
                if (cached != null &&
                    System.currentTimeMillis() - cached.fetchedAtMs < INDEX_TTL_MS
                ) {
                    TrackLog.d(TAG, "▶ fetchIndex(${redactModuleUrl(sourceUrl)}) — CACHE HIT (${cached.modules.size} modules)")
                    return@withContext Result.success(cached.modules)
                }

                TrackLog.d(TAG, "▶ fetchIndex(${redactModuleUrl(sourceUrl)})")
                runCatching {
                    // The registry already knows the source's own host, but
                    // saying it here too keeps an index moved to a new host
                    // routed the same way without waiting for a republish.
                    ProxyRouter.rememberStreamHost(sourceId, sourceUrl)
                    val request = Request.Builder().url(sourceUrl).build()
                    ProxyRouter.withSource(sourceId) {
                        Http.transportClient.newCall(request).execute().use { resp ->
                            if (!resp.isSuccessful) {
                                throw Exception("HTTP ${resp.code} from ${redactModuleUrl(sourceUrl)}")
                            }
                            val body = resp.body?.string()
                                ?: throw Exception("Empty body from ${redactModuleUrl(sourceUrl)}")
                            val modules = ModuleIndex.parseModules(json, body)
                            TrackLog.d(TAG, "  Parsed ${modules.size} modules")
                            modules
                        }
                    }
                }.onSuccess {
                    indexCache[sourceUrl] = CachedIndex(it, System.currentTimeMillis())
                }.onFailure {
                    TrackLog.e(TAG, "  ✗ fetchIndex FAILED for ${redactModuleUrl(sourceUrl)}: ${it.message}", it)
                }
            }
        }

    // ── Load ──────────────────────────────────────────────────────────────

    /** Downloads a module's JS and initialises a QuickJS engine for it. [resolveBaseUrl] turns a
     * relative `module.download` filename into an absolute base — callers pass `{
     * sourceUrl.substringBeforeLast("/") }`. */
    suspend fun loadModule(
        module: SpineModule,
        resolveBaseUrl: suspend (String) -> String = { it },
    ): Result<LoadedModule> = loads.get(
        key = module.id,
        describe = { "▶ loadModule(${module.id})" },
    ) {
        loadModuleNow(module, resolveBaseUrl)
    }

    /** The download and engine initialisation itself. Shared only while it is running, never by
     * time: what it returns depends on whether [QuickJsExecutor] still holds an engine for the
     * module, and that pool evicts on its own schedule. */
    private suspend fun loadModuleNow(
        module: SpineModule,
        resolveBaseUrl: suspend (String) -> String,
    ): Result<LoadedModule> = withContext(Dispatchers.IO) {
        val cached = loadedModules[module.id]
        if (cached != null) {
            if (QuickJsExecutor.isLoaded(sourceId, module.id)) {
                TrackLog.d(TAG, "▶ loadModule(${module.id}) — CACHE HIT")
                return@withContext Result.success(cached)
            }
            val revived = QuickJsExecutor
                .loadModule(sourceId, module.id, cached.jsCode, cached.baseUrl)
                .map { cached }
            if (revived.isSuccess) return@withContext revived
            loadedModules.remove(module.id)
        }

        TrackLog.d(TAG, "▶ loadModule(${module.id}) download=${module.download}")
        runCatching {
            val downloadUrl = if (module.download.startsWith("http")) {
                module.download
            } else {
                val base = resolveBaseUrl(module.download)
                "$base/${module.download}"
            }

            TrackLog.d(TAG, "  Resolved download URL: ${redactModuleUrl(downloadUrl)}")
            // Module JS often comes from a CDN rather than the index host.
            ProxyRouter.rememberStreamHost(sourceId, downloadUrl)
            if (!ModuleSandboxPolicy.allowsModuleDownload(downloadUrl)) {
                throw Exception("Module ${module.id} must be served over HTTPS (or a local index)")
            }
            val request = Request.Builder().url(downloadUrl).build()
            val jsCode = ProxyRouter.withSource(sourceId) {
                Http.transportClient.newCall(request).execute().use { resp ->
                    // The client follows redirects, so check where the code really
                    // came from: an https URL redirecting to http would otherwise
                    // load module code over plaintext.
                    if (!ModuleSandboxPolicy.allowsModuleDownload(resp.request.url.toString())) {
                        throw Exception("Module ${module.id} redirected to an address that is not HTTPS")
                    }
                    if (!resp.isSuccessful) {
                        throw Exception("HTTP ${resp.code} downloading module ${module.id}")
                    }
                    val body = resp.body ?: throw Exception("Empty body for module ${module.id}")
                    val bytes = body.byteStream().use { readBounded(it, ModuleSandboxPolicy.MAX_MODULE_BYTES) }
                    bytes.toString(Charsets.UTF_8)
                }
            }
            val baseUrl = downloadUrl.substringBeforeLast("/")

            QuickJsExecutor.loadModule(sourceId, module.id, jsCode, baseUrl).getOrThrow()

            val loaded = LoadedModule(module = module, jsCode = jsCode, baseUrl = baseUrl)
            loadedModules[module.id] = loaded
            TrackLog.d(TAG, "  ✓ Loaded module ${module.id}: ${jsCode.length} chars, baseUrl=${redactModuleUrl(baseUrl)}")
            loaded
        }.onFailure {
            TrackLog.e(TAG, "  ✗ loadModule FAILED for ${module.id}: ${it.message}", it)
        }
    }

    // ── Search ────────────────────────────────────────────────────────────

    suspend fun searchTracks(
        loaded: LoadedModule,
        query: String,
        limit: Int = 50,
        settings: Map<String, String> = emptyMap(),
    ): Result<ModuleSearchResponse> = searches.get(
        // Everything the module is told, because everything the module is told
        // can change the answer. The settings belong in the key as much as the
        // query does: the same search under a different quality tier is a
        // different question.
        key = keyOf(loaded.module.id, query, limit.toString(), contextArg(settings)),
        describe = { "▶ searchTracks() module=${loaded.module.id} query=\"$query\" limit=$limit" },
    ) {
        searchTracksNow(loaded, query, limit, settings)
    }

    private suspend fun searchTracksNow(
        loaded: LoadedModule,
        query: String,
        limit: Int,
        settings: Map<String, String>,
    ): Result<ModuleSearchResponse> = withContext(Dispatchers.IO) {
        val contextArg = contextArg(settings)
        TrackLog.d(TAG, "▶ searchTracks() module=${loaded.module.id} query=\"$query\" limit=$limit")
        runCatching {
            val result = QuickJsExecutor.callExport(
                sourceId = sourceId,
                moduleId = loaded.module.id,
                functionName = "searchTracks",
                args = listOf(JsLiteral.encode(query), limit.toString(), contextArg),
            ).getOrThrow()
            json.decodeFromString<ModuleSearchResponse>(result).also {
                TrackLog.d(TAG, "  ✓ Parsed ${it.tracks.size} tracks (total=${it.total})")
            }
        }.onCancellation().onFailure {
            TrackLog.e(TAG, "  ✗ searchTracks FAILED for ${loaded.module.id} query='$query': ${it.message}", it)
        }
    }

    // ── Stream ────────────────────────────────────────────────────────────

    /**
     * @param quality the tier to ask for — `LOSSLESS`, `HIGH` or `LOW`.
     *   Passed as the export's second argument *and* as a setting, because
     *   modules read it from whichever of the two they were written against:
     *   `getTrackStreamUrl(id, preferredQuality, context)` takes the argument,
     *   while the multi-source ones prefer `context.settings.quality.value`
     *   and treat the argument as a fallback. Sending only one of them left
     *   the better-featured modules on their own default, which is how a
     *   request for lossless arrived at the server as no request at all.
     */
    suspend fun getStreamUrl(
        loaded: LoadedModule,
        trackId: String,
        quality: String = "",
        settings: Map<String, String> = emptyMap(),
    ): Result<ModuleStreamResponse> = streams.get(
        key = keyOf(loaded.module.id, trackId, quality, contextArg(settings)),
        describe = { "▶ getStreamUrl() module=${loaded.module.id} trackId=$trackId quality=$quality" },
    ) {
        getStreamUrlNow(loaded, trackId, quality, settings)
    }

    private suspend fun getStreamUrlNow(
        loaded: LoadedModule,
        trackId: String,
        quality: String,
        settings: Map<String, String>,
    ): Result<ModuleStreamResponse> = withContext(Dispatchers.IO) {
        val contextArg = contextArg(settings)
        TrackLog.d(TAG, "▶ getStreamUrl() module=${loaded.module.id} trackId=$trackId quality=$quality")
        runCatching {
            val result = QuickJsExecutor.callExport(
                sourceId = sourceId,
                moduleId = loaded.module.id,
                functionName = "getTrackStreamUrl",
                args = listOf(JsLiteral.encode(trackId), JsLiteral.encode(quality), contextArg),
            ).getOrThrow()
            json.decodeFromString<ModuleStreamResponse>(result).also {
                TrackLog.d(TAG, "  ✓ streamUrl=${it.streamUrl?.take(100) ?: "<none>"} quality=${it.track?.audioQuality}")
            }
        }.onCancellation().onFailure {
            TrackLog.e(TAG, "  ✗ getStreamUrl FAILED for ${loaded.module.id} trackId=$trackId: ${it.message}", it)
        }
    }

    // ── Failure handling ──────────────────────────────────────────────────

    /** Re-throws a cancellation that [runCatching] caught. `runCatching` catches `Throwable`, which
     * includes the `CancellationException` a coroutine is cancelled with — so a caller giving up
     * on a lookup came back through here as a *module failure*. */
    private fun <T> Result<T>.onCancellation(): Result<T> = also {
        (exceptionOrNull() as? CancellationException)?.let { throw it }
    }

    // ── Context ───────────────────────────────────────────────────────────

    /** The `context` argument every export takes. A module reads a setting as
     * `context.settings.<key>.value` — the extra `value` wrapper is there because a module's own
     * settings schema describes each key as an object with a type, a label and a current value. */
    internal fun contextArg(settings: Map<String, String>): String = settingsContextArg(settings)

    internal fun jsString(value: String): String = JsLiteral.encode(value)

    // ── Lifecycle ─────────────────────────────────────────────────────────

    fun unloadModule(moduleId: String) {
        loadedModules.remove(moduleId)
        QuickJsExecutor.unload(sourceId, moduleId)
    }

    /** Everything this manager is holding, dropped. The shared answers go with the engines rather
     * than outliving them. */
    fun unloadAll() {
        loadedModules.clear()
        loads.clear()
        searches.clear()
        streams.clear()
        QuickJsExecutor.unloadSource(sourceId)
    }

    private companion object {
        const val TAG = "LilyBloom Music"

        /** How long a fetched index is trusted. Long enough that a run of tracks costs one fetch
         * between them, short enough that a module published or pulled today is picked up without
         * restarting the app. */
        const val INDEX_TTL_MS = 10 * 60 * 1000L

        /** How long a search answer is trusted, on the same reasoning as [INDEX_TTL_MS] and for a
         * question that changes even less often: whether a catalogue holds a given recording is
         * not a fact that turns over minute to minute. */
        const val SEARCH_TTL_MS = 10 * 60 * 1000L

        /** How long a stream URL is reused. Shorter than the rest, because this one has an expiry
         * that is not ours to set: a module's URL is signed, at around five hours on the
         * catalogues in use here. */
        const val STREAM_TTL_MS = 5 * 60 * 1000L

        /** How many shared answers to keep. A queue's worth of tracks at two queries and a stream
         * call each, several times over, with room to spare — the point is a bound, not a budget. */
        const val MAX_SHARED = 128
    }
}
