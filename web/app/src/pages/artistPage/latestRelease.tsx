import { useInfiniteQuery, useQuery } from '@tanstack/react-query';
import { useState } from 'react';
import { PrefetchLink } from '@/components/PrefetchLink';
import { PlayIcon } from '@/components/icons/Transport';
import { Artwork } from '@/components/music/Artwork';
import { ExplicitBadge } from '@/components/music/ExplicitBadge';
import { TrackLockup } from '@/components/music/Lockups';
import { browseHref, hrefFor } from '@/components/music/links';
import { playList, playTrack } from '@/components/music/play';
import { ShelfArrows, ShelfTitle, trackItem, useShelfScroll } from '@/components/music/ShelfView';
import type { AppleArtistArt } from '@/data/apple/artistArt';
import { albumQuery, playlistQuery, useYouTubeReady } from '@/data/music/queries';
import type { BrowseLink, MusicItem, Shelf, Track } from '@/data/music/types';
import type { QueueSource } from '@/playback/queue/timeline';
import { queryClient } from '@/lib/queryClient';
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

function extractSongCount(meta: string | undefined, trackCount: number | undefined): string | null {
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

function useLatestRelease(item: MusicItem): {
  songCount: string | null;
  playing: boolean;
  onPlay: () => Promise<void>;
} {
  const { ready } = useYouTubeReady();
  const [playing, setPlaying] = useState(false);
  const album = useQuery({
    ...albumQuery(item.id),
    enabled: ready && item.kind === 'album' && item.id.length > 0,
  });
  const playlist = useInfiniteQuery({
    ...playlistQuery(item.id),
    enabled: ready && item.kind === 'playlist' && item.id.length > 0,
  });

  let songCount: string | null = null;
  if (item.kind === 'album' && album.data) {
    songCount = extractSongCount(album.data.meta, album.data.tracks.length);
  } else if (item.kind === 'playlist' && playlist.data) {
    const firstPage = playlist.data.pages[0];
    songCount = extractSongCount(firstPage?.header?.meta, firstPage?.tracks.length);
  }

  const onPlay = async () => {
    if (playing) return;
    setPlaying(true);
    try {
      if (item.kind === 'album') {
        const data = album.data ?? (ready && item.id ? await queryClient.ensureQueryData(albumQuery(item.id)) : null);
        if (data?.tracks.length) {
          playList(data.tracks, 0, {
            source: { title: data.title, type: 'album', id: data.id },
            fallbackArtwork: data.thumbnail,
            fallbackArtists: data.artists,
          });
          return;
        }
      } else if (item.kind === 'playlist') {
        const data =
          playlist.data ??
          (ready && item.id ? await queryClient.ensureInfiniteQueryData(playlistQuery(item.id)) : null);
        const firstPage = data?.pages[0];
        if (firstPage?.tracks.length) {
          playList(firstPage.tracks, 0, {
            source: { title: item.title, type: 'playlist', id: item.id },
            fallbackArtwork: firstPage.header?.thumbnail ?? item.thumbnail,
            fallbackArtists: firstPage.header?.artists?.length ? firstPage.header.artists : item.artists,
          });
          return;
        }
      }
      playTrack(item);
    } finally {
      setPlaying(false);
    }
  };

  return { songCount, playing, onPlay };
}

export function LatestReleaseCard({ item }: { item: MusicItem }) {
  const href = hrefFor(item);
  const { songCount, playing, onPlay } = useLatestRelease(item);
  const meta = (
    <>
      {item.subtitle && <span className="truncate type-callout text-secondary">{item.subtitle}</span>}
      <span className="flex min-w-0 items-baseline type-body-emphasized text-primary group-hover/title:underline">
        <span className="min-w-0 line-clamp-2 break-words">{item.title}</span>
        {item.explicit && <ExplicitBadge />}
      </span>
      {songCount && <span className="truncate type-callout text-secondary">{songCount}</span>}
    </>
  );

  return (
    <section className="min-w-0 w-fit max-w-full" aria-label="Latest Release">
      <div className="mb-3.5 flex min-h-[22px] items-center">
        <h2 className="type-title-2-emphasized">Latest Release</h2>
      </div>
      <div className="inline-flex max-w-full items-center gap-4">
        <div className="group/art relative aspect-square size-[180px] sm:size-[196px] shrink-0 overflow-hidden rounded-artwork-lg shadow-[0_8px_24px_-6px_#00000066]">
          <Artwork src={item.thumbnail} displayWidth={400} aspect={1} radius="var(--radius-artwork-large)" />
          {href ? (
            <PrefetchLink to={href} className="absolute inset-0 z-1 rounded-[inherit]" aria-label={item.title} />
          ) : (
            <button
              type="button"
              className="absolute inset-0 z-1 rounded-[inherit]"
              aria-label={`Play ${item.title}`}
              onClick={() => void onPlay()}
            />
          )}
          <div className="pointer-events-none absolute inset-0 z-2 rounded-[inherit] bg-lockup-hover opacity-0 transition-opacity duration-100 ease-in group-hover/art:opacity-100" />
          <button
            type="button"
            className="pointer-events-auto absolute bottom-2.5 left-2.5 z-3 grid size-8 place-items-center rounded-full bg-[#00000066] text-white opacity-0 shadow-[0_2px_8px_#0000004d] ring-1 ring-white/15 [backdrop-filter:saturate(180%)_blur(16px)] transition-[opacity,transform,background-color] duration-150 group-hover/art:opacity-100 focus-visible:opacity-100 hover:scale-105 hover:bg-(--artist-icon,var(--keyColorBG)) active:scale-95 disabled:opacity-45"
            aria-label={`Play ${item.title}`}
            disabled={playing}
            onClick={(e) => {
              e.preventDefault();
              e.stopPropagation();
              void onPlay();
            }}
          >
            <PlayIcon size={15} />
          </button>
        </div>
        {href ? (
          <PrefetchLink to={href} className="group/title flex min-w-0 max-w-[168px] flex-col gap-0.5">
            {meta}
          </PrefetchLink>
        ) : (
          <button
            type="button"
            className="group/title flex min-w-0 max-w-[168px] flex-col gap-0.5 text-left"
            onClick={() => void onPlay()}
          >
            {meta}
          </button>
        )}
      </div>
    </section>
  );
}

/** Shared horizontal scroller pairing Latest Release with Top Songs on desktop so. */
export function LatestAndTopSongs({
  latestRelease,
  tracks,
  topSongsSeeAll,
  source,
}: {
  latestRelease: MusicItem;
  tracks: Track[];
  topSongsSeeAll: BrowseLink | null;
  source: QueueSource;
}) {
  const { ref, edges, onScroll, page } = useShelfScroll<HTMLDivElement>();
  return (
    <div className="group/shelf relative pt-9">
      <div
        ref={ref}
        onScroll={onScroll}
        className="flex flex-col gap-y-8 md:flex-row md:items-start md:gap-x-7 md:-my-[15px] md:px-(--body-gutter) md:py-[15px] md:scroll-px-(--body-gutter) md:overflow-x-auto md:overflow-y-hidden md:overscroll-x-none md:snap-x md:snap-mandatory md:scroll-smooth md:motion-reduce:scroll-auto [scrollbar-width:none] [&::-webkit-scrollbar]:hidden"
      >
        <div className="shrink-0 max-md:px-(--body-gutter) md:snap-start">
          <LatestReleaseCard item={latestRelease} />
        </div>
        <section className="min-w-0 md:flex-none" aria-label="Top Songs">
          <ShelfTitle
            title="Top Songs"
            to={topSongsSeeAll ? browseHref(topSongsSeeAll) : null}
            className="mb-3.5 flex min-h-[22px] items-center type-title-2-emphasized max-md:mx-(--body-gutter)"
          />
          <ul className="grid grid-flow-col grid-rows-[repeat(4,max-content)] auto-cols-[270px] gap-x-2.5 gap-y-0 *:min-w-0 *:snap-start max-md:-my-[15px] max-md:px-(--body-gutter) max-md:py-[15px] max-md:scroll-px-(--body-gutter) max-md:overflow-x-auto max-md:overflow-y-hidden max-md:overscroll-x-none max-md:snap-x max-md:snap-mandatory max-md:scroll-smooth max-md:[scrollbar-width:none] max-md:[&::-webkit-scrollbar]:hidden md:auto-cols-[295px] lg:auto-cols-[310px] lg:gap-x-5 xl:auto-cols-[330px]">
            {tracks.map((track, i) => (
              <li key={track.videoId}>
                <TrackLockup item={trackItem(track)} onPlay={() => playList(tracks, i, { source })} />
              </li>
            ))}
          </ul>
        </section>
      </div>
      <ShelfArrows edges={edges} page={page} />
    </div>
  );
}
