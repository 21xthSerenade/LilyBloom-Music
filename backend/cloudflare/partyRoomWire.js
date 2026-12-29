// Wire shapes and socket fan-out for PartyRoom; the room is passed in explicitly.

import {
  MAX_MEMBERS,
  nowMs,
  playbackWire,
  queueWire,
} from "./partyCore.js";

export function connectedMemberIds(room) {
  const ids = new Set();
  for (const ws of room.ctx.getWebSockets()) {
    const attachment = ws.deserializeAttachment();
    if (attachment?.memberId) ids.add(attachment.memberId);
  }
  return ids;
}

export function memberWire(room, member, connectedIds) {
  return {
    memberId: member.memberId,
    userId: member.userId,
    displayName: member.displayName,
    avatarUrl: member.avatarUrl || undefined,
    isHost: member.isHost,
    isCoHost: Boolean(member.isCoHost),
    connected: connectedIds.has(member.memberId),
    joinedAtMs: member.joinedAtMs,
    lastSeenMs: member.lastSeenMs,
    chatMuted: Boolean(member.chatMuted),
  };
}

export function sortedMembers(room) {
  return Object.values(room.state.members).sort((a, b) => a.joinedAtMs - b.joinedAtMs);
}

export function partyWire(room) {
  const connectedIds = room.connectedMemberIds();
  const now = nowMs();
  return {
    code: room.state.code,
    createdAtMs: room.state.createdAtMs,
    maxMembers: MAX_MEMBERS,
    hostOnlyControl: room.state.hostOnlyControl,
    members: room.sortedMembers().map((m) => room.memberWire(m, connectedIds)),
    playback: playbackWire(room.state.playback, now),
    queue: queueWire(room.state.playback),
    chatMessages: room.state.chatMessages,
    pinnedMessageId: room.state.pinnedMessageId || null,
    serverMs: now,
  };
}

export function membersFrame(room) {
  const connectedIds = room.connectedMemberIds();
  return {
    type: "members",
    members: room.sortedMembers().map((m) => room.memberWire(m, connectedIds)),
    maxMembers: MAX_MEMBERS,
    hostOnlyControl: room.state.hostOnlyControl,
    serverMs: nowMs(),
  };
}

export function stateFrame(room) {
  return {
    type: "state",
    playback: playbackWire(room.state.playback, nowMs()),
    serverMs: nowMs(),
  };
}

export function queueFrame(room) {
  return { type: "queue", queue: queueWire(room.state.playback), serverMs: nowMs() };
}

export function broadcast(room, frame, exceptMemberId = "") {
  const text = JSON.stringify(frame);
  for (const ws of room.ctx.getWebSockets()) {
    const attachment = ws.deserializeAttachment();
    if (exceptMemberId && attachment?.memberId === exceptMemberId) continue;
    try {
      ws.send(text);
    } catch {
      // Socket is closing; webSocketClose will clean up.
    }
  }
}

export function sendTo(room, memberId, frame) {
  const text = JSON.stringify(frame);
  for (const ws of room.ctx.getWebSockets()) {
    if (ws.deserializeAttachment()?.memberId !== memberId) continue;
    try {
      ws.send(text);
    } catch {
      // Ignore closing sockets.
    }
  }
}

export function closeMemberSockets(room, memberId) {
  for (const ws of room.ctx.getWebSockets()) {
    if (ws.deserializeAttachment()?.memberId !== memberId) continue;
    try {
      ws.close(1000, "removed");
    } catch {
      // Already closed.
    }
  }
}

