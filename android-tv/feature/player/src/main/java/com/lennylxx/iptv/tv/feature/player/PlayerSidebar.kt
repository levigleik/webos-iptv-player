package com.lennylxx.iptv.tv.feature.player

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandHorizontally
import androidx.compose.animation.shrinkHorizontally
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import coil3.compose.AsyncImage
import coil3.request.ImageRequest
import coil3.size.Size as CoilSize
import com.lennylxx.iptv.tv.core.designsystem.components.CssEase
import com.lennylxx.iptv.tv.core.designsystem.components.WebIcons
import com.lennylxx.iptv.tv.core.designsystem.components.motionEnabled
import com.lennylxx.iptv.tv.core.designsystem.theme.LocalIptvColors
import com.lennylxx.iptv.tv.core.designsystem.theme.WEB_RADIUS_PX
import com.lennylxx.iptv.tv.core.designsystem.theme.wdp
import com.lennylxx.iptv.tv.core.designsystem.theme.wsp
import com.lennylxx.iptv.tv.core.domain.ChannelIdentity
import com.lennylxx.iptv.tv.core.i18n.R as I18nR
import com.lennylxx.iptv.tv.core.model.Channel
import java.text.Normalizer

const val SIDEBAR_ALL = "builtin:all"
const val SIDEBAR_FAVORITES = "builtin:favorites"

data class SidebarGroup(val id: String, val label: String, val count: Int)

/** A channel row: the channel and its 1-based number in the whole list. */
data class SidebarEntry(val channel: Channel, val number: Int)

/** The sidebar's groups: All, Favorites when there are any, then each group in list order. */
fun sidebarGroups(channels: List<Channel>, favoriteKeys: Set<String>, allLabel: String, favoritesLabel: String, uncategorized: String): List<SidebarGroup> {
    val byGroup = LinkedHashMap<String, Int>()
    channels.forEach { ch ->
        val g = ch.group.ifBlank { uncategorized }
        byGroup[g] = (byGroup[g] ?: 0) + 1
    }
    val favorites = channels.count { ChannelIdentity.channelKey(it) in favoriteKeys }
    return buildList {
        add(SidebarGroup(SIDEBAR_ALL, allLabel, channels.size))
        if (favorites > 0) add(SidebarGroup(SIDEBAR_FAVORITES, favoritesLabel, favorites))
        byGroup.forEach { (g, n) -> add(SidebarGroup("group:$g", g, n)) }
    }
}

fun sidebarEntries(channels: List<Channel>, favoriteKeys: Set<String>, group: String, query: String, uncategorized: String): List<SidebarEntry> {
    val needle = foldText(query.trim())
    return channels.mapIndexedNotNull { index, ch ->
        val inGroup = when {
            group == SIDEBAR_ALL -> true
            group == SIDEBAR_FAVORITES -> ChannelIdentity.channelKey(ch) in favoriteKeys
            else -> "group:${ch.group.ifBlank { uncategorized }}" == group
        }
        if (!inGroup || (needle.isNotEmpty() && !foldText(ch.name).contains(needle))) null
        else SidebarEntry(ch, ch.channelNumber ?: (index + 1))
    }
}

private fun foldText(text: String): String =
    Normalizer.normalize(text, Normalizer.Form.NFD).replace(Regex("\\p{Mn}+"), "").lowercase()

enum class SidebarPane { CHANNELS, GROUPS }

@Stable
class PlayerSidebarState {
    var visible by mutableStateOf(false)
    var groupsExpanded by mutableStateOf(false)
    var pane by mutableStateOf(SidebarPane.CHANNELS)
    var group by mutableStateOf(SIDEBAR_ALL)
    var query by mutableStateOf("")
    // -1 is the search box.
    var channelFocus by mutableIntStateOf(0)
    var groupFocus by mutableIntStateOf(0)
    var editingSearch by mutableStateOf(false)
    var nonce by mutableIntStateOf(0)

    fun touch() {
        nonce += 1
    }

