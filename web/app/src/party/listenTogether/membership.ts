import { ytAuthSnapshot } from '@/extension/useYtAuth';
import { cleanCode, CODE_LENGTH, sanitizeServerUrl } from '../invite';
import { memberOf, snapshotOf, type JoinRequest, type PartyMembership, type PartyPreview } from '../models';
import {
  DEFAULT_SERVER,
  IDLE,
  KICK_BLOCK_MS,
  PartyError,
  UNREACHABLE,
  clock,
  messageOf,
  session,
  socketHooks,
  useParty,
} from './session';

const SETTINGS_KEY = 'lilybloom:party';
const SESSION_KEY = 'lilybloom:party-session';

interface Settings {
  customServer: string;
  nickname: string;
}

export function partySettings(): Settings {
  try {
    return { customServer: '', nickname: '', ...(JSON.parse(localStorage.getItem(SETTINGS_KEY) ?? '{}') as Partial<Settings>) };
  } catch {
    return { customServer: '', nickname: '' };
  }
}

export function savePartySettings(change: Partial<Settings>): void {
  localStorage.setItem(SETTINGS_KEY, JSON.stringify({ ...partySettings(), ...change }));
}

/** The server parties are made on: the custom one if set, else LilyBloom Music's. */
export function idleServer(): string {
  return sanitizeServerUrl(partySettings().customServer) ?? DEFAULT_SERVER;
}

function deviceId(): string {
  let id = localStorage.getItem('lilybloom:deviceId');
  if (!id) {
    id = crypto.randomUUID();
    localStorage.setItem('lilybloom:deviceId', id);
  }
  return id;
}

async function sha256(value: string): Promise<string> {
  const bytes = new Uint8Array(await crypto.subtle.digest('SHA-256', new TextEncoder().encode(value)));
  return [...bytes].map((b) => b.toString(16).padStart(2, '0')).join('');
}

/** Who this device jams as: the YouTube Music account it's signed in with (prompt §8. */
async function identity(): Promise<Omit<JoinRequest, 'maxMembers' | 'autoplayEnabled'>> {
  const auth = ytAuthSnapshot();
  const active = auth.signedIn ? auth.active : null;
  if (!active) throw new PartyError('not_signed_in', 'Sign in to YouTube Music to listen together.');
  const name = partySettings().nickname.trim() || active.name;
  return {
    userId: (await sha256(`${active.authUser}:${active.id}`)).slice(0, 32),
    deviceId: deviceId(),
    displayName: name,
    avatarUrl: active.avatarUrl?.startsWith('http') ? active.avatarUrl : null,
  };
}

export async function errorOf(response: Response): Promise<PartyError> {
  const body = (await response.json().catch(() => null)) as { error?: string; message?: string } | null;
  return new PartyError(
    body?.error || `http_${response.status}`,
    body?.message || (response.status === 422 ? 'This account can’t be used to jam.' : `The party server said ${response.status}.`),
    response.status,
  );
}

async function request<T>(url: string, init: RequestInit = {}): Promise<T> {
  let response: Response;
  try {
    response = await fetch(url, { ...init, headers: { 'Content-Type': 'application/json', ...init.headers } });
  } catch {
    throw new PartyError('unreachable', UNREACHABLE);
  }
  if (!response.ok) throw await errorOf(response);
  return (await response.json()) as T;
}

function adoptMembership(base: string, membership: PartyMembership): string {
  session.token = membership.token;
  session.server = base;
  sessionStorage.setItem(SESSION_KEY, JSON.stringify({ code: membership.code, token: session.token, server: session.server }));
  clock.reset();
  const party = snapshotOf(membership.party);
  useParty.setState({
    ...IDLE,
    code: membership.code,
    you: memberOf(membership.you),
    members: party.members,
    maxMembers: party.maxMembers,
    hostOnlyControl: party.hostOnlyControl,
    playback: party.playback,
    queue: party.queue,
    connection: 'connecting',
    activity: useParty.getState().activity,
  });
  socketHooks.connect();
  return membership.code;
}

