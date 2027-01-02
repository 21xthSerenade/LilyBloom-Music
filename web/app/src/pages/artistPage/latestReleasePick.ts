import type { AppleArtistArt } from '@/data/apple/artistArt';
import type { MusicItem, Shelf } from '@/data/music/types';

export function luminance(color: string): number {
  const [r, g, b] = [1, 3, 5].map((i) => {
    const c = parseInt(color.slice(i, i + 2), 16) / 255;
    return c <= 0.03928 ? c / 12.92 : ((c + 0.055) / 1.055) ** 2.4;
  });
  return 0.2126 * r! + 0.7152 * g! + 0.0722 * b!;
}

export function pickArtistIconColor(apple: AppleArtistArt | null, isDarkTheme: boolean): string | null {
  if (!apple) return null;
  const usable = (hex: string | null | undefined) => {
    if (!hex || hex === apple.background) return false;
    const lum = luminance(hex);
    return isDarkTheme ? lum >= 0.08 : lum <= 0.65;
  };
  if (usable(apple.keyColor)) return apple.keyColor;
  if (usable(apple.accent)) return apple.accent;
  return null;
}

function parseReleaseYear(subtitle: string): number {
  const match = subtitle.match(/\b(19|20)\d{2}\b/);
  return match ? Number(match[0]) : -1;
}

/** Picks the newest album/single/EP from the artist's shelves, falling back to playlists. */
export function pickLatestRelease(shelves: Shelf[]): MusicItem | null {
  const albums = shelves.flatMap((shelf) => shelf.items.filter((item) => item.kind === 'album'));
  const candidates =
    albums.length > 0 ? albums : shelves.flatMap((shelf) => shelf.items.filter((item) => item.kind === 'playlist'));
  if (!candidates.length) return null;

  let best = candidates[0]!;
  let bestYear = parseReleaseYear(best.subtitle);
  for (let i = 1; i < candidates.length; i++) {
    const item = candidates[i]!;
    const year = parseReleaseYear(item.subtitle);
    if (year > bestYear) {
      best = item;
      bestYear = year;
    }
  }
  return best;
}

export function extractSongCount(meta: string | undefined, trackCount: number | undefined): string | null {
  const match = meta?.match(/\b(\d+)\s+songs?\b/i);
  if (match) {
    const count = Number(match[1]);
    return `${count} ${count === 1 ? 'song' : 'songs'}`;
  }
  if (trackCount && trackCount > 0) {
    return `${trackCount} ${trackCount === 1 ? 'song' : 'songs'}`;
  }
  return null;
}
