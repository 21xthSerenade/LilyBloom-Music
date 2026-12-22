package com.lilybloom.music.data.sources.addon

import com.lilybloom.music.data.Http
import com.lilybloom.music.data.TrackLog
import com.lilybloom.music.data.settings.AppSettings
import com.lilybloom.music.data.sources.DeviceCodecs
import com.lilybloom.music.data.sources.module.SharedCalls
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import okhttp3.OkHttpClient
import okhttp3.Request
import java.util.concurrent.TimeUnit

/** One addon server, and every question this app knows how to ask it. Three endpoints, all GETs
 * returning JSON, none of them executing anything on this side. */
class AddonClient(rawBaseUrl: String, private val pickedQuality: String? = null) {

    /** Where this addon lives, with `/manifest.json` and trailing slashes off. */
    val baseUrl: String = normalizeBase(rawBaseUrl)

    private val json = Json {
        isLenient = true
        ignoreUnknownKeys = true
        explicitNulls = false
        coerceInputValues = true
    }

    private val calls = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    private val manifests = SharedCalls<AddonManifest>(MANIFEST_TTL_MS, calls, ::logReuse)
    private val searches = SharedCalls<AddonSearchResponse>(SEARCH_TTL_MS, calls, ::logReuse)
    private val streams = SharedCalls<AddonStream>(STREAM_TTL_MS, calls, ::logReuse)

    private fun logReuse(line: String) = TrackLog.d(TAG, line)

    /** When this addon may be spoken to again, after it said it was being asked too often. */
    @Volatile
    private var quietUntilMs = 0L

    /** Whether this addon only answers the genuine app, so every request has to carry [AddonAuth]'s
     * token and proof. */
    @Volatile
    private var authRequired = false

    // ── Manifest ──────────────────────────────────────────────────────────

    /** What the addon says it is, or a failure explaining why it can't be used. */
    suspend fun manifest(): Result<AddonManifest> = manifests.get(
        key = baseUrl,
        describe = { "▶ addon manifest(${redact(baseUrl)})" },
    ) {
        fetch<AddonManifest>(manifestUrl(baseUrl)).mapCatching { manifest ->
            if (manifest.id.isBlank()) {
                throw AddonException("That URL answered, but not with an addon manifest")
            }
            if (!manifest.isPlayable) {
                val declared = manifest.resources.joinToString(", ")
                throw AddonException("This addon declares $declared — LilyBloom Music needs search")
            }
            if (manifest.requiresLilyBloomAuth) authRequired = true
            manifest
        }.recoverCatching { failure ->
            // A manifest 404 is not "no such track", it is "no addon here" —
            // the one place the miss/fault distinction below has to be undone.
            if (failure is AddonNotFound) throw AddonException("No manifest at that URL")
            throw failure
        }
    }

    /** Whether the search endpoint answers, asked without reference to a manifest. The manifest is
     * a *description* of an addon and the endpoints are the addon. */
    suspend fun probeSearch(): Result<Int> =
        fetch<AddonSearchResponse>(endpoint(listOf("search"), mapOf("q" to PROBE_QUERY)))
            .map { it.tracks.size }

    // ── Search ────────────────────────────────────────────────────────────

    /** Tracks the addon holds for [query]. The protocol has no limit parameter — an addon returns
     * what it returns — so trimming the list is the caller's job. */
    suspend fun search(
        query: String,
        tier: String,
        title: String = "",
        artist: String = "",
    ): Result<List<AddonTrack>> {
        val trimmed = query.trim()
        if (trimmed.isEmpty()) return Result.success(emptyList())
        val params = settingsFor(tier) +
            listOf("title" to title.trim(), "artist" to artist.trim()).filter { it.second.isNotEmpty() }
        return searches.get(
            // The parameters are in the key because they are in the request:
            // the same query at a different quality is a different question,
            // and an addon whose catalogue differs by tier would otherwise
            // answer the second one with the first one's rows.
            key = keyOf(trimmed, params.toString()),
            describe = { "▶ addon search(${redact(baseUrl)}) q=\"$trimmed\" tier=$tier quality=${params[QUALITY_KEY]}" },
        ) {
            fetch<AddonSearchResponse>(endpoint(listOf("search"), params + ("q" to trimmed)))
        }.map { it.tracks }
    }

