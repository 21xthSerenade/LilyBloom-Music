package com.lilybloom.music.data.innertube

import com.lilybloom.music.auth.normalizeDataSyncId
import com.lilybloom.music.data.DebugLog as Log
import io.ktor.client.HttpClient
import io.ktor.client.call.body
import io.ktor.client.engine.okhttp.OkHttp
import io.ktor.client.plugins.HttpRequestTimeoutException
import io.ktor.client.plugins.HttpTimeout
import io.ktor.client.plugins.timeout
import io.ktor.client.plugins.contentnegotiation.ContentNegotiation
import io.ktor.client.request.HttpRequestBuilder
import io.ktor.client.request.get
import io.ktor.client.request.header
import io.ktor.client.request.parameter
import io.ktor.client.request.post
import io.ktor.client.request.setBody
import io.ktor.client.statement.bodyAsText
import io.ktor.http.ContentType
import io.ktor.http.contentType
import io.ktor.serialization.kotlinx.json.json
import com.lilybloom.music.data.model.LikeStatus
import com.lilybloom.music.data.model.PlaylistMove
import com.lilybloom.music.data.model.PlaylistPrivacy
import kotlinx.coroutines.delay
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonArrayBuilder
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.add
import kotlinx.serialization.json.addJsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonObjectBuilder
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.put
import kotlinx.serialization.json.putJsonArray
import kotlinx.serialization.json.putJsonObject
import java.io.IOException
import java.util.Base64
import java.util.Locale

/** Minimal Innertube (youtubei) client. */
object Innertube {
    /** The app's own language when the platform lets the listener pick one separately from the. */
    @Volatile
    var appLanguage: () -> String? = { null }

    val currentLocaleTag: String
        get() {
            val raw = appLanguage()?.ifEmpty { null }
                ?: Locale.getDefault().toLanguageTag().ifEmpty { "en" }
            return com.lilybloom.music.data.LocaleTags.normalizeAppTag(raw)
        }

    val currentLanguage: String
        get() = com.lilybloom.music.data.LocaleTags.ytHl(currentLocaleTag)

    val currentRegion: String
        get() = com.lilybloom.music.data.LocaleTags.ytGl(currentLocaleTag)

    /** [currentRegion] for search, where null lets YouTube place us. */
    internal val searchRegion: String?
        get() = com.lilybloom.music.data.LocaleTags.ytSearchGl(currentLocaleTag)

    internal val acceptLanguageHeader: String
        get() = com.lilybloom.music.data.LocaleTags.acceptLanguage(currentLocaleTag)


    /** Session cookie captured by the login WebView; null = browse as guest. */
    var cookie: String? = null
        set(value) {
            if (field != value) {
                scope = null
                visitorData = null
                visitorDataIsSessionBound = false
                channelOverride = null
            }
            field = value
        }

    /** Google's per-session visitor id. */
    @Volatile
    internal var visitorData: String? = null

    /** Whether [visitorData] came from the signed-in shell rather than being minted. */
    @Volatile
    internal var visitorDataIsSessionBound = false

    /** A visitor id for this session, minting one if there isn't one yet. */
    suspend fun ensureVisitorData(refresh: Boolean = false): String? {
        if (!refresh && visitorData != null) return visitorData
        runCatching { fetchVisitorData() }
            .onFailure { Log.w(TAG, "could not mint a visitor id: ${it.message}") }
            .getOrNull()
            ?.let {
                if (refresh || !visitorDataIsSessionBound) {
                    visitorData = it
                    visitorDataIsSessionBound = false
                }
            }
        return visitorData
    }


    @Volatile
    internal var scope: SessionScope? = null

    private val scopeLock = Mutex()

    /** A channel the listener picked, standing in for the shell's default. */
    class ChannelSelection(
        val pageId: String?,
        val dataSyncId: String?,
        /** Which Google account in the cookie jar the channel belongs to. */
        val authUser: String? = null,
    )

