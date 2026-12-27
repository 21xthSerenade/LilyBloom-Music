@file:OptIn(androidx.media3.common.util.UnstableApi::class)
package com.lilybloom.music.ui.player

import android.graphics.SurfaceTexture
import android.view.Surface
import androidx.media3.common.C
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.exoplayer.DefaultLoadControl
import androidx.media3.exoplayer.DefaultRenderersFactory
import androidx.media3.exoplayer.ExoPlayer
import com.lilybloom.music.data.TrackLog
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.delay
import kotlinx.coroutines.withTimeoutOrNull
import kotlin.math.abs

/** One silent foreground upgrade or recovery attempt; failure keeps the shown picture. */
internal suspend fun MusicVideoEngine.silentVideoSwap(
    id: String,
    targetCap: Int,
    generation: Int,
    recovery: Boolean = false,
): Boolean {
    val context = appContext ?: return false
    val shownPlayer = player ?: return false
    if (_shownVideoId.value != id || generation != loadGeneration || loadedId != id) {
        return false
    }
    val stream = try {
        reusableCachedStream(id, targetCap) ?: resolveSingleFlight(id, targetCap).await()
    } catch (e: CancellationException) {
        throw e
    } catch (e: Exception) {
        TrackLog.d(TAG, "silent video swap resolve failed: ${e.message}", about = id)
        return false
    } ?: return false
    if (stream.height < BASE_VIDEO_HEIGHT || stream.aspect < MIN_VIDEO_ASPECT) return false
    if (!recovery && stream.height <= loadedHeight) return false
    if (generation != loadGeneration || loadedId != id || _shownVideoId.value != id) {
        return false
    }

    var firstFrame = false
    var failed = false
    val listener = object : Player.Listener {
        override fun onRenderedFirstFrame() {
            firstFrame = true
        }

        override fun onPlayerError(error: PlaybackException) {
            failed = true
        }
    }
    val candidate = ExoPlayer.Builder(
        context,
        DefaultRenderersFactory(context).setEnableDecoderFallback(true),
    ).setLoadControl(
        DefaultLoadControl.Builder()
            .setBufferDurationsMs(15_000, 50_000, 500, 1_500)
            .setPrioritizeTimeOverSizeThresholds(true)
            .build(),
    ).build().apply {
        volume = 0f
        trackSelectionParameters = trackSelectionParameters.buildUpon()
            .setTrackTypeDisabled(C.TRACK_TYPE_AUDIO, true)
            .build()
        addListener(listener)
    }
    val texture = SurfaceTexture(0)
    val surface = Surface(texture)
    var swapped = false
    try {
        candidate.setVideoSurface(surface)
        candidate.setMediaSource(
            buildVideoMediaSource(stream, targetCap, useOneTimeCache = false),
            audioPositionMs() + seekLeadMs,
        )
        candidate.playWhenReady = audioIsPlaying()
        candidate.prepare()
        val ready: Boolean = withTimeoutOrNull(25_000L) {
            while (true) {
                if (failed || generation != loadGeneration || loadedId != id ||
                    _shownVideoId.value != id || player !== shownPlayer
                ) {
                    return@withTimeoutOrNull false
                }
                if (firstFrame && candidate.playbackState == Player.STATE_READY &&
                    candidate.totalBufferedDuration >= 8_000L &&
                    candidate.videoSize.height >= BASE_VIDEO_HEIGHT
                ) {
                    return@withTimeoutOrNull true
                }
                delay(200L)
            }
            false
        } ?: false
        if (!ready) return false

        val targetPosition = audioPositionMs() + seekLeadMs
        if (abs(candidate.currentPosition - targetPosition) > 250L) {
            candidate.seekTo(targetPosition)
            val settled: Boolean = withTimeoutOrNull(5_000L) {
                while (true) {
                    if (failed || generation != loadGeneration || loadedId != id) {
                        return@withTimeoutOrNull false
                    }
                    if (candidate.playbackState == Player.STATE_READY &&
                        candidate.totalBufferedDuration >= 5_000L
                    ) {
                        return@withTimeoutOrNull true
                    }
                    delay(150L)
                }
                false
            } ?: false
            if (!settled) return false
        }
        if (generation != loadGeneration || loadedId != id ||
            _shownVideoId.value != id || player !== shownPlayer
        ) {
            return false
        }

        candidate.removeListener(listener)
        candidate.addListener(playerListener)
        candidate.addAnalyticsListener(analyticsListener)
        val view = top()
        shownPlayer.clearVideoTextureView(view)
        player = candidate
        loadGeneration++
        sourceGeneration = loadGeneration
        loadedStream = stream
        loadedCap = minOf(targetCap, stream.height)
        loadedProfile = stream.profileId
        loadedMime = stream.mimeType
        loadedHeight = stream.height
        decoderName = null
        if (stream.aspect > 0f) _aspect.value = stream.aspect
        _quality.value = _quality.value.copy(
            heights = stream.heights,
            activeHeight = stream.height,
        )
        if (view != null) candidate.setVideoTextureView(view)
        candidate.playWhenReady = audioIsPlaying()
        swapped = true
        confirmRenderedFrame(view, id, loadGeneration)
        startSync()
        shownPlayer.stop()
        shownPlayer.release()
        recordPreparation(
            VideoReadiness.FIRST_FRAME_RENDERED,
            if (recovery) "silent-video-recovery" else "silent-quality-upgrade",
            "height=${stream.height} bufferedMs=${candidate.totalBufferedDuration}",
            officialVideoId = id,
            cap = targetCap,
        )
        return true
    } catch (e: CancellationException) {
        throw e
    } catch (e: Exception) {
        TrackLog.d(TAG, "silent video swap failed: ${e.message}", about = id)
        return false
    } finally {
        if (!swapped) {
            candidate.removeListener(listener)
            candidate.stop()
            candidate.release()
        }
        surface.release()
        texture.release()
    }
}
