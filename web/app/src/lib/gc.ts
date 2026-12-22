/** Asks for a garbage collection now, where the runtime allows it. */
export function collectGarbage(): void {
  (globalThis as { gc?: () => void }).gc?.();
}