    fun hide() {
        visible = false
        editingSearch = false
        groupsExpanded = false
        pane = SidebarPane.CHANNELS
    }
}

@Composable
internal fun PlayerChannelSidebar(
    state: PlayerSidebarState,
    groups: List<SidebarGroup>,
    entries: List<SidebarEntry>,
    playingKey: String?,
    nowTitle: (Channel) -> String?,
    searchFocus: FocusRequester,
    onSearchDone: () -> Unit,
) {
    val border = OsdPalette.panelBorder
    val line = 1.wdp
    Row(
        modifier = Modifier
            .fillMaxHeight()
            .background(OsdPalette.panel)
            .drawBehind { drawRect(border, topLeft = Offset(size.width - line.toPx(), 0f), size = Size(line.toPx(), size.height)) },
    ) {
        val motion = motionEnabled()
        AnimatedVisibility(
            visible = state.groupsExpanded,
            enter = if (motion) expandHorizontally(tween(250, easing = CssEase), expandFrom = Alignment.End) else EnterTransition.None,
            exit = if (motion) shrinkHorizontally(tween(250, easing = CssEase), shrinkTowards = Alignment.End) else ExitTransition.None,
        ) {
            GroupPanel(state, groups)
        }
        ChannelPanel(state, groups, entries, playingKey, nowTitle, searchFocus, onSearchDone)
    }
}

@Composable
private fun GroupPanel(state: PlayerSidebarState, groups: List<SidebarGroup>) {
    val colors = LocalIptvColors.current
    val list = rememberLazyListState()
    KeepVisible(list, state.groupFocus)
    val border = OsdPalette.panelBorder
    val line = 1.wdp
    Column(
        modifier = Modifier
            .fillMaxHeight()
            .widthIn(min = 280.wdp, max = 440.wdp)
            .width(360.wdp)
            .drawBehind { drawRect(border, topLeft = Offset(size.width - line.toPx(), 0f), size = Size(line.toPx(), size.height)) },
    ) {
        Text(
            stringResource(I18nR.string.common_groups),
            color = colors.accent,
            fontSize = 24.wsp,
            fontWeight = FontWeight.SemiBold,
            modifier = Modifier
                .fillMaxWidth()
                .drawBehind { drawRect(border, topLeft = Offset(0f, size.height - line.toPx()), size = Size(size.width, line.toPx())) }
                .padding(horizontal = 24.wdp, vertical = 20.wdp),
        )
        LazyColumn(state = list, contentPadding = PaddingValues(8.wdp)) {
            itemsIndexed(groups, key = { _, g -> g.id }) { index, g ->
                val focused = state.pane == SidebarPane.GROUPS && index == state.groupFocus
                val active = g.id == state.group
                val radius = WEB_RADIUS_PX.wdp
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(64.wdp)
                        .clip(RoundedCornerShape(radius))
                        .background(rowFill(focused, active))
                        .border(2.wdp, rowBorder(focused, active), RoundedCornerShape(radius))
                        .padding(horizontal = 12.wdp, vertical = 8.wdp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.wdp),
                ) {
                    Text(g.label, color = OsdPalette.panelText, fontSize = 22.wsp, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f))
                    Text(
                        g.count.toString(),
                        color = OsdPalette.panelTextSecondary,
                        fontSize = 16.wsp,
                        textAlign = TextAlign.Center,
                        modifier = Modifier
                            .widthIn(min = 32.wdp)
                            .clip(RoundedCornerShape(10.wdp))
                            .background(OsdPalette.chip)
                            .padding(horizontal = 6.wdp, vertical = 2.wdp),
                    )
                }
            }
        }
    }
}

