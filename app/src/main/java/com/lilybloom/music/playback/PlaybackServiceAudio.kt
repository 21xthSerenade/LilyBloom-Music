package com.lilybloom.music.playback

import android.content.Context
import android.media.AudioDeviceInfo
import android.os.Handler
import androidx.media3.common.C
import androidx.media3.common.Format
import androidx.media3.common.MediaItem
import androidx.media3.common.MimeTypes
import androidx.media3.common.Player
import androidx.media3.common.audio.AudioProcessor
import androidx.media3.common.audio.SonicAudioProcessor
import androidx.media3.decoder.ffmpeg.FfmpegAudioRenderer
import androidx.media3.exoplayer.DefaultRenderersFactory
import androidx.media3.exoplayer.Renderer
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.source.ShuffleOrder
import androidx.media3.exoplayer.audio.AudioRendererEventListener
import androidx.media3.exoplayer.audio.AudioSink
import androidx.media3.exoplayer.audio.DefaultAudioSink
import androidx.media3.exoplayer.audio.SilenceSkippingAudioProcessor
import androidx.media3.exoplayer.mediacodec.MediaCodecSelector
import androidx.media3.datasource.DataSource
import androidx.media3.datasource.DataSpec
import androidx.media3.datasource.TransferListener
import androidx.media3.exoplayer.upstream.BandwidthMeter
import androidx.media3.exoplayer.upstream.DefaultLoadErrorHandlingPolicy
import androidx.media3.exoplayer.upstream.LoadErrorHandlingPolicy
import kotlinx.coroutines.guava.await
import com.lilybloom.music.playback.audio.DspChain
import com.lilybloom.music.playback.audio.PrecisionAudioSink
import com.lilybloom.music.playback.audio.DirectAudioProbe
import com.lilybloom.music.playback.audio.OutputNegotiator
import com.lilybloom.music.playback.audio.PcmEncoding
import com.lilybloom.music.playback.audio.SourceDescriptor
import com.lilybloom.music.playback.audio.bitperfect.AndroidIdleReleaseScheduler
import com.lilybloom.music.playback.audio.bitperfect.BitPerfectAudioSink
import com.lilybloom.music.playback.audio.bitperfect.BitPerfectOutput
import com.lilybloom.music.playback.audio.bitperfect.BitPerfectRoutingSink
import java.util.concurrent.atomic.AtomicLong
import com.lilybloom.music.data.NerdStats
import com.lilybloom.music.data.innertube.StreamResolver
import com.lilybloom.music.data.settings.AppSettings
import com.lilybloom.music.ui.player.KaraokeStatus
import com.lilybloom.music.playback.karaoke.KaraokeMasks


/** Media3's retry budget, with one thing added. */
internal class PermanentAwareLoadErrorPolicy : DefaultLoadErrorHandlingPolicy() {
    override fun getRetryDelayMsFor(loadErrorInfo: LoadErrorHandlingPolicy.LoadErrorInfo): Long {
        if (isPermanent(loadErrorInfo.exception)) return C.TIME_UNSET
        return super.getRetryDelayMsFor(loadErrorInfo)
    }

    private fun isPermanent(error: Throwable?): Boolean {
        var cause = error
        var depth = 0
        while (cause != null && depth++ < CAUSE_DEPTH) {
            if (cause is StreamResolver.PermanentlyUnplayableException) return true
            cause = cause.cause?.takeIf { it !== cause }
        }
        return false
    }

    private companion object {
        /** Media3 and the coroutine machinery both wrap; nothing nests deeper than this. */
        const val CAUSE_DEPTH = 8
    }
}

/** Counts every byte a player reads, cache or network, progressive or DASH. */
internal class CountingBandwidthMeter(private val delegate: BandwidthMeter) : BandwidthMeter by delegate {
    val bytes = AtomicLong()

