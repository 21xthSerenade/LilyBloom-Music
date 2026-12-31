import {
  HEARTBEAT_MS,
  PARTY_MAX_AGE_MS,
  CONTROL_RATE,
  AVATAR_UPLOADS_PER_MEMBER,
  AVATAR_UPLOAD_INTERVAL_MS,
  partyMaxMembers,
  nowMs,
  randomHex,
  PartyError,
  json,
  jsonError,
  bearerToken,
  validateJoin,
  validateProfile,
  newPlayback,
} from "./partyCore.js";

import { connectedMemberIds as connectedMemberIdsImpl } from "./partyRoomWire.js";
import { memberAvatarUrl as memberAvatarUrlImpl } from "./partyRoomWire.js";
import { memberWire as memberWireImpl } from "./partyRoomWire.js";
import { sortedMembers as sortedMembersImpl } from "./partyRoomWire.js";
import { partyWire as partyWireImpl } from "./partyRoomWire.js";
import { chatHistoryFrame as chatHistoryFrameImpl } from "./partyRoomWire.js";
import { membersFrame as membersFrameImpl } from "./partyRoomWire.js";
import { stateFrame as stateFrameImpl } from "./partyRoomWire.js";
import { queueFrame as queueFrameImpl } from "./partyRoomWire.js";
import { broadcast as broadcastImpl } from "./partyRoomWire.js";
import { sendTo as sendToImpl } from "./partyRoomWire.js";
import { closeMemberSockets as closeMemberSocketsImpl } from "./partyRoomWire.js";
import { handleWebSocket as handleWebSocketImpl } from "./partyRoomSocket.js";
import { webSocketMessage as webSocketMessageImpl } from "./partyRoomSocket.js";
import { webSocketClose as webSocketCloseImpl } from "./partyRoomSocket.js";
import { webSocketError as webSocketErrorImpl } from "./partyRoomSocket.js";
import { handleChat as handleChatImpl } from "./partyRoomChat.js";
import { sendChat as sendChatImpl } from "./partyRoomChat.js";
import { deleteChat as deleteChatImpl } from "./partyRoomChat.js";
import { reactToChat as reactToChatImpl } from "./partyRoomChat.js";
import { pinChat as pinChatImpl } from "./partyRoomChat.js";
import { setChatMuted as setChatMutedImpl } from "./partyRoomChat.js";
import { activityFrame as activityFrameImpl } from "./partyRoomChat.js";
import { applyControl as applyControlImpl } from "./partyRoomControl.js";

export class PartyRoom {
  constructor(ctx, env) {
    this.ctx = ctx;
    this.env = env;
    this.state = null;
    this.budgets = new Map();
    this.pendingAvatarDeletes = new Set();
    this.loaded = ctx.blockConcurrencyWhile(async () => {
      this.state = (await ctx.storage.get("state")) || null;
    });
  }

  async save() {
    if (this.state?.members) {
      for (const member of Object.values(this.state.members)) delete member.plainToken;
    }
    if (this.state) await this.ctx.storage.put("state", this.state);
  }

  saveSoon() {
    const saving = this.save();
    if (this.ctx.waitUntil) this.ctx.waitUntil(saving);
    else saving.catch(() => {});
  }

  maxMembers() {
    return partyMaxMembers(this.env);
  }

  connectedMemberIds() {
    return connectedMemberIdsImpl(this);
  }

  memberAvatarUrl(member) {
    return memberAvatarUrlImpl(this, member);
  }

  memberWire(member, connectedIds) {
    return memberWireImpl(this, member, connectedIds);
  }

  sortedMembers() {
    return sortedMembersImpl(this);
  }

  partyWire() {
    return partyWireImpl(this);
  }

  chatHistoryFrame() {
    return chatHistoryFrameImpl(this);
  }

  membersFrame() {
    return membersFrameImpl(this);
  }

  stateFrame() {
    return stateFrameImpl(this);
  }

  queueFrame() {
    return queueFrameImpl(this);
  }

  broadcast(frame, exceptMemberId = "") {
    return broadcastImpl(this, frame, exceptMemberId);
  }

  sendTo(memberId, frame) {
    return sendToImpl(this, memberId, frame);
  }

  closeMemberSockets(memberId) {
    return closeMemberSocketsImpl(this, memberId);
  }

  async tokenHashOf(token) {
    const digest = await crypto.subtle.digest("SHA-256", new TextEncoder().encode(token));
    return [...new Uint8Array(digest)].map((b) => b.toString(16).padStart(2, "0")).join("");
  }

