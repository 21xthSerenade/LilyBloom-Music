export function waitForAudioSeek(audio: HTMLAudioElement, targetSec: number, timeoutMs = 2500): Promise<void> {
  return new Promise((resolve) => {
    let settled = false;
    const finish = () => {
      if (settled) return;
      settled = true;
      window.clearTimeout(timer);
      audio.removeEventListener('seeked', finish);
      audio.removeEventListener('canplay', finish);
      resolve();
    };
    const timer = window.setTimeout(finish, timeoutMs);
    audio.addEventListener('seeked', finish, { once: true });
    audio.currentTime = Math.max(0, targetSec);
    if (!audio.seeking && audio.readyState >= HTMLMediaElement.HAVE_FUTURE_DATA) finish();
  });
}
