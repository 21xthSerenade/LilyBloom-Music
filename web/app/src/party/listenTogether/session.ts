import { create } from 'zustand';
import { config } from '@/config';
import { ServerClock } from '../clock';
import { sanitizeServerUrl } from '../invite';
import {
  EMPTY_PLAYBACK,
  EMPTY_QUEUE,
  type PartyActivity,
  type PartyMember,
  type PartyPlayback,
  type PartyQueue,
} from '../models';

/** Listen Together, the client half (ListenTogether.kt): membership, the socket. */

/** Empty only in a dev build run without VITE_PARTY_SERVER_URL. */
export const DEFAULT_SERVER = sanitizeServerUrl(config.partyServerUrl) ?? '';
export const MAX_UPCOMING = 25;
export const PING_INTERVAL_MS = 15_000;
export const REPORT_INTERVAL_MS = 10_000;
export const KICK_BLOCK_MS = 24 * 60 * 60 * 1000;
export const ACTIVITY_LIMIT = 100;
/** Failed connects in a row before asking the server whether the membership still exists. */
export const CHECK_AFTER_FAILURES = 3;
export const UNREACHABLE = 'Couldn’t reach the party server.';

export type Connection = 'offline' | 'connecting' | 'live';

export interface PartyState {
  code: string | null;
  you: PartyMember | null;
  members: PartyMember[];
  maxMembers: number;
  hostOnlyControl: boolean;
  playback: PartyPlayback;
  /** Held apart from [playback] because it arrives apart; replaced only when it changed. */
  queue: PartyQueue;
  connection: Connection;
  /** False until the first round trip; the playhead is a guess until then. */
  clockSynced: boolean;
  roundTripMs: number;
  error: string | null;
  /** The last 100 actions this session. */
  activity: PartyActivity[];
  /** A resume this device accepted but may not perform yet (partySync owns it). */
  awaitingStart: boolean;
}

export const IDLE: PartyState = {
  code: null,
  you: null,
  members: [],
  maxMembers: 5,
  hostOnlyControl: false,
  playback: EMPTY_PLAYBACK,
  queue: EMPTY_QUEUE,
  connection: 'offline',
  clockSynced: false,
  roundTripMs: 0,
  error: null,
  activity: [],
  awaitingStart: false,
};

export const useParty = create<PartyState>()(() => IDLE);

/** True for a listener in a party whose host has taken control of it. */
export function controlsLocked(state: PartyState = useParty.getState()): boolean {
  return !!state.code && state.hostOnlyControl && state.you?.isHost !== true;
}

export class PartyError extends Error {
  constructor(
    readonly code: string,
    message: string,
    readonly status?: number,
  ) {
    super(message);
  }
}

export const clock = new ServerClock();

/** The live membership's credentials; membership writes, the socket reads. */
export const session: { token: string | null; server: string | null } = { token: null, server: null };

/** Socket lifecycle, registered by socket.ts so membership need not import it. */
export const socketHooks: { connect: () => void; disconnect: () => void } = {
  connect: () => undefined,
  disconnect: () => undefined,
};

export function messageOf(error: unknown): string {
  return error instanceof PartyError ? error.message : UNREACHABLE;
}
