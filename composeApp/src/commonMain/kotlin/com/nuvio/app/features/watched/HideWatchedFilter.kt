package com.nuvio.app.features.watched

import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.nuvio.app.features.collection.FolderDetailUiState
import com.nuvio.app.features.home.HomeCatalogSettingsRepository
import com.nuvio.app.features.home.HomeUiState
import com.nuvio.app.features.home.MetaPreview
import com.nuvio.app.features.watching.application.WatchingState

/**
 * Global "Hide Watched" filter for browse and discovery surfaces.
 *
 * It deliberately uses [WatchingState.isPosterWatched], the same rule that draws the "watched"
 * badge on a poster. That rule reads the active watch source (Trakt, Simkl or local), so a title
 * is hidden only when its poster would show as watched: a movie that is marked watched, or a
 * series whose aired main-season episodes are all watched. Partially watched titles stay visible.
 *
 * Search results never go through this filter.
 */
internal fun List<MetaPreview>.withoutWatched(
    watchedKeys: Set<String>,
    fullyWatchedSeriesKeys: Set<String>,
): List<MetaPreview> {
    if (isEmpty()) return this
    val visible = filterNot { item ->
        WatchingState.isPosterWatched(
            watchedKeys = watchedKeys,
            item = item,
            fullyWatchedSeriesKeys = fullyWatchedSeriesKeys,
        )
    }
    return if (visible.size == size) this else visible
}

/** Filters Home hero items and catalog rows. Rows that become empty because of it are dropped. */
internal fun HomeUiState.withoutWatched(
    watchedKeys: Set<String>,
    fullyWatchedSeriesKeys: Set<String>,
): HomeUiState = copy(
    heroItems = heroItems.withoutWatched(watchedKeys, fullyWatchedSeriesKeys),
    sections = sections.mapNotNull { section ->
        val visible = section.items.withoutWatched(watchedKeys, fullyWatchedSeriesKeys)
        when {
            visible === section.items -> section
            visible.isEmpty() -> null
            else -> section.copy(items = visible)
        }
    },
)

/** Filters every tab of a collection folder (including the "All" tab). */
internal fun FolderDetailUiState.withoutWatched(
    watchedKeys: Set<String>,
    fullyWatchedSeriesKeys: Set<String>,
): FolderDetailUiState = copy(
    tabs = tabs.map { tab ->
        val visible = tab.items.withoutWatched(watchedKeys, fullyWatchedSeriesKeys)
        if (visible === tab.items) tab else tab.copy(items = visible)
    },
)

@Composable
internal fun rememberHideWatchedEnabled(): Boolean {
    val settings by remember {
        HomeCatalogSettingsRepository.snapshot()
        HomeCatalogSettingsRepository.uiState
    }.collectAsStateWithLifecycle()
    return settings.hideWatchedContent
}
