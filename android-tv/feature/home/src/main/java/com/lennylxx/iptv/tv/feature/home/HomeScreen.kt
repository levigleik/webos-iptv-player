package com.lennylxx.iptv.tv.feature.home

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyRow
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
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import coil3.compose.AsyncImage
import coil3.request.ImageRequest
import coil3.size.Size
import com.lennylxx.iptv.tv.core.designsystem.components.ParentalLockBadge
import com.lennylxx.iptv.tv.core.designsystem.components.WebFocusBox
import com.lennylxx.iptv.tv.core.designsystem.components.WebIcons
import com.lennylxx.iptv.tv.core.designsystem.components.WebPlaceholder
import com.lennylxx.iptv.tv.core.designsystem.components.WebPosterTile
import com.lennylxx.iptv.tv.core.designsystem.components.webFocusRing
import com.lennylxx.iptv.tv.core.designsystem.theme.LocalIptvColors
import com.lennylxx.iptv.tv.core.designsystem.theme.WEB_RADIUS_PX
import com.lennylxx.iptv.tv.core.designsystem.theme.catalogSurface
import com.lennylxx.iptv.tv.core.designsystem.theme.wdp
import com.lennylxx.iptv.tv.core.designsystem.theme.wsp
import com.lennylxx.iptv.tv.core.domain.MovieVersions
import com.lennylxx.iptv.tv.core.i18n.R as I18nR
import com.lennylxx.iptv.tv.core.model.ResumeEntry
import com.lennylxx.iptv.tv.core.model.ResumeKind
import com.lennylxx.iptv.tv.core.model.SeriesCategory
import com.lennylxx.iptv.tv.core.model.SeriesItem
import com.lennylxx.iptv.tv.core.model.VodCategory
import com.lennylxx.iptv.tv.core.model.VodItem

enum class HomeTabKind {
    VOD,
    SERIES,
}

private const val PLACEHOLDER_TILES = 8

private data class HomeTile(
    val key: String,
    val name: String,
    val poster: String,
    val progress: Float?,
    val locked: Boolean,
    val open: () -> Unit,
)

private data class HomeRail(
    val key: String,
    val title: String,
    val categoryId: String?,
    val total: Int,
    val tiles: List<HomeTile>,
    val loaded: Boolean,
)

/**
 * Home, ported from `src/components/home.ts` with `css/catalog-view.css`:
 * one content type at a time behind plain text tabs, the focused title's
 * artwork as the hero, and the rails starting at 45% of the screen.
 */
