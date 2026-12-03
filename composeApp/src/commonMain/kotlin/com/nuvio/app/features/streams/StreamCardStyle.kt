package com.nuvio.app.features.streams

/**
 * App-wide look for stream cards. Every addon and plugin stream is shown in the chosen style,
 * built from the details Nuvio can read out of the stream's name, description and file hints.
 * When nothing useful can be read, the addon's own text is shown instead.
 */
internal enum class StreamCardStyle(val id: String, val label: String, val description: String) {
    ORIGINAL("original", "Original", "Show the text exactly as each addon sends it"),
    MINIMAL("minimal", "Minimal", "One clean line, like: 1080p · WEB-DL · 7.3 GB"),
    COMPACT("compact", "Compact", "A quality headline plus one line of details"),
    DETAILED("detailed", "Detailed", "Video, audio, size, language and source, each on its own line"),
    CINEMATIC("cinematic", "Cinematic", "Bold headline with grouped video, audio and file info"),
    ;

    companion object {
        fun fromId(id: String?): StreamCardStyle = entries.firstOrNull { it.id == id } ?: ORIGINAL
    }
}

internal data class StyledStreamText(
    val title: String,
    val subtitle: String?,
)

internal fun StreamItem.withCardStyle(style: StreamCardStyle): StreamItem {
    if (style == StreamCardStyle.ORIGINAL) return this
    val text = StreamCardStyler.format(this, style) ?: return this
    return copy(name = text.title, description = text.subtitle)
}

private data class StreamFacts(
    val resolution: String?,
    val source: String?,
    val codec: String?,
    val hdr: String?,
    val bitDepth: String?,
    val audio: List<String>,
    val channels: String?,
    val size: String?,
    val languages: String?,
    val group: String?,
    val seeders: String?,
    val instant: Boolean,
    val provider: String,
) {
    val hasAnything: Boolean
        get() = resolution != null || source != null || codec != null || hdr != null ||
            audio.isNotEmpty() || size != null
}

internal object StreamCardStyler {
    private val channelsRegex = Regex("(?<![0-9.])(7\\.1|5\\.1|2\\.0)(?![0-9])")
    private val bitDepthRegex = Regex("(?i)(?<![0-9])(10|12)[ -]?bit")
    private val seedersRegex = Regex("(?i)(?:👤|seeders?:?)\\s*(\\d+)")
    private val groupRegex = Regex("-([A-Za-z0-9]{2,15})(?:\\.[A-Za-z0-9]{2,4})?\\s*$")
    private val notGroups = setOf("dl", "rip", "ray", "hd", "ma", "x", "dv", "hdr", "web", "mkv", "mp4", "avi")

    private val atmos = Regex("(?i)atmos")
    private val trueHd = Regex("(?i)true[ .-]?hd")
    private val dtsHd = Regex("(?i)dts[ .:-]?hd")
    private val dtsX = Regex("(?i)dts[ .:-]?x(?![a-z0-9])")
    private val dts = Regex("(?i)(?<![a-z])dts(?![a-z])")
    private val ddPlus = Regex("(?i)(ddp|dd\\+|e-?ac-?3)")
    private val dd = Regex("(?i)(?<![a-z])(dd|ac-?3)(?![a-z+])")
    private val aac = Regex("(?i)(?<![a-z])aac(?![a-z])")
    private val flac = Regex("(?i)(?<![a-z])flac(?![a-z])")
    private val opus = Regex("(?i)(?<![a-z])opus(?![a-z])")

    fun format(stream: StreamItem, style: StreamCardStyle): StyledStreamText? {
        val facts = read(stream)
        if (!facts.hasAnything) return null
        return when (style) {
            StreamCardStyle.ORIGINAL -> null
            StreamCardStyle.MINIMAL -> minimal(facts)
            StreamCardStyle.COMPACT -> compact(facts)
            StreamCardStyle.DETAILED -> detailed(facts)
            StreamCardStyle.CINEMATIC -> cinematic(facts)
        }
    }