@Composable
private fun ChannelPanel(
    state: PlayerSidebarState,
    groups: List<SidebarGroup>,
    entries: List<SidebarEntry>,
    playingKey: String?,
    nowTitle: (Channel) -> String?,
    searchFocus: FocusRequester,
    onSearchDone: () -> Unit,
) {
    val colors = LocalIptvColors.current
    val context = LocalContext.current
    val list = rememberLazyListState()
    KeepVisible(list, state.channelFocus.coerceAtLeast(0))
    val border = OsdPalette.panelBorder
    val line = 1.wdp
    val groupLabel = groups.firstOrNull { it.id == state.group }?.label ?: stringResource(I18nR.string.common_channels)
    Column(modifier = Modifier.fillMaxHeight().width(420.wdp)) {
        // .sidebar-channel-title: the group, and a chevron that nudges toward the groups.
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .background(colors.accent.copy(alpha = 0.06f))
                .drawBehind { drawRect(border, topLeft = Offset(0f, size.height - line.toPx()), size = Size(size.width, line.toPx())) }
                .padding(horizontal = 24.wdp, vertical = 20.wdp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(groupLabel, color = colors.accent, fontSize = 24.wsp, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f))
            val nudge = if (!state.groupsExpanded && motionEnabled()) {
                val t = rememberInfiniteTransition(label = "nudge")
                t.animateFloat(0f, -6f, infiniteRepeatable(tween(400, easing = CssEase), RepeatMode.Reverse), label = "nudge").value
            } else {
                0f
            }
            val nudgePx = with(androidx.compose.ui.platform.LocalDensity.current) { nudge.wdp.toPx() }
            val turn by animateFloatAsState(if (state.groupsExpanded) 180f else 0f, tween(180, easing = CssEase), label = "turn")
            Box(modifier = Modifier.size(28.wdp), contentAlignment = Alignment.Center) {
                Icon(
                    WebIcons.ChevronLeft,
                    contentDescription = null,
                    tint = if (state.groupsExpanded) colors.accent else OsdPalette.panelTextSecondary,
                    modifier = Modifier.size(24.wdp).graphicsLayer {
                        translationX = nudgePx
                        rotationZ = turn
                    },
                )
            }
        }
        SearchField(state, searchFocus, onSearchDone)
        LazyColumn(
            state = list,
            contentPadding = PaddingValues(8.wdp),
            verticalArrangement = Arrangement.spacedBy(4.wdp),
            modifier = Modifier.weight(1f),
        ) {
            itemsIndexed(entries, key = { i, e -> "${ChannelIdentity.channelExactStreamKey(e.channel)}#$i" }) { index, entry ->
                val ch = entry.channel
                val focused = state.pane == SidebarPane.CHANNELS && !state.editingSearch && index == state.channelFocus
                val playing = playingKey != null && ChannelIdentity.channelExactStreamKey(ch) == playingKey
                val radius = WEB_RADIUS_PX.wdp
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(84.wdp)
                        .clip(RoundedCornerShape(radius))
                        .background(rowFill(focused, playing))
                        .border(2.wdp, rowBorder(focused, playing), RoundedCornerShape(radius))
                        .padding(horizontal = 20.wdp, vertical = 12.wdp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(14.wdp),
                ) {
                    Text(
                        entry.number.toString(),
                        color = OsdPalette.panelTextMuted,
                        fontSize = 16.wsp,
                        textAlign = TextAlign.Center,
                        modifier = Modifier.widthIn(min = 40.wdp),
                    )
                    Box(modifier = Modifier.size(40.wdp), contentAlignment = Alignment.Center) {
                        if (ch.logo.isNotBlank()) {
                            val request = remember(ch.logo, context) { ImageRequest.Builder(context).data(ch.logo).size(CoilSize(80, 80)).build() }
                            AsyncImage(model = request, contentDescription = null, contentScale = ContentScale.Fit, modifier = Modifier.size(40.wdp).clip(RoundedCornerShape(4.wdp)))
                        } else {
                            Box(
                                modifier = Modifier.size(40.wdp).clip(RoundedCornerShape(4.wdp)).background(OsdPalette.panelBgTertiary),
                                contentAlignment = Alignment.Center,
                            ) {
                                Text(ch.name.take(1).uppercase(), color = colors.accent, fontSize = 20.wsp, fontWeight = FontWeight.SemiBold)
                            }
                        }
                    }
                    Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.wdp)) {
                        Text(ch.name, color = OsdPalette.panelText, fontSize = 24.wsp, lineHeight = 30.wsp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        val now = nowTitle(ch)
                        if (!now.isNullOrBlank()) {
                            Text(now, color = OsdPalette.panelTextSecondary, fontSize = 18.wsp, lineHeight = 22.wsp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        }
                    }
                }
            }
        }
    }
}

