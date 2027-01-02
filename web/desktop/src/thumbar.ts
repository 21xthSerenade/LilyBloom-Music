import { nativeImage, nativeTheme, type BrowserWindow, type NativeImage, type ThumbarButton } from 'electron';
import { renderThumbarBitmap, THUMBAR_ICON_SIZE, type ThumbarGlyph } from './thumbarGlyphs';

export { renderThumbarBitmap, THUMBAR_ICON_SIZE, type ThumbarGlyph } from './thumbarGlyphs';

export type ThumbarAction = 'toggleShuffle' | 'previous' | 'togglePlay' | 'next' | 'cycleRepeat';
export type ThumbarRepeatMode = 'off' | 'all' | 'one';

export interface ThumbarPlaybackState {
  hasTrack: boolean;
  playing: boolean;
  hasNext: boolean;
  shuffle: boolean;
  repeat: ThumbarRepeatMode;
}

const RETRY_DELAYS_MS = [80, 180, 400, 800, 1500] as const;

const DEFAULT_STATE: ThumbarPlaybackState = {
  hasTrack: false,
  playing: false,
  hasNext: false,
  shuffle: false,
  repeat: 'off',
};

export function normalizeThumbarState(raw: unknown): ThumbarPlaybackState | null {
  if (!raw || typeof raw !== 'object') return null;
  const value = raw as Partial<ThumbarPlaybackState>;
  const repeat: ThumbarRepeatMode = value.repeat === 'one' || value.repeat === 'all' ? value.repeat : 'off';
  return {
    hasTrack: Boolean(value.hasTrack),
    playing: Boolean(value.playing),
    hasNext: Boolean(value.hasNext),
    shuffle: Boolean(value.shuffle),
    repeat,
  };
}

export function sameThumbarState(a: ThumbarPlaybackState, b: ThumbarPlaybackState): boolean {
  return (
    a.hasTrack === b.hasTrack &&
    a.playing === b.playing &&
    a.hasNext === b.hasNext &&
    a.shuffle === b.shuffle &&
    a.repeat === b.repeat
  );
}

const ALL_GLYPHS: readonly ThumbarGlyph[] = [
  'shuffleOff',
  'shuffleOn',
  'previous',
  'play',
  'pause',
  'next',
  'repeatOff',
  'repeatAll',
  'repeatOne',
];

function buildIconSet(darkBackground: boolean): Record<ThumbarGlyph, NativeImage> {
  const set = {} as Record<ThumbarGlyph, NativeImage>;
  for (const glyph of ALL_GLYPHS) {
    set[glyph] = nativeImage.createFromBitmap(renderThumbarBitmap(glyph, darkBackground), {
      width: THUMBAR_ICON_SIZE,
      height: THUMBAR_ICON_SIZE,
    });
  }
  return set;
}

export interface ThumbarController {
  attach(window: BrowserWindow): void;
  update(raw: unknown): void;
  apply(): void;
  dispose(): void;
}

/** Attaches Windows taskbar thumbnail hover controls. */
export function setUpThumbar(getWindow: () => BrowserWindow | null): ThumbarController {
  if (process.platform !== 'win32') {
    return { attach() {}, update() {}, apply() {}, dispose() {} };
  }

  let state: ThumbarPlaybackState = { ...DEFAULT_STATE };
  let darkIcons: Record<ThumbarGlyph, NativeImage> | null = null;
  let lightIcons: Record<ThumbarGlyph, NativeImage> | null = null;
  let retryTimer: ReturnType<typeof setTimeout> | null = null;

  const clearRetry = () => {
    if (retryTimer !== null) {
      clearTimeout(retryTimer);
      retryTimer = null;
    }
  };

  const iconsForTheme = () => {
    if (nativeTheme.shouldUseDarkColors) {
      darkIcons ??= buildIconSet(true);
      return darkIcons;
    }
    lightIcons ??= buildIconSet(false);
    return lightIcons;
  };

  const sendAction = (action: ThumbarAction) => {
    const win = getWindow();
    if (!win || win.isDestroyed()) return;
    win.webContents.send('lilybloom-playback:thumbar-action', action);
  };

  const repeatTooltip = (mode: ThumbarRepeatMode) =>
    mode === 'one' ? 'Repeat: One' : mode === 'all' ? 'Repeat: All' : 'Repeat: Off';

  const repeatGlyph = (mode: ThumbarRepeatMode): ThumbarGlyph =>
    mode === 'one' ? 'repeatOne' : mode === 'all' ? 'repeatAll' : 'repeatOff';

  const applyWithRetry = (attempt = 0) => {
    clearRetry();
    const win = getWindow();
    if (!win || win.isDestroyed() || !win.isVisible()) return;

    const icons = iconsForTheme();
    const buttons: ThumbarButton[] = [
      {
        tooltip: state.shuffle ? 'Shuffle: On' : 'Shuffle: Off',
        icon: state.shuffle ? icons.shuffleOn : icons.shuffleOff,
        click: () => sendAction('toggleShuffle'),
      },
      {
        tooltip: 'Previous',
        icon: icons.previous,
        ...(state.hasTrack ? {} : { flags: ['disabled'] }),
        click: () => sendAction('previous'),
      },
      {
        tooltip: state.playing ? 'Pause' : 'Play',
        icon: state.playing ? icons.pause : icons.play,
        ...(state.hasTrack ? {} : { flags: ['disabled'] }),
        click: () => sendAction('togglePlay'),
      },
      {
        tooltip: 'Next',
        icon: icons.next,
        ...(state.hasNext ? {} : { flags: ['disabled'] }),
        click: () => sendAction('next'),
      },
      {
        tooltip: repeatTooltip(state.repeat),
        icon: icons[repeatGlyph(state.repeat)],
        click: () => sendAction('cycleRepeat'),
      },
    ];

    const applied = win.setThumbarButtons(buttons);
    if (!applied && attempt < RETRY_DELAYS_MS.length) {
      retryTimer = setTimeout(() => applyWithRetry(attempt + 1), RETRY_DELAYS_MS[attempt]);
    }
  };

  const apply = () => applyWithRetry(0);
  const onThemeUpdated = () => apply();
  nativeTheme.on('updated', onThemeUpdated);

  return {
    attach(window) {
      window.on('show', apply);
      window.on('restore', apply);
    },
    update(raw) {
      const next = normalizeThumbarState(raw);
      if (!next || sameThumbarState(state, next)) return;
      state = next;
      apply();
    },
    apply,
    dispose() {
      clearRetry();
      nativeTheme.removeListener('updated', onThemeUpdated);
    },
  };
}
