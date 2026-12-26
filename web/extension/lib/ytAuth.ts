import type { YtAccount, YtAuthState, YtChannel } from '@lilybloom/shared/bridge';
import {
  ACCOUNTS_TTL_MS,
  MAX_LOGINS,
  MUSIC_ORIGIN,
  SESSION_COOKIES,
  loadPrefs,
  musicApi,
  savePrefs,
  signedFetch,
  signingSecret,
  type Identity,
} from './ytAuthSession';

export { MUSIC_ORIGIN, SignedOutError, signedFetch } from './ytAuthSession';

type Json = Record<string, unknown>;

/** Every object stored under [key], anywhere inside. */
function renderers(root: unknown, key: string, out: Json[] = []): Json[] {
  if (Array.isArray(root)) for (const item of root) renderers(item, key, out);
  else if (root && typeof root === 'object') {
    for (const [k, v] of Object.entries(root)) {
      if (k === key && v && typeof v === 'object' && !Array.isArray(v)) out.push(v as Json);
      else renderers(v, key, out);
    }
  }
  return out;
}

/** The first string under [key], anywhere inside. */
function findString(root: unknown, key: string): string | null {
  if (Array.isArray(root)) {
    for (const item of root) {
      const found = findString(item, key);
      if (found) return found;
    }
  } else if (root && typeof root === 'object') {
    for (const [k, v] of Object.entries(root)) {
      if (k === key && typeof v === 'string' && v) return v;
      const found = findString(v, key);
      if (found) return found;
    }
  }
  return null;
}

/** A `runs` or `simpleText` field as plain text. */
function text(node: unknown): string {
  const n = node as { runs?: { text?: string }[]; simpleText?: string } | undefined;
  if (n?.runs) return n.runs.map((r) => r.text ?? '').join('');
  return n?.simpleText ?? '';
}

function photo(item: Json): string | null {
  const thumbnails = (item.accountPhoto as { thumbnails?: { url?: string }[] } | undefined)?.thumbnails;
  return thumbnails?.at(-1)?.url ?? null;
}

interface StoredChannel extends YtChannel {
  authUser: string;
  pageId: string | null;
  /** YouTube's own choice for this login, which is the default here too. */
  selectedOnWeb: boolean;
}

interface StoredAccount extends Omit<YtAccount, 'channels'> {
  channels: StoredChannel[];
}

function channelId(authUser: string, pageId: string | null): string {
  return `${authUser}:${pageId ?? 'own'}`;
}

function parseChannels(root: unknown, authUser: string): StoredChannel[] {
  const channels: StoredChannel[] = [];
  for (const item of renderers(root, 'accountItem')) {
    const name = text(item.accountName);
    if (!name) continue;
    const pageId = findString(item, 'pageId');
    const handle = text(item.channelHandle) || text(item.accountByline) || null;
    const id = channelId(authUser, pageId);
    if (channels.some((c) => c.id === id)) continue;
    channels.push({
      id,
      name,
      handle,
      avatarUrl: photo(item),
      brand: pageId !== null,
      authUser,
      pageId,
      selectedOnWeb: item.isSelected === true,
    });
  }
  return channels;
}

/** What went wrong reading the accounts, in words the popup can show; null when it worked. */
let problem: string | null = null;

/** Why a response has no account in it, read from what Google says about the session. */
function describeEmpty(endpoint: string, body: unknown): string {
  const services =
    (body as { responseContext?: { serviceTrackingParams?: { params?: Json[] }[] } })?.responseContext
      ?.serviceTrackingParams ?? [];
  const loggedIn = services.flatMap((service) => service.params ?? []).find((param) => param.key === 'logged_in')?.value;
  if (loggedIn === '0') return `${endpoint}: YouTube answered as if signed out (the session wasn't accepted)`;
  const keys = body && typeof body === 'object' ? Object.keys(body).join(', ') : typeof body;
  return `${endpoint}: no account in the answer (${keys})`;
}

/** One login, or null with the reason when that index isn't signed in. */
async function readLogin(authUser: string): Promise<{ account: StoredAccount | null; why: string | null }> {
  const identity = { authUser, pageId: null };
  let header: Json | undefined;
  try {
    const menu = await musicApi('account/account_menu', identity);
    header = renderers(menu, 'activeAccountHeaderRenderer')[0];
    if (!header) return { account: null, why: describeEmpty('account_menu', menu) };
  } catch (error) {
    return { account: null, why: `account_menu: ${error instanceof Error ? error.message : String(error)}` };
  }

  const name = text(header.accountName) || 'YouTube Music';
  const email = text(header.email) || null;
  const handle = text(header.channelHandle) || null;
  const avatarUrl = photo(header);
  let channels: StoredChannel[] = [];
  try {
    channels = parseChannels(await musicApi('account/accounts_list', identity), authUser);
  } catch {
  }
  if (!channels.length) {
    channels = [
      { id: channelId(authUser, null), name, handle: handle ?? email, avatarUrl, brand: false, authUser, pageId: null, selectedOnWeb: true },
    ];
  }
  return { account: { authUser, name, email, avatarUrl, channels }, why: null };
}

