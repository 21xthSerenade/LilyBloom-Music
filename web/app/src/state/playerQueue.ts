import type { Track } from '@/data/music/types';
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
import { refillAutoplay } from './playerQueueAutoplay';

export { ensureAutoplay, exhaustedSeeds, RADIO_LENGTH, refillAutoplay } from './playerQueueAutoplay';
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
