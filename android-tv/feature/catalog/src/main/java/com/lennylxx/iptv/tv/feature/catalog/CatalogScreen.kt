package com.lennylxx.iptv.tv.feature.catalog

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.VisibilityOff
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import coil3.compose.AsyncImage
import coil3.request.ImageRequest
import coil3.size.Size
import com.lennylxx.iptv.tv.core.designsystem.components.AvatarBadge
import com.lennylxx.iptv.tv.core.designsystem.components.ParentalLockBadge
import com.lennylxx.iptv.tv.core.designsystem.components.TvFocusableSurface
import com.lennylxx.iptv.tv.core.designsystem.components.TvModalContainer
import com.lennylxx.iptv.tv.core.designsystem.theme.LocalIptvColors
import com.lennylxx.iptv.tv.core.designsystem.theme.LocalIptvTypography
import com.lennylxx.iptv.tv.core.domain.CatalogSort
import com.lennylxx.iptv.tv.core.domain.LostAccents
import com.lennylxx.iptv.tv.core.domain.MovieVersions
import com.lennylxx.iptv.tv.core.domain.SeriesSort
import com.lennylxx.iptv.tv.core.domain.TextSearch
import com.lennylxx.iptv.tv.core.i18n.R as I18nR
import com.lennylxx.iptv.tv.core.model.CatalogMark
import com.lennylxx.iptv.tv.core.model.CatalogMarkKind
import com.lennylxx.iptv.tv.core.model.CatalogSortField
import com.lennylxx.iptv.tv.core.model.CatalogSortPreference
import com.lennylxx.iptv.tv.core.model.Episode
import com.lennylxx.iptv.tv.core.model.ResumeEntry
import com.lennylxx.iptv.tv.core.model.ResumeKind
import com.lennylxx.iptv.tv.core.model.SeriesCategory
import com.lennylxx.iptv.tv.core.model.SeriesInfo
import com.lennylxx.iptv.tv.core.model.SeriesItem
import com.lennylxx.iptv.tv.core.model.SortDirection
import com.lennylxx.iptv.tv.core.model.TmdbCastMember
import com.lennylxx.iptv.tv.core.model.VodCategory
import com.lennylxx.iptv.tv.core.model.VodInfo
import com.lennylxx.iptv.tv.core.model.VodItem
import com.lennylxx.iptv.tv.core.model.WatchlistEntry

@Composable
private fun columnEntries(
    categories: List<Pair<String, String>>,
    counts: Map<String, Int>,
    continueCount: Int,
    watchlistCount: Int,
): List<ColumnEntryUi> {
    val entries = mutableListOf(ColumnEntryUi("all", stringResource(I18nR.string.catalog_featured)))
    if (continueCount > 0) entries += ColumnEntryUi("continue", stringResource(I18nR.string.catalog_continue_watching), continueCount)
    if (watchlistCount > 0) entries += ColumnEntryUi("watchlist", stringResource(I18nR.string.common_watchlist), watchlistCount)
    categories.forEachIndexed { index, (id, name) ->
        entries += ColumnEntryUi(id, name, counts[id], divider = index == 0)
    }
    return entries
}

private fun progressOf(entry: ResumeEntry): Float =
    if (entry.durationSecs > 0) (entry.positionSecs / entry.durationSecs).toFloat().coerceIn(0f, 1f) else 0f

/**
 * Movies, ported from `src/components/movies.ts` over the shared `CatalogBrowse`.
 */
