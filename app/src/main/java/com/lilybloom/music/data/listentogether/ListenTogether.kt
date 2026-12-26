package com.lilybloom.music.data.listentogether

import android.content.Context
import android.os.SystemClock
import android.content.SharedPreferences
import android.net.ConnectivityManager
import android.net.Network
import com.lilybloom.music.BuildConfig
import com.lilybloom.music.auth.EncryptedPrefs
import com.lilybloom.music.data.Http
import com.lilybloom.music.data.DebugLog as Log
import com.lilybloom.music.data.settings.AppSettings
import io.ktor.client.HttpClient
import io.ktor.client.call.body
import io.ktor.client.engine.okhttp.OkHttp
import io.ktor.client.plugins.HttpTimeout
import io.ktor.client.plugins.contentnegotiation.ContentNegotiation
import io.ktor.client.plugins.timeout
import io.ktor.client.plugins.websocket.DefaultClientWebSocketSession
import io.ktor.client.plugins.websocket.WebSockets
import io.ktor.client.request.get
import io.ktor.client.request.header
import io.ktor.client.request.post
import io.ktor.client.request.setBody
import io.ktor.client.statement.HttpResponse
import io.ktor.client.statement.bodyAsText
import io.ktor.http.ContentType
import io.ktor.http.contentType
import io.ktor.http.isSuccess
import io.ktor.serialization.kotlinx.json.json
import io.ktor.websocket.Frame
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.serialization.builtins.serializer
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.async
import java.util.concurrent.TimeUnit

/**
 * Listen together: one unlimited party room with shared playback and chat.
 *
 * Chat and activity state lives in [PartyChatStore], identity and kick-block
 * state in [PartyIdentityStore], and the pure server and health rules in
 * ListenTogetherServerState.kt, party lifecycle in
 * ListenTogetherParty.kt, playback and chat controls in
 * ListenTogetherControls.kt, and the socket loop and frame handling in
 * ListenTogetherSocket.kt, as extensions over the session state held
 * here. The nested public types stay nested because callers name
 * them as ListenTogether.State and friends.
 */
object ListenTogether {

    enum class Connection { OFFLINE, CONNECTING, LIVE }

    data class State(
        val code: String? = null,
        val you: PartyMember? = null,
        val members: List<PartyMember> = emptyList(),
        /** Zero means the room has no member limit. */
        val maxMembers: Int = 0,
        /** @see controlsLocked */
        val hostOnlyControl: Boolean = false,
        val playback: PartyPlayback = PartyPlayback(),
        /** Held separately from [playback] because it arrives separately. */
        val queue: PartyQueue = PartyQueue(),
        val connection: Connection = Connection.OFFLINE,
        /** False until the first round trip; the playhead is a guess until then. */
        val clockSynced: Boolean = false,
        val roundTripMs: Long = 0,
        /** The last thing that went wrong, for the screen to show. */
        val error: String? = null,
    ) {
        val inParty: Boolean get() = code != null
        val isFull: Boolean get() = maxMembers > 0 && members.size >= maxMembers

        /** Whether this device may not drive the music. */
        val controlsLocked: Boolean
            get() = inParty && hostOnlyControl && you?.isHost != true && you?.isCoHost != true
    }

    /** A refusal from the server, carrying the machine-readable half. */
    class PartyException(val code: String, message: String, val statusCode: Int? = null) : Exception(message)

    sealed interface SwitchPartyResult {
        data class Success(val partyCode: String) : SwitchPartyResult
        data class TargetFailedRecovered(val partyCode: String, val targetError: String) : SwitchPartyResult
        data class TargetFailedNoParty(val targetError: String) : SwitchPartyResult
    }

    internal val json = Json {
        ignoreUnknownKeys = true
        encodeDefaults = true
        explicitNulls = false
    }

    internal val http = HttpClient(OkHttp) {
        engine {
            preconfigured = Http.transportClient.newBuilder()
                .dispatcher(Http.isolatedDispatcher("listen-together"))
                .readTimeout(0, TimeUnit.MILLISECONDS)
                .connectTimeout(15, TimeUnit.SECONDS)
                .pingInterval(20, TimeUnit.SECONDS)
                .retryOnConnectionFailure(true)
                .build()
        }
        install(ContentNegotiation) { json(json) }
        install(HttpTimeout)
        install(WebSockets)
        expectSuccess = false
    }

