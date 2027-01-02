// WebSocket entry points for PartyRoom; the room is passed in explicitly.

import {
  FRAME_RATE,
  SOCKET_PROTOCOL,
  nowMs,
  isAllowedOrigin,
  socketToken,
} from "./partyCore.js";

export async function handleWebSocket(room, request) {
  const origin = request.headers.get("Origin") || "";
  if (origin && !isAllowedOrigin(room.env, origin)) {
    return new Response("origin not allowed", { status: 403 });
  }
  const token = socketToken(request);
  if (!token) return new Response("missing token", { status: 401 });
  const member = await room.authenticate(token);
  if (!member) return new Response("bad token", { status: 401 });
  if (request.headers.get("Upgrade") !== "websocket") {
    return new Response("expected websocket", { status: 426 });
  }
  const pair = new WebSocketPair();
  const [client, server] = Object.values(pair);
  room.ctx.acceptWebSocket(server);
  server.serializeAttachment({ memberId: member.memberId });
  member.lastSeenMs = nowMs();
  room.state.touchedAtMs = nowMs();
  room.refreshEmptiness();
  await room.save();
  await room.scheduleAlarm();
  const headers = {};
  const offered = (request.headers.get("Sec-WebSocket-Protocol") || "")
    .split(",")
    .map((s) => s.trim());
  if (offered.includes(SOCKET_PROTOCOL)) {
    headers["Sec-WebSocket-Protocol"] = SOCKET_PROTOCOL;
  }
  server.send(JSON.stringify({
    type: "welcome",
    you: room.memberWire(member, room.connectedMemberIds()),
    party: room.partyWire(),
    serverMs: nowMs(),
  }));
  room.broadcast(room.membersFrame());
  return new Response(null, { status: 101, webSocket: client, headers });
}

export async function webSocketMessage(room, ws, message) {
  await room.loaded;
  if (!room.state) return;
  const memberId = ws.deserializeAttachment()?.memberId;
  const member = room.state.members[memberId];
  if (!member) return;
  let frame;
  try {
    frame = JSON.parse(typeof message === "string" ? message : new TextDecoder().decode(message));
  } catch {
    return;
  }
  if (!frame?.type) return;
  if (!room.spendBudget(memberId, "frame", FRAME_RATE)) {
    ws.send(JSON.stringify({
      type: "error",
      error: "rate_limited",
      message: "Too many messages at once.",
    }));
    return;
  }
  member.lastSeenMs = nowMs();
  switch (frame.type) {
    case "ping":
      ws.send(JSON.stringify({
        type: "pong",
        clientMs: frame.clientMs,
        serverMs: nowMs(),
      }));
      return;
    case "sync":
      ws.send(JSON.stringify(room.stateFrame()));
      return;
    case "syncQueue":
      ws.send(JSON.stringify(room.queueFrame()));
      return;
    case "report":
      return;
    case "chat":
      await room.handleChat(ws, member, frame);
      return;
    case "control":
      await room.handleControl(ws, member, frame);
      return;
    default:
      return;
  }
}

export async function webSocketClose(room, ws) {
  await room.loaded;
  if (!room.state) return;
  const memberId = ws.deserializeAttachment()?.memberId;
  const member = room.state.members[memberId];
  if (member) member.lastSeenMs = nowMs();
  room.refreshEmptiness();
  await room.save();
  room.broadcast(room.membersFrame());
  await room.scheduleAlarm();
}

export async function webSocketError(room, ws) {
  await room.webSocketClose(ws);
}
