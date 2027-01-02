import { app, net, safeStorage } from 'electron';
import crypto, { type KeyObject } from 'node:crypto';
import { mkdirSync, readFileSync, renameSync, writeFileSync } from 'node:fs';
import { dirname, join } from 'node:path';
import type { AddonAuthState, BridgeErrorCode } from '@lilybloom/shared/bridge';

/** The service that issues addon tokens (lilybloomAddonAuth). */
declare const __ADDON_AUTH_URL__: string;
const AUTH_URL = (process.env.LILYBLOOM_ADDON_AUTH_URL || __ADDON_AUTH_URL__).trim().replace(/\/+$/, '');

export const TOKEN_HEADER = 'X-LilyBloom-Token';
const PROOF_HEADER = 'X-LilyBloom-Proof';
const PROOF_CONTEXT = 'lilybloom-addon-proof/v1';
const DESKTOP_CONTEXT = 'lilybloom-desktop-attest/v1';

/** Refreshed this long before expiry, so a request never carries a token about to lapse. */
const REFRESH_BEFORE_MS = 5 * 60_000;
/** One proof covers a burst of requests to the same host; addons accept one for 120 s. */
const PROOF_REUSE_MS = 30_000;
/** After the service says no. */
const REFUSED_BACKOFF_MS = 15 * 60_000;
/** After a network failure or a busy service. */
const TRANSIENT_BACKOFF_MS = 30_000;

/** A refusal the page shows as a broken addon (`unauthenticated`) or an outage (`network`). */
export class AddonError extends Error {
  constructor(
    message: string,
    readonly code: BridgeErrorCode,
  ) {
    super(message);
  }
}

class AttestRefused extends Error {
  constructor(
    message: string,
    readonly backoffMs = REFUSED_BACKOFF_MS,
  ) {
    super(message);
  }
}

interface Session {
  token: string;
  expiresAtMs: number;
  key: KeyObject;
  tokenHash: string;
}

interface Refusal {
  message: string;
  untilMs: number;
  transient: boolean;
}

const b64url = (bytes: Buffer | Uint8Array) => Buffer.from(bytes).toString('base64url');
const sha256 = (text: string) => crypto.createHash('sha256').update(text).digest();

/** A string encrypted with the OS keychain when it has one (DPAPI, Keychain, libsecret). */
interface Sealed {
  sealed: boolean;
  data: string;
}

interface Stored {
  sources?: Sealed;
  session?: { token: string; expiresAt: number; key: Sealed };
  clockOffset?: number;
}

export function seal(text: string): Sealed {
  if (safeStorage.isEncryptionAvailable()) return { sealed: true, data: safeStorage.encryptString(text).toString('base64') };
  return { sealed: false, data: text };
}

export function unseal(value: Sealed | undefined): string | null {
  if (!value) return null;
  try {
    return value.sealed ? safeStorage.decryptString(Buffer.from(value.data, 'base64')) : value.data;
  } catch {
    return null;
  }
}

let stored: Stored | null = null;
const storeFile = () => join(app.getPath('userData'), 'lilybloom-addons.json');

export function readStore(): Stored {
  if (stored) return stored;
  try {
    stored = JSON.parse(readFileSync(storeFile(), 'utf8')) as Stored;
  } catch {
    stored = {};
  }
  return stored;
}

export function writeStore(change: Partial<Stored>): void {
  stored = { ...readStore(), ...change };
  for (const key of Object.keys(change) as (keyof Stored)[]) if (change[key] === undefined) delete stored[key];
  const file = storeFile();
  mkdirSync(dirname(file), { recursive: true });
  writeFileSync(`${file}.tmp`, JSON.stringify(stored), { mode: 0o600 });
  renameSync(`${file}.tmp`, file);
}

let session: Session | null = null;
let refusal: Refusal | null = null;
let clockOffsetMs = 0;
let attesting: Promise<Session> | null = null;
const proofs = new Map<string, { madeAt: number; header: string }>();

/** Restores the last token, so a restart doesn't cost a fresh check-in. */
export function restoreSession(): void {
  const saved = readStore();
  clockOffsetMs = saved.clockOffset ?? 0;
  const pem = unseal(saved.session?.key);
  if (!saved.session || !pem || saved.session.expiresAt <= Date.now()) return;
  try {
    session = {
      token: saved.session.token,
      expiresAtMs: saved.session.expiresAt,
      key: crypto.createPrivateKey(pem),
      tokenHash: b64url(sha256(saved.session.token)),
    };
  } catch {
    session = null;
  }
}

function usable(s: Session | null, rejectedToken: string | null): Session | null {
  return s && s.token !== rejectedToken && s.expiresAtMs - REFRESH_BEFORE_MS > Date.now() ? s : null;
}

function standingRefusal(): Refusal | null {
  return refusal && refusal.untilMs > Date.now() ? refusal : null;
}

function raise(r: Refusal): never {
  throw new AddonError(r.message, r.transient ? 'network' : 'unauthenticated');
}

