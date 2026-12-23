package com.lilybloom.music.windows

import com.lilybloom.music.data.innertube.Innertube
import com.sun.jna.platform.win32.Crypt32Util
import java.io.File
import java.net.ServerSocket
import java.net.URI
import java.net.http.HttpClient
import java.net.http.HttpRequest
import java.net.http.HttpResponse
import java.net.http.WebSocket
import java.nio.charset.StandardCharsets
import java.time.Duration
import java.util.Base64
import java.util.concurrent.CompletableFuture
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicInteger
import kotlinx.coroutines.delay

data class YouTubeSession(
    val cookie: String,
    val dataSyncId: String? = null,
    val pageId: String? = null,
    val authUser: String? = null,
    val visitorData: String? = null,
    val clientVersion: String? = null,
)

object YouTubeSessionStore {
    private val directory: File
        get() {
            val appData = System.getenv("APPDATA")
            val base = if (appData.isNullOrBlank()) {
                File(System.getProperty("user.home"), ".lilybloom")
            } else {
                File(appData, "LilyBloom Music")
            }
            return base.apply { mkdirs() }
        }

    private val sessionFile: File
        get() = File(directory, "youtube-session.bin")

    val loginProfile: File
        get() = File(directory, "login-profile").apply { mkdirs() }

    fun load(): YouTubeSession? {
        if (!sessionFile.isFile) return null
        return runCatching {
            val plain = if (isWindows()) {
                Crypt32Util.cryptUnprotectData(sessionFile.readBytes())
            } else {
                sessionFile.readBytes()
            }
            decode(String(plain, StandardCharsets.UTF_8))
        }.getOrNull()?.also(::apply)
    }

    fun save(session: YouTubeSession) {
        val plain = encode(session).toByteArray(StandardCharsets.UTF_8)
        val stored = if (isWindows()) Crypt32Util.cryptProtectData(plain) else plain
        sessionFile.writeBytes(stored)
        if (!isWindows()) {
            sessionFile.setReadable(false, false)
            sessionFile.setReadable(true, true)
            sessionFile.setWritable(false, false)
            sessionFile.setWritable(true, true)
        }
        apply(session)
    }

    fun clear() {
        sessionFile.delete()
        Innertube.cookie = null
    }

    private fun apply(session: YouTubeSession) {
        Innertube.cookie = session.cookie
    }

    private fun encode(session: YouTubeSession): String =
        listOf(
            session.cookie,
            session.dataSyncId.orEmpty(),
            session.pageId.orEmpty(),
            session.authUser.orEmpty(),
            session.visitorData.orEmpty(),
            session.clientVersion.orEmpty(),
        ).joinToString("\n") {
            Base64.getEncoder().encodeToString(it.toByteArray(StandardCharsets.UTF_8))
        }

    private fun decode(value: String): YouTubeSession? {
        val fields = value.lines().map {
            String(Base64.getDecoder().decode(it), StandardCharsets.UTF_8)
        }
        if (fields.size < 6 || !hasApiSid(fields[0])) return null
        return YouTubeSession(
            cookie = fields[0],
            dataSyncId = fields[1].ifBlank { null },
            pageId = fields[2].ifBlank { null },
            authUser = fields[3].ifBlank { null },
            visitorData = fields[4].ifBlank { null },
            clientVersion = fields[5].ifBlank { null },
        )
    }

    fun hasApiSid(cookieHeader: String): Boolean =
        cookieHeader.split(';').any { entry ->
            val name = entry.substringBefore('=').trim()
            val value = entry.substringAfter('=', "").trim()
            name in setOf("SAPISID", "__Secure-3PAPISID", "__Secure-1PAPISID") &&
                value.isNotEmpty()
        }

    private fun isWindows(): Boolean =
        System.getProperty("os.name").contains("Windows", ignoreCase = true)
}

object YouTubeBrowserLogin {
    private const val LOGIN_URL =
        "https://accounts.google.com/ServiceLogin" +
            "?ltmpl=music&service=youtube&prompt=select_account" +
            "&continue=https%3A%2F%2Fmusic.youtube.com%2F"

    suspend fun signIn(onStatus: (String) -> Unit): YouTubeSession {
        val browser = findBrowser()
            ?: error("Microsoft Edge, Google Chrome, or Brave was not found")
        val port = ServerSocket(0).use { it.localPort }
        val profile = YouTubeSessionStore.loginProfile
        onStatus("Opening ${browser.nameWithoutExtension} for YouTube Music sign-in...")

        val process = ProcessBuilder(
            browser.absolutePath,
            "--user-data-dir=${profile.absolutePath}",
            "--remote-debugging-port=$port",
            "--remote-allow-origins=*",
            "--no-first-run",
            "--disable-extensions",
            "--app=$LOGIN_URL",
        ).start()

        try {
            repeat(150) {
                delay(2_000)
                val session = runCatching { capture(port) }.getOrNull()
                if (session != null) {
                    YouTubeSessionStore.save(session)
                    onStatus("Signed in to YouTube Music")
                    return session
                }
                if (!process.isAlive) {
                    error("The sign-in browser was closed before login finished")
                }
                onStatus("Waiting for YouTube Music sign-in...")
            }
            error("YouTube Music sign-in timed out")
        } finally {
            process.destroy()
            if (!process.waitFor(3, TimeUnit.SECONDS)) process.destroyForcibly()
        }
    }

