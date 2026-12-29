package com.lilybloom.music.data.listentogether

import com.lilybloom.music.data.DebugLog as Log
import com.lilybloom.music.data.settings.AppSettings
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import io.ktor.client.call.body
import io.ktor.client.plugins.timeout
import io.ktor.client.request.header
import io.ktor.client.request.post
import io.ktor.client.request.setBody
import io.ktor.http.ContentType
import io.ktor.http.contentType
import io.ktor.http.isSuccess
import java.security.MessageDigest
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.serialization.Serializable

internal suspend fun ListenTogether.createPartyImpl(nickname: String = nickname()): Result<String> = switchMutex.withLock {
    val primary = effectiveIdleServerBase()
    val primaryNormalized = resolveHttpBase(primary)
    val attempt = runCatching {
        doCreateOnServer(primaryNormalized, nickname)
    }

    if (attempt.isSuccess) {
        return@withLock Result.success(attempt.getOrThrow())
    }

    val failure = attempt.exceptionOrNull() ?: return@withLock Result.failure(IllegalStateException("Unknown create failure"))

    if (normalizeServerBase(primary) != defaultServer && isEligibleForFallback(failure)) {
        Log.w(TAG, "createParty failed on custom server, falling back to default: ${redact(failure.message)}")
        val fallbackNormalized = resolveHttpBase(defaultServer)
        val fallbackAttempt = runCatching {
            doCreateOnServer(fallbackNormalized, nickname)
        }
        if (fallbackAttempt.isSuccess) {
            return@withLock Result.success(fallbackAttempt.getOrThrow())
        }
        val fallbackFailure = fallbackAttempt.exceptionOrNull() ?: failure
        _state.update { it.copy(error = fallbackFailure.partyDisplayMessage()) }
        return@withLock Result.failure(fallbackFailure)
    }

    _state.update { it.copy(error = failure.partyDisplayMessage()) }
    Result.failure(failure)
}

internal suspend fun ListenTogether.doCreateOnServer(serverBase: String, nickname: String): String {
    val who = identityWithAvatar(nickname, serverBase) ?: throw ListenTogether.PartyException("not_signed_in", "Sign in to listen together.")
    if (serverBase.isBlank()) throw ListenTogether.PartyException("no_server", "Set the party server address first.")
    val membership = post(
        "$serverBase/api/parties",
        JoinRequest(
            userId = who.userId,
            deviceId = who.deviceId,
            displayName = who.name,
            avatarUrl = who.avatar,
            avatarDataUrl = who.avatarDataUrl,
            autoplayEnabled = AppSettings.autoplay.value,
        ),
    )

    withContext(NonCancellable) {
        activePartyServerBase = serverBase
        token = membership.token
        prefs.edit().putString(KEY_CODE, membership.code).apply()
        writeStoredToken(membership.token)
        clock.reset()
        _state.value = ListenTogether.State(
            code = membership.code,
            you = membership.you,
            members = membership.party.members,
            maxMembers = membership.party.maxMembers,
            playback = membership.party.playback,
            queue = membership.party.queue,
            connection = ListenTogether.Connection.CONNECTING,
        )
    }
    if (who.avatarDataUrl == null ||
            membership.you.avatarUrl?.contains("/avatar/") == true
        ) {
            markProfileSynced(serverBase, membership.code, who)
        } else {
            lastProfileSyncKey = null
        }
    chat.replaceChatHistory(membership.party.chatMessages, membership.party.pinnedMessageId)
    connect()
    return membership.code
}

/** Joins a party from the currently active server. */
internal suspend fun ListenTogether.joinPartyImpl(code: String, nickname: String = nickname()): Result<String> = switchMutex.withLock {
    val targetServer = resolveHttpBase(effectiveIdleServerBase())
    runCatching {
        doJoinOnServer(targetServer, code, nickname)
    }.onFailure { failure ->
        Log.w(TAG, "could not enter a party: ${redact(failure.message)}")
        _state.update { it.copy(error = failure.partyDisplayMessage()) }
    }
}

