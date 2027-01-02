package com.lilybloom.music.data.songguess

import android.content.Context
import android.content.Intent
import com.lilybloom.music.BuildConfig
import com.lilybloom.music.data.Http
import com.lilybloom.music.data.model.Song
import com.lilybloom.music.data.model.durationMillis
import io.ktor.client.HttpClient
import io.ktor.client.call.body
import io.ktor.client.engine.okhttp.OkHttp
import io.ktor.client.plugins.HttpTimeout
import io.ktor.client.plugins.contentnegotiation.ContentNegotiation
import io.ktor.client.plugins.websocket.WebSockets
import io.ktor.client.plugins.websocket.webSocket
import io.ktor.client.request.get
import io.ktor.client.request.header
import io.ktor.client.request.post
import io.ktor.client.statement.bodyAsBytes
import io.ktor.client.request.setBody
import io.ktor.client.statement.HttpResponse
import io.ktor.http.ContentType
import io.ktor.http.HttpHeaders
import io.ktor.http.contentType
import io.ktor.serialization.kotlinx.json.json
import io.ktor.websocket.Frame
import io.ktor.websocket.readText
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import java.net.URI
import java.net.URLDecoder
import java.net.URLEncoder
import java.util.concurrent.TimeUnit

@Serializable
data class GuessSong(
    val videoId: String,
    val title: String,
    val artist: String,
    val thumbnailUrl: String? = null,
    val durationMs: Long = 0L,
    val albumId: String? = null,
    val albumName: String? = null,
    val contributorIds: List<String> = emptyList(),
) {
    fun toSong(): Song = Song(
        videoId = videoId,
        title = title,
        artist = artist,
        thumbnailUrl = thumbnailUrl,
        durationText = durationMs.takeIf { it > 0 }?.let {
            val seconds = it / 1000
            "%d:%02d".format(seconds / 60, seconds % 60)
        },
        albumId = albumId,
        albumName = albumName,
    )
}

fun Song.toGuessSong(): GuessSong = GuessSong(
    videoId = videoId,
    title = title,
    artist = artist,
    thumbnailUrl = thumbnailUrl,
    durationMs = durationMillis(),
    albumId = albumId,
    albumName = albumName,
)

@Serializable
data class GuessPlayer(
    val id: String,
    val nickname: String,
    val avatarUrl: String? = null,
    val isHost: Boolean = false,
    val ready: Boolean = false,
    val contributionCount: Int = 0,
    val score: Int = 0,
    val correct: Int = 0,
    val answered: Int = 0,
    val finished: Boolean = false,
    val connected: Boolean = false,
    val left: Boolean = false,
)

@Serializable
data class GuessRoomState(
    val code: String,
    val phase: String,
    val hostId: String,
    val questionCount: Int,
    val effectiveQuestionCount: Int = questionCount,
    val maxPlayers: Int = 30,
    val maxContributions: Int = 5,
    val poolSize: Int = 0,
    val uniquePoolSize: Int = 0,
    val players: List<GuessPlayer> = emptyList(),
    val finishedAtMs: Long = 0L,
    val serverMs: Long = 0L,
)

@Serializable
data class GuessSession(
    val code: String,
    val playerId: String,
    val token: String,
    val state: GuessRoomState,
)

@Serializable
data class GuessQuestion(
    val index: Int,
    val total: Int,
    val type: String,
    val song: GuessSong,
    val choices: List<GuessSong>,
    val hintLevel: Int = 0,
    val hintsLeft: Int = 5,
    val startedAtMs: Long = 0L,
    val serverMs: Long = 0L,
)

@Serializable
data class GuessStateResponse(
    val state: GuessRoomState,
    val question: GuessQuestion? = null,
)

@Serializable
data class GuessAnswerResponse(
    val correct: Boolean,
    val correctChoiceId: String,
    val points: Int,
    val state: GuessRoomState,
    val question: GuessQuestion? = null,
)

/** Exactly one field is normally set: compressed custom avatar or Google fallback. */
@Serializable
data class GuessAvatarPayload(
    val avatarDataUrl: String? = null,
    val avatarUrl: String? = null,
)

