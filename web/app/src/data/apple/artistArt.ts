import { useQuery } from '@tanstack/react-query';
import { useSyncExternalStore } from 'react';
import { requestHostAccess, useHostAccess } from '@/extension/useHostAccess';
import { lyricsGet, onGranted, onUngrantedChange, ungrantedOrigins, urlWith } from '@/lyrics/http';
import { queryClient } from '@/lib/queryClient';
import { normalized, num, obj, parse, parseArtistPage, parseCatalogArtist, str, type AppleArtistArt, type Json } from './artistPage';
import { useAppleSettings } from './motionArt';
import { appleWebToken } from './webToken';

export type { AppleArtistArt };

const storefront = (() => {
  const region = typeof navigator === 'undefined' ? '' : (navigator.language.split('-')[1] ?? '');
  return /^[a-z]{2}$/i.test(region) ? region.toLowerCase() : 'us';
})();

/** The artist's music.apple.com page (and id), found by exact name. */
async function artistRef(name: string): Promise<{ pageUrl: string; artistId: string | null } | null> {
  const key = normalized(name);
  const itunes = await lyricsGet(urlWith('https:
  if (itunes) {
    const results = (obj(parse(itunes))?.results as Json[] | undefined) ?? [];
    const hit = results.find((r) => normalized(str(r.artistName)) === key);
    if (!hit) return null;
    const id = num(hit.artistId) ? String(num(hit.artistId)) : null;
    const link = str(hit.artistLinkUrl).split('?')[0];
    const pageUrl = link || (id ? `https://music.apple.com/${storefront}/artist/${id}` : null);
    return pageUrl ? { pageUrl, artistId: id } : null;
  }

  const token = await appleWebToken();
  if (!token) throw new Error('Apple Music is out of reach');
  const search = await lyricsGet(
    urlWith(`https://amp-api.music.apple.com/v1/catalog/${storefront}/search`, { term: name, types: 'artists', limit: 5, l: 'en-US' }),
    { route: 'extension', headers: { Authorization: `Bearer ${token}` } },
  );
  if (!search) throw new Error('Apple Music search failed');
  const artists = (obj(obj(obj(parse(search))?.results)?.artists)?.data as Json[] | undefined) ?? [];
  const hit = artists.find((a) => normalized(str(obj(a.attributes)?.name)) === key);
  const pageUrl = hit ? str(obj(hit.attributes)?.url).split('?')[0] || null : null;
  const artistId = hit ? str(hit.id) || null : null;
  return pageUrl ? { pageUrl, artistId } : null;
}

async function fetchCatalogArtistArt(artistId: string): Promise<AppleArtistArt | null> {
  const token = await appleWebToken().catch(() => null);
  if (!token) return null;
  const body = await lyricsGet(
    urlWith(`https://amp-api.music.apple.com/v1/catalog/${storefront}/artists/${artistId}`, {
      extend: 'editorialArtwork,editorialVideo',
    }),
    { route: 'extension', headers: { Authorization: `Bearer ${token}` } },
  );
  return body ? parseCatalogArtist(parse(body)) : null;
}

export async function fetchAppleArtistArt(name: string): Promise<AppleArtistArt | null> {
  if (!normalized(name)) return null;
  const ref = await artistRef(name);
  if (!ref) return null;
  const html = await lyricsGet(ref.pageUrl, { route: 'extension' });
  const pageArt = html ? parseArtistPage(html) : null;
  const idFromUrl = ref.artistId ?? (/\/(\d+)(?:$|\?)/.exec(ref.pageUrl)?.[1] ?? null);

  if (pageArt?.motion) return pageArt;
  if (idFromUrl) {
    const catalogArt = await fetchCatalogArtistArt(idFromUrl).catch(() => null);
    if (pageArt && catalogArt) {
      return {
        ...pageArt,
        motion: catalogArt.motion ?? pageArt.motion,
      };
    }
    if (catalogArt) return catalogArt;
  }
  if (!html) throw new Error('Apple Music artist page out of reach');
  return pageArt;
}

onGranted(() => void queryClient.invalidateQueries({ queryKey: ['apple', 'artist-art'] }));

export const APPLE_ORIGINS = ['https:

/** The Apple hosts the extension refused (ungrantedOrigins. */
export function useUngrantedAppleOrigins(): string[] {
  return useSyncExternalStore(
    onUngrantedChange,
    () => APPLE_ORIGINS.filter((o) => ungrantedOrigins.has(o)).join(','),
    () => '',
  )
    .split(',')
    .filter(Boolean);
}

/** Opens the extension's permission page for both Apple hosts. */
export function requestAppleAccess(): void {
  requestHostAccess(APPLE_ORIGINS);
}

/** Whether the extension may reach both Apple hosts, for Settings. */
export function useAppleAccess() {
  return useHostAccess(APPLE_ORIGINS);
}

/** Apple's header art for [name]. */
export function useAppleArtistArt(name: string | null | undefined): AppleArtistArt | null {
  const on = useAppleSettings((s) => s.artistArt);
  const query = useQuery({
    queryKey: ['apple', 'artist-art', 2, normalized(name ?? '')],
    queryFn: () => fetchAppleArtistArt(name!),
    enabled: on && !!name && !!normalized(name),
    staleTime: Infinity,
    gcTime: 60 * 60_000,
    retry: false,
  });
  return on ? (query.data ?? null) : null;
}