    private val counter = object : TransferListener {
        override fun onTransferInitializing(source: DataSource, dataSpec: DataSpec, isNetwork: Boolean) {
            delegate.transferListener?.onTransferInitializing(source, dataSpec, isNetwork)
        }

        override fun onTransferStart(source: DataSource, dataSpec: DataSpec, isNetwork: Boolean) {
            delegate.transferListener?.onTransferStart(source, dataSpec, isNetwork)
        }

        override fun onBytesTransferred(
            source: DataSource,
            dataSpec: DataSpec,
            isNetwork: Boolean,
            bytesTransferred: Int,
        ) {
            bytes.addAndGet(bytesTransferred.toLong())
            delegate.transferListener?.onBytesTransferred(source, dataSpec, isNetwork, bytesTransferred)
        }

        override fun onTransferEnd(source: DataSource, dataSpec: DataSpec, isNetwork: Boolean) {
            delegate.transferListener?.onTransferEnd(source, dataSpec, isNetwork)
        }
    }

    override fun getTransferListener(): TransferListener = counter
}

/** The stock renderers, plus FFmpeg after the MediaCodec one. */
internal open class FfmpegFallbackRenderersFactory(context: Context) : DefaultRenderersFactory(context) {
    override fun buildAudioRenderers(
        context: Context,
        extensionRendererMode: Int,
        mediaCodecSelector: MediaCodecSelector,
        enableDecoderFallback: Boolean,
        audioSink: AudioSink,
        eventHandler: Handler,
        eventListener: AudioRendererEventListener,
        out: ArrayList<Renderer>,
    ) {
        super.buildAudioRenderers(
            context,
            extensionRendererMode,
            withoutUnreliablePlatformDecoders(mediaCodecSelector),
            enableDecoderFallback,
            audioSink,
            eventHandler,
            eventListener,
            out,
        )
        out.add(FfmpegAudioRenderer(eventHandler, eventListener, audioSink))
    }
}

internal fun PlaybackService.isBluetoothAudioOutput(info: AudioDeviceInfo): Boolean =
    info.isSink && AudioRouting.kindOf(info.type) == AudioRouting.Kind.BLUETOOTH

internal fun PlaybackService.resumeAfterBluetoothAudioConnects(added: Array<out AudioDeviceInfo>) {
    val fresh = added.filter { isBluetoothAudioOutput(it) && connectedBluetoothSinks.add(it.id) }
    if (fresh.isEmpty()) return
    if (!AppSettings.autoPlayOnBluetoothConnection.value || manuallyPaused) return
    val p = mediaSession?.player ?: return
    if (p.currentMediaItem == null) return
    if (!p.isPlaying && p.playbackState != Player.STATE_ENDED) p.play()
}

/** The loudness stage on the session player. */
internal fun PlaybackService.activeLoudness(): LoudnessProcessor =
    if (activeFilter === transitionFilterA) loudnessA else loudnessB

internal fun PlaybackService.spareLoudness(): LoudnessProcessor =
    if (activeFilter === transitionFilterA) loudnessB else loudnessA

/** Karaoke's stage on the session player, by the same role as [activeLoudness]. */
internal fun PlaybackService.activeKaraoke(): KaraokeProcessor =
    if (activeFilter === transitionFilterA) karaokeA else karaokeB

/** Points Karaoke at the session player's track. */
internal fun PlaybackService.syncKaraoke() {
    val exoPlayer = player ?: return
    val on = AppSettings.karaokeEnabled.value
    val active = activeKaraoke()
    val spare = if (active === karaokeA) karaokeB else karaokeA
    spare.enabled = false
    spare.setSources(null, null)
    active.enabled = on
    if (!on) {
        active.setSources(null, null)
        karaokeTrack = null
        karaokeSongId = null
        karaokeMasks.stop()
        return
    }
    val item = exoPlayer.currentMediaItem
    if (karaokeSongId == null) karaokeSongId = item?.mediaId
    active.levels = AppSettings.karaokeMix.value.stemLevels()
    val (current, upcoming) = karaokeMasks.follow(item?.karaokeItem(exoPlayer.duration), null)
    karaokeTrack = current
    active.setSources(current, upcoming)
}

