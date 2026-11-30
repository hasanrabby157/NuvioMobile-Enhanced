package com.nuvio.app.features.downloads

import com.nuvio.app.features.p2p.P2pSettingsRepository
import com.nuvio.app.features.p2p.P2pStreamRequest
import com.nuvio.app.features.p2p.P2pStreamingEngine
import com.nuvio.app.features.p2p.P2pStreamingException
import com.nuvio.app.features.p2p.P2pStreamingState
import java.io.IOException

/**
 * One torrent download's use of the torrent engine. The engine serves a single stream, so this
 * refuses to start while another stream is playing, and only stops the stream it started itself.
 */
internal class P2pDownloadSession {
    private var localUrl: String? = null

    suspend fun start(request: P2pStreamRequest): String {
        P2pSettingsRepository.ensureLoaded()
        if (!P2pSettingsRepository.uiState.value.p2pEnabled) {
            throw IOException("Turn on P2P streaming in Settings to download torrents.")
        }
        when (P2pStreamingEngine.state.value) {
            is P2pStreamingState.Connecting,
            is P2pStreamingState.Streaming,
            -> throw IOException("The torrent engine is busy with playback. Stop playback, then retry.")
            else -> Unit
        }
        val url = try {
            P2pStreamingEngine.startStream(request)
        } catch (error: P2pStreamingException) {
            throw IOException(error.message ?: "Could not start the torrent.", error)
        }
        localUrl = url
        return url
    }

    /** Stops the engine stream only if it is still the one this download started. */
    fun stop() {
        val url = localUrl ?: return
        localUrl = null
        val state = P2pStreamingEngine.state.value
        if (state is P2pStreamingState.Streaming && state.localUrl == url) {
            P2pStreamingEngine.stopStream()
        }
    }
}
