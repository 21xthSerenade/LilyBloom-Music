import {
  HEARTBEAT_MS,
  DISCONNECT_GRACE_MS,
  EMPTY_PARTY_TTL_MS,
  PARTY_MAX_AGE_MS,
  CONTROL_RATE,
  partyMaxMembers,
  nowMs,
  randomHex,
  PartyError,
  json,
  jsonError,
  bearerToken,
  validateJoin,
  newPlayback,
} from "./partyCore.js";

import { connectedMemberIds as connectedMemberIdsImpl } from "./partyRoomWire.js";
import { memberWire as memberWireImpl } from "./partyRoomWire.js";
import { sortedMembers as sortedMembersImpl } from "./partyRoomWire.js";
import { partyWire as partyWireImpl } from "./partyRoomWire.js";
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
    this.loaded = ctx.blockConcurrencyWhile(async () => {
      this.state = (await ctx.storage.get("state")) || null;
    });
  }

  async save() {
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

  memberWire(member, connectedIds) {
    return memberWireImpl(this, member, connectedIds);
  }

  sortedMembers() {
    return sortedMembersImpl(this);
  }

  partyWire() {
    return partyWireImpl(this);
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

  authenticate(token) {
    if (!token) return null;
    for (const member of Object.values(this.state.members)) {
      if (member.token === token) return member;
    }
    return null;
  }

  join(req, rejoinToken) {
    const now = nowMs();
    for (const member of Object.values(this.state.members)) {
      if (member.deviceId !== req.deviceId) continue;
      if (member.token !== rejoinToken) {
        throw new PartyError(
          401,
          "rejoin_denied",
          "This device is already in that party. Rejoin from the app it was joined from.",
        );
      }
      member.displayName = req.displayName;
      member.avatarUrl = req.avatarUrl;
      member.userId = req.userId;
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
      avatarUrl: req.avatarUrl,
      token: randomHex(24),
      isHost: Object.keys(this.state.members).length === 0,
      isCoHost: false,
      joinedAtMs: now,
      lastSeenMs: now,
      chatMuted: false,
    };
    this.state.members[member.memberId] = member;
    this.state.touchedAtMs = now;
    this.state.emptySinceMs = this.state.emptySinceMs ?? now;
    return member;
  }

  removeMember(memberId) {
    const member = this.state.members[memberId];
    if (!member) return null;
    delete this.state.members[memberId];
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
    let changed = false;
    for (const member of Object.values(this.state.members)) {
      if (!connectedIds.has(member.memberId) && now - member.lastSeenMs > DISCONNECT_GRACE_MS) {
        this.removeMember(member.memberId);
        changed = true;
      }
    }
    this.refreshEmptiness();
    const expired =
      now - this.state.createdAtMs > PARTY_MAX_AGE_MS ||
      (this.state.emptySinceMs != null && now - this.state.emptySinceMs > EMPTY_PARTY_TTL_MS);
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
    if (changed) {
      this.broadcast(this.membersFrame());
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
        const member = this.join(req, "");
        await this.save();
        await this.scheduleAlarm();
        return json({
          code: this.state.code,
          token: member.token,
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
        const member = this.join(req, body.rejoinToken || "");
        await this.save();
        await this.scheduleAlarm();
        this.broadcast(this.membersFrame());
        return json({
          code: this.state.code,
          token: member.token,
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
            avatarUrl: m.avatarUrl,
            isHost: m.isHost,
          })),
        });
      }

      if (path === "/internal/get" && request.method === "GET") {
        const member = this.authenticate(bearerToken(request));
        if (!member) return jsonError(401, "bad_token", "This device is not a member of that party.");
        return json(this.partyWire());
      }

      if (path === "/internal/leave" && request.method === "POST") {
        const member = this.authenticate(bearerToken(request));
        if (!member) return jsonError(401, "bad_token", "This device is not a member of that party.");
        const memberId = member.memberId;
        this.removeMember(memberId);
        await this.save();
        this.sendTo(memberId, { type: "bye", reason: "left" });
        this.closeMemberSockets(memberId);
        this.broadcast(this.membersFrame(), memberId);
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
    if (["kick", "setMaxMembers", "setHostOnlyControl", "setCoHost"].includes(action)) {
      this.broadcast(this.membersFrame());
    }
    if (!quiet) this.broadcast(this.activityFrame(member, action, frame));
    this.saveSoon();
  }
}
