package com.nuvio.app.features.webbrowser

import androidx.compose.runtime.Composable
import kotlinx.coroutines.flow.MutableSharedFlow

/** A video address found by the browser, ready to be handed to the Nuvio player. */
data class WebBrowserPlayRequest(
    val url: String,
    val title: String,
    val headers: Map<String, String>,
    val pageUrl: String,
)

/**
 * Lets the settings list ask the app shell to open the browser without
 * threading another callback through every settings composable.
 */
object WebBrowserNavigator {
    val openRequests = MutableSharedFlow<Unit>(extraBufferCapacity = 1)

    fun open() {
        openRequests.tryEmit(Unit)
    }
}

/** The in-app browser is only built for Android for now. */
expect fun isWebBrowserSupported(): Boolean

@Composable
expect fun WebBrowserScreen(
    onBack: () -> Unit,
    onPlayInNuvio: (WebBrowserPlayRequest) -> Unit,
)