async function currentSession(rejectedToken: string | null): Promise<Session> {
  const held = usable(session, rejectedToken);
  if (held) return held;
  attesting ??= (async () => {
    try {
      const again = usable(session, rejectedToken);
      if (again) return again;
      const standing = standingRefusal();
      if (standing) raise(standing);
      let fresh: Session;
      try {
        fresh = await attest();
      } catch (error) {
        if (error instanceof AttestRefused) {
          console.warn(`LilyBloom Music: addon auth: ${error.message}`);
          refusal = { message: error.message, untilMs: Date.now() + error.backoffMs, transient: false };
        } else {
          console.warn('LilyBloom Music: addon auth: the verification service didn’t answer', error);
          refusal = {
            message: 'Couldn’t reach LilyBloom Music’s addon verification service',
            untilMs: Date.now() + TRANSIENT_BACKOFF_MS,
            transient: true,
          };
        }
        raise(refusal);
      }
      refusal = null;
      session = fresh;
      proofs.clear();
      writeStore({
        session: { token: fresh.token, expiresAt: fresh.expiresAtMs, key: seal(fresh.key.export({ type: 'pkcs8', format: 'pem' }) as string) },
        clockOffset: clockOffsetMs,
      });
      return fresh;
    } finally {
      attesting = null;
    }
  })();
  return attesting;
}

/** One call to the auth service. */
async function service(path: string, init?: RequestInit): Promise<unknown> {
  if (!AUTH_URL) throw new AttestRefused('This build of LilyBloom Music has no addon verification service configured');
  const response = await net.fetch(`${AUTH_URL}${path}`, {
    ...init,
    headers: { Accept: 'application/json', ...(init?.body ? { 'Content-Type': 'application/json' } : {}) },
    credentials: 'omit',
    signal: AbortSignal.timeout(20_000),
  });
  const text = await response.text();
  if (response.ok) return JSON.parse(text) as unknown;
  if (response.status === 429 || response.status >= 500) throw new Error(`auth service HTTP ${response.status}`);
  let error: { error?: string; message?: string } = {};
  try {
    error = JSON.parse(text) as typeof error;
  } catch {
  }
  if (response.status === 404) {
    throw new AttestRefused('LilyBloom Music’s addon verification service doesn’t support the desktop app yet');
  }
  throw new AttestRefused(
    `LilyBloom Music couldn’t verify this computer: ${error.message || `HTTP ${response.status}`}`,
    error.error === 'outdated_app' ? TRANSIENT_BACKOFF_MS : REFUSED_BACKOFF_MS,
  );
}

/** The desktop check-in (POST /v1/attest-desktop): a fresh P-256 key. */
async function attest(): Promise<Session> {
  const started = Date.now();
  const challenge = (await service('/v1/challenge')) as { challenge: string; serverTime: number };
  clockOffsetMs = challenge.serverTime - (started + Date.now()) / 2;

  const { privateKey, publicKey } = crypto.generateKeyPairSync('ec', { namedCurve: 'P-256' });
  const { kty, crv, x, y } = publicKey.export({ format: 'jwk' });
  const signature = crypto.sign('sha256', Buffer.from(`${DESKTOP_CONTEXT}\n${challenge.challenge}`), {
    key: privateKey,
    dsaEncoding: 'ieee-p1363',
  });
  const answer = (await service('/v1/attest-desktop', {
    method: 'POST',
    body: JSON.stringify({
      challenge: challenge.challenge,
      publicKey: { kty, crv, x, y },
      signature: b64url(signature),
      platform: process.platform,
      version: app.getVersion(),
    }),
  })) as { token: string; expiresAt: number };
  console.info(`LilyBloom Music: addon auth: verified until ${new Date(answer.expiresAt).toISOString()}`);
  return { token: answer.token, expiresAtMs: answer.expiresAt, key: privateKey, tokenHash: b64url(sha256(answer.token)) };
}

/** Lowercase, no port, no brackets, no trailing dot: what the addon-side verifiers compare. */
function normalizeHost(host: string): string {
  return host.trim().toLowerCase().replace(/^\[|\]$/g, '').replace(/\.$/, '');
}

function proof(s: Session, host: string): string {
  const cacheKey = `${host}|${s.tokenHash}`;
  const now = Date.now();
  const cached = proofs.get(cacheKey);
  if (cached && now - cached.madeAt < PROOF_REUSE_MS) return cached.header;
  const timestamp = Math.round(now + clockOffsetMs);
  const message = `${PROOF_CONTEXT}\n${host}\n${timestamp}\n${s.tokenHash}`;
  const signature = crypto.sign('sha256', Buffer.from(message), { key: s.key, dsaEncoding: 'ieee-p1363' });
  const header = `v1.${timestamp}.${b64url(signature)}`;
  if (proofs.size > 64) proofs.clear();
  proofs.set(cacheKey, { madeAt: now, header });
  return header;
}

/** The two headers for one request to [url]'s host. */
export async function authHeaders(url: URL, rejectedToken: string | null): Promise<Record<string, string>> {
  const loopback = ['localhost', '127.0.0.1', '[::1]'].includes(url.hostname);
  if (url.protocol !== 'https:' && !loopback) {
    throw new AddonError('This addon asks for LilyBloom Music verification but isn’t using HTTPS', 'unauthenticated');
  }
  const s = await currentSession(rejectedToken);
  return { [TOKEN_HEADER]: s.token, [PROOF_HEADER]: proof(s, normalizeHost(url.hostname)) };
}

export function rejectionMessage(code: string | null): string {
  if (code === 'stale_proof') return 'This addon rejected the request because its clock, or this computer’s, is wrong';
  if (code === 'unavailable') return 'This addon couldn’t check LilyBloom Music’s verification right now';
  return `This addon didn’t accept LilyBloom Music’s verification${code ? ` (${code})` : ''}`;
}

export function authState(): AddonAuthState {
  const held = usable(session, null);
  return {
    verified: !!held,
    expiresAt: held?.expiresAtMs ?? null,
    problem: standingRefusal()?.message ?? null,
  };
}
