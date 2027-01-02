import { collectGarbage } from '@/lib/gc';
import { SabrStreamingAdapter } from 'googlevideo/sabr-streaming-adapter';
import { buildSabrFormat } from 'googlevideo/utils';
import shaka from 'shaka-player/dist/shaka-player.compiled';
import { Constants, Utils, YT, type Innertube } from 'youtubei.js/web';
import { timed, trackLog } from '../trackLog';
import { botguard } from './botguard';
import { config } from '@/config';
import { ytAuthSnapshot } from '@/extension/useYtAuth';
import { proxied } from '@/addons/media';
import { isAddonKey, streamForKey, type ResolvedAddonStream } from '@/addons/resolve';
import { useAddons } from '@/addons/store';
import { endUpgrade, isPinned } from '@/addons/upgrade';
import { getInnertube, getSignedInnertube } from './innertube';
import { premiumRouteActive } from './premium';
import {
  CLIENT_ATTEMPTS,
  usesWebPo,
  excludeClient,
  playerRequest,
  resolvePlayer,
  UnplayableError,
  type PlayerClientName,
  type ResolvedPlayer,
} from './resolver';
import { ShakaPlayerAdapter } from './ShakaPlayerAdapter';
import { codecName, describe, hasDirectAudio, isRefusal, sleep } from './engineHelpers';
import {
  FIRST_AUDIO_TIMEOUT_MS,
  LOOKUP_TIMEOUT_MS,
  MIN_VIDEO_ASPECT,
  RETRY_STREAMING_SECONDS,
  SupersededError,
  type LoadOptions,
  type LoadedTrack,
  type Lookup,
  type SourceMergeResult,
  type StreamStats,
  type TrackMeta,
  type VideoStream,
} from './engineTypes';

/** YouTube playback in the browser (prompt §5.2): a player request through YouTube.js. */
export abstract class YouTubeEngineBase {
  readonly audio: HTMLAudioElement;
  protected player: shaka.Player | null = null;
  protected adapter: SabrStreamingAdapter | null = null;
  protected yt: Innertube | null = null;
  protected generation = 0;
  protected loading = false;
  protected current: { videoId: string; client: PlayerClientName; signed: boolean } | null = null;
  /** The response the playing track streams from, when it has direct URLs. */
  protected direct: ResolvedPlayer | null = null;
  /** An addon stream is loaded: Shaka's requests go through lilybloom-media://. */
  protected proxyMedia = false;
  /** The addon stream playing, for recovering from its failure. */
  protected addonPlaying: { key: string; meta: TrackMeta | null; retried: boolean } | null = null;
  /** A YouTube Music track playing YouTube's own copy: what a second look searches with. */
  protected onYouTube: { videoId: string; meta: TrackMeta; kbps: number | null } | null = null;
  /** Stops the loaded track's addon lookup and second look. */
  protected trackAbort: AbortController | null = null;
  protected preferredCodecs: string[];

  /** Raised when a track can't be played at all, after every fallback. */
  onFatal: (videoId: string, message: string, permanent: boolean) => void = () => {};
  /** Raised when the engine moved a track to another client mid-playback. */
  onRecovered: (track: LoadedTrack) => void = () => {};
  /** Optional dual-deck equal-power crossfade hook for upgrading seamlessly from normal to. */
  onMergeSource: ((videoId: string, meta: TrackMeta, stream: ResolvedAddonStream) => Promise<SourceMergeResult>) | null = null;

  constructor(audio: HTMLAudioElement) {
    this.audio = audio;
    const opus = typeof MediaSource !== 'undefined' && MediaSource.isTypeSupported('audio/webm; codecs="opus"');
    this.preferredCodecs = opus ? ['opus', 'mp4a'] : ['mp4a'];
  }

  protected async ensurePlayer(): Promise<shaka.Player> {
    if (this.player) return this.player;
    shaka.polyfill.installAll();
    if (!shaka.Player.isBrowserSupported()) throw new Error('This browser can’t play YouTube streams (no Media Source Extensions)');
    const player = new shaka.Player();
    player.configure({
      manifest: { disableVideo: true, disableText: true, disableThumbnails: true },
      abr: { enabled: false },
      preferredAudioCodecs: this.preferredCodecs,
      streaming: {
        bufferingGoal: 45,
        rebufferingGoal: 0.01,
        bufferBehind: 30,
        retryParameters: { maxAttempts: 1, baseDelay: 1000, backoffFactor: 1, fuzzFactor: 0.5, timeout: 30_000 },
        failureCallback: (error: shaka.util.Error) => {
          if (!isRefusal(error)) player.retryStreaming(RETRY_STREAMING_SECONDS);
        },
      },
    });
    await player.attach(this.audio);
    player.getNetworkingEngine()?.registerRequestFilter((_type, request) => {
      if (this.proxyMedia) request.uris = request.uris.map(proxied);
    });
    player.addEventListener('error', (event) => this.onShakaError((event as unknown as { detail: shaka.util.Error }).detail));
    this.player = player;
    return player;
  }

