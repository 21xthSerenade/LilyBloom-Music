package com.lilybloom.music.data

import com.lilybloom.music.data.model.Song
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.asContextElement
import kotlinx.coroutines.withContext
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.concurrent.ConcurrentHashMap
import kotlin.coroutines.CoroutineContext

/** The app's own record of how each track came to be playing, as text you can paste somewhere. */
/**
 * Copy Log is shared, pasted into issue reports and sent to maintainers.
 * Signed media URLs and auth headers must not travel with it.
 */
internal fun redactSensitive(message: String): String {
    var out = message
    for (pattern in REDACTIONS) out = pattern.replace(out, "$1<redacted>")
    return out
}

/**
 * Compiled once: every TrackLog line runs through these, playback included.
 * `lsig` is googlevideo's second signature; header values run to end of line.
 */
private val REDACTIONS = listOf(
    Regex(
        """(?i)([?&](?:access_token|token|sig|lsig|signature|api_?key|key|auth|proof|cookie|pot|session|secret|code|password)=)[^&\s]+""",
    ),
    Regex("""(?i)(authorization:\s*(?:bearer|token|basic)\s+)[^\s,]+"""),
    Regex("""(?i)(x-lilybloom-(?:token|proof):\s*)[^\s,]+"""),
    Regex("""(?i)((?:set-)?cookie:\s*)[^\r\n]+"""),
    Regex("""(?i)((?:botguardResponse|integrityToken|poToken|playerRequestToken|streamingDataToken)\s*[:=]\s*)[^\s,\]]+"""),
)

object TrackLog {
    /**
     * Where each line is echoed as it is logged — logcat on the phone's debug
     * builds, the desktop's own log. The held lines are recorded regardless.
     */
    @Volatile
    var echo: ((level: Char, tag: String, message: String, error: Throwable?) -> Unit)? = null

    /** The exported header's line on which sources may stand in for YouTube, where there is one. */
    @Volatile
    var sourcesLine: () -> String? = { null }

    /** The platform's own closing lines for an exported log's header — the build, the device. */
    @Volatile
    var headerLines: () -> List<String> = { emptyList() }


    // ── Writing ─────────────────────────────────────────────────────────────

    // logcat is only worth writing to in a debug build — nothing in prod ever
    // reads it (see the class doc), so a release build skips straight to
    // record(), which is what Copy Log actually depends on.

    fun d(tag: String, message: String, about: String? = working.get()) {
        val safe = redactSensitive(message)
        echo?.invoke('D', tag, safe, null)
        record('D', safe, about)
    }

    fun i(tag: String, message: String, about: String? = working.get()) {
        val safe = redactSensitive(message)
        echo?.invoke('I', tag, safe, null)
        record('I', safe, about)
    }

    fun w(tag: String, message: String, about: String? = working.get()) {
        val safe = redactSensitive(message)
        echo?.invoke('W', tag, safe, null)
        record('W', safe, about)
    }

    fun w(tag: String, message: String, error: Throwable, about: String? = working.get()) {
        val safe = redactSensitive(message)
        echo?.invoke('W', tag, safe, error)
        record('W', withTrace(message, error), about)
    }

    fun e(tag: String, message: String, about: String? = working.get()) {
        val safe = redactSensitive(message)
        echo?.invoke('E', tag, safe, null)
        record('E', safe, about)
    }

    fun e(tag: String, message: String, error: Throwable, about: String? = working.get()) {
        val safe = redactSensitive(message)
        echo?.invoke('E', tag, safe, error)
        record('E', withTrace(message, error), about)
    }

    /** The line recorded for a message with an error: redacted as a whole, trace included —
     * exception messages are where full signed URLs land (a data source's HTTP error carries the
     * request URL). */
    internal fun withTrace(message: String, error: Throwable): String =
        redactSensitive("$message\n${error.stackTraceToString()}")

    // ── Whose line is it ────────────────────────────────────────────────────

    /** The track whose work this thread is doing, if it is doing any. */
    private val working = ThreadLocal<String?>()

    /** A coroutine context that files everything logged inside it against [id].
     * scope.async(Dispatchers.IO + TrackLog.about(videoId)) { … } */
    fun about(id: String?): CoroutineContext = working.asContextElement(id)

    private class Line(val at: Long, val level: Char, val text: String, val track: String?)

