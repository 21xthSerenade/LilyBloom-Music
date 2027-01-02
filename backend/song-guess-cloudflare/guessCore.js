export const CODE_ALPHABET = "ABCDEFGHJKLMNPQRSTUVWXYZ23456789";
export const CODE_LENGTH = 6;
export const QUESTION_TYPES = ["intro", "lyrics", "artwork"];
export const AVATAR_MAX_BYTES = 32_768;
export const AVATAR_MAX_DIMENSION = 256;

export function normaliseCode(value) {
  const code = String(value || "").toUpperCase().replace(/[^A-Z0-9]/g, "");
  return code.length === CODE_LENGTH ? code : null;
}

export function newCode(random = Math.random) {
  let code = "";
  for (let i = 0; i < CODE_LENGTH; i++) {
    code += CODE_ALPHABET[Math.floor(random() * CODE_ALPHABET.length)];
  }
  return code;
}

export function cleanText(value, max = 160) {
  return String(value || "").replace(/[\u0000-\u001f\u007f-\u009f\u202a-\u202e\u2066-\u2069\ufeff]/g, "").replace(/\s+/g, " ").trim().slice(0, max);
}

export function validateNickname(value) {
  const nickname = cleanText(value, 40);
  if (!nickname) throw new GuessError(400, "nickname_required", "Nickname is required.");
  return nickname;
}

export function validateSong(value) {
  const videoId = cleanText(value?.videoId, 32);
  const title = cleanText(value?.title, 200);
  const artist = cleanText(value?.artist, 160);
  if (!/^[A-Za-z0-9_-]{11}$/.test(videoId) || !title || !artist) {
    throw new GuessError(400, "invalid_song", "Only catalogue songs can be contributed.");
  }
  const thumbnailUrl = cleanText(value?.thumbnailUrl, 600);
  const albumId = cleanText(value?.albumId, 80);
  const albumName = cleanText(value?.albumName, 200);
  return {
    videoId,
    title,
    artist,
    thumbnailUrl: /^https:\/\//i.test(thumbnailUrl) ? thumbnailUrl : null,
    albumId: /^[A-Za-z0-9_-]{1,80}$/.test(albumId) ? albumId : null,
    albumName: albumName || null,
    durationMs: Number.isFinite(value?.durationMs)
      ? Math.max(0, Math.min(3_600_000, Math.round(value.durationMs)))
      : 0,
  };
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
    throw new GuessError(400, "invalid_avatar", "Avatar must be a small JPEG image.");
  }
  let binary;
  try {
    binary = atob(match[1]);
  } catch {
    throw new GuessError(400, "invalid_avatar", "Avatar must be a small JPEG image.");
  }
  if (!binary.length || binary.length > AVATAR_MAX_BYTES) {
    throw new GuessError(413, "avatar_too_large", "Avatar image is too large.");
  }
  const bytes = Uint8Array.from(binary, (char) => char.charCodeAt(0));
  const dimensions = jpegDimensions(bytes);
  if (!dimensions || dimensions.width < 1 || dimensions.height < 1 ||
      dimensions.width > AVATAR_MAX_DIMENSION || dimensions.height > AVATAR_MAX_DIMENSION ||
      bytes[bytes.length - 2] !== 0xff || bytes[bytes.length - 1] !== 0xd9) {
    throw new GuessError(400, "invalid_avatar", "Avatar must be a small JPEG image.");
  }
  return { bytes, contentType: "image/jpeg", width: dimensions.width, height: dimensions.height };
}

/** YouTube/Google profile fallback only; arbitrary remote avatar URLs are rejected. */
export function validateExternalAvatarUrl(value) {
  if (value == null || value === "") return null;
  const text = cleanText(value, 600);
  let url;
  try {
    url = new URL(text);
  } catch {
    throw new GuessError(400, "invalid_avatar_url", "Avatar URL is not supported.");
  }
  const host = url.hostname.toLowerCase();
  const allowed = host === "yt3.googleusercontent.com" ||
    host.endsWith(".googleusercontent.com") || host === "yt3.ggpht.com";
  if (url.protocol !== "https:" || !allowed || url.username || url.password) {
    throw new GuessError(400, "invalid_avatar_url", "Avatar URL is not supported.");
  }
  return url.toString();
}

export class GuessError extends Error {
  constructor(status, code, message) {
    super(message);
    this.status = status;
    this.code = code;
  }
}

export function shuffle(values, random = Math.random) {
  const out = [...values];
  for (let i = out.length - 1; i > 0; i--) {
    const j = Math.floor(random() * (i + 1));
    [out[i], out[j]] = [out[j], out[i]];
  }
  return out;
}

