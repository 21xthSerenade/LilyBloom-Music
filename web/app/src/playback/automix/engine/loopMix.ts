import type { BeatSide, TrackAnalysis, VocalWindow } from '../analysis/types';
export { deckTrackTime, mixBeatPhaseAt, mixPositionAt, scheduleLoopMix } from './loopMixSchedule';

/** The longest loop, in each song's own bars. */
export const LOOP_BARS = 4;
/** Loop lengths tried, longest first: a 1-bar instrumental loop beats a 4-bar one with a. */
const LOOP_LENGTHS = [4, 2, 1] as const;
/** Bars the incoming loop takes to come in at the outgoing tempo. */
const ENTER_BARS = 4;
/** Bars the outgoing loop takes to drain away once the tempo has arrived. */
const EXIT_BARS = 2;
/** The fastest the master tempo moves: past this a ramp is heard as a lurch, not a mix. */
const MAX_BPM_PER_BAR = 2.5;
const MIN_RAMP_BARS = 2;
const MAX_RAMP_BARS = 24;
/** A vocal-mask frame above this is sung. */
const VOCAL_ACTIVE = 0.25;
/** Share of sung mask frames a loop may still have (a breath). */
const MAX_SUNG_SHARE = 0.03;
const MAX_SUNG_RUN_SEC = 0.2;
/** Clear time before a loop: a line still ending as the loop starts would be cut and. */
const LYRIC_GUARD_SEC = 0.3;
/** A synced line is padded this much at its start (lead-in breath) and its end (the. */
const LYRIC_LEAD_SEC = 0.15;
const LYRIC_TAIL_SEC = 0.35;
/** A loop quieter than this share of the stretch around it is a breakdown or a fade. */
const MIN_LOUDNESS = 0.6;
/** How far from the end the outgoing loop is looked for. */
export const OUT_SEARCH_SEC = 60;
export const IN_SEARCH_SEC = 45;
/** Seconds of each song decoded for the decks: the search span plus room around it. */
export const OUT_REGION_SEC = OUT_SEARCH_SEC + 5;
export const IN_REGION_SEC = IN_SEARCH_SEC + 40;
/** Element <-> deck handovers: identical audio crossed this quickly is heard as one. */

/** Where a song is sung, in its own seconds, from its synced lyrics. */
export type SungSpans = [number, number][];

/** The part of a decoded song the loop mix reads and plays. */
export interface PcmRegion {
  sampleRate: number;
  /** The whole song's length, as decoded. */
  duration: number;
  /** Where [channels] start, in the song's seconds. */
  startSec: number;
  /** One or two channels, of equal length. */
  channels: Float32Array[];
}

/** Copies [startSec, endSec) of. */
export function regionOf(buffer: AudioBuffer, startSec: number, endSec: number): PcmRegion {
  const from = Math.max(0, Math.floor(startSec * buffer.sampleRate));
  const to = Math.min(buffer.length, Math.ceil(endSec * buffer.sampleRate));
  const channels: Float32Array[] = [];
  for (let c = 0; c < Math.min(2, buffer.numberOfChannels); c++) channels.push(buffer.getChannelData(c).slice(from, to));
  return { sampleRate: buffer.sampleRate, duration: buffer.duration, startSec: from / buffer.sampleRate, channels };
}

export interface LoopPick {
  key: string;
  /** Track seconds. */
  loop: [number, number];
  /** The loop's length in this song's own bars: 4, or 2 or 1 when no 4 clean bars were found. */
  bars: number;
  /** Track seconds per beat on this song's grid. */
  beatSec: number;
  bpm: number;
  /** Share of the loop that is sung (0-1); 0 when the lyrics vouch for it. */
  vocal: number | null;
  /** What said the loop is instrumental: the synced lyrics, or the vocal mask. */
  checkedBy: 'lyrics' | 'mask';
}

export interface LoopMixPlan {
  out: LoopPick;
  in: LoopPick;
  /** Incoming beats per outgoing beat: 1, or 2 / 0.5 when double or half time is closer. */
  fold: number;
  enterBars: number;
  rampBars: number;
  exitBars: number;
  /** Outgoing bars from the outgoing loop's start to the incoming loop's release. */
  totalBars: number;
}

