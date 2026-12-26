import shaka from 'shaka-player/dist/shaka-player.compiled';
import { timed, trackLog } from '../trackLog';
import { isLossless, summary } from '@/addons/format';
import { mimeTypeFor, MEDIA_SCHEME, proxied } from '@/addons/media';
import {
  addonStreamFor,
  clearAddonLookups,
  isAddonKey,
  streamForKey,
  type ResolvedAddonStream,
} from '@/addons/resolve';
import { activeAddons, ensureAddonsLoaded, lengthSlackSec, useAddons } from '@/addons/store';
import {
  allowUpgrades,
  beginUpgrade,
  endUpgrade,
  noteNothingBetter,
  pin,
  refuseUpgrades,
  sameRecording,
  targetDuration,
  unpin,
  upgradesRefused,
  useUpgrades,
  worthSwapping,
} from '@/addons/upgrade';
import { UnplayableError } from './resolver';
import { codecName, describe } from './engineHelpers';
import { YouTubeEngineBase } from './engineBase';
import { SupersededError, targetOf, type LoadedTrack, type Lookup, type TrackMeta } from './engineTypes';
export { SupersededError } from './engineTypes';
export type { LoadOptions, LoadedTrack, SourceMergeResult, StreamStats, TrackMeta, VideoStream } from './engineTypes';

/** The engine with its addon half: lookup, second look, quality upgrade, recovery. */
export class YouTubeEngine extends YouTubeEngineBase {
  /** Starts the track's addon lookup. */
  protected override lookUp(meta: TrackMeta): Lookup {
    const abort = new AbortController();
    this.trackAbort = abort;
    const lookup: Lookup = { promise: Promise.resolve(null), settled: false, value: null };
    lookup.promise = addonStreamFor(targetOf(meta), abort.signal)
      .catch((error: unknown) => {
        trackLog.w(`addon lookup failed: ${describe(error)}`);
        return null;
      })
      .then((value) => {
        lookup.settled = true;
        lookup.value = abort.signal.aborted ? null : value;
        return lookup.value;
      });
    return lookup;
  }
  protected override async playAddon(
    player: shaka.Player,
    videoId: string,
    resolved: ResolvedAddonStream,
    meta: TrackMeta,
    startSec: number,
    autoplay: boolean,
    generation: number,
    started: number,
  ): Promise<LoadedTrack | null> {
    try {
      const track = await this.startAddonStream(player, videoId, resolved, meta, startSec, autoplay, generation);
      trackLog.i(`playing from ${track.client}, ${track.format}, first audio after ${Math.round(performance.now() - started)}ms`, videoId);
      return track;
    } catch (error) {
      if (error instanceof SupersededError) throw error;
      trackLog.w(`${resolved.sourceName} wouldn't play (${describe(error)}); playing from YouTube`, videoId);
      refuseUpgrades(videoId);
      return null;
    }
  }

  /** The second look (QualityUpgrade): a track playing YouTube's own copy is looked for. */
  protected override async secondLook(
    videoId: string,
    meta: TrackMeta,
    playingKbps: number | null,
    inFlight: Promise<ResolvedAddonStream | null> | null,
    byHand: boolean,
  ): Promise<boolean> {
    if (!byHand && upgradesRefused(videoId)) return false;
    await ensureAddonsLoaded();
    if (!useAddons.getState().playFromAddons || !activeAddons().length) return false;
    const abort = (this.trackAbort ??= new AbortController());
    let generation = this.generation;
    beginUpgrade(videoId);
    let floor: { kbps: number | null; servedBy: string | null } = { kbps: playingKbps, servedBy: null };
    let swapped = false;
    try {
      for (let pass = 0; pass < 2; pass++) {
        const found = await this.findBetter(videoId, meta, floor, pass === 0 ? inFlight : null, abort.signal);
        if (!found || abort.signal.aborted || generation !== this.generation) return swapped;
        const result = await this.swapIn(videoId, meta, found);
        if (result === 'stopped') return swapped;
        swapped = true;
        if (result === 'merged' || isLossless(found.format) === true) return true;
        generation = this.generation;
        floor = { kbps: found.format.kbps, servedBy: found.configId };
      }
      return swapped;
    } catch (error) {
      trackLog.w(`second look failed: ${describe(error)}`, videoId);
      return swapped;
    } finally {
      endUpgrade(videoId);
    }
  }