  async authenticate(token) {
    if (!token) return null;
    const hash = await this.tokenHashOf(token);
    for (const member of Object.values(this.state.members)) {
      if (member.tokenHash && member.tokenHash === hash) return member;
      if (member.token && member.token === token) {
        member.tokenHash = hash;
        delete member.token;
        return member;
      }
    }
    return null;
  }


  async avatarHash(bytes) {
    const digest = await crypto.subtle.digest("SHA-256", bytes);
    return [...new Uint8Array(digest)]
      .map((b) => b.toString(16).padStart(2, "0")).join("");
  }

  refreshChatAvatar(member) {
    const avatarUrl = this.memberAvatarUrl(member);
    for (const message of this.state.chatMessages || []) {
      if (message.memberId !== member.memberId) continue;
      message.displayName = member.displayName;
      if (avatarUrl) message.avatarUrl = avatarUrl;
      else delete message.avatarUrl;
    }
  }

  /** Stores a custom avatar beside, never inside, the room state snapshot. */
  async applyAvatar(member, avatar, { initial = false, refuseOverBudget = false } = {}) {
    const now = nowMs();
    if (avatar.kind === "room") {
      const hash = await this.avatarHash(avatar.uploaded.bytes);
      if (member.avatarKind === "room" && member.avatarHash === hash && member.avatarToken) {
        member.avatarUrl = avatar.url;
        this.refreshChatAvatar(member);
        return true;
      }
      const uploads = member.avatarUploads || 0;
      const overBudget = uploads >= AVATAR_UPLOADS_PER_MEMBER ||
        (!initial && now - (member.avatarUpdatedAtMs || 0) < AVATAR_UPLOAD_INTERVAL_MS);
      if (overBudget) {
        if (refuseOverBudget) {
          throw new PartyError(429, "avatar_rate_limited", "Avatar uploads are rate limited.");
        }
        if (member.avatarKind !== "room") {
          member.avatarKind = avatar.url ? "external" : null;
          member.avatarUrl = avatar.url;
          member.avatarToken = null;
          member.avatarHash = null;
          await this.ctx.storage.delete(`avatar:${member.memberId}`);
          this.refreshChatAvatar(member);
        } else {
          member.avatarUrl = avatar.url;
        }
        return false;
      }
      member.avatarKind = "room";
      member.avatarUrl = avatar.url;
      member.avatarToken ||= randomHex(24);
      member.avatarHash = hash;
      member.avatarUploads = uploads + 1;
      member.avatarUpdatedAtMs = now;
      await this.ctx.storage.put(`avatar:${member.memberId}`, {
        bytes: avatar.uploaded.bytes.buffer,
        contentType: avatar.uploaded.contentType,
      });
      this.refreshChatAvatar(member);
      return true;
    }
    const hadRoomAvatar = member.avatarKind === "room";
    member.avatarKind = avatar.kind;
    member.avatarUrl = avatar.url;
    member.avatarToken = null;
    member.avatarHash = null;
    if (hadRoomAvatar) await this.ctx.storage.delete(`avatar:${member.memberId}`);
    this.refreshChatAvatar(member);
    return true;
  }

  deleteAvatarSoon(memberId) {
    const deleting = Promise.resolve()
      .then(() => this.ctx.storage.delete(`avatar:${memberId}`))
      .catch(() => {})
      .finally(() => this.pendingAvatarDeletes.delete(deleting));
    this.pendingAvatarDeletes.add(deleting);
    if (this.ctx.waitUntil) this.ctx.waitUntil(deleting);
    return deleting;
  }

  async flushAvatarDeletes() {
    await Promise.all([...this.pendingAvatarDeletes]);
  }

