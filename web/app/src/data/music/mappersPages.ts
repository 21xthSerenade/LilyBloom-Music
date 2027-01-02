import type { YTMusic, YTNodes } from 'youtubei.js/web';
import { mapItem, mapShelves, mapTrack } from './mappersItems';
import {
  explicitOf,
  kindOf,
  linkOf,
  text,
  thumbnailOf,
  type AnyNode,
  type TextLike,
} from './mappersShared';
import type {
  AlbumPage,
  ArtistPage,
  ArtistRef,
  BrowsePage,
  Category,
  CategoryGroup,
  HeaderInfo,
  MusicItem,
  PlaylistPage,
  SearchResults,
  Suggestions,
  Track,
} from './types';

/** The "Add to Library" toggle among a header's buttons. */
function libraryToggle(header: YTNodes.MusicResponsiveHeader | null | undefined): HeaderInfo['library'] {
  for (const button of (header?.buttons ?? []) as unknown as AnyNode[]) {
    if (button.type !== 'ToggleButton') continue;
    const target = (endpoint: unknown) =>
      (endpoint as { payload?: { target?: { playlistId?: string } } } | undefined)?.payload?.target?.playlistId;
    const playlistId = target(button.endpoint) ?? target(button.toggled_endpoint);
    if (playlistId) return { playlistId, saved: button.is_toggled === true };
  }
  return null;
}

function headerInfo(header: YTNodes.MusicResponsiveHeader | null | undefined): HeaderInfo {
  const strapline = header?.strapline_text_one as unknown as { text?: string; runs?: { text: string; endpoint?: unknown }[] } | undefined;
  const artists: ArtistRef[] = (strapline?.runs ?? [])
    .filter((run) => run.text.trim() && !/^[•,&]$|^ (•|&) $/.test(run.text.trim()))
    .map((run) => ({ name: run.text.trim(), id: linkOf(run.endpoint)?.browseId ?? null }))
    .filter((a) => a.name !== '•' && a.name !== ',' && a.name !== '&');
  return {
    title: text(header?.title),
    subtitle: text(header?.subtitle),
    meta: text(header?.second_subtitle),
    description: text(header?.description?.description as TextLike) || null,
    thumbnail: thumbnailOf(header ?? {}),
    artists,
    explicit: explicitOf(header?.subtitle_badge),
    library: libraryToggle(header),
  };
}

export function mapAlbum(id: string, album: Pick<YTMusic.Album, 'header' | 'contents' | 'sections' | 'url'>): AlbumPage {
  const listId = album.url ? new URL(album.url).searchParams.get('list') : null;
  return {
    id,
    ...headerInfo(album.header as YTNodes.MusicResponsiveHeader | undefined),
    tracks: album.contents.map(mapTrack).filter((t): t is Track => !!t),
    playlistId: listId,
    more: mapShelves(album.sections),
  };
}

export function mapPlaylist(id: string, playlist: { header?: unknown; items: readonly unknown[] }): PlaylistPage {
  const header = playlist.header as YTNodes.MusicResponsiveHeader | undefined;
  return {
    id,
    ...headerInfo(header?.type === 'MusicResponsiveHeader' ? header : undefined),
    tracks: playlist.items.map(mapTrack).filter((t): t is Track => !!t),
  };
}

export function mapPlaylistTracks(items: readonly unknown[]): Track[] {
  return items.map(mapTrack).filter((t): t is Track => !!t);
}

export function mapArtist(id: string, artist: Pick<YTMusic.Artist, 'header' | 'sections'>): ArtistPage {
  const header = artist.header as (YTNodes.MusicImmersiveHeader | YTNodes.MusicVisualHeader) | undefined;
  const sections = artist.sections as unknown as AnyNode[];
  const topShelf = sections.find((s) => s.type === 'MusicShelf') as YTNodes.MusicShelf | undefined;
  const subscribe = (header as YTNodes.MusicImmersiveHeader | undefined)?.subscription_button as
    | { subscriber_count?: TextLike; short_subscriber_count?: TextLike }
    | null
    | undefined;
  return {
    id,
    name: text(header?.title),
    description: header && 'description' in header ? text(header.description) || null : null,
    heroImage: thumbnailOf(header ?? {}),
    audience: text(subscribe?.subscriber_count) || null,
    topSongs: (topShelf?.contents ?? []).map(mapTrack).filter((t): t is Track => !!t),
    topSongsSeeAll: linkOf(topShelf?.endpoint) ?? linkOf(topShelf?.bottom_button?.endpoint),
    shelves: mapShelves(sections.filter((s) => s.type !== 'MusicShelf')),
  };
}

/** YouTube Music's search page is a top-result card followed by single-item sections of. */
export function mapSearch(search: { contents?: readonly unknown[] | null }): SearchResults {
  const results: SearchResults = { top: [], songs: [], artists: [], albums: [], playlists: [], videos: [] };
  const seen = new Set<string>();
  const add = (item: MusicItem | null) => {
    if (!item || seen.has(item.id)) return;
    seen.add(item.id);
    const bucket =
      item.kind === 'song' ? results.songs
      : item.kind === 'artist' ? results.artists
      : item.kind === 'album' ? results.albums
      : item.kind === 'playlist' ? results.playlists
      : item.kind === 'video' ? results.videos
      : null;
    bucket?.push(item);
  };

  for (const section of (search.contents ?? []) as AnyNode[]) {
    if (section.type === 'MusicCardShelf') {
      const card = section as unknown as YTNodes.MusicCardShelf;
      const link = linkOf(card.on_tap);
      const videoId = (card.on_tap?.payload as { videoId?: string } | undefined)?.videoId;
      const id = link?.browseId ?? videoId;
      if (id) {
        const subtitle = text(card.subtitle);
        const kind = kindOf(/^Artist/i.test(subtitle) ? 'artist' : /^Album|^Single|^EP/i.test(subtitle) ? 'album' : /^Playlist/i.test(subtitle) ? 'playlist' : videoId ? (/^Video/i.test(subtitle) ? 'video' : 'song') : undefined, id);
        const item: MusicItem = {
          kind,
          id,
          title: text(card.title),
          subtitle,
          artists: [],
          album: null,
          thumbnail: thumbnailOf(card),
          wide: false,
          durationSec: null,
          explicit: explicitOf(card.subtitle_badges),
        };
        results.top.push(item);
        add(item);
      }
      for (const inner of card.contents ?? []) add(mapItem(inner));
      continue;
    }
    for (const node of ((section.contents as unknown[] | undefined) ?? [])) add(mapItem(node));
  }

  for (const group of [results.songs, results.albums, results.artists, results.playlists]) {
    const first = group.find((i) => !results.top.some((t) => t.id === i.id));
    if (first && results.top.length < 6) results.top.push(first);
  }
  return results;
}

