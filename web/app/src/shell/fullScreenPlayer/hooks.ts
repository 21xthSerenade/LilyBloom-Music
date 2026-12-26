import { useEffect, useLayoutEffect, useRef, type RefObject } from 'react';
import type { FullScreenPhase } from '@/state/ui';
import {
  IDENTITY_TRANSFORM,
  OPEN_CLIP,
  artFlipTransform,
  getPillClipPath,
  readEasing,
  readMorphState,
  runAnim,
} from './morph';

interface MorphArgs {
  rootRef: RefObject<HTMLDivElement | null>;
  artFlyRef: RefObject<HTMLDivElement | null>;
  artSlotRef: RefObject<HTMLDivElement | null>;
  animsRef: RefObject<Animation[]>;
  hasOpenedRef: RefObject<boolean>;
  playingRef: RefObject<boolean>;
  fullScreenPhase: FullScreenPhase;
  setFullScreenPhase: (phase: FullScreenPhase) => void;
  finishCloseFullScreen: () => void;
  setSettled: (settled: boolean) => void;
  setBlurReady: (ready: boolean) => void;
}

export function useMorphTransition({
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
}: MorphArgs): void {
  useLayoutEffect(() => {
    const root = rootRef.current;
    const artFly = artFlyRef.current;
    if (!root) return;

    const cancelAnims = () => {
      for (const a of animsRef.current) a.cancel();
      animsRef.current = [];
    };

    const reducedMotion = window.matchMedia('(prefers-reduced-motion: reduce)').matches;

    const launchOpen = (fromClip: string, fromArt: string | null, fromOpacity = 1) => {
      hasOpenedRef.current = true;
      cancelAnims();
      root.style.clipPath = '';
      root.style.opacity = '';
      root.style.transform = '';
      root.style.borderRadius = '';
      root.style.transition = '';
      if (artFly) artFly.style.transform = '';
      if (!reducedMotion) {
        root.style.willChange = 'clip-path, opacity';
        const nextAnims: Animation[] = [];
        const clipAnim = runAnim(root, [{ clipPath: fromClip }, { clipPath: OPEN_CLIP }], {
          duration: 420,
          easing: 'cubic-bezier(0.22, 1, 0.36, 1)',
        });
        if (clipAnim) nextAnims.push(clipAnim);
        if (fromOpacity < 0.99) {
          const opacityAnim = runAnim(root, [{ opacity: fromOpacity }, { opacity: 1 }], {
            duration: 120,
            easing: 'ease-out',
          });
          if (opacityAnim) nextAnims.push(opacityAnim);
        }
        if (artFly && fromArt && fromArt !== IDENTITY_TRANSFORM) {
          artFly.style.willChange = 'transform';
          const artAnim = runAnim(artFly, [{ transform: fromArt }, { transform: IDENTITY_TRANSFORM }], {
            duration: 520,
            easing: readEasing('--spring-hero', 'cubic-bezier(0.22, 1, 0.36, 1)'),
          });
          if (artAnim) nextAnims.push(artAnim);
        }
        animsRef.current = nextAnims;
      }
      root.dataset.fsPhase = 'open';
      setFullScreenPhase('open');
    };

    if (fullScreenPhase === 'opening') {
      if (hasOpenedRef.current) {
        const cur = readMorphState(root, artFly, getPillClipPath());
        launchOpen(cur.clip, cur.art, cur.opacity);
        return;
      }

      const pillClip = getPillClipPath();
      const artFlip = reducedMotion ? null : artFlipTransform(artSlotRef.current, playingRef.current);

      root.dataset.fsPhase = 'entering';
      root.style.willChange = 'clip-path, opacity';
      root.style.clipPath = reducedMotion ? '' : pillClip;
      if (artFly && artFlip) {
        artFly.style.willChange = 'transform';
        artFly.style.transform = artFlip;
      }

      const raf = requestAnimationFrame(() => launchOpen(pillClip, artFlip));
      return () => cancelAnimationFrame(raf);
    }

    if (fullScreenPhase === 'open') {
      root.dataset.fsPhase = 'open';
      const settleTimer = setTimeout(() => {
        root.style.willChange = 'auto';
        if (artFly) artFly.style.willChange = 'auto';
        setSettled(true);
      }, reducedMotion ? 16 : 430);
      const blurTimer = setTimeout(() => {
        setBlurReady(true);
      }, reducedMotion ? 16 : 630);
      return () => {
        clearTimeout(settleTimer);
        clearTimeout(blurTimer);
      };
    }

    if (fullScreenPhase === 'closing') {
      const cur = readMorphState(root, artFly, OPEN_CLIP);
      cancelAnims();
      root.style.clipPath = '';
      root.style.transform = '';
      root.style.borderRadius = '';
      root.style.transition = '';
      if (artFly) artFly.style.transform = '';

      const pillClip = getPillClipPath();
      const artFlip = reducedMotion ? null : artFlipTransform(artSlotRef.current, playingRef.current);

      root.dataset.fsPhase = 'closing';
      if (!reducedMotion) {
        root.style.willChange = 'clip-path, transform, border-radius, opacity';
        const nextAnims: Animation[] = [];
        const clipAnim = runAnim(
          root,
          [
            { clipPath: cur.clip, transform: cur.transform, borderRadius: cur.borderRadius },
            { clipPath: pillClip, transform: IDENTITY_TRANSFORM, borderRadius: '0px' },
          ],
          {
            duration: 360,
            easing: 'cubic-bezier(0.32, 0.72, 0, 1)',
            fill: 'forwards',
          },
        );
        const opacityAnim = runAnim(root, [{ opacity: cur.opacity }, { opacity: 0 }], {
          duration: 140,
          delay: 280,
          easing: 'ease-out',
          fill: 'forwards',
        });
        if (clipAnim) nextAnims.push(clipAnim);
        if (opacityAnim) nextAnims.push(opacityAnim);
        if (artFly && artFlip) {
          artFly.style.willChange = 'transform';
          const artAnim = runAnim(artFly, [{ transform: cur.art }, { transform: artFlip }], {
            duration: 360,
            easing: readEasing('--spring-close', 'cubic-bezier(0.32, 0.72, 0, 1)'),
            fill: 'forwards',
          });
          if (artAnim) nextAnims.push(artAnim);
        }
        animsRef.current = nextAnims;
      }

      const timer = setTimeout(() => finishCloseFullScreen(), reducedMotion ? 16 : 430);
      return () => clearTimeout(timer);
    }
  }, [fullScreenPhase, setFullScreenPhase, finishCloseFullScreen]);

}

