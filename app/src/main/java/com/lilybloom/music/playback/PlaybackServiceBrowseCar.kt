package com.lilybloom.music.playback

import android.net.Uri
import android.os.Bundle
import android.os.SystemClock
import androidx.media3.common.MediaItem
import androidx.media3.common.MediaMetadata
import androidx.media3.common.PlaybackParameters
import androidx.media3.session.MediaConstants
import androidx.media3.session.MediaSession
import androidx.media3.session.SessionError
import com.lilybloom.music.data.listentogether.ListenTogether
import com.lilybloom.music.R
import com.lilybloom.music.data.model.SearchResult
import com.lilybloom.music.data.model.artworkAt
import com.lilybloom.music.data.model.Song
import com.lilybloom.music.data.settings.AppSettings
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull

/** The ended bounded context played again from its first song. */
internal fun PlaybackService.restartEndedContext(): MediaSession.MediaItemsWithStartPosition? {
    if (ListenTogether.state.value.inParty) return null
    val context = boundedContextRegistry.snapshot()
        ?.takeIf { it.contextToken == boundedContextToken && it.songs.isNotEmpty() } ?: return null
    val first = context.songs.first()
    val source = boundedContextSource ?: QueueSource(
        first.playbackSource ?: return null,
        first.playbackSourceType ?: return null,
        first.playbackSourceId,
    )
    val token = BoundedContextRequests.put(
        BoundedContextRequests.Request(
            songs = context.songs,
            startIndex = 0,
            source = source,
            continuationToken = context.continuationToken,
            shuffle = QueueShuffle.enabled.value,
        ),
    )
    val result = prepareBoundedContext(checkNotNull(BoundedContextRequests.take(token)))
    if (result == null) {
        BoundedContextRequests.discard(token)
        return null
    }
    return MediaSession.MediaItemsWithStartPosition(result.mediaItems, result.startIndex, 0L)
}

/** The party, SharePlay-style: first a large tile with the invite QR. */
internal fun PlaybackService.partyItems(): List<MediaItem> =
    if (!ListenTogether.state.value.inParty) listOf(createInfoItem("msg:party_ended", getString(R.string.auto_party_ended)))
    else listOfNotNull(partyInviteTile()) + partyListeners()

/** Library's party row, with how many are listening; null when there's no party. */
internal fun PlaybackService.partyFolderItem(): MediaItem? {
    val state = ListenTogether.state.value
    if (!state.inParty) return null
    val listening = if (state.connection != ListenTogether.Connection.LIVE) {
        getString(R.string.listen_together_reconnecting)
    } else {
        getString(R.string.listen_together_listening, state.members.size, state.maxMembers)
    }
    return createFolderItem(MEDIA_PARTY_ID, getString(R.string.listen_together), subtitle = listening, mediaType = MediaMetadata.MEDIA_TYPE_FOLDER_MIXED, isGrid = true)
}

internal fun PlaybackService.partyInviteTile(): MediaItem? {
    val code = ListenTogether.state.value.code ?: return null
    return MediaItem.Builder()
        .setMediaId(MEDIA_PARTY_LISTENERS_ID)
        .setMediaMetadata(
            MediaMetadata.Builder()
                .setTitle(getString(R.string.listen_together_scan_qr))
                .setSubtitle(code)
                .setArtworkUri(Uri.parse(CarArtwork.QR_PREFIX + ListenTogether.inviteLink(code)))
                .setIsBrowsable(true)
                .setIsPlayable(false)
                .setMediaType(MediaMetadata.MEDIA_TYPE_FOLDER_MIXED)
                .setExtras(buildContentStyleBundle(CONTENT_STYLE_LIST_ITEM_HINT_VALUE, CONTENT_STYLE_LIST_ITEM_HINT_VALUE))
                .build(),
        )
        .build()
}

