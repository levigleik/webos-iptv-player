package com.lennylxx.iptv.tv.feature.catalog

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.itemsIndexed as gridItemsIndexed
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.BiasAlignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size as GeoSize
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import coil3.compose.AsyncImage
import coil3.request.ImageRequest
import coil3.size.Size
import com.lennylxx.iptv.tv.core.designsystem.components.ParentalLockBadge
import com.lennylxx.iptv.tv.core.designsystem.components.WebFocusBox
import com.lennylxx.iptv.tv.core.designsystem.components.WebIcons
import com.lennylxx.iptv.tv.core.designsystem.components.WebPosterTile
import com.lennylxx.iptv.tv.core.designsystem.components.webFocusRing
import com.lennylxx.iptv.tv.core.designsystem.theme.LocalIptvColors
import com.lennylxx.iptv.tv.core.designsystem.theme.WEB_RADIUS_PX
import com.lennylxx.iptv.tv.core.designsystem.theme.catalogSurface
import com.lennylxx.iptv.tv.core.designsystem.theme.wdp
import com.lennylxx.iptv.tv.core.designsystem.theme.wsp
import com.lennylxx.iptv.tv.core.i18n.R as I18nR
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

// How long the focus rests on a column entry before the content follows it.
private const val COLUMN_PICK_DELAY_MS = 350L
private const val FEATURED = "all"

internal data class CatalogTileUi(
    val key: String,
    val name: String,
    val poster: String,
    val progress: Float? = null,
    val locked: Boolean = false,
    val watched: Boolean = false,
    val open: () -> Unit,
    val imdbRating: String? = null,
    val providerRating: String? = null,
)

internal data class CatalogRailUi(
    val key: String,
    val title: String,
    val tiles: List<CatalogTileUi>,
    val seeAll: (() -> Unit)? = null,
    val total: Int = tiles.size,
)

internal data class ColumnEntryUi(val id: String, val label: String, val count: Int? = null, val divider: Boolean = false)

/**
 * Movies and Series, ported from `catalog-view.ts` + `catalog-column.ts`: the
 * 440 px category column, then Featured (hero over rails) or the picked
 * category as a poster grid, with the filter and search tools at the top right.
 */
