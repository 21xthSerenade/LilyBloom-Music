import { Check, ChevronDown, Minus, Settings2 } from 'lucide-react';
import { useCallback, useEffect, useRef, useState, useSyncExternalStore } from 'react';
import { PillLoader } from '@/components/PillLoader';
import { desktop } from '@/desktop';
import { getBridge } from '@/extension/bridge';
import { Menu, MenuHeader, MenuItem, MenuSeparator } from '@/components/Menu';
import { onUngrantedChange, ungrantedOrigins } from '@/lyrics/http';
import type { SourceState } from '@/lyrics/repository';
import { enabledSources } from '@/lyrics/settings';
import { sourceById, type LyricsSourceId } from '@/lyrics/sources';
import { useLyricsUi } from '@/lyrics/useLyrics';
import { usePlayer } from '@/state/player';
import { KaraokeControl } from '../KaraokeControl';
import { LyricsSettings } from '../LyricsSettings';
export function useUngranted(): string[] {
  return useSyncExternalStore(onUngrantedChange, () => [...ungrantedOrigins].join(','), () => '')
    .split(',')
    .filter(Boolean);
}

const NO_STATES: Partial<Record<LyricsSourceId, SourceState>> = {};

/** The desktop window controls take the top 44px on Windows and Linux. */
const PANEL_TOP = desktop?.windowControls && desktop.platform !== 'darwin' ? 'top-11' : 'top-0';

/** The provider picker: which provider these lyrics are from. */
export function ProviderPicker({
  current,
  full,
  videoId: trackId,
  flushTop = false,
  singable,
}: {
  current: LyricsSourceId | null;
  full: boolean;
  videoId?: string;
  flushTop?: boolean;
  singable: boolean;
}) {
  const liveVideoId = usePlayer((s) => s.nowPlaying?.videoId ?? '');
  const videoId = trackId ?? liveVideoId;
  const states = useLyricsUi((s) => s.states[videoId]) ?? NO_STATES;
  const picked = useLyricsUi((s) => s.picked[videoId]);
  const pick = useLyricsUi((s) => s.pick);
  const [anchor, setAnchor] = useState<HTMLElement | null>(null);
  const [settings, setSettings] = useState(false);
  const close = useCallback(() => setAnchor(null), []);
  const label = current ? sourceById(current)?.label : 'Lyrics';

  return (
    <div
      className={
        full
          ? 'flex items-center justify-between pb-1 opacity-0 transition-opacity duration-200 group-hover/panel:opacity-100 focus-within:opacity-100'
          : `pointer-events-none absolute inset-x-0 ${flushTop ? 'top-2' : PANEL_TOP} z-10 flex justify-center px-4 pt-1.5`
      }
    >
      <div
        className={
          full
            ? 'contents'
            : 'liquid-glass relative flex items-center gap-1 rounded-pill p-1 opacity-0 scale-[0.98] transition-[opacity,scale] duration-200 ease-out group-hover/panel:pointer-events-auto group-hover/panel:opacity-100 group-hover/panel:scale-100 focus-within:pointer-events-auto focus-within:opacity-100 focus-within:scale-100'
        }
      >
        <button
          className="inline-flex h-7 items-center gap-1 rounded-pill px-2.5 type-callout-emphasized text-secondary transition-colors hover:bg-quinary hover:text-primary"
          aria-haspopup="menu"
          onClick={(e) => setAnchor(e.currentTarget)}
        >
          <span>{label}</span>
          <ChevronDown size={14} />
        </button>
        <KaraokeControl singable={singable} />
        <button
          className="grid size-7 place-items-center rounded-pill text-secondary transition-colors hover:bg-quinary hover:text-primary"
          aria-label="Lyric settings"
          onClick={() => setSettings(true)}
        >
          <Settings2 size={16} />
        </button>
        {anchor && (
          <Menu anchor={anchor} placement="below-start" onClose={close} label="Lyrics provider">
            <MenuItem checked={!picked} onSelect={() => (close(), pick(videoId, null))}>
              Best available
            </MenuItem>
            <MenuSeparator />
            <MenuHeader>Providers</MenuHeader>
            {enabledSources().map((id) => {
              const state = states[id];
              return (
                <MenuItem
                  key={id}
                  checked={picked === id}
                  trailing={
                    state === 'pending' ? (
                      <PillLoader size={13} />
                    ) : state === 'found' ? (
                      <Check size={13} />
                    ) : state === 'missing' ? (
                      <Minus size={13} />
                    ) : undefined
                  }
                  onSelect={() => (close(), pick(videoId, id))}
                >
                  {sourceById(id)?.label}
                </MenuItem>
              );
            })}
            <MenuSeparator />
            <MenuItem onSelect={() => (close(), setSettings(true))}>Lyric Settings…</MenuItem>
          </Menu>
        )}
        {settings && <LyricsSettings onClose={() => setSettings(false)} />}
      </div>
    </div>
  );
}

export function PermissionNotice({ origins }: { origins: string[] }) {
  const names = origins.map((o) => new URL(o).host.replace(/^www\./, ''));
  return (
    <div className="mx-4 my-1.5 flex items-center gap-2.5 rounded-[10px] bg-quinary px-2.5 py-2 type-callout text-secondary">
      <span>
        {names.slice(0, 2).join(', ')}
        {names.length > 2 ? ` and ${names.length - 2} more` : ''} need the extension’s permission.
      </span>
      <button
        className="flex-none type-callout-emphasized text-key"
        onClick={() => void getBridge()?.call('lyrics.requestPermissions', { origins })}
      >
        Allow
      </button>
    </div>
  );
}

/** The track's Spotify Canvas behind the lyrics, dimmed so they stay legible. */
export function CanvasBackdrop({ url }: { url: string }) {
  const video = useRef<HTMLVideoElement>(null);
  const [ready, setReady] = useState(false);
  const playing = usePlayer((s) => s.status === 'playing' || s.status === 'buffering');
  useEffect(() => setReady(false), [url]);
  useEffect(() => {
    const el = video.current;
    if (!el || !ready) return;
    if (playing) void el.play().catch(() => undefined);
    else el.pause();
  }, [playing, ready]);
  return (
    <video
      ref={video}
      key={url}
      className="absolute top-[-5%] left-[-5%] -z-1 size-[27.5%] origin-[0_0] scale-400 object-cover opacity-0 blur-[3px] transition-opacity duration-600 [mask-image:linear-gradient(to_bottom,rgb(0_0_0/1),rgb(0_0_0/0.85))] data-ready:opacity-85"
      data-ready={ready || undefined}
      src={url}
      muted
      loop
      playsInline
      preload="auto"
      aria-hidden="true"
      onCanPlay={() => setReady(true)}
      onError={() => setReady(false)}
    />
  );
}
