import type { QueueEntry } from '@/playback/queue/timeline';
import type { AutomixGraph } from '@/playback/automix';
import { useKaraoke } from '@/playback/karaoke/store';
import { trackLog } from '@/playback/trackLog';
import { artistNames, metaOf } from './playerTrackHints';
import { inParty, runtime } from './playerRuntime';
import { usePlayer } from './player';
import { convertMusicOnly, musicOnlyActive, musicOnlyAnswered } from './playerMusicOnly';
import { afterTrackStarted, planNext } from './playerQueue';
import { applyTrack } from './playerMedia';
import { applyVolumes } from './playerDeckAccess';

export {
  applyVolumes,
  getAudio,
  getAudioPipelineRuntime,
  getDecks,
  getMixBeat,
  getPlayhead,
  isApplyingPrefetch,
  pauseForSleep,
  revertToOriginal,
  setSleepGain,
  setStopAfterTrack,
  upgradeQuality,
} from './playerDeckAccess';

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
