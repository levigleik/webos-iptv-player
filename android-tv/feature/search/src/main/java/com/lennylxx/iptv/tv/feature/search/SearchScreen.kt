package com.lennylxx.iptv.tv.feature.search

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.wrapContentWidth
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Icon
import androidx.compose.material3.LocalTextStyle
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import coil3.compose.AsyncImage
import coil3.request.ImageRequest
import coil3.size.Size
import com.lennylxx.iptv.tv.core.designsystem.components.CssEase
import com.lennylxx.iptv.tv.core.designsystem.components.ParentalLockBadge
import com.lennylxx.iptv.tv.core.designsystem.components.WebFocusBox
import com.lennylxx.iptv.tv.core.designsystem.components.WebIcons
import com.lennylxx.iptv.tv.core.designsystem.components.WebPosterTile
import com.lennylxx.iptv.tv.core.designsystem.components.motionEnabled
import com.lennylxx.iptv.tv.core.designsystem.components.webFadeIn
import com.lennylxx.iptv.tv.core.designsystem.components.webFocusRing
import com.lennylxx.iptv.tv.core.designsystem.theme.LocalIptvColors
import com.lennylxx.iptv.tv.core.designsystem.theme.WEB_RADIUS_PX
import com.lennylxx.iptv.tv.core.designsystem.theme.wdp
import com.lennylxx.iptv.tv.core.designsystem.theme.wsp
import com.lennylxx.iptv.tv.core.domain.ChannelIdentity
import com.lennylxx.iptv.tv.core.domain.MovieVersions
import com.lennylxx.iptv.tv.core.i18n.R as I18nR
import com.lennylxx.iptv.tv.core.model.Channel
import com.lennylxx.iptv.tv.core.model.SeriesItem
import com.lennylxx.iptv.tv.core.model.VodItem
import kotlinx.coroutines.delay