/** Who's in the party: Host, You and Away as the phone's member list shows them. */
internal fun PlaybackService.partyListeners(): List<MediaItem> {
    val state = ListenTogether.state.value
    if (!state.inParty) return emptyList()
    return state.members.map { member ->
        val tags = listOfNotNull(
            getString(R.string.listen_together_host).takeIf { member.isHost },
            getString(R.string.listen_together_you).takeIf { member.memberId == state.you?.memberId },
            getString(R.string.listen_together_away).takeIf { !member.connected },
        )
        val row = createInfoItem("msg:party_member|${member.memberId}", member.displayName, tags.joinToString(" · ").ifEmpty { null })
        row.buildUpon()
            .setMediaMetadata(row.mediaMetadata.buildUpon().setArtworkUri(member.avatarUrl?.let(Uri::parse)).build())
            .build()
    }
}

/** Now Playing's "Create a party": the same party the phone's Listen together starts. */
internal fun PlaybackService.startPartyFromCar() {
    if (ListenTogether.state.value.inParty || partyStartJob?.isActive == true) return
    if (!ListenTogether.canJoin()) {
        promptSignIn()
        return
    }
    partyStartJob = scope.launch {
        try {
            ListenTogether.createParty().onFailure { e ->
                if ((e as? ListenTogether.PartyException)?.code == "not_signed_in") promptSignIn()
                else reportCarError(getString(R.string.auto_unavailable_title))
            }
        } finally {
            partyStartJob = null
            refreshCustomLayouts()
        }
    }
    refreshCustomLayouts()
}

/** Leaving takes two taps a few seconds apart: the car has no way back in (no join. */
internal fun PlaybackService.leavePartyFromCar() {
    if (!ListenTogether.state.value.inParty) return
    val now = SystemClock.elapsedRealtime()
    if (now < partyLeaveArmedUntil) {
        partyLeaveArmedUntil = 0L
        refreshCustomLayouts()
        scope.launch { ListenTogether.leaveParty() }
        return
    }
    partyLeaveArmedUntil = now + PARTY_LEAVE_CONFIRM_MS
    refreshCustomLayouts()
    reportCarError(getString(R.string.auto_party_leave_confirm))
    scope.launch {
        delay(PARTY_LEAVE_CONFIRM_MS)
        refreshCustomLayouts()
    }
}

internal fun PlaybackService.resumeItem(): MediaItem? = LastPlayed.load()?.let {
    it.songs[it.index].toMediaItem().buildUpon().setMediaId(MEDIA_RESUME_ID).build()
}

/** Sign-in as a button the car can show: Android Auto reads error-resolution extras off. */
internal fun PlaybackService.promptSignIn() {
    val now = SystemClock.elapsedRealtime()
    if (now - lastSignInPromptAt < SIGN_IN_PROMPT_INTERVAL_MS) return
    lastSignInPromptAt = now
    val extras = Bundle().apply {
        putString(MediaConstants.EXTRAS_KEY_ERROR_RESOLUTION_ACTION_LABEL_COMPAT, getString(R.string.sign_in))
        putParcelable(MediaConstants.EXTRAS_KEY_ERROR_RESOLUTION_ACTION_INTENT_COMPAT, sessionActivity())
    }
    reportCarError(getString(R.string.auto_login_title), SessionError.ERROR_SESSION_AUTHENTICATION_EXPIRED, extras)
}

/** "Only the host can control the music": what the phone says. */
internal fun PlaybackService.reportPartyLocked() {
    val now = SystemClock.elapsedRealtime()
    if (now - lastPartyLockedReportAt < PARTY_LOCKED_REPORT_INTERVAL_MS) return
    lastPartyLockedReportAt = now
    reportCarError(getString(R.string.listen_together_host_only_notice))
}

/** A non-fatal error the car shows the driver; it reads errors off the platform session. */
internal fun PlaybackService.reportCarError(message: String, code: Int = SessionError.ERROR_UNKNOWN, extras: Bundle = Bundle.EMPTY) {
    scope.launch(Dispatchers.Main) {
        val session = mediaSession ?: return@launch
        val controller = session.getMediaNotificationControllerInfo() ?: return@launch
        session.sendError(controller, SessionError(code, message, extras))
    }
}