@Composable
fun HomeScreen(
    vodCategories: List<VodCategory>,
    vodRails: Map<String, List<VodItem>>,
    vodCategoryCounts: Map<String, Int>,
    seriesCategories: List<SeriesCategory>,
    seriesRails: Map<String, List<SeriesItem>>,
    seriesCategoryCounts: Map<String, Int>,
    resumeEntries: List<ResumeEntry>,
    lockedVodIds: Set<String> = emptySet(),
    lockedSeriesIds: Set<String> = emptySet(),
    onOpenMovie: (VodItem) -> Unit,
    onOpenSeries: (SeriesItem) -> Unit,
    onResumeEntry: (ResumeEntry) -> Unit,
    onOpenCategory: (HomeTabKind, String) -> Unit,
    onOpenSearch: () -> Unit,
    onRevealDrawer: () -> Unit,
    modifier: Modifier = Modifier,
    holdsKeys: Boolean = true,
) {
    val colors = LocalIptvColors.current
    var kind by remember { mutableStateOf(HomeTabKind.VOD) }
    var hero by remember(kind) { mutableStateOf<HomeTile?>(null) }
    val continueMovies = stringResource(I18nR.string.home_continue_movies)
    val continueSeries = stringResource(I18nR.string.home_continue_series)

    val rails = remember(kind, vodCategories, vodRails, vodCategoryCounts, seriesCategories, seriesRails, seriesCategoryCounts, resumeEntries, lockedVodIds, lockedSeriesIds) {
        buildRails(
            kind, vodCategories, vodRails, vodCategoryCounts, seriesCategories, seriesRails, seriesCategoryCounts,
            resumeEntries, lockedVodIds, lockedSeriesIds, continueMovies, continueSeries, onOpenMovie, onOpenSeries,
        )
    }
    val shownHero = hero ?: rails.firstOrNull { it.tiles.isNotEmpty() }?.tiles?.first()
    val firstTile = remember { FocusRequester() }
    // The keys land on the first title whenever Home gets them (opened, or the
    // menu handing them back).
    val ready = rails.firstOrNull()?.tiles?.isNotEmpty() == true
    LaunchedEffect(holdsKeys, ready) {
        if (!holdsKeys || !ready) return@LaunchedEffect
        repeat(20) {
            if (runCatching { firstTile.requestFocus() }.isSuccess) return@LaunchedEffect
            kotlinx.coroutines.delay(50)
        }
    }

    Box(
        modifier = modifier
            .fillMaxSize()
            .background(colors.bgPrimary)
            .onPreviewKeyEvent { ev ->
                // Back at a section's root slides the menu in.
                if (ev.type == KeyEventType.KeyUp && (ev.key == Key.Back || ev.key == Key.Escape)) {
                    onRevealDrawer()
                    true
                } else {
                    false
                }
            },
    ) {
        HomeHero(shownHero?.poster.orEmpty())
        Column(modifier = Modifier.fillMaxSize().verticalScroll(rememberScrollState())) {
            // .catalog-rails-spacer: 45% of the screen holds the tabs and the hero text.
            Box(modifier = Modifier.fillMaxWidth().height(486.wdp)) {
                KindTabs(
                    kind = kind,
                    onSearch = onOpenSearch,
                    onKind = { kind = it },
                    onLeftEdge = onRevealDrawer,
                    modifier = Modifier.offset(x = 68.wdp, y = 40.wdp),
                )
                Column(modifier = Modifier.offset(x = 80.wdp, y = 120.wdp).widthIn(max = 960.wdp)) {
                    if (shownHero?.progress != null) {
                        Text(
                            text = stringResource(I18nR.string.catalog_continue_watching).uppercase(),
                            color = colors.accent,
                            fontSize = 22.wsp,
                            fontWeight = FontWeight.Bold,
                            letterSpacing = 4.wsp,
                        )
                    }
                    Text(
                        text = shownHero?.name ?: stringResource(if (kind == HomeTabKind.VOD) I18nR.string.common_movies else I18nR.string.common_series),
                        color = colors.textPrimary,
                        fontSize = 64.wsp,
                        fontWeight = FontWeight.ExtraBold,
                        lineHeight = (64 * 1.05f).wsp,
                        modifier = Modifier.padding(top = 12.wdp),
                    )
                }
            }
            // .catalog-rails-body: fades from the hero into the page.
            val scrim = colors.heroScrim
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = 594.wdp)
                    .background(
                        Brush.verticalGradient(
                            0f to Color.Transparent,
                            0.15f to scrim.copy(alpha = 0.85f),
                            0.4f to colors.bgPrimary,
                        ),
                    )
                    .padding(top = 8.wdp, bottom = 60.wdp),
            ) {
                rails.forEachIndexed { railIndex, rail ->
                    RailRow(
                        rail = rail,
                        kind = kind,
                        firstTile = if (railIndex == 0) firstTile else null,
                        onFocusTile = { hero = it },
                        onLeftEdge = onRevealDrawer,
                        onOpenCategory = onOpenCategory,
                    )
                }
            }
        }
    }
}

