// LilyBloom Listen Together on Cloudflare Workers + Durable Objects.
// One PartyRoom object per party code; one Registry object for create
// rate limits, the party ceiling, and presence counts. Wire protocol is
// identical to the Go backend in ../ so the Android client needs no changes
// beyond the default server address.

const CODE_ALPHABET = "0123456789ABCDEFGHJKMNPQRSTUVWXYZ";
const CODE_LENGTH = 6;
const PLAY_LEAD_MS = 350;
const HEARTBEAT_MS = 5000;
const SKIP_VOTE_WINDOW_MS = 30000;
const DISCONNECT_GRACE_MS = 45000;
const EMPTY_PARTY_TTL_MS = 120000;
const PARTY_MAX_AGE_MS = 12 * 60 * 60 * 1000;
const CONTROL_RATE = 25;
const FRAME_RATE = 30;
const CHAT_RATE = 5;
const CHAT_HISTORY_LIMIT = 300;
const MAX_UPCOMING_QUEUE = 25;
const MAX_PARTIES = 50;
const CREATE_RATE_PER_MINUTE = 2;
const PRESENCE_WINDOW_MS = (300 + 90) * 1000;
const PRESENCE_MAX_ENTRIES = 200000;
const INSTALL_MAX_ENTRIES = 200000;
const CONFIG_RATE_PER_MINUTE = 20;
const UUID_RE = /^[0-9a-fA-F]{8}-[0-9a-fA-F]{4}-[0-9a-fA-F]{4}-[0-9a-fA-F]{4}-[0-9a-fA-F]{12}$/;
const PLATFORMS = ["android", "pc", "browser"];
const REQUEST_MAX_BYTES = 16 * 1024;
const SOCKET_PROTOCOL = "lilybloom.v1";
const SOCKET_TOKEN_PREFIX = "lilybloom.token.";
const REACTIONS = new Set(["❤️", "😂", "🔥", "👏"]);
const CONTROL_ACTIONS = new Set([
  "play", "pause", "seek", "setTrack", "setQueue", "queueAdd", "queueRemove",
  "queueClear", "queueMove", "next", "previous", "setAutoplay", "shuffleQueue", "setRepeat",
]);

function nowMs() {
  return Date.now();
}

function randomHex(bytes) {
  const buf = new Uint8Array(bytes);
  crypto.getRandomValues(buf);
  return [...buf].map((b) => b.toString(16).padStart(2, "0")).join("");
}

function newCode() {
  const buf = new Uint8Array(CODE_LENGTH);
  crypto.getRandomValues(buf);
  let code = "";
  for (const byte of buf) code += CODE_ALPHABET[byte % CODE_ALPHABET.length];
  return code;
}

export function normaliseCode(code) {
  let out = "";
  for (const ch of String(code || "").trim().toUpperCase()) {
    if (!/[A-Z0-9]/.test(ch)) continue;
    if (ch === "I" || ch === "L") out += "1";
    else if (ch === "O") out += "0";
    else out += ch;
  }
  return out;
}

class PartyError extends Error {
  constructor(status, code, message) {
    super(message);
    this.status = status;
    this.code = code;
  }
}

function json(data, status = 200, extraHeaders = {}) {
  return new Response(JSON.stringify(data), {
    status,
    headers: { "Content-Type": "application/json", ...extraHeaders },
  });
}

function jsonError(status, code, message) {
  return json({ error: code, message }, status);
}

function allowedOrigins(env) {
  return String(env.JAM_ALLOWED_ORIGINS || "")
    .split(",")
    .map((s) => s.trim())
    .filter(Boolean);
}

function isAllowedOrigin(env, origin) {
  return allowedOrigins(env).includes(origin);
}

function corsHeaders(env, request) {
  const origin = request.headers.get("Origin") || "";
  if (origin && isAllowedOrigin(env, origin)) {
    return {
      "Access-Control-Allow-Origin": origin,
      Vary: "Origin",
      "Access-Control-Allow-Methods": "GET, POST, OPTIONS",
      "Access-Control-Allow-Headers": "Content-Type, Authorization",
    };
  }
  return {};
}

function envText(env, key, limit) {
  return String(env[key] || "").trim().slice(0, limit);
}

function remoteNotice(env, prefix) {
  const notice = {
    id: envText(env, `REMOTE_${prefix}_ID`, 128),
    title: envText(env, `REMOTE_${prefix}_TITLE`, 300),
    body: envText(env, `REMOTE_${prefix}_BODY`, 2000),
    url: envText(env, `REMOTE_${prefix}_URL`, 1000),
    enabled: true,
  };
  return notice.title || notice.body ? notice : null;
}

