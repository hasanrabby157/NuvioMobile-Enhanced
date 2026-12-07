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
import android.webkit.ConsoleMessage
import android.webkit.WebResourceError
import androidx.webkit.ScriptHandler
import androidx.webkit.UserAgentMetadata
import androidx.webkit.WebSettingsCompat
import androidx.webkit.WebViewCompat
import androidx.webkit.WebViewFeature
import com.nuvio.app.core.logging.InAppLogger
import java.io.ByteArrayInputStream

internal const val ChromeMobileUserAgent =
    "Mozilla/5.0 (Linux; Android 14; Pixel 8) AppleWebKit/537.36 (KHTML, like Gecko) " +
        "Chrome/124.0.0.0 Mobile Safari/537.36"
internal const val ChromeDesktopUserAgent =
    "Mozilla/5.0 (X11; Linux x86_64) AppleWebKit/537.36 (KHTML, like Gecko) " +
        "Chrome/124.0.0.0 Safari/537.36"

/** Major version of the Chrome engine inside this phone's Android System WebView. */
private fun installedChromeMajor(context: Context): String =
    runCatching {
        WebViewCompat.getCurrentWebViewPackage(context)?.versionName?.substringBefore('.')
    }.getOrNull()?.takeIf { it.isNotBlank() && it.all(Char::isDigit) } ?: "124"

internal const val IphoneSafariUserAgent =
    "Mozilla/5.0 (iPhone; CPU iPhone OS 17_5 like Mac OS X) AppleWebKit/605.1.15 (KHTML, like Gecko) " +
        "Version/17.5 Mobile/15E148 Safari/604.1"

/**
 * Chrome Mobile: the phone's own WebView identity with the "wv" and "Version/4.0" markers removed.
 * Also: desktop Chrome, iPhone Safari, or a custom string.
 */
internal fun applyChromeIdentity(webView: WebView, preset: String, custom: String) {
    val desktop = preset == "desktop"
    val major = installedChromeMajor(webView.context)
    webView.settings.userAgentString = when {
        desktop -> ChromeDesktopUserAgent.replace("Chrome/124.0.0.0", "Chrome/$major.0.0.0")
        preset == "iphone" -> IphoneSafariUserAgent
        preset == "custom" && custom.isNotBlank() -> custom.trim()
        else -> WebSettings.getDefaultUserAgent(webView.context)
            .replace("; wv", "")
            .replace(" Version/4.0", "")
    }
    if (preset == "iphone" || (preset == "custom" && custom.isNotBlank())) return
    runCatching {
        if (WebViewFeature.isFeatureSupported(WebViewFeature.USER_AGENT_METADATA)) {
            val full = "$major.0.0.0"
            val brands = if (desktop) {
                listOf(
                    UserAgentMetadata.BrandVersion.Builder()
                        .setBrand("Not)A;Brand").setMajorVersion("99").setFullVersion("99.0.0.0").build(),
                    UserAgentMetadata.BrandVersion.Builder()
                        .setBrand("Google Chrome").setMajorVersion(major).setFullVersion(full).build(),
                    UserAgentMetadata.BrandVersion.Builder()
                        .setBrand("Chromium").setMajorVersion(major).setFullVersion(full).build(),
                )
            } else {
                listOf(
                    UserAgentMetadata.BrandVersion.Builder()
                        .setBrand("Chromium").setMajorVersion(major).setFullVersion(full).build(),
                    UserAgentMetadata.BrandVersion.Builder()
                        .setBrand("Not.A/Brand").setMajorVersion("24").setFullVersion("24.0.0.0").build(),
                    UserAgentMetadata.BrandVersion.Builder()
                        .setBrand("Android WebView").setMajorVersion(major).setFullVersion(full).build(),
                )
            }
            val metadata = UserAgentMetadata.Builder()
                .setBrandVersionList(brands)
                .setFullVersion(full)
                .setPlatform(if (desktop) "Linux" else "Android")
                .setPlatformVersion(if (desktop) "6.5.0" else "")
                .setMobile(!desktop)
                .setModel("")
                .build()
            WebSettingsCompat.setUserAgentMetadata(webView.settings, metadata)
        }
    }
}

