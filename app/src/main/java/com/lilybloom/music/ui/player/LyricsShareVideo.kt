package com.lilybloom.music.ui.player

import android.content.ContentValues
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.os.Handler
import android.os.Looper
import android.provider.MediaStore
import androidx.core.content.FileProvider
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.audio.AudioProcessor
import androidx.media3.common.audio.BaseAudioProcessor
import androidx.media3.common.MimeTypes
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.common.util.Clock
import androidx.media3.common.util.UnstableApi
import androidx.media3.datasource.DataSource
import androidx.media3.datasource.DataSourceBitmapLoader
import androidx.media3.exoplayer.drm.DrmSessionManagerProvider
import androidx.media3.exoplayer.source.DefaultMediaSourceFactory
import androidx.media3.exoplayer.source.MediaSource
import androidx.media3.exoplayer.upstream.LoadErrorHandlingPolicy
import androidx.media3.transformer.DefaultAssetLoaderFactory
import androidx.media3.transformer.DefaultDecoderFactory
import com.lilybloom.music.playback.AudioCache
import com.lilybloom.music.data.YtMusicRepository
import com.lilybloom.music.data.model.SearchFilter
import com.lilybloom.music.data.model.SearchResult
import com.lilybloom.music.data.model.Song
import com.lilybloom.music.data.sources.SourceRegistry
import com.lilybloom.music.data.sources.TrackMatcher
import java.util.concurrent.ConcurrentHashMap
import com.lilybloom.music.data.DebugLog as Log
import androidx.media3.effect.BitmapOverlay
import androidx.media3.effect.GaussianBlur
import androidx.media3.effect.OverlayEffect
import androidx.media3.effect.Presentation
import androidx.media3.effect.RgbAdjustment
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.transformer.Composition
import androidx.media3.transformer.DefaultEncoderFactory
import androidx.media3.transformer.EditedMediaItem
import androidx.media3.transformer.EditedMediaItemSequence
import androidx.media3.transformer.Effects
import androidx.media3.transformer.ExportException
import androidx.media3.transformer.ExportResult
import androidx.media3.transformer.ProgressHolder
import androidx.media3.transformer.Transformer
import androidx.media3.transformer.VideoEncoderSettings
import com.lilybloom.music.data.canvas.CanvasArtwork
import java.io.File
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.util.Locale
import kotlin.coroutines.resume
import kotlin.math.ceil
import kotlin.math.roundToLong
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull

/**
 * The picked lines on the share video's clock: which stretches of the track
 * play, back to back, and when each line is lit in the result.
 */
internal class ShareTimeline(
    /** Start and end of each stretch of the track, in track milliseconds. */
    val segments: List<Pair<Long, Long>>,
    /** Each sung line — its index in the request — and when it is lit, in output μs. */
    val windows: List<LineWindow>,
    val durationMs: Long,
) {
    /** Where in the track the video is at [outputUs]: the stretches laid end to end. */
    fun trackMsAt(outputUs: Long): Long = trackMsAtFloat(outputUs).roundToLong()

    /**
     * The same, keeping the sub-millisecond part of [outputUs]. Frame
     * timestamps rarely land on whole milliseconds — at 60 fps they
     * step 16.667 ms — so truncating to whole milliseconds made the
     * karaoke sweep advance in alternating 16 and 17 ms steps, a
     * pacing jitter baked into every exported frame.
     */
    fun trackMsAtFloat(outputUs: Long): Float {
        var leftUs = outputUs.coerceAtLeast(0L)
        for ((start, end) in segments) {
            val lengthUs = (end - start) * 1000L
            if (leftUs < lengthUs) return start + leftUs / 1000f
            leftUs -= lengthUs
        }
        return (segments.lastOrNull()?.second ?: 0L).toFloat()
    }
}

internal class LineWindow(val line: Int, val fromUs: Long, val toUs: Long)

/**
 * The timeline for [lines], or null when they carry no timing (unsynced
 * lyrics). Lines that run on from each other share one stretch, so a verse
 * plays as one take; a skip ("(...)" on the card) cuts straight to the next.
 */