    private fun read(stream: StreamItem): StreamFacts {
        val info = SmartStreamQuality.cached(stream)
        val raw = listOfNotNull(
            stream.name,
            stream.title,
            stream.description,
            stream.behaviorHints.filename,
        ).joinToString(" ")

        val audio = buildList<String> {
            if (atmos.containsMatchIn(raw)) add("Atmos")
            val main = when {
                trueHd.containsMatchIn(raw) -> "TrueHD"
                dtsX.containsMatchIn(raw) -> "DTS:X"
                dtsHd.containsMatchIn(raw) -> "DTS-HD"
                dts.containsMatchIn(raw) -> "DTS"
                ddPlus.containsMatchIn(raw) -> "DD+"
                dd.containsMatchIn(raw) -> "DD"
                flac.containsMatchIn(raw) -> "FLAC"
                opus.containsMatchIn(raw) -> "Opus"
                aac.containsMatchIn(raw) -> "AAC"
                else -> null
            }
            if (main != null) add(main)
        }

        val languages = buildList<String> {
            addAll(info.languages.codes.map { it.uppercase() })
            if (info.languages.multiAudio && isEmpty()) add("Multi")
        }.joinToString("/").ifBlank { null }

        val filename = stream.behaviorHints.filename?.trim().orEmpty()
        val group = groupRegex.find(filename)?.groupValues?.get(1)
            ?.takeIf { it.lowercase() !in notGroups && !it.all { c -> c.isDigit() } }

        return StreamFacts(
            resolution = info.resolution?.label,
            source = info.source?.label,
            codec = info.codec?.takeIf { it != SmartCodec.OTHER }?.label,
            hdr = info.hdr?.label,
            bitDepth = bitDepthRegex.find(raw)?.groupValues?.get(1)?.let { "$it-bit" },
            audio = audio,
            channels = channelsRegex.find(raw)?.groupValues?.get(1),
            size = info.sizeBytes?.let(::formatSmartSize),
            languages = languages,
            group = group,
            seeders = seedersRegex.find(raw)?.groupValues?.get(1),
            instant = info.instant == SmartInstant.YES,
            provider = if (stream.addonId == DOWNLOADED_ADDON_ID) "Downloaded" else stream.addonName,
        )
    }

    private fun List<String?>.joinDots(separator: String = " · "): String =
        filterNotNull().filter { it.isNotBlank() }.joinToString(separator)

    private fun audioLine(f: StreamFacts, separator: String = " · "): String =
        (f.audio + listOfNotNull(f.channels)).joinToString(separator)

    private fun minimal(f: StreamFacts): StyledStreamText? {
        val title = listOf(f.resolution, f.source, f.size).joinDots()
        if (title.isBlank()) return null
        return StyledStreamText(title = title + if (f.instant) " ⚡" else "", subtitle = null)
    }

    private fun compact(f: StreamFacts): StyledStreamText? {
        val head = listOf(f.resolution, f.source).joinDots(" ")
        val title = head.ifBlank { f.size ?: return null } + if (f.instant) " ⚡" else ""
        val details = listOf(
            f.codec,
            f.hdr,
            audioLine(f, " ").ifBlank { null },
            f.size.takeIf { head.isNotBlank() },
            f.languages,
        ).joinDots()
        return StyledStreamText(title = title, subtitle = details.ifBlank { null })
    }

    private fun detailed(f: StreamFacts): StyledStreamText? {
        val title = listOf(f.resolution, f.source).joinDots().ifBlank { f.size ?: return null } +
            if (f.instant) " ⚡ Instant" else ""
        val lines = listOfNotNull(
            listOf(f.codec, f.bitDepth, f.hdr).joinDots().ifBlank { null }?.let { "🎞 $it" },
            audioLine(f).ifBlank { null }?.let { "🔊 $it" },
            listOf(f.size, f.seeders?.let { "👤 $it" }).joinDots().ifBlank { null }?.let { "📦 $it" },
            f.languages?.let { "🌐 $it" },
            listOf(f.group, f.provider).joinDots().ifBlank { null }?.let { "🏷 $it" },
        )
        return StyledStreamText(title = title, subtitle = lines.joinToString("\n").ifBlank { null })
    }

    private fun cinematic(f: StreamFacts): StyledStreamText? {
        val head = listOf(f.resolution, f.source?.uppercase()).joinDots(" ")
        val title = head.ifBlank { return null }.let { (if (f.resolution == "4K") "✨ " else "🎬 ") + it }
        val lines = listOfNotNull(
            listOf(f.hdr?.let { "🔆 $it" }, f.codec?.let { "🎞 $it" }, f.bitDepth).joinDots("  ").ifBlank { null },
            audioLine(f, " • ").ifBlank { null }?.let { "🔊 $it" },
            listOf(f.size?.let { "📦 $it" }, if (f.instant) "⚡ Instant" else null, f.seeders?.let { "👤 $it" })
                .joinDots("   ").ifBlank { null },
            f.languages?.let { "🌍 $it" },
            listOf(f.group, f.provider).joinDots(" • ").ifBlank { null },
        )
        return StyledStreamText(title = title, subtitle = lines.joinToString("\n").ifBlank { null })
    }
}
