import { contextBridge, ipcRenderer } from 'electron';
import {
  BRIDGE_CHANNEL,
  errorResponse,
  isBridgeRequest,
  type BridgeEvent,
  type BridgeEventMessage,
} from '@lilytunes/shared/bridge';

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
contextBridge.exposeInMainWorld('lilytunesDesktop', {
  platform: process.platform,
  settings: {
    get: () => ipcRenderer.invoke('lilytunes-desktop:settings'),
    set: (change: unknown) => ipcRenderer.invoke('lilytunes-desktop:set-settings', change),
  },
  paths: {
    root: () => ipcRenderer.invoke('lilytunes-app:get-root'),
  },
  downloads: {
    save: (name: string, extension: string, bytes: Uint8Array) =>
      ipcRenderer.invoke('lilytunes-downloads:save', name, extension, bytes),
    reveal: (path: string | null) => ipcRenderer.invoke('lilytunes-downloads:reveal', path),
  },
  config: {
    get: () => ipcRenderer.invoke('lilytunes-config:get'),
    set: (patch: unknown) => ipcRenderer.invoke('lilytunes-config:set', patch),
  },
  playback: {
    get: () => ipcRenderer.invoke('lilytunes-playback:get'),
    set: (state: unknown) => ipcRenderer.invoke('lilytunes-playback:set', state),
    saveNow: (state: unknown) => ipcRenderer.send('lilytunes-playback:save-now', state),
    updateThumbar: (state: {
      hasTrack: boolean;
      playing: boolean;
      hasNext: boolean;
      shuffle: boolean;
      repeat: 'off' | 'all' | 'one';
    }) => ipcRenderer.send('lilytunes-playback:thumbar', state),
    onThumbarAction: (callback: (action: 'toggleShuffle' | 'previous' | 'togglePlay' | 'next' | 'cycleRepeat') => void) => {
      const handler = (_event: unknown, action: 'toggleShuffle' | 'previous' | 'togglePlay' | 'next' | 'cycleRepeat') =>
        callback(action);
      ipcRenderer.on('lilytunes-playback:thumbar-action', handler);
      return () => ipcRenderer.removeListener('lilytunes-playback:thumbar-action', handler);
    },
  },
  windowControls: {
    minimize: () => ipcRenderer.send('window:minimize'),
    maximize: () => ipcRenderer.send('window:maximize'),
    close: () => ipcRenderer.send('window:close'),
  },
  window: {
    state: () => ipcRenderer.invoke('lilytunes-window:state'),
    setFullScreen: (on: boolean) => ipcRenderer.invoke('lilytunes-window:set-fullscreen', on),
    onStateChange: (callback: (state: { maximized: boolean; fullscreen: boolean }) => void) => {
      const handler = (_event: unknown, value: { maximized: boolean; fullscreen: boolean }) => callback(value);
      ipcRenderer.on('lilytunes-desktop:window-state', handler);
      return () => ipcRenderer.removeListener('lilytunes-desktop:window-state', handler);
    },
  },
});

window.addEventListener('message', (event: MessageEvent) => {
  if (event.source !== window || event.origin !== location.origin) return;
  if (!isBridgeRequest(event.data)) return;
  const request = event.data;
  ipcRenderer
    .invoke('lilytunes-bridge:call', request)
    .then((response: unknown) => {
      if (response) window.postMessage(response, location.origin);
    })
    .catch((error: unknown) => window.postMessage(errorResponse(request.id, 'internal', String(error)), location.origin));
});

ipcRenderer.on('lilytunes-bridge:event', (_event, payload: BridgeEvent) => {
  const message: BridgeEventMessage = { channel: BRIDGE_CHANNEL, direction: 'event', payload };
  window.postMessage(message, location.origin);
});
