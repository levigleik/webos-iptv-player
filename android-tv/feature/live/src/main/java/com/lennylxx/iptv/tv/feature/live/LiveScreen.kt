package com.lennylxx.iptv.tv.feature.live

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
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.VolumeOff
import androidx.compose.material.icons.automirrored.rounded.VolumeUp
import androidx.compose.material.icons.rounded.Favorite
import androidx.compose.material.icons.rounded.Radio
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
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
import androidx.compose.ui.viewinterop.AndroidView
import androidx.media3.ui.AspectRatioFrameLayout
import androidx.media3.ui.PlayerView
import coil3.compose.AsyncImage
import coil3.request.ImageRequest
import coil3.size.Size
import com.lennylxx.iptv.tv.core.designsystem.components.LiveBadge
import com.lennylxx.iptv.tv.core.designsystem.components.ParentalLockBadge
import com.lennylxx.iptv.tv.core.designsystem.components.TvFocusableSurface
import com.lennylxx.iptv.tv.core.designsystem.components.groupIconFor
import com.lennylxx.iptv.tv.core.designsystem.theme.LocalIptvColors
import com.lennylxx.iptv.tv.core.designsystem.theme.LocalIptvTypography
import com.lennylxx.iptv.tv.core.domain.ChannelIdentity
import com.lennylxx.iptv.tv.core.domain.EpgTimeIndex
import com.lennylxx.iptv.tv.core.i18n.R as I18nR
import com.lennylxx.iptv.tv.core.model.AppConfig
import com.lennylxx.iptv.tv.core.model.BuiltinChannelGroup
import com.lennylxx.iptv.tv.core.model.Channel
import com.lennylxx.iptv.tv.core.model.ChannelHealthRecord
import com.lennylxx.iptv.tv.core.model.ChannelHealthStatus
import com.lennylxx.iptv.tv.core.model.ChannelScope
import com.lennylxx.iptv.tv.core.model.PlaylistTab
import com.lennylxx.iptv.tv.core.model.Programme
import com.lennylxx.iptv.tv.core.model.UNCATEGORIZED_GROUP
import com.lennylxx.iptv.tv.core.player.PlayerUiState
import com.lennylxx.iptv.tv.core.player.SharedPlayerSession
import kotlinx.coroutines.delay
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

data class LiveGroupItem(
    val key: String,
    val label: String,
    val count: Int,
)

/**
 * Live TV channel browser + integrated Live Preview mirroring `src/components/channel-list.ts`
 * and `src/components/live-preview.ts`.
 * Displays current programme + progress bar per channel, next 4 programmes in LivePreviewPane,
 * Live-only Search button, parental lock badges, and channel health indicators.
 */