  async join(req, rejoinToken) {
    const now = nowMs();
    const banned = this.state.banned || [];
    if (banned.includes(`d:${req.deviceId}`) || banned.includes(`u:${req.userId}`)) {
      throw new PartyError(403, "banned", "You were removed from this party.");
    }
    for (const member of Object.values(this.state.members)) {
      if (member.deviceId !== req.deviceId) continue;
      const rejoinHash = rejoinToken ? await this.tokenHashOf(rejoinToken) : "";
      const tokenOk = (member.tokenHash && member.tokenHash === rejoinHash) ||
        (member.token && member.token === rejoinToken);
      if (!tokenOk) {
        throw new PartyError(
          401,
          "rejoin_denied",
          "This device is already in that party. Rejoin from the app it was joined from.",
        );
      }
      if (member.token) { member.tokenHash = rejoinHash; delete member.token; }
      member.plainToken = rejoinToken;
      member.displayName = req.displayName;
      member.userId = req.userId;
      await this.applyAvatar(member, req.avatar);
      member.lastSeenMs = now;
      this.state.touchedAtMs = now;
      return member;
    }
    const maxMembers = this.maxMembers();
    if (maxMembers > 0 && Object.keys(this.state.members).length >= maxMembers) {
      throw new PartyError(
        409,
        "party_full",
        `This party is full (${maxMembers} people maximum).`,
      );
    }
    const member = {
      memberId: randomHex(8),
      userId: req.userId,
      deviceId: req.deviceId,
      displayName: req.displayName,
      avatarKind: null,
      avatarUrl: null,
      avatarToken: null,
      avatarHash: null,
      avatarUploads: 0,
      avatarUpdatedAtMs: 0,
      profileUpdatedAtMs: now,
      plainToken: randomHex(24),
      isHost: Object.keys(this.state.members).length === 0,
      isCoHost: false,
      joinedAtMs: now,
      lastSeenMs: now,
      chatMuted: false,
    };
    member.tokenHash = await this.tokenHashOf(member.plainToken);
    this.state.members[member.memberId] = member;
    await this.applyAvatar(member, req.avatar, { initial: true });
    this.state.touchedAtMs = now;
    this.state.emptySinceMs = this.state.emptySinceMs ?? now;
    return member;
  }

  removeMember(memberId) {
    const member = this.state.members[memberId];
    if (!member) return null;
    delete this.state.members[memberId];
    this.deleteAvatarSoon(memberId);
    for (const message of this.state.chatMessages || []) {
      if (message.memberId !== memberId) continue;
      if (member.avatarUrl) message.avatarUrl = member.avatarUrl;
      else delete message.avatarUrl;
    }
    if (member.isHost) {
      const next = this.sortedMembers().find((m) => m.isCoHost) || this.sortedMembers()[0];
      if (next) {
        next.isHost = true;
        next.isCoHost = false;
      }
    }
    this.state.touchedAtMs = nowMs();
    this.refreshEmptiness();
    return member;
  }

  refreshEmptiness() {
    if (this.connectedMemberIds().size > 0) {
      this.state.emptySinceMs = null;
    } else if (this.state.emptySinceMs == null) {
      this.state.emptySinceMs = nowMs();
    }
  }

  async scheduleAlarm() {
    let at = nowMs() + HEARTBEAT_MS;
    const ends = this.state?.playback?.skipVoteEndsAtMs || 0;
    if (ends > 0) at = Math.min(at, ends + 50);
    await this.ctx.storage.setAlarm(at);
  }

  async destroyParty() {
    const code = this.state?.code;
    this.state = null;
    await this.ctx.storage.deleteAll();
    if (code && this.env.REGISTRY) {
      const registry = this.env.REGISTRY.getByName("registry");
      await registry.fetch("https://registry.internal/unregister", {
        method: "POST",
        body: JSON.stringify({ code }),
      }).catch(() => {});
    }
  }

  async alarm() {
    await this.loaded;
    if (!this.state) return;
    const now = nowMs();
    const connectedIds = this.connectedMemberIds();
    // Idle or backgrounded members keep their seat: switching apps must not
    // kick anyone or destroy the room. Only the max age ends a party.
    const expired = now - this.state.createdAtMs > PARTY_MAX_AGE_MS;
    if (expired) {
      for (const ws of this.ctx.getWebSockets()) {
        try {
          ws.close(1000, "party expired");
        } catch {
          // Already closed.
        }
      }
      await this.destroyParty();
      return;
    }
    const playback = this.state.playback;
    if ((playback.skipVotes || []).length > 0 && playback.skipVoteEndsAtMs > 0 && now >= playback.skipVoteEndsAtMs) {
      playback.skipVotes = [];
      playback.skipVoteEndsAtMs = 0;
      this.broadcast(this.stateFrame());
      this.broadcast({
        type: "activity",
        action: "voteSkipFailed",
        by: "Room",
        detail: "Vote skip failed, not enough votes",
        atMs: now,
      });
      this.saveSoon();
    }
    if (connectedIds.size > 0) {
      this.broadcast(this.stateFrame());
    }
    await this.scheduleAlarm();
  }