  /** A copy that clears the bar against what's playing, or null (QualityUpgrade.lookAgain). */
  protected async findBetter(
    videoId: string,
    meta: TrackMeta,
    floor: { kbps: number | null; servedBy: string | null },
    inFlight: Promise<ResolvedAddonStream | null> | null,
    signal: AbortSignal,
  ): Promise<ResolvedAddonStream | null> {
    const playingSec = Number.isFinite(this.audio.duration) && this.audio.duration > 0 ? Math.round(this.audio.duration) : null;
    const durationSec = targetDuration(meta.durationSec, playingSec);
    const slack = lengthSlackSec();
    const refusal = (candidate: ResolvedAddonStream): string | null => {
      if (!sameRecording(candidate.durationSec, durationSec, slack)) {
        return `runs ${candidate.durationSec ?? '?'}s against ${durationSec ?? '?'}s playing, outside ±${slack}s`;
      }
      if (!worthSwapping(candidate.format, floor.kbps)) return `isn't enough better than ${floor.kbps ?? '?'} kbps`;
      return null;
    };
    let exclude = floor.servedBy;
    if (inFlight) {
      const late = await inFlight;
      if (signal.aborted) return null;
      if (!late) return null;
      const why = refusal(late);
      if (!why) return late;
      trackLog.d(`${late.sourceName}'s ${summary(late.format)} ${why}; asking the others`, videoId);
      exclude = late.configId;
    }
    const fresh = await addonStreamFor({ ...targetOf(meta), durationSec }, signal, { exclude });
    if (signal.aborted) return null;
    if (!fresh) {
      trackLog.d(`no better copy of '${meta.title}' on the addons`, videoId);
      return null;
    }
    const why = refusal(fresh);
    if (why) {
      trackLog.d(`${fresh.sourceName}'s ${summary(fresh.format)} ${why}; keeping what's playing`, videoId);
      return null;
    }
    return fresh;
  }

  /** Loads an already-resolved addon stream onto this engine's deck at [startSec]. */
  async loadAddonStream(
    videoId: string,
    stream: ResolvedAddonStream,
    meta: TrackMeta | null,
    startSec: number,
    autoplay: boolean,
  ): Promise<LoadedTrack> {
    const generation = ++this.generation;
    this.loading = true;
    this.abandonTrack();
    try {
      return await this.startAddonStream(await this.ensurePlayer(), videoId, stream, meta, startSec, autoplay, generation);
    } finally {
      if (generation === this.generation) this.loading = false;
    }
  }

  /** Merges or cuts over to [stream] where the track is. */
  protected async swapIn(videoId: string, meta: TrackMeta, stream: ResolvedAddonStream): Promise<'swapped' | 'merged' | 'stopped'> {
    if (this.onMergeSource) {
      const merged = await this.onMergeSource(videoId, meta, stream);
      if (merged === 'merged') {
        this.onYouTube = null;
        return 'merged';
      }
      if (merged === 'cancelled') return 'stopped';
      if (merged === 'failed') {
        refuseUpgrades(videoId);
        return 'stopped';
      }
    }

    const at = this.audio.currentTime;
    const wasPlaying = !this.audio.paused;
    const generation = ++this.generation;
    this.loading = true;
    trackLog.i(`upgrading to ${summary(stream.format)} from ${stream.sourceName} at ${at.toFixed(1)}s`, videoId);
    try {
      const track = await this.startAddonStream(await this.ensurePlayer(), videoId, stream, meta, at, wasPlaying, generation);
      this.onRecovered(track);
      return 'swapped';
    } catch (error) {
      if (error instanceof SupersededError) return 'stopped';
      trackLog.w(`the upgrade to ${stream.sourceName} wouldn't play (${describe(error)}); back to YouTube`, videoId);
      refuseUpgrades(videoId);
      this.resumeOnYouTube(videoId, meta, at, wasPlaying);
      return 'stopped';
    } finally {
      if (generation === this.generation) this.loading = false;
    }
  }

  /** The same track from YouTube's own copy, where it was. */
  protected resumeOnYouTube(videoId: string, meta: TrackMeta | null, at: number, wasPlaying: boolean) {
    this.load(videoId, { startSec: at, autoplay: wasPlaying, meta, youtubeOnly: true })
      .then((track) => this.onRecovered(track))
      .catch((failure: unknown) => {
        if (failure instanceof SupersededError) return;
        void this.stop();
        this.onFatal(videoId, describe(failure), failure instanceof UnplayableError);
      });
  }

  /** "Upgrade quality" (PlaybackService.upgradeQualityNow): the playing track. */
  async upgradeNow(): Promise<boolean | null> {
    const on = this.onYouTube;
    if (!on || this.loading || useUpgrades.getState().upgrading.includes(on.videoId)) return null;
    unpin(on.videoId);
    allowUpgrades(on.videoId);
    clearAddonLookups();
    trackLog.i('upgrade asked for by hand', on.videoId);
    const swapped = await this.secondLook(on.videoId, on.meta, on.kbps, null, true);
    if (!swapped) noteNothingBetter(on.videoId);
    return swapped;
  }

  /** "Revert to original": the playing substitute back to YouTube's own upload, where it is. */
  revertToOriginal(): boolean {
    const playing = this.addonPlaying;
    if (!playing || isAddonKey(playing.key) || this.loading) return false;
    pin(playing.key);
    trackLog.i('reverted to the original by hand', playing.key);
    this.resumeOnYouTube(playing.key, playing.meta, this.audio.currentTime, !this.audio.paused);
    return true;
  }