function remoteConfig(env, stats) {
  const mode = envText(env, "REMOTE_NEW_YEAR_MODE", 16).toLowerCase();
  return {
    version: 1,
    announcement: remoteNotice(env, "ANNOUNCEMENT"),
    banner: remoteNotice(env, "BANNER"),
    event: {
      newYear: {
        mode: ["auto", "on", "off"].includes(mode) ? mode : "auto",
        title: envText(env, "REMOTE_NEW_YEAR_TITLE", 300),
        body: envText(env, "REMOTE_NEW_YEAR_BODY", 2000),
      },
    },
    stats: {
      totalUsers: stats?.totalUsers || 0,
      totalDownloads: stats?.totalDownloads || 0,
      online: stats?.online || 0,
    },
    serverMs: nowMs(),
  };
}

async function readJsonBody(request) {
  const text = await request.text();
  if (new TextEncoder().encode(text).length > REQUEST_MAX_BYTES) {
    throw new PartyError(413, "request_too_large", "Request body is too large.");
  }
  try {
    return JSON.parse(text);
  } catch {
    throw new PartyError(422, "invalid_json", "Malformed JSON body.");
  }
}

function bearerToken(request) {
  const auth = request.headers.get("Authorization") || "";
  const match = auth.match(/^Bearer\s+(.+)$/i);
  return match ? match[1].trim() : "";
}

function socketToken(request) {
  const token = bearerToken(request);
  if (token) return token;
  const protocols = (request.headers.get("Sec-WebSocket-Protocol") || "")
    .split(",")
    .map((s) => s.trim());
  for (const protocol of protocols) {
    if (protocol.startsWith(SOCKET_TOKEN_PREFIX)) {
      return protocol.slice(SOCKET_TOKEN_PREFIX.length);
    }
  }
  return "";
}

function validateJoin(body) {
  const req = {
    userId: String(body?.userId || "").trim(),
    deviceId: String(body?.deviceId || "").trim(),
    displayName: String(body?.displayName || "").trim(),
    avatarUrl: null,
    autoplayEnabled: typeof body?.autoplayEnabled === "boolean" ? body.autoplayEnabled : null,
  };
  if (!req.userId || req.userId.length > 128) {
    throw new PartyError(422, "validation_error", "userId must be between 1 and 128 characters");
  }
  if (!req.deviceId || req.deviceId.length > 128) {
    throw new PartyError(422, "validation_error", "deviceId must be between 1 and 128 characters");
  }
  if (!req.displayName || req.displayName.length > 80) {
    throw new PartyError(422, "validation_error", "displayName must be between 1 and 80 characters");
  }
  if (body?.avatarUrl != null) {
    const avatar = String(body.avatarUrl).trim();
    if (avatar) {
      if (avatar.length > 1000) {
        throw new PartyError(422, "validation_error", "avatarUrl must not exceed 1000 characters");
      }
      if (!avatar.startsWith("http://") && !avatar.startsWith("https://")) {
        throw new PartyError(422, "validation_error", "avatarUrl must be an http(s) URL");
      }
      req.avatarUrl = avatar;
    }
  }
  if (body?.maxMembers != null && Number(body.maxMembers) < 0) {
    throw new PartyError(422, "validation_error", "maxMembers must not be negative");
  }
  return req;
}

function trackFromWire(raw) {
  if (!raw || typeof raw !== "object") return null;
  const videoId = String(raw.videoId || "").slice(0, 128);
  if (!videoId) return null;
  const track = {
    videoId,
    title: String(raw.title || "").slice(0, 300),
    artist: String(raw.artist || "").slice(0, 300),
    fromAutoplay: raw.fromAutoplay === true,
  };
  if (typeof raw.thumbnailUrl === "string" && raw.thumbnailUrl) {
    track.thumbnailUrl = raw.thumbnailUrl.slice(0, 1000);
  }
  if (typeof raw.durationMs === "number" && raw.durationMs > 0) {
    track.durationMs = Math.floor(raw.durationMs);
  }
  if (typeof raw.addedBy === "string" && raw.addedBy) {
    track.addedBy = raw.addedBy.slice(0, 80);
  }
  return track;
}