  spendBudget(memberId, kind, rate) {
    const key = `${memberId}:${kind}`;
    const now = nowMs();
    let budget = this.budgets.get(key);
    if (!budget) {
      budget = { tokens: rate, atMs: now };
      this.budgets.set(key, budget);
    }
    const elapsed = Math.max(0, now - budget.atMs) / 1000;
    budget.tokens = Math.min(rate, budget.tokens + elapsed * rate);
    budget.atMs = now;
    if (budget.tokens < 1) return false;
    budget.tokens -= 1;
    return true;
  }

  async fetch(request) {
    await this.loaded;
    const url = new URL(request.url);
    const path = url.pathname;
    try {
      if (path === "/internal/create" && request.method === "POST") {
        if (this.state) return jsonError(409, "code_taken", "Party code is already in use.");
        const body = await request.json();
        const req = validateJoin(body.request);
        const now = nowMs();
        this.state = {
          code: body.code,
          members: {},
          playback: newPlayback(),
          hostOnlyControl: false,
          chatMessages: [],
          pinnedMessageId: null,
          createdAtMs: now,
          touchedAtMs: now,
          emptySinceMs: now,
        };
        if (req.autoplayEnabled != null) {
          this.state.playback.autoplayEnabled = req.autoplayEnabled;
        }
        const member = await this.join(req, "");
        const plainToken = member.plainToken;
        await this.save();
        await this.scheduleAlarm();
        return json({
          code: this.state.code,
          token: plainToken,
          you: this.memberWire(member, this.connectedMemberIds()),
          party: this.partyWire(),
        }, 201);
      }

      if (!this.state) {
        return jsonError(404, "no_such_party", "No party with that code.");
      }

      if (path === "/internal/join" && request.method === "POST") {
        const body = await request.json();
        const req = validateJoin(body.request);
        const member = await this.join(req, body.rejoinToken || "");
        const plainToken = member.plainToken;
        await this.save();
        await this.scheduleAlarm();
        this.broadcast(this.membersFrame());
        this.broadcast(this.chatHistoryFrame());
        return json({
          code: this.state.code,
          token: plainToken,
          you: this.memberWire(member, this.connectedMemberIds()),
          party: this.partyWire(),
        });
      }

      if (path === "/internal/preview" && request.method === "GET") {
        const ordered = this.sortedMembers();
        const host = ordered.find((m) => m.isHost);
        return json({
          code: this.state.code,
          hostName: host?.displayName || "",
          memberCount: ordered.length,
          maxMembers: this.maxMembers(),
          isFull: this.maxMembers() > 0 && ordered.length >= this.maxMembers(),
          members: ordered.map((m) => ({
            displayName: m.displayName,
            avatarUrl: this.memberAvatarUrl(m) || null,
            isHost: m.isHost,
          })),
        });
      }


      const avatarMatch = path.match(/^\/internal\/avatar\/([^/]+)$/);
      if (avatarMatch && request.method === "GET") {
        const owner = this.state.members[decodeURIComponent(avatarMatch[1])];
        if (!owner || owner.avatarKind !== "room" || !owner.avatarToken ||
            url.searchParams.get("v") !== owner.avatarToken) {
          return jsonError(404, "avatar_not_found", "Avatar not found.");
        }
        const stored = await this.ctx.storage.get(`avatar:${owner.memberId}`);
        if (!stored?.bytes) return jsonError(404, "avatar_not_found", "Avatar not found.");
        return new Response(stored.bytes, {
          headers: {
            "Content-Type": stored.contentType || "image/jpeg",
            "Cache-Control": "private, max-age=300",
            "X-Content-Type-Options": "nosniff",
          },
        });
      }

      if (path === "/internal/avatar" && request.method === "POST") {
        const member = await this.authenticate(bearerToken(request));
        if (!member) return jsonError(401, "bad_token", "This device is not a member of that party.");
        const profile = validateProfile(await request.json());
        const now = nowMs();
        const nameChanged = member.displayName !== profile.displayName;
        if (nameChanged && now - (member.profileUpdatedAtMs || 0) < 1000) {
          return jsonError(429, "profile_rate_limited", "Profile updates are rate limited.");
        }
        const previousName = member.displayName;
        member.displayName = profile.displayName;
        try {
          await this.applyAvatar(member, profile.avatar, { refuseOverBudget: true });
        } catch (error) {
          member.displayName = previousName;
          throw error;
        }
        member.profileUpdatedAtMs = now;
        member.lastSeenMs = now;
        this.state.touchedAtMs = now;
        this.refreshChatAvatar(member);
        await this.save();
        this.broadcast(this.membersFrame());
        this.broadcast(this.chatHistoryFrame());
        return json({
          code: this.state.code,
          you: this.memberWire(member, this.connectedMemberIds()),
          party: this.partyWire(),
        });
      }

      if (path === "/internal/get" && request.method === "GET") {
        const member = await this.authenticate(bearerToken(request));
        if (!member) return jsonError(401, "bad_token", "This device is not a member of that party.");
        return json(this.partyWire());
      }

      if (path === "/internal/leave" && request.method === "POST") {
        const member = await this.authenticate(bearerToken(request));
        if (!member) return jsonError(401, "bad_token", "This device is not a member of that party.");
        const memberId = member.memberId;
        this.removeMember(memberId);
        await this.flushAvatarDeletes();
        this.sendTo(memberId, { type: "bye", reason: "left" });
        this.closeMemberSockets(memberId);
        if (Object.keys(this.state.members).length === 0) {
          await this.destroyParty();
          return json({ ok: true });
        }
        await this.save();
        this.broadcast(this.membersFrame(), memberId);
        this.broadcast(this.chatHistoryFrame(), memberId);
        return json({ ok: true });
      }

      if (path === "/internal/invite" && request.method === "GET") {
        return json({
          code: this.state.code,
          memberCount: Object.keys(this.state.members).length,
          title: this.state.playback.track?.title || "",
          artist: this.state.playback.track?.artist || "",
        });
      }

      if (path === "/internal/ws") {
        return this.handleWebSocket(request);
      }

      return jsonError(404, "not_found", "Not found.");
    } catch (error) {
      if (error instanceof PartyError) {
        return jsonError(error.status, error.code, error.message);
      }
      throw error;
    }
  }