@Composable
fun MoviesCatalogScreen(
    categories: List<VodCategory>,
    items: List<VodItem>,
    watchlist: List<WatchlistEntry>,
    marks: List<CatalogMark>,
    selectedCategoryId: String,
    sortPref: CatalogSortPreference,
    lockedVodIds: Set<String> = emptySet(),
    onSelectCategory: (String) -> Unit,
    onChangeSort: (CatalogSortPreference) -> Unit,
    onOpenMovie: (VodItem) -> Unit,
    onRevealDrawer: () -> Unit,
    modifier: Modifier = Modifier,
    rails: Map<String, List<VodItem>> = emptyMap(),
    categoryCounts: Map<String, Int> = emptyMap(),
    resumeEntries: List<ResumeEntry> = emptyList(),
    onOpenSearch: () -> Unit = {},
    holdsKeys: Boolean = true,
    imdbRatings: Map<Triple<String, String, String>, String> = emptyMap(),
) {
    val markById = remember(marks) { marks.filter { it.kind == CatalogMarkKind.VOD }.associateBy { it.itemId } }
    fun tile(vod: VodItem, progress: Float? = null, key: String = "v:${vod.streamId}") = CatalogTileUi(
        key = key, name = vod.name, poster = vod.poster, progress = progress,
        locked = vod.streamId in lockedVodIds, watched = markById[vod.streamId]?.watched == true,
        open = { onOpenMovie(vod) },
        imdbRating = imdbRatings[Triple("movie", vod.accountId, vod.streamId)],
        providerRating = vod.rating,
    )
    val continueEntries = remember(resumeEntries) {
        val seen = HashSet<String>()
        resumeEntries.filter { it.kind == ResumeKind.VOD }.sortedByDescending { it.updatedAt }
            .filter { seen.add(MovieVersions.parseName(it.name).title) }
    }
    fun resumeVod(e: ResumeEntry) = VodItem(
        accountId = e.accountId, streamId = e.itemId, name = e.name, poster = e.poster,
        categoryId = e.categoryId.orEmpty(), containerExtension = e.ext,
    )
    fun watchVod(e: WatchlistEntry) = VodItem(
        accountId = e.accountId, streamId = e.itemId, name = e.name, poster = e.poster, rating = e.rating,
        categoryId = e.categoryId, containerExtension = e.containerExtension ?: "mp4",
    )
    val continueTitle = stringResource(I18nR.string.catalog_continue_watching)
    val watchlistTitle = stringResource(I18nR.string.common_watchlist)
    val railUi = buildList {
        if (continueEntries.isNotEmpty()) add(CatalogRailUi("continue", continueTitle, continueEntries.map { tile(resumeVod(it), progressOf(it), "c:${it.itemId}") }))
        if (watchlist.isNotEmpty()) add(CatalogRailUi("watchlist", watchlistTitle, watchlist.map { tile(watchVod(it), key = "w:${it.itemId}") }))
        for (cat in categories) {
            val shown = rails[cat.id]?.let { MovieVersions.collapse(it).items } ?: continue
            if (shown.isEmpty()) continue
            add(CatalogRailUi("cat:${cat.id}", cat.name, shown.map { tile(it) }, seeAll = { onSelectCategory(cat.id) }, total = categoryCounts[cat.id] ?: shown.size))
        }
    }
    val gridItems = remember(items, markById, sortPref, selectedCategoryId) {
        val visible = MovieVersions.collapse(items).items.filter { markById[it.streamId]?.hidden != true }
        CatalogSort.sortVod(visible, sortPref)
    }
    val gridTiles = when (selectedCategoryId) {
        "continue" -> continueEntries.map { tile(resumeVod(it), progressOf(it), "c:${it.itemId}") }
        else -> gridItems.map { tile(it) }
    }
    val gridTitle = when (selectedCategoryId) {
        "continue" -> continueTitle
        "watchlist" -> watchlistTitle
        else -> categories.firstOrNull { it.id == selectedCategoryId }?.name.orEmpty()
    }
    CatalogBrowse(
        title = stringResource(I18nR.string.common_movies),
        entries = columnEntries(categories.map { it.id to it.name }, categoryCounts, continueEntries.size, watchlist.size),
        selectedId = selectedCategoryId,
        rails = railUi,
        gridTitle = gridTitle,
        gridTiles = gridTiles,
        onPick = onSelectCategory,
        onOpenSearch = onOpenSearch,
        onRevealDrawer = onRevealDrawer,
        modifier = modifier,
        holdsKeys = holdsKeys,
    )
}

/**
 * Series, ported from `src/components/series.ts` over the shared `CatalogBrowse`.
 */