  /** Pays the cold costs before the first tap (InnerTubeXResolver.warm): the session. */
  async warm(): Promise<void> {
    this.yt ??= await getInnertube();
    await botguard.init().catch((error: unknown) => trackLog.w(`BotGuard warm-up failed: ${String(error)}`));
  }

  /** Loads [videoId] and starts it at [startSec]. */
  async load(
    videoId: string,
    { startSec = 0, autoplay = true, meta = null, inParty = false, youtubeOnly = false, isVideo = false }: LoadOptions = {},
  ): Promise<LoadedTrack> {
    const generation = ++this.generation;
    this.loading = true;
    this.abandonTrack();
    const started = performance.now();
    trackLog.i(`loading at ${startSec.toFixed(1)}s`, videoId);
    try {
      const player = await this.ensurePlayer();
      if (isAddonKey(videoId)) {
        const resolved = await timed('addon stream', videoId, () => streamForKey(videoId));
        this.checkCurrent(generation);
        if (!resolved) throw new UnplayableError('The addon has no stream for this track');
        return await this.startAddonStream(player, videoId, resolved, meta, startSec, autoplay, generation);
      }
      const lookup = meta && config.desktop && !youtubeOnly && !isVideo && !isPinned(videoId) ? this.lookUp(meta) : null;
      const direct = useAddons.getState().directSourceStream && !inParty;
      let addonFailed = false;
      if (lookup && meta && direct) {
        const resolved = await Promise.race([lookup.promise, sleep(LOOKUP_TIMEOUT_MS).then(() => null)]);
        this.checkCurrent(generation);
        if (resolved) {
          const fromAddon = await this.playAddon(player, videoId, resolved, meta, startSec, autoplay, generation, started);
          if (fromAddon) return fromAddon;
          addonFailed = true;
        } else if (!lookup.settled) {
          trackLog.w(`no addon answered within ${LOOKUP_TIMEOUT_MS / 1000}s; starting on YouTube, still looking`, videoId);
        }
      }
      this.proxyMedia = false;
      this.addonPlaying = null;
      this.yt ??= await timed('InnerTube session', videoId, getInnertube);
      void botguard.init().catch((error: unknown) => trackLog.w(`BotGuard init failed: ${String(error)}`, videoId));

      const skip = new Set<PlayerClientName>();
      let lastError: unknown = null;
      let yt = this.yt;
      let signed = false;
      let premiumRoute = premiumRouteActive();
      if (premiumRoute) {
        trackLog.i('YouTube Premium audio: asking signed in', videoId);
        yt = await timed('signed-in InnerTube session', videoId, getSignedInnertube);
        signed = true;
      }
      const leavePremiumRoute = (why: string) => {
        trackLog.w(`YouTube Premium route failed (${why}); asking anonymously`, videoId);
        premiumRoute = false;
        yt = this.yt!;
        signed = false;
        skip.clear();
      };
      for (let attempt = 0; attempt < CLIENT_ATTEMPTS; attempt++) {
        let resolved: ResolvedPlayer;
        try {
          resolved = await timed('player request', videoId, () => resolvePlayer(yt, videoId, skip, signed));
        } catch (error) {
          if (premiumRoute) {
            leavePremiumRoute(describe(error));
            attempt = -1;
            continue;
          }
          if (!(error instanceof UnplayableError && error.ageGated) || signed || !ytAuthSnapshot().signedIn) throw error;
          trackLog.i('age-restricted; asking again signed in', videoId);
          yt = await timed('signed-in InnerTube session', videoId, getSignedInnertube);
          signed = true;
          skip.clear();
          attempt = -1;
          continue;
        }
        this.checkCurrent(generation);
        if (lookup && meta && !direct && !addonFailed && lookup.value) {
          const fromAddon = await this.playAddon(player, videoId, lookup.value, meta, startSec, autoplay, generation, started);
          if (fromAddon) return fromAddon;
          addonFailed = true;
        }
        try {
          const track = await this.startStream(player, resolved, startSec, autoplay, generation);
          trackLog.i(
            `playing via ${track.client}, ${track.format}, first audio after ${Math.round(performance.now() - started)}ms`,
            videoId,
          );
          if (meta && config.desktop && !isVideo) {
            this.onYouTube = { videoId, meta, kbps: track.stream.bitrateKbps };
            if (lookup && !addonFailed) void this.secondLook(videoId, meta, track.stream.bitrateKbps, lookup.promise, false);
          }
          return track;
        } catch (error) {
          if (error instanceof SupersededError) throw error;
          lastError = error;
          skip.add(resolved.client);
          excludeClient(videoId, resolved.client, `streaming failed: ${describe(error)}`, resolved.signed);
          if (premiumRoute && attempt === CLIENT_ATTEMPTS - 1) {
            leavePremiumRoute(describe(error));
            attempt = -1;
          }
        }
      }
      throw lastError instanceof Error ? lastError : new Error('No YouTube client could stream this track');
    } catch (error) {
      if (!(error instanceof SupersededError)) {
        trackLog.e(`load failed: ${describe(error)}`, videoId);
      }
      throw error;
    } finally {
      if (generation === this.generation) this.loading = false;
    }
  }