internal suspend fun ListenTogether.doJoinOnServer(serverBase: String, code: String, nickname: String): String {
    val who = identityWithAvatar(nickname, serverBase) ?: throw ListenTogether.PartyException("not_signed_in", "Sign in to listen together.")
    if (serverBase.isBlank()) throw ListenTogether.PartyException("no_server", "Set the party server address first.")
    val cleaned = code.filter { it.isLetterOrDigit() }.uppercase()
    if (cleaned.length != CODE_LENGTH) {
        throw ListenTogether.PartyException("bad_code", "A party code is six letters or digits.")
    }
    identityStore.refuseIfRecentlyKicked(cleaned)
    val membership = post(
        "$serverBase/api/parties/$cleaned/join",
        JoinRequest(
                userId = who.userId,
                deviceId = who.deviceId,
                displayName = who.name,
                avatarUrl = who.avatar,
                avatarDataUrl = who.avatarDataUrl,
            ),
        storedTokenFor(cleaned),
    )

    withContext(NonCancellable) {
        activePartyServerBase = serverBase
        token = membership.token
        prefs.edit().putString(KEY_CODE, membership.code).apply()
        writeStoredToken(membership.token)
        clock.reset()
        _state.value = ListenTogether.State(
            code = membership.code,
            you = membership.you,
            members = membership.party.members,
            maxMembers = membership.party.maxMembers,
            playback = membership.party.playback,
            queue = membership.party.queue,
            connection = ListenTogether.Connection.CONNECTING,
        )
    }
    if (who.avatarDataUrl == null ||
            membership.you.avatarUrl?.contains("/avatar/") == true
        ) {
            markProfileSynced(serverBase, membership.code, who)
        } else {
            lastProfileSyncKey = null
        }
    chat.replaceChatHistory(membership.party.chatMessages, membership.party.pinnedMessageId)
    connect()
    return membership.code
}

/** Transactionally transitions to an invite target. */
internal suspend fun ListenTogether.switchPartyWithRecoveryImpl(
    targetCustomServer: String,
    targetCode: String,
    nickname: String = nickname(),
): ListenTogether.SwitchPartyResult = switchMutex.withLock {
    withContext(Dispatchers.IO) {
        val normTarget = when (val res = parseAndNormalizeServerUrl(targetCustomServer)) {
            is ServerUrlValidationResult.Valid -> res.normalizedUrl
            is ServerUrlValidationResult.Invalid -> return@withContext if (_state.value.inParty) {
                ListenTogether.SwitchPartyResult.TargetFailedRecovered(_state.value.code.orEmpty(), "Target server address is invalid.")
            } else {
                ListenTogether.SwitchPartyResult.TargetFailedNoParty("Target server address is invalid.")
            }
        }

        val targetBase = resolveHttpBase(normTarget)
        if (targetBase.isBlank()) {
            return@withContext if (_state.value.inParty) {
                ListenTogether.SwitchPartyResult.TargetFailedRecovered(_state.value.code.orEmpty(), "Target server address is invalid or missing.")
            } else {
                ListenTogether.SwitchPartyResult.TargetFailedNoParty("Target server address is invalid or missing.")
            }
        }

        val who = identityWithAvatar(nickname, targetBase)
            ?: return@withContext if (_state.value.inParty) {
                ListenTogether.SwitchPartyResult.TargetFailedRecovered(_state.value.code.orEmpty(), "Sign in to listen together.")
            } else {
                ListenTogether.SwitchPartyResult.TargetFailedNoParty("Sign in to listen together.")
            }

        val cleanedTargetCode = targetCode.filter { it.isLetterOrDigit() }.uppercase()
        if (cleanedTargetCode.length != CODE_LENGTH) {
            return@withContext if (_state.value.inParty) {
                ListenTogether.SwitchPartyResult.TargetFailedRecovered(_state.value.code.orEmpty(), "A party code is six letters or digits.")
            } else {
                ListenTogether.SwitchPartyResult.TargetFailedNoParty("A party code is six letters or digits.")
            }
        }

        if (identityStore.recentKicks().containsKey(cleanedTargetCode)) {
            val refusal = "Couldn’t let you in — you’ve recently been kicked out of this party."
            return@withContext if (_state.value.inParty) {
                ListenTogether.SwitchPartyResult.TargetFailedRecovered(_state.value.code.orEmpty(), refusal)
            } else {
                ListenTogether.SwitchPartyResult.TargetFailedNoParty(refusal)
            }
        }

        val oldServerBase = activePartyServerBase ?: resolveHttpBase(_customServer.value)
        val oldCode = _state.value.code
        val oldToken = token

        val targetJoinResult = runCatching {
            post(
                "$targetBase/api/parties/$cleanedTargetCode/join",
                JoinRequest(
                userId = who.userId,
                deviceId = who.deviceId,
                displayName = who.name,
                avatarUrl = who.avatar,
                avatarDataUrl = who.avatarDataUrl,
            ),
                storedTokenFor(cleanedTargetCode),
            )
        }

        val membership = targetJoinResult.getOrElse { failure ->
            Log.w(TAG, "failed to join target party: ${redact(failure.message)}")
            val errorMsg = failure.partyDisplayMessage()
            return@withContext if (oldCode != null) {
                ListenTogether.SwitchPartyResult.TargetFailedRecovered(oldCode, errorMsg)
            } else {
                ListenTogether.SwitchPartyResult.TargetFailedNoParty(errorMsg)
            }
        }

        withContext(NonCancellable) {
            if (!oldCode.isNullOrBlank() && !oldToken.isNullOrBlank() &&
                (oldServerBase != targetBase || !oldCode.equals(membership.code, ignoreCase = true))
            ) {
                releaseStaleSlotOnServer(oldServerBase, oldCode, oldToken)
            }

            // Stop old socket
            socketJob?.cancel()
            socketJob = null
            session = null

            // Commit active party server authority
            activePartyServerBase = targetBase

            // Commit new server URL setting
            setCustomServerUrl(normTarget)

            // Commit new party session
            token = membership.token
            prefs.edit().putString(KEY_CODE, membership.code).apply()
            writeStoredToken(membership.token)
            clock.reset()
            _state.value = ListenTogether.State(
                code = membership.code,
                you = membership.you,
                members = membership.party.members,
                maxMembers = membership.party.maxMembers,
                playback = membership.party.playback,
                queue = membership.party.queue,
                connection = ListenTogether.Connection.CONNECTING,
            )
        }

        if (who.avatarDataUrl == null ||
            membership.you.avatarUrl?.contains("/avatar/") == true
        ) {
            markProfileSynced(targetBase, membership.code, who)
        } else {
            lastProfileSyncKey = null
        }
        chat.replaceChatHistory(membership.party.chatMessages, membership.party.pinnedMessageId)
        connect()

        ListenTogether.SwitchPartyResult.Success(membership.code)
    }
}