/** The sliders in the stem separator's order. */
internal fun com.lilybloom.music.ui.player.KaraokeMix.stemLevels(): FloatArray =
    FloatArray(com.lilybloom.music.playback.karaoke.StemSeparator.STEMS).also {
        it[com.lilybloom.music.playback.karaoke.StemSeparator.DRUMS] = drums
        it[com.lilybloom.music.playback.karaoke.StemSeparator.BASS] = bass
        it[com.lilybloom.music.playback.karaoke.StemSeparator.OTHER] = other
        it[com.lilybloom.music.playback.karaoke.StemSeparator.VOCALS] = vocals
    }

internal fun MediaItem.karaokeItem(durationMs: Long): KaraokeMasks.Item? {
    val uri = localConfiguration?.uri ?: return null
    val seconds = durationMs.takeIf { it != C.TIME_UNSET && it > 0 }?.div(1000.0) ?: 0.0
    return KaraokeMasks.Item(mediaId, uri, seconds)
}

/** Tells the masks where the player is and the button what Karaoke is doing. */
internal fun PlaybackService.publishKaraoke() {
    val exoPlayer = player ?: return
    val track = karaokeTrack
    track?.playheadAt(exoPlayer.currentPosition / 1000.0)
    karaokeSilentTicks = if (exoPlayer.isPlaying && !activeKaraoke().running) karaokeSilentTicks + 1 else 0
    if (track?.failed == true && AppSettings.karaokeEnabled.value) {
        AppSettings.karaokeFailureNotice.value = true
        AppSettings.karaokeEnabled.value = false
    }
    AppSettings.karaokeStatus.value = when {
        track?.failed == true -> KaraokeStatus.Failed
        karaokeSilentTicks > 2 -> KaraokeStatus.NotOnThisOutput
        track?.ready == true && !karaokeMasks.awaitingModel -> KaraokeStatus.Singing
        else -> KaraokeStatus.Preparing
    }
}

/** Whether the play that began at [startMs] was already counted at its threshold. */
internal fun PlaybackService.resonanceAlreadyCounted(startMs: Long): Boolean =
    startMs > 0L && resonanceCountedStartMs == startMs

/** Renderers whose audio sink only skips silence worth skipping. */
internal fun PlaybackService.silenceSkippingRenderers(
    spatial: SpatialAudioProcessor,
    equalizer: EqualizerProcessor,
    transition: TransitionFilterProcessor,
    loudness: LoudnessProcessor,
    karaoke: KaraokeProcessor,
) = object : FfmpegFallbackRenderersFactory(this) {
    init {
        setEnableAudioFloatOutput(configuredFloatOutput)
        setMediaCodecSelector { mimeType, requiresSecureDecoder, requiresTunnelingDecoder ->
            val selector = if (mimeType == MimeTypes.AUDIO_FLAC) {
                MediaCodecSelector.PREFER_SOFTWARE
            } else {
                MediaCodecSelector.DEFAULT
            }
            val candidates = selector.getDecoderInfos(
                mimeType,
                requiresSecureDecoder,
                requiresTunnelingDecoder,
            )
            if (mimeType == MimeTypes.AUDIO_FLAC) {
                candidates.filterNot { AudioOutputPolicy.isUnsafeFloatFlacDecoder(it.name) }
            } else {
                candidates
            }
        }
    }

    override fun buildAudioSink(
        context: Context,
        enableFloatOutput: Boolean,
        enableAudioTrackPlaybackParams: Boolean,
    ): AudioSink {
        val defaultSink = DefaultAudioSink.Builder(context)
            .setEnableFloatOutput(enableFloatOutput)
            .setEnableAudioTrackPlaybackParams(
                enableAudioTrackPlaybackParams || enableFloatOutput,
            )
            .setAudioProcessorChain(
                DefaultAudioSink.DefaultAudioProcessorChain(
                    emptyArray<AudioProcessor>(),
                    SilenceSkippingAudioProcessor(
                        MIN_SILENCE_US,
                        SilenceSkippingAudioProcessor.DEFAULT_SILENCE_RETENTION_RATIO,
                        SilenceSkippingAudioProcessor.DEFAULT_MAX_SILENCE_TO_KEEP_DURATION_US,
                        SilenceSkippingAudioProcessor.DEFAULT_MIN_VOLUME_TO_KEEP_PERCENTAGE,
                        SilenceSkippingAudioProcessor.DEFAULT_SILENCE_THRESHOLD_LEVEL,
                    ),
                    SonicAudioProcessor(),
                ),
            )
            .build()

        val dspChain = DspChain(spatial, equalizer, transition, loudness, karaoke)
        val precision = PrecisionAudioSink(
            delegate = defaultSink,
            dspChain = dspChain,
            enableFloatOutput = enableFloatOutput,
            preferredOutputEncodingProvider = { format -> resolvePreferredOutputEncoding(format) },
            isAudible = { transition === activeFilter },
        )
        return BitPerfectRoutingSink(precision, BitPerfectAudioSink(BitPerfectOutput.forContext(context), idleScheduler = AndroidIdleReleaseScheduler()))
    }
}