// .sidebar-search-input: OK on it opens the keyboard; Down or the keyboard's
// action goes back to the list.
@Composable
private fun SearchField(state: PlayerSidebarState, focus: FocusRequester, onDone: () -> Unit) {
    val colors = LocalIptvColors.current
    val focused = state.pane == SidebarPane.CHANNELS && state.channelFocus == -1
    val radius = WEB_RADIUS_PX.wdp
    val placeholder = stringResource(I18nR.string.search_sidebar_all)
    LaunchedEffect(state.editingSearch) {
        if (state.editingSearch) runCatching { focus.requestFocus() }
    }
    BasicTextField(
        value = state.query,
        onValueChange = {
            state.query = it
            state.touch()
        },
        singleLine = true,
        enabled = state.editingSearch,
        textStyle = TextStyle(color = OsdPalette.panelText, fontSize = 28.wsp),
        cursorBrush = SolidColor(colors.accent),
        keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
        keyboardActions = KeyboardActions(onSearch = { onDone() }),
        modifier = Modifier
            .padding(12.wdp)
            .fillMaxWidth()
            .focusRequester(focus)
            .onPreviewKeyEvent { ev ->
                if (ev.type == KeyEventType.KeyUp && (ev.key == Key.Back || ev.key == Key.Escape || ev.key == Key.DirectionDown)) {
                    onDone()
                    true
                } else {
                    ev.key == Key.DirectionDown
                }
            },
        decorationBox = { inner ->
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(radius))
                    .background(Color.White.copy(alpha = if (focused || state.editingSearch) 0.10f else 0.06f))
                    .border(2.wdp, if (focused || state.editingSearch) colors.accent else OsdPalette.panelBorder, RoundedCornerShape(radius))
                    .padding(horizontal = 16.wdp, vertical = 18.wdp),
            ) {
                if (state.query.isEmpty()) {
                    Text(placeholder, color = OsdPalette.panelTextMuted, fontSize = 28.wsp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
                inner()
            }
        },
    )
}

@Composable
private fun rowFill(focused: Boolean, current: Boolean): Color {
    val accent = LocalIptvColors.current.accent
    return when {
        focused && current -> accent.copy(alpha = 0.2f)
        focused -> Color.White.copy(alpha = 0.12f)
        current -> accent.copy(alpha = 0.1f)
        else -> Color.Transparent
    }
}

@Composable
private fun rowBorder(focused: Boolean, current: Boolean): Color {
    val colors = LocalIptvColors.current
    return when {
        focused && current -> colors.accent
        focused -> OsdPalette.panelText
        current -> colors.accentDim
        else -> Color.Transparent
    }
}

// Scroll just enough to show the focused row (the virtualized list's reveal).
@Composable
private fun KeepVisible(list: LazyListState, index: Int) {
    LaunchedEffect(index) {
        val info = list.layoutInfo
        val visible = info.visibleItemsInfo
        if (visible.isEmpty()) {
            list.scrollToItem(index.coerceAtLeast(0))
            return@LaunchedEffect
        }
        val first = visible.first().index
        val lastFull = visible.lastOrNull { it.offset + it.size <= info.viewportEndOffset }?.index ?: visible.last().index
        when {
            index < first -> list.animateScrollToItem(index)
            index > lastFull -> list.animateScrollToItem((index - (lastFull - first)).coerceAtLeast(0))
        }
    }
}
