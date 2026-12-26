import { installDiscordFetchRule } from '../rules';

export const APPLICATION_ID = '1543679166967193620';

export interface Account {
  token: string;
  user: { id: string; name: string; username: string; avatarUrl: string | null };
}

export function browserName(): string {
  return import.meta.env.FIREFOX ? 'Firefox' : 'Chrome';
}

export function osName(): string {
  const ua = navigator.userAgent;
  return /Windows/.test(ua) ? 'Windows' : /Mac OS/.test(ua) ? 'Mac OS X' : /Android/.test(ua) ? 'Android' : 'Linux';
}

/** Built once per worker: a real client never rotates these per request. */
let superProperties: string | null = null;
function superPropertiesBase64(): string {
  superProperties ??= btoa(
    JSON.stringify({
      os: osName(),
      browser: browserName(),
      device: '',
      system_locale: navigator.language,
      browser_user_agent: navigator.userAgent,
      browser_version: navigator.userAgent.match(/(?:Chrome|Firefox)\/([\d.]+)/)?.[1] ?? '',
      os_version: '',
      referrer: '',
      referring_domain: '',
      release_channel: 'stable',
      client_build_number: 352675,
      client_event_source: null,
    }),
  );
  return superProperties;
}

async function api<T>(token: string, path: string, init: RequestInit = {}): Promise<T> {
  await installDiscordFetchRule();
  const response = await fetch(`${API}${path}`, {
    ...init,
    headers: {
      Authorization: token,
      'X-Super-Properties': superPropertiesBase64(),
      ...(init.body && { 'Content-Type': 'application/json' }),
      ...init.headers,
    },
  });
  if (response.status === 401) throw Object.assign(new Error('Discord refused the token'), { code: 'unauthenticated' });
  if (!response.ok) throw new Error(`Discord ${path} failed (${response.status})`);
  return (await response.json()) as T;
}

/** KizzyRPC.getUserInfo. */
export async function userInfo(token: string): Promise<Account['user']> {
  const me = await api<{ id: string; username: string; global_name?: string | null; avatar?: string | null }>(token, '/users/@me');
  return {
    id: me.id,
    username: me.username,
    name: me.global_name || me.username,
    avatarUrl: me.avatar ? `https://cdn.discordapp.com/avatars/${me.id}/${me.avatar}.png` : null,
  };
}

/** ExternalAssets.kt: Discord's CDN mirror of an http image, as an `mp:` asset. */
const artwork = new Map<string, string | null>();
export async function externalAsset(token: string, imageUrl: string): Promise<string | null> {
  if (artwork.has(imageUrl)) return artwork.get(imageUrl)!;
  try {
    const list = await api<{ external_asset_path?: string }[]>(token, `/applications/${APPLICATION_ID}/external-assets`, {
      method: 'POST',
      body: JSON.stringify({ urls: [imageUrl] }),
    });
    const path = list[0]?.external_asset_path;
    const asset = path ? `mp:${path}` : null;
    artwork.set(imageUrl, asset);
    if (artwork.size > 50) artwork.delete(artwork.keys().next().value!);
    return asset;
  } catch {
    return null;
  }
}
