import {
  discordButtonLabel,
  type DiscordNowPlaying,
  type DiscordPresenceOptions,
  type DiscordState,
} from '@lilybloom/shared/bridge';
import {
  ACCOUNT_KEY,
  APP_NAME,
  APPLICATION_ID,
  DEFAULT_BUTTON_1,
  DEFAULT_BUTTON_2,
  ENABLED_KEY,
  Gateway,
  IDLE_CLOSE_MS,
  PROJECT_URL,
  externalAsset,
  userInfo,
  type Account,
  type Presence,
} from './discord/gateway';
export { APPLICATION_ID } from './discord/gateway';

declare const __DISCORD_PRESENCE__: boolean;

/** Discord rich presence (prompt §7.2), behind the DISCORD_PRESENCE build flag. */

/** LilyBloom Music's own Discord application (DiscordApplication.kt). */

const ACTIVITY_TYPES = { playing: 0, listening: 2, watching: 3, competing: 5 } as const;

export async function buildPresence(token: string, track: DiscordNowPlaying, options: DiscordPresenceOptions): Promise<Presence> {
  const now = Date.now();
  const rate = track.playbackRate > 0 ? track.playbackRate : 1;
  const watchUrl = `https://music.youtube.com/watch?v=${track.videoId}`;
  const buttons: [string, string][] = [];
  if (options.button1Visible) buttons.push([discordButtonLabel(options.button1Text, DEFAULT_BUTTON_1, track), watchUrl]);
  if (options.button2Visible) buttons.push([discordButtonLabel(options.button2Text, DEFAULT_BUTTON_2, track), PROJECT_URL]);
  const art = track.artworkUrl?.startsWith('http') ? track.artworkUrl : null;
  const largeImage = art ? ((await externalAsset(token, art)) ?? art) : null;
  return {
    activities: [
      {
        name: options.activityName.trim() || APP_NAME,
        details: rate !== 1 ? `${track.title} [${rate.toFixed(2)}x]` : track.title,
        details_url: watchUrl,
        state: track.artist,
        state_url: null,
        type: ACTIVITY_TYPES[options.activityType] ?? 2,
        status_display_type: options.useDetails ? 2 : 1,
        timestamps: {
          start: Math.round(now - track.positionMs / rate),
          end: Math.round(now + Math.max(0, track.durationMs - track.positionMs) / rate),
        },
        assets: { large_image: largeImage, small_image: null, large_text: null, small_text: null },
        ...(buttons.length && {
          buttons: buttons.map(([label]) => label),
          metadata: { button_urls: buttons.map(([, url]) => url) },
          application_id: APPLICATION_ID,
        }),
        url: null,
      },
    ],
    afk: true,
    since: now,
    status: options.status,
  };
}

let gateway: Gateway | null = null;
let gatewayStatus: DiscordState['gateway'] = 'off';
let gatewayProblem: string | null = null;
let idleTimer: ReturnType<typeof setTimeout> | undefined;
let listener: ((state: DiscordState) => void) | null = null;

export const AVAILABLE = typeof __DISCORD_PRESENCE__ !== 'undefined' && __DISCORD_PRESENCE__;

/** The background broadcasts every change to the open pages. */
export function onDiscordState(callback: (state: DiscordState) => void): void {
  listener = callback;
}

async function account(): Promise<Account | null> {
  return ((await browser.storage.local.get(ACCOUNT_KEY))[ACCOUNT_KEY] as Account | undefined) ?? null;
}

async function enabled(): Promise<boolean> {
  return ((await browser.storage.local.get(ENABLED_KEY))[ENABLED_KEY] as boolean | undefined) ?? false;
}

export async function discordState(): Promise<DiscordState> {
  const held = AVAILABLE ? await account() : null;
  return {
    available: AVAILABLE,
    connected: !!held,
    enabled: AVAILABLE && (await enabled()),
    user: held ? { name: held.user.name, username: held.user.username, avatarUrl: held.user.avatarUrl } : null,
    gateway: gatewayStatus,
    problem: gatewayProblem,
  };
}

