import { installSpotifyFetchRule } from '../rules';

export const WEB_PLAYER = 'https:
const CDN = 'https:
const CLIENT_TOKEN = 'https:

export type Operation = 'libraryV3' | 'fetchPlaylist' | 'fetchLibraryTracks' | 'canvas' | 'searchTracks' | 'profileAttributes';

/** The last hashes known to work (SpotifyLibrary.kt, SpotifyCanvasQuery.kt. */
const KNOWN_HASHES: Record<Operation, string> = {
  libraryV3: '390c78e5b951029bad359785e69b07b536a509c581cbcd0aded5e5067f187455',
  fetchPlaylist: '21ea11a6ac75a5f3e01fd365d29c18e0a4a8b7dc09f89bbb5d73910190c6acaf',
  fetchLibraryTracks: '087278b20b743578a6262c2b0b4bcd20d879c503cc359a2285baf083ef944240',
  canvas: '575138ab27cd5c1b3e54da54d0a7cc8d85485402de26340c2145f0f6bb5e7a9f',
  searchTracks: 'b02683192a98dde7966b5e6655a79eeb62713eab703eda9902c932818dd52751',
  profileAttributes: '08ffb4730af3746e04a8301396f20875dbbce10c75243803091a9274eacc8ac0',
};
const OPERATIONS = Object.keys(KNOWN_HASHES) as Operation[];

/** DesktopSpotifyToken.TOTP_SECRETS: the fallback when the bundle can't be read. */
const KNOWN_SECRET = { version: 12, codes: [107, 81, 49, 57, 67, 93, 87, 81, 69, 67, 40, 93, 48, 50, 46, 91, 94, 113, 41, 47] };

const FOUND_TTL_MS = 12 * 60 * 60_000;
const MISSED_TTL_MS = 30 * 60_000;

export class SpotifyAuthError extends Error {
  readonly code = 'unauthenticated';
}

interface WebPlayer {
  clientVersion: string;
  /** Character codes of the newest secret, before the XOR the bundle applies. */
  secret: { version: number; codes: number[] };
  hashes: Record<Operation, string>;
  /** Whether everything came from the live bundle; a partial read is retried sooner. */
  complete: boolean;
  at: number;
}

const WEB_PLAYER_KEY = 'spotify.webPlayer';
let webPlayerCache: WebPlayer | null = null;

/** A JavaScript string literal's body, unescaped. */
export function unescapeJs(body: string): string {
  return body.replace(/\\(u\{[0-9a-fA-F]+\}|u[0-9a-fA-F]{4}|x[0-9a-fA-F]{2}|[\s\S])/g, (_, esc: string) => {
    if (esc[0] === 'u') return String.fromCodePoint(parseInt(esc.replace(/[u{}]/g, ''), 16));
    if (esc[0] === 'x') return String.fromCharCode(parseInt(esc.slice(1), 16));
    return ({ n: '\n', r: '\r', t: '\t', b: '\b', f: '\f', v: '\v', 0: '\0' } as Record<string, string>)[esc] ?? esc;
  });
}