@Composable
internal fun CatalogBrowse(
    title: String,
    entries: List<ColumnEntryUi>,
    selectedId: String,
    rails: List<CatalogRailUi>,
    gridTitle: String,
    gridTiles: List<CatalogTileUi>,
    onPick: (String) -> Unit,
    onOpenSearch: () -> Unit,
    onRevealDrawer: () -> Unit,
    modifier: Modifier = Modifier,
    holdsKeys: Boolean = true,
) {
    val colors = LocalIptvColors.current
    val scope = rememberCoroutineScope()
    var pickJob by remember { mutableStateOf<Job?>(null) }
    val columnFocus = remember { entries.associate { it.id to FocusRequester() } }.let { known ->
        remember(entries) { entries.associate { it.id to (known[it.id] ?: FocusRequester()) } }
    }
    val contentFirst = remember { FocusRequester() }
    var hero by remember(selectedId) { mutableStateOf<CatalogTileUi?>(null) }
    val featured = selectedId == FEATURED
    // The keys land on the content whenever the section gets them (opened, or
    // the menu handing them back); a pick in the column keeps them there.
    val contentReady = if (featured) rails.any { it.tiles.isNotEmpty() } else gridTiles.isNotEmpty()
    LaunchedEffect(holdsKeys, contentReady) {
        if (!holdsKeys || !contentReady) return@LaunchedEffect
        // The first tile may not be laid out yet on the frame the data lands.
        repeat(20) {
            if (runCatching { contentFirst.requestFocus() }.isSuccess) return@LaunchedEffect
            delay(50)
        }
    }

    fun schedulePick(id: String) {
        pickJob?.cancel()
        if (id == selectedId) return
        pickJob = scope.launch {
            delay(COLUMN_PICK_DELAY_MS)
            onPick(id)
        }
    }

    Box(
        modifier = modifier
            .fillMaxSize()
            .background(colors.bgPrimary)
            .onPreviewKeyEvent { ev ->
                if (ev.type == KeyEventType.KeyUp && (ev.key == Key.Back || ev.key == Key.Escape)) {
                    // A category grid steps back to Featured; Featured opens the menu.
                    if (!featured) onPick(FEATURED) else onRevealDrawer()
                    true
                } else {
                    false
                }
            },
    ) {
        // Content beside the column: left 440px, 1480px wide.
        Box(modifier = Modifier.fillMaxHeight().width(1480.wdp).offset(x = 440.wdp)) {
            if (featured) {
                FeaturedBrowse(
                    rails = rails,
                    hero = hero ?: rails.firstOrNull { it.tiles.isNotEmpty() }?.tiles?.first(),
                    firstTile = contentFirst,
                    onFocusTile = { hero = it },
                    onLeftEdge = { runCatching { columnFocus[selectedId]?.requestFocus() } },
                )
            } else {
                CategoryGrid(
                    title = gridTitle,
                    tiles = gridTiles,
                    firstTile = contentFirst,
                    onLeftEdge = { runCatching { columnFocus[selectedId]?.requestFocus() } },
                )
            }
            CatalogTools(onSearch = onOpenSearch, modifier = Modifier.align(Alignment.TopEnd).offset(x = (-64).wdp, y = 40.wdp))
        }
        CategoryColumn(
            title = title,
            entries = entries,
            selectedId = selectedId,
            focusRequesters = columnFocus,
            onFocusEntry = { schedulePick(it) },
            onEnter = { id ->
                pickJob?.cancel()
                if (id != selectedId) onPick(id)
                runCatching { contentFirst.requestFocus() }
            },
            onLeft = onRevealDrawer,
        )
    }
}

// .catalog-column: 440 px, the section title, then Featured, the collections
// and every category, the shown one tinted with an accent bar.
@Composable
private fun CategoryColumn(
    title: String,
    entries: List<ColumnEntryUi>,
    selectedId: String,
    focusRequesters: Map<String, FocusRequester>,
    onFocusEntry: (String) -> Unit,
    onEnter: (String) -> Unit,
    onLeft: () -> Unit,
) {
    val colors = LocalIptvColors.current
    val borderWidth = 1.wdp
    Column(
        modifier = Modifier
            .fillMaxHeight()
            .width(440.wdp)
            .background(colors.bgSecondary)
            .drawBehind {
                val w = borderWidth.toPx()
                drawRect(colors.border, topLeft = Offset(size.width - w, 0f), size = GeoSize(w, size.height))
            }
            .padding(start = 16.wdp, end = 16.wdp, top = 44.wdp),
    ) {
        Text(
            text = title,
            color = colors.textPrimary,
            fontSize = 36.wsp,
            fontWeight = FontWeight.SemiBold,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.padding(start = 20.wdp, end = 20.wdp, bottom = 20.wdp),
        )
        LazyColumn(
            contentPadding = PaddingValues(top = 6.wdp, bottom = 40.wdp),
            verticalArrangement = Arrangement.spacedBy(4.wdp),
        ) {
            itemsIndexed(entries, key = { _, e -> e.id }) { _, entry ->
                Column {
                    if (entry.divider) {
                        Box(
                            modifier = Modifier
                                .padding(start = 20.wdp, end = 20.wdp, top = 8.wdp, bottom = 16.wdp)
                                .fillMaxWidth()
                                .height(1.wdp)
                                .background(colors.border),
                        )
                    }
                    ColumnItem(
                        entry = entry,
                        selected = entry.id == selectedId,
                        focusRequester = focusRequesters[entry.id],
                        onFocused = { onFocusEntry(entry.id) },
                        onClick = { onEnter(entry.id) },
                        modifier = Modifier.onPreviewKeyEvent { ev ->
                            if (ev.type != KeyEventType.KeyDown) return@onPreviewKeyEvent false
                            when (ev.key) {
                                Key.DirectionRight -> { onEnter(entry.id); true }
                                Key.DirectionLeft -> { onLeft(); true }
                                else -> false
                            }
                        },
                    )
                }
            }
        }
    }
}

