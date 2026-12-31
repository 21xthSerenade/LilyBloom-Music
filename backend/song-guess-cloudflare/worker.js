import {
  GuessError,
  assignQuestions,
  cleanText,
  json,
  jsonError,
  newCode,
  normaliseCode,
  publicState,
  questionStartedAt,
  scoreAnswer,
  validateAvatarDataUrl,
  validateExternalAvatarUrl,
  validateNickname,
  validateSong,
} from "./guessCore.js";

const ROOM_TTL_MS = 6 * 60 * 60 * 1000;
const CREATE_LIMIT_PER_MINUTE = 6;
const AVATAR_JOIN_LIMIT_PER_MINUTE = 20;
const AVATAR_UPLOADS_PER_PLAYER = 3;
const AVATAR_UPLOAD_INTERVAL_MS = 10_000;

function limit(env, name, fallback) {
  const parsed = Number.parseInt(env[name] || "", 10);
  return Number.isFinite(parsed) && parsed >= 0 ? parsed : fallback;
}

async function readJson(request) {
  const text = await request.text();
  if (text.length > 64_000) {
    throw new GuessError(413, "body_too_large", "Request body is too large.");
  }
  try {
    return text ? JSON.parse(text) : {};
  } catch {
    throw new GuessError(400, "invalid_json", "Request body must be JSON.");
  }
}

async function tokenHash(token) {
  const bytes = new TextEncoder().encode(token);
  const digest = await crypto.subtle.digest("SHA-256", bytes);
  return [...new Uint8Array(digest)].map((byte) => byte.toString(16).padStart(2, "0")).join("");
}

function randomToken() {
  const bytes = new Uint8Array(32);
  crypto.getRandomValues(bytes);
  return [...bytes].map((byte) => byte.toString(16).padStart(2, "0")).join("");
}

function bearer(request, url) {
  const header = request.headers.get("authorization") || "";
  if (header.toLowerCase().startsWith("bearer ")) return header.slice(7).trim();
  return url.searchParams.get("token") || "";
}

function escapeHtml(value) {
  return String(value)
    .replaceAll("&", "&amp;")
    .replaceAll("<", "&lt;")
    .replaceAll(">", "&gt;")
    .replaceAll('"', "&quot;");
}

export class GuessRegistry {
  constructor(ctx) {
    this.ctx = ctx;
    this.state = null;
    this.loaded = ctx.blockConcurrencyWhile(async () => {
      this.state = (await ctx.storage.get("state")) || { createHits: {} };
    });
  }

  async fetch(request) {
    await this.loaded;
    const url = new URL(request.url);
    const limits = {
      "/internal/allow-create": ["createHits", CREATE_LIMIT_PER_MINUTE],
      "/internal/allow-avatar-join": ["avatarJoinHits", AVATAR_JOIN_LIMIT_PER_MINUTE],
      "/internal/allow-lookup": ["lookupHits", 15],
    };
    const selected = limits[url.pathname];
    if (!selected || request.method !== "POST") {
      return json({ error: "not_found", message: "Not found." }, 404);
    }
    const [bucket, limitPerMinute] = selected;
    this.state[bucket] ||= {};
    const { ip } = await readJson(request);
    const now = Date.now();
    for (const [key, entry] of Object.entries(this.state[bucket])) {
      if (now - entry.startedAtMs >= 60_000) delete this.state[bucket][key];
    }
    const entry = this.state[bucket][ip || "unknown"] || { startedAtMs: now, count: 0 };
    entry.count += 1;
    this.state[bucket][ip || "unknown"] = entry;
    await this.ctx.storage.put("state", this.state);
    return json({ allowed: entry.count <= limitPerMinute });
  }
}

export class GuessRoom {
  constructor(ctx, env) {
    this.ctx = ctx;
    this.env = env;
    this.room = null;
    this.loaded = ctx.blockConcurrencyWhile(async () => {
      this.room = (await ctx.storage.get("room")) || null;
    });
  }

  async save() {
    if (this.room) {
      this.room.updatedAtMs = Date.now();
      await this.ctx.storage.put("room", this.room);
      await this.ctx.storage.setAlarm(Date.now() + ROOM_TTL_MS);
    }
  }

