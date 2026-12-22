package com.lilybloom.music.playback

import androidx.media3.common.MimeTypes
import java.util.concurrent.ConcurrentHashMap
import java.util.Locale

/** Whether the URL serving a track points at audio or at an index of it. A source module's stream
 * URL is whatever its backend feels like serving, and that is not always a file. */
object StreamContainer {

    /** Gives a manifest retry a different playback URI from the progressive item it replaces. */
    fun markedForManifestReopen(uri: String, mime: String): String {
        val transport = when (mime) {
            MimeTypes.APPLICATION_MPD -> "dash"
            MimeTypes.APPLICATION_M3U8 -> "hls"
            else -> return uri
        }
        val fragmentAt = uri.indexOf('#')
        val base = if (fragmentAt >= 0) uri.substring(0, fragmentAt) else uri
        val fragment = if (fragmentAt >= 0) uri.substring(fragmentAt) else ""
        val separator = if ('?' in base) '&' else '?'
        return "$base$separator$REOPEN_PARAMETER=$transport$fragment"
    }

    /** The mime type Media3 needs to be told for [url], or null when it points at ordinary audio
     * and needs no telling. */
    fun manifestMimeOf(url: String): String? =
        declared[url]
            ?: when (url.substringBefore('?').substringAfterLast('.').lowercase(Locale.ROOT)) {
                "m3u8" -> MimeTypes.APPLICATION_M3U8
                "mpd" -> MimeTypes.APPLICATION_MPD
                else -> null
            }

    /** Records that [url] carries [transport] — `hls` or `dash` — because the source that handed it
     * over said so. */
    fun declare(url: String, transport: String) {
        val mime = when (transport.lowercase(Locale.ROOT)) {
            "hls" -> MimeTypes.APPLICATION_M3U8
            "dash" -> MimeTypes.APPLICATION_MPD
            else -> return
        }
        if (declared.size >= MAX_REMEMBERED) declared.clear()
        declared[url] = mime
    }

    /** What a source stated about a URL, where it stated anything. Separate from [serving] because
     * the two answer different questions — this one is "what is this URL", which is true wherever
     * the URL turns up. */
    private val declared = ConcurrentHashMap<String, String>()

    /** Whether [url] is an index of the audio rather than the audio. */
    fun isManifest(url: String) = manifestMimeOf(url) != null

    /** What each track was last actually served, keyed by media id. The resolving data source is
     * the only place that knows: everything above it sees `lilybloom://…` and everything below it
     * sees bytes. */
    private val serving = ConcurrentHashMap<String, String>()

    /** Records that [mediaId] is being served from [url]. */
    fun served(mediaId: String, url: String) {
        // Bounded rather than pruned: nothing here is a promise the way
        // [StreamChoice]'s entries are, so the cheap eviction is the right one.
        if (serving.size >= MAX_REMEMBERED) serving.clear()
        serving[mediaId] = url
    }

    /**
     * The mime type [mediaId]'s current stream needed and did not get, or null
     * if it is not being served a manifest.
     */
    fun manifestServing(mediaId: String): String? = serving[mediaId]?.let(::manifestMimeOf)

    private const val REOPEN_PARAMETER = "manifest_reopen"
    private const val MAX_REMEMBERED = 64
}