/** (Re)registers the scripts that run before the page's own scripts, following the layout lab switches. */
@Suppress("UNCHECKED_CAST")
internal fun applyDocumentStartScripts(webView: WebView, settings: WebBrowserSettings) {
    runCatching {
        (webView.tag as? List<ScriptHandler>)?.forEach { it.remove() }
        val handlers = mutableListOf<ScriptHandler>()
        if (WebViewFeature.isFeatureSupported(WebViewFeature.DOCUMENT_START_SCRIPT)) {
            if (settings.labChromeStub) {
                handlers += WebViewCompat.addDocumentStartJavaScript(webView, WebBrowserBlocking.documentStartScript, setOf("*"))
            }
            if (settings.labMediaHook) {
                handlers += WebViewCompat.addDocumentStartJavaScript(webView, WebBrowserBlocking.mediaHookScript, setOf("*"))
            }
        }
        webView.tag = handlers
    }
}

/** Applies every setting that can change while the page is open. The caller reloads afterwards. */
internal fun applyLiveSettings(webView: WebView, settings: WebBrowserSettings) {
    webView.settings.loadWithOverviewMode = settings.labOverview
    webView.settings.mediaPlaybackRequiresUserGesture = !settings.labAutoplayNoGesture
    webView.settings.setSupportMultipleWindows(settings.labMultiWindow)
    webView.setInitialScale(settings.pageZoomPercent)
    applyChromeIdentity(webView, settings.uaPreset, settings.customUserAgent)
    applyDocumentStartScripts(webView, settings)
}

/** What the WebView reports back to the Compose screen. All callbacks run on the main thread. */
internal class WebBrowserCallbacks(
    val onPageChanged: (url: String, title: String?) -> Unit,
    val onProgress: (Int) -> Unit,
    val onMediaFound: (String) -> Unit,
    val onPageStarted: () -> Unit,
    val onBlocked: (host: String) -> Unit,
    val onShowCustomView: (View, WebChromeClient.CustomViewCallback) -> Unit,
    val onHideCustomView: () -> Unit,
)

private val mainHandler = Handler(Looper.getMainLooper())

@Volatile
private var filterPageUrl: String? = null

private var logBudget = 0

private fun shortUrl(url: String): String {
    val host = WebBrowserBlocking.hostOf(url) ?: return url.take(100)
    val rest = url.substringAfter(host, "").substringBefore('#')
    return (host + rest).take(120)
}

