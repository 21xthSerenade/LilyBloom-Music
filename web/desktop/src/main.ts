import { chromeUserAgent, EXTENSION_ORIGIN, extensionStorage, setTabsHost } from './browserShim';

import { app, BrowserWindow, ipcMain, net, protocol, session } from 'electron';
import { existsSync, statSync } from 'node:fs';
import { join, normalize, sep } from 'node:path';
import { pathToFileURL } from 'node:url';
import { errorResponse, isBridgeRequest, type BridgeEvent, type Capability } from '@lilybloom/shared/bridge';
import { handleAddonRequest, isAddonRequest, mediaScheme, serveAddonMedia } from './addons';
import * as discord from '../../extension/lib/discord';
import { createCookieWatcher, createDispatcher } from '../../extension/lib/dispatch';
import { LYRIC_ORIGINS } from '../../extension/lib/lyricHosts';
import { installRules } from '../../extension/lib/rules';
import { installEngine, type RequestContext } from './dnr';
import { releaseMemoryWhileHidden } from './memory';
import { closeToTray, flushDesktopSettings, onSessionEnd, settingsNow, setUpTray } from './tray';
import { setUpThumbar, type ThumbarController } from './thumbar';
import { ensureAppFolders } from './appPaths';
import { revealDownload, saveDownload } from './downloads';
import { configFlush, configGet, configSet } from './configStore';
import { playbackFlush, playbackGet, playbackSaveNow, playbackSet } from './playbackStore';
import { browserWindows, closeBrowserWindow, openBrowserWindow, openExternally, opensInApp } from './windows';


/** LilyBloom Music's desktop app: the web player (web/app's build) in a window. */

const APP_SCHEME = 'app';
const APP_ORIGIN = `${APP_SCHEME}://lilybloom`;
const DEV_ORIGIN = 'http:
const DEV = process.argv.includes('--dev');
const PAGE_ORIGIN = DEV ? DEV_ORIGIN : APP_ORIGIN;

const RENDERER_DIR = join(__dirname, '..', 'renderer');

protocol.registerSchemesAsPrivileged([
  {
    scheme: APP_SCHEME,
    privileges: { standard: true, secure: true, supportFetchAPI: true, corsEnabled: true, stream: true, codeCache: true },
  },
  mediaScheme,
]);

app.userAgentFallback = chromeUserAgent();

app.commandLine.appendSwitch('disable-renderer-backgrounding');
app.commandLine.appendSwitch('disable-backgrounding-occluded-windows');
app.commandLine.appendSwitch('disable-background-timer-throttling');

app.commandLine.appendSwitch('js-flags', '--expose-gc');

if (!app.requestSingleInstanceLock()) app.quit();

let mainWindow: BrowserWindow | null = null;
let thumbar: ThumbarController | null = null;

/** app://lilybloom/<path> → renderer/<path>; anything that isn't a file is the SPA's. */
function serveRenderer(): void {
  protocol.handle(APP_SCHEME, (request) => {
    const { pathname } = new URL(request.url);
    const relative = normalize(decodeURIComponent(pathname)).replace(/^[\\/]+/, '');
    let file = join(RENDERER_DIR, relative);
    if (!file.startsWith(RENDERER_DIR + sep) || !existsSync(file) || statSync(file).isDirectory()) {
      file = join(RENDERER_DIR, 'index.html');
    }
    return net.fetch(pathToFileURL(file).toString(), { bypassCustomProtocolHandlers: true });
  });
}

const appHost = () => new URL(PAGE_ORIGIN).hostname;

/** `scheme://host[:port]`. */
function originOf(url: string | undefined): string | null {
  try {
    const { protocol, host } = new URL(url ?? '');
    return `${protocol}//${host}`;
  } catch {
    return null;
  }
}

/** LilyBloom Music's Listen Together and presence API, on whichever server the user picked. */
const PARTY_PATH = /^\/(api\/(time|parties|presence|stats\/live)|ws\/parties)(\/|$)/;

function isPartyRequest(request: RequestContext): boolean {
  if (request.own || request.initiator !== appHost()) return false;
  try {
    return PARTY_PATH.test(new URL(request.url).pathname);
  } catch {
    return false;
  }
}

const LYRIC_HOSTS = new Set<string>(LYRIC_ORIGINS);

/** The page asking a lyric provider directly. */
function isLyricRequest(request: RequestContext): boolean {
  if (request.own || request.initiator !== appHost()) return false;
  try {
    return LYRIC_HOSTS.has(new URL(request.url).origin);
  } catch {
    return false;
  }
}

function deleteHeader(headers: Record<string, unknown>, name: string): void {
  for (const key of Object.keys(headers)) if (key.toLowerCase() === name) delete headers[key];
}

