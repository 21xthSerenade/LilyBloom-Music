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

internal fun Innertube.buildClient(dispatcher: okhttp3.Dispatcher) = HttpClient(OkHttp) {
    // Same OkHttp transport ExoPlayer streams through — see Http — but
    // a dispatcher of this client's own, so closing any other Ktor
    // client in the app cannot shut this one's executor down.
    engine {
        preconfigured = com.lilybloom.music.data.Http.client
        config { dispatcher(dispatcher) }
    }
    install(ContentNegotiation) { json(json) }
    // Without this the only bound is OkHttp's own read timeout, and the
    // failure it raises reads as "Socket timeout has expired […]
    install(HttpTimeout) {
        requestTimeoutMillis = 30_000
        connectTimeoutMillis = 15_000
        socketTimeoutMillis = 20_000
    }
    expectSuccess = true
}

/** Runs [block], giving transport failures another go before letting them reach the caller. */
internal suspend fun <T> Innertube.withRetry(attempts: Int = 3, block: suspend () -> T): T {
    var backoff = 500L
    repeat(attempts - 1) {
        try {
            return block()
        } catch (e: HttpRequestTimeoutException) {
            Log.d(TAG, "not retrying, request timed out: ${e.message}")
            throw e
        } catch (e: IOException) {
            Log.d(TAG, "retrying: ${e.message}")
        }
        delay(backoff)
        backoff *= 2
    }
    return block()
}

/** Shared shape of the s.youtube.com stats pings, including session auth. */
internal suspend fun Innertube.pingStats(
    baseUrl: String,
    cpn: String,
    extras: HttpRequestBuilder.() -> Unit,
): Int {
    if (cookie != null) ensureSessionScope()
    val session = scope
    return client.get(baseUrl) {
        parameter("ver", "2")
        parameter("c", "WEB_REMIX")
        parameter("cver", webRemixVersion)
        parameter("cpn", cpn)
        parameter("cplayer", "UNIPLAYER")
        parameter("cbr", "Chrome")
        parameter("cbrver", "141.0.0.0")
        parameter("cos", "Windows")
        parameter("cosver", "10.0")
        parameter("hl", currentLanguage.replace('-', '_'))
        parameter("cr", currentRegion)
        extras()
        statsHeaders(session)
    }.status.value
}

/** The three headers the tracking block asks for by name. */
internal fun HttpRequestBuilder.statsHeaders(session: SessionScope?) {
    header("X-Origin", MUSIC_ORIGIN)
    header("Origin", MUSIC_ORIGIN)
    header("Referer", "$MUSIC_ORIGIN/")
    header("User-Agent", WEB_USER_AGENT)
    Innertube.visitorData?.let { header("X-Goog-Visitor-Id", it) }
    Innertube.cookie?.let { c ->
        header("Cookie", c)
        header("X-Goog-AuthUser", Innertube.authUserFor(session))
        Innertube.pageIdFor(session)?.let { header("X-Goog-PageId", it) }
        sapisidFrom(c)?.let { header("Authorization", sapisidHash(it)) }
    }
}

internal fun Innertube.requireSession() {
    if (cookie == null) throw Innertube.NotSignedInException()
}

/** One or more edits to a playlist, applied together. */
internal suspend fun Innertube.editPlaylist(
    playlistId: String,
    actions: JsonArrayBuilder.() -> Unit,
): JsonObject {
    requireSession()
    val response = postMusic("browse/edit_playlist") {
        put("playlistId", playlistId.removePrefix("VL"))
        putJsonArray("actions", actions)
    }
    val status = response["status"]?.jsonPrimitive?.contentOrNull
    if (status != null && status != "STATUS_SUCCEEDED") {
        error("YouTube Music refused the edit ($status)")
    }
    return response
}

