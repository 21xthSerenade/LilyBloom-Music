import type { Track } from '@/data/music/types';
import type { QueueEntry } from '@/playback/queue/timeline';
import { summary } from '@/addons/format';
import type { ResolvedAddonStream } from '@/addons/resolve';
import { equalPowerCrossfade } from '@/playback/equalPowerFade';
import { trackLog } from '@/playback/trackLog';
import type { LoadedTrack, SourceMergeResult, TrackMeta } from '@/playback/youtube/engine';
import { metaOf } from './playerTrackHints';
import { waitForAudioSeek } from './playerSeek';
import { inParty, runtime, type Deck } from './playerRuntime';
import { usePlayer } from './player';
import { applyVolumes, getPlayhead, syncAutomix } from './playerDecks';
import { FADE_STEP_MS } from './playerCrossfade';
import { applyTrack } from './playerMedia';

const VERSION_FADE_MS = 1000;

/** Convert to Audio / Convert to Video: the song in front swapped for its other cut. */
export async function convertVersion(): Promise<void> {
  const { queue, index } = usePlayer.getState();
  const entry = queue[index];
  if (!entry || !runtime.decks || inParty() || entry.track.videoId.startsWith('src:')) return;
  const { otherVersionOf, markMissing, useVersionSwitch } = await import('@/playback/versionSwitch');
  if (useVersionSwitch.getState().switching) return;
  const stillHere = () => usePlayer.getState().queue[usePlayer.getState().index]?.entryId === entry.entryId;
  useVersionSwitch.setState({ switching: entry.track.videoId });
  try {
    const other = await otherVersionOf(entry.track);
    if (!stillHere()) return;
    if (!other) {
      markMissing(entry.track.videoId);
      return;
    }
    await swapVersion(entry, other.track, other.map, other.isVideo);
  } catch (error) {
    trackLog.w(`version switch failed: ${error instanceof Error ? error.message : String(error)}`, entry.track.videoId);
  } finally {
    useVersionSwitch.setState({ switching: null });
  }
}

async function swapVersion(entry: QueueEntry, target: Track, map: { map(ms: number): number } | null, targetIsVideo: boolean) {
  if (!runtime.decks) return;
  if (runtime.fade || runtime.graph?.dj.mixing || runtime.mixLoaded) {
    trackLog.d('version switch skipped: a blend is using the other deck', entry.track.videoId);
    return;
  }
  const front = runtime.decks[runtime.active]!;
  const back = runtime.decks[1 - runtime.active]!;
  const wasPlaying = !front.audio.paused;
  const landing = () => {
    const sec = getPlayhead()?.sec ?? front.audio.currentTime;
    return Math.max(0, map ? map.map(sec * 1000) / 1000 : sec);
  };
  const startSec = landing();
  trackLog.i(
    `converting to ${targetIsVideo ? 'video' : 'audio'} ${target.videoId}: ${front.audio.currentTime.toFixed(1)}s -> ${startSec.toFixed(1)}s${map ? " by YouTube's time map" : ''}`,
    entry.track.videoId,
  );
  const token = ++runtime.loadToken;
  runtime.fade = { token, frame: 0, pending: true };
  back.gain = 0;
  applyVolumes();
  let track: LoadedTrack;
  try {
    track = await back.engine.load(target.videoId, { startSec, autoplay: wasPlaying, meta: metaOf(target), isVideo: targetIsVideo });
  } catch (error) {
    if (runtime.fade?.token === token) {
      runtime.fade = null;
      back.gain = 1;
      void back.engine.stop().catch(() => {});
      applyVolumes();
    }
    throw error;
  }
  if (!runtime.fade || runtime.fade.token !== token || !runtime.decks) return;
  if (wasPlaying) back.audio.currentTime = landing();
  runtime.fade.pending = false;
  const from = front;
  const to = back;
  runtime.active = 1 - runtime.active;
  usePlayer.setState((s) => ({
    queue: s.queue.map((e) =>
      e.entryId === entry.entryId
        ? { ...e, track: target, aliasVideoIds: [...new Set([...(e.aliasVideoIds ?? []), entry.track.videoId])] }
        : e,
    ),
    deck: s.deck + 1,
    status: wasPlaying ? 'playing' : 'paused',
  }));
  const updatedEntry = usePlayer.getState().queue.find((e) => e.entryId === entry.entryId);
  applyTrack(track, target, updatedEntry?.aliasVideoIds);
  syncAutomix();

  const finish = () => {
    runtime.fade = null;
    to.gain = 1;
    from.gain = 1;
    void from.engine.stop().catch(() => {});
    applyVolumes();
  };
  if (!wasPlaying) return finish();
  const started = performance.now();
  const step = () => {
    if (!runtime.fade || runtime.fade.token !== token) return;
    const t = Math.min(1, (performance.now() - started) / VERSION_FADE_MS);
    from.gain = Math.cos((t * Math.PI) / 2);
    to.gain = Math.sin((t * Math.PI) / 2);
    applyVolumes();
    if (t < 1) runtime.fade.frame = window.setTimeout(step, FADE_STEP_MS);
    else finish();
  };
  step();
}