    /** The channel to act as, when the listener has said which. */
    @Volatile
    internal var channelOverride: ChannelSelection? = null

    /** Who requests are made as: the signed-in [cookie], plus the channel when one was chosen. */
    val identity: String?
        get() = cookie?.let { c -> channelOverride?.let { "$c|${it.pageId}|${it.dataSyncId}" } ?: c }

    /** Act as this channel from now on; both null goes back to the shell's default. */
    fun selectChannel(pageId: String?, dataSyncId: String?, authUser: String? = null) {
        channelOverride = if (pageId == null && dataSyncId == null) {
            null
        } else {
            ChannelSelection(pageId, dataSyncId, authUser)
        }
        Log.d(
            TAG,
            "acting as channel pageId=${pageId ?: "none"} authUser=${authUser ?: "as-is"} " +
                "(override=${channelOverride != null})",
        )
    }

    /** Takes the session scope from a page the listener was actually looking at. */
    fun adoptSessionScope(
        pageId: String?,
        dataSyncId: String?,
        authUser: String?,
        visitorData: String?,
        clientVersion: String?,
        loggedIn: Boolean,
    ) {
        val version = clientVersion ?: scope?.clientVersion
        if (!loggedIn) {
            Log.w(TAG, "captured page was signed out; not scoping requests to it")
            scope = version?.let { SessionScope(null, null, "0", it) }
            return
        }
        scope = SessionScope(
            dataSyncId = dataSyncId?.takeIf { it.isNotBlank() },
            pageId = pageId?.takeIf { it.isNotBlank() },
            authUser = authUser?.takeIf { it.isNotBlank() } ?: "0",
            clientVersion = version,
        )
        visitorData?.takeIf { it.isNotBlank() }?.let {
            this.visitorData = it
            visitorDataIsSessionBound = true
        }
        Log.d(TAG, "adopted page scope: pageId=${pageId ?: "none"} authUser=${authUser ?: "0"}")
    }


    /** The WEB_REMIX version to claim, live if the shell has been read. */
    internal val webRemixVersion: String
        get() = scope?.clientVersion ?: WEB_REMIX_VERSION

    /** Reads the session scope, once per cookie, before anything that depends on being the. */
    suspend fun ensureSessionScope() {
        val session = cookie ?: return
        if (scope != null) return
        scopeLock.withLock {
            if (scope != null || cookie != session) return
            runCatching { fetchSessionScope(session) }
                .onFailure { Log.w(TAG, "could not read the session scope: ${it.message}") }
                .getOrNull()
                ?.let { fresh ->
                    if (cookie != session) {
                        Log.d(TAG, "discarding a session scope from an account that is no longer active")
                        return@let
                    }
                    scope = fresh
                    channelOverride?.let { selected ->
                        if (selected.pageId != fresh.pageId || selected.dataSyncId != fresh.dataSyncId) {
                            Log.w(TAG, "server shell identity differs from selected profile; retaining override")
                        }
                    }
                    Log.d(
                        TAG,
                        "session scope: authUser=${fresh.authUser} " +
                            "pageId=${fresh.pageId ?: "none"} " +
                            "dataSyncId=${if (fresh.dataSyncId != null) "present" else "none"} " +
                            "cver=${fresh.clientVersion ?: WEB_REMIX_VERSION}",
                    )
                }
        }
    }

    /** Re-read request context once after an authenticated rejection. */
    suspend fun refreshSessionScope() {
        if (cookie == null) return
        scopeLock.withLock { scope = null }
        ensureSessionScope()
    }


    internal val json = Json { ignoreUnknownKeys = true }

    /**
     * The Ktor client every Innertube call goes through, rebuilt if its
     * OkHttp dispatcher executor ever dies.
     *
     * Search, Home and playback resolution all ride this one client, and a
     * shut-down dispatcher executor fails every async call with OkHttp's
     * raw "executor rejected" for the rest of the process — the app looks
     * alive, synchronous calls still work, and nothing the user taps plays
     * or searches. The dispatcher is this client's alone (see
     * [com.lilybloom.music.data.Http.isolatedDispatcher]) so no other
     * subsystem's teardown can stop it, and the getter checks it anyway:
     * a dead executor is replaced, with a fresh client on a fresh
     * dispatcher, instead of being handed out again.
     */
    @Volatile
    private var dispatcher = com.lilybloom.music.data.Http.isolatedDispatcher("innertube")

