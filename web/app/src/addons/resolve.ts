import { queries, ranked, sharesArtist, withinSeconds, type MatchTarget } from '@/data/match/trackMatcher';
import { trackLog } from '@/playback/trackLog';
import { AddonNotFound } from './client';
import { formatOf, isBetter, isLossless, qualityTier, statesNothingLossy, summary, unplayable, type StreamFormat } from './format';
import type { AddonStream, AddonTrack } from './models';
import { activeAddons, addonById, addonName, clientFor, ensureAddonsLoaded, lengthSlackSec, recordPolicy, useAddons, type AddonConfig } from './store';

/** From a queued track to an addon's copy of it (SourceResolver.kt). */

/** An addon stream, ready for the player. */
export interface ResolvedAddonStream {
  url: string;
  transport: 'hls' | 'dash' | null;
  format: StreamFormat;
  /** The addon row's runtime, to catch a preview served under a full-length row. */
  durationSec: number | null;
  configId: string;
  sourceName: string;
  trackId: string;
  /** Not what was asked for (lossy when lossless was wanted): a floor. */
  belowRequest: boolean;
}

/** Search rows asked for per query (MATCH_CANDIDATES). */
const MATCH_CANDIDATES = 15;
const STREAM_ATTEMPTS = 3;
/** Runtimes this close are one recording (SAME_RECORDING_SEC). */
const SAME_RECORDING_SEC = 3;

const PREFIX = 'src:';
const SEPARATOR = '::';

/** An addon row's id as it travels through the queue. */
export const trackKey = (configId: string, trackId: string) => `${PREFIX}${configId}${SEPARATOR}${trackId}`;

export function parseTrackKey(key: string): { configId: string; trackId: string } | null {
  if (!key.startsWith(PREFIX)) return null;
  const at = key.indexOf(SEPARATOR, PREFIX.length);
  if (at < 0) return null;
  return { configId: key.slice(PREFIX.length, at), trackId: key.slice(at + SEPARATOR.length) };
}

export const isAddonKey = (key: string) => key.startsWith(PREFIX);

/** Rows recently handed over, by key: their runtime and their own `streamURL`. */
const rows = new Map<string, AddonTrack>();
function remember(configId: string, row: AddonTrack) {
  if (rows.size > 256) rows.clear();
  rows.set(trackKey(configId, row.id), row);
}

/** A URL the player may open: http(s), and not the doubled origin some backends hand out. */
function malformed(url: string): boolean {
  let parsed: URL;
  try {
    parsed = new URL(url);
  } catch {
    return true;
  }
  if (parsed.protocol !== 'https:' && parsed.protocol !== 'http:') return true;
  return url.indexOf(parsed.origin, parsed.origin.length) >= 0;
}

/** Everything between a URL the addon named and one the player may open. */
function openable(source: AddonConfig, trackId: string, answer: AddonStream, url: string): ResolvedAddonStream | null {
  const name = addonName(source);
  if (malformed(url)) {
    trackLog.w(`${name}: malformed URL for ${trackId}; skipping it`);
    return null;
  }
  if (answer.isEncrypted) {
    trackLog.w(`${name}: ${trackId} came back encrypted, which LilyBloom Music never asks for; passing`);
    return null;
  }
  const format = formatOf(answer, url);
  const refusal = unplayable(format);
  if (refusal) {
    trackLog.w(`${name}: answered with ${summary(format)}, but ${refusal}; passing`);
    return null;
  }
  return {
    url,
    transport: answer.transport,
    format,
    durationSec: rows.get(trackKey(source.id, trackId))?.durationSec ?? null,
    configId: source.id,
    sourceName: name,
    trackId,
    belowRequest: false,
  };
}

/** The stream for one of [source]'s own ids: `/stream`. */
async function streamOf(source: AddonConfig, trackId: string, stereoOnly = false): Promise<ResolvedAddonStream | null> {
  const name = addonName(source);
  const client = clientFor(source);
  const fromRow = () => {
    const row = rows.get(trackKey(source.id, trackId));
    if (!row?.streamURL) return null;
    trackLog.d(`${name}: using the search row's own URL for ${trackId}`);
    return openable(source, trackId, { ...emptyStream, url: row.streamURL, format: row.format, qualityText: row.format }, row.streamURL);
  };
  let answer: AddonStream;
  try {
    answer = await client.stream(trackId, stereoOnly);
  } catch (error) {
    if (!(error instanceof AddonNotFound)) trackLog.w(`${name}: stream failed for ${trackId}: ${describe(error)}`);
    return fromRow();
  }
  if (!answer.url) {
    trackLog.w(`${name}: no stream for ${trackId}${answer.error ? `: ${answer.error}` : ''}`);
    return fromRow();
  }
  return openable(source, trackId, answer, answer.url);
}

const emptyStream: AddonStream = {
  url: '',
  format: '',
  qualityText: '',
  statedCodec: null,
  statedContainer: null,
  mimeType: null,
  transport: null,
  isEncrypted: false,
  sampleRateHz: null,
  bits: null,
  kbps: null,
  isDolbyAtmos: false,
  error: null,
};

const candidate = (row: AddonTrack) => ({ title: row.title, artist: row.artist, durationSec: row.durationSec, album: row.album || null });

/** Rows in the order worth opening (SourceResolver.preferred). */
function preferred(matches: AddonTrack[], target: MatchTarget, sameLengthSec: number): AddonTrack[] {
  const sameLength = matches.filter((m) => withinSeconds(candidate(m), target, sameLengthSec));
  const eligible = sameLength.length ? sameLength : matches;
  const rank = (m: AddonTrack) => (m.isDolbyAtmos ? -1 : qualityTier(`${m.audioQuality} ${m.format}`) !== 'LOSSLESS' ? 0 : m.isHiRes ? 2 : 1);
  return [...eligible].sort((a, b) => rank(b) - rank(a));
}

