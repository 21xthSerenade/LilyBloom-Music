/** Asks for a garbage collection now, where the runtime allows it: the desktop app starts V8 with
 * `--expose-gc` (web/desktop/src/main.ts); a browser has no `gc`, so this does nothing there. */
export function collectGarbage(): void {
  (globalThis as { gc?: () => void }).gc?.();
}