    internal val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    internal val clock = ServerClock(SystemClock::elapsedRealtime)
    internal val switchMutex = Mutex()

    internal val _state = MutableStateFlow(State())
    val state: StateFlow<State> = _state.asStateFlow()

    internal val chat = PartyChatStore { _state.value.you?.memberId }

    /** Last 100 actions for this app session only. */
    val activity: StateFlow<List<PartyActivity>> = chat.activity

    /** The room chat for the current party, oldest first. */
    val chatMessages: StateFlow<List<PartyChatMessage>> = chat.chatMessages

    val pinnedChatMessageId: StateFlow<String?> = chat.pinnedChatMessageId

    val typingNames: StateFlow<List<String>> = chat.typingNames

    private val _localTrackDurationMs = MutableStateFlow(0L)
    /** Duration of the party track as this device's player knows it. */
    val localTrackDurationMs: StateFlow<Long> = _localTrackDurationMs.asStateFlow()

    fun reportLocalTrackDuration(videoId: String?, durationMs: Long) {
        if (videoId != null && videoId == _state.value.playback.track?.videoId && durationMs > 0L) {
            _localTrackDurationMs.value = durationMs
        }
    }

    val unreadChatCount: StateFlow<Int> = chat.unreadChatCount

    fun setChatVisible(visible: Boolean) = chat.setChatVisible(visible)

    fun markChatRead() = chat.markChatRead()

    /** A server the user has pointed this install at instead of the built-in one. */
    fun parseAndNormalizeServerUrl(raw: String): ServerUrlValidationResult =
        parseAndNormalizePartyServerUrl(raw)

    internal val _customServer = MutableStateFlow("")
    val customServerUrl: StateFlow<String> = _customServer.asStateFlow()

    /** The default party server this build ships pointed at. */
    val defaultServer: String = when (val res = parseAndNormalizeServerUrl(BuildConfig.LISTEN_TOGETHER_SERVER)) {
        is ServerUrlValidationResult.Valid -> res.normalizedUrl
        is ServerUrlValidationResult.Invalid -> error("Invalid BuildConfig.LISTEN_TOGETHER_SERVER: ${BuildConfig.LISTEN_TOGETHER_SERVER}")
    }

    /** The dynamic server currently determined to be healthy and available for IDLE operations. */
    private val _effectiveIdleServer = MutableStateFlow(defaultServer)
    fun effectiveIdleServerBase(): String = _effectiveIdleServer.value

    /** The server a party switch should target when the invite itself does not name one. */
    fun resolveSwitchTarget(
        inviteServer: String?,
        customServer: String,
        idleServer: String = effectiveIdleServerBase(),
    ): String = inviteServer ?: customServer.ifBlank { idleServer }

    /** The actual server hosting the active party session. */
    @Volatile
    internal var activePartyServerBase: String? = null
    fun activePartyServerBase(): String? = activePartyServerBase

    /** The invite URL for a code, pointing at whichever server holds the party. */
    fun inviteLink(code: String): String {
        val host = activePartyServerBase()
        return if (host == null || host == defaultServer) JamInviteLink.url(code, null) else JamInviteLink.url(code, host)
    }

    /** Whether idle operations are currently falling back to the default server. */
    val isUsingDefaultFallback: Boolean
        get() {
            val configured = _customServer.value
            return configured.isNotBlank() &&
                effectiveIdleServerBase() == defaultServer &&
                configured != defaultServer
        }

    /** Whether a party can be reached at all — a built-in or a custom address. */
    val hasServer: Boolean get() = effectiveIdleServerBase().isNotBlank()

    enum class Health { UNKNOWN, CHECKING, ONLINE, OFFLINE }

    data class ServerStatus(
        val health: Health = Health.UNKNOWN,
        val latencyMs: Long = 0,
        val isFallback: Boolean = false,
    )

    private val _serverConnectionState = MutableStateFlow<ServerConnectionState>(ServerConnectionState.Checking)
    val serverConnectionState: StateFlow<ServerConnectionState> = _serverConnectionState.asStateFlow()