    // ── Stream ────────────────────────────────────────────────────────────

    /** A playable URL for one of this addon's own track ids. [trackId] goes in as a path *segment*
     * rather than being interpolated into the string: an addon's ids are whatever its backend
     * uses. */
    suspend fun stream(trackId: String, tier: String, stereoOnly: Boolean = false): Result<AddonStream> {
        val params = settingsFor(tier, stereoOnly)
        return streams.get(
            key = keyOf(trackId, params.toString()),
            describe = { "▶ addon stream(${redact(baseUrl)}) id=$trackId tier=$tier quality=${params[QUALITY_KEY]}" },
        ) {
            fetch<AddonStream>(endpoint(listOf("stream", trackId), params))
        }
    }

    // ── Settings passthrough ──────────────────────────────────────────────

    /** The query parameters that travel with every request. Two layers, and the order between them
     * is the point. */
    private suspend fun settingsFor(tier: String, stereoOnly: Boolean = false): Map<String, String> {
        val manifest = manifest().getOrNull()
        val declared = manifest?.settings.orEmpty()
        val params = LinkedHashMap<String, String>()
        declared.forEach { setting ->
            val key = setting.key.takeIf { it.isNotBlank() } ?: return@forEach
            setting.defaultValue?.let { params[key] = it }
        }
        if (tier.isNotBlank()) {
            val options = declared.firstOrNull { it.key == QUALITY_KEY }
                ?.options.orEmpty()
                .mapNotNull { it.stringValue }
            val chosen = when {
                tier != TIER_LOSSLESS -> matchTier(tier, options)
                manifest == null -> pickedQuality
                else -> pickedQuality?.takeIf { it in options } ?: options.firstOrNull()
            }
            params[QUALITY_KEY] = chosen ?: tier
        }
        if (stereoOnly) {
            // Asked for the stereo mix by name, so nothing that lets the addon
            // swap in an immersive one: no hint, and a declared `atmos`
            // setting pinned to its "off" value rather than its default.
            val atmosSetting = declared.firstOrNull { it.key == ATMOS_KEY }
            if (atmosSetting == null) {
                params.remove(ATMOS_KEY)
            } else {
                params[ATMOS_KEY] = atmosSetting.options
                    .mapNotNull { it.stringValue }
                    .firstOrNull { ATMOS_OFF.matches(it) }
                    ?: ATMOS_NEVER
            }
        } else {
            atmosHint()?.let { params.putIfAbsent(ATMOS_KEY, it) }
        }
        return params
    }

    /** `auto` when this device and this user both want immersive audio, null otherwise — the
     * standard `?atmos=` hint the spec defines for hosts. */
    private fun atmosHint(): String? {
        val wanted = DeviceCodecs.atmosWanted
        return if (wanted) ATMOS_AUTO else null
    }

    /** The option in [options] that best answers a request below the top tier, or null when the
     * addon enumerated nothing to choose from. */
    private fun matchTier(tier: String, options: List<String>): String? {
        if (options.isEmpty()) return null
        options.firstOrNull { it.equals(tier, ignoreCase = true) }?.let { return it }
        val wanted = if (tier.equals(TIER_LOW, ignoreCase = true)) LOW_WORDS else HIGH_WORDS
        return options.firstOrNull { option -> wanted.any { it in option.lowercase() } }
            ?: options.first()
    }

    // ── Transport ─────────────────────────────────────────────────────────

    /** `{base}/{segments…}?{params}`, with every part properly encoded. */
    private fun endpoint(segments: List<String>, params: Map<String, String>): String {
        val base = baseUrl.toHttpUrlOrNull()
            ?: throw AddonException("That is not a usable address")
        val builder = base.newBuilder()
        segments.forEach(builder::addPathSegment)
        params.forEach { (key, value) -> builder.addQueryParameter(key, value) }
        return builder.build().toString()
    }