/** Push current settings onto a player. */
internal fun PlaybackService.applySettings(player: ExoPlayer) {
    player.skipSilenceEnabled = AppSettings.skipSilence.value
    player.setToneAwareSpeed(AppSettings.playbackSpeed.value)
    QueueShuffle.setEnabled(AppSettings.shuffleEnabled.value)
    player.shuffleModeEnabled = false
    player.setShuffleOrder(ShuffleOrder.UnshuffledShuffleOrder(player.mediaItemCount))
    player.repeatMode = AppSettings.repeatMode.value
}

/** What the pipeline last reported, for when the live [Format] carries no usable rate or. */
internal fun PlaybackService.lastReportedSampleRateHz(): Int? {
    val status = AudioOutputStatus.current.value
    return NerdStats.current.value?.sampleRateHz?.takeIf { it > 0 }
        ?: status.actualSampleRateHz?.takeIf { it > 0 }
        ?: status.negotiationResult?.output?.sampleRateHz?.takeIf { it > 0 }
}

internal fun PlaybackService.lastReportedChannelCount(): Int? {
    val status = AudioOutputStatus.current.value
    return NerdStats.current.value?.channels?.takeIf { it > 0 }
        ?: status.negotiationResult?.output?.channelCount?.takeIf { it > 0 }
}

/** Applies the user's USB-DAC preference through the public Android routing API. */
internal fun PlaybackService.applyOutputRoute() {
    val manager = audioManager ?: return
    val usb = preferredUsbDevice()
    val chosen = AudioRouting.infoFor(manager, AudioRouting.selectedId.value)
    val preferred = chosen ?: usb.takeIf { AppSettings.preferUsbDac.value }
    eachPlayer { it.setPreferredAudioDevice(preferred) }

    val activeDevice = resolveActiveOutputDevice()
    val routeKind = resolveActiveRouteKind(activeDevice)

    val format = currentAudioInputFormat
    val measured by lazy(LazyThreadSafetyMode.NONE) { format?.measure() }
    val sampleRate = format?.sampleRate?.takeIf { it > 0 }
        ?: measured?.sampleRateHz?.takeIf { it > 0 }
        ?: lastReportedSampleRateHz()
    val channels = format?.channelCount?.takeIf { it > 0 }
        ?: measured?.channels?.takeIf { it > 0 }
        ?: lastReportedChannelCount()
        ?: 2
    val directSupport = if (sampleRate != null) {
        DirectAudioProbe.probeDirectSupport(
            audioManager = manager,
            sampleRateHz = sampleRate,
            channelCount = channels,
            activeDevice = activeDevice,
        )
    } else {
        DirectAudioProbe.DirectSupport.NONE
    }
    val btTelemetry = if (routeKind == AudioRouting.Kind.BLUETOOTH) bluetoothTracker.telemetry.value else null

    AudioOutputStatus.publish(
        manager = manager,
        requestedPcmMode = AppSettings.outputPcmMode.value,
        preferred = activeDevice,
        floatEnabled = shouldEnableFloatOutput(),
        routeKind = routeKind,
        directSupport = directSupport,
        bluetoothTelemetry = btTelemetry,
        systemMixerRateHz = if (routeKind == AudioRouting.Kind.USB) 48000 else null,
    )

    if (format != null) {
        resolvePreferredOutputEncoding(format)
    }
}