  protected checkCurrent(generation: number) {
    if (generation !== this.generation) throw new SupersededError('Replaced by a newer load');
  }

  /** Starts the track's addon lookup. */
  /** Ends whatever the last track was still looking for. */
  protected abandonTrack() {
    this.trackAbort?.abort();
    this.trackAbort = null;
    if (this.onYouTube) endUpgrade(this.onYouTube.videoId);
    this.onYouTube = null;
  }

  /** The addon's copy, played; null when it wouldn't play. */
  protected async startStream(
    player: shaka.Player,
    resolved: ResolvedPlayer,
    startSec: number,
    autoplay: boolean,
    generation: number,
  ): Promise<LoadedTrack> {
    const { videoId, client, info, signed } = resolved;
    await player.unload();
    this.adapter?.dispose();
    this.adapter = null;
    this.current = { videoId, client, signed };
    this.direct = null;
    this.proxyMedia = false;
    this.addonPlaying = null;

    const direct = hasDirectAudio(info);
    const manifest = direct ? await this.directManifest(resolved) : await this.sabrManifest(player, resolved);
    this.checkCurrent(generation);
    const mode = direct ? 'direct' : 'SABR';

    await timed(`${client} ${mode} load`, videoId, () =>
      player.load(`data:application/dash+xml;base64,${btoa(manifest)}`, startSec, 'application/dash+xml'),
    );
    this.checkCurrent(generation);
    const selected = this.selectAudio(player);
    const format = `${selected.label} ${mode}`;
    if (direct) this.direct = resolved;

    if (autoplay) {
      await this.audio.play().catch((error: unknown) => {
        if (error instanceof DOMException && error.name === 'NotAllowedError') {
          trackLog.w('autoplay was blocked by the browser; waiting for a tap', videoId);
        } else throw error;
      });
    }
    await this.firstAudio(generation);

    const basic = info.basic_info;
    return {
      videoId,
      title: basic.title ?? '',
      author: basic.author ?? '',
      durationSec: basic.duration ?? Math.round(player.seekRange().end),
      thumbnails: [...(basic.thumbnail ?? [])]
        .map((t) => ({ url: t.url, width: t.width, height: t.height }))
        .sort((a, b) => b.width - a.width),
      client,
      addon: null,
      format,
      stream: { ...selected.stats, mode },
      loudnessDb: info.player_config?.audio_config?.loudness_db ?? null,
    };
  }

  /** A plain DASH manifest over the response's own audio URLs. */
  protected async directManifest({ videoId, client, info }: ResolvedPlayer): Promise<string> {
    for (const scheme of ['http', 'https']) {
      shaka.net.NetworkingEngine.registerScheme(
        scheme,
        shaka.net.HttpFetchPlugin.parse,
        shaka.net.NetworkingEngine.PluginPriority.FALLBACK,
      );
    }
    const pot = usesWebPo(client) ? await botguard.mint(videoId) : undefined;
    return info.toDash({
      format_filter: (format) => format.has_video || !format.has_audio,
      url_transformer: (url) => {
        if (pot) url.searchParams.set('pot', pot);
        return url;
      },
      manifest_options: { include_thumbnails: false },
    });
  }