function newPlayback() {
  const now = nowMs();
  return {
    track: null,
    queue: [],
    queueIndex: -1,
    isPlaying: false,
    positionMs: 0,
    anchorMs: now,
    seq: 0,
    queueSeq: 0,
    updatedBy: null,
    updatedAtMs: now,
    startedBy: null,
    startedByName: null,
    autoplayEnabled: false,
    repeatMode: "off",
    shuffleEnabled: false,
    skipVotes: [],
    skipVoteEndsAtMs: 0,
  };
}

function positionAt(playback, serverMs) {
  if (!playback.isPlaying) return playback.positionMs;
  const elapsed = Math.max(0, serverMs - playback.anchorMs);
  let pos = playback.positionMs + elapsed;
  const duration = playback.track?.durationMs;
  if (duration > 0 && pos > duration) pos = duration;
  return pos;
}

function touchPlayback(playback, memberId) {
  playback.seq += 1;
  playback.updatedBy = memberId;
  playback.updatedAtMs = nowMs();
}

function touchQueue(playback, memberId) {
  playback.queueSeq += 1;
  playback.updatedBy = memberId;
  playback.updatedAtMs = nowMs();
}

function nearestIndexOf(queue, videoId, around) {
  if (around + 1 >= 0 && around + 1 < queue.length && queue[around + 1].videoId === videoId) {
    return around + 1;
  }
  if (around - 1 >= 0 && around - 1 < queue.length && queue[around - 1].videoId === videoId) {
    return around - 1;
  }
  let best = -1;
  let bestDistance = 0;
  queue.forEach((item, i) => {
    if (item.videoId !== videoId) return;
    let distance = i - around;
    if (distance < 0) distance = -distance * 2 + 1;
    if (best === -1 || distance < bestDistance) {
      best = i;
      bestDistance = distance;
    }
  });
  return best;
}

function setTrack(playback, member, track, positionMs, isPlaying, queueIndex) {
  playback.skipVotes = [];
  playback.skipVoteEndsAtMs = 0;
  if (track && !(Number.isInteger(queueIndex) && playback.queue[queueIndex]?.videoId === track.videoId)) {
    const existing = nearestIndexOf(playback.queue, track.videoId, playback.queueIndex);
    if (existing === -1) {
      const insertAt = Math.min(playback.queueIndex + 1, playback.queue.length);
      const queued = { ...track, addedBy: track.addedBy || member.displayName };
      playback.queue.splice(Math.max(0, insertAt), 0, queued);
      queueIndex = Math.max(0, insertAt);
      touchQueue(playback, member.memberId);
    }
  }
  playback.track = track;
  playback.positionMs = Math.max(0, positionMs || 0);
  playback.isPlaying = Boolean(isPlaying && track);
  playback.anchorMs = nowMs() + (playback.isPlaying ? PLAY_LEAD_MS : 0);
  if (
    Number.isInteger(queueIndex) && queueIndex >= 0 && queueIndex < playback.queue.length &&
    track && playback.queue[queueIndex].videoId === track.videoId
  ) {
    playback.queueIndex = queueIndex;
  } else if (track) {
    playback.queueIndex = nearestIndexOf(playback.queue, track.videoId, playback.queueIndex);
  } else if (Number.isInteger(queueIndex)) {
    playback.queueIndex = queueIndex;
  }
  playback.startedBy = member.memberId;
  playback.startedByName = member.displayName;
  touchPlayback(playback, member.memberId);
}

function setQueue(playback, member, queue, queueIndex) {
  const knownAddedBy = new Map(playback.queue.filter((t) => t.addedBy).map((t) => [t.videoId, t.addedBy]));
  queue = queue.map((t) => (t.addedBy || !knownAddedBy.has(t.videoId) ? t : { ...t, addedBy: knownAddedBy.get(t.videoId) }));
  if (playback.track) {
    if (queueIndex < 0 || queueIndex >= queue.length || queue[queueIndex].videoId !== playback.track.videoId) {
      queueIndex = nearestIndexOf(queue, playback.track.videoId, queueIndex);
    }
  }
  if (queueIndex >= 0 && queueIndex < queue.length) {
    const pastAndCurrent = queue.slice(0, queueIndex + 1);
    const upcoming = queue.slice(queueIndex + 1, queueIndex + 1 + MAX_UPCOMING_QUEUE);
    playback.queue = [...pastAndCurrent, ...upcoming];
    playback.queueIndex = queueIndex;
  } else {
    playback.queue = queue.slice(0, 1 + MAX_UPCOMING_QUEUE);
    playback.queueIndex =
      queueIndex >= 0 && queueIndex < playback.queue.length ? queueIndex : -1;
  }
  touchQueue(playback, member.memberId);
}

