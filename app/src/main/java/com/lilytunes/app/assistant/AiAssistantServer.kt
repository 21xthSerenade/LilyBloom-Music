package com.lilytunes.app.assistant

import android.content.Context
import android.content.Intent
import android.media.AudioManager
import android.net.Uri
import android.view.KeyEvent
import java.io.BufferedReader
import java.io.InputStreamReader
import java.net.ServerSocket
import java.net.Inet4Address
import java.net.NetworkInterface
import java.net.URLDecoder
import java.security.SecureRandom
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlin.concurrent.thread

/** In-app command endpoint for Muse/Gemini: token-guarded HTTP on port 8766. */
object AiAssistantServer {
    const val PORT = 8766
    @Volatile private var started = false
    @Volatile private var serverSocket: ServerSocket? = null

    /** Whether the command server is actually listening on [PORT]. */
    private val _running = MutableStateFlow(false)
    val running: StateFlow<Boolean> = _running

    /** IPv4 addresses Muse can reach this phone on (LAN, Tailscale). */
    fun localAddresses(): List<String> = runCatching {
        NetworkInterface.getNetworkInterfaces().toList()
            .filter { it.isUp && !it.isLoopback }
            .flatMap { it.inetAddresses.toList() }
            .filterIsInstance<Inet4Address>()
            .mapNotNull { it.hostAddress }
            .distinct()
            // Tailscale first: it survives leaving the house Wi-Fi.
            .sortedByDescending { it.startsWith("100.") }
    }.getOrDefault(emptyList())

    fun isEnabled(context: Context): Boolean =
        context.getSharedPreferences("ai_assistant", Context.MODE_PRIVATE)
            .getBoolean("enabled", true)

    fun setEnabled(context: Context, enabled: Boolean) {
        context.getSharedPreferences("ai_assistant", Context.MODE_PRIVATE)
            .edit().putBoolean("enabled", enabled).apply()
        if (enabled) start(context) else stop()
    }

    fun stop() {
        started = false
        _running.value = false
        runCatching { serverSocket?.close() }
        serverSocket = null
    }

    fun token(context: Context): String {
        val prefs = context.getSharedPreferences("ai_assistant", Context.MODE_PRIVATE)
        return prefs.getString("token", null) ?: run {
            val bytes = ByteArray(12).also { SecureRandom().nextBytes(it) }
            val t = bytes.joinToString("") { "%02x".format(it) }
            prefs.edit().putString("token", t).apply(); t
        }
    }

    fun start(context: Context) {
        if (started || !isEnabled(context)) return; started = true
        val app = context.applicationContext
        thread(isDaemon = true, name = "lilytunes-ai") {
            runCatching {
                ServerSocket(PORT).use { server ->
                    serverSocket = server
                    _running.value = true
                    while (started) {
                        val socket = server.accept()
                        thread(isDaemon = true) {
                            runCatching {
                                val line = BufferedReader(InputStreamReader(socket.getInputStream())).readLine() ?: ""
                                val path = line.split(" ").getOrNull(1) ?: "/"
                                val params = path.substringAfter("?", "").split("&").mapNotNull {
                                    val p = it.split("=", limit = 2)
                                    if (p.size == 2) p[0] to URLDecoder.decode(p[1], "UTF-8") else null
                                }.toMap()
                                val ok = params["token"] == token(app)
                                val action = path.substringBefore("?").trim('/')
                                if (ok) handle(app, action, params)
                                val body = if (ok) """{"ok":true,"action":"$action"}""" else """{"ok":false}"""
                                socket.getOutputStream().write(
                                    "HTTP/1.1 ${if (ok) 200 else 403} OK\r\nContent-Type: application/json\r\nContent-Length: ${body.length}\r\n\r\n$body".toByteArray()
                                )
                            }
                            runCatching { socket.close() }
                        }
                    }
                }
            }
            // Bind failed or stop() closed the socket: allow a later start.
            started = false
            _running.value = false
            serverSocket = null
        }
    }

    private fun handle(context: Context, action: String, params: Map<String, String>) {
        when (action) {
            "ping" -> Unit
            "play" -> params["url"]?.let { url ->
                context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url)).apply {
                    setPackage(context.packageName)
                    addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                })
            }
            "search" -> params["q"]?.let { q ->
                context.startActivity(Intent("android.media.action.MEDIA_PLAY_FROM_SEARCH").apply {
                    putExtra(android.app.SearchManager.QUERY, q)
                    setPackage(context.packageName)
                    addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                })
            }
            "pause", "resume", "next", "prev", "stop" -> {
                val audio = context.getSystemService(AudioManager::class.java)
                val code = when (action) {
                    "pause" -> KeyEvent.KEYCODE_MEDIA_PAUSE
                    "resume" -> KeyEvent.KEYCODE_MEDIA_PLAY
                    "next" -> KeyEvent.KEYCODE_MEDIA_NEXT
                    "prev" -> KeyEvent.KEYCODE_MEDIA_PREVIOUS
                    else -> KeyEvent.KEYCODE_MEDIA_STOP
                }
                audio?.dispatchMediaKeyEvent(KeyEvent(KeyEvent.ACTION_DOWN, code))
                audio?.dispatchMediaKeyEvent(KeyEvent(KeyEvent.ACTION_UP, code))
            }
        }
    }
}
