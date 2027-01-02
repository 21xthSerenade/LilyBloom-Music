import { useEffect, useMemo, useState, type CSSProperties } from 'react';
import { useParams } from 'react-router';
import { BackButton } from '@/components/BackButton';
import { PlayIcon } from '@/components/icons/Transport';
import { MotionArtwork } from '@/components/music/MotionArtwork';
import { browseHref } from '@/components/music/links';
import { playList } from '@/components/music/play';
import { Shelves, TrackShelf } from '@/components/music/ShelfView';
import { LoadError, NeedsExtension } from '@/components/music/States';
import {
  requestAppleAccess,
  useAppleArtistArt,
  useUngrantedAppleOrigins,
} from '@/data/apple/artistArt';
import { resolveMotionPlacement } from '@/data/apple/motion';
import { useAppleSettings } from '@/data/apple/motionArt';
import { useArtistSignature } from '@/data/artistSignature';
import { metered, useReducedMotion } from '@/data/spotify/canvas';
import { useArtist, useYouTubeReady } from '@/data/music/queries';
import { useArtworkColor, type ArtworkColor } from '@/lib/artworkColor';
import { useArtistIconColor, useIsDarkTheme, usePageTint } from '@/lib/usePageTint';
import { ArtistSkeleton } from '@/skeletons/PageSkeletons';
import { useUi } from '@/state/ui';
import {
  LatestAndTopSongs,
  LatestReleaseCard,
  luminance,
  pickArtistIconColor,
  pickLatestRelease,
} from './artistPage/latestRelease';
import { AboutSignature, ArtistName } from './artistPage/signature';
export default function ArtistPage() {
  const id = decodeURIComponent(useParams().id ?? '');
  const { missing } = useYouTubeReady();
  const artist = useArtist(id);
  const apple = useAppleArtistArt(artist.data?.name);
  const signature = useArtistSignature(artist.data?.name);
  const heroColor = useArtworkColor(apple ? null : artist.data?.heroImage);
  const appleUngranted = useUngrantedAppleOrigins();
  const motionEnabled = useAppleSettings((s) => s.motion);
  const reducedMotion = useReducedMotion();
  const covered = useUi((s) => s.fullScreen);
  const isDarkTheme = useIsDarkTheme();
  const [motionAspect, setMotionAspect] = useState<number | null>(null);
  const [heroEl, setHeroEl] = useState<HTMLDivElement | null>(null);
  const [heroContainerSize, setHeroContainerSize] = useState<{ width: number; height: number }>({ width: 0, height: 0 });
  const [ytHeroSize, setYtHeroSize] = useState<{ url: string; width: number; height: number } | null>(null);
  const [appleHeroSize, setAppleHeroSize] = useState<{ url: string; width: number; height: number } | null>(null);
  const allowMotion = motionEnabled && !reducedMotion && !metered();

  useEffect(() => {
    if (!heroEl) return;
    const sync = () => {
      const rect = heroEl.getBoundingClientRect();
      setHeroContainerSize((prev) =>
        prev.width === rect.width && prev.height === rect.height ? prev : { width: rect.width, height: rect.height },
      );
    };
    sync();
    const ro = new ResizeObserver(sync);
    ro.observe(heroEl);
    return () => ro.disconnect();
  }, [heroEl]);

  const tint = useMemo<ArtworkColor | null>(
    () => (apple ? { background: apple.background, dark: luminance(apple.background) < 0.34 } : heroColor),
    [apple, heroColor],
  );
  const darkSurface = tint ? tint.dark : isDarkTheme;
  usePageTint(tint);
  useArtistIconColor(pickArtistIconColor(apple, isDarkTheme));

  if (missing) return <NeedsExtension />;
  if (artist.isError) return <LoadError error={artist.error} onRetry={() => void artist.refetch()} />;
  if (!artist.data) return <ArtistSkeleton />;

  const data = artist.data;
  const aboutSignature = apple?.logoUrl ? signature : null;
  const topSongs = { title: `${data.name}: Top Songs`, type: 'artist' as const, id: data.id };
  const latestRelease = pickLatestRelease(data.shelves);
  const ytMatch = data.heroImage && ytHeroSize?.url === data.heroImage ? ytHeroSize : null;
  const appleMatch = apple && appleHeroSize?.url === apple.heroUrl ? appleHeroSize : null;
  const activeMotion = Boolean(apple?.motion && allowMotion);
  const staticAspect = appleMatch
    ? appleMatch.width / appleMatch.height
    : apple
      ? apple.heroAspect
      : ytMatch
        ? ytMatch.width / ytMatch.height
        : null;
  const heroAspect =
    activeMotion && motionAspect && motionAspect >= 1.35
      ? motionAspect
      : !activeMotion && staticAspect && staticAspect >= 1.35
        ? staticAspect
        : 1165 / 604;

  const staticHeroStyle = (natural: { width: number; height: number } | null): CSSProperties => {
    const placement = natural
      ? resolveMotionPlacement({
          videoWidth: natural.width,
          videoHeight: natural.height,
          containerWidth: heroContainerSize.width,
          containerHeight: heroContainerSize.height,
          layout: 'apple-hero',
        })
      : null;
    if (placement?.preserveCenteredBox) {
      return {
        width: 'auto',
        height: '100%',
        maxWidth: 'none',
        aspectRatio: String(placement.naturalAspect),
        left: '50%',
        right: 'auto',
        transform: 'translateX(-50%)',
        objectFit: placement.objectFit,
        objectPosition: placement.objectPosition,
        maskImage: 'linear-gradient(90deg, transparent 0%, #000 18%, #000 82%, transparent 100%)',
        WebkitMaskImage: 'linear-gradient(90deg, transparent 0%, #000 18%, #000 82%, transparent 100%)',
      };
    }
    return {
      objectFit: placement?.objectFit ?? 'cover',
      objectPosition: placement?.objectPosition ?? '50% 22%',
    };
  };

  const ytHeroStyle = staticHeroStyle(ytMatch);
  const appleHeroStyle = staticHeroStyle(
    appleMatch ?? (apple ? { width: apple.heroAspect, height: 1 } : null),
  );

  return (
    <>
      <header
        className="relative w-full min-h-[340px] max-h-[min(704px,82vh)] overflow-hidden"
        style={{ aspectRatio: String(heroAspect) }}
      >
        <BackButton variant="overlay" className="absolute top-4 left-(--body-gutter) z-2" />
        <div ref={setHeroEl} className="relative size-full">
          {data.heroImage && (
            <img
              key={data.heroImage}
              ref={(img) => {
                if (img && img.complete && img.naturalWidth > 0) {
                  img.setAttribute('data-loaded', '');
                }
              }}
              className={`absolute inset-0 size-full opacity-0 transition-opacity duration-250 ease-in ${
                appleMatch ? 'opacity-0' : 'data-loaded:opacity-100'
              }`}
              style={ytHeroStyle}
              src={data.heroImage}
              alt=""
              referrerPolicy="no-referrer"
              loading="eager"
              decoding="async"
              draggable={false}
              onLoad={(e) => {
                const img = e.currentTarget;
                img.setAttribute('data-loaded', '');
                if (img.naturalWidth > 0 && img.naturalHeight > 0) {
                  setYtHeroSize({ url: data.heroImage!, width: img.naturalWidth, height: img.naturalHeight });
                }
              }}
            />
          )}
          {apple && (
            <img
              key={apple.heroUrl}
              ref={(img) => {
                if (img && img.complete && img.naturalWidth > 0) {
                  img.setAttribute('data-loaded', '');
                }
              }}
              className="absolute inset-0 size-full opacity-0 transition-opacity duration-400 ease-in data-loaded:opacity-100"
              style={appleHeroStyle}
              src={apple.heroUrl}
              alt=""
              referrerPolicy="no-referrer"
              decoding="async"
              draggable={false}
              onLoad={(e) => {
                const img = e.currentTarget;
                img.setAttribute('data-loaded', '');
                if (img.naturalWidth > 0 && img.naturalHeight > 0) {
                  setAppleHeroSize({ url: apple.heroUrl, width: img.naturalWidth, height: img.naturalHeight });
                }
              }}
            />
          )}
          {apple?.motion && allowMotion && (
            <MotionArtwork
              key={apple.motion.url}
              motion={apple.motion}
              layout="apple-hero"
              onNaturalAspect={setMotionAspect}
              className="absolute inset-0 size-full opacity-0 transition-opacity duration-600 ease-in data-ready:opacity-100"
              playing={!covered}
            />
          )}
        </div>
        <div
          className="pointer-events-none absolute inset-0 z-1 [backdrop-filter:blur(24px)] [mask-image:linear-gradient(90deg,#000_0%,#000_4%,transparent_16%)] max-sm:hidden"
          aria-hidden="true"
        />
        <div
          className="pointer-events-none absolute inset-0 z-1 bg-[linear-gradient(90deg,var(--page-tint,var(--pageBG))_0%,color-mix(in_srgb,var(--page-tint,var(--pageBG))_86%,transparent)_3%,color-mix(in_srgb,var(--page-tint,var(--pageBG))_48%,transparent)_8%,color-mix(in_srgb,var(--page-tint,var(--pageBG))_14%,transparent)_13%,transparent_18%)] max-sm:hidden"
          aria-hidden="true"
        />
        <div
          className="pointer-events-none absolute inset-0 z-1 bg-[linear-gradient(180deg,transparent_45%,color-mix(in_srgb,var(--page-tint,var(--pageBG))_70%,transparent)_80%,var(--page-tint,var(--pageBG))_100%)]"
          aria-hidden="true"
        />
        <div className="absolute inset-x-0 bottom-6 z-2 flex flex-col items-center gap-1.5 px-(--body-gutter) text-center">
          <ArtistName name={data.name} apple={apple} signature={signature} darkSurface={darkSurface} />
          {data.audience && <p className="type-callout-emphasized text-secondary">{data.audience}</p>}
          <button
            className="mt-2.5 grid size-14 place-items-center rounded-full bg-(--play-fill,var(--keyColorBG)) text-(--play-glyph,#fff) shadow-[0_2px_6px_-4px_#0006,inset_0_0_2px_#ffffff1a] disabled:opacity-40 enabled:hover:scale-[1.04]"
            style={
              apple
                ? ({
                    '--play-fill': apple.keyColor ?? (tint?.dark ? '#ffffff' : '#111111'),
                    '--play-glyph': apple.background,
                  } as CSSProperties)
                : undefined
            }
            aria-label={`Play ${data.name}`}
            disabled={!data.topSongs.length}
            onClick={() => playList(data.topSongs, 0, { source: topSongs })}
          >
            <PlayIcon size={26} />
          </button>
          {!apple && appleUngranted.length > 0 && (
            <div className="mt-3 flex items-center gap-2.5 rounded-pill bg-[#0000004d] py-1.5 pr-2 pl-3.5 type-callout text-[#ffffffcc] [backdrop-filter:blur(20px)_saturate(1.6)]">
              <span>Apple Music artist art needs the extension’s permission.</span>
              <button
                className="flex-none rounded-pill bg-[#ffffff26] px-2.5 py-1 type-callout-emphasized text-white hover:bg-[#ffffff40]"
                onClick={requestAppleAccess}
              >
                Allow
              </button>
            </div>
          )}
        </div>
      </header>

      {latestRelease && data.topSongs.length > 0 ? (
        <LatestAndTopSongs
          key={`${data.id}:${latestRelease.id}:${data.topSongs.length}`}
          latestRelease={latestRelease}
          tracks={data.topSongs}
          topSongsSeeAll={data.topSongsSeeAll}
          source={topSongs}
        />
      ) : (
        <>
          {latestRelease && (
            <div className="mx-(--body-gutter) pt-9">
              <LatestReleaseCard item={latestRelease} />
            </div>
          )}
          {data.topSongs.length > 0 && (
            <TrackShelf
              title="Top Songs"
              to={data.topSongsSeeAll ? browseHref(data.topSongsSeeAll) : null}
              tracks={data.topSongs}
              source={topSongs}
            />
          )}
        </>
      )}

      <Shelves shelves={data.shelves} />

      {(data.description || aboutSignature) && (
        <section
          className="mx-(--body-gutter) mt-3 mb-10 flex flex-col gap-6 md:flex-row md:items-center md:gap-10"
          aria-label={`About ${data.name}`}
        >
          <div className="min-w-0 md:max-w-[720px] md:flex-1">
            <h2 className="type-title-2-emphasized">About {data.name}</h2>
            {data.description && (
              <p className="mt-2 max-w-[720px] type-body-tall whitespace-pre-line text-secondary">{data.description}</p>
            )}
          </div>
          {aboutSignature && <AboutSignature signature={aboutSignature} name={data.name} darkSurface={darkSurface} />}
        </section>
      )}
    </>
  );
}
