import test from "node:test";
import assert from "node:assert/strict";
import {
  assignQuestions,
  normaliseCode,
  scoreAnswer,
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

test("wrong answers score zero and hints reduce score", () => {
  assert.equal(scoreAnswer({ correct: false, hintLevel: 0, elapsedMs: 0, streak: 4 }), 0);
  assert.ok(
    scoreAnswer({ correct: true, hintLevel: 0, elapsedMs: 1000, streak: 0 }) >
      scoreAnswer({ correct: true, hintLevel: 3, elapsedMs: 1000, streak: 0 }),
  );
});