    private val _serverStatus = MutableStateFlow(ServerStatus())
    val serverStatus: StateFlow<ServerStatus> = _serverStatus.asStateFlow()

    fun isEligibleForFallback(error: Throwable): Boolean =
        isEligibleForPartyFallback(error)

    const val CUSTOM_SERVER_TIMEOUT_MS = 6_000L
    const val DEFAULT_SERVER_TIMEOUT_MS = 30_000L

    private var isScreenActive: Boolean = false
    private var healthMonitorJob: Job? = null
    private var lastHealthProbeMs = 0L
    private val resolutionMutex = Mutex()
    private var activeResolutionJob: Job? = null
    private var resolutionGeneration = 0L

    fun setScreenActive(active: Boolean) {
        isScreenActive = active
        if (active && !shouldSkipIdleProbe(
                screenActive = true,
                connectionLive = _state.value.connection == Connection.LIVE,
                inParty = _state.value.code != null,
                metered = runCatching { AppSettings.meteredConnection.value }.getOrNull(),
            )
        ) {
            refreshServerHealth(showChecking = false)
        }
    }

    /** Whether the periodic idle health poll should be skipped. */
    internal fun shouldSkipIdleProbe(
        screenActive: Boolean,
        connectionLive: Boolean,
        inParty: Boolean,
        metered: Boolean?,
    ): Boolean = shouldSkipPartyIdleProbe(screenActive, connectionLive, inParty, metered)

    private fun startHealthMonitor() {
        healthMonitorJob?.cancel()
        healthMonitorJob = scope.launch {
            while (isActive) {
                delay(HEALTH_POLL_INTERVAL_MS)
                val snapshot = _state.value
                if (!shouldSkipIdleProbe(
                        screenActive = isScreenActive,
                        connectionLive = snapshot.connection == Connection.LIVE,
                        inParty = snapshot.code != null,
                        metered = runCatching { AppSettings.meteredConnection.value }.getOrNull(),
                    )
                ) {
                    refreshServerHealth(showChecking = false)
                }
            }
        }
    }

    suspend fun resolveServerConnection(
        customServer: String,
        defaultServer: String,
        probeCustom: suspend () -> ProbeResult,
        probeDefault: suspend () -> ProbeResult,
    ): Pair<String, ServerConnectionState> =
        resolvePartyServerConnection(customServer, defaultServer, probeCustom, probeDefault)

    private suspend fun resolveServerConnectionSerialized(
        showChecking: Boolean = false,
        targetGeneration: Long? = null,
    ): ServerConnectionState {
        if (showChecking) {
            resolutionMutex.withLock {
                if (targetGeneration == null || targetGeneration == resolutionGeneration) {
                    _serverConnectionState.value = ServerConnectionState.Checking
                    _serverStatus.value = ServerStatus(Health.CHECKING)
                }
            }
        }

        val custom = _customServer.value
        val (effectiveServer, state) = resolveServerConnection(
            customServer = custom,
            defaultServer = defaultServer,
            probeCustom = { probeHealthWithLatency(custom, CUSTOM_SERVER_TIMEOUT_MS) },
            probeDefault = { probeHealthWithLatency(defaultServer, DEFAULT_SERVER_TIMEOUT_MS) },
        )

        resolutionMutex.withLock {
            if (targetGeneration == null || targetGeneration == resolutionGeneration) {
                _effectiveIdleServer.value = effectiveServer
                _serverConnectionState.value = state
                _serverStatus.value = ServerStatus(
                    health = state.health,
                    latencyMs = state.latencyMs ?: 0L,
                    isFallback = state.isFallback,
                )
            }
        }
        return state
    }

    fun refreshServerHealth(showChecking: Boolean = false) {
        val now = clock.nowMs()
        if (!showChecking && now - lastHealthProbeMs < HEALTH_MIN_GAP_MS) return
        lastHealthProbeMs = now
        scope.launch {
            val (job, _) = resolutionMutex.withLock {
                activeResolutionJob?.cancel()
                val nextGen = ++resolutionGeneration
                val newJob = scope.async(start = CoroutineStart.LAZY) {
                    resolveServerConnectionSerialized(showChecking = showChecking, targetGeneration = nextGen)
                }
                activeResolutionJob = newJob
                Pair(newJob, nextGen)
            }
            job.start()
        }
    }