    @Volatile
    private var httpClient = buildClient(dispatcher)

    internal val client: HttpClient
        get() {
            if (!dispatcher.executorService.isShutdown) return httpClient
            synchronized(this) {
                if (dispatcher.executorService.isShutdown) {
                    Log.w(TAG, "Innertube dispatcher executor was shut down; rebuilding the client")
                    dispatcher = com.lilybloom.music.data.Http.isolatedDispatcher("innertube")
                    httpClient = buildClient(dispatcher)
                }
                return httpClient
            }
        }


    suspend fun browse(browseId: String, params: String? = null, language: String? = null): JsonObject =
        postMusic("browse", language = language) {
            put("browseId", browseId)
            params?.let { put("params", it) }
        }

    /** The same page as [browse], asked as the Android Music client. */
    suspend fun browseMobile(browseId: String, params: String? = null): JsonObject =
        postMusicAnonymous(
            endpoint = "browse",
            clientId = ANDROID_MUSIC_CLIENT_ID,
            clientName = "ANDROID_MUSIC",
            clientVersion = ANDROID_MUSIC_VERSION,
        ) {
            put("browseId", browseId)
            params?.let { put("params", it) }
        }

    /** The next page of a paged browse response — playlists and library feeds come back. */
    suspend fun browseContinuation(token: String): JsonObject = postMusic(
        endpoint = "browse",
        query = mapOf("ctoken" to token, "continuation" to token, "type" to "next"),
    ) {
        put("continuation", token)
    }

    /** Signed-in profile: display name, email/handle and avatar. */
    suspend fun accountMenu(): JsonObject = postMusic("account/account_menu") {}

    /** Every channel this session can act as, as Innertube's account switcher lists them. */
    suspend fun accountsList(): JsonObject = postMusic("account/accounts_list") {}

    /** The same list from youtube.com's own switcher, as a second route. */
    suspend fun accountSwitcher(): JsonObject = accountSwitcherImpl()

    /** The watch queue that YouTube Music would play after [videoId] — the "RDAMVM" radio mix. */
    suspend fun next(videoId: String): JsonObject = postMusic("next") {
        put("videoId", videoId)
        put("playlistId", "RDAMVM$videoId")
        put("isAudioOnly", true)
    }

    /** youtube.com's own `next` answer for [videoId]. */
    suspend fun webNext(videoId: String): JsonObject = webNextImpl(videoId)

    /** A watch queue started from a playlist rather than a track: a mix such as My Supermix. */
    suspend fun nextPlaylist(playlistId: String, videoId: String? = null, params: String? = null): JsonObject =
        postMusic("next") {
            videoId?.let { put("videoId", it) }
            put("playlistId", playlistId)
            params?.let { put("params", it) }
            put("isAudioOnly", true)
        }

    /** Timed caption transcript used as a last-resort lyrics source. */
    suspend fun transcript(videoId: String): JsonObject = postMusic("get_transcript") {
        val bytes = byteArrayOf(10, videoId.toByteArray().size.toByte()) + videoId.toByteArray()
        put("params", Base64.getEncoder().encodeToString(bytes))
    }

    suspend fun search(query: String, params: String? = null, anonymous: Boolean = true): JsonObject =
        if (anonymous) {
            postMusicAnonymous("search", region = searchRegion) {
                put("query", query)
                params?.let { put("params", it) }
            }
        } else {
            postMusic("search", region = searchRegion) {
                put("query", query)
                params?.let { put("params", it) }
            }
        }