/** `{secret:'…',version:61}` as the bundle declares them, newest first. */
export function secretsIn(script: string): { version: number; codes: number[] }[] {
  return [...script.matchAll(/\{secret:(['"])((?:\\.|(?!\1).)*)\1,version:(\d+)\}/g)]
    .map((m) => ({ version: Number(m[3]), codes: [...unescapeJs(m[2]!)].map((c) => c.charCodeAt(0)) }))
    .sort((a, b) => b.version - a.version);
}

/** `"canvas","query","<64 hex>"`: SpotifyCanvasQuery.findQueryHash. */
export function queryHashIn(script: string, operation: string): string | null {
  return script.match(new RegExp(`["']${operation}["']\\s*,\\s*["']query["']\\s*,\\s*["']([0-9a-f]{64})["']`))?.[1] ?? null;
}

async function text(url: string): Promise<string | null> {
  try {
    const response = await fetch(url, { credentials: 'omit' });
    return response.ok ? await response.text() : null;
  } catch {
    return null;
  }
}

async function readWebPlayer(): Promise<WebPlayer> {
  const html = (await text(`${WEB_PLAYER}/`)) ?? '';
  let clientVersion = '';
  const config = html.match(/<script id="appServerConfig" type="text\/plain">([^<]+)<\/script>/)?.[1];
  if (config) {
    try {
      clientVersion = (JSON.parse(atob(config)) as { clientVersion?: string }).clientVersion ?? '';
    } catch {
      /* stays empty */
    }
  }
  const bundleUrl = html.match(/https:\/\/open\.spotifycdn\.com\/cdn\/build\/web-player\/web-player\.[0-9a-f]+\.js/)?.[0];
  const bundle = bundleUrl ? ((await text(bundleUrl)) ?? '') : '';
  // searchTracks is declared in the search route's chunk, which the player
  // loads on demand; its file name comes from the bundle's chunk table.
  let searchChunk = '';
  const searchId = bundle.match(/(\d+):"xpui-routes-search"/)?.[1];
  if (searchId) {
    for (const [, part] of bundle.matchAll(new RegExp(`\\b${searchId}:"([0-9a-f]{8})"`, 'g'))) {
      searchChunk = (await text(`${CDN}xpui-routes-search.${part}.js`)) ?? '';
      if (searchChunk) break;
    }
  }
  const secret = secretsIn(bundle)[0];
  const found = Object.fromEntries(OPERATIONS.map((op) => [op, queryHashIn(bundle, op) ?? queryHashIn(searchChunk, op)]));
  const complete = !!secret && !!clientVersion && OPERATIONS.every((op) => found[op]);
  if (!complete) console.warn('LilyBloom Music: Spotify web player read partially', { clientVersion: !!clientVersion, secret: secret?.version, found });
  return {
    clientVersion: clientVersion || '1.2.77.0',
    secret: secret ?? KNOWN_SECRET,
    hashes: Object.fromEntries(OPERATIONS.map((op) => [op, found[op] ?? KNOWN_HASHES[op]])) as Record<Operation, string>,
    complete,
    at: Date.now(),
  };
}

/** Kept in storage, not just memory: the bundle is 4 MB, and the worker restarts often. */
export async function webPlayer(force = false): Promise<WebPlayer> {
  if (!force) {
    webPlayerCache ??= ((await browser.storage.local.get(WEB_PLAYER_KEY))[WEB_PLAYER_KEY] as WebPlayer | undefined) ?? null;
    const cached = webPlayerCache;
    if (cached && Date.now() - cached.at < (cached.complete ? FOUND_TTL_MS : MISSED_TTL_MS)) return cached;
  }
  webPlayerCache = await readWebPlayer();
  await browser.storage.local.set({ [WEB_PLAYER_KEY]: webPlayerCache });
  return webPlayerCache;
}

// ---- TOTP (DesktopSpotifyToken.totp) -----------------------------------------------

/** Six digits over SHA-1, thirty-second steps, from the secret's codes XORed with their index. */
export async function totp(codes: number[], epochMs: number): Promise<string> {
  const key = new TextEncoder().encode(codes.map((code, i) => code ^ ((i % 33) + 9)).join(''));
  const counter = new ArrayBuffer(8);
  new DataView(counter).setBigUint64(0, BigInt(Math.floor(epochMs / 1000 / 30)));
  const hmac = await crypto.subtle.importKey('raw', key, { name: 'HMAC', hash: 'SHA-1' }, false, ['sign']);
  const hash = new Uint8Array(await crypto.subtle.sign('HMAC', hmac, counter));
  const offset = hash[hash.length - 1]! & 0x0f;
  const binary =
    ((hash[offset]! & 0x7f) << 24) | (hash[offset + 1]! << 16) | (hash[offset + 2]! << 8) | hash[offset + 3]!;
  return String(binary % 1_000_000).padStart(6, '0');
}

// ---- Tokens ------------------------------------------------------------------------

interface AccessToken {
  token: string;
  expiresAt: number;
  clientId: string | null;
  /** The `sp_dc` it was minted from: another one means another sign-in. */
  cookie: string;
}

let spotifyRules: Promise<void> | null = null;
let access: AccessToken | null = null;
let client: { token: string; expiresAt: number } | null = null;
/** After a failed mint, how long before asking again (DesktopSpotifyToken.RETRY_MS, shortened: the user is waiting). */
let retryAfter = 0;
const RETRY_MS = 60_000;

export function invalidateTokens() {
  access = null;
  client = null;
}

/**
 * The web player's bearer for the signed-in user, or a `SpotifyAuthError`.
 * Anonymous tokens are refused: they can't read a library or a canvas.
 * Concurrent callers share one mint.
 */
let minting: Promise<AccessToken> | null = null;
export async function accessToken(): Promise<AccessToken> {
  // Checked on every use rather than left to cookies.onChanged, which didn't
  // fire in testing: a token from another sign-in must never be used.
  const cookie = await browser.cookies.get({ url: `${WEB_PLAYER}/`, name: 'sp_dc' }).catch(() => null);
  if (access && access.cookie !== cookie?.value) invalidateSession();
  if (access && Date.now() < access.expiresAt - 30_000) return access;
  minting ??= mint().finally(() => (minting = null));
  return minting;
}

/**
 * `credentials: 'include'` from the worker did not carry `sp_dc` in testing
 * (Chromium sent the request without it under every SameSite setting), so the
 * cookie goes as an explicit header, as DesktopSpotifyToken sends it: read
 * through the cookies API and set by a session rule that matches only this
 * extension's own token request, for as long as that request takes.
 */
async function withSessionCookie<T>(value: string, run: () => Promise<T>): Promise<T> {
  await browser.declarativeNetRequest.updateSessionRules({
    removeRuleIds: [TOKEN_COOKIE_RULE_ID],
    addRules: [
      {
        id: TOKEN_COOKIE_RULE_ID,
        priority: 2,
        condition: { urlFilter: '||open.spotify.com/api/token', tabIds: [-1], resourceTypes: ['xmlhttprequest'] },
        action: { type: 'modifyHeaders', requestHeaders: [{ header: 'Cookie', operation: 'set', value: `sp_dc=${value}` }] },
      },
    ],
  });
  try {
    return await run();
  } finally {
    await browser.declarativeNetRequest.updateSessionRules({ removeRuleIds: [TOKEN_COOKIE_RULE_ID] }).catch(() => undefined);
  }
}
const TOKEN_COOKIE_RULE_ID = 303;

async function mint(): Promise<AccessToken> {
  if (!(await prefs()).connected) throw new SpotifyAuthError('Spotify is disconnected');
  const cookie = await browser.cookies.get({ url: `${WEB_PLAYER}/`, name: 'sp_dc' }).catch(() => null);
  if (!cookie?.value) throw new SpotifyAuthError('Not signed in to Spotify in this browser');
  if (Date.now() < retryAfter) throw new SpotifyAuthError('Spotify would not mint a token; trying again shortly');
  spotifyRules ??= installSpotifyFetchRule();
  await spotifyRules;
  for (const force of [false, true]) {
    const player = await webPlayer(force);
    const code = await totp(player.secret.codes, Date.now());
    const query = new URLSearchParams({
      reason: 'init',
      productType: 'web-player',
      totp: code,
      totpServer: code,
      totpVer: String(player.secret.version),
    });
    const { status, body } = await withSessionCookie(cookie.value, async () => {
      const response = await fetch(`${WEB_PLAYER}/api/token?${query}`, { credentials: 'omit' });
      return {
        status: response.status,
        body: (await response.json().catch(() => ({}))) as {
          accessToken?: string;
          accessTokenExpirationTimestampMs?: number;
          clientId?: string;
          isAnonymous?: boolean;
          totpVerExpired?: string;
        },
      };
    });
    // The web player reads this flag to learn its secret has been retired.
    if (body.totpVerExpired && !force) continue;
    if (status === 401) throw new SpotifyAuthError('Your Spotify session has expired. Sign in again at open.spotify.com.');
    if (body.isAnonymous) throw new SpotifyAuthError('Not signed in to Spotify in this browser');
    if (body.accessToken) {
      access = {
        token: body.accessToken,
        expiresAt: body.accessTokenExpirationTimestampMs ?? Date.now() + 3_600_000,
        clientId: body.clientId ?? null,
        cookie: cookie.value,
      };
      return access;
    }
    if (force) break;
  }
  retryAfter = Date.now() + RETRY_MS;
  throw new SpotifyAuthError('Spotify would not mint a token');
}

let deviceId: string | null = null;
async function getDeviceId(): Promise<string> {
  if (deviceId) return deviceId;
  const stored = (await browser.storage.local.get('spotify.deviceId'))['spotify.deviceId'] as string | undefined;
  deviceId = stored ?? crypto.randomUUID().replaceAll('-', '');
  if (!stored) await browser.storage.local.set({ 'spotify.deviceId': deviceId });
  return deviceId;
}

function platformOs(): string {
  const ua = navigator.userAgent;
  return /Windows/.test(ua) ? 'windows' : /Mac OS/.test(ua) ? 'macos' : 'linux';
}

/** SpotifyToken.clientToken: best-effort, a request without it is still sent. */
export async function clientToken(): Promise<string | null> {
  if (client && Date.now() < client.expiresAt - 30_000) return client.token;
  const bearer = await accessToken();
  if (!bearer.clientId) return null;
  const player = await webPlayer();
  try {
    const response = await fetch(CLIENT_TOKEN, {
      method: 'POST',
      // The bare type, deliberately: clienttoken 400s on a charset suffix.
      headers: { Accept: 'application/json', 'Content-Type': 'application/json' },
      body: JSON.stringify({
        client_data: {
          client_version: player.clientVersion,
          client_id: bearer.clientId,
          js_sdk_data: {
            device_brand: 'unknown',
            device_model: 'unknown',
            os: platformOs(),
            os_version: 'unknown',
            device_id: await getDeviceId(),
            device_type: 'computer',
          },
        },
      }),
    });
    const body = (await response.json()) as {
      response_type?: string;
      granted_token?: { token?: string; expires_after_seconds?: number };
    };
    if (body.response_type !== 'RESPONSE_GRANTED_TOKEN_RESPONSE' || !body.granted_token?.token) return null;
    client = { token: body.granted_token.token, expiresAt: Date.now() + (body.granted_token.expires_after_seconds ?? 3600) * 1000 };
    return client.token;
  } catch {
    return null;
  }
}

interface Prefs {
  connected: boolean;
}
export const PREFS_KEY = 'spotify.prefs';

export async function prefs(): Promise<Prefs> {
  const stored = (await browser.storage.local.get(PREFS_KEY))[PREFS_KEY] as Partial<Prefs> | undefined;
  return { connected: stored?.connected ?? true };
}

let profileCache: { name: string; avatarUrl: string | null } | null = null;

export function getProfileCache(): { name: string; avatarUrl: string | null } | null {
  return profileCache;
}

export function setProfileCache(profile: { name: string; avatarUrl: string | null }): void {
  profileCache = profile;
}

export function invalidateSession(): void {
  invalidateTokens();
  retryAfter = 0;
  profileCache = null;
}
