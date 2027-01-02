package com.lilybloom.music.data.proxy

import com.lilybloom.music.data.Http
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.ConnectionPool
import okhttp3.Credentials
import okhttp3.Request
import java.io.IOException
import java.net.Proxy
import java.util.concurrent.TimeUnit

/** Tests a proxy by making one request through it. */
object ProxyTester {

    const val DEFAULT_TEST_URL = "https://www.gstatic.com/generate_204"

    suspend fun test(config: ProxyConfig?, targetUrl: String = DEFAULT_TEST_URL): Result<Unit> =
        withContext(Dispatchers.IO) {
            val normalized = config?.normalized()
            val active = normalized?.takeIf { it.enabled }
            if (active != null) {
                val error = active.validationError(requireConfigured = true)
                if (error != null) {
                    return@withContext Result.failure(IllegalArgumentException(error.name))
                }
            }

            val client = Http.transportClient.newBuilder()
                .apply { interceptors().remove(ProxyRouter.failClosedInterceptor) }
                .connectionPool(ConnectionPool())
                .proxy(active?.toJavaProxy() ?: Proxy.NO_PROXY)
                .proxyAuthenticator { _, response ->
                    if (active == null || active.username.isEmpty()) {
                        null
                    } else if (response.request.header("Proxy-Authorization") != null) {
                        null
                    } else {
                        response.request.newBuilder()
                            .header(
                                "Proxy-Authorization",
                                Credentials.basic(active.username, active.password),
                            )
                            .build()
                    }
                }
                .callTimeout(20, TimeUnit.SECONDS)
                .connectTimeout(10, TimeUnit.SECONDS)
                .readTimeout(10, TimeUnit.SECONDS)
                .writeTimeout(10, TimeUnit.SECONDS)
                .build()

            ProxyRouter.setTemporaryAuth(active)
            try {
                client.newCall(Request.Builder().url(targetUrl).head().build())
                    .execute()
                    .use { response ->
                        if (response.code == 407) {
                            Result.failure(IOException("Proxy authentication failed"))
                        } else {
                            Result.success(Unit)
                        }
                    }
            } catch (e: Exception) {
                Result.failure(e)
            } finally {
                ProxyRouter.setTemporaryAuth(null)
                client.connectionPool.evictAll()
            }
        }
}
