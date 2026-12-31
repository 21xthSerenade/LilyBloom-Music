package com.lilybloom.music.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.Send
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.EmojiEmotions
import androidx.compose.material.icons.rounded.Keyboard
import androidx.compose.material.icons.rounded.Image
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.result.PickVisualMediaRequest
import androidx.compose.foundation.Image as ComposeImage
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.platform.LocalContext
import android.graphics.BitmapFactory
import android.util.Base64
import androidx.compose.material.icons.automirrored.rounded.Reply
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.IconButton
import androidx.compose.material3.SwipeToDismissBox
import androidx.compose.material3.SwipeToDismissBoxValue
import androidx.compose.material3.rememberSwipeToDismissBoxState
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.lilybloom.music.R
import com.lilybloom.music.data.listentogether.ListenTogether
import com.lilybloom.music.data.listentogether.PartyActivity
import com.lilybloom.music.data.listentogether.PartyChatMessage
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

@Composable
internal fun PartyChat(
    state: ListenTogether.State,
    messages: List<PartyChatMessage>,
    pinnedMessageId: String?,
    activity: List<PartyActivity>,
    typingNames: List<String>,
    modifier: Modifier = Modifier,
) {
    var draft by remember { mutableStateOf("") }
    var replyTo by remember { mutableStateOf<PartyChatMessage?>(null) }
    var lastTypingAtMs by remember { mutableLongStateOf(0L) }
    var emojiOpen by remember { mutableStateOf(false) }
    var pendingImage by remember { mutableStateOf<String?>(null) }
    var chatCooldownUntilMs by remember { mutableLongStateOf(0L) }
    var chatCooldownNowMs by remember { mutableLongStateOf(System.currentTimeMillis()) }
    val chatCooldownSeconds = ((chatCooldownUntilMs - chatCooldownNowMs + 999L) / 1000L)
        .coerceIn(0L, 5L).toInt()
    LaunchedEffect(chatCooldownUntilMs) {
        while (System.currentTimeMillis() < chatCooldownUntilMs) {
            chatCooldownNowMs = System.currentTimeMillis()
            delay(100L)
        }
        chatCooldownNowMs = System.currentTimeMillis()
    }
    // Popup windows (message menu, custom emoji dialog, image viewer) take window focus
    // and hand it back on dismiss.
    val focusManager = LocalFocusManager.current
    val keyboardController = LocalSoftwareKeyboardController.current
    val composerFocus = remember { FocusRequester() }
    fun dismissComposerKeyboard() {
        focusManager.clearFocus(force = true)
        keyboardController?.hide()
    }
    fun focusComposer() {
        composerFocus.requestFocus()
        keyboardController?.show()
    }
    val listState = rememberLazyListState()
    var dismissedActivity by remember { mutableStateOf<Set<String>>(emptySet()) }
    var nowMs by remember { mutableLongStateOf(System.currentTimeMillis()) }
    LaunchedEffect(activity.isNotEmpty()) {
        while (activity.isNotEmpty()) {
            nowMs = System.currentTimeMillis()
            kotlinx.coroutines.delay(250L)
        }
    }
    DisposableEffect(Unit) {
        ListenTogether.setChatVisible(true)
        onDispose { ListenTogether.setChatVisible(false) }
    }
    // A vote notice stays for the whole 30 second vote, not the usual 3 seconds.
    val voteEndsAtMs = state.playback.skipVoteEndsAtMs
    var lastVoteEndsAtMs by remember { mutableLongStateOf(0L) }
    LaunchedEffect(voteEndsAtMs) {
        if (voteEndsAtMs > 0L) lastVoteEndsAtMs = voteEndsAtMs
    }
    val voteHoldEndMs = maxOf(voteEndsAtMs, lastVoteEndsAtMs)
    val entries = remember(messages, activity, dismissedActivity, nowMs, voteHoldEndMs) {
        (messages.map(PartyChatEntry::Message) + activity
            .filter { entry ->
                val holdUntilMs = entry.voteHoldUntilMs(voteHoldEndMs)
                if (holdUntilMs > 0L) {
                    // Kept through the burst grace after the timer ends;
                    // PartyActivityLine dismisses itself when it finishes.
                    nowMs <= holdUntilMs + 3_650L
                } else {
                    entry.atMs > nowMs - 3_650L
                }
            }
            .map(PartyChatEntry::Activity))
            .filter { it.key !in dismissedActivity }
            .distinctBy { it.key }
            .sortedBy { it.atMs }
    }
    val muted = state.you?.chatMuted == true
    // Reply is typing: focus again once the menu popup has actually gone,
    // in case the first request landed while it still held window focus.
    LaunchedEffect(replyTo?.id) {
        if (replyTo != null && !muted) {
            // Let the menu popup hand window focus back first.
            kotlinx.coroutines.delay(160L)
            focusComposer()
        }
    }
    val pinnedMessage = messages.firstOrNull { it.id == pinnedMessageId && !it.deleted }
    val scope = rememberCoroutineScope()
    var highlightedMessageId by remember { mutableStateOf<String?>(null) }
    fun jumpToMessage(messageId: String) {
        val index = entries.indexOfFirst {
            it is PartyChatEntry.Message && it.message.id == messageId
        }
        if (index < 0) return
        highlightedMessageId = messageId
        scope.launch {
            val revIndex = entries.lastIndex - index
            val distance = revIndex - listState.firstVisibleItemIndex
            if (distance > 8 || distance < -8) {
                listState.scrollToItem((revIndex - 4).coerceAtLeast(0))
            }
            listState.animateScrollToItem(revIndex)
            delay(1600L)
            if (highlightedMessageId == messageId) highlightedMessageId = null
        }
    }
    val context = LocalContext.current
    val imagePicker = rememberPartyChatImagePicker { pendingImage = it }


    val lastEntryKey = entries.lastOrNull()?.key
    LaunchedEffect(lastEntryKey) {
        if (lastEntryKey != null) listState.animateScrollToItem(0)
    }
    LaunchedEffect(Unit) { ListenTogether.markChatRead() }

    Column(modifier.fillMaxWidth()) {
            pinnedMessage?.let { pinned ->
                Row(
                    Modifier.fillMaxWidth()
                        .padding(horizontal = ROW_INSET, vertical = 8.dp)
                        .clip(RoundedCornerShape(14.dp))
                        .background(MaterialTheme.colorScheme.onSurface)
                        .combinedClickable(onClick = { jumpToMessage(pinned.id) })
                        .padding(horizontal = 14.dp, vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Column(Modifier.weight(1f)) {
                        Text(
                            text = stringResource(R.string.listen_together_chat_pinned),
                            style = MaterialTheme.typography.labelLarge,
                            color = MaterialTheme.colorScheme.surface,
                        )
                        Text(
                            text = "${pinned.displayName}: ${pinned.text}",
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.surface,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                    if (state.you?.isHost == true || state.you?.isCoHost == true) {
                        IconButton(
                            onClick = { ListenTogether.pinChat(pinned.id, false) },
                            modifier = Modifier.size(36.dp),
                        ) {
                            Icon(
                                Icons.Rounded.Close,
                                contentDescription = stringResource(R.string.listen_together_chat_unpin),
                                tint = MaterialTheme.colorScheme.surface,
                                modifier = Modifier.size(20.dp),
                            )
                        }
                    }
                }
            }
            if (entries.isEmpty()) {
                Box(
                    Modifier.fillMaxWidth().weight(1f).padding(horizontal = ROW_INSET),
                    contentAlignment = Alignment.Center,
                ) {
                    Text(
                        text = stringResource(R.string.listen_together_chat_empty),
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        textAlign = TextAlign.Center,
                    )
                }
            } else {
                LazyColumn(
                    state = listState,
                    modifier = Modifier.fillMaxWidth().weight(1f),
                    contentPadding = PaddingValues(horizontal = ROW_INSET, vertical = 12.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                    reverseLayout = true,
                ) {
                    items(entries.asReversed(), key = { it.key }) { entry ->
                        when (entry) {
                            is PartyChatEntry.Activity -> PartyActivityLine(
                                entry.activity,
                                holdUntilMs = entry.activity.voteHoldUntilMs(voteHoldEndMs),
                            ) {
                                dismissedActivity = dismissedActivity + entry.key
                            }
                            is PartyChatEntry.Message -> SwipeReplyBubble(
                                onSwipeReply = {
                                    replyTo = entry.message
                                    if (!muted) focusComposer()
                                },
                            ) {
                            PartyChatBubble(
                                message = entry.message,
                                own = entry.message.memberId == state.you?.memberId,
                                canDelete = entry.message.memberId == state.you?.memberId || state.you?.isHost == true || state.you?.isCoHost == true,
                                canPin = state.you?.isHost == true || state.you?.isCoHost == true,
                                pinned = entry.message.id == pinnedMessageId,
                                replied = messages.firstOrNull { it.id == entry.message.replyToId },
                                youMemberId = state.you?.memberId,
                                onReply = {
                                    replyTo = entry.message
                                    if (!muted) focusComposer()
                                },
                                highlighted = entry.message.id == highlightedMessageId,
                                onRepliedClick = {
                                    entry.message.replyToId?.let(::jumpToMessage)
                                },
                                onPopupAction = { dismissComposerKeyboard() },
                            )
                            }
                        }
                    }
                }
            }
            val mutedOthers = if (state.you?.isHost == true || state.you?.isCoHost == true) {
                state.members.filter { it.chatMuted && it.memberId != state.you?.memberId }
            } else {
                emptyList()
            }
            if (mutedOthers.isNotEmpty()) {
                Text(
                    text = if (mutedOthers.size == 1) {
                        stringResource(
                            R.string.listen_together_chat_muted_other,
                            mutedOthers.first().displayName,
                        )
                    } else {
                        stringResource(R.string.listen_together_muted_many, mutedOthers.size)
                    },
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.error,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.padding(horizontal = ROW_INSET, vertical = 2.dp),
                )
            }
            if (muted) {
                Text(
                    text = stringResource(R.string.listen_together_chat_muted),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.error,
                    modifier = Modifier.padding(horizontal = ROW_INSET, vertical = 2.dp),
                )
            }
            if (typingNames.isNotEmpty()) {
                Row(
                    Modifier.padding(horizontal = ROW_INSET, vertical = 4.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    PartyAvatar(
                        state.members.firstOrNull { it.displayName == typingNames.first() }?.avatarUrl,
                        size = 32.dp,
                    )
                    Spacer(Modifier.width(8.dp))
                    TypingDotsBubble()
                    Spacer(Modifier.width(8.dp))
                    Text(
                        text = if (typingNames.size == 1) {
                            stringResource(R.string.listen_together_chat_typing, typingNames.first())
                        } else {
                            stringResource(R.string.listen_together_chat_typing_many)
                        },
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
            replyTo?.let { target ->
                Row(
                    Modifier.fillMaxWidth().padding(horizontal = ROW_INSET, vertical = 4.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Column(
                        Modifier.weight(1f).combinedClickable(onClick = { jumpToMessage(target.id) }),
                    ) {
                        Text(
                            text = stringResource(R.string.listen_together_chat_replying_to, target.displayName),
                            style = MaterialTheme.typography.bodySmall,
                            fontWeight = FontWeight.Bold,
                            color = MaterialTheme.colorScheme.onSurface,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                        Text(
                            text = target.text.ifBlank {
                                if (target.image != null) stringResource(R.string.glass_stage_own_photo) else ""
                            },
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                    IconButton(onClick = { replyTo = null }, modifier = Modifier.size(32.dp)) {
                        Icon(Icons.Rounded.Close, contentDescription = stringResource(R.string.cancel), tint = MaterialTheme.colorScheme.onSurface, modifier = Modifier.size(18.dp))
                    }
                }
            }
            pendingImage?.let { imageData ->
                val previewBitmap = remember(imageData) {
                    runCatching {
                        val raw = Base64.decode(imageData.substringAfter("base64,"), Base64.DEFAULT)
                        BitmapFactory.decodeByteArray(raw, 0, raw.size)
                    }.getOrNull()
                }
                if (previewBitmap != null) {
                    Box(
                        Modifier.padding(horizontal = ROW_INSET, vertical = 4.dp)
                            .size(96.dp),
                    ) {
                        ComposeImage(
                            bitmap = previewBitmap.asImageBitmap(),
                            contentDescription = null,
                            contentScale = ContentScale.Crop,
                            modifier = Modifier.fillMaxSize().clip(RoundedCornerShape(14.dp)),
                        )
                        IconButton(
                            onClick = { pendingImage = null },
                            modifier = Modifier.align(Alignment.TopEnd).size(26.dp)
                                .clip(CircleShape)
                                .background(MaterialTheme.colorScheme.onSurface),
                        ) {
                            Icon(
                                Icons.Rounded.Close,
                                contentDescription = stringResource(R.string.cancel),
                                tint = MaterialTheme.colorScheme.surface,
                                modifier = Modifier.size(16.dp),
                            )
                        }
                    }
                }
            }
            Row(
                Modifier.fillMaxWidth().padding(horizontal = ROW_INSET, vertical = 10.dp),
                verticalAlignment = Alignment.Bottom,
            ) {
                Row(
                    Modifier.clip(RoundedCornerShape(percent = 50))
                        .background(MaterialTheme.colorScheme.surfaceVariant),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    IconButton(
                        onClick = {
                            dismissComposerKeyboard()
                            imagePicker.launch(
                                PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly),
                            )
                        },
                        enabled = !muted,
                        modifier = Modifier.size(42.dp),
                    ) {
                        Icon(
                            Icons.Rounded.Image,
                            contentDescription = stringResource(R.string.listen_together_send_image),
                            tint = MaterialTheme.colorScheme.onSurface,
                            modifier = Modifier.size(24.dp),
                        )
                    }
                    IconButton(
                        onClick = {
                            emojiOpen = !emojiOpen
                            if (emojiOpen) dismissComposerKeyboard() else focusComposer()
                        },
                        enabled = !muted,
                        modifier = Modifier.size(42.dp),
                    ) {
                        Icon(
                            if (emojiOpen) Icons.Rounded.Keyboard else Icons.Rounded.EmojiEmotions,
                            contentDescription = stringResource(R.string.listen_together_emoji),
                            tint = MaterialTheme.colorScheme.onSurface,
                            modifier = Modifier.size(26.dp),
                        )
                    }
                }
                Spacer(Modifier.width(4.dp))
                Box(
                    Modifier.weight(1f)
                        .clip(RoundedCornerShape(24.dp))
                        .background(MaterialTheme.colorScheme.surfaceVariant)
                        .padding(horizontal = 16.dp, vertical = 12.dp),
                ) {
                    if (draft.isEmpty()) {
                        Text(
                            text = stringResource(
                                if (muted) R.string.listen_together_chat_muted else R.string.listen_together_chat_hint,
                            ),
                            style = MaterialTheme.typography.bodyLarge,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                    BasicTextField(
                        value = draft,
                        onValueChange = { value ->
                            draft = value.take(1000)
                            val now = System.currentTimeMillis()
                            if (value.isNotBlank() && now - lastTypingAtMs > 2_000L) {
                                lastTypingAtMs = now
                                ListenTogether.sendChatTyping()
                            }
                        },
                        enabled = !muted,
                        textStyle = MaterialTheme.typography.bodyLarge.copy(color = MaterialTheme.colorScheme.onSurface),
                        cursorBrush = SolidColor(MaterialTheme.colorScheme.onSurface),
                        // Enter is a newline, never send: the send button is the only
                        // way out.
                        keyboardOptions = KeyboardOptions(
                            capitalization = KeyboardCapitalization.Sentences,
                            imeAction = ImeAction.Default,
                        ),
                        keyboardActions = KeyboardActions(),
                        singleLine = false,
                        maxLines = 5,
                        modifier = Modifier.fillMaxWidth().focusRequester(composerFocus),
                    )
                }
                Spacer(Modifier.width(8.dp))
                IconButton(
                    onClick = {
                        val image = pendingImage
                        if (image != null) {
                            ListenTogether.sendChatImage(image, draft, replyTo?.id)
                        } else {
                            ListenTogether.sendChat(draft, replyTo?.id)
                        }
                        draft = ""
                        replyTo = null
                        pendingImage = null
                        chatCooldownUntilMs = System.currentTimeMillis() + 5_000L
                    },
                    enabled = (draft.isNotBlank() || pendingImage != null) && !muted &&
                        chatCooldownSeconds == 0,
                    modifier = Modifier.size(44.dp).clip(CircleShape).background(
                        if ((draft.isNotBlank() || pendingImage != null) && !muted &&
                            chatCooldownSeconds == 0
                        ) {
                            MaterialTheme.colorScheme.onSurface
                        } else {
                            MaterialTheme.colorScheme.surfaceVariant
                        },
                    ),
                ) {
                    if (chatCooldownSeconds > 0) {
                        Text(
                            text = chatCooldownSeconds.toString(),
                            style = MaterialTheme.typography.labelLarge,
                            color = MaterialTheme.colorScheme.onSurface,
                        )
                    } else {
                        Icon(
                            Icons.AutoMirrored.Rounded.Send,
                            contentDescription = stringResource(R.string.listen_together_chat_send),
                            tint = if ((draft.isNotBlank() || pendingImage != null) && !muted) {
                                MaterialTheme.colorScheme.surface
                            } else {
                                MaterialTheme.colorScheme.onSurface
                            },
                            modifier = Modifier.size(20.dp),
                        )
                    }
                }
            }
            if (emojiOpen && !muted) {
                PartyEmojiPanel(
                    onEmoji = { emoji -> draft = (draft + emoji).take(1000) },
                )
            }
    }
}

/** Swipe right on a chat bubble to reply, like other chat apps. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun SwipeReplyBubble(
    onSwipeReply: () -> Unit,
    content: @Composable () -> Unit,
) {
    val swipeState = rememberSwipeToDismissBoxState(
        confirmValueChange = { value ->
            if (value == SwipeToDismissBoxValue.StartToEnd) onSwipeReply()
            false
        },
        positionalThreshold = { distance -> distance * 0.25f },
    )
    SwipeToDismissBox(
        state = swipeState,
        enableDismissFromEndToStart = false,
        backgroundContent = {},
    ) {
        content()
    }
}

@Composable
private fun TypingDotsBubble() {
    var tick by remember { mutableLongStateOf(0L) }
    LaunchedEffect(Unit) {
        while (true) {
            delay(350L)
            tick++
        }
    }
    Row(
        Modifier
            .clip(RoundedCornerShape(18.dp))
            .background(MaterialTheme.colorScheme.surfaceVariant)
            .padding(horizontal = 14.dp, vertical = 12.dp),
        horizontalArrangement = Arrangement.spacedBy(5.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        repeat(3) { index ->
            val active = (tick % 3L).toInt() == index
            Box(
                Modifier
                    .size(if (active) 9.dp else 7.dp)
                    .clip(CircleShape)
                    .background(
                        MaterialTheme.colorScheme.onSurfaceVariant
                            .copy(alpha = if (active) 1f else 0.45f),
                    ),
            )
        }
    }
}