@Composable
private fun ColumnItem(
    entry: ColumnEntryUi,
    selected: Boolean,
    focusRequester: FocusRequester?,
    onFocused: () -> Unit,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = LocalIptvColors.current
    val radius = WEB_RADIUS_PX.wdp
    val bar = 3.wdp
    val barInset = 6.wdp
    val barTop = 14.wdp
    WebFocusBox(onClick = onClick, focusRequester = focusRequester, onFocused = onFocused, modifier = modifier.fillMaxWidth()) { focused ->
        val accent = colors.accent
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .height(60.wdp)
                .webFocusRing(focused, colors.accent, colors.accentGlow, radius, 2.wdp, 3.wdp)
                .clip(RoundedCornerShape(radius))
                .background(
                    when {
                        focused -> colors.bgTertiary
                        selected -> colors.accent.copy(alpha = 0.12f)
                        else -> Color.Transparent
                    },
                )
                .drawBehind {
                    if (selected) {
                        drawRoundRect(
                            accent,
                            topLeft = Offset(barInset.toPx(), barTop.toPx()),
                            size = GeoSize(bar.toPx(), size.height - 2 * barTop.toPx()),
                            cornerRadius = androidx.compose.ui.geometry.CornerRadius(2f),
                        )
                    }
                }
                .padding(horizontal = 20.wdp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                text = entry.label,
                color = if (selected || focused) colors.textPrimary else colors.textSecondary,
                fontSize = 24.wsp,
                fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f),
            )
            entry.count?.let {
                Text(it.toString(), color = colors.textMuted, fontSize = 20.wsp, modifier = Modifier.padding(start = 12.wdp))
            }
        }
    }
}

// .catalog-tools: filters and search, 64 px each, at the content's top right.
@Composable
private fun CatalogTools(onSearch: () -> Unit, modifier: Modifier = Modifier) {
    Row(modifier = modifier, horizontalArrangement = Arrangement.spacedBy(12.wdp)) {
        CatalogTool(WebIcons.Filter, stringResource(I18nR.string.catalog_filters), onClick = {})
        CatalogTool(WebIcons.Search, stringResource(I18nR.string.common_search), onClick = onSearch)
    }
}

@Composable
private fun CatalogTool(icon: ImageVector, label: String, onClick: () -> Unit) {
    val colors = LocalIptvColors.current
    val radius = WEB_RADIUS_PX.wdp
    WebFocusBox(onClick = onClick) { focused ->
        Box(
            modifier = Modifier
                .size(64.wdp)
                .webFocusRing(focused, colors.accent, colors.accentGlow, radius, 2.wdp, 3.wdp)
                .clip(RoundedCornerShape(radius))
                .background(if (focused) colors.bgTertiary else Color.Transparent),
            contentAlignment = Alignment.Center,
        ) {
            Icon(icon, contentDescription = label, tint = if (focused) colors.textPrimary else colors.textSecondary, modifier = Modifier.size(34.wdp))
        }
    }
}

