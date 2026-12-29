package com.lilybloom.music.data.listentogether

import android.content.Context
import android.os.SystemClock
import android.content.SharedPreferences
import com.lilybloom.music.BuildConfig
import com.lilybloom.music.auth.EncryptedPrefs
import com.lilybloom.music.data.Http
import com.lilybloom.music.data.DebugLog as Log
import io.ktor.client.HttpClient
import io.ktor.client.call.body
import io.ktor.client.engine.okhttp.OkHttp
import io.ktor.client.plugins.HttpTimeout
import io.ktor.client.plugins.contentnegotiation.ContentNegotiation
import io.ktor.client.plugins.websocket.DefaultClientWebSocketSession
import io.ktor.client.plugins.websocket.WebSockets
import io.ktor.client.request.get
import io.ktor.client.request.post
import io.ktor.client.statement.HttpResponse
import io.ktor.serialization.kotlinx.json.json
import io.ktor.websocket.Frame
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.sync.Mutex
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import java.util.concurrent.TimeUnit

/**
 * Listen together: one party room with a server-set member limit with shared playback and chat.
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
        val maxMembers: Int = 30,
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

    internal val _localTrackDurationMs = MutableStateFlow(0L)
    /** Duration of the party track as this device's player knows it. */
    val localTrackDurationMs: StateFlow<Long> = _localTrackDurationMs.asStateFlow()

    fun reportLocalTrackDuration(videoId: String?, durationMs: Long) =
        reportLocalTrackDurationImpl(videoId, durationMs)

    val unreadChatCount: StateFlow<Int> = chat.unreadChatCount

    fun setChatVisible(visible: Boolean) = chat.setChatVisible(visible)

    fun markChatRead() = chat.markChatRead()

    /** A server the user has pointed this install at instead of the built-in one. */
    fun parseAndNormalizeServerUrl(raw: String): ServerUrlValidationResult =
        parseAndNormalizeServerUrlImpl(raw)

    internal val _customServer = MutableStateFlow("")
    val customServerUrl: StateFlow<String> = _customServer.asStateFlow()

    /** The local LilyBloom name chosen on the welcome page. */
    internal val _nickname = MutableStateFlow("")
    val nicknameFlow: StateFlow<String> = _nickname.asStateFlow()

    /** The default party server this build ships pointed at. */
    val defaultServer: String = when (val res = parseAndNormalizeServerUrl(BuildConfig.LISTEN_TOGETHER_SERVER)) {
        is ServerUrlValidationResult.Valid -> res.normalizedUrl
        is ServerUrlValidationResult.Invalid -> error("Invalid BuildConfig.LISTEN_TOGETHER_SERVER: ${BuildConfig.LISTEN_TOGETHER_SERVER}")
    }

    /** The dynamic server currently determined to be healthy and available for IDLE operations. */
    internal val _effectiveIdleServer = MutableStateFlow(defaultServer)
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
    fun inviteLink(code: String): String = inviteLinkImpl(code)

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

    internal val _serverConnectionState = MutableStateFlow<ServerConnectionState>(ServerConnectionState.Checking)
    val serverConnectionState: StateFlow<ServerConnectionState> = _serverConnectionState.asStateFlow()

    internal val _serverStatus = MutableStateFlow(ServerStatus())
    val serverStatus: StateFlow<ServerStatus> = _serverStatus.asStateFlow()

    fun isEligibleForFallback(error: Throwable): Boolean = isEligibleForFallbackImpl(error)

    const val CUSTOM_SERVER_TIMEOUT_MS = 6_000L
    const val DEFAULT_SERVER_TIMEOUT_MS = 30_000L

    internal var isScreenActive: Boolean = false
    internal var healthMonitorJob: Job? = null
    internal var lastHealthProbeMs = 0L
    internal val resolutionMutex = Mutex()
    internal var activeResolutionJob: Job? = null
    internal var resolutionGeneration = 0L

    fun setScreenActive(active: Boolean) = setScreenActiveImpl(active)

    /** Whether the periodic idle health poll should be skipped. */
    internal fun shouldSkipIdleProbe(
        screenActive: Boolean,
        connectionLive: Boolean,
        inParty: Boolean,
        metered: Boolean?,
    ): Boolean = shouldSkipIdleProbeImpl(screenActive, connectionLive, inParty, metered)

    private fun startHealthMonitor() = startHealthMonitorImpl()

    suspend fun resolveServerConnection(
        customServer: String,
        defaultServer: String,
        probeCustom: suspend () -> ProbeResult,
        probeDefault: suspend () -> ProbeResult,
    ): Pair<String, ServerConnectionState> = resolveServerConnectionImpl(customServer, defaultServer, probeCustom, probeDefault)

    private suspend fun resolveServerConnectionSerialized(
        showChecking: Boolean = false,
        targetGeneration: Long? = null,
    ): ServerConnectionState =
        resolveServerConnectionSerializedImpl(showChecking, targetGeneration)

    fun refreshServerHealth(showChecking: Boolean = false) = refreshServerHealthImpl(showChecking)

    suspend fun probeHealthWithLatency(serverUrl: String, timeoutMs: Long): ProbeResult =
        probeHealthWithLatencyImpl(serverUrl, timeoutMs)

    private suspend fun probeHealth(baseUrl: String): Boolean = probeHealthImpl(baseUrl)

    data class HealthResolution(
        val resolvedServer: String,
        val health: Health,
        val isFallback: Boolean,
    )

    suspend fun computeHealthResolution(
        customServer: String,
        probeCustom: suspend () -> Boolean,
        probeDefault: suspend () -> Boolean,
    ): HealthResolution = computeHealthResolutionImpl(customServer, probeCustom, probeDefault)

    internal lateinit var prefs: SharedPreferences
    internal lateinit var appContext: Context
    internal var token: String? = null

    /** The party token is a bearer credential — presenting it is what rejoins a membership now. */
    internal fun readStoredToken(): String? {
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
    internal var profileSyncJob: Job? = null
    internal var profileWatchJob: Job? = null
    @Volatile internal var lastProfileSyncKey: String? = null
    @Volatile internal var unsupportedProfileSyncKey: String? = null
    @Volatile internal var profileSyncRetryKey: String? = null
    internal val sendMutex = Mutex()
    @Volatile internal var socketGeneration = 0L

    fun init(context: Context) = initImpl(context)

    /** Hands a previous process's slot back, so the others see them leave now rather than when. */
    internal fun releaseStaleSlotOnServer(serverBase: String, code: String, held: String) =
        releaseStaleSlotOnServerImpl(serverBase, code, held)

    private fun releaseStaleSlot(code: String, held: String) = releaseStaleSlotImpl(code, held)

    /** Points this install at another server, or back at the default one if blank. */
    suspend fun setCustomServerUrl(normalizedUrl: String): ServerConnectionState =
        setCustomServerUrlImpl(normalizedUrl)

    /** Whether this device has an account it can jam as. */
    fun canJoin(): Boolean = canJoinImpl()

    fun nickname(): String = nicknameImpl()

    fun setNickname(value: String) = setNicknameImpl(value)

    /** Opens the socket for a membership that was restored from storage. */
    fun ensureConnected() = ensureConnectedImpl()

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

    internal suspend fun identityWithAvatar(
        nickname: String = nickname(),
        serverBase: String = activePartyServerBase ?: resolveHttpBase(effectiveIdleServerBase()),
    ): PartyIdentity? = identityStore.identityWithAvatar(nickname, serverBase)

    internal suspend fun syncProfileIfChanged() = syncProfileIfChangedImpl()

    internal fun scheduleProfileSync() = scheduleProfileSyncImpl()

    internal fun markProfileSynced(serverBase: String, code: String, who: PartyIdentity) =
        markProfileSyncedImpl(serverBase, code, who)

    /** The picture the rest of the party will see against this device's name. */
    fun myAvatarUrl(): String? = myAvatarUrlImpl()

    /** Who is in a party, before committing a slot to it. */
    suspend fun previewParty(code: String, server: String? = null): Result<PartyPreview> =
        previewPartyImpl(code, server)

    /** The token this device was issued for [code], when it is still the party on screen. */
    internal fun storedTokenFor(code: String): String? = storedTokenForImpl(code)

    internal suspend fun post(
        url: String,
        body: JoinRequest,
        rejoinToken: String? = null,
    ): PartyMembership = postImpl(url, body, rejoinToken)

    private suspend fun HttpResponse.toPartyException(): PartyException = toPartyExceptionImpl(this)

    fun normalizeServerBase(value: String): String = normalizeServerBaseImpl(value)

    /** Resolves the given custom server (or default server if blank) to a fully qualified HTTP. */
    internal fun resolveHttpBase(server: String): String = resolveHttpBaseImpl(server)

    /** A message with every server address taken out of it. */
    internal fun redact(text: String?): String = redactImpl(text)

    internal fun wsBase(): String = wsBaseImpl()

    const val CODE_LENGTH = 6

    internal const val TAG = "ListenTogether"
    internal const val PREFS = "lilybloom_listen_together"
    internal const val KEY_SERVER = "server_url"

    internal const val KEY_CODE = "party_code"
    internal const val KEY_TOKEN = "party_token"
    internal const val SECRET_PREFS = "lilybloom_party_secret"
    internal const val KEY_NICKNAME = "party_nickname"

    internal const val PING_INTERVAL_MS = 15_000L
    internal const val HEALTH_POLL_INTERVAL_MS = 10_000L
    internal const val HEALTH_MIN_GAP_MS = 5_000L
    internal const val REPORT_INTERVAL_MS = 10_000L
    internal const val HEALTH_TIMEOUT_MS = 45_000L
}
