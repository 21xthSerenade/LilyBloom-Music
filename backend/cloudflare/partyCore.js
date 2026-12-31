// LilyBloom Listen Together on Cloudflare Workers + Durable Objects.

import {
  CODE_ALPHABET,
  CODE_LENGTH,
  REQUEST_MAX_BYTES,
  AVATAR_MAX_BYTES,
  AVATAR_MAX_DIMENSION,
  SOCKET_TOKEN_PREFIX,
  nowMs,
} from "./partyConstants.js";

export {
  CODE_ALPHABET,
  CODE_LENGTH,
  PLAY_LEAD_MS,
  HEARTBEAT_MS,
  SKIP_VOTE_WINDOW_MS,
  PARTY_MAX_AGE_MS,
  CONTROL_RATE,
  FRAME_RATE,
  CHAT_RATE,
  CHAT_COOLDOWN_MS,
  CHAT_HISTORY_LIMIT,
  MAX_UPCOMING_QUEUE,
  partyMaxMembers,
  CREATE_RATE_PER_MINUTE,
  PRESENCE_WINDOW_MS,
  PRESENCE_MAX_ENTRIES,
  UUID_RE,
  PLATFORMS,
  REQUEST_MAX_BYTES,
  AVATAR_REQUEST_MAX_BYTES,
  AVATAR_MAX_BYTES,
  AVATAR_MAX_DIMENSION,
  AVATAR_JOIN_RATE_PER_MINUTE,
  AVATAR_UPLOADS_PER_MEMBER,
  AVATAR_UPLOAD_INTERVAL_MS,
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
    headers: { "Content-Type": "application/json", "Cache-Control": "no-store", ...extraHeaders },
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

export async function readJsonBody(request, maxBytes = REQUEST_MAX_BYTES) {
  const text = await request.text();
  if (new TextEncoder().encode(text).length > maxBytes) {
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


function jpegDimensions(bytes) {
  if (bytes.length < 4 || bytes[0] !== 0xff || bytes[1] !== 0xd8) return null;
  let offset = 2;
  while (offset + 9 < bytes.length) {
    if (bytes[offset] !== 0xff) return null;
    let marker = bytes[offset + 1];
    while (marker === 0xff && offset + 2 < bytes.length) {
      offset += 1;
      marker = bytes[offset + 1];
    }
    if (marker === 0xd9 || marker === 0xda) break;
    const length = (bytes[offset + 2] << 8) | bytes[offset + 3];
    if (length < 2 || offset + 2 + length > bytes.length) return null;
    if ([0xc0, 0xc1, 0xc2, 0xc3, 0xc5, 0xc6, 0xc7, 0xc9, 0xca, 0xcb, 0xcd, 0xce, 0xcf]
      .includes(marker)) {
      return {
        height: (bytes[offset + 5] << 8) | bytes[offset + 6],
        width: (bytes[offset + 7] << 8) | bytes[offset + 8],
      };
    }
    offset += 2 + length;
  }
  return null;
}

/** Accepts only the small JPEG data URL produced by the app avatar compressor. */
export function validateAvatarDataUrl(value) {
  if (value == null || value === "") return null;
  const text = String(value);
  const match = text.match(/^data:image\/jpeg;base64,([A-Za-z0-9+/]+={0,2})$/);
  if (!match || match[1].length % 4 !== 0) {
    throw new PartyError(422, "invalid_avatar", "Avatar must be a small JPEG image.");
  }
  let binary;
  try {
    binary = atob(match[1]);
  } catch {
    throw new PartyError(422, "invalid_avatar", "Avatar must be a small JPEG image.");
  }
  if (!binary.length || binary.length > AVATAR_MAX_BYTES) {
    throw new PartyError(413, "avatar_too_large", "Avatar image is too large.");
  }
  const bytes = Uint8Array.from(binary, (char) => char.charCodeAt(0));
  const dimensions = jpegDimensions(bytes);
  if (!dimensions || dimensions.width < 1 || dimensions.height < 1 ||
      dimensions.width > AVATAR_MAX_DIMENSION ||
      dimensions.height > AVATAR_MAX_DIMENSION ||
      bytes[bytes.length - 2] !== 0xff || bytes[bytes.length - 1] !== 0xd9) {
    throw new PartyError(422, "invalid_avatar", "Avatar must be a small JPEG image.");
  }
  return { bytes, contentType: "image/jpeg", width: dimensions.width, height: dimensions.height };
}

function validateAvatarUrl(value) {
  if (value == null) return null;
  const avatar = String(value).trim();
  if (!avatar) return null;
  if (avatar.length > 1000) {
    throw new PartyError(422, "validation_error", "avatarUrl must not exceed 1000 characters");
  }
  let url;
  try { url = new URL(avatar); } catch {
    throw new PartyError(422, "validation_error", "avatarUrl is not supported");
  }
  const host = url.hostname.toLowerCase();
  const allowed = host === "yt3.googleusercontent.com" ||
    host.endsWith(".googleusercontent.com") || host === "yt3.ggpht.com";
  if (url.protocol !== "https:" || !allowed || url.username || url.password) {
    throw new PartyError(422, "validation_error", "avatarUrl is not supported");
  }
  return url.toString();
}

/** Custom room avatar first, external profile URL as fallback. */
export function avatarFromBody(body) {
  const uploaded = validateAvatarDataUrl(body?.avatarDataUrl);
  const url = validateAvatarUrl(body?.avatarUrl);
  if (uploaded) return { kind: "room", uploaded, url };
  return url ? { kind: "external", uploaded: null, url } : { kind: null, uploaded: null, url: null };
}

export function stripUnsafeText(value) {
  return String(value || "").replace(/[\u0000-\u001f\u007f-\u009f\u202a-\u202e\u2066-\u2069\ufeff]/g, "");
}

export function validateProfile(body) {
  const displayName = stripUnsafeText(body?.displayName).trim();
  if (!displayName || displayName.length > 80) {
    throw new PartyError(422, "validation_error", "displayName must be between 1 and 80 characters");
  }
  return { displayName, avatar: avatarFromBody(body) };
}

export function validateJoin(body) {
  const req = {
    userId: String(body?.userId || "").trim(),
    deviceId: String(body?.deviceId || "").trim(),
    displayName: stripUnsafeText(body?.displayName).trim(),
    avatarUrl: null,
    avatar: { kind: null, uploaded: null, url: null },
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
  req.avatar = avatarFromBody(body);
  req.avatarUrl = req.avatar.url;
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
