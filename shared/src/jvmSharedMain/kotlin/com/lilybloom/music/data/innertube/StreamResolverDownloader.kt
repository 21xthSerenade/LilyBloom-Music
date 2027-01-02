package com.lilybloom.music.data.innertube

import com.lilybloom.music.data.MonotonicClock
import com.lilybloom.music.data.TrackLog
import okhttp3.RequestBody.Companion.toRequestBody
import org.schabi.newpipe.extractor.NewPipe
import org.schabi.newpipe.extractor.downloader.Downloader
import org.schabi.newpipe.extractor.downloader.Request
import org.schabi.newpipe.extractor.downloader.Response
import org.schabi.newpipe.extractor.exceptions.ReCaptchaException


/** NewPipe needs a Downloader; reuse the app's single OkHttp client. */
internal class OkHttpDownloader : Downloader() {
    override fun execute(request: Request): Response {
        if (StreamResolver.NEXT_ENDPOINT in request.url()) {
            return Response(200, "OK", emptyMap(), StreamResolver.EMPTY_NEXT_RESPONSE, request.url())
        }
        val builder = okhttp3.Request.Builder()
            .method(request.httpMethod(), request.dataToSend()?.toRequestBody())
            .url(request.url())

        var hasUserAgent = false
        request.headers().forEach { (name, values) ->
            if (name.equals("User-Agent", ignoreCase = true) && values.isNotEmpty()) {
                hasUserAgent = true
            }
            when {
                values.size > 1 -> {
                    builder.removeHeader(name)
                    values.forEach { builder.addHeader(name, it) }
                }
                values.size == 1 -> builder.header(name, values[0])
            }
        }
        if (!hasUserAgent) {
            builder.header(
                "User-Agent",
                "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 " +
                    "(KHTML, like Gecko) Chrome/141.0.0.0 Safari/537.36",
            )
        }

        val requestStart = MonotonicClock.nowMs()
        val response = try {
            StreamResolver.extractorClient.newCall(builder.build()).execute()
        } catch (e: Exception) {
            TrackLog.w(
                StreamResolver.TAG,
                "extractor fetch FAILED after ${MonotonicClock.nowMs() - requestStart}ms " +
                    "${request.httpMethod()} ${request.url()}: ${e.javaClass.simpleName}: ${e.message}",
            )
            throw e
        }
        val took = MonotonicClock.nowMs() - requestStart
        if (took > StreamResolver.SLOW_FETCH_MS) {
            TrackLog.w(StreamResolver.TAG, "extractor fetch ${took}ms ${request.httpMethod()} ${request.url()}")
        } else {
            TrackLog.d(StreamResolver.TAG, "extractor fetch ${took}ms ${request.httpMethod()} ${request.url()}")
        }
        if (response.code == 429) {
            response.close()
            throw ReCaptchaException("reCaptcha Challenge requested", request.url())
        }
        return Response(
            response.code,
            response.message,
            response.headers.toMultimap(),
            response.body?.string(),
            response.request.url.toString(),
        )
    }
}
