package com.nuvio.app.features.webbrowser

import androidx.compose.runtime.Composable

actual fun isWebBrowserSupported(): Boolean = false

@Composable
actual fun WebBrowserScreen(
    onBack: () -> Unit,
    onPlayInNuvio: (WebBrowserPlayRequest) -> Unit,
) = Unit
