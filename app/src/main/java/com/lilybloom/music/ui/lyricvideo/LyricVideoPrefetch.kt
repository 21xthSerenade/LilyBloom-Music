package com.lilybloom.music.ui.lyricvideo

import android.content.Context
import com.lilybloom.music.data.ArtworkPrefetch
import com.lilybloom.music.data.lyrics.LyricLine
import com.lilybloom.music.data.lyrics.LyricWord
import com.lilybloom.music.data.model.Song
import com.lilybloom.music.data.model.artworkAt
import com.lilybloom.music.data.model.durationMillis
import java.io.File
import java.security.MessageDigest
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Deferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.async
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject

/**
 * Fetching for the lyric video, balanced the way the player and the
 * island already pace theirs: the selected song's artwork and lyrics
 * are asked for at the same time at visible priority, neighbours are
 * warmed behind them — artwork through the shared [ArtworkPrefetch]
 * gate, which only takes slots no visible load wants, lyrics one
 * song at a time — and both halves land in a per-song cache, so
 * reopening the studio on a song paints from memory or disk instead
 * of waiting on the network again. Nothing here contacts a lyrics
 * source the listener switched off; the fetch itself is the studio's
 * own ([fetchLyricVideoLyrics]), cache and prefetch only decide
 * when it runs.
 *
 * Callers that know the queue hand [prefetchLyricVideo] the selected
 * song first and its neighbours after it; the studio route itself
 * only ever knows the one song, and loads that one in parallel.
 */

/**
 * Warms [songs] for the lyric video: the first is the selected song
 * and is fetched at visible priority, artwork and lyrics together;
 * the rest are neighbours, warmed behind it, at most [neighbours]
 * of them. Fire and forget — a failed warm is forgotten, never
 * cached as a miss, so opening the studio still gets its own ask.
 */
internal fun prefetchLyricVideo(
    context: Context,
    songs: List<Song>,
    neighbours: Int = MAX_NEIGHBOURS,
) {
    val selected = songs.firstOrNull() ?: return
    val rest = songs.drop(1)
        .filter { it.videoId != selected.videoId }
        .distinctBy { it.videoId }
        .take(neighbours.coerceAtLeast(0))
    val appContext = context.applicationContext
    // Neighbour sleeves through the shared gate, at the exact rung
    // the studio draws, behind every visible load.
    ArtworkPrefetch.enqueue(
        appContext,
        rest.map { it.thumbnailUrl?.artworkAt(COVER_PX) },
        COVER_PX,
    )
    LyricVideoLyricsCache.scope.launch {
        // A row that cannot state its artist, length or sleeve is
        // completed from the track's metadata first, so the warm
        // below fetches the same identity and sleeve the studio
        // will ask for — and the studio then finds both cached.
        val staged = lyricVideoSongWithMetadata(selected, selected.durationMillis())
        // Selected first, its two halves together, so the frame the
        // listener is about to ask for is the first thing ready.
        val artwork = async {
            staged.thumbnailUrl?.let { loadLyricVideoCover(appContext, it) }
        }
        val lyrics = async { warmLyricVideoLyrics(appContext, staged) }
        artwork.await()
        lyrics.await()
        // Neighbours one at a time: each is a race across the enabled
        // sources already, and running several races at once would
        // spend the connection the playing song is using.
        for (song in rest) {
            warmLyricVideoLyrics(appContext, song)
        }
    }
}

/** Warms one song's lyrics into the cache; local files read their own. */
private suspend fun warmLyricVideoLyrics(context: Context, song: Song) {
    if (song.localUri != null) return
    val staged = lyricVideoSongWithMetadata(song, song.durationMillis())
    val (title, artist) = lyricVideoIdentity(staged)
    if (title.isBlank()) return
    runCatching {
        fetchAndCacheLyricVideoLyrics(
            context, staged, title, artist, staged.durationMillis(),
        ) {}
    }
}

/**
 * The studio's lyrics for [song], from the per-song cache where it
 * can be: memory first, then disk, then the sources — with
 * concurrent asks for the same song sharing one fetch, so a prefetch
 * and the studio opening on top of it never ask twice. Only hits are
 * cached; a miss is left for the next ask, whose stated length or
 * source settings may differ.
 */
internal suspend fun fetchAndCacheLyricVideoLyrics(
    context: Context,
    song: Song,
    title: String,
    artist: String,
    lengthMs: Long,
    onSource: (String?) -> Unit,
): List<LyricLine>? {
    val key = LyricVideoLyricsCache.key(song, title, artist)
    return LyricVideoLyricsCache.getOrFetch(context, key) {
        fetchLyricVideoLyrics(song, title, artist, lengthMs, onSource)
    }
}

/**
 * The per-song lyrics cache: a small memory LRU in front of one JSON
 * file per song in the cache directory. The key carries the video
 * id, the name the sources search by, and the listener's source
 * settings, so changing which sources may be contacted never serves
 * words from one that was switched off.
 */
internal object LyricVideoLyricsCache {

