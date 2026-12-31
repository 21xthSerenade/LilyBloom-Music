import assert from "node:assert/strict";
import test from "node:test";
import worker, { PartyRoom, Registry, normaliseCode } from "./worker.js";
import { validateAvatarDataUrl } from "./partyCore.js";

function fakeCtx(initialState) {
  const store = new Map();
  if (initialState) store.set("state", structuredClone(initialState));
  const sockets = [];
  return {
    storage: {
      async get(key) { return store.get(key); },
      async put(key, value) { store.set(key, structuredClone(value)); },
      async delete(key) { return store.delete(key); },
      async deleteAll() { store.clear(); },
      async setAlarm() {},
    },
    blockConcurrencyWhile(fn) { return fn(); },
    getWebSockets() { return sockets; },
    acceptWebSocket(ws) { sockets.push(ws); },
    sockets,
    store,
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


const jpegDataUrl = (width = 192, height = 192, fill = 0) => {
  const bytes = Buffer.from([
    0xff, 0xd8,
    0xff, 0xfe, 0x00, 0x04, fill, fill,
    0xff, 0xc0, 0x00, 0x11, 0x08,
    height >> 8, height & 0xff, width >> 8, width & 0xff,
    0x03, 0x01, 0x22, 0x00, 0x02, 0x11, 0x01, 0x03, 0x11, 0x01,
    0xff, 0xd9,
  ]);
  return `data:image/jpeg;base64,${bytes.toString("base64")}`;
};

async function createRoom(env = { PARTY_MAX_MEMBERS: "30" }, request = {}) {
  const ctx = fakeCtx();
  const room = new PartyRoom(ctx, env);
  const response = await room.fetch(new Request("https://party.internal/internal/create", {
    method: "POST",
    body: JSON.stringify({
      code: "ABC123",
      request: {
        userId: "u1", deviceId: "d1", displayName: "Host", maxMembers: 10, ...request,
      },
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


test("custom avatar validation accepts only small bounded JPEGs", () => {
  const avatar = validateAvatarDataUrl(jpegDataUrl());
  assert.equal(avatar.width, 192);
  assert.equal(avatar.contentType, "image/jpeg");
  assert.throws(() => validateAvatarDataUrl(jpegDataUrl(512, 512)));
  assert.throws(() => validateAvatarDataUrl("data:image/png;base64,iVBORw0KGgo="));
  assert.throws(() => validateAvatarDataUrl(`data:image/jpeg;base64,${"A".repeat(50_000)}`));
});

test("custom profile travels through create, preview, chat, and profile sync", async () => {
  const fallback = "https://yt3.googleusercontent.com/host=s192";
  const { ctx, room, created } = await createRoom(
    { PARTY_MAX_MEMBERS: "30" },
    { displayName: "Takayuki", avatarUrl: fallback, avatarDataUrl: jpegDataUrl() },
  );
  const host = room.state.members[created.you.memberId];
  assert.equal(created.you.displayName, "Takayuki");
  assert.match(created.you.avatarUrl, /^\/api\/parties\/ABC123\/avatar\//);
  assert.equal("avatarToken" in created.you, false);
  assert.equal(JSON.stringify(created.party).includes("avatarDataUrl"), false);
  assert.ok(ctx.store.has(`avatar:${host.memberId}`));
  assert.equal(JSON.stringify(ctx.store.get("state")).includes("base64"), false);

  const preview = await (await room.fetch(
    new Request("https://party.internal/internal/preview"),
  )).json();
  assert.equal(preview.members[0].avatarUrl, created.you.avatarUrl);

  const avatarPath = created.you.avatarUrl.replace("/api/parties/ABC123", "/internal");
  const avatarResponse = await room.fetch(new Request(`https://party.internal${avatarPath}`));
  assert.equal(avatarResponse.status, 200);
  assert.equal(avatarResponse.headers.get("content-type"), "image/jpeg");
  assert.equal(avatarResponse.headers.get("x-content-type-options"), "nosniff");
  assert.ok((await avatarResponse.arrayBuffer()).byteLength > 0);
  const wrongToken = await room.fetch(new Request(
    `https://party.internal/internal/avatar/${host.memberId}?v=wrong`,
  ));
  assert.equal(wrongToken.status, 404);

  const socket = fakeSocket();
  ctx.acceptWebSocket(socket);
  socket.serializeAttachment({ memberId: host.memberId });
  await room.webSocketMessage(socket, JSON.stringify({
    type: "chat", action: "send", clientId: "avatar-chat", text: "hello",
  }));
  assert.equal(room.state.chatMessages[0].avatarUrl, created.you.avatarUrl);

  const tokenBefore = host.avatarToken;
  const same = await room.fetch(new Request("https://party.internal/internal/avatar", {
    method: "POST",
    headers: { Authorization: `Bearer ${created.token}` },
    body: JSON.stringify({
      displayName: "Takayuki",
      avatarUrl: fallback,
      avatarDataUrl: jpegDataUrl(),
    }),
  }));
  assert.equal(same.status, 200);
  assert.equal(host.avatarToken, tokenBefore, "identical reconnect avatar is a no-op");
  assert.equal(host.avatarUploads, 1);

  const tooSoon = await room.fetch(new Request("https://party.internal/internal/avatar", {
    method: "POST",
    headers: { Authorization: `Bearer ${created.token}` },
    body: JSON.stringify({
      displayName: "Yuki",
      avatarUrl: fallback,
      avatarDataUrl: jpegDataUrl(192, 192, 7),
    }),
  }));
  assert.equal(tooSoon.status, 429);

  host.avatarUpdatedAtMs = Date.now() - 11_000;
  host.profileUpdatedAtMs = Date.now() - 2_000;
  const changed = await room.fetch(new Request("https://party.internal/internal/avatar", {
    method: "POST",
    headers: { Authorization: `Bearer ${created.token}` },
    body: JSON.stringify({
      displayName: "Yuki",
      avatarUrl: fallback,
      avatarDataUrl: jpegDataUrl(192, 192, 7),
    }),
  }));
  assert.equal(changed.status, 200);
  const changedBody = await changed.json();
  assert.equal(changedBody.you.displayName, "Yuki");
  assert.notEqual(changedBody.you.avatarUrl, created.you.avatarUrl);
  assert.equal(room.state.chatMessages[0].displayName, "Yuki");
  assert.equal(room.state.chatMessages[0].avatarUrl, changedBody.you.avatarUrl);
  assert.ok(socket.sent.some((frame) => frame.type === "chat" && frame.action === "history"));
});

test("avatar bytes are deleted on leave and kick, chat falls back", async () => {
  const fallback = "https://yt3.googleusercontent.com/listener=s192";
  const { ctx, room, created } = await createRoom(
    { PARTY_MAX_MEMBERS: "30" },
    { avatarDataUrl: jpegDataUrl() },
  );
  const join = async (n) => {
    const response = await room.fetch(new Request("https://party.internal/internal/join", {
      method: "POST",
      body: JSON.stringify({
        request: {
          userId: `u${n}`,
          deviceId: `d${n}`,
          displayName: `User ${n}`,
          avatarUrl: fallback,
          avatarDataUrl: jpegDataUrl(192, 192, n),
        },
        rejoinToken: "",
      }),
    }));
    assert.equal(response.status, 200);
    return response.json();
  };
  const leaving = await join(2);
  const kicked = await join(3);
  for (const joined of [leaving, kicked]) {
    const member = room.state.members[joined.you.memberId];
    room.sendChat(member, { clientId: `c-${member.memberId}`, text: "hi" });
    assert.ok(ctx.store.has(`avatar:${member.memberId}`));
  }

  const leave = await room.fetch(new Request("https://party.internal/internal/leave", {
    method: "POST",
    headers: { Authorization: `Bearer ${leaving.token}` },
  }));
  assert.equal(leave.status, 200);
  assert.equal(ctx.store.has(`avatar:${leaving.you.memberId}`), false);
  assert.equal(
    room.state.chatMessages.find((m) => m.memberId === leaving.you.memberId).avatarUrl,
    fallback,
  );

  const host = room.state.members[created.you.memberId];
  const hostSocket = fakeSocket();
  ctx.acceptWebSocket(hostSocket);
  hostSocket.serializeAttachment({ memberId: host.memberId });
  await room.webSocketMessage(hostSocket, JSON.stringify({
    type: "control", action: "kick", memberId: kicked.you.memberId,
  }));
  assert.equal(ctx.store.has(`avatar:${kicked.you.memberId}`), false);
  assert.equal(
    room.state.chatMessages.find((m) => m.memberId === kicked.you.memberId).avatarUrl,
    fallback,
  );
});

test("party expiry deletes avatar bytes with the room", async () => {
  const { ctx, room, created } = await createRoom(
    { PARTY_MAX_MEMBERS: "30" },
    { avatarDataUrl: jpegDataUrl() },
  );
  assert.ok(ctx.store.has(`avatar:${created.you.memberId}`));
  room.state.createdAtMs = Date.now() - 13 * 60 * 60 * 1000;
  await room.alarm();
  assert.equal(room.state, null);
  assert.equal(ctx.store.size, 0);
});

test("older clients without avatarDataUrl keep the external fallback", async () => {
  const fallback = "https://yt3.googleusercontent.com/old=s192";
  const { created } = await createRoom(
    { PARTY_MAX_MEMBERS: "30" },
    { avatarUrl: fallback },
  );
  assert.equal(created.you.avatarUrl, fallback);
});

test("avatar-bearing joins are rate limited by IP", async () => {
  const registry = new Registry(fakeCtx(), {});
  for (let i = 0; i < 20; i++) {
    const response = await registry.fetch(new Request(
      "https://registry.internal/internal/allow-avatar-join",
      { method: "POST", body: JSON.stringify({ ip: "203.0.113.7" }) },
    ));
    assert.equal((await response.json()).allowed, true);
  }
  const blocked = await registry.fetch(new Request(
    "https://registry.internal/internal/allow-avatar-join",
    { method: "POST", body: JSON.stringify({ ip: "203.0.113.7" }) },
  ));
  assert.equal((await blocked.json()).allowed, false);
});

test("public Worker routes serve and update room avatars", async () => {
  const { env } = fakeWorkerEnv({ PARTY_MAX_MEMBERS: "30" });
  const createdResponse = await worker.fetch(new Request("https://party.example/api/parties", {
    method: "POST",
    headers: { "CF-Connecting-IP": "203.0.113.8" },
    body: JSON.stringify({
      userId: "u1",
      deviceId: "d1",
      displayName: "Host",
      avatarUrl: "https://yt3.googleusercontent.com/host=s192",
      avatarDataUrl: jpegDataUrl(),
    }),
  }), env);
  assert.equal(createdResponse.status, 201);
  const created = await createdResponse.json();
  const avatarResponse = await worker.fetch(
    new Request(`https://party.example${created.you.avatarUrl}`),
    env,
  );
  assert.equal(avatarResponse.status, 200);
  assert.equal(avatarResponse.headers.get("content-type"), "image/jpeg");

  const profileResponse = await worker.fetch(new Request(
    `https://party.example/api/parties/${created.code}/avatar`,
    {
      method: "POST",
      headers: { Authorization: `Bearer ${created.token}` },
      body: JSON.stringify({
        displayName: "Host",
        avatarUrl: "https://yt3.googleusercontent.com/host=s192",
        avatarDataUrl: jpegDataUrl(),
      }),
    },
  ), env);
  assert.equal(profileResponse.status, 200);
});

test("idle room with no connected members survives until max age", async () => {
  const { room, created } = await createRoom({ PARTY_MAX_MEMBERS: "30" });
  room.state.emptySinceMs = Date.now() - 60 * 60 * 1000;
  room.state.members[created.you.memberId].lastSeenMs = Date.now() - 60 * 60 * 1000;
  await room.alarm();
  assert.ok(room.state);
  assert.ok(room.state.members[created.you.memberId]);
});

test("last member leaving destroys the room at once", async () => {
  const { ctx, room, created } = await createRoom({ PARTY_MAX_MEMBERS: "30" });
  const response = await room.fetch(new Request("https://party.internal/internal/leave", {
    method: "POST",
    headers: { authorization: `Bearer ${created.token}` },
  }));
  assert.equal(response.status, 200);
  assert.equal(room.state, null);
  assert.equal(ctx.store.size, 0);
});
