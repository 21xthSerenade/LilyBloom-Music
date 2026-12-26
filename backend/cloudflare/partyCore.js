// LilyBloom Listen Together on Cloudflare Workers + Durable Objects.
// One PartyRoom object per party code; one Registry object for create
// rate limits, the party ceiling, and presence counts. Wire protocol is
// identical to the Go backend in ../ so the Android client needs no changes
// beyond the default server address.

export const CODE_ALPHABET = "0123456789ABCDEFGHJKMNPQRSTUVWXYZ";
export const CODE_LENGTH = 6;
export const PLAY_LEAD_MS = 350;
export const HEARTBEAT_MS = 5000;
export const SKIP_VOTE_WINDOW_MS = 30000;
export const DISCONNECT_GRACE_MS = 45000;
export const EMPTY_PARTY_TTL_MS = 120000;
export const PARTY_MAX_AGE_MS = 12 * 60 * 60 * 1000;
export const CONTROL_RATE = 25;
export const FRAME_RATE = 30;
export const CHAT_RATE = 5;
export const CHAT_HISTORY_LIMIT = 300;
export const MAX_UPCOMING_QUEUE = 25;
export const MAX_PARTIES = 50;
export const CREATE_RATE_PER_MINUTE = 2;
export const PRESENCE_WINDOW_MS = (300 + 90) * 1000;
export const PRESENCE_MAX_ENTRIES = 200000;
export const INSTALL_MAX_ENTRIES = 200000;
export const CONFIG_RATE_PER_MINUTE = 20;
export const UUID_RE = /^[0-9a-fA-F]{8}-[0-9a-fA-F]{4}-[0-9a-fA-F]{4}-[0-9a-fA-F]{4}-[0-9a-fA-F]{12}$/;
export const PLATFORMS = ["android", "pc", "browser"];
export const REQUEST_MAX_BYTES = 16 * 1024;
export const SOCKET_PROTOCOL = "lilybloom.v1";
export const SOCKET_TOKEN_PREFIX = "lilybloom.token.";
export const REACTIONS = new Set(["❤️", "😂", "🔥", "👏"]);
export const CONTROL_ACTIONS = new Set([
  "play", "pause", "seek", "setTrack", "setQueue", "queueAdd", "queueRemove",
  "queueClear", "queueMove", "next", "previous", "setAutoplay", "shuffleQueue", "setRepeat",
]);

export function nowMs() {
  return Date.now();
}

export function randomHex(bytes) {
  const buf = new Uint8Array(bytes);
  crypto.getRandomValues(buf);
  return [...buf].map((b) => b.toString(16).padStart(2, "0")).join("");
}

export function newCode() {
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

export class PartyError extends Error {
  constructor(status, code, message) {
    super(message);
    this.status = status;
    this.code = code;
  }
}

export function json(data, status = 200, extraHeaders = {}) {
  return new Response(JSON.stringify(data), {
    status,
    headers: { "Content-Type": "application/json", ...extraHeaders },
  });
}

export function jsonError(status, code, message) {
  return json({ error: code, message }, status);
}

export function allowedOrigins(env) {
  return String(env.JAM_ALLOWED_ORIGINS || "")
    .split(",")
    .map((s) => s.trim())
    .filter(Boolean);
}

export function isAllowedOrigin(env, origin) {
  return allowedOrigins(env).includes(origin);
}

export function corsHeaders(env, request) {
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

export function envText(env, key, limit) {
  return String(env[key] || "").trim().slice(0, limit);
}

export function remoteNotice(env, prefix) {
  const notice = {
    id: envText(env, `REMOTE_${prefix}_ID`, 128),
    title: envText(env, `REMOTE_${prefix}_TITLE`, 300),
    body: envText(env, `REMOTE_${prefix}_BODY`, 2000),
    url: envText(env, `REMOTE_${prefix}_URL`, 1000),
    enabled: true,
  };
  return notice.title || notice.body ? notice : null;
}

export function remoteConfig(env, stats) {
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

export async function readJsonBody(request) {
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

export function bearerToken(request) {
  const auth = request.headers.get("Authorization") || "";
  const match = auth.match(/^Bearer\s+(.+)$/i);
  return match ? match[1].trim() : "";
}

export function socketToken(request) {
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

export function validateJoin(body) {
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

export function trackFromWire(raw) {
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

export function newPlayback() {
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

export function positionAt(playback, serverMs) {
  if (!playback.isPlaying) return playback.positionMs;
  const elapsed = Math.max(0, serverMs - playback.anchorMs);
  let pos = playback.positionMs + elapsed;
  const duration = playback.track?.durationMs;
  if (duration > 0 && pos > duration) pos = duration;
  return pos;
}

export function touchPlayback(playback, memberId) {
  playback.seq += 1;
  playback.updatedBy = memberId;
  playback.updatedAtMs = nowMs();
}

export function touchQueue(playback, memberId) {
  playback.queueSeq += 1;
  playback.updatedBy = memberId;
  playback.updatedAtMs = nowMs();
}

export function nearestIndexOf(queue, videoId, around) {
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

export function setTrack(playback, member, track, positionMs, isPlaying, queueIndex) {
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

export function setQueue(playback, member, queue, queueIndex) {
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

export function withoutQueuedAutoplay(queue, queueIndex, tracks) {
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

export function addUpcoming(playback, member, tracks, playNext) {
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

export function upcomingIndexOf(playback, videoId) {
  for (let i = playback.queueIndex + 1; i < playback.queue.length; i++) {
    if (i >= 0 && playback.queue[i].videoId === videoId) return i;
  }
  return -1;
}

export function playbackWire(playback, serverMs) {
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

export function queueWire(playback) {
  return { seq: playback.queueSeq, index: playback.queueIndex, items: playback.queue };
}