interface PanelFlipArgs {
  playerColRef: RefObject<HTMLElement | null>;
  prevPlayerLeftRef: RefObject<number | null>;
  settledPlayerLeftRef: RefObject<number | null>;
  video: boolean;
  showLyrics: boolean;
  showQueue: boolean;
}

export function usePanelFlip({
  playerColRef,
  prevPlayerLeftRef,
  settledPlayerLeftRef,
  video,
  showLyrics,
  showQueue,
}: PanelFlipArgs): void {
  useEffect(() => {
    const el = playerColRef.current;
    if (!el) return;
    const syncSettled = () => {
      settledPlayerLeftRef.current = !video ? el.getBoundingClientRect().left : null;
    };
    const ro = new ResizeObserver(syncSettled);
    ro.observe(el);
    return () => ro.disconnect();
  }, [video]);

  useLayoutEffect(() => {
    const el = playerColRef.current;
    const prevLeft = prevPlayerLeftRef.current ?? settledPlayerLeftRef.current;
    prevPlayerLeftRef.current = null;
    if (!el || prevLeft === null || video) {
      settledPlayerLeftRef.current = !video && el ? el.getBoundingClientRect().left : null;
      return;
    }
    if (window.matchMedia('(prefers-reduced-motion: reduce)').matches) {
      settledPlayerLeftRef.current = el.getBoundingClientRect().left;
      return;
    }

    const nextLeft = el.getBoundingClientRect().left;
    settledPlayerLeftRef.current = nextLeft;
    const dx = prevLeft - nextLeft;
    if (Math.abs(dx) < 1) return;

    el.style.willChange = 'transform';
    el.style.transition = 'none';
    el.style.transform = `translate3d(${dx.toFixed(2)}px, 0, 0)`;
    void el.offsetWidth;

    let settleTimer: ReturnType<typeof setTimeout> | null = null;
    const raf = requestAnimationFrame(() => {
      el.style.transition = 'transform 0.62s var(--spring-hero)';
      el.style.transform = 'translate3d(0px, 0px, 0px)';
      settleTimer = setTimeout(() => {
        el.style.willChange = 'auto';
        el.style.transition = '';
        el.style.transform = '';
        settledPlayerLeftRef.current = el.getBoundingClientRect().left;
      }, 660);
    });
    return () => {
      cancelAnimationFrame(raf);
      if (settleTimer) clearTimeout(settleTimer);
    };
  }, [showLyrics, showQueue, video]);
}