export async function createParty(options: { maxMembers?: number; autoplayEnabled: boolean }): Promise<string> {
  if (useParty.getState().code) await leaveParty();
  const base = idleServer();
  try {
    const membership = await request<PartyMembership>(`${base}/api/parties`, {
      method: 'POST',
      body: JSON.stringify({ ...(await identity()), maxMembers: options.maxMembers ?? 5, autoplayEnabled: options.autoplayEnabled }),
    });
    return adoptMembership(base, membership);
  } catch (error) {
    useParty.setState({ error: messageOf(error) });
    throw error;
  }
}

/** Joins [code], on [serverUrl] when an invite named one. */
export async function joinParty(rawCode: string, serverUrl?: string | null): Promise<string> {
  const code = cleanCode(rawCode);
  if (!code) throw new PartyError('bad_code', `A party code is ${CODE_LENGTH} letters or digits.`);
  refuseIfRecentlyKicked(code);
  const base = sanitizeServerUrl(serverUrl) ?? idleServer();
  const current = useParty.getState();
  if (current.code === code && session.server === base) return code;
  try {
    const membership = await request<PartyMembership>(`${base}/api/parties/${code}/join`, {
      method: 'POST',
      body: JSON.stringify(await identity()),
    });
    const previous = current.code && session.token && session.server ? { code: current.code, token: session.token, server: session.server } : null;
    socketHooks.disconnect();
    if (previous) void releaseSlot(previous.server, previous.code, previous.token);
    return adoptMembership(base, membership);
  } catch (error) {
    useParty.setState({ error: messageOf(error) });
    throw error;
  }
}

export async function previewParty(rawCode: string, serverUrl?: string | null): Promise<PartyPreview> {
  const code = cleanCode(rawCode);
  if (!code) throw new PartyError('bad_code', `A party code is ${CODE_LENGTH} letters or digits.`);
  refuseIfRecentlyKicked(code);
  const base = sanitizeServerUrl(serverUrl) ?? idleServer();
  try {
    return await request<PartyPreview>(`${base}/api/parties/${code}/preview`);
  } catch (error) {
    if (error instanceof PartyError && error.code === 'http_404') {
      return { code, hostName: '', memberCount: 0, maxMembers: 5, isFull: false, members: [] };
    }
    throw error;
  }
}

function releaseSlot(base: string, code: string, held: string): Promise<void> {
  return fetch(`${base}/api/parties/${code}/leave`, { method: 'POST', headers: { Authorization: `Bearer ${held}` } })
    .then(() => undefined)
    .catch(() => undefined);
}

export async function leaveParty(): Promise<void> {
  const { code } = useParty.getState();
  const held = session.token;
  const base = session.server;
  socketHooks.disconnect();
  session.token = null;
  session.server = null;
  sessionStorage.removeItem(SESSION_KEY);
  clock.reset();
  useParty.setState({ ...IDLE, activity: useParty.getState().activity });
  if (code && held && base) await releaseSlot(base, code, held);
}

/** Picks a party back up after a reload, inside the server's grace period. */
export function resumeSession(): void {
  if (useParty.getState().code) return;
  try {
    const saved = JSON.parse(sessionStorage.getItem(SESSION_KEY) ?? 'null') as { code: string; token: string; server: string } | null;
    if (!saved?.code || !saved.token || !saved.server) return;
    session.token = saved.token;
    session.server = saved.server;
    useParty.setState({ ...IDLE, code: saved.code, connection: 'connecting' });
    socketHooks.connect();
  } catch {
    sessionStorage.removeItem(SESSION_KEY);
  }
}

export function partyServer(): string | null {
  return session.server;
}

const KICKS_KEY = 'lilybloom:party-kicked';

function recentKicks(): Record<string, number> {
  try {
    const all = JSON.parse(localStorage.getItem(KICKS_KEY) ?? '{}') as Record<string, number>;
    return Object.fromEntries(Object.entries(all).filter(([, until]) => until > Date.now()));
  } catch {
    return {};
  }
}

export function recordKick(code: string): void {
  localStorage.setItem(KICKS_KEY, JSON.stringify({ ...recentKicks(), [code]: Date.now() + KICK_BLOCK_MS }));
}

function refuseIfRecentlyKicked(code: string): void {
  if (recentKicks()[code]) throw new PartyError('kicked', 'You were removed from this party. You can rejoin tomorrow.');
}

