package com.lilybloom.music.playback

import android.media.AudioDeviceInfo
import android.media.AudioFormat
import android.media.AudioManager
import androidx.media3.common.C
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.audio.AudioSink
import com.lilybloom.music.playback.audio.DirectAudioProbe
import com.lilybloom.music.playback.audio.bitperfect.BitPerfectOutput
import com.lilybloom.music.playback.audio.bitperfect.DacVolume
import com.lilybloom.music.playback.audio.bitperfect.usb.UsbDirectDevices
import com.lilybloom.music.data.TrackLog
import com.lilybloom.music.data.innertube.StreamResolver
import com.lilybloom.music.data.settings.AppSettings
import com.lilybloom.music.data.listentogether.ListenTogether
import com.lilybloom.music.data.settings.BitPerfectMode
import com.lilybloom.music.data.settings.EqualizerMode
import com.lilybloom.music.ui.player.discardBlockedAutoMixAmbient
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.collect
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.drop
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import kotlin.math.pow
import kotlin.math.roundToInt

internal fun PlaybackService.requestOutputReconfiguration(rebuild: Boolean = false) {
    outputReconfigureJob?.cancel()
    outputReconfigureJob = scope.launch {
        while (crossfade?.isTransitioning() == true) delay(50)
        val requestedFloat = shouldEnableFloatOutput()
        if (requestedFloat == configuredFloatOutput && !rebuild) {
            applyOutputRoute()
        } else {
            rebuildPlayersForOutput(requestedFloat)
        }
    }
}

/** Rebuilds Media3's immutable AudioSink configuration without restarting the app or. */
internal fun PlaybackService.rebuildPlayersForOutput(enableFloat: Boolean) {
    val oldActive = player ?: return
    val oldSpare = spare ?: return
    val items = List(oldActive.mediaItemCount) { oldActive.getMediaItemAt(it) }
    val index = oldActive.currentMediaItemIndex.takeIf { it != C.INDEX_UNSET } ?: 0
    val position = oldActive.currentPosition.coerceAtLeast(0L)
    val playWhenReady = oldActive.playWhenReady
    val repeatMode = oldActive.repeatMode

    oldActive.playWhenReady = false
    crossfade?.release()
    oldActive.removeListener(playbackListener)
    oldActive.removeAnalyticsListener(formatListener)

    configuredFloatOutput = enableFloat
    activeFilter = transitionFilterA
    spareFilter = transitionFilterB
    val newActive = buildPlayer(
        spatialAudioProcessorA,
        equalizerProcessorA,
        transitionFilterA,
        loudnessA,
        karaokeA,
        roomReverbA,
        ownsSession = true,
    )
    val newSpare = buildPlayer(
        spatialAudioProcessorB,
        equalizerProcessorB,
        transitionFilterB,
        loudnessB,
        karaokeB,
        roomReverbB,
        ownsSession = false,
    )
    player = newActive
    spare = newSpare
    newSpare.audioSessionId = newActive.audioSessionId
    AppSettings.audioSessionId.value = newActive.audioSessionId
    applySettings(newActive)
    applySettings(newSpare)
    newActive.repeatMode = repeatMode
    applyEqualizer()
    applySpatialAudioEnabled()
    applySoundRoom()
    if (items.isNotEmpty()) {
        newActive.setMediaItems(items, index.coerceIn(items.indices), position)
        setupLoudness(items.getOrNull(index.coerceIn(items.indices))?.mediaId)
    }
    newActive.addListener(playbackListener)
    newActive.addAnalyticsListener(formatListener)

    val newCrossfade = createCrossfadeController()
    crossfade = newCrossfade
    newCrossfade.start()
    switchSessionPlayer(newActive, newCrossfade)
    applyOutputRoute()
    if (items.isNotEmpty()) newActive.prepare()
    retireThenStart(oldActive, oldSpare, newActive, playWhenReady)
    TrackLog.i(
        "AUDIO_OUT",
        "live output switch: ${if (enableFloat) "PCM_FLOAT" else "PCM_16BIT"}",
        about = newActive.currentMediaItem?.mediaId,
    )
}

internal fun PlaybackService.preferredUsbDevice(): AudioDeviceInfo? = audioManager
    ?.getDevices(AudioManager.GET_DEVICES_OUTPUTS)
    ?.firstOrNull { device ->
        device.type == AudioDeviceInfo.TYPE_USB_DEVICE ||
            device.type == AudioDeviceInfo.TYPE_USB_HEADSET ||
            device.type == AudioDeviceInfo.TYPE_USB_ACCESSORY
    }

