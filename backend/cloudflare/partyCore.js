// LilyBloom Listen Together on Cloudflare Workers + Durable Objects.
// One PartyRoom object per party code; one Registry object for create
// rate limits, the party ceiling, and presence counts. Wire protocol is
// identical to the Go backend in ../ so the Android client needs no changes
// beyond the default server address.

import {
  CODE_ALPHABET,
  CODE_LENGTH,
  REQUEST_MAX_BYTES,
  SOCKET_TOKEN_PREFIX,
  nowMs,
} from "./partyConstants.js";

export {
  CODE_ALPHABET,
  CODE_LENGTH,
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
  MAX_PARTIES,
  CREATE_RATE_PER_MINUTE,
  PRESENCE_WINDOW_MS,
  PRESENCE_MAX_ENTRIES,
  INSTALL_MAX_ENTRIES,
  CONFIG_RATE_PER_MINUTE,
  UUID_RE,
  PLATFORMS,
  REQUEST_MAX_BYTES,
  SOCKET_PROTOCOL,
  SOCKET_TOKEN_PREFIX,
  REACTIONS,
  CONTROL_ACTIONS,
  nowMs,
} from "./partyConstants.js";
export {
  newPlayback,
  positionAt,
  touchPlayback,
  touchQueue,
  nearestIndexOf,
  setTrack,
  setQueue,
  withoutQueuedAutoplay,
  addUpcoming,
  upcomingIndexOf,
  playbackWire,
  queueWire,
} from "./partyPlayback.js";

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
