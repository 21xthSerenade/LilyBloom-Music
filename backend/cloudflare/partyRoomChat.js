// Chat handling for PartyRoom; the room is passed in explicitly.

import {
  CHAT_RATE,
  CHAT_COOLDOWN_MS,
  CHAT_HISTORY_LIMIT,
  nowMs,
  randomHex,
  PartyError,
  setTrack,
  setQueue,
} from "./partyCore.js";

export async function handleChat(room, ws, member, frame) {
  const sendError = (error) => {
    ws.send(JSON.stringify({ type: "error", error: error.code, message: error.message }));
  };
  try {
    const action = frame.action;
    if (action === "send") {
      const message = room.sendChat(member, frame);
      room.broadcast({ type: "chat", message, serverMs: nowMs() });
    } else if (action === "delete") {
      const message = room.deleteChat(member, String(frame.messageId || ""));
      room.broadcast({ type: "chat", message, serverMs: nowMs() });
      room.broadcast({
        type: "chat",
        action: "pinned",
        pinnedMessageId: room.state.pinnedMessageId || "",
        serverMs: nowMs(),
      });
    } else if (action === "react") {
      const message = room.reactToChat(member, String(frame.messageId || ""), String(frame.emoji || ""));
      room.broadcast({ type: "chat", message, serverMs: nowMs() });
    } else if (action === "pin") {
      if (typeof frame.pinned !== "boolean") {
        throw new PartyError(422, "invalid_pin", "Pin must be enabled or disabled.");
      }
      room.pinChat(member, String(frame.messageId || ""), frame.pinned);
      room.broadcast({
        type: "chat",
        action: "pinned",
        pinnedMessageId: room.state.pinnedMessageId || "",
        serverMs: nowMs(),
      });
    } else if (action === "typing") {
      if (member.chatMuted) return;
      room.broadcast({
        type: "chat",
        action: "typing",
        memberId: member.memberId,
        displayName: member.displayName,
        expiresAtMs: nowMs() + 4000,
        serverMs: nowMs(),
      }, member.memberId);
    } else if (action === "mute") {
      if (typeof frame.muted !== "boolean") {
        throw new PartyError(422, "invalid_mute", "Chat mute must be enabled or disabled.");
      }
      room.setChatMuted(member, String(frame.memberId || ""), frame.muted);
      room.broadcast(room.membersFrame());
    } else {
      throw new PartyError(422, "unknown_chat_action", "Unknown chat action.");
    }
    if (action !== "typing") room.saveSoon();
  } catch (error) {
    if (error instanceof PartyError) sendError(error);
    else throw error;
  }
}

