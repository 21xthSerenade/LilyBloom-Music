@file:OptIn(androidx.media3.common.util.UnstableApi::class)
package com.lilybloom.music.ui.player

import androidx.media3.common.PlaybackParameters
import androidx.media3.common.Player
import androidx.media3.exoplayer.ExoPlayer
import com.lilybloom.music.playback.toSong
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlin.math.abs

internal const val VIDEO_SYNC_SETTLING_MS = 750L

internal fun shouldSettleVideoSync(
    firstFrameAtMs: Long,
    nowMs: Long,
    settledGeneration: Int,
    generation: Int,
): Boolean = firstFrameAtMs > 0L && settledGeneration != generation &&
    nowMs - firstFrameAtMs >= VIDEO_SYNC_SETTLING_MS

internal fun inVideoSyncSettling(firstFrameAtMs: Long, nowMs: Long): Boolean =
    firstFrameAtMs > 0L && nowMs - firstFrameAtMs < VIDEO_SYNC_SETTLING_MS

/** Pre-shown drift corrections allowed per load generation. */
internal const val PRE_SHOWN_SEEK_MAX = 3

/**
 * A picture that has not shown yet still owes the Audio clock its
 * position: an initial seek that landed at 0 while the song is far
 * in must be corrected before the first frame, not after it. The
 * correction is bounded by the usual seek cooldown and a small
 * per-generation budget, so it can never become a seek loop that
 * starves the first-frame epoch.
 */
internal fun shouldCorrectPreShownDrift(
    shownVideoId: String?,
    loadedId: String?,
    driftMs: Long,
    sinceLastSeekMs: Long,
    correctionsUsed: Int,
): Boolean = loadedId != null && shownVideoId != loadedId &&
    abs(driftMs) > MusicVideoEngine.SEEK_DRIFT_MS &&
    sinceLastSeekMs > MusicVideoEngine.SEEK_COOLDOWN_MS &&
    correctionsUsed < PRE_SHOWN_SEEK_MAX

/** Which Audio player, if any, is the master clock for Video sync. */
internal enum class AudioMasterClockSource {
    CONTROLLER,
    PLAYBACK_DECK,
    NONE,
}

/** One Audio player's clock identity at a moment in time. */
internal data class AudioClockSnapshot(
    val mediaId: String?,
    val positionMs: Long,
    val isPlaying: Boolean,
    val speed: Float,
    val durationMs: Long,
    val playbackState: Int,
    val isVideo: Boolean = false,
)

/** The selected Audio master clock, with both identities for diagnostics. */
internal data class AudioMasterClock(
    val source: AudioMasterClockSource,
    val mediaId: String?,
    val positionMs: Long,
    val isPlaying: Boolean,
    val speed: Float,
    val durationMs: Long,
    val playbackState: Int,
    val isVideo: Boolean,
    val controllerMediaId: String?,
    val playbackDeckMediaId: String?,
) {
    val diagnosticKey: String
        get() = "$source|$mediaId|$controllerMediaId|$playbackDeckMediaId"

    val diagnosticDetail: String
        get() = "source=$source mediaId=$mediaId controllerMediaId=$controllerMediaId " +
            "playbackDeckMediaId=$playbackDeckMediaId positionMs=$positionMs " +
            "isPlaying=$isPlaying speed=$speed state=$playbackState"
}

private fun AudioClockSnapshot?.isValidAudioClock(): Boolean =
    this != null && mediaId != null &&
        playbackState != Player.STATE_IDLE && playbackState != Player.STATE_ENDED

private fun audioMasterClockFrom(
    source: AudioMasterClockSource,
    snapshot: AudioClockSnapshot,
    controller: AudioClockSnapshot?,
    playbackDeck: AudioClockSnapshot?,
): AudioMasterClock = AudioMasterClock(
    source = source,
    mediaId = snapshot.mediaId,
    positionMs = snapshot.positionMs.coerceAtLeast(0L),
    isPlaying = snapshot.isPlaying,
    speed = snapshot.speed.takeIf { it > 0f } ?: 1f,
    durationMs = snapshot.durationMs.takeIf { it > 0L } ?: 0L,
    playbackState = snapshot.playbackState,
    isVideo = snapshot.isVideo,
    controllerMediaId = controller?.mediaId,
    playbackDeckMediaId = playbackDeck?.mediaId,
)