/** The login YouTube Music itself is using in this browser. */
async function webSessionIndex(): Promise<string | null> {
  try {
    const response = await signedFetch(`${MUSIC_ORIGIN}/`, { headers: { Accept: 'text/html' } }, { authUser: '0', pageId: null });
    const html = await response.text();
    return /"SESSION_INDEX":"?(\d+)/.exec(html)?.[1] ?? null;
  } catch {
    return null;
  }
}

async function readAccounts(): Promise<{ list: StoredAccount[]; webIndex: string | null }> {
  problem = null;
  const [results, webIndex] = await Promise.all([
    Promise.all(Array.from({ length: MAX_LOGINS }, (_, i) => readLogin(String(i)))),
    webSessionIndex(),
  ]);
  const list: StoredAccount[] = [];
  const seen = new Set<string>();
  for (const { account } of results) {
    if (!account) continue;
    const key = account.email ?? `${account.name}|${account.channels.map((c) => c.id.split(':')[1]).join(',')}`;
    if (seen.has(key)) continue;
    seen.add(key);
    list.push(account);
  }
  if (!list.length) {
    problem = results[Number(webIndex ?? 0)]?.why ?? results[0]?.why ?? 'no signed-in Google account found';
    console.warn(`LilyBloom Music: no YouTube account found: ${problem}`);
  }
  return { list, webIndex };
}

// ---- State --------------------------------------------------------------------

interface Accounts {
  list: StoredAccount[];
  /** The login YouTube Music's own page uses, the default choice. */
  webIndex: string | null;
}

let cache: (Accounts & { at: number }) | null = null;
let reading: Promise<Accounts> | null = null;

async function accounts(refresh: boolean): Promise<Accounts> {
  if (!refresh && cache && Date.now() - cache.at < ACCOUNTS_TTL_MS) return cache;
  reading ??= readAccounts()
    .then((read) => {
      cache = { ...read, at: Date.now() };
      return read;
    })
    .finally(() => (reading = null));
  return reading;
}

/** Forgets the account list, after a sign-in or sign-out in the browser. */
export function invalidateAccounts(): void {
  cache = null;
}

export function isSessionCookie(cookie: { name: string; domain: string }): boolean {
  return SESSION_COOKIES.has(cookie.name) && /(^|\.)youtube\.com$/.test(cookie.domain.replace(/^\./, ''));
}

function chooseChannel({ list, webIndex }: Accounts, selectedId: string | null): StoredChannel | null {
  const all = list.flatMap((a) => a.channels);
  const web = list.find((a) => a.authUser === webIndex) ?? list[0];
  return (
    all.find((c) => c.id === selectedId) ??
    web?.channels.find((c) => c.selectedOnWeb) ??
    web?.channels[0] ??
    null
  );
}

function publicChannel({ id, name, handle, avatarUrl, brand }: StoredChannel): YtChannel {
  return { id, name, handle, avatarUrl, brand };
}

export async function authState(refresh = false): Promise<YtAuthState> {
  const prefs = await loadPrefs();
  const browserSignedIn = (await signingSecret()) !== null;
  if (!browserSignedIn || !prefs.connected) {
    return { browserSignedIn, connected: prefs.connected, signedIn: false, accounts: [], active: null, problem: null };
  }
  const read = await accounts(refresh);
  const { list } = read;
  const active = chooseChannel(read, prefs.selectedChannelId);
  return {
    browserSignedIn,
    connected: true,
    signedIn: active !== null,
    problem: active ? null : problem,
    accounts: list.map((a) => ({ ...a, channels: a.channels.map(publicChannel) })),
    active: active && { ...publicChannel(active), authUser: active.authUser },
  };
}

/** The identity signed requests use right now, or null when they can't be made. */
export async function activeIdentity(): Promise<Identity | null> {
  const prefs = await loadPrefs();
  if (!prefs.connected || (await signingSecret()) === null) return null;
  const active = chooseChannel(await accounts(false), prefs.selectedChannelId);
  return active && { authUser: active.authUser, pageId: active.pageId };
}

export async function selectChannel(id: string): Promise<YtAuthState> {
  const { list } = await accounts(false);
  if (!list.some((a) => a.channels.some((c) => c.id === id))) throw new Error(`No channel ${id} in this browser`);
  await savePrefs({ selectedChannelId: id });
  return authState();
}

export async function setConnected(connected: boolean): Promise<YtAuthState> {
  await savePrefs({ connected });
  return authState(connected);
}