internal fun shareTimeline(
    lines: List<LyricsShareLine>,
    /** The safety stop; the lyric video studio lifts it, its length is chosen. */
    maxMs: Long = MAX_SHARE_MS,
): ShareTimeline? {
    val segments = mutableListOf<Pair<Long, Long>>()
    val windows = mutableListOf<LineWindow>()
    var cursor = 0L
    lines.forEachIndexed { index, line ->
        val start: Long = line.startMs
            ?: (if (line.isGap) lines.take(index).lastOrNull { !it.isGap && (it.endMs != null || it.startMs != null) }?.let { it.endMs ?: it.startMs } else null)
            ?: return@forEachIndexed

        val rawEnd: Long = line.endMs
            ?: (if (line.isGap) lines.drop(index + 1).firstOrNull { !it.isGap && it.startMs != null }?.startMs else null)
            ?: return@forEachIndexed

        // A safety stop, not a story length: every line a listener realistically
        // picks plays in full (lines past a minute were once left out of the
        // video while still on the card). The card's character budget bounds
        // the words, not the time, and picks spread across a song each bring
        // up to 20s of break, so without one a 60 fps export could run on.
        val room = maxMs - cursor
        if (room <= 0L) return@forEachIndexed
        var end = minOf(rawEnd, start + room)
        // A very short stamp is still a sung line ("yeah!", a backing
        // shout): give it the minimum span instead of dropping the line
        // and its audio from the video altogether, which is how a pick
        // could lose a word entirely. The overlap merge below absorbs
        // the extension when the next line starts inside it.
        if (end - start < MIN_LINE_MS) {
            end = maxOf(end, minOf(start + MIN_LINE_MS, start + room))
        }
        if (end <= start) return@forEachIndexed
        val last = segments.lastOrNull()
        if (last != null && start <= last.second) {
            // The line starts inside the stretch already playing: a
            // background vocal running past the next stamp, a held note
            // the next line enters over, or the minimum span above.
            // One continuous stretch, the line lit at its own start
            // inside it — never two clips replaying the overlap, which
            // repeated a slice of the song and pushed every later word
            // off the audio.
            val mergedEnd = maxOf(last.second, end)
            val windowFrom = cursor - (last.second - start)
            windows += LineWindow(
                index,
                windowFrom * 1000,
                (windowFrom + (end - start)) * 1000,
            )
            cursor += mergedEnd - last.second
            segments[segments.lastIndex] = last.first to mergedEnd
        } else {
            segments += start to end
            windows += LineWindow(index, cursor * 1000, (cursor + end - start) * 1000)
            cursor += end - start
        }
    }
    if (windows.isEmpty()) return null
    return paddedTimeline(segments, windows, cursor, maxMs)
}

/**
 * Air around every stretch the timeline cuts, so the song is never
 * clipped flush against a lyric stamp: a stamp lands on or just after
 * the vocal's onset, and a line's stated end is where the next line
 * starts or the word stops, not where its reverb dies — cutting
 * exactly there is the "suara lagu kadang kepotong" the studio kept
 * producing, worst at a skip, where every re-entry lost its first
 * consonant and every exit its tail.
 *
 * Each stretch gains up to [HEAD_PAD_MS] before it and [TAIL_PAD_MS]
 * after it, taken from the gap the pick skipped (never overlapping
 * the neighbouring stretch, never before the track's start; the last
 * tail may run past a known track end, where the source itself simply
 * ends). Stretches separated by no more than the two pads together
 * merge into one continuous take instead of two clips with a hole
 * between them. The pads live in the timeline itself — segments,
 * windows and duration together — so the preview's clips, the
 * painter's clock and the exporter's clips all read the same bounds
 * and cannot disagree about where the audio starts or stops. The
 * safety cap still binds: pads are only spent from the room under
 * [maxMs], the final tail first, then the opening head, then the
 * joins between stretches.
 */
private fun paddedTimeline(
    segmentsIn: List<Pair<Long, Long>>,
    windowsIn: List<LineWindow>,
    durationMs: Long,
    maxMs: Long,
): ShareTimeline {
    val count = segmentsIn.size
    val headPad = LongArray(count)
    val tailPad = LongArray(count)
    val mergeGap = LongArray(count)
    var budget = (maxMs - durationMs).coerceAtLeast(0L)
    fun take(want: Long): Long {
        val got = minOf(want, budget).coerceAtLeast(0L)
        budget -= got
        return got
    }
    tailPad[count - 1] = take(TAIL_PAD_MS)
    headPad[0] = take(minOf(HEAD_PAD_MS, segmentsIn[0].first.coerceAtLeast(0L)))
    for (i in 0 until count - 1) {
        // Positive by construction: overlapping stretches merged above.
        val gap = segmentsIn[i + 1].first - segmentsIn[i].second
        if (gap <= HEAD_PAD_MS + TAIL_PAD_MS && gap <= budget) {
            mergeGap[i] = gap
            budget -= gap
        } else {
            // The tail first — the dying word matters more than the
            // next onset — then the next head from what gap is left.
            tailPad[i] = take(minOf(TAIL_PAD_MS, gap))
            headPad[i + 1] = take(minOf(HEAD_PAD_MS, gap - tailPad[i]))
        }
    }

    // Where each stretch sits in output time before padding, and how
    // much inserted time precedes it, so every window shifts with the
    // stretch it belongs to.
    val segmentOutStart = LongArray(count)
    val shiftBefore = LongArray(count)
    var outCursor = 0L
    var inserted = 0L
    for (i in 0 until count) {
        segmentOutStart[i] = outCursor
        shiftBefore[i] = inserted
        outCursor += (segmentsIn[i].second - segmentsIn[i].first).coerceAtLeast(0L)
        inserted += headPad[i] + tailPad[i] + mergeGap[i]
    }
    val windows = windowsIn.map { window ->
        var segment = 0
        for (i in 0 until count) {
            if (segmentOutStart[i] * 1000 <= window.fromUs) segment = i
        }
        val shiftUs = (shiftBefore[segment] + headPad[segment]) * 1000
        val segmentOutEndUs = segmentOutStart[segment] * 1000 +
            (segmentsIn[segment].second - segmentsIn[segment].first)
                .coerceAtLeast(0L) * 1000
        // The line that ends a stretch stays lit through its tail
        // (and through a merged gap), rather than going dark while
        // its last word is still ringing.
        val heldUs = if (window.toUs >= segmentOutEndUs) {
            (tailPad[segment] + mergeGap[segment]) * 1000
        } else {
            0L
        }
        LineWindow(window.line, window.fromUs + shiftUs, window.toUs + shiftUs + heldUs)
    }

    val segments = mutableListOf<Pair<Long, Long>>()
    var openStart: Long? = null
    for (i in 0 until count) {
        if (openStart == null) openStart = segmentsIn[i].first - headPad[i]
        if (mergeGap[i] == 0L || i == count - 1) {
            segments += openStart to (segmentsIn[i].second + tailPad[i])
            openStart = null
        }
    }
    return ShareTimeline(segments, windows, durationMs + inserted)
}