/**
 * The one Audio master clock selection for every Video sync path.
 * Identity beats validity alone: a deck matching the expected
 * source/candidate/loaded video wins over a controller still
 * naming another track, and a controller matching the expected
 * identity wins over a stale outgoing deck. With no identity to
 * check against, or neither side matching, the valid controller
 * stays authoritative; a mismatched deck alone is no clock.
 */
internal fun selectAudioMasterClock(
    controller: AudioClockSnapshot?,
    playbackDeck: AudioClockSnapshot?,
    expectedMediaIds: Set<String>,
): AudioMasterClock {
    val controllerValid = controller.isValidAudioClock()
    val deckValid = playbackDeck.isValidAudioClock()
    val controllerMatches = controllerValid &&
        (expectedMediaIds.isEmpty() || controller!!.mediaId in expectedMediaIds)
    val deckMatches = deckValid &&
        (expectedMediaIds.isEmpty() || playbackDeck!!.mediaId in expectedMediaIds)
    return when {
        // Stale controller, current deck: the deck is the clock.
        deckMatches && !controllerMatches && expectedMediaIds.isNotEmpty() ->
            audioMasterClockFrom(
                AudioMasterClockSource.PLAYBACK_DECK,
                playbackDeck!!,
                controller,
                playbackDeck,
            )
        controllerValid -> audioMasterClockFrom(
            AudioMasterClockSource.CONTROLLER,
            controller!!,
            controller,
            playbackDeck,
        )
        deckValid && (deckMatches || playbackDeck!!.mediaId == controller?.mediaId) ->
            audioMasterClockFrom(
                AudioMasterClockSource.PLAYBACK_DECK,
                playbackDeck!!,
                controller,
                playbackDeck,
            )
        else -> AudioMasterClock(
            source = AudioMasterClockSource.NONE,
            mediaId = null,
            positionMs = 0L,
            isPlaying = false,
            speed = 1f,
            durationMs = 0L,
            playbackState = Player.STATE_IDLE,
            isVideo = false,
            controllerMediaId = controller?.mediaId,
            playbackDeckMediaId = playbackDeck?.mediaId,
        )
    }
}

private fun Player?.toAudioClockSnapshot(): AudioClockSnapshot? = this?.let { player ->
    val item = player.currentMediaItem
    AudioClockSnapshot(
        mediaId = item?.mediaId,
        positionMs = player.currentPosition,
        isPlaying = player.isPlaying,
        speed = player.playbackParameters.speed,
        durationMs = player.duration,
        playbackState = player.playbackState,
        isVideo = item?.toSong()?.isVideo == true,
    )
}

/** Current Audio master clock; Audio stays master, lyrics untouched. */
internal fun MusicVideoEngine.audioMasterClock(): AudioMasterClock =
    selectAudioMasterClock(
        controller = controller.toAudioClockSnapshot(),
        playbackDeck = playbackPlayer.toAudioClockSnapshot(),
        expectedMediaIds = setOfNotNull(
            preparationSource?.videoId,
            preparationCandidate?.videoId,
            loadedId,
        ),
    )

/** Song on the selected Audio master clock, if any. */
internal fun MusicVideoEngine.currentAudioSong():
    com.lilybloom.music.data.model.Song? = when (audioMasterClock().source) {
    AudioMasterClockSource.CONTROLLER -> controller?.currentMediaItem?.toSong()
    AudioMasterClockSource.PLAYBACK_DECK -> playbackPlayer?.currentMediaItem?.toSong()
    AudioMasterClockSource.NONE -> null
}

/** Records clock identity changes without spamming every sync tick. */
internal fun MusicVideoEngine.recordAudioClockDiagnostic(
    clock: AudioMasterClock,
    stage: String,
) {
    if ((stage == "audio-clock-source" || stage == "audio-clock-unavailable") &&
        lastAudioClockDiagnosticKey == clock.diagnosticKey
    ) {
        return
    }
    lastAudioClockDiagnosticKey = clock.diagnosticKey
    recordPreparation(
        _preparation.value.readiness,
        stage,
        clock.diagnosticDetail,
    )
}

