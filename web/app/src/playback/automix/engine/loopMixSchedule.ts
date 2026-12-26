import type { LoopChange, LoopDeck } from './loopDeck';
import type { LoopMixPlan, LoopMixTimes } from './loopMix';

/** Bars after the incoming loop lets go before its <audio> element takes over. */
const SETTLE_BARS = 2;
const HANDOVER_SEC = 0.025;
const BASS_CUT_DB = -18;

export function scheduleLoopMix(plan: LoopMixPlan, outDeck: LoopDeck, inDeck: LoopDeck, t0: number): LoopMixTimes {
  const { out, in: inn, fold } = plan;
  const beats = plan.totalBars * 4;
  const settleBeats = Math.round(SETTLE_BARS * 4 / fold);
  const rampFrom = plan.enterBars * 4;
  const rampTo = (plan.enterBars + plan.rampBars) * 4;
  const target = inn.bpm / fold;

  const tempo = (k: number) =>
    k < rampFrom ? out.bpm : k >= rampTo ? target : out.bpm + ((target - out.bpm) * (k - rampFrom + 0.5)) / (rampTo - rampFrom);
  const beatTimes = [t0];
  for (let k = 0; k < beats + settleBeats; k++) beatTimes.push(beatTimes[k]! + 60 / tempo(k));

  const outLoopBeats = out.bars * 4;
  const inLoopBeats = inn.bars * 4;
  const inPerBeat = fold * inn.beatSec;
  const outChanges: LoopChange[] = [];
  const inChanges: LoopChange[] = [];
  for (let k = 0; k < beats; k++) {
    const t = beatTimes[k]!;
    const T = tempo(k);
    outChanges.push({
      output: t,
      input: out.loop[0] + (k % outLoopBeats) * out.beatSec,
      rate: T * out.beatSec / 60,
      active: true,
      loop: out.loop,
    });
    inChanges.push({
      output: t,
      input: inn.loop[0] + ((k * fold) % inLoopBeats) * inn.beatSec,
      rate: (T * inPerBeat) / 60,
      active: true,
      loop: inn.loop,
    });
  }
  const releaseAt = beatTimes[beats]!;
  outChanges.push({ output: releaseAt + 0.05, input: out.loop[0], rate: 1, active: false, loop: null });
  inChanges.push({ output: releaseAt, input: inn.loop[1], rate: 1, active: true, loop: null });
  const elementAt = beatTimes[beats + settleBeats]!;
  const elementTrackTime = inn.loop[1] + (elementAt - releaseAt);
  inChanges.push({ output: elementAt + 0.1, input: elementTrackTime + 0.1, rate: 1, active: false, loop: null });
  outDeck.schedule(outChanges);
  inDeck.schedule(inChanges);

  const og = outDeck.gain.gain;
  const ig = inDeck.gain.gain;
  og.cancelScheduledValues(0);
  ig.cancelScheduledValues(0);
  og.setValueAtTime(0, t0 - HANDOVER_SEC);
  og.linearRampToValueAtTime(1, t0);
  const enterEnd = beatTimes[rampFrom]!;
  const rampEnd = beatTimes[rampTo]!;
  ig.setValueAtTime(0, t0);
  ig.linearRampToValueAtTime(0.55, enterEnd);
  og.setValueAtTime(1, enterEnd);
  og.linearRampToValueAtTime(0.6, rampEnd);
  ig.linearRampToValueAtTime(1, rampEnd);
  og.linearRampToValueAtTime(0, releaseAt);
  ig.setValueAtTime(1, elementAt);
  ig.linearRampToValueAtTime(0, elementAt + HANDOVER_SEC);

  const mid = beatTimes[Math.round((rampFrom + rampTo) / 2)]!;
  const bar = 4 * (60 / tempo(Math.round((rampFrom + rampTo) / 2)));
  inDeck.eq.setGainAt('low', BASS_CUT_DB, t0);
  outDeck.eq.rampGain('low', 0, BASS_CUT_DB, mid - bar / 2, bar);
  inDeck.eq.rampGain('low', BASS_CUT_DB, 0, mid - bar / 2, bar);
  const hp = outDeck.sweep.highpass.frequency;
  hp.setValueAtTime(20, rampEnd);
  hp.exponentialRampToValueAtTime(1500, releaseAt);

  return { t0, beatTimes, handoffAt: mid, releaseAt, elementAt, elementTrackTime };
}

/** Where a deck is in its song right now, for settling a cancelled mix onto the <audio>. */
export function deckTrackTime(deck: LoopDeck): number {
  return deck.inputTime;
}

/** Where a song is in its own seconds at AudioContext time [t] during the loop mix. */
export function mixPositionAt(plan: LoopMixPlan, times: LoopMixTimes, side: 'out' | 'in', t: number): number | null {
  const bt = times.beatTimes;
  if (t < times.t0) return null;
  const beats = plan.totalBars * 4;
  if (side === 'in' && t >= times.releaseAt) return plan.in.loop[1] + (t - times.releaseAt);
  if (side === 'out' && t >= times.releaseAt) return null;
  let k = 0;
  while (k + 1 < bt.length && bt[k + 1]! <= t) k++;
  const frac = Math.min(1, (t - bt[k]!) / (bt[k + 1]! - bt[k]!));
  if (k >= beats) return null;
  if (side === 'out') return plan.out.loop[0] + ((k % (plan.out.bars * 4)) + frac) * plan.out.beatSec;
  return plan.in.loop[0] + (((k * plan.fold) % (plan.in.bars * 4)) + frac * plan.fold) * plan.in.beatSec;
}

/** Where in its beat the mix is at [t], 0 on the beat and rising to 1. */
export function mixBeatPhaseAt(times: LoopMixTimes, t: number): number | null {
  const bt = times.beatTimes;
  if (t < times.t0 || t >= bt[bt.length - 1]!) return null;
  let k = 0;
  while (k + 1 < bt.length && bt[k + 1]! <= t) k++;
  return (t - bt[k]!) / (bt[k + 1]! - bt[k]!);
}