  async alarm() {
    await this.loaded;
    if (!this.room || Date.now() - this.room.updatedAtMs >= ROOM_TTL_MS) {
      this.room = null;
      await this.ctx.storage.deleteAll();
    } else {
      await this.ctx.storage.setAlarm(this.room.updatedAtMs + ROOM_TTL_MS);
    }
  }

  requireRoom() {
    if (!this.room) throw new GuessError(404, "room_not_found", "Room not found.");
    return this.room;
  }

  async requirePlayer(request, url) {
    const room = this.requireRoom();
    const token = bearer(request, url);
    if (!token) throw new GuessError(401, "unauthorized", "Player token is required.");
    const hash = await tokenHash(token);
    const player = Object.values(room.players).find((candidate) => candidate.tokenHash === hash);
    if (!player) throw new GuessError(401, "unauthorized", "Player token is not valid for this room.");
    return player;
  }

  broadcast() {
    if (!this.room) return;
    const message = JSON.stringify({ type: "state", state: publicState(this.room) });
    for (const socket of this.ctx.getWebSockets()) {
      try {
        socket.send(message);
      } catch {
        // Hibernation cleanup handles closed sockets.
      }
    }
  }

  avatarFromBody(body) {
    const uploaded = validateAvatarDataUrl(body.avatarDataUrl);
    if (uploaded) return { kind: "room", uploaded, url: null };
    const url = validateExternalAvatarUrl(body.avatarUrl);
    return url ? { kind: "external", uploaded: null, url } : { kind: null, uploaded: null, url: null };
  }

  async storeAvatar(player, avatar) {
    player.avatarKind = avatar.kind;
    player.avatarUrl = avatar.url;
    player.avatarToken = avatar.kind === "room" ? randomToken() : null;
    if (avatar.kind === "room") {
      await this.ctx.storage.put(`avatar:${player.id}`, {
        bytes: avatar.uploaded.bytes.buffer,
        contentType: avatar.uploaded.contentType,
      });
    } else {
      await this.ctx.storage.delete(`avatar:${player.id}`);
    }
  }

  async create(body) {
    if (this.room) throw new GuessError(409, "room_exists", "Room code already exists.");
    const code = normaliseCode(body.code);
    if (!code) throw new GuessError(400, "invalid_code", "Room code is invalid.");
    const nickname = validateNickname(body.nickname);
    const avatar = this.avatarFromBody(body);
    const questionCount = body.questionCount === 20 ? 20 : 10;
    const maxContributions = Math.max(
      1,
      Math.min(5, Number.parseInt(body.maxContributions, 10) || 5),
    );
    const playerId = crypto.randomUUID();
    const token = randomToken();
    const now = Date.now();
    this.room = {
      code,
      phase: "lobby",
      hostId: playerId,
      questionCount,
      effectiveQuestionCount: questionCount,
      maxPlayers: limit(this.env, "GUESS_MAX_PLAYERS", 30),
      maxContributions: Math.min(
        maxContributions,
        limit(this.env, "GUESS_MAX_CONTRIBUTIONS", 5) || 5,
      ),
      players: {
        [playerId]: {
          id: playerId,
          nickname,
          tokenHash: await tokenHash(token),
          isHost: true,
          ready: false,
          contributions: [],
          score: 0,
          correct: 0,
          answered: 0,
          streak: 0,
          finished: false,
          connected: false,
          left: false,
          joinedAtMs: now,
          avatarKind: null,
          avatarUrl: null,
          avatarToken: null,
          avatarUploads: avatar.kind === "room" ? 1 : 0,
          avatarUpdatedAtMs: avatar.kind === "room" ? now : 0,
        },
      },
      pool: {},
      assignments: {},
      finishedAtMs: 0,
      createdAtMs: now,
      updatedAtMs: now,
    };
    await this.storeAvatar(this.room.players[playerId], avatar);
    await this.save();
    return { code, playerId, token, state: publicState(this.room) };
  }