internal fun PlaybackService.resolveActiveOutputDevice(): AudioDeviceInfo? {
    val manager = audioManager ?: return null
    val infos = runCatching { manager.getDevices(AudioManager.GET_DEVICES_OUTPUTS) }.getOrNull() ?: return null
    val chosen = AudioRouting.infoFor(manager, AudioRouting.selectedId.value)
    val preferred = chosen ?: preferredUsbDevice().takeIf { AppSettings.preferUsbDac.value }
    return preferred ?: AudioRouting.activeOf(infos, null)
}

internal fun PlaybackService.resolveActiveRouteKind(device: AudioDeviceInfo?): AudioRouting.Kind {
    if (device == null) return AudioRouting.Kind.PHONE
    return AudioRouting.kindOf(device.type) ?: AudioRouting.Kind.PHONE
}

internal fun PlaybackService.shouldEnableFloatOutput(): Boolean {
    val activeDevice = resolveActiveOutputDevice()
    val routeKind = resolveActiveRouteKind(activeDevice)
    val advertisesFloat = activeDevice?.encodings?.contains(AudioFormat.ENCODING_PCM_FLOAT) == true
    val directFloatSupported = audioManager?.let { mgr ->
        DirectAudioProbe.probeDirectSupport(mgr, 48000, 2, activeDevice).supportsFloat
    } ?: false
    return AudioOutputPolicy.shouldUseFloatOutput(
        requestedMode = AppSettings.outputPcmMode.value,
        routeKind = routeKind,
        advertisesPcmFloat = advertisesFloat || directFloatSupported,
        bluetoothCodecBitDepth = bluetoothCodecBitDepth(routeKind),
    )
}

/** The negotiated A2DP bit depth, only when Android actually reported it. */
internal fun PlaybackService.bluetoothCodecBitDepth(routeKind: AudioRouting.Kind): Int? {
    if (routeKind != AudioRouting.Kind.BLUETOOTH) return null
    val telemetry = bluetoothTracker.telemetry.value
    return telemetry.bitDepth.takeIf { telemetry.isConnected && telemetry.isAuthoritative }
}

