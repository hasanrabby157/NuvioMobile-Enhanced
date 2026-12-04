package com.nuvio.app.features.webbrowser

import android.annotation.SuppressLint
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.net.Uri
import android.os.Handler
import android.os.Looper
import android.os.Message
import android.view.MotionEvent
import android.view.View
import android.webkit.CookieManager
import android.webkit.GeolocationPermissions
import android.webkit.JavascriptInterface
import android.webkit.JsResult
import android.webkit.PermissionRequest
import android.webkit.WebChromeClient
import android.webkit.WebResourceRequest
import android.webkit.WebResourceResponse
import android.webkit.WebSettings
import android.webkit.WebView
import android.webkit.WebViewClient
import java.io.ByteArrayInputStream

internal const val ChromeMobileUserAgent =
    "Mozilla/5.0 (Linux; Android 14; Pixel 8) AppleWebKit/537.36 (KHTML, like Gecko) " +
        "Chrome/124.0.0.0 Mobile Safari/537.36"
internal const val ChromeDesktopUserAgent =
    "Mozilla/5.0 (X11; Linux x86_64) AppleWebKit/537.36 (KHTML, like Gecko) " +
        "Chrome/124.0.0.0 Safari/537.36"

/** What the WebView reports back to the Compose screen. All callbacks run on the main thread. */
internal class WebBrowserCallbacks(
    val onPageChanged: (url: String, title: String?) -> Unit,
    val onProgress: (Int) -> Unit,
    val onMediaFound: (String) -> Unit,
    val onPageStarted: () -> Unit,
    val onAskNavigation: (url: String, popup: Boolean, allow: () -> Unit) -> Unit,
    val onShowCustomView: (View, WebChromeClient.CustomViewCallback) -> Unit,
    val onHideCustomView: () -> Unit,
)

private val mainHandler = Handler(Looper.getMainLooper())

/** Receives video addresses the page scripts spot (fetch, XHR and <video> sources). */
internal class MediaBridge(private val onUrl: (String) -> Unit) {
    @JavascriptInterface
    fun onMedia(url: String?) {
        val clean = url?.takeIf { it.length < 4000 && WebBrowserBlocking.isMediaUrl(it) } ?: return
        onUrl(clean)
    }
}

