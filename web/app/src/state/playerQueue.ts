import type { Track } from '@/data/music/types';
import { extendStation } from '@/playback/queue/builder';
import {
  asEntry,
  playedUserQueueIndices,
  userQueueInsertionIndex,
  type QueueEntry,
  type QueueSource,
} from '@/playback/queue/timeline';
import { trackLog } from '@/playback/trackLog';
import { hintOf, metaOf } from './playerTrackHints';
import { inParty, runtime } from './playerRuntime';
import { usePlayer } from './player';
import { applyVolumes, getAudio, getDecks, queued, syncAutomix } from './playerDecks';
import { convertMusicOnly, convertNextMusicOnly, extensionReady, musicOnlyActive } from './playerMusicOnly';
import { cancelCrossfade } from './playerCrossfade';
import { applyTrack, updateMediaSession } from './playerMedia';
export function insertUser(tracks: Track[], source: QueueSource | null, isNext: boolean) {
  if (!tracks.length) return;
  const { queue, index } = usePlayer.getState();
  const entries = tracks.map((t) => asEntry(t, 'user', source));
  if (index < 0) {
    usePlayer.setState({ queue: entries });
    void startAt(0);
    return;
  }
  const at = userQueueInsertionIndex(queue, index, isNext);
  usePlayer.setState({ queue: [...queue.slice(0, at), ...entries, ...queue.slice(at)] });
}

/** Loads queue[at] into the deck in front and plays it. `auto` marks a move the player. */
export async function startAt(at: number, { startSec = 0, auto = false, autoplay = true } = {}): Promise<void> {
  const state = usePlayer.getState();
  let entry = state.queue[at];
  if (!entry) return;
  runtime.prefetching = null;
  runtime.prefetchedVideoId = null;
  runtime.restoredPositionSec = null;
  cancelCrossfade();
  const token = ++runtime.loadToken;

  if (!extensionReady()) {
    usePlayer.setState({
      index: at,
      nowPlaying: { ...hintOf(entry.track), title: entry.track.title || 'Can’t play this here yet' },
      status: 'error',
      error: 'YouTube playback needs the LilyBloom Music extension.',
    });
    return;
  }

  usePlayer.setState({ index: at, nowPlaying: hintOf(entry.track, entry.aliasVideoIds), status: 'loading', error: null });
  updateMediaSession(usePlayer.getState().nowPlaying);
  try {
    if (musicOnlyActive()) {
      await convertMusicOnly(at);
      if (token !== runtime.loadToken) return;
      const converted = usePlayer.getState().queue[at];
      if (!converted) return;
      if (converted.track.videoId !== entry.track.videoId) {
        entry = converted;
        usePlayer.setState({ nowPlaying: hintOf(entry.track, entry.aliasVideoIds) });
        updateMediaSession(usePlayer.getState().nowPlaying);
      }
    }
    const all = await getDecks();
    const deck = all[runtime.active]!;
    all[1 - runtime.active]!.engine.stop().catch(() => {});
    deck.gain = 1;
    applyVolumes();
    const track = await deck.engine.load(entry.track.videoId, { startSec, autoplay, meta: metaOf(entry.track), inParty: inParty() });
    if (token !== runtime.loadToken) return;
    applyTrack(track, entry.track);
    if (!autoplay) usePlayer.setState({ status: 'paused' });
    afterTrackStarted();
    convertNextMusicOnly();
    syncAutomix();
  } catch (error) {
    if (token !== runtime.loadToken || (error instanceof Error && error.name === 'SupersededError')) return;
    const message = error instanceof Error ? error.message : String(error);
    usePlayer.setState({ status: 'error', error: message });
    if (auto && planNext(true)) {
      trackLog.w(`skipping: ${message}`, entry.track.videoId);
      setTimeout(() => {
        if (token === runtime.loadToken) void advance(true);
      }, 1500);
    }
  }
}

type NextPlan = { kind: 'repeat-one' } | { kind: 'index'; queue: QueueEntry[]; index: number };

/** What comes after the playing track, without doing it. `auto` is a track ending. */
export function planNext(auto: boolean): NextPlan | null {
  const { queue, index, repeat } = usePlayer.getState();
  if (auto && repeat === 'one') return { kind: 'repeat-one' };
  if (index + 1 < queue.length) return { kind: 'index', queue, index: index + 1 };
  if (repeat !== 'off' && queue.length) {
    const tiers = queue.map((e) => e.tier);
    const played = new Set(playedUserQueueIndices(tiers, index));
    const kept = queue.filter((e, i) => !played.has(i) && (e.tier !== 'user' || i > index));
    return kept.length ? { kind: 'index', queue: kept, index: 0 } : null;
  }
  return null;
}

export async function advance(auto: boolean, autoplay = true): Promise<void> {
  let plan = planNext(auto);
  if (!plan && usePlayer.getState().autoplay) {
    await refillAutoplay(true);
    plan = planNext(auto);
  }
  if (!plan) {
    if (auto) usePlayer.setState({ status: 'paused' });
    return;
  }
  if (plan.kind === 'repeat-one') {
    const audio = getAudio();
    if (audio) {
      audio.currentTime = 0;
      if (autoplay) void audio.play();
      else usePlayer.setState({ status: 'paused' });
    }
    return;
  }
  usePlayer.setState({ queue: plan.queue });
  await startAt(plan.index, { auto, autoplay });
}