/** A frame that can be drawn at any moment of the song, for the exporter. */
internal interface ShareFramePainter {
    val width: Int
    val height: Int

    /** The frame at [positionMs] (track time; null for the still frame). */
    fun render(positionMs: Long?, into: Bitmap? = null): Bitmap

    /**
     * The frame at [positionMs] with its sub-millisecond part kept, for
     * painters whose karaoke timing can use it. The default rounds to
     * the nearest millisecond — never truncates, which biased every
     * frame early by up to a millisecond.
     */
    fun renderPrecise(positionMs: Float?, into: Bitmap? = null): Bitmap =
        render(positionMs?.roundToLong(), into)
}

/**
 * The lyrics card as an MP4, ready for a story.
 *
 * Under the card: the song's animated cover when [clip] is given — Spotify's
 * Canvas or Apple's motion artwork, cropped to the frame, blurred and dimmed a
 * little so white type stays legible — or else the player's backdrop, still.
 *
 * When the lines are synced the video is the song itself: the stretch of the
 * track the lines are sung over is cut from the song's YouTube Opus — see
 * [shareOpusFor] — and [painter] is asked for the card with each line lit as
 * the vocal reaches it; the cover loops underneath for as long as that takes.
 * If no Opus can be had the same video is made silent, and unsynced lyrics
 * get the card as it is, held for [MIN_LENGTH_MS].
 *
 * Returns the file in the share folder, or null when nothing could be exported.
 */
@androidx.annotation.OptIn(UnstableApi::class)
internal suspend fun exportLyricsVideo(
    context: Context,
    request: LyricsShareRequest,
    clip: CanvasArtwork?,
    /** The card without its backdrop, drawn at any moment of the song. */
    painter: ShareFramePainter,
    /** A story: Apple's 3:4 rendition crops to 9:16 with less lost than its square one. */
    portrait: Boolean,
    onProgress: ((Int) -> Unit)? = null,
    /** Encoder bitrate; the lyric video studio asks by its quality choice. */
    bitrate: Int = VIDEO_BITRATE,
    /**
     * A ready-made still for under the painter, when the painter draws its
     * own opaque background (the lyric video does) and the card backdrop
     * would only be painted over.
     */
    backdropBitmap: Bitmap? = null,
    fileName: String = VIDEO_FILE_NAME,
    /** Told whether the song itself made it in, so silence is never a surprise. */
    onAudioUsed: ((Boolean) -> Unit)? = null,
    /** Frames per second; the lyric video studio offers 24 to 120, ungated. */
    frameRate: Int = FRAME_RATE,
    /**
     * The stretches that play, when the caller has already settled them (the
     * lyric video studio trims or holds its passage to a chosen length).
     * Null builds the timeline from the request's lines as before.
     */
    timelineOverride: ShareTimeline? = null,
    /** How long an unsynced still is held, when the caller chose a length. */
    lengthOverrideMs: Long? = null,
): File? {
    val folder = File(context.cacheDir, SHARE_FOLDER).apply { mkdirs() }
    val out = File(folder, fileName)
    val timeline = timelineOverride ?: shareTimeline(request.lines)
    // H.264 wants even sides; the card's height is whatever its lines came to.
    val width = painter.width and 1.inv()
    val height = painter.height and 1.inv()
    val overlay = SyncedOverlay(painter, timeline, width, height)
    val lengthMs = timeline?.durationMs ?: lengthOverrideMs ?: MIN_LENGTH_MS

    // The still backdrop, as an image the export can hold for the video's length.
    val backdrop = if (clip == null) {
        withContext(Dispatchers.IO) {
            runCatching {
                val file = File(folder, BACKDROP_FILE_NAME)
                val picture = backdropBitmap ?: renderLyricsShareBackdrop(request, height)
                file.outputStream().use { picture.compress(Bitmap.CompressFormat.PNG, 100, it) }
                file
            }.getOrNull()
        } ?: return null
    } else {
        null
    }
    val urls = clip?.let {
        listOfNotNull(it.portraitUrl.takeIf { portrait }, it.url, it.fallbackUrl).distinct()
    }

    // Looked up once: for an addon or JioSaavn row it is a YouTube search.
    val opus = timeline?.let { lyricSongAudioFor(request.song) }?.let { (factory, uri) ->
        ShareAudio(factory, uri, timeline)
    }

    suspend fun attempt(withAudio: Boolean): Boolean {
        val audio = if (withAudio) opus ?: return false else null
        if (backdrop != null) {
            val still = EditedMediaItem.Builder(
                MediaItem.Builder()
                    .setUri(Uri.fromFile(backdrop))
                    .setMimeType(MimeTypes.IMAGE_PNG)
                    .setImageDurationMs(lengthMs)
                    .build(),
            )
                .setFrameRate(frameRate)
                .setEffects(Effects(emptyList(), listOf(fit(width, height))))
                .build()
            return transform(context, EditedMediaItemSequence.Builder(still).build(), audio, overlay, out, width, height, onProgress, bitrate)
        }
        for (url in urls.orEmpty()) {
            val item = EditedMediaItem.Builder(MediaItem.fromUri(url))
                .setFrameRate(frameRate)
                .setRemoveAudio(true)
                .setEffects(clipEffects(width, height))
                .build()
            val video = if (audio != null) {
                // The song sets the length; the cover loops under it.
                EditedMediaItemSequence.Builder(item).setIsLooping(true).build()
            } else {
                val length = probeLengthMs(context, url) ?: continue
                val repeats = ceil(lengthMs / length.toDouble()).toInt().coerceAtLeast(1)
                EditedMediaItemSequence.Builder(List(repeats) { item }).build()
            }
            if (transform(context, video, audio, overlay, out, width, height, onProgress, bitrate)) return true
        }
        return false
    }

    if (opus != null && attempt(withAudio = true)) {
        onAudioUsed?.invoke(true)
        return out
    }
    val silent = attempt(withAudio = false)
    if (silent) onAudioUsed?.invoke(false)
    return if (silent) out else null
}

