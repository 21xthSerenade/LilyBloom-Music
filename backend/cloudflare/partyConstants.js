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
