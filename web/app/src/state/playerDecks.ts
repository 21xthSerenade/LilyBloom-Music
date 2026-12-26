import type { QueueEntry } from '@/playback/queue/timeline';
import type { AutomixGraph } from '@/playback/automix';
import { useKaraoke } from '@/playback/karaoke/store';
import { trackLog } from '@/playback/trackLog';
import type { AudioPipelineRuntime } from './playerTypes';
import { artistNames, metaOf } from './playerTrackHints';
import { inParty, runtime, type Deck } from './playerRuntime';
import { usePlayer } from './player';
import { convertMusicOnly, musicOnlyActive, musicOnlyAnswered } from './playerMusicOnly';
import { afterTrackStarted, planNext } from './playerQueue';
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

/** Builds the Web Audio graph and the mix loop over the decks, once. */
function ensureAutomix(): Promise<AutomixGraph | null> {
  const all = runtime.decks;
  if (!all) return Promise.resolve(null);
  runtime.graphPromise ??= import('@/playback/automix').then(({ createAutomixGraph, analyzer }) => {
    const built = createAutomixGraph(
      all.map((d) => d.audio),
      (routed) => ({
        front: () => routed[runtime.active]!,
        back: () => routed[1 - runtime.active]!,
        current: () => {
          if (runtime.partyHooks?.inParty()) return null;
          if (useKaraoke.getState().on) return null;
          const { queue, index, status } = usePlayer.getState();
          const entry = queue[index];
          return entry && status === 'playing' ? queued(entry) : null;
        },
        next: () => {
          if (runtime.stopAfterTrack) return null;
          const plan = planNext(true);
          if (plan?.kind !== 'index') return null;
          const entry = plan.queue[plan.index]!;
          if (musicOnlyActive() && !musicOnlyAnswered.has(entry.track.videoId)) {
            void convertMusicOnly(plan.index);
            return null;
          }
          return queued(entry);
        },
        loadBack: async (videoId) => {
          const back = all[1 - runtime.active]!;
          back.gain = 1;
          applyVolumes();
          const entry = usePlayer.getState().queue.find((e) => e.track.videoId === videoId);
          try {
            const track = await back.engine.load(videoId, { autoplay: false, meta: entry ? metaOf(entry.track) : null, inParty: inParty() });
            runtime.mixLoaded = { videoId, track };
            return true;
          } catch (error) {
            if (!(error instanceof Error && error.name === 'SupersededError')) {
              trackLog.w(`automix couldn't load the next track: ${String(error)}`, videoId);
            }
            return false;
          }
        },
        handoff: automixHandoff,
        sungSpans,
        hold: (on) => {
          runtime.holding = on;
          usePlayer.setState(on ? { status: 'playing', mixing: true } : { mixing: false });
        },
        finished: () => {
          void all[1 - runtime.active]!.engine.stop().catch(() => {});
        },
      }),
      (snap) => usePlayer.setState({ automixState: snap }),
    );
    runtime.graph = built;
    applyVolumes();
    if (import.meta.env.DEV) Object.assign(window, { __bcAutomix: built, __bcAnalyzer: analyzer });
    return built;
  });
  return runtime.graphPromise;
}

export function queued(entry: QueueEntry) {
  return { videoId: entry.track.videoId, title: entry.track.title, artist: artistNames(entry.track) };
}

/** How long the loop mix waits for a song's lyrics before planning from the vocal mask. */
const LYRICS_WAIT_MS = 8000;

/** Where a queued song is sung, from its synced lyrics (the same lookup, and cache. */
async function sungSpans(videoId: string) {
  const { queue } = usePlayer.getState();
  const track = queue.find((e) => e.track.videoId === videoId)?.track;
  if (!track) return null;
  const [{ lookupLyrics }, { endMs, hasKnownEnd, isGap }, { sungSpansFromLines }] = await Promise.all([
    import('@/lyrics/repository'),
    import('@/lyrics/model'),
    import('@/playback/automix'),
  ]);
  const found = await Promise.race([
    lookupLyrics({
      videoId,
      title: track.title,
      artist: artistNames(track),
      durationMs: Math.round((track.durationSec ?? 0) * 1000),
      album: track.album?.name ?? null,
    }).catch(() => null),
    new Promise<null>((r) => setTimeout(() => r(null), LYRICS_WAIT_MS)),
  ]);
  if (!found?.synced) return null;
  return sungSpansFromLines(
    found.lines.map((l) => ({ timeMs: l.timeMs, endMs: hasKnownEnd(l) ? endMs(l) : null, blank: isGap(l) })),
  );
}

/** The blend's midpoint: the incoming track is the one playing now. */
function automixHandoff() {
  if (!runtime.decks) return;
  const loaded = runtime.mixLoaded;
  runtime.mixLoaded = null;
  const plan = planNext(true);
  const entry = plan?.kind === 'index' ? plan.queue[plan.index] : undefined;
  if (!plan || plan.kind !== 'index' || !entry || !loaded || entry.track.videoId !== loaded.videoId) {
    trackLog.w('automix handoff found the queue moved; playing on', loaded?.videoId ?? null);
    runtime.graph?.dj.cancel();
    return;
  }
  runtime.active = 1 - runtime.active;
  usePlayer.setState((s) => ({ queue: plan.queue, index: plan.index, deck: s.deck + 1, status: 'playing' }));
  applyTrack(loaded.track, entry.track);
  afterTrackStarted();
  intent();
}

/** The front deck's place in the Web Audio graph, for Karaoke's cut. */
export async function karaokeRoute() {
  const g = await ensureAutomix();
  if (!g || !runtime.decks) return null;
  void g.ctx.resume();
  return { ctx: g.ctx, deck: g.decks[runtime.active]!, audio: runtime.decks[runtime.active]!.audio };
}

/** The song Karaoke was switched on for: it is a choice for one song, as on the phone. */
useKaraoke.subscribe((state, before) => {
  if (state.on === before.on) return;
  runtime.karaokeSong = state.on ? (usePlayer.getState().nowPlaying?.videoId ?? null) : null;
  runtime.stopKaraoke?.();
  runtime.stopKaraoke = null;
  if (!state.on) return;
  void import('@/playback/karaoke/session').then(({ startKaraoke }) => {
    if (useKaraoke.getState().on && !runtime.stopKaraoke) runtime.stopKaraoke = startKaraoke();
  });
});

/** Starts or stops the mix loop to match the setting; the first start builds the graph. */
export function syncAutomix() {
  if (!usePlayer.getState().automix) {
    runtime.graph?.dj.stop();
    return;
  }
  void ensureAutomix().then((g) => {
    const { automix, automixBars } = usePlayer.getState();
    if (!g || !automix) return;
    void g.ctx.resume();
    g.dj.transitionBars = automixBars;
    g.dj.start();
  });
}
