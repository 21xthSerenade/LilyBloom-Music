package com.lilybloom.music.data.innertube

import com.lilybloom.music.auth.normalizeDataSyncId
import com.lilybloom.music.data.DebugLog as Log
import io.ktor.client.HttpClient
import io.ktor.client.call.body
import io.ktor.client.engine.okhttp.OkHttp
import io.ktor.client.plugins.HttpRequestTimeoutException
import io.ktor.client.plugins.HttpTimeout
import io.ktor.client.plugins.timeout
import io.ktor.client.plugins.contentnegotiation.ContentNegotiation
import io.ktor.client.request.HttpRequestBuilder
import io.ktor.client.request.get
import io.ktor.client.request.header
import io.ktor.client.request.parameter
import io.ktor.client.request.post
import io.ktor.client.request.setBody
import io.ktor.client.statement.bodyAsText
import io.ktor.http.ContentType
import io.ktor.http.contentType
import io.ktor.serialization.kotlinx.json.json
import com.lilybloom.music.data.model.LikeStatus
import com.lilybloom.music.data.model.PlaylistMove
import com.lilybloom.music.data.model.PlaylistPrivacy
import kotlinx.coroutines.delay
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonArrayBuilder
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.add
import kotlinx.serialization.json.addJsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonObjectBuilder
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.put
import kotlinx.serialization.json.putJsonArray
import kotlinx.serialization.json.putJsonObject
import java.io.IOException
import java.util.Base64
import java.util.Locale

/** The same list from youtube.com's own switcher, as a second route. */
internal suspend fun Innertube.accountSwitcherImpl(): JsonObject {
    requireSession()
    ensureSessionScope()
    val session = scope
    val text = withRetry {
        client.get("$YOUTUBE_ORIGIN/getAccountSwitcherEndpoint") {
            header("User-Agent", WEB_USER_AGENT)
            header("Accept-Language", acceptLanguageHeader)
            header("X-Origin", YOUTUBE_ORIGIN)
            header("Referer", "$YOUTUBE_ORIGIN/")
            cookie?.let { c ->
                header("Cookie", c)
                header("X-Goog-AuthUser", authUserFor(session))
                sapisidFrom(c)?.let {
                    header("Authorization", sapisidHash(it, YOUTUBE_ORIGIN))
                }
            }
        }.bodyAsText()
    }
    val body = text.substringAfter(")]}'", text).trim()
    return json.parseToJsonElement(body).jsonObject
}

/** youtube.com's own `next` answer for [videoId]. */
internal suspend fun Innertube.webNextImpl(videoId: String): JsonObject = withRetry(attempts = 2) {
    client.post("$YOUTUBE_ORIGIN/youtubei/v1/next") {
        contentType(ContentType.Application.Json)
        parameter("prettyPrint", "false")
        header("User-Agent", WEB_USER_AGENT)
        header("Origin", YOUTUBE_ORIGIN)
        header("Referer", "$YOUTUBE_ORIGIN/")
        header("X-YouTube-Client-Name", WEB_CLIENT_ID)
        header("X-YouTube-Client-Version", WEB_CLIENT_VERSION)
        header("Accept-Language", acceptLanguageHeader)
        setBody(
            buildJsonObject {
                putJsonObject("context") {
                    putJsonObject("client") {
                        put("clientName", "WEB")
                        put("clientVersion", WEB_CLIENT_VERSION)
                        put("hl", currentLanguage)
                        put("gl", currentRegion)
                    }
                }
                put("videoId", videoId)
            },
        )
    }.body<JsonObject>()
}

/** Player response fetched *with* the session cookie. */
internal suspend fun Innertube.playbackTrackingImpl(videoId: String, signatureTimestamp: Int?): Innertube.PlaybackTracking? {
    if (cookie == null) return null
    ensureSessionScope()
    val response = postMusic("player") {
        put("videoId", videoId)
        put("contentCheckOk", true)
        put("racyCheckOk", true)
        putJsonObject("playbackContext") {
            putJsonObject("contentPlaybackContext") {
                put("html5Preference", "HTML5_PREF_WANTS")
                put("referer", "$MUSIC_ORIGIN/watch?v=$videoId")
                signatureTimestamp?.let { put("signatureTimestamp", it) }
            }
        }
    }
    val tracking = response["playbackTracking"]?.jsonObject
    if (tracking == null) {
        val playability = response["playabilityStatus"]?.jsonObject
        Log.w(
            TAG,
            "player response has no playbackTracking for $videoId " +
                "(status=${playability?.get("status")?.jsonPrimitive?.content}, " +
                "reason=${playability?.get("reason")?.jsonPrimitive?.content}, " +
                "sts=${signatureTimestamp ?: "none"})",
        )
        return null
    }
    val playbackUrl = tracking.trackingUrl("videostatsPlaybackUrl") ?: return null
    return Innertube.PlaybackTracking(
        playbackUrl = playbackUrl,
        watchtimeUrl = tracking.trackingUrl("videostatsWatchtimeUrl"),
        atrUrl = tracking.trackingUrl("atrUrl"),
        atrAfterSeconds = tracking["atrUrl"]?.jsonObject
            ?.get("elapsedMediaTimeSeconds")?.jsonPrimitive?.contentOrNull
            ?.toLongOrNull() ?: DEFAULT_ATR_SECONDS,
    )
}