    private suspend inline fun <reified T> fetch(url: String): Result<T> =
        runCatching { json.decodeFromString<T>(body(url)) }
            .onFailure { failure ->
                if (failure is CancellationException) throw failure
                // A miss is not worth a line. Everything else is: this is the
                // only place that knows why an addon didn't answer.
                if (failure !is AddonNotFound) {
                    TrackLog.w(TAG, "  ✗ addon call failed ${redact(url)}: ${failure.message}")
                }
            }

    /** One GET, with the addon's own back-pressure honoured. A 429 is waited out rather than
     * surfaced, because the alternative is a source that drops out of the walk the moment it gets
     * busy. */
    private suspend fun body(url: String): String = withContext(Dispatchers.IO) {
        var attempt = 0
        var authRetries = 0
        var redirects = 0
        var currentUrl = url
        var authAllowed = true
        var rejectedToken: String? = null
        while (true) {
            (quietUntilMs - System.currentTimeMillis()).takeIf { it > 0 }?.let { delay(it) }

            val auth = if (authRequired && authAllowed) authHeaders(currentUrl, rejectedToken) else emptyMap()
            val request = Request.Builder().url(currentUrl)
                .header("Accept", "application/json")
                .header("User-Agent", USER_AGENT)
                .apply { auth.forEach { (name, value) -> header(name, value) } }
                .build()

            var redirect: String? = null
            val wait = client.newCall(request).execute().use { response ->
                if (response.code in 300..399) {
                    // Followed by hand because OkHttp strips only Authorization;
                    // the addon's token and proof are custom headers and would
                    // otherwise be replayed to whatever host a redirect names.
                    redirect = response.header("Location")
                        ?.let { addonRedirectTarget(currentUrl, it) }
                        ?: throw AddonException("Addon redirect without a usable Location")
                    RETRY_NOW
                } else {
                    val authChallenge = response.takeIf { it.code == 401 }
                        ?.header("WWW-Authenticate")
                        ?.takeIf { it.trimStart().startsWith("LilyBloom Music", ignoreCase = true) }
                    when {
                        response.isSuccessful ->
                            return@withContext response.body?.string()?.takeIf { it.isNotBlank() }
                                ?: throw AddonException("Empty response")
                        authChallenge != null -> {
                            if (!authAllowed) {
                                throw AddonException("Addon redirected to another host and asked for credentials")
                            }
                            val code = AUTH_ERROR.find(authChallenge)?.groupValues?.get(1)
                            when {
                                authRetries >= 2 -> throw AddonException(AddonAuth.rejectionMessage(code))
                                auth.isEmpty() -> authRequired = true
                                code == "expired" || code == "invalid_token" -> rejectedToken = auth[AddonAuth.TOKEN_HEADER]
                                else -> throw AddonException(AddonAuth.rejectionMessage(code))
                            }
                            authRetries++
                            RETRY_NOW
                        }
                        response.code == 404 -> throw AddonNotFound()
                        response.code >= 500 -> throw AddonUnavailable("HTTP ${response.code}")
                        response.code != 429 -> throw AddonException("HTTP ${response.code}")
                        attempt >= MAX_RETRIES -> throw AddonUnavailable("This addon is rate limiting LilyBloom Music")
                        else -> retryAfterMs(response.header("Retry-After"), attempt)
                    }
                }
            }
            redirect?.let { next ->
                redirects++
                if (redirects > MAX_REDIRECTS) throw AddonException("Addon redirected too many times")
                authAllowed = authAllowed && addonAuthStillAllowed(currentUrl, next)
                currentUrl = next
                continue
            }
            if (wait == RETRY_NOW) continue
            quietUntilMs = System.currentTimeMillis() + wait
            attempt++
        }
        @Suppress("UNREACHABLE_CODE")
        throw AddonException("unreachable")
    }

    /** [AddonAuth]'s headers for [url]'s host. HTTPS only: over plain HTTP anyone on the network
     * could lift the token and a proof and replay them to this addon within the proof's lifetime. */
    private suspend fun authHeaders(url: String, rejectedToken: String?): Map<String, String> {
        val parsed = url.toHttpUrlOrNull() ?: throw AddonException("Invalid addon URL")
        val loopback = parsed.host == "localhost" || parsed.host == "127.0.0.1" || parsed.host == "::1"
        if (!parsed.isHttps && !loopback) {
            throw AddonException("This addon asks for LilyBloom Music verification but isn't using HTTPS")
        }
        return AddonAuth.headersFor(parsed.host, rejectedToken)
    }

