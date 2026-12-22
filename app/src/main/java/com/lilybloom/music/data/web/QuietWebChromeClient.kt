package com.lilybloom.music.data.web

import android.webkit.ConsoleMessage
import android.webkit.WebChromeClient

/** A [WebChromeClient] that keeps a page's `console` output out of logcat. */
internal open class QuietWebChromeClient : WebChromeClient() {
    override fun onConsoleMessage(consoleMessage: ConsoleMessage): Boolean = true
}
