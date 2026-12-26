import { useEffect } from 'react';
import { MotionArtwork } from '@/components/music/MotionArtwork';
import { useTrackMotion } from '@/data/apple/motionArt';
import { useLyrics } from '@/lyrics/useLyrics';
import { preloadLyricFont } from '../LyricsPanel';

/** How long the pointer can rest before a playing music video hides its controls. */
export const IDLE_MS = 3000;

/** Measures the floating player pill so the lightweight backdrop bubble matches its exact. */
export function getPillClipPath(): string {
  const pill = document.querySelector<HTMLElement>('[data-player-pill]');
  if (!pill) return 'inset(calc(100% - 76px) 20px 20px 20px round 28px)';
  const r = pill.getBoundingClientRect();
  if (r.width === 0 || r.height === 0) return 'inset(calc(100% - 76px) 20px 20px 20px round 28px)';
  const top = Math.max(0, r.top);
  const right = Math.max(0, window.innerWidth - r.right);
  const bottom = Math.max(0, window.innerHeight - r.bottom);
  const left = Math.max(0, r.left);
  return `inset(${top}px ${right}px ${bottom}px ${left}px round ${Math.round(r.height / 2)}px)`;
}

export const OPEN_CLIP = 'inset(0px 0px 0px 0px round 0px)';

/** Computes the FLIP transform placing the cover directly over the pill thumbnail. */
export function artFlipTransform(slot: HTMLElement | null, isPlaying: boolean): string | null {
  if (!slot) return null;
  const pillArt = document.querySelector<HTMLElement>('[data-pill-artwork]');
  if (!pillArt) return null;
  const from = pillArt.getBoundingClientRect();
  const to = slot.getBoundingClientRect();
  if (from.width === 0 || from.height === 0 || to.width === 0 || to.height === 0) return null;
  const scale = isPlaying ? 1 : 0.92;
  const dx = from.left + from.width / 2 - (to.left + to.width / 2);
  const dy = from.top + from.height / 2 - (to.top + to.height / 2);
  const sx = from.width / (to.width * scale);
  const sy = from.height / (to.height * scale);
  return `translate3d(${dx.toFixed(2)}px, ${dy.toFixed(2)}px, 0) scale(${sx.toFixed(4)}, ${sy.toFixed(4)})`;
}

export const IDENTITY_TRANSFORM = 'translate3d(0px, 0px, 0px) scale(1, 1)';

const cachedEasings = new Map<string, string>();
export function readEasing(varName: string, fallback: string): string {
  let value = cachedEasings.get(varName);
  if (value !== undefined) return value;
  value = getComputedStyle(document.documentElement).getPropertyValue(varName).trim() || fallback;
  cachedEasings.set(varName, value);
  return value;
}

export function runAnim(
  el: HTMLElement,
  keyframes: Keyframe[],
  options: KeyframeAnimationOptions,
  fallbackEasing = 'cubic-bezier(0.22, 1, 0.36, 1)',
): Animation | null {
  if (typeof el.animate !== 'function') return null;
  try {
    return el.animate(keyframes, options);
  } catch {
    return el.animate(keyframes, { ...options, easing: fallbackEasing });
  }
}

export function readMorphState(root: HTMLElement, artFly: HTMLElement | null, fallbackClip: string) {
  const csRoot = getComputedStyle(root);
  const clip =
    csRoot.clipPath && csRoot.clipPath !== 'none' && csRoot.clipPath !== 'inset(0px)' ? csRoot.clipPath : fallbackClip;
  const parsedOpacity = Number.parseFloat(csRoot.opacity);
  const opacity = Number.isFinite(parsedOpacity) ? parsedOpacity : 1;
  const transform = csRoot.transform && csRoot.transform !== 'none' ? csRoot.transform : IDENTITY_TRANSFORM;
  const borderRadius = csRoot.borderRadius && csRoot.borderRadius !== '0px' ? csRoot.borderRadius : '0px';
  const csArt = artFly ? getComputedStyle(artFly).transform : null;
  const art = csArt && csArt !== 'none' ? csArt : IDENTITY_TRANSFORM;
  return { clip, opacity, transform, borderRadius, art };
}

export function LyricsPrewarmer() {
  useLyrics();
  useEffect(() => {
    void preloadLyricFont();
  }, []);
  return null;
}

export function DeferredMotionArtwork({
  title,
  artist,
  album,
  playing,
}: {
  title: string | undefined;
  artist: string | undefined;
  album: string | undefined;
  playing: boolean;
}) {
  const motion = useTrackMotion(title, artist, album);
  if (!motion) return null;
  return (
    <MotionArtwork
      key={motion.url}
      motion={motion}
      className="absolute inset-0 size-full rounded-[inherit] object-cover opacity-0 transition-opacity duration-600 ease-in data-ready:opacity-100"
      playing={playing}
    />
  );
}

/** The full-screen player (report ┬º7): the artwork on the left with the track's names. */