interface TopPullDownArgs {
  rootRef: RefObject<HTMLDivElement | null>;
  fullScreenPhase: FullScreenPhase;
  modalOpen: boolean;
  wake: () => void;
  setFullScreen: (open: boolean) => void;
}

export function useTopPullDown({
  rootRef,
  fullScreenPhase,
  modalOpen,
  wake,
  setFullScreen,
}: TopPullDownArgs): (e: React.PointerEvent<HTMLDivElement>) => void {
  const pullCleanupRef = useRef<(() => void) | null>(null);
  const pullSettleRef = useRef<ReturnType<typeof setTimeout> | null>(null);
  useEffect(
    () => () => {
      pullCleanupRef.current?.();
      if (pullSettleRef.current) clearTimeout(pullSettleRef.current);
    },
    [],
  );

  const handleTopPullDown = (e: React.PointerEvent<HTMLDivElement>) => {
    wake();
    const root = rootRef.current;
    if (!root || fullScreenPhase !== 'open' || modalOpen || e.button !== 0) return;

    const target = e.target as HTMLElement;
    const fromGrabber = Boolean(target.closest('[data-fs-grabber]'));
    if (!fromGrabber && (e.clientY > 128 || target.closest('button, a, input, [role="slider"]'))) return;

    pullCleanupRef.current?.();
    if (pullSettleRef.current) {
      clearTimeout(pullSettleRef.current);
      pullSettleRef.current = null;
    }
    const pointerId = e.pointerId;
    const startX = e.clientX;
    const startY = e.clientY;
    let lastY = startY;
    let lastTime = performance.now();
    let velocityY = 0;
    let dragging = false;

    const resetPullStyles = () => {
      root.style.transition = 'transform 0.32s var(--spring-soft), border-radius 0.32s ease-out';
      root.style.transform = 'translate3d(0px, 0px, 0px)';
      root.style.borderRadius = '0px';
      pullSettleRef.current = setTimeout(() => {
        pullSettleRef.current = null;
        if (rootRef.current) {
          rootRef.current.style.willChange = 'auto';
          rootRef.current.style.transition = '';
        }
      }, 340);
    };

    const onMove = (ev: PointerEvent) => {
      if (ev.pointerId !== pointerId) return;
      const dy = ev.clientY - startY;
      const dx = Math.abs(ev.clientX - startX);
      if (!dragging) {
        if (dy <= 6 || (!fromGrabber && dx > dy)) return;
        dragging = true;
        root.style.transition = 'none';
        root.style.willChange = 'transform, border-radius';
      }
      const now = performance.now();
      const dt = Math.max(1, now - lastTime);
      velocityY = (ev.clientY - lastY) / dt;
      lastY = ev.clientY;
      lastTime = now;

      const clamped = Math.max(0, dy);
      const progress = Math.min(1, clamped / 240);
      const offset = clamped * 0.55;
      const scale = 1 - progress * 0.035;
      const radius = progress * 24;
      root.style.transform = `translate3d(0px, ${offset.toFixed(1)}px, 0px) scale(${scale.toFixed(4)})`;
      root.style.borderRadius = `${radius.toFixed(1)}px`;
    };

    const cleanupListeners = () => {
      window.removeEventListener('pointermove', onMove);
      window.removeEventListener('pointerup', onEnd);
      window.removeEventListener('pointercancel', onCancel);
      pullCleanupRef.current = null;
    };

    const onCancel = (ev: PointerEvent) => {
      if (ev.pointerId !== pointerId) return;
      cleanupListeners();
      if (dragging) resetPullStyles();
    };

    const onEnd = (ev: PointerEvent) => {
      if (ev.pointerId !== pointerId) return;
      cleanupListeners();
      const dy = ev.clientY - startY;
      const dx = Math.abs(ev.clientX - startX);
      if (dragging) {
        if (dy >= 64 || (dy >= 28 && velocityY >= 0.35)) {
          setFullScreen(false);
        } else {
          resetPullStyles();
        }
        return;
      }
      if (fromGrabber && Math.abs(dy) < 6 && dx < 6) {
        setFullScreen(false);
      }
    };

    window.addEventListener('pointermove', onMove);
    window.addEventListener('pointerup', onEnd);
    window.addEventListener('pointercancel', onCancel);
    pullCleanupRef.current = cleanupListeners;
  };
  return handleTopPullDown;
}
