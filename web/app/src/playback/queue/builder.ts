import type { Track } from '@/data/music/types';

/** Builds the station that plays on after the queue runs out. */

/** No more than this many tracks by one artist in a single batch. */
export const PER_ARTIST_LIMIT = 2;
/** The artist the station was seeded on gets more room, but not the run of it. */
export const SEED_ARTIST_LIMIT = 4;

/** A radio candidate: a track, and whether it's a music video rather than the catalogue. */
export interface Candidate {
  track: Track;
  isVideo: boolean;
}

const NOISE = new RegExp(
  String.raw`\((?:official|lyric|lyrics|lyrical|audio|video|visuali[sz]er|full song|hd|4k)[^)]*\)` +
    String.raw`|\(from[^)]*\)` +
    String.raw`|\[[^\]]*\]` +
    String.raw`|\b(?:official (?:video|audio|music video)|lyrical video|full video|4k video)\b`,
  'giu',
);
const TOPIC = /\s*-\s*topic\b/giu;
const PUNCTUATION = /[^\p{L}\p{N}]+/gu;
const SPACES = /\s+/g;
const CREDIT_SEPARATORS = /,|&|·|•|;| feat| ft\.| ft | x | with /;

export const artistLine = (track: Track) => track.artists.map((a) => a.name).join(', ');

/** `Kesariya (From "Brahmastra") | Official Video` and `Kesariya` are one recording. */
export function normalisedTitle(raw: string): string {
  return raw.toLowerCase().split(' | ')[0]!.replace(NOISE, ' ').replace(PUNCTUATION, ' ').replace(SPACES, ' ').trim();
}

/** The cast behind a credit, split out so billing order stops mattering. */
export function artistSet(raw: string): Set<string> {
  return new Set(
    raw
      .toLowerCase()
      .replace(TOPIC, ' ')
      .split(CREDIT_SEPARATORS)
      .map((part) => part.replace(PUNCTUATION, ' ').replace(SPACES, ' ').trim())
      .filter(Boolean),
  );
}

/** The audio and video cuts of a track have different ids. */
export function isSameRecording(a: Track, b: Track): boolean {
  if (a.videoId === b.videoId) return true;
  const title = normalisedTitle(a.title);
  if (!title || title !== normalisedTitle(b.title)) return false;
  const left = artistSet(artistLine(a));
  const right = artistSet(artistLine(b));
  return !left.size || !right.size || [...left].some((name) => right.has(name));
}

/** The candidates worth appending after [existing]: nothing already queued. */
export function extendStation(
  existing: readonly Track[],
  candidates: readonly Candidate[],
  limit: number,
  preferVideo = false,
): Track[] {
  const taken = [...existing];
  const perArtist = new Map<string, number>();
  const last = existing.at(-1);
  const seedArtists = last ? artistSet(artistLine(last)) : new Set<string>();
  const out: Track[] = [];

  const wanted = candidates.filter((c) => c.isVideo === preferVideo);
  const ordered = (wanted.length ? wanted : candidates).map((c) => c.track);

  for (const candidate of ordered) {
    if (out.length >= limit) break;
    if (taken.some((t) => isSameRecording(t, candidate))) continue;
    const artists = [...artistSet(artistLine(candidate))];
    const key = artists.sort()[0];
    if (key !== undefined) {
      const cap = artists.some((a) => seedArtists.has(a)) ? SEED_ARTIST_LIMIT : PER_ARTIST_LIMIT;
      const played = perArtist.get(key) ?? 0;
      if (played >= cap) continue;
      perArtist.set(key, played + 1);
    }
    taken.push(candidate);
    out.push(candidate);
  }
  return out;
}
