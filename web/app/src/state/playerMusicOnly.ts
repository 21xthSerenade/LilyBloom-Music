import type { DetectedExtension } from '@lilybloom/shared/bridge';
import type { Track } from '@/data/music/types';
import { extensionQueryKey } from '@/extension/useExtension';
import { queryClient } from '@/lib/queryClient';
import { trackLog } from '@/playback/trackLog';
import { inParty } from './playerRuntime';
import { usePlayer } from './player';
export function extensionReady(): boolean {
  const detected = queryClient.getQueryData<DetectedExtension | null>(extensionQueryKey);
  return !!detected?.info.capabilities.includes('yt');
}

const MUSIC_ONLY_TIMEOUT_MS = 15_000;

/** Videos already answered, so a crossfade waits for the answer instead of starting the. */
export const musicOnlyAnswered = new Set<string>();
const musicOnlyPending = new Map<string, Promise<void>>();

/** Off in a party, where everyone hears the one cut. */
export function musicOnlyActive(): boolean {
  return usePlayer.getState().preferMusicOnly && !runtime.partyHooks?.inParty();
}

/** The catalogue cut of [videoId], through the same cached lookup the player menu uses. */
function musicOnlyCut(videoId: string): Promise<Track | null> {
  return Promise.race([
    queryClient.fetchQuery({
      queryKey: ['music', 'audio-version', videoId],
      queryFn: async () => (await import('@/data/music/api')).fetchAudioVersion(videoId),
      staleTime: Infinity,
      retry: 0,
    }),
    new Promise<null>((resolve) => setTimeout(() => resolve(null), MUSIC_ONLY_TIMEOUT_MS)),
  ]).catch(() => null);
}

/** Replaces queue[at] with its catalogue cut when it is a music video. */
export function convertMusicOnly(at: number): Promise<void> {
  if (!musicOnlyActive()) {
    console.warn('[music-only] inactive (setting off or in party)');
    return Promise.resolve();
  }
  const entry = usePlayer.getState().queue[at];
  if (!entry) return Promise.resolve();
  if (musicOnlyAnswered.has(entry.track.videoId)) {
    console.warn('[music-only] already answered', entry.track.videoId);
    return Promise.resolve();
  }
  const videoId = entry.track.videoId;
  const running = musicOnlyPending.get(videoId);
  if (running) return running;
  const run = (async () => {
    try {
      const cut = await musicOnlyCut(videoId);
      if (!cut || cut.videoId === videoId) {
        musicOnlyAnswered.add(videoId);
        console.warn('[music-only] no audio version for', videoId);
        return;
      }
      if (!musicOnlyActive()) return;
      const current = usePlayer.getState();
      const now = current.queue[at];
      if (!now || now.entryId !== entry.entryId || now.track.videoId !== videoId) return;
      const track: Track = {
        ...cut,
        index: now.track.index,
        plays: now.track.plays,
        thumbnail: cut.thumbnail ?? now.track.thumbnail,
      };
      const aliases = [...new Set([...(now.aliasVideoIds ?? []), videoId])];
      usePlayer.setState({ queue: current.queue.map((e, i) => (i === at ? { ...now, track, aliasVideoIds: aliases } : e)) });
      musicOnlyAnswered.add(videoId);
      musicOnlyAnswered.add(cut.videoId);
      console.warn('[music-only] converted', videoId, '->', cut.videoId, cut.title);
      trackLog.i(`music only: '${now.track.title}' plays as its catalogue song`, cut.videoId);
    } finally {
      musicOnlyPending.delete(videoId);
    }
  })();
  musicOnlyPending.set(videoId, run);
  return run;
}

/** Converts the row after the playing one, so a crossfade or blend can start the song. */
export function convertNextMusicOnly(): void {
  if (!musicOnlyActive()) return;
  const { index } = usePlayer.getState();
  if (index >= 0) void convertMusicOnly(index + 1);
}
