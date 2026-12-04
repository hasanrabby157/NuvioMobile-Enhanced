package com.nuvio.app.features.webbrowser

import android.content.Context
import android.content.SharedPreferences
import org.json.JSONArray
import org.json.JSONObject

internal data class SavedWebApp(val name: String, val url: String)

internal enum class RedirectMode { Block, Ask, Allow }

internal data class WebBrowserSettings(
    val redirectMode: RedirectMode = RedirectMode.Block,
    val askBeforePopups: Boolean = true,
    val adBlock: Boolean = true,
    val hideAdPlaceholders: Boolean = true,
    val blockDialogs: Boolean = true,
    val blockPermissionPrompts: Boolean = true,
    val suppressLeavePrompt: Boolean = true,
    val mediaSniffer: Boolean = true,
    val showPlayInNuvio: Boolean = true,
    val desktopUserAgent: Boolean = false,
)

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
            redirectMode = RedirectMode.entries.getOrNull(prefs.getInt("redirect_mode", 0)) ?: RedirectMode.Block,
            askBeforePopups = prefs.getBoolean("ask_popups", defaults.askBeforePopups),
            adBlock = prefs.getBoolean("ad_block", defaults.adBlock),
            hideAdPlaceholders = prefs.getBoolean("hide_ads", defaults.hideAdPlaceholders),
            blockDialogs = prefs.getBoolean("block_dialogs", defaults.blockDialogs),
            blockPermissionPrompts = prefs.getBoolean("block_permissions", defaults.blockPermissionPrompts),
            suppressLeavePrompt = prefs.getBoolean("suppress_leave", defaults.suppressLeavePrompt),
            mediaSniffer = prefs.getBoolean("sniffer", defaults.mediaSniffer),
            showPlayInNuvio = prefs.getBoolean("show_play", defaults.showPlayInNuvio),
            desktopUserAgent = prefs.getBoolean("desktop_ua", defaults.desktopUserAgent),
        )
    }

    fun saveSettings(settings: WebBrowserSettings) {
        prefs.edit()
            .putInt("redirect_mode", settings.redirectMode.ordinal)
            .putBoolean("ask_popups", settings.askBeforePopups)
            .putBoolean("ad_block", settings.adBlock)
            .putBoolean("hide_ads", settings.hideAdPlaceholders)
            .putBoolean("block_dialogs", settings.blockDialogs)
            .putBoolean("block_permissions", settings.blockPermissionPrompts)
            .putBoolean("suppress_leave", settings.suppressLeavePrompt)
            .putBoolean("sniffer", settings.mediaSniffer)
            .putBoolean("show_play", settings.showPlayInNuvio)
            .putBoolean("desktop_ua", settings.desktopUserAgent)
            .apply()
    }
}
