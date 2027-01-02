package com.lilybloom.music.ui.poster

import android.media.MediaCodec
import android.media.MediaExtractor
import android.media.MediaFormat
import android.media.MediaMuxer
import java.io.File
import java.nio.ByteBuffer

/** Pulls encoded samples out of [codec] into [muxer] as they arrive. */
internal class EncoderDrain(
    private val codec: MediaCodec,
    private val muxer: MediaMuxer,
) {
    private val info = MediaCodec.BufferInfo()
    private var trackIndex = -1
    var muxerStarted = false
        private set
    var samplesWritten = 0L
        private set

    fun drain(endOfStream: Boolean) {
        while (true) {
            val index = codec.dequeueOutputBuffer(info, if (endOfStream) 10_000L else 0L)
            when {
                index == MediaCodec.INFO_TRY_AGAIN_LATER -> {
                    if (!endOfStream) return
                    if (samplesWritten > 0L && muxerStarted) return
                    throw PosterEncoderConfigException("encoder stalled at end of stream")
                }
                index == MediaCodec.INFO_OUTPUT_FORMAT_CHANGED -> {
                    check(!muxerStarted) { "encoder format changed twice" }
                    trackIndex = muxer.addTrack(codec.outputFormat)
                    muxer.start()
                    muxerStarted = true
                }
                index >= 0 -> {
                    val buffer = codec.getOutputBuffer(index)
                    if (buffer != null && info.size > 0 &&
                        info.flags and MediaCodec.BUFFER_FLAG_CODEC_CONFIG == 0
                    ) {
                        check(muxerStarted) { "sample before encoder format" }
                        buffer.position(info.offset)
                        buffer.limit(info.offset + info.size)
                        muxer.writeSampleData(trackIndex, buffer, info)
                        samplesWritten++
                    }
                    codec.releaseOutputBuffer(index, false)
                    if (info.flags and MediaCodec.BUFFER_FLAG_END_OF_STREAM != 0) return
                }
                else -> Unit
            }
        }
    }
}

/** Copies the video track of [videoFile] and the audio of [audioFile] into [out]. */
internal fun remuxVideoAndAudio(videoFile: File, audioFile: File, out: File) {
    val videoExtractor = MediaExtractor()
    val audioExtractor = MediaExtractor()
    var muxer: MediaMuxer? = null
    try {
        videoExtractor.setDataSource(videoFile.path)
        audioExtractor.setDataSource(audioFile.path)
        val videoTrack = selectTrack(videoExtractor, "video/")
            ?: throw PosterEncodeException("encoded video has no video track")
        val audioTrack = selectTrack(audioExtractor, "audio/")
            ?: throw PosterEncodeException("cut audio has no audio track")
        if (out.exists()) out.delete()
        muxer = MediaMuxer(out.path, MediaMuxer.OutputFormat.MUXER_OUTPUT_MPEG_4)
        val videoOut = muxer.addTrack(videoExtractor.getTrackFormat(videoTrack))
        val audioOut = muxer.addTrack(audioExtractor.getTrackFormat(audioTrack))
        muxer.start()
        copyInterleaved(videoExtractor, videoOut, audioExtractor, audioOut, muxer)
    } finally {
        runCatching { muxer?.stop() }
        runCatching { muxer?.release() }
        videoExtractor.release()
        audioExtractor.release()
    }
}

private fun selectTrack(extractor: MediaExtractor, prefix: String): Int? {
    for (index in 0 until extractor.trackCount) {
        val mime = extractor.getTrackFormat(index).getString(MediaFormat.KEY_MIME) ?: continue
        if (mime.startsWith(prefix)) {
            extractor.selectTrack(index)
            return index
        }
    }
    return null
}

private fun copyInterleaved(
    first: MediaExtractor,
    firstOut: Int,
    second: MediaExtractor,
    secondOut: Int,
    muxer: MediaMuxer,
) {
    val buffer = ByteBuffer.allocate(4 * 1024 * 1024)
    val info = MediaCodec.BufferInfo()
    var firstDone = false
    var secondDone = false
    while (!firstDone || !secondDone) {
        val takeFirst = when {
            firstDone -> false
            secondDone -> true
            else -> first.sampleTime <= second.sampleTime
        }
        val extractor = if (takeFirst) first else second
        buffer.clear()
        val size = extractor.readSampleData(buffer, 0)
        if (size < 0) {
            if (takeFirst) firstDone = true else secondDone = true
            continue
        }
        info.offset = 0
        info.size = size
        info.presentationTimeUs = extractor.sampleTime.coerceAtLeast(0L)
        info.flags = if (extractor.sampleFlags and MediaExtractor.SAMPLE_FLAG_SYNC != 0) {
            MediaCodec.BUFFER_FLAG_KEY_FRAME
        } else {
            0
        }
        muxer.writeSampleData(if (takeFirst) firstOut else secondOut, buffer, info)
        extractor.advance()
    }
}