internal fun MusicVideoEngine.startSync() {
    if (syncJob?.isActive == true) return
    syncJob = scope.launch {
        while (isActive) {
            sync()
            delay(SYNC_EVERY_MS)
        }
    }
}

/** Stops the sync loop; the next claim or activation restarts it. */
internal fun MusicVideoEngine.stopSync() {
    syncJob?.cancel()
    syncJob = null
}

/**
 * One bounded drift correction before the first frame shows. The
 * seek stays inside the installed load and output, so the frame
 * epoch still confirms only through its analytics barrier.
 */
private fun MusicVideoEngine.correctPreShownDrift(
    exo: ExoPlayer,
    audioPos: Long,
    nowMs: Long,
    leadMs: Long,
): Boolean {
    if (preShownSeekGeneration != loadGeneration) {
        preShownSeekGeneration = loadGeneration
        preShownSeekCount = 0
    }
    val drift = exo.currentPosition - audioPos
    if (!shouldCorrectPreShownDrift(
            shownVideoId = _shownVideoId.value,
            loadedId = loadedId,
            driftMs = drift,
            sinceLastSeekMs = nowMs - lastSeekAt,
            correctionsUsed = preShownSeekCount,
        )
    ) {
        return false
    }
    preShownSeekCount++
    recordPreparation(
        _preparation.value.readiness,
        "pre-shown-drift-seek",
        "driftMs=$drift targetMs=${audioPos + leadMs} " +
            "correction=$preShownSeekCount/$PRE_SHOWN_SEEK_MAX " +
            "generation=$loadGeneration",
        officialVideoId = loadedId,
    )
    seek(exo, audioPos + leadMs)
    return true
}