@Composable
fun LiveScreen(
    allChannels: List<Channel>,
    playlistTabs: List<PlaylistTab>,
    favoriteKeys: Set<String>,
    recentlyWatchedKeys: List<String>,
    programmesByEpgId: Map<String, List<Programme>> = emptyMap(),
    healthRecords: Map<String, ChannelHealthRecord> = emptyMap(),
    lockedChannelKeys: Set<String> = emptySet(),
    livePreviewEnabled: Boolean,
    playerSession: SharedPlayerSession,
    playerState: PlayerUiState,
    onSelectChannelFullscreen: (Channel, ChannelScope) -> Unit,
    onPreviewChannel: (Channel) -> Unit,
    onToggleFavorite: (Channel) -> Unit,
    onOpenLiveSearch: () -> Unit = {},
    onRevealDrawer: () -> Unit,
    onOpenSettings: () -> Unit,
    onDigitPressed: (Int) -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = LocalIptvColors.current
    val typo = LocalIptvTypography.current
    val context = LocalContext.current

    var selectedPlaylistId by remember { mutableStateOf<String?>(null) }
    var selectedGroupKey by remember { mutableStateOf(BuiltinChannelGroup.ALL.key) }
    var previewedChannel by remember { mutableStateOf<Channel?>(null) }
    var nowMs by remember { mutableLongStateOf(System.currentTimeMillis()) }

    LaunchedEffect(Unit) {
        while (true) {
            delay(30_000L)
            nowMs = System.currentTimeMillis()
        }
    }

    val playlistFiltered = remember(allChannels, selectedPlaylistId) {
        if (selectedPlaylistId == null) allChannels
        else allChannels.filter { selectedPlaylistId in it.playlistIds }
    }

    val allLabel = stringResource(I18nR.string.common_all)
    val favLabel = stringResource(I18nR.string.channel_favorites)
    val recentLabel = stringResource(I18nR.string.channel_recently_watched)
    val uncategorizedLabel = stringResource(I18nR.string.channel_uncategorized)

    val groups = remember(playlistFiltered, favoriteKeys, recentlyWatchedKeys, allLabel, favLabel, recentLabel, uncategorizedLabel) {
        val result = mutableListOf<LiveGroupItem>()
        result.add(LiveGroupItem(BuiltinChannelGroup.ALL.key, allLabel, playlistFiltered.size))
        val favCount = playlistFiltered.count { ChannelIdentity.channelKey(it) in favoriteKeys }
        result.add(LiveGroupItem(BuiltinChannelGroup.FAVORITES.key, favLabel, favCount))
        val recentSet = recentlyWatchedKeys.toSet()
        val recentCount = playlistFiltered.count { ChannelIdentity.channelKey(it) in recentSet }
        result.add(LiveGroupItem(BuiltinChannelGroup.RECENTLY_WATCHED.key, recentLabel, recentCount))

        val counts = linkedMapOf<String, Int>()
        for (ch in playlistFiltered) {
            counts[ch.group] = (counts[ch.group] ?: 0) + 1
        }
        for ((g, count) in counts) {
            val label = if (g == UNCATEGORIZED_GROUP) uncategorizedLabel else g
            result.add(LiveGroupItem("source:$g", label, count))
        }
        result
    }

    val visibleChannels = remember(playlistFiltered, selectedGroupKey, favoriteKeys, recentlyWatchedKeys) {
        when (selectedGroupKey) {
            BuiltinChannelGroup.ALL.key -> playlistFiltered
            BuiltinChannelGroup.FAVORITES.key -> playlistFiltered.filter { ChannelIdentity.channelKey(it) in favoriteKeys }
            BuiltinChannelGroup.RECENTLY_WATCHED.key -> {
                val byKey = playlistFiltered.associateBy { ChannelIdentity.channelKey(it) }
                recentlyWatchedKeys.mapNotNull { byKey[it] }
            }
            else -> {
                val rawGroup = selectedGroupKey.removePrefix("source:")
                playlistFiltered.filter { it.group == rawGroup }
            }
        }
    }

    val firstChannelFocus = remember { FocusRequester() }
    LaunchedEffect(visibleChannels.isNotEmpty()) {
        if (visibleChannels.isNotEmpty()) {
            runCatching { firstChannelFocus.requestFocus() }
        }
    }

    if (allChannels.isEmpty()) {
        EmptyLiveState(
            onOpenSettings = onOpenSettings,
            onRevealDrawer = onRevealDrawer,
            modifier = modifier,
        )
        return
    }

    val activeScope = ChannelScope(group = selectedGroupKey, playlist = selectedPlaylistId)

    Column(
        modifier = modifier
            .fillMaxSize()
            .background(colors.bgPrimary)
            .onPreviewKeyEvent { event ->
                if (event.type != KeyEventType.KeyUp) return@onPreviewKeyEvent false
                val digit = keyToDigit(event.key)
                if (digit != null) {
                    onDigitPressed(digit)
                    return@onPreviewKeyEvent true
                }
                if (event.key == Key.F3) {
                    onOpenLiveSearch()
                    return@onPreviewKeyEvent true
                }
                false
            }
            .padding(24.dp),
    ) {
        // Header strip: Search Live button + optional multi-playlist tab strip
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(bottom = 14.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            TvFocusableSurface(
                onClick = onOpenLiveSearch,
                modifier = Modifier.onPreviewKeyEvent { ev ->
                    if (ev.type == KeyEventType.KeyDown && ev.key == Key.DirectionLeft) {
                        onRevealDrawer()
                        true
                    } else false
                },
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 14.dp, vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    Icon(imageVector = Icons.Rounded.Search, contentDescription = null, tint = colors.accent, modifier = Modifier.size(18.dp))
                    Text(text = stringResource(I18nR.string.search_channels), style = typo.labelLarge, color = colors.textPrimary)
                }
            }

            if (playlistTabs.size > 1) {
                TvFocusableSurface(
                    onClick = { selectedPlaylistId = null },
                    selected = selectedPlaylistId == null,
                ) {
                    Text(
                        text = allLabel,
                        style = typo.labelLarge,
                        color = colors.textPrimary,
                        modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp),
                    )
                }
                for (tab in playlistTabs) {
                    TvFocusableSurface(
                        onClick = { selectedPlaylistId = tab.id },
                        selected = selectedPlaylistId == tab.id,
                    ) {
                        Text(
                            text = tab.name,
                            style = typo.labelLarge,
                            color = colors.textPrimary,
                            modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp),
                        )
                    }
                }
            }
        }

        Row(
            modifier = Modifier.fillMaxSize(),
            horizontalArrangement = Arrangement.spacedBy(18.dp),
        ) {
            // Left column: Groups rail
            LazyColumn(
                modifier = Modifier
                    .width(260.dp)
                    .fillMaxHeight()
                    .clip(RoundedCornerShape(14.dp))
                    .background(colors.bgSecondary)
                    .border(1.dp, colors.border, RoundedCornerShape(14.dp))
                    .onPreviewKeyEvent { event ->
                        if (event.type == KeyEventType.KeyDown && event.key == Key.DirectionLeft) {
                            onRevealDrawer()
                            true
                        } else {
                            false
                        }
                    },
                contentPadding = PaddingValues(12.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                itemsIndexed(groups, key = { _, item -> item.key }) { _, item ->
                    val isSelected = item.key == selectedGroupKey
                    TvFocusableSurface(
                        onClick = { selectedGroupKey = item.key },
                        selected = isSelected,
                        modifier = Modifier.fillMaxWidth(),
                        containerColor = Color.Transparent,
                        focusedContainerColor = colors.bgCard,
                    ) { focused ->
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 12.dp, vertical = 10.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                        ) {
                            Icon(
                                imageVector = groupIconFor(item.key, item.label),
                                contentDescription = null,
                                tint = if (focused || isSelected) colors.accent else colors.textMuted,
                                modifier = Modifier.size(18.dp),
                            )
                            Text(
                                text = item.label,
                                style = typo.bodyMedium,
                                color = if (focused || isSelected) colors.textPrimary else colors.textSecondary,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.weight(1f),
                            )
                            Text(text = item.count.toString(), style = typo.labelSmall, color = colors.textMuted)
                        }
                    }
                }
            }

            // Center column: Virtualized Channel List
            LazyColumn(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxHeight(),
                contentPadding = PaddingValues(vertical = 2.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                if (visibleChannels.isEmpty()) {
                    item {
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(48.dp),
                            contentAlignment = Alignment.Center,
                        ) {
                            Text(text = stringResource(I18nR.string.channel_empty), style = typo.titleMedium, color = colors.textMuted)
                        }
                    }
                } else {
                    itemsIndexed(
                        items = visibleChannels,
                        key = { idx, ch -> "${ChannelIdentity.channelExactStreamKey(ch)}_$idx" },
                    ) { idx, channel ->
                        val chKey = ChannelIdentity.channelKey(channel)
                        val isFav = chKey in favoriteKeys
                        val isLocked = chKey in lockedChannelKeys
                        val isNowPlaying = playerState.activeChannel?.let {
                            ChannelIdentity.channelExactStreamKey(it) == ChannelIdentity.channelExactStreamKey(channel)
                        } == true
                        val displayNum = channel.channelNumber ?: (idx + 1)
                        val curProg = remember(channel.id, programmesByEpgId, nowMs) {
                            programmesByEpgId[channel.id]?.let { EpgTimeIndex.currentProgramme(it, nowMs) }
                        }
                        val health = healthRecords[chKey]

                        TvFocusableSurface(
                            onClick = { onSelectChannelFullscreen(channel, activeScope) },
                            onLongClick = { onToggleFavorite(channel) },
                            selected = isNowPlaying,
                            focusRequester = if (idx == 0) firstChannelFocus else null,
                            onFocused = {
                                if (livePreviewEnabled && !isLocked && previewedChannel?.url != channel.url) {
                                    previewedChannel = channel
                                    onPreviewChannel(channel)
                                }
                            },
                            modifier = Modifier
                                .fillMaxWidth()
                                .onPreviewKeyEvent { event ->
                                    if (event.type == KeyEventType.KeyUp && event.key == Key.F2) {
                                        onToggleFavorite(channel)
                                        true
                                    } else {
                                        false
                                    }
                                },
                        ) {
                            Column(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 14.dp, vertical = 10.dp),
                                verticalArrangement = Arrangement.spacedBy(4.dp),
                            ) {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                                ) {
                                    Text(
                                        text = displayNum.toString(),
                                        style = typo.labelMedium,
                                        color = colors.textMuted,
                                        modifier = Modifier.width(38.dp),
                                    )
                                    if (channel.logo.isNotBlank()) {
                                        val logoReq = remember(channel.logo, context) {
                                            ImageRequest.Builder(context).data(channel.logo).size(Size(72, 72)).build()
                                        }
                                        AsyncImage(
                                            model = logoReq,
                                            contentDescription = null,
                                            contentScale = ContentScale.Fit,
                                            modifier = Modifier
                                                .size(34.dp)
                                                .clip(RoundedCornerShape(6.dp))
                                                .background(colors.bgSecondary),
                                        )
                                    }
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text(
                                            text = channel.name,
                                            style = typo.titleMedium,
                                            color = colors.textPrimary,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis,
                                        )
                                        Text(
                                            text = curProg?.title
                                                ?: if (channel.group == UNCATEGORIZED_GROUP) uncategorizedLabel else channel.group,
                                            style = typo.labelSmall,
                                            color = if (curProg != null) colors.textSecondary else colors.textMuted,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis,
                                        )
                                    }
                                    if (health != null) {
                                        val dotColor = when (health.status) {
                                            ChannelHealthStatus.HEALTHY -> colors.success
                                            ChannelHealthStatus.SUSPECT -> colors.warning
                                            ChannelHealthStatus.UNAVAILABLE -> colors.danger
                                        }
                                        Box(modifier = Modifier.size(8.dp).clip(CircleShape).background(dotColor))
                                    }
                                    if (isLocked) ParentalLockBadge()
                                    if (channel.radio) {
                                        Icon(imageVector = Icons.Rounded.Radio, contentDescription = null, tint = colors.accent, modifier = Modifier.size(18.dp))
                                    }
                                    if (isFav) {
                                        Icon(imageVector = Icons.Rounded.Favorite, contentDescription = null, tint = colors.warning, modifier = Modifier.size(18.dp))
                                    }
                                    if (isNowPlaying) LiveBadge()
                                }
                                if (curProg != null) {
                                    LinearProgressIndicator(
                                        progress = { EpgTimeIndex.progressFraction(curProg, nowMs) },
                                        modifier = Modifier.fillMaxWidth().height(2.5.dp),
                                        color = colors.accent,
                                        trackColor = colors.border,
                                    )
                                }
                            }
                        }
                    }
                }
            }

            // Right column: Live Preview Pane + Next 4 upcoming programmes
            if (livePreviewEnabled) {
                val previewCh = previewedChannel ?: playerState.activeChannel ?: visibleChannels.firstOrNull()
                val upcoming = remember(previewCh?.id, programmesByEpgId, nowMs) {
                    val progs = previewCh?.id?.let { programmesByEpgId[it] }.orEmpty()
                    EpgTimeIndex.upcomingProgrammes(progs, nowMs, AppConfig.Player.LIVE_PREVIEW_UPCOMING_COUNT)
                }
                LivePreviewPane(
                    channel = previewCh,
                    upcomingProgrammes = upcoming,
                    playerSession = playerSession,
                    playerState = playerState,
                    onWatchFullscreen = { ch -> onSelectChannelFullscreen(ch, activeScope) },
                    onToggleMute = { playerSession.setMuted(!playerState.isMuted) },
                    modifier = Modifier
                        .width(380.dp)
                        .fillMaxHeight(),
                )
            }
        }
    }
}