@Composable
fun SeriesCatalogScreen(
    categories: List<SeriesCategory>,
    items: List<SeriesItem>,
    watchlist: List<WatchlistEntry>,
    marks: List<CatalogMark>,
    selectedCategoryId: String,
    sortPref: CatalogSortPreference,
    lockedSeriesIds: Set<String> = emptySet(),
    onSelectCategory: (String) -> Unit,
    onChangeSort: (CatalogSortPreference) -> Unit,
    onOpenSeries: (SeriesItem) -> Unit,
    onRevealDrawer: () -> Unit,
    modifier: Modifier = Modifier,
    rails: Map<String, List<SeriesItem>> = emptyMap(),
    categoryCounts: Map<String, Int> = emptyMap(),
    resumeEntries: List<ResumeEntry> = emptyList(),
    onOpenSearch: () -> Unit = {},
    holdsKeys: Boolean = true,
    imdbRatings: Map<Triple<String, String, String>, String> = emptyMap(),
) {
    val markById = remember(marks) { marks.filter { it.kind == CatalogMarkKind.SERIES }.associateBy { it.itemId } }
    fun tile(s: SeriesItem, progress: Float? = null, key: String = "s:${s.seriesId}") = CatalogTileUi(
        key = key, name = s.name, poster = s.poster, progress = progress,
        locked = s.seriesId in lockedSeriesIds, watched = markById[s.seriesId]?.watched == true,
        open = { onOpenSeries(s) },
        imdbRating = imdbRatings[Triple("series", s.accountId, s.seriesId)],
        providerRating = s.rating,
    )
    val continueEntries = remember(resumeEntries) {
        val seen = HashSet<String>()
        resumeEntries.sortedByDescending { it.updatedAt }.filter { e ->
            val owner = e.watchlistOwner
            e.kind == ResumeKind.EPISODE && owner != null && seen.add(owner.itemId)
        }
    }
    fun resumeSeries(e: ResumeEntry): SeriesItem {
        val owner = e.watchlistOwner!!
        return SeriesItem(
            accountId = e.accountId, seriesId = owner.itemId, name = owner.name?.ifBlank { null } ?: e.name,
            poster = owner.poster?.ifBlank { null } ?: e.poster, categoryId = e.categoryId.orEmpty(),
        )
    }
    fun watchSeries(e: WatchlistEntry) = SeriesItem(
        accountId = e.accountId, seriesId = e.itemId, name = e.name, poster = e.poster, rating = e.rating, categoryId = e.categoryId,
    )
    val continueTitle = stringResource(I18nR.string.catalog_continue_watching)
    val watchlistTitle = stringResource(I18nR.string.common_watchlist)
    val railUi = buildList {
        if (continueEntries.isNotEmpty()) add(CatalogRailUi("continue", continueTitle, continueEntries.map { tile(resumeSeries(it), progressOf(it), "c:${it.watchlistOwner!!.itemId}") }))
        if (watchlist.isNotEmpty()) add(CatalogRailUi("watchlist", watchlistTitle, watchlist.map { tile(watchSeries(it), key = "w:${it.itemId}") }))
        for (cat in categories) {
            val shown = rails[cat.id] ?: continue
            if (shown.isEmpty()) continue
            add(CatalogRailUi("cat:${cat.id}", cat.name, shown.map { tile(it) }, seeAll = { onSelectCategory(cat.id) }, total = categoryCounts[cat.id] ?: shown.size))
        }
    }
    val gridItems = remember(items, markById, sortPref, selectedCategoryId) {
        SeriesSort.sortSeries(items.filter { markById[it.seriesId]?.hidden != true }, sortPref)
    }
    val gridTiles = when (selectedCategoryId) {
        "continue" -> continueEntries.map { tile(resumeSeries(it), progressOf(it), "c:${it.watchlistOwner!!.itemId}") }
        else -> gridItems.map { tile(it) }
    }
    val gridTitle = when (selectedCategoryId) {
        "continue" -> continueTitle
        "watchlist" -> watchlistTitle
        else -> categories.firstOrNull { it.id == selectedCategoryId }?.name.orEmpty()
    }
    CatalogBrowse(
        title = stringResource(I18nR.string.common_series),
        entries = columnEntries(categories.map { it.id to it.name }, categoryCounts, continueEntries.size, watchlist.size),
        selectedId = selectedCategoryId,
        rails = railUi,
        gridTitle = gridTitle,
        gridTiles = gridTiles,
        onPick = onSelectCategory,
        onOpenSearch = onOpenSearch,
        onRevealDrawer = onRevealDrawer,
        modifier = modifier,
        holdsKeys = holdsKeys,
    )
}