internal fun PlaybackService.observeSettings() {
    scope.launch {
        AppSettings.autoMixArtwork.collect {
            if (autoMixArtworkGeneration?.let { !allowsAnyAutoMixArtwork(it) } == true) {
                autoMixArtworkJob?.cancel()
                autoMixArtworkGeneration = null
            }
            discardBlockedAutoMixAmbient { allowsAutoMixArtwork(it) }
        }
    }
    scope.launch {
        AppSettings.smartFadeEnabled.collect { enabled ->
            if (!enabled) crossfade?.cancelAutoMixVisual()
        }
    }
    scope.launch {
        AppSettings.hapticFeedbackEnabled.drop(1).collect { publishWidgetState() }
    }
    scope.launch {
        AppSettings.skipSilence.collect { on -> eachPlayer { it.skipSilenceEnabled = on } }
    }
    scope.launch {
        AppSettings.preferMusicOnly.drop(1).collect {
            MusicOnlyPlayback.reset()
            cancelPrefetch()
            player?.let { live ->
                convertVideosAround(live)
                if (live.isPlaying) prefetchAround(live)
            }
        }
    }
    scope.launch {
        AppSettings.preferUsbDac.drop(1).collect { requestOutputReconfiguration() }
    }
    scope.launch {
        AudioRouting.selectedId.drop(1).collect { requestOutputReconfiguration() }
    }
    scope.launch {
        AppSettings.outputPcmMode.drop(1).collect { requestOutputReconfiguration() }
    }
    UsbDirectDevices.init(this)
    BitPerfectOutput.watch(this)
    scope.launch {
        var available = false
        DacVolume.level.collect { level ->
            val now = level != null
            activeSessionPlayer?.onDacVolumeChanged(routeChanged = now != available)
            available = now
        }
    }
    UsbDirectDevices.onChanged = {
        BitPerfectOutput.refreshReady(this)
        scope.launch {
            if (AppSettings.bitPerfectMode.value == BitPerfectMode.USB_DIRECT) {
                UsbDirectDevices.requestPermission(this@observeSettings)
                requestOutputReconfiguration(rebuild = true)
            }
        }
    }
    scope.launch {
        AppSettings.bitPerfectMode.collect { mode ->
            BitPerfectOutput.refreshReady(this@observeSettings)
            if (mode == BitPerfectMode.USB_DIRECT) UsbDirectDevices.requestPermission(this@observeSettings)
        }
    }
    scope.launch {
        AppSettings.bitPerfectMode.drop(1).collect { requestOutputReconfiguration(rebuild = true) }
    }
    scope.launch {
        AppSettings.usbAllowFixedVolume.drop(1).collect {
            if (AppSettings.bitPerfectMode.value == BitPerfectMode.USB_DIRECT) {
                requestOutputReconfiguration(rebuild = true)
            }
        }
    }
    scope.launch {
        AppSettings.convertForLimitedDac.drop(1).collect {
            if (AppSettings.bitPerfectMode.value != BitPerfectMode.OFF) {
                requestOutputReconfiguration(rebuild = true)
            }
        }
    }
    scope.launch {
        AppSettings.playbackSpeed.collect { speed ->
            if (crossfade?.isTransitioning() == true) return@collect
            crossfade?.applyPlaybackSpeed(speed) ?: eachPlayer { it.setToneAwareSpeed(speed) }
        }
    }
    scope.launch {
        lyricsSettingChanges(
            AppSettings.syncedLyrics,
            AppSettings.lyricsSources,
            AppSettings.lyricsSourceOrder,
            AppSettings.prioritizeSyllableSync,
        ).collect {
            loadLyricsForCurrentTrack()
        }
    }
    scope.launch {
        AppSettings.spatialAudio.collect { applySpatialAudioEnabled() }
    }
    scope.launch {
        AppSettings.soundRoom.collect { applySoundRoom() }
    }
    // Joining a party suspends every sheet effect; leaving resumes them.
    // Speed and pitch re-apply through the same call the collectors use,
    // style and room through their own.
    scope.launch {
        ListenTogether.state.map { it.inParty }.distinctUntilChanged().drop(1).collect {
            if (crossfade?.isTransitioning() != true) {
                val speed = AppSettings.playbackSpeed.value
                crossfade?.applyPlaybackSpeed(speed) ?: eachPlayer { it.setToneAwareSpeed(speed) }
            }
            applyEqualizer()
            applySoundRoom()
        }
    }
    // Effects pause bit-perfect output without touching its setting:
    // crossing the boundary rebuilds the players so the routing sink
    // re-decides, and returning to original rebuilds them back.
    scope.launch {
        combine<Any, Boolean>(
            AppSettings.playbackSpeed,
            AppSettings.soundStyle,
            AppSettings.soundPitchSemitones,
            AppSettings.soundOctave,
            AppSettings.soundRoom,
            AppSettings.bitPerfectMode,
            ListenTogether.state.map { it.inParty }.distinctUntilChanged(),
        ) { bitPerfectPausedBySoundEffects() }
            .distinctUntilChanged()
            .drop(1)
            .collect {
                BitPerfectOutput.refreshReady(this@observeSettings)
                requestOutputReconfiguration(rebuild = true)
            }
    }
    scope.launch {
        AppSettings.loudnessNormalization.collect {
            setupLoudness(player?.currentMediaItem?.mediaId)
        }
    }
    scope.launch {
        combine(
            AppSettings.loudnessOffOnSpeaker,
            AudioOutputStatus.current.map { it.routeKind == AudioRouting.Kind.PHONE }.distinctUntilChanged(),
        ) { off, onSpeaker -> off && onSpeaker }
            .distinctUntilChanged()
            .drop(1)
            .collect { setupLoudness(player?.currentMediaItem?.mediaId) }
    }
    scope.launch {
        combine<Any, Unit>(
            AppSettings.equalizerEnabled,
            AppSettings.equalizerMode,
            AppSettings.equalizerToneX,
            AppSettings.equalizerToneY,
            AppSettings.equalizerFocused,
            AppSettings.equalizerBalance,
            AppSettings.equalizerBands,
            AppSettings.soundStyle,
        ) { }.collect { applyEqualizer() }
    }
    scope.launch {
        combine<Any, Unit>(
            AppSettings.equalizerEnabled,
            AppSettings.equalizerMode,
            AppSettings.equalizerTempoPercent,
            AppSettings.equalizerPitchPercent,
            AppSettings.equalizerSampleRatePercent,
            AppSettings.soundPitchSemitones,
            AppSettings.soundOctave,
        ) { }.collect {
            if (crossfade?.isTransitioning() == true) return@collect
            val speed = AppSettings.playbackSpeed.value
            crossfade?.applyPlaybackSpeed(speed) ?: eachPlayer { it.setToneAwareSpeed(speed) }
        }
    }
}

