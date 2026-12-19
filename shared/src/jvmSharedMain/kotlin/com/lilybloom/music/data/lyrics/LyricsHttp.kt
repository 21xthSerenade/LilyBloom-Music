package com.lilybloom.music.data.lyrics

import com.lilybloom.music.data.Http
import kotlinx.serialization.json.Json
import okhttp3.Request
import java.util.concurrent.TimeUnit

/**
 * Shared plumbing for the lyric providers.
 *
 * They are all raced against each other by [LyricsRepository], so a provider
 * that hangs holds up the whole lookup. [LYRICS_TIMEOUT_SECONDS] is deliberately
 * far shorter than [Http]'s stream-oriented timeouts: a lyric that arrives
 * after the second chorus is of no use to anyone, and the fallbacks behind it
 * are the better answer.
 */
private const val LYRICS_TIMEOUT_SECONDS = 6L

internal const val LYRICS_AGENT = "LilyBloom Music (https://github.com/lilybloom)"

val lyricsJson = Json { ignoreUnknownKeys = true; isLenient = true }

private val client by lazy {
    // Derived from the shared client, so the connection pool and DNS stay
    // common — only the deadline differs.
    Http.client.newBuilder()
        .callTimeout(LYRICS_TIMEOUT_SECONDS, TimeUnit.SECONDS)
        .connectTimeout(3, TimeUnit.SECONDS)
        .build()
}

/** Body of a successful GET, or null for any failure at all. */
internal fun lyricsGet(url: String): String? = lyricsGet(url, emptyMap())

/**
 * The same, with extra headers for a host that wants them. [NetEase]'s web
 * endpoints answer a bare request today, but they are a web player's calls
 * and have historically wanted the player's own referer; sending it costs
 * nothing and keeps the source alive if that tightens again.
 */
internal fun netEaseGet(url: String): String? =
    lyricsGet(url, mapOf("Referer" to "https://music.163.com"))

private fun lyricsGet(url: String, headers: Map<String, String>): String? = runCatching {
    val request = Request.Builder().url(url)
        .header("User-Agent", LYRICS_AGENT)
        .header("Accept", "application/json")
        .apply { headers.forEach { (name, value) -> header(name, value) } }
        .build()
    client.newCall(request).execute().use { response ->
        if (response.isSuccessful) response.body?.string() else null
    }
}.getOrNull()