/** One addon's copy of [target], held to the direct-stream bar. */
async function matchAndStream(source: AddonConfig, target: MatchTarget, signal?: AbortSignal): Promise<ResolvedAddonStream | null> {
  const client = clientFor(source);
  const name = addonName(source);
  void client.manifest().then((m) => recordPolicy(source.id, m), () => {});
  for (const query of queries(target)) {
    if (signal?.aborted) return null;
    let found: AddonTrack[];
    try {
      found = await client.search(query, target.title, target.artist ?? '');
    } catch (error) {
      trackLog.w(`${name}: search failed: ${describe(error)}`);
      return null;
    }
    const usable = found.filter((r) => r.id && r.title).slice(0, MATCH_CANDIDATES);
    usable.forEach((row) => remember(source.id, row));
    let matches = ranked(usable.map((row) => ({ ...candidate(row), row })), target).map((m) => m.row);
    if (target.artist) matches = matches.filter((m) => sharesArtist(target.artist!, m.artist));
    const strict = target.durationSec != null;
    const slack = lengthSlackSec();
    if (strict) {
      const outside = matches.filter((m) => !withinSeconds(candidate(m), target, slack));
      if (outside.length) {
        trackLog.d(`${name}: ${outside.length} match(es) for '${target.title}' outside ±${slack}s of ${target.durationSec}s`);
      }
      matches = matches.filter((m) => withinSeconds(candidate(m), target, slack));
    }
    if (!matches.length) continue;

    let floor: ResolvedAddonStream | null = null;
    for (const match of preferred(matches, target, strict ? Math.max(SAME_RECORDING_SEC, slack) : SAME_RECORDING_SEC).slice(0, STREAM_ATTEMPTS)) {
      if (signal?.aborted) return null;
      const stream = await streamOf(source, match.id);
      if (!stream) continue;
      const served = stream.format;
      if (isLossless(served) === true || statesNothingLossy(served)) {
        trackLog.d(`${name} matched '${match.title}' by '${match.artist}' (${match.durationSec ?? '?'}s) → ${summary(served)}`);
        return stream;
      }
      trackLog.d(`${name} offered ${summary(served)} for '${match.title}'; looking further`);
      if (!floor || isBetter(served, floor.format)) floor = { ...stream, belowRequest: true };
    }
    return floor;
  }
  return null;
}

/** The addon copy of [target], or null when no enabled addon has it. */
export async function addonStreamFor(
  target: MatchTarget,
  signal?: AbortSignal,
  { exclude = null }: { exclude?: string | null } = {},
): Promise<ResolvedAddonStream | null> {
  await ensureAddonsLoaded();
  if (!useAddons.getState().playFromAddons || !target.title.trim() || target.isVideo) return null;
  const sources = activeAddons().filter((source) => source.id !== exclude);
  if (!sources.length) return null;
  const runs = sources.map((source) => matchAndStream(source, target, signal).catch(() => null));
  const answers: (ResolvedAddonStream | null | undefined)[] = sources.map(() => undefined);
  return new Promise((resolve) => {
    const settle = () => {
      for (let i = 0; i < answers.length; i++) {
        const answer = answers[i];
        if (answer === undefined) return;
        if (answer && !answer.belowRequest) return resolve(answer);
      }
      let best: ResolvedAddonStream | null = null;
      for (const answer of answers) if (answer && (!best || isBetter(answer.format, best.format))) best = answer;
      resolve(best);
    };
    runs.forEach((run, i) =>
      void run.then((answer) => {
        answers[i] = answer;
        settle();
      }),
    );
  });
}

/** The stream for an addon row the listener picked (a `src:` key), or null. */
export async function streamForKey(key: string, opts: { fresh?: boolean } = {}): Promise<ResolvedAddonStream | null> {
  await ensureAddonsLoaded();
  const parsed = parseTrackKey(key);
  const source = parsed && addonById(parsed.configId);
  if (!parsed || !source) return null;
  if (opts.fresh) clientFor(source).clearCompletedTrackCalls();
  const row = rows.get(key);
  return streamOf(source, parsed.trackId, !row?.isDolbyAtmos);
}

/** Rows for the Addons search: every enabled addon at once. */
export async function searchAddons(query: string): Promise<{ key: string; row: AddonTrack; source: AddonConfig }[]> {
  await ensureAddonsLoaded();
  const sources = activeAddons();
  const answers = await Promise.all(
    sources.map((source) =>
      clientFor(source)
        .search(query)
        .then((found) => found.filter((r) => r.id && r.title).map((row) => ({ row, source })))
        .catch((error: unknown) => {
          trackLog.w(`${addonName(source)}: search failed: ${describe(error)}`);
          return [];
        }),
    ),
  );
  return answers.flat().map(({ row, source }) => {
    remember(source.id, row);
    return { key: trackKey(source.id, row.id), row, source };
  });
}

/** The next track's first search, asked while this one plays. */
export async function warmAddonSearch(target: MatchTarget): Promise<void> {
  await ensureAddonsLoaded();
  if (!useAddons.getState().playFromAddons) return;
  const query = queries(target)[0];
  if (!query) return;
  for (const source of activeAddons()) void clientFor(source).search(query, target.title, target.artist ?? '').catch(() => {});
}

/** Forgets completed lookups so an explicit retry asks the addons again. */
export function clearAddonLookups(): void {
  for (const source of activeAddons()) clientFor(source).clearCompletedTrackCalls();
}

function describe(error: unknown): string {
  return error instanceof Error ? error.message : String(error);
}
