import type { Track } from '@/data/music/types';
import type { TrackMeta } from '@/playback/youtube/engine';
import type { NowPlaying } from './playerTypes';

export const artistNames = (track: Track) => track.artists.map((a) => a.name).join(', ');

/** What the engine needs to find a queued track on an addon. */
export function metaOf(track: Track): TrackMeta {
  return {
    title: track.title,
    artist: artistNames(track),
    album: track.album?.name ?? null,
    durationSec: track.durationSec,
    artworkUrl: track.thumbnail,
  };
}

export function hintOf(track: Track, aliasVideoIds?: string[]): NowPlaying {
  return {
    videoId: track.videoId,
    aliasVideoIds,
    title: track.title,
    artist: artistNames(track),
    artworkUrl: track.thumbnail,
    durationSec: track.durationSec ?? 0,
    streamInfo: null,
    stream: null,
    format: null,
    loudnessDb: null,
  };
}

/** How long a row waits for its audio version before playing the video's own audio. */