export function mapSuggestions(sections: readonly unknown[]): Suggestions {
  const out: Suggestions = { queries: [], items: [] };
  for (const section of sections as AnyNode[]) {
    for (const node of ((section.contents as AnyNode[] | undefined) ?? [])) {
      if (node.type === 'SearchSuggestion') {
        const suggestion = (node as unknown as YTNodes.SearchSuggestion).suggestion as unknown as {
          text?: string;
          runs?: { text: string; bold?: boolean }[];
        };
        const runs = suggestion.runs ?? [{ text: suggestion.text ?? '', bold: false }];
        const typed = runs.filter((r) => r.bold).map((r) => r.text).join('');
        const rest = runs.filter((r) => !r.bold).map((r) => r.text).join('');
        out.queries.push({ text: suggestion.text ?? typed + rest, typed, rest });
      } else {
        const item = mapItem(node);
        if (item) out.items.push(item);
      }
    }
  }
  return out;
}

/** ARGB integer (YouTube's stripe colour) → CSS. */
export function argbToCss(argb: number): string {
  const r = (argb >>> 16) & 0xff;
  const g = (argb >>> 8) & 0xff;
  const b = argb & 0xff;
  return `rgb(${r}, ${g}, ${b})`;
}

/** Moods & genres, from the raw browse response. */
export function mapCategories(raw: unknown): CategoryGroup[] {
  const groups: CategoryGroup[] = [];
  const walk = (node: unknown) => {
    if (Array.isArray(node)) return node.forEach(walk);
    if (!node || typeof node !== 'object') return;
    const grid = (node as Record<string, unknown>).gridRenderer as
      | { header?: { gridHeaderRenderer?: { title?: { runs?: { text: string }[] } } }; items?: unknown[] }
      | undefined;
    if (grid?.items) {
      const categories: Category[] = [];
      for (const entry of grid.items) {
        const button = (entry as { musicNavigationButtonRenderer?: Record<string, unknown> }).musicNavigationButtonRenderer as
          | {
              buttonText?: { runs?: { text: string }[] };
              solid?: { leftStripeColor?: number };
              clickCommand?: { browseEndpoint?: { browseId?: string; params?: string } };
            }
          | undefined;
        const browse = button?.clickCommand?.browseEndpoint;
        if (!button || !browse?.browseId) continue;
        categories.push({
          title: button.buttonText?.runs?.map((r) => r.text).join('') ?? '',
          color: argbToCss(button.solid?.leftStripeColor ?? 0xff444444),
          link: { browseId: browse.browseId, params: browse.params ?? null },
        });
      }
      if (categories.length) {
        groups.push({ title: grid.header?.gridHeaderRenderer?.title?.runs?.map((r) => r.text).join('') ?? '', categories });
      }
      return;
    }
    Object.values(node).forEach(walk);
  };
  walk(raw);
  return groups;
}

/** The cover a category tile borrows: the first real artwork on the page the tile opens. */
export function firstBrowseArtwork(page: BrowsePage): { thumbnail: string; wide: boolean } | null {
  for (const shelf of page.shelves) {
    for (const item of shelf.items) if (item.thumbnail) return { thumbnail: item.thumbnail, wide: item.wide };
  }
  for (const item of page.grid) if (item.thumbnail) return { thumbnail: item.thumbnail, wide: item.wide };
  for (const track of page.tracks) if (track.thumbnail) return { thumbnail: track.thumbnail, wide: false };
  return null;
}

/** A See All, mood or genre page: shelves, or a single grid, or a track list. */
export function mapBrowse(page: { header?: unknown; sections?: readonly unknown[] }, fallbackTitle: string): BrowsePage {
  const sections = (page.sections ?? []) as AnyNode[];
  const grid: MusicItem[] = [];
  const tracks: Track[] = [];
  for (const section of sections) {
    if (section.type === 'Grid' || section.type === 'GridRenderer') {
      for (const item of (section.items as unknown[] | undefined) ?? (section.contents as unknown[] | undefined) ?? []) {
        const mapped = mapItem(item);
        if (mapped) grid.push(mapped);
      }
    } else if (section.type === 'MusicPlaylistShelf' || section.type === 'MusicShelf') {
      for (const item of (section.contents as unknown[] | undefined) ?? []) {
        const t = mapTrack(item);
        if (t) {
          tracks.push(t);
          continue;
        }
        const other = mapItem(item);
        if (other && other.kind !== 'song' && other.kind !== 'video') grid.push(other);
      }
    }
  }
  const header = page.header as { title?: TextLike } | undefined;
  return {
    title: text(header?.title) || fallbackTitle,
    shelves: mapShelves(sections),
    grid,
    tracks,
  };
}
