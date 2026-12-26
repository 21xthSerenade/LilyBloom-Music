package com.lilybloom.music.data.sources.module

import android.util.Log
import com.lilybloom.music.data.TrackLog
import com.lilybloom.music.data.sources.readBounded
import com.dokar.quickjs.QuickJs
import com.dokar.quickjs.binding.AsyncFunctionBinding
import com.dokar.quickjs.binding.FunctionBinding
import com.dokar.quickjs.binding.define
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import com.lilybloom.music.data.Http
import com.lilybloom.music.data.proxy.ProxyRouter
import kotlinx.coroutines.withContext
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONObject
import java.util.concurrent.TimeUnit
import java.util.Locale

/** Console and fetch bindings a module engine is given, and the HTTP behind them. */
/** Strips ES-module `export` keywords so the code runs inside an IIFE that wraps it in a. */
internal fun QuickJsExecutor.preprocessModuleCode(jsCode: String): String {
    val code = jsCode.trim()

    val exportPattern = Regex("""^export\s+const\s+\w+\s*=\s*`""")
    val exportMatch = exportPattern.find(code)
    if (exportMatch != null) {
        val contentStart = exportMatch.range.last + 1
        var i = contentStart
        while (i < code.length) {
            if (code[i] == '\\' && i + 1 < code.length) { i += 2; continue }
            if (code[i] == '`') {
                return code.substring(contentStart, i).trim()
            }
            i++
        }
        TrackLog.w(TAG, "  Template literal not closed, falling through to regex preprocess")
    }

    var result = code
    result = result.replace(Regex("""\bexport\s+default\s+(?=function|class|const|let|var|async)"""), "")
    result = result.replace(Regex("""\bexport\s+(const|let|var|function|class|async)\b"""), "$1")
    result = result.replace(Regex("""\bexport\s*\{[^}]*\}\s*;?"""), "")
    return result
}

internal fun QuickJsExecutor.bindConsole(qjs: QuickJs) {
    qjs.define("console") {
        function("log", object : FunctionBinding<Unit> {
            override fun invoke(args: Array<Any?>) {
                TrackLog.d(TAG, "[JS] ${args.joinToString(" ") { it?.toString() ?: "null" }}")
            }
        })
        function("error", object : FunctionBinding<Unit> {
            override fun invoke(args: Array<Any?>) {
                TrackLog.e(TAG, "[JS-ERR] ${args.joinToString(" ") { it?.toString() ?: "null" }}")
            }
        })
        function("warn", object : FunctionBinding<Unit> {
            override fun invoke(args: Array<Any?>) {
                TrackLog.w(TAG, "[JS-WARN] ${args.joinToString(" ") { it?.toString() ?: "null" }}")
            }
        })
        function("info", object : FunctionBinding<Unit> {
            override fun invoke(args: Array<Any?>) {
                TrackLog.i(TAG, "[JS-INFO] ${args.joinToString(" ") { it?.toString() ?: "null" }}")
            }
        })
    }
}

internal suspend fun QuickJsExecutor.bindAsyncFetch(qjs: QuickJs, fetchBase: String, sourceId: String) {
    qjs.define("__spine") {
        asyncFunction("fetch", object : AsyncFunctionBinding<String> {
            override suspend fun invoke(args: Array<Any?>): String {
                val rawUrl = args[0]?.toString()
                    ?: throw IllegalArgumentException("fetch requires a URL")
                val method = args[1]?.toString() ?: "GET"
                val headersJson = args[2]?.toString() ?: "{}"
                val body = args[3]?.toString()
                val url = resolveUrl(rawUrl, fetchBase)

                ProxyRouter.rememberStreamHost(sourceId, url)

                TrackLog.d(TAG, "  → fetch $method ${redactModuleUrl(url)}")
                val (statusCode, responseBody) = ProxyRouter.withSource(sourceId) {
                    fetchUrlSync(url, method, headersJson, body, fetchBase)
                }
                TrackLog.d(TAG, "    HTTP $statusCode (${responseBody.length} bytes)")

                val respObj = JSONObject().apply {
                    put("status", statusCode)
                    put("ok", statusCode in 200..299)
                    put("body", responseBody)
                }
                return respObj.toString()
            }
        })
        asyncFunction("setTimeout", object : AsyncFunctionBinding<String> {
            override suspend fun invoke(args: Array<Any?>): String {
                val ms = args.getOrNull(1)?.toString()?.toLongOrNull() ?: 0L
                kotlinx.coroutines.delay(ms)
                return "0"
            }
        })
        asyncFunction("clearTimeout", object : AsyncFunctionBinding<String> {
            override suspend fun invoke(args: Array<Any?>): String = "ok"
        })
    }

    qjs.evaluate<Unit>(
        """
        var fetch = async function(url, options) {
            var method = 'GET';
            var headers = '{}';
            var body = null;
            if (options) {
                method = options.method || 'GET';
                if (options.headers) {
                    if (typeof options.headers === 'string') {
                        headers = options.headers;
                    } else {
                        try { headers = JSON.stringify(options.headers); } catch(e) { headers = '{}'; }
                    }
                }
                if (options.body !== undefined && options.body !== null) {
                    body = typeof options.body === 'string' ? options.body : JSON.stringify(options.body);
                }
                if (options.signal && options.signal.aborted) {
                    throw new Error('Aborted');
                }
            }
            var raw = JSON.parse(await __spine.fetch(url, method, headers, body));
            var respBody = raw.body;
            return {
                ok: raw.ok,
                status: raw.status,
                statusText: raw.ok ? 'OK' : 'Error',
                json: function() { try { return JSON.parse(respBody); } catch(e) { throw new Error('Invalid JSON: ' + respBody.substring(0, 200)); } },
                text: function() { return respBody; },
                arrayBuffer: function() { throw new Error('Not implemented'); },
                clone: function() { return this; },
                headers: { get: function(k) { return null; } }
            };
        };

        var setTimeout = async function(fn, ms) {
            await __spine.setTimeout(null, ms || 0);
            if (typeof fn === 'function') fn();
            return 0;
        };
        var clearTimeout = function(id) {};
        """.trimIndent()
    )
}