private fun buildRails(
    kind: HomeTabKind,
    vodCategories: List<VodCategory>,
    vodRails: Map<String, List<VodItem>>,
    vodCounts: Map<String, Int>,
    seriesCategories: List<SeriesCategory>,
    seriesRails: Map<String, List<SeriesItem>>,
    seriesCounts: Map<String, Int>,
    resume: List<ResumeEntry>,
    lockedVodIds: Set<String>,
    lockedSeriesIds: Set<String>,
    continueMovies: String,
    continueSeries: String,
    onOpenMovie: (VodItem) -> Unit,
    onOpenSeries: (SeriesItem) -> Unit,
): List<HomeRail> {
    val rails = mutableListOf<HomeRail>()
    fun progressOf(entry: ResumeEntry): Float =
        if (entry.durationSecs > 0) (entry.positionSecs / entry.durationSecs).toFloat().coerceIn(0f, 1f) else 0f
    if (kind == HomeTabKind.VOD) {
        // One tile per film: the copy watched last.
        val seen = HashSet<String>()
        val tiles = resume.filter { it.kind == ResumeKind.VOD }
            .sortedByDescending { it.updatedAt }
            .filter { seen.add(MovieVersions.parseName(it.name).title) }
            .map { entry ->
                val vod = VodItem(
                    accountId = entry.accountId, streamId = entry.itemId, name = entry.name, poster = entry.poster,
                    categoryId = entry.categoryId.orEmpty(), containerExtension = entry.ext,
                )
                HomeTile("c:${entry.itemId}", entry.name, entry.poster, progressOf(entry), entry.itemId in lockedVodIds) { onOpenMovie(vod) }
            }
        if (tiles.isNotEmpty()) rails += HomeRail("continue:vod", continueMovies, null, tiles.size, tiles, true)
        for (cat in vodCategories) {
            val items = vodRails[cat.id]
            val total = vodCounts[cat.id] ?: items?.size ?: 0
            if (items != null && items.isEmpty()) continue
            val shown = items?.let { MovieVersions.collapse(it).items }.orEmpty()
            rails += HomeRail(
                key = "vod:${cat.id}", title = cat.name, categoryId = cat.id, total = total, loaded = items != null,
                tiles = shown.map { vod -> HomeTile("v:${vod.streamId}", vod.name, vod.poster, null, vod.streamId in lockedVodIds) { onOpenMovie(vod) } },
            )
        }
    } else {
        val seen = HashSet<String>()
        val tiles = resume.sortedByDescending { it.updatedAt }.mapNotNull { entry ->
            val owner = entry.watchlistOwner ?: return@mapNotNull null
            if (entry.kind != ResumeKind.EPISODE || !seen.add(owner.itemId)) return@mapNotNull null
            val series = SeriesItem(
                accountId = entry.accountId, seriesId = owner.itemId, name = owner.name?.ifBlank { null } ?: entry.name,
                poster = owner.poster?.ifBlank { null } ?: entry.poster, categoryId = entry.categoryId.orEmpty(),
            )
            HomeTile("c:${owner.itemId}", series.name, series.poster, progressOf(entry), owner.itemId in lockedSeriesIds) { onOpenSeries(series) }
        }
        if (tiles.isNotEmpty()) rails += HomeRail("continue:series", continueSeries, null, tiles.size, tiles, true)
        for (cat in seriesCategories) {
            val items = seriesRails[cat.id]
            val total = seriesCounts[cat.id] ?: items?.size ?: 0
            if (items != null && items.isEmpty()) continue
            rails += HomeRail(
                key = "series:${cat.id}", title = cat.name, categoryId = cat.id, total = total, loaded = items != null,
                tiles = items.orEmpty().map { s -> HomeTile("s:${s.seriesId}", s.name, s.poster, null, s.seriesId in lockedSeriesIds) { onOpenSeries(s) } },
            )
        }
    }
    return rails
}

// .catalog-hero: the focused title's poster covers the screen under the scrim.
@Composable
private fun HomeHero(poster: String) {
    val colors = LocalIptvColors.current
    val context = LocalContext.current
    val scrim = colors.heroScrim
    Box(modifier = Modifier.fillMaxSize()) {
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
                .background(
                    Brush.horizontalGradient(
                        0.02f to scrim.copy(alpha = 0.95f),
                        0.4f to scrim.copy(alpha = 0.5f),
                        0.72f to Color.Transparent,
                    ),
                )
                .background(Brush.verticalGradient(0.48f to Color.Transparent, 0.94f to colors.bgPrimary)),
        )
    }
}

// .home-kind-tabs: the search button, then Movies and Series as text tabs.
@Composable
private fun KindTabs(
    kind: HomeTabKind,
    onSearch: () -> Unit,
    onKind: (HomeTabKind) -> Unit,
    onLeftEdge: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Row(modifier = modifier, horizontalArrangement = Arrangement.spacedBy(24.wdp), verticalAlignment = Alignment.CenterVertically) {
        KindTab(active = false, onClick = onSearch, modifier = Modifier.onLeftKey(onLeftEdge)) { color ->
            Icon(WebIcons.Search, contentDescription = stringResource(I18nR.string.common_search), tint = color, modifier = Modifier.size(32.wdp))
        }
        for (k in HomeTabKind.entries) {
            // A tab takes effect as the focus lands on it, as the section menu does.
            KindTab(active = k == kind, onClick = { onKind(k) }, onFocused = { onKind(k) }) { color ->
                Text(
                    text = stringResource(if (k == HomeTabKind.VOD) I18nR.string.common_movies else I18nR.string.common_series),
                    color = color,
                    fontSize = 28.wsp,
                    fontWeight = if (k == kind) FontWeight.SemiBold else FontWeight.Medium,
                    lineHeight = (28 * 1.4f).wsp,
                )
            }
        }
    }
}

