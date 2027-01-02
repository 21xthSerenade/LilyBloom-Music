import '@uimaxbai/am-lyrics/am-lyrics.js';
import { Languages, Speech } from 'lucide-react';
import { useEffect, useRef, useState } from 'react';
import { LyricClock } from '@/lyrics/clock';
import { useIsDarkTheme } from '@/lib/usePageTint';
import { useKaraoke } from '@/playback/karaoke/store';
import { getAudio, getPlayhead, usePlayer } from '@/state/player';

type AmLyricsElement = HTMLElement & {
  currentTime: number;
  ttml?: string;
  interpolate: boolean;
  autoScroll: boolean;
  noBlur: boolean;
  highlightColor: string;
  fontFamily?: string;
  showRomanization: boolean;
  showTranslation: boolean;
  toggleRomanization: () => Promise<void>;
  toggleTranslation: () => Promise<void>;
  updateComplete?: Promise<unknown>;
};

/** am-lyrics' own footer offers to fetch from its own providers. */
const HIDE_FOOTER = '.lyrics-footer { visibility: hidden !important; pointer-events: none !important; }';

/** The side panel and the full-screen player carry the pronounce and translate controls in. */
const HIDE_HEADER =
  '.lyrics-header { visibility: hidden !important; pointer-events: none !important; }';

/** The phone's lyric typeface (@font-face in styles/global.css), then the app's. */
const LYRIC_FONT = "'LilyBloom Music SF Pro Display', 'DM Sans', system-ui, sans-serif";

let lyricFont: Promise<void> | null = null;
let lyricFontLoaded = false;
let sharedLyricSheet: CSSStyleSheet | null = null;

/** Suppresses every residual line blur (including .scroll-exiting) while `no-blur` is active during transitions. */
const NO_BLUR = ':host([no-blur]) .lyrics-line { filter: none !important; }';

function getLyricSheet(): CSSStyleSheet {
  if (!sharedLyricSheet) {
    sharedLyricSheet = new CSSStyleSheet();
    sharedLyricSheet.replaceSync(HIDE_FOOTER + HIDE_HEADER + FAR_LINES + LIGHT_THEME + FULL_SIZE + NO_BLUR);
  }
  return sharedLyricSheet;
}

/** Both weights, fetched once. am-lyrics measures its lines for the scroll and the wipe. */
export function preloadLyricFont(): Promise<void> {
  lyricFont ??= Promise.race([
    Promise.all([document.fonts.load(`700 28px ${LYRIC_FONT}`), document.fonts.load(`400 28px ${LYRIC_FONT}`)]),
    new Promise((resolve) => setTimeout(resolve, 1500)),
  ])
    .catch(() => undefined)
    .then(() => {
      lyricFontLoaded = true;
    });
  return lyricFont;
}

export function useLyricFont(): boolean {
  const [ready, setReady] = useState(lyricFontLoaded);
  useEffect(() => {
    if (!ready) void preloadLyricFont().then(() => setReady(true));
  }, [ready]);
  return ready;
}

/** am-lyrics fades the four lines either side of the current one (0.7, 0.58. */
const FAR_LINES =
  ':host(:not([data-light])) .lyrics-line:not(.active):not(.pre-active):not(.lyrics-activest):not(.post-active-line):not(.next-active-line)' +
  ':not(.prev-2):not(.prev-3):not(.next-2):not(.next-3):not(.lyrics-gap) { opacity: 0.46; }';