@Serializable
private data class CreateRoomBody(
    val nickname: String,
    val questionCount: Int,
    val maxContributions: Int,
    val avatarDataUrl: String? = null,
    val avatarUrl: String? = null,
)

@Serializable
private data class JoinRoomBody(
    val nickname: String,
    val avatarDataUrl: String? = null,
    val avatarUrl: String? = null,
)

@Serializable
private data class ContributeBody(val songs: List<GuessSong>)

@Serializable
private data class ReadyBody(val ready: Boolean)

@Serializable
private data class AnswerBody(val questionIndex: Int, val choiceId: String)

@Serializable
private data class QuestionReadyBody(val questionIndex: Int, val audioRequired: Boolean = false)

@Serializable
private data class KickBody(val playerId: String)

@Serializable
private data class HealthBody(val ok: Boolean = false, val service: String = "")

class GuessException(val code: String, message: String) : Exception(message)

data class ParsedGuessInvite(val code: String, val serverUrl: String? = null)

object SongGuessInvite {
    private val pendingState = MutableStateFlow<ParsedGuessInvite?>(null)
    val pending: StateFlow<ParsedGuessInvite?> = pendingState.asStateFlow()
    private const val EXTRA_CONSUMED = "lilybloom.guessInviteConsumed"

    fun consume(intent: Intent?): Boolean {
        if (intent == null || intent.action != Intent.ACTION_VIEW ||
            intent.getBooleanExtra(EXTRA_CONSUMED, false)
        ) return false
        val invite = parse(intent.dataString) ?: return false
        intent.putExtra(EXTRA_CONSUMED, true)
        pendingState.value = invite
        return true
    }

    fun handled() {
        pendingState.value = null
    }

    fun parse(value: String?): ParsedGuessInvite? {
        val uri = runCatching { URI(value?.trim().orEmpty()) }.getOrNull() ?: return null
        val scheme = uri.scheme?.lowercase() ?: return null
        val host = uri.host?.lowercase() ?: return null
        val server = queryParam(uri.rawQuery, "server")?.let(::normaliseServer)
        val candidate = when {
            scheme == "lilybloom" && host == "guess" -> uri.path.orEmpty().trim('/')
            scheme == "https" -> uri.path.orEmpty().trim('/').removePrefix("invite/")
            else -> return null
        }
        val code = candidate.uppercase().filter { it.isLetterOrDigit() }
        if (code.length != 6) return null
        val inviteServer = if (scheme == "https" && server == null) {
            normaliseServer("https://${uri.host}${if (uri.port > 0) ":${uri.port}" else ""}")
        } else {
            server
        }
        return ParsedGuessInvite(code, inviteServer)
    }

    fun inviteUrl(server: String, code: String): String =
        "${server.trimEnd('/')}/invite/${code.uppercase()}"

    fun deepLink(server: String, code: String): String {
        val encoded = URLEncoder.encode(server.trimEnd('/'), "UTF-8")
        return "lilybloom://guess/${code.uppercase()}?server=$encoded"
    }

    fun normaliseServer(raw: String?): String? {
        val trimmed = raw?.trim()?.trimEnd('/').orEmpty()
        if (trimmed.isBlank()) return null
        val withScheme = if (trimmed.startsWith("http://", true) ||
            trimmed.startsWith("https://", true)
        ) trimmed else "https://$trimmed"
        val uri = runCatching { URI(withScheme) }.getOrNull() ?: return null
        if (uri.host.isNullOrBlank() || uri.rawQuery != null || uri.rawFragment != null) return null
        return withScheme
    }

    private fun queryParam(query: String?, name: String): String? =
        query?.split('&')?.asSequence()
            ?.map { it.split('=', limit = 2) }
            ?.firstOrNull { it.firstOrNull()?.equals(name, true) == true }
            ?.getOrNull(1)
            ?.let { runCatching { URLDecoder.decode(it, "UTF-8") }.getOrDefault(it) }
}

object SongGuessClient {
    val officialServer: String =
        SongGuessInvite.normaliseServer(BuildConfig.SONG_GUESS_SERVER)
            ?: "https://lilybloom-guess.21xthserenade.workers.dev"