export function sendChat(room, member, frame) {
  if (member.chatMuted) {
    throw new PartyError(403, "chat_muted", "You are muted in this room.");
  }
  const clientId = String(frame.clientId || "").trim();
  if (clientId.length > 128) {
    throw new PartyError(422, "invalid_chat", "Chat clientId is too long.");
  }
  if (clientId) {
    const existing = room.state.chatMessages.find(
      (m) => m.memberId === member.memberId && m.clientId === clientId,
    );
    if (existing) return existing;
  }
  const text = String(frame.text || "").replace(/[\u0000-\u0008\u000b\u000c\u000e-\u001f\u007f-\u009f\u202a-\u202e\u2066-\u2069\ufeff]/g, "").trim();
  const image = typeof frame.image === "string" ? frame.image : "";
  const mediaKind = image.match(/^data:(image\/jpeg|image\/gif|video\/mp4);base64,([A-Za-z0-9+/=]+)$/);
  const mediaHead = mediaKind ? mediaKind[2].slice(0, 16) : "";
  const magicOk = mediaKind && (
    (mediaKind[1] === "image/jpeg" && mediaHead.startsWith("/9j/")) ||
    (mediaKind[1] === "image/gif" && (mediaHead.startsWith("R0lGODlh") || mediaHead.startsWith("R0lGODdh"))) ||
    (mediaKind[1] === "video/mp4" && /^[A-Za-z0-9+/]{4}ZnR5c/.test(mediaHead))
  );
  if (image && (!magicOk || image.length > 1000000)) {
    throw new PartyError(422, "invalid_chat_image", "Chat images must be a JPEG under 300 KB.");
  }
  if ((!text && !image) || [...text].length > 1000) {
    throw new PartyError(422, "invalid_chat", "Chat messages must be between 1 and 1000 characters.");
  }
  let replyToId = null;
  if (typeof frame.replyToId === "string" && frame.replyToId.trim()) {
    replyToId = frame.replyToId.trim();
    if (!room.state.chatMessages.some((m) => m.id === replyToId)) {
      throw new PartyError(404, "chat_not_found", "The message being replied to is no longer in this room.");
    }
  }
  const now = nowMs();
  const retryAfterMs = (member.lastChatAtMs || 0) + CHAT_COOLDOWN_MS - now;
  if (retryAfterMs > 0) {
    throw new PartyError(
      429,
      "chat_cooldown",
      `Wait ${Math.ceil(retryAfterMs / 1000)} seconds before sending another chat message.`,
    );
  }
  if (!room.spendBudget(member.memberId, "chat", CHAT_RATE)) {
    throw new PartyError(429, "chat_rate_limited", "Too many chat messages at once.");
  }
  const message = {
    id: randomHex(12),
    clientId,
    memberId: member.memberId,
    displayName: member.displayName,
    text,
    atMs: now,
    deleted: false,
    reactions: {},
  };
  const avatarUrl = room.memberAvatarUrl(member);
  if (avatarUrl) message.avatarUrl = avatarUrl;
  if (image) message.image = image;
  if (replyToId) message.replyToId = replyToId;
  member.lastChatAtMs = now;
  room.state.chatMessages.push(message);
  // Bound stored media so a room cannot grow without limit.
  let mediaBytes = room.state.chatMessages.reduce(
    (sum, m) => sum + (m.image ? m.image.length : 0), 0,
  );
  while (mediaBytes > 8_000_000) {
    const oldest = room.state.chatMessages.find((m) => m.image && m.id !== message.id);
    if (!oldest) break;
    mediaBytes -= oldest.image.length;
    delete oldest.image;
    oldest.mediaEvicted = true;
  }
  if (room.state.chatMessages.length > CHAT_HISTORY_LIMIT) {
    room.state.chatMessages = room.state.chatMessages.slice(-CHAT_HISTORY_LIMIT);
    if (!room.state.chatMessages.some((m) => m.id === room.state.pinnedMessageId)) {
      room.state.pinnedMessageId = null;
    }
  }
  room.state.touchedAtMs = nowMs();
  return message;
}

export function deleteChat(room, member, messageId) {
  const message = room.state.chatMessages.find((m) => m.id === messageId);
  if (!message) {
    throw new PartyError(404, "chat_not_found", "That message is no longer in this room.");
  }
  if (message.memberId !== member.memberId && !member.isHost && !member.isCoHost) {
    throw new PartyError(403, "chat_delete_forbidden", "Only the sender or host can delete this message.");
  }
  message.deleted = true;
  message.text = "";
  delete message.image;
  message.reactions = {};
  if (room.state.pinnedMessageId === message.id) room.state.pinnedMessageId = null;
  room.state.touchedAtMs = nowMs();
  return message;
}