/** Once a track is under way: prune hand-queued tracks already played, and top up AutoPlay. */
export function afterTrackStarted() {
  const { queue, index } = usePlayer.getState();
  const played = new Set(playedUserQueueIndices(queue.map((e) => e.tier), index));
  if (played.size) {
    usePlayer.setState({
      queue: queue.filter((_, i) => !played.has(i)),
      index: index - [...played].filter((i) => i < index).length,
    });
  }
  void refillAutoplay();
  warmNextAddonSearch();
}

/** Asks the addons about the next track ahead of time. */
function warmNextAddonSearch() {
  const { queue, index } = usePlayer.getState();
  const next = queue[index + 1]?.track;
  if (!next || !next.title) return;
  void import('@/addons/resolve').then(({ warmAddonSearch }) => warmAddonSearch(metaOf(next)));
}

/** How many AutoPlay tracks wait after the playing one (Autoplay.MAX_QUEUED_AUTOPLAY). */
const MAX_QUEUED_AUTOPLAY = 10;
/** How many songs "Start radio" queues (the phone's radio page). */
export const RADIO_LENGTH = 25;
let refilling: Promise<void> | null = null;
/** The track the last top-up was seeded from, so one track isn't asked about twice. */
let autoplaySeed: string | null = null;
/** Seeds that gave nothing new, so the same empty radio isn't asked for again. */
export const exhaustedSeeds = new Set<string>();

/** [anySeed]: when the playing track's radio has nothing new left. */
export function refillAutoplay(force = false, anySeed = false): Promise<void> {
  const { autoplay, repeat, queue, index } = usePlayer.getState();
  if (!autoplay || repeat !== 'off' || index < 0) return Promise.resolve();
  if (runtime.partyHooks?.inParty()) return Promise.resolve();
  const needed = MAX_QUEUED_AUTOPLAY - queue.slice(index + 1).filter((e) => e.tier === 'autoplay').length;
  if (needed <= 0) return Promise.resolve();
  const playing = queue[index]?.track;
  const seedable = (id: string) => !exhaustedSeeds.has(id) && !id.startsWith('src:');
  let seed = playing;
  if (seed && !seedable(seed.videoId) && (anySeed || seed.videoId.startsWith('src:'))) {
    seed = queue
      .slice(0, index)
      .reverse()
      .find((e) => seedable(e.track.videoId))?.track;
  }
  if (!playing || !seed || exhaustedSeeds.has(seed.videoId)) return Promise.resolve();
  if (!force && autoplaySeed === seed.videoId) return Promise.resolve();
  autoplaySeed = seed.videoId;
  refilling ??= (async () => {
    try {
      const { fetchRadio } = await import('@/data/music/api');
      const { candidates, seedIsVideo } = await fetchRadio(seed.videoId);
      const current = usePlayer.getState();
      const extra = extendStation(
        current.queue.map((e) => e.track),
        candidates,
        needed,
        seedIsVideo && !musicOnlyActive(),
      );
      if (!extra.length) {
        exhaustedSeeds.add(seed.videoId);
        return;
      }
      const source: QueueSource = { title: `${seed.title} Radio`, type: 'radio', id: `RDAMVM${seed.videoId}` };
      if (current.queue[current.index]?.track.videoId !== playing.videoId || !current.autoplay) {
        autoplaySeed = null;
        return;
      }
      usePlayer.setState({ queue: [...current.queue, ...extra.map((t) => asEntry(t, 'autoplay', source))] });
      trackLog.i(`AutoPlay added ${extra.length} tracks from ${seed.title}'s radio`, seed.videoId);
    } catch (error) {
      trackLog.w(`AutoPlay couldn't load the radio: ${String(error)}`, seed.videoId);
      autoplaySeed = null;
    } finally {
      refilling = null;
    }
  })();
  return refilling;
}

/** How often an empty AutoPlay is asked for again while a track plays. */
const EMPTY_RETRY_MS = 15_000;
let lastEmptyRetry = 0;

/** The watchdog for an AutoPlay that is on but has nothing after the playing track. */
export function ensureAutoplay() {
  const { autoplay, repeat, queue, index, status } = usePlayer.getState();
  if (!autoplay || repeat !== 'off' || index < 0 || status !== 'playing' || runtime.partyHooks?.inParty()) return;
  if (index + 1 < queue.length || refilling) return;
  if (queue.slice(0, index + 1).every((e) => e.track.videoId.startsWith('src:'))) return;
  const now = Date.now();
  if (now - lastEmptyRetry < EMPTY_RETRY_MS) return;
  lastEmptyRetry = now;
  trackLog.i('AutoPlay is on but nothing is queued; asking for the radio again', queue[index]?.track.videoId ?? null);
  void refillAutoplay(true, true);
}

/** The fade is stepped by a timer, not requestAnimationFrame. */