    /** The next page of a filtered search result. */
    suspend fun searchContinuation(token: String): JsonObject = postMusic(
        endpoint = "search",
        query = mapOf("ctoken" to token, "continuation" to token, "type" to "next"),
        region = searchRegion,
    ) {
        put("continuation", token)
    }

    /** The typeahead list YouTube Music's own search box shows for a half-typed query. */
    suspend fun searchSuggestions(input: String): JsonObject =
        postMusic("music/get_search_suggestions", region = searchRegion) {
            put("input", input)
        }

    /** Live media results for the typeahead phase. */
    suspend fun searchTypeahead(query: String): JsonObject =
        postMusicAnonymous("search", region = searchRegion) {
            put("query", query)
        }

    /** The stats endpoints a player response nominates for one playback. */
    data class PlaybackTracking(
        val playbackUrl: String,
        val watchtimeUrl: String?,
        /** The ad-tracking ping real clients fire a few seconds in. */
        val atrUrl: String?,
        /** How far in [atrUrl] is due, per the response's own schedule. */
        val atrAfterSeconds: Long,
    )

    /** Player response fetched *with* the session cookie. */
    suspend fun playbackTracking(videoId: String, signatureTimestamp: Int?): PlaybackTracking? =
        playbackTrackingImpl(videoId, signatureTimestamp)


    /** The "playback started" ping real YouTube Music clients send once a track becomes. */
    suspend fun pingPlayback(baseUrl: String, cpn: String) = pingStats(baseUrl, cpn) {}

    /** The follow-up ping reporting how much of the track was actually heard. */
    suspend fun pingWatchtime(baseUrl: String, cpn: String, seconds: Long, final: Boolean = false) =
        pingStats(baseUrl, cpn) {
            parameter("st", "0")
            parameter("et", seconds.toString())
            parameter("cmt", seconds.toString())
            parameter("state", if (final) "paused" else "playing")
            if (final) parameter("final", "1")
        }

    /** The `atr` ping, fired a few seconds into a play. */
    suspend fun pingAtr(baseUrl: String, cpn: String): Int {
        if (cookie != null) ensureSessionScope()
        val session = scope
        return client.get(baseUrl) {
            parameter("cpn", cpn)
            statsHeaders(session)
        }.status.value
    }


    /** A write attempted without a session; the caller has a sign-in prompt to show. */
    class NotSignedInException : IllegalStateException("Sign in to YouTube Music to do that")


    /** Thumbs up / down / neither, for [videoId]. */
    suspend fun rate(videoId: String, status: LikeStatus) {
        requireSession()
        val endpoint = when (status) {
            LikeStatus.LIKE -> "like/like"
            LikeStatus.DISLIKE -> "like/dislike"
            LikeStatus.INDIFFERENT -> "like/removelike"
        }
        val response = postMusic(endpoint) {
            putJsonObject("target") { put("videoId", videoId) }
        }
        response["error"]?.let { error ->
            val message = error.jsonObject["message"]?.jsonPrimitive?.contentOrNull
            error("YouTube Music refused the rating: ${message ?: error}")
        }
        Log.d(TAG, "$endpoint $videoId -> ${findString(response, "text") ?: "no confirmation"}")
    }

    /** Saves an album or playlist to the library, or takes it back out. */
    suspend fun ratePlaylist(playlistId: String, saved: Boolean) {
        requireSession()
        val endpoint = if (saved) "like/like" else "like/removelike"
        val response = postMusic(endpoint) {
            putJsonObject("target") { put("playlistId", playlistId) }
        }
        response["error"]?.let { error ->
            val message = error.jsonObject["message"]?.jsonPrimitive?.contentOrNull
            error("YouTube Music refused the change: ${message ?: error}")
        }
        Log.d(TAG, "$endpoint $playlistId -> ${findString(response, "text") ?: "no confirmation"}")
    }