/** Transition duration T (in seconds) for merging a normal source into an upgraded. */
const SOURCE_MERGE_DURATION_SEC = 0.75;
const MERGE_STEP_MS = 16;

export async function swapSourceUpgrade(
  fromDeck: Deck,
  videoId: string,
  meta: TrackMeta,
  stream: ResolvedAddonStream,
): Promise<SourceMergeResult> {
  if (!runtime.decks || runtime.decks[runtime.active] !== fromDeck || runtime.fade || runtime.graph?.dj.mixing || runtime.mixLoaded) {
    return 'unavailable';
  }
  const front = fromDeck;
  const back = runtime.decks[1 - runtime.active]!;
  const token = ++runtime.loadToken;
  runtime.fade = { token, frame: 0, pending: true };
  back.gain = 0;
  applyVolumes();

  const initialAt = front.audio.currentTime;
  trackLog.i(`merging ${summary(stream.format)} from ${stream.sourceName} via equal-power crossfade at ${initialAt.toFixed(1)}s`, videoId);

  let track: LoadedTrack;
  try {
    track = await back.engine.loadAddonStream(videoId, stream, meta, initialAt, false);
  } catch (error) {
    if (runtime.fade?.token === token) {
      runtime.fade = null;
      back.gain = 1;
      void back.engine.stop().catch(() => {});
      applyVolumes();
      return 'failed';
    }
    trackLog.d(`source merge aborted during load (${String(error)})`, videoId);
    return 'cancelled';
  }

  if (!runtime.fade || runtime.fade.token !== token || !runtime.decks || runtime.decks[runtime.active] !== front) {
    back.gain = 1;
    void back.engine.stop().catch(() => {});
    applyVolumes();
    return 'cancelled';
  }

  const wasPlaying = !front.audio.paused;
  const driftSec = Math.abs(back.audio.currentTime - front.audio.currentTime);
  if (driftSec > 0.04) {
    await waitForAudioSeek(back.audio, front.audio.currentTime);
  }

  if (!runtime.fade || runtime.fade.token !== token || !runtime.decks || runtime.decks[runtime.active] !== front) {
    back.gain = 1;
    void back.engine.stop().catch(() => {});
    applyVolumes();
    return 'cancelled';
  }

  const stillPlaying = !front.audio.paused;
  if (stillPlaying) {
    try {
      await back.audio.play();
    } catch (error: unknown) {
      if (error instanceof DOMException && error.name === 'NotAllowedError') {
        trackLog.w('autoplay was blocked by the browser during source merge', videoId);
      } else {
        if (runtime.fade?.token === token) {
          runtime.fade = null;
          back.gain = 1;
          void back.engine.stop().catch(() => {});
          applyVolumes();
          return 'failed';
        }
        return 'cancelled';
      }
    }
    const postPlayDrift = Math.abs(back.audio.currentTime - front.audio.currentTime);
    if (postPlayDrift > 0.045) {
      back.audio.currentTime = Math.max(0, front.audio.currentTime);
    }
  }

  runtime.fade.pending = false;
  const from = front;
  const to = back;
  runtime.active = 1 - runtime.active;
  const { queue, index } = usePlayer.getState();
  const entry = queue[index];
  usePlayer.setState((s) => ({ deck: s.deck + 1, status: stillPlaying ? 'playing' : 'paused' }));
  applyTrack(track, entry?.track.videoId === track.videoId ? entry.track : undefined);

  const finish = () => {
    runtime.fade = null;
    to.gain = 1;
    from.gain = 1;
    void from.engine.stop().catch(() => {});
    applyVolumes();
  };

  if (!stillPlaying || !wasPlaying) {
    finish();
    return 'merged';
  }

  const t0 = to.audio.currentTime;
  const wallStarted = performance.now();
  const maxWallMs = (SOURCE_MERGE_DURATION_SEC + 2) * 1000;

  const step = () => {
    if (!runtime.fade || runtime.fade.token !== token) return;
    const { u, gainA, gainB } = equalPowerCrossfade(to.audio.currentTime, t0, SOURCE_MERGE_DURATION_SEC);
    from.gain = gainA;
    to.gain = gainB;
    applyVolumes();
    if (u < 1 && !from.audio.ended && performance.now() - wallStarted < maxWallMs) {
      runtime.fade.frame = window.setTimeout(step, MERGE_STEP_MS);
    } else {
      finish();
    }
  };
  step();
  return 'merged';
}
