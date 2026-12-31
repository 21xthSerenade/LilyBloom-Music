package com.lilybloom.music.data.listentogether

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

/** The party server's wire format, one-for-one. */

/** A song as the party knows it. */
@Serializable
data class PartyTrack(
    val videoId: String,
    val title: String = "",
    val artist: String = "",
    val thumbnailUrl: String? = null,
    val durationMs: Long? = null,
    /** Preserves the queue's shared manual/AutoPlay section boundary. */
    val fromAutoplay: Boolean = false,
    val addedBy: String? = null,
)

/** One signed-in device in the party, as every other device sees it. */
@Serializable
data class PartyMember(
    val memberId: String,
    val userId: String = "",
    val displayName: String = "",
    val avatarUrl: String? = null,
    val isHost: Boolean = false,
    val isCoHost: Boolean = false,
    /** Whether they are currently holding a socket — not whether they are still in. */
    val connected: Boolean = false,
    val joinedAtMs: Long = 0,
    val lastSeenMs: Long = 0,
    val chatMuted: Boolean = false,
)

/** Where the party is, as of a server timestamp. */
@Serializable
data class PartyPlayback(
    /** Bumped by the server on every change. */
    val seq: Long = 0,
    val track: PartyTrack? = null,
    /** Bumped only when the queue's *contents* change. */
    val queueSeq: Long = 0,
    val queueLength: Int = 0,
    val queueIndex: Int = -1,
    val isPlaying: Boolean = false,
    val positionMs: Long = 0,
    val anchorMs: Long = 0,
    /** The server's own reading of [positionMs] at the instant it sent the frame. */
    val effectivePositionMs: Long = 0,
    val updatedBy: String? = null,
    /** Member who selected this track; stable across pause, play, and seek controls. */
    val startedBy: String? = null,
    /** Snapshot of their name so attribution survives that member leaving. */
    val startedByName: String? = null,
    /** Party-wide setting so a connected listener can refill AutoPlay on host loss. */
    val autoplayEnabled: Boolean = false,
    val repeatMode: String = "off",
    val skipVotes: Int = 0,
    val skipVoters: List<String> = emptyList(),
    val skipVoteEndsAtMs: Long = 0,
    val shuffleEnabled: Boolean = false,
    val updatedAtMs: Long = 0,
)

/** The party's running order, which travels on its own schedule. */
@Serializable
data class PartyQueue(
    val seq: Long = 0,
    val index: Int = -1,
    val items: List<PartyTrack> = emptyList(),
)

@Serializable
data class PartySnapshot(
    val code: String = "",
    val createdAtMs: Long = 0,
    /** Zero means the room has no member limit. */
    val maxMembers: Int = 0,
    /** Whether only the host may drive the music here. */
    val hostOnlyControl: Boolean = false,
    val members: List<PartyMember> = emptyList(),
    val bannedMembers: List<PartyBannedMember> = emptyList(),
    val playback: PartyPlayback = PartyPlayback(),
    val queue: PartyQueue = PartyQueue(),
    val chatMessages: List<PartyChatMessage> = emptyList(),
    val pinnedMessageId: String? = null,
    val serverMs: Long = 0,
)

@Serializable
data class PartyBannedMember(
    val memberId: String,
    val displayName: String = "",
    val avatarUrl: String? = null,
)

/** Who is in a party, to somebody who has not joined it. */
@Serializable
data class PartyPreview(
    val code: String = "",
    val hostName: String = "",
    val memberCount: Int = 0,
    /** Zero means the room has no member limit. */
    val maxMembers: Int = 0,
    val isFull: Boolean = false,
    val members: List<PartyPreviewMember> = emptyList(),
)

@Serializable
data class PartyPreviewMember(
    val displayName: String = "",
    val avatarUrl: String? = null,
    val isHost: Boolean = false,
)

/** The answer to a create or a join: the code, and this device's key to it. */
@Serializable
data class PartyMembership(
    val code: String,
    val token: String,
    val you: PartyMember,
    val party: PartySnapshot,
    val serverMs: Long = 0,
)

/** One message in the party room chat. */
@Serializable
data class PartyChatMessage(
    val id: String,
    val clientId: String = "",
    val memberId: String = "",
    val displayName: String = "",
    val avatarUrl: String? = null,
    val text: String = "",
    val atMs: Long = 0,
    val replyToId: String? = null,
    val deleted: Boolean = false,
    val reactions: Map<String, List<String>> = emptyMap(),
    val image: String? = null,
)

/** A compact local-only record of a live party action. */
@Serializable
data class PartyActivity(
    val action: String,
    val by: String,
    val atMs: Long,
    val detail: String = "",
)

@Serializable
data class JoinRequest(
    val userId: String,
    val deviceId: String,
    val displayName: String,
    val avatarUrl: String? = null,
    /** Compressed custom profile picture; [avatarUrl] stays as older-server fallback. */
    val avatarDataUrl: String? = null,
    val maxMembers: Int? = null,
    val autoplayEnabled: Boolean? = null,
)

/** Current custom name and picture, sent on reconnect or profile change. */
@Serializable
data class PartyProfileRequest(
    val displayName: String,
    val avatarUrl: String? = null,
    val avatarDataUrl: String? = null,
)

@Serializable
data class ApiError(
    @SerialName("error") val code: String = "",
    val message: String = "",
)