@Composable
private fun LivePreviewPane(
    channel: Channel?,
    upcomingProgrammes: List<Programme>,
    playerSession: SharedPlayerSession,
    playerState: PlayerUiState,
    onWatchFullscreen: (Channel) -> Unit,
    onToggleMute: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = LocalIptvColors.current
    val typo = LocalIptvTypography.current
    val timeFmt = remember { SimpleDateFormat("HH:mm", Locale.getDefault()) }

    Column(
        modifier = modifier
            .clip(RoundedCornerShape(14.dp))
            .background(colors.bgSecondary)
            .border(1.dp, colors.border, RoundedCornerShape(14.dp))
            .padding(14.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .aspectRatio(16f / 9f)
                .clip(RoundedCornerShape(10.dp))
                .background(Color.Black),
            contentAlignment = Alignment.Center,
        ) {
            if (channel != null && !channel.radio) {
                DisposableEffect(playerSession) { onDispose { } }
                AndroidView(
                    factory = { ctx ->
                        PlayerView(ctx).apply {
                            useController = false
                            resizeMode = AspectRatioFrameLayout.RESIZE_MODE_FIT
                            player = playerSession.exoPlayer
                        }
                    },
                    update = { view ->
                        if (view.player !== playerSession.exoPlayer) {
                            view.player = playerSession.exoPlayer
                        }
                    },
                    modifier = Modifier.fillMaxSize(),
                )
            } else if (channel != null) {
                Icon(imageVector = Icons.Rounded.Radio, contentDescription = null, tint = colors.accent, modifier = Modifier.size(48.dp))
            }
            Box(modifier = Modifier.align(Alignment.TopStart).padding(8.dp)) { LiveBadge() }
        }

        if (channel != null) {
            Text(text = channel.name, style = typo.titleLarge, color = colors.textPrimary, maxLines = 2, overflow = TextOverflow.Ellipsis)
            val streamMeta = listOfNotNull(
                playerState.streamInfo.resolutionLabel.takeIf { it.isNotEmpty() },
                playerState.streamInfo.hdrLabel.takeIf { it.isNotEmpty() },
                playerState.streamInfo.videoCodec.takeIf { it.isNotEmpty() },
            ).joinToString(" · ")
            if (streamMeta.isNotEmpty()) {
                Text(text = streamMeta, style = typo.labelMedium, color = colors.accent)
            }

            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                TvFocusableSurface(onClick = { onWatchFullscreen(channel) }) {
                    Text(
                        text = stringResource(I18nR.string.common_continue),
                        style = typo.labelLarge,
                        color = colors.textPrimary,
                        modifier = Modifier.padding(horizontal = 16.dp, vertical = 10.dp),
                    )
                }
                TvFocusableSurface(onClick = onToggleMute) {
                    Box(modifier = Modifier.padding(10.dp)) {
                        Icon(
                            imageVector = if (playerState.isMuted) Icons.AutoMirrored.Rounded.VolumeOff else Icons.AutoMirrored.Rounded.VolumeUp,
                            contentDescription = null,
                            tint = colors.textPrimary,
                            modifier = Modifier.size(20.dp),
                        )
                    }
                }
            }

            if (upcomingProgrammes.isNotEmpty()) {
                Text(text = "Up Next", style = typo.labelLarge, color = colors.textSecondary)
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    for (prog in upcomingProgrammes) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            Text(text = timeFmt.format(Date(prog.startMs)), style = typo.labelSmall, color = colors.accent)
                            Text(
                                text = prog.title,
                                style = typo.labelSmall,
                                color = colors.textSecondary,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.weight(1f),
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun EmptyLiveState(
    onOpenSettings: () -> Unit,
    onRevealDrawer: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = LocalIptvColors.current
    val typo = LocalIptvTypography.current
    val buttonFocus = remember { FocusRequester() }
    LaunchedEffect(Unit) { runCatching { buttonFocus.requestFocus() } }

    Box(
        modifier = modifier
            .fillMaxSize()
            .background(colors.bgPrimary)
            .onPreviewKeyEvent { ev ->
                if (ev.type == KeyEventType.KeyDown && ev.key == Key.DirectionLeft) {
                    onRevealDrawer()
                    true
                } else {
                    false
                }
            },
        contentAlignment = Alignment.Center,
    ) {
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            Text(text = stringResource(I18nR.string.channel_no_enabled_sources), style = typo.headlineMedium, color = colors.textPrimary)
            TvFocusableSurface(
                onClick = onOpenSettings,
                focusRequester = buttonFocus,
                focusedContainerColor = colors.accent,
            ) { focused ->
                Text(
                    text = stringResource(I18nR.string.common_settings),
                    style = typo.labelLarge,
                    color = if (focused) colors.bgPrimary else colors.textPrimary,
                    modifier = Modifier.padding(horizontal = 26.dp, vertical = 12.dp),
                )
            }
        }
    }
}

private fun keyToDigit(key: Key): Int? = when (key) {
    Key.Zero, Key.NumPad0 -> 0
    Key.One, Key.NumPad1 -> 1
    Key.Two, Key.NumPad2 -> 2
    Key.Three, Key.NumPad3 -> 3
    Key.Four, Key.NumPad4 -> 4
    Key.Five, Key.NumPad5 -> 5
    Key.Six, Key.NumPad6 -> 6
    Key.Seven, Key.NumPad7 -> 7
    Key.Eight, Key.NumPad8 -> 8
    Key.Nine, Key.NumPad9 -> 9
    else -> null
}