/** Scaled and cropped to fill the card's frame. */
@androidx.annotation.OptIn(UnstableApi::class)
private fun fit(width: Int, height: Int) =
    Presentation.createForWidthAndHeight(width, height, Presentation.LAYOUT_SCALE_TO_FIT_WITH_CROP)

/**
 * Blurred at a quarter of the size and scaled back up: the same picture as
 * blurring the full frame with four times the radius, for a sixteenth of the
 * pixels. Then dimmed, under white type.
 */
@androidx.annotation.OptIn(UnstableApi::class)
private fun clipEffects(width: Int, height: Int) = Effects(
    emptyList(),
    listOf(
        fit((width / 4) and 1.inv(), (height / 4) and 1.inv()),
        GaussianBlur(BLUR_SIGMA),
        fit(width, height),
        RgbAdjustment.Builder().setRedScale(DIM).setGreenScale(DIM).setBlueScale(DIM).build(),
    ),
)

/**
 * The card over every frame, drawn at the moment of the song that frame plays —
 * the sweep, the lifts and the held words moving exactly as they do in the
 * player. One bitmap, redrawn in place on the export's GL thread; the redraw
 * changes its generation id, which is what tells the overlay to upload it.
 * Without a timeline (unsynced lyrics) the still card, drawn once.
 */
@androidx.annotation.OptIn(UnstableApi::class)
private class SyncedOverlay(
    private val painter: ShareFramePainter,
    private val timeline: ShareTimeline?,
    width: Int,
    height: Int,
) : BitmapOverlay() {
    private val bitmap = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
    private var drawnAtUs: Long? = Long.MIN_VALUE

    override fun getBitmap(presentationTimeUs: Long): Bitmap {
        // Redrawn for every distinct frame timestamp, at that
        // timestamp's exact track moment: the encoded frame's karaoke
        // state is the state at its own PTS, on the chosen frame
        // rate's grid, never a whole-millisecond neighbour of it. A
        // repeated call at the same PTS reuses the drawing.
        val key = if (timeline == null) null else presentationTimeUs
        if (key != drawnAtUs) {
            painter.renderPrecise(timeline?.trackMsAtFloat(presentationTimeUs), bitmap)
            drawnAtUs = key
        }
        return bitmap
    }
}

/**
 * Which items are the song: those go through the player's chain, everything
 * else — the cover clip, Apple's HLS — through a plain one, so the clip never
 * lands in the audio cache or in front of the stream resolver.
 */
