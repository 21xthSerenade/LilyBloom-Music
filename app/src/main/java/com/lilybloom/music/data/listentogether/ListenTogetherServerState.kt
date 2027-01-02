package com.lilybloom.music.data.listentogether

import java.net.URI
sealed interface ServerUrlError {
    data object Whitespace : ServerUrlError
    data object InvalidScheme : ServerUrlError
    data object InvalidHost : ServerUrlError
    data object InvalidPort : ServerUrlError
    data object InvalidPath : ServerUrlError
    data object HasPath : ServerUrlError
    data object HasQuery : ServerUrlError
    data object HasFragment : ServerUrlError
    data object Malformed : ServerUrlError
}

sealed interface ServerUrlValidationResult {
    data class Valid(val normalizedUrl: String) : ServerUrlValidationResult
    data class Invalid(val error: ServerUrlError) : ServerUrlValidationResult
}

sealed interface ServerConnectionState {
    data object Checking : ServerConnectionState
    data class DefaultOnline(val latencyMs: Long) : ServerConnectionState
    data class CustomOnline(val latencyMs: Long) : ServerConnectionState
    data class CustomFallback(val latencyMs: Long) : ServerConnectionState
    data object Offline : ServerConnectionState
}

data class ProbeResult(val isOnline: Boolean, val latencyMs: Long = 0L)

val ServerConnectionState.latencyMs: Long?
    get() = when (this) {
        is ServerConnectionState.DefaultOnline -> latencyMs
        is ServerConnectionState.CustomOnline -> latencyMs
        is ServerConnectionState.CustomFallback -> latencyMs
        ServerConnectionState.Checking, ServerConnectionState.Offline -> null
    }

val ServerConnectionState.isFallback: Boolean
    get() = this is ServerConnectionState.CustomFallback

val ServerConnectionState.health: ListenTogether.Health
    get() = when (this) {
        ServerConnectionState.Checking -> ListenTogether.Health.CHECKING
        is ServerConnectionState.DefaultOnline,
        is ServerConnectionState.CustomOnline,
        is ServerConnectionState.CustomFallback -> ListenTogether.Health.ONLINE
        ServerConnectionState.Offline -> ListenTogether.Health.OFFLINE
    }