    /** Subscribes to an artist's channel, or unsubscribes from it. */
    suspend fun setSubscribed(channelId: String, subscribed: Boolean) {
        requireSession()
        val endpoint = if (subscribed) "subscription/subscribe" else "subscription/unsubscribe"
        val response = postMusic(endpoint) {
            putJsonArray("channelIds") { add(channelId) }
        }
        response["error"]?.let { error ->
            val message = error.jsonObject["message"]?.jsonPrimitive?.contentOrNull
            error("YouTube Music refused the change: ${message ?: error}")
        }
        Log.d(TAG, "$endpoint $channelId -> ${findString(response, "text") ?: "no confirmation"}")
    }

    /** Adds or removes a track from the library, using a token minted by YouTube for exactly. */
    suspend fun sendFeedback(token: String) {
        requireSession()
        postMusic("feedback") {
            putJsonArray("feedbackTokens") { add(token) }
        }
    }

    /** Creates a playlist and returns its id. */
    suspend fun createPlaylist(
        title: String,
        privacy: PlaylistPrivacy,
        description: String? = null,
        videoIds: List<String> = emptyList(),
    ): String {
        requireSession()
        val response = postMusic("playlist/create") {
            put("title", title)
            put("description", description.orEmpty())
            put("privacyStatus", privacy.apiValue)
            if (videoIds.isNotEmpty()) {
                putJsonArray("videoIds") { videoIds.forEach { add(it) } }
            }
        }
        return response["playlistId"]?.jsonPrimitive?.contentOrNull
            ?: findString(response, "playlistId")
            ?: error("playlist created but no id came back")
    }

    suspend fun deletePlaylist(playlistId: String) {
        requireSession()
        postMusic("playlist/delete") { put("playlistId", playlistId.removePrefix("VL")) }
    }


    /** Adds tracks to a playlist, and reports the per-entry id each one landed under. */
    suspend fun addToPlaylist(playlistId: String, videoIds: List<String>): Map<String, String> {
        val response = editPlaylist(playlistId) {
            videoIds.forEach { videoId ->
                addJsonObject {
                    put("action", "ACTION_ADD_VIDEO")
                    put("addedVideoId", videoId)
                }
            }
        }
        return (response["playlistEditResults"] as? JsonArray)
            .orEmpty()
            .mapNotNull { result ->
                val added = (result as? JsonObject)
                    ?.get("playlistEditVideoAddedResultData") as? JsonObject
                    ?: return@mapNotNull null
                val videoId = (added["videoId"] as? JsonPrimitive)?.contentOrNull
                    ?: return@mapNotNull null
                val setVideoId = (added["setVideoId"] as? JsonPrimitive)?.contentOrNull
                    ?: return@mapNotNull null
                videoId to setVideoId
            }
            .toMap()
    }

    /** Removes entries from a playlist. */
    suspend fun removeFromPlaylist(playlistId: String, entries: List<Pair<String, String>>) {
        editPlaylist(playlistId) {
            entries.forEach { (setVideoId, videoId) ->
                addJsonObject {
                    put("action", "ACTION_REMOVE_VIDEO")
                    put("setVideoId", setVideoId)
                    put("removedVideoId", videoId)
                }
            }
        }
    }

    /** Rearranges a playlist, one [PlaylistMove] after another in the order given. */
    suspend fun movePlaylistItems(playlistId: String, moves: List<PlaylistMove>) {
        if (moves.isEmpty()) return
        editPlaylist(playlistId) {
            moves.forEach { move ->
                addJsonObject {
                    put("action", "ACTION_MOVE_VIDEO_BEFORE")
                    put("setVideoId", move.setVideoId)
                    move.before?.let { put("movedSetVideoIdSuccessor", it) }
                }
            }
        }
    }

    suspend fun renamePlaylist(playlistId: String, title: String) {
        editPlaylist(playlistId) {
            addJsonObject {
                put("action", "ACTION_SET_PLAYLIST_NAME")
                put("playlistName", title)
            }
        }
    }

    /** A fresh client-playback-nonce, identifying one play of one track. */
    fun newCpn(): String = (1..16).map { CPN_ALPHABET.random() }.joinToString("")


}