  async join(body) {
    const room = this.requireRoom();
    if (room.phase !== "lobby") {
      throw new GuessError(409, "game_started", "This game has already started.");
    }
    const activePlayers = Object.values(room.players).filter((player) => !player.left);
    if (room.maxPlayers > 0 && activePlayers.length >= room.maxPlayers) {
      throw new GuessError(409, "room_full", "This room is full.");
    }
    const nickname = validateNickname(body.nickname);
    const avatar = this.avatarFromBody(body);
    const playerId = crypto.randomUUID();
    const token = randomToken();
    room.players[playerId] = {
      id: playerId,
      nickname,
      tokenHash: await tokenHash(token),
      isHost: false,
      ready: false,
      contributions: [],
      score: 0,
      correct: 0,
      answered: 0,
      streak: 0,
      finished: false,
      connected: false,
      left: false,
      joinedAtMs: Date.now(),
      avatarKind: null,
      avatarUrl: null,
      avatarToken: null,
      avatarUploads: avatar.kind === "room" ? 1 : 0,
      avatarUpdatedAtMs: avatar.kind === "room" ? Date.now() : 0,
    };
    await this.storeAvatar(room.players[playerId], avatar);
    await this.save();
    this.broadcast();
    return { code: room.code, playerId, token, state: publicState(room) };
  }

  rebuildPool() {
    const room = this.requireRoom();
    room.pool = {};
    for (const player of Object.values(room.players)) {
      if (player.left && room.phase === "lobby") continue;
      for (const song of player.contributions) {
        const existing = room.pool[song.videoId];
        if (existing) {
          if (!existing.contributorIds.includes(player.id)) existing.contributorIds.push(player.id);
        } else {
          room.pool[song.videoId] = { ...song, contributorIds: [player.id] };
        }
      }
    }
  }

  questionPayload(player) {
    const room = this.requireRoom();
    const assignment = room.assignments[player.id] || [];
    const question = assignment.find((candidate) => !candidate.answered);
    if (!question) return null;
    if (!question.availableAtMs) question.availableAtMs = Date.now();
    const song = room.pool[question.videoId];
    // Opaque choice tokens: the payload must not name the correct song.
    question.choiceTokens ||= {};
    for (const id of question.choiceIds) {
      question.choiceTokens[id] ||= randomToken().slice(0, 24);
    }
    const publicChoice = (id) => {
      const value = room.pool[id];
      return value ? { ...value, videoId: question.choiceTokens[id], contributorIds: [] } : value;
    };
    return {
      index: question.index,
      total: assignment.length,
      type: question.type,
      song: song ? {
        videoId: song.videoId,
        title: "",
        artist: question.type === "lyrics" && question.hintLevel > 0 ? song.artist : "",
        thumbnailUrl: question.type === "artwork" ? song.thumbnailUrl : null,
        durationMs: song.durationMs,
        contributorIds: [],
      } : song,
      choices: question.choiceIds.map(publicChoice).filter(Boolean),
      hintLevel: question.hintLevel,
      hintsLeft: player.hintsLeft ?? 5,
      startedAtMs: question.startedAtMs || 0,
      serverMs: Date.now(),
    };
  }