@Composable
private fun KindTab(
    active: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    onFocused: (() -> Unit)? = null,
    content: @Composable (Color) -> Unit,
) {
    val colors = LocalIptvColors.current
    val radius = WEB_RADIUS_PX.wdp
    val underline = 3.wdp
    val inset = 12.wdp
    WebFocusBox(onClick = onClick, modifier = modifier, onFocused = onFocused) { focused ->
        val accent = colors.accent
        Box(
            modifier = Modifier
                .webFocusRing(focused, colors.accent, colors.accentGlow, radius, 2.wdp, 3.wdp)
                .clip(RoundedCornerShape(radius))
                .background(if (focused) colors.bgTertiary else Color.Transparent)
                .drawBehind {
                    if (active && !focused) {
                        val h = underline.toPx()
                        val x = inset.toPx()
                        drawRect(accent, topLeft = Offset(x, size.height - h), size = GeoSize(size.width - 2 * x, h))
                    }
                }
                .heightIn(min = 54.wdp)
                .padding(start = 12.wdp, end = 12.wdp, top = 4.wdp, bottom = 8.wdp),
            contentAlignment = Alignment.Center,
        ) {
            content(if (active || focused) colors.textPrimary else colors.textSecondary)
        }
    }
}

@Composable
private fun RailRow(
    rail: HomeRail,
    kind: HomeTabKind,
    firstTile: FocusRequester?,
    onFocusTile: (HomeTile) -> Unit,
    onLeftEdge: () -> Unit,
    onOpenCategory: (HomeTabKind, String) -> Unit,
) {
    val colors = LocalIptvColors.current
    Column(modifier = Modifier.padding(bottom = 28.wdp)) {
        // .catalog-rail-title: margin 0 0 12px
        Row(modifier = Modifier.padding(start = 80.wdp, bottom = 12.wdp), verticalAlignment = Alignment.Bottom) {
            Text(text = rail.title, color = colors.textPrimary, fontSize = 30.wsp, fontWeight = FontWeight.SemiBold)
            if (rail.categoryId != null && rail.loaded) {
                Text(
                    text = rail.total.toString(),
                    color = colors.textMuted,
                    fontSize = 24.wsp,
                    modifier = Modifier.padding(start = 14.wdp, bottom = 2.wdp),
                )
            }
        }
        // .catalog-rail-track: padding 20px 12px, pulled up 8px under the 12px title gap.
        LazyRow(
            contentPadding = PaddingValues(start = 80.wdp, end = 12.wdp, top = 12.wdp, bottom = 20.wdp),
            horizontalArrangement = Arrangement.spacedBy(20.wdp),
        ) {
            if (!rail.loaded) {
                items(PLACEHOLDER_TILES) { Column { WebPlaceholder(220, 330); Box(Modifier.height(41.wdp)) } }
            } else {
                itemsIndexed(rail.tiles, key = { index, tile -> "${tile.key}:$index" }) { index, tile ->
                    WebPosterTile(
                        name = tile.name,
                        poster = tile.poster,
                        onClick = tile.open,
                        focusRequester = if (index == 0) firstTile else null,
                        onFocused = { onFocusTile(tile) },
                        modifier = if (index == 0) Modifier.onLeftKey(onLeftEdge) else Modifier,
                        overlay = {
                            Box(modifier = Modifier.fillMaxSize()) {
                                if (tile.locked) ParentalLockBadge(modifier = Modifier.align(Alignment.TopEnd).padding(10.wdp))
                                tile.progress?.let { ResumeBar(it, Modifier.align(Alignment.BottomCenter)) }
                            }
                        },
                    )
                }
                if (rail.categoryId != null) {
                    item(key = "${rail.key}|all") {
                        SeeAllTile(
                            total = rail.total,
                            kind = kind,
                            onClick = { onOpenCategory(kind, rail.categoryId) },
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun ResumeBar(progress: Float, modifier: Modifier = Modifier) {
    val colors = LocalIptvColors.current
    Box(
        modifier = modifier
            .fillMaxWidth()
            .height(6.wdp)
            .background(Color.Black.copy(alpha = 0.55f)),
    ) {
        Box(modifier = Modifier.fillMaxWidth(progress).height(6.wdp).background(colors.accent))
    }
}

// .catalog-see-all: a card closing every category rail that opens its grid.
@Composable
private fun SeeAllTile(total: Int, kind: HomeTabKind, onClick: () -> Unit) {
    val colors = LocalIptvColors.current
    val count = pluralStringResource(
        if (kind == HomeTabKind.VOD) I18nR.plurals.catalog_movie_count else I18nR.plurals.catalog_series_count,
        total,
        total,
    )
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
                Text(count, color = colors.textSecondary, fontSize = 20.wsp, modifier = Modifier.padding(top = 4.wdp))
            }
        },
    )
}

// Left off a section's left edge slides the menu in.
private fun Modifier.onLeftKey(action: () -> Unit): Modifier = onPreviewKeyEvent { ev ->
    if (ev.type == KeyEventType.KeyDown && ev.key == Key.DirectionLeft) {
        action()
        true
    } else {
        false
    }
}
