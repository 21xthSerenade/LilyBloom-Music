import {
  PLAY_LEAD_MS,
  HEARTBEAT_MS,
  SKIP_VOTE_WINDOW_MS,
  DISCONNECT_GRACE_MS,
  EMPTY_PARTY_TTL_MS,
  PARTY_MAX_AGE_MS,
  CONTROL_RATE,
  FRAME_RATE,
  CHAT_RATE,
  CHAT_HISTORY_LIMIT,
  MAX_UPCOMING_QUEUE,
  SOCKET_PROTOCOL,
  CONTROL_ACTIONS,
  nowMs,
  randomHex,
  PartyError,
  json,
  jsonError,
  isAllowedOrigin,
  bearerToken,
  socketToken,
  validateJoin,
  trackFromWire,
  newPlayback,
  positionAt,
  touchPlayback,
  touchQueue,
  setTrack,
  setQueue,
  addUpcoming,
  playbackWire,
  queueWire,
} from "./partyCore.js";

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

  connectedMemberIds() {
    const ids = new Set();
    for (const ws of this.ctx.getWebSockets()) {
      const attachment = ws.deserializeAttachment();
      if (attachment?.memberId) ids.add(attachment.memberId);
    }
    return ids;
  }

  memberWire(member, connectedIds) {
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

  sortedMembers() {
    return Object.values(this.state.members).sort((a, b) => a.joinedAtMs - b.joinedAtMs);
  }

  partyWire() {
    const connectedIds = this.connectedMemberIds();
    const now = nowMs();
    return {
      code: this.state.code,
      createdAtMs: this.state.createdAtMs,
      maxMembers: 0,
      hostOnlyControl: this.state.hostOnlyControl,
      members: this.sortedMembers().map((m) => this.memberWire(m, connectedIds)),
      playback: playbackWire(this.state.playback, now),
      queue: queueWire(this.state.playback),
      chatMessages: this.state.chatMessages,
      pinnedMessageId: this.state.pinnedMessageId || null,
      serverMs: now,
    };
  }

  membersFrame() {
    const connectedIds = this.connectedMemberIds();
    return {
      type: "members",
      members: this.sortedMembers().map((m) => this.memberWire(m, connectedIds)),
      maxMembers: 0,
      hostOnlyControl: this.state.hostOnlyControl,
      serverMs: nowMs(),
    };
  }

  stateFrame() {
    return {
      type: "state",
      playback: playbackWire(this.state.playback, nowMs()),
      serverMs: nowMs(),
    };
  }

  queueFrame() {
    return { type: "queue", queue: queueWire(this.state.playback), serverMs: nowMs() };
  }

  broadcast(frame, exceptMemberId = "") {
    const text = JSON.stringify(frame);
    for (const ws of this.ctx.getWebSockets()) {
      const attachment = ws.deserializeAttachment();
      if (exceptMemberId && attachment?.memberId === exceptMemberId) continue;
      try {
        ws.send(text);
      } catch {
        // Socket is closing; webSocketClose will clean up.
      }
    }
  }

  sendTo(memberId, frame) {
    const text = JSON.stringify(frame);
    for (const ws of this.ctx.getWebSockets()) {
      if (ws.deserializeAttachment()?.memberId !== memberId) continue;
      try {
        ws.send(text);
      } catch {
        // Ignore closing sockets.
      }
    }
  }

  closeMemberSockets(memberId) {
    for (const ws of this.ctx.getWebSockets()) {
      if (ws.deserializeAttachment()?.memberId !== memberId) continue;
      try {
        ws.close(1000, "removed");
      } catch {
        // Already closed.
      }
    }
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
          maxMembers: 0,
          isFull: false,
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
    const origin = request.headers.get("Origin") || "";
    if (origin && !isAllowedOrigin(this.env, origin)) {
      return new Response("origin not allowed", { status: 403 });
    }
    const token = socketToken(request);
    if (!token) return new Response("missing token", { status: 401 });
    const member = this.authenticate(token);
    if (!member) return new Response("bad token", { status: 401 });
    if (request.headers.get("Upgrade") !== "websocket") {
      return new Response("expected websocket", { status: 426 });
    }
    const pair = new WebSocketPair();
    const [client, server] = Object.values(pair);
    this.ctx.acceptWebSocket(server);
    server.serializeAttachment({ memberId: member.memberId });
    member.lastSeenMs = nowMs();
    this.state.touchedAtMs = nowMs();
    this.refreshEmptiness();
    await this.save();
    await this.scheduleAlarm();
    const headers = {};
    const offered = (request.headers.get("Sec-WebSocket-Protocol") || "")
      .split(",")
      .map((s) => s.trim());
    if (offered.includes(SOCKET_PROTOCOL)) {
      headers["Sec-WebSocket-Protocol"] = SOCKET_PROTOCOL;
    }
    server.send(JSON.stringify({
      type: "welcome",
      you: this.memberWire(member, this.connectedMemberIds()),
      party: this.partyWire(),
      serverMs: nowMs(),
    }));
    this.broadcast(this.membersFrame());
    return new Response(null, { status: 101, webSocket: client, headers });
  }

  async webSocketMessage(ws, message) {
    await this.loaded;
    if (!this.state) return;
    const memberId = ws.deserializeAttachment()?.memberId;
    const member = this.state.members[memberId];
    if (!member) return;
    let frame;
    try {
      frame = JSON.parse(typeof message === "string" ? message : new TextDecoder().decode(message));
    } catch {
      return;
    }
    if (!frame?.type) return;
    if (!this.spendBudget(memberId, "frame", FRAME_RATE)) {
      ws.send(JSON.stringify({
        type: "error",
        error: "rate_limited",
        message: "Too many messages at once.",
      }));
      return;
    }
    member.lastSeenMs = nowMs();
    switch (frame.type) {
      case "ping":
        ws.send(JSON.stringify({
          type: "pong",
          clientMs: frame.clientMs,
          serverMs: nowMs(),
        }));
        return;
      case "sync":
        ws.send(JSON.stringify(this.stateFrame()));
        return;
      case "syncQueue":
        ws.send(JSON.stringify(this.queueFrame()));
        return;
      case "report":
        return;
      case "chat":
        await this.handleChat(ws, member, frame);
        return;
      case "control":
        await this.handleControl(ws, member, frame);
        return;
      default:
        return;
    }
  }

  async webSocketClose(ws) {
    await this.loaded;
    if (!this.state) return;
    const memberId = ws.deserializeAttachment()?.memberId;
    const member = this.state.members[memberId];
    if (member) member.lastSeenMs = nowMs();
    this.refreshEmptiness();
    await this.save();
    this.broadcast(this.membersFrame());
    await this.scheduleAlarm();
  }

  async webSocketError(ws) {
    await this.webSocketClose(ws);
  }

  async handleChat(ws, member, frame) {
    const sendError = (error) => {
      ws.send(JSON.stringify({ type: "error", error: error.code, message: error.message }));
    };
    try {
      const action = frame.action;
      if (action === "send") {
        const message = this.sendChat(member, frame);
        this.broadcast({ type: "chat", message, serverMs: nowMs() });
      } else if (action === "delete") {
        const message = this.deleteChat(member, String(frame.messageId || ""));
        this.broadcast({ type: "chat", message, serverMs: nowMs() });
        this.broadcast({
          type: "chat",
          action: "pinned",
          pinnedMessageId: this.state.pinnedMessageId || "",
          serverMs: nowMs(),
        });
      } else if (action === "react") {
        const message = this.reactToChat(member, String(frame.messageId || ""), String(frame.emoji || ""));
        this.broadcast({ type: "chat", message, serverMs: nowMs() });
      } else if (action === "pin") {
        if (typeof frame.pinned !== "boolean") {
          throw new PartyError(422, "invalid_pin", "Pin must be enabled or disabled.");
        }
        this.pinChat(member, String(frame.messageId || ""), frame.pinned);
        this.broadcast({
          type: "chat",
          action: "pinned",
          pinnedMessageId: this.state.pinnedMessageId || "",
          serverMs: nowMs(),
        });
      } else if (action === "typing") {
        if (member.chatMuted) return;
        this.broadcast({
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
        this.setChatMuted(member, String(frame.memberId || ""), frame.muted);
        this.broadcast(this.membersFrame());
      } else {
        throw new PartyError(422, "unknown_chat_action", "Unknown chat action.");
      }
      if (action !== "typing") this.saveSoon();
    } catch (error) {
      if (error instanceof PartyError) sendError(error);
      else throw error;
    }
  }

  sendChat(member, frame) {
    if (member.chatMuted) {
      throw new PartyError(403, "chat_muted", "You are muted in this room.");
    }
    const clientId = String(frame.clientId || "").trim();
    if (clientId.length > 128) {
      throw new PartyError(422, "invalid_chat", "Chat clientId is too long.");
    }
    if (clientId) {
      const existing = this.state.chatMessages.find(
        (m) => m.memberId === member.memberId && m.clientId === clientId,
      );
      if (existing) return existing;
    }
    const text = String(frame.text || "").trim();
    const image = typeof frame.image === "string" ? frame.image : "";
    if (image && (!image.startsWith("data:image/jpeg;base64,") || image.length > 1000000)) {
      throw new PartyError(422, "invalid_chat_image", "Chat images must be a JPEG under 300 KB.");
    }
    if ((!text && !image) || [...text].length > 1000) {
      throw new PartyError(422, "invalid_chat", "Chat messages must be between 1 and 1000 characters.");
    }
    let replyToId = null;
    if (typeof frame.replyToId === "string" && frame.replyToId.trim()) {
      replyToId = frame.replyToId.trim();
      if (!this.state.chatMessages.some((m) => m.id === replyToId)) {
        throw new PartyError(404, "chat_not_found", "The message being replied to is no longer in this room.");
      }
    }
    if (!this.spendBudget(member.memberId, "chat", CHAT_RATE)) {
      throw new PartyError(429, "chat_rate_limited", "Too many chat messages at once.");
    }
    const message = {
      id: randomHex(12),
      clientId,
      memberId: member.memberId,
      displayName: member.displayName,
      text,
      atMs: nowMs(),
      deleted: false,
      reactions: {},
    };
    if (member.avatarUrl) message.avatarUrl = member.avatarUrl;
    if (image) message.image = image;
    if (replyToId) message.replyToId = replyToId;
    this.state.chatMessages.push(message);
    if (this.state.chatMessages.length > CHAT_HISTORY_LIMIT) {
      this.state.chatMessages = this.state.chatMessages.slice(-CHAT_HISTORY_LIMIT);
      if (!this.state.chatMessages.some((m) => m.id === this.state.pinnedMessageId)) {
        this.state.pinnedMessageId = null;
      }
    }
    this.state.touchedAtMs = nowMs();
    return message;
  }

  deleteChat(member, messageId) {
    const message = this.state.chatMessages.find((m) => m.id === messageId);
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
    if (this.state.pinnedMessageId === message.id) this.state.pinnedMessageId = null;
    this.state.touchedAtMs = nowMs();
    return message;
  }

  reactToChat(member, messageId, emoji) {
    if (!emoji || emoji.length > 16 || /[A-Za-z0-9]/.test(emoji)) {
      throw new PartyError(422, "invalid_reaction", "That reaction is not available.");
    }
    const message = this.state.chatMessages.find((m) => m.id === messageId);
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
    this.state.touchedAtMs = nowMs();
    return message;
  }

  pinChat(member, messageId, pinned) {
    if (!member.isHost && !member.isCoHost) {
      throw new PartyError(403, "host_only", "Only the host or co-host can pin messages.");
    }
    if (!pinned) {
      if (this.state.pinnedMessageId === messageId) this.state.pinnedMessageId = null;
      this.state.touchedAtMs = nowMs();
      return;
    }
    const message = this.state.chatMessages.find((m) => m.id === messageId);
    if (!message) {
      throw new PartyError(404, "chat_not_found", "That message is no longer in this room.");
    }
    if (message.deleted) {
      throw new PartyError(409, "chat_deleted", "That message was deleted.");
    }
    this.state.pinnedMessageId = messageId;
    this.state.touchedAtMs = nowMs();
  }

  setChatMuted(member, targetId, muted) {
    if (!member.isHost && !member.isCoHost) {
      throw new PartyError(403, "host_only", "Only the host or co-host can mute chat members.");
    }
    const target = this.state.members[targetId];
    if (!target) {
      throw new PartyError(404, "not_found", "That listener is no longer in this party.");
    }
    if (target.isHost || target.memberId === member.memberId) {
      throw new PartyError(409, "invalid_member", "That member cannot be muted in chat.");
    }
    target.chatMuted = muted;
    this.state.touchedAtMs = nowMs();
  }

  activityFrame(member, action, frame) {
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
      case "setMaxMembers": detail = "Kept the party unlimited"; break;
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

  applyControl(member, action, frame) {
    const playback = this.state.playback;
    if (CONTROL_ACTIONS.has(action) && this.state.hostOnlyControl && !member.isHost && !member.isCoHost) {
      return [false, "host_only", "Only the host can control the music in this party."];
    }
    const positionMs = typeof frame.positionMs === "number" ? Math.floor(frame.positionMs) : null;
    switch (action) {
      case "play": {
        const startAt = Math.max(0, positionMs ?? positionAt(playback, nowMs()));
        playback.positionMs = startAt;
        playback.isPlaying = true;
        playback.anchorMs = nowMs() + PLAY_LEAD_MS;
        touchPlayback(playback, member.memberId);
        return [true];
      }
      case "pause": {
        playback.positionMs = Math.max(0, positionMs ?? positionAt(playback, nowMs()));
        playback.isPlaying = false;
        playback.anchorMs = nowMs();
        touchPlayback(playback, member.memberId);
        return [true];
      }
      case "seek": {
        if (positionMs == null) return [false, "missing_position", "seek requires positionMs"];
        playback.positionMs = Math.max(0, positionMs);
        playback.anchorMs = nowMs() + (playback.isPlaying ? PLAY_LEAD_MS : 0);
        touchPlayback(playback, member.memberId);
        return [true];
      }
      case "setTrack": {
        const track = trackFromWire(frame.track);
        if (!track) return [false, "invalid_track", "Track must include videoId"];
        setTrack(
          playback,
          member,
          track,
          positionMs ?? 0,
          frame.isPlaying !== false,
          Number.isInteger(frame.queueIndex) ? frame.queueIndex : null,
        );
        return [true];
      }
      case "setQueue": {
        const tracks = (Array.isArray(frame.queue) ? frame.queue : [])
          .map(trackFromWire)
          .filter(Boolean);
        setQueue(playback, member, tracks, Number.isInteger(frame.queueIndex) ? frame.queueIndex : -1);
        return [true];
      }
      case "queueAdd": {
        let tracks = [];
        if (frame.track) {
          const track = trackFromWire(frame.track);
          if (track) tracks = [track];
        } else if (Array.isArray(frame.tracks)) {
          tracks = frame.tracks.map(trackFromWire).filter(Boolean);
        }
        tracks.forEach((t) => { if (!t.addedBy) t.addedBy = member.displayName; });
        const [ok, reason] = addUpcoming(playback, member, tracks, frame.playNext === true);
        if (!ok) {
          return [false, reason, reason === "queue_full"
            ? `Queue is full (maximum ${MAX_UPCOMING_QUEUE} upcoming songs).`
            : "Could not add track to queue."];
        }
        return [true];
      }
      case "queueRemove": {
        let videoId = String(frame.videoId || "");
        if (!videoId && Number.isInteger(frame.index)) {
          videoId = playback.queue[frame.index]?.videoId || "";
        }
        if (!videoId) return [false, "missing_track", "queueRemove requires videoId or index"];
        let match = Number.isInteger(frame.index) &&
          playback.queue[frame.index]?.videoId === videoId ? frame.index : -1;
        if (match === -1) {
          match = playback.queue.findIndex(
            (track, i) => i !== playback.queueIndex && track.videoId === videoId,
          );
        }
        if (match === -1 || match === playback.queueIndex) {
          return [false, "not_found", "Track cannot be removed from the queue"];
        }
        playback.queue.splice(match, 1);
        if (playback.queueIndex > match) playback.queueIndex -= 1;
        touchQueue(playback, member.memberId);
        return [true];
      }
      case "queueClear": {
        if (playback.queueIndex >= 0) {
          if (playback.queue.length <= playback.queueIndex + 1) {
            return [false, "no_upcoming", "No upcoming tracks to clear"];
          }
          playback.queue = playback.queue.slice(0, playback.queueIndex + 1);
        } else {
          if (playback.queue.length === 0) return [false, "no_upcoming", "No upcoming tracks to clear"];
          playback.queue = [];
        }
        touchQueue(playback, member.memberId);
        return [true];
      }
      case "queueMove": {
        let fromIndex = frame.fromIndex;
        const toIndex = frame.toIndex;
        if (!Number.isInteger(fromIndex) || !Number.isInteger(toIndex)) {
          return [false, "missing_indices", "queueMove requires fromIndex and toIndex"];
        }
        const videoId = String(frame.videoId || "");
        if (videoId && !(fromIndex >= 0 && fromIndex < playback.queue.length &&
            playback.queue[fromIndex].videoId === videoId)) {
          const match = playback.queue.findIndex(
            (track, i) => i !== playback.queueIndex && track.videoId === videoId,
          );
          if (match === -1) return [false, "invalid_move", "Invalid queue move indices"];
          fromIndex = match;
        }
        if (fromIndex < 0 || fromIndex >= playback.queue.length ||
            toIndex < 0 || toIndex >= playback.queue.length ||
            fromIndex === playback.queueIndex) {
          return [false, "invalid_move", "Invalid queue move indices"];
        }
        if (fromIndex !== toIndex) {
          const currentId = playback.queue[playback.queueIndex]?.videoId;
          const [item] = playback.queue.splice(fromIndex, 1);
          playback.queue.splice(toIndex, 0, item);
          if (currentId) {
            playback.queueIndex = playback.queue.findIndex(
              (track) => track.videoId === currentId,
            );
          }
          touchQueue(playback, member.memberId);
        }
        return [true];
      }
      case "next":
      case "previous": {
        let target = playback.queueIndex + (action === "next" ? 1 : -1);
        if (action === "next" && playback.repeatMode === "one" && playback.track) {
          target = playback.queueIndex;
        } else if (target >= playback.queue.length && playback.repeatMode === "all" && playback.queue.length) {
          target = 0;
        } else if (target < 0 && playback.repeatMode === "all" && playback.queue.length) {
          target = playback.queue.length - 1;
        }
        if (target < 0 || target >= playback.queue.length) {
          return [false, action === "next" ? "end_of_queue" : "start_of_queue",
            action === "next" ? "Already at the end of the queue." : "Already at the beginning of the queue."];
        }
        playback.skipVotes = [];
        playback.skipVoteEndsAtMs = 0;
        setTrack(playback, member, playback.queue[target], 0, true, target);
        return [true];
      }
      case "shuffleQueue": {
        playback.shuffleEnabled = !playback.shuffleEnabled;
        if (playback.shuffleEnabled) {
          const start = Math.max(0, playback.queueIndex + 1);
          for (let i = playback.queue.length - 1; i > start; i--) {
            const j = start + Math.floor(Math.random() * (i - start + 1));
            [playback.queue[i], playback.queue[j]] = [playback.queue[j], playback.queue[i]];
          }
          touchQueue(playback, member.memberId);
        }
        touchPlayback(playback, member.memberId);
        return [true];
      }
      case "setRepeat": {
        if (!["off", "one", "all"].includes(frame.mode)) {
          return [false, "invalid_repeat", "Repeat mode must be off, one, or all."];
        }
        playback.repeatMode = frame.mode;
        touchPlayback(playback, member.memberId);
        return [true];
      }
      case "voteSkip": {
        if (!playback.track) return [false, "no_track", "Nothing is playing."];
        // A vote cast on the previous song can arrive after the skip it
        // helped cause. Counting it on the new song revives the vote UI
        // there, so a vote bound to another track is dropped quietly.
        if (frame.videoId !== playback.track.videoId) {
          return [true, null, null, true];
        }
        playback.skipVotes = playback.skipVotes || [];
        if (playback.skipVotes.includes(member.memberId)) {
          return [true, null, null, true];
        }
        if (!playback.skipVoteEndsAtMs || playback.skipVoteEndsAtMs <= nowMs()) {
          playback.skipVotes = [];
          playback.skipVoteEndsAtMs = nowMs() + SKIP_VOTE_WINDOW_MS;
          this.scheduleAlarm().catch(() => {});
        }
        playback.skipVotes.push(member.memberId);
        const connected = Math.max(1, this.connectedMemberIds().size);
        const needed = Math.floor(connected / 2) + 1;
        if (playback.skipVotes.length >= needed) {
          playback.skipVotes = [];
          playback.skipVoteEndsAtMs = 0;
          let target = playback.queueIndex + 1;
          if (target < 0) target = 0;
          if (target >= playback.queue.length && playback.repeatMode === "all" && playback.queue.length) target = 0;
          if (target >= 0 && target < playback.queue.length) {
            setTrack(playback, member, playback.queue[target], 0, true, target);
          }
        }
        return [true];
      }
      case "setMaxMembers": {
        if (!member.isHost) return [false, "host_only", "Only the host can change the party size."];
        return [true];
      }
      case "setAutoplay": {
        if (typeof frame.enabled !== "boolean") {
          return [false, "invalid_autoplay", "AutoPlay must be enabled or disabled."];
        }
        if (playback.autoplayEnabled !== frame.enabled) {
          playback.autoplayEnabled = frame.enabled;
          playback.updatedBy = member.memberId;
          playback.updatedAtMs = nowMs();
        }
        return [true];
      }
      case "setHostOnlyControl": {
        if (typeof frame.enabled !== "boolean") {
          return [false, "invalid_control_policy", "Host-only control must be enabled or disabled."];
        }
        if (!member.isHost) {
          return [false, "host_only", "Only the host can change who controls the music."];
        }
        this.state.hostOnlyControl = frame.enabled;
        return [true];
      }
      case "setCoHost": {
        if (!member.isHost) return [false, "host_only", "Only the host can choose the co-host."];
        const targetId = String(frame.memberId || "");
        const target = this.state.members[targetId];
        if (!target || target.isHost) {
          return [false, "invalid_member", "Choose another listener as co-host."];
        }
        const enabled = frame.enabled !== false;
        for (const m of Object.values(this.state.members)) m.isCoHost = false;
        target.isCoHost = enabled;
        return [true];
      }
      case "kick": {
        const targetId = String(frame.memberId || "");
        if (!member.isHost && !member.isCoHost) return [false, "host_only", "Only the host or co-host can remove listeners."];
        const target = this.state.members[targetId];
        if (!targetId || targetId === member.memberId || target?.isHost) {
          return [false, "invalid_member", "Choose another listener to remove."];
        }
        if (!this.removeMember(targetId)) {
          return [false, "not_found", "That listener is no longer in this party."];
        }
        this.sendTo(targetId, {
          type: "bye",
          reason: "kicked",
          message: "The host removed you from this party.",
        });
        this.closeMemberSockets(targetId);
        return [true];
      }
      default:
        return [false, "unknown_action", `Unknown control action '${action}'`];
    }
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