  async fetch(request) {
    await this.loaded;
    const url = new URL(request.url);
    const path = url.pathname;
    try {
      if (path === "/internal/create" && request.method === "POST") {
        return json(await this.create(await readJson(request)), 201);
      }
      if (path === "/internal/join" && request.method === "POST") {
        return json(await this.join(await readJson(request)));
      }
      if (path === "/internal/preview" && request.method === "GET") {
        const room = this.requireRoom();
        return json({
          code: room.code,
          phase: room.phase,
          playerCount: Object.values(room.players).filter((player) => !player.left).length,
          maxPlayers: room.maxPlayers,
        });
      }

      const avatarMatch = path.match(/^\/internal\/avatar\/([^/]+)$/);
      if (avatarMatch && request.method === "GET") {
        const room = this.requireRoom();
        const owner = room.players[decodeURIComponent(avatarMatch[1])];
        if (!owner || owner.avatarKind !== "room" || !owner.avatarToken ||
            url.searchParams.get("v") !== owner.avatarToken) {
          throw new GuessError(404, "avatar_not_found", "Avatar not found.");
        }
        const stored = await this.ctx.storage.get(`avatar:${owner.id}`);
        if (!stored?.bytes) throw new GuessError(404, "avatar_not_found", "Avatar not found.");
        return new Response(stored.bytes, {
          headers: {
            "content-type": stored.contentType || "image/jpeg",
            "cache-control": "private, max-age=300",
            "x-content-type-options": "nosniff",
          },
        });
      }

      const player = await this.requirePlayer(request, url);
      const room = this.requireRoom();

      if (path === "/internal/socket" && request.method === "GET") {
        if (request.headers.get("upgrade")?.toLowerCase() !== "websocket") {
          throw new GuessError(426, "websocket_required", "WebSocket upgrade is required.");
        }
        const pair = new WebSocketPair();
        this.ctx.acceptWebSocket(pair[1], [player.id]);
        player.connected = true;
        await this.save();
        pair[1].send(JSON.stringify({ type: "state", state: publicState(room) }));
        this.broadcast();
        return new Response(null, { status: 101, webSocket: pair[0] });
      }
      if (path === "/internal/state" && request.method === "GET") {
        const question = this.questionPayload(player);
        await this.save();
        return json({ state: publicState(room), question });
      }
      if (path === "/internal/avatar" && request.method === "POST") {
        if (room.phase !== "lobby") {
          throw new GuessError(409, "game_started", "Avatars are locked after the race starts.");
        }
        const avatar = this.avatarFromBody(await readJson(request));
        if (avatar.kind === "room") {
          const now = Date.now();
          if ((player.avatarUploads || 0) >= AVATAR_UPLOADS_PER_PLAYER ||
              now - (player.avatarUpdatedAtMs || 0) < AVATAR_UPLOAD_INTERVAL_MS) {
            throw new GuessError(429, "avatar_rate_limited", "Avatar uploads are rate limited.");
          }
          player.avatarUploads = (player.avatarUploads || 0) + 1;
          player.avatarUpdatedAtMs = now;
        }
        await this.storeAvatar(player, avatar);
        await this.save();
        this.broadcast();
        return json({ state: publicState(room) });
      }
      if (path === "/internal/contribute" && request.method === "POST") {
        if (room.phase !== "lobby") throw new GuessError(409, "game_started", "Contributions are locked.");
        const body = await readJson(request);
        const songs = Array.isArray(body.songs) ? body.songs.map(validateSong) : [];
        const unique = [...new Map(songs.map((song) => [song.videoId, song])).values()];
        if (unique.length < 1 || unique.length > room.maxContributions) {
          throw new GuessError(
            400,
            "invalid_contribution_count",
            `Choose 1 to ${room.maxContributions} songs.`,
          );
        }
        player.contributions = unique;
        player.ready = false;
        this.rebuildPool();
        await this.save();
        this.broadcast();
        return json({ state: publicState(room) });
      }
      if (path === "/internal/ready" && request.method === "POST") {
        if (room.phase !== "lobby") throw new GuessError(409, "game_started", "The game has started.");
        const body = await readJson(request);
        if (body.ready && player.contributions.length < 1) {
          throw new GuessError(409, "contribution_required", "Contribute at least one song first.");
        }
        player.ready = Boolean(body.ready);
        await this.save();
        this.broadcast();
        return json({ state: publicState(room) });
      }
      if (path === "/internal/start" && request.method === "POST") {
        if (!player.isHost) throw new GuessError(403, "host_only", "Only the host can start.");
        if (!player.ready) throw new GuessError(409, "host_not_ready", "The host must be ready first.");
        if (room.phase !== "lobby") throw new GuessError(409, "game_started", "The game has started.");
        this.rebuildPool();
        const result = assignQuestions({
          players: Object.values(room.players),
          pool: Object.values(room.pool),
          questionCount: room.questionCount,
        });
        room.assignments = result.assignments;
        room.effectiveQuestionCount = result.total;
        room.phase = "playing";
        room.finishedAtMs = 0;
        for (const candidate of Object.values(room.players)) {
          candidate.score = 0;
          candidate.correct = 0;
          candidate.answered = 0;
          candidate.streak = 0;
          candidate.finished = !candidate.ready || candidate.left;
          candidate.hintsLeft = 5;
        }
        const question = this.questionPayload(player);
        await this.save();
        this.broadcast();
        return json({ state: publicState(room), question });
      }
      if (path === "/internal/rematch" && request.method === "POST") {
        if (!player.isHost) {
          throw new GuessError(403, "host_only", "Only the host can start a rematch.");
        }
        if (room.phase !== "finished") {
          throw new GuessError(409, "not_finished", "The game has not finished.");
        }
        room.phase = "lobby";
        room.assignments = {};
        room.effectiveQuestionCount = room.questionCount;
        room.finishedAtMs = 0;
        for (const candidate of Object.values(room.players)) {
          candidate.score = 0;
          candidate.correct = 0;
          candidate.answered = 0;
          candidate.streak = 0;
          candidate.finished = false;
          candidate.ready = false;
        }
        await this.save();
        this.broadcast();
        return json({ state: publicState(room), question: null });
      }
      if (path === "/internal/question-ready" && request.method === "POST") {
        if (room.phase !== "playing") {
          throw new GuessError(409, "not_playing", "The game is not playing.");
        }
        const body = await readJson(request);
        const assignment = room.assignments[player.id] || [];
        const question = assignment.find((candidate) => !candidate.answered);
        if (!question || question.index !== body.questionIndex) {
          throw new GuessError(409, "stale_question", "This question is no longer active.");
        }
        if (!question.availableAtMs) question.availableAtMs = Date.now();
        question.preparedAtMs = Date.now();
        question.audioRequired = body.audioRequired === true;
        if (!question.startedAtMs && !question.audioRequired) {
          question.startedAtMs = questionStartedAt(question.availableAtMs, Date.now());
        }
        await this.save();
        return json({ state: publicState(room), question: this.questionPayload(player) });
      }
      if (path === "/internal/audio-started" && request.method === "POST") {
        if (room.phase !== "playing") {
          throw new GuessError(409, "not_playing", "The game is not playing.");
        }
        const body = await readJson(request);
        const assignment = room.assignments[player.id] || [];
        const question = assignment.find((candidate) => !candidate.answered);
        if (!question || question.index !== body.questionIndex) {
          throw new GuessError(409, "stale_question", "This question is no longer active.");
        }
        if (!question.startedAtMs) question.startedAtMs = Date.now();
        await this.save();
        return json({ state: publicState(room), question: this.questionPayload(player) });
      }
      if (path === "/internal/hint" && request.method === "POST") {
        if (room.phase !== "playing") throw new GuessError(409, "not_playing", "The game is not playing.");
        const assignment = room.assignments[player.id] || [];
        const question = assignment.find((candidate) => !candidate.answered);
        if (!question) throw new GuessError(409, "no_question", "No active question.");
        if (!question.startedAtMs && !question.audioRequired) {
          question.startedAtMs = questionStartedAt(question.availableAtMs, Date.now());
        }
        if (question.hintLevel >= 3) {
          throw new GuessError(409, "hint_maxed", "This stage has no more hints.");
        }
        if ((player.hintsLeft ?? 5) <= 0) {
          throw new GuessError(409, "hints_exhausted", "No hints left in this game.");
        }
        player.hintsLeft = (player.hintsLeft ?? 5) - 1;
        question.hintLevel = Math.min(3, question.hintLevel + 1);
        await this.save();
        return json({ hintLevel: question.hintLevel, state: publicState(room), question: this.questionPayload(player) });
      }
      if (path === "/internal/answer" && request.method === "POST") {
        if (room.phase !== "playing") throw new GuessError(409, "not_playing", "The game is not playing.");
        const body = await readJson(request);
        const assignment = room.assignments[player.id] || [];
        const question = assignment.find((candidate) => !candidate.answered);
        if (!question || question.index !== body.questionIndex) {
          throw new GuessError(409, "stale_question", "This question is no longer active.");
        }
        const choiceId = cleanText(body.choiceId, 32);
        const tokenMap = question.choiceTokens || {};
        const resolvedChoiceId = question.choiceIds.find(
          (id) => id === choiceId || tokenMap[id] === choiceId,
        );
        if (!resolvedChoiceId) {
          throw new GuessError(400, "invalid_choice", "Choice is not part of this question.");
        }
        const correct = resolvedChoiceId === question.correctChoiceId;
        if (!question.startedAtMs) {
          question.startedAtMs = questionStartedAt(question.availableAtMs, Date.now());
        }
        const elapsedMs = question.startedAtMs
          ? Math.max(0, Date.now() - question.startedAtMs)
          : 0;
        const points = scoreAnswer({
          correct,
          hintLevel: question.hintLevel,
      hintsLeft: player.hintsLeft ?? 5,
          elapsedMs,
          streak: player.streak,
        });
        question.answered = true;
        question.correct = correct;
        question.points = points;
        player.answered += 1;
        player.score += points;
        if (correct) {
          player.correct += 1;
          player.streak += 1;
        } else {
          player.streak = 0;
        }
        player.finished = player.answered >= assignment.length;
        const active = Object.values(room.players).filter(
          (candidate) => candidate.ready && !candidate.left,
        );
        if (active.every((candidate) => candidate.finished)) {
          room.phase = "finished";
          room.finishedAtMs = Date.now();
        }
        const nextQuestion = this.questionPayload(player);
        await this.save();
        this.broadcast();
        return json({
          correct,
          correctChoiceId: (question.choiceTokens || {})[question.correctChoiceId] ||
            question.correctChoiceId,
          points,
          state: publicState(room),
          question: nextQuestion,
        });
      }
      if (path === "/internal/kick" && request.method === "POST") {
        if (!player.isHost) throw new GuessError(403, "host_only", "Only the host can remove players.");
        if (room.phase !== "lobby") throw new GuessError(409, "game_started", "Players cannot be removed now.");
        const body = await readJson(request);
        const target = room.players[body.playerId];
        if (!target || target.id === player.id) {
          throw new GuessError(404, "player_not_found", "Player not found.");
        }
        delete room.players[target.id];
        await this.ctx.storage.delete(`avatar:${target.id}`);
        this.rebuildPool();
        await this.save();
        this.broadcast();
        for (const socket of this.ctx.getWebSockets(target.id)) {
          try { socket.close(4001, "removed"); } catch {}
        }
        return json({ state: publicState(room) });
      }
      if (path === "/internal/leave" && request.method === "POST") {
        const wasHost = player.isHost;
        if (room.phase === "lobby") {
          delete room.players[player.id];
          await this.ctx.storage.delete(`avatar:${player.id}`);
          this.rebuildPool();
        } else {
          player.left = true;
          player.tokenHash = "";
          player.connected = false;
          player.finished = true;
        }
        const remaining = Object.values(room.players)
          .filter((candidate) => !candidate.left)
          .sort((a, b) => a.joinedAtMs - b.joinedAtMs);
        if (remaining.length === 0) {
          this.room = null;
          await this.ctx.storage.deleteAll();
          return json({ left: true });
        }
        if (wasHost) {
          for (const candidate of Object.values(room.players)) candidate.isHost = false;
          remaining[0].isHost = true;
          room.hostId = remaining[0].id;
        }
        if (room.phase === "playing") {
          const active = Object.values(room.players).filter(
            (candidate) => candidate.ready && !candidate.left,
          );
          if (active.length === 0 || active.every((candidate) => candidate.finished)) {
            room.phase = "finished";
            room.finishedAtMs = Date.now();
          }
        }
        await this.save();
        this.broadcast();
        return json({ left: true, state: publicState(room) });
      }
      return json({ error: "not_found", message: "Not found." }, 404);
    } catch (error) {
      return jsonError(error);
    }
  }

