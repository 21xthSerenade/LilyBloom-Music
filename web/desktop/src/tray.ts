import { app, Menu, nativeImage, powerMonitor, Tray, type BrowserWindow } from 'electron';
import { join } from 'node:path';
import { FileStorage } from './storage';
import { configSet } from './configStore';

/** Closing the window can keep LilyBloom Music running in the system tray (the menu bar on. */

export interface DesktopSettings {
  closeToTray: boolean;
}

const DEFAULTS: DesktopSettings = { closeToTray: true };

let store: FileStorage | null = null;
function settingsStore(): FileStorage {
  store ??= new FileStorage(join(app.getPath('userData'), 'lilybloom-desktop.json'));
  return store;
}

export async function desktopSettings(): Promise<DesktopSettings> {
  const stored = (await settingsStore().get('settings')).settings as Partial<DesktopSettings> | undefined;
  return { ...DEFAULTS, ...stored };
}

let current: DesktopSettings = { ...DEFAULTS };
/** The settings as last read, for the window's close handler (which can't wait). */
export const settingsNow = () => current;

export function flushDesktopSettings(): void {
  store?.flush();
}

let tray: Tray | null = null;
let quitting = false;

/** Set once the app is really quitting, so the close handler lets the window go. */
export const isQuitting = () => quitting;
const letGo = () => {
  quitting = true;
};
app.on('before-quit', letGo);
app.whenReady().then(() => powerMonitor.on('shutdown', letGo));
export const onSessionEnd = letGo;

/** tray.png, with tray@2x.png and tray@3x.png picked up for high-density screens. */
const trayImage = () => nativeImage.createFromPath(join(__dirname, '..', 'build', 'tray.png'));

function showWindow(window: BrowserWindow | null, create: () => void): void {
  if (!window || window.isDestroyed()) return create();
  if (window.isMinimized()) window.restore();
  window.show();
  window.focus();
}

function buildTray(getWindow: () => BrowserWindow | null, create: () => void): Tray {
  const icon = new Tray(trayImage());
  icon.setToolTip('LilyBloom Music');
  icon.setContextMenu(
    Menu.buildFromTemplate([
      { label: 'Show LilyBloom Music', click: () => showWindow(getWindow(), create) },
      { type: 'separator' },
      { label: 'Quit LilyBloom Music', click: () => app.quit() },
    ]),
  );
  icon.on('click', () => showWindow(getWindow(), create));
  return icon;
}

function syncTray(getWindow: () => BrowserWindow | null, create: () => void): void {
  if (current.closeToTray && !tray) tray = buildTray(getWindow, create);
  if (!current.closeToTray && tray) {
    tray.destroy();
    tray = null;
  }
}

/** Reads the settings, puts up the tray icon if they ask for it. */
export async function setUpTray(
  getWindow: () => BrowserWindow | null,
  create: () => void,
): Promise<(change: Partial<DesktopSettings>) => Promise<DesktopSettings>> {
  current = await desktopSettings();
  syncTray(getWindow, create);
  return async (change) => {
    current = { ...current, ...(typeof change.closeToTray === 'boolean' && { closeToTray: change.closeToTray }) };
    await settingsStore().set({ settings: current });
    configSet({ desktop: current });
    syncTray(getWindow, create);
    return current;
  };
}

/** The window's close: hidden instead when the tray keeps the app running. */
export function closeToTray(window: BrowserWindow, event: Electron.Event): void {
  if (quitting || !current.closeToTray || !tray) return;
  event.preventDefault();
  window.hide();
  void (async () => {
    const seen = (await settingsStore().get('trayHintShown')).trayHintShown === true;
    if (seen || process.platform !== 'win32' || !tray) return;
    tray.displayBalloon({
      iconType: 'info',
      title: 'LilyBloom Music is still running',
      content: 'Music keeps playing. Click the tray icon to bring LilyBloom Music back, or right-click it to quit.',
    });
    await settingsStore().set({ trayHintShown: true });
  })();
}