@SuppressLint("SetJavaScriptEnabled", "ClickableViewAccessibility", "AddJavascriptInterface")
internal fun createBrowserWebView(
    context: Context,
    settingsProvider: () -> WebBrowserSettings,
    callbacks: WebBrowserCallbacks,
): WebView {
    var lastTouchMs = 0L
    lateinit var webView: WebView

    fun recentlyTouched() = System.currentTimeMillis() - lastTouchMs < 1500L

    fun openExternally(url: String) {
        runCatching {
            val intent = if (url.startsWith("intent:")) {
                Intent.parseUri(url, Intent.URI_INTENT_SCHEME)
            } else {
                Intent(Intent.ACTION_VIEW, Uri.parse(url))
            }
            intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            context.startActivity(intent)
        }
    }

    /** Decide what to do with a navigation the page started on its own. Returns true when handled here. */
    fun gateNavigation(url: String, mainFrame: Boolean, userInitiated: Boolean, isRedirect: Boolean): Boolean {
        val settings = settingsProvider()
        if (settings.adBlock && WebBrowserBlocking.isAdHost(url)) return true
        val isWeb = url.startsWith("http://", true) || url.startsWith("https://", true)
        if (!isWeb) {
            // app hand-offs such as intent:// or market://
            if (userInitiated) {
                openExternally(url)
                return true
            }
            when (settings.redirectMode) {
                RedirectMode.Block -> Unit
                RedirectMode.Ask -> callbacks.onAskNavigation(url, false) { openExternally(url) }
                RedirectMode.Allow -> openExternally(url)
            }
            return true
        }
        if (!mainFrame || userInitiated || isRedirect) return false
        if (WebBrowserBlocking.isSameSite(url, webView.url)) return false
        return when (settings.redirectMode) {
            RedirectMode.Allow -> false
            RedirectMode.Block -> true
            RedirectMode.Ask -> {
                callbacks.onAskNavigation(url, false) { webView.loadUrl(url) }
                true
            }
        }
    }

    webView = WebView(context)
    webView.apply {
        settings.javaScriptEnabled = true
        settings.domStorageEnabled = true
        settings.mediaPlaybackRequiresUserGesture = true
        settings.javaScriptCanOpenWindowsAutomatically = false
        settings.setSupportMultipleWindows(true)
        settings.mixedContentMode = WebSettings.MIXED_CONTENT_COMPATIBILITY_MODE
        settings.loadWithOverviewMode = true
        settings.useWideViewPort = true
        settings.userAgentString =
            if (settingsProvider().desktopUserAgent) ChromeDesktopUserAgent else ChromeMobileUserAgent
        CookieManager.getInstance().setAcceptCookie(true)
        CookieManager.getInstance().setAcceptThirdPartyCookies(this, true)

        setOnTouchListener { _, event ->
            if (event.actionMasked == MotionEvent.ACTION_DOWN || event.actionMasked == MotionEvent.ACTION_UP) {
                lastTouchMs = System.currentTimeMillis()
            }
            false
        }

        addJavascriptInterface(
            MediaBridge { url -> mainHandler.post { callbacks.onMediaFound(url) } },
            "NuvioBrowser",
        )

        webViewClient = object : WebViewClient() {
            override fun shouldOverrideUrlLoading(view: WebView, request: WebResourceRequest): Boolean =
                gateNavigation(
                    url = request.url.toString(),
                    mainFrame = request.isForMainFrame,
                    userInitiated = request.hasGesture() || recentlyTouched(),
                    isRedirect = request.isRedirect,
                )

            override fun shouldInterceptRequest(view: WebView, request: WebResourceRequest): WebResourceResponse? {
                val url = request.url.toString()
                val settings = settingsProvider()
                if (settings.adBlock && WebBrowserBlocking.isAdHost(url)) {
                    return WebResourceResponse("text/plain", "utf-8", ByteArrayInputStream(ByteArray(0)))
                }
                if (settings.mediaSniffer && WebBrowserBlocking.isMediaUrl(url)) {
                    mainHandler.post { callbacks.onMediaFound(url) }
                }
                return null
            }

            override fun onPageStarted(view: WebView, url: String, favicon: Bitmap?) {
                callbacks.onPageStarted()
                callbacks.onPageChanged(url, view.title)
                val settings = settingsProvider()
                if (settings.mediaSniffer) view.evaluateJavascript(WebBrowserBlocking.mediaHookScript, null)
            }

            override fun onPageFinished(view: WebView, url: String) {
                callbacks.onPageChanged(url, view.title)
                val settings = settingsProvider()
                if (settings.hideAdPlaceholders) view.evaluateJavascript(WebBrowserBlocking.hideAdsScript, null)
                if (settings.mediaSniffer) view.evaluateJavascript(WebBrowserBlocking.mediaHookScript, null)
            }
        }

        webChromeClient = object : WebChromeClient() {
            override fun onProgressChanged(view: WebView, newProgress: Int) {
                callbacks.onProgress(newProgress)
            }

            override fun onReceivedTitle(view: WebView, title: String?) {
                callbacks.onPageChanged(view.url.orEmpty(), title)
            }

            override fun onShowCustomView(view: View, callback: CustomViewCallback) {
                callbacks.onShowCustomView(view, callback)
            }

            override fun onHideCustomView() {
                callbacks.onHideCustomView()
            }

            override fun onCreateWindow(
                view: WebView,
                isDialog: Boolean,
                isUserGesture: Boolean,
                resultMsg: Message,
            ): Boolean {
                val settings = settingsProvider()
                // Popups the page opens on its own are dropped.
                if (!isUserGesture && !recentlyTouched()) return false
                val transport = resultMsg.obj as? WebView.WebViewTransport ?: return false
                val temp = WebView(context)
                var handled = false
                fun handlePopup(url: String) {
                    if (handled || !url.startsWith("http", true)) return
                    handled = true
                    mainHandler.post {
                        temp.stopLoading()
                        temp.destroy()
                        if (settings.adBlock && WebBrowserBlocking.isAdHost(url)) return@post
                        when {
                            WebBrowserBlocking.isSameSite(url, webView.url) -> webView.loadUrl(url)
                            settings.askBeforePopups -> callbacks.onAskNavigation(url, true) { webView.loadUrl(url) }
                            else -> Unit
                        }
                    }
                }
                temp.webViewClient = object : WebViewClient() {
                    override fun shouldOverrideUrlLoading(v: WebView, request: WebResourceRequest): Boolean {
                        handlePopup(request.url.toString())
                        return true
                    }

                    override fun onPageStarted(v: WebView, url: String, favicon: Bitmap?) {
                        handlePopup(url)
                    }
                }
                transport.webView = temp
                resultMsg.sendToTarget()
                return true
            }

            override fun onJsAlert(view: WebView, url: String?, message: String?, result: JsResult): Boolean {
                if (!settingsProvider().blockDialogs) return false
                result.cancel()
                return true
            }

            override fun onJsConfirm(view: WebView, url: String?, message: String?, result: JsResult): Boolean {
                if (!settingsProvider().blockDialogs) return false
                result.cancel()
                return true
            }

            override fun onJsBeforeUnload(view: WebView, url: String?, message: String?, result: JsResult): Boolean {
                if (!settingsProvider().suppressLeavePrompt) return false
                result.confirm()
                return true
            }

            override fun onPermissionRequest(request: PermissionRequest) {
                if (settingsProvider().blockPermissionPrompts) request.deny() else super.onPermissionRequest(request)
            }

            override fun onGeolocationPermissionsShowPrompt(
                origin: String,
                callback: GeolocationPermissions.Callback,
            ) {
                callback.invoke(origin, false, false)
            }
        }
    }
    return webView
}
