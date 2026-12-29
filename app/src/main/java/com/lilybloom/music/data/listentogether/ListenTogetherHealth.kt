package com.lilybloom.music.data.listentogether

import android.content.Context
import android.net.ConnectivityManager
import android.net.Network
import com.lilybloom.music.data.DebugLog as Log
import com.lilybloom.music.data.LocalProfileAvatarStore
import com.lilybloom.music.data.settings.AppSettings
import io.ktor.client.call.body
import io.ktor.client.plugins.timeout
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
import kotlinx.coroutines.delay
import kotlinx.serialization.builtins.serializer
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.withLock
import kotlinx.serialization.json.Json
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.async

internal fun ListenTogether.setScreenActiveImpl(active: Boolean) {
    isScreenActive = active
    if (active && !shouldSkipIdleProbe(
            screenActive = true,
            connectionLive = _state.value.connection == ListenTogether.Connection.LIVE,
            inParty = _state.value.code != null,
            metered = runCatching { AppSettings.meteredConnection.value }.getOrNull(),
        )
    ) {
        refreshServerHealth(showChecking = false)
    }
}

/** Whether the periodic idle health poll should be skipped. */
internal fun ListenTogether.shouldSkipIdleProbeImpl(
    screenActive: Boolean,
    connectionLive: Boolean,
    inParty: Boolean,
    metered: Boolean?,
): Boolean = shouldSkipPartyIdleProbe(screenActive, connectionLive, inParty, metered)

internal fun ListenTogether.startHealthMonitorImpl() {
    healthMonitorJob?.cancel()
    healthMonitorJob = scope.launch {
        while (isActive) {
            delay(HEALTH_POLL_INTERVAL_MS)
            val snapshot = _state.value
            if (!shouldSkipIdleProbe(
                    screenActive = isScreenActive,
                    connectionLive = snapshot.connection == ListenTogether.Connection.LIVE,
                    inParty = snapshot.code != null,
                    metered = runCatching { AppSettings.meteredConnection.value }.getOrNull(),
                )
            ) {
                refreshServerHealth(showChecking = false)
            }
        }
    }
}

internal suspend fun ListenTogether.resolveServerConnectionImpl(
    customServer: String,
    defaultServer: String,
    probeCustom: suspend () -> ProbeResult,
    probeDefault: suspend () -> ProbeResult,
): Pair<String, ServerConnectionState> =
    resolvePartyServerConnection(customServer, defaultServer, probeCustom, probeDefault)

internal suspend fun ListenTogether.resolveServerConnectionSerializedImpl(
    showChecking: Boolean = false,
    targetGeneration: Long? = null,
): ServerConnectionState {
    if (showChecking) {
        resolutionMutex.withLock {
            if (targetGeneration == null || targetGeneration == resolutionGeneration) {
                _serverConnectionState.value = ServerConnectionState.Checking
                _serverStatus.value = ListenTogether.ServerStatus(ListenTogether.Health.CHECKING)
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
            _serverStatus.value = ListenTogether.ServerStatus(
                health = state.health,
                latencyMs = state.latencyMs ?: 0L,
                isFallback = state.isFallback,
            )
        }
    }
    return state
}

internal fun ListenTogether.refreshServerHealthImpl(showChecking: Boolean = false) {
    val now = clock.nowMs()
    if (!showChecking && now - lastHealthProbeMs < HEALTH_MIN_GAP_MS) return
    lastHealthProbeMs = now
    scope.launch {
        val (job, _) = resolutionMutex.withLock {
            activeResolutionJob?.cancel()
            val nextGen = ++resolutionGeneration
            val newJob = scope.async(start = CoroutineStart.LAZY) {
                resolveServerConnectionSerializedImpl(showChecking = showChecking, targetGeneration = nextGen)
            }
            activeResolutionJob = newJob
            Pair(newJob, nextGen)
        }
        job.start()
    }
}

internal suspend fun ListenTogether.probeHealthWithLatencyImpl(serverUrl: String, timeoutMs: Long): ProbeResult {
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

internal suspend fun ListenTogether.probeHealthImpl(baseUrl: String): Boolean =
    probeHealthWithLatency(baseUrl, HEALTH_TIMEOUT_MS).isOnline

internal suspend fun ListenTogether.computeHealthResolutionImpl(
    customServer: String,
    probeCustom: suspend () -> Boolean,
    probeDefault: suspend () -> Boolean,
): ListenTogether.HealthResolution =
    computePartyHealthResolution(customServer, defaultServer, probeCustom, probeDefault)

internal fun ListenTogether.initImpl(context: Context) {
    appContext = context.applicationContext
    prefs = context.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
    _nickname.value = prefs.getString(KEY_NICKNAME, null).orEmpty()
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
        releaseStaleSlotImpl(code, saved)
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
                                connectionLive = snapshot.connection == ListenTogether.Connection.LIVE,
                                inParty = snapshot.code != null,
                                metered = runCatching { AppSettings.meteredConnection.value }.getOrNull(),
                            )
                        ) {
                            refreshServerHealth(showChecking = false)
                        }
                    }
                    override fun onLost(network: Network) {
                        _serverConnectionState.value = ServerConnectionState.Offline
                        _serverStatus.value = ListenTogether.ServerStatus(ListenTogether.Health.OFFLINE)
                    }
                }
            )
        }
    }

    LocalProfileAvatarStore.init(appContext)
    if (profileWatchJob?.isActive != true) {
        profileWatchJob = scope.launch {
            var first = true
            LocalProfileAvatarStore.version.collect {
                if (first) first = false else scheduleProfileSync()
            }
        }
    }
    startHealthMonitorImpl()
    refreshServerHealth(showChecking = true)
}

