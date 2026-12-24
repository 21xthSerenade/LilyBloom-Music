import assert from "node:assert/strict";
import test from "node:test";
import worker, { PartyRoom, Registry, normaliseCode } from "./worker.js";

function fakeCtx(initialState) {
  const store = new Map();
  if (initialState) store.set("state", structuredClone(initialState));
  const sockets = [];
  return {
    storage: {
      async get(key) { return store.get(key); },
      async put(key, value) { store.set(key, structuredClone(value)); },
      async deleteAll() { store.clear(); },
      async setAlarm() {},
    },
    blockConcurrencyWhile(fn) { return fn(); },
    getWebSockets() { return sockets; },
    acceptWebSocket(ws) { sockets.push(ws); },
    sockets,
  };
}

function fakeSocket() {
  return {
    sent: [],
    attachment: null,
    serializeAttachment(value) { this.attachment = value; },
    deserializeAttachment() { return this.attachment; },
    send(text) { this.sent.push(JSON.parse(text)); },
    close() {},
  };
}

function fakeWorkerEnv(vars = {}, registryState) {
  const registry = new Registry(fakeCtx(registryState), vars);
  const stub = (instance) => ({
    getByName: () => ({
      fetch: (url, init) => instance.fetch(new Request(url, init)),
    }),
  });
  return {
    env: { ...vars, REGISTRY: stub(registry), PARTY: stub(new PartyRoom(fakeCtx(), vars)) },
    registry,
  };
}

function postConfig(env, body, headers = {}) {
  return worker.fetch(new Request("https://party.example/api/config", {
    method: "POST",
    headers: { "Content-Type": "application/json", ...headers },
    body: JSON.stringify(body),
  }), env);
}

async function createRoom() {
  const ctx = fakeCtx();
  const room = new PartyRoom(ctx, {});
  const response = await room.fetch(new Request("https://party.internal/internal/create", {
    method: "POST",
    body: JSON.stringify({
      code: "ABC123",
      request: { userId: "u1", deviceId: "d1", displayName: "Host", maxMembers: 10 },
    }),
  }));
  assert.equal(response.status, 201);
  const created = await response.json();
  assert.equal(created.party.maxMembers, 0);
  return { ctx, room, created };
}

test("normaliseCode matches the Go backend", () => {
  assert.equal(normaliseCode("o 1 l i"), "0111");
  assert.equal(normaliseCode("abc-def"), "ABCDEF");
});

test("party has no member limit", async () => {
  const { room } = await createRoom();
  for (let i = 2; i <= 25; i++) {
    const response = await room.fetch(new Request("https://party.internal/internal/join", {
      method: "POST",
      body: JSON.stringify({
        request: { userId: `u${i}`, deviceId: `d${i}`, displayName: `User ${i}` },
        rejoinToken: "",
      }),
    }));
    assert.equal(response.status, 200, `join ${i}`);
  }
  const preview = await room.fetch(new Request("https://party.internal/internal/preview"));
  const body = await preview.json();
  assert.equal(body.memberCount, 25);
  assert.equal(body.maxMembers, 0);
  assert.equal(body.isFull, false);
});

