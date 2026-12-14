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

private val sizeTextPattern = Regex("""(\d{1,4}(?:[.,]\d{1,2})?)\s?(TiB|GiB|MiB|TB|GB|MB)\b""", RegexOption.IGNORE_CASE)
private const val MIN_TEXT_SIZE_BYTES = 50L * 1_000_000L
private const val MAX_TEXT_SIZE_BYTES = 300L * 1_000_000_000L

/**
 * File size written into a source's text, for example "💾 1.59 GB". Many torrent addons put the size
 * only in the text, not in the structured size field. Null when no plausible size is found.
 */
internal fun StreamItem.sizeFromText(): Long? {
    val text = listOfNotNull(name, title, description).joinToString("\n")
    if (text.isBlank()) return null
    val diskLine = text.lines().firstOrNull { it.contains("\uD83D\uDCBE") }
    for (source in listOfNotNull(diskLine, text)) {
        for (match in sizeTextPattern.findAll(source)) {
            val number = match.groupValues[1].replace(',', '.').toDoubleOrNull() ?: continue
            val unit = match.groupValues[2].lowercase()
            val multiplier = when {
                unit.startsWith("t") -> 1_000_000_000_000.0
                unit.startsWith("g") -> 1_000_000_000.0
                else -> 1_000_000.0
            }
            val bytes = (number * multiplier).toLong()
            if (bytes in MIN_TEXT_SIZE_BYTES..MAX_TEXT_SIZE_BYTES) return bytes
        }
    }
    return null
}