internal fun PlaybackService.resolvePreferredOutputEncoding(format: Format): PcmEncoding? {
    val manager = audioManager ?: return null
    val activeDevice = resolveActiveOutputDevice()
    val routeKind = resolveActiveRouteKind(activeDevice)

    if (routeKind == AudioRouting.Kind.PHONE) {
        return PcmEncoding.PCM_16BIT
    }

    val inputFormat = currentAudioInputFormat ?: format
    val measuredFormat = format.measure()
    val measuredInput by lazy(LazyThreadSafetyMode.NONE) {
        if (inputFormat === format) measuredFormat else inputFormat.measure()
    }

    val sampleRate = format.sampleRate.takeIf { it > 0 }
        ?: inputFormat.sampleRate.takeIf { it > 0 }
        ?: measuredFormat.sampleRateHz?.takeIf { it > 0 }
        ?: measuredInput.sampleRateHz?.takeIf { it > 0 }
        ?: lastReportedSampleRateHz()
        ?: return null

    val channels = format.channelCount.takeIf { it > 0 }
        ?: inputFormat.channelCount.takeIf { it > 0 }
        ?: measuredFormat.channels?.takeIf { it > 0 }
        ?: measuredInput.channels?.takeIf { it > 0 }
        ?: lastReportedChannelCount()
        ?: 2
    val bitDepth = measuredFormat.bitDepth
        ?: measuredInput.bitDepth
        ?: NerdStats.current.value?.bitDepth ?: when (inputFormat.pcmEncoding) {
        C.ENCODING_PCM_32BIT -> 32
        C.ENCODING_PCM_24BIT -> 24
        C.ENCODING_PCM_FLOAT -> 32
        else -> when (format.pcmEncoding) {
            C.ENCODING_PCM_32BIT -> 32
            C.ENCODING_PCM_24BIT -> 24
            C.ENCODING_PCM_FLOAT -> 32
            else -> 16
        }
    }

    val sourceEncoding = if (inputFormat.sampleMimeType != null && inputFormat.sampleMimeType != "audio/raw") {
        inputFormat.sampleMimeType!!
    } else {
        format.sampleMimeType ?: "audio/raw"
    }

    val source = SourceDescriptor(
        encoding = sourceEncoding,
        sampleRateHz = sampleRate,
        channelCount = channels,
        bitDepth = bitDepth,
    )

    val directSupport = DirectAudioProbe.probeDirectSupport(
        audioManager = manager,
        sampleRateHz = sampleRate,
        channelCount = channels,
        activeDevice = activeDevice,
    )
    val btTelemetry = if (routeKind == AudioRouting.Kind.BLUETOOTH) bluetoothTracker.telemetry.value else null

    val advertisedEncodings = activeDevice?.encodings?.toList() ?: emptyList()
    val advertisedSampleRates = activeDevice?.sampleRates?.toList() ?: emptyList()

    val negotiation = OutputNegotiator.negotiate(
        source = source,
        decoderName = AudioOutputStatus.current.value.decoderName,
        sampleRateHz = sampleRate,
        channelCount = channels,
        routeKind = routeKind,
        deviceName = activeDevice?.productName?.toString()?.ifBlank { null } ?: "System default",
        advertisedEncodings = advertisedEncodings,
        advertisedSampleRates = advertisedSampleRates,
        requestedMode = AppSettings.outputPcmMode.value,
        directSupport = directSupport,
        bluetoothTelemetry = btTelemetry,
        delegateSupportsFloat = shouldEnableFloatOutput(),
        delegateSupportsPcm24 = false,
        knownSystemMixerRateHz = if (routeKind == AudioRouting.Kind.USB) 48000 else null,
    )

    AudioOutputStatus.publishNegotiation(negotiation)

    return negotiation.output.encoding
}