function installHeaderRules(): void {
  installEngine(session.defaultSession, {
    isAppContents: (id) => id !== undefined && mainWindow !== null && !mainWindow.isDestroyed() && mainWindow.webContents.id === id,
    appHost,
    extraRequestHeaders(request, headers) {
      if (isPartyRequest(request)) deleteHeader(headers, 'origin');
    },
    extraResponseHeaders(request, headers) {
      if (isLyricRequest(request)) {
        deleteHeader(headers, 'access-control-allow-origin');
        headers['Access-Control-Allow-Origin'] = ['*'];
        return;
      }
      if (!isPartyRequest(request) || request.resourceType === 'webSocket') return;
      deleteHeader(headers, 'access-control-allow-origin');
      headers['Access-Control-Allow-Origin'] = ['*'];
      headers['Access-Control-Allow-Methods'] = ['GET, POST, OPTIONS'];
      headers['Access-Control-Allow-Headers'] = ['Content-Type, Authorization'];
    },
  });
  void installRules([APP_ORIGIN, DEV_ORIGIN]);
}

const CAPABILITIES: Capability[] = [
  'yt',
  'yt.auth',
  'yt.stats',
  'addon',
  'lyrics',
  'spotify',
  ...(discord.AVAILABLE ? (['discord'] as const) : []),
];

function broadcast(event: BridgeEvent): void {
  if (mainWindow && !mainWindow.isDestroyed()) mainWindow.webContents.send('lilybloom-bridge:event', event);
}

const dispatch = createDispatcher({
  version: __BRIDGE_VERSION__,
  browser: 'chromium',
  capabilities: CAPABILITIES,
  broadcast,
});

/** Only the app's own page, at its own origin, talks to the bridge. */
function fromPage(event: { sender: Electron.WebContents; senderFrame?: Electron.WebFrameMain | null }): boolean {
  if (!mainWindow || event.sender !== mainWindow.webContents) return false;
  return originOf(event.senderFrame?.url) === PAGE_ORIGIN;
}

function serveBridge(): void {
  ipcMain.handle('lilybloom-bridge:call', async (event, message: unknown) => {
    if (!isBridgeRequest(message)) return null;
    if (!fromPage(event)) return errorResponse(message.id, 'forbidden', 'Only the LilyBloom Music page may use the bridge.');
    return (isAddonRequest(message) ? handleAddonRequest(message) : dispatch(message)).catch((error: unknown) => errorResponse(message.id, 'internal', String(error)));
  });

  const onCookie = createCookieWatcher(broadcast);
  browser.cookies.onChanged.addListener(({ cookie }) => onCookie(cookie));

  discord.onDiscordState((data) => broadcast({ event: 'discord.state', data }));
  extensionStorage().onChanged((changes) => {
    if (!Object.keys(changes).some((key) => key.startsWith('discord.'))) return;
    void discord.discordState().then((data) => broadcast({ event: 'discord.state', data }));
  });

  setTabsHost({
    async open(url) {
      return openBrowserWindow(url, mainWindow).webContents.id;
    },
    list: browserWindows,
    close: closeBrowserWindow,
    async openExtensionPage(path) {
      if (path.startsWith('/discord.html')) {
        discord.connectFromTab(() => {}).catch((error: unknown) => console.warn('LilyBloom Music: connecting Discord failed', error));
        return;
      }
      console.warn(`LilyBloom Music: no desktop page for ${EXTENSION_ORIGIN}${path}`);
    },
  });
}

function createMainWindow(): void {
  mainWindow = new BrowserWindow({
    width: 1280,
    height: 820,
    minWidth: 760,
    minHeight: 560,
    title: 'LilyBloom Music',
    show: false,
    backgroundColor: '#000000',
    autoHideMenuBar: true,
    frame: false,
    titleBarStyle: 'hidden',
    icon: join(__dirname, '..', 'build', 'icon.png'),
    webPreferences: {
      preload: join(__dirname, 'preload.cjs'),
      sandbox: true,
      contextIsolation: true,
      nodeIntegration: false,
      backgroundThrottling: false,
      autoplayPolicy: 'no-user-gesture-required',
    },
  });

  mainWindow.once('ready-to-show', () => mainWindow?.show());
  thumbar?.attach(mainWindow);

  const broadcastWindowState = () => {
    if (!mainWindow || mainWindow.isDestroyed()) return;
    mainWindow.webContents.send('lilybloom-desktop:window-state', {
      maximized: mainWindow.isMaximized(),
      fullscreen: mainWindow.isFullScreen(),
    });
  };
  mainWindow.on('enter-full-screen', broadcastWindowState);
  mainWindow.on('leave-full-screen', broadcastWindowState);
  mainWindow.on('maximize', broadcastWindowState);
  mainWindow.on('unmaximize', broadcastWindowState);

  mainWindow.webContents.setWindowOpenHandler(({ url }) => {
    if (opensInApp(url)) openBrowserWindow(url, mainWindow);
    else openExternally(url);
    return { action: 'deny' };
  });
  mainWindow.webContents.on('will-navigate', (event, url) => {
    if (originOf(url) === PAGE_ORIGIN) return;
    event.preventDefault();
    if (opensInApp(url)) openBrowserWindow(url, mainWindow);
    else openExternally(url);
  });

  mainWindow.on('close', (event) => mainWindow && closeToTray(mainWindow, event));
  mainWindow.on('session-end', onSessionEnd);
  releaseMemoryWhileHidden(mainWindow);

  mainWindow.on('closed', () => {
    mainWindow = null;
    discord.allPagesClosed();
    for (const { id } of browserWindows()) closeBrowserWindow(id);
  });

  void mainWindow.loadURL(`${PAGE_ORIGIN}/`);
  if (DEV) mainWindow.webContents.openDevTools({ mode: 'detach' });
}