private fun logPage(message: String) {
    if (logBudget <= 0) return
    logBudget -= 1
    InAppLogger.info("WebBrowser", message)
}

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

    /** Decide what to do with a navigation the page started. Returns true when it is blocked here. */
    fun gateNavigation(url: String, mainFrame: Boolean, userInitiated: Boolean, isRedirect: Boolean): Boolean {
        val settings = settingsProvider()
        val host = WebBrowserBlocking.hostOf(url) ?: url.substringBefore(':')
        if (settings.adBlockFor(webView.url) && WebBrowserBlocking.isAdHost(url)) {
            callbacks.onBlocked(host)
            return true
        }
        val isWeb = url.startsWith("http://", true) || url.startsWith("https://", true)
        val isInternal = listOf("about:", "data:", "blob:", "javascript:").any { url.startsWith(it, true) }
        if (isInternal) return false
        if (!isWeb) {
            // App hand-offs such as intent:// or market:// never open another app unless redirects are allowed.
            if (settings.redirectsAllowedFor(webView.url) && userInitiated) openExternally(url) else callbacks.onBlocked(host)
            return true
        }
        if (!mainFrame || isRedirect || settings.redirectsAllowedFor(webView.url)) return false
        val current = webView.url ?: return false
        if (WebBrowserBlocking.isSameSite(url, current)) return false
        // A different site taking over the page, even right after a tap, is an ad hijack.
        callbacks.onBlocked(host)
        return true
    }

    webView = WebView(context)
    webView.apply {
        settings.javaScriptEnabled = true
        settings.domStorageEnabled = true
        settings.javaScriptCanOpenWindowsAutomatically = false
        settings.mixedContentMode = WebSettings.MIXED_CONTENT_COMPATIBILITY_MODE
        settings.useWideViewPort = true
        settings.textZoom = 100
        settings.setSupportZoom(true)
        settings.builtInZoomControls = true
        settings.displayZoomControls = false
        runCatching {
            // Do not tell sites this is an app: many hide images and players from "X-Requested-With" clients.
            if (WebViewFeature.isFeatureSupported(WebViewFeature.REQUESTED_WITH_HEADER_ALLOW_LIST)) {
                WebSettingsCompat.setRequestedWithHeaderOriginAllowList(settings, emptySet())
            }
        }
        applyLiveSettings(this, settingsProvider())
        CookieManager.getInstance().setAcceptCookie(true)
        CookieManager.getInstance().setAcceptThirdPartyCookies(this, true)

        setOnTouchListener { _, event ->
            if (event.actionMasked == MotionEvent.ACTION_DOWN || event.actionMasked == MotionEvent.ACTION_UP) {
                lastTouchMs = System.currentTimeMillis()
            }
            false
        }

        addJavascriptInterface(
            MediaBridge { url ->
                if (settingsProvider().mediaSniffer) mainHandler.post { callbacks.onMediaFound(url) }
            },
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
                if (settings.adBlockFor(filterPageUrl) &&
                    (WebBrowserBlocking.isAdHost(url) || WebBrowserBlocking.looksLikeAd(url, filterPageUrl))
                ) {
                    mainHandler.post {
                        logPage("blocked ad request " + shortUrl(url))
                        callbacks.onBlocked(WebBrowserBlocking.hostOf(url) ?: url)
                    }
                    return WebResourceResponse("text/plain", "utf-8", ByteArrayInputStream(ByteArray(0)))
                }
                if (settings.mediaSniffer && WebBrowserBlocking.isMediaUrl(url)) {
                    mainHandler.post { callbacks.onMediaFound(url) }
                }
                return null
            }

            override fun onReceivedHttpError(
                view: WebView,
                request: WebResourceRequest,
                errorResponse: WebResourceResponse,
            ) {
                if (errorResponse.statusCode >= 400) {
                    val kind = if (request.isForMainFrame) "page" else "resource"
                    logPage("HTTP " + errorResponse.statusCode + " " + kind + " " + shortUrl(request.url.toString()))
                }
            }

            override fun onReceivedError(view: WebView, request: WebResourceRequest, error: WebResourceError) {
                logPage(
                    "load error " + error.errorCode + " " + error.description + " " +
                        shortUrl(request.url.toString()),
                )
            }

            override fun onPageStarted(view: WebView, url: String, favicon: Bitmap?) {
                filterPageUrl = url
                logBudget = 60
                callbacks.onPageStarted()
                callbacks.onPageChanged(url, view.title)
                val settings = settingsProvider()
                if (settings.hideAdPlaceholders) view.evaluateJavascript(WebBrowserBlocking.overlayKillerScript, null)
                if (settings.mediaSniffer) view.evaluateJavascript(WebBrowserBlocking.mediaHookScript, null)
            }

            override fun onPageFinished(view: WebView, url: String) {
                callbacks.onPageChanged(url, view.title)
                val settings = settingsProvider()
                if (settings.hideAdPlaceholders && settings.adBlockFor(url)) {
                    view.evaluateJavascript(WebBrowserBlocking.hideAdsScript, null)
                    view.evaluateJavascript(WebBrowserBlocking.overlayKillerScript, null)
                }
                if (settings.mediaSniffer) view.evaluateJavascript(WebBrowserBlocking.mediaHookScript, null)
                // Layout probe: compares the page's 100vh/100% heights with the real view size.
                mainHandler.postDelayed({
                    view.evaluateJavascript(WebBrowserBlocking.layoutProbeScript) { result ->
                        InAppLogger.info(
                            "WebBrowser",
                            "layout probe " + result + " view=" + view.width + "x" + view.height,
                        )
                    }
                }, 1500L)
            }
        }

        webChromeClient = object : WebChromeClient() {
            override fun onConsoleMessage(message: ConsoleMessage): Boolean {
                if (message.messageLevel() == ConsoleMessage.MessageLevel.ERROR) {
                    logPage("page script error: " + message.message().take(420))
                }
                return true
            }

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
                        val adHost = settings.adBlockFor(webView.url) && WebBrowserBlocking.isAdHost(url)
                        val sameSite = WebBrowserBlocking.isSameSite(url, webView.url)
                        when {
                            adHost -> callbacks.onBlocked(WebBrowserBlocking.hostOf(url) ?: url)
                            sameSite || settings.redirectsAllowedFor(webView.url) -> webView.loadUrl(url)
                            else -> callbacks.onBlocked(WebBrowserBlocking.hostOf(url) ?: url)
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
