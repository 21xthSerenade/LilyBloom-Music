import type { YTMusic, YTNodes } from 'youtubei.js/web';
import {
  artistsOf,
  explicitOf,
  isWide,
  kindOf,
  linkOf,
  subtitleFor,
  text,
  thumbnailOf,
  type AnyNode,
} from './mappersShared';
import type { AlbumRef, MusicItem, Shelf, ShelfLayout, Track } from './types';

export function mapResponsiveItem(node: YTNodes.MusicResponsiveListItem): MusicItem | null {
  const linked = linkOf(node.endpoint)?.browseId;
  const id = node.id ?? (linked?.startsWith('MPLAUC') ? linked.slice(4) : linked);
  if (!id) return null;
  const kind = kindOf(node.item_type, id);
  const artists = artistsOf(node.artists ?? node.authors ?? (node.author ? [node.author] : undefined));
  const album: AlbumRef | null = node.album ? { name: node.album.name, id: node.album.id ?? null } : null;
  const title = (kind === 'artist' ? node.name : undefined) ?? node.title ?? node.name ?? '';
  return {
    kind,
    id,
    title,
    subtitle: subtitleFor(kind, artists, album, text(node.subtitle), node.views),
    artists,
    album,
    thumbnail: thumbnailOf(node),
    wide: kind === 'video' || isWide(node),
    durationSec: node.duration?.seconds ?? null,
    explicit: explicitOf(node.badges),
  };
}

export function mapTwoRowItem(node: YTNodes.MusicTwoRowItem): MusicItem | null {
  const id = node.id ?? linkOf(node.endpoint)?.browseId ?? (node.endpoint?.payload as { videoId?: string })?.videoId;
  if (!id) return null;
  const kind = kindOf(node.item_type, id);
  const artists = artistsOf(node.artists ?? (node.author ? [node.author] : undefined));
  return {
    kind,
    id,
    title: text(node.title),
    subtitle: text(node.subtitle),
    artists,
    album: null,
    thumbnail: thumbnailOf(node),
    wide: isWide(node),
    durationSec: null,
    explicit: explicitOf(node.badges),
  };
}

export function mapItem(node: unknown): MusicItem | null {
  const n = node as AnyNode | null;
  if (n?.type === 'MusicResponsiveListItem') return mapResponsiveItem(n as unknown as YTNodes.MusicResponsiveListItem);
  if (n?.type === 'MusicTwoRowItem') return mapTwoRowItem(n as unknown as YTNodes.MusicTwoRowItem);
  return null;
}

export function mapTrack(node: unknown): Track | null {
  const n = node as YTNodes.MusicResponsiveListItem;
  if ((n as unknown as AnyNode)?.type !== 'MusicResponsiveListItem' || !n.id) return null;
  if (n.item_type && n.item_type !== 'song' && n.item_type !== 'video') return null;
  const index = Number.parseInt(text(n.index), 10);
  const plays = n.flex_columns
    ?.map((c) => text(c.title))
    .find((t) => /\b(plays|views)$/i.test(t));
  return {
    videoId: n.id,
    title: n.title ?? '',
    artists: artistsOf(n.artists ?? n.authors),
    album: n.album ? { name: n.album.name, id: n.album.id ?? null } : null,
    durationSec: n.duration?.seconds ?? null,
    explicit: explicitOf(n.badges),
    thumbnail: thumbnailOf(n),
    index: Number.isFinite(index) ? index : null,
    plays: plays ?? n.views ?? null,
    ...menuActions(n.menu),
  };
}

/** What a row's own ⋯ menu offers that the app needs an id for. */
function menuActions(menu: unknown): Pick<Track, 'removal' | 'historyToken'> {
  let removal: Track['removal'] = null;
  let labelled: string | null = null;
  let anyToken: string | null = null;
  const seen = new Set<unknown>();
  const label = (o: Record<string, unknown>): string => {
    const t = o.text as unknown;
    if (typeof t === 'string') return t;
    if (t && typeof t === 'object' && typeof (t as { text?: unknown }).text === 'string') return (t as { text: string }).text;
    return '';
  };
  const walk = (node: unknown, depth: number, underHistory: boolean) => {
    if (!node || typeof node !== 'object' || depth > 14 || seen.has(node)) return;
    seen.add(node);
    const o = node as Record<string, unknown>;
    if (Array.isArray(o.actions) && typeof o.playlistId === 'string') {
      for (const action of o.actions as (Record<string, unknown> | null)[]) {
        if (action?.action === 'ACTION_REMOVE_VIDEO' && typeof action.setVideoId === 'string') {
          removal = { playlistId: o.playlistId, setVideoId: action.setVideoId };
        }
      }
    }
    const history = underHistory || /history/i.test(label(o));
    if (typeof o.feedbackToken === 'string') {
      anyToken ??= o.feedbackToken;
      if (history) labelled ??= o.feedbackToken;
    }
    for (const value of Object.values(o)) walk(value, depth + 1, history);
  };
  walk(menu, 0, false);
  return { removal, historyToken: labelled ?? anyToken };
}

/** Which layout a shelf of these items gets (report §2). */
function layoutFor(items: MusicItem[], fromList: boolean): ShelfLayout {
  if (!items.length) return 'square';
  const first = items[0]!;
  if (fromList && (first.kind === 'song' || first.kind === 'video')) return 'tracks';
  if (items.every((i) => i.kind === 'artist')) return 'circle';
  if (items.filter((i) => i.wide).length > items.length / 2) return 'video';
  return 'square';
}

export function mapShelf(node: unknown): Shelf | null {
  const n = node as AnyNode;
  if (n?.type === 'MusicCarouselShelf') {
    const shelf = n as unknown as YTNodes.MusicCarouselShelf;
    const items = shelf.contents.map(mapItem).filter((i): i is MusicItem => !!i);
    if (!items.length) return null;
    const fromList = shelf.contents[0]?.type === 'MusicResponsiveListItem';
    return {
      title: text(shelf.header?.title),
      strapline: text(shelf.header?.strapline) || null,
      layout: layoutFor(items, fromList),
      items,
      seeAll: linkOf(shelf.header?.more_content?.endpoint),
    };
  }
  if (n?.type === 'MusicShelf') {
    const shelf = n as unknown as YTNodes.MusicShelf;
    const items = shelf.contents.map(mapItem).filter((i): i is MusicItem => !!i);
    if (!items.length) return null;
    return {
      title: text(shelf.title),
      strapline: null,
      layout: layoutFor(items, true),
      items,
      seeAll: linkOf(shelf.endpoint) ?? linkOf(shelf.bottom_button?.endpoint),
    };
  }
  return null;
}

export function mapShelves(sections: readonly unknown[] | undefined): Shelf[] {
  return (sections ?? []).map(mapShelf).filter((s): s is Shelf => !!s && !!s.title);
}

export function mapHome(feed: Pick<YTMusic.HomeFeed, 'sections'>): Shelf[] {
  return mapShelves(feed.sections);
}
