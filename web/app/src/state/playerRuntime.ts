import type { AutomixGraph } from '@/playback/automix';
import type { LoadedTrack, YouTubeEngine } from '@/playback/youtube/engine';
import type { PartyHooks } from './playerTypes';
export interface Deck {
  engine: YouTubeEngine;
  audio: HTMLAudioElement;
  /** The crossfade's share of the volume, 0–1. */
  gain: number;
}

/**
 * The player's shared mutable runtime: decks, the automix graph, the running
 * crossfade and the party hooks. The store (player.ts) and its sibling modules
 * (decks, queue, crossfade, version swap, media, restore) all read and write
 * this one object, so no module owns a private copy of playback state.
 */
export const runtime: {
  decks: Deck[] | null;
  decksPromise: Promise<Deck[]> | null;
  active: number;
  /** Position in seconds for a track restored on startup before the audio deck is loaded. */
  restoredPositionSec: number | null;
  /** Background prefetch state for a restored/synced track before the user clicks Play. */
  prefetching: { token: number; videoId: string; startPlay: boolean; seekToSec: number | null } | null;
  prefetchedVideoId: string | null;
  applyingPrefetch: boolean;
  /** The sleep timer's fade, 0–1, on top of the volume. */
  sleepGain: number;
  /** "After this song": called as the song ends, which then stops instead of moving on. */
  stopAfterTrack: (() => void) | null;
  graph: AutomixGraph | null;
  graphPromise: Promise<AutomixGraph | null> | null;
  /** The track AutoMix loaded on the back deck, for the handoff. */
  mixLoaded: { videoId: string; track: LoadedTrack } | null;
  /** A loop mix is running: the decks carry the sound and both elements are paused or held. */
  holding: boolean;
  stopKaraoke: (() => void) | null;
  karaokeSong: string | null;
  partyHooks: PartyHooks | null;
  /** Each load gets a number; an answer for an older one is dropped. */
  loadToken: number;
  /** Canonical positions of the queue before shuffle, for turning it off again. */
  canonical: Map<string, number> | null;
  fade: { token: number; frame: number; pending: boolean } | null;
} = {
  decks: null,
  decksPromise: null,
  active: 0,
  restoredPositionSec: null,
  prefetching: null,
  prefetchedVideoId: null,
  applyingPrefetch: false,
  sleepGain: 1,
  stopAfterTrack: null,
  graph: null,
  graphPromise: null,
  mixLoaded: null,
  holding: false,
  stopKaraoke: null,
  karaokeSong: null,
  partyHooks: null,
  loadToken: 0,
  canonical: null,
  fade: null,
};

export function setPartyHooks(hooks: PartyHooks | null): void {
  runtime.partyHooks = hooks;
}

export const intent = () => runtime.partyHooks?.onIntent();
export const inParty = () => !!runtime.partyHooks?.inParty();
