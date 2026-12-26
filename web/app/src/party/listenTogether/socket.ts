import { memberOf, playbackOf, queueOf, snapshotOf, type PartyActivity, type PartyTrack } from '../models';
import { errorOf, leaveParty, recordKick } from './membership';
import {
  ACTIVITY_LIMIT,
  CHECK_AFTER_FAILURES,
  PING_INTERVAL_MS,
  REPORT_INTERVAL_MS,
  clock,
  session,
  socketHooks,
  useParty,
} from './session';

let socket: WebSocket | null = null;

function send(frame: Record<string, unknown>): void {
  if (socket?.readyState === WebSocket.OPEN) socket.send(JSON.stringify(frame));
}

function control(action: string, body: Record<string, unknown> = {}): void {
  send({ type: 'control', action, ...body });
}

export const party = {
  play: (positionMs?: number) => control('play', positionMs !== undefined ? { positionMs: Math.round(positionMs) } : {}),
  pause: (positionMs?: number) => control('pause', positionMs !== undefined ? { positionMs: Math.round(positionMs) } : {}),
  seek: (positionMs: number) => control('seek', { positionMs: Math.round(positionMs) }),
  next: () => control('next'),
  previous: () => control('previous'),
  setTrack: (track: PartyTrack, positionMs = 0, isPlaying = true) =>
    control('setTrack', { track, positionMs: Math.round(positionMs), isPlaying }),
  setQueue: (queue: PartyTrack[], index: number) => control('setQueue', { queue, queueIndex: index }),
  queueAdd: (tracks: PartyTrack[], playNext = false) => control('queueAdd', { tracks, playNext }),
  queueRemove: (videoId: string) => control('queueRemove', { videoId }),
  queueClear: () => control('queueClear'),
  queueMove: (fromIndex: number, toIndex: number, videoId?: string) =>
    control('queueMove', { fromIndex, toIndex, ...(videoId && { videoId }) }),
  setMaxMembers: (maxMembers: number) => control('setMaxMembers', { maxMembers }),
  kick: (memberId: string) => control('kick', { memberId }),
  setAutoplay: (enabled: boolean) => control('setAutoplay', { enabled }),
  setHostOnlyControl: (enabled: boolean) => control('setHostOnlyControl', { enabled }),
};

/** Where this device should be in the current track, right now, in ms. */
export function partyPositionMs(): number | null {
  const { playback } = useParty.getState();
  const track = playback.track;
  if (!track) return null;
  if (!playback.isPlaying) return playback.positionMs;
  const serverNow = clock.serverNowMs();
  if (serverNow === null) return playback.effectivePositionMs;
  const position = playback.positionMs + Math.max(0, serverNow - playback.anchorMs);
  return track.durationMs ? Math.min(position, track.durationMs) : position;
}

/** How far ahead the party's next resume is scheduled (the play lead). */
export function msUntilStart(): number {
  const { playback } = useParty.getState();
  if (!playback.isPlaying) return 0;
  const serverNow = clock.serverNowMs();
  return serverNow === null ? 0 : Math.max(0, playback.anchorMs - serverNow);
}

let loopId = 0;
let timers: ReturnType<typeof setTimeout>[] = [];

function clearTimers() {
  timers.forEach(clearTimeout);
  timers = [];
}

function disconnect(): void {
  loopId++;
  clearTimers();
  const s = socket;
  socket = null;
  if (s && s.readyState <= WebSocket.OPEN) s.close(1000, 'left');
}

/** Connect, pump frames until the socket goes, back off with jitter, go round again. */
function connect(): void {
  disconnect();
  const id = ++loopId;
  let backoff = 1000;
  let failures = 0;

  const open = () => {
    const { code } = useParty.getState();
    if (id !== loopId || !code || !session.token || !session.server) return;
    useParty.setState({ connection: 'connecting' });
    const ws = new WebSocket(`${session.server.replace(/^http/, 'ws')}/ws/parties/${code}`, ['lilybloom.v1', `lilybloom.token.${session.token}`]);
    socket = ws;
    let opened = false;
    ws.onopen = () => {
      if (id !== loopId) return;
      opened = true;
      failures = 0;
      backoff = 1000;
      useParty.setState({ connection: 'live', error: null });
      for (let i = 0; i < 4; i++) timers.push(setTimeout(ping, i * 300));
      timers.push(setInterval(ping, PING_INTERVAL_MS) as unknown as ReturnType<typeof setTimeout>);
      timers.push(setInterval(report, REPORT_INTERVAL_MS) as unknown as ReturnType<typeof setTimeout>);
    };
    ws.onmessage = (event) => {
      if (id === loopId) onFrame(String(event.data));
    };
    ws.onclose = () => {
      if (id !== loopId || socket !== ws) return;
      socket = null;
      clearTimers();
      clock.reset();
      useParty.setState({ connection: 'connecting', clockSynced: false });
      if (!opened && ++failures >= CHECK_AFTER_FAILURES) {
        failures = 0;
        void checkMembership();
      }
      const wait = backoff / 2 + Math.random() * (backoff + 1);
      backoff = Math.min(backoff * 2, 30_000);
      timers.push(setTimeout(open, wait));
    };
  };
  open();
}