function scriptOf(text) {
  if (/[\u3040-\u30ff\u3400-\u9fff]/.test(text)) return "cjk";
  if (/[\uac00-\ud7af]/.test(text)) return "hangul";
  if (/[\u0600-\u06ff]/.test(text)) return "arabic";
  if (/[\u0e00-\u0e7f]/.test(text)) return "thai";
  if (/[\u0400-\u04ff]/.test(text)) return "cyrillic";
  return "latin";
}

export function songIdentityKey(song) {
  const packaging = /\b(official|music video|video|audio|lyric|lyrics|visualizer|mv|m\/v|hd|4k)\b/i;
  const clean = (value, stripPackaging) => {
    let text = String(value || "").toLowerCase();
    if (stripPackaging) {
      text = text.replace(/\([^)]*\)|\[[^\]]*\]/g, (match) =>
        packaging.test(match) ? " " : match);
      text = text.replace(
        /\s*[-–—|:]\s*(official\s+)?(music\s+video|video|audio|lyric\s+video|visualizer|mv)\s*$/i,
        " ",
      );
    }
    text = text.replace(/\b(feat|ft|featuring)\b.*$/i, " ");
    return text.replace(/[^\p{L}\p{N}]/gu, "");
  };
  const artistKey = clean(song?.artist, false);
  const segments = String(song?.title || "")
    .split(/\s+[-–—|]\s+/)
    .map((segment) => clean(segment, true))
    .filter((segment) => segment && segment !== artistKey);
  const nonLatin = segments.find((segment) =>
    [...segment].some((char) => char.codePointAt(0) > 0x024f));
  const titleKey = !segments.length
    ? clean(song?.title, true)
    : nonLatin && segments.some((segment) =>
        segment !== nonLatin &&
        [...segment].every((char) => char.codePointAt(0) <= 0x024f))
      ? nonLatin
      : segments.join("");
  return `${titleKey}|${artistKey}`;
}

function dedupePool(pool) {
  const byIdentity = new Map();
  for (const song of pool) {
    const key = songIdentityKey(song);
    const existing = byIdentity.get(key);
    if (!existing) {
      byIdentity.set(key, { ...song, contributorIds: [...song.contributorIds] });
    } else {
      existing.contributorIds = [...new Set([
        ...existing.contributorIds,
        ...song.contributorIds,
      ])];
      existing.albumId ||= song.albumId;
      existing.albumName ||= song.albumName;
      existing.thumbnailUrl ||= song.thumbnailUrl;
    }
  }
  return [...byIdentity.values()];
}

function albumKey(song) {
  const name = cleanText(song?.albumName, 200).toLowerCase();
  return name || null;
}

export function buildChoices(correct, pool, random = Math.random, type = "intro") {
  const correctIdentity = songIdentityKey(correct);
  const seenIdentities = new Set([correctIdentity]);
  let candidates = pool.filter((song) => {
    const key = songIdentityKey(song);
    if (seenIdentities.has(key)) return false;
    seenIdentities.add(key);
    return true;
  });
  if (type === "artwork") {
    const correctAlbum = albumKey(correct);
    if (!correctAlbum) return null;
    const seenAlbums = new Set([correctAlbum]);
    candidates = shuffle(candidates, random).filter((song) => {
      const key = albumKey(song);
      if (!key || seenAlbums.has(key)) return false;
      seenAlbums.add(key);
      return true;
    });
    if (candidates.length < 4) return null;
  }
  const ranked = shuffle(candidates, random).sort((a, b) => {
    const score = (song) =>
      (song.artist.toLowerCase() === correct.artist.toLowerCase() ? 4 : 0) +
      (scriptOf(type === "artwork" ? song.albumName : song.title) ===
        scriptOf(type === "artwork" ? correct.albumName : correct.title) ? 2 : 0) +
      (scriptOf(song.artist) === scriptOf(correct.artist) ? 1 : 0);
    return score(b) - score(a);
  });
  return shuffle([correct, ...ranked.slice(0, 4)], random);
}

