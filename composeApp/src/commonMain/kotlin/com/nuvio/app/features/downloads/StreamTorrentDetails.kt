package com.nuvio.app.features.downloads

import com.nuvio.app.features.streams.StreamItem

private val seedPatterns = listOf(
    Regex("""👤\s*(\d{1,7})"""),
    Regex("""seed(?:er)?s?\s*[:=\-]?\s*(\d{1,7})""", RegexOption.IGNORE_CASE),
    Regex("""(\d{1,7})\s*seed(?:er)?s?\b""", RegexOption.IGNORE_CASE),
    Regex("""\bS\s*:\s*(\d{1,7})\b"""),
)

/**
 * Seed count written into a torrent source's text by its addon, for example "👤 123".
 * Null when the addon does not include one.
 */
internal fun StreamItem.seedCount(): Int? {
    val text = listOfNotNull(name, title, description).joinToString("\n")
    if (text.isBlank()) return null
    for (pattern in seedPatterns) {
        pattern.find(text)?.groupValues?.getOrNull(1)?.toIntOrNull()?.let { return it }
    }
    return null
}

/** The file name an addon reports for this source, when it reports one. */
internal fun StreamItem.sourceFileName(): String? =
    behaviorHints.filename?.trim()?.takeIf { it.isNotEmpty() }

internal fun StreamItem.isTorrentSource(): Boolean = infoHash != null || p2pInfoHash != null