    private fun findBrowser(): File? {
        val roots = listOfNotNull(
            System.getenv("ProgramFiles"),
            System.getenv("ProgramFiles(x86)"),
            System.getenv("LOCALAPPDATA"),
        )
        val relativePaths = listOf(
            "Microsoft/Edge/Application/msedge.exe",
            "Google/Chrome/Application/chrome.exe",
            "BraveSoftware/Brave-Browser/Application/brave.exe",
        )
        return roots.flatMap { root -> relativePaths.map { File(root, it) } }
            .firstOrNull { it.isFile }
    }

    private fun capture(port: Int): YouTubeSession? {
        val client = HttpClient.newBuilder()
            .connectTimeout(Duration.ofSeconds(2))
            .build()
        val targets = client.send(
            HttpRequest.newBuilder(URI.create("http://127.0.0.1:$port/json/list"))
                .timeout(Duration.ofSeconds(2))
                .GET()
                .build(),
            HttpResponse.BodyHandlers.ofString(),
        ).body()

        val page = Regex(
            """"url"\s*:\s*"(https://music\.youtube\.com[^"]*)".*?"webSocketDebuggerUrl"\s*:\s*"([^"]+)"""",
            RegexOption.DOT_MATCHES_ALL,
        ).find(targets) ?: return null
        val webSocketUrl = page.groupValues[2].replace("\\/", "/")
        val cdp = CdpClient(client, webSocketUrl)
        try {
            val configJson = cdp.evaluate(
                """
                JSON.stringify((function () {
                  if (!window.ytcfg || !window.ytcfg.get) return null;
                  var get = function (key) {
                    var value = window.ytcfg.get(key);
                    return (value === undefined || value === null || value === '')
                      ? null : String(value);
                  };
                  return {
                    loggedIn: !!window.ytcfg.get('LOGGED_IN'),
                    pageId: get('DELEGATED_SESSION_ID'),
                    dataSyncId: get('DATASYNC_ID'),
                    authUser: get('SESSION_INDEX'),
                    visitorData: get('VISITOR_DATA'),
                    clientVersion: get('INNERTUBE_CLIENT_VERSION')
                  };
                })())
                """.trimIndent(),
            ) ?: return null
            if (!configJson.contains(""""loggedIn":true""")) return null

            val cookiesJson = cdp.call(
                "Network.getCookies",
                """{"urls":["https://music.youtube.com","https://www.youtube.com","https://accounts.google.com"]}""",
            )
            val cookie = parseCookies(cookiesJson)
            if (!YouTubeSessionStore.hasApiSid(cookie)) return null

            fun field(name: String): String? =
                Regex(""""$name"\s*:\s*"((?:\\.|[^"\\])*)"""")
                    .find(configJson)?.groupValues?.get(1)
                    ?.replace("\\/", "/")
                    ?.ifBlank { null }

            return YouTubeSession(
                cookie = cookie,
                dataSyncId = field("dataSyncId")?.substringBefore("||"),
                pageId = field("pageId"),
                authUser = field("authUser"),
                visitorData = field("visitorData"),
                clientVersion = field("clientVersion"),
            )
        } finally {
            cdp.close()
        }
    }

    private fun parseCookies(json: String): String {
        val pattern = Regex(
            """"name"\s*:\s*"((?:\\.|[^"\\])*)"\s*,\s*"value"\s*:\s*"((?:\\.|[^"\\])*)"""",
        )
        val cookies = linkedMapOf<String, String>()
        pattern.findAll(json).forEach { match ->
            cookies[match.groupValues[1]] = match.groupValues[2]
                .replace("\\\"", "\"")
                .replace("\\\\", "\\")
        }
        return cookies.entries.joinToString("; ") { "${it.key}=${it.value}" }
    }
}

private class CdpClient(client: HttpClient, url: String) : WebSocket.Listener {
    private val nextId = AtomicInteger(1)
    private val pending = ConcurrentHashMap<Int, CompletableFuture<String>>()
    private val buffer = StringBuilder()
    private val socket: WebSocket = client.newWebSocketBuilder()
        .connectTimeout(Duration.ofSeconds(3))
        .buildAsync(URI.create(url), this)
        .get(5, TimeUnit.SECONDS)

    fun call(method: String, params: String = "{}"): String {
        val id = nextId.getAndIncrement()
        val future = CompletableFuture<String>()
        pending[id] = future
        socket.sendText(
            """{"id":$id,"method":"$method","params":$params}""",
            true,
        ).get(5, TimeUnit.SECONDS)
        return future.get(10, TimeUnit.SECONDS)
    }

    fun evaluate(expression: String): String? {
        val escaped = expression
            .replace("\\", "\\\\")
            .replace("\"", "\\\"")
            .replace("\n", "\\n")
        val response = call(
            "Runtime.evaluate",
            """{"expression":"$escaped","returnByValue":true}""",
        )
        return Regex(""""value"\s*:\s*"((?:\\.|[^"\\])*)"""")
            .find(response)?.groupValues?.get(1)
            ?.replace("\\\"", "\"")
            ?.replace("\\/", "/")
            ?.replace("\\\\", "\\")
    }

    override fun onText(
        webSocket: WebSocket,
        data: CharSequence,
        last: Boolean,
    ): CompletableFuture<*> {
        buffer.append(data)
        if (last) {
            val message = buffer.toString()
            buffer.clear()
            val id = Regex(""""id"\s*:\s*(\d+)""")
                .find(message)?.groupValues?.get(1)?.toIntOrNull()
            if (id != null) pending.remove(id)?.complete(message)
        }
        webSocket.request(1)
        return CompletableFuture.completedFuture(null)
    }

    fun close() {
        socket.sendClose(WebSocket.NORMAL_CLOSURE, "done")
    }
}
