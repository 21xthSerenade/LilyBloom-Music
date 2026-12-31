package com.lilybloom.music.data.listentogether

import com.lilybloom.music.data.DebugLog as Log
import io.ktor.websocket.Frame
import java.util.UUID
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.withLock
import kotlinx.serialization.builtins.serializer
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put

internal fun ListenTogether.playImpl(positionMs: Long? = null) = control("play") { positionMs?.let { put("positionMs", it) } }

internal fun ListenTogether.pauseImpl(positionMs: Long? = null) = control("pause") { positionMs?.let { put("positionMs", it) } }

internal fun ListenTogether.seekImpl(positionMs: Long) = control("seek") { put("positionMs", positionMs) }

internal fun ListenTogether.nextImpl() {
    optimisticStep(1)
    control("next") {}
}

internal fun ListenTogether.previousImpl() {
    optimisticStep(-1)
    control("previous") {}
}

internal fun ListenTogether.optimisticStep(delta: Int) {
    _state.update { current ->
        val target = current.queue.index + delta
        val track = current.queue.items.getOrNull(target) ?: return@update current
        current.copy(
            playback = current.playback.copy(
                track = track, isPlaying = true, positionMs = 0L,
                anchorMs = clock.serverNowMs() ?: current.playback.anchorMs,
                queueIndex = target, skipVotes = 0, skipVoters = emptyList(),
                skipVoteEndsAtMs = 0L,
            ),
            queue = current.queue.copy(index = target),
        )
    }
}

internal fun ListenTogether.setTrackImpl(track: PartyTrack, positionMs: Long = 0, isPlaying: Boolean = true) {
    _state.update { current ->
        val index = current.queue.items.indexOfFirst { it.videoId == track.videoId }
        current.copy(
            playback = current.playback.copy(
                track = track,
                isPlaying = isPlaying,
                positionMs = positionMs,
                anchorMs = clock.serverNowMs() ?: current.playback.anchorMs,
                queueIndex = if (index >= 0) index else current.playback.queueIndex,
                skipVotes = 0,
                skipVoters = emptyList(),
                skipVoteEndsAtMs = 0L,
            ),
            queue = if (index >= 0) current.queue.copy(index = index) else current.queue,
        )
    }
    control("setTrack") {
        put("track", json.encodeToJsonElement(PartyTrack.serializer(), track))
        put("positionMs", positionMs)
        put("isPlaying", isPlaying)
    }
}

internal fun ListenTogether.setQueueImpl(queue: List<PartyTrack>, index: Int) = control("setQueue") {
    put("queue", json.encodeToJsonElement(kotlinx.serialization.builtins.ListSerializer(PartyTrack.serializer()), queue))
    put("queueIndex", index)
}

internal fun ListenTogether.queueAddImpl(tracks: List<PartyTrack>, playNext: Boolean = false) = control("queueAdd") {
    put("tracks", json.encodeToJsonElement(kotlinx.serialization.builtins.ListSerializer(PartyTrack.serializer()), tracks))
    put("playNext", playNext)
}

internal fun ListenTogether.queueRemoveImpl(videoId: String, index: Int? = null) = control("queueRemove") {
    put("videoId", videoId)
    if (index != null) put("index", index)
}

internal fun ListenTogether.queueClearImpl() {
    control("queueClear") {}
    setAutoplay(false)
}

internal fun ListenTogether.queueMoveImpl(fromIndex: Int, toIndex: Int, videoId: String? = null) = control("queueMove") {
    put("fromIndex", fromIndex)
    put("toIndex", toIndex)
    if (videoId != null) put("videoId", videoId)
}

internal fun ListenTogether.sendChatImpl(text: String, replyToId: String? = null) {
    val cleaned = text.trim().take(1000)
    if (cleaned.isEmpty() || _state.value.you?.chatMuted == true) return
    val clientId = UUID.randomUUID().toString()
    val you = _state.value.you
    if (you != null) {
        chat.upsertChatMessage(
            PartyChatMessage(
                id = "pending:$clientId",
                clientId = clientId,
                memberId = you.memberId,
                displayName = you.displayName,
                avatarUrl = you.avatarUrl,
                text = cleaned,
                atMs = System.currentTimeMillis(),
                replyToId = replyToId,
            ),
            countUnread = false,
        )
    }
    send(buildJsonObject {
        put("type", "chat")
        put("action", "send")
        put("clientId", clientId)
        put("text", cleaned)
        replyToId?.let { put("replyToId", it) }
    })
}