/** Hands a previous process's slot back, so the others see them leave now rather than when. */
internal fun ListenTogether.releaseStaleSlotOnServerImpl(serverBase: String, code: String, held: String) {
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

internal fun ListenTogether.releaseStaleSlotImpl(code: String, held: String) {
    val server = activePartyServerBase ?: resolveHttpBase(effectiveIdleServerBase())
    releaseStaleSlotOnServer(server, code, held)
}

/** Points this install at another server, or back at the default one if blank. */
internal suspend fun ListenTogether.setCustomServerUrlImpl(normalizedUrl: String): ServerConnectionState {
    require(parseAndNormalizeServerUrl(normalizedUrl) == ServerUrlValidationResult.Valid(normalizedUrl)) {
        "setCustomServerUrl accepts only canonical URLs produced by parseAndNormalizeServerUrl"
    }

    prefs.edit().putString(KEY_SERVER, normalizedUrl).apply()
    _customServer.value = normalizedUrl

    val (job, _) = resolutionMutex.withLock {
        activeResolutionJob?.cancel()
        val nextGen = ++resolutionGeneration
        val newJob = scope.async(start = CoroutineStart.LAZY) {
            resolveServerConnectionSerializedImpl(showChecking = true, targetGeneration = nextGen)
        }
        activeResolutionJob = newJob
        Pair(newJob, nextGen)
    }
    job.start()
    return job.await()
}

/** Who is in a party, before committing a slot to it. */
internal suspend fun ListenTogether.previewPartyImpl(code: String, server: String? = null): Result<PartyPreview> {
    val cleaned = code.filter { it.isLetterOrDigit() }.uppercase()
    if (cleaned.length != CODE_LENGTH) {
        return Result.failure(ListenTogether.PartyException("bad_code", "A party code is six letters or digits."))
    }
    return runCatching {
        identityStore.refuseIfRecentlyKicked(cleaned)
        val base = resolveHttpBase(server ?: effectiveIdleServerBase())
        if (base.isBlank()) throw ListenTogether.PartyException("no_server", "Set the party server address first.")
        val response = http.get("$base/api/parties/$cleaned/preview")
        if (!response.status.isSuccess()) {
            val problem = toPartyExceptionImpl(response)
            if (problem.statusCode == 404 && problem.code == "http_404") {
                return@runCatching PartyPreview(code = cleaned)
            }
            throw problem
        }
        response.body<PartyPreview>().withResolvedAvatars(base)
    }.onFailure {
        Log.w(TAG, "could not look up a party: ${redact(it.message)}")
    }
}

/** The token this device was issued for [code], when it is still the party on screen. */
internal fun ListenTogether.storedTokenForImpl(code: String): String? {
    if (prefs.getString(KEY_CODE, null) != code) return null
    return token?.takeIf { it.isNotBlank() }
        ?: readStoredToken()?.takeIf { it.isNotBlank() }
}

internal suspend fun ListenTogether.postImpl(
    url: String,
    body: JoinRequest,
    rejoinToken: String? = null,
): PartyMembership {

    suspend fun attempt(requestBody: JoinRequest) = http.post(url) {
        contentType(ContentType.Application.Json)
        if (rejoinToken != null) header("Authorization", "Bearer $rejoinToken")
        setBody(requestBody)
    }
    var response = attempt(body)
    // Older self-hosted servers cap bodies below a compressed avatar and do
    // not know avatarDataUrl. Retry once on the same server with only the
    // Google fallback instead of failing the create/join or switching server.
    if (!response.status.isSuccess() && body.avatarDataUrl != null &&
        response.status.value in setOf(413, 422)
    ) {
        response = attempt(body.copy(avatarDataUrl = null))
    }
    if (!response.status.isSuccess()) throw toPartyExceptionImpl(response)
    val serverBase = url.substringBefore("/api/parties")
    return response.body<PartyMembership>().withResolvedAvatars(serverBase)
}

internal suspend fun ListenTogether.toPartyExceptionImpl(response: HttpResponse): ListenTogether.PartyException {
    val body = runCatching { response.bodyAsText() }.getOrDefault("")
    val parsed = runCatching { json.decodeFromString(ApiError.serializer(), body) }.getOrNull()
    return ListenTogether.PartyException(
        code = parsed?.code.orEmpty().ifBlank { "http_${response.status.value}" },
        message = parsed?.message?.takeIf { it.isNotBlank() }
            ?: if (response.status.value == 422) "This account can't be used to jam."
            else "The party server said ${response.status.value}.",
        statusCode = response.status.value,
    )
}

internal fun ListenTogether.normalizeServerBaseImpl(value: String): String = normalizePartyServerBase(value)

/** Resolves the given custom server (or default server if blank) to a fully qualified HTTP. */
internal fun ListenTogether.resolveHttpBaseImpl(server: String): String =
    resolvePartyHttpBase(server, defaultServer)

/** A message with every server address taken out of it. */
internal fun ListenTogether.redactImpl(text: String?): String = redactPartyServerAddresses(
    text,
    listOfNotNull(defaultServer, _customServer.value, activePartyServerBase),
)

internal fun ListenTogether.wsBaseImpl(): String {
    val base = activePartyServerBase ?: effectiveIdleServerBase()
    return resolveHttpBase(base)
        .replaceFirst("https://", "wss://")
        .replaceFirst("http://", "ws://")
}

internal fun ListenTogether.reportLocalTrackDurationImpl(videoId: String?, durationMs: Long) {
    if (videoId != null && videoId == _state.value.playback.track?.videoId && durationMs > 0L) {
        _localTrackDurationMs.value = durationMs
    }
}

/** Whether this device has an account it can jam as. */
internal fun ListenTogether.canJoinImpl(): Boolean = identity() != null

internal fun ListenTogether.nicknameImpl(): String = prefs.getString(KEY_NICKNAME, null).orEmpty()

internal fun ListenTogether.setNicknameImpl(value: String) {
    val nickname = value.trim().take(80)
    prefs.edit().putString(KEY_NICKNAME, nickname).apply()
    _nickname.value = nickname
    scheduleProfileSync()
}

/** Opens the socket for a membership that was restored from storage. */
internal fun ListenTogether.ensureConnectedImpl() {
    if (_state.value.code == null || token == null) return
    if (socketJob?.isActive == true) return
    connect()
}

/** The picture the rest of the party will see against this device's name. */
internal fun ListenTogether.myAvatarUrlImpl(): String? =
    runCatching { identityStore.myAvatarModel() }.getOrNull()

/** A server the user has pointed this install at instead of the built-in one. */
internal fun ListenTogether.parseAndNormalizeServerUrlImpl(raw: String): ServerUrlValidationResult =
    parseAndNormalizePartyServerUrl(raw)

/** The invite URL for a code, pointing at whichever server holds the party. */
internal fun ListenTogether.inviteLinkImpl(code: String): String {
    val host = activePartyServerBase()
    return if (host == null || host == defaultServer) JamInviteLink.url(code, null) else JamInviteLink.url(code, host)
}

internal fun ListenTogether.isEligibleForFallbackImpl(error: Throwable): Boolean =
    isEligibleForPartyFallback(error)