/** Crisp light-mode palette (#222225 active, #B8B8BC / --lyrics-inactive inactive) for. */
const LIGHT_THEME = `
  :host([data-light]) {
    --am-lyrics-highlight-color: #222225;
    --lyplus-lyrics-palette: #222225;
    --lyplus-text-primary: #222225;
    --lyplus-text-secondary: #8E8E93;
    --word-inactive-color: var(--lyrics-inactive, #B8B8BC);
    --am-lyrics-highlight-surface: rgba(34, 34, 37, 0.06);
  }
  :host([data-light]) .lyrics-line {
    opacity: 1 !important;
    color: var(--lyrics-inactive, #B8B8BC);
  }
  :host([data-light]) .lyrics-container:not(.is-unsynced) .lyrics-line:not(.active):not(.pre-active):not(.lyrics-gap) .lyrics-syllable.no-chars:not(.line-synced),
  :host([data-light]) .lyrics-container:not(.is-unsynced) .lyrics-line:not(.active):not(.pre-active):not(.lyrics-gap) .lyrics-syllable span.char {
    background-color: var(--lyrics-inactive, #B8B8BC) !important;
  }
  :host([data-light]) .lyrics-syllable.line-synced {
    opacity: 1 !important;
    color: var(--lyrics-inactive, #B8B8BC) !important;
  }
  :host([data-light]) .lyrics-line:is(.active, .pre-active) {
    opacity: 1 !important;
    color: #222225;
  }
  :host([data-light]) .lyrics-line:is(.active, .pre-active):not(.lyrics-gap) .lyrics-syllable.no-chars:not(.line-synced),
  :host([data-light]) .lyrics-line:is(.active, .pre-active):not(.lyrics-gap) .lyrics-syllable span.char {
    background-color: #8E8E93;
  }
  :host([data-light]) .lyrics-line:is(.active, .pre-active):not(.lyrics-gap) .lyrics-syllable.finished:not(.has-chars),
  :host([data-light]) .lyrics-line:is(.active, .pre-active):not(.lyrics-gap) .lyrics-syllable.finished span.char {
    background-color: #222225;
  }
  :host([data-light]) .lyrics-line:is(.active, .pre-active) .lyrics-syllable.line-synced {
    opacity: 1 !important;
    color: #222225 !important;
  }
  :host([data-light]) .lyrics-line:is(.active, .pre-active) .lyrics-syllable.line-synced span.char {
    background-image: none !important;
    background-color: #222225 !important;
  }
  :host([data-light]) .lyrics-line.active .char.native-motion[data-glow]:after {
    display: none !important;
  }
`;

/** The full-screen player's sizing (report §7): its line size. */
const FULL_SIZE =
  ':host([data-full]) .lyrics-container { --lyplus-font-size-base: var(--lilybloom-lyric-size, 34px);' +
  ' --am-lyrics-line-height: 1.2; --am-lyrics-line-spacing: calc(var(--lilybloom-lyric-size, 34px) * 0.7);' +
  ' --lyrics-scroll-padding-top: 30%; --am-lyrics-inline-padding: 0px; }';