@androidx.annotation.OptIn(UnstableApi::class)
private class RoutingSourceFactory(
    private val plain: MediaSource.Factory,
    private val song: MediaSource.Factory,
) : MediaSource.Factory {
    override fun setDrmSessionManagerProvider(provider: DrmSessionManagerProvider): MediaSource.Factory = apply {
        plain.setDrmSessionManagerProvider(provider)
        song.setDrmSessionManagerProvider(provider)
    }

    override fun setLoadErrorHandlingPolicy(policy: LoadErrorHandlingPolicy): MediaSource.Factory = apply {
        plain.setLoadErrorHandlingPolicy(policy)
        song.setLoadErrorHandlingPolicy(policy)
    }

    override fun getSupportedTypes(): IntArray = plain.supportedTypes

    override fun createMediaSource(mediaItem: MediaItem): MediaSource =
        if (mediaItem.localConfiguration?.tag === SongAudio) song.createMediaSource(mediaItem)
        else plain.createMediaSource(mediaItem)
}

/** Marks the song's own items for [RoutingSourceFactory]. */
private object SongAudio

/** Where the share video's audio is read from, and which stretches of it. */
private class ShareAudio(
    /** Null for a device file, read through the plain chain. */
    val factory: DataSource.Factory?,
    val uri: Uri,
    val timeline: ShareTimeline,
)

/**
 * Where a song's audio is read from, for the lyric video preview and
 * the export alike, so the segment heard while editing is the segment
 * the file carries: a device file directly — the very recording the
 * lyrics were timed against — and anything else from the YouTube Opus
 * the player fetches first. An addon or JioSaavn row is matched to its
 * YouTube recording first, the way Automix's analysis is, and has no
 * audio when nothing matches. See [AudioCache.opusShareSource]. The
 * factory is null for a device file, which reads through the plain
 * chain.
 */
internal suspend fun lyricSongAudioFor(song: Song): Pair<DataSource.Factory?, Uri>? {
    song.localUri?.takeIf { it.isNotBlank() }?.let { return null to Uri.parse(it) }
    val id = youTubeIdOf(song) ?: return null
    return AudioCache.opusShareSource(id)
}

private suspend fun youTubeIdOf(song: Song): String? {
    val key = song.videoId
    if (key.isBlank()) return null
    val local = key.startsWith("content://") || key.startsWith("file://")
    if (!local && SourceRegistry.parseTrackKey(key) == null) return key
    youTubeMatches[key]?.let { return it }
    val target = TrackMatcher.targetOf(song).copy(isVideo = false)
    if (target.title.isBlank()) return null
    return withContext(Dispatchers.IO) {
        for (query in TrackMatcher.queries(target)) {
            val candidates = runCatching { YtMusicRepository.search(query, SearchFilter.SONGS).getOrNull() }
                .getOrNull()
                ?.filterIsInstance<SearchResult.Track>()
                ?.map { it.song }
                .orEmpty()
            val match = TrackMatcher.best(candidates, target) ?: continue
            youTubeMatches[key] = match.videoId
            return@withContext match.videoId
        }
        null
    }
}

/** Addon and JioSaavn rows already matched to YouTube, so a second export doesn't search again. */
private val youTubeMatches = ConcurrentHashMap<String, String>()

/** The clip's length, read off a muted player that is released straight after. */
@androidx.annotation.OptIn(UnstableApi::class)
private suspend fun probeLengthMs(context: Context, url: String): Long? = withContext(Dispatchers.Main) {
    val player = ExoPlayer.Builder(context).build()
    try {
        withTimeoutOrNull(PROBE_TIMEOUT_MS) {
            suspendCancellableCoroutine { cont ->
                player.addListener(object : Player.Listener {
                    override fun onPlaybackStateChanged(state: Int) {
                        if (state == Player.STATE_READY && cont.isActive) {
                            cont.resume(player.duration.takeIf { it != C.TIME_UNSET && it > 0 })
                        }
                    }

                    override fun onPlayerError(error: PlaybackException) {
                        if (cont.isActive) cont.resume(null)
                    }
                })
                player.volume = 0f
                player.setMediaItem(MediaItem.fromUri(url))
                player.prepare()
            }
        }
    } finally {
        player.release()
    }
}