  async webSocketClose(socket) {
    await this.loaded;
    const playerId = this.ctx.getTags(socket)[0];
    const player = this.room?.players[playerId];
    if (player) {
      player.connected = this.ctx.getWebSockets(playerId).length > 1;
      await this.save();
      this.broadcast();
    }
  }

  async webSocketError(socket) {
    await this.webSocketClose(socket);
  }
}

function invitePage(code, origin, preview) {
  const deepLink = `lilybloom://guess/${encodeURIComponent(code)}?server=${encodeURIComponent(origin)}`;
  const intent = `intent://guess/${encodeURIComponent(code)}?server=${encodeURIComponent(origin)}#Intent;scheme=lilybloom;end`;
  const active = preview && preview.phase === "lobby";
  return `<!DOCTYPE html><html lang="en"><head><meta charset="UTF-8"><meta name="viewport" content="width=device-width,initial-scale=1"><title>LilyBloom Guess the Song</title><style>body{margin:0;min-height:100vh;display:grid;place-items:center;background:#101018;color:#fff;font-family:system-ui;padding:24px}.card{max-width:430px;width:100%;background:rgba(255,255,255,.08);border:1px solid rgba(255,255,255,.16);border-radius:28px;padding:32px;text-align:center}.code{font-size:34px;font-weight:900;letter-spacing:6px;margin:18px}.btn{display:block;background:#fff;color:#111;text-decoration:none;font-weight:800;border-radius:999px;padding:15px;margin-top:22px}p{color:#c9c9d4;line-height:1.5}</style></head><body><main class="card"><p>LilyBloom Music</p><h1>Guess the Song</h1><div class="code">${escapeHtml(code)}</div><p>${active ? `${preview.playerCount} players are in the lobby.` : "This room is no longer open."}</p>${active ? `<a class="btn" href="${escapeHtml(intent)}">Join room</a><script>setTimeout(()=>location.href=/Android/i.test(navigator.userAgent)?${JSON.stringify(intent)}:${JSON.stringify(deepLink)},100)</script>` : ""}</main></body></html>`;
}