function withoutQueuedAutoplay(queue, queueIndex, tracks) {
  const waiting = new Set();
  for (let i = queueIndex + 1; i < queue.length; i++) {
    if (i >= 0) waiting.add(queue[i].videoId);
  }
  const out = [];
  for (const track of tracks) {
    if (!track) continue;
    if (track.fromAutoplay) {
      if (waiting.has(track.videoId)) continue;
      waiting.add(track.videoId);
    }
    out.push(track);
  }
  return out;
}

function addUpcoming(playback, member, tracks, playNext) {
  let currentUpcoming = playback.queueIndex >= 0
    ? Math.max(0, playback.queue.length - 1 - playback.queueIndex)
    : playback.queue.length;
  const slotsLeft = MAX_UPCOMING_QUEUE - currentUpcoming;
  if (slotsLeft <= 0) return [false, "queue_full"];
  let toAdd = withoutQueuedAutoplay(playback.queue, playback.queueIndex, tracks);
  if (toAdd.length === 0 && tracks.length > 0) return [true, ""];
  toAdd = toAdd.slice(0, slotsLeft);
  if (toAdd.length === 0) return [false, "no_tracks"];
  if (playNext && playback.queueIndex >= 0 && playback.queueIndex < playback.queue.length) {
    playback.queue.splice(playback.queueIndex + 1, 0, ...toAdd);
  } else {
    playback.queue.push(...toAdd);
  }
  touchQueue(playback, member.memberId);
  return [true, ""];
}

function upcomingIndexOf(playback, videoId) {
  for (let i = playback.queueIndex + 1; i < playback.queue.length; i++) {
    if (i >= 0 && playback.queue[i].videoId === videoId) return i;
  }
  return -1;
}

function playbackWire(playback, serverMs) {
  return {
    seq: playback.seq,
    track: playback.track,
    queueSeq: playback.queueSeq,
    queueIndex: playback.queueIndex,
    queueLength: playback.queue.length,
    isPlaying: playback.isPlaying,
    positionMs: playback.positionMs,
    anchorMs: playback.anchorMs,
    effectivePositionMs: positionAt(playback, serverMs),
    updatedBy: playback.updatedBy,
    startedBy: playback.startedBy,
    startedByName: playback.startedByName,
    autoplayEnabled: playback.autoplayEnabled,
    repeatMode: playback.repeatMode || "off",
    skipVotes: (playback.skipVotes || []).length,
    skipVoters: playback.skipVotes || [],
    skipVoteEndsAtMs: playback.skipVoteEndsAtMs || 0,
    shuffleEnabled: Boolean(playback.shuffleEnabled),
    updatedAtMs: playback.updatedAtMs,
  };
}

function queueWire(playback) {
  return { seq: playback.queueSeq, index: playback.queueIndex, items: playback.queue };
}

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

export class Registry {
  constructor(ctx, env) {
    this.ctx = ctx;
    this.env = env;
    this.state = null;
    this.loaded = ctx.blockConcurrencyWhile(async () => {
      this.state = (await ctx.storage.get("state")) || {
        createHits: {},
        presenceHits: {},
        parties: {},
        presence: {},
        installs: {},
        configHits: {},
      };
      // State saved before remote config has no installs/configHits.
      this.state.createHits ||= {};
      this.state.presenceHits ||= {};
      this.state.parties ||= {};
      this.state.presence ||= {};
      this.state.installs ||= {};
      this.state.configHits ||= {};
    });
  }

  async save() {
    await this.ctx.storage.put("state", this.state);
  }

  allow(hits, ip, limit) {
    const now = nowMs();
    for (const [key, entry] of Object.entries(hits)) {
      if (now - entry.started >= 60000) delete hits[key];
    }
    const entry = hits[ip];
    if (!entry) {
      if (Object.keys(hits).length >= 10000) return false;
      hits[ip] = { started: now, count: 1 };
      return true;
    }
    if (entry.count >= limit) return false;
    entry.count += 1;
    return true;
  }

  pruneParties() {
    const now = nowMs();
    for (const [code, expiresAt] of Object.entries(this.state.parties)) {
      if (expiresAt <= now) delete this.state.parties[code];
    }
  }

  presenceCounts() {
    const now = nowMs();
    const counts = { online: 0, android: 0, pc: 0, browser: 0, updatedAt: now };
    for (const [id, entry] of Object.entries(this.state.presence)) {
      if (now - entry.lastMs > PRESENCE_WINDOW_MS) {
        delete this.state.presence[id];
        continue;
      }
      counts[entry.platform] += 1;
    }
    counts.online = counts.android + counts.pc + counts.browser;
    return counts;
  }