/** A server the user has pointed this install at instead of the built-in one. */
internal fun parseAndNormalizePartyServerUrl(raw: String): ServerUrlValidationResult {
    val trimmed = raw.trim()
    if (trimmed.isEmpty()) return ServerUrlValidationResult.Valid("")
    if (trimmed.any { it.isWhitespace() }) return ServerUrlValidationResult.Invalid(ServerUrlError.Whitespace)

    val candidate = if (trimmed.contains("://")) trimmed else "https://$trimmed"

    val uri = try {
        URI(candidate)
    } catch (_: Exception) {
        val authority = candidate.substringAfter("://").substringBefore("/").substringBefore("?").substringBefore("#")
        if (authority.isEmpty()) {
            return ServerUrlValidationResult.Invalid(ServerUrlError.InvalidHost)
        }
        val portStr = authority.substringAfterLast(':', "")
        if (portStr.isNotEmpty() && portStr.all { it.isDigit() }) {
            val portNum = portStr.toLongOrNull()
            if (portNum != null && portNum !in 1..65535) {
                return ServerUrlValidationResult.Invalid(ServerUrlError.InvalidPort)
            }
        }
        return ServerUrlValidationResult.Invalid(ServerUrlError.InvalidHost)
    }

    val scheme = uri.scheme?.lowercase() ?: return ServerUrlValidationResult.Invalid(ServerUrlError.InvalidScheme)
    if (scheme != "http" && scheme != "https") {
        return ServerUrlValidationResult.Invalid(ServerUrlError.InvalidScheme)
    }

    if (!uri.rawQuery.isNullOrEmpty() || candidate.contains("?")) {
        return ServerUrlValidationResult.Invalid(ServerUrlError.HasQuery)
    }

    if (!uri.rawFragment.isNullOrEmpty() || candidate.contains("#")) {
        return ServerUrlValidationResult.Invalid(ServerUrlError.HasFragment)
    }

    val pathSegments = uri.rawPath.orEmpty().split('/').filter { it.isNotEmpty() }
    for (segment in pathSegments) {
        if (segment == "." || segment == "..") {
            return ServerUrlValidationResult.Invalid(ServerUrlError.InvalidPath)
        }
    }
    val canonicalPath = if (pathSegments.isEmpty()) "" else "/" + pathSegments.joinToString("/")

    val port = uri.port
    if (port != -1 && port !in 1..65535) {
        return ServerUrlValidationResult.Invalid(ServerUrlError.InvalidPort)
    }
    val authority = candidate.substringAfter("://").substringBefore("/").substringBefore("?").substringBefore("#")
    val portStr = authority.substringAfterLast(':', "")
    if (portStr.isNotEmpty() && portStr.all { it.isDigit() } && authority.contains(":")) {
        val portNum = portStr.toLongOrNull()
        if (portNum != null && portNum !in 1..65535) {
            return ServerUrlValidationResult.Invalid(ServerUrlError.InvalidPort)
        }
    }

    val rawHost = uri.host ?: return ServerUrlValidationResult.Invalid(ServerUrlError.InvalidHost)
    if (rawHost.isEmpty()) return ServerUrlValidationResult.Invalid(ServerUrlError.InvalidHost)

    val canonicalHost: String = when {
        rawHost.startsWith("[") && rawHost.endsWith("]") -> {
            val unbracketed = rawHost.substring(1, rawHost.length - 1)
            if (!unbracketed.contains(":")) return ServerUrlValidationResult.Invalid(ServerUrlError.InvalidHost)
            "[${unbracketed.lowercase()}]"
        }
        rawHost.contains(":") -> {
            "[${rawHost.lowercase()}]"
        }
        rawHost.equals("localhost", ignoreCase = true) -> {
            "localhost"
        }
        else -> {
            if (rawHost.length > 253) return ServerUrlValidationResult.Invalid(ServerUrlError.InvalidHost)
            if (rawHost.startsWith(".") || rawHost.endsWith(".")) {
                return ServerUrlValidationResult.Invalid(ServerUrlError.InvalidHost)
            }
            val labels = rawHost.split('.')
            if (labels.size < 2) return ServerUrlValidationResult.Invalid(ServerUrlError.InvalidHost)
            val labelRegex = Regex("^[a-zA-Z0-9]([a-zA-Z0-9-]*[a-zA-Z0-9])?$")
            for (label in labels) {
                if (label.isEmpty() || label.length > 63 || !label.matches(labelRegex)) {
                    return ServerUrlValidationResult.Invalid(ServerUrlError.InvalidHost)
                }
            }
            rawHost.lowercase()
        }
    }

    val portSuffix = if (port != -1) ":$port" else ""
    return ServerUrlValidationResult.Valid("${scheme.lowercase()}://$canonicalHost$portSuffix$canonicalPath")
}

internal fun isEligibleForPartyFallback(error: Throwable): Boolean = when (error) {
    is java.net.UnknownHostException,
    is java.net.ConnectException,
    is java.net.NoRouteToHostException,
    is java.net.PortUnreachableException,
    is java.net.SocketTimeoutException,
    is io.ktor.client.plugins.HttpRequestTimeoutException,
    is io.ktor.client.network.sockets.SocketTimeoutException,
    is io.ktor.client.network.sockets.ConnectTimeoutException -> true
    is ListenTogether.PartyException -> (error.statusCode ?: 0) in 500..599
    else -> {
        val cause = error.cause
        if (cause != null && cause !== error && isEligibleForPartyFallback(cause)) true
        else false
    }
}

/** Whether the periodic idle health poll should be skipped. */
internal fun shouldSkipPartyIdleProbe(
    screenActive: Boolean,
    connectionLive: Boolean,
    inParty: Boolean,
    metered: Boolean?,
): Boolean {
    if (!screenActive) return true
    if (connectionLive) return true
    if (!inParty && metered == true) return true
    return false
}

