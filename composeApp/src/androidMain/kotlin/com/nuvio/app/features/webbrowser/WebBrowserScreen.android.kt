package com.nuvio.app.features.webbrowser

import android.app.Activity
import android.content.Context
import android.content.ContextWrapper
import android.content.Intent
import android.content.pm.ActivityInfo
import android.net.Uri
import android.view.View
import android.view.ViewGroup
import android.widget.Toast
import android.webkit.CookieManager
import android.webkit.WebChromeClient
import android.widget.FrameLayout
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.MoreVert
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import com.nuvio.app.core.ui.PlatformBackHandler
import java.net.URI

actual fun isWebBrowserSupported(): Boolean = true

private fun Context.findActivity(): Activity? {
    var current: Context? = this
    while (current is ContextWrapper) {
        if (current is Activity) return current
        current = current.baseContext
    }
    return null
}

private fun normalizeInput(raw: String): String? {
    val text = raw.trim()
    return when {
        text.isEmpty() -> null
        text.startsWith("http://", true) || text.startsWith("https://", true) -> text
        !text.contains(' ') && text.contains('.') -> "https://$text"
        else -> "https://www.google.com/search?q=" + Uri.encode(text)
    }
}

private fun displayHost(url: String): String =
    WebBrowserBlocking.hostOf(url)?.removePrefix("www.") ?: url

@Composable
actual fun WebBrowserScreen(
    onBack: () -> Unit,
    onPlayInNuvio: (WebBrowserPlayRequest) -> Unit,
) {
    val context = LocalContext.current
    val store = remember { WebBrowserStore(context) }
    var apps by remember { mutableStateOf(store.loadApps()) }
    var settings by remember { mutableStateOf(store.loadSettings()) }
    var openUrl by rememberSaveable { mutableStateOf<String?>(null) }
    var showSettings by remember { mutableStateOf(false) }
    var showAdd by remember { mutableStateOf(false) }

    Surface(modifier = Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
        val currentUrl = openUrl
        if (currentUrl == null) {
            PlatformBackHandler(enabled = true, onBack = onBack)
            BrowserHomePage(
                apps = apps,
                onBack = onBack,
                onOpen = { openUrl = it },
                onAddClick = { showAdd = true },
                onSettingsClick = { showSettings = true },
                onRemove = { app ->
                    apps = apps.filterNot { it == app }
                    store.saveApps(apps)
                },
            )
        } else {
            BrowserPage(
                startUrl = currentUrl,
                settings = settings,
                onClose = { openUrl = null },
                onOpenSettings = { showSettings = true },
                onPlayInNuvio = onPlayInNuvio,
            )
        }
        if (showSettings) {
            BrowserSettingsDialog(
                settings = settings,
                onChange = {
                    settings = it
                    store.saveSettings(it)
                },
                onDismiss = { showSettings = false },
            )
        }
        if (showAdd) {
            AddWebAppDialog(
                onAdd = { name, url ->
                    apps = apps + SavedWebApp(name, url)
                    store.saveApps(apps)
                    showAdd = false
                },
                onDismiss = { showAdd = false },
            )
        }
    }
}