export function reactToChat(room, member, messageId, emoji) {
  if (!emoji || emoji.length > 16 || /[A-Za-z0-9]/.test(emoji)) {
    throw new PartyError(422, "invalid_reaction", "That reaction is not available.");
  }
  const message = room.state.chatMessages.find((m) => m.id === messageId);
  if (!message) {
    throw new PartyError(404, "chat_not_found", "That message is no longer in this room.");
  }
  if (message.deleted) {
    throw new PartyError(409, "chat_deleted", "That message was deleted.");
  }
  // One reaction per member per message: picking another emoji moves
  // the member's reaction, picking the same one again removes it.
  const hadSame = (message.reactions[emoji] || []).includes(member.memberId);
  for (const key of Object.keys(message.reactions)) {
    message.reactions[key] = message.reactions[key].filter((id) => id !== member.memberId);
    if (message.reactions[key].length === 0) delete message.reactions[key];
  }
  if (!hadSame) {
    message.reactions[emoji] = [...(message.reactions[emoji] || []), member.memberId];
  }
  room.state.touchedAtMs = nowMs();
  return message;
}

export function pinChat(room, member, messageId, pinned) {
  if (!member.isHost && !member.isCoHost) {
    throw new PartyError(403, "host_only", "Only the host or co-host can pin messages.");
  }
  if (!pinned) {
    if (room.state.pinnedMessageId === messageId) room.state.pinnedMessageId = null;
    room.state.touchedAtMs = nowMs();
    return;
  }
  const message = room.state.chatMessages.find((m) => m.id === messageId);
  if (!message) {
    throw new PartyError(404, "chat_not_found", "That message is no longer in this room.");
  }
  if (message.deleted) {
    throw new PartyError(409, "chat_deleted", "That message was deleted.");
  }
  room.state.pinnedMessageId = messageId;
  room.state.touchedAtMs = nowMs();
}

export function setChatMuted(room, member, targetId, muted) {
  if (!member.isHost && !member.isCoHost) {
    throw new PartyError(403, "host_only", "Only the host or co-host can mute chat members.");
  }
  const target = room.state.members[targetId];
  if (!target) {
    throw new PartyError(404, "not_found", "That listener is no longer in this party.");
  }
  if (target.isHost || target.memberId === member.memberId) {
    throw new PartyError(409, "invalid_member", "That member cannot be muted in chat.");
  }
  target.chatMuted = muted;
  room.state.touchedAtMs = nowMs();
}

export function activityFrame(room, member, action, frame) {
  let detail = action;
  const titleOf = (raw) => (raw && typeof raw.title === "string" ? raw.title : "");
  switch (action) {
    case "setTrack": {
      const title = titleOf(frame.track);
      if (title) detail = `Changed the song to "${title}"`;
      break;
    }
    case "queueAdd": {
      const tracks = Array.isArray(frame.tracks) ? frame.tracks : [];
      const title = tracks.length ? titleOf(tracks[0]) : titleOf(frame.track);
      if (title) {
        detail = tracks.length > 1
          ? `Added "${title}" and ${tracks.length - 1} more to the queue`
          : `Added "${title}" to the queue`;
      }
      break;
    }
    case "setQueue":
      detail = `Replaced the queue with ${(frame.queue || []).length} tracks`;
      break;
    case "queueRemove": detail = "Removed a track from the queue"; break;
    case "queueClear": detail = "Cleared upcoming tracks"; break;
    case "queueMove": detail = "Reordered the upcoming queue"; break;
    case "next": detail = "Skipped to the next song"; break;
    case "previous": detail = "Went back to the previous song"; break;
    case "play": detail = "Started playback"; break;
    case "pause": detail = "Paused playback"; break;
    case "seek": detail = "Changed the playback position"; break;
    case "kick": detail = "Removed a listener from the party"; break;
    case "setMaxMembers": detail = room.maxMembers() > 0 ? `Party size stays at ${room.maxMembers()} people maximum` : "Party size is unlimited on this server"; break;
    case "setAutoplay": detail = "Changed AutoPlay"; break;
    case "shuffleQueue": detail = "Shuffled the upcoming queue"; break;
    case "setRepeat": detail = "Changed repeat"; break;
    case "voteSkip": detail = "Voted to skip"; break;
    default: break;
  }
  return {
    type: "activity",
    action,
    by: member.displayName,
    detail,
    atMs: nowMs(),
  };
}