// Featured: the hero's art behind the rails, the column's title naming the section.
@Composable
private fun FeaturedBrowse(
    rails: List<CatalogRailUi>,
    hero: CatalogTileUi?,
    firstTile: FocusRequester,
    onFocusTile: (CatalogTileUi) -> Unit,
    onLeftEdge: () -> Unit,
) {
    val colors = LocalIptvColors.current
    val context = LocalContext.current
    val scrim = colors.heroScrim
    Box(modifier = Modifier.fillMaxSize()) {
        val poster = hero?.poster.orEmpty()
        if (poster.isNotBlank()) {
            val request = remember(poster, context) { ImageRequest.Builder(context).data(poster).size(Size(640, 360)).build() }
            AsyncImage(
                model = request,
                contentDescription = null,
                contentScale = ContentScale.Crop,
                alignment = BiasAlignment(0f, -0.44f),
                modifier = Modifier.fillMaxSize(),
            )
        }
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(Brush.horizontalGradient(0.02f to scrim.copy(alpha = 0.95f), 0.4f to scrim.copy(alpha = 0.5f), 0.72f to Color.Transparent))
                .background(Brush.verticalGradient(0.48f to Color.Transparent, 0.94f to colors.bgPrimary)),
        )
        Column(modifier = Modifier.fillMaxSize().verticalScroll(rememberScrollState())) {
            Box(modifier = Modifier.fillMaxWidth().height(486.wdp)) {
                if (hero != null) {
                    Text(
                        text = hero.name,
                        color = colors.textPrimary,
                        fontSize = 64.wsp,
                        fontWeight = FontWeight.ExtraBold,
                        lineHeight = (64 * 1.05f).wsp,
                        modifier = Modifier.offset(x = 64.wdp, y = 132.wdp).widthIn(max = 960.wdp),
                    )
                }
            }
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = 594.wdp)
                    .background(Brush.verticalGradient(0f to Color.Transparent, 0.15f to scrim.copy(alpha = 0.85f), 0.4f to colors.bgPrimary))
                    .padding(top = 8.wdp, bottom = 60.wdp),
            ) {
                rails.forEachIndexed { railIndex, rail ->
                    CatalogRail(
                        rail = rail,
                        firstTile = if (railIndex == 0) firstTile else null,
                        onFocusTile = onFocusTile,
                        onLeftEdge = onLeftEdge,
                    )
                }
            }
        }
    }
}

@Composable
private fun CatalogRail(
    rail: CatalogRailUi,
    firstTile: FocusRequester?,
    onFocusTile: (CatalogTileUi) -> Unit,
    onLeftEdge: () -> Unit,
) {
    val colors = LocalIptvColors.current
    Column(modifier = Modifier.padding(bottom = 28.wdp)) {
        Text(
            text = rail.title,
            color = colors.textPrimary,
            fontSize = 30.wsp,
            fontWeight = FontWeight.SemiBold,
            modifier = Modifier.padding(start = 64.wdp, bottom = 12.wdp),
        )
        LazyRow(
            contentPadding = PaddingValues(start = 64.wdp, end = 12.wdp, top = 12.wdp, bottom = 20.wdp),
            horizontalArrangement = Arrangement.spacedBy(20.wdp),
        ) {
            itemsIndexed(rail.tiles, key = { index, tile -> "${tile.key}:$index" }) { index, tile ->
                CatalogTile(
                    tile = tile,
                    focusRequester = if (index == 0) firstTile else null,
                    onFocused = { onFocusTile(tile) },
                    modifier = if (index == 0) Modifier.onLeftKey(onLeftEdge) else Modifier,
                )
            }
            rail.seeAll?.let { open ->
                item(key = "${rail.key}|all") { SeeAllCard(total = rail.total, onClick = open) }
            }
        }
    }
}