internal fun QuickJsExecutor.resolveUrl(url: String, base: String): String {
    if (url.startsWith("http://") || url.startsWith("https://")) return url
    if (base.isEmpty()) return url
    return if (url.startsWith("/")) {
        val scheme = base.substringBefore("://")
        val host = base.substringAfter("://").substringBefore("/")
        "$scheme://$host$url"
    } else {
        "$base/$url"
    }
}

internal fun QuickJsExecutor.fetchUrlSync(
    url: String,
    method: String,
    headersJson: String,
    body: String?,
    fetchBase: String,
): Pair<Int, String> {
    var currentUrl = url
    var currentHeaders = parseHeaders(headersJson)
    repeat(ModuleSandboxPolicy.MAX_REDIRECTS + 1) {
        if (!ModuleSandboxPolicy.allowsDestination(currentUrl, fetchBase)) {
            throw IllegalStateException("Module network destination is not permitted")
        }
        val builder = Request.Builder().url(currentUrl)
        var hasUserAgent = false
        for ((key, value) in currentHeaders) {
            builder.header(key, value)
            if (key.equals("user-agent", ignoreCase = true)) hasUserAgent = true
        }
        if (!hasUserAgent) builder.header("User-Agent", MODULE_USER_AGENT)

        when (method.uppercase(Locale.ROOT)) {
            "POST" -> builder.post((body ?: "").toRequestBody(JSON_MEDIA))
            "PUT" -> builder.put((body ?: "").toRequestBody(JSON_MEDIA))
            "DELETE" -> builder.delete()
            "HEAD" -> builder.head()
            else -> builder.get()
        }

        clientFor(fetchBase).newCall(builder.build()).execute().use { response ->
            if (response.code in 300..399) {
                val next = response.header("Location")
                    ?.let { response.request.url.resolve(it)?.toString() }
                    ?: throw IllegalStateException("Module redirect without a usable Location")
                currentHeaders = ModuleSandboxPolicy.headersForRedirect(currentUrl, next, currentHeaders)
                currentUrl = next
                return@repeat
            }
            val body = response.body ?: return response.code to ""
            if (body.contentLength() > ModuleSandboxPolicy.MAX_RESPONSE_BYTES) {
                throw IllegalStateException("Module response exceeded the size limit")
            }
            val bytes = body.byteStream().use { readBounded(it, ModuleSandboxPolicy.MAX_RESPONSE_BYTES) }
            return response.code to bytes.toString(Charsets.UTF_8)
        }
    }
    throw IllegalStateException("Module request followed too many redirects")
}

internal fun QuickJsExecutor.parseHeaders(headersJson: String): Map<String, String> = runCatching {
    val obj = JSONObject(headersJson)
    buildMap {
        for (key in obj.keys()) put(key, obj.optString(key, ""))
    }
}.getOrDefault(emptyMap())

private const val MODULE_USER_AGENT =
    "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 " +
        "(KHTML, like Gecko) Chrome/130.0.0.0 Safari/537.36"