/** Brings the window back: from the tray, the dock, or launching LilyBloom Music again. */
function showMainWindow(): void {
  if (!mainWindow) return createMainWindow();
  if (mainWindow.isMinimized()) mainWindow.restore();
  mainWindow.show();
  mainWindow.focus();
}

app.on('second-instance', showMainWindow);

/** The page's Settings → Desktop section (web/app/src/desktop.ts, through preload.ts). */
async function serveDesktopSettings(): Promise<void> {
  const update = await setUpTray(() => mainWindow, createMainWindow);
  ipcMain.handle('lilybloom-desktop:settings', (event) => (fromPage(event) ? settingsNow() : null));
  ipcMain.handle('lilybloom-desktop:set-settings', (event, change: unknown) =>
    fromPage(event) && change && typeof change === 'object' ? update(change) : null,
  );
}

app.whenReady().then(async () => {
  ensureAppFolders();
  serveRenderer();
  serveAddonMedia(PAGE_ORIGIN);
  installHeaderRules();
  serveBridge();
  await serveDesktopSettings();

  ipcMain.handle('lilybloom-app:get-root', (event) => (fromPage(event) ? ensureAppFolders() : null));
  ipcMain.handle('lilybloom-downloads:save', (event, name: unknown, extension: unknown, bytes: unknown) =>
    fromPage(event) ? saveDownload(name, extension, bytes) : null,
  );
  ipcMain.handle('lilybloom-downloads:reveal', (event, path: unknown) => (fromPage(event) ? revealDownload(path) : false));
  ipcMain.handle('lilybloom-config:get', (event) => (fromPage(event) ? configGet() : null));
  ipcMain.handle('lilybloom-config:set', (event, patch: unknown) => {
    if (!fromPage(event)) return null;
    if (patch && typeof patch === 'object' && !Array.isArray(patch)) configSet(patch as Record<string, unknown>);
    return configGet();
  });

  ipcMain.handle('lilybloom-playback:get', (event) => (fromPage(event) ? playbackGet() : null));
  ipcMain.handle('lilybloom-playback:set', (event, state: unknown) => (fromPage(event) ? playbackSet(state) : null));
  ipcMain.on('lilybloom-playback:save-now', (event, state: unknown) => {
    if (fromPage(event)) playbackSaveNow(state);
  });

  thumbar = setUpThumbar(() => mainWindow);
  ipcMain.on('lilybloom-playback:thumbar', (event, state: unknown) => {
    if (fromPage(event)) thumbar?.update(state);
  });

  ipcMain.handle('lilybloom-window:state', (event) => (!fromPage(event) ? null : {
    maximized: mainWindow?.isMaximized() ?? false,
    fullscreen: mainWindow?.isFullScreen() ?? false,
  }));
  ipcMain.handle('lilybloom-window:set-fullscreen', (event, on: unknown) => {
    if (!fromPage(event) || !mainWindow) return null;
    mainWindow.setFullScreen(!!on);
    return mainWindow.isFullScreen();
  });

  ipcMain.on('window:minimize', (event) => {
    if (fromPage(event)) mainWindow?.minimize();
  });
  ipcMain.on('window:maximize', (event) => {
    if (!fromPage(event) || !mainWindow) return;
    if (mainWindow.isMaximized()) mainWindow.unmaximize();
    else mainWindow.maximize();
  });
  ipcMain.on('window:close', (event) => {
    if (fromPage(event)) mainWindow?.close();
  });

  createMainWindow();
  app.on('activate', showMainWindow);
});

app.on('window-all-closed', () => {
  if (process.platform !== 'darwin') app.quit();
});

app.on('before-quit', () => {
  thumbar?.dispose();
  playbackFlush();
  extensionStorage().flush();
  flushDesktopSettings();
  configFlush();
});
