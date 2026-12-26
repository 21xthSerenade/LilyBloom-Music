import { create } from 'zustand';
import { extendStation } from '@/playback/queue/builder';
import {
  applyJump,
  asEntry,
  BACK_RESTARTS_AFTER_SEC,
  buildContextQueue,
  buildOneOffQueue,
  sectionedOrder,
  shuffledStartingOrder,
  shuffledUpcomingOrder,
  upcomingUserQueueIndices,
  type QueueSource,
} from '@/playback/queue/timeline';
import { trackLog } from '@/playback/trackLog';
import type { PlayerState } from './playerTypes';
import { loadSettings, saveSettings } from './playerSettings';
import { positions } from './playerQueueHelpers';
import { intent, runtime } from './playerRuntime';
import { applyVolumes, getAudio, syncAutomix } from './playerDecks';
import { convertMusicOnly, musicOnlyActive } from './playerMusicOnly';
import { advance, exhaustedSeeds, insertUser, RADIO_LENGTH, refillAutoplay, startAt } from './playerQueue';
import { cancelCrossfade } from './playerCrossfade';
import { updatePositionState } from './playerMedia';
export type { AudioPipelineRuntime, NowPlaying, PartyHooks, PlayerStatus, RepeatMode } from './playerTypes';
export { CROSSFADE_CHOICES } from './playerTypes';
export { setPartyHooks } from './playerRuntime';
export {
  getAudio,
  getAudioPipelineRuntime,
  getMixBeat,
  getPlayhead,
  isApplyingPrefetch,
  karaokeRoute,
  pauseForSleep,
  revertToOriginal,
  setSleepGain,
  setStopAfterTrack,
  upgradeQuality,
} from './playerDecks';
export { convertVersion } from './playerVersionSwap';
export { onTrackEnded, partyPlayer } from './playerMedia';
export { prefetchRestoredTrack, restoreLastPlayback } from './playerRestore';