    private val json = Json {
        ignoreUnknownKeys = true
        encodeDefaults = true
        explicitNulls = false
    }

    private val http = HttpClient(OkHttp) {
        engine {
            preconfigured = Http.transportClient.newBuilder()
                .dispatcher(Http.isolatedDispatcher("song-guess"))
                .readTimeout(0, TimeUnit.MILLISECONDS)
                .connectTimeout(15, TimeUnit.SECONDS)
                .pingInterval(20, TimeUnit.SECONDS)
                .build()
        }
        install(ContentNegotiation) { json(json) }
        install(HttpTimeout) {
            requestTimeoutMillis = 20_000
            connectTimeoutMillis = 15_000
            socketTimeoutMillis = 20_000
        }
        install(WebSockets)
        expectSuccess = false
    }

    fun customServer(context: Context): String =
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            .getString(KEY_SERVER, "")
            .orEmpty()

    fun saveCustomServer(context: Context, server: String) {
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            .edit()
            .putString(KEY_SERVER, server.trimEnd('/'))
            .apply()
    }

    fun server(context: Context): String =
        SongGuessInvite.normaliseServer(customServer(context)) ?: officialServer

    suspend fun health(server: String): Boolean = runCatching {
        val response = http.get("${server.trimEnd('/')}/healthz")
        response.status.value in 200..299 &&
            response.body<HealthBody>().service == "lilybloom-guess"
    }.getOrDefault(false)

    suspend fun create(
        server: String,
        nickname: String,
        questionCount: Int,
        maxContributions: Int,
        avatar: GuessAvatarPayload? = null,
    ): GuessSession = decode(
        http.post("${server.trimEnd('/')}/api/rooms") {
            contentType(ContentType.Application.Json)
            setBody(
                CreateRoomBody(
                    nickname,
                    questionCount,
                    maxContributions,
                    avatar?.avatarDataUrl,
                    avatar?.avatarUrl,
                ),
            )
        },
    )

    suspend fun join(
        server: String,
        code: String,
        nickname: String,
        avatar: GuessAvatarPayload? = null,
    ): GuessSession = decode(
        http.post("${server.trimEnd('/')}/api/rooms/${code.uppercase()}/join") {
            contentType(ContentType.Application.Json)
            setBody(JoinRoomBody(nickname, avatar?.avatarDataUrl, avatar?.avatarUrl))
        },
    )

    suspend fun uploadAvatar(
        server: String,
        session: GuessSession,
        avatar: GuessAvatarPayload,
    ): GuessStateResponse = decode(
        http.post(roomUrl(server, session, "avatar")) {
            auth(session)
            contentType(ContentType.Application.Json)
            setBody(avatar)
        },
    )

    fun resolveAvatarUrl(server: String, avatarUrl: String?): String? {
        val value = avatarUrl?.trim()?.takeIf { it.isNotBlank() } ?: return null
        return if (value.startsWith("/")) server.trimEnd('/') + value else value
    }

    /** Bounded avatar download for local duel history; never follows to a huge body. */
    suspend fun fetchAvatarBytes(server: String, avatarUrl: String?): ByteArray? {
        val url = resolveAvatarUrl(server, avatarUrl) ?: return null
        return runCatching {
            val response = http.get(url)
            if (response.status.value !in 200..299) return@runCatching null
            val bytes = response.bodyAsBytes()
            bytes.takeIf { it.isNotEmpty() && it.size <= MAX_AVATAR_BYTES }
        }.getOrNull()
    }

    suspend fun state(server: String, session: GuessSession): GuessStateResponse = decode(
        http.get(roomUrl(server, session, "state")) { auth(session) },
    )

    suspend fun contribute(
        server: String,
        session: GuessSession,
        songs: List<Song>,
    ): GuessStateResponse = decode(
        http.post(roomUrl(server, session, "contribute")) {
            auth(session)
            contentType(ContentType.Application.Json)
            setBody(ContributeBody(songs.map { it.toGuessSong() }))
        },
    )

    suspend fun ready(server: String, session: GuessSession, ready: Boolean): GuessStateResponse =
        decode(
            http.post(roomUrl(server, session, "ready")) {
                auth(session)
                contentType(ContentType.Application.Json)
                setBody(ReadyBody(ready))
            },
        )