/**
 * Search, ported from the tab bar's search box (`tab-bar.ts`, `css/tab-bar.css`)
 * and `search.ts`/`css/search.css`: the box opens over the section it was
 * called from; empty, it hangs the recent searches over a dimmed view, and a
 * query replaces the view with the Movies and Series rails.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun SearchScreen(
    query: String,
    isPreloadingCatalog: Boolean,
    recentSearches: List<String>,
    movieResults: List<VodItem>,
    seriesResults: List<SeriesItem>,
    channelResults: List<Channel>,
    includeChannels: Boolean,
    lockedVodIds: Set<String> = emptySet(),
    lockedSeriesIds: Set<String> = emptySet(),
    lockedChannelKeys: Set<String> = emptySet(),
    onQueryChange: (String) -> Unit,
    onCommitQuery: (String) -> Unit,
    onClearHistory: () -> Unit,
    onOpenMovie: (VodItem) -> Unit,
    onOpenSeries: (SeriesItem) -> Unit,
    onOpenChannel: (Channel) -> Unit,
    onRevealDrawer: () -> Unit,
    modifier: Modifier = Modifier,
    onClose: () -> Unit = onRevealDrawer,
    // The result opened last ("vod:<id>", "series:<id>"): coming back from its
    // page, the search reopens on it, without sliding the box open again.
    returnKey: String? = null,
    onRememberResult: (String) -> Unit = {},
) {
    val colors = LocalIptvColors.current
    val collapsedMovies = remember(movieResults) { MovieVersions.collapse(movieResults).items }
    val boxFocus = remember { FocusRequester() }
    val firstResult = remember { FocusRequester() }
    val returnFocus = remember { FocusRequester() }
    var boxFocused by remember { mutableStateOf(false) }
    var focusFirstResult by remember { mutableStateOf(false) }
    val searching = query.isNotBlank()
    val returnMovie = collapsedMovies.indexOfFirst { returnKey == movieKey(it) }
    val returnSeries = seriesResults.indexOfFirst { returnKey == seriesKey(it) }
    val returning = searching && (returnMovie >= 0 || returnSeries >= 0)
    LaunchedEffect(Unit) {
        if (!returning) runCatching { boxFocus.requestFocus() }
    }
    val hasResults = collapsedMovies.isNotEmpty() || seriesResults.isNotEmpty() || (includeChannels && channelResults.isNotEmpty())
    LaunchedEffect(focusFirstResult, hasResults, isPreloadingCatalog) {
        if (!focusFirstResult || !searching) return@LaunchedEffect
        if (hasResults) {
            withFrameNanos { }
            runCatching { firstResult.requestFocus() }
            focusFirstResult = false
        } else if (!isPreloadingCatalog) {
            // Nothing came back: the box keeps the keys.
            delay(300)
            runCatching { boxFocus.requestFocus() }
            focusFirstResult = false
        }
    }

    Box(
        modifier = modifier
            .fillMaxSize()
            .onPreviewKeyEvent { ev ->
                // Back from a result goes up to the box; from the box it closes the
                // search and restores the view it was opened from (app.ts).
                if (ev.key == Key.Back || ev.key == Key.Escape) {
                    if (ev.type == KeyEventType.KeyUp) {
                        if (boxFocused) onClose() else runCatching { boxFocus.requestFocus() }
                    }
                    true
                } else {
                    false
                }
            },
    ) {
        if (!searching) {
            // .search-history-scrim: dims the view below the box, which stays live.
            Box(modifier = Modifier.fillMaxSize().padding(top = 96.wdp).webFadeIn().background(Color.Black.copy(alpha = 0.45f)))
            if (recentSearches.isNotEmpty()) {
                // Hung 12 px under the box, its right edge on the box's: as wide as the
                // box, widened leftward only when the head row needs it.
                Box(modifier = Modifier.offset(x = 80.wdp, y = 104.wdp).width(600.wdp)) {
                    HistoryPanel(
                        recent = recentSearches,
                        onPick = {
                            // The tile goes with the panel: the first result takes the keys
                            // once it shows (app.ts focusFirstResult).
                            focusFirstResult = true
                            onCommitQuery(it)
                        },
                        onClear = onClearHistory,
                        firstTile = firstResult,
                        modifier = Modifier
                            .align(Alignment.TopEnd)
                            .wrapContentWidth(align = Alignment.End, unbounded = true)
                            .webFadeIn(),
                    )
                }
            }
        } else {
            // .search-view: the results replace the view, under the box.
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .background(colors.bgPrimary)
                    .verticalScroll(rememberScrollState())
                    .padding(top = 124.wdp, bottom = 60.wdp),
            ) {
                val nothing = collapsedMovies.isEmpty() && seriesResults.isEmpty() && (!includeChannels || channelResults.isEmpty())
                if (nothing) {
                    Text(
                        stringResource(if (isPreloadingCatalog) I18nR.string.common_loading else I18nR.string.search_empty),
                        color = colors.textSecondary,
                        fontSize = 30.wsp,
                        modifier = Modifier.padding(start = 80.wdp, top = 40.wdp),
                    )
                }
                var first = true
                if (includeChannels && channelResults.isNotEmpty()) {
                    ChannelList(channelResults, lockedChannelKeys, onOpenChannel, if (first) firstResult else null)
                    first = false
                }
                if (collapsedMovies.isNotEmpty()) {
                    ResultRail(
                        title = stringResource(I18nR.string.common_movies),
                        tiles = collapsedMovies.map { Triple(it.name, it.poster, it.streamId in lockedVodIds) },
                        onOpen = {
                            onRememberResult(movieKey(collapsedMovies[it]))
                            onOpenMovie(collapsedMovies[it])
                        },
                        firstTile = if (first) firstResult else null,
                        returnIndex = returnMovie,
                        returnFocus = returnFocus,
                    )
                    first = false
                }
                if (seriesResults.isNotEmpty()) {
                    ResultRail(
                        title = stringResource(I18nR.string.common_series),
                        tiles = seriesResults.map { Triple(it.name, it.poster, it.seriesId in lockedSeriesIds) },
                        onOpen = {
                            onRememberResult(seriesKey(seriesResults[it]))
                            onOpenSeries(seriesResults[it])
                        },
                        firstTile = if (first) firstResult else null,
                        returnIndex = returnSeries,
                        returnFocus = returnFocus,
                    )
                }
            }
        }

        SearchBox(
            query = query,
            placeholder = stringResource(if (includeChannels) I18nR.string.search_channels else I18nR.string.search_catalog),
            focusRequester = boxFocus,
            animateOpen = returnKey == null,
            onFocusChange = { boxFocused = it },
            onQueryChange = onQueryChange,
            onSubmit = {
                if (query.isNotBlank()) onCommitQuery(query)
                runCatching { firstResult.requestFocus() }
            },
            onDown = { runCatching { firstResult.requestFocus() } },
            modifier = Modifier.offset(x = 80.wdp, y = 32.wdp),
        )
    }
}

// .tab-bar-search-input: 60 px, 26 px type on the tertiary fill.
@Composable
private fun SearchBox(
    query: String,
    placeholder: String,
    focusRequester: FocusRequester,
    animateOpen: Boolean,
    onFocusChange: (Boolean) -> Unit,
    onQueryChange: (String) -> Unit,
    onSubmit: () -> Unit,
    onDown: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = LocalIptvColors.current
    val radius = WEB_RADIUS_PX.wdp
    // .tab-bar-search-input: slides open from 0 to 600 px (width 260 ms, opacity 200 ms).
    val motion = motionEnabled()
    val open = remember { Animatable(if (motion && animateOpen) 0f else 1f) }
    LaunchedEffect(Unit) { open.animateTo(1f, tween(260, easing = CssEase)) }
    BasicTextField(
        value = query,
        onValueChange = onQueryChange,
        singleLine = true,
        textStyle = LocalTextStyle.current.copy(color = colors.textPrimary, fontSize = 26.wsp),
        cursorBrush = SolidColor(colors.accent),
        keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
        keyboardActions = KeyboardActions(onSearch = { onSubmit() }),
        modifier = modifier
            .width(600.wdp * open.value)
            .height(60.wdp)
            .graphicsLayer { alpha = (open.value * 260f / 200f).coerceAtMost(1f) }
            .focusRequester(focusRequester)
            .onFocusChanged { onFocusChange(it.isFocused) }
            .onPreviewKeyEvent { ev ->
                if (ev.type == KeyEventType.KeyDown && ev.key == Key.DirectionDown) {
                    onDown()
                    true
                } else {
                    false
                }
            },
        decorationBox = { inner ->
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .clip(RoundedCornerShape(radius))
                    .background(colors.bgTertiary)
                    .padding(horizontal = 20.wdp * open.value),
                contentAlignment = Alignment.CenterStart,
            ) {
                if (query.isEmpty()) {
                    Text(placeholder, color = colors.textMuted, fontSize = 26.wsp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
                inner()
            }
        },
    )
}

// .search-history-panel: recent searches hung from the empty box.
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun HistoryPanel(
    recent: List<String>,
    onPick: (String) -> Unit,
    onClear: () -> Unit,
    firstTile: FocusRequester,
    modifier: Modifier = Modifier,
) {
    val colors = LocalIptvColors.current
    val panel = RoundedCornerShape(12.wdp)
    val radius = WEB_RADIUS_PX.wdp
    // box-sizing: border-box — the 600 px include the padding and the border.
    val boxInner = (600 - 2 * 24 - 2).wdp
    val clearBleed = 16.wdp
    val headGap = 12.wdp
    Layout(
        content = {
            HistoryClear(onClear)
            HistoryTiles(recent, onPick, firstTile)
        },
        modifier = modifier
            .clip(panel)
            .background(colors.heroScrim.copy(alpha = 0.82f))
            .border(1.wdp, colors.border, panel)
            .padding(start = 24.wdp, end = 24.wdp, top = 20.wdp, bottom = 12.wdp),
    ) { measurables, _ ->
        val inner = boxInner.roundToPx()
        val clear = measurables[0].measure(Constraints())
        val gap = headGap.roundToPx()
        val tiles = measurables[1].measure(Constraints.fixedWidth(inner))
        layout(inner, clear.height + gap + tiles.height) {
            clear.place(inner - clear.width + clearBleed.roundToPx(), 0)
            tiles.place(0, clear.height + gap)
        }
    }
}

// The head keeps only "Clear" (user's call: no "Recent searches" title), pulled
// 16 px into the padding like .search-history-clear.
@Composable
private fun HistoryClear(onClear: () -> Unit) {
    val colors = LocalIptvColors.current
    val radius = WEB_RADIUS_PX.wdp
    WebFocusBox(onClick = onClear) { focused ->
        Row(
            modifier = Modifier
                .height(48.wdp)
                .clip(RoundedCornerShape(radius))
                .background(if (focused) colors.danger else Color.Transparent)
                .padding(horizontal = 16.wdp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            val fg = if (focused) Color.White else colors.textSecondary
            Icon(WebIcons.Trash, contentDescription = null, tint = fg, modifier = Modifier.padding(end = 8.wdp).size(26.wdp))
            Text(stringResource(I18nR.string.common_clear), color = fg, fontSize = 22.wsp, maxLines = 1, softWrap = false)
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun HistoryTiles(recent: List<String>, onPick: (String) -> Unit, firstTile: FocusRequester) {
    val colors = LocalIptvColors.current
    val radius = WEB_RADIUS_PX.wdp
        FlowRow(modifier = Modifier.fillMaxWidth()) {
            recent.forEachIndexed { index, text ->
                WebFocusBox(
                    onClick = { onPick(text) },
                    focusRequester = if (index == 0) firstTile else null,
                    modifier = Modifier.padding(end = 12.wdp, bottom = 12.wdp),
                ) { focused ->
                    Box(
                        modifier = Modifier
                            .height(56.wdp)
                            .webFocusRing(focused, colors.accent, colors.accentGlow, radius, 2.wdp, 3.wdp)
                            .clip(RoundedCornerShape(radius))
                            .background(Color(0x33808080))
                            .padding(horizontal = 20.wdp),
                        contentAlignment = Alignment.Center,
                    ) {
                        Text(text, color = colors.textPrimary, fontSize = 24.wsp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }
                }
            }
        }
}

@Composable
private fun ResultRail(
    title: String,
    tiles: List<Triple<String, String, Boolean>>,
    onOpen: (Int) -> Unit,
    firstTile: FocusRequester?,
    returnIndex: Int = -1,
    returnFocus: FocusRequester? = null,
) {
    val colors = LocalIptvColors.current
    val rail = rememberLazyListState()
    // The first tile keeps the requester Down from the box uses.
    val returnTarget = if (returnIndex == 0 && firstTile != null) firstTile else returnFocus
    LaunchedEffect(returnIndex) {
        if (returnIndex < 0 || returnTarget == null) return@LaunchedEffect
        rail.scrollToItem(returnIndex)
        withFrameNanos { }
        runCatching { returnTarget.requestFocus() }
    }
    Column(modifier = Modifier.padding(bottom = 28.wdp)) {
        Text(
            title,
            color = colors.textPrimary,
            fontSize = 30.wsp,
            fontWeight = FontWeight.SemiBold,
            modifier = Modifier.padding(start = 80.wdp, bottom = 12.wdp),
        )
        LazyRow(
            state = rail,
            contentPadding = PaddingValues(start = 80.wdp, end = 80.wdp, top = 12.wdp, bottom = 20.wdp),
            horizontalArrangement = Arrangement.spacedBy(20.wdp),
        ) {
            itemsIndexed(tiles, key = { index, t -> "${t.first}:$index" }) { index, (name, poster, locked) ->
                WebPosterTile(
                    name = name,
                    poster = poster,
                    onClick = { onOpen(index) },
                    focusRequester = when {
                        index == 0 && firstTile != null -> firstTile
                        index == returnIndex -> returnTarget
                        else -> null
                    },
                    overlay = if (locked) {
                        { Box(Modifier.fillMaxSize()) { ParentalLockBadge(modifier = Modifier.align(Alignment.TopEnd).padding(10.wdp)) } }
                    } else {
                        null
                    },
                )
            }
        }
    }
}

// Live's Search: channel rows (.search-channel-row) instead of posters.
@Composable
private fun ChannelList(
    channels: List<Channel>,
    locked: Set<String>,
    onOpen: (Channel) -> Unit,
    firstRow: FocusRequester?,
) {
    val colors = LocalIptvColors.current
    val context = LocalContext.current
    val radius = 8.wdp
    Column(modifier = Modifier.padding(start = 80.wdp, end = 80.wdp, bottom = 28.wdp), verticalArrangement = Arrangement.spacedBy(8.wdp)) {
        channels.forEachIndexed { index, ch ->
            WebFocusBox(onClick = { onOpen(ch) }, focusRequester = if (index == 0) firstRow else null, modifier = Modifier.fillMaxWidth()) { focused ->
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(radius))
                        .background(if (focused) colors.bgTertiary else Color.Transparent)
                        .border(2.wdp, if (focused) colors.accent else Color.Transparent, RoundedCornerShape(radius))
                        .padding(horizontal = 20.wdp, vertical = 12.wdp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(24.wdp),
                ) {
                    Box(
                        modifier = Modifier.size(84.wdp, 52.wdp).clip(RoundedCornerShape(4.wdp)).background(Color.White.copy(alpha = 0.06f)),
                        contentAlignment = Alignment.Center,
                    ) {
                        if (ch.logo.isNotBlank()) {
                            val request = remember(ch.logo, context) { ImageRequest.Builder(context).data(ch.logo).size(Size(168, 104)).build() }
                            AsyncImage(model = request, contentDescription = null, contentScale = ContentScale.Fit, modifier = Modifier.fillMaxSize())
                        } else {
                            Text(ch.name.take(1), color = colors.textSecondary, fontSize = 26.wsp, fontWeight = FontWeight.Bold)
                        }
                    }
                    Text(ch.name, color = colors.textPrimary, fontSize = 30.wsp, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f))
                    if (ChannelIdentity.channelKey(ch) in locked) ParentalLockBadge()
                }
            }
        }
    }
}

fun movieKey(movie: VodItem): String = "vod:${movie.streamId}"

fun seriesKey(series: SeriesItem): String = "series:${series.seriesId}"