  /** An addon's stream through Shaka: a DASH or HLS manifest. */
  protected override async startAddonStream(
    player: shaka.Player,
    key: string,
    resolved: ResolvedAddonStream,
    meta: TrackMeta | null,
    startSec: number,
    autoplay: boolean,
    generation: number,
  ): Promise<LoadedTrack> {
    await player.unload();
    this.adapter?.dispose();
    this.adapter = null;
    this.current = null;
    this.direct = null;
    for (const scheme of ['http', 'https', MEDIA_SCHEME]) {
      shaka.net.NetworkingEngine.registerScheme(scheme, shaka.net.HttpFetchPlugin.parse, shaka.net.NetworkingEngine.PluginPriority.FALLBACK);
    }
    this.proxyMedia = true;
    this.onYouTube = null;
    this.addonPlaying = { key, meta, retried: this.addonPlaying?.key === key ? this.addonPlaying.retried : false };

    await timed(`${resolved.sourceName} load`, key, () =>
      player.load(proxied(resolved.url), startSec, mimeTypeFor(resolved.transport, resolved.format.codec)),
    );
    this.checkCurrent(generation);

    const length = Number.isFinite(this.audio.duration) && this.audio.duration > 0 ? this.audio.duration : player.seekRange().end;
    const expected = meta?.durationSec ?? resolved.durationSec;
    if (expected && length > 0 && length < expected - lengthSlackSec()) {
      await player.unload();
      throw new Error(`the stream is ${Math.round(length)}s, too short for a ${expected}s recording (a preview?)`);
    }

    const variants = player.getVariantTracks();
    const best = [...variants].sort((a, b) => (b.audioBandwidth ?? b.bandwidth) - (a.audioBandwidth ?? a.bandwidth))[0];
    if (best && !best.active) player.selectVariantTrack(best, true);
    const variant = best ?? variants.find((t) => t.active) ?? null;

    if (autoplay) {
      await this.audio.play().catch((error: unknown) => {
        if (error instanceof DOMException && error.name === 'NotAllowedError') {
          trackLog.w('autoplay was blocked by the browser; waiting for a tap', key);
        } else throw error;
      });
    }
    await this.firstAudio(generation);

    const { format } = resolved;
    return {
      videoId: key,
      title: meta?.title ?? '',
      author: meta?.artist ?? '',
      durationSec: expected ?? Math.round(length),
      thumbnails: meta?.artworkUrl ? [{ url: meta.artworkUrl, width: 0, height: 0 }] : [],
      client: resolved.sourceName,
      addon: { configId: resolved.configId, name: resolved.sourceName },
      format: summary(format),
      stream: {
        codec: format.codec?.toUpperCase() ?? codecName(variant?.audioCodec ?? null),
        itag: null,
        bitrateKbps: format.kbps ?? (variant ? Math.round((variant.audioBandwidth ?? variant.bandwidth) / 1000) || null : null),
        sampleRateHz: format.sampleRateHz ?? variant?.audioSamplingRate ?? null,
        channels: variant?.channelsCount ?? null,
        bitDepth: format.bitDepth,
        mode: 'addon',
      },
      loudnessDb: null,
    };
  }

  /** The addon stream stopped mid-track (an expired URL. */
  protected override recoverAddon(error: shaka.util.Error) {
    const playing = this.addonPlaying;
    if (!playing || this.loading || error.severity !== shaka.util.Error.Severity.CRITICAL) return;
    trackLog.w(`addon stream failed: ${describe(error)}`, playing.key);
    const resumeAt = this.audio.currentTime;
    const wasPlaying = !this.audio.paused;
    const picked = isAddonKey(playing.key);
    if (picked && playing.retried) {
      this.addonPlaying = null;
      void this.stop();
      this.onFatal(playing.key, describe(error), false);
      return;
    }
    this.addonPlaying = picked ? { ...playing, retried: true } : null;
    if (!picked) refuseUpgrades(playing.key);
    const reload: Promise<LoadedTrack> = picked
      ? streamForKey(playing.key, { fresh: true }).then(async (resolved) => {
          if (!resolved) throw new UnplayableError('The addon has no stream for this track');
          const generation = ++this.generation;
          return this.startAddonStream(await this.ensurePlayer(), playing.key, resolved, playing.meta, resumeAt, wasPlaying, generation);
        })
      : this.load(playing.key, { startSec: resumeAt, autoplay: wasPlaying, meta: playing.meta, youtubeOnly: true });
    reload
      .then((track) => this.onRecovered(track))
      .catch((failure: unknown) => {
        if (failure instanceof SupersededError) return;
        void this.stop();
        this.onFatal(playing.key, describe(failure), failure instanceof UnplayableError);
      });
  }
}