    suspend fun probeHealthWithLatency(serverUrl: String, timeoutMs: Long): ProbeResult {
        val raw = resolveHttpBase(serverUrl)
        if (raw.isBlank()) return ProbeResult(isOnline = false, latencyMs = 0L)
        val start = clock.nowMs()
        val isOnline = runCatching {
            val response = http.get("$raw/healthz") {
                timeout { requestTimeoutMillis = timeoutMs }
            }
            if (!response.status.isSuccess()) return@runCatching false
            val body = runCatching { response.bodyAsText() }.getOrDefault("")
            body.contains("\"ok\":true")
        }.getOrElse {
            Log.w(TAG, "health check failed for ${redact(raw)}: ${redact(it.message)}")
            false
        }
        val elapsed = clock.nowMs() - start
        return ProbeResult(isOnline = isOnline, latencyMs = if (isOnline) elapsed.coerceAtLeast(0L) else 0L)
    }

    private suspend fun probeHealth(baseUrl: String): Boolean =
        probeHealthWithLatency(baseUrl, HEALTH_TIMEOUT_MS).isOnline

    data class HealthResolution(
        val resolvedServer: String,
        val health: Health,
        val isFallback: Boolean,
    )

    suspend fun computeHealthResolution(
        customServer: String,
        probeCustom: suspend () -> Boolean,
        probeDefault: suspend () -> Boolean,
    ): HealthResolution =
        computePartyHealthResolution(customServer, defaultServer, probeCustom, probeDefault)

    internal lateinit var prefs: SharedPreferences
    internal lateinit var appContext: Context
    internal var token: String? = null

    /** The party token is a bearer credential — presenting it is what rejoins a membership now. */
    private fun readStoredToken(): String? {
        val legacy = prefs.getString(KEY_TOKEN, null)
        val secure = EncryptedPrefs.openSecure(appContext, SECRET_PREFS)
        if (legacy != null) {
            prefs.edit().remove(KEY_TOKEN).apply()
            secure?.edit()?.putString(KEY_TOKEN, legacy)?.apply()
            return legacy
        }
        return secure?.getString(KEY_TOKEN, null)
    }

    internal fun writeStoredToken(value: String?) {
        val secure = EncryptedPrefs.openSecure(appContext, SECRET_PREFS) ?: return
        if (value == null) {
            secure.edit().remove(KEY_TOKEN).apply()
        } else if (!secure.edit().putString(KEY_TOKEN, value).commit()) {
            Log.w(TAG, "could not store the party token")
        }
    }

    @Volatile
    internal var session: DefaultClientWebSocketSession? = null
    internal var socketJob: Job? = null
    internal val sendMutex = Mutex()
    @Volatile internal var socketGeneration = 0L

    fun init(context: Context) {
        appContext = context.applicationContext
        prefs = context.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        val rawSaved = prefs.getString(KEY_SERVER, null)?.trim().orEmpty()
        val normalizedSaved = when (val res = parseAndNormalizeServerUrl(rawSaved)) {
            is ServerUrlValidationResult.Valid -> res.normalizedUrl
            is ServerUrlValidationResult.Invalid -> ""
        }
        _customServer.value = normalizedSaved
        _effectiveIdleServer.value = if (normalizedSaved.isNotBlank()) {
            normalizedSaved
        } else {
            defaultServer
        }

        val code = prefs.getString(KEY_CODE, null)
        val saved = readStoredToken()
        prefs.edit().remove(KEY_CODE).apply()
        writeStoredToken(null)
        if (!code.isNullOrBlank() && !saved.isNullOrBlank()) {
            releaseStaleSlot(code, saved)
        }

        val manager = context.getSystemService(ConnectivityManager::class.java)
        if (manager != null) {
            runCatching {
                manager.registerDefaultNetworkCallback(
                    object : ConnectivityManager.NetworkCallback() {
                        override fun onAvailable(network: Network) {
                            val snapshot = _state.value
                            if (!shouldSkipIdleProbe(
                                    screenActive = isScreenActive,
                                    connectionLive = snapshot.connection == Connection.LIVE,
                                    inParty = snapshot.code != null,
                                    metered = runCatching { AppSettings.meteredConnection.value }.getOrNull(),
                                )
                            ) {
                                refreshServerHealth(showChecking = false)
                            }
                        }
                        override fun onLost(network: Network) {
                            _serverConnectionState.value = ServerConnectionState.Offline
                            _serverStatus.value = ServerStatus(Health.OFFLINE)
                        }
                    }
                )
            }
        }

        startHealthMonitor()
        refreshServerHealth(showChecking = true)
    }