  async handleWebSocket(request) {
    return handleWebSocketImpl(this, request);
  }

  async webSocketMessage(ws, message) {
    return webSocketMessageImpl(this, ws, message);
  }

  async webSocketClose(ws) {
    return webSocketCloseImpl(this, ws);
  }

  async webSocketError(ws) {
    return webSocketErrorImpl(this, ws);
  }

  async handleChat(ws, member, frame) {
    return handleChatImpl(this, ws, member, frame);
  }

  sendChat(member, frame) {
    return sendChatImpl(this, member, frame);
  }

  deleteChat(member, messageId) {
    return deleteChatImpl(this, member, messageId);
  }

  reactToChat(member, messageId, emoji) {
    return reactToChatImpl(this, member, messageId, emoji);
  }

  pinChat(member, messageId, pinned) {
    return pinChatImpl(this, member, messageId, pinned);
  }

  setChatMuted(member, targetId, muted) {
    return setChatMutedImpl(this, member, targetId, muted);
  }

  activityFrame(member, action, frame) {
    return activityFrameImpl(this, member, action, frame);
  }

  applyControl(member, action, frame) {
    return applyControlImpl(this, member, action, frame);
  }

  async handleControl(ws, member, frame) {
    if (!this.spendBudget(member.memberId, "control", CONTROL_RATE)) {
      ws.send(JSON.stringify({
        type: "error",
        error: "rate_limited",
        message: "Too many controls at once.",
      }));
      return;
    }
    const queueBefore = this.state.playback.queueSeq;
    const action = String(frame.action || "");
    const [success, errorCode, errorMessage, quiet] = this.applyControl(member, action, frame);
    if (!success) {
      if (errorCode) {
        ws.send(JSON.stringify({ type: "error", error: errorCode, message: errorMessage }));
      }
      return;
    }
    this.state.touchedAtMs = nowMs();
    if (this.state.playback.queueSeq !== queueBefore) {
      this.broadcast(this.queueFrame());
    }
    this.broadcast(this.stateFrame());
    if (action === "kick") await this.flushAvatarDeletes();
    if (["kick", "unban", "mute", "setMaxMembers", "setHostOnlyControl", "setCoHost"].includes(action)) {
      this.broadcast(this.membersFrame());
    }
    if (action === "kick") this.broadcast(this.chatHistoryFrame());
    if (!quiet) this.broadcast(this.activityFrame(member, action, frame));
    this.saveSoon();
  }
}
