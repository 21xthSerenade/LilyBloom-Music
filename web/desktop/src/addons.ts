import { app, net, protocol, type CustomScheme } from 'electron';
import {
  errorResponse,
  okResponse,
  type AddonFetchParams,
  type AddonFetchResult,
  type BridgeErrorCode,
  type BridgeRequest,
  type BridgeResponse,
} from '@lilybloom/shared/bridge';
import {
  AddonError,
  TOKEN_HEADER,
  authHeaders,
  authState,
  readStore,
  rejectionMessage,
  restoreSession,
  seal,
  unseal,
  writeStore,
} from './addonsSession';

/** Addons on the desktop app (AddonClient.kt and AddonAuth.kt on Android). */

const USER_AGENT = () => `LilyBloomMusic/v${app.getVersion()} (desktop; ${process.platform})`;

/** One addon GET. */
async function addonFetch(params: AddonFetchParams): Promise<AddonFetchResult> {
  let url: URL;
  try {
    url = new URL(params.url);
  } catch {
    throw new AddonError('That is not a usable address', 'forbidden');
  }
  if (url.protocol !== 'https:' && url.protocol !== 'http:') throw new AddonError('Addons are reached over HTTP(S)', 'forbidden');

  let auth = params.auth === true;
  let authRetries = 0;
  let rejected: string | null = null;
  for (;;) {
    const headers: Record<string, string> = { Accept: 'application/json', 'User-Agent': USER_AGENT(), ...(params.headers ?? {}) };
    let sentToken: string | null = null;
    if (auth) {
      Object.assign(headers, await authHeaders(url, rejected));
      sentToken = headers[TOKEN_HEADER] ?? null;
    }
    let response: Response;
    try {
      response = await net.fetch(url.toString(), {
        method: params.method ?? 'GET',
        headers,
        credentials: 'omit',
        signal: AbortSignal.timeout(45_000),
      });
    } catch (error) {
      const timedOut = error instanceof Error && (error.name === 'TimeoutError' || error.name === 'AbortError');
      throw new AddonError(timedOut ? 'The addon didn’t answer in time' : `Couldn’t reach the addon: ${String(error)}`, 'network');
    }
    const challenge = response.status === 401 ? response.headers.get('www-authenticate') : null;
    if (challenge && /^\s*LilyBloomMusic/i.test(challenge)) {
      const code = /error="([^"]*)"/.exec(challenge)?.[1] ?? null;
      await response.body?.cancel().catch(() => {});
      if (authRetries >= 2) throw new AddonError(rejectionMessage(code), 'unauthenticated');
      if (!auth) auth = true;
      else if (code === 'expired' || code === 'invalid_token') rejected = sentToken;
      else throw new AddonError(rejectionMessage(code), 'unauthenticated');
      authRetries++;
      continue;
    }
    const out: Record<string, string> = {};
    response.headers.forEach((value, key) => (out[key] = value));
    return { status: response.status, headers: out, body: await response.text(), bodyEncoding: 'text', url: response.url || url.toString(), authed: auth };
  }
}

// ---- The bridge's addon.* methods ------------------------------------------------------

export function isAddonRequest(request: BridgeRequest): boolean {
  return request.method.startsWith('addon.');
}