    /** Hands a previous process's slot back, so the others see them leave now rather than when. */
    internal fun releaseStaleSlotOnServer(serverBase: String, code: String, held: String) {
        if (serverBase.isBlank() || code.isBlank() || held.isBlank()) return
        scope.launch {
            runCatching {
                http.post("$serverBase/api/parties/$code/leave") {
                    header("Authorization", "Bearer $held")
                }
            }.onFailure { failure ->
                Log.i(TAG, "stale party slot left to the server's grace: ${redact(failure.message)}")
            }
        }
    }

    private fun releaseStaleSlot(code: String, held: String) {
        val server = activePartyServerBase ?: resolveHttpBase(effectiveIdleServerBase())
        releaseStaleSlotOnServer(server, code, held)
    }

    /** Points this install at another server, or back at the default one if blank. */
    suspend fun setCustomServerUrl(normalizedUrl: String): ServerConnectionState {
        require(parseAndNormalizeServerUrl(normalizedUrl) == ServerUrlValidationResult.Valid(normalizedUrl)) {
            "setCustomServerUrl accepts only canonical URLs produced by parseAndNormalizeServerUrl"
        }

        prefs.edit().putString(KEY_SERVER, normalizedUrl).apply()
        _customServer.value = normalizedUrl

        val (job, _) = resolutionMutex.withLock {
            activeResolutionJob?.cancel()
            val nextGen = ++resolutionGeneration
            val newJob = scope.async(start = CoroutineStart.LAZY) {
                resolveServerConnectionSerialized(showChecking = true, targetGeneration = nextGen)
            }
            activeResolutionJob = newJob
            Pair(newJob, nextGen)
        }
        job.start()
        return job.await()
    }

    /** Whether this device has an account it can jam as. */
    fun canJoin(): Boolean = identity() != null

    fun nickname(): String = prefs.getString(KEY_NICKNAME, null).orEmpty()

    fun setNickname(value: String) {
        prefs.edit().putString(KEY_NICKNAME, value.trim().take(80)).apply()
    }

    /** Opens the socket for a membership that was restored from storage. */
    fun ensureConnected() {
        if (_state.value.code == null || token == null) return
        if (socketJob?.isActive == true) return
        connect()
    }

    suspend fun createParty(nickname: String = nickname()): Result<String> = createPartyImpl(nickname)

    /** Joins a party from the currently active server. */
    suspend fun joinParty(code: String, nickname: String = nickname()): Result<String> =
        joinPartyImpl(code, nickname)

    /** Transactionally transitions to an invite target. */
    suspend fun switchPartyWithRecovery(
        targetCustomServer: String,
        targetCode: String,
        nickname: String = nickname(),
    ): SwitchPartyResult = switchPartyWithRecoveryImpl(targetCustomServer, targetCode, nickname)

    /** Give up this device's slot. */
    suspend fun leaveParty() = leavePartyImpl()

    fun play(positionMs: Long? = null) = playImpl(positionMs)

    fun pause(positionMs: Long? = null) = pauseImpl(positionMs)

    fun seek(positionMs: Long) = seekImpl(positionMs)

    fun next() = nextImpl()

    fun previous() = previousImpl()

    fun setTrack(track: PartyTrack, positionMs: Long = 0, isPlaying: Boolean = true) = setTrackImpl(track, positionMs, isPlaying)

    fun setQueue(queue: List<PartyTrack>, index: Int) = setQueueImpl(queue, index)