/** Renders the equaliser settings into a curve and hands it to both processors. */
internal fun PlaybackService.applyEqualizer() {
    val eqEnabled = AppSettings.equalizerEnabled.value
    val baseCurve = if (!eqEnabled) {
        EqCurve.FLAT
    } else {
        when (AppSettings.equalizerMode.value) {
            EqualizerMode.DYNAMIC -> toneCurve(
                x = AppSettings.equalizerToneX.value,
                y = AppSettings.equalizerToneY.value,
                focused = AppSettings.equalizerFocused.value,
            )
            EqualizerMode.MANUAL -> manualCurve(AppSettings.equalizerBands.value)
            EqualizerMode.TONE -> EqCurve.FLAT
        }
    }
    // The sheet's style adds its curve to the equaliser's own and runs
    // even with the equaliser off; in a party it does not apply at all.
    val style = if (ListenTogether.state.value.inParty) {
        SoundStyle.ORIGINAL
    } else {
        AppSettings.soundStyle.value
    }
    val curve = combinedEqCurve(baseCurve, style)
    val enabled = eqEnabled || style != SoundStyle.ORIGINAL
    val balance = if (eqEnabled) AppSettings.equalizerBalance.value else 0f
    equalizerProcessorA.setTuning(enabled, curve, balance)
    equalizerProcessorB.setTuning(enabled, curve, balance)
}

/** The sheet's room on both players; silent in a Listen Together party. */
internal fun PlaybackService.applySoundRoom() {
    val room = if (ListenTogether.state.value.inParty) {
        SoundRoom.HENING
    } else {
        AppSettings.soundRoom.value
    }
    roomReverbA.room = room
    roomReverbB.room = room
}

/** The effective spatial-audio state: the user's toggle. */
internal fun PlaybackService.applySpatialAudioEnabled() {
    val enabled = AppSettings.spatialAudio.value && !activeTrackIsDolbyAtmos
    spatialAudioProcessorA.enabled = enabled
    spatialAudioProcessorB.enabled = enabled
}

/** First-heard cut of one logical track, used as the loudness anchor. */
internal data class VersionPairLoudness(
    val anchorId: String,
    val anchorDb: Double?,
    val otherId: String,
)

/** Relative trim that makes the paired cut match the anchor cut. */
internal fun versionPairTrimMb(anchorDb: Double?, currentDb: Double?): Int? {
    if (anchorDb == null || currentDb == null) return null
    return ((anchorDb - currentDb) * 100.0).roundToInt().coerceIn(-600, 600)
}

/** Effective gain: a version pair matches the anchor as actually heard. */
internal fun effectiveLoudnessGainMb(
    mediaId: String,
    normalizationEnabled: Boolean,
    ownGainMb: Int?,
    pair: VersionPairLoudness?,
    anchorDb: Double?,
    currentDb: Double?,
    anchorOwnGainMb: Int? = null,
): Int? {
    if (pair != null && mediaId == pair.otherId && anchorDb != null && currentDb != null) {
        val heardAnchorDb = anchorDb + (anchorOwnGainMb ?: 0) / 100.0
        return versionPairTrimMb(heardAnchorDb, currentDb)
    }
    if (!normalizationEnabled) return null
    return ownGainMb
}

/** The linear gain [LoudnessProcessor] applies to [mediaId]. */
internal fun PlaybackService.loudnessGainFor(mediaId: String): Float {
    val pair = versionPairLoudness
    val gainMb = effectiveLoudnessGainMb(
        mediaId = mediaId,
        normalizationEnabled = AppSettings.loudnessNormalization.value,
        ownGainMb = loudnessGainMb(mediaId),
        pair = pair,
        anchorDb = pair?.anchorDb ?: pair?.anchorId?.let(StreamResolver::loudnessDbFor),
        currentDb = StreamResolver.loudnessDbFor(mediaId),
        anchorOwnGainMb = pair?.anchorId?.let { loudnessGainMb(it) },
    )
    return gainMb?.let { 10.0.pow(it / 2000.0).toFloat() } ?: 1f
}

internal fun PlaybackService.loudnessGainMb(mediaId: String?): Int? {
    if (!AppSettings.loudnessNormalization.value) return null
    if (AppSettings.loudnessOffOnSpeaker.value &&
        AudioOutputStatus.current.value.routeKind == AudioRouting.Kind.PHONE
    ) return null
    val id = mediaId?.takeIf { it.isNotBlank() } ?: return null
    val loudnessDb = StreamResolver.loudnessDbFor(id) ?: return null
    return (-loudnessDb * 100.0).roundToInt().coerceIn(MIN_LOUDNESS_GAIN_MB, MAX_LOUDNESS_GAIN_MB)
}

/** Points the session player's loudness stage at [mediaId] and the track queued after it. */
internal fun PlaybackService.setupLoudness(mediaId: String?) {
    val exoPlayer = player ?: return
    activeLoudness().track(mediaId, nextMediaIdOf(exoPlayer))
    publishLoudnessFor(mediaId)
}