export async function handleAddonRequest(request: BridgeRequest): Promise<BridgeResponse> {
  try {
    switch (request.method) {
      case 'addon.fetch':
        return okResponse<'addon.fetch'>(request.id, await addonFetch((request as BridgeRequest<'addon.fetch'>).params));
      case 'addon.checkAuth':
        await authHeaders(new URL((request as BridgeRequest<'addon.checkAuth'>).params.url), null);
        return okResponse<'addon.checkAuth'>(request.id, authState());
      case 'addon.loadSources': {
        const text = unseal(readStore().sources);
        let sources: unknown[] | null = null;
        try {
          sources = text ? (JSON.parse(text) as unknown[]) : null;
        } catch {
          sources = null;
        }
        return okResponse<'addon.loadSources'>(request.id, { sources });
      }
      case 'addon.saveSources': {
        const { sources } = (request as BridgeRequest<'addon.saveSources'>).params;
        if (!Array.isArray(sources)) return errorResponse(request.id, 'internal', 'sources must be a list');
        writeStore({ sources: seal(JSON.stringify(sources)) });
        return okResponse<'addon.saveSources'>(request.id, {});
      }
      default:
        return errorResponse(request.id, 'unsupported', `${request.method} isn't available in this version of the app.`);
    }
  } catch (error) {
    const code: BridgeErrorCode = error instanceof AddonError ? error.code : 'internal';
    return errorResponse(request.id, code, error instanceof Error ? error.message : String(error));
  }
}

// ---- Addon audio: lilybloom-media:// ---------------------------------------------------

/**
 * `lilybloom-media://host/path?query` is `https://host/path?query`, fetched by
 * the main process and handed to the page with CORS headers. The page asks
 * for addon audio this way (addons/media.ts): media CDNs see no Origin, which
 * Tidal's refuses with a 403, and the answer can be read by Web Audio. The
 * URL keeps the original's shape, so a DASH manifest's relative segment URLs
 * resolve to the same scheme.
 */
export const MEDIA_SCHEME = 'lilybloom-media';

export const mediaScheme: CustomScheme = {
  scheme: MEDIA_SCHEME,
  privileges: { standard: true, secure: true, supportFetchAPI: true, corsEnabled: true, stream: true },
};

/** Request headers worth passing on to the media host; nothing that identifies the page. */
const FORWARDED = ['range', 'if-range', 'accept'];
const EXPOSED = 'Content-Length, Content-Range, Content-Type, Accept-Ranges';

export function serveAddonMedia(pageOrigin: string): void {
  restoreSession();
  protocol.handle(MEDIA_SCHEME, async (request) => {
    // Only the player's own page: a sign-in window shares this session.
    const origin = request.headers.get('origin');
    if (origin && origin !== pageOrigin) return new Response(null, { status: 403 });
    const cors = { 'Access-Control-Allow-Origin': origin ?? pageOrigin, 'Access-Control-Expose-Headers': EXPOSED, Vary: 'Origin' };
    if (request.method === 'OPTIONS') {
      return new Response(null, {
        status: 204,
        headers: { ...cors, 'Access-Control-Allow-Methods': 'GET, HEAD', 'Access-Control-Allow-Headers': 'Range' },
      });
    }
    if (request.method !== 'GET' && request.method !== 'HEAD') return new Response(null, { status: 405, headers: cors });
    const source = new URL(request.url);
    const target = `https://${source.host}${source.pathname}${source.search}`;
    const headers: Record<string, string> = { 'User-Agent': USER_AGENT() };
    for (const name of FORWARDED) {
      const value = request.headers.get(name);
      if (value) headers[name] = value;
    }
    try {
      const upstream = await net.fetch(target, { method: request.method, headers, credentials: 'omit', bypassCustomProtocolHandlers: true });
      const out = new Headers();
      // net.fetch hands back the body decoded, so a compressed answer's length no longer applies.
      const decoded = upstream.headers.has('content-encoding');
      upstream.headers.forEach((value, key) => {
        if (/^(set-cookie|access-control-|content-encoding$|transfer-encoding$)/i.test(key)) return;
        if (decoded && /^content-length$/i.test(key)) return;
        out.set(key, value);
      });
      for (const [key, value] of Object.entries(cors)) out.set(key, value);
      return new Response(request.method === 'HEAD' ? null : upstream.body, { status: upstream.status, statusText: upstream.statusText, headers: out });
    } catch (error) {
      console.warn(`LilyBloom Music: addon media fetch failed for ${source.host}`, error);
      return new Response(null, { status: 502, headers: cors });
    }
  });
}
