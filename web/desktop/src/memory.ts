import { app, type BrowserWindow } from 'electron';
import { execFile } from 'node:child_process';
import { join } from 'node:path';

/** While the window is minimised or in the tray, nobody sees the page, so it goes to the background
 * as a browser tab would: it stops drawing and decoding the video preview, and the music plays on. */
export function releaseMemoryWhileHidden(window: BrowserWindow): void {
  const away = () => {
    window.webContents.setBackgroundThrottling(true);
    trimWorkingSets();
  };
  const back = () => window.webContents.setBackgroundThrottling(false);
  window.on('minimize', away);
  window.on('hide', away);
  window.on('restore', back);
  window.on('show', back);
}

/** Asks Windows to trim the app's processes' working sets. Setting a process's maximum working set
 * (to the soft default it already has) makes Windows page out what's over it; the process takes
 * back what it touches again. */
function trimWorkingSets(): void {
  if (process.platform !== 'win32') return;
  const pids = app.getAppMetrics().map(({ pid }) => pid);
  if (pids.length === 0) return;
  const script = `foreach ($id in ${pids.join(',')}) { $p = Get-Process -Id $id -ErrorAction SilentlyContinue; if ($p) { $p.MaxWorkingSet = $p.MaxWorkingSet } }`;
  // By full path: a bare name is looked up in the working directory and PATH first.
  const powershell = join(process.env.SystemRoot ?? 'C:\\Windows', 'System32', 'WindowsPowerShell', 'v1.0', 'powershell.exe');
  execFile(powershell, ['-NoProfile', '-NonInteractive', '-Command', script], { windowsHide: true }, (error) => {
    if (error) console.warn('LilyBloom Music: trimming memory failed', error);
  });
}