test("chat lifecycle with reply, reaction, mute, and host delete", async () => {
  const { ctx, room, created } = await createRoom();
  const joinResponse = await room.fetch(new Request("https://party.internal/internal/join", {
    method: "POST",
    body: JSON.stringify({
      request: { userId: "u2", deviceId: "d2", displayName: "Listener" },
      rejoinToken: "",
    }),
  }));
  const joined = await joinResponse.json();
  const host = room.state.members[created.you.memberId];
  const listener = room.state.members[joined.you.memberId];

  const hostSocket = fakeSocket();
  const listenerSocket = fakeSocket();
  ctx.acceptWebSocket(hostSocket);
  ctx.acceptWebSocket(listenerSocket);
  hostSocket.serializeAttachment({ memberId: host.memberId });
  listenerSocket.serializeAttachment({ memberId: listener.memberId });

  await room.webSocketMessage(listenerSocket, JSON.stringify({
    type: "chat", action: "send", clientId: "c1", text: " hello room ",
  }));
  const chatFrame = listenerSocket.sent.find((f) => f.type === "chat" && f.message);
  assert.ok(chatFrame);
  assert.equal(chatFrame.message.text, "hello room");
  assert.equal(room.state.chatMessages.length, 1);

  await room.webSocketMessage(listenerSocket, JSON.stringify({
    type: "chat", action: "send", clientId: "c1", text: "hello room",
  }));
  assert.equal(room.state.chatMessages.length, 1, "clientId dedupe");

  await room.webSocketMessage(hostSocket, JSON.stringify({
    type: "chat", action: "send", clientId: "c2", text: "welcome",
    replyToId: chatFrame.message.id,
  }));
  assert.equal(room.state.chatMessages.length, 2);
  assert.equal(room.state.chatMessages[1].replyToId, chatFrame.message.id);

  await room.webSocketMessage(hostSocket, JSON.stringify({
    type: "chat", action: "react", messageId: chatFrame.message.id, emoji: "❤️",
  }));
  assert.deepEqual(room.state.chatMessages[0].reactions["❤️"], [host.memberId]);
  await room.webSocketMessage(hostSocket, JSON.stringify({
    type: "chat", action: "react", messageId: chatFrame.message.id, emoji: "🔥",
  }));
  assert.deepEqual(room.state.chatMessages[0].reactions, { "🔥": [host.memberId] },
    "one reaction per member, picking another moves it");

  await room.webSocketMessage(hostSocket, JSON.stringify({
    type: "chat", action: "mute", memberId: listener.memberId, muted: true,
  }));
  assert.equal(listener.chatMuted, true);
  await room.webSocketMessage(listenerSocket, JSON.stringify({
    type: "chat", action: "send", clientId: "c3", text: "muted",
  }));
  assert.equal(room.state.chatMessages.length, 2);
  assert.ok(listenerSocket.sent.some((f) => f.type === "error" && f.error === "chat_muted"));

  await room.webSocketMessage(listenerSocket, JSON.stringify({
    type: "chat", action: "pin", messageId: chatFrame.message.id, pinned: true,
  }));
  assert.equal(room.state.pinnedMessageId, null);
  await room.webSocketMessage(hostSocket, JSON.stringify({
    type: "chat", action: "pin", messageId: chatFrame.message.id, pinned: true,
  }));
  assert.equal(room.state.pinnedMessageId, chatFrame.message.id);
  assert.ok(hostSocket.sent.some((f) => f.action === "pinned" && f.pinnedMessageId === chatFrame.message.id));

  await room.webSocketMessage(hostSocket, JSON.stringify({
    type: "chat", action: "delete", messageId: chatFrame.message.id,
  }));
  assert.equal(room.state.pinnedMessageId, null);
  assert.equal(room.state.chatMessages[0].deleted, true);
  assert.equal(room.state.chatMessages[0].text, "");
});

test("playback control and queue frames", async () => {
  const { ctx, room, created } = await createRoom();
  const host = room.state.members[created.you.memberId];
  const socket = fakeSocket();
  ctx.acceptWebSocket(socket);
  socket.serializeAttachment({ memberId: host.memberId });

  await room.webSocketMessage(socket, JSON.stringify({
    type: "control",
    action: "setQueue",
    queue: [
      { videoId: "a", title: "A", artist: "One" },
      { videoId: "b", title: "B", artist: "Two" },
    ],
    queueIndex: 0,
  }));
  await room.webSocketMessage(socket, JSON.stringify({
    type: "control",
    action: "setTrack",
    track: { videoId: "a", title: "A", artist: "One", durationMs: 180000 },
    positionMs: 0,
    isPlaying: true,
    queueIndex: 0,
  }));
  assert.equal(room.state.playback.track.videoId, "a");
  assert.equal(room.state.playback.isPlaying, true);
  assert.ok(socket.sent.some((f) => f.type === "queue"));
  assert.ok(socket.sent.some((f) => f.type === "state"));

  await room.webSocketMessage(socket, JSON.stringify({ type: "control", action: "next" }));
  assert.equal(room.state.playback.track.videoId, "b");
  assert.equal(room.state.playback.queueIndex, 1);
});

