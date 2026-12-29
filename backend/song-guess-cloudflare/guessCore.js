export const CODE_ALPHABET = "ABCDEFGHJKLMNPQRSTUVWXYZ23456789";
export const CODE_LENGTH = 6;
export const QUESTION_TYPES = ["intro", "lyrics", "artwork"];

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
  return String(value || "").replace(/\s+/g, " ").trim().slice(0, max);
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
  return {
    videoId,
    title,
    artist,
    thumbnailUrl: /^https:\/\//i.test(thumbnailUrl) ? thumbnailUrl : null,
    durationMs: Number.isFinite(value?.durationMs)
      ? Math.max(0, Math.min(3_600_000, Math.round(value.durationMs)))
      : 0,
  };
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

export function buildChoices(correct, pool, random = Math.random) {
  const candidates = pool.filter((song) => song.videoId !== correct.videoId);
  const ranked = shuffle(candidates, random).sort((a, b) => {
    const score = (song) =>
      (song.artist.toLowerCase() === correct.artist.toLowerCase() ? 4 : 0) +
      (scriptOf(song.title) === scriptOf(correct.title) ? 2 : 0) +
      (scriptOf(song.artist) === scriptOf(correct.artist) ? 1 : 0);
    return score(b) - score(a);
  });
  return shuffle([correct, ...ranked.slice(0, 4)], random);
}

export function assignQuestions({ players, pool, questionCount, random = Math.random }) {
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
      const choices = buildChoices(song, pool, random);
      return {
        index,
        type: types[index],
        videoId: song.videoId,
        choiceIds: choices.map((choice) => choice.videoId),
        correctChoiceId: song.videoId,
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

export function scoreAnswer({ correct, hintLevel, elapsedMs, streak }) {
  if (!correct) return 0;
  const base = [1000, 700, 450, 250][Math.max(0, Math.min(3, hintLevel))];
  const speed = Math.round(500 * Math.max(0, 1 - Math.max(0, elapsedMs) / 20_000));
  const streakBonus = Math.min(250, Math.max(0, streak) * 50);
  return base + speed + streakBonus;
}

export function publicPlayer(player) {
  return {
    id: player.id,
    nickname: player.nickname,
    isHost: player.isHost,
    ready: player.ready,
    contributionCount: player.contributions.length,
    score: player.score,
    correct: player.correct,
    answered: player.answered,
    finished: player.finished,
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
      .map(publicPlayer),
    serverMs: Date.now(),
  };
}

export function json(body, status = 200, headers = {}) {
  return new Response(JSON.stringify(body), {
    status,
    headers: { "content-type": "application/json; charset=utf-8", ...headers },
  });
}

export function jsonError(error) {
  if (error instanceof GuessError) {
    return json({ error: error.code, message: error.message }, error.status);
  }
  return json({ error: "internal_error", message: "The guess server hit an error." }, 500);
}
