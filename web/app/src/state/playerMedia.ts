import type { Track } from '@/data/music/types';
import { artworkAtPixels } from '@/lib/artwork';
import { asEntry, type QueueSource } from '@/playback/queue/timeline';
import { trackLog } from '@/playback/trackLog';
import type { LoadedTrack } from '@/playback/youtube/engine';
import type { NowPlaying, PlayerStatus } from './playerTypes';
import { artistNames } from './playerTrackHints';
import { intent, runtime, type Deck } from './playerRuntime';
import { usePlayer } from './player';
import { getAudio } from './playerDecks';
import { advance, ensureAutoplay, startAt } from './playerQueue';
import { cancelCrossfade, maybeCrossfade } from './playerCrossfade';
export function applyTrack(track: LoadedTrack, from?: Track, aliasVideoIds?: string[]) {
  const activeEntry = usePlayer.getState().queue[usePlayer.getState().index];
  const resolvedAliases = aliasVideoIds ?? (activeEntry?.track.videoId === track.videoId ? activeEntry.aliasVideoIds : undefined);
  const nowPlaying: NowPlaying = {
    videoId: track.videoId,
    aliasVideoIds: resolvedAliases,
    title: from?.title || track.title,
    artist: (from && artistNames(from)) || track.author.replace(/ - Topic$/, ''),
    artworkUrl: from?.thumbnail ?? track.thumbnails[0]?.url ?? null,
    durationSec: track.durationSec || from?.durationSec || 0,
    streamInfo: `${track.format} via ${track.client}`,
    stream: { ...track.stream, client: track.client },
    format: track.format,
    loudnessDb: track.loudnessDb,
  };
  usePlayer.setState({ nowPlaying, error: null });
  updateMediaSession(nowPlaying);
  followVideo();
}

/** A music video's picture follows the deck in front (playback/youtube/videoDeck.ts. */
function followVideo() {
  const deck = runtime.decks?.[runtime.active];
  if (!deck) return;
  void import('@/playback/youtube/videoDeck').then((m) => m.followVideo(deck.engine, deck.audio));
}

const endedListeners = new Set<() => void>();
/** Called when the track in front plays to its end, before the queue moves on. */
export function onTrackEnded(listener: () => void): () => void {
  endedListeners.add(listener);
  return () => endedListeners.delete(listener);
}

/** The elements' own events are the source of truth for play state. */
export function bindElement(deck: Deck, n: number) {
  const element = deck.audio;
  const inFront = () => runtime.active === n;
  const set = (status: PlayerStatus) => {
    if (!inFront() || runtime.holding) return;
    if (runtime.prefetching && !runtime.prefetching.startPlay) return;
    if (usePlayer.getState().status === 'error' && status !== 'playing') return;
    usePlayer.setState({ status });
  };
  element.addEventListener('playing', () => set('playing'));
  element.addEventListener('pause', () => {
    if (!element.ended) set('paused');
  });
  element.addEventListener('waiting', () => set('buffering'));
  element.addEventListener('ended', () => {
    if (!inFront() || runtime.holding) return;
    endedListeners.forEach((listener) => listener());
    if (runtime.stopAfterTrack) {
      const done = runtime.stopAfterTrack;
      runtime.stopAfterTrack = null;
      if (runtime.fade?.pending) cancelCrossfade();
      void advance(true, false).then(done);
      return;
    }
    if (runtime.fade?.pending) cancelCrossfade();
    if (runtime.graph?.dj.forceHandoff()) return;
    void advance(true).then(intent);
  });
  element.addEventListener('timeupdate', () => {
    if (!inFront()) return;
    maybeCrossfade();
    ensureAutoplay();
  });
  for (const event of ['durationchange', 'ratechange', 'seeked'] as const) {
    element.addEventListener(event, () => {
      if (inFront()) updatePositionState();
    });
  }
  element.addEventListener('play', () => {
    if (inFront() && 'mediaSession' in navigator) navigator.mediaSession.playbackState = 'playing';
  });
  element.addEventListener('pause', () => {
    if (inFront() && 'mediaSession' in navigator) navigator.mediaSession.playbackState = 'paused';
  });
}

let handlersBound = false;

export function updateMediaSession(track: NowPlaying | null) {
  if (!('mediaSession' in navigator)) return;
  const session = navigator.mediaSession;
  if (!track) {
    session.metadata = null;
    return;
  }
  session.metadata = new MediaMetadata({
    title: track.title,
    artist: track.artist,
    artwork: track.artworkUrl
      ? [96, 256, 512].map((px) => ({ src: artworkAtPixels(track.artworkUrl!, px), sizes: `${px}x${px}` }))
      : [],
  });

  if (handlersBound) return;
  handlersBound = true;
  const handle = (action: MediaSessionAction, handler: MediaSessionActionHandler | null) => {
    try {
      session.setActionHandler(action, handler);
    } catch {
    }
  };
  const player = () => usePlayer.getState();
  const sounding = () => runtime.graph?.dj.loopMixing || getAudio()?.paused === false;
  handle('play', () => !sounding() && player().togglePlay());
  handle('pause', () => sounding() && player().togglePlay());
  handle('seekto', (details) => {
    if (details.seekTime !== undefined) player().seek(details.seekTime);
  });
  handle('seekbackward', (details) => player().seek((getAudio()?.currentTime ?? 0) - (details.seekOffset ?? 10)));
  handle('seekforward', (details) => player().seek((getAudio()?.currentTime ?? 0) + (details.seekOffset ?? 10)));
  handle('previoustrack', () => player().previous());
  handle('nexttrack', () => player().next());
}

export function updatePositionState() {
  const audio = getAudio();
  if (!audio || !('mediaSession' in navigator) || !Number.isFinite(audio.duration) || audio.duration <= 0) return;
  try {
    navigator.mediaSession.setPositionState({
      duration: audio.duration,
      playbackRate: audio.playbackRate,
      position: Math.min(audio.currentTime, audio.duration),
    });
  } catch {
  }
}

const PARTY_SOURCE: QueueSource = { title: 'Listen Together', type: 'queue' };

export const partyPlayer = {
  /** Puts the party's running order on the player at [index], at [startSec]. */
  load(tracks: Track[], tiers: ('user' | 'autoplay')[], index: number, startSec: number, play: boolean): Promise<void> {
    runtime.canonical = null;
    usePlayer.setState({ queue: tracks.map((t, i) => asEntry(t, tiers[i] ?? 'user', PARTY_SOURCE)) });
    return startAt(index, { startSec, autoplay: play });
  },
  play(): void {
    const audio = getAudio();
    if (audio?.paused) void audio.play().catch((e: unknown) => trackLog.w(`party play() refused: ${String(e)}`));
  },
  pause(): void {
    const audio = getAudio();
    if (audio && !audio.paused) {
      cancelCrossfade();
      audio.pause();
    }
  },
  seekTo(seconds: number): void {
    const audio = getAudio();
    if (!audio) return;
    cancelCrossfade();
    audio.currentTime = Math.max(0, seconds);
    updatePositionState();
  },
  /** Replaces everything after the playing track; the playing track is left alone. */
  setUpcoming(tracks: Track[], tiers: ('user' | 'autoplay')[]): void {
    const { queue, index } = usePlayer.getState();
    if (index < 0) return;
    usePlayer.setState({ queue: [...queue.slice(0, index + 1), ...tracks.map((t, i) => asEntry(t, tiers[i] ?? 'user', PARTY_SOURCE))] });
  },
};

/** Restores the last played track in a paused state at [positionSec] so the user can. */