  configStats() {
    // totalUsers/totalDownloads are the unique install count.
    const installs = Object.keys(this.state.installs).length;
    return {
      totalUsers: installs,
      totalDownloads: installs,
      online: this.presenceCounts().online,
    };
  }

  async fetch(request) {
    await this.loaded;
    const url = new URL(request.url);
    const path = url.pathname;
    if (path === "/internal/allow-create" && request.method === "POST") {
      const { ip } = await request.json();
      const allowed = this.allow(this.state.createHits, ip || "unknown", CREATE_RATE_PER_MINUTE);
      await this.save();
      return json({ allowed });
    }
    if (path === "/internal/register" && request.method === "POST") {
      const { code } = await request.json();
      this.pruneParties();
      if (!this.state.parties[code] && Object.keys(this.state.parties).length >= MAX_PARTIES) {
        return json({ allowed: false });
      }
      this.state.parties[code] = nowMs() + PARTY_MAX_AGE_MS;
      await this.save();
      return json({ allowed: true });
    }
    if (path === "/unregister" && request.method === "POST") {
      const { code } = await request.json();
      delete this.state.parties[code];
      await this.save();
      return json({ ok: true });
    }
    if (path === "/internal/presence" && request.method === "POST") {
      const body = await request.json();
      if (!this.allow(this.state.presenceHits, body.ip || "unknown", 20)) {
        await this.save();
        return jsonError(429, "rate_limited", "Too many presence pings from this address.");
      }
      if (body.open) {
        if (this.state.presence[body.id] ||
            Object.keys(this.state.presence).length < PRESENCE_MAX_ENTRIES) {
          this.state.presence[body.id] = { lastMs: nowMs(), platform: body.platform };
        }
      } else {
        delete this.state.presence[body.id];
      }
      await this.save();
      return json({ intervalSec: 300 });
    }
    if (path === "/internal/config" && request.method === "GET") {
      const stats = this.configStats();
      await this.save();
      return json(stats);
    }
    if (path === "/internal/config" && request.method === "POST") {
      const body = await request.json();
      if (!this.allow(this.state.configHits, body.ip || "unknown", CONFIG_RATE_PER_MINUTE)) {
        await this.save();
        return jsonError(429, "rate_limited", "Too many config requests from this address.");
      }
      if (body.installId && !body.statsOptOut) {
        const now = nowMs();
        const existing = this.state.installs[body.installId];
        if (existing) {
          existing.lastMs = now;
          existing.platform = body.platform;
          if (body.version) existing.version = body.version;
        } else if (Object.keys(this.state.installs).length < INSTALL_MAX_ENTRIES) {
          this.state.installs[body.installId] = {
            firstMs: now,
            lastMs: now,
            platform: body.platform,
            version: body.version || "",
          };
        }
      }
      const stats = this.configStats();
      await this.save();
      return json(stats);
    }
    if (path === "/internal/stats" && request.method === "GET") {
      const counts = this.presenceCounts();
      await this.save();
      return json(counts);
    }
    if (path === "/internal/root" && request.method === "GET") {
      this.pruneParties();
      await this.save();
      return json({ parties: Object.keys(this.state.parties).length });
    }
    return jsonError(404, "not_found", "Not found.");
  }
}

function escapeHtml(text) {
  return String(text)
    .replaceAll("&", "&amp;")
    .replaceAll("<", "&lt;")
    .replaceAll(">", "&gt;")
    .replaceAll('"', "&quot;");
}

