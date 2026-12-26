/** Apple Music's motion artwork, read and matched (no network here. */

export {
  albumIdOf,
  isCompilation,
  matches,
  MIN_SCORE,
  motionUrls,
  normalizeForMatch,
  ranked,
  score,
  songTerm,
  splitArtists,
  type AppleMotion,
} from './motionMatch';

export type MotionQuality = 'auto' | 'high' | 'low';
export type ConnectionTier = 'high' | 'medium' | 'low';

export interface NetworkConnectionLike {
  saveData?: boolean;
  effectiveType?: string;
  downlink?: number;
  type?: string;
}

export interface MotionLevelLike {
  width?: number;
  height?: number;
  bitrate?: number;
}

/** Classifies connection speed into high / medium / low for Auto artwork quality. */
export function connectionSpeedTier(conn: NetworkConnectionLike | null | undefined): ConnectionTier {
  if (!conn) return 'high';
  if (conn.saveData) return 'low';
  if (conn.effectiveType === 'slow-2g' || conn.effectiveType === '2g') return 'low';
  if (typeof conn.downlink === 'number' && Number.isFinite(conn.downlink) && conn.downlink > 0) {
    if (conn.downlink < 1.5) return 'low';
    if (conn.downlink < 5) return 'medium';
    return 'high';
  }
  if (conn.effectiveType === '3g') return 'medium';
  return 'high';
}

/** Returns HLS level indices sorted from lowest quality (index 0) to highest quality. */
export function rankedLevelIndices(levels: readonly MotionLevelLike[]): number[] {
  return levels
    .map((level, index) => ({
      index,
      pixels: (level.width ?? 0) * (level.height ?? 0),
      bitrate: level.bitrate ?? 0,
    }))
    .sort((a, b) => a.pixels - b.pixels || a.bitrate - b.bitrate)
    .map((entry) => entry.index);
}

/** Resolves HLS rendition selection for a requested animated artwork quality. */
export function resolveMotionLevelPlan(
  levels: readonly MotionLevelLike[],
  quality: MotionQuality,
  tier: ConnectionTier,
): { startLevel: number; lockedLevel: number; autoLevelCapping: number; ordered: number[] } {
  const ordered = rankedLevelIndices(levels);
  if (ordered.length === 0) {
    return { startLevel: -1, lockedLevel: -1, autoLevelCapping: -1, ordered };
  }
  const low = ordered[0]!;
  const mid = ordered[Math.floor((ordered.length - 1) / 2)]!;
  const high = ordered[ordered.length - 1]!;

  if (quality === 'high') {
    return { startLevel: high, lockedLevel: high, autoLevelCapping: -1, ordered };
  }
  if (quality === 'low') {
    return { startLevel: low, lockedLevel: low, autoLevelCapping: low, ordered };
  }
  if (tier === 'high') {
    return { startLevel: high, lockedLevel: -1, autoLevelCapping: -1, ordered };
  }
  if (tier === 'medium') {
    return { startLevel: mid, lockedLevel: -1, autoLevelCapping: mid, ordered };
  }
  return { startLevel: low, lockedLevel: low, autoLevelCapping: low, ordered };
}

export type MotionLayout = 'cover' | 'apple-hero';

export interface MotionPlacement {
  naturalAspect: number;
  objectFit: 'contain' | 'cover';
  objectPosition: string;
  preserveCenteredBox: boolean;
}

/** Computes aspect-preserving sizing and focal positioning for animated artwork.. */
export function resolveMotionPlacement({
  videoWidth,
  videoHeight,
  containerWidth,
  containerHeight,
  layout = 'cover',
  focalPoint,
}: {
  videoWidth: number;
  videoHeight: number;
  containerWidth: number;
  containerHeight: number;
  layout?: MotionLayout;
  focalPoint?: string;
}): MotionPlacement | null {
  if (videoWidth <= 0 || videoHeight <= 0) return null;
  const naturalAspect = videoWidth / videoHeight;
  const containerAspect = containerWidth > 0 && containerHeight > 0 ? containerWidth / containerHeight : naturalAspect;

  if (layout === 'apple-hero') {
    if (naturalAspect < 1.35) {
      return {
        naturalAspect,
        objectFit: 'contain',
        objectPosition: focalPoint ?? '50% 20%',
        preserveCenteredBox: true,
      };
    }
    const aspectDelta = Math.abs(naturalAspect - containerAspect);
    return {
      naturalAspect,
      objectFit: aspectDelta <= 0.04 ? 'contain' : 'cover',
      objectPosition: focalPoint ?? (containerAspect > naturalAspect ? '50% 22%' : '50% 50%'),
      preserveCenteredBox: false,
    };
  }

  const aspectDelta = Math.abs(naturalAspect - containerAspect);
  if (aspectDelta <= 0.06) {
    return {
      naturalAspect,
      objectFit: 'contain',
      objectPosition: focalPoint ?? '50% 50%',
      preserveCenteredBox: false,
    };
  }
  return {
    naturalAspect,
    objectFit: 'cover',
    objectPosition: focalPoint ?? (naturalAspect < containerAspect ? '50% 24%' : '50% 50%'),
    preserveCenteredBox: false,
  };
}

/** The floor a hit has to clear. */
