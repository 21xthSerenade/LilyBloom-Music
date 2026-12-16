import { contextBridge, ipcRenderer } from 'electron';
import {
  BRIDGE_CHANNEL,
  errorResponse,
  isBridgeRequest,
  type BridgeEvent,
  type BridgeEventMessage,
} from '@lilybloom/shared/bridge';

/**
 * The desktop app's half of the bridge's relay transport, the one the
 * Firefox extension's content script (web/extension/entrypoints/relay.content.ts)
 * provides: the page's window messages go to the main process over IPC, and
 * the answers and pushes come back as window messages. The page's own code
 * (detectExtension, relayBridge) is unchanged.
 *
 * It runs in an isolated world, so the page can't reach ipcRenderer.
 */

/**
 * Tells the site it's the desktop app (web/app/src/config.ts), so it doesn't
 * ask for the extension, and gives its Settings page the app's own settings
 * (web/app/src/desktop.ts).
 */
contextBridge.exposeInMainWorld('lilybloomDesktop', {
  platform: process.platform,
  settings: {
    get: () => ipcRenderer.invoke('lilybloom-desktop:settings'),
    set: (change: unknown) => ipcRenderer.invoke('lilybloom-desktop:set-settings', change),
  },
  paths: {
    root: () => ipcRenderer.invoke('lilybloom-app:get-root'),
  },
  downloads: {
    save: (name: string, extension: string, bytes: Uint8Array) =>
      ipcRenderer.invoke('lilybloom-downloads:save', name, extension, bytes),
    reveal: (path: string | null) => ipcRenderer.invoke('lilybloom-downloads:reveal', path),
  },
  config: {
    get: () => ipcRenderer.invoke('lilybloom-config:get'),
    set: (patch: unknown) => ipcRenderer.invoke('lilybloom-config:set', patch),
  },
  playback: {
    get: () => ipcRenderer.invoke('lilybloom-playback:get'),
    set: (state: unknown) => ipcRenderer.invoke('lilybloom-playback:set', state),
    saveNow: (state: unknown) => ipcRenderer.send('lilybloom-playback:save-now', state),
    updateThumbar: (state: {
      hasTrack: boolean;
      playing: boolean;
      hasNext: boolean;
      shuffle: boolean;
      repeat: 'off' | 'all' | 'one';
    }) => ipcRenderer.send('lilybloom-playback:thumbar', state),
    onThumbarAction: (callback: (action: 'toggleShuffle' | 'previous' | 'togglePlay' | 'next' | 'cycleRepeat') => void) => {
      const handler = (_event: unknown, action: 'toggleShuffle' | 'previous' | 'togglePlay' | 'next' | 'cycleRepeat') =>
        callback(action);
      ipcRenderer.on('lilybloom-playback:thumbar-action', handler);
      return () => ipcRenderer.removeListener('lilybloom-playback:thumbar-action', handler);
    },
  },
  windowControls: {
    minimize: () => ipcRenderer.send('window:minimize'),
    maximize: () => ipcRenderer.send('window:maximize'),
    close: () => ipcRenderer.send('window:close'),
  },
  window: {
    state: () => ipcRenderer.invoke('lilybloom-window:state'),
    setFullScreen: (on: boolean) => ipcRenderer.invoke('lilybloom-window:set-fullscreen', on),
    onStateChange: (callback: (state: { maximized: boolean; fullscreen: boolean }) => void) => {
      const handler = (_event: unknown, value: { maximized: boolean; fullscreen: boolean }) => callback(value);
      ipcRenderer.on('lilybloom-desktop:window-state', handler);
      return () => ipcRenderer.removeListener('lilybloom-desktop:window-state', handler);
    },
  },
});

window.addEventListener('message', (event: MessageEvent) => {
  if (event.source !== window || event.origin !== location.origin) return;
  if (!isBridgeRequest(event.data)) return;
  const request = event.data;
  ipcRenderer
    .invoke('lilybloom-bridge:call', request)
    .then((response: unknown) => {
      if (response) window.postMessage(response, location.origin);
    })
    .catch((error: unknown) => window.postMessage(errorResponse(request.id, 'internal', String(error)), location.origin));
});

ipcRenderer.on('lilybloom-bridge:event', (_event, payload: BridgeEvent) => {
  const message: BridgeEventMessage = { channel: BRIDGE_CHANNEL, direction: 'event', payload };
  window.postMessage(message, location.origin);
});
