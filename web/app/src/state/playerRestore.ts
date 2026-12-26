import type { Track } from '@/data/music/types';
import { asEntry, type QueueSource } from '@/playback/queue/timeline';
import { useKaraoke } from '@/playback/karaoke/store';
import { trackLog } from '@/playback/trackLog';
import { hintOf } from './playerTrackHints';
import { runtime } from './playerRuntime';
import { usePlayer } from './player';
import { applyVolumes, getDecks, syncAutomix } from './playerDecks';
import { convertMusicOnly, convertNextMusicOnly, extensionReady, musicOnlyActive } from './playerMusicOnly';
import { afterTrackStarted } from './playerQueue';
import { applyTrack, updateMediaSession } from './playerMedia';
export function restoreLastPlayback({
  track,
  positionSec,
  source,
  replace = false,
}: {
  track: Track;
  positionSec: number;
  source?: QueueSource | null;
  replace?: boolean;
}): boolean {
  const state = usePlayer.getState();
  if (!replace && (state.nowPlaying !== null || state.queue.length > 0)) return false;
  runtime.prefetching = null;
  runtime.prefetchedVideoId = null;
  const duration = track.durationSec ?? 0;
  const clamped = duration > 0 ? Math.max(0, Math.min(positionSec, duration)) : Math.max(0, positionSec);
  runtime.restoredPositionSec = clamped;
  const nowPlaying = hintOf(track);
  usePlayer.setState((s) => ({
    queue: [asEntry(track, 'context', source ?? { title: 'Continue Listening', type: 'other' })],
    index: 0,
    nowPlaying,
    status: 'paused',
    error: null,
    deck: s.deck + 1,
  }));
  updateMediaSession(nowPlaying);
  return true;
}

/** Quietly resolves and buffers the restored/synced track on the front deck (with autoplay. */
export async function prefetchRestoredTrack(): Promise<void> {
  const { queue, index, nowPlaying, status } = usePlayer.getState();
  if (!nowPlaying || index < 0 || status !== 'paused' || !extensionReady()) return;
  let entry = queue[index];
  if (!entry || entry.track.videoId !== nowPlaying.videoId) return;
  if (runtime.prefetchedVideoId === entry.track.videoId || runtime.prefetching?.videoId === entry.track.videoId) return;

  const token = ++runtime.loadToken;
  const job = { token, videoId: entry.track.videoId, startPlay: false, seekToSec: null as number | null };
  runtime.prefetching = job;
  const startSec = runtime.restoredPositionSec ?? 0;

  try {
    if (musicOnlyActive()) {
      await convertMusicOnly(index);
      if (token !== runtime.loadToken) return;
      const converted = usePlayer.getState().queue[index];
      if (!converted) return;
      if (converted.track.videoId !== entry.track.videoId) {
        entry = converted;
        job.videoId = entry.track.videoId;
        runtime.applyingPrefetch = true;
        try {
          usePlayer.setState({ nowPlaying: hintOf(entry.track) });
          updateMediaSession(usePlayer.getState().nowPlaying);
        } finally {
          runtime.applyingPrefetch = false;
        }
      }
    }

    const all = await getDecks();
    if (token !== runtime.loadToken) return;
    const deck = all[runtime.active]!;
    all[1 - runtime.active]!.engine.stop().catch(() => {});
    deck.gain = 1;
    applyVolumes();
    const track = await deck.engine.load(entry.track.videoId, { startSec, autoplay: false });
    if (token !== runtime.loadToken) return;

    if (job.seekToSec !== null) deck.audio.currentTime = job.seekToSec;
    const shouldPlay = job.startPlay;
    runtime.prefetching = null;
    runtime.prefetchedVideoId = entry.track.videoId;
    runtime.restoredPositionSec = null;

    runtime.applyingPrefetch = true;
    try {
      applyTrack(track, entry.track);
      if (shouldPlay && !runtime.partyHooks?.shouldDeferPlay()) {
        void deck.audio.play().catch((e: unknown) => trackLog.w(`play() refused: ${String(e)}`));
      } else {
        usePlayer.setState((s) => ({ status: 'paused', deck: s.deck + 1 }));
      }
    } finally {
      runtime.applyingPrefetch = false;
    }

    afterTrackStarted();
    convertNextMusicOnly();
    syncAutomix();
  } catch (error) {
    if (runtime.prefetching === job) runtime.prefetching = null;
    if (!(error instanceof Error && error.name === 'SupersededError')) {
      trackLog.d(`prefetch skipped: ${String(error)}`, entry.track.videoId);
    }
  }
}

usePlayer.subscribe((state, before) => {
  const song = state.nowPlaying?.videoId ?? null;
  if (song === (before.nowPlaying?.videoId ?? null) || !useKaraoke.getState().on) return;
  if (runtime.karaokeSong === null) runtime.karaokeSong = song;
  else if (song !== null && song !== runtime.karaokeSong) useKaraoke.setState({ on: false });
});
