package com.lilybloom.music.data.listentogether

import com.lilybloom.music.data.DebugLog as Log
import com.lilybloom.music.data.settings.AppSettings
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext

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
    val who = identity(nickname, serverBase) ?: throw ListenTogether.PartyException("not_signed_in", "Sign in to listen together.")
    if (serverBase.isBlank()) throw ListenTogether.PartyException("no_server", "Set the party server address first.")
    val membership = post(
        "$serverBase/api/parties",
        JoinRequest(
            who.userId, who.deviceId, who.name, who.avatar, null,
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
    val who = identity(nickname, serverBase) ?: throw ListenTogether.PartyException("not_signed_in", "Sign in to listen together.")
    if (serverBase.isBlank()) throw ListenTogether.PartyException("no_server", "Set the party server address first.")
    val cleaned = code.filter { it.isLetterOrDigit() }.uppercase()
    if (cleaned.length != CODE_LENGTH) {
        throw ListenTogether.PartyException("bad_code", "A party code is six letters or digits.")
    }
    identityStore.refuseIfRecentlyKicked(cleaned)
    val membership = post(
        "$serverBase/api/parties/$cleaned/join",
        JoinRequest(who.userId, who.deviceId, who.name, who.avatar),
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

        val who = identity(nickname, targetBase)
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
                JoinRequest(who.userId, who.deviceId, who.name, who.avatar),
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
