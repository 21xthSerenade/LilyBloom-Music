package com.lilybloom.music.data.listentogether

import com.lilybloom.music.data.DebugLog as Log
import io.ktor.client.plugins.websocket.DefaultClientWebSocketSession
import io.ktor.client.plugins.websocket.webSocket
import io.ktor.client.request.header
import io.ktor.websocket.Frame
import io.ktor.websocket.readText
import kotlin.random.Random
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.serialization.builtins.serializer
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.put

internal fun ListenTogether.connectImpl() {
    socketJob?.cancel()
    val generation = ++socketGeneration
    socketJob = scope.launch { runSocketLoop(generation) }
}

/** Connect, pump frames until the connection goes away for any reason, back off. */
internal suspend fun ListenTogether.runSocketLoop(generation: Long) {
    var backoffMs = 1_000L
    while (currentScopeActive() && generation == socketGeneration) {
        val code = _state.value.code ?: return
        val held = token ?: return
        var mine: DefaultClientWebSocketSession? = null
        try {
            _state.update { it.copy(connection = ListenTogether.Connection.CONNECTING) }
            // A name/photo changed while disconnected travels before the
            // socket welcome snapshot, so members never see the stale one.
            syncProfileIfChanged()
            if (generation != socketGeneration || _state.value.code != code) return
            http.webSocket(
                urlString = "${wsBase()}/ws/parties/$code",
                request = { header("Authorization", "Bearer $held") },
            ) {
                if (generation != socketGeneration || _state.value.code != code) return@webSocket
                mine = this
                session = this
                backoffMs = 1_000L
                _state.update { it.copy(connection = ListenTogether.Connection.LIVE, error = null) }
                launch { pingLoop() }
                launch { reportLoop() }
                for (frame in incoming) {
                    if (generation != socketGeneration || _state.value.code != code) break
                    if (frame is Frame.Text) onFrame(frame.readText())
                }
            }
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (failure: Exception) {
            Log.w(TAG, "party socket dropped: ${redact(failure.message)}")
        } finally {
            if (session === mine) session = null
        }
        if (!currentScopeActive() || generation != socketGeneration) return
        _state.update { it.copy(connection = ListenTogether.Connection.CONNECTING) }
        clock.reset()
        _state.update { it.copy(clockSynced = false) }
        delay(backoffMs / 2 + Random.nextLong(backoffMs + 1))
        backoffMs = (backoffMs * 2).coerceAtMost(30_000L)
    }
}

internal suspend fun ListenTogether.currentScopeActive(): Boolean =
    kotlinx.coroutines.currentCoroutineContext().isActive

internal fun ListenTogether.onFrame(text: String) {
    val received = clock.nowMs()
    val frame = runCatching { json.parseToJsonElement(text).jsonObject }.getOrNull() ?: return
    when (frame["type"]?.jsonPrimitive?.content) {
        "welcome" -> {
            val party = frame["party"]?.let {
                runCatching { json.decodeFromJsonElement(PartySnapshot.serializer(), it) }.getOrNull()
            }?.withResolvedAvatars(activePartyServerBase) ?: return
            val you = frame["you"]?.let {
                runCatching { json.decodeFromJsonElement(PartyMember.serializer(), it) }.getOrNull()
            }?.withResolvedAvatar(activePartyServerBase)
            _state.update { it.copy(
                code = party.code,
                you = you ?: it.you,
                members = party.members,
                maxMembers = party.maxMembers,
                hostOnlyControl = party.hostOnlyControl,
                playback = party.playback,
                queue = party.queue,
                connection = ListenTogether.Connection.LIVE,
                error = null,
            ) }
            chat.replaceChatHistory(party.chatMessages, party.pinnedMessageId)
        }

        "pong" -> {
            val sentAt = frame["clientMs"]?.jsonPrimitive?.content?.toLongOrNull() ?: return
            val serverMs = frame["serverMs"]?.jsonPrimitive?.content?.toLongOrNull() ?: return
            clock.record(sentAt, serverMs, received)
            _state.update { it.copy(
                clockSynced = clock.synced,
                roundTripMs = clock.roundTripMs,
            ) }
        }

        "state" -> {
            val playback = frame["playback"]?.let {
                runCatching { json.decodeFromJsonElement(PartyPlayback.serializer(), it) }.getOrNull()
            } ?: return
            if (playback.seq < _state.value.playback.seq) return
            _state.update { current ->
                // A vote belongs to the song it was cast on.
                val movedOn = playback.track?.videoId != current.playback.track?.videoId
                val expired = playback.skipVoteEndsAtMs in 1..System.currentTimeMillis()
                val cleaned = if (movedOn || expired) {
                    playback.copy(skipVotes = 0, skipVoters = emptyList(), skipVoteEndsAtMs = 0L)
                } else {
                    playback
                }
                current.copy(playback = cleaned)
            }
            if (playback.queueSeq != _state.value.queue.seq) {
                send(buildJsonObject { put("type", "syncQueue") })
            }
        }

        "queue" -> {
            val queue = frame["queue"]?.let {
                runCatching { json.decodeFromJsonElement(PartyQueue.serializer(), it) }.getOrNull()
            } ?: return
            if (queue.seq < _state.value.queue.seq) return
            _state.update { it.copy(queue = queue) }
        }

        "members" -> {
            val members = frame["members"]?.let {
                runCatching {
                    json.decodeFromJsonElement(
                        kotlinx.serialization.builtins.ListSerializer(PartyMember.serializer()),
                        it,
                    ).map { member -> member.withResolvedAvatar(activePartyServerBase) }
                }.getOrNull()
            } ?: return
            val maxMembers = frame["maxMembers"]?.jsonPrimitive?.content?.toIntOrNull() ?: _state.value.maxMembers
            val hostOnly = frame["hostOnlyControl"]?.jsonPrimitive?.content?.toBooleanStrictOrNull()
                ?: _state.value.hostOnlyControl
            val banned = frame["bannedMembers"]?.let {
                runCatching {
                    json.decodeFromJsonElement(
                        kotlinx.serialization.builtins.ListSerializer(PartyBannedMember.serializer()),
                        it,
                    )
                }.getOrNull()
            } ?: _state.value.bannedMembers
            _state.update { current ->
                current.copy(
                    members = members,
                    bannedMembers = banned,
                    maxMembers = maxMembers,
                    hostOnlyControl = hostOnly,
                    you = current.you
                        ?.let { mine -> members.firstOrNull { it.memberId == mine.memberId } }
                        ?: current.you,
                )
            }
        }

        "chat" -> {
            val action = frame["action"]?.jsonPrimitive?.content
            if (action == "history") {
                val messages = frame["messages"]?.let {
                    runCatching {
                        json.decodeFromJsonElement(
                            kotlinx.serialization.builtins.ListSerializer(PartyChatMessage.serializer()),
                            it,
                        )
                    }.getOrNull()
                } ?: return
                chat.replaceChatHistory(
                    messages.map { it.withResolvedAvatar(activePartyServerBase) },
                    frame["pinnedMessageId"]?.jsonPrimitive?.content?.takeIf { it.isNotBlank() },
                )
            } else if (action == "pinned") {
                chat.setPinnedChatMessageId(frame["pinnedMessageId"]?.jsonPrimitive?.content)
            } else if (action == "typing") {
                val memberId = frame["memberId"]?.jsonPrimitive?.content ?: return
                if (memberId == _state.value.you?.memberId) return
                val name = frame["displayName"]?.jsonPrimitive?.content.orEmpty()
                chat.noteTyping(memberId, name)
                scope.launch {
                    delay(4_100L)
                    chat.expireTyping(memberId)
                }
            } else {
                val message = frame["message"]?.let {
                    runCatching { json.decodeFromJsonElement(PartyChatMessage.serializer(), it) }.getOrNull()
                }?.withResolvedAvatar(activePartyServerBase) ?: return
                chat.upsertChatMessage(message, countUnread = true)
            }
        }

        "activity" -> {
            val action = frame["action"]?.jsonPrimitive?.content ?: return
            val by = frame["by"]?.jsonPrimitive?.content?.takeIf { it.isNotBlank() } ?: return
            val atMs = frame["atMs"]?.jsonPrimitive?.content?.toLongOrNull() ?: received
            val detail = frame["detail"]?.jsonPrimitive?.content.orEmpty()
            chat.recordActivity(PartyActivity(action, by, atMs, detail))
        }

        "error" -> {
            val reason = frame["error"]?.jsonPrimitive?.content
            val message = frame["message"]?.jsonPrimitive?.content
            Log.w(TAG, "party server refused a frame: $reason ${redact(message)}")
            _state.update { it.copy(error = message) }
            if (reason == "bad_token" || reason == "no_such_party") {
                scope.launch { leaveParty() }
            }
        }

        "bye" -> {
            if (frame["reason"]?.jsonPrimitive?.content == "kicked") {
                _state.value.code?.let(identityStore::recordKick)
            }
            scope.launch { leaveParty() }
        }
    }
}
