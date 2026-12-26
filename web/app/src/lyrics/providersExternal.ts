import { INSTRUMENTAL_NOTICE, line, type LyricLine } from './model';
import { decodeEntities, parseLrc, plainLines, type Parsed } from './parse';
import { findLyricsBrowseId, timedYoutubeLyrics } from './youtube';
import { lyricsGet, urlWith } from './http';
import { fromLines, json, type LyricsQuery, type Obj } from './providersShared';

function youtubeText(node: unknown): string {
  if (typeof node === 'string') return node;
  if (Array.isArray(node)) return node.map(youtubeText).join('');
  if (node && typeof node === 'object') {
    const o = node as Obj;
    if (typeof o.text === 'string') return o.text;
    if (typeof o.simpleText === 'string') return o.simpleText;
    return Object.values(o).map(youtubeText).join('');
  }
  return '';
}

/** Timed lyrics from the Lyrics tab of the exact playing video. */
export async function youtubeMusicLyrics(q: LyricsQuery): Promise<Parsed | null> {
  if (!/^[A-Za-z0-9_-]{11}$/.test(q.videoId)) return null;
  try {
    const { getMusicClient, browseAsAndroidMusic } = await import('@/playback/youtube/innertube');
    const yt = await getMusicClient();
    try {
      const watch = await yt.actions.execute('/next', { videoId: q.videoId, client: 'YTMUSIC', parse: false });
      const browseId = findLyricsBrowseId(watch.data);
      if (browseId) {
        const timed = timedYoutubeLyrics(await browseAsAndroidMusic(yt, browseId));
        if (timed) return fromLines(timed);
      }
    } catch {
    }
    const shelf = await yt.music.getLyrics(q.videoId);
    const text = shelf?.description?.toString().trim();
    return text ? fromLines(plainLines(text)) : null;
  } catch {
    return null;
  }
}

/** Timed captions for the exact playing video (Innertube.transcript). */
export async function youtubeCaptions(q: LyricsQuery): Promise<Parsed | null> {
  if (!/^[A-Za-z0-9_-]{11}$/.test(q.videoId)) return null;
  try {
    const { getMusicClient } = await import('@/playback/youtube/innertube');
    const yt = await getMusicClient();
    const id = new TextEncoder().encode(q.videoId);
    const params = btoa(String.fromCharCode(10, id.length, ...id));
    const response = await yt.actions.execute('/get_transcript', { params, client: 'YTMUSIC' });
    const lines = [...objectsNamed(response.data, 'transcriptCueRenderer')]
      .map((cue) => {
        const start = Number(cue.startOffsetMs);
        const text = youtubeText(cue.cue).replace(/^[\s♪]+|[\s♪]+$/g, '');
        return Number.isFinite(start) && text ? line(start, text) : null;
      })
      .filter((l): l is LyricLine => !!l)
      .sort((a, b) => a.timeMs - b.timeMs);
    return fromLines(lines);
  } catch {
    return null;
  }
}