internal fun ListenTogether.deleteChatImpl(messageId: String) = send(buildJsonObject {
    put("type", "chat")
    put("action", "delete")
    put("messageId", messageId)
})

internal fun ListenTogether.reactToChatImpl(messageId: String, emoji: String) = send(buildJsonObject {
    put("type", "chat")
    put("action", "react")
    put("messageId", messageId)
    put("emoji", emoji)
})

internal fun ListenTogether.sendChatTypingImpl() = send(buildJsonObject {
    put("type", "chat")
    put("action", "typing")
})

internal fun ListenTogether.pinChatImpl(messageId: String, pinned: Boolean) = send(buildJsonObject {
    put("type", "chat")
    put("action", "pin")
    put("messageId", messageId)
    put("pinned", pinned)
})

internal fun ListenTogether.setChatMutedImpl(memberId: String, muted: Boolean) = send(buildJsonObject {
    put("type", "chat")
    put("action", "mute")
    put("memberId", memberId)
    put("muted", muted)
})

internal fun ListenTogether.kickImpl(memberId: String) = control("kick") { put("memberId", memberId) }

internal fun ListenTogether.unbanImpl(memberId: String) = control("unban") { put("memberId", memberId) }

/** Host only: appoints the room's single co-host, replacing any previous one. */
internal fun ListenTogether.setCoHostImpl(memberId: String, enabled: Boolean) = control("setCoHost") {
    put("memberId", memberId)
    put("enabled", enabled)
}

internal fun ListenTogether.setAutoplayImpl(enabled: Boolean) = control("setAutoplay") { put("enabled", enabled) }

internal fun ListenTogether.shuffleQueueImpl() = control("shuffleQueue") {}

internal fun ListenTogether.setRepeatImpl(mode: String) {
    _state.update { it.copy(playback = it.playback.copy(repeatMode = mode)) }
    control("setRepeat") { put("mode", mode) }
}

internal fun ListenTogether.voteSkipImpl() {
    val me = _state.value.you?.memberId
    if (me != null && me !in _state.value.playback.skipVoters) {
        _state.update { current ->
            current.copy(
                playback = current.playback.copy(
                    skipVotes = current.playback.skipVotes + 1,
                    skipVoters = current.playback.skipVoters + me,
                    skipVoteEndsAtMs = if (current.playback.skipVoteEndsAtMs > System.currentTimeMillis()) {
                        current.playback.skipVoteEndsAtMs
                    } else {
                        System.currentTimeMillis() + 30_000L
                    },
                ),
            )
        }
    }
    val videoId = _state.value.playback.track?.videoId
    control("voteSkip") { videoId?.let { put("videoId", it) } }
}

internal fun ListenTogether.sendChatImageImpl(imageDataUrl: String, caption: String = "", replyToId: String? = null) {
    if (_state.value.you?.chatMuted == true) return
    val clientId = UUID.randomUUID().toString()
    val you = _state.value.you
    if (you != null) {
        chat.upsertChatMessage(
            PartyChatMessage(
                id = "pending:$clientId",
                clientId = clientId,
                memberId = you.memberId,
                displayName = you.displayName,
                avatarUrl = you.avatarUrl,
                text = caption.trim().take(1000),
                atMs = System.currentTimeMillis(),
                replyToId = replyToId,
                image = imageDataUrl,
            ),
            countUnread = false,
        )
    }
    send(buildJsonObject {
        put("type", "chat")
        put("action", "send")
        put("clientId", clientId)
        put("text", caption.trim().take(1000))
        replyToId?.let { put("replyToId", it) }
        put("image", imageDataUrl)
    })
}

/** Host only, and refused by the server from anybody else. @see ListenTogether.State.controlsLocked */
internal fun ListenTogether.setHostOnlyControlImpl(enabled: Boolean) =
    control("setHostOnlyControl") { put("enabled", enabled) }

internal fun ListenTogether.control(action: String, body: kotlinx.serialization.json.JsonObjectBuilder.() -> Unit) {
    val frame = buildJsonObject {
        put("type", "control")
        put("action", action)
        body()
    }
    send(frame)
}

internal fun ListenTogether.send(frame: JsonObject) {
    val live = session ?: return
    val generation = socketGeneration
    scope.launch {
        sendMutex.withLock {
            if (session !== live || generation != socketGeneration) return@withLock
            runCatching { live.send(Frame.Text(frame.toString())) }
                .onFailure { Log.w(TAG, "control not sent: ${redact(it.message)}") }
        }
    }
}