/** Give up this device's slot. */
internal suspend fun ListenTogether.leavePartyImpl() = switchMutex.withLock {
    withContext(Dispatchers.IO) {
        val code = _state.value.code
        val held = token
        val currentServer = activePartyServerBase ?: resolveHttpBase(effectiveIdleServerBase())
        socketJob?.cancel()
        socketJob = null
        session = null
        clock.reset()
        token = null
        activePartyServerBase = null
        lastProfileSyncKey = null
        unsupportedProfileSyncKey = null
        profileSyncJob?.cancel()
        profileSyncJob = null
        prefs.edit().remove(KEY_CODE).apply()
        writeStoredToken(null)
        _state.value = ListenTogether.State()
        chat.replaceChatHistory(emptyList(), null)
        chat.clearActivity()
        if (code != null && held != null) {
            releaseStaleSlotOnServer(currentServer, code, held)
        }
    }
}


@Serializable
private data class PartyProfileResponse(
    val code: String = "",
    val you: PartyMember,
    val party: PartySnapshot,
)

private fun profileSyncKey(serverBase: String, code: String, who: PartyIdentity): String {
    val material = listOf(
        serverBase.trimEnd('/'),
        code.uppercase(),
        who.name,
        who.avatar.orEmpty(),
        who.avatarDataUrl.orEmpty(),
    ).joinToString("\u0000")
    return MessageDigest.getInstance("SHA-256")
        .digest(material.toByteArray(Charsets.UTF_8))
        .joinToString("") { "%02x".format(it) }
}

internal fun ListenTogether.markProfileSyncedImpl(
    serverBase: String,
    code: String,
    who: PartyIdentity,
) {
    lastProfileSyncKey = profileSyncKey(serverBase, code, who)
    unsupportedProfileSyncKey = null
}

