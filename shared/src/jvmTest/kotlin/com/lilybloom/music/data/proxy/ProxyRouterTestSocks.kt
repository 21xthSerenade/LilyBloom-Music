package com.lilybloom.music.data.proxy

import com.lilybloom.music.data.Http
import kotlinx.coroutines.runBlocking
import okhttp3.Credentials
import okhttp3.Request
import okhttp3.mockwebserver.Dispatcher
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import okhttp3.mockwebserver.RecordedRequest
import java.io.DataInputStream
import java.io.DataOutputStream
import java.net.InetAddress
import java.net.InetSocketAddress
import java.net.Proxy
import java.net.ServerSocket
import java.net.Socket
import java.net.URI
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import kotlin.concurrent.thread
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import java.io.IOException
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** A SOCKS5 endpoint small enough to test the client rather than a proxy product. */
internal class TestSocks5Proxy(
    private val username: String? = null,
    private val password: String? = null,
) : AutoCloseable {

    private val server = ServerSocket(0, 20, InetAddress.getByName("127.0.0.1"))
    private val acceptor = thread(isDaemon = true, name = "test-socks-acceptor") { accept() }

    val port: Int get() = server.localPort
    val sawCredentials = CountDownLatch(1)

    @Volatile
    var credentials: Pair<String, String>? = null

    private fun accept() {
        while (!server.isClosed) {
            val socket = runCatching { server.accept() }.getOrNull() ?: return
            thread(isDaemon = true, name = "test-socks-connection") { handle(socket) }
        }
    }

    private fun handle(socket: Socket) {
        try {
            val input = DataInputStream(socket.getInputStream())
            val output = DataOutputStream(socket.getOutputStream())

            if (input.readUnsignedByte() != 5) return
            val methodCount = input.readUnsignedByte()
            val methods = ByteArray(methodCount).also { input.readFully(it) }

            if (username != null) {
                if (methods.none { it.toInt() == 2 }) {
                    output.write(byteArrayOf(5, 0xFF.toByte()))
                    output.flush()
                    return
                }
                output.write(byteArrayOf(5, 2))
                output.flush()

                val authVersion = input.readUnsignedByte()
                val user = input.readSocksString()
                val pass = input.readSocksString()
                credentials = user to pass
                sawCredentials.countDown()
                if (authVersion != 1 || user != username || pass != password) {
                    output.write(byteArrayOf(1, 1))
                    output.flush()
                    return
                }
                output.write(byteArrayOf(1, 0))
                output.flush()
            } else {
                output.write(byteArrayOf(5, 0))
                output.flush()
            }

            if (input.readUnsignedByte() != 5) return
            if (input.readUnsignedByte() != 1) return
            input.readUnsignedByte()

            val host = when (input.readUnsignedByte()) {
                1 -> InetAddress.getByAddress(ByteArray(4).also(input::readFully)).hostAddress
                3 -> String(ByteArray(input.readUnsignedByte()).also(input::readFully), Charsets.UTF_8)
                4 -> InetAddress.getByAddress(ByteArray(16).also(input::readFully)).hostAddress
                else -> return
            }
            val targetPort = input.readUnsignedShort()

            val target = Socket()
            target.connect(InetSocketAddress(host, targetPort), 2_000)
            output.write(byteArrayOf(5, 0, 0, 1, 0, 0, 0, 0, 0, 0))
            output.flush()

            val upstream = thread(isDaemon = true) {
                runCatching { socket.getInputStream().copyTo(target.getOutputStream()) }
                runCatching { target.shutdownOutput() }
            }
            val downstream = thread(isDaemon = true) {
                runCatching { target.getInputStream().copyTo(socket.getOutputStream()) }
                runCatching { socket.shutdownOutput() }
            }
            upstream.join(5_000)
            downstream.join(5_000)
            runCatching { target.close() }
        } finally {
            runCatching { socket.close() }
        }
    }

    private fun DataInputStream.readSocksString(): String {
        val length = readUnsignedByte()
        return String(ByteArray(length).also { readFully(it) }, Charsets.UTF_8)
    }

    override fun close() {
        runCatching { server.close() }
        acceptor.join(1_000)
    }
}
