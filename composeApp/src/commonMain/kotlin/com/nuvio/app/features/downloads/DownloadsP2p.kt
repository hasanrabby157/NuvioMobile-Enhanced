package com.nuvio.app.features.downloads

import com.nuvio.app.features.p2p.P2pSettingsRepository
import com.nuvio.app.features.p2p.P2pStreamRequest
import com.nuvio.app.features.streams.StreamItem

/**
 * Torrent downloads reuse the normal download queue. A torrent source is stored as a
 * `p2p://<infoHash>?fileIdx=..&filename=..&tr=..` address instead of a web link. When the transfer
 * starts, the Android downloader asks the torrent engine for a local address and downloads from it.
 */
internal const val P2P_DOWNLOAD_SCHEME = "p2p://"

internal val DownloadItem.isP2pDownload: Boolean
    get() = sourceUrl.startsWith(P2P_DOWNLOAD_SCHEME, ignoreCase = true)

internal fun buildP2pDownloadUrl(request: P2pStreamRequest): String = buildString {
    append(P2P_DOWNLOAD_SCHEME)
    append(request.infoHash)
    val params = buildList {
        request.fileIdx?.let { add("fileIdx=$it") }
        request.filename?.takeIf { it.isNotBlank() }?.let { add("filename=${it.encodeP2pParam()}") }
        request.trackers.forEach { add("tr=${it.encodeP2pParam()}") }
    }
    if (params.isNotEmpty()) {
        append('?')
        append(params.joinToString("&"))
    }
}

internal fun parseP2pDownloadUrl(url: String): P2pStreamRequest? {
    if (!url.startsWith(P2P_DOWNLOAD_SCHEME, ignoreCase = true)) return null
    val rest = url.substring(P2P_DOWNLOAD_SCHEME.length)
    val infoHash = rest.substringBefore('?').takeIf { it.isNotBlank() } ?: return null
    var fileIdx: Int? = null
    var filename: String? = null
    val trackers = mutableListOf<String>()
    rest.substringAfter('?', "").split('&').filter { it.isNotEmpty() }.forEach { pair ->
        val key = pair.substringBefore('=')
        val value = pair.substringAfter('=', "").decodeP2pParam()
        when (key) {
            "fileIdx" -> fileIdx = value.toIntOrNull()
            "filename" -> filename = value.takeIf { it.isNotBlank() }
            "tr" -> if (value.isNotBlank()) trackers += value
        }
    }
    return P2pStreamRequest(infoHash = infoHash, fileIdx = fileIdx, filename = filename, trackers = trackers)
}

/** File extension for a torrent download, taken from the torrent's file name when known. */
internal fun p2pDownloadFileExtension(url: String): String {
    val name = parseP2pDownloadUrl(url)?.filename.orEmpty()
    val suffix = name.substringAfterLast('.', missingDelimiterValue = "").lowercase().trim()
    return if (suffix.length in 2..5 && suffix.all { it.isLetterOrDigit() }) suffix else "mkv"
}

/**
 * A `p2p://` address for this source, or null when it is not a torrent or P2P streaming is off.
 * Torrents that a debrid service can turn into a direct link are handled by that path instead.
 */
internal fun StreamItem.p2pDownloadUrlOrNull(): String? {
    val infoHash = p2pInfoHash ?: return null
    P2pSettingsRepository.ensureLoaded()
    if (!P2pSettingsRepository.isVisible || !P2pSettingsRepository.uiState.value.p2pEnabled) return null
    return buildP2pDownloadUrl(
        P2pStreamRequest(
            infoHash = infoHash,
            fileIdx = p2pFileIdx,
            filename = behaviorHints.filename,
            trackers = p2pTrackers,
        ),
    )
}

private fun String.encodeP2pParam(): String = buildString {
    for (byte in encodeToByteArray()) {
        val value = byte.toInt() and 0xFF
        val ch = value.toChar()
        if (ch.isLetterOrDigit() && value < 128 || ch in "-._~") {
            append(ch)
        } else {
            append('%')
            append("0123456789ABCDEF"[value shr 4])
            append("0123456789ABCDEF"[value and 0x0F])
        }
    }
}

private fun String.decodeP2pParam(): String {
    val bytes = ArrayList<Byte>(length)
    var i = 0
    while (i < length) {
        val c = this[i]
        if (c == '%' && i + 2 < length) {
            val hex = substring(i + 1, i + 3).toIntOrNull(16)
            if (hex != null) {
                bytes += hex.toByte()
                i += 3
                continue
            }
        }
        bytes += c.toString().encodeToByteArray().toList()
        i++
    }
    return bytes.toByteArray().decodeToString()
}
