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


async function createRoom(env = { PARTY_MAX_MEMBERS: "30" }) {
  const ctx = fakeCtx();
  const room = new PartyRoom(ctx, env);
  const response = await room.fetch(new Request("https://party.internal/internal/create", {
    method: "POST",
    body: JSON.stringify({
      code: "ABC123",
      request: { userId: "u1", deviceId: "d1", displayName: "Host", maxMembers: 10 },
    }),
  }));
  assert.equal(response.status, 201);
  const created = await response.json();
  assert.equal(created.party.maxMembers, Number(env.PARTY_MAX_MEMBERS || 0));
  return { ctx, room, created };
}

test("normaliseCode matches the Go backend", () => {
  assert.equal(normaliseCode("o 1 l i"), "0111");
  assert.equal(normaliseCode("abc-def"), "ABCDEF");
});

test("party holds 30 members and existing members can rejoin when full", async () => {
  const { room } = await createRoom();
  let lastJoin;
  for (let i = 2; i <= 30; i++) {
    const response = await room.fetch(new Request("https://party.internal/internal/join", {
      method: "POST",
      body: JSON.stringify({
        request: { userId: `u${i}`, deviceId: `d${i}`, displayName: `User ${i}` },
        rejoinToken: "",
      }),
    }));
    assert.equal(response.status, 200, `join ${i}`);
    lastJoin = await response.json();
  }
  const overflow = await room.fetch(new Request("https://party.internal/internal/join", {
    method: "POST",
    body: JSON.stringify({
      request: { userId: "u31", deviceId: "d31", displayName: "User 31" },
      rejoinToken: "",
    }),
  }));
  assert.equal(overflow.status, 409);
  assert.equal((await overflow.json()).error, "party_full");

  const rejoin = await room.fetch(new Request("https://party.internal/internal/join", {
    method: "POST",
    body: JSON.stringify({
      request: { userId: "u30", deviceId: "d30", displayName: "User 30" },
      rejoinToken: lastJoin.token,
    }),
  }));
  assert.equal(rejoin.status, 200);

  const preview = await room.fetch(new Request("https://party.internal/internal/preview"));
  const body = await preview.json();
  assert.equal(body.memberCount, 30);
  assert.equal(body.maxMembers, 30);
  assert.equal(body.isFull, true);
});


test("self-hosted party without a configured cap is unlimited", async () => {
  const { room, created } = await createRoom({});
  assert.equal(created.party.maxMembers, 0);
  for (let i = 2; i <= 35; i++) {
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
  assert.equal(body.memberCount, 35);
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