@androidx.annotation.OptIn(UnstableApi::class)
private suspend fun transform(
    context: Context,
    video: EditedMediaItemSequence,
    /** The Opus and the stretches to cut from it; null for a silent video. */
    audio: ShareAudio?,
    overlay: BitmapOverlay,
    out: File,
    width: Int,
    height: Int,
    onProgress: ((Int) -> Unit)? = null,
    bitrate: Int = VIDEO_BITRATE,
): Boolean {
    val sequences = mutableListOf(video)
    var songFactory: MediaSource.Factory = DefaultMediaSourceFactory(context)
    if (audio != null) {
        val pieces = audio.timeline.segments.map { (start, end) ->
            EditedMediaItem.Builder(
                MediaItem.Builder()
                    .setUri(audio.uri)
                    .setTag(SongAudio)
                    .setClippingConfiguration(
                        MediaItem.ClippingConfiguration.Builder()
                            .setStartPositionMs(start.coerceAtLeast(0L))
                            .setEndPositionMs(end.coerceAtLeast(start + 1L))
                            .build(),
                    )
                    .build(),
            )
                .setRemoveVideo(true)
                .build()
        }
        sequences += EditedMediaItemSequence.Builder(pieces).build()
        songFactory = audio.factory?.let { DefaultMediaSourceFactory(it) }
            ?: DefaultMediaSourceFactory(context)
    }
    // The card goes on over the whole composition, so its clock is the
    // video's own — the same however many times the cover has looped.
    // The card over the whole frame, then a final presentation at exactly
    // the picked ratio, so the encoded frame is the preview's shape.
    val composition = Composition.Builder(sequences)
        .setEffects(
            Effects(
                // The cut's edges faded, over the whole composition so
                // the joins between stretches keep their level and
                // only the video's very start and end ramp. The
                // timeline's head and tail pads are what the fades
                // spend themselves on, not the vocal.
                if (audio != null) {
                    listOf(EdgeFadeAudioProcessor(audio.timeline.durationMs))
                } else {
                    emptyList()
                },
                listOf(
                    OverlayEffect(listOf(overlay)),
                    Presentation.createForWidthAndHeight(
                        width, height, Presentation.LAYOUT_SCALE_TO_FIT_WITH_CROP,
                    ),
                ),
            ),
        )
        .build()

    // Portrait frames encoded as portrait, upright in the file itself;
    // Media3's default stores them landscape with a rotation flag that some
    // players ignore, showing the video sideways. An encoder that refuses
    // true portrait falls back to that default instead of failing.
    if (runTransform(context, composition, songFactory, out, true, onProgress, bitrate)) {
        return true
    }
    return height > width &&
        runTransform(context, composition, songFactory, out, false, onProgress, bitrate)
}

@androidx.annotation.OptIn(UnstableApi::class)
private suspend fun runTransform(
    context: Context,
    composition: Composition,
    songFactory: MediaSource.Factory,
    out: File,
    portraitEncoding: Boolean,
    onProgress: ((Int) -> Unit)?,
    bitrate: Int,
): Boolean {
    return withContext(Dispatchers.Main) {
        suspendCancellableCoroutine { cont ->
            val progressHolder = ProgressHolder()
            val handler = Handler(Looper.getMainLooper())
            var lastProgress = -1
            var transformerRef: Transformer? = null
            val progressRunnable = object : Runnable {
                override fun run() {
                    if (!cont.isActive) return
                    val tf = transformerRef
                    if (tf != null) {
                        val state = tf.getProgress(progressHolder)
                        if (state == Transformer.PROGRESS_STATE_AVAILABLE) {
                            val p = progressHolder.progress
                            if (p != lastProgress) {
                                lastProgress = p
                                onProgress?.invoke(p)
                            }
                        }
                    }
                    handler.postDelayed(this, 100)
                }
            }

            val transformer = Transformer.Builder(context)
                .setPortraitEncodingEnabled(portraitEncoding)
                .setVideoMimeType(MimeTypes.VIDEO_H264)
                .setAudioMimeType(MimeTypes.AUDIO_AAC)
                .setAssetLoaderFactory(
                    DefaultAssetLoaderFactory(
                        context,
                        DefaultDecoderFactory.Builder(context).build(),
                        Clock.DEFAULT,
                        RoutingSourceFactory(DefaultMediaSourceFactory(context), songFactory),
                        DataSourceBitmapLoader(context),
                    ),
                )
                .setEncoderFactory(
                    DefaultEncoderFactory.Builder(context)
                        .setRequestedVideoEncoderSettings(
                            VideoEncoderSettings.Builder().setBitrate(bitrate).build(),
                        )
                        .build(),
                )
                .addListener(object : Transformer.Listener {
                    override fun onCompleted(composition: Composition, exportResult: ExportResult) {
                        handler.removeCallbacks(progressRunnable)
                        onProgress?.invoke(100)
                        if (cont.isActive) cont.resume(true)
                    }

                    override fun onError(
                        composition: Composition,
                        exportResult: ExportResult,
                        exportException: ExportException,
                    ) {
                        handler.removeCallbacks(progressRunnable)
                        Log.w(TAG, "lyrics video export failed", exportException)
                        if (cont.isActive) cont.resume(false)
                    }
                })
                .build()
            transformerRef = transformer
            out.delete()
            transformer.start(composition, out.path)
            handler.post(progressRunnable)

            // The sheet closed mid-export: stop encoding, on the thread it runs on.
            cont.invokeOnCancellation {
                handler.removeCallbacks(progressRunnable)
                Handler(Looper.getMainLooper()).post { transformer.cancel() }
            }
        }
    }
}

/**
 * Fades the exported song in over its first [EDGE_FADE_IN_MS] and out
 * over its last [EDGE_FADE_OUT_MS], counted in sample frames from the
 * start of the composition, whose length the timeline already states.
 * A cut taken mid-waveform clicks at both ends without this; the
 * timeline's pads give the ramps air to spend themselves on. Any
 * format it does not know is left exactly as it arrived — a missing
 * fade is a click, a broken processor is a silent video.
 */
@androidx.annotation.OptIn(UnstableApi::class)
private class EdgeFadeAudioProcessor(private val durationMs: Long) : BaseAudioProcessor() {