/** Holds the picture to the audio: same play state, same rate, the same moment. */
internal fun MusicVideoEngine.sync() {
    val exo = player ?: return
    // No surface, no picture to hold: during the release grace the
    // loop is stopped and direct listener calls must not seek or
    // restart playback blind. Reattachment restarts sync.
    if (surfaces.isEmpty()) return
    if (!sourceIsCurrent() || exo.playbackState == Player.STATE_IDLE) return
    if (exo.playbackState == Player.STATE_ENDED) {
        // Initial seek past a shorter MV's end lands here before any
        // frame: step back to its last frame so the gate can open.
        if (_shownVideoId.value != loadedId && exo.duration > 500L) {
            exo.playWhenReady = false
            seek(exo, exo.duration)
        } else {
            // Shorter MV already shown: hold its last frame paused.
            // Never let ENDED restart the picture or the deck.
            exo.playWhenReady = false
        }
        return
    }
    val clock = audioMasterClock()
    if (clock.source == AudioMasterClockSource.NONE) {
        // No valid Audio clock: pause the picture explicitly instead
        // of drifting on a stale controller or mismatched deck.
        exo.playWhenReady = false
        recordAudioClockDiagnostic(clock, "audio-clock-unavailable")
        return
    }
    recordAudioClockDiagnostic(clock, "audio-clock-source")
    // Same locked snapshot as initial seek and first frame; a
    // recovery load only moves the generation label, never mapping.
    ensureAlignmentLockedForLoad()
    val speed = clock.speed
    // Musical position in the picture's cut through the locked
    // alignment snapshot, not the raw source clock and never a live
    // offset-cache read: an instrumental intro must not start the
    // picture early, and a late measurement corrects exactly once.
    val audioPos = audioPositionMs(clock)
    val now = System.currentTimeMillis()
    if (!clock.isPlaying) {
        exo.playWhenReady = false
        setSpeed(exo, speed)
        if (_shownVideoId.value == loadedId &&
            abs(exo.currentPosition - audioPos) > 40L && now - lastSeekAt > 120L
        ) {
            seek(exo, audioPos)
        } else {
            correctPreShownDrift(exo, audioPos, now, leadMs = 0L)
        }
        return
    }
    if (musicalHoldMs(clock) > 0L) {
        // Target content has not begun: hold its first frame paused
        // while the Audio master clock crosses the intro/gap.
        exo.playWhenReady = false
        setSpeed(exo, speed)
        if (abs(exo.currentPosition - audioPos) > 40L && now - lastSeekAt > 120L) {
            seek(exo, audioPos)
        }
        return
    }
    exo.playWhenReady = true
    if (_shownVideoId.value != loadedId) {
        // Not shown yet is no reason to leave the picture at 0
        // while the Audio clock is far into the song.
        setSpeed(exo, speed)
        correctPreShownDrift(exo, audioPos, now, leadMs = seekLeadMs)
        return
    }
    val shownId = loadedId ?: return
    val elapsedNow = android.os.SystemClock.elapsedRealtime()
    if (exo.currentPosition != lastVideoPositionMs) {
        lastVideoPositionMs = exo.currentPosition
        lastVideoPositionAtMs = elapsedNow
    }
    val heartbeatAgeMs = if (lastTextureAttachmentId == topSurface()?.attachmentId &&
        lastTextureUpdateAtMs > 0L
    ) {
        elapsedNow - lastTextureUpdateAtMs
    } else {
        0L
    }
    val positionFrozen = elapsedNow - lastVideoPositionAtMs >= VIDEO_STALL_RECOVERY_MS
    if (shouldRecoverStalledFrame(
            shown = true,
            audioPlaying = true,
            heartbeatAgeMs = heartbeatAgeMs,
            buffering = exo.playbackState == Player.STATE_BUFFERING,
            positionFrozen = positionFrozen,
            recoveriesUsed = stallRecoveries[shownId] ?: 0,
        )
    ) {
        stallRecoveries[shownId] = (stallRecoveries[shownId] ?: 0) + 1
        diag(
            shownId, "frame-stalled",
            "no texture update for ${heartbeatAgeMs}ms; recovering",
        )
        // Keep the resolved stream and its cache: recovery reloads
        // the picture without discarding the buffer that arrived.
        load(
            shownId,
            recovery = VideoRecoveryRequest(
                cap = loadedCap.coerceAtLeast(1),
                retainVisual = true,
            ),
        )
        return
    }
    if (heartbeatAgeMs >= VIDEO_STALL_SEEK_SUPPRESS_MS) return
    if (exo.playbackState == Player.STATE_BUFFERING) return
    val settlingNow = android.os.SystemClock.elapsedRealtime()
    if (shouldSettleVideoSync(firstFrameAtMs, settlingNow, syncSettledGeneration, loadGeneration)) {
        syncSettledGeneration = loadGeneration
        recordPreparation(
            VideoReadiness.FIRST_FRAME_RENDERED,
            "sync-settled",
            "driftMs=${exo.currentPosition - audioPos}",
            officialVideoId = loadedId,
        )
    }
    val drift = exo.currentPosition - audioPos
    if (inVideoSyncSettling(firstFrameAtMs, settlingNow) && abs(drift) <= 2_500L) {
        setSpeed(exo, speed)
        return
    }
    if (abs(drift) > SEEK_DRIFT_MS) {
        // Seeking to an unbuffered target on a slow link throws
        // away the buffer that just arrived and rebuffers forever.
        if (drift < 0L && drift > -3_000L && exo.bufferedPosition < audioPos) {
            setSpeed(exo, speed * 1.1f)
            return
        }
        // Large drift seeks immediately, buffered or not: a 1.1x
        // nudge would need minutes to close a 15 second gap.
        if (now - lastSeekAt > SEEK_COOLDOWN_MS) seek(exo, audioPos + seekLeadMs)
        return
    }
    val nudge = if (abs(drift) > IGNORE_DRIFT_MS) (-drift / 1000f).coerceIn(-0.1f, 0.1f) else 0f
    setSpeed(exo, speed * (1f + nudge))
}

internal fun MusicVideoEngine.seek(exo: ExoPlayer, positionMs: Long) {
    lastSeekAt = System.currentTimeMillis()
    seekStartedAt = lastSeekAt
    // A shorter radio-edit MV ends before the audio does: hold near
    // its last frame instead of seeking past the end into ENDED,
    // which starves the first-frame gate and gives up to artwork.
    val duration = exo.duration
    val clamped = if (duration > 500L) {
        positionMs.coerceIn(0L, duration - 250L)
    } else {
        positionMs.coerceAtLeast(0L)
    }
    exo.seekTo(clamped)
}

internal fun MusicVideoEngine.setSpeed(exo: ExoPlayer, speed: Float) {
    if (abs(exo.playbackParameters.speed - speed) > 0.005f) {
        exo.playbackParameters = PlaybackParameters(speed)
    }
}
