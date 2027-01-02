package com.lilybloom.music.data.listentogether

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow


/** Room chat, typing, unread and activity state for [ListenTogether]. */
internal class PartyChatStore(private val ownMemberId: () -> String?) {

    private val _activity = MutableStateFlow<List<PartyActivity>>(emptyList())
    /** Last 100 actions for this app session only. */
    val activity: StateFlow<List<PartyActivity>> = _activity.asStateFlow()

    private val _chatMessages = MutableStateFlow<List<PartyChatMessage>>(emptyList())
    /** The room chat for the current party, oldest first. */
    val chatMessages: StateFlow<List<PartyChatMessage>> = _chatMessages.asStateFlow()

    private val _pinnedChatMessageId = MutableStateFlow<String?>(null)
    val pinnedChatMessageId: StateFlow<String?> = _pinnedChatMessageId.asStateFlow()

    private val _typingNames = MutableStateFlow<List<String>>(emptyList())
    val typingNames: StateFlow<List<String>> = _typingNames.asStateFlow()
    private val typingUntilMs = mutableMapOf<String, Pair<String, Long>>()

    private val _unreadChatCount = MutableStateFlow(0)
    val unreadChatCount: StateFlow<Int> = _unreadChatCount.asStateFlow()

    private var chatVisible: Boolean = false
    private var lastReadChatAtMs: Long = 0L

    fun setChatVisible(visible: Boolean) {
        chatVisible = visible
        if (visible) markChatRead()
    }

    fun markChatRead() {
        lastReadChatAtMs = maxOf(
            lastReadChatAtMs,
            _chatMessages.value.maxOfOrNull { it.atMs } ?: 0L,
        )
        _unreadChatCount.value = 0
    }

    private fun recountUnread() {
        if (chatVisible) {
            markChatRead()
            return
        }
        val you = ownMemberId()
        _unreadChatCount.value = _chatMessages.value.count { message ->
            !message.deleted &&
                !message.id.startsWith("pending:") &&
                message.memberId != you &&
                message.atMs > lastReadChatAtMs
        }
    }

    fun replaceChatHistory(messages: List<PartyChatMessage>, pinnedMessageId: String?) {
        _chatMessages.value = messages
            .distinctBy { it.id }
            .sortedBy { it.atMs }
            .takeLast(300)
        _pinnedChatMessageId.value = pinnedMessageId
            ?.takeIf { id -> _chatMessages.value.any { it.id == id && !it.deleted } }
        lastReadChatAtMs = maxOf(lastReadChatAtMs, _chatMessages.value.maxOfOrNull { it.atMs } ?: 0L)
        _unreadChatCount.value = 0
        synchronized(typingUntilMs) {
            typingUntilMs.clear()
            _typingNames.value = emptyList()
        }
    }

    fun upsertChatMessage(message: PartyChatMessage, countUnread: Boolean) {
        val existing = _chatMessages.value
        val known = existing.any { it.id == message.id }
        val withoutPending = if (message.clientId.isNotBlank()) {
            existing.filterNot { it.id == "pending:${message.clientId}" }
        } else {
            existing
        }
        _chatMessages.value = (withoutPending.filterNot { it.id == message.id } + message)
            .sortedBy { it.atMs }
            .takeLast(300)
        if (countUnread) recountUnread()
    }

    fun recordActivity(entry: PartyActivity) {
        val next = (listOf(entry) + _activity.value).take(100)
        _activity.value = next
    }

    fun clearActivity() {
        _activity.value = emptyList()
    }

    fun setPinnedChatMessageId(id: String?) {
        _pinnedChatMessageId.value = id?.takeIf { it.isNotBlank() }
    }

    fun noteTyping(memberId: String, name: String) {
        val until = System.currentTimeMillis() + 4_000L
        synchronized(typingUntilMs) {
            typingUntilMs[memberId] = name to until
            _typingNames.value = typingUntilMs.values.map { it.first }.filter { it.isNotBlank() }
        }
    }

    fun expireTyping(memberId: String) {
        synchronized(typingUntilMs) {
            if ((typingUntilMs[memberId]?.second ?: 0L) <= System.currentTimeMillis()) {
                typingUntilMs.remove(memberId)
                _typingNames.value = typingUntilMs.values.map { it.first }.filter { it.isNotBlank() }
            }
        }
    }
}
