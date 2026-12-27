package com.lilybloom.music.ui.player

import android.graphics.Bitmap
import androidx.media3.common.PlaybackException

/** How long a recovery re-resolve may hold the retained visual. */
internal const val VIDEO_RECOVERY_RESOLVE_TIMEOUT_MS = 30_000L

/** Why the picture failed, split by what recovery may honestly try. */
internal enum class VideoErrorClass {
    /** googlevideo refused this client's URL; another client may mint one. */
    REFUSAL,

    /** Network or HTTP failure; a fresh stream at the same cap may work. */
    NETWORK,

    /** Expired or unreadable source; a fresh stream may work. */
    SOURCE,

    /** Decoder failure; a lower rendition may decode. */
    DECODER,

    /** Rendition exceeds decoder capability; only step-down helps. */
    DECODER_CAPABILITY,

    /** Unsupported or malformed picture; retrying cannot help. */
    TERMINAL,
}

internal fun classifyVideoError(errorCode: Int, refusal: Boolean): VideoErrorClass = when {
    refusal -> VideoErrorClass.REFUSAL
    errorCode == PlaybackException.ERROR_CODE_IO_NETWORK_CONNECTION_FAILED ||
        errorCode == PlaybackException.ERROR_CODE_IO_NETWORK_CONNECTION_TIMEOUT ||
        errorCode == PlaybackException.ERROR_CODE_IO_BAD_HTTP_STATUS ||
        errorCode == PlaybackException.ERROR_CODE_IO_UNSPECIFIED ||
        errorCode == PlaybackException.ERROR_CODE_TIMEOUT ->
        VideoErrorClass.NETWORK
    errorCode == PlaybackException.ERROR_CODE_IO_FILE_NOT_FOUND ||
        errorCode == PlaybackException.ERROR_CODE_IO_READ_POSITION_OUT_OF_RANGE ||
        errorCode == PlaybackException.ERROR_CODE_BEHIND_LIVE_WINDOW ||
        errorCode == PlaybackException.ERROR_CODE_REMOTE_ERROR ->
        VideoErrorClass.SOURCE
    errorCode == PlaybackException.ERROR_CODE_DECODING_FORMAT_EXCEEDS_CAPABILITIES ->
        VideoErrorClass.DECODER_CAPABILITY
    errorCode == PlaybackException.ERROR_CODE_DECODER_INIT_FAILED ||
        errorCode == PlaybackException.ERROR_CODE_DECODER_QUERY_FAILED ||
        errorCode == PlaybackException.ERROR_CODE_DECODING_FAILED ||
        errorCode == PlaybackException.ERROR_CODE_VIDEO_FRAME_PROCESSOR_INIT_FAILED ||
        errorCode == PlaybackException.ERROR_CODE_VIDEO_FRAME_PROCESSING_FAILED ->
        VideoErrorClass.DECODER
    errorCode == PlaybackException.ERROR_CODE_PARSING_CONTAINER_MALFORMED ||
        errorCode == PlaybackException.ERROR_CODE_PARSING_MANIFEST_MALFORMED ||
        errorCode == PlaybackException.ERROR_CODE_PARSING_CONTAINER_UNSUPPORTED ||
        errorCode == PlaybackException.ERROR_CODE_PARSING_MANIFEST_UNSUPPORTED ||
        errorCode == PlaybackException.ERROR_CODE_DECODING_FORMAT_UNSUPPORTED ||
        errorCode == PlaybackException.ERROR_CODE_IO_NO_PERMISSION ||
        errorCode == PlaybackException.ERROR_CODE_IO_CLEARTEXT_NOT_PERMITTED ||
        errorCode == PlaybackException.ERROR_CODE_IO_INVALID_HTTP_CONTENT_TYPE ||
        errorCode == PlaybackException.ERROR_CODE_AUDIO_TRACK_INIT_FAILED ||
        errorCode == PlaybackException.ERROR_CODE_AUDIO_TRACK_WRITE_FAILED ||
        errorCode == PlaybackException.ERROR_CODE_FAILED_RUNTIME_CHECK ->
        VideoErrorClass.TERMINAL
    // Unspecified failures get the same bounded chance as network
    // failures: one same-cap retry, then step-down, then artwork.
    else -> VideoErrorClass.NETWORK
}

