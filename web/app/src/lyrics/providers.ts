import { line, lineAlignments, withInstrumentalGaps, wordsFromRuns, type LyricLine } from './model';
import { parseEnhancedLrc, parseLrc, parseProvider, plainLines, type Parsed } from './parse';
import { lyricsGet, urlWith } from './http';
import { fromLines, fromTtml, json, seconds, type LyricsQuery, type Obj, type SharedGet } from './providersShared';

/** Every provider, ported from shared/…/data/lyrics/<Name>.kt. */
export type { LyricsQuery, SharedGet } from './providersShared';
export {
  genius,
  isKugouInstrumentalNotice,
  kugou,
  lrclib,
  parseGeniusHtml,
  stripKugouCredits,
  youtubeCaptions,
  youtubeMusicLyrics,
} from './providersExternal';

const LRC_RED = 'https:
const ISRC = /^[A-Z]{2}[A-Z0-9]{3}\d{7}$/;

export function lrcRedDocument(isrc: string | null | undefined): string | null {
  const code = isrc?.trim().toUpperCase();
  return code && ISRC.test(code) ? `${LRC_RED}s/${code}.ttml` : null;
}

interface LrcRedHit {
  isrc?: string;
  title?: string;
  artist?: string;
  duration?: number;
}

const VERSION_WORDS = new Set([
  'live', 'remix', 'remixed', 'mix', 'acoustic', 'unplugged', 'instrumental', 'karaoke', 'cappella', 'acapella',
  'demo', 'edit', 'version', 'cover', 'sped', 'slowed', 'reverb', 'nightcore', 'lofi', 'orchestral', 'extended',
]);
const BRACKETED = /[([][^)\]]*[)\]]/g;
const ARTIST_SEPARATORS = /\s*(?:,|&|;|\/|\s+and\s+|\s+x\s+|\s+with\s+|\s+feat\.?\s+|\s+ft\.?\s+)\s*/i;

/** Lower case, accents off ("ROSÉ" is "rose"), letters and digits only. */
const normalized = (value: string) =>
  value
    .normalize('NFD')
    .replace(/\p{Mn}+/gu, '')
    .toLowerCase()
    .replace(/[^\p{L}\p{N}]/gu, ' ')
    .replace(/\s+/g, ' ')
    .trim();
const coreOf = (title: string) => normalized(title.replace(BRACKETED, ' ').split(' - ')[0]!) || normalized(title);
const versionOf = (title: string) =>
  new Set(
    normalized(`${(title.match(BRACKETED) ?? []).join(' ')} ${title.includes(' - ') ? title.slice(title.indexOf(' - ') + 3) : ''}`)
      .split(' ')
      .filter((w) => VERSION_WORDS.has(w)),
  );
const artistsOf = (artist: string) => new Set(artist.split(ARTIST_SEPARATORS).map(normalized).filter(Boolean));
const sameSet = (a: Set<string>, b: Set<string>) => a.size === b.size && [...a].every((x) => b.has(x));

/** The hit that is this recording, or null: every test a requirement. */
export function bestLrcRedHit(hits: LrcRedHit[], title: string, artist: string, durationMs: number): LrcRedHit | null {
  const wantedTitle = coreOf(title);
  const wantedVersion = versionOf(title);
  const wantedArtists = artistsOf(artist);
  const secs = durationMs / 1000;
  const distance = (hit: LrcRedHit) => (durationMs > 0 && hit.duration != null ? Math.abs(hit.duration - secs) : 0);
  const passing = hits.filter(
    (hit) =>
      !!hit.title &&
      !!lrcRedDocument(hit.isrc) &&
      coreOf(hit.title) === wantedTitle &&
      sameSet(versionOf(hit.title), wantedVersion) &&
      (!wantedArtists.size || [...artistsOf(hit.artist ?? '')].some((a) => wantedArtists.has(a))) &&
      distance(hit) <= 3,
  );
  return passing.sort((a, b) => distance(a) - distance(b))[0] ?? null;
}

export async function lrcRed(q: LyricsQuery, get: SharedGet): Promise<Parsed | null> {
  const known = lrcRedDocument(q.isrc);
  if (known) {
    const found = fromTtml(await get(known));
    if (found) return found;
  }
  const body = json<{ hits?: LrcRedHit[] }>(await lyricsGet(urlWith(`${LRC_RED}search.json`, { q: `${q.title} ${q.artist}`.trim() })));
  const hit = bestLrcRedHit(body?.hits ?? [], q.title, q.artist, q.durationMs);
  const url = lrcRedDocument(hit?.isrc);
  return url && url !== known ? fromTtml(await get(url)) : null;
}

export interface BiniHit {
  isrc?: string;
  lyricsUrl?: string;
}