/** What a plan becomes once it's on the clock. */
export interface LoopMixTimes {
  /** The outgoing element reaches its loop start; the decks take over. */
  t0: number;
  /** Beat k of the mix, in outgoing beats. */
  beatTimes: number[];
  /** Middle of the ramp: the app moves to the incoming song. */
  handoffAt: number;
  /** The incoming loop lets go. */
  releaseAt: number;
  /** The incoming <audio> element takes over, at this track position. */
  elementAt: number;
  elementTrackTime: number;
}

/** The bars to loop on each side, or null when there is no loop mix to make. */
export function planLoopMix(
  out: TrackAnalysis,
  outRegion: PcmRegion,
  inn: TrackAnalysis,
  inRegion: PcmRegion,
  earliestOutSec: number,
  sung: { out?: SungSpans | null; in?: SungSpans | null } = {},
): LoopMixPlan | null {
  if (!out.beatIntervalSec || out.firstDownbeatSec === null || !out.bpm) return null;
  if (!inn.beatIntervalSec || inn.firstDownbeatSec === null || !inn.bpm) return null;
  if (out.musicVideo || inn.musicVideo) return null;
  const outBar = out.beatIntervalSec * 4;
  const inBar = inn.beatIntervalSec * 4;

  const outEnd = Math.min(out.durationSec - 0.5, outRegion.duration - 0.1);
  const outFirst = Math.max(earliestOutSec, out.durationSec - OUT_SEARCH_SEC);
  const outPick = firstClean(
    (bars) => loopsBetween(out.tailBeats, out.firstDownbeatSec!, outBar, outFirst, outEnd, bars).reverse(),
    outRegion,
    out.vocals ?? [],
    sung.out ?? null,
    out.beatIntervalSec,
  );
  if (outPick === null) return null;

  const inEnd = Math.min(IN_SEARCH_SEC + LOOP_BARS * inBar, inRegion.duration - 20);
  const inPick = firstClean(
    (bars) => loopsBetween(inn.headBeats, inn.firstDownbeatSec!, inBar, 0, inEnd, bars),
    inRegion,
    inn.vocals ?? [],
    sung.in ?? null,
    inn.beatIntervalSec,
  );
  if (inPick === null) return null;
  const outBeat = (outPick.end - outPick.start) / (outPick.bars * 4);
  const inBeat = (inPick.end - inPick.start) / (inPick.bars * 4);
  const outBpm = 60 / outBeat;
  const inBpm = 60 / inBeat;

  const fold = [1, 2, 0.5].reduce((best, f) =>
    Math.abs(Math.log(inBpm / f / outBpm)) < Math.abs(Math.log(inBpm / best / outBpm)) ? f : best,
  );
  const target = inBpm / fold;
  const rampBars = Math.min(MAX_RAMP_BARS, Math.max(MIN_RAMP_BARS, Math.ceil(Math.abs(target - outBpm) / MAX_BPM_PER_BAR)));
  const inLoopOutBars = inPick.bars / fold;
  const totalBars = Math.ceil((ENTER_BARS + rampBars + EXIT_BARS) / inLoopOutBars) * inLoopOutBars;

  const pick = (key: string, p: Clean, beatSec: number, bpm: number): LoopPick => ({
    key,
    loop: [p.start, p.end],
    bars: p.bars,
    beatSec,
    bpm,
    vocal: p.vocal,
    checkedBy: p.checkedBy,
  });
  return {
    out: pick(out.fileKey, outPick, outBeat, outBpm),
    in: pick(inn.fileKey, inPick, inBeat, inBpm),
    fold,
    enterBars: ENTER_BARS,
    rampBars,
    exitBars: totalBars - ENTER_BARS - rampBars,
    totalBars,
  };
}

type Span = { start: number; end: number };
type Clean = Span & { bars: number; vocal: number | null; checkedBy: 'lyrics' | 'mask' };

/** [bars]-bar loops lying in [from, to]. */
function loopsBetween(side: BeatSide | null | undefined, anchor: number, bar: number, from: number, to: number, bars: number): Span[] {
  const loops: Span[] = [];
  if (side && side.downbeats.length >= bars + 1) {
    const beat = 60 / side.bpm;
    const downs = side.downbeats;
    for (const start of downs) {
      if (start < from) continue;
      const target = start + bars * 4 * beat;
      const end = downs.reduce((best, d) => (Math.abs(d - target) < Math.abs(best - target) ? d : best), downs[0]!);
      if (Math.abs(end - target) > beat / 4 || end > to) continue;
      loops.push({ start, end });
    }
    if (loops.length) return loops;
  }
  if (to < from) return loops;
  const len = bars * bar;
  for (let t = anchor + Math.ceil((from - anchor) / bar) * bar; t + len <= to; t += bar) loops.push({ start: t, end: t + len });
  return loops;
}