function invitePage({ code, origin, active, memberCount = 0, title = "", artist = "" }) {
  const deepLink = `lilybloom://party/${encodeURIComponent(code)}?server=${encodeURIComponent(origin)}`;
  const intentUri = `intent://party/${encodeURIComponent(code)}?server=${encodeURIComponent(origin)}#Intent;scheme=lilybloom;end`;
  const body = active
    ? `<div class="badge"><span class="dot"></span>Listen Together • ${memberCount} in party</div>
       <h1>Join the Music Party</h1>
       <p class="subtitle">Opening LilyBloom Music to sync playback in real time.</p>
       <div class="code-box"><div class="code-label">Party Code</div><div class="code">${escapeHtml(code)}</div>
       ${title ? `<div class="now">${escapeHtml(title)} - ${escapeHtml(artist)}</div>` : ""}</div>
       <a class="btn" href="${escapeHtml(intentUri)}">Join Party in LilyBloom Music</a>
       <p class="note">Didn't open automatically? Tap the button above.<br>
       Don't have LilyBloom Music yet? <a href="https://github.com/21xthSerenade/LilyBloom-Music/releases">Download it here</a>.</p>
       <script>setTimeout(function(){window.location.href=/Android/i.test(navigator.userAgent)?${JSON.stringify(intentUri)}:${JSON.stringify(deepLink)};},100);</script>`
    : `<div class="badge"><span class="dot offline"></span>Party Inactive</div>
       <h1>Party Not Found</h1>
       <p class="subtitle">This party code has expired or does not exist on this server.</p>
       <div class="code-box"><div class="code-label">Party Code</div><div class="code dim">${escapeHtml(code)}</div></div>
       <p class="note">Please ask the host for a new invite link.</p>`;
  return `<!DOCTYPE html><html lang="en"><head><meta charset="UTF-8">
<meta name="viewport" content="width=device-width, initial-scale=1.0">
<title>LilyBloom Music Listen Together - Party ${escapeHtml(code)}</title>
<style>*{box-sizing:border-box;margin:0;padding:0}body{background:#0b0b0e;color:#f3f3f7;font-family:-apple-system,BlinkMacSystemFont,"Segoe UI",Roboto,Helvetica,Arial,sans-serif;min-height:100vh;display:flex;align-items:center;justify-content:center;padding:24px}.container{background:rgba(22,22,30,.9);border:1px solid rgba(255,255,255,.08);border-radius:28px;max-width:440px;width:100%;padding:36px 28px;text-align:center}.badge{display:inline-flex;align-items:center;gap:6px;background:rgba(255,255,255,.08);font-size:13px;font-weight:600;padding:6px 14px;border-radius:9999px;margin-bottom:20px}.dot{width:8px;height:8px;background:#00e676;border-radius:50%}.dot.offline{background:#ff5252}h1{font-size:24px;margin-bottom:8px}.subtitle{color:#9e9ea7;font-size:15px;line-height:1.5;margin-bottom:28px}.code-box{background:rgba(255,255,255,.04);border:1px solid rgba(255,255,255,.1);border-radius:18px;padding:16px 20px;margin-bottom:28px}.code-label{font-size:12px;color:#71717a;text-transform:uppercase;letter-spacing:1.5px;margin-bottom:6px}.code{font-family:ui-monospace,Menlo,monospace;font-size:32px;font-weight:800;letter-spacing:6px}.code.dim{color:#a1a1aa}.now{font-size:14px;color:#d1d1d6;margin-top:10px;overflow:hidden;text-overflow:ellipsis;white-space:nowrap}.btn{display:block;width:100%;padding:16px 24px;background:#f3f3f7;color:#0b0b0e;font-size:16px;font-weight:600;text-decoration:none;border-radius:16px}.note{margin-top:24px;font-size:13px;color:#71717a;line-height:1.5}.note a{color:#f3f3f7}</style>
</head><body><div class="container">${body}</div></body></html>`;
}