/** The track [exoPlayer] will move onto gaplessly, if any. */
internal fun PlaybackService.nextMediaIdOf(exoPlayer: ExoPlayer): String? {
    val next = exoPlayer.nextMediaItemIndex
    if (next == C.INDEX_UNSET || next !in 0 until exoPlayer.mediaItemCount) return null
    return exoPlayer.getMediaItemAt(next).mediaId
}

internal fun PlaybackService.publishLoudnessFor(mediaId: String?) {
    val pair = versionPairLoudness
    val gainMb = mediaId?.let {
        effectiveLoudnessGainMb(
            mediaId = it,
            normalizationEnabled = AppSettings.loudnessNormalization.value,
            ownGainMb = loudnessGainMb(it),
            pair = pair,
            anchorDb = pair?.anchorDb ?: pair?.anchorId?.let(StreamResolver::loudnessDbFor),
            currentDb = StreamResolver.loudnessDbFor(it),
            anchorOwnGainMb = pair?.anchorId?.let { anchor -> loudnessGainMb(anchor) },
        )
    }
    val lufs = mediaId?.takeIf { it.isNotBlank() }?.let(StreamResolver::loudnessDbFor)
    if (gainMb == null || lufs == null) {
        AudioOutputStatus.publishLoudness(gainDb = null, lufs = null)
    } else {
        AudioOutputStatus.publishLoudness(gainDb = gainMb / 100f, lufs = lufs.toFloat())
    }
}

/** One re-read of the readout, a few seconds after a transition. */
internal fun PlaybackService.scheduleLoudnessRetry(mediaId: String?) {
    loudnessRetryJob?.cancel()
    val id = mediaId?.takeIf { it.isNotBlank() } ?: return
    if (StreamResolver.loudnessDbFor(id) != null) return
    loudnessRetryJob = scope.launch {
        delay(LOUDNESS_RETRY_MS)
        if (player?.currentMediaItem?.mediaId == id) publishLoudnessFor(id)
    }
}


/** Read-only Audio/Video volume snapshot for the fixed-system-volume toggle test. */
internal fun PlaybackService.logVersionSwapVolume(
    event: String,
    generation: Int,
    sourceId: String,
    sourceIsVideo: Boolean,
    targetId: String,
    targetIsVideo: Boolean,
    outcome: String,
) {
    val pair = versionPairLoudness
    val sourceDb = StreamResolver.loudnessDbFor(sourceId)
    val targetDb = StreamResolver.loudnessDbFor(targetId)
    val anchorDb = pair?.anchorDb ?: pair?.anchorId?.let(StreamResolver::loudnessDbFor)
    fun effective(id: String): Int? = effectiveLoudnessGainMb(
        mediaId = id,
        normalizationEnabled = AppSettings.loudnessNormalization.value,
        ownGainMb = loudnessGainMb(id),
        pair = pair,
        anchorDb = anchorDb,
        currentDb = StreamResolver.loudnessDbFor(id),
        anchorOwnGainMb = pair?.anchorId?.let { loudnessGainMb(it) },
    )
    val systemIndex = audioManager?.getStreamVolume(AudioManager.STREAM_MUSIC)
    val systemMax = audioManager?.getStreamMaxVolume(AudioManager.STREAM_MUSIC)
    TrackLog.d(
        "VolumeConsistency",
        "event=$event generation=$generation outcome=$outcome sourceId=$sourceId sourceIsVideo=$sourceIsVideo " +
            "targetId=$targetId targetIsVideo=$targetIsVideo anchorId=${pair?.anchorId} otherId=${pair?.otherId} " +
            "anchorDb=$anchorDb sourceDb=$sourceDb targetDb=$targetDb " +
            "sourceOwnGainMb=${loudnessGainMb(sourceId)} targetOwnGainMb=${loudnessGainMb(targetId)} " +
            "sourceEffectiveGainMb=${effective(sourceId)} targetEffectiveGainMb=${effective(targetId)} " +
            "normalization=${AppSettings.loudnessNormalization.value} " +
            "offOnSpeaker=${AppSettings.loudnessOffOnSpeaker.value} route=${AudioOutputStatus.current.value.routeKind} " +
            "activeVolume=${player?.volume} spareVolume=${spare?.volume} " +
            "activePlaying=${player?.isPlaying} sparePlaying=${spare?.isPlaying} " +
            "loudnessA=${loudnessA.snapshot()} loudnessB=${loudnessB.snapshot()} " +
            "systemMusicVolume=$systemIndex/$systemMax",
        about = targetId,
    )
}
