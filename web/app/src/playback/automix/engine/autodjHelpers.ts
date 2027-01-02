import type { TrackAnalysis } from '../analysis/types';
import type { Deck } from './deck';
import type { QueuedTrack } from './autodjTypes';
export function tags(t: QueuedTrack) {
  return { title: t.title, artist: t.artist };
}

/** A track with no analysis yet: no grid, so the scheduler takes AutoMix's plain-crossfade. */
export function stubAnalysis(t: QueuedTrack, durationSec: number): TrackAnalysis {
  return {
    fileKey: t.videoId,
    path: `youtube:${t.videoId}`,
    tags: tags(t),
    durationSec,
    bpm: null,
    beatIntervalSec: null,
    firstDownbeatSec: null,
    gridConfidence: 0,
    camelot: null,
    keyName: null,
    keyConfidence: 0,
    energy: 0.5,
    energyCurve: [],
    introEndSec: null,
    outroStartSec: null,
    analysisVersion: 0,
  };
}

/** The glide's last step lands at blend end + 24 s. */
export function releaseWhenSettled(deck: Deck, isCurrent: () => boolean) {
  const check = () => {
    if (!isCurrent()) return;
    const now = deck.ctx.currentTime;
    if (Math.abs(deck.timeline.rateAt(now + 60) - deck.timeline.rateAt(now)) < 1e-6) deck.release();
    else setTimeout(check, 1000);
  };
  setTimeout(check, 1000);
}