export function assignQuestions({ players, pool: rawPool, questionCount, random = Math.random }) {
  const pool = dedupePool(rawPool);
  const active = players.filter((player) => player.ready && !player.left);
  const eligibleCounts = active.map((player) =>
    pool.filter((song) => !song.contributorIds.includes(player.id)).length,
  );
  const total = Math.min(questionCount, ...eligibleCounts);
  if (active.length < 2) {
    throw new GuessError(409, "not_enough_players", "At least two ready players are required.");
  }
  if (pool.length < 5 || total < 1) {
    throw new GuessError(409, "pool_too_small", "The shared pool needs at least five different songs.");
  }

  const assignments = {};
  for (const player of active) {
    const eligible = pool.filter((song) => !song.contributorIds.includes(player.id));
    const originCounts = new Map();
    const chosen = [];
    const remaining = shuffle(eligible, random);
    while (chosen.length < total && remaining.length) {
      remaining.sort((a, b) => {
        const originScore = (song) =>
          Math.min(...song.contributorIds.map((id) => originCounts.get(id) || 0));
        return originScore(a) - originScore(b);
      });
      const song = remaining.shift();
      chosen.push(song);
      for (const id of song.contributorIds) {
        originCounts.set(id, (originCounts.get(id) || 0) + 1);
      }
    }
    const types = shuffle(
      Array.from({ length: total }, (_, index) => QUESTION_TYPES[index % QUESTION_TYPES.length]),
      random,
    );
    assignments[player.id] = chosen.map((song, index) => {
      let type = types[index];
      // Distractors also exclude the player's own songs, so a known
      // contribution never gives away that it cannot be the answer.
      const choicePool = eligible.length >= 5 ? eligible : pool;
      let choices = buildChoices(song, choicePool, random, type);
      if (!choices) {
        // Artwork is an album question only when five distinct albums exist.
        type = "intro";
        choices = buildChoices(song, choicePool, random, type);
      }
      return {
        index,
        type,
        videoId: song.videoId,
        choiceIds: choices.map((choice) => choice.videoId),
        correctChoiceId: song.videoId,
        availableAtMs: null,
        preparedAtMs: null,
        audioRequired: false,
        startedAtMs: null,
        hintLevel: 0,
        answered: false,
        correct: false,
        points: 0,
      };
    });
  }
  return { total, assignments };
}

export const QUESTION_PREPARATION_CAP_MS = 15_000;

/** Local romanization/snippet preparation does not eat the speed bonus. */
export function questionStartedAt(availableAtMs, nowMs) {
  const now = Number.isFinite(nowMs) ? nowMs : Date.now();
  if (!Number.isFinite(availableAtMs) || availableAtMs <= 0) return now;
  return Math.min(now, availableAtMs + QUESTION_PREPARATION_CAP_MS);
}

export function scoreAnswer({ correct, hintLevel, elapsedMs, streak }) {
  if (!correct) return 0;
  const base = [1000, 700, 450, 250][Math.max(0, Math.min(3, hintLevel))];
  const speed = Math.round(500 * Math.max(0, 1 - Math.max(0, elapsedMs) / 20_000));
  const streakBonus = Math.min(250, Math.max(0, streak) * 50);
  return base + speed + streakBonus;
}

export function publicPlayer(player, roomCode = "") {
  return {
    id: player.id,
    nickname: player.nickname,
    avatarUrl: player.avatarKind === "room" && player.avatarToken
      ? `/api/rooms/${roomCode}/avatar/${player.id}?v=${player.avatarToken}`
      : player.avatarKind === "external" ? player.avatarUrl || null : null,
    isHost: player.isHost,
    ready: player.ready,
    contributionCount: player.contributions.length,
    score: player.score,
    correct: player.correct,
    answered: player.answered,
    finished: player.finished,
    hintsLeft: player.hintsLeft ?? 5,
    connected: player.connected,
    left: player.left,
  };
}

export function publicState(room) {
  const pool = Object.values(room.pool);
  return {
    code: room.code,
    phase: room.phase,
    hostId: room.hostId,
    questionCount: room.questionCount,
    effectiveQuestionCount: room.effectiveQuestionCount || room.questionCount,
    maxPlayers: room.maxPlayers,
    maxContributions: room.maxContributions,
    poolSize: Object.values(room.players).reduce(
      (sum, player) => sum + player.contributions.length,
      0,
    ),
    uniquePoolSize: pool.length,
    players: Object.values(room.players)
      .sort((a, b) => a.joinedAtMs - b.joinedAtMs)
      .map((player) => publicPlayer(player, room.code)),
    finishedAtMs: room.finishedAtMs || 0,
    serverMs: Date.now(),
  };
}

export function json(body, status = 200, headers = {}) {
  return new Response(JSON.stringify(body), {
    status,
    headers: { "content-type": "application/json; charset=utf-8", "cache-control": "no-store", ...headers },
  });
}

export function jsonError(error) {
  if (error instanceof GuessError) {
    return json({ error: error.code, message: error.message }, error.status);
  }
  return json({ error: "internal_error", message: "The guess server hit an error." }, 500);
}
