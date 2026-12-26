import { ChevronDown, Maximize, Minimize } from 'lucide-react';
import { useEffect, useRef, useState } from 'react';
import { useLocation } from 'react-router';
import { LyricsActiveIcon, LyricsIcon, UpNextIcon } from '@/components/icons/Transport';
import { ExplicitBadge } from '@/components/music/ExplicitBadge';
import { FavoriteButton } from '@/components/music/FavoriteButton';
import { TrackMenu } from '@/components/music/TrackMenu';
import { albumHref } from '@/components/music/links';
import { VideoSurface } from '@/components/music/VideoSurface';
import { highestArtwork, sizedArtwork } from '@/lib/artwork';
import { usePlayer } from '@/state/player';
import { useUi } from '@/state/ui';
import { desktop } from '@/desktop';
import { useHasVideo } from '@/state/video';
import { Credits, PageLink, pageLink } from './Lcd';
import { LyricsPanel } from './LyricsPanel';
import { MeshBackdrop } from './MeshBackdrop';
import { albumPageFor } from './nowPlayingLinks';
import { UpNext } from './UpNext';
import { NerdStats } from './NerdStats';
import { VideoQuality } from './VideoQuality';
import { VOLUME_LEAVE_GRACE_MS, VolumeControl } from './VolumeControl';
import {
  Scrubber,
  Transport,
  artworkLayer,
  chromeButton,
  toggle,
  useWindowFullScreen,
} from './fullScreenPlayer/controls';
import { DeferredMotionArtwork, IDLE_MS, LyricsPrewarmer } from './fullScreenPlayer/morph';
import { useMorphTransition, usePanelFlip, useTopPullDown } from './fullScreenPlayer/hooks';
export function FullScreenPlayer() {
  const nowPlaying = usePlayer((s) => s.nowPlaying);
  const track = usePlayer((s) => {
    const entry = s.queue[s.index]?.track;
    return entry && entry.videoId === s.nowPlaying?.videoId ? entry : null;
  });
  const { pathname } = useLocation();
  const openedAt = useRef(pathname);
  const playing = usePlayer((s) => s.status === 'playing' || s.status === 'buffering');
  const fullScreenPhase = useUi((s) => s.fullScreenPhase);
  const fullScreenTheme = useUi((s) => s.fullScreenTheme);
  const modalOpen = useUi((s) => s.modalDepth > 0);
  const panel = useUi((s) => s.fullScreenPanel);
  const setPanel = useUi((s) => s.setFullScreenPanel);
  const volumeRevealToken = useUi((s) => s.volumeRevealToken);
  const setFullScreen = useUi((s) => s.setFullScreen);
  const setFullScreenPhase = useUi((s) => s.setFullScreenPhase);
  const finishCloseFullScreen = useUi((s) => s.finishCloseFullScreen);
  const video = useHasVideo(nowPlaying?.videoId);
  const [idle, setIdle] = useState(false);
  const [volumeOpen, setVolumeOpen] = useState(false);
  const [settled, setSettled] = useState(false);
  const [blurReady, setBlurReady] = useState(false);
  const idleTimer = useRef<ReturnType<typeof setTimeout> | null>(null);
  const volumeHideTimer = useRef<ReturnType<typeof setTimeout> | null>(null);
  const { maximized: windowMaximized, fullscreen: windowFullScreen, toggle: toggleWindowFullScreen } = useWindowFullScreen(
    fullScreenPhase === 'open',
  );
  const close = useRef<HTMLButtonElement>(null);

  const rootRef = useRef<HTMLDivElement>(null);
  const playerColRef = useRef<HTMLElement>(null);
  const prevPlayerLeftRef = useRef<number | null>(null);
  const settledPlayerLeftRef = useRef<number | null>(null);
  const artSlotRef = useRef<HTMLDivElement>(null);
  const artFlyRef = useRef<HTMLDivElement>(null);
  const animsRef = useRef<Animation[]>([]);
  const hasOpenedRef = useRef(false);
  const playingRef = useRef(playing);
  playingRef.current = playing;

  useMorphTransition({
    rootRef,
    artFlyRef,
    artSlotRef,
    animsRef,
    hasOpenedRef,
    playingRef,
    fullScreenPhase,
    setFullScreenPhase,
    finishCloseFullScreen,
    setSettled,
    setBlurReady,
  });
  const wasModalOpenRef = useRef(false);
  useEffect(() => {
    if (modalOpen === wasModalOpenRef.current) return;
    wasModalOpenRef.current = modalOpen;
    const root = rootRef.current;
    if (!root || fullScreenPhase !== 'open') return;
    const transition = modalOpen
      ? 'transform 0.48s var(--spring-envelope), opacity 0.32s ease-out'
      : 'transform 0.42s var(--spring-soft), opacity 0.32s ease-out';
    const transform = modalOpen ? 'translate3d(0, 0, 0) scale(0.92)' : 'translate3d(0, 0, 0) scale(1)';
    const opacity = modalOpen ? '0.72' : '1';
    const radius = modalOpen ? '22px' : '0px';
    root.style.transition = transition;
    root.style.transform = transform;
    root.style.opacity = opacity;
    root.style.borderRadius = radius;
  }, [modalOpen, fullScreenPhase]);
  const showLyrics = panel === 'lyrics';
  const showQueue = panel === 'queue';
  const togglePanel = (p: 'lyrics' | 'queue') => {
    prevPlayerLeftRef.current = !video ? (playerColRef.current?.getBoundingClientRect().left ?? null) : null;
    setPanel(panel === p ? null : p);
  };

  usePanelFlip({ playerColRef, prevPlayerLeftRef, settledPlayerLeftRef, video, showLyrics, showQueue });

  useEffect(() => {
    if (!volumeRevealToken) return;
    wake();
    setVolumeOpen(true);
    if (volumeHideTimer.current) clearTimeout(volumeHideTimer.current);
    volumeHideTimer.current = setTimeout(() => {
      volumeHideTimer.current = null;
      setVolumeOpen(false);
    }, 1400);
  }, [volumeRevealToken]);

  useEffect(() => () => {
    if (volumeHideTimer.current) clearTimeout(volumeHideTimer.current);
  }, []);

  const wake = () => {
    setIdle(false);
    if (idleTimer.current) clearTimeout(idleTimer.current);
    idleTimer.current = setTimeout(() => setIdle(true), IDLE_MS);
  };
  useEffect(() => {
    wake();
    return () => {
      if (idleTimer.current) clearTimeout(idleTimer.current);
    };
  }, []);

  const openerRef = useRef<HTMLElement | null>(null);
  useEffect(() => {
    openerRef.current = document.activeElement as HTMLElement | null;
    return () => {
      openerRef.current?.focus({ preventScroll: true });
    };
  }, []);
  useEffect(() => {
    if (settled) close.current?.focus({ preventScroll: true });
  }, [settled]);

  useEffect(() => {
    if (pathname !== openedAt.current) setFullScreen(false);
  }, [pathname, setFullScreen]);

  const handleTopPullDown = useTopPullDown({ rootRef, fullScreenPhase, modalOpen, wake, setFullScreen });

  useEffect(() => {
    if (!nowPlaying) finishCloseFullScreen();
  }, [nowPlaying, finishCloseFullScreen]);

  if (!nowPlaying) return null;
  const { videoId, title, artist } = nowPlaying;
  const album = track?.album ?? null;
  const videoLyricsOpen = video && showLyrics;
  const column = (!video && showLyrics) || showQueue;
  const theater = video && !showQueue;
  const hidden = theater && playing && idle ? ' pointer-events-none opacity-0' : '';
  const glassy = fullScreenTheme === 'glassy' && !theater;
  const chromeStyle = glassy
    ? 'grid size-8 place-items-center rounded-full bg-white/10 text-secondary ring-1 ring-white/18 [backdrop-filter:blur(18px)_saturate(1.5)] shadow-[inset_0_1px_0_rgba(255,255,255,0.22)] transition-[background-color,color] duration-100 ease-in hover:bg-white/18 hover:text-primary'
    : chromeButton;
  const actionPillStyle = glassy
    ? 'grid size-8 flex-none place-items-center rounded-full bg-white/12 text-primary ring-1 ring-white/20 [backdrop-filter:blur(18px)_saturate(1.5)] shadow-[inset_0_1px_0_rgba(255,255,255,0.22)] hover:bg-white/20'
    : 'grid size-8 flex-none place-items-center rounded-full bg-quinary text-primary hover:bg-quaternary';
  const corner = `absolute z-3 ${chromeStyle} transition-[background-color,color,opacity,right] duration-300 ease-panel${hidden}`;
  const showWindowFullScreen =
    !(windowMaximized && !windowFullScreen) && (Boolean(desktop?.window) || document.fullscreenEnabled);

  const isClosing = fullScreenPhase === 'closing';

  return (
    <>
      {settled && <LyricsPrewarmer />}
      <div
        aria-hidden="true"
        className={`pointer-events-none fixed inset-0 z-[calc(var(--z-contextual-menus)-3)] bg-black transition-opacity ${
          modalOpen ? 'opacity-100 duration-150' : 'opacity-0 delay-350 duration-150'
        }`}
      />
      <div
        ref={rootRef}
        className={`fixed inset-0 z-[calc(var(--z-contextual-menus)-2)] isolate overflow-hidden text-primary [contain:strict] [transform:translate3d(0,0,0)] [--art:min(32vw,calc(100dvh-330px),720px)] max-md:[--art:min(84vw,calc(100dvh-330px),420px)]${isClosing ? ' pointer-events-none' : ''}${theater && playing && idle ? ' cursor-none' : ''}`}
        role="dialog"
        aria-modal="true"
        aria-label="Now Playing"
        data-full-screen
        data-paused={!playing || undefined}
        onPointerMove={wake}
        onPointerDown={handleTopPullDown}
        onKeyDown={wake}
      >
      <MeshBackdrop
        artworkUrl={nowPlaying.artworkUrl}
        playing={playing && !theater}
        active={settled && !theater}
        paused={isClosing}
        variant={fullScreenTheme}
      />
      {theater && (
        <div className="pointer-events-none absolute inset-0 animate-fade-in bg-black">
          <VideoSurface fit="contain" className="size-full" />
        </div>
      )}

      <button
        type="button"
        data-fs-grabber
        className={`group/grabber absolute top-0 left-1/2 z-2 flex h-9 w-28 -translate-x-1/2 touch-none cursor-grab items-start justify-center pt-2.5 transition-opacity duration-300 focus-visible:outline-none active:cursor-grabbing${hidden}`}
        aria-label="Minimize player"
        title="Slide down or click to minimize"
        onKeyDown={(e) => {
          if (e.key === 'Enter' || e.key === ' ') {
            e.preventDefault();
            setFullScreen(false);
          }
        }}
      >
        <span className="h-1 w-9 rounded-pill bg-white/30 transition-[width,background-color] duration-150 group-hover/grabber:w-11 group-hover/grabber:bg-white/55 group-focus-visible/grabber:bg-white/65" />
      </button>

      <button ref={close} data-fs-corner className={`${corner} top-4 left-5`} aria-label="Close" onClick={() => setFullScreen(false)}>
        <ChevronDown size={22} />
      </button>
      {video && (
        <div
          data-fs-corner
          className={`absolute top-[18px] z-3 transition-[opacity,right] duration-300 ease-panel${hidden}${
            showWindowFullScreen
              ? videoLyricsOpen
                ? ' right-15 sm:right-[400px]'
                : ' right-15'
              : videoLyricsOpen
                ? ' right-5 sm:right-[360px]'
                : ' right-5'
          }`}
        >
          <VideoQuality />
        </div>
      )}
      {showWindowFullScreen && (
        <button
          data-fs-corner
          className={`${corner} top-4 ${videoLyricsOpen ? 'right-5 sm:right-[360px]' : 'right-5'}`}
          aria-label={windowFullScreen ? 'Exit full screen' : 'Enter full screen'}
          onClick={toggleWindowFullScreen}
        >
          {windowFullScreen ? <Minimize size={18} /> : <Maximize size={18} />}
        </button>
      )}

      <div
        className={
          theater
            ? `absolute inset-x-0 bottom-0 flex justify-center bg-[linear-gradient(to_top,rgb(0_0_0/0.72),rgb(0_0_0/0.35)_55%,transparent)] px-6 pt-32 pb-16 transition-[opacity,padding] duration-300 ease-panel${hidden}${videoLyricsOpen ? ' sm:pe-[364px]' : ''}`
            : `grid h-full items-center justify-center gap-x-[clamp(48px,7vw,144px)] px-[clamp(24px,9vw,144px)] py-16 max-md:px-6 max-md:pb-18 ${
                column
                  ? 'grid-cols-[var(--art)_minmax(0,38vw)] max-md:grid-cols-[minmax(0,1fr)] max-md:grid-rows-[minmax(0,1fr)_auto] max-md:items-stretch max-md:gap-y-4'
                  : 'grid-cols-[var(--art)]'
              }`
        }
        data-lyrics={column || undefined}
      >
        <section
          ref={playerColRef}
          className={
            theater ? 'flex w-[min(720px,100%)] min-w-0 flex-col' : `flex w-(--art) min-w-0 flex-col${column ? ' max-md:order-2 max-md:w-full' : ''}`
          }
          aria-label="Player"
        >
          <div ref={artSlotRef} className={`w-(--art)${column ? ' max-md:hidden' : ''}${theater ? ' hidden' : ''}`}>
            <div ref={artFlyRef} className="origin-center">
              <div
                className={`relative w-(--art) rounded-[10px] shadow-[0_8px_32px_#00000040] transition-[scale] duration-450 ease-[cubic-bezier(0.34,1.3,0.64,1)] motion-reduce:transition-none${
                  video ? ' aspect-video overflow-hidden bg-black' : ' aspect-square'
                }${playing ? '' : ' scale-92'}`}
              >
                {nowPlaying.artworkUrl && (
                  <>
                    {blurReady && !isClosing && !video && (
                      <img
                        key={`glow-${nowPlaying.artworkUrl}`}
                        className={`${artworkLayer} -z-1 translate-y-2 scale-96 blur-[20px] saturate-200 data-loaded:opacity-40`}
                        src={sizedArtwork(nowPlaying.artworkUrl, 60)}
                        alt=""
                        referrerPolicy="no-referrer"
                        decoding="async"
                        onLoad={(e) => e.currentTarget.setAttribute('data-loaded', '')}
                      />
                    )}
                    <img
                      src={sizedArtwork(nowPlaying.artworkUrl, 34)}
                      alt=""
                      referrerPolicy="no-referrer"
                      className="absolute inset-0 size-full rounded-[inherit] object-cover"
                    />
                    <img
                      key={nowPlaying.artworkUrl}
                      ref={(img) => {
                        if (img && img.complete && img.naturalWidth > 0) img.setAttribute('data-loaded', '');
                      }}
                      className={`${artworkLayer} data-loaded:opacity-100`}
                      src={highestArtwork(nowPlaying.artworkUrl)}
                      alt=""
                      referrerPolicy="no-referrer"
                      decoding="async"
                      onLoad={(e) => e.currentTarget.setAttribute('data-loaded', '')}
                    />
                  </>
                )}
                {blurReady && !isClosing && !video && (
                  <DeferredMotionArtwork
                    title={nowPlaying.title}
                    artist={nowPlaying.artist}
                    album={track?.album?.name}
                    playing={playing}
                  />
                )}
                {video && !theater && <VideoSurface className="absolute inset-0" />}
              </div>
            </div>
          </div>

          <div data-fs-controls className="will-change-[transform,opacity]">
            <div className={`flex items-center gap-3${theater ? '' : ' mt-[clamp(20px,3.2vh,32px)]'}${column ? ' max-md:mt-0' : ''}`}>
            <div className="flex min-w-0 flex-1 flex-col gap-0.5">
              <div className="flex min-w-0 items-center">
                <PageLink
                  className={`min-w-0 max-w-full self-start truncate type-[600_17px/22px] ${pageLink}`}
                  href={albumHref(album?.id ?? null)}
                  resolve={() => albumPageFor(videoId, album, [title, artist].filter(Boolean).join(' '))}
                >
                  {title}
                </PageLink>
                {track?.explicit && <ExplicitBadge size={14} />}
              </div>
              <span className="truncate type-title-3 text-secondary">
                {artist && <Credits videoId={videoId} line={artist} artists={track?.artists ?? []} className={pageLink} />}
                {artist && album?.name && (
                  <span aria-hidden="true" className="mx-1 inline-block align-[-0.06em] text-[1.45em] font-semibold leading-none">
                    ·
                  </span>
                )}
                {album?.name && (
                  <PageLink
                    className={pageLink}
                    href={albumHref(album.id ?? null)}
                    resolve={() => albumPageFor(videoId, album, [title, artist].filter(Boolean).join(' '))}
                  >
                    {album.name}
                  </PageLink>
                )}
              </span>
              <NerdStats />
            </div>
            <FavoriteButton
              videoId={nowPlaying.videoId}
              className={actionPillStyle}
              size={18}
            />
            {track && (
              <TrackMenu
                track={track}
                className={actionPillStyle}
                placement="above-end"
                variant="now-playing"
              />
            )}
          </div>

            <div className="mt-3.5">
              <Scrubber paused={isClosing} />
            </div>
            <div className="mx-auto mt-[clamp(8px,1.6vh,16px)] w-[min(100%,315px)]">
              <Transport />
            </div>
          </div>
        </section>

        {!video && showLyrics && (
          <section
            data-fs-column
            className="flex min-h-0 self-stretch [contain:layout_style] md:pl-6"
            aria-label="Lyrics"
          >
            {settled && <LyricsPanel variant="full" deferMs={0} paused={isClosing} noBlur={!blurReady || isClosing} />}
          </section>
        )}
        {showQueue && (
          <section
            data-fs-column
            className={`flex min-h-0 flex-col self-stretch [contain:layout_style] [mask-image:linear-gradient(180deg,#000_calc(100%-80px),transparent)]${fullScreenPhase === 'open' ? ' animate-column-in' : ''}`}
            aria-label="Up Next"
          >
            <UpNext />
          </section>
        )}
      </div>

      {videoLyricsOpen && settled && (
        <aside
          data-fs-column
          className="absolute inset-y-0 right-0 z-2 flex w-[340px] animate-slide-in flex-col border-l border-white/14 bg-[#121216]/60 shadow-[-12px_0_40px_rgba(0,0,0,0.45)] [backdrop-filter:saturate(2)_blur(28px)] will-change-transform [contain:layout_style] max-sm:w-full"
          aria-label="Lyrics"
        >
          <LyricsPanel variant="panel" darkSurface deferMs={0} paused={isClosing} noBlur={!blurReady || isClosing} />
        </aside>
      )}

      <button
        data-fs-corner
        className={`${corner} bottom-5 left-5 aria-pressed:text-primary`}
        aria-label="Lyrics"
        aria-pressed={showLyrics}
        onClick={() => togglePanel('lyrics')}
      >
        {showLyrics ? <LyricsActiveIcon size={18} /> : <LyricsIcon size={18} />}
      </button>
      <div
        data-fs-corner
        className={`group/actions absolute bottom-5 z-3 flex items-center gap-1 [--volume-gap:36px] transition-[opacity,right] duration-300 ease-panel${hidden}${
          videoLyricsOpen ? ' right-5 sm:right-[360px]' : ' right-5'
        }`}
        data-volume-open={volumeOpen || undefined}
        onPointerEnter={() => {
          if (volumeHideTimer.current) {
            clearTimeout(volumeHideTimer.current);
            volumeHideTimer.current = null;
          }
        }}
        onPointerLeave={() => {
          if (volumeHideTimer.current) clearTimeout(volumeHideTimer.current);
          volumeHideTimer.current = setTimeout(() => {
            volumeHideTimer.current = null;
            setVolumeOpen(false);
          }, VOLUME_LEAVE_GRACE_MS);
        }}
        onBlur={(event) => {
          if (!event.currentTarget.contains(event.relatedTarget as Node | null)) setVolumeOpen(false);
        }}
      >
        <div className="relative">
          <VolumeControl
            open={volumeOpen}
            onOpen={() => {
              if (volumeHideTimer.current) {
                clearTimeout(volumeHideTimer.current);
                volumeHideTimer.current = null;
              }
              setVolumeOpen(true);
            }}
            className={chromeStyle}
            iconSize={18}
          />
        </div>
        <button
          className={`${chromeStyle} aria-pressed:text-primary`}
          aria-label="Up Next"
          aria-pressed={showQueue}
          onClick={() => togglePanel('queue')}
        >
          <UpNextIcon size={18} />
        </button>
      </div>
      </div>
    </>
  );
}