  /** The playing track's picture, if it's a music video. */
  async videoStream(height: number | null = null, maxHeight: number | null = null): Promise<VideoStream | null> {
    const resolved = this.direct;
    if (!resolved) return null;
    const { videoId, client, info } = resolved;
    const pictures = (info.streaming_data?.adaptive_formats ?? []).filter(
      (f) => f.has_video && !f.has_audio && f.width && f.height && (f.url || f.signature_cipher || f.cipher),
    );
    const largest = pictures.sort((a, b) => b.width! * b.height! - a.width! * a.height!)[0];
    if (!largest || largest.width! / largest.height! < MIN_VIDEO_ASPECT) return null;
    const heights = [...new Set(pictures.map((f) => f.height!))].sort((a, b) => b - a);
    let wanted = height !== null && heights.includes(height) ? height : null;
    if (wanted === null && maxHeight !== null && heights.length > 0) {
      const capped = heights.filter((h) => h <= maxHeight);
      wanted = capped.length > 0 ? capped[0]! : heights[heights.length - 1]!;
    }
    const pot = usesWebPo(client) ? await botguard.mint(videoId) : undefined;
    const manifest = await info.toDash({
      format_filter: (format) => !format.has_video || format.has_audio || (wanted !== null && format.height !== wanted),
      url_transformer: (url) => {
        if (pot) url.searchParams.set('pot', pot);
        return url;
      },
      manifest_options: { include_thumbnails: false },
    });
    return { videoId, manifest, aspect: largest.width! / largest.height!, heights };
  }

  /** The SABR session: googlevideo's adapter in front of Shaka (Kira, googlevideo's example). */
  protected async sabrManifest(player: shaka.Player, { videoId, client, info, yt }: ResolvedPlayer): Promise<string> {
    const streaming = info.streaming_data!;
    const sessionClient = yt.session.context.client;
    const adapter = new SabrStreamingAdapter({
      playerAdapter: new ShakaPlayerAdapter(),
      clientInfo: {
        osName: sessionClient.osName,
        osVersion: sessionClient.osVersion,
        clientName: parseInt(Constants.CLIENT_NAME_IDS[sessionClient.clientName as keyof typeof Constants.CLIENT_NAME_IDS]),
        clientVersion: sessionClient.clientVersion,
      },
    });

    const coldStart = await botguard.coldStartToken(videoId);
    let webPoToken: string | undefined;
    let minting = false;
    adapter.onMintPoToken(async () => {
      if (!webPoToken && !minting) {
        minting = true;
        void botguard.mint(videoId).then((token) => {
          webPoToken = token;
          minting = false;
        });
      }
      return webPoToken ?? coldStart;
    });

    adapter.onReloadPlayerResponse(async (reloadContext) => {
      trackLog.d(`SABR asked for a fresh player response (${client})`, videoId);
      const response = await playerRequest(yt, videoId, client, reloadContext);
      const reloaded = new YT.VideoInfo([response], yt.actions, Utils.generateRandomString(16));
      adapter.setStreamingURL(await yt.session.player!.decipher(reloaded.streaming_data?.server_abr_streaming_url));
      adapter.setUstreamerConfig(
        (reloaded.player_config ?? info.player_config)?.media_common_config.media_ustreamer_request_config
          ?.video_playback_ustreamer_config,
      );
    });

    adapter.attach(player);
    this.adapter = adapter;

    adapter.setStreamingURL(await yt.session.player!.decipher(streaming.server_abr_streaming_url));
    adapter.setUstreamerConfig(info.player_config?.media_common_config.media_ustreamer_request_config?.video_playback_ustreamer_config);
    adapter.setServerAbrFormats(streaming.adaptive_formats.map(buildSabrFormat));

    return info.toDash({
      manifest_options: { is_sabr: true, captions_format: 'vtt', include_thumbnails: false },
    });
  }