/** The first loop (in the order [candidates] gives) that is instrumental and grooves. */
function firstClean(
  candidates: (bars: number) => Span[],
  region: PcmRegion,
  vocals: VocalWindow[],
  sung: SungSpans | null,
  beatSec: number,
): Clean | null {
  for (const bars of LOOP_LENGTHS) {
    const loops = candidates(bars);
    if (!loops.length) continue;
    const barLoud = (l: Span) =>
      Math.min(...Array.from({ length: bars }, (_, b) => rms(region, l.start + (b * (l.end - l.start)) / bars, l.start + ((b + 1) * (l.end - l.start)) / bars)));
    const louds = loops.map(barLoud);
    const typical = [...louds].sort((a, b) => a - b)[Math.floor(louds.length * 0.6)] ?? 0;
    for (let i = 0; i < loops.length; i++) {
      const l = loops[i]!;
      if (louds[i]! < typical * MIN_LOUDNESS || louds[i]! <= 0.01) continue;
      if (sung) {
        const from = l.start - LYRIC_GUARD_SEC;
        if (sung.some(([a, b]) => a < l.end && b > from)) continue;
        return { ...l, bars, vocal: 0, checkedBy: 'lyrics' };
      }
      const m = maskStats(vocals, l.start - beatSec, l.end);
      if (!m || m.share > MAX_SUNG_SHARE || m.longestRunSec > MAX_SUNG_RUN_SEC) continue;
      return { ...l, bars, vocal: m.share, checkedBy: 'mask' };
    }
  }
  return null;
}

/** How much of. */
export function maskStats(windows: VocalWindow[], from: number, to: number): { share: number; longestRunSec: number } | null {
  let sung = 0;
  let n = 0;
  let covered = 0;
  let run = 0;
  let longest = 0;
  let fps = 1;
  for (const w of windows) {
    const a = Math.max(0, Math.ceil((from - w.startSec) * w.fps));
    const b = Math.min(w.curve.length, Math.floor((to - w.startSec) * w.fps));
    for (let i = a; i < b; i++) {
      n++;
      if (w.curve[i]! > VOCAL_ACTIVE) {
        sung++;
        run++;
        longest = Math.max(longest, run);
      } else run = 0;
    }
    if (b > a) {
      covered += (b - a) / w.fps;
      fps = w.fps;
    }
  }
  return n && covered >= (to - from) * 0.8 ? { share: sung / n, longestRunSec: longest / fps } : null;
}

/** Share of. */
export function sungShare(windows: VocalWindow[], from: number, to: number): number | null {
  return maskStats(windows, from, to)?.share ?? null;
}

/** A song's sung stretches from its synced lyric lines. */
export function sungSpansFromLines(lines: { timeMs: number; endMs: number | null; blank: boolean }[]): SungSpans {
  const spans: SungSpans = [];
  const sorted = [...lines].sort((a, b) => a.timeMs - b.timeMs);
  sorted.forEach((l, i) => {
    if (l.blank) return;
    const start = l.timeMs / 1000;
    const next = sorted.slice(i + 1).find((n) => n.timeMs > l.timeMs)?.timeMs;
    const end = l.endMs !== null && l.endMs > l.timeMs ? l.endMs / 1000 : Math.min(start + 10, (next ?? l.timeMs + 10_000) / 1000);
    spans.push([start - LYRIC_LEAD_SEC, end + LYRIC_TAIL_SEC]);
  });
  return spans;
}

function rms(region: PcmRegion, from: number, to: number): number {
  const data = region.channels[0]!;
  const a = Math.max(0, Math.floor((from - region.startSec) * region.sampleRate));
  const b = Math.min(data.length, Math.floor((to - region.startSec) * region.sampleRate));
  let ss = 0;
  let n = 0;
  for (let i = a; i < b; i += 16) {
    ss += data[i]! * data[i]!;
    n++;
  }
  return n ? Math.sqrt(ss / n) : 0;
}

/** Schedules the whole mix on the two loop decks. */
