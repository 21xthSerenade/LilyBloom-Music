import { app, type BrowserWindow } from 'electron';
import { execFile } from 'node:child_process';
import { join } from 'node:path';

/** While the window is minimised or in the tray, nobody sees the page. */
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

/** Asks Windows to trim the app's processes' working sets. */
function trimWorkingSets(): void {
  if (process.platform !== 'win32') return;
  const pids = app.getAppMetrics().map(({ pid }) => pid);
  if (pids.length === 0) return;
  const script = `foreach ($id in ${pids.join(',')}) { $p = Get-Process -Id $id -ErrorAction SilentlyContinue; if ($p) { $p.MaxWorkingSet = $p.MaxWorkingSet } }`;
  const powershell = join(process.env.SystemRoot ?? 'C:\\Windows', 'System32', 'WindowsPowerShell', 'v1.0', 'powershell.exe');
  execFile(powershell, ['-NoProfile', '-NonInteractive', '-Command', script], { windowsHide: true }, (error) => {
    if (error) console.warn('LilyBloom Music: trimming memory failed', error);
  });
}