test("single co-host can moderate and succeeds the host", async () => {
  const { ctx, room, created } = await createRoom();
  const join = async (n) => {
    const response = await room.fetch(new Request("https://party.internal/internal/join", {
      method: "POST",
      body: JSON.stringify({
        request: { userId: `u${n}`, deviceId: `d${n}`, displayName: `User ${n}` },
        rejoinToken: "",
      }),
    }));
    return response.json();
  };
  const second = await join(2);
  const third = await join(3);
  const host = room.state.members[created.you.memberId];
  const coHost = room.state.members[second.you.memberId];
  const member = room.state.members[third.you.memberId];
  const hostSocket = fakeSocket();
  const coHostSocket = fakeSocket();
  ctx.acceptWebSocket(hostSocket);
  ctx.acceptWebSocket(coHostSocket);
  hostSocket.serializeAttachment({ memberId: host.memberId });
  coHostSocket.serializeAttachment({ memberId: coHost.memberId });

  await room.webSocketMessage(hostSocket, JSON.stringify({
    type: "control", action: "setCoHost", memberId: coHost.memberId, enabled: true,
  }));
  assert.equal(coHost.isCoHost, true);
  await room.webSocketMessage(hostSocket, JSON.stringify({
    type: "control", action: "setCoHost", memberId: member.memberId, enabled: true,
  }));
  assert.equal(coHost.isCoHost, false, "only one co-host");
  assert.equal(member.isCoHost, true);
  await room.webSocketMessage(hostSocket, JSON.stringify({
    type: "control", action: "setCoHost", memberId: coHost.memberId, enabled: true,
  }));

  await room.webSocketMessage(coHostSocket, JSON.stringify({
    type: "chat", action: "mute", memberId: member.memberId, muted: true,
  }));
  assert.equal(member.chatMuted, true, "co-host can mute");

  room.removeMember(host.memberId);
  assert.equal(coHost.isHost, true, "co-host succeeds host");
  assert.equal(coHost.isCoHost, false);
});

test("vote skip opens a 30 second window and resets on expiry", async () => {
  const { ctx, room } = await createRoom();
  const host = Object.values(room.state.members)[0];
  for (const id of [host.memberId, "other1", "other2"]) {
    const ws = fakeSocket();
    ws.attachment = { memberId: id };
    ctx.sockets.push(ws);
  }
  room.applyControl(host, "setQueue", {
    queue: [
      { videoId: "a", title: "A", artist: "X" },
      { videoId: "b", title: "B", artist: "X" },
    ],
    queueIndex: 0,
  });
  room.applyControl(host, "setTrack", {
    track: { videoId: "a", title: "A", artist: "X" },
    positionMs: 0,
    isPlaying: true,
  });
  const before = Date.now();
  const [ok] = room.applyControl(host, "voteSkip", { videoId: "a" });
  assert.equal(ok, true);
  assert.equal(room.state.playback.skipVotes.length, 1);
  const ends = room.state.playback.skipVoteEndsAtMs;
  assert.ok(ends >= before + 29_000 && ends <= Date.now() + 30_000, `ends ${ends}`);
  // Duplicate vote does not double count.
  room.applyControl(host, "voteSkip", { videoId: "a" });
  assert.equal(room.state.playback.skipVotes.length, 1);
  // Expiry resets votes and the window.
  room.state.playback.skipVoteEndsAtMs = Date.now() - 1;
  await room.alarm();
  assert.equal(room.state.playback.skipVotes.length, 0);
  assert.equal(room.state.playback.skipVoteEndsAtMs, 0);
  // A vote with no track binding is stale by definition and dropped.
  room.applyControl(host, "voteSkip", {});
  assert.equal(room.state.playback.skipVotes.length, 0);
});