    internal val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    private val memory = object : LinkedHashMap<String, List<LyricLine>>(
        MEMORY_SONGS, 0.75f, true,
    ) {
        override fun removeEldestEntry(
            eldest: MutableMap.MutableEntry<String, List<LyricLine>>,
        ): Boolean = size > MEMORY_SONGS
    }
    private val inFlight = HashMap<String, Deferred<List<LyricLine>?>>()

    fun key(song: Song, title: String, artist: String): String {
        val sources = com.lilybloom.music.data.settings.AppSettings
            .lyricsSources.value.map { it.name }.sorted().joinToString(",")
        val order = com.lilybloom.music.data.settings.AppSettings
            .lyricsSourceOrder.value.joinToString(",") { it.name }
        val syllable = com.lilybloom.music.data.settings.AppSettings
            .prioritizeSyllableSync.value
        val raw = listOf(
            song.videoId, title.lowercase(), artist.lowercase(),
            sources, order, syllable.toString(),
        ).joinToString("|")
        return MessageDigest.getInstance("SHA-256")
            .digest(raw.toByteArray(Charsets.UTF_8))
            .joinToString("") { "%02x".format(it) }
    }

    suspend fun getOrFetch(
        context: Context,
        key: String,
        fetch: suspend () -> List<LyricLine>?,
    ): List<LyricLine>? {
        synchronized(memory) { memory[key] }?.let { return it }
        val deferred = synchronized(inFlight) {
            inFlight[key] ?: scope.async {
                try {
                    val found = readDisk(context, key) ?: fetch()
                    if (!found.isNullOrEmpty()) {
                        synchronized(memory) { memory[key] = found }
                        writeDisk(context, key, found)
                    }
                    found
                } finally {
                    synchronized(inFlight) { inFlight.remove(key) }
                }
            }.also { inFlight[key] = it }
        }
        return deferred.await()
    }

    private fun cacheFile(context: Context, key: String): File =
        File(File(context.cacheDir, "lyric-video-lyrics"), "$key.json")

    private suspend fun readDisk(context: Context, key: String): List<LyricLine>? =
        withContext(Dispatchers.IO) {
            runCatching {
                val file = cacheFile(context, key)
                if (!file.isFile) return@runCatching null
                decodeLines(JSONObject(file.readText()))
                    .takeIf { it.isNotEmpty() }
            }.getOrNull()
        }

    private suspend fun writeDisk(
        context: Context,
        key: String,
        lines: List<LyricLine>,
    ) {
        withContext(Dispatchers.IO) {
            runCatching {
                val file = cacheFile(context, key)
                file.parentFile?.mkdirs()
                val temp = File(file.parentFile, "$key.tmp")
                temp.writeText(encodeLines(lines).toString())
                if (!temp.renameTo(file)) {
                    file.writeText(encodeLines(lines).toString())
                    temp.delete()
                }
                prune(file.parentFile)
            }
        }
    }

    /** Keeps the disk cache bounded, oldest songs first out. */
    private fun prune(dir: File?) {
        val files = dir?.listFiles { file -> file.extension == "json" }
            ?.sortedBy { it.lastModified() } ?: return
        files.dropLast(DISK_SONGS).forEach { it.delete() }
    }

    private fun encodeLines(lines: List<LyricLine>): JSONObject {
        val array = JSONArray()
        lines.forEach { line -> array.put(encodeLine(line)) }
        return JSONObject().put("v", 2).put("lines", array)
    }

    private fun encodeLine(line: LyricLine): JSONObject {
        val words = JSONArray()
        line.words.forEach { word ->
            words.put(
                JSONArray()
                    .put(word.startMs)
                    .put(word.endMs)
                    .put(word.text),
            )
        }
        val encoded = JSONObject()
            .put("t", line.timeMs)
            .put("x", line.text)
            .put("u", line.sungUntilMs ?: JSONObject.NULL)
            .put("w", words)
        // The background vocal rides along: it routinely sings past
        // the next line's stamp, and dropping it here meant a
        // reopened studio cut the song where the first visit had
        // played it whole.
        line.background?.let { encoded.put("b", encodeLine(it)) }
        return encoded
    }

    private fun decodeLines(root: JSONObject): List<LyricLine> {
        val array = root.optJSONArray("lines") ?: return emptyList()
        return List(array.length()) { index ->
            decodeLine(array.getJSONObject(index))
        }.filter { it.text.isNotBlank() }
    }

    private fun decodeLine(line: JSONObject): LyricLine {
        val wordsArray = line.optJSONArray("w") ?: JSONArray()
        val words = List(wordsArray.length()) { wordIndex ->
            val word = wordsArray.getJSONArray(wordIndex)
            LyricWord(
                startMs = word.optLong(0),
                endMs = word.optLong(1),
                text = word.optString(2),
            )
        }
        return LyricLine(
            timeMs = line.optLong("t"),
            text = line.optString("x"),
            words = words,
            sungUntilMs = if (line.isNull("u")) null else line.optLong("u"),
            background = line.optJSONObject("b")?.let { decodeLine(it) },
        )
    }

    private const val MEMORY_SONGS = 12
    private const val DISK_SONGS = 64
}

private const val MAX_NEIGHBOURS = 4