internal suspend fun Innertube.postMusic(
    endpoint: String,
    query: Map<String, String> = emptyMap(),
    /** The context's `gl`; null sends none. */
    region: String? = currentRegion,
    /** The `hl` to ask in; the app's own language when null. */
    language: String? = null,
    bodyExtras: JsonObjectBuilder.() -> Unit,
): JsonObject {
    val hl = language ?: currentLanguage
    if (cookie != null) ensureSessionScope()
    val session = scope
    val clientVersion = webRemixVersion
    val response = withRetry {
        client.post("$MUSIC_BASE/$endpoint") {
            contentType(ContentType.Application.Json)
            parameter("prettyPrint", "false")
            parameter("hl", hl)
            header("Accept-Language", language ?: acceptLanguageHeader)
            query.forEach { (key, value) -> parameter(key, value) }
            header("X-Origin", MUSIC_ORIGIN)
            header("Origin", MUSIC_ORIGIN)
            header("Referer", "$MUSIC_ORIGIN/")
            header("X-YouTube-Client-Name", WEB_REMIX_CLIENT_ID)
            header("X-YouTube-Client-Version", clientVersion)
            visitorData?.let { header("X-Goog-Visitor-Id", it) }
            cookie?.let { c ->
                header("Cookie", c)
                header("X-Goog-AuthUser", authUserFor(session))
                pageIdFor(session)?.let { header("X-Goog-PageId", it) }
                sapisidFrom(c)?.let { header("Authorization", sapisidHash(it)) }
            }
            setBody(
                buildJsonObject {
                    putJsonObject("context") {
                        putJsonObject("client") {
                            put("clientName", "WEB_REMIX")
                            put("clientVersion", clientVersion)
                            put("hl", hl)
                            region?.let { put("gl", it) }
                            visitorData?.let { put("visitorData", it) }
                        }
                        putJsonObject("user") {
                            put("lockedSafetyMode", false)
                            dataSyncIdFor(session)?.let { put("onBehalfOfUser", it) }
                        }
                        putJsonObject("request") { put("useSsl", true) }
                    }
                    bodyExtras()
                },
            )
        }.body<JsonObject>()
    }

    if (visitorData == null) {
        visitorData = response["responseContext"]?.jsonObject
            ?.get("visitorData")?.jsonPrimitive?.content
    }
    return response
}

/** Like [postMusic] but deliberately strips the session cookie so YouTube Music does not. */
internal suspend fun Innertube.postMusicAnonymous(
    endpoint: String,
    /** The context's `gl`; null sends none. */
    region: String? = currentRegion,
    /** Which client to ask as; the web one unless a caller needs another. */
    clientId: String = WEB_REMIX_CLIENT_ID,
    clientName: String = "WEB_REMIX",
    clientVersion: String = webRemixVersion,
    bodyExtras: JsonObjectBuilder.() -> Unit,
): JsonObject {
    return withRetry {
        client.post("$MUSIC_BASE/$endpoint") {
            contentType(ContentType.Application.Json)
            parameter("prettyPrint", "false")
            header("X-Origin", MUSIC_ORIGIN)
            header("Origin", MUSIC_ORIGIN)
            header("Referer", "$MUSIC_ORIGIN/")
            header("X-YouTube-Client-Name", clientId)
            header("X-YouTube-Client-Version", clientVersion)
            header("Accept-Language", acceptLanguageHeader)
            parameter("hl", currentLanguage)
            visitorData?.let { header("X-Goog-Visitor-Id", it) }
            setBody(
                buildJsonObject {
                    putJsonObject("context") {
                        putJsonObject("client") {
                            put("clientName", clientName)
                            put("clientVersion", clientVersion)
                            put("hl", currentLanguage)
                            region?.let { put("gl", it) }
                            visitorData?.let { put("visitorData", it) }
                        }
                        putJsonObject("user") {
                            put("lockedSafetyMode", false)
                        }
                        putJsonObject("request") { put("useSsl", true) }
                    }
                    bodyExtras()
                },
            )
        }.body<JsonObject>()
    }
}