    /** Whether this device can get [AddonAuth]'s credentials for this addon, without asking the
     * addon anything. */
    suspend fun checkAuth(): Result<Unit> =
        runCatching { authHeaders(baseUrl, rejectedToken = null); Unit }
            .onFailure { if (it is CancellationException) throw it }

    /** How long to wait after a 429, from the header when it sent one. */
    private fun retryAfterMs(header: String?, attempt: Int): Long {
        val stated = header?.trim()?.toDoubleOrNull()?.times(1000)?.toLong()
        return (stated ?: (BACKOFF_BASE_MS shl attempt)).coerceIn(BACKOFF_BASE_MS, BACKOFF_CAP_MS)
    }

    // ── Lifecycle ─────────────────────────────────────────────────────────

    /** Everything held about this addon, dropped. Reached when the source is edited or removed, at
     * which point the manifest and every answer shaped by it describe a server that is no longer
     * the one selected. */
    fun clear() {
        manifests.clear()
        searches.clear()
        streams.clear()
        quietUntilMs = 0L
        authRequired = false
    }

    /** Makes the next catalogue and stream lookups real requests without disturbing a request
     * already in flight. */
    fun clearCompletedTrackCalls() {
        searches.clearCompleted()
        streams.clearCompleted()
    }

    /** Parts joined length-prefixed, so no byte a part may contain can act as a delimiter. */
    private fun keyOf(vararg parts: String) = parts.joinToString("|") { "${it.length}:$it" }