export default {
  async fetch(request, env) {
    const url = new URL(request.url);
    const path = url.pathname;
    const cors = corsHeaders(env, request);
    if (request.method === "OPTIONS") {
      const origin = request.headers.get("Origin") || "";
      if (origin && !isAllowedOrigin(env, origin)) {
        return new Response("origin not allowed", { status: 403 });
      }
      return new Response(null, { status: 204, headers: cors });
    }
    const withCors = (response) => {
      const headers = new Headers(response.headers);
      for (const [key, value] of Object.entries(cors)) headers.set(key, value);
      return new Response(response.body, { status: response.status, headers });
    };
    const registry = env.REGISTRY.getByName("registry");
    const partyStub = (code) => env.PARTY.getByName(code);
    const clientIp = request.headers.get("CF-Connecting-IP") || "unknown";

    try {
      if (path === "/" && request.method === "GET") {
        const root = await registry.fetch("https://registry.internal/internal/root");
        const { parties } = await root.json();
        return withCors(json({
          service: "lilybloom-listen-together",
          parties,
          serverMs: nowMs(),
        }));
      }
      if (path === "/healthz" && request.method === "GET") {
        return withCors(json({ ok: true, serverMs: nowMs() }));
      }
      if (path === "/api/time" && request.method === "GET") {
        return withCors(json({ serverMs: nowMs() }));
      }
      if (path === "/api/parties" && request.method === "POST") {
        const body = await readJsonBody(request);
        validateJoin(body);
        const allowResponse = await registry.fetch("https://registry.internal/internal/allow-create", {
          method: "POST",
          body: JSON.stringify({ ip: clientIp }),
        });
        const { allowed } = await allowResponse.json();
        if (!allowed) {
          return withCors(jsonError(429, "create_rate_limited",
            "You can create up to two parties per minute. Please try again shortly."));
        }
        for (let attempt = 0; attempt < 12; attempt++) {
          const code = newCode();
          const registerResponse = await registry.fetch("https://registry.internal/internal/register", {
            method: "POST",
            body: JSON.stringify({ code }),
          });
          const registration = await registerResponse.json();
          if (!registration.allowed) {
            return withCors(jsonError(503, "server_full",
              "The party server is busy. Please try again in a few minutes."));
          }
          const response = await partyStub(code).fetch("https://party.internal/internal/create", {
            method: "POST",
            body: JSON.stringify({ code, request: body }),
          });
          if (response.status !== 409) return withCors(response);
          await registry.fetch("https://registry.internal/unregister", {
            method: "POST",
            body: JSON.stringify({ code }),
          });
        }
        return withCors(jsonError(503, "code_exhausted", "Could not allocate a party code."));
      }

      const partyMatch = path.match(/^\/api\/parties\/([^/]+)(\/join|\/preview|\/leave)?$/);
      if (partyMatch) {
        const code = normaliseCode(decodeURIComponent(partyMatch[1]));
        const suffix = partyMatch[2] || "";
        if (suffix === "/join" && request.method === "POST") {
          const body = await readJsonBody(request);
          validateJoin(body);
          const response = await partyStub(code).fetch("https://party.internal/internal/join", {
            method: "POST",
            body: JSON.stringify({ request: body, rejoinToken: bearerToken(request) }),
          });
          return withCors(response);
        }
        if (suffix === "/preview" && request.method === "GET") {
          return withCors(await partyStub(code).fetch("https://party.internal/internal/preview"));
        }
        if (suffix === "/leave" && request.method === "POST") {
          if (!bearerToken(request)) {
            return withCors(jsonError(401, "unauthorized", "Missing bearer token."));
          }
          return withCors(await partyStub(code).fetch("https://party.internal/internal/leave", {
            method: "POST",
            headers: request.headers,
          }));
        }
        if (!suffix && request.method === "GET") {
          if (!bearerToken(request)) {
            return withCors(jsonError(401, "unauthorized", "Missing bearer token."));
          }
          return withCors(await partyStub(code).fetch("https://party.internal/internal/get", {
            headers: request.headers,
          }));
        }
      }

      if (path === "/api/presence" && request.method === "POST") {
        const body = await readJsonBody(request);
        const id = String(body?.id || "");
        if (!UUID_RE.test(id)) {
          return withCors(jsonError(422, "invalid_id", "id must be a UUID."));
        }
        if (!PLATFORMS.includes(body?.platform)) {
          return withCors(jsonError(422, "invalid_platform", "platform must be android, pc or browser."));
        }
        if (typeof body?.open !== "boolean") {
          return withCors(jsonError(422, "invalid_open", "open must be true or false."));
        }
        const origin = request.headers.get("Origin") || "";
        if ((body.platform === "browser") !== Boolean(origin) ||
            (origin && !isAllowedOrigin(env, origin))) {
          return withCors(jsonError(403, "origin_not_allowed",
            "Presence is only accepted from the apps and the web player."));
        }
        const response = await registry.fetch("https://registry.internal/internal/presence", {
          method: "POST",
          body: JSON.stringify({ id, platform: body.platform, open: body.open, ip: clientIp }),
        });
        return withCors(response);
      }

      if (path === "/api/config" && request.method === "GET") {
        const response = await registry.fetch("https://registry.internal/internal/config");
        return withCors(json(remoteConfig(env, await response.json())));
      }

      if (path === "/api/config" && request.method === "POST") {
        const body = await readJsonBody(request);
        if (!body || typeof body !== "object" || Array.isArray(body)) {
          return withCors(jsonError(422, "validation_error", "Body must be a JSON object."));
        }
        if (!PLATFORMS.includes(body.platform)) {
          return withCors(jsonError(422, "invalid_platform", "platform must be android, pc or browser."));
        }
        let installId = body.installId == null ? "" : body.installId;
        if (typeof installId !== "string" || (installId && !UUID_RE.test(installId))) {
          return withCors(jsonError(422, "invalid_id", "installId must be a UUID."));
        }
        installId = installId.toLowerCase();
        if (body.version != null && typeof body.version !== "string") {
          return withCors(jsonError(422, "validation_error", "version must be a string."));
        }
        if (body.statsOptOut != null && typeof body.statsOptOut !== "boolean") {
          return withCors(jsonError(422, "validation_error", "statsOptOut must be true or false."));
        }
        const origin = request.headers.get("Origin") || "";
        if ((body.platform === "browser") !== Boolean(origin) ||
            (origin && !isAllowedOrigin(env, origin))) {
          return withCors(jsonError(403, "origin_not_allowed",
            "Config is only accepted from the apps and the web player."));
        }
        const response = await registry.fetch("https://registry.internal/internal/config", {
          method: "POST",
          body: JSON.stringify({
            ip: clientIp,
            installId,
            platform: body.platform,
            version: String(body.version || "").trim().slice(0, 64),
            statsOptOut: body.statsOptOut === true,
          }),
        });
        if (!response.ok) return withCors(response);
        return withCors(json(remoteConfig(env, await response.json())));
      }

      if (path === "/api/stats/live" && request.method === "GET") {
        const response = await registry.fetch("https://registry.internal/internal/stats");
        const counts = await response.json();
        return json(counts, 200, {
          "Access-Control-Allow-Origin": "*",
          "Cache-Control": "public, max-age=15",
        });
      }

      if (path === "/api/stats/live/badge.svg" && request.method === "GET") {
        const response = await registry.fetch("https://registry.internal/internal/stats");
        const counts = await response.json();
        const value = String(counts.online);
        const valueWidth = 8.25 * value.length + 24;
        const width = 124.25 + valueWidth;
        const svg = `<svg xmlns="http://www.w3.org/2000/svg" width="${width}" height="28" role="img" aria-label="LISTENING NOW: ${value}"><title>LISTENING NOW: ${value}</title><g shape-rendering="crispEdges"><rect width="124.25" height="28" fill="#0d1117"/><rect x="124.25" width="${valueWidth}" height="28" fill="#fb4f67"/></g><g fill="#fff" text-anchor="middle" font-family="Verdana,Geneva,DejaVu Sans,sans-serif" text-rendering="geometricPrecision" font-size="100"><text transform="scale(.1)" x="621.25" y="175" textLength="1002.5">LISTENING NOW</text><text transform="scale(.1)" x="${(124.25 + valueWidth / 2) * 10}" y="175" textLength="${82.5 * value.length}" font-weight="bold">${value}</text></g></svg>`;
        return new Response(svg, {
          headers: {
            "Access-Control-Allow-Origin": "*",
            "Content-Type": "image/svg+xml;charset=utf-8",
            "Cache-Control": "no-cache, no-store, must-revalidate, max-age=0",
          },
        });
      }

      const inviteMatch = path.match(/^\/invite\/([^/]+)$/);
      if (inviteMatch && request.method === "GET") {
        const rawCode = decodeURIComponent(inviteMatch[1]);
        const code = normaliseCode(rawCode);
        const origin = env.JAM_PUBLIC_ORIGIN || url.origin;
        if (code.length !== CODE_LENGTH) {
          return new Response(invitePage({ code: rawCode, origin, active: false }), {
            status: 400,
            headers: { "Content-Type": "text/html; charset=utf-8" },
          });
        }
        const response = await partyStub(code).fetch("https://party.internal/internal/invite");
        if (!response.ok) {
          return new Response(invitePage({ code, origin, active: false }), {
            status: 404,
            headers: { "Content-Type": "text/html; charset=utf-8" },
          });
        }
        const info = await response.json();
        return new Response(invitePage({
          code,
          origin,
          active: true,
          memberCount: info.memberCount,
          title: info.title,
          artist: info.artist,
        }), { headers: { "Content-Type": "text/html; charset=utf-8" } });
      }

      const wsMatch = path.match(/^\/ws\/parties\/([^/]+)$/);
      if (wsMatch && request.method === "GET") {
        const code = normaliseCode(decodeURIComponent(wsMatch[1]));
        return partyStub(code).fetch("https://party.internal/internal/ws", {
          headers: request.headers,
        });
      }

      return withCors(jsonError(404, "not_found", "Not found."));
    } catch (error) {
      if (error instanceof PartyError) {
        return withCors(jsonError(error.status, error.code, error.message));
      }
      throw error;
    }
  },
};
