// From AutoMix (https://github.com/heydavidf/automix), Copyright (C) 2026 David Finnegan.
// AGPL-3.0-only: see ./LICENSE and ./NOTICE.md in playback/automix.

/** Analysis worker: essentia.js (WASM) for BPM/ticks/key. */
import { EssentiaWASM } from 'essentia.js/dist/essentia-wasm.es.js';
import Essentia from 'essentia.js/dist/essentia.js-core.es.js';
import { fitGrid, normalizeTempo, findDownbeat } from './beatgrid';
import { energyCurve, detectIntroOutro } from './energy';
import { toCamelot } from './camelot';
import type { BeatSide, LocalGrid, VocalWindow } from './types';

export interface AnalyzeRequest {
  type: 'analyze';
  fileKey: string;
  /** Mono, 44.1 kHz: essentia's key, energy and fallback rhythm. */
  samples: Float32Array;
  sampleRate: number;
}

export interface AnalyzeResponse {
  type: 'result' | 'error';
  fileKey: string;
  message?: string;
  result?: AnalysisResult;
}

export interface AnalysisResult {
  bpm: number | null;
  beatIntervalSec: number | null;
  firstDownbeatSec: number | null;
  gridConfidence: number;
  camelot: { num: number; letter: 'A' | 'B' } | null;
  keyName: string | null;
  keyConfidence: number;
  energy: number;
  energyCurve: number[];
  introEndSec: number | null;
  outroStartSec: number | null;
  tailGrid: LocalGrid | null;
  headBeats: BeatSide | null;
  tailBeats: BeatSide | null;
  vocals: VocalWindow[];
}

const ready = new Promise<void>((resolve) => {
  if (EssentiaWASM.calledRun) resolve();
  else EssentiaWASM.onRuntimeInitialized = () => resolve();
});

let essentia: Essentia | null = null;

self.onmessage = async (ev: MessageEvent<AnalyzeRequest>) => {
  const { fileKey, samples, sampleRate } = ev.data;
  try {
    await ready;
    essentia ??= new Essentia(EssentiaWASM);
    const result = analyze(essentia, samples, sampleRate);
    postMessage({ type: 'result', fileKey, result } satisfies AnalyzeResponse);
  } catch (e) {
    postMessage({ type: 'error', fileKey, message: String(e) } satisfies AnalyzeResponse);
  }
};

function analyze(ess: Essentia, samples: Float32Array, sampleRate: number): AnalysisResult {
  const durationSec = samples.length / sampleRate;
  const head = rhythmGrid(ess, samples, sampleRate, 0, Math.min(durationSec, HEAD_SEC));
  const tailGrid = durationSec > HEAD_SEC ? rhythmGrid(ess, samples, sampleRate, Math.max(0, durationSec - TAIL_SEC), durationSec) : head;
  const bpm = head?.bpm ?? tailGrid?.bpm ?? null;
  const beatIntervalSec = head?.beatIntervalSec ?? null;
  const firstDownbeatSec = head?.firstDownbeatSec ?? null;
  const gridConfidence = head?.gridConfidence ?? 0;

  // --- key ---
  const vec = ess.arrayToVector(samples);
  let key: ReturnType<Essentia['KeyExtractor']>;
  try {
    key = ess.KeyExtractor(vec);
  } finally {
    vec.delete();
  }
  const camelot = toCamelot(key.key, key.scale);

  // --- energy / structure ---
  const windowSec = (beatIntervalSec ?? tailGrid?.beatIntervalSec) ? (beatIntervalSec ?? tailGrid!.beatIntervalSec) * 16 : 4;
  const curve = energyCurve(samples, sampleRate, windowSec);
  const { introEndSec, outroStartSec } = detectIntroOutro(curve, windowSec, durationSec);
  const energy = curve.reduce((a, b) => a + b, 0) / Math.max(1, curve.length);

  return {
    bpm,
    beatIntervalSec,
    firstDownbeatSec,
    gridConfidence,
    camelot,
    keyName: `${key.key} ${key.scale}`,
    keyConfidence: key.strength,
    energy,
    energyCurve: curve,
    introEndSec,
    outroStartSec,
    tailGrid,
    headBeats: null,
    tailBeats: null,
    vocals: [],
  };
}

/** LilyBloom Music: essentia's "excellent" beat-tracking confidence. */
const ESS_EXCELLENT = 3.5;
/** LilyBloom Music: the residual a steady beat still shows. */
const TICK_JITTER_MS = 20;

/** LilyBloom Music: how much of the opening the mix-in grid is fitted to. */
const HEAD_SEC = 100;
/** LilyBloom Music: how much of the end the mix-out grid is fitted to (a 32-bar blend at. */
const TAIL_SEC = 120;

/** AutoMix's rhythm step (RhythmExtractor2013 -> fitGrid -> downbeat -> confidence) over. */
function rhythmGrid(ess: Essentia, samples: Float32Array, sampleRate: number, startSec: number, endSec: number): LocalGrid | null {
  const slice = samples.subarray(Math.round(startSec * sampleRate), Math.round(endSec * sampleRate));
  const vec = ess.arrayToVector(slice);
  try {
    const rhythm = ess.RhythmExtractor2013(vec, 208, 'multifeature', 60);
    const ticks = ess.vectorToArray(rhythm.ticks);
    rhythm.ticks.delete();
    rhythm.estimates.delete();
    rhythm.bpmIntervals.delete();
    const essConfidence = Math.max(0, Math.min(1, rhythm.confidence / ESS_EXCELLENT));
    const rawFit = fitGrid(ticks);
    if (!rawFit) return null;
    const fit = normalizeTempo(rawFit);
    const db = findDownbeat(slice, sampleRate, fit.beatIntervalSec, fit.offsetSec);
    return {
      bpm: fit.bpm,
      beatIntervalSec: fit.beatIntervalSec,
      firstDownbeatSec: startSec + db.firstDownbeatSec,
      gridConfidence: essConfidence * Math.exp(-Math.max(0, fit.residualMs - TICK_JITTER_MS) / 50) * (0.5 + 0.5 * db.confidence),
    };
  } finally {
    vec.delete();
  }
}
