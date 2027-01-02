import { useEffect, useMemo, useRef, useState } from 'react';
import { createPortal } from 'react-dom';
import { useUpgrades } from '@/addons/upgrade';
import { config } from '@/config';
import { desktop } from '@/desktop';
import { getAudioPipelineRuntime, usePlayer } from '@/state/player';
import { useUi } from '@/state/ui';
import { buildAudioPipeline, calculateStageActivation } from './audioPipeline';
import {
  CYCLE_MS,
  STAGE_ICONS,
  drawSignalCanvas,
  useOutputDeviceLabel,
} from './audioPipelineDialog/signalCanvas';

function AudioPipelineModal() {
  const close = () => useUi.getState().setAudioPipelineOpen(false);
  const pushModalDepth = useUi((s) => s.pushModalDepth);
  const popModalDepth = useUi((s) => s.popModalDepth);

  const nowPlaying = usePlayer((s) => s.nowPlaying);
  const status = usePlayer((s) => s.status);
  const volume = usePlayer((s) => s.volume);
  const muted = usePlayer((s) => s.muted);
  const crossfadeSec = usePlayer((s) => s.crossfadeSec);
  const automix = usePlayer((s) => s.automix);
  const automixBars = usePlayer((s) => s.automixBars);
  const mixing = usePlayer((s) => s.mixing);
  const upgrading = useUpgrades((s) => !!nowPlaying && s.upgrading.includes(nowPlaying.videoId));

  const [runtime, setRuntime] = useState(() => getAudioPipelineRuntime());

  useEffect(() => {
    pushModalDepth();
    return () => popModalDepth();
  }, [pushModalDepth, popModalDepth]);

  useEffect(() => {
    setRuntime(getAudioPipelineRuntime());
    const id = window.setInterval(() => setRuntime(getAudioPipelineRuntime()), 500);
    return () => window.clearInterval(id);
  }, [nowPlaying?.videoId, status, mixing]);

  useEffect(() => {
    const onKey = (e: KeyboardEvent) => {
      if (e.key !== 'Escape') return;
      e.preventDefault();
      e.stopPropagation();
      close();
    };
    window.addEventListener('keydown', onKey, true);
    return () => window.removeEventListener('keydown', onKey, true);
  }, []);

  const outputDeviceLabel = useOutputDeviceLabel(true, runtime.sinkId);

  const model = useMemo(
    () =>
      buildAudioPipeline({
        nowPlaying,
        upgrading,
        runtime,
        volume,
        muted,
        crossfadeSec,
        automix,
        automixBars,
        mixing,
        outputDeviceLabel,
        platform: desktop?.platform ?? null,
        isDesktop: config.desktop,
      }),
    [nowPlaying, upgrading, runtime, volume, muted, crossfadeSec, automix, automixBars, mixing, outputDeviceLabel],
  );

  const hostRef = useRef<HTMLDivElement>(null);
  const canvasRef = useRef<HTMLCanvasElement>(null);
  const iconSlotRefs = useRef<Array<HTMLDivElement | null>>([]);
  const titleRefs = useRef<Array<HTMLSpanElement | null>>([]);
  const isPlaying = status === 'playing';
  const isPlayingRef = useRef(isPlaying);
  const stagesCountRef = useRef(model.stages.length);
  const measureRef = useRef<(() => void) | null>(null);
  const kickAnimRef = useRef<(() => void) | null>(null);
  isPlayingRef.current = isPlaying;
  stagesCountRef.current = model.stages.length;

  useEffect(() => {
    kickAnimRef.current?.();
  }, [isPlaying]);

  useEffect(() => {
    measureRef.current?.();
    if (!isPlayingRef.current) kickAnimRef.current?.();
  }, [model]);

  useEffect(() => {
    const host = hostRef.current;
    const canvas = canvasRef.current;
    if (!host || !canvas) return;

    const reducedMotion = window.matchMedia('(prefers-reduced-motion: reduce)').matches;

    let centersY: number[] = [];
    let hostW = 0;
    let hostH = 0;
    let phase = 0;
    let pulseAlpha = isPlayingRef.current && !reducedMotion ? 1 : 0;
    let lastTs = performance.now();
    let rafId = 0;

    const measure = () => {
      hostW = host.offsetWidth;
      hostH = host.offsetHeight;
      canvas.style.width = `${hostW}px`;
      canvas.style.height = `${hostH}px`;
      const count = stagesCountRef.current;
      const nextCenters: number[] = [];
      for (let i = 0; i < count; i++) {
        const el = iconSlotRefs.current[i];
        if (!el) continue;
        let top = 0;
        let cur: HTMLElement | null = el;
        while (cur && cur !== host) {
          top += cur.offsetTop;
          cur = cur.offsetParent as HTMLElement | null;
        }
        nextCenters.push(top + el.offsetHeight / 2);
      }
      centersY = nextCenters;
    };

    const renderFrame = (now: number) => {
      rafId = 0;
      const dt = Math.max(0, Math.min(100, now - lastTs));
      lastTs = now;

      const activeAnim = isPlayingRef.current && !reducedMotion;
      if (activeAnim) {
        phase = (phase + dt / CYCLE_MS) % 1;
        pulseAlpha = Math.min(1, pulseAlpha + dt / 450);
      } else {
        pulseAlpha = Math.max(0, pulseAlpha - dt / 320);
      }

      drawSignalCanvas(canvas, hostW, hostH, centersY, phase, pulseAlpha);

      const firstY = centersY[0] ?? 0;
      const lastY = centersY[centersY.length - 1] ?? 0;
      for (let i = 0; i < stagesCountRef.current; i++) {
        const act = calculateStageActivation(centersY[i] ?? 0, firstY, lastY, phase, pulseAlpha);
        const iconEl = iconSlotRefs.current[i];
        const titleEl = titleRefs.current[i];
        if (iconEl) iconEl.style.opacity = String(0.8 + 0.2 * act);
        if (titleEl) titleEl.style.color = `rgba(255, 255, 255, ${(0.65 + 0.32 * act).toFixed(3)})`;
      }

      if (activeAnim || pulseAlpha > 0.005) {
        rafId = requestAnimationFrame(renderFrame);
      }
    };

    const startIfNeeded = () => {
      if (rafId) return;
      lastTs = performance.now();
      rafId = requestAnimationFrame(renderFrame);
    };

    measureRef.current = measure;
    kickAnimRef.current = startIfNeeded;
    measure();
    const ro = new ResizeObserver(() => {
      measure();
      if (!rafId) startIfNeeded();
    });
    ro.observe(host);
    startIfNeeded();

    return () => {
      measureRef.current = null;
      kickAnimRef.current = null;
      if (rafId) cancelAnimationFrame(rafId);
      ro.disconnect();
    };
  }, []);

  const scrollWrapRef = useRef<HTMLDivElement>(null);
  const scrollRef = useRef<HTMLDivElement>(null);
  const dragRef = useRef<{ startY: number; startTop: number } | null>(null);
  const scrollTimerRef = useRef<number | null>(null);
  const [edgeActive, setEdgeActive] = useState(false);
  const [scrollingActive, setScrollingActive] = useState(false);
  const [draggingScroll, setDraggingScroll] = useState(false);
  const [scrollBox, setScrollBox] = useState({ top: 0, height: 0, content: 0 });

  useEffect(() => {
    const el = scrollRef.current;
    if (!el) return;
    const sync = () => {
      setScrollBox({ top: el.scrollTop, height: el.clientHeight, content: el.scrollHeight });
    };
    const onScroll = () => {
      sync();
      setScrollingActive(true);
      if (scrollTimerRef.current !== null) window.clearTimeout(scrollTimerRef.current);
      scrollTimerRef.current = window.setTimeout(() => {
        scrollTimerRef.current = null;
        setScrollingActive(false);
      }, 900);
    };
    sync();
    const ro = new ResizeObserver(sync);
    ro.observe(el);
    if (hostRef.current) ro.observe(hostRef.current);
    el.addEventListener('scroll', onScroll, { passive: true });
    return () => {
      if (scrollTimerRef.current !== null) window.clearTimeout(scrollTimerRef.current);
      el.removeEventListener('scroll', onScroll);
      ro.disconnect();
    };
  }, [model]);

  const maxScroll = Math.max(0, scrollBox.content - scrollBox.height);
  const trackPad = 16;
  const trackHeight = Math.max(0, scrollBox.height - trackPad);
  const thumbHeight =
    maxScroll > 0 && trackHeight > 0
      ? Math.min(52, Math.max(28, Math.round((scrollBox.height / scrollBox.content) * trackHeight)))
      : 0;
  const thumbTop = maxScroll > 0 && trackHeight > thumbHeight ? Math.round((scrollBox.top / maxScroll) * (trackHeight - thumbHeight)) : 0;
  const showPill = edgeActive || scrollingActive || draggingScroll;

  return createPortal(
    <div className="fixed inset-0 z-(--z-modal) grid place-items-center p-4">
      <div
        className="absolute inset-0 animate-fade bg-black/32 backdrop-blur-[10px] backdrop-saturate-[120%]"
        onPointerDown={close}
        aria-hidden="true"
      />
      <div
        className="relative flex w-[min(350px,calc(100vw-32px))] animate-zoom flex-col overflow-hidden rounded-[26px] border border-white/22 bg-[rgba(24,24,28,0.58)] bg-[linear-gradient(180deg,rgba(255,255,255,0.10)_0%,rgba(255,255,255,0.02)_38%,rgba(0,0,0,0.06)_100%)] text-white shadow-[inset_0_0.5px_0_rgba(255,255,255,0.35),0_24px_64px_rgba(0,0,0,0.52)] [backdrop-filter:blur(28px)_saturate(180%)]"
        role="dialog"
        aria-modal="true"
        aria-labelledby="audio-pipeline-title"
        aria-describedby="audio-pipeline-subtitle"
      >
        <div className="px-5 pt-4 pb-3 text-center">
          <h2 id="audio-pipeline-title" className="text-[17px] leading-[22px] font-bold tracking-[-0.01em] text-white">
            Audio Pipeline
          </h2>
          <p id="audio-pipeline-subtitle" className="mt-1 truncate text-[13px] leading-[18px] text-white/75">
            {model.subtitle}
          </p>
        </div>

        <div
          ref={scrollWrapRef}
          className="relative"
          onPointerMove={(e) => {
            const rect = e.currentTarget.getBoundingClientRect();
            setEdgeActive(rect.right - e.clientX <= 64);
          }}
          onPointerLeave={() => {
            if (!dragRef.current) setEdgeActive(false);
          }}
        >
          <div
            ref={scrollRef}
            className="max-h-[min(430px,calc(100vh-190px))] overflow-x-hidden overflow-y-auto overscroll-contain pt-2 pb-3 [scrollbar-width:none] [&::-webkit-scrollbar]:hidden"
          >
            <div ref={hostRef} className="relative overflow-hidden">
              <canvas ref={canvasRef} aria-hidden="true" className="pointer-events-none absolute top-0 left-0 z-0" />

              {model.stages.map((stage, idx) => {
                const Icon = STAGE_ICONS[stage.id];
                return (
                  <div key={stage.id} className="relative z-10">
                    <div className="relative flex items-start pr-4 pl-[54px]">
                      <div
                        ref={(el) => {
                          iconSlotRefs.current[idx] = el;
                        }}
                        className="pointer-events-none absolute top-0 left-4 flex size-6 items-center justify-center text-white"
                        style={{ opacity: 0.8 }}
                      >
                        <Icon className="size-[13px] stroke-[2]" aria-hidden="true" />
                      </div>

                      <div className="min-w-0 flex-1">
                        <div className="flex h-6 items-center">
                          <span
                            ref={(el) => {
                              titleRefs.current[idx] = el;
                            }}
                            className="text-[11px] font-semibold tracking-[0.06em] uppercase"
                            style={{ color: 'rgba(255, 255, 255, 0.65)' }}
                          >
                            {stage.title}
                          </span>
                        </div>

                        <div className="mt-1.5 flex flex-col gap-0.5">
                          {stage.rows.map((row) => (
                            <div key={row.label} className="flex items-baseline justify-between gap-3 py-[2px] text-[12px] leading-[17px]">
                              <span className="shrink-0 text-white/58">{row.label}</span>
                              <span
                                className={`min-w-0 text-right font-medium tabular-nums [overflow-wrap:anywhere] ${
                                  row.accent === 'good'
                                    ? 'text-emerald-300/95'
                                    : row.accent === 'muted'
                                      ? 'text-white/75'
                                      : 'text-white/95'
                                }`}
                              >
                                {row.value}
                              </span>
                            </div>
                          ))}
                        </div>
                      </div>
                    </div>

                    {idx < model.stages.length - 1 && <div className="my-3 mr-4 ml-[54px] h-px bg-white/12" />}
                  </div>
                );
              })}
            </div>
          </div>

          {maxScroll > 0 && thumbHeight > 0 && (
            <div
              aria-hidden="true"
              className={`absolute inset-y-2 right-1.5 z-20 flex w-2.5 justify-end transition-opacity duration-200 ${
                showPill ? 'pointer-events-auto opacity-100' : 'pointer-events-none opacity-0'
              }`}
              onPointerDown={(e) => {
                const el = scrollRef.current;
                if (!el) return;
                e.preventDefault();
                const trackRect = e.currentTarget.getBoundingClientRect();
                const localY = e.clientY - trackRect.top;
                if ((localY < thumbTop || localY > thumbTop + thumbHeight) && trackHeight > thumbHeight) {
                  const targetRatio = Math.max(0, Math.min(1, (localY - thumbHeight / 2) / (trackHeight - thumbHeight)));
                  el.scrollTop = targetRatio * maxScroll;
                }
                e.currentTarget.setPointerCapture(e.pointerId);
                dragRef.current = { startY: e.clientY, startTop: el.scrollTop };
                setDraggingScroll(true);
              }}
              onPointerMove={(e) => {
                const drag = dragRef.current;
                const el = scrollRef.current;
                if (!drag || !el || trackHeight <= thumbHeight) return;
                const deltaY = e.clientY - drag.startY;
                el.scrollTop = drag.startTop + (deltaY / (trackHeight - thumbHeight)) * maxScroll;
              }}
              onPointerUp={(e) => {
                dragRef.current = null;
                setDraggingScroll(false);
                if (e.currentTarget.hasPointerCapture(e.pointerId)) {
                  e.currentTarget.releasePointerCapture(e.pointerId);
                }
                const wrap = scrollWrapRef.current;
                if (wrap) {
                  const rect = wrap.getBoundingClientRect();
                  setEdgeActive(e.clientX >= rect.left && e.clientX <= rect.right && rect.right - e.clientX <= 64);
                }
              }}
              onPointerCancel={() => {
                dragRef.current = null;
                setDraggingScroll(false);
                setEdgeActive(false);
              }}
            >
              <div
                className={`self-start shrink-0 rounded-full shadow-[0_1px_4px_rgba(0,0,0,0.28)] transition-[width,background-color] duration-150 ${
                  draggingScroll ? 'w-1.5 bg-white/55' : 'w-1.5 bg-white/32 hover:bg-white/48'
                }`}
                style={{ height: `${thumbHeight}px`, transform: `translateY(${thumbTop}px)` }}
              />
            </div>
          )}
        </div>

        <div className="h-px bg-white/16" />
        <button
          type="button"
          onClick={close}
          autoFocus
          className="w-full cursor-pointer py-3.5 text-[16px] leading-[22px] font-semibold text-white transition-colors hover:bg-white/8 focus-visible:bg-white/10 focus-visible:outline-none active:bg-white/12"
        >
          Done
        </button>
      </div>
    </div>,
    document.body,
  );
}

/** Mounted once in AppShell; renders only while open from miniplayer or FullScreenPlayer. */
export function AudioPipelineDialog() {
  const open = useUi((s) => s.audioPipelineOpen);
  if (!open) return null;
  return <AudioPipelineModal />;
}