/** am-lyrics, exactly as it is, fed our TTML and a steered clock (prompt §10.2). */
export function LyricsView({
  ttml,
  full,
  trackId,
  paused = false,
  noBlur = false,
  hasCanvas = false,
  darkSurface = false,
}: {
  ttml: string;
  full: boolean;
  trackId?: string;
  paused?: boolean;
  noBlur?: boolean;
  hasCanvas?: boolean;
  darkSurface?: boolean;
}) {
  const host = useRef<HTMLDivElement>(null);
  const element = useRef<AmLyricsElement | null>(null);
  const appliedTtml = useRef<string | null>(null);
  const deck = usePlayer((s) => s.deck);
  const status = usePlayer((s) => s.status);
  const mixing = usePlayer((s) => s.mixing);
  const liveVideoId = usePlayer((s) => s.nowPlaying?.videoId);
  const videoId = trackId ?? liveVideoId;
  const [elReady, setElReady] = useState(false);
  const [romanization, setRomanization] = useState(false);
  const [translation, setTranslation] = useState(false);
  const isDarkTheme = useIsDarkTheme();
  const isLightPanel = !full && !hasCanvas && !darkSurface && !isDarkTheme;

  useEffect(() => {
    const el = document.createElement('am-lyrics') as AmLyricsElement;
    const initialTtml = ttml;
    appliedTtml.current = initialTtml;
    el.ttml = initialTtml;
    el.interpolate = true;
    el.autoScroll = true;
    el.noBlur = noBlur;
    el.highlightColor = isLightPanel ? '#222225' : '#ffffff';
    el.fontFamily = LYRIC_FONT;
    el.className = 'block min-h-0 flex-1 overflow-hidden';
    el.toggleAttribute('data-full', full);
    el.toggleAttribute('data-light', isLightPanel);
    if (full) {
      el.style.opacity = '0';
      el.style.transform = 'translate3d(18px, 0, 0)';
    }
    const onLineClick = (event: Event) => {
      const timestamp = (event as CustomEvent<{ timestamp: number }>).detail?.timestamp;
      if (typeof timestamp === 'number') usePlayer.getState().seek(timestamp / 1000);
    };
    el.addEventListener('line-click', onLineClick);
    host.current?.append(el);
    element.current = el;
    const unmounted = new AbortController();
    let revealRaf = 0;
    const syncAndReveal = async () => {
      await Promise.resolve(el.updateComplete);
      await Promise.resolve(el.updateComplete);
      if (unmounted.signal.aborted) return;
      const root = el.shadowRoot;
      if (root) {
        const sheet = getLyricSheet();
        if (!root.adoptedStyleSheets.includes(sheet)) {
          root.adoptedStyleSheets = [...root.adoptedStyleSheets, sheet];
        }
        const scroller = root.querySelector('.lyrics-container');
        const target = host.current;
        if (full && scroller && target) {
          let lastFade = -1;
          const fade = () => {
            const px = Math.min(Math.round(scroller.scrollTop), 80);
            if (px === lastFade) return;
            lastFade = px;
            target.style.setProperty('--lyrics-top-fade', `${px}px`);
          };
          fade();
          scroller.addEventListener('scroll', fade, { passive: true, signal: unmounted.signal });
        }
      }
      if (unmounted.signal.aborted || appliedTtml.current !== initialTtml) return;
      const initialSec = getPlayhead()?.sec ?? getAudio()?.currentTime ?? 0;
      el.currentTime = Math.trunc(initialSec * 1000);
      setElReady(true);
      if (full) {
        revealRaf = requestAnimationFrame(() => {
          if (unmounted.signal.aborted) return;
          el.style.transition = 'opacity 0.24s ease-out, transform 0.36s var(--spring-soft)';
          el.style.opacity = '1';
          el.style.transform = 'translate3d(0px, 0px, 0px)';
        });
      }
    };
    void syncAndReveal();
    return () => {
      unmounted.abort();
      cancelAnimationFrame(revealRaf);
      el.removeEventListener('line-click', onLineClick);
      el.remove();
      element.current = null;
      appliedTtml.current = null;
      setElReady(false);
    };
    // Mounted once; a new provider's or track's TTML is handed over below.
    // eslint-disable-next-line react-hooks/exhaustive-deps
  }, []);

  useEffect(() => {
    const el = element.current;
    if (!el || appliedTtml.current === ttml) return;
    appliedTtml.current = ttml;
    let cancelled = false;
    setElReady(false);
    el.ttml = ttml;
    void (async () => {
      await Promise.resolve(el.updateComplete);
      await Promise.resolve(el.updateComplete);
      if (cancelled || element.current !== el) return;
      const ms = Math.trunc((getPlayhead()?.sec ?? getAudio()?.currentTime ?? 0) * 1000);
      if (el.currentTime === ms) el.currentTime = -1;
      el.currentTime = ms;
      setElReady(true);
    })();
    return () => {
      cancelled = true;
    };
  }, [ttml]);

  useEffect(() => {
    if (element.current) element.current.noBlur = noBlur;
  }, [noBlur]);

  useEffect(() => {
    const el = element.current;
    if (!el) return;
    el.toggleAttribute('data-light', isLightPanel);
    el.highlightColor = isLightPanel ? '#222225' : '#ffffff';
  }, [isLightPanel]);

  useEffect(() => {
    const el = element.current;
    if (!elReady || paused || !el) return;
    const audio = getAudio();
    if (!audio) {
      const held = getPlayhead();
      if (held) el.currentTime = Math.trunc(held.sec * 1000);
      return;
    }
    if (mixing) {
      const start = getPlayhead()?.sec ?? audio.currentTime;
      const clock = new LyricClock(start * 1000);
      let discontinuity = 0;
      let last = start;
      let frame = 0;
      const tick = () => {
        const now = performance.now();
        const sec = getPlayhead()?.sec ?? last;
        if (sec < last - 0.15 || sec > last + 1) discontinuity++;
        last = sec;
        el.currentTime = clock.frame(now, Math.trunc(sec * 1000), now, discontinuity);
        frame = requestAnimationFrame(tick);
      };
      frame = requestAnimationFrame(tick);
      return () => cancelAnimationFrame(frame);
    }
    const heardMs = () => Math.max(0, audio.currentTime - useKaraoke.getState().latencySec) * 1000;
    const clock = new LyricClock(heardMs());
    let discontinuity = 0;
    let frame = 0;
    const tick = () => {
      const now = performance.now();
      el.currentTime = clock.frame(now, Math.trunc(heardMs()), now, discontinuity);
      frame = requestAnimationFrame(tick);
    };
    const hold = () => {
      cancelAnimationFrame(frame);
      const ms = heardMs();
      clock.hold(ms, performance.now());
      el.currentTime = ms;
    };
    const resume = () => {
      cancelAnimationFrame(frame);
      clock.restart();
      frame = requestAnimationFrame(tick);
    };
    const onSeeking = () => {
      discontinuity++;
      if (audio.paused) hold();
    };
    audio.addEventListener('seeking', onSeeking);
    audio.addEventListener('seeked', onSeeking);
    audio.addEventListener('pause', hold);
    audio.addEventListener('play', resume);
    if (audio.paused) hold();
    else resume();
    return () => {
      cancelAnimationFrame(frame);
      audio.removeEventListener('seeking', onSeeking);
      audio.removeEventListener('seeked', onSeeking);
      audio.removeEventListener('pause', hold);
      audio.removeEventListener('play', resume);
    };
  }, [elReady, deck, videoId, ttml, mixing, paused, status]);

  const toggleRomanization = () => {
    const el = element.current;
    if (!el) return;
    void el.toggleRomanization();
    setRomanization(el.showRomanization);
  };
  const toggleTranslation = () => {
    const el = element.current;
    if (!el) return;
    void el.toggleTranslation();
    setTranslation(el.showTranslation);
  };

  return (
    <div className="relative flex min-h-0 flex-1">
      <div
        ref={host}
        className={
          full
            ? 'flex min-h-0 flex-1 [mask-image:linear-gradient(180deg,transparent,#000_var(--lyrics-top-fade,0px),#000_50%,transparent)]'
            : 'flex min-h-0 flex-1'
        }
      />
      <div className="liquid-glass pointer-events-none absolute bottom-4 left-1/2 z-10 flex -translate-x-1/2 items-center gap-1 rounded-pill p-1 opacity-0 scale-[0.98] transition-[opacity,scale] duration-200 ease-out group-hover/panel:pointer-events-auto group-hover/panel:opacity-100 group-hover/panel:scale-100 focus-within:pointer-events-auto focus-within:opacity-100 focus-within:scale-100">
        <button
          type="button"
          className={`grid size-9 place-items-center rounded-pill transition-[background-color,color,scale] active:scale-95 ${
            romanization ? 'bg-quinary text-primary' : 'text-secondary hover:bg-quinary hover:text-primary'
          }`}
          title="Pronounce"
          aria-label="Pronounce"
          aria-pressed={romanization}
          onClick={toggleRomanization}
        >
          <Speech size={17} />
        </button>
        <button
          type="button"
          className={`grid size-9 place-items-center rounded-pill transition-[background-color,color,scale] active:scale-95 ${
            translation ? 'bg-quinary text-primary' : 'text-secondary hover:bg-quinary hover:text-primary'
          }`}
          title="Translate"
          aria-label="Translate"
          aria-pressed={translation}
          onClick={toggleTranslation}
        >
          <Languages size={17} />
        </button>
      </div>
    </div>
  );
}