    private val lines = ArrayDeque<Line>()

    /** Total characters held, so the buffer is bounded by size rather than by count. */
    private var held = 0

    /** Bounded by bytes rather than by line count: one `callExport result` line carrying a search
     * response is worth several hundred ordinary lines, and a limit that counts them the same
     * either wastes memory or throws away the history that matters. */
    private fun record(level: Char, message: String, about: String?) {
        val text = if (message.length > MAX_LINE_CHARS) {
            message.take(MAX_LINE_CHARS) + "…(${message.length - MAX_LINE_CHARS} more)"
        } else {
            message
        }
        synchronized(lines) {
            lines.addLast(Line(System.currentTimeMillis(), level, text, about))
            held += text.length
            while (held > MAX_HELD_CHARS && lines.isNotEmpty()) {
                held -= lines.removeFirst().text.length
            }
        }
    }

    // ── Reading ─────────────────────────────────────────────────────────────

    /** Wall-clock times at which each track became the current one. */
    private val startedAt = ConcurrentHashMap<String, Long>()

    fun onTrackStarted(videoId: String) {
        if (startedAt.size >= MAX_REMEMBERED) startedAt.clear()
        startedAt[videoId] = System.currentTimeMillis()
    }

    /** The log for [song]: the lines about that track, plus the ones about nothing in particular,
     * from where its own story starts. */
    suspend fun forTrack(song: Song, stats: NerdStats.Snapshot?): String = withContext(Dispatchers.Default) {
        val held = synchronized(lines) { lines.toList() }
        val from = listOfNotNull(
            held.firstOrNull { it.track == song.videoId }?.at,
            startedAt[song.videoId]?.minus(LEAD_IN_MS),
        ).minOrNull()
        val since = held.filter { from == null || it.at >= from }
        val window = since.filter { it.track == null || it.track == song.videoId }
        header(song, stats, from, window.size, since.size - window.size) + "\n" +
            window.joinToString("\n") { "${CLOCK.format(Date(it.at))} ${it.level} ${it.text}" } +
            "\n"
    }

    // ── The part that isn't the log ─────────────────────────────────────────

    /** What the lines alone can't say: which build produced them, on what, and what the player
     * believed it was playing when the log was taken. */
    private fun header(
        song: Song,
        stats: NerdStats.Snapshot?,
        from: Long?,
        count: Int,
        elsewhere: Int,
    ) = buildString {
        appendLine("LilyBloom Music log — ${song.title} — ${song.artist}")
        appendLine("id=${song.videoId} duration=${song.durationText ?: "?"} album=${song.albumName ?: "?"}")
        appendLine("playing: ${stats.describe()}")
        sourcesLine()?.let(::appendLine)
        appendLine(
            "window: ${from?.let { CLOCK.format(Date(it)) } ?: "everything held"} → " +
                "${CLOCK.format(Date())} ($count lines" +
                (if (elsewhere > 0) ", $elsewhere for other tracks left out)" else ")"),
        )
        headerLines().forEach(::appendLine)
    }

    private fun NerdStats.Snapshot?.describe(): String {
        if (this == null) return "nothing reported"
        val measured = listOfNotNull(
            mimeType,
            bitDepth?.let { "$it-bit" },
            bitrateKbps?.let { "$it kbps" },
            sampleRateHz?.let { "$it Hz" },
            channels?.let { "${it}ch" },
        ).joinToString(" · ").ifEmpty { "nothing reported" }
        val promised = claimed?.summary?.let { " (source said: $it)" }.orEmpty()
        val tier = when {
            isHiRes -> " [Hi-Res Lossless]"
            isLossless -> " [Lossless]"
            isHiQuality -> " [Hi-Quality]"
            else -> ""
        }
        return measured + promised + tier
    }

    private val CLOCK = SimpleDateFormat("HH:mm:ss.SSS", Locale.US)

    /** How far back of a track's selection to reach when nothing was ever filed against it — see
     * [startedAt]. */
    private const val LEAD_IN_MS = 20_000L

    /** Roughly the last few tracks' worth, and small enough to hold without thinking about it. */
    private const val MAX_HELD_CHARS = 512_000

    /** Enough for a stack trace or a search response's opening; not a whole catalogue page. */
    private const val MAX_LINE_CHARS = 2_000

    private const val MAX_REMEMBERED = 32
}