/** Which recording this is, without fetching its words. */
export async function biniIdentify(q: LyricsQuery): Promise<BiniHit | null> {
  const url = q.isrc
    ? urlWith('https:
    : urlWith('https:
  return json<{ results?: BiniHit[] }>(await lyricsGet(url))?.results?.[0] ?? null;
}

export async function bini(q: LyricsQuery, get: SharedGet, hit: BiniHit | null): Promise<(Parsed & { isrc: string | null }) | null> {
  const found = hit ?? (await biniIdentify(q));
  if (!found?.lyricsUrl) return null;
  const parsed = fromTtml(await get(found.lyricsUrl));
  return parsed ? { ...parsed, isrc: found.isrc || null } : null;
}

async function betterLyricsAt(endpoint: string, q: LyricsQuery): Promise<Parsed | null> {
  const body = await lyricsGet(urlWith(endpoint, { s: q.title, a: q.artist, d: seconds(q.durationMs), al: q.album }));
  return body ? parseProvider(body) : null;
}
export const betterLyrics = (q: LyricsQuery) => betterLyricsAt('https:
export const betterLyricsPortato = (q: LyricsQuery) => betterLyricsAt('https:

export async function unison(q: LyricsQuery): Promise<Parsed | null> {
  const body = json<{ success?: boolean; data?: { lyrics?: string; format?: string; syncType?: string } }>(
    await lyricsGet(urlWith('https:
  );
  const data = body?.success ? body.data : null;
  const text = data?.lyrics?.trim();
  if (!text) return null;
  if (data!.format?.toLowerCase() === 'ttml') return fromTtml(text);
  if (data!.syncType?.toLowerCase() === 'plain') return fromLines(plainLines(text));
  const enhanced = parseEnhancedLrc(text);
  return fromLines(enhanced.length ? enhanced : parseLrc(text));
}

const MIRRORS = ['https:
let lastGoodMirror: string | null = null;

interface LyricsPlusResponse {
  lyrics?: { time?: number; duration?: number; text?: string; syllabus?: { time?: number; duration?: number; text?: string }[]; element?: unknown }[];
  metadata?: { agents?: Record<string, { type?: string; alias?: string }> };
}

export function parseLyricsPlus(response: LyricsPlusResponse): LyricLine[] {
  const sung: { line: LyricLine; element: unknown }[] = [];
  for (const l of response.lyrics ?? []) {
    if (typeof l.time !== 'number') continue;
    const words = wordsFromRuns(
      (l.syllabus ?? [])
        .filter((s) => typeof s.text === 'string' && typeof s.time === 'number')
        .map((s) => ({ startMs: s.time!, endMs: s.time! + (s.duration ?? 0), raw: s.text! })),
      true,
    );
    let built: LyricLine | null = null;
    if (words.length) built = line(Math.min(l.time, words[0]!.startMs), words.map((w) => w.text).join(' '), { words });
    else if (l.text?.trim()) built = line(l.time, l.text.trim(), { sungUntilMs: l.duration && l.duration > 0 ? l.time + l.duration : null });
    if (built) sung.push({ line: built, element: l.element });
  }
  sung.sort((a, b) => a.line.timeMs - b.line.timeMs);
  const types: Record<string, string> = {};
  for (const [id, agent] of Object.entries(response.metadata?.agents ?? {})) if (agent.type) types[agent.alias ?? id] = agent.type;
  const singer = (element: unknown) =>
    element && typeof element === 'object' && !Array.isArray(element) && typeof (element as Obj).singer === 'string' ? ((element as Obj).singer as string) : null;
  const sides = lineAlignments(sung.map((s) => singer(s.element)), types);
  return withInstrumentalGaps(
    sung.map((s, i) => {
      const opposite = Array.isArray(s.element) && s.element.some((tag) => tag === 'opposite' || tag === 'right');
      return { ...s.line, alignment: sides[i] === 'end' || opposite ? ('end' as const) : ('start' as const) };
    }),
  );
}

export async function lyricsPlus(q: LyricsQuery): Promise<Parsed | null> {
  const hosts = lastGoodMirror ? [lastGoodMirror, ...MIRRORS.filter((m) => m !== lastGoodMirror)] : MIRRORS;
  return new Promise((resolve) => {
    let pending = hosts.length;
    let done = false;
    for (const host of hosts) {
      void (async () => {
        const body = json<LyricsPlusResponse>(
          await lyricsGet(urlWith(`${host}/v2/lyrics/get`, { title: q.title, artist: q.artist, duration: seconds(q.durationMs), album: q.album, isrc: q.isrc })),
        );
        const lines = body ? parseLyricsPlus(body) : [];
        if (!done && lines.length) {
          done = true;
          lastGoodMirror = host;
          resolve({ lines, ttml: null });
        }
        if (--pending === 0 && !done) resolve(null);
      })();
    }
  });
}

function* objectsNamed(node: unknown, name: string): Generator<Obj> {
  if (Array.isArray(node)) for (const n of node) yield* objectsNamed(n, name);
  else if (node && typeof node === 'object') {
    for (const [key, value] of Object.entries(node as Obj)) {
      if (key === name && value && typeof value === 'object' && !Array.isArray(value)) yield value as Obj;
      yield* objectsNamed(value, name);
    }
  }
}
