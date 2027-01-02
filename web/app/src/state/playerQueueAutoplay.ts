import { extendStation } from '@/playback/queue/builder';
import { asEntry, type QueueSource } from '@/playback/queue/timeline';
import { trackLog } from '@/playback/trackLog';
import { runtime } from './playerRuntime';
import { usePlayer } from './player';
import { musicOnlyActive } from './playerMusicOnly';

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