/** Debounced profile push for name/photo changes made while in a party. */
internal fun ListenTogether.scheduleProfileSyncImpl() {
    if (_state.value.code == null || token == null) return
    profileSyncJob?.cancel()
    profileSyncJob = scope.launch {
        delay(1_100)
        syncProfileIfChanged()
    }
}

/**
 * Reconnect/profile-change sync. Older servers without the avatar endpoint
 * answer 404; that party is remembered so reconnects do not retry forever,
 * and the Google avatar sent at join remains the fallback there.
 */
internal suspend fun ListenTogether.syncProfileIfChangedImpl() {
    val code = _state.value.code ?: return
    val held = token ?: return
    val serverBase = activePartyServerBase ?: return
    val who = identityWithAvatar(nickname(), serverBase) ?: return
    val key = profileSyncKey(serverBase, code, who)
    if (key == lastProfileSyncKey || key == unsupportedProfileSyncKey) return
    val response = runCatching {
        http.post("$serverBase/api/parties/$code/avatar") {
            timeout { requestTimeoutMillis = 6_000 }
            header("Authorization", "Bearer $held")
            contentType(ContentType.Application.Json)
            setBody(
                PartyProfileRequest(
                    displayName = who.name,
                    avatarUrl = who.avatar,
                    avatarDataUrl = who.avatarDataUrl,
                ),
            )
        }
    }.getOrElse { failure ->
        Log.w(TAG, "profile sync failed: ${redact(failure.message)}")
        return
    }
    if (response.status.value == 404) {
        unsupportedProfileSyncKey = key
        return
    }
    if (!response.status.isSuccess()) {
        Log.w(TAG, "profile sync refused: ${response.status.value}")
        if (response.status.value == 429 && profileSyncRetryKey != key) {
            profileSyncRetryKey = key
            scope.launch {
                delay(10_500)
                if (_state.value.code == code && token == held) syncProfileIfChanged()
            }
        }
        return
    }
    val result = runCatching { response.body<PartyProfileResponse>() }.getOrNull() ?: return
    if (_state.value.code != code || token != held || activePartyServerBase != serverBase) return
    val party = result.party.withResolvedAvatars(serverBase)
    _state.update { current ->
        current.copy(
            you = result.you.withResolvedAvatar(serverBase),
            members = party.members,
            maxMembers = party.maxMembers,
            hostOnlyControl = party.hostOnlyControl,
        )
    }
    chat.replaceChatHistory(party.chatMessages, party.pinnedMessageId)
    lastProfileSyncKey = key
    unsupportedProfileSyncKey = null
    profileSyncRetryKey = null
}

/** Room avatar URLs may be relative so self-hosted servers need no public origin. */
internal fun resolvePartyAvatarUrl(serverBase: String?, avatarUrl: String?): String? {
    val value = avatarUrl?.trim()?.takeIf { it.isNotBlank() } ?: return null
    if (!value.startsWith("/")) return value
    val base = serverBase?.trim()?.trimEnd('/')?.takeIf { it.isNotBlank() } ?: return value
    return base + value
}

internal fun PartyMember.withResolvedAvatar(serverBase: String?): PartyMember =
    copy(avatarUrl = resolvePartyAvatarUrl(serverBase, avatarUrl))

internal fun PartyChatMessage.withResolvedAvatar(serverBase: String?): PartyChatMessage =
    copy(avatarUrl = resolvePartyAvatarUrl(serverBase, avatarUrl))

internal fun PartySnapshot.withResolvedAvatars(serverBase: String?): PartySnapshot = copy(
    members = members.map { it.withResolvedAvatar(serverBase) },
    chatMessages = chatMessages.map { it.withResolvedAvatar(serverBase) },
)

internal fun PartyMembership.withResolvedAvatars(serverBase: String?): PartyMembership = copy(
    you = you.withResolvedAvatar(serverBase),
    party = party.withResolvedAvatars(serverBase),
)

internal fun PartyPreview.withResolvedAvatars(serverBase: String?): PartyPreview = copy(
    members = members.map {
        it.copy(avatarUrl = resolvePartyAvatarUrl(serverBase, it.avatarUrl))
    },
)
