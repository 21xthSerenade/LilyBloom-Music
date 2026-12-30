import test from "node:test";
import assert from "node:assert/strict";
import {
  assignQuestions,
  buildChoices,
  normaliseCode,
  publicState,
  questionStartedAt,
  scoreAnswer,
  songIdentityKey,
  validateAvatarDataUrl,
  validateExternalAvatarUrl,
  validateSong,
} from "./guessCore.js";

const song = (index, contributorIds) => ({
  videoId: `video${String(index).padStart(6, "0")}`,
  title: `Song ${index}`,
  artist: `Artist ${index % 3}`,
  thumbnailUrl: null,
  durationMs: 180000,
  contributorIds,
});

test("normalises room codes", () => {
  assert.equal(normaliseCode("bloom7"), "BLOOM7");
  assert.equal(normaliseCode("no"), null);
});

test("validates catalogue songs", () => {
  assert.equal(
    validateSong({ videoId: "dQw4w9WgXcQ", title: "Song", artist: "Artist" }).videoId,
    "dQw4w9WgXcQ",
  );
  assert.throws(() => validateSong({ videoId: "local:1", title: "Song", artist: "Artist" }));
});

test("personal sequences exclude own songs and repeats", () => {
  const players = [
    { id: "a", ready: true, left: false },
    { id: "b", ready: true, left: false },
  ];
  const pool = [
    ...Array.from({ length: 5 }, (_, index) => song(index, ["a"])),
    ...Array.from({ length: 5 }, (_, index) => song(index + 5, ["b"])),
  ];
  const { total, assignments } = assignQuestions({
    players,
    pool,
    questionCount: 10,
    random: () => 0.42,
  });
  assert.equal(total, 5);
  for (const player of players) {
    const ids = assignments[player.id].map((question) => question.videoId);
    assert.equal(new Set(ids).size, ids.length);
    assert.ok(ids.every((id) => !pool.find((item) => item.videoId === id).contributorIds.includes(player.id)));
    assert.ok(assignments[player.id].every((question) => question.choiceIds.length === 5));
  }
});

test("artwork choices are distinct albums or fall back", () => {
  const pool = Array.from({ length: 6 }, (_, index) => ({
    ...song(index, ["a"]),
    albumId: `album_${index}`,
    albumName: `Album ${index}`,
  }));
  const choices = buildChoices(pool[0], pool, () => 0.42, "artwork");
  assert.equal(new Set(choices.map((choice) => choice.albumName)).size, 5);
  const shared = pool.map((item) => ({ ...item, albumName: "Same Album" }));
  assert.equal(buildChoices(shared[0], shared, () => 0.42, "artwork"), null);
  assert.equal(
    validateSong({
      videoId: "dQw4w9WgXcQ",
      title: "Song",
      artist: "Artist",
      albumId: "bad/id",
      albumName: " Album ",
    }).albumName,
    "Album",
  );
  assert.equal(
    validateSong({
      videoId: "dQw4w9WgXcQ",
      title: "Song",
      artist: "Artist",
      albumId: "bad/id",
    }).albumId,
    null,
  );
});

test("question preparation time is capped", () => {
  assert.equal(questionStartedAt(1_000, 5_000), 5_000);
  assert.equal(questionStartedAt(1_000, 60_000), 16_000);
  assert.equal(questionStartedAt(null, 60_000), 60_000);
});

test("wrong answers score zero and hints reduce score", () => {
  assert.equal(scoreAnswer({ correct: false, hintLevel: 0, elapsedMs: 0, streak: 4 }), 0);
  assert.ok(
    scoreAnswer({ correct: true, hintLevel: 0, elapsedMs: 1000, streak: 0 }) >
      scoreAnswer({ correct: true, hintLevel: 3, elapsedMs: 1000, streak: 0 }),
  );
});

const jpegDataUrl = (width = 192, height = 192) => {
  const bytes = Buffer.from([
    0xff, 0xd8,
    0xff, 0xc0, 0x00, 0x11, 0x08,
    height >> 8, height & 0xff, width >> 8, width & 0xff,
    0x03, 0x01, 0x22, 0x00, 0x02, 0x11, 0x01, 0x03, 0x11, 0x01,
    0xff, 0xd9,
  ]);
  return `data:image/jpeg;base64,${bytes.toString("base64")}`;
};

test("accepts only small bounded JPEG room avatars", () => {
  const avatar = validateAvatarDataUrl(jpegDataUrl());
  assert.equal(avatar.width, 192);
  assert.equal(avatar.contentType, "image/jpeg");
  assert.throws(() => validateAvatarDataUrl(jpegDataUrl(512, 512)));
  assert.throws(() => validateAvatarDataUrl("data:image/png;base64,iVBORw0KGgo="));
  assert.throws(() => validateAvatarDataUrl(`data:image/jpeg;base64,${"A".repeat(50_000)}`));
});

test("external avatar fallback is limited to Google profile hosts", () => {
  assert.match(
    validateExternalAvatarUrl("https://yt3.googleusercontent.com/avatar=s192"),
    /^https:\/\/yt3\.googleusercontent\.com\//,
  );
  assert.throws(() => validateExternalAvatarUrl("https://example.com/avatar.jpg"));
  assert.throws(() => validateExternalAvatarUrl("http://yt3.googleusercontent.com/avatar"));
});

test("public state exposes room avatar path and finish time without token field", () => {
  const state = publicState({
    code: "ABC123",
    phase: "finished",
    hostId: "a",
    questionCount: 10,
    effectiveQuestionCount: 5,
    maxPlayers: 30,
    maxContributions: 5,
    pool: {},
    finishedAtMs: 1234,
    players: {
      a: {
        id: "a", nickname: "A", isHost: true, ready: true, contributions: [],
        score: 10, correct: 1, answered: 5, finished: true, connected: true,
        left: false, joinedAtMs: 1, avatarKind: "room", avatarToken: "secret-token",
      },
    },
  });
  assert.equal(state.finishedAtMs, 1234);
  assert.equal(state.players[0].avatarUrl, "/api/rooms/ABC123/avatar/a?v=secret-token");
  assert.equal("avatarToken" in state.players[0], false);
});

test("song choices dedupe packaging variants by identity", () => {
  const pool = [
    { ...song(0, ["a"]), title: "The Reason", artist: "Hoobastank" },
    { ...song(1, ["b"]), title: "The Reason (Official Music Video)", artist: "Hoobastank" },
    { ...song(2, ["b"]), title: "Beggin'", artist: "Måneskin" },
    { ...song(3, ["a"]), title: "Beggin' (Official Video)", artist: "Måneskin" },
    ...Array.from({ length: 5 }, (_, index) => song(index + 4, ["b"])),
  ];
  const choices = buildChoices(pool[0], pool, () => 0.42, "intro");
  assert.equal(choices.length, 5);
  assert.equal(new Set(choices.map(songIdentityKey)).size, 5);
  assert.equal(songIdentityKey(pool[0]), songIdentityKey(pool[1]));
});