    private var channelCount = 0
    private var encoding = C.ENCODING_INVALID
    private var fadeInFrames = 0L
    private var fadeOutStartFrame = Long.MAX_VALUE
    private var fadeOutFrames = 1L
    private var frame = 0L

    override fun onConfigure(
        inputAudioFormat: AudioProcessor.AudioFormat,
    ): AudioProcessor.AudioFormat {
        if (inputAudioFormat.channelCount < 1 || inputAudioFormat.sampleRate <= 0 ||
            (inputAudioFormat.encoding != C.ENCODING_PCM_16BIT &&
                inputAudioFormat.encoding != C.ENCODING_PCM_FLOAT)
        ) {
            return AudioProcessor.AudioFormat.NOT_SET
        }
        channelCount = inputAudioFormat.channelCount
        encoding = inputAudioFormat.encoding
        val rate = inputAudioFormat.sampleRate.toLong()
        // A very short clip fades over a share of itself rather than
        // never reaching full level.
        fadeInFrames = (minOf(EDGE_FADE_IN_MS, durationMs / 4) * rate / 1000).coerceAtLeast(1L)
        fadeOutFrames = (minOf(EDGE_FADE_OUT_MS, durationMs / 2) * rate / 1000).coerceAtLeast(1L)
        fadeOutStartFrame = (durationMs * rate / 1000 - fadeOutFrames).coerceAtLeast(0L)
        frame = 0L
        return inputAudioFormat
    }

    private fun gainAt(frameIndex: Long): Float {
        var gain = 1f
        if (frameIndex < fadeInFrames) {
            gain = minOf(gain, frameIndex.toFloat() / fadeInFrames)
        }
        if (frameIndex >= fadeOutStartFrame) {
            gain = minOf(
                gain,
                1f - (frameIndex - fadeOutStartFrame).toFloat() / fadeOutFrames,
            )
        }
        return gain.coerceIn(0f, 1f)
    }

    override fun queueInput(inputBuffer: ByteBuffer) {
        val bytesPerSample = if (encoding == C.ENCODING_PCM_FLOAT) 4 else 2
        val bytesPerFrame = bytesPerSample * channelCount
        if (bytesPerFrame == 0) return
        val frameCount = inputBuffer.remaining() / bytesPerFrame
        if (frameCount == 0) return
        // Outside both ramps the audio passes through untouched.
        if (frame >= fadeInFrames && frame + frameCount <= fadeOutStartFrame) {
            val output = replaceOutputBuffer(frameCount * bytesPerFrame)
            val limit = inputBuffer.limit()
            inputBuffer.limit(inputBuffer.position() + frameCount * bytesPerFrame)
            output.put(inputBuffer)
            inputBuffer.limit(limit)
            output.flip()
            frame += frameCount
            return
        }
        inputBuffer.order(ByteOrder.nativeOrder())
        val output = replaceOutputBuffer(frameCount * bytesPerFrame)
        output.order(ByteOrder.nativeOrder())
        repeat(frameCount) {
            val gain = gainAt(frame)
            repeat(channelCount) {
                if (encoding == C.ENCODING_PCM_FLOAT) {
                    output.putFloat(inputBuffer.float * gain)
                } else {
                    val sample = (inputBuffer.short * gain).toInt()
                        .coerceIn(Short.MIN_VALUE.toInt(), Short.MAX_VALUE.toInt())
                    output.putShort(sample.toShort())
                }
            }
            frame++
        }
        output.flip()
    }

    override fun onFlush() {
        // A second attempt (the portrait fallback) replays the whole
        // composition through this same processor.
        frame = 0L
    }

    override fun onReset() {
        frame = 0L
        channelCount = 0
        encoding = C.ENCODING_INVALID
    }
}

/** [video] handed to another app, through the same FileProvider folder the card goes through. */
internal fun shareVideoIntent(context: Context, video: File): Intent? = runCatching {
    val uri = FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", video)
    Intent(Intent.ACTION_SEND)
        .setType(VIDEO_MIME)
        .putExtra(Intent.EXTRA_STREAM, uri)
        .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
}.getOrNull()


/**
 * The exported MP4 with its movie, track and media header creation
 * and modification times restamped to [nowMs]. The muxer stamps the
 * file with a fixed old date, and the gallery believes the file over
 * the MediaStore row, filing a fresh export under that old month no
 * matter what DATE_TAKEN says. Patching the boxes is what actually
 * moves it to today. Times are seconds since 1904 in the file.
 */
internal fun mp4Restamped(bytes: ByteArray, nowMs: Long): ByteArray {
    val out = bytes.copyOf()
    val macSeconds = nowMs / 1000 + 2_082_844_800L
    fun put32(at: Int, value: Long) {
        for (i in 0..3) out[at + i] = (value shr (24 - 8 * i)).toByte()
    }
    fun put64(at: Int, value: Long) {
        for (i in 0..7) out[at + i] = (value shr (56 - 8 * i)).toByte()
    }
    var i = 0
    while (i + 8 < out.size) {
        val type = String(out, i, 4, Charsets.US_ASCII)
        if (type == "mvhd" || type == "tkhd" || type == "mdhd") {
            when (out[i + 4].toInt()) {
                0 -> { put32(i + 8, macSeconds); put32(i + 12, macSeconds) }
                1 -> { put64(i + 8, macSeconds); put64(i + 16, macSeconds) }
            }
            i += 8
        } else {
            i++
        }
    }
    return out
}