test("remote config defaults to no announcement or banner", async () => {
  const { env } = fakeWorkerEnv();
  const response = await worker.fetch(new Request("https://party.example/api/config"), env);
  assert.equal(response.status, 200);
  const config = await response.json();
  assert.equal(config.version, 1);
  assert.equal(config.announcement, null);
  assert.equal(config.banner, null);
  assert.deepEqual(config.event, { newYear: { mode: "auto", title: "", body: "" } });
  assert.deepEqual(config.stats, { totalUsers: 0, totalDownloads: 0, online: 0 });
  assert.equal(typeof config.serverMs, "number");
});

test("registering the same install twice counts once", async () => {
  // State saved before remote config has no installs/configHits.
  const { env, registry } = fakeWorkerEnv({}, {
    createHits: {}, presenceHits: {}, parties: {}, presence: {},
  });
  const installId = "11111111-2222-4333-8444-555555555555";
  const first = await postConfig(env, { installId, platform: "android", version: "2.0.1" });
  assert.equal(first.status, 200);
  assert.deepEqual((await first.json()).stats, { totalUsers: 1, totalDownloads: 1, online: 0 });
  const second = await postConfig(env, { installId, platform: "android", version: "2.0.2" });
  assert.equal(second.status, 200);
  assert.deepEqual((await second.json()).stats, { totalUsers: 1, totalDownloads: 1, online: 0 });
  assert.equal(registry.state.installs[installId].version, "2.0.2");
  const config = await (await worker.fetch(
    new Request("https://party.example/api/config"), env)).json();
  assert.equal(config.stats.totalUsers, 1);
});

test("stats opt-out does not record the install", async () => {
  const { env, registry } = fakeWorkerEnv();
  const response = await postConfig(env, {
    installId: "11111111-2222-4333-8444-555555555555",
    platform: "pc",
    version: "0.3.0",
    statsOptOut: true,
  });
  assert.equal(response.status, 200);
  assert.deepEqual((await response.json()).stats, { totalUsers: 0, totalDownloads: 0, online: 0 });
  assert.deepEqual(registry.state.installs, {});
});

test("remote config reads announcement, banner, and new year env", async () => {
  const { env } = fakeWorkerEnv({
    REMOTE_ANNOUNCEMENT_ID: "maint-1",
    REMOTE_ANNOUNCEMENT_TITLE: "Maintenance",
    REMOTE_ANNOUNCEMENT_BODY: "Back soon.",
    REMOTE_ANNOUNCEMENT_URL: "https://example.com/maint",
    REMOTE_BANNER_ID: "sale-1",
    REMOTE_BANNER_TITLE: "Sale",
    REMOTE_NEW_YEAR_MODE: "on",
    REMOTE_NEW_YEAR_TITLE: "Happy New Year",
    REMOTE_NEW_YEAR_BODY: "Thanks for listening.",
  });
  const config = await (await worker.fetch(
    new Request("https://party.example/api/config"), env)).json();
  assert.deepEqual(config.announcement, {
    id: "maint-1",
    title: "Maintenance",
    body: "Back soon.",
    url: "https://example.com/maint",
    enabled: true,
  });
  assert.deepEqual(config.banner, {
    id: "sale-1", title: "Sale", body: "", url: "", enabled: true,
  });
  assert.deepEqual(config.event.newYear, {
    mode: "on", title: "Happy New Year", body: "Thanks for listening.",
  });
});

test("remote config validates install id, platform, and browser origin", async () => {
  const { env } = fakeWorkerEnv({ JAM_ALLOWED_ORIGINS: "https://player.example" });
  const badId = await postConfig(env, { installId: "not-a-uuid", platform: "android" });
  assert.equal(badId.status, 422);
  const badPlatform = await postConfig(env, { platform: "ios" });
  assert.equal(badPlatform.status, 422);
  const browserNoOrigin = await postConfig(env, { platform: "browser" });
  assert.equal(browserNoOrigin.status, 403);
  const androidWithOrigin = await postConfig(env, { platform: "android" },
    { Origin: "https://player.example" });
  assert.equal(androidWithOrigin.status, 403);
  const browserOk = await postConfig(env, {
    installId: "11111111-2222-4333-8444-555555555555", platform: "browser",
  }, { Origin: "https://player.example" });
  assert.equal(browserOk.status, 200);
  assert.equal((await browserOk.json()).stats.totalUsers, 1);
});