async function announce(): Promise<void> {
  listener?.(await discordState());
}

function closeGateway(): void {
  clearTimeout(idleTimer);
  gateway?.close();
  gateway = null;
}

function ensureGateway(token: string): Gateway {
  gateway ??= new Gateway(token, (status, problem) => {
    gatewayStatus = status;
    gatewayProblem = problem ?? (status === 'error' ? gatewayProblem : null);
    void announce();
  });
  return gateway;
}

/** The page reports what's playing; null takes the card down but leaves the socket up for. */
export async function setPresence(track: DiscordNowPlaying | null, options: DiscordPresenceOptions): Promise<void> {
  if (!AVAILABLE) return;
  const held = await account();
  if (!held || !(await enabled())) return;
  clearTimeout(idleTimer);
  if (!track) {
    gateway?.clearActivity();
    idleTimer = setTimeout(closeGateway, IDLE_CLOSE_MS);
    return;
  }
  const presence = await buildPresence(held.token, track, options);
  await ensureGateway(held.token).sendActivity(presence);
}

/** Every LilyBloom Music page has gone: nobody is playing. */
export function allPagesClosed(): void {
  gateway?.clearActivity();
  idleTimer = setTimeout(closeGateway, 2_000);
}

export async function setEnabled(on: boolean): Promise<DiscordState> {
  await browser.storage.local.set({ [ENABLED_KEY]: on });
  if (!on) closeGateway();
  await announce();
  return discordState();
}

export async function disconnect(): Promise<DiscordState> {
  closeGateway();
  gatewayStatus = 'off';
  gatewayProblem = null;
  artwork.clear();
  await browser.storage.local.remove([ACCOUNT_KEY]);
  await announce();
  return discordState();
}

export const DISCORD_ORIGINS = ['https:

/** Opens the extension's connect page: the permission prompt only follows a click there. */
export async function openConnectPage(): Promise<void> {
  await browser.tabs.create({ url: browser.runtime.getURL('/discord.html') });
}

/** DiscordLoginScreen.TOKEN_SNIPPET: Discord takes `localStorage` away from its window. */
function readToken(): string {
  try {
    const frame = document.createElement('iframe');
    frame.style.display = 'none';
    document.body.appendChild(frame);
    const raw = frame.contentWindow?.localStorage.getItem('token') ?? null;
    frame.remove();
    return raw ? raw.slice(1, -1) : '';
  } catch {
    return '';
  }
}

/** Reads the token from a signed-in discord.com tab, opening one if there is none. */
export async function connectFromTab(onProgress: (message: string) => void): Promise<DiscordState> {
  let [tab] = await browser.tabs.query({ url: 'https:
  let opened = false;
  if (!tab?.id) {
    tab = await browser.tabs.create({ url: 'https:
    opened = true;
    onProgress('Sign in to Discord in the tab that opened. This page will notice.');
  } else {
    onProgress('Reading your Discord session…');
  }
  const deadline = Date.now() + 120_000;
  while (Date.now() < deadline) {
    try {
      const [result] = await browser.scripting.executeScript({ target: { tabId: tab.id! }, func: readToken, world: 'MAIN' });
      const token = typeof result?.result === 'string' ? result.result : '';
      if (token) {
        const user = await userInfo(token);
        await browser.storage.local.set({ [ACCOUNT_KEY]: { token, user } satisfies Account, [ENABLED_KEY]: true });
        gatewayProblem = null;
        if (opened) await browser.tabs.remove(tab.id!).catch(() => undefined);
        await announce();
        return discordState();
      }
    } catch {
    }
    await new Promise((r) => setTimeout(r, 1000));
  }
  throw new Error('No Discord session turned up. Sign in at discord.com and try again.');
}