export const usePlayer = create<PlayerState>()((set, get) => ({
  ...loadSettings(),
  queue: [],
  index: -1,
  nowPlaying: null,
  status: 'idle',
  error: null,
  deck: 0,
  prevPulse: 0,
  nextPulse: 0,
  automixState: null,
  mixing: false,

  playTracks(tracks, startIndex, source) {
    if (!tracks.length) return;
    const { queue, index, shuffle } = get();
    const built = buildContextQueue(queue, index, tracks, startIndex, source);
    if (shuffle) {
      runtime.canonical = positions(built.timeline);
      set({ queue: shuffledStartingOrder(built.timeline, built.startIndex) });
      void startAt(0);
    } else {
      runtime.canonical = null;
      set({ queue: built.timeline });
      void startAt(built.startIndex);
    }
    intent();
  },

  playTrack(track, source) {
    const { queue, index } = get();
    runtime.canonical = null;
    set({ queue: buildOneOffQueue(queue, index, track, source) });
    void startAt(0);
    intent();
  },

  async startRadio(track) {
    const source: QueueSource = { title: `${track.title} Radio`, type: 'radio', id: `RDAMVM${track.videoId}` };
    const before = get();
    const alreadyPlaying = before.queue[before.index]?.track.videoId === track.videoId;
    if (alreadyPlaying) {
      set({ queue: before.queue.slice(0, before.index + 1) });
    } else {
      runtime.canonical = null;
      set({ queue: [asEntry(track, 'context', source)] });
      void startAt(0);
    }
    intent();
    try {
      const { fetchRadio } = await import('@/data/music/api');
      const { candidates, seedIsVideo } = await fetchRadio(track.videoId);
      const now = get();
      if (now.queue[now.index]?.track.videoId !== track.videoId) return;
      const extra = extendStation(
        now.queue.map((e) => e.track),
        candidates,
        RADIO_LENGTH,
        seedIsVideo && !musicOnlyActive(),
      );
      set({ queue: [...now.queue, ...extra.map((t) => asEntry(t, 'context', source))] });
      exhaustedSeeds.delete(track.videoId);
      trackLog.i(`radio: ${extra.length} tracks from ${track.title}`, track.videoId);
    } catch (error) {
      trackLog.w(`couldn't load the radio: ${String(error)}`, track.videoId);
      throw error;
    }
  },

  async playVideo(videoId, hint = {}) {
    get().playTrack(
      {
        videoId,
        title: hint.title ?? '',
        artists: hint.artist ? [{ name: hint.artist, id: null }] : [],
        album: null,
        durationSec: hint.durationSec ?? null,
        explicit: false,
        thumbnail: hint.artworkUrl ?? null,
        index: null,
        plays: null,
      },
      { title: 'Debug', type: 'other' },
    );
  },

  playNext(tracks, source = null) {
    insertUser(tracks, source, true);
    intent();
  },

  addToQueue(tracks, source = null) {
    insertUser(tracks, source, false);
    intent();
  },

  jumpTo(target) {
    const { queue, index } = get();
    if (target === index) return;
    const jumped = applyJump(queue, index, target);
    if (!jumped) return;
    set({ queue: jumped.timeline });
    void startAt(jumped.index);
    intent();
  },

  removeAt(at) {
    const { queue, index } = get();
    if (at === index || at < 0 || at >= queue.length) return;
    set({ queue: queue.filter((_, i) => i !== at), index: at < index ? index - 1 : index });
    void refillAutoplay();
    intent();
  },

  move(from, to) {
    const { queue, index } = get();
    if (from <= index || to <= index || from >= queue.length || to >= queue.length || from === to) return;
    const next = [...queue];
    const [entry] = next.splice(from, 1);
    next.splice(to, 0, entry!);
    set({ queue: next });
    intent();
  },

  clearUpNext() {
    const { queue, index } = get();
    const drop = new Set(upcomingUserQueueIndices(queue.map((e) => e.tier), index));
    set({ queue: queue.filter((_, i) => !drop.has(i)) });
    intent();
  },

  next() {
    set((s) => ({ nextPulse: s.nextPulse + 1 }));
    void advance(false).then(intent);
  },

  previous() {
    set((s) => ({ prevPulse: s.prevPulse + 1 }));
    const { index, queue, repeat } = get();
    const audio = getAudio();
    if (audio && audio.currentTime > BACK_RESTARTS_AFTER_SEC) return get().seek(0);
    if (index > 0) void startAt(index - 1);
    else if (repeat === 'all' && queue.length > 1) void startAt(queue.length - 1);
    else return get().seek(0);
    intent();
  },

  togglePlay() {
    if (runtime.graph?.dj.loopMixing) cancelCrossfade();
    const audio = getAudio();
    const { nowPlaying, status, index } = get();
    if (!nowPlaying) return;
    if (runtime.prefetching && runtime.prefetching.videoId === nowPlaying.videoId) {
      runtime.prefetching.startPlay = !runtime.prefetching.startPlay;
      usePlayer.setState({ status: runtime.prefetching.startPlay ? 'loading' : 'paused' });
      intent();
      return;
    }
    const resuming = !audio || audio.paused || status === 'error';
    if (resuming) void runtime.graph?.ctx.resume();
    if (runtime.partyHooks?.onLockedTransport(resuming)) return;
    if (!audio || status === 'error') {
      void startAt(index, { startSec: audio?.currentTime ?? runtime.restoredPositionSec ?? 0 });
    } else if (audio.paused) {
      if (!runtime.partyHooks?.shouldDeferPlay()) void audio.play().catch((e: unknown) => trackLog.w(`play() refused: ${String(e)}`));
    } else {
      cancelCrossfade();
      audio.pause();
    }
    intent();
  },

  seek(seconds) {
    const audio = getAudio();
    const { nowPlaying } = get();
    if (!audio || (runtime.prefetching && nowPlaying && runtime.prefetching.videoId === nowPlaying.videoId)) {
      if (!nowPlaying) return;
      const limit = nowPlaying.durationSec > 0 ? nowPlaying.durationSec : seconds;
      const clamped = Math.max(0, Math.min(seconds, limit));
      runtime.restoredPositionSec = clamped;
      if (runtime.prefetching) runtime.prefetching.seekToSec = clamped;
      usePlayer.setState((s) => ({ deck: s.deck + 1 }));
      return;
    }
    cancelCrossfade();
    audio.currentTime = Math.max(0, Math.min(seconds, audio.duration || seconds));
    updatePositionState();
    intent();
  },

  toggleShuffle() {
    const { queue, index, shuffle } = get();
    const head = queue.slice(0, index + 1);
    const upcoming = queue.slice(index + 1);
    if (!shuffle) {
      runtime.canonical = positions(queue);
      const order = shuffledUpcomingOrder(upcoming.map((e) => e.tier));
      set({ shuffle: true, queue: [...head, ...order.map((i) => upcoming[i]!)] });
    } else {
      const known = runtime.canonical ?? new Map<string, number>();
      const restored = upcoming
        .map((entry, i) => ({ i, at: known.get(entry.entryId) ?? Number.MAX_SAFE_INTEGER - upcoming.length + i }))
        .sort((a, b) => a.at - b.at)
        .map((x) => x.i);
      const order = sectionedOrder(restored, upcoming.map((e) => e.tier));
      runtime.canonical = null;
      set({ shuffle: false, queue: [...head, ...order.map((i) => upcoming[i]!)] });
    }
    saveSettings(get());
  },

  cycleRepeat() {
    const repeat: RepeatMode = { off: 'all', all: 'one', one: 'off' }[get().repeat] as RepeatMode;
    set({ repeat });
    saveSettings(get());
    if (repeat === 'off') void refillAutoplay(true);
  },

  setAutoplay(autoplay) {
    set({ autoplay });
    saveSettings(get());
    if (autoplay) void refillAutoplay(true);
    else {
      const { queue, index } = get();
      set({ queue: queue.filter((e, i) => i <= index || e.tier !== 'autoplay') });
    }
  },

  setVolume(volume) {
    set({ volume: Math.min(1, Math.max(0, volume)), muted: false });
    applyVolumes();
    saveSettings(get());
  },

  toggleMute() {
    set({ muted: !get().muted });
    applyVolumes();
    saveSettings(get());
  },

  setCrossfade(crossfadeSec) {
    set({ crossfadeSec, automix: false });
    saveSettings(get());
    syncAutomix();
  },

  setAutomix(automix) {
    set({ automix, automixState: automix ? get().automixState : null });
    saveSettings(get());
    syncAutomix();
  },

  setAutomixBars(automixBars) {
    set({ automixBars });
    saveSettings(get());
    if (runtime.graph) runtime.graph.dj.transitionBars = automixBars;
  },

  setShowNerdStats(showNerdStats) {
    set({ showNerdStats });
    saveSettings(get());
  },

  setPreferMusicOnly(preferMusicOnly) {
    set({ preferMusicOnly });
    saveSettings(get());
    if (!preferMusicOnly) return;
    const { index, status } = get();
    if (index < 0) return;
    const audio = getAudio();
    const swapping = !!audio && (status === 'playing' || status === 'paused' || status === 'buffering' || status === 'error');
    const startSec = audio?.currentTime ?? 0;
    const autoplay = status !== 'paused';
    const before = get().queue[index]?.track.videoId;
    void convertMusicOnly(index).then(() => {
      const state = get();
      if (!swapping || state.index !== index || state.queue[index]?.track.videoId === before) return;
      void startAt(index, { startSec, autoplay });
    });
    void convertMusicOnly(index + 1);
  },
}));

if (import.meta.env.DEV) {
  Object.assign(window, {
    __bcPlayer: usePlayer,
    __automixSelfTest: () => import('@/playback/automix/analysis/selftest').then((m) => m.analysisSelfTest()),
    __karaokeBench: (videoId: string) => import('@/playback/karaoke/bench').then((m) => m.karaokeBench(videoId)),
  });
}

