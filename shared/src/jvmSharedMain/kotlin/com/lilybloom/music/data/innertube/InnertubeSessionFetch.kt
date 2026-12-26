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

/** The service worker bootstrap the web player loads before anything else. */
internal suspend fun Innertube.fetchVisitorData(): String? {
    val body = client.get("https://www.youtube.com/sw.js_data") {
        header("User-Agent", WEB_USER_AGENT)
    }.bodyAsText()
    val payload = Json.parseToJsonElement(body.substringAfter("\n", body.drop(5)))
    return findVisitorData(payload)
}

/** The brand channel to send, chosen one first. */
internal fun Innertube.pageIdFor(session: SessionScope?): String? =
    (channelOverride ?: return session?.pageId).pageId

/** The account to send as `onBehalfOfUser`, chosen one first. */
internal fun Innertube.dataSyncIdFor(session: SessionScope?): String? =
    (channelOverride ?: return session?.dataSyncId).dataSyncId

/** Which account in the cookie jar, chosen channel's first. */
internal fun Innertube.authUserFor(session: SessionScope?): String =
    channelOverride?.authUser ?: session?.authUser ?: "0"

/** The music.youtube.com shell, fetched with the session, for its `ytcfg`. */
internal suspend fun Innertube.fetchSessionScope(session: String): SessionScope? {
    val html = client.get("$MUSIC_ORIGIN/") {
        header("User-Agent", WEB_USER_AGENT)
        header("Accept-Language", acceptLanguageHeader)
        header("Cookie", session)
        sapisidFrom(session)?.let { header("Authorization", sapisidHash(it)) }
    }.bodyAsText()

    val signedIn = CONFIG_LOGGED_IN.find(html)?.groupValues?.get(1) == "true"
    val clientVersion = CONFIG_CLIENT_VERSION.find(html)?.groupValues?.get(1)
    if (!signedIn) {
        Log.w(TAG, "music.youtube.com served a signed-out shell; not scoping requests")
        return clientVersion?.let { SessionScope(null, null, "0", it) }
    }

    val pageId = CONFIG_PAGE_ID.find(html)?.groupValues?.get(1)?.takeIf { it.isNotBlank() }
    val dataSyncId = pageId ?: normalizeDataSyncId(
        CONFIG_DATASYNC_ID.find(html)?.groupValues?.get(1),
    )
    val authUser = CONFIG_SESSION_INDEX.find(html)?.groupValues?.get(1)?.takeIf { it.isNotBlank() }

    CONFIG_VISITOR_DATA.find(html)?.groupValues?.get(1)
        ?.takeIf { it.isNotBlank() }
        ?.let {
            visitorData = it
            visitorDataIsSessionBound = true
        }

    return SessionScope(dataSyncId, pageId, authUser ?: "0", clientVersion)
}