const stripParenthetical = (s: string) => s.replace(/[(（].*?[)）]/g, '').trim() || s;
const KUGOU_STAMPED = /^\[\d{2}:\d{2}\.\d{2,3}\].*/;
const KUGOU_CREDIT = /.+\][^[]+[:：].+/;

/** KuGou files open and close with credit lines ("作词: …") stamped like lyrics; cut them. */
export function stripKugouCredits(lrc: string): string {
  const lines = lrc.split(/\r?\n/).filter((l) => KUGOU_STAMPED.test(l));
  if (!lines.length) return '';
  let head = 0;
  for (let i = Math.min(30, lines.length - 1); i >= 0; i--) {
    if (KUGOU_CREDIT.test(lines[i]!)) {
      head = i + 1;
      break;
    }
  }
  const body = lines.slice(head);
  let tail = 0;
  for (let i = 0; i <= Math.min(30, body.length - 1); i++) {
    if (KUGOU_CREDIT.test(body[body.length - 1 - i]!)) {
      tail = i + 1;
      break;
    }
  }
  return body.slice(0, body.length - tail).join('\n');
}

const KUGOU_STAMP = /\[\d{2}:\d{2}\.\d{2,3}\]/g;

/** A file holding nothing but KuGou's "纯音乐，请欣赏" ("pure music, please enjoy") notice. */
export function isKugouInstrumentalNotice(lrc: string): boolean {
  const lines = lrc.split(/\r?\n/).map((l) => l.replace(KUGOU_STAMP, '').trim()).filter(Boolean);
  return lines.length > 0 && lines.every((l) => INSTRUMENTAL_NOTICE.test(l));
}

export async function kugou(q: LyricsQuery): Promise<Parsed | null> {
  const keyword = `${stripParenthetical(q.title)} - ${stripParenthetical(q.artist)}${q.album ? ` ${q.album}` : ''}`;
  const secs = Math.floor(q.durationMs / 1000);
  const ext = { route: 'extension' as const };
  const songs = json<{ data?: { info?: { hash: string; duration?: number }[] } }>(
    await lyricsGet(urlWith('https:
  );
  const hashes = (songs?.data?.info ?? [])
    .filter((s) => secs <= 0 || Math.abs((s.duration ?? -1) - secs) <= 8)
    .sort((a, b) => Math.abs((a.duration ?? 0) - secs) - Math.abs((b.duration ?? 0) - secs))
    .map((s) => s.hash);
  type Candidates = { candidates?: { id: string; accesskey: string }[] };
  let candidate: { id: string; accesskey: string } | undefined;
  for (const hash of hashes) {
    candidate = json<Candidates>(await lyricsGet(urlWith('https:
    if (candidate) break;
  }
  candidate ??= json<Candidates>(
    await lyricsGet(urlWith('https:
  )?.candidates?.[0];
  if (!candidate) return null;
  const download = json<{ content?: string }>(
    await lyricsGet(urlWith('https:
  );
  if (!download?.content) return null;
  try {
    const lrc = new TextDecoder().decode(Uint8Array.from(atob(download.content), (c) => c.charCodeAt(0)));
    const stripped = stripKugouCredits(lrc);
    if (isKugouInstrumentalNotice(stripped)) return null;
    return fromLines(parseLrc(stripped));
  } catch {
    return null;
  }
}

const LRCLIB_NOISE = /\((?:from|feat\.?|official|lyrical|video|audio|remix)[^)]*\)|\[[^\]]*\]|\b(?:official (?:video|audio|music video)|lyrical|full song|4k video)\b/gi;
const lrclibClean = (s: string) => s.replace(LRCLIB_NOISE, ' ').split(' | ')[0]!.replace(/\s+/g, ' ').trim() || s;

export async function lrclib(q: LyricsQuery): Promise<Parsed | null> {
  const title = lrclibClean(q.title);
  const artist = lrclibClean(q.artist);
  const secs = Math.floor(q.durationMs / 1000);
  const exact = json<{ syncedLyrics?: string }>(
    await lyricsGet(urlWith('https:
  )?.syncedLyrics;
  let synced = exact;
  if (!synced) {
    const hits = json<{ syncedLyrics?: string; duration?: number }[]>(await lyricsGet(urlWith('https:
    synced = (hits ?? [])
      .filter((h) => h.syncedLyrics?.trim())
      .sort((a, b) => Math.abs((a.duration ?? 0) - secs) - Math.abs((b.duration ?? 0) - secs))[0]?.syncedLyrics;
  }
  return synced ? fromLines(parseLrc(synced)) : null;
}

const GENIUS_NOISE =
  /\s*[([]\s*(?:from|feat\.?|ft\.?|featuring|with|prod\.?|produced by|official|lyrical|video|audio|remix|music video|visualizer|mv|hd|4k|hq|full song)[^)\]]*[)\]]|\s*\b(?:official\s+(?:music\s+)?(?:video|audio)|lyrical(?:\s+video)?|full\s+song|4k\s+video|hd\s+video|music\s+video)\b/gi;
const geniusClean = (s: string) =>
  s
    .replace(/[♪♫★☆【】《》「」~_]/g, ' ')
    .replace(GENIUS_NOISE, ' ')
    .replace(/\b(?:prod(?:uced)?\.?(?:\s+by)?)\s+.*$/i, ' ')
    .split(' | ')[0]!
    .replace(/\s+/g, ' ')
    .trim() || s.trim();

/** Genius's page HTML to lines, keeping "[Chorus]" headers and stanza breaks. */
export function parseGeniusHtml(html: string): LyricLine[] {
  const doc = new DOMParser().parseFromString(html, 'text/html');
  let containers = [...doc.querySelectorAll('div[data-lyrics-container="true"]')];
  if (!containers.length) containers = [...doc.querySelectorAll('div.lyrics')];
  let text = '';
  for (const container of containers) {
    container
      .querySelectorAll('[data-exclude-from-selection="true"], [class*="LyricsHeader__Container"], [class*="SongBioPreview"], [class*="InreadAd"], button, script, style')
      .forEach((n) => n.remove());
    container.querySelectorAll('br').forEach((br) => br.replaceWith('\n'));
    text += `${container.textContent ?? ''}\n`;
  }
  const cleaned = text
    .replace(/[  ﻿]/g, ' ')
    .replace(/\d*You might also like/gi, '')
    .trim()
    .replace(/\d*Embed\s*$/i, '')
    .trim();
  const out: LyricLine[] = [];
  for (const raw of cleaned.split('\n')) {
    const t = raw.trim().replace(/\d*Embed\s*$/i, '').trim();
    if (!t) {
      if (out.length && out.at(-1)!.text) out.push(line(0, ''));
    } else out.push(line(0, decodeEntities(t)));
  }
  while (out.length && !out[0]!.text) out.shift();
  while (out.length && !out.at(-1)!.text) out.pop();
  return out;
}

export async function genius(q: LyricsQuery): Promise<Parsed | null> {
  const title = geniusClean(q.title);
  const artist = geniusClean(q.artist);
  const bare = title.replace(/\s*[([].*?[)\]]/g, ' ').replace(/[^\p{L}\p{N}\s]/gu, ' ').replace(/\s+/g, ' ').trim();
  const attempts = [...new Set([`${artist} ${title}`.trim(), `${artist} ${bare}`.trim(), bare || title])];
  for (const query of attempts) {
    const body = json<{ response?: { sections?: { type?: string; hits?: { result?: Obj }[] }[] } }>(
      await lyricsGet(urlWith('https:
    );
    const hits = body?.response?.sections?.find((s) => s.type === 'song')?.hits?.map((h) => h.result).filter((r): r is Obj => !!r) ?? [];
    const t = (bare || title).toLowerCase();
    const a = artist.toLowerCase();
    const scored = hits
      .map((hit) => {
        const ht = String(hit.title ?? '').toLowerCase();
        const ha = String(hit.artist_names ?? '').toLowerCase();
        const titleMatch = !!t && (ht === t || ht.includes(t) || t.includes(ht));
        const artistMatch = !!a && (ha === a || ha.includes(a) || a.includes(ha));
        if (!titleMatch && !artistMatch) return null;
        let score = (ht === t ? 50 : titleMatch ? 25 : 0) + (artistMatch ? (ha === a ? 40 : 20) : 0);
        const path = String(hit.path ?? '');
        if (/translation/i.test(path) && !t.includes('translation')) score -= 30;
        if (/tracklist|album-art/i.test(path)) score -= 50;
        return score > 0 ? { hit, score } : null;
      })
      .filter((x): x is { hit: Obj; score: number } => !!x)
      .sort((x, y) => y.score - x.score);
    const url = scored[0]?.hit.url;
    if (typeof url !== 'string') continue;
    const html = await lyricsGet(url, { route: 'extension' });
    const lines = html ? parseGeniusHtml(html) : [];
    if (lines.length) return { lines, ttml: null };
  }
  return null;
}