    fun queueAdd(tracks: List<PartyTrack>, playNext: Boolean = false) = queueAddImpl(tracks, playNext)

    fun queueRemove(videoId: String, index: Int? = null) = queueRemoveImpl(videoId, index)

    fun queueClear() = queueClearImpl()

    fun queueMove(fromIndex: Int, toIndex: Int, videoId: String? = null) = queueMoveImpl(fromIndex, toIndex, videoId)

    fun sendChat(text: String, replyToId: String? = null) = sendChatImpl(text, replyToId)

    fun deleteChat(messageId: String) = deleteChatImpl(messageId)

    fun reactToChat(messageId: String, emoji: String) = reactToChatImpl(messageId, emoji)

    fun sendChatTyping() = sendChatTypingImpl()

    fun pinChat(messageId: String, pinned: Boolean) = pinChatImpl(messageId, pinned)

    fun setChatMuted(memberId: String, muted: Boolean) = setChatMutedImpl(memberId, muted)

    fun kick(memberId: String) = kickImpl(memberId)

    fun setCoHost(memberId: String, enabled: Boolean) = setCoHostImpl(memberId, enabled)

    fun setAutoplay(enabled: Boolean) = setAutoplayImpl(enabled)

    fun shuffleQueue() = shuffleQueueImpl()

    fun setRepeat(mode: String) = setRepeatImpl(mode)

    fun voteSkip() = voteSkipImpl()

    fun sendChatImage(imageDataUrl: String, caption: String = "", replyToId: String? = null) = sendChatImageImpl(imageDataUrl, caption, replyToId)

    /** Host only, and refused by the server from anybody else. @see State.controlsLocked */
    fun setHostOnlyControl(enabled: Boolean) = setHostOnlyControlImpl(enabled)

    /** A resume this device has accepted but is not allowed to perform yet. */
    private val _awaitingStart = MutableStateFlow(false)
    val awaitingStart: StateFlow<Boolean> = _awaitingStart.asStateFlow()

    /** @see awaitingStart */
    fun setAwaitingStart(value: Boolean) {
        _awaitingStart.value = value
    }

    /** Where this device should be in the current track, right now. */
    fun partyPositionMs(): Long? {
        val playback = _state.value.playback
        val track = playback.track ?: return null
        if (!playback.isPlaying) return playback.positionMs
        val serverNow = clock.serverNowMs() ?: return playback.effectivePositionMs
        val elapsed = (serverNow - playback.anchorMs).coerceAtLeast(0)
        val position = playback.positionMs + elapsed
        val duration = track.durationMs
        return if (duration != null) minOf(position, duration) else position
    }

    /** How far in the future the party's next resume is scheduled. */
    fun msUntilStart(): Long {
        val playback = _state.value.playback
        if (!playback.isPlaying) return 0
        val serverNow = clock.serverNowMs() ?: return 0
        return (playback.anchorMs - serverNow).coerceAtLeast(0)
    }

    internal fun connect() = connectImpl()

    /** A burst on arrival, then a slow trickle. */
    internal suspend fun DefaultClientWebSocketSession.pingLoop() {
        repeat(4) {
            ping()
            delay(300)
        }
        while (true) {
            delay(PING_INTERVAL_MS)
            ping()
        }
    }

    private suspend fun DefaultClientWebSocketSession.ping() {
        val sentAt = clock.nowMs()
        val frame = buildJsonObject {
            put("type", "ping")
            put("clientMs", sentAt)
        }
        runCatching { send(Frame.Text(frame.toString())) }
    }

    /** Tells the server where this device actually is. */
    internal suspend fun DefaultClientWebSocketSession.reportLoop() {
        while (true) {
            delay(REPORT_INTERVAL_MS)
            val position = partyPositionMs() ?: continue
            val frame = buildJsonObject {
                put("type", "report")
                put("positionMs", position)
                put("isPlaying", _state.value.playback.isPlaying)
            }
            runCatching { send(Frame.Text(frame.toString())) }
        }
    }

    internal val identityStore = PartyIdentityStore(
        json = json,
        prefsProvider = { prefs },
        appContextProvider = { appContext },
    )

