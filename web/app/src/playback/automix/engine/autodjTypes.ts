import type { Deck } from './deck';
import type { LoopDeck } from './loopDeck';
import { OUT_SEARCH_SEC, type LoopMixPlan, type SungSpans } from './loopMix';
import type { Candidate } from './selector';
import type { TransitionPlan } from './transition-scheduler';
export type AutoDJState = 'idle' | 'playing' | 'scheduled';
export interface QueuedTrack {
  videoId: string;
  title: string;
  artist: string;
}

/** What the player gives the mix loop: its decks and its queue. */
export interface AutomixHost {
  ctx: AudioContext;
  /** The deck in front (the one the app shows and controls). */
  front(): Deck;
  back(): Deck;
  /** The track in front, if one is playing. */
  current(): QueuedTrack | null;
  /** What the queue plays next on its own (repeat and AutoPlay applied), or null at the end. */
  next(): QueuedTrack | null;
  /** Loads [videoId] onto the back deck, paused. */
  loadBack(videoId: string): Promise<boolean>;
  /** The blend's midpoint: the incoming track becomes the one playing. */
  handoff(): void;
  /** The blend is over: the old deck can let go of its track. */
  finished(): void;
  /** LilyBloom Music: the two stretch decks the loop mix plays on (built on first use). */
  loopDecks(): Promise<[LoopDeck, LoopDeck]>;
  /** LilyBloom Music: where [videoId] is sung, from its synced lyrics; null when it has none. */
  sungSpans(videoId: string): Promise<SungSpans | null>;
  /** LilyBloom Music: while a loop mix runs, the elements are paused and started by the mix. */
  hold(on: boolean): void;
}

export interface AutoDJSnapshot {
  state: AutoDJState;
  currentKey: string | null;
  nextKey: string | null;
  nextLoaded: boolean;
  candidates: Candidate[];
  /** AudioContext time of the next blend start, when scheduled. */
  transitionAt: number | null;
  transitionDuration: number | null;
  plan: TransitionPlan | null;
  /** The stretch of the playing (outgoing) track the next blend covers. */
  window: MixWindow | null;
  /** Seconds until the blend starts (negative once it has), when scheduled. */
  startsInSec: number | null;
  /** The outgoing track's beat at the rate it plays, for a pulse in time with the blend. */
  beatSec: number | null;
  /** LilyBloom Music: the loop mix planned or running, for stats for nerds. */
  loop: LoopMixPlan | null;
}

export interface MixWindow {
  videoId: string;
  startSec: number;
  endSec: number;
}

export const PRELOAD_WINDOW_SEC = 60;
/** LilyBloom Music: the loop mix is prepared (bars chosen. */
export const LOOP_PREPARE_SEC = OUT_SEARCH_SEC + 40;
/** LilyBloom Music: the outgoing loop starts at least this far ahead of the playhead when. */
export const LOOP_SETUP_SEC = 15;
export const SCHEDULE_WINDOW_SEC = 12;
export const EMERGENCY_REMAINING_SEC = 10;

/** The auto-mix loop: preload the queue's next track into the idle deck as the mix-out. */
