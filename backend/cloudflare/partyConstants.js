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
export const CHAT_COOLDOWN_MS = 5000;
export const CHAT_HISTORY_LIMIT = 300;
export const MAX_UPCOMING_QUEUE = 25;
// Zero means no member limit. The official LilyBloom deployment sets
// PARTY_MAX_MEMBERS=30 in wrangler.jsonc; a self-hosted copy that leaves it
// unset is unlimited, and its operator may set any positive cap instead.
export function partyMaxMembers(env) {
  const raw = env?.PARTY_MAX_MEMBERS;
  if (raw == null || raw === "") return 0;
  const parsed = Number(raw);
  return Number.isInteger(parsed) && parsed > 0 ? parsed : 0;
}
export const CREATE_RATE_PER_MINUTE = 2;
export const PRESENCE_WINDOW_MS = (300 + 90) * 1000;
export const PRESENCE_MAX_ENTRIES = 200000;
export const UUID_RE = /^[0-9a-fA-F]{8}-[0-9a-fA-F]{4}-[0-9a-fA-F]{4}-[0-9a-fA-F]{4}-[0-9a-fA-F]{12}$/;
export const PLATFORMS = ["android", "pc", "browser"];
export const REQUEST_MAX_BYTES = 16 * 1024;
// Create/join/profile carry a compressed custom avatar (32 KiB JPEG, base64
// in JSON); every other request keeps the smaller ceiling above.
export const AVATAR_REQUEST_MAX_BYTES = 64 * 1024;
export const AVATAR_MAX_BYTES = 32 * 1024;
export const AVATAR_MAX_DIMENSION = 256;
export const AVATAR_JOIN_RATE_PER_MINUTE = 20;
export const AVATAR_UPLOADS_PER_MEMBER = 12;
export const AVATAR_UPLOAD_INTERVAL_MS = 10_000;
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
