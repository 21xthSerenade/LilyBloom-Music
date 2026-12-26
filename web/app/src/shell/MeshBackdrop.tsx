import { useEffect, useLayoutEffect, useRef, useState } from 'react';
import {
  cachedBackdropTrio,
  cachedMeshPalette,
  FALLBACK_TRIO,
  loadBackdropTrio,
  trioFromCells,
  type BackdropTrio,
} from '@/lib/meshPalette';
import {
  FADE_MS,
  FRAME_MS,
  cssBaseGradient,
  ensureSharedShader,
  initialTrioFor,
  useReducedMotion,
} from './meshBackdrop/renderer';
export { warmMeshBackdrop } from './meshBackdrop/renderer';
import { GlassyArtworkBackdrop } from './meshBackdrop/GlassyArtworkBackdrop';
export function MeshBackdrop({
  artworkUrl,
  playing,
  active = true,
  paused = false,
  variant = 'simple',
}: {
  artworkUrl: string | null;
  playing: boolean;
  /** Activates the WebGL shader and fades it in (defer until after expand settles). */
  active?: boolean;
  paused?: boolean;
  /** 'simple' (default animated WebGL colour mesh) or 'glassy' (full-bleed blurred album. */
  variant?: 'simple' | 'glassy';
}) {
  const glassy = variant === 'glassy';
  const shaderHostRef = useRef<HTMLDivElement>(null);
  const still = useReducedMotion();
  const animate = !glassy && active && playing && !still && !paused;
  const animateRef = useRef(animate);
  animateRef.current = animate;

  const [trio, setTrio] = useState<BackdropTrio>(() => initialTrioFor(artworkUrl));
  const [generation, setGeneration] = useState(0);
  const [shaderVisible, setShaderVisible] = useState(false);

  const initialTrio = initialTrioFor(artworkUrl);
  const state = useRef<{
    trioA: BackdropTrio;
    trioB: BackdropTrio;
    fadeStart: number;
    url: string | null;
    wake: () => void;
  }>({
    trioA: initialTrio,
    trioB: initialTrio,
    fadeStart: -Infinity,
    url: cachedBackdropTrio(artworkUrl) ? artworkUrl : null,
    wake: () => {},
  });

  useEffect(() => {
    if (glassy) return;
    if (!artworkUrl) {
      setTrio(FALLBACK_TRIO);
      return;
    }
    let live = true;
    const apply = (next: BackdropTrio) => {
      if (!live) return;
      setTrio(next);
      const s = state.current;
      if (s.url === artworkUrl && s.trioB === next) return;
      const hadTrack = s.url !== null;
      s.trioA = hadTrack ? s.trioB : next;
      s.trioB = next;
      s.url = artworkUrl;
      s.fadeStart = hadTrack ? performance.now() : -Infinity;
      s.wake();
    };
    const cached = cachedBackdropTrio(artworkUrl);
    if (cached) {
      apply(cached);
    } else {
      void loadBackdropTrio(artworkUrl)
        .then(apply)
        .catch(() => {
          if (live) apply(trioFromCells(cachedMeshPalette(artworkUrl)));
        });
    }
    return () => {
      live = false;
    };
  }, [artworkUrl, glassy]);

  useEffect(() => {
    if (animate) state.current.wake();
  }, [animate]);

  useLayoutEffect(() => {
    if (glassy || !active) {
      setShaderVisible(false);
      return;
    }
    const host = shaderHostRef.current;
    if (!host) return;
    const gpu = ensureSharedShader();
    if (!gpu) return;
    if (gpu.canvas.parentElement !== host) host.append(gpu.canvas);

    const w = host.clientWidth || window.innerWidth;
    const h = host.clientHeight || window.innerHeight;
    if (w > 0 && h > 0 && (w !== gpu.lastWidth || h !== gpu.lastHeight)) {
      gpu.renderer.resize(w, h);
      gpu.lastWidth = w;
      gpu.lastHeight = h;
    }

    const s = state.current;
    const initialMix = s.fadeStart === -Infinity ? 0 : Math.min(1, (performance.now() - s.fadeStart) / FADE_MS);
    gpu.renderer.draw(gpu.seconds, s.trioA, s.trioB, initialMix);

    let revealRaf = requestAnimationFrame(() => setShaderVisible(true));
    let frame = 0;
    let timer = 0;
    let last = performance.now();
    const tick = (now: number) => {
      frame = 0;
      if (document.hidden) return;
      const running = animateRef.current;
      if (running) gpu.seconds += Math.min(now - last, 100) / 1000;
      last = now;
      const rawFade = s.fadeStart === -Infinity ? 1 : Math.min(1, (now - s.fadeStart) / FADE_MS);
      const finishedFade = rawFade >= 1 && s.fadeStart !== -Infinity;
      const mixK = rawFade < 1 ? 1 - (1 - rawFade) ** 3 : 0;
      if (finishedFade) {
        s.trioA = s.trioB;
        s.fadeStart = -Infinity;
      }
      gpu.renderer.draw(gpu.seconds, s.trioA, s.trioB, mixK);
      if (running || rawFade < 1) {
        timer = window.setTimeout(
          () => {
            timer = 0;
            if (!document.hidden) frame = requestAnimationFrame(tick);
          },
          Math.max(0, now + FRAME_MS - 4 - performance.now()),
        );
      }
    };

    s.wake = () => {
      if (!frame && !timer && !document.hidden) {
        last = performance.now();
        frame = requestAnimationFrame(tick);
      }
    };

    const onVisibility = () => {
      if (!document.hidden && (animateRef.current || s.fadeStart !== -Infinity)) s.wake();
    };
    document.addEventListener('visibilitychange', onVisibility);

    const resized = new ResizeObserver((entries) => {
      const box = entries[0]?.contentRect;
      if (!box || box.width <= 0 || box.height <= 0) return;
      const rw = Math.round(box.width);
      const rh = Math.round(box.height);
      if (rw === gpu.lastWidth && rh === gpu.lastHeight) return;
      gpu.renderer.resize(rw, rh);
      gpu.lastWidth = rw;
      gpu.lastHeight = rh;
      gpu.renderer.draw(gpu.seconds, s.trioA, s.trioB, 0);
    });
    resized.observe(host);

    const lost = (e: Event) => {
      e.preventDefault();
      releaseSharedShader(gpu);
      setGeneration((g) => g + 1);
    };
    gpu.canvas.addEventListener('webglcontextlost', lost);
    if (animateRef.current) s.wake();

    return () => {
      cancelAnimationFrame(revealRaf);
      cancelAnimationFrame(frame);
      clearTimeout(timer);
      document.removeEventListener('visibilitychange', onVisibility);
      resized.disconnect();
      gpu.canvas.removeEventListener('webglcontextlost', lost);
      if (gpu.canvas.parentElement === host) gpu.canvas.remove();
      s.wake = () => {};
    };
  }, [active, generation]);

  if (glassy) {
    return (
      <div className="absolute inset-0 -z-1 overflow-hidden bg-[#121212]" aria-hidden="true">
        <GlassyArtworkBackdrop artworkUrl={artworkUrl} />
      </div>
    );
  }

  return (
    <div
      className="absolute inset-0 -z-1 overflow-hidden bg-[#121212]"
      style={{ background: cssBaseGradient(trio) }}
      aria-hidden="true"
    >
      <div
        ref={shaderHostRef}
        className={`absolute inset-0 transition-opacity duration-700 ease-out ${
          shaderVisible ? 'opacity-100' : 'opacity-0'
        }`}
      />
    </div>
  );
}

/** Blurred full-bleed album artwork backdrop matching Android's FullArtworkBlurBackdrop. */