    companion object {
        private const val TAG = "LilyBloom Music"

        /** The tiers [AddonSource][com.lilybloom.music.data.sources.AddonSource] asks in. */
        const val TIER_LOSSLESS = "LOSSLESS"
        const val TIER_HIGH = "HIGH"
        const val TIER_LOW = "LOW"

        internal const val QUALITY_KEY = "quality"

        /** The spec's immersive-audio hint: `auto` normally, an "off" only for a stereo row picked by hand. */
        private const val ATMOS_KEY = "atmos"
        private const val ATMOS_AUTO = "auto"
        private const val ATMOS_NEVER = "0"
        private val ATMOS_OFF = Regex("0|false|off|no|none|never|stereo", RegexOption.IGNORE_CASE)

        private val HIGH_WORDS = listOf("high", "320", "normal", "standard")
        private val LOW_WORDS = listOf("low", "96", "128", "min")

        private const val MANIFEST_SUFFIX = "/manifest.json"

        /** A base URL from whatever the user pasted. An [AddonUrlCodec] share blob is decoded
         * first, so a paste of `{"url":"..."}` (or its base64) lands on the same base as the URL
         * itself. */
        fun normalizeBase(raw: String): String {
            val trimmed = AddonUrlCodec.resolve(raw).trim().trimEnd('/')
            val lastSegment = trimmed.substringAfterLast('/', "")
            return if (lastSegment.endsWith(".json", ignoreCase = true) && trimmed.contains("://")) {
                trimmed.dropLast(lastSegment.length).trimEnd('/')
            } else {
                trimmed
            }
        }

        fun manifestUrl(base: String): String = "$base$MANIFEST_SUFFIX"

        /** An addon URL with its path hidden, for logging. The path is what is sensitive here,
         * which is the opposite of the module index's redaction and for a concrete reason: this
         * protocol puts a user's private token in the path — `https://host/{token}/…`. */
        fun redact(url: String): String =
            url.toHttpUrlOrNull()?.let { "${it.scheme}://${it.host}/***" } ?: "***"

        /** How long a manifest is trusted. The spec's own update story is "just update your server"
         * — the host re-fetches the manifest and users never reinstall — so this cannot be cached
         * for the session. */
        const val MANIFEST_TTL_MS = 10 * 60 * 1000L

        /** Whether a catalogue holds a recording is not a fact that turns over minute to minute. */
        const val SEARCH_TTL_MS = 10 * 60 * 1000L

        /** How long a stream URL is reused — short, because its expiry is not ours to set. */
        const val STREAM_TTL_MS = 5 * 60 * 1000L

        private const val MAX_RETRIES = 2
        private const val MAX_REDIRECTS = 3

        /** [body]'s "send again now": an auth handshake, not back-pressure. */
        private const val RETRY_NOW = -1L

        /** The `error="..."` parameter of a `WWW-Authenticate: LilyBloom Music` challenge. */
        private val AUTH_ERROR = Regex("""error="([^"]*)"""")
        private const val BACKOFF_BASE_MS = 500L
        private const val BACKOFF_CAP_MS = 8_000L

        private val USER_AGENT = "LilyBloomMusic/v${com.lilybloom.music.BuildConfig.VERSION_NAME}"

        /**
         * What [probeSearch] asks for. Deliberately an ordinary word rather
         * than a nonsense string: an addon is entitled to return nothing for a
         * query nobody could match, and a probe that reliably comes back empty
         * proves less than one that usually comes back full.
         */
        private const val PROBE_QUERY = "music"

        /**
         * The shared transport, with a ceiling on the whole call.
         *
         * Derived from [Http.transportClient] rather than [Http.client]: an
         * addon server must never receive the saved WebDAV credential, even
         * when its hostname happens to match the configured WebDAV server.
         * The transport still shares the connection pool, dispatcher and DNS
         * with the rest of the app. What is added is [OkHttpClient.Builder.callTimeout]:
         * the base client bounds each *read*, which a server dribbling a byte
         * at a time never trips, and an addon doing that would otherwise hold
         * a source-resolution slot indefinitely. The spec asks addons to
         * answer search in under five seconds and streams in under three; the
         * ceiling is wider than that because a TorBox-backed addon cold-caching
         * a long FLAC spends twenty to thirty seconds before it can answer at
         * all — thirty-two was the worst a real Nebula addon took, and 35 s
         * left no room once the call itself is added to the wait. The read
         * timeout is lifted above the ceiling for the same reason: that wait
         * is silence, not a slow trickle, so an inherited read timeout would
         * fire first and the ceiling here would never be reached.
         */
        internal val client: OkHttpClient by lazy {
            Http.transportClient.newBuilder()
                .followRedirects(false)
                .followSslRedirects(false)
                .readTimeout(60, TimeUnit.SECONDS)
                .callTimeout(45, TimeUnit.SECONDS)
                .build()
        }
    }
}

/** Resolve a redirect against the URL that produced it; null when unusable. */
internal fun addonRedirectTarget(currentUrl: String, location: String): String? =
    currentUrl.toHttpUrlOrNull()?.resolve(location)?.toString()

/** Credentials may only follow a redirect that stays on the same host. */
internal fun addonAuthStillAllowed(currentUrl: String, nextUrl: String): Boolean {
    val current = currentUrl.toHttpUrlOrNull() ?: return false
    val next = nextUrl.toHttpUrlOrNull() ?: return false
    return current.scheme.equals(next.scheme, ignoreCase = true) &&
        current.host.equals(next.host, ignoreCase = true) &&
        current.port == next.port
}

/**
 * Something about this addon or its URL that trying again will not fix — a
 * document that is not a manifest, an addon that cannot stream, a token that
 * is no longer accepted. Surfaced as
 * [SourceHealth.Rejected][com.lilybloom.music.data.sources.SourceHealth.Rejected],
 * with a line fit to show a user.
 */
class AddonException(message: String) : Exception(message)

/**
 * The addon is momentarily not answering — down, overloaded, rate limiting.
 * Worth keeping switched on and worth asking again on the next track, which is
 * the whole distinction
 * [SourceHealth][com.lilybloom.music.data.sources.SourceHealth] draws.
 */
class AddonUnavailable(message: String) : Exception(message)

/** The addon answered, and does not have what was asked for. A miss, not a fault. */
class AddonNotFound : Exception("Not held by this addon")
