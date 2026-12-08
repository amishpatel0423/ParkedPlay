package com.parkedplay.core.web

import android.annotation.SuppressLint
import android.content.Context
import android.graphics.Color
import android.webkit.WebChromeClient
import android.webkit.WebResourceRequest
import android.webkit.WebView
import android.webkit.WebViewClient
import com.parkedplay.core.player.WebCommand

/** WebView setup shared by the phone screen, the Path D car layout and the Path A car surface. */
object WebViews {

    @SuppressLint("SetJavaScriptEnabled")
    fun create(context: Context): WebView = WebView(context).apply {
        setBackgroundColor(Color.BLACK)
        settings.javaScriptEnabled = true
        settings.domStorageEnabled = true
        settings.mediaPlaybackRequiresUserGesture = false
        settings.loadWithOverviewMode = true
        settings.useWideViewPort = true
        webChromeClient = WebChromeClient()
        webViewClient = object : WebViewClient() {
            // Keep http(s) navigation inside the WebView; refuse other schemes (intent:, market:, …).
            override fun shouldOverrideUrlLoading(view: WebView, request: WebResourceRequest): Boolean {
                val scheme = request.url.scheme?.lowercase()
                return scheme != "http" && scheme != "https"
            }
        }
    }

    fun apply(webView: WebView, command: WebCommand) {
        val js = when (command) {
            WebCommand.PLAY -> "(function(){var m=document.querySelector('video,audio');if(m){m.play();}})();"
            WebCommand.PAUSE -> "document.querySelectorAll('video,audio').forEach(function(m){m.pause();});"
        }
        webView.evaluateJavascript(js, null)
    }

    fun scrollBy(webView: WebView, dx: Float, dy: Float) {
        webView.evaluateJavascript("window.scrollBy(${dx.toInt()},${dy.toInt()});", null)
    }
}