internal suspend fun resolvePartyServerConnection(
    customServer: String,
    defaultServer: String,
    probeCustom: suspend () -> ProbeResult,
    probeDefault: suspend () -> ProbeResult,
): Pair<String, ServerConnectionState> {
    val normCustom = when (val res = parseAndNormalizePartyServerUrl(customServer)) {
        is ServerUrlValidationResult.Valid -> res.normalizedUrl
        is ServerUrlValidationResult.Invalid -> ""
    }
    val hasCustom = normCustom.isNotBlank() && normCustom != defaultServer

    return if (hasCustom) {
        val customProbe = probeCustom()
        if (customProbe.isOnline) {
            normCustom to ServerConnectionState.CustomOnline(customProbe.latencyMs)
        } else {
            val defaultProbe = probeDefault()
            if (defaultProbe.isOnline) {
                defaultServer to ServerConnectionState.CustomFallback(defaultProbe.latencyMs)
            } else {
                defaultServer to ServerConnectionState.Offline
            }
        }
    } else {
        val defaultProbe = probeDefault()
        if (defaultProbe.isOnline) {
            defaultServer to ServerConnectionState.DefaultOnline(defaultProbe.latencyMs)
        } else {
            defaultServer to ServerConnectionState.Offline
        }
    }
}

internal suspend fun computePartyHealthResolution(
    customServer: String,
    defaultServer: String,
    probeCustom: suspend () -> Boolean,
    probeDefault: suspend () -> Boolean,
): ListenTogether.HealthResolution {
    val custom = normalizePartyServerBase(customServer)
    val hasCustom = custom.isNotBlank() && custom != defaultServer
    return if (hasCustom) {
        if (probeCustom()) {
            ListenTogether.HealthResolution(resolvedServer = custom, health = ListenTogether.Health.ONLINE, isFallback = false)
        } else if (probeDefault()) {
            ListenTogether.HealthResolution(resolvedServer = defaultServer, health = ListenTogether.Health.ONLINE, isFallback = true)
        } else {
            ListenTogether.HealthResolution(resolvedServer = defaultServer, health = ListenTogether.Health.OFFLINE, isFallback = false)
        }
    } else {
        if (probeDefault()) {
            ListenTogether.HealthResolution(resolvedServer = defaultServer, health = ListenTogether.Health.ONLINE, isFallback = false)
        } else {
            ListenTogether.HealthResolution(resolvedServer = defaultServer, health = ListenTogether.Health.OFFLINE, isFallback = false)
        }
    }
}

internal fun normalizePartyServerBase(value: String): String =
    value.trim().trimEnd('/')

/** Resolves the given custom server (or default server if blank) to a fully qualified HTTP. */
internal fun resolvePartyHttpBase(server: String, defaultServer: String): String {
    val raw = normalizePartyServerBase(server).ifBlank { defaultServer }
    if (raw.isBlank()) return ""
    return if (raw.startsWith("http://") || raw.startsWith("https://")) raw else "https://$raw"
}

/** What a redacted address reads as. */
private const val SERVER_PLACEHOLDER = "<party server>"
private const val UNREACHABLE = "Couldn’t reach the party server."
private val ABSOLUTE_URL = Regex("""(?:https?|wss?)://[^\s,;)\]}'\"]+""", RegexOption.IGNORE_CASE)

/** A message with every server address taken out of it. */
internal fun redactPartyServerAddresses(text: String?, servers: List<String>): String {
    var out = text.orEmpty()
    if (out.isEmpty()) return out
    servers
        .filter { it.isNotBlank() }
        .flatMap { listOf(it, it.substringAfter("://")) }
        .sortedByDescending(String::length)
        .forEach { out = out.replace(it, SERVER_PLACEHOLDER, ignoreCase = true) }
    return out.replace(ABSOLUTE_URL, SERVER_PLACEHOLDER)
}

/** What the listener is told when the transport fails. */
internal fun Throwable.partyDisplayMessage(): String = when (this) {
    is ListenTogether.PartyException -> message ?: UNREACHABLE
    else -> UNREACHABLE
}
