package com.lilybloom.music.ui

import android.annotation.SuppressLint
import android.webkit.WebView
import com.lilybloom.music.auth.CapturedSession
import com.lilybloom.music.auth.WebSessionMode

/** Sign in from a bare cookie — what TV pairing hands over. */
fun MainViewModel.onSignedIn(cookie: String, onComplete: (Boolean) -> Unit = {}) {
    val session = CapturedSession(
        cookie = cookie.trim(),
        pageId = null,
        dataSyncId = null,
        authUser = null,
        visitorData = null,
        clientVersion = null,
        loggedIn = true,
    )
    onWebSession(session, WebSessionMode.SIGN_IN, onComplete)
}

/** The sign-in WebView, set up for a television. */
@SuppressLint("SetJavaScriptEnabled")
fun configureTvSignInWebView(webView: WebView) {
    webView.apply {
        settings.databaseEnabled = true
        settings.setSupportZoom(true)
        settings.builtInZoomControls = false

        val cleanUa = settings.userAgentString
            ?.replace("; wv", "")
            ?.replace(Regex("Version/[0-9.]+"), "")
            ?.replace("  ", " ")
            ?.trim()
        settings.userAgentString = cleanUa
            ?: "Mozilla/5.0 (Linux; Android 10; K) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/124.0.0.0 Mobile Safari/537.36"

        isFocusable = true
        isFocusableInTouchMode = true
    }
}