@Composable
private fun BrowserHomePage(
    apps: List<SavedWebApp>,
    onBack: () -> Unit,
    onOpen: (String) -> Unit,
    onAddClick: () -> Unit,
    onSettingsClick: () -> Unit,
    onRemove: (SavedWebApp) -> Unit,
) {
    var query by remember { mutableStateOf("") }
    var toRemove by remember { mutableStateOf<SavedWebApp?>(null) }
    val go: () -> Unit = { normalizeInput(query)?.let(onOpen) }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .statusBarsPadding()
            .padding(horizontal = 16.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            IconButton(onClick = onBack) {
                Icon(Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = "Back")
            }
            Text(
                text = "Web Browser",
                style = MaterialTheme.typography.headlineSmall,
                fontWeight = FontWeight.Bold,
                modifier = Modifier.weight(1f),
            )
            IconButton(onClick = onAddClick) { Icon(Icons.Rounded.Add, contentDescription = "Add web app") }
            IconButton(onClick = onSettingsClick) { Icon(Icons.Rounded.Settings, contentDescription = "Browser settings") }
        }
        Spacer(Modifier.height(8.dp))
        OutlinedTextField(
            value = query,
            onValueChange = { query = it },
            modifier = Modifier.fillMaxWidth(),
            singleLine = true,
            placeholder = { Text("Search or enter a website") },
            trailingIcon = {
                IconButton(onClick = { go() }) { Icon(Icons.Rounded.Search, contentDescription = "Go") }
            },
            keyboardOptions = KeyboardOptions(imeAction = ImeAction.Go),
            keyboardActions = KeyboardActions(onGo = { go() }),
            shape = RoundedCornerShape(16.dp),
        )
        Spacer(Modifier.height(16.dp))
        if (apps.isEmpty()) {
            Text(
                text = "Save your streaming sites here. Popups and ads are blocked, and any video the page " +
                    "plays can be sent to the Nuvio player when you want.",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Spacer(Modifier.height(16.dp))
            Button(onClick = onAddClick) { Text("Add a web app") }
        } else {
            LazyVerticalGrid(
                columns = GridCells.Adaptive(150.dp),
                horizontalArrangement = Arrangement.spacedBy(12.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
                modifier = Modifier.fillMaxSize(),
            ) {
                items(apps) { app ->
                    WebAppCard(app = app, onClick = { onOpen(app.url) }, onRemove = { toRemove = app })
                }
            }
        }
    }

    toRemove?.let { app ->
        AlertDialog(
            onDismissRequest = { toRemove = null },
            title = { Text("Remove ${app.name}?") },
            confirmButton = {
                TextButton(onClick = {
                    onRemove(app)
                    toRemove = null
                }) { Text("Remove") }
            },
            dismissButton = { TextButton(onClick = { toRemove = null }) { Text("Cancel") } },
        )
    }
}

@Composable
private fun WebAppCard(app: SavedWebApp, onClick: () -> Unit, onRemove: () -> Unit) {
    Surface(
        shape = RoundedCornerShape(16.dp),
        color = MaterialTheme.colorScheme.surfaceVariant,
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(16.dp))
            .clickable(onClick = onClick),
    ) {
        Row(
            modifier = Modifier.padding(start = 12.dp, top = 12.dp, bottom = 12.dp, end = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Box(
                modifier = Modifier
                    .size(40.dp)
                    .clip(CircleShape)
                    .background(MaterialTheme.colorScheme.primary),
                contentAlignment = Alignment.Center,
            ) {
                Text(
                    text = app.name.firstOrNull()?.uppercase() ?: "?",
                    color = MaterialTheme.colorScheme.onPrimary,
                    fontWeight = FontWeight.Bold,
                )
            }
            Column(modifier = Modifier.weight(1f).padding(horizontal = 10.dp)) {
                Text(app.name, maxLines = 1, overflow = TextOverflow.Ellipsis, fontWeight = FontWeight.SemiBold)
                Text(
                    displayHost(app.url),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            IconButton(onClick = onRemove, modifier = Modifier.size(32.dp)) {
                Icon(Icons.Rounded.Close, contentDescription = "Remove", modifier = Modifier.size(16.dp))
            }
        }
    }
}

@Composable
private fun AddWebAppDialog(onAdd: (String, String) -> Unit, onDismiss: () -> Unit) {
    var name by remember { mutableStateOf("") }
    var url by remember { mutableStateOf("") }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Add a web app") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(
                    value = name,
                    onValueChange = { name = it },
                    singleLine = true,
                    label = { Text("Name") },
                )
                OutlinedTextField(
                    value = url,
                    onValueChange = { url = it },
                    singleLine = true,
                    label = { Text("Website address") },
                )
            }
        },
        confirmButton = {
            TextButton(
                enabled = url.isNotBlank(),
                onClick = {
                    val fixed = normalizeInput(url)
                        ?.takeIf { it.startsWith("http", true) && !it.contains("google.com/search?q=") }
                        ?: ("https://" + url.trim())
                    onAdd(name.trim().ifBlank { displayHost(fixed) }, fixed)
                },
            ) { Text("Add") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } },
    )
}

