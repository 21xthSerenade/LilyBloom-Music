import '@uimaxbai/am-lyrics/am-lyrics.js';
import { useEffect, useMemo, useState } from 'react';
import { PillLoader } from '@/components/PillLoader';
import { useCanvas } from '@/data/spotify/canvas';
import type { LyricsResult } from '@/lyrics/repository';
import { sourceById, type LyricsSourceId } from '@/lyrics/sources';
import { useLyrics, useLyricsUi } from '@/lyrics/useLyrics';
import { useIsDarkTheme } from '@/lib/usePageTint';
import { isWordSynced } from '@/lyrics/model';
import { parseTtml } from '@/lyrics/parse';
import { setKaraokeSingable } from '@/playback/karaoke/store';
import { usePlayer } from '@/state/player';
import { KaraokeNote } from './KaraokeControl';
import { LyricsView, useLyricFont } from './lyricsPanel/LyricsView';
export { preloadLyricFont } from './lyricsPanel/LyricsView';
import {
  CanvasBackdrop,
  PermissionNotice,
  ProviderPicker,
  useUngranted,
} from './lyricsPanel/controls';

const panel = 'group/panel relative isolate flex min-h-0 flex-1 flex-col overflow-hidden';
const fullSizes =
  '[--lilybloom-lyric-size:26px] min-[980px]:[--lilybloom-lyric-size:30px] min-[1320px]:[--lilybloom-lyric-size:36px] min-[1680px]:[--lilybloom-lyric-size:42px]';

type CommittedLyrics = {
  videoId: string;
  result: LyricsResult | null | undefined;
  picked: LyricsSourceId | undefined;
};

/** The lyrics, with their provider picker and empty states: the side panel (report §7). */
export function LyricsPanel({
  variant = 'panel',
  deferMs = 0,
  paused = false,
  noBlur = false,
  darkSurface = false,
}: {
  variant?: 'panel' | 'full';
  deferMs?: number;
  paused?: boolean;
  noBlur?: boolean;
  /** Forces dark-glass styling inside the full-screen video overlay regardless of app light. */
  darkSurface?: boolean;
}) {
  const lyrics = useLyrics();
  const hasTrack = usePlayer((s) => s.nowPlaying !== null);
  const videoId = usePlayer((s) => s.nowPlaying?.videoId ?? '');
  const status = usePlayer((s) => s.status);
  const picked = useLyricsUi((s) => s.picked[videoId]);
  const ungranted = useUngranted();
  const canvas = useCanvas();
  const fontReady = useLyricFont();
  const [mountReady, setMountReady] = useState(deferMs === 0);
  useEffect(() => {
    if (mountReady) return;
    const t = setTimeout(() => setMountReady(true), deferMs);
    return () => clearTimeout(t);
  }, [mountReady, deferMs]);
  const [committed, setCommitted] = useState<CommittedLyrics | null>(() =>
    hasTrack && videoId && status !== 'loading' ? { videoId, result: lyrics.data, picked } : null,
  );
  useEffect(() => {
    if (!hasTrack || !videoId) {
      setCommitted(null);
      return;
    }
    if (status === 'loading') return;
    setCommitted((prev) =>
      prev && prev.videoId === videoId && prev.result === lyrics.data && prev.picked === picked
        ? prev
        : { videoId, result: lyrics.data, picked },
    );
  }, [hasTrack, videoId, status, lyrics.data, picked]);

  const holdingPrevious =
    status === 'loading' &&
    committed !== null &&
    committed.videoId !== videoId &&
    Boolean(committed.result);
  const displayVideoId = holdingPrevious ? committed.videoId : videoId;
  const displayResult = holdingPrevious ? committed.result : lyrics.data;
  const displayPicked = holdingPrevious ? committed.picked : picked;
  const waitingForTrackOrLyrics =
    !holdingPrevious &&
    (status === 'loading' ||
      (lyrics.isPending && (lyrics.fetchStatus !== 'idle' || status !== 'error')) ||
      (lyrics.isFetching && !displayResult) ||
      (Boolean(displayResult) && !fontReady));
  const full = variant === 'full';
  const singable = useMemo(
    () => !holdingPrevious && !!lyrics.data && parseTtml(lyrics.data.ttml).some(isWordSynced),
    [holdingPrevious, lyrics.data],
  );
  useEffect(() => setKaraokeSingable(singable ? videoId : null), [singable, videoId]);
  const isDarkTheme = useIsDarkTheme();
  const isLightPanel = !full && !canvas && !darkSurface && !isDarkTheme;
  const panelThemeClass = full
    ? ''
    : canvas || darkSurface
      ? '[--systemPrimary:#ffffffeb] [--systemSecondary:#ffffffa3] [--labelDivider:#ffffff1f]'
      : isDarkTheme
        ? ''
        : '[--systemPrimary:#222225] [--systemSecondary:#6e6e73] [--labelDivider:#0000001a] [--lyrics-inactive:color-mix(in_srgb,#222225_36%,transparent)]';
  const empty = full
    ? 'flex flex-1 flex-col items-center justify-center gap-2 px-6 text-center type-title-3 text-secondary'
    : 'flex flex-1 flex-col items-center justify-center gap-2 px-6 pb-20 text-center type-[400_12px/16px] text-secondary';
  const emptyTitle = full ? 'type-title-1-emphasized text-primary' : 'type-[600_12px/16px]';

  return (
    <div
      className={full ? `${panel} ${fullSizes}` : `${panel} ${panelThemeClass}`}
      style={full ? { contain: 'layout style' } : undefined}
      data-light-lyrics={isLightPanel ? '' : undefined}
    >
      {canvas && variant === 'panel' && !darkSurface && <CanvasBackdrop url={canvas} />}
      <ProviderPicker
        current={displayResult?.source ?? null}
        full={full}
        videoId={displayVideoId}
        flushTop={darkSurface}
        singable={singable}
      />
      <KaraokeNote singable={singable} />
      {!holdingPrevious && ungranted.length > 0 && !displayResult && !lyrics.isFetching && (
        <PermissionNotice origins={ungranted} />
      )}
      {!hasTrack ? (
        <div className={empty}>
          <p className={emptyTitle}>No lyrics available</p>
          <p>Play a song to see its lyrics here.</p>
        </div>
      ) : waitingForTrackOrLyrics ? (
        <div className={empty}>
          <PillLoader size={24} />
        </div>
      ) : displayResult ? (
        mountReady ? (
          <LyricsView
            ttml={displayResult.ttml}
            full={full}
            trackId={displayVideoId}
            paused={paused || holdingPrevious}
            noBlur={noBlur}
            hasCanvas={Boolean(canvas)}
            darkSurface={darkSurface}
          />
        ) : (
          <div className="min-h-0 flex-1" />
        )
      ) : displayPicked ? (
        <div className={empty}>
          <p className={emptyTitle}>Not on {sourceById(displayPicked)?.label ?? 'this provider'}</p>
          <p>This provider hasn’t got this song. Pick another, or Best available, in the list above.</p>
        </div>
      ) : (
        <div className={empty}>
          <p className={emptyTitle}>No lyrics available</p>
          <p>None of the lyric providers has this song. Try another in the list above.</p>
        </div>
      )}
    </div>
  );
}
