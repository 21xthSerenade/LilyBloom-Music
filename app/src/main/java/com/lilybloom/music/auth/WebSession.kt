package com.lilybloom.music.auth

import android.webkit.CookieManager
import com.lilybloom.music.data.DebugLog as Log

/** What the in-app browser is being opened for. */
enum class WebSessionMode {
    /** No usable session yet: sign in to Google. */
    SIGN_IN,

    /** Already signed in, but on the wrong channel. */
    SWITCH_CHANNEL,
}

/** A session lifted out of the in-app browser: the cookie. */
data class CapturedSession(
    val cookie: String,
    /** `DELEGATED_SESSION_ID` — set only while a brand channel is selected. */
    val pageId: String?,
    /** Active identity used as `context.user.onBehalfOfUser`. */
    val dataSyncId: String?,
    /** `SESSION_INDEX` — which Google account in the cookie jar. */
    val authUser: String?,
    val visitorData: String?,
    val clientVersion: String?,
    /** Whether the page reported itself signed in at all. */
    val loggedIn: Boolean,
)

/** The WebView's own cookie jar, which is not the app's. */
object BrowserSession {

    /** Makes the in-app YouTube page use a saved account without asking Google to sign any. */
    fun installGoogleCookies(cookieHeader: String) {
        clearGoogleCookies()
        val manager = runCatching { CookieManager.getInstance() }.getOrElse {
            Log.w("LilyBloom Music", "no cookie manager to restore: ${it.message}")
            return
        }
        val entries = cookieHeader.split(';').mapNotNull { entry ->
            val name = entry.substringBefore('=').trim()
            val value = entry.substringAfter('=', "").trim()
            if (name.isEmpty() || value.isEmpty()) null else "$name=$value; Path=/; Secure"
        }
        YOUTUBE_ORIGINS.forEach { origin ->
            entries.forEach { cookie -> manager.setCookie(origin, cookie) }
        }
        runCatching { manager.flush() }
        Log.d("LilyBloom Music", "restored ${entries.size} browser cookies for the selected account")
    }

    /** Forgets the Google login the in-app browser is holding. */
    fun clearGoogleCookies() {
        val manager = runCatching { CookieManager.getInstance() }.getOrElse {
            Log.w("LilyBloom Music", "no cookie manager to clear: ${it.message}")
            return
        }
        var cleared = 0
        GOOGLE_ORIGINS.forEach { origin ->
            val jar = manager.getCookie(origin) ?: return@forEach
            val host = origin.substringAfter("://")
            jar.split(';').forEach { entry ->
                val name = entry.substringBefore('=').trim()
                if (name.isEmpty()) return@forEach
                val expired = "$name=; Expires=Thu, 01 Jan 1970 00:00:00 GMT; Max-Age=0"
                manager.setCookie(origin, "$expired; Path=/")
                manager.setCookie(origin, "$expired; Path=/; Domain=$host")
                manager.setCookie(origin, "$expired; Path=/; Domain=.$host")
                manager.setCookie(origin, "$expired; Path=/accounts")
                manager.setCookie(origin, "$expired; Path=/ServiceLogin")
                cleared++
            }
        }
        runCatching {
            val storage = android.webkit.WebStorage.getInstance()
            GOOGLE_ORIGINS.forEach { origin -> storage.deleteOrigin(origin) }
            manager.flush()
        }
        Log.d("LilyBloom Music", "cleared $cleared browser cookies for Google")
    }

    private val GOOGLE_ORIGINS = listOf(
        "https://music.youtube.com",
        "https://www.youtube.com",
        "https://youtube.com",
        "https://accounts.google.com",
        "https://www.google.com",
        "https://google.com",
    )

    private val YOUTUBE_ORIGINS = listOf(
        "https://music.youtube.com",
        "https://www.youtube.com",
        "https://youtube.com",
    )
}