    /** Who this device is jamming as, or null if it cannot. */
    internal fun identity(
        nickname: String = nickname(),
        serverBase: String = activePartyServerBase ?: resolveHttpBase(effectiveIdleServerBase()),
    ): PartyIdentity? = identityStore.identity(nickname, serverBase)

    /** The picture the rest of the party will see against this device's name. */
    fun myAvatarUrl(): String? = identity()?.avatar

    /** Who is in a party, before committing a slot to it. */
    suspend fun previewParty(code: String, server: String? = null): Result<PartyPreview> {
        val cleaned = code.filter { it.isLetterOrDigit() }.uppercase()
        if (cleaned.length != CODE_LENGTH) {
            return Result.failure(PartyException("bad_code", "A party code is six letters or digits."))
        }
        return runCatching {
            identityStore.refuseIfRecentlyKicked(cleaned)
            val base = resolveHttpBase(server ?: effectiveIdleServerBase())
            if (base.isBlank()) throw PartyException("no_server", "Set the party server address first.")
            val response = http.get("$base/api/parties/$cleaned/preview")
            if (!response.status.isSuccess()) {
                val problem = response.toPartyException()
                if (problem.statusCode == 404 && problem.code == "http_404") {
                    return@runCatching PartyPreview(code = cleaned)
                }
                throw problem
            }
            response.body<PartyPreview>()
        }.onFailure {
            Log.w(TAG, "could not look up a party: ${redact(it.message)}")
        }
    }

    /** The token this device was issued for [code], when it is still the party on screen. */
    internal fun storedTokenFor(code: String): String? {
        if (prefs.getString(KEY_CODE, null) != code) return null
        return token?.takeIf { it.isNotBlank() }
            ?: readStoredToken()?.takeIf { it.isNotBlank() }
    }

    internal suspend fun post(
        url: String,
        body: JoinRequest,
        rejoinToken: String? = null,
    ): PartyMembership {

        val response = http.post(url) {
            contentType(ContentType.Application.Json)
            if (rejoinToken != null) header("Authorization", "Bearer $rejoinToken")
            setBody(body)
        }
        if (!response.status.isSuccess()) throw response.toPartyException()
        return response.body()
    }

    private suspend fun HttpResponse.toPartyException(): PartyException {
        val body = runCatching { bodyAsText() }.getOrDefault("")
        val parsed = runCatching { json.decodeFromString(ApiError.serializer(), body) }.getOrNull()
        return PartyException(
            code = parsed?.code.orEmpty().ifBlank { "http_${status.value}" },
            message = parsed?.message?.takeIf { it.isNotBlank() }
                ?: if (status.value == 422) "This account can't be used to jam."
                else "The party server said ${status.value}.",
            statusCode = status.value,
        )
    }

    fun normalizeServerBase(value: String): String = normalizePartyServerBase(value)

    /** Resolves the given custom server (or default server if blank) to a fully qualified HTTP. */
    internal fun resolveHttpBase(server: String): String =
        resolvePartyHttpBase(server, defaultServer)

    /** A message with every server address taken out of it. */
    internal fun redact(text: String?): String = redactPartyServerAddresses(
        text,
        listOfNotNull(defaultServer, _customServer.value, activePartyServerBase),
    )

    internal fun wsBase(): String {
        val base = activePartyServerBase ?: effectiveIdleServerBase()
        return resolveHttpBase(base)
            .replaceFirst("https://", "wss://")
            .replaceFirst("http://", "ws://")
    }

    const val CODE_LENGTH = 6

    internal const val TAG = "ListenTogether"
    private const val PREFS = "lilybloom_listen_together"
    private const val KEY_SERVER = "server_url"

    internal const val KEY_CODE = "party_code"
    private const val KEY_TOKEN = "party_token"
    private const val SECRET_PREFS = "lilybloom_party_secret"
    private const val KEY_NICKNAME = "party_nickname"

    private const val PING_INTERVAL_MS = 15_000L
    private const val HEALTH_POLL_INTERVAL_MS = 10_000L
    private const val HEALTH_MIN_GAP_MS = 5_000L
    private const val REPORT_INTERVAL_MS = 10_000L
    private const val HEALTH_TIMEOUT_MS = 45_000L
}