@Composable
private fun BrowserPage(
    startUrl: String,
    settings: WebBrowserSettings,
    onClose: () -> Unit,
    onOpenSettings: () -> Unit,
    onPlayInNuvio: (WebBrowserPlayRequest) -> Unit,
) {
    val context = LocalContext.current
    val latestSettings by rememberUpdatedState(settings)
    var pageUrl by remember { mutableStateOf(startUrl) }
    var pageTitle by remember { mutableStateOf<String?>(null) }
    var progress by remember { mutableIntStateOf(0) }
    val mediaUrls = remember { mutableStateListOf<String>() }
    var customView by remember { mutableStateOf<View?>(null) }
    var customCallback by remember { mutableStateOf<WebChromeClient.CustomViewCallback?>(null) }
    var lastBlockToast by remember { mutableStateOf(0L) }
    var showMediaPicker by remember { mutableStateOf(false) }
    var menuOpen by remember { mutableStateOf(false) }
    var savedOrientation by remember { mutableIntStateOf(ActivityInfo.SCREEN_ORIENTATION_UNSPECIFIED) }

    val webView = remember(startUrl) {
        createBrowserWebView(
            context = context,
            settingsProvider = { latestSettings },
            callbacks = WebBrowserCallbacks(
                onPageChanged = { url, title ->
                    if (url.isNotBlank()) pageUrl = url
                    if (!title.isNullOrBlank()) pageTitle = title
                },
                onProgress = { progress = it },
                onMediaFound = { url ->
                    if (url !in mediaUrls && mediaUrls.size < 30) mediaUrls.add(url)
                },
                onPageStarted = { mediaUrls.clear() },
                onBlocked = { host ->
                    val now = System.currentTimeMillis()
                    if (now - lastBlockToast > 2500L) {
                        lastBlockToast = now
                        Toast.makeText(context, "Blocked: $host", Toast.LENGTH_SHORT).show()
                    }
                },
                onShowCustomView = { view, callback ->
                    customView = view
                    customCallback = callback
                },
                onHideCustomView = {
                    customView = null
                    customCallback = null
                },
            ),
        )
    }

    // Start loading only once the view has a real size. Loading earlier makes the page start with a
    // 0-height viewport, which breaks vh-based layouts, posters and player controls.
    DisposableEffect(webView) {
        var started = false
        var disposed = false
        fun startLoading() {
            if (started) return
            started = true
            webView.post { if (!disposed) webView.loadUrl(startUrl) }
        }
        val layoutListener = View.OnLayoutChangeListener { _, left, top, right, bottom, _, _, _, _ ->
            if (right - left > 0 && bottom - top > 0) startLoading()
        }
        webView.addOnLayoutChangeListener(layoutListener)
        if (webView.width > 0 && webView.height > 0) startLoading()
        onDispose {
            disposed = true
            webView.removeOnLayoutChangeListener(layoutListener)
        }
    }

    // Switching the page identity (mobile or desktop) needs a reload.
    var firstUaPass by remember { mutableStateOf(true) }
    LaunchedEffect(settings.desktopUserAgent) {
        if (firstUaPass) {
            firstUaPass = false
        } else {
            applyChromeIdentity(webView, settings.desktopUserAgent)
            webView.reload()
        }
    }

    var firstZoomPass by remember { mutableStateOf(true) }
    LaunchedEffect(settings.pageZoomPercent) {
        if (firstZoomPass) {
            firstZoomPass = false
        } else {
            webView.setInitialScale(settings.pageZoomPercent)
            webView.reload()
        }
    }

    // Full screen video: hide the bars and turn landscape while a page video is full screen.
    val activity = remember(context) { context.findActivity() }
    LaunchedEffect(customView != null) {
        val window = activity?.window ?: return@LaunchedEffect
        val controller = WindowCompat.getInsetsController(window, window.decorView)
        if (customView != null) {
            savedOrientation = activity.requestedOrientation
            activity.requestedOrientation = ActivityInfo.SCREEN_ORIENTATION_SENSOR_LANDSCAPE
            controller.systemBarsBehavior = WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
            controller.hide(WindowInsetsCompat.Type.systemBars())
        } else {
            controller.show(WindowInsetsCompat.Type.systemBars())
            activity.requestedOrientation = savedOrientation
        }
    }

    DisposableEffect(webView) {
        onDispose {
            activity?.let {
                WindowCompat.getInsetsController(it.window, it.window.decorView).show(WindowInsetsCompat.Type.systemBars())
                if (customView != null) it.requestedOrientation = savedOrientation
            }
            customCallback?.onCustomViewHidden()
            webView.stopLoading()
            (webView.parent as? ViewGroup)?.removeView(webView)
            webView.destroy()
        }
    }

    PlatformBackHandler(enabled = true) {
        when {
            customView != null -> {
                customCallback?.onCustomViewHidden()
                customView = null
                customCallback = null
            }
            webView.canGoBack() -> webView.goBack()
            else -> onClose()
        }
    }

    fun play(url: String) {
        webView.evaluateJavascript(WebBrowserBlocking.pauseVideosScript, null)
        val origin = runCatching {
            URI(pageUrl).let { "${it.scheme}://${it.host}" }
        }.getOrNull()
        val cookie = CookieManager.getInstance().getCookie(url)
        val headers = buildMap {
            put("Referer", pageUrl)
            origin?.let { put("Origin", it) }
            put("User-Agent", webView.settings.userAgentString)
            if (!cookie.isNullOrBlank()) put("Cookie", cookie)
        }
        onPlayInNuvio(
            WebBrowserPlayRequest(
                url = url,
                title = pageTitle?.takeIf { it.isNotBlank() } ?: displayHost(pageUrl),
                headers = headers,
                pageUrl = pageUrl,
            ),
        )
    }

    Box(modifier = Modifier.fillMaxSize()) {
        Column(modifier = Modifier.fillMaxSize()) {
            if (customView == null) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .statusBarsPadding()
                        .height(52.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    IconButton(onClick = onClose) { Icon(Icons.Rounded.Close, contentDescription = "Close") }
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = pageTitle ?: displayHost(pageUrl),
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            style = MaterialTheme.typography.bodyMedium,
                            fontWeight = FontWeight.SemiBold,
                        )
                        Text(
                            text = displayHost(pageUrl),
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    IconButton(onClick = { if (progress in 1..99) webView.stopLoading() else webView.reload() }) {
                        Icon(
                            if (progress in 1..99) Icons.Rounded.Close else Icons.Rounded.Refresh,
                            contentDescription = "Reload",
                        )
                    }
                    Box {
                        IconButton(onClick = { menuOpen = true }) {
                            Icon(Icons.Rounded.MoreVert, contentDescription = "Menu")
                        }
                        DropdownMenu(expanded = menuOpen, onDismissRequest = { menuOpen = false }) {
                            DropdownMenuItem(
                                text = { Text("Browser settings") },
                                onClick = {
                                    menuOpen = false
                                    onOpenSettings()
                                },
                            )
                            DropdownMenuItem(
                                text = { Text("Open in external browser") },
                                onClick = {
                                    menuOpen = false
                                    runCatching {
                                        context.startActivity(
                                            Intent(Intent.ACTION_VIEW, Uri.parse(pageUrl))
                                                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
                                        )
                                    }
                                },
                            )
                        }
                    }
                }
                if (progress in 1..99) {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth(progress / 100f)
                            .height(2.dp)
                            .background(MaterialTheme.colorScheme.primary),
                    )
                } else {
                    Spacer(Modifier.height(2.dp))
                }
            }
            Box(modifier = Modifier.weight(1f).fillMaxWidth()) {
                AndroidView(factory = { webView }, modifier = Modifier.fillMaxSize())
                if (settings.showPlayInNuvio && mediaUrls.isNotEmpty() && customView == null) {
                    Button(
                        onClick = {
                            if (mediaUrls.size == 1) play(mediaUrls.first()) else showMediaPicker = true
                        },
                        modifier = Modifier
                            .align(Alignment.BottomEnd)
                            .navigationBarsPadding()
                            .padding(16.dp),
                    ) {
                        Icon(Icons.Rounded.PlayArrow, contentDescription = null)
                        Spacer(Modifier.size(6.dp))
                        Text(if (mediaUrls.size > 1) "Play in Nuvio (${mediaUrls.size})" else "Play in Nuvio")
                    }
                }
            }
        }

        val fullscreenView = customView
        if (fullscreenView != null) {
            AndroidView(
                factory = { ctx -> FrameLayout(ctx).apply { setBackgroundColor(android.graphics.Color.BLACK) } },
                update = { frame ->
                    if (frame.childCount == 0 || frame.getChildAt(0) !== fullscreenView) {
                        frame.removeAllViews()
                        (fullscreenView.parent as? ViewGroup)?.removeView(fullscreenView)
                        frame.addView(
                            fullscreenView,
                            FrameLayout.LayoutParams(
                                ViewGroup.LayoutParams.MATCH_PARENT,
                                ViewGroup.LayoutParams.MATCH_PARENT,
                            ),
                        )
                    }
                },
                modifier = Modifier.fillMaxSize().background(Color.Black),
            )
        }
    }

    if (showMediaPicker) {
        AlertDialog(
            onDismissRequest = { showMediaPicker = false },
            title = { Text("Play in Nuvio") },
            text = {
                Column(
                    modifier = Modifier.heightIn(max = 360.dp).verticalScroll(rememberScrollState()),
                    verticalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                    mediaUrls.asReversed().forEach { url ->
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(10.dp))
                                .clickable {
                                    showMediaPicker = false
                                    play(url)
                                }
                                .padding(vertical = 8.dp, horizontal = 4.dp),
                        ) {
                            Text(
                                text = WebBrowserBlocking.mediaKind(url),
                                fontWeight = FontWeight.SemiBold,
                                style = MaterialTheme.typography.bodyMedium,
                            )
                            Text(
                                text = url,
                                maxLines = 2,
                                overflow = TextOverflow.Ellipsis,
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                    }
                }
            },
            confirmButton = {},
            dismissButton = { TextButton(onClick = { showMediaPicker = false }) { Text("Cancel") } },
        )
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun BrowserSettingsDialog(
    settings: WebBrowserSettings,
    onChange: (WebBrowserSettings) -> Unit,
    onDismiss: () -> Unit,
) {
    Dialog(onDismissRequest = onDismiss, properties = DialogProperties(usePlatformDefaultWidth = false)) {
        Surface(
            shape = RoundedCornerShape(28.dp),
            color = MaterialTheme.colorScheme.surface,
            modifier = Modifier.fillMaxWidth(0.92f).heightIn(max = 640.dp),
        ) {
            Column(modifier = Modifier.padding(24.dp)) {
                Text("Browser settings", style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Bold)
                Spacer(Modifier.height(12.dp))
                Column(modifier = Modifier.weight(1f, fill = false).verticalScroll(rememberScrollState())) {
                    SettingSwitch("Allow automatic redirects to other sites", settings.allowRedirects) {
                        onChange(settings.copy(allowRedirects = it))
                    }
                    SettingSwitch("Ad blocking (known ad and popup hosts)", settings.adBlock) {
                        onChange(settings.copy(adBlock = it))
                    }
                    SettingSwitch("Hide ad placeholders and overlay popups", settings.hideAdPlaceholders) {
                        onChange(settings.copy(hideAdPlaceholders = it))
                    }
                    SettingSwitch("Block promotional alerts and confirm dialogs", settings.blockDialogs) {
                        onChange(settings.copy(blockDialogs = it))
                    }
                    SettingSwitch("Block permission prompts", settings.blockPermissionPrompts) {
                        onChange(settings.copy(blockPermissionPrompts = it))
                    }
                    SettingSwitch("Suppress \"leave site?\" prompts", settings.suppressLeavePrompt) {
                        onChange(settings.copy(suppressLeavePrompt = it))
                    }
                    SettingSwitch("Detect videos on pages", settings.mediaSniffer) {
                        onChange(settings.copy(mediaSniffer = it))
                    }
                    SettingSwitch("Show \"Play in Nuvio\" button", settings.showPlayInNuvio) {
                        onChange(settings.copy(showPlayInNuvio = it))
                    }
                    SettingSwitch("Request desktop site", settings.desktopUserAgent) {
                        onChange(settings.copy(desktopUserAgent = it))
                    }
                    Text(
                        "Page zoom (zoom out if a page does not fit the screen)",
                        style = MaterialTheme.typography.bodyLarge,
                        modifier = Modifier.padding(top = 8.dp),
                    )
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.padding(vertical = 8.dp)) {
                        listOf(0 to "Auto", 90 to "90%", 80 to "80%", 70 to "70%").forEach { (percent, label) ->
                            FilterChip(
                                selected = settings.pageZoomPercent == percent,
                                onClick = { onChange(settings.copy(pageZoomPercent = percent)) },
                                label = { Text(label) },
                            )
                        }
                    }
                }
                Spacer(Modifier.height(12.dp))
                Button(onClick = onDismiss, modifier = Modifier.fillMaxWidth()) { Text("Done") }
            }
        }
    }
}

@Composable
private fun SettingSwitch(label: String, checked: Boolean, onChecked: (Boolean) -> Unit) {
    Row(
        modifier = Modifier.fillMaxWidth().padding(vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(label, modifier = Modifier.weight(1f).padding(end = 12.dp), style = MaterialTheme.typography.bodyLarge)
        Switch(checked = checked, onCheckedChange = onChecked)
    }
}