internal fun PlaybackService.loadFailedItem(id: String): MediaItem = createInfoItem(
    "msg:load_failed|$id",
    getString(R.string.auto_unavailable_title),
    getString(R.string.auto_empty_playlists_subtitle),
)

internal fun PlaybackService.unavailableItem(id: String): MediaItem = createInfoItem(
    "msg:unavailable|$id",
    getString(R.string.auto_unavailable_title),
    getString(R.string.auto_unavailable_subtitle),
)

/** A music video's still as the session shows it: [CarArtworkProvider]'s square crop. */
internal fun PlaybackService.squareStills(metadata: MediaMetadata): MediaMetadata =
    metadata.artworkUri?.toString()?.let { CarArtwork.squareStill(it, "$packageName.carart") }
        ?.let { metadata.buildUpon().setArtworkUri(Uri.parse(it)).build() }
        ?: metadata

/** The speed the session shows: in a car, the listener's own, not the tempo match's. */
internal fun PlaybackService.carSpeed(parameters: PlaybackParameters): PlaybackParameters =
    if (inCar) parameters.withSpeed(AppSettings.playbackSpeed.value) else parameters

/** A remote cover swapped for [CarArtworkProvider]'s. */
/** The first [INLINE_COVERS] rows with their cover inside them, [INLINE_COVER_PX] square. */
internal suspend fun PlaybackService.withInlineCovers(items: List<MediaItem>): List<MediaItem> = coroutineScope {
    items.mapIndexed { index, item ->
        val url = item.mediaMetadata.artworkUri?.toString()?.takeIf {
            index < INLINE_COVERS && !it.startsWith(CarArtwork.QR_PREFIX) && CarArtwork.register(it) != null
        }
        async {
            val bytes = url?.let {
                withTimeoutOrNull(INLINE_COVER_TIMEOUT_MS) {
                    runCatching { CarArtwork.coverBytes(this@withInlineCovers, it, INLINE_COVER_PX) }.getOrNull()
                }
            }
            if (bytes == null) item
            else item.buildUpon()
                .setMediaMetadata(item.mediaMetadata.buildUpon().setArtworkData(bytes, MediaMetadata.PICTURE_TYPE_FRONT_COVER).build())
                .build()
        }
    }.awaitAll()
}

internal fun PlaybackService.forCar(item: MediaItem): MediaItem {
    val key = item.mediaMetadata.artworkUri?.toString()?.let { it.artworkAt(CarArtwork.sizePx) ?: it }
        ?.let(CarArtwork::register)
    val explicit = item.mediaMetadata.extras?.getBoolean(EXTRA_EXPLICIT) == true
    val offline = item.localConfiguration?.uri?.scheme.let { it == "file" || it == "content" }
    if (key == null && !explicit && !offline) return item
    val metadata = item.mediaMetadata.buildUpon()
    if (key != null) metadata.setArtworkUri(Uri.parse("content://$packageName.carart/$key"))
    if (explicit || offline) {
        metadata.setExtras(
            Bundle(item.mediaMetadata.extras ?: Bundle.EMPTY).apply {
                if (explicit) putLong(MediaConstants.EXTRAS_KEY_IS_EXPLICIT, MediaConstants.EXTRAS_VALUE_ATTRIBUTE_PRESENT)
                if (offline) putLong(MediaConstants.EXTRAS_KEY_DOWNLOAD_STATUS, MediaConstants.EXTRAS_VALUE_STATUS_DOWNLOADED)
            },
        )
    }
    return item.buildUpon().setMediaMetadata(metadata.build()).build()
}

internal val SearchResult.song: Song?
    get() = (this as? SearchResult.Track)?.song ?: (this as? SearchResult.TopTrack)?.song