/** Copies [video] into the device's Movies/LilyBloom Music, where a gallery will find it. */
internal suspend fun saveVideoToGallery(context: Context, video: File, label: String): Boolean =
    withContext(Dispatchers.IO) {
        val stampMs = System.currentTimeMillis()
        val name = "lilybloom-lyrics-${label.replace(' ', '-').lowercase(Locale.ROOT)}-$stampMs.mp4"
        runCatching {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                val resolver = context.contentResolver
                // Pending while it is written: the gallery doesn't list a row
                // until it is cleared, so "Saved" never names a half-copied file.
                // Stamped now, explicitly: left to itself the gallery
                // dated the export from the MP4's own metadata and
                // filed a fresh clip under an old month.
                val nowMs = stampMs
                val values = ContentValues().apply {
                    put(MediaStore.Video.Media.DISPLAY_NAME, name)
                    put(MediaStore.Video.Media.MIME_TYPE, VIDEO_MIME)
                    put(MediaStore.Video.Media.RELATIVE_PATH, "${Environment.DIRECTORY_MOVIES}/LilyBloom Music")
                    put(MediaStore.Video.Media.DATE_TAKEN, nowMs)
                    put(MediaStore.Video.Media.DATE_ADDED, nowMs / 1000)
                    put(MediaStore.Video.Media.DATE_MODIFIED, nowMs / 1000)
                    put(MediaStore.Video.Media.IS_PENDING, 1)
                }
                val uri: Uri = resolver.insert(MediaStore.Video.Media.EXTERNAL_CONTENT_URI, values)
                    ?: error("no row")
                try {
                    val written = resolver.openOutputStream(uri)?.use { sink ->
                        sink.write(mp4Restamped(video.readBytes(), nowMs))
                        video.length()
                    } ?: error("no stream")
                    check(written == video.length()) { "short write" }
                    val published = resolver.update(
                        uri,
                        ContentValues().apply {
                            put(MediaStore.Video.Media.IS_PENDING, 0)
                            // Restated at publish: the copy above can
                            // restamp the row from the file it read.
                            put(MediaStore.Video.Media.DATE_TAKEN, nowMs)
                            put(MediaStore.Video.Media.DATE_ADDED, nowMs / 1000)
                            put(MediaStore.Video.Media.DATE_MODIFIED, nowMs / 1000)
                        },
                        null,
                        null,
                    )
                    check(published == 1) { "not published" }
                } catch (e: Throwable) {
                    runCatching { resolver.delete(uri, null, null) }
                    throw e
                }
            } else {
                @Suppress("DEPRECATION")
                val dir = File(Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_MOVIES), "LilyBloom Music")
                dir.mkdirs()
                File(dir, name).apply {
                    writeBytes(mp4Restamped(video.readBytes(), stampMs))
                    setLastModified(stampMs)
                }
            }
            true
        }.getOrDefault(false)
    }

private const val SHARE_FOLDER = "shared"
private const val VIDEO_FILE_NAME = "lyrics.mp4"
private const val VIDEO_MIME = "video/mp4"

/** Long enough to read five lines in a story before it loops. */
private const val MIN_LENGTH_MS = 10_000L

/** The longest a share clip runs, as a guard against a runaway export. */
private const val MAX_SHARE_MS = 180_000L

/** Shorter than this and a "line" is a stamp glitch, not something sung. */
private const val MIN_LINE_MS = 300L

/** Air before a cut stretch, so the first consonant is never clipped. */
internal const val HEAD_PAD_MS = 150L

/** Air after a cut stretch, for the last word's tail and reverb. */
internal const val TAIL_PAD_MS = 300L

/**
 * The export's edge fades, matched by the preview player's volume
 * ramp: long enough to swallow the click a mid-waveform cut makes,
 * short enough to leave the padded head and tail audible.
 */
internal const val EDGE_FADE_IN_MS = 80L
internal const val EDGE_FADE_OUT_MS = 200L

private const val FRAME_RATE = 60
private const val BACKDROP_FILE_NAME = "lyrics-backdrop.png"
private const val TAG = "LyricsShareVideo"
private const val PROBE_TIMEOUT_MS = 10_000L

/** At quarter size: about the blur the preview draws at full size. */
private const val BLUR_SIGMA = 12f

/**
 * The clip at 60%: about as dark as the player's own backdrop, so a bright
 * Canvas sits under the words the way the gradient does.
 */
private const val DIM = 0.6f

/** Comfortably past what Instagram re-encodes a 1080p story to. */
private const val VIDEO_BITRATE = 10_000_000
