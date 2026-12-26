import { useCallback, useEffect, useRef, useState } from 'react';
import {
  BackwardIcon,
  ForwardIcon,
  PlayPauseIcon,
  RepeatIcon,
  RepeatOneIcon,
  ShuffleIcon,
} from '@/components/icons/Transport';
import { PillLoader } from '@/components/PillLoader';
import { desktop } from '@/desktop';
import { usePlayer } from '@/state/player';
import { MixWindowHighlight } from '../NerdStats';
import { QualityBadge } from '../QualityBadge';
import { useScrubber } from '../useScrubber';

/** Full screen, backed by the OS window when running in the desktop app (so it remembers. */
export function useWindowFullScreen(open: boolean): { maximized: boolean; fullscreen: boolean; toggle: () => void } {
  const [maximized, setMaximized] = useState(false);
  const [fullscreen, setFullscreen] = useState(() =>
    desktop?.window ? false : document.fullscreenElement !== null,
  );
  const entered = useRef(false);
  useEffect(() => {
    if (!desktop?.window) return;
    let cancelled = false;
    void desktop.window.state().then((s) => {
      if (cancelled) return;
      setMaximized(s.maximized);
      setFullscreen(s.fullscreen);
    });
    const off = desktop.window.onStateChange?.((s) => {
      setMaximized(s.maximized);
      setFullscreen(s.fullscreen);
    });
    return () => {
      cancelled = true;
      off?.();
    };
  }, []);
  useEffect(() => {
    if (desktop?.window) return;
    const onChange = () => setFullscreen(document.fullscreenElement !== null);
    document.addEventListener('fullscreenchange', onChange);
    return () => document.removeEventListener('fullscreenchange', onChange);
  }, []);
  const toggle = useCallback(() => {
    if (desktop?.window) {
      if (!fullscreen) entered.current = true;
      void desktop.window.setFullScreen(!fullscreen);
    } else if (fullscreen) {
      void document.exitFullscreen();
    } else {
      void document.documentElement.requestFullscreen().then(() => (entered.current = true), () => undefined);
    }
  }, [fullscreen]);
  useEffect(() => {
    if (open) return;
    if (desktop?.window && entered.current) void desktop.window.setFullScreen(false);
    else if (!desktop?.window && document.fullscreenElement) void document.exitFullscreen();
  }, [open]);
  useEffect(() => {
    return () => {
      if (desktop?.window && entered.current) void desktop.window.setFullScreen(false);
      else if (!desktop?.window && document.fullscreenElement) void document.exitFullscreen();
    };
  }, []);
  useEffect(() => {
    if (!desktop?.window) return;
    const win = desktop.window;
    const onKey = (event: KeyboardEvent) => {
      if (event.key !== 'Escape' || !entered.current) return;
      void win.setFullScreen(false);
    };
    window.addEventListener('keydown', onKey);
    return () => window.removeEventListener('keydown', onKey);
  }, []);
  return { maximized, fullscreen, toggle };
}

/** The seek line under the track's names: thicker on hover. */
export function Scrubber({ paused = false }: { paused?: boolean }) {
  const { bar, elapsed, remaining, mixLabel, dragging, handlers } = useScrubber(paused);
  return (
    <div className="group/scrub" data-dragging={dragging || undefined}>
      <div className="group/hit flex h-4 cursor-pointer touch-none items-center" {...handlers}>
        <div
          className="relative h-1 flex-1 overflow-hidden rounded-pill bg-quaternary transition-[height] duration-120 ease-in group-hover/hit:h-2 group-data-dragging/scrub:h-2"
          aria-hidden="true"
        >
          <MixWindowHighlight />
          <div
            ref={bar}
            className="relative size-full origin-left [transform:scaleX(0)] bg-secondary transition-[background-color] duration-120 ease-in group-hover/hit:bg-primary group-data-dragging/scrub:bg-primary"
          />
        </div>
      </div>
      <div className="relative mt-0.5 flex justify-between type-[500_11px/14px] tabular-nums text-tertiary">
        <span ref={elapsed} />
        <span className="pointer-events-none absolute inset-x-0 flex justify-center">
          <QualityBadge />
        </span>
        <span ref={mixLabel} className="pointer-events-none absolute inset-x-0 text-center text-secondary opacity-0" aria-hidden="true">
          Mixing
        </span>
        <span ref={remaining} />
      </div>
    </div>
  );
}

const transportButton =
  'grid place-items-center rounded-full transition-[background-color,scale] duration-100 ease-in enabled:hover:bg-quinary enabled:active:scale-90 disabled:opacity-40';
export const toggle = `${transportButton} size-9 text-tertiary aria-pressed:text-primary`;
const skip = `${transportButton} size-12 text-primary`;

/** Shuffle, previous, play/pause, next, repeat. */
export function Transport() {
  const hasTrack = usePlayer((s) => s.nowPlaying !== null);
  const playing = usePlayer((s) => s.status === 'playing');
  const loading = usePlayer((s) => s.status === 'loading' || s.status === 'buffering');
  const hasNext = usePlayer((s) => s.index + 1 < s.queue.length || s.repeat !== 'off' || (s.autoplay && s.index >= 0));
  const shuffle = usePlayer((s) => s.shuffle);
  const repeat = usePlayer((s) => s.repeat);
  const prevPulse = usePlayer((s) => s.prevPulse);
  const nextPulse = usePlayer((s) => s.nextPulse);
  const [shufflePulse, setShufflePulse] = useState(0);
  const [repeatPulse, setRepeatPulse] = useState(0);
  const { togglePlay, next, previous, toggleShuffle, cycleRepeat } = usePlayer.getState();

  return (
    <div className="flex h-13 w-full items-center justify-between">
      <button
        className={toggle}
        aria-label="Shuffle"
        aria-pressed={shuffle}
        onClick={() => (setShufflePulse((n) => n + 1), toggleShuffle())}
      >
        <ShuffleIcon size={30} pulse={shufflePulse} />
      </button>
      <button
        className={skip}
        disabled={!hasTrack}
        aria-label="Previous"
        onClick={previous}
      >
        <BackwardIcon size={40} pulse={prevPulse} />
      </button>
      <button
        className={`${transportButton} size-14 text-primary`}
        disabled={!hasTrack}
        aria-label={loading ? 'Loading' : playing ? 'Pause' : 'Play'}
        onClick={togglePlay}
      >
        {loading ? <PillLoader size={30} /> : <PlayPauseIcon playing={playing} size={48} />}
      </button>
      <button
        className={skip}
        disabled={!hasTrack || !hasNext}
        aria-label="Next"
        onClick={next}
      >
        <ForwardIcon size={40} pulse={nextPulse} />
      </button>
      <button
        className={toggle}
        aria-label={repeat === 'one' ? 'Repeat one' : repeat === 'all' ? 'Repeat all' : 'Repeat'}
        aria-pressed={repeat !== 'off'}
        onClick={() => (setRepeatPulse((n) => n + 1), cycleRepeat())}
      >
        {repeat === 'one' ? <RepeatOneIcon size={30} pulse={repeatPulse} /> : <RepeatIcon size={30} pulse={repeatPulse} />}
      </button>
    </div>
  );
}

export const chromeButton =
  'grid size-8 place-items-center rounded-full text-secondary transition-[background-color,color] duration-100 ease-in hover:bg-quinary hover:text-primary';
export const chrome = `absolute z-1 ${chromeButton}`;
export const artworkLayer = 'absolute inset-0 size-full rounded-[inherit] object-cover opacity-0 transition-opacity duration-300 ease-in';