    suspend fun start(server: String, session: GuessSession): GuessStateResponse = decode(
        http.post(roomUrl(server, session, "start")) { auth(session) },
    )

    suspend fun rematch(server: String, session: GuessSession): GuessStateResponse = decode(
        http.post(roomUrl(server, session, "rematch")) { auth(session) },
    )

    suspend fun hint(server: String, session: GuessSession): GuessStateResponse {
        val response = http.post(roomUrl(server, session, "hint")) { auth(session) }
        ensureSuccess(response)
        return state(server, session)
    }

    /** Marks preparation done; listening clocks wait for [audioStarted]. */
    suspend fun questionReady(
        server: String,
        session: GuessSession,
        questionIndex: Int,
        audioRequired: Boolean = false,
    ): GuessStateResponse = decode(
        http.post(roomUrl(server, session, "question-ready")) {
            auth(session)
            contentType(ContentType.Application.Json)
            setBody(QuestionReadyBody(questionIndex, audioRequired))
        },
    )

    suspend fun audioStarted(
        server: String,
        session: GuessSession,
        questionIndex: Int,
    ): GuessStateResponse = decode(
        http.post(roomUrl(server, session, "audio-started")) {
            auth(session)
            contentType(ContentType.Application.Json)
            setBody(QuestionReadyBody(questionIndex, audioRequired = true))
        },
    )

    suspend fun answer(
        server: String,
        session: GuessSession,
        questionIndex: Int,
        choiceId: String,
    ): GuessAnswerResponse = decode(
        http.post(roomUrl(server, session, "answer")) {
            auth(session)
            contentType(ContentType.Application.Json)
            setBody(AnswerBody(questionIndex, choiceId))
        },
    )

    suspend fun kick(server: String, session: GuessSession, playerId: String): GuessStateResponse =
        decode(
            http.post(roomUrl(server, session, "kick")) {
                auth(session)
                contentType(ContentType.Application.Json)
                setBody(KickBody(playerId))
            },
        )

    suspend fun leave(server: String, session: GuessSession) {
        runCatching {
            http.post(roomUrl(server, session, "leave")) { auth(session) }
        }
    }

    suspend fun listen(
        server: String,
        session: GuessSession,
        onState: (GuessRoomState) -> Unit,
    ) {
        val socketUrl = roomUrl(server, session, "socket")
            .replaceFirst("https://", "wss://")
            .replaceFirst("http://", "ws://") +
            "?token=${URLEncoder.encode(session.token, "UTF-8")}"
        http.webSocket(socketUrl) {
            for (frame in incoming) {
                if (frame !is Frame.Text) continue
                val root = runCatching {
                    json.parseToJsonElement(frame.readText()).jsonObject
                }.getOrNull() ?: continue
                if (root["type"]?.jsonPrimitive?.content != "state") continue
                val state = root["state"]?.let {
                    runCatching { json.decodeFromJsonElement(GuessRoomState.serializer(), it) }
                        .getOrNull()
                } ?: continue
                onState(state)
            }
        }
    }

    private fun roomUrl(server: String, session: GuessSession, action: String): String =
        "${server.trimEnd('/')}/api/rooms/${session.code}/$action"

    private fun io.ktor.client.request.HttpRequestBuilder.auth(session: GuessSession) {
        header(HttpHeaders.Authorization, "Bearer ${session.token}")
    }

    private suspend inline fun <reified T> decode(response: HttpResponse): T {
        ensureSuccess(response)
        return response.body()
    }

    private suspend fun ensureSuccess(response: HttpResponse) {
        if (response.status.value in 200..299) return
        val body = runCatching { response.body<JsonObject>() }.getOrNull()
        throw GuessException(
            code = body?.get("error")?.jsonPrimitive?.content ?: "http_${response.status.value}",
            message = body?.get("message")?.jsonPrimitive?.content ?: "Guess server error.",
        )
    }

    private const val MAX_AVATAR_BYTES = 512 * 1024
    private const val PREFS = "song_guess"
    private const val KEY_SERVER = "custom_server"
}