internal enum class VideoRecoveryAction {
    RETRY_SAME_CAP,
    STEP_DOWN,
    GIVE_UP,
}

/**
 * One bounded recovery step. [cap] never exceeds the cap that failed:
 * recovery is the same fixed/manual resolution or a controlled
 * step-down, never an automatic upgrade. [retainVisual] keeps the
 * last rendered frame (or artwork, when capture is unavailable) on
 * screen until the replacement's first frame or a terminal verdict.
 */
internal data class VideoRecoveryPlan(
    val action: VideoRecoveryAction,
    val cap: Int,
    val errorClass: VideoErrorClass,
    val retainVisual: Boolean,
)

/** A recovery load: exact cap, retained visual, bounded resolve. */
internal data class VideoRecoveryRequest(
    val cap: Int,
    val retainVisual: Boolean,
)

internal fun videoRecoveryPlan(
    errorClass: VideoErrorClass,
    loadedCap: Int,
    ladder: List<Int>,
    recoveryAttempts: Int,
    hadRenderedFrame: Boolean,
    refusalProfilesRemaining: Boolean = false,
): VideoRecoveryPlan {
    val cap = loadedCap.coerceAtLeast(1)
    val nextCap = ladder.firstOrNull { it < cap }
    val action = when (errorClass) {
        VideoErrorClass.REFUSAL -> when {
            refusalProfilesRemaining -> VideoRecoveryAction.RETRY_SAME_CAP
            nextCap != null -> VideoRecoveryAction.STEP_DOWN
            else -> VideoRecoveryAction.GIVE_UP
        }
        VideoErrorClass.TERMINAL -> VideoRecoveryAction.GIVE_UP
        VideoErrorClass.DECODER_CAPABILITY ->
            if (nextCap != null) VideoRecoveryAction.STEP_DOWN
            else VideoRecoveryAction.GIVE_UP
        VideoErrorClass.DECODER -> when {
            nextCap != null -> VideoRecoveryAction.STEP_DOWN
            recoveryAttempts == 0 -> VideoRecoveryAction.RETRY_SAME_CAP
            else -> VideoRecoveryAction.GIVE_UP
        }
        VideoErrorClass.NETWORK,
        VideoErrorClass.SOURCE,
        -> when {
            recoveryAttempts == 0 -> VideoRecoveryAction.RETRY_SAME_CAP
            nextCap != null -> VideoRecoveryAction.STEP_DOWN
            else -> VideoRecoveryAction.GIVE_UP
        }
    }
    return VideoRecoveryPlan(
        action = action,
        cap = if (action == VideoRecoveryAction.STEP_DOWN) nextCap ?: cap else cap,
        errorClass = errorClass,
        retainVisual = hadRenderedFrame && action != VideoRecoveryAction.GIVE_UP,
    )
}

/** What the viewer sees while recovery runs and after it settles. */
internal enum class VideoRecoveryVisual {
    LIVE_FRAME,
    RETAINED_FRAME,
    ARTWORK,
    ARTWORK_ERROR,
}

internal fun videoRecoveryVisual(
    hadRenderedFrame: Boolean,
    action: VideoRecoveryAction,
    replacementFrameReady: Boolean,
    recoveryFailed: Boolean,
): VideoRecoveryVisual = when {
    replacementFrameReady -> VideoRecoveryVisual.LIVE_FRAME
    recoveryFailed || action == VideoRecoveryAction.GIVE_UP ->
        VideoRecoveryVisual.ARTWORK_ERROR
    hadRenderedFrame -> VideoRecoveryVisual.RETAINED_FRAME
    else -> VideoRecoveryVisual.ARTWORK
}

/**
 * Spinner only while artwork waits for a first frame that may still
 * come. A retained frame needs no spinner, and a failed recovery
 * settles on stable artwork/error instead of spinning forever.
 */
internal fun videoRecoveryShowsSpinner(visual: VideoRecoveryVisual): Boolean =
    visual == VideoRecoveryVisual.ARTWORK

/**
 * The visual held during recovery: the last rendered frame as a
 * bitmap over the surface, or artwork when [bitmap] is null. Cleared
 * only by the replacement's first frame, a terminal verdict, or an
 * unload that is not the recovery load itself.
 */
internal data class RetainedVideoVisual(
    val videoId: String,
    val bitmap: Bitmap?,
    val aspect: Float,
    val cap: Int,
)
