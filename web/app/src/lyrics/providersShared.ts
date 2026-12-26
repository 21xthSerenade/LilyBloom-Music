import type { LyricLine } from './model';
import { parseTtml, type Parsed } from './parse';

export interface LyricsQuery {
  videoId: string;
  /** Already cleaned for search (sources.forLyricsSearch). */
  title: string;
  artist: string;
  durationMs: number;
  album: string | null;
  /** The recording, when known (BiniLyrics found it, or a previous lookup did). */
  isrc: string | null;
}

/** Fetches a document once per lookup, however many providers want it. */
export type SharedGet = (url: string) => Promise<string | null>;

export const fromTtml = (ttml: string | null): Parsed | null => {
  if (!ttml) return null;
  const lines = parseTtml(ttml);
  return lines.length ? { lines, ttml } : null;
};
export const fromLines = (lines: LyricLine[] | null | undefined): Parsed | null =>
  lines?.some((l) => l.text.trim()) ? { lines, ttml: null } : null;
export const seconds = (ms: number) => (ms > 0 ? Math.floor(ms / 1000) : null);

export type Obj = Record<string, unknown>;

export function json<T>(body: string | null): T | null {
  if (!body) return null;
  try {
    return JSON.parse(body) as T;
  } catch {
    return null;
  }
}
