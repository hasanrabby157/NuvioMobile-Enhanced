package com.nuvio.app.features.downloads

import com.nuvio.app.features.debrid.DebridStreamFacts
import com.nuvio.app.features.debrid.DebridStreamMetadata
import com.nuvio.app.features.debrid.DebridStreamPreferences
import com.nuvio.app.features.streams.StreamItem
import com.nuvio.app.features.streams.StreamSourcePrefillSelector
import kotlin.math.abs

/** How well an episode's source matches the one the user picked for another episode. */
enum class SourceMatchStatus {
    /** Same addon, same quality details and the same kind of release. */
    Exact,

    /** No exact twin, so the closest file in the same addon was used. */
    Similar,

    /** Nothing close was found, so the automatic pick was kept. */
    NoMatch,
}

internal data class SourceMatch(val stream: StreamItem, val status: SourceMatchStatus)

private val sizeToken = Regex("""\d+(?:[.,]\d+)?\s?(?:gib|mib|tib|gb|mb|tb)""", RegexOption.IGNORE_CASE)
private val episodeToken = Regex("""\bs\d{1,2}\s?e\d{1,3}\b|\be\d{1,3}\b""", RegexOption.IGNORE_CASE)
private val spaces = Regex("""\s+""")

/** A source's label with file size and episode numbers removed, so releases from different episodes compare equal. */
private fun StreamItem.matchKey(): String =
    streamLabel.lowercase()
        .replace(sizeToken, " ")
        .replace(episodeToken, " ")
        .replace(spaces, " ")
        .trim()

private class Scored(val stream: StreamItem, val facts: DebridStreamFacts, val size: Long?)

/**
 * Finds the source in [candidates] that best matches [preferred], which the user picked for
 * another episode. Tries an exact twin first, then the closest file in the same addon.
 */
internal fun findSourceMatch(
    candidates: List<StreamItem>,
    preferred: StreamItem,
    preferredFacts: DebridStreamFacts,
    preferredSize: Long?,
): SourceMatch? {
    val sameAddon = candidates
        .filter { it.addonId == preferred.addonId && StreamSourcePrefillSelector.canDownload(it) }
        .map { Scored(it, DebridStreamMetadata.facts(it, DebridStreamPreferences()), StreamSourcePrefillSelector.sizeBytes(it)) }
    if (sameAddon.isEmpty()) return null

    fun closest(list: List<Scored>): Scored =
        if (preferredSize == null) {
            list.first()
        } else {
            list.minByOrNull { abs((it.size ?: (Long.MAX_VALUE / 4)) - preferredSize) } ?: list.first()
        }

    val preferredGroup = preferred.behaviorHints.bingeGroup?.takeIf { it.isNotBlank() }
    if (preferredGroup != null) {
        val sameGroup = sameAddon.filter { it.stream.behaviorHints.bingeGroup == preferredGroup }
        if (sameGroup.isNotEmpty()) return SourceMatch(closest(sameGroup).stream, SourceMatchStatus.Exact)
    }

    val preferredKey = preferred.matchKey()
    val exact = sameAddon.filter {
        val f = it.facts
        f.resolution == preferredFacts.resolution &&
            f.quality == preferredFacts.quality &&
            f.encode == preferredFacts.encode &&
            f.releaseGroup.equals(preferredFacts.releaseGroup, ignoreCase = true) &&
            f.visualTags.toSet() == preferredFacts.visualTags.toSet() &&
            it.stream.matchKey() == preferredKey
    }
    if (exact.isNotEmpty()) return SourceMatch(closest(exact).stream, SourceMatchStatus.Exact)

    val sameQuality = sameAddon.filter {
        it.facts.resolution == preferredFacts.resolution &&
            it.facts.quality == preferredFacts.quality &&
            it.facts.encode == preferredFacts.encode
    }
    if (sameQuality.isNotEmpty()) return SourceMatch(closest(sameQuality).stream, SourceMatchStatus.Similar)

    val sameResolution = sameAddon.filter { it.facts.resolution == preferredFacts.resolution }
    if (sameResolution.isNotEmpty()) return SourceMatch(closest(sameResolution).stream, SourceMatchStatus.Similar)

    return null
}