@Composable
internal fun CatalogTile(
    tile: CatalogTileUi,
    modifier: Modifier = Modifier,
    focusRequester: FocusRequester? = null,
    onFocused: (() -> Unit)? = null,
) {
    val colors = LocalIptvColors.current
    WebPosterTile(
        name = tile.name,
        poster = tile.poster,
        onClick = tile.open,
        focusRequester = focusRequester,
        onFocused = onFocused,
        modifier = modifier,
        overlay = {
            Box(modifier = Modifier.fillMaxSize()) {
                CatalogRatingBadge(
                    tile.imdbRating, tile.providerRating,
                    Modifier.align(Alignment.TopStart).padding(10.wdp),
                )
                if (tile.locked) ParentalLockBadge(modifier = Modifier.align(Alignment.TopEnd).padding(10.wdp))
                if (tile.watched) {
                    Box(
                        modifier = Modifier
                            .align(Alignment.TopEnd)
                            .padding(10.wdp)
                            .size(36.wdp)
                            .clip(RoundedCornerShape(50))
                            .background(colors.accent),
                        contentAlignment = Alignment.Center,
                    ) {
                        Icon(WebIcons.Check, contentDescription = null, tint = Color.White, modifier = Modifier.size(24.wdp))
                    }
                }
                tile.progress?.let { p ->
                    Box(modifier = Modifier.align(Alignment.BottomCenter).fillMaxWidth().height(6.wdp).background(Color.Black.copy(alpha = 0.55f))) {
                        Box(modifier = Modifier.fillMaxWidth(p).height(6.wdp).background(colors.accent))
                    }
                }
            }
        },
    )
}

@Composable
private fun SeeAllCard(total: Int, onClick: () -> Unit) {
    val colors = LocalIptvColors.current
    WebPosterTile(
        name = "",
        poster = "",
        onClick = onClick,
        showName = false,
        overlay = {
            Column(
                modifier = Modifier.fillMaxSize().background(colors.catalogSurface).padding(horizontal = 16.wdp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.Center,
            ) {
                Icon(WebIcons.SeeAll, contentDescription = null, tint = colors.textSecondary, modifier = Modifier.size(56.wdp))
                Text(stringResource(I18nR.string.catalog_see_all), color = colors.textPrimary, fontSize = 26.wsp, modifier = Modifier.padding(top = 16.wdp))
                Text(total.toString(), color = colors.textSecondary, fontSize = 20.wsp, modifier = Modifier.padding(top = 4.wdp))
            }
        },
    )
}

// A category grid: the title and count, then posters 244 px apart, 395 px rows.
@Composable
private fun CategoryGrid(
    title: String,
    tiles: List<CatalogTileUi>,
    firstTile: FocusRequester,
    onLeftEdge: () -> Unit,
) {
    val colors = LocalIptvColors.current
    LazyVerticalGrid(
        columns = GridCells.Fixed(5),
        contentPadding = PaddingValues(start = 64.wdp, end = 64.wdp, top = 40.wdp, bottom = 60.wdp),
        horizontalArrangement = Arrangement.spacedBy(24.wdp),
        verticalArrangement = Arrangement.spacedBy(24.wdp),
        modifier = Modifier.fillMaxSize(),
    ) {
        item(span = { androidx.compose.foundation.lazy.grid.GridItemSpan(maxLineSpan) }) {
            Row(modifier = Modifier.padding(end = 180.wdp, bottom = 0.wdp), verticalAlignment = Alignment.Bottom) {
                Text(title, color = colors.textPrimary, fontSize = 44.wsp, fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f, fill = false))
                Text(tiles.size.toString(), color = colors.textSecondary, fontSize = 26.wsp, modifier = Modifier.padding(start = 20.wdp, bottom = 6.wdp))
            }
        }
        gridItemsIndexed(tiles, key = { index, tile -> "${tile.key}:$index" }) { index, tile ->
            CatalogTile(
                tile = tile,
                focusRequester = if (index == 0) firstTile else null,
                modifier = if (index % 5 == 0) Modifier.onLeftKey(onLeftEdge) else Modifier,
            )
        }
    }
}

private fun Modifier.onLeftKey(action: () -> Unit): Modifier = onPreviewKeyEvent { ev ->
    if (ev.type == KeyEventType.KeyDown && ev.key == Key.DirectionLeft) {
        action()
        true
    } else {
        false
    }
}
