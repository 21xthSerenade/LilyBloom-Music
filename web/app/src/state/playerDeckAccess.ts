import { useKaraoke } from '@/playback/karaoke/store';
import { trackLog } from '@/playback/trackLog';
import type { AudioPipelineRuntime } from './playerTypes';
import { runtime, type Deck } from './playerRuntime';
import { usePlayer } from './player';
import { cancelCrossfade } from './playerCrossfade';
import { swapSourceUpgrade } from './playerVersionSwap';
import { applyTrack, bindElement } from './playerMedia';

export function isApplyingPrefetch(): boolean {
  return runtime.applyingPrefetch;
}

/** The audio element in front, if playback has started at least once. */
export function getAudio(): HTMLAudioElement | null {
  return runtime.decks?.[runtime.active]?.audio ?? null;
}

/** "Upgrade quality" for the song in front: its addons asked again now (engine.upgradeNow). */
export function upgradeQuality(): Promise<boolean | null> {
  return runtime.decks?.[runtime.active]?.engine.upgradeNow() ?? Promise.resolve(null);
}

/** "Revert to original": the song in front, from an addon back to YouTube's own upload. */
export function revertToOriginal(): boolean {
  return runtime.decks?.[runtime.active]?.engine.revertToOriginal() ?? false;
}

/** Where the song in front is, in seconds, and whether it's moving. */
export function getPlayhead(): { sec: number; paused: boolean } | null {
  const audio = getAudio();
  const { mixing, nowPlaying } = usePlayer.getState();
  if (mixing && runtime.graph && nowPlaying) {
    const sec = runtime.graph.dj.mixPlayhead(nowPlaying.videoId);
    if (sec !== null) return { sec, paused: false };
  }
  if (audio && (!runtime.prefetching || runtime.prefetching.startPlay)) {
    return { sec: Math.max(0, audio.currentTime - useKaraoke.getState().latencySec), paused: audio.paused };
  }
  if (nowPlaying && runtime.restoredPositionSec !== null) return { sec: runtime.restoredPositionSec, paused: true };
  return null;
}

/** Live runtime snapshot of the active Web Audio / HTMLAudioElement graph for the Audio. */
export function getAudioPipelineRuntime(): AudioPipelineRuntime {
  const deck = runtime.decks?.[runtime.active] ?? null;
  const audio = deck?.audio ?? null;
  const ctx = runtime.graph?.ctx ?? null;

  let bufferedAheadSec: number | null = null;
  if (audio && audio.buffered.length > 0) {
    const t = audio.currentTime;
    for (let i = 0; i < audio.buffered.length; i++) {
      const start = audio.buffered.start(i);
      const end = audio.buffered.end(i);
      if (t >= start - 0.1 && t <= end) {
        bufferedAheadSec = Math.max(0, end - t);
        break;
      }
    }
  }

  const sinkFromCtx = ctx && 'sinkId' in ctx && typeof (ctx as AudioContext & { sinkId?: unknown }).sinkId === 'string'
    ? ((ctx as AudioContext & { sinkId: string }).sinkId || 'default')
    : null;
  const sinkFromAudio = audio && 'sinkId' in audio && typeof (audio as HTMLAudioElement & { sinkId?: unknown }).sinkId === 'string'
    ? ((audio as HTMLAudioElement & { sinkId: string }).sinkId || 'default')
    : null;

  const baseLatencySec = ctx?.baseLatency;
  const outputLatencySec = ctx && 'outputLatency' in ctx ? (ctx as AudioContext & { outputLatency?: number }).outputLatency : undefined;

  return {
    webAudioActive: ctx !== null,
    audioContextState: ctx?.state ?? null,
    outputSampleRateHz: ctx?.sampleRate ?? null,
    baseLatencyMs: typeof baseLatencySec === 'number' && Number.isFinite(baseLatencySec) && baseLatencySec > 0 ? Math.round(baseLatencySec * 1000) : null,
    outputLatencyMs: typeof outputLatencySec === 'number' && Number.isFinite(outputLatencySec) && outputLatencySec > 0 ? Math.round(outputLatencySec * 1000) : null,
    sinkId: sinkFromCtx ?? sinkFromAudio,
    bufferedAheadSec: bufferedAheadSec !== null ? Math.round(bufferedAheadSec * 10) / 10 : null,
    playbackRate: audio && Number.isFinite(audio.playbackRate) ? audio.playbackRate : null,
    deckGain: deck?.gain ?? 1,
  };
}

/** The running Automix blend's beat (phase 0 on the beat), for the seek bar's pulse. */
export function getMixBeat(): { phase: number | null } | null {
  return runtime.graph?.dj.mixBeat() ?? null;
}

export function getDecks(): Promise<Deck[]> {
  runtime.decksPromise ??= (async () => {
    const { YouTubeEngine } = await import('@/playback/youtube/engine');
    runtime.decks = [0, 1].map((n) => {
      const audio = new Audio();
      audio.preload = 'auto';
      audio.crossOrigin = 'anonymous';
      const engine = new YouTubeEngine(audio);
      const deck: Deck = { engine, audio, gain: 1 };
      engine.onFatal = (videoId, message) => {
        if (runtime.decks?.[runtime.active] !== deck) return;
        trackLog.e(`stopped: ${message}`, videoId);
        usePlayer.setState({ status: 'error', error: message });
      };
      engine.onRecovered = (track) => {
        if (runtime.decks?.[runtime.active] !== deck) return;
        const { queue, index } = usePlayer.getState();
        const entry = queue[index];
        applyTrack(track, entry?.track.videoId === track.videoId ? entry.track : undefined);
      };
      engine.onMergeSource = (videoId, meta, stream) => swapSourceUpgrade(deck, videoId, meta, stream);
      bindElement(deck, n);
      return deck;
    });
    applyVolumes();
    if (import.meta.env.DEV) Object.defineProperty(window, '__bcAudio', { get: getAudio, configurable: true });
    return runtime.decks;
  })();
  return runtime.decksPromise;
}

export function setSleepGain(gain: number): void {
  const next = Math.min(1, Math.max(0, gain));
  if (Math.abs(next - runtime.sleepGain) < 0.002) return;
  runtime.sleepGain = next;
  applyVolumes();
}

export function setStopAfterTrack(callback: (() => void) | null): void {
  runtime.stopAfterTrack = callback;
}

/** The sleep timer running out: playback pauses where it is. */
export function pauseForSleep(): void {
  const { status } = usePlayer.getState();
  const audio = getAudio();
  if (runtime.graph?.dj.loopMixing) cancelCrossfade();
  if (runtime.prefetching) runtime.prefetching.startPlay = false;
  if (status === 'playing' || status === 'buffering' || (audio && !audio.paused)) usePlayer.getState().togglePlay();
  else if (status === 'loading') usePlayer.setState({ status: 'paused' });
}

export function applyVolumes() {
  const { volume, muted } = usePlayer.getState();
  const level = (muted ? 0 : Math.min(1, Math.max(0, volume))) * runtime.sleepGain;
  if (runtime.graph) {
    const now = runtime.graph.ctx.currentTime;
    runtime.graph.master.gain.setTargetAtTime(level, now, 0.015);
    (runtime.decks ?? []).forEach((deck, n) => {
      deck.audio.volume = 1;
      runtime.graph!.decks[n]!.fader.gain.setTargetAtTime(deck.gain, now, 0.015);
    });
    return;
  }
  for (const deck of runtime.decks ?? []) deck.audio.volume = level * deck.gain;
}
