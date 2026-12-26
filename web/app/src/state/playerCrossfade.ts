import { useKaraoke } from '@/playback/karaoke/store';
import { trackLog } from '@/playback/trackLog';
import { metaOf } from './playerTrackHints';
import { inParty, runtime } from './playerRuntime';
import { usePlayer } from './player';
import { applyVolumes } from './playerDecks';
import { convertMusicOnly, musicOnlyActive, musicOnlyAnswered } from './playerMusicOnly';
import { advance, afterTrackStarted, planNext } from './playerQueue';
import { applyTrack } from './playerMedia';
export const FADE_STEP_MS = 40;
export function cancelCrossfade() {
  if (runtime.graph && (runtime.graph.dj.mixing || runtime.mixLoaded)) {
    runtime.mixLoaded = null;
    runtime.graph.dj.cancel();
    if (runtime.decks) void runtime.decks[1 - runtime.active]!.engine.stop().catch(() => {});
  } else runtime.graph?.dj.cancel();
  if (!runtime.fade) return;
  clearTimeout(runtime.fade.frame);
  const wasPending = runtime.fade.pending;
  runtime.fade = null;
  if (!runtime.decks) return;
  void runtime.decks[1 - runtime.active]!.engine.stop().catch(() => {});
  runtime.decks[runtime.active]!.gain = 1;
  applyVolumes();
  if (wasPending) runtime.loadToken++;
}

/** Called as the track in front plays: within the crossfade length of its end. */
export function maybeCrossfade() {
  const state = usePlayer.getState();
  if (!runtime.decks || runtime.fade || runtime.stopAfterTrack || state.automix || !state.crossfadeSec || state.status !== 'playing') return;
  if (useKaraoke.getState().on) return;
  const front = runtime.decks[runtime.active]!;
  const remaining = front.audio.duration - front.audio.currentTime;
  if (!Number.isFinite(remaining) || remaining > state.crossfadeSec || remaining < 1) return;
  const plan = planNext(true);
  if (!plan || plan.kind !== 'index') return;

  const entry = plan.queue[plan.index]!;
  if (musicOnlyActive() && !musicOnlyAnswered.has(entry.track.videoId)) {
    void convertMusicOnly(plan.index);
    return;
  }

  const back = runtime.decks[1 - runtime.active]!;
  const token = ++runtime.loadToken;
  runtime.fade = { token, frame: 0, pending: true };
  back.gain = 0;
  applyVolumes();
  trackLog.i(`crossfading into the next track over ${Math.round(remaining)}s`, entry.track.videoId);

  back.engine
    .load(entry.track.videoId, { autoplay: true, meta: metaOf(entry.track), inParty: inParty() })
    .then((track) => {
      if (!runtime.fade || runtime.fade.token !== token || !runtime.decks) return;
      runtime.fade.pending = false;
      const from = front;
      const to = back;
      runtime.active = 1 - runtime.active;
      usePlayer.setState((s) => ({ queue: plan.queue, index: plan.index, deck: s.deck + 1, status: 'playing' }));
      applyTrack(track, entry.track);
      afterTrackStarted();

      const length = Math.max(0.5, Math.min(from.audio.duration - from.audio.currentTime, usePlayer.getState().crossfadeSec)) * 1000;
      const started = performance.now();
      const step = () => {
        if (!runtime.fade || runtime.fade.token !== token) return;
        const t = Math.min(1, (performance.now() - started) / length);
        from.gain = Math.cos((t * Math.PI) / 2);
        to.gain = Math.sin((t * Math.PI) / 2);
        applyVolumes();
        if (t < 1 && !from.audio.ended) runtime.fade.frame = window.setTimeout(step, FADE_STEP_MS);
        else {
          runtime.fade = null;
          to.gain = 1;
          from.gain = 1;
          void from.engine.stop().catch(() => {});
          applyVolumes();
        }
      };
      step();
    })
    .catch((error: unknown) => {
      if (!runtime.fade || runtime.fade.token !== token) return;
      trackLog.w(`crossfade load failed: ${String(error)}; the next track starts when this one ends`, entry.track.videoId);
      runtime.fade = null;
      back.gain = 1;
      void back.engine.stop().catch(() => {});
      applyVolumes();
      if (front.audio.ended) void advance(true);
    });
}

/** How long the two cuts overlap when one replaces the other (the phone's. */