export default {
  async fetch(request, env) {
    const url = new URL(request.url);
    const path = url.pathname;
    const origin = env.GUESS_PUBLIC_ORIGIN || url.origin;
    const roomStub = (code) => env.GUESS_ROOM.getByName(code);
    try {
      if (path === "/" && request.method === "GET") {
        return json({ service: "lilybloom-guess", serverMs: Date.now() });
      }
      if (path === "/healthz" && request.method === "GET") {
        return json({ ok: true, service: "lilybloom-guess", serverMs: Date.now() });
      }
      if (path === "/api/rooms" && request.method === "POST") {
        const registry = env.GUESS_REGISTRY.getByName("registry");
        const allowed = await registry.fetch("https://registry.internal/internal/allow-create", {
          method: "POST",
          body: JSON.stringify({ ip: request.headers.get("CF-Connecting-IP") || "unknown" }),
        });
        if (!(await allowed.json()).allowed) {
          throw new GuessError(429, "create_rate_limited", "Too many rooms created. Try again shortly.");
        }
        const body = await readJson(request);
        for (let attempt = 0; attempt < 12; attempt++) {
          const code = newCode();
          const response = await roomStub(code).fetch("https://room.internal/internal/create", {
            method: "POST",
            body: JSON.stringify({ ...body, code }),
          });
          if (response.status !== 409) return response;
        }
        throw new GuessError(503, "code_exhausted", "Could not allocate a room code.");
      }
      const invite = path.match(/^\/invite\/([^/]+)$/);
      if (invite && request.method === "GET") {
        const code = normaliseCode(decodeURIComponent(invite[1]));
        if (!code) throw new GuessError(404, "room_not_found", "Room not found.");
        const response = await roomStub(code).fetch("https://room.internal/internal/preview");
        const preview = response.ok ? await response.json() : null;
        return new Response(invitePage(code, origin, preview), {
          headers: { "content-type": "text/html; charset=utf-8" },
        });
      }
      const match = path.match(/^\/api\/rooms\/([^/]+)(\/join|\/state|\/avatar(?:\/[^/]+)?|\/contribute|\/ready|\/start|\/question-ready|\/audio-started|\/rematch|\/hint|\/answer|\/kick|\/leave|\/socket)?$/);
      if (match) {
        const code = normaliseCode(decodeURIComponent(match[1]));
        if (!code) throw new GuessError(404, "room_not_found", "Room not found.");
        const suffix = match[2] || "/state";
        if (suffix === "/join") {
          const registry = env.GUESS_REGISTRY.getByName("registry");
          const lookup = await registry.fetch("https://registry.internal/internal/allow-lookup", {
            method: "POST",
            body: JSON.stringify({ ip: request.headers.get("CF-Connecting-IP") || "unknown" }),
          });
          if (!(await lookup.json()).allowed) {
            throw new GuessError(429, "lookup_rate_limited", "Too many room lookups. Try again shortly.");
          }
        }
        const internal = suffix === "/join" ? "/internal/join" : `/internal${suffix}`;
        const headers = new Headers(request.headers);
        const body = request.method === "GET" ? undefined : await request.text();
        if (suffix === "/join" && body?.includes('"avatarDataUrl"')) {
          const registry = env.GUESS_REGISTRY.getByName("registry");
          const allowed = await registry.fetch(
            "https://registry.internal/internal/allow-avatar-join",
            {
              method: "POST",
              body: JSON.stringify({ ip: request.headers.get("CF-Connecting-IP") || "unknown" }),
            },
          );
          if (!(await allowed.json()).allowed) {
            throw new GuessError(429, "avatar_rate_limited", "Avatar uploads are rate limited.");
          }
        }
        return roomStub(code).fetch(`https://room.internal${internal}${url.search}`, {
          method: request.method,
          headers,
          body,
        });
      }
      return json({ error: "not_found", message: "Not found." }, 404);
    } catch (error) {
      return jsonError(error);
    }
  },
};
