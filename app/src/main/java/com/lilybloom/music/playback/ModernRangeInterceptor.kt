package com.lilybloom.music.playback

import okhttp3.Interceptor
import okhttp3.RequestBody.Companion.toRequestBody
import okhttp3.Response
import java.util.concurrent.atomic.AtomicInteger

/** YouTube-client shaped googlevideo range requests. */
class ModernRangeInterceptor : Interceptor {
    private val requestNumber = AtomicInteger(0)

    override fun intercept(chain: Interceptor.Chain): Response {
        val request = chain.request()
        val range = request.header("Range") ?: return chain.proceed(request)
        val match = RANGE.matchEntire(range) ?: return chain.proceed(request)
        val start = match.groupValues[1].toLong()
        val end = match.groupValues[2].toLongOrNull()
        val url = request.url.newBuilder()
            .setQueryParameter("rn", requestNumber.getAndIncrement().toString())
            .setQueryParameter("range", if (end == null) "$start-" else "$start-$end")
            .build()
        val modern = request.newBuilder()
            .url(url)
            .removeHeader("Range")
            .post(ByteArray(0).toRequestBody(null))
            .build()
        return chain.proceed(modern)
    }

    private companion object {
        val RANGE = Regex("""bytes=(\d+)-(\d*)""")
    }
}