  /** Picks Opus 251 (else AAC 140): the preferred codec's highest bitrate. */
  protected selectAudio(player: shaka.Player): { label: string; stats: Omit<StreamStats, 'mode'> } {
    const tracks = player.getVariantTracks().filter((t) => !/drc/i.test(t.originalAudioId ?? ''));
    const statsOf = (t: shaka.extern.Track) => ({
      codec: codecName(t.audioCodec),
      itag: (t.originalAudioId ?? '').split('-')[0] || null,
      bitrateKbps: Math.round((t.audioBandwidth ?? t.bandwidth) / 1000) || null,
      sampleRateHz: t.audioSamplingRate,
      channels: t.channelsCount,
    });
    for (const codec of this.preferredCodecs) {
      const best = tracks
        .filter((t) => t.audioCodec?.startsWith(codec))
        .sort((a, b) => (b.audioBandwidth ?? b.bandwidth) - (a.audioBandwidth ?? a.bandwidth))[0];
      if (best) {
        if (!best.active) player.selectVariantTrack(best, true);
        const itag = (best.originalAudioId ?? '').split('-')[0];
        return { label: `${itag} ${codec} ${Math.round((best.audioBandwidth ?? best.bandwidth) / 1000)}kbps`, stats: statsOf(best) };
      }
    }
    const active = player.getVariantTracks().find((t) => t.active);
    return active
      ? { label: `${active.originalAudioId} ${active.audioCodec}`, stats: statsOf(active) }
      : { label: 'unknown', stats: { codec: null, itag: null, bitrateKbps: null, sampleRateHz: null, channels: null } };
  }

  /** Resolves once the element has data to play, or rejects after the timeout. */
  protected firstAudio(generation: number): Promise<void> {
    const audio = this.audio;
    if (audio.readyState >= HTMLMediaElement.HAVE_FUTURE_DATA) return Promise.resolve();
    return new Promise((resolve, reject) => {
      const done = () => {
        clearTimeout(timer);
        audio.removeEventListener('canplay', done);
        if (generation !== this.generation) reject(new SupersededError('Replaced by a newer load'));
        else resolve();
      };
      const timer = setTimeout(() => {
        audio.removeEventListener('canplay', done);
        reject(new Error(`no audio within ${FIRST_AUDIO_TIMEOUT_MS / 1000}s`));
      }, FIRST_AUDIO_TIMEOUT_MS);
      audio.addEventListener('canplay', done);
    });
  }

  /** After the track started: if googlevideo refused this client (HTTP 401/403. */
  protected onShakaError(error: shaka.util.Error) {
    if (this.addonPlaying) return this.recoverAddon(error);
    const current = this.current;
    const line = `Shaka error ${error.code} (severity ${error.severity}): ${describe(error)}`;
    if (!isRefusal(error)) {
      trackLog.d(line, current?.videoId ?? null);
      return;
    }
    trackLog.w(line, current?.videoId ?? null);
    if (this.loading || !current || error.severity !== shaka.util.Error.Severity.CRITICAL) return;
    this.current = null;
    excludeClient(current.videoId, current.client, `stream error ${error.code}`, current.signed);
    const resumeAt = this.audio.currentTime;
    const wasPlaying = !this.audio.paused;
    this.load(current.videoId, { startSec: resumeAt, autoplay: wasPlaying })
      .then((track) => this.onRecovered(track))
      .catch((failure: unknown) => {
        if (failure instanceof SupersededError) return;
        void this.stop();
        this.onFatal(current.videoId, describe(failure), failure instanceof UnplayableError);
      });
  }

  async stop(): Promise<void> {
    this.generation++;
    this.abandonTrack();
    this.current = null;
    this.direct = null;
    this.addonPlaying = null;
    await this.player?.unload();
    this.adapter?.dispose();
    this.adapter = null;
    collectGarbage();
  }
  protected abstract lookUp(meta: TrackMeta): Lookup;
  protected abstract playAddon(
    player: shaka.Player,
    videoId: string,
    resolved: ResolvedAddonStream,
    meta: TrackMeta,
    startSec: number,
    autoplay: boolean,
    generation: number,
    started: number,
  ): Promise<LoadedTrack | null>;
  protected abstract secondLook(
    videoId: string,
    meta: TrackMeta,
    playingKbps: number | null,
    inFlight: Promise<ResolvedAddonStream | null> | null,
    byHand: boolean,
  ): Promise<boolean>;
  protected abstract startAddonStream(
    player: shaka.Player,
    key: string,
    resolved: ResolvedAddonStream,
    meta: TrackMeta | null,
    startSec: number,
    autoplay: boolean,
    generation: number,
  ): Promise<LoadedTrack>;
  protected abstract recoverAddon(error: shaka.util.Error): void;
}
