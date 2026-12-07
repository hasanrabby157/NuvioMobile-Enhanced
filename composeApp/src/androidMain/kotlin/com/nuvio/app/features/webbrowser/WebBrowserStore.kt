package com.nuvio.app.features.webbrowser

import android.content.Context
import android.content.SharedPreferences
import org.json.JSONArray
import org.json.JSONObject

internal data class SavedWebApp(val name: String, val url: String)

internal data class WebBrowserSettings(
    val allowRedirects: Boolean = false,
    val adBlock: Boolean = true,
    val hideAdPlaceholders: Boolean = true,
    val blockDialogs: Boolean = true,
    val blockPermissionPrompts: Boolean = true,
    val suppressLeavePrompt: Boolean = true,
    val mediaSniffer: Boolean = true,
    val showPlayInNuvio: Boolean = true,
    /** "chrome" (Chrome Mobile), "desktop", "iphone" or "custom". */
    val uaPreset: String = "chrome",
    val customUserAgent: String = "",
    /** What to do when a video is detected: "off", "ask" or "best". */
    val autoPlay: String = "off",
    /** Sites (site keys) where ad blocking is switched off. */
    val adBlockOffSites: Set<String> = emptySet(),
    /** Sites (site keys) that may open links and popups on their own. */
    val allowedSites: Set<String> = emptySet(),
    /** 0 means automatic; otherwise the page is shown at this percent so wide pages fit. */
    val pageZoomPercent: Int = 0,
    // Layout lab: switches used to find what breaks a page layout.
    val labOverview: Boolean = false,
    val labChromeStub: Boolean = true,
    val labMediaHook: Boolean = true,
    val labMultiWindow: Boolean = true,
    val labAutoplayNoGesture: Boolean = false,
) {
    private fun keyOf(url: String?): String? =
        url?.let { WebBrowserBlocking.siteKey(WebBrowserBlocking.hostOf(it)) }

    fun adBlockFor(pageUrl: String?): Boolean = adBlock && keyOf(pageUrl) !in adBlockOffSites

    fun redirectsAllowedFor(pageUrl: String?): Boolean = allowRedirects || keyOf(pageUrl) in allowedSites
}

internal class WebBrowserStore(context: Context) {
    private val prefs: SharedPreferences =
        context.applicationContext.getSharedPreferences("nuvio_web_browser", Context.MODE_PRIVATE)

    fun loadApps(): List<SavedWebApp> {
        val raw = prefs.getString("apps", null) ?: return emptyList()
        return runCatching {
            val array = JSONArray(raw)
            (0 until array.length()).mapNotNull { index ->
                val item = array.optJSONObject(index) ?: return@mapNotNull null
                val url = item.optString("url")
                if (url.isBlank()) null else SavedWebApp(item.optString("name").ifBlank { url }, url)
            }
        }.getOrDefault(emptyList())
    }

    fun saveApps(apps: List<SavedWebApp>) {
        val array = JSONArray()
        apps.forEach { app -> array.put(JSONObject().put("name", app.name).put("url", app.url)) }
        prefs.edit().putString("apps", array.toString()).apply()
    }

    fun loadSettings(): WebBrowserSettings {
        val defaults = WebBrowserSettings()
        return WebBrowserSettings(
            allowRedirects = prefs.getBoolean("allow_redirects", defaults.allowRedirects),
            adBlock = prefs.getBoolean("ad_block", defaults.adBlock),
            hideAdPlaceholders = prefs.getBoolean("hide_ads", defaults.hideAdPlaceholders),
            blockDialogs = prefs.getBoolean("block_dialogs", defaults.blockDialogs),
            blockPermissionPrompts = prefs.getBoolean("block_permissions", defaults.blockPermissionPrompts),
            suppressLeavePrompt = prefs.getBoolean("suppress_leave", defaults.suppressLeavePrompt),
            mediaSniffer = prefs.getBoolean("sniffer", defaults.mediaSniffer),
            showPlayInNuvio = prefs.getBoolean("show_play", defaults.showPlayInNuvio),
            uaPreset = prefs.getString("ua_preset", null)
                ?: if (prefs.getBoolean("desktop_ua", false)) "desktop" else defaults.uaPreset,
            customUserAgent = prefs.getString("custom_ua", defaults.customUserAgent) ?: "",
            autoPlay = prefs.getString("auto_play", defaults.autoPlay) ?: defaults.autoPlay,
            adBlockOffSites = prefs.getStringSet("adblock_off_sites", emptySet())?.toSet() ?: emptySet(),
            allowedSites = prefs.getStringSet("allowed_sites", emptySet())?.toSet() ?: emptySet(),
            pageZoomPercent = prefs.getInt("page_zoom", defaults.pageZoomPercent),
            labOverview = prefs.getBoolean("lab_overview", defaults.labOverview),
            labChromeStub = prefs.getBoolean("lab_chrome_stub", defaults.labChromeStub),
            labMediaHook = prefs.getBoolean("lab_media_hook", defaults.labMediaHook),
            labMultiWindow = prefs.getBoolean("lab_multi_window", defaults.labMultiWindow),
            labAutoplayNoGesture = prefs.getBoolean("lab_autoplay", defaults.labAutoplayNoGesture),
        )
    }

    fun saveSettings(settings: WebBrowserSettings) {
        prefs.edit()
            .putBoolean("allow_redirects", settings.allowRedirects)
            .putBoolean("ad_block", settings.adBlock)
            .putBoolean("hide_ads", settings.hideAdPlaceholders)
            .putBoolean("block_dialogs", settings.blockDialogs)
            .putBoolean("block_permissions", settings.blockPermissionPrompts)
            .putBoolean("suppress_leave", settings.suppressLeavePrompt)
            .putBoolean("sniffer", settings.mediaSniffer)
            .putBoolean("show_play", settings.showPlayInNuvio)
            .putString("ua_preset", settings.uaPreset)
            .putString("custom_ua", settings.customUserAgent)
            .putString("auto_play", settings.autoPlay)
            .putStringSet("adblock_off_sites", settings.adBlockOffSites.toSet())
            .putStringSet("allowed_sites", settings.allowedSites.toSet())
            .putInt("page_zoom", settings.pageZoomPercent)
            .putBoolean("lab_overview", settings.labOverview)
            .putBoolean("lab_chrome_stub", settings.labChromeStub)
            .putBoolean("lab_media_hook", settings.labMediaHook)
            .putBoolean("lab_multi_window", settings.labMultiWindow)
            .putBoolean("lab_autoplay", settings.labAutoplayNoGesture)
            .apply()
    }
}
