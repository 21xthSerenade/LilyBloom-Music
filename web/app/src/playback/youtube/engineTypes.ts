import type { ResolvedAddonStream } from '@/addons/resolve';
import type { PlayerClientName } from './resolver';
export interface LoadedTrack {
  videoId: string;
  title: string;
  author: string;
  durationSec: number;
  /** Largest first. */
  thumbnails: { url: string; width: number; height: number }[];
  /** The YouTube client it streams through, or the addon's name. */
  client: PlayerClientName | string;
  /** Set when an addon serves the audio rather than YouTube. */
  addon: { configId: string; name: string } | null;
  /** The audio format actually selected, e.g. "251 opus 140kbps". */
  format: string;
  /** The same, field by field, for stats for nerds. */
  stream: StreamStats;
  loudnessDb: number | null;
}

/** What stats for nerds shows about the audio stream (the phone's NerdStats.Snapshot). */
export interface StreamStats {
  /** "Opus", "AAC". */
  codec: string | null;
  itag: string | null;
  bitrateKbps: number | null;
  sampleRateHz: number | null;
  channels: number | null;
  /** Lossless addon streams say it; YouTube's never do. */
  bitDepth?: number | null;
  /** "direct" (googlevideo URLs, by range), "SABR", or an addon's own stream. */
  mode: 'direct' | 'SABR' | 'addon';
}

/** What the queue knows about a track: enough to find it on an addon. */
export interface TrackMeta {
  title: string;
  artist: string;
  album: string | null;
  durationSec: number | null;
  artworkUrl: string | null;
}

/** With Direct Source Stream on, how long a track waits for the addons before it starts on. */
export const LOOKUP_TIMEOUT_MS = 15_000;

export interface LoadOptions {
  startSec?: number;
  autoplay?: boolean;
  /** The queue's metadata for a YouTube Music track: what its addon copy is looked for with. */
  meta?: TrackMeta | null;
  /** In a Listen Together party: Direct Source Stream stays off, as on the phone. */
  inParty?: boolean;
  /** YouTube's own copy only: a revert, or a substitute that broke. */
  youtubeOnly?: boolean;
  /** A music video, heard for its own audio: no addon stands in for it, then or later. */
  isVideo?: boolean;
}

/** One track's addon lookup, shared between the start of playback and its second look. */
export interface Lookup {
  promise: Promise<ResolvedAddonStream | null>;
  settled: boolean;
  value: ResolvedAddonStream | null;
}

export const targetOf = (meta: TrackMeta) => ({ title: meta.title, artist: meta.artist, album: meta.album, durationSec: meta.durationSec });

/** A music video's picture: a video-only DASH manifest over the same response's direct. */
export interface VideoStream {
  videoId: string;
  manifest: string;
  /** Width over height of the largest rendition, e.g. */
  aspect: number;
  /** Every height the response offers, largest first: what the quality switcher lists. */
  heights: number[];
}

/** A square picture is YouTube's art track (a song): the album artwork as a still video. */
export const MIN_VIDEO_ASPECT = 1.2;

export type SourceMergeResult = 'merged' | 'cancelled' | 'unavailable' | 'failed';

export class SupersededError extends Error {
  override readonly name = 'SupersededError';
}

/** How long to wait before re-asking after the server sent no media (its backoffs measured. */
export const RETRY_STREAMING_SECONDS = 2;

/** Waiting longer than this for the first audio means the client's stream isn't going to. */
export const FIRST_AUDIO_TIMEOUT_MS = 15_000;

/** YouTube playback in the browser (prompt §5.2): a player request through YouTube.js. */
