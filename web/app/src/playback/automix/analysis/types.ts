// From AutoMix (https://github.com/heydavidf/automix), Copyright (C) 2026 David Finnegan.
// AGPL-3.0-only: see ./LICENSE and ./NOTICE.md in playback/automix.

export interface CamelotKey {
  num: number;
  letter: 'A' | 'B';
}

export interface TrackTags {
  title: string;
  artist: string;
  album?: string;
}

export const ANALYSIS_VERSION = 8;

/** LilyBloom Music: Beat This!'s beats and downbeats over one window. */
export interface BeatSide {
  beats: number[];
  downbeats: number[];
  bpm: number;
  /** The phone's scale: 0.35-0.95, beatmatchable from 0.55. */
  confidence: number;
}

/** LilyBloom Music: the open-unmix vocal curve over one window. */
export interface VocalWindow {
  startSec: number;
  fps: number;
  curve: number[];
}

/** LilyBloom Music: a beat grid fitted to one stretch of the track. */
export interface LocalGrid {
  bpm: number;
  beatIntervalSec: number;
  firstDownbeatSec: number;
  gridConfidence: number;
}

export interface TrackAnalysis {
  fileKey: string;
  path: string;
  tags: TrackTags;
  durationSec: number;
  /** LilyBloom Music: bpm, beatIntervalSec, firstDownbeatSec and gridConfidence are fitted. */
  bpm: number | null;
  /** Seconds per beat of the regressed constant grid. */
  beatIntervalSec: number | null;
  firstDownbeatSec: number | null;
  /** 0-1; below threshold we fall back to plain crossfades. */
  gridConfidence: number;
  camelot: CamelotKey | null;
  keyName: string | null;
  keyConfidence: number;
  /** 0-1 overall energy. */
  energy: number;
  /** Per-phrase energy, 0-1. */
  energyCurve: number[];
  introEndSec: number | null;
  outroStartSec: number | null;
  /** LilyBloom Music: the grid where the track is mixed out. */
  tailGrid?: LocalGrid | null;
  /** LilyBloom Music: Beat This! over the opening (where it's mixed in) and the end (where. */
  headBeats?: BeatSide | null;
  tailBeats?: BeatSide | null;
  /** LilyBloom Music: YouTube serves this as a music video, not the song. */
  musicVideo?: boolean;
  /** LilyBloom Music: vocal curves over the opening and the end. */
  vocals?: VocalWindow[];
  analysisVersion: number;
  manualOverrides?: {
    bpm?: number;
    camelot?: CamelotKey;
    gridNudgeBeats?: number;
  };
}
