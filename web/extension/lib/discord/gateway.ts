import type { DiscordState } from '@lilybloom/shared/bridge';
import { installDiscordFetchRule } from '../rules';
export const APPLICATION_ID = '1543679166967193620';
const GATEWAY = 'wss:
const API = 'https:
export const PROJECT_URL = 'https:
export const DEFAULT_BUTTON_1 = 'Listen on YouTube Music';
export const DEFAULT_BUTTON_2 = 'Visit LilyBloom Music';
export const APP_NAME = 'LilyBloom Music';

const INITIAL_RECONNECT_MS = 1_000;
const MAX_RECONNECT_MS = 60_000;
const STALE_GRACE_MS = 15_000;
const SESSION_WAIT_MS = 20_000;
const KEEPALIVE_MS = 20_000;
/** A cleared card with nothing new for this long: the socket goes too. */
export const IDLE_CLOSE_MS = 5 * 60_000;

export const ACCOUNT_KEY = 'discord.account';
export const ENABLED_KEY = 'discord.enabled';
export interface Account {
  token: string;
  user: { id: string; name: string; username: string; avatarUrl: string | null };
}

function browserName(): string {
  return import.meta.env.FIREFOX ? 'Firefox' : 'Chrome';
}

function osName(): string {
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

export type Presence = { activities: unknown[]; afk: boolean; since: number; status: string };

interface Payload {
  op: number;
  d?: unknown;
  s?: number | null;
  t?: string | null;
}

const OP = { DISPATCH: 0, HEARTBEAT: 1, IDENTIFY: 2, PRESENCE_UPDATE: 3, RESUME: 6, RECONNECT: 7, INVALID_SESSION: 9, HELLO: 10, HEARTBEAT_ACK: 11 };

export class Gateway {
  private socket: WebSocket | null = null;
  private sequence = 0;
  private sessionId: string | null = null;
  private resumeUrl: string | null = null;
  private heartbeatInterval = 0;
  private heartbeatTimer: ReturnType<typeof setTimeout> | undefined;
  private keepAlive: ReturnType<typeof setInterval> | undefined;
  private awaitingAck = false;
  private lastAckAt = 0;
  private immediateRetry = false;
  private backoff = INITIAL_RECONNECT_MS;
  private retryTimer: ReturnType<typeof setTimeout> | undefined;
  private looping = false;
  private closed = false;
  private ready = false;
  private readyWaiters: (() => void)[] = [];
  /** Replayed onto every new session: Discord discards a presence with the session that set. */
  private lastPresence: Presence | null = null;
  /** What this session already has, so the replay and a push don't both send it. */
  private delivered: string | null = null;

  constructor(
    private readonly token: string,
    private readonly onStatus: (status: DiscordState['gateway'], problem?: string) => void,
    /** Discord's own gateway; a test points this at a local one. */
    private readonly url = GATEWAY,
  ) {}

  connect(): void {
    if (this.closed || this.looping) return;
    this.looping = true;
    this.open();
  }

  /** Cuts a climbing backoff short: there is something to publish now. */
  retryNow(): void {
    if (this.closed || this.socket || !this.looping) return;
    clearTimeout(this.retryTimer);
    this.open();
  }

  private open(): void {
    if (this.closed) return;
    this.onStatus('connecting');
    const socket = new WebSocket(this.resumeUrl ?? this.url);
    this.socket = socket;
    let opened = false;
    socket.onopen = () => {
      opened = true;
      this.backoff = INITIAL_RECONNECT_MS;
      this.keepAlive ??= setInterval(() => void browser.runtime.getPlatformInfo(), KEEPALIVE_MS);
    };
    socket.onmessage = (event) => {
      try {
        this.onMessage(JSON.parse(String(event.data)) as Payload);
      } catch (error) {
        console.warn('LilyBloom Music: Discord gateway payload', error);
      }
    };
    socket.onclose = (event) => {
      if (this.socket !== socket) return;
      this.teardown();
      if (this.closed) return;
      if (event.code === 4004) {
        this.looping = false;
        this.onStatus('error', 'Discord refused the token. Connect the account again.');
        return;
      }
      if (!opened) this.forgetSession();
      if (this.immediateRetry) {
        this.immediateRetry = false;
        this.open();
        return;
      }
      this.onStatus('connecting');
      this.retryTimer = setTimeout(() => this.open(), this.backoff);
      this.backoff = Math.min(this.backoff * 2, MAX_RECONNECT_MS);
    };
  }

  private teardown(): void {
    this.ready = false;
    this.awaitingAck = false;
    this.delivered = null;
    clearTimeout(this.heartbeatTimer);
    clearInterval(this.keepAlive);
    this.keepAlive = undefined;
    const socket = this.socket;
    this.socket = null;
    if (socket && socket.readyState <= WebSocket.OPEN) socket.close();
  }

  private forgetSession(): void {
    this.resumeUrl = null;
    this.sessionId = null;
    this.sequence = 0;
  }

  private drop(why: string): void {
    console.info(`LilyBloom Music: Discord gateway dropped (${why})`);
    this.ready = false;
    this.socket?.close();
  }

  private send(op: number, d: unknown): boolean {
    if (this.socket?.readyState !== WebSocket.OPEN) return false;
    this.socket.send(JSON.stringify({ op, d }));
    return true;
  }

  private onMessage(payload: Payload): void {
    if (typeof payload.s === 'number') this.sequence = payload.s;
    switch (payload.op) {
      case OP.DISPATCH:
        if (payload.t === 'READY') {
          const ready = payload.d as { session_id: string; resume_gateway_url: string };
          this.sessionId = ready.session_id;
          this.resumeUrl = `${ready.resume_gateway_url}/?v=9&encoding=json`;
          this.sessionReady();
        } else if (payload.t === 'RESUMED') {
          this.sessionReady();
        }
        break;
      case OP.HEARTBEAT:
        this.heartbeat();
        break;
      case OP.HEARTBEAT_ACK:
        this.awaitingAck = false;
        this.lastAckAt = Date.now();
        break;
      case OP.RECONNECT:
        this.immediateRetry = true;
        this.drop('gateway asked us to reconnect');
        break;
      case OP.INVALID_SESSION:
        this.forgetSession();
        setTimeout(() => this.identify(), 150);
        break;
      case OP.HELLO: {
        this.heartbeatInterval = (payload.d as { heartbeat_interval: number }).heartbeat_interval;
        if (this.sequence > 0 && this.sessionId) {
          this.send(OP.RESUME, { token: this.token, session_id: this.sessionId, seq: this.sequence });
        } else {
          this.identify();
        }
        this.startHeartbeats();
        break;
      }
    }
  }

  private identify(): void {
    this.send(OP.IDENTIFY, {
      token: this.token,
      capabilities: 16381,
      properties: { os: osName(), browser: browserName(), device: '' },
      presence: { status: 'online', since: 0, activities: [], afk: false },
      compress: false,
      client_state: {
        guild_versions: {},
        highest_last_message_id: '0',
        read_state_version: 0,
        user_guild_settings_version: -1,
        user_settings_version: -1,
        private_channels_version: '0',
        api_code_version: 0,
      },
    });
  }

  private heartbeat(): void {
    this.send(OP.HEARTBEAT, this.sequence || null);
  }

  /** The watchdog: a heartbeat unanswered for a whole interval means the socket is gone. */
  private startHeartbeats(): void {
    clearTimeout(this.heartbeatTimer);
    this.awaitingAck = false;
    this.lastAckAt = Date.now();
    const beat = () => {
      if (this.awaitingAck) return this.drop('heartbeat went unacknowledged');
      this.awaitingAck = true;
      this.heartbeat();
      this.heartbeatTimer = setTimeout(beat, this.heartbeatInterval);
    };
    this.heartbeatTimer = setTimeout(beat, this.heartbeatInterval * Math.random());
  }

  private stale(): boolean {
    return this.heartbeatInterval > 0 && this.lastAckAt > 0 && Date.now() - this.lastAckAt > this.heartbeatInterval + STALE_GRACE_MS;
  }

  private sessionReady(): void {
    this.lastAckAt = Date.now();
    this.ready = true;
    this.onStatus('ready');
    this.readyWaiters.splice(0).forEach((resolve) => resolve());
    if (this.lastPresence) this.deliver(this.lastPresence);
  }

  private deliver(presence: Presence): void {
    const json = JSON.stringify(presence);
    if (this.delivered === json) return;
    if (this.send(OP.PRESENCE_UPDATE, presence)) this.delivered = json;
  }

  /** Publishes, waiting a while for a session; a push that times out is replayed when one. */
  async sendActivity(presence: Presence): Promise<void> {
    this.lastPresence = presence;
    if (this.closed) return;
    if (this.ready && this.stale()) this.drop('stale before a presence push');
    this.connect();
    this.retryNow();
    if (!this.ready) {
      await new Promise<void>((resolve) => {
        const timer = setTimeout(resolve, SESSION_WAIT_MS);
        this.readyWaiters.push(() => (clearTimeout(timer), resolve()));
      });
    }
    if (this.ready) this.deliver(presence);
  }

  /** An activity-less presence clears the card; it becomes what a reconnect replays. */
  clearActivity(): void {
    const presence: Presence = { activities: [], afk: true, since: 0, status: 'online' };
    this.lastPresence = presence;
    if (this.ready && !this.stale()) this.deliver(presence);
  }

  close(): void {
    this.closed = true;
    this.looping = false;
    clearTimeout(this.retryTimer);
    this.lastPresence = null;
    this.forgetSession();
    this.teardown();
    this.onStatus('off');
  }
}
