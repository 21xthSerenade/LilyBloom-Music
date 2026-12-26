package com.lilybloom.music.auth

import android.annotation.SuppressLint
import android.view.View
import android.view.ViewGroup
import android.webkit.CookieManager
import android.webkit.JsResult
import android.webkit.WebChromeClient
import android.webkit.WebStorage
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.viewinterop.AndroidView
import com.lilybloom.music.data.TrackLog
import com.lilybloom.music.data.web.QuietWebChromeClient

/** Reads the token out of a completed login by dropping an iframe into the page and. */
private const val TOKEN_SNIPPET = """
    (function () {
      try {
        var frame = document.createElement('iframe');
        document.body.appendChild(frame);
        var token = frame.contentWindow.localStorage.token;
        document.body.removeChild(frame);
        alert(token ? token.slice(1, -1) : '');
      } catch (e) {
        alert('');
      }
    })()
"""

/** The token only lands in `localStorage` once the client has finished booting. */
private const val MAX_TOKEN_ATTEMPTS = 12
private const val TOKEN_RETRY_MS = 500L

/** In-app Discord sign-in for Rich Presence. */
@SuppressLint("SetJavaScriptEnabled")
@Composable
fun DiscordLoginScreen(
    onTokenCaptured: (token: String) -> Unit,
    modifier: Modifier = Modifier,
) {
    var webView by remember { mutableStateOf<WebView?>(null) }
    var canGoBack by remember { mutableStateOf(false) }

    AndroidView(
        modifier = modifier.fillMaxSize(),
        factory = { context ->
            WebView(context).apply {
                layoutParams = ViewGroup.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT,
                    ViewGroup.LayoutParams.MATCH_PARENT,
                )

                settings.javaScriptEnabled = true
                settings.domStorageEnabled = true
                settings.userAgentString = browserUserAgent(settings.userAgentString)

                var captured = false
                var attempts = 0

                fun harvestToken() {
                    if (captured) return
                    if (attempts >= MAX_TOKEN_ATTEMPTS) {
                        TrackLog.w(
                            "Discord",
                            "no token in localStorage after $attempts tries",
                            about = null,
                        )
                        return
                    }
                    attempts++
                    evaluateJavascript(TOKEN_SNIPPET, null)
                }

                webViewClient = object : WebViewClient() {
                    @Deprecated("Deprecated in Java")
                    override fun shouldOverrideUrlLoading(view: WebView, url: String): Boolean {
                        if (!isAllowedDiscordWebUrl(url)) return true
                        if (isSignedIn(url)) harvestToken()
                        return false
                    }

                    /** The one hook that also fires for `pushState`. */
                    override fun doUpdateVisitedHistory(
                        view: WebView?,
                        url: String?,
                        isReload: Boolean,
                    ) {
                        if (isAllowedDiscordWebUrl(url) && isSignedIn(url)) harvestToken()
                    }

                    override fun onPageFinished(view: WebView?, url: String?) {
                        canGoBack = view?.canGoBack() == true
                        if (isAllowedDiscordWebUrl(url) && isSignedIn(url)) harvestToken()
                    }
                }

                webChromeClient = object : QuietWebChromeClient() {
                    override fun onJsAlert(
                        view: WebView,
                        url: String,
                        message: String,
                        result: JsResult,
                    ): Boolean {
                        result.confirm()
                        if (captured) return true
                        if (!isAllowedDiscordWebUrl(view.url) || !isDiscordTokenShape(message)) {
                            view.postDelayed({ harvestToken() }, TOKEN_RETRY_MS)
                            return true
                        }

                        val token = message.takeUnless {
                            it.isBlank() || it == "null" || it == "undefined"
                        }
                        if (token == null) {
                            view.postDelayed({ harvestToken() }, TOKEN_RETRY_MS)
                            return true
                        }

                        captured = true
                        TrackLog.d("Discord", "token captured after $attempts read(s)", about = null)
                        view.visibility = View.GONE
                        onTokenCaptured(token)
                        return true
                    }
                }

                webView = this
                loadUrl("https://discord.com/login")
            }
        },
    )

    BackHandler(enabled = canGoBack) {
        webView?.goBack()
    }
}
