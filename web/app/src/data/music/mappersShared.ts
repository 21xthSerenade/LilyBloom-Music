import type { AlbumRef, ArtistRef, BrowseLink, ItemKind } from './types';

export type AnyNode = { type: string } & Record<string, unknown>;
export type Thumb = { url: string; width: number; height: number };
export type TextLike = { text?: string; runs?: { text: string; bold?: boolean }[] } | undefined | null;

export const text = (value: TextLike | string | undefined): string =>
  typeof value === 'string' ? value : (value?.text ?? '').trim();

export function largest(thumbs: Thumb[] | undefined | null): string | null {
  if (!thumbs?.length) return null;
  return [...thumbs].sort((a, b) => (b.width ?? 0) - (a.width ?? 0))[0]?.url ?? null;
}

export function thumbnailOf(node: { thumbnail?: unknown }): string | null {
  const t = node.thumbnail as { contents?: Thumb[] } | Thumb[] | null | undefined;
  if (!t) return null;
  return largest(Array.isArray(t) ? t : t.contents);
}

export function isWide(node: { thumbnail?: unknown }): boolean {
  const t = node.thumbnail as { contents?: Thumb[] } | Thumb[] | null | undefined;
  const first = (Array.isArray(t) ? t : t?.contents)?.[0];
  return !!first && first.width > first.height * 1.2;
}

export function explicitOf(badges: unknown): boolean {
  if (!Array.isArray(badges)) return false;
  return badges.some((b: { label?: string; icon_type?: string }) =>
    /explicit/i.test(b?.label ?? '') || /EXPLICIT/.test(b?.icon_type ?? ''),
  );
}

export function linkOf(endpoint: unknown): BrowseLink | null {
  const payload = (endpoint as { payload?: { browseId?: string; params?: string } } | undefined)?.payload;
  return payload?.browseId ? { browseId: payload.browseId, params: payload.params ?? null } : null;
}

export function artistsOf(list: { name: string; channel_id?: string | undefined }[] | undefined): ArtistRef[] {
  return (list ?? []).filter((a) => a.name).map((a) => ({ name: a.name, id: a.channel_id ?? null }));
}

export function kindOf(itemType: string | undefined, id: string | undefined): ItemKind {
  switch (itemType) {
    case 'song':
      return 'song';
    case 'video':
      return 'video';
    case 'album':
      return 'album';
    case 'playlist':
      return 'playlist';
    case 'artist':
    case 'library_artist':
      return 'artist';
    case 'non_music_track':
      return 'episode';
    case 'podcast_show':
      return 'podcast';
  }
  if (id?.startsWith('MPREb_')) return 'album';
  if (id?.startsWith('VL') || id?.startsWith('PL')) return 'playlist';
  if (id?.startsWith('UC')) return 'artist';
  return 'unknown';
}

/** The second line, as YouTube's own subtitle where it has one, else built from the parts. */
export function subtitleFor(kind: ItemKind, artists: ArtistRef[], album: AlbumRef | null, given: string, extra: string | undefined) {
  if (given) return given;
  const names = artists.map((a) => a.name).join(', ');
  if (kind === 'song') return [names, album?.name].filter(Boolean).join(' • ');
  if (kind === 'video') return [names, extra].filter(Boolean).join(' • ');
  return names;
}