/** A browser can't read why a handshake failed. */
async function checkMembership(): Promise<void> {
  const { code } = useParty.getState();
  if (!code || !session.token || !session.server) return;
  try {
    const response = await fetch(`${session.server}/api/parties/${code}`, { headers: { Authorization: `Bearer ${session.token}` } });
    if (response.status === 401 || response.status === 404) {
      const why = await errorOf(response);
      await leaveParty();
      useParty.setState({ error: why.status === 404 ? 'That party has ended.' : why.message });
    }
  } catch {
  }
}

function ping(): void {
  send({ type: 'ping', clientMs: clock.nowMs() });
}

function report(): void {
  const position = partyPositionMs();
  if (position === null) return;
  send({ type: 'report', positionMs: Math.round(position), isPlaying: useParty.getState().playback.isPlaying });
}

function recordActivity(entry: PartyActivity): void {
  useParty.setState((s) => ({ activity: [entry, ...s.activity].slice(0, ACTIVITY_LIMIT) }));
}

function onFrame(text: string): void {
  const received = clock.nowMs();
  let frame: Record<string, unknown>;
  try {
    frame = JSON.parse(text) as Record<string, unknown>;
  } catch {
    return;
  }
  const state = useParty.getState();
  switch (frame.type) {
    case 'welcome': {
      if (!frame.party) return;
      const party = snapshotOf(frame.party as never);
      useParty.setState({
        code: party.code || state.code,
        you: frame.you ? memberOf(frame.you as never) : state.you,
        members: party.members,
        maxMembers: party.maxMembers,
        hostOnlyControl: party.hostOnlyControl,
        playback: party.playback,
        queue: party.queue,
        connection: 'live',
        error: null,
      });
      break;
    }
    case 'pong': {
      const sentAt = Number(frame.clientMs);
      const serverMs = Number(frame.serverMs);
      if (!Number.isFinite(sentAt) || !Number.isFinite(serverMs)) return;
      clock.record(sentAt, serverMs, received);
      useParty.setState({ clockSynced: clock.synced, roundTripMs: clock.roundTripMs });
      break;
    }
    case 'state': {
      const playback = playbackOf(frame.playback as never);
      if (playback.seq < state.playback.seq) return;
      useParty.setState({ playback });
      if (playback.queueSeq !== useParty.getState().queue.seq) send({ type: 'syncQueue' });
      break;
    }
    case 'queue': {
      const queue = queueOf(frame.queue as never);
      if (queue.seq < state.queue.seq) return;
      useParty.setState({ queue });
      break;
    }
    case 'members': {
      const members = ((frame.members as unknown[]) ?? []).map((m) => memberOf(m as never));
      const maxMembers = typeof frame.maxMembers === 'number' ? frame.maxMembers : state.maxMembers;
      const hostOnlyControl = typeof frame.hostOnlyControl === 'boolean' ? frame.hostOnlyControl : state.hostOnlyControl;
      const you = (state.you && members.find((m) => m.memberId === state.you!.memberId)) ?? state.you;
      useParty.setState({ members, maxMembers, hostOnlyControl, you });
      break;
    }
    case 'activity': {
      const action = typeof frame.action === 'string' ? frame.action : null;
      const by = typeof frame.by === 'string' && frame.by ? frame.by : null;
      if (!action || !by) return;
      recordActivity({ action, by, atMs: typeof frame.atMs === 'number' ? frame.atMs : Date.now(), detail: String(frame.detail ?? '') });
      break;
    }
    case 'error': {
      const reason = String(frame.error ?? '');
      useParty.setState({ error: typeof frame.message === 'string' ? frame.message : reason });
      if (reason === 'bad_token' || reason === 'no_such_party') void leaveParty();
      break;
    }
    case 'bye': {
      if (frame.reason === 'kicked' && state.code) recordKick(state.code);
      const kicked = frame.reason === 'kicked';
      void leaveParty().then(() => kicked && useParty.setState({ error: 'The host removed you from the party.' }));
      break;
    }
  }
}

socketHooks.connect = connect;
socketHooks.disconnect = disconnect;
