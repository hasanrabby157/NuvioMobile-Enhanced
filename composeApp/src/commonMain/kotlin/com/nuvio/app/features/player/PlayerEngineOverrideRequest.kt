package com.nuvio.app.features.player

import kotlin.time.TimeMark
import kotlin.time.TimeSource

/**
 * A one-shot request to play the next launched stream with a specific playback engine, such as
 * "Open with libmpv" from a source's long-press menu. The next player launch takes it; if no
 * player starts soon after, it expires so it can never apply to an unrelated playback.
 */
object PlayerEngineOverrideRequest {
    private const val EXPIRY_MS = 45_000L

    private var engine: AndroidPlaybackEngine? = null
    private var armedAt: TimeMark? = null

    fun arm(engine: AndroidPlaybackEngine) {
        this.engine = engine
        armedAt = TimeSource.Monotonic.markNow()
    }

    fun clear() {
        engine = null
        armedAt = null
    }

    /** Returns the requested engine once, or null when nothing was requested or it has expired. */
    fun consume(): AndroidPlaybackEngine? {
        val requested = engine
        val at = armedAt
        clear()
        return if (requested != null && at != null && at.elapsedNow().inWholeMilliseconds <= EXPIRY_MS) {
            requested
        } else {
            null
        }
    }
}
