package com.lennylxx.iptv.tv.feature.player

import androidx.annotation.OptIn
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.focusable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEvent
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.media3.common.util.UnstableApi
import androidx.media3.ui.AspectRatioFrameLayout
import androidx.media3.ui.PlayerView
import coil3.compose.AsyncImage
import com.lennylxx.iptv.tv.core.designsystem.components.WebFadeVisibility
import com.lennylxx.iptv.tv.core.designsystem.components.WebIcons
import com.lennylxx.iptv.tv.core.designsystem.components.WebSlideVisibility
import com.lennylxx.iptv.tv.core.designsystem.theme.LocalIptvColors
import com.lennylxx.iptv.tv.core.designsystem.theme.LocalIptvTypography
import com.lennylxx.iptv.tv.core.designsystem.theme.LocalOverlayColors
import com.lennylxx.iptv.tv.core.designsystem.theme.wdp
import com.lennylxx.iptv.tv.core.domain.ChannelIdentity
import com.lennylxx.iptv.tv.core.domain.EpgTimeIndex
import com.lennylxx.iptv.tv.core.domain.EpisodeCredits
import com.lennylxx.iptv.tv.core.domain.SeekPreviewResolver
import com.lennylxx.iptv.tv.core.domain.SeekScrub
import com.lennylxx.iptv.tv.core.domain.SubtitleSearchDomain
import com.lennylxx.iptv.tv.core.i18n.R as I18nR
import com.lennylxx.iptv.tv.core.model.AppConfig
import com.lennylxx.iptv.tv.core.model.AspectRatioMode
import com.lennylxx.iptv.tv.core.model.Channel
import com.lennylxx.iptv.tv.core.model.LivePlaybackStatus
import com.lennylxx.iptv.tv.core.model.OnlineSubtitleResult
import com.lennylxx.iptv.tv.core.model.Programme
import com.lennylxx.iptv.tv.core.model.ResumeKind
import com.lennylxx.iptv.tv.core.model.SidecarSubtitle
import com.lennylxx.iptv.tv.core.model.StreamInfo
import com.lennylxx.iptv.tv.core.model.VodQueueItem
import com.lennylxx.iptv.tv.core.player.PlayerUiState
import com.lennylxx.iptv.tv.core.player.SharedPlayerSession
import kotlinx.coroutines.delay

private enum class SubtitlePanel { NONE, SEARCH, OFFSET }

// A pending Left/Right seek: where it lands, its direction, and since when it is held.
private data class Scrub(val targetSecs: Double, val dir: Int, val sinceMs: Long)

private data class SeekRange(val min: Double, val max: Double)

/**
 * Fullscreen player, ported from `player.ts`, `player-osd.ts`, `player-menu.ts`
 * and `sidebar.ts`, with the routing `App.handleAction` gives them. The root
 * owns the keys and draws each surface's focus from its own index, as the
 * webOS focus scopes do; only the subtitle panels and the sidebar's search
 * box take real focus.
 */
@OptIn(UnstableApi::class)
@Composable
fun PlayerScreen(
    playerSession: SharedPlayerSession,
    playerState: PlayerUiState,
    channels: List<Channel>,
    favoriteKeys: Set<String>,
    osdTimeoutMs: Long,
    skipIntroSeconds: Int = AppConfig.Player.SKIP_INTRO_DEFAULT_SECS,
    upNextItem: VodQueueItem? = null,
    nextEpisode: VodQueueItem? = null,
    onlineSubResults: List<OnlineSubtitleResult> = emptyList(),
    isSearchingOnlineSubs: Boolean = false,
    onlineSubError: String? = null,
    programmesByEpgId: Map<String, List<Programme>> = emptyMap(),
    onSelectChannel: (Channel) -> Unit,
    onStepChannel: (delta: Int) -> Unit,
    onToggleFavorite: (Channel) -> Unit,
    onSelectAspectRatio: (AspectRatioMode) -> Unit,
    onSelectAudioTrack: (Int) -> Unit,
    onSelectSubtitleTrack: (Int) -> Unit,
    onSelectSidecarSubtitle: (SidecarSubtitle) -> Unit = {},
    onSearchOnlineSubtitles: (manualQuery: String?) -> Unit = {},
    onPickOnlineSubtitle: (OnlineSubtitleResult) -> Unit = {},
    onAdjustSubtitleOffset: (Double) -> Unit = {},
    onSelectSkipIntroSeconds: (Int) -> Unit = {},
    onPlayNextQueued: () -> Unit = {},
    onDismissUpNext: () -> Unit = {},
    onStepEpisode: (step: Int) -> Unit = {},
    onOpenGuide: () -> Unit,
    onOpenSettings: () -> Unit,
    onDigitPressed: (Int) -> Unit,
    onExitPlayer: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val rootFocus = remember { FocusRequester() }
    val searchFocus = remember { FocusRequester() }
    val state by rememberUpdatedState(playerState)

    var osdVisible by remember { mutableStateOf(true) }
    var osdNonce by remember { mutableIntStateOf(0) }
    var osdFocus by remember { mutableStateOf(OsdFocus.NONE) }
    var menuVisible by remember { mutableStateOf(false) }
    var menuMode by remember { mutableStateOf(PlayerMenuMode.MAIN) }
    var menuFocus by remember { mutableIntStateOf(0) }
    var menuNonce by remember { mutableIntStateOf(0) }
    val sidebar = remember { PlayerSidebarState() }
    var subtitlePanel by remember { mutableStateOf(SubtitlePanel.NONE) }
    var scrub by remember { mutableStateOf<Scrub?>(null) }
    var scrubNonce by remember { mutableIntStateOf(0) }
    var upNextLeft by remember(upNextItem?.itemId) { mutableIntStateOf(AppConfig.Player.UP_NEXT_COUNTDOWN_SECS) }
    var nextCardPeek by remember { mutableStateOf(false) }
    var nextCardFocused by remember { mutableStateOf(false) }
    var nextCardNonce by remember { mutableIntStateOf(0) }
    var nowMs by remember { mutableLongStateOf(System.currentTimeMillis()) }

    LaunchedEffect(Unit) {
        while (true) {
            delay(1000L)
            nowMs = System.currentTimeMillis()
        }
    }

    // --- Derived playback facts ---
    val vod = playerState.activeVod
    val isVod = vod != null
    val durationSecs = playerState.durationMs / 1000.0
    val positionSecs = playerState.positionMs / 1000.0
    val dvr = playerState.dvrWindow?.takeIf { it.available }
    val catchup = playerState.activeCatchup
    val seeksOnArrows = (isVod || catchup != null) && durationSecs > 0
    val seekRange: SeekRange? = when {
        dvr != null -> SeekRange(SeekScrub.oldestTarget(dvr), SeekScrub.goLiveTarget(dvr))
        durationSecs > 0 -> SeekRange(0.0, (durationSecs - AppConfig.Player.SEEK_END_PAD_SECS).coerceAtLeast(0.0))
        else -> null
    }
    val canSeek = osdVisible && (seeksOnArrows || dvr != null)
    val isEpisode = vod?.kind == ResumeKind.EPISODE && vod.watchlistOwner != null
    val skipAvailable = isEpisode && durationSecs > 0 && upNextItem == null
    // The next episode, offered over the credits: by itself for a moment, then
    // only with the OSD. An open subtitle panel belongs to this episode.
    val offeredNext = nextEpisode?.takeIf {
        vod != null && upNextItem == null && subtitlePanel == SubtitlePanel.NONE &&
            EpisodeCredits.offersNext(vod.kind, positionSecs, durationSecs)
    }
    val nextCardVisible = offeredNext != null && (nextCardPeek || osdVisible)
    val activeChannel = playerState.activeChannel
    val playingKey = activeChannel?.let { ChannelIdentity.channelExactStreamKey(it) }
    val channelNumber = remember(activeChannel, channels) {
        if (activeChannel == null) 0
        else activeChannel.channelNumber ?: (channels.indexOfFirst { ChannelIdentity.channelExactStreamKey(it) == playingKey } + 1)
    }

    val menuCtx = PlayerMenuContext(
        live = activeChannel != null && !isVod,
        skipAvailable = skipAvailable,
        skipSeconds = skipIntroSeconds,
        audioTracks = playerState.audioTracks,
        subtitleTracks = playerState.subtitleTracks.filter { it.index >= 0 },
        sidecars = vod?.subtitles.orEmpty(),
        activeSidecarName = playerState.externalSubtitleLabel,
        subtitleSearch = isVod,
        subtitleSyncAvailable = playerState.externalSubtitleLabel != null,
        speedAvailable = isVod,
        speed = playerState.playbackSpeed,
        aspect = playerState.aspectRatio,
    )
    val menuEntries = PlayerMenuModel.entries(menuMode, menuCtx)

    // Sidebar data
    val allLabel = stringResource(I18nR.string.common_all)
    val favLabel = stringResource(I18nR.string.channel_favorites)
    val uncategorized = stringResource(I18nR.string.channel_uncategorized)
    val groups = remember(channels, favoriteKeys, allLabel) { sidebarGroups(channels, favoriteKeys, allLabel, favLabel, uncategorized) }
    val sidebarEntries = remember(channels, favoriteKeys, sidebar.group, sidebar.query) {
        sidebarEntries(channels, favoriteKeys, sidebar.group, sidebar.query, uncategorized)
    }

    fun programmesOf(ch: Channel): List<Programme> = programmesByEpgId[ch.id].orEmpty()

    // --- Timers ---
    LaunchedEffect(osdVisible, osdNonce, playerState.isPaused, upNextItem) {
        // The OSD stays while paused (nothing to fall behind) and while Up Next counts down.
        if (osdVisible && !playerState.isPaused && upNextItem == null) {
            delay(osdTimeoutMs)
            osdVisible = false
            osdFocus = OsdFocus.NONE
        }
    }
    LaunchedEffect(offeredNext?.itemId, nextCardNonce) {
        nextCardPeek = offeredNext != null
        if (offeredNext == null) return@LaunchedEffect
        delay(AppConfig.Player.NEXT_EPISODE_PEEK_MS)
        nextCardPeek = false
    }
    LaunchedEffect(nextCardVisible) {
        if (!nextCardVisible) nextCardFocused = false
    }
    LaunchedEffect(menuVisible, menuNonce) {
        if (menuVisible) {
            delay(PlayerMenuModel.AUTO_HIDE_MS)
            menuVisible = false
        }
    }
    LaunchedEffect(sidebar.visible, sidebar.nonce, sidebar.editingSearch) {
        if (sidebar.visible && !sidebar.editingSearch) {
            delay(PlayerMenuModel.AUTO_HIDE_MS)
            sidebar.hide()
        }
    }
    LaunchedEffect(scrub, scrubNonce) {
        val pending = scrub ?: return@LaunchedEffect
        delay(AppConfig.Player.SEEK_COMMIT_DELAY_MS)
        playerSession.seekToMs((pending.targetSecs * 1000.0).toLong())
        scrub = null
    }
    LaunchedEffect(menuCtx.skipAvailable) {
        if (menuVisible && !PlayerMenuModel.pageStillApplies(menuMode, menuCtx)) menuVisible = false
    }
    LaunchedEffect(upNextItem?.itemId) {
        if (upNextItem == null) return@LaunchedEffect
        osdVisible = true
        while (upNextLeft > 0) {
            delay(1000L)
            upNextLeft -= 1
        }
        onPlayNextQueued()
    }
    LaunchedEffect(subtitlePanel, sidebar.editingSearch) {
        if (subtitlePanel == SubtitlePanel.NONE && !sidebar.editingSearch) runCatching { rootFocus.requestFocus() }
    }

    // --- Actions ---
    fun showOsd() {
        osdVisible = true
        osdNonce += 1
    }

    fun hideOsd() {
        osdVisible = false
        osdFocus = OsdFocus.NONE
    }

    fun openMenu(mode: PlayerMenuMode = PlayerMenuMode.MAIN) {
        sidebar.hide()
        osdFocus = OsdFocus.NONE
        nextCardFocused = false
        menuMode = mode
        menuFocus = PlayerMenuModel.initialFocus(mode, menuCtx)
        menuVisible = true
        menuNonce += 1
    }

    fun openMenuPage(mode: PlayerMenuMode) {
        menuMode = mode
        menuFocus = PlayerMenuModel.initialFocus(mode, menuCtx)
        menuNonce += 1
    }

    fun skipIntro(seconds: Int) {
        onSelectSkipIntroSeconds(seconds)
        skipIntroTargetSecs(state.positionMs / 1000.0, state.durationMs / 1000.0, seconds)?.let {
            playerSession.seekToMs((it * 1000.0).toLong())
        }
        showOsd()
    }

    fun pauseToggle() {
        playerSession.togglePlayPause()
        showOsd()
    }

    fun scrubBy(dir: Int) {
        val range = seekRange ?: return
        val prev = scrub
        val from = prev?.targetSecs ?: dvr?.currentSecs ?: positionSecs
        if (if (dir > 0) from >= range.max else from <= range.min) {
            if (osdVisible) osdNonce += 1
            return
        }
        val now = System.currentTimeMillis()
        val since = if (prev != null && prev.dir == dir) prev.sinceMs else now
        val step = SeekScrub.stepSeconds(now - since, range.max - range.min)
        scrub = Scrub(SeekScrub.clampTarget(from + dir * step, range.min, range.max), dir, since)
        scrubNonce += 1
        showOsd()
    }

    fun commitScrub(): Boolean {
        val pending = scrub ?: return false
        scrub = null
        playerSession.seekToMs((pending.targetSecs * 1000.0).toLong())
        showOsd()
        return true
    }

    fun selectMenuEntry(entry: MenuEntry) {
        menuNonce += 1
        when (entry) {
            is MenuEntry.Color -> {
                menuVisible = false
                when (entry.color) {
                    MenuColor.RED -> onOpenGuide()
                    MenuColor.GREEN -> activeChannel?.let(onToggleFavorite)
                    MenuColor.BLUE -> onOpenSettings()
                }
            }
            MenuEntry.OpenSkip -> openMenuPage(PlayerMenuMode.SKIP)
            MenuEntry.OpenAudio -> openMenuPage(PlayerMenuMode.AUDIO)
            MenuEntry.OpenSubtitles -> openMenuPage(PlayerMenuMode.SUBTITLES)
            MenuEntry.OpenAspect -> openMenuPage(PlayerMenuMode.ASPECT)
            MenuEntry.OpenSpeed -> openMenuPage(PlayerMenuMode.SPEED)
            MenuEntry.Back -> openMenuPage(PlayerMenuMode.MAIN)
            is MenuEntry.PickSkip -> {
                menuVisible = false
                if (skipAvailable) skipIntro(entry.seconds)
            }
            is MenuEntry.PickAudio -> {
                onSelectAudioTrack(entry.track.index)
                openMenuPage(PlayerMenuMode.MAIN)
            }
            is MenuEntry.PickSubtitle -> {
                onSelectSubtitleTrack(entry.track?.index ?: -1)
                openMenuPage(PlayerMenuMode.MAIN)
            }
            is MenuEntry.PickSidecar -> {
                onSelectSidecarSubtitle(entry.sidecar)
                openMenuPage(PlayerMenuMode.MAIN)
            }
            is MenuEntry.ActiveOnlineSubtitle -> openMenuPage(PlayerMenuMode.MAIN)
            is MenuEntry.PickAspect -> {
                onSelectAspectRatio(entry.mode)
                openMenuPage(PlayerMenuMode.MAIN)
            }
            is MenuEntry.PickSpeed -> {
                playerSession.setPlaybackSpeed(entry.rate)
                openMenuPage(PlayerMenuMode.MAIN)
            }
            MenuEntry.SearchOnline -> {
                menuVisible = false
                subtitlePanel = SubtitlePanel.SEARCH
                onSearchOnlineSubtitles(null)
            }
            MenuEntry.SubtitleSync -> {
                menuVisible = false
                subtitlePanel = SubtitlePanel.OFFSET
            }
        }
    }

    fun showSidebar() {
        menuVisible = false
        osdFocus = OsdFocus.NONE
        val idx = sidebarEntries.indexOfFirst { ChannelIdentity.channelExactStreamKey(it.channel) == playingKey }
        sidebar.channelFocus = if (idx >= 0) idx else 0
        sidebar.pane = SidebarPane.CHANNELS
        sidebar.visible = true
        sidebar.touch()
    }

    fun endSearch() {
        sidebar.editingSearch = false
        sidebar.channelFocus = if (sidebarEntries.isNotEmpty()) 0 else -1
        sidebar.touch()
    }

    // The sidebar's keys (`Sidebar.applyAction`).
    fun sidebarKey(key: Key) {
        sidebar.touch()
        when (key) {
            Key.DirectionLeft -> {
                if (!sidebar.groupsExpanded) {
                    sidebar.groupsExpanded = true
                    sidebar.groupFocus = groups.indexOfFirst { it.id == sidebar.group }.coerceAtLeast(0)
                }
                sidebar.pane = SidebarPane.GROUPS
            }
            Key.DirectionRight -> {
                if (sidebar.groupsExpanded) {
                    sidebar.groupsExpanded = false
                    sidebar.pane = SidebarPane.CHANNELS
                } else {
                    sidebar.hide()
                }
            }
            Key.DirectionUp, Key.ChannelUp -> if (sidebar.pane == SidebarPane.GROUPS) {
                sidebar.groupFocus = (sidebar.groupFocus - 1).coerceAtLeast(0)
            } else {
                sidebar.channelFocus = if (sidebar.channelFocus <= 0) -1 else sidebar.channelFocus - 1
            }
            Key.DirectionDown, Key.ChannelDown -> if (sidebar.pane == SidebarPane.GROUPS) {
                sidebar.groupFocus = (sidebar.groupFocus + 1).coerceAtMost(groups.size - 1)
            } else if (sidebar.channelFocus < sidebarEntries.size - 1) {
                sidebar.channelFocus += 1
            }
            else -> if (sidebar.pane == SidebarPane.GROUPS) {
                groups.getOrNull(sidebar.groupFocus)?.let { g ->
                    sidebar.group = g.id
                    sidebar.query = ""
                    sidebar.pane = SidebarPane.CHANNELS
                    val entries = sidebarEntries(channels, favoriteKeys, g.id, "", uncategorized)
                    val idx = entries.indexOfFirst { ChannelIdentity.channelExactStreamKey(it.channel) == playingKey }
                    sidebar.channelFocus = if (idx >= 0) idx else 0
                }
            } else if (sidebar.channelFocus == -1) {
                sidebar.editingSearch = true
            } else {
                sidebarEntries.getOrNull(sidebar.channelFocus)?.let { entry ->
                    sidebar.hide()
                    onSelectChannel(entry.channel)
                    showOsd()
                }
            }
        }
    }

    // `PlayerOsd.handleMenuAction`: true when the top-right buttons took the key.
    fun osdButtonsKey(key: Key): Boolean {
        if (osdFocus == OsdFocus.NONE) return false
        if (osdFocus == OsdFocus.SKIP && !skipAvailable) osdFocus = OsdFocus.MENU
        osdNonce += 1
        val onSkip = osdFocus == OsdFocus.SKIP
        return when (key) {
            Key.DirectionCenter, Key.Enter, Key.NumPadEnter -> {
                osdFocus = OsdFocus.NONE
                if (onSkip) openMenu(PlayerMenuMode.SKIP) else openMenu()
                true
            }
            Key.DirectionLeft -> if (!onSkip && skipAvailable) {
                osdFocus = OsdFocus.SKIP
                true
            } else if (onSkip) {
                true
            } else {
                osdFocus = OsdFocus.NONE
                false
            }
            Key.DirectionRight -> if (onSkip) {
                osdFocus = OsdFocus.MENU
                true
            } else {
                osdFocus = OsdFocus.NONE
                false
            }
            Key.DirectionDown -> {
                osdFocus = OsdFocus.NONE
                true
            }
            Key.DirectionUp -> true
            else -> false
        }
    }

    // A seek still waiting to land belongs to the episode left.
    fun stepEpisode(step: Int) {
        scrub = null
        onStepEpisode(step)
    }

    // Down's way into the card, which never takes the keys by itself.
    fun focusNextCard() {
        if (nextCardVisible) {
            nextCardFocused = true
            nextCardNonce += 1
            osdNonce += 1
        } else if (offeredNext != null) {
            showOsd()
        }
    }

    // `NextEpisodeCard.handleAction`: true when the focused card took the key.
    fun nextCardKey(key: Key): Boolean {
        if (!nextCardFocused || !nextCardVisible) return false
        return when (key) {
            Key.DirectionCenter, Key.Enter, Key.NumPadEnter -> {
                nextCardFocused = false
                stepEpisode(1)
                true
            }
            Key.DirectionDown -> {
                focusNextCard()
                true
            }
            Key.DirectionUp -> {
                nextCardFocused = false
                true
            }
            else -> {
                nextCardFocused = false
                false
            }
        }
    }

    fun focusOsdMenu(): Boolean {
        if (!osdVisible || upNextItem != null) return false
        osdFocus = OsdFocus.MENU
        osdNonce += 1
        return true
    }

    fun handleBack() {
        when {
            sidebar.visible -> if (sidebar.groupsExpanded) {
                sidebar.groupsExpanded = false
                sidebar.pane = SidebarPane.CHANNELS
                sidebar.touch()
            } else {
                sidebar.hide()
            }
            menuVisible -> if (menuMode != PlayerMenuMode.MAIN) openMenuPage(PlayerMenuMode.MAIN) else menuVisible = false
            nextCardFocused && nextCardVisible -> {
                nextCardFocused = false
                nextCardPeek = false
            }
            scrub != null -> {
                scrub = null
                if (osdVisible) osdNonce += 1
            }
            upNextItem != null -> onDismissUpNext()
            // A paused stream's OSD never hides by itself: Back clears the picture first.
            playerState.isPaused && osdVisible -> hideOsd()
            else -> onExitPlayer()
        }
    }

    fun handleGreen() {
        when (greenKeyAction(skipAvailable, menuVisible, menuMode, sidebar.visible)) {
            GreenKey.PICK_FOCUSED_SKIP -> menuEntries.getOrNull(menuFocus)?.let { selectMenuEntry(it) }
            GreenKey.OPEN_SKIP -> openMenu(PlayerMenuMode.SKIP)
            GreenKey.TOGGLE_FAVORITE -> activeChannel?.let(onToggleFavorite)
            GreenKey.NONE -> Unit
        }
    }

    fun isOk(key: Key) = key == Key.DirectionCenter || key == Key.Enter || key == Key.NumPadEnter

    fun onKeyDown(key: Key): Boolean {
        playerKeyToDigit(key)?.let {
            if (acceptsChannelDigits(vod)) onDigitPressed(it)
            return true
        }
        when (key) {
            Key.ProgramRed -> {
                onOpenGuide()
                return true
            }
            Key.ProgramBlue -> {
                onOpenSettings()
                return true
            }
            Key.ProgramYellow, Key.Menu -> {
                if (menuVisible) menuVisible = false else openMenu()
                return true
            }
            Key.ProgramGreen -> {
                handleGreen()
                return true
            }
            Key.MediaPlayPause -> {
                pauseToggle()
                return true
            }
            Key.MediaPlay -> {
                if (state.isPaused) pauseToggle()
                return true
            }
            Key.MediaPause -> {
                if (!state.isPaused) pauseToggle()
                return true
            }
            Key.MediaRewind -> {
                if (dvr != null) {
                    playerSession.seekToMs((SeekScrub.oldestTarget(dvr) * 1000.0).toLong())
                    showOsd()
                }
                return true
            }
            Key.MediaFastForward -> {
                if (dvr != null) {
                    playerSession.seekToMs((SeekScrub.goLiveTarget(dvr) * 1000.0).toLong())
                    showOsd()
                }
                return true
            }
            else -> Unit
        }
        val arrowsOrOk = key == Key.DirectionLeft || key == Key.DirectionRight || key == Key.DirectionUp ||
            key == Key.DirectionDown || isOk(key) || key == Key.ChannelUp || key == Key.ChannelDown
        if (!arrowsOrOk) return false

        // Up Next: OK plays it now; the rest wait.
        if (upNextItem != null && !menuVisible && !sidebar.visible) {
            if (isOk(key)) onPlayNextQueued()
            return true
        }

        if (menuVisible) {
            menuNonce += 1
            when {
                key == Key.DirectionUp -> menuFocus = (menuFocus - 1).coerceAtLeast(0)
                key == Key.DirectionDown -> menuFocus = (menuFocus + 1).coerceAtMost(menuEntries.size - 1)
                isOk(key) -> menuEntries.getOrNull(menuFocus)?.let { selectMenuEntry(it) }
                key == Key.DirectionLeft || key == Key.DirectionRight -> menuVisible = false
            }
            return true
        }
        if (sidebar.visible) {
            sidebarKey(key)
            return true
        }
        if (osdButtonsKey(key)) return true
        if (nextCardKey(key)) return true

        if (isVod) {
            when {
                isOk(key) -> if (!commitScrub()) {
                    if (canSeek) pauseToggle() else if (osdVisible) hideOsd() else showOsd()
                }
                key == Key.DirectionLeft -> scrubBy(-1)
                key == Key.DirectionRight -> scrubBy(1)
                // No channels to step through: Up shows the OSD, then reaches its settings button.
                key == Key.DirectionUp -> if (!osdVisible || !focusOsdMenu()) showOsd()
                key == Key.DirectionDown -> focusNextCard()
                key == Key.ChannelUp -> stepEpisode(1)
                key == Key.ChannelDown -> stepEpisode(-1)
            }
            return true
        }

        // Live: catch-up seeks on Left/Right; a DVR window only while the OSD is up.
        if ((key == Key.DirectionLeft || key == Key.DirectionRight) && (canSeek || seeksOnArrows)) {
            scrubBy(if (key == Key.DirectionLeft) -1 else 1)
            return true
        }
        when {
            key == Key.DirectionLeft -> showSidebar()
            // Only Yellow and the OSD's settings button open the menu; Right brings up the OSD.
            key == Key.DirectionRight -> showOsd()
            isOk(key) -> if (!commitScrub()) {
                if (canSeek) pauseToggle() else if (osdVisible) hideOsd() else showOsd()
            }
            key == Key.DirectionUp -> if (!(canSeek && focusOsdMenu())) {
                onStepChannel(-1)
                showOsd()
            }
            key == Key.ChannelUp -> {
                onStepChannel(-1)
                showOsd()
            }
            key == Key.DirectionDown || key == Key.ChannelDown -> {
                onStepChannel(1)
                showOsd()
            }
        }
        return true
    }

    Box(
        modifier = modifier
            .fillMaxSize()
            .background(Color.Black)
            .focusRequester(rootFocus)
            .focusable()
            .onPreviewKeyEvent { event: KeyEvent ->
                // The subtitle panels and the sidebar's keyboard own their keys.
                if (subtitlePanel != SubtitlePanel.NONE || sidebar.editingSearch) return@onPreviewKeyEvent false
                when {
                    event.key == Key.Back || event.key == Key.Escape -> {
                        if (event.type == KeyEventType.KeyUp) handleBack()
                        true
                    }
                    event.type == KeyEventType.KeyDown -> onKeyDown(event.key)
                    // Swallow the release of every key the player acts on.
                    else -> event.key != Key.VolumeUp && event.key != Key.VolumeDown && event.key != Key.VolumeMute
                }
            },
        contentAlignment = Alignment.Center,
    ) {
        if (playerState.isRadio) {
            RadioPresentation(channel = activeChannel)
        } else {
            val aspectModifier = when (playerState.aspectRatio) {
                AspectRatioMode.RATIO_16_9 -> Modifier.aspectRatio(16f / 9f)
                AspectRatioMode.RATIO_4_3 -> Modifier.aspectRatio(4f / 3f)
                AspectRatioMode.AUTO, AspectRatioMode.ZOOM -> Modifier.fillMaxSize()
            }
            AndroidView(
                factory = { ctx ->
                    PlayerView(ctx).apply {
                        useController = false
                        keepScreenOn = true
                        player = playerSession.exoPlayer
                    }
                },
                update = { view ->
                    if (view.player !== playerSession.exoPlayer) view.player = playerSession.exoPlayer
                    view.resizeMode = when (playerState.aspectRatio) {
                        AspectRatioMode.AUTO -> AspectRatioFrameLayout.RESIZE_MODE_FIT
                        AspectRatioMode.ZOOM -> AspectRatioFrameLayout.RESIZE_MODE_ZOOM
                        AspectRatioMode.RATIO_16_9, AspectRatioMode.RATIO_4_3 -> AspectRatioFrameLayout.RESIZE_MODE_FILL
                    }
                },
                modifier = aspectModifier,
            )
        }

        if (playerState.activeOverlayCues.isNotEmpty()) {
            StyledAssSubtitleOverlay(cues = playerState.activeOverlayCues)
        }

        if (playerState.status == LivePlaybackStatus.LOADING || playerState.status == LivePlaybackStatus.BUFFERING || playerState.resyncing) {
            CircularProgressIndicator(color = LocalIptvColors.current.accent, modifier = Modifier.size(48.dp))
        }

        // --- The info bar ---
        val message = when {
            playerState.reconnectAttempt > 0 && playerState.status != LivePlaybackStatus.PLAYING -> stringResource(I18nR.string.player_reconnecting)
            playerState.status == LivePlaybackStatus.ERROR && playerState.errorMessage != null -> playerState.errorMessage
            else -> null
        }
        WebFadeVisibility(visible = osdVisible || message != null || upNextItem != null, modifier = Modifier.fillMaxSize()) {
            Box(modifier = Modifier.fillMaxSize()) {
                val subtitlesTrack = stringResource(I18nR.string.player_subtitles_track, "%s")
                val tags = streamTags(
                    playerState.streamInfo,
                    playerState,
                    stringResource(I18nR.string.player_audio_track),
                    stringResource(I18nR.string.common_off),
                ) { name -> subtitlesTrack.replace("%s", name) }
                val scrubUi = scrub?.let { pending -> scrubUi(pending, positionSecs, durationSecs, dvr, catchup?.startMs, playerState, activeChannel, liveLabel = stringResource(I18nR.string.common_live)) }
                when {
                    message != null -> OsdMessage(message, Modifier.align(Alignment.BottomCenter))
                    upNextItem != null -> {
                        val heading = vodHeading(upNextItem)
                        val poster = upNextItem.kind == ResumeKind.VOD ||
                            (!upNextItem.watchlistOwner?.poster.isNullOrBlank() && upNextItem.poster == upNextItem.watchlistOwner?.poster)
                        UpNextOsd(heading.first, heading.second, upNextItem.poster, poster, upNextLeft, focusPlay = true, modifier = Modifier.align(Alignment.BottomStart))
                    }
                    vod != null -> {
                        val heading = vodHeading(vod)
                        VodOsd(
                            title = heading.first,
                            detail = heading.second,
                            tags = tags,
                            paused = playerState.isPaused,
                            positionSecs = positionSecs,
                            durationSecs = durationSecs,
                            scrub = scrubUi,
                            skipAvailable = skipAvailable,
                            focus = osdFocus,
                        )
                    }
                    activeChannel != null -> {
                        val progs = remember(activeChannel.id, programmesByEpgId) { programmesOf(activeChannel) }
                        val now = if (catchup == null) EpgTimeIndex.currentProgramme(progs, nowMs) else null
                        val next = if (catchup == null) EpgTimeIndex.upcomingProgrammes(progs, nowMs, 1).firstOrNull() else null
                        LiveOsd(
                            channelNumber = channelNumber,
                            channelLogo = activeChannel.logo,
                            channelName = activeChannel.name,
                            tags = tags,
                            now = now,
                            next = next,
                            nowMs = nowMs,
                            dvr = dvr?.let { w ->
                                val span = (w.endSecs - w.startSecs).coerceAtLeast(1.0)
                                LiveDvrUi(((w.currentSecs - w.startSecs) / span).toFloat(), w.endSecs - w.currentSecs, w.atLiveEdge)
                            },
                            catchup = catchup?.let { c ->
                                CatchupUi(c.title, c.icon, c.description, c.startMs, c.endMs, positionSecs, if (durationSecs > 0) durationSecs else (c.endMs - c.startMs) / 1000.0)
                            },
                            scrub = scrubUi,
                            paused = playerState.isPaused,
                            modifier = Modifier.align(Alignment.BottomStart),
                        )
                        // The settings button floats at the top right while the bar shows.
                        MenuButton(focused = osdFocus == OsdFocus.MENU, modifier = Modifier.align(Alignment.TopEnd).padding(top = 56.wdp, end = 80.wdp))
                    }
                }
            }
        }

        if (offeredNext != null && nextCardVisible) {
            val heading = vodHeading(offeredNext)
            NextEpisodeCard(
                title = heading.second.ifBlank { heading.first },
                image = offeredNext.poster,
                focused = nextCardFocused,
                modifier = Modifier.align(Alignment.BottomEnd),
            )
        }

        // --- Channel list (left) ---
        WebSlideVisibility(visible = sidebar.visible, fromStart = true, modifier = Modifier.align(Alignment.CenterStart)) {
            PlayerChannelSidebar(
                state = sidebar,
                groups = groups,
                entries = sidebarEntries,
                playingKey = playingKey,
                nowTitle = { ch -> EpgTimeIndex.currentProgramme(programmesOf(ch), nowMs)?.title },
                searchFocus = searchFocus,
                onSearchDone = { endSearch() },
            )
        }

        // --- Settings panel (right) ---
        WebSlideVisibility(visible = menuVisible, fromStart = false, modifier = Modifier.align(Alignment.CenterEnd)) {
            PlayerMenuPanel(
                mode = menuMode,
                entries = menuEntries,
                focusIndex = menuFocus,
                ctx = menuCtx,
                playingName = if (menuCtx.live) activeChannel?.name else null,
            )
        }

        if (subtitlePanel == SubtitlePanel.SEARCH) {
            val cleanedTitle = remember(playerState.title, vod) {
                SubtitleSearchDomain.cleanTitle(playerState.title, vod?.kind ?: ResumeKind.VOD).title
            }
            SubtitleSearchOverlay(
                initialQuery = cleanedTitle,
                isSearching = isSearchingOnlineSubs,
                results = onlineSubResults,
                errorMessage = onlineSubError,
                onSearch = { manual -> onSearchOnlineSubtitles(manual) },
                onPickResult = { picked ->
                    onPickOnlineSubtitle(picked)
                    subtitlePanel = SubtitlePanel.NONE
                },
                onDismiss = {
                    subtitlePanel = SubtitlePanel.NONE
                    openMenu(PlayerMenuMode.SUBTITLES)
                },
            )
        }
        if (subtitlePanel == SubtitlePanel.OFFSET) {
            SubtitleOffsetOverlay(
                offsetSecs = playerState.subtitleOffsetSecs,
                onAdjustOffset = onAdjustSubtitleOffset,
                onDismiss = { subtitlePanel = SubtitlePanel.NONE },
            )
        }
    }
}

/** An episode reads as its series over "S1 E2 · Title" (`vodHeading`). */
internal fun vodHeading(item: VodQueueItem): Pair<String, String> {
    val series = item.watchlistOwner?.name
    val season = item.searchMeta?.season
    val episode = item.searchMeta?.episode
    if (!series.isNullOrBlank() && season != null && episode != null) {
        val code = "S$season E$episode"
        // Items queued before the title was stored bare carry "S1 E2 · Title".
        val title = item.episodeTitle?.replace(Regex("^S\\d+ E\\d+(\\s*·\\s*)?"), "")
            ?: Regex(" — S\\d+E\\d+ — (.+)$").find(item.title)?.groupValues?.get(1)
        return series to (if (!title.isNullOrBlank()) "$code · $title" else code)
    }
    return item.title to ""
}

private fun streamTags(
    info: StreamInfo,
    state: PlayerUiState,
    audioLabel: String,
    offLabel: String,
    subtitlesText: (String) -> String,
): OsdStreamTags {
    val tags = buildList {
        StreamLabels.resolution(info.height)?.let { add(it) }
        StreamLabels.hdr(info.hdrLabel)?.let { add(it) }
        if (info.frameRate > 0f) add("${Math.round(info.frameRate)}fps")
        StreamLabels.codec(info.videoCodec)?.let { add(it) }
        StreamLabels.codec(info.audioCodec)?.let { add(it) }
    }
    val texts = buildList {
        // One track has nothing to choose from; the TV's readout leaves it out too.
        if (state.audioTracks.size > 1) {
            val active = state.audioTracks.firstOrNull { it.active } ?: state.audioTracks.first()
            val label = active.label.ifBlank { audioLabel }
            val name = "$label (${state.audioTracks.size})"
            add(if (name.startsWith(audioLabel)) name else "$audioLabel: $name")
        }
        val subs = state.subtitleTracks.filter { it.index >= 0 }
        val externalLabel = state.externalSubtitleLabel
        if (externalLabel != null || subs.isNotEmpty()) {
            val active = subs.firstOrNull { it.active }
            val shortExternal = externalLabel?.substringBefore(" · ")?.ifBlank { externalLabel }
            val base = shortExternal ?: active?.label ?: offLabel
            val count = subs.size + (if (externalLabel != null) 1 else 0)
            add(subtitlesText(if (count > 1) "$base ($count)" else base))
        }
    }
    return OsdStreamTags(tags, texts)
}

private fun scrubUi(
    pending: Scrub,
    positionSecs: Double,
    durationSecs: Double,
    dvr: com.lennylxx.iptv.tv.core.model.DvrWindow?,
    catchupStartMs: Long?,
    state: PlayerUiState,
    channel: Channel?,
    liveLabel: String,
): OsdScrub {
    val fraction: Float
    val label: String
    if (dvr != null) {
        val span = (dvr.endSecs - dvr.startSecs).coerceAtLeast(1.0)
        fraction = ((pending.targetSecs - dvr.startSecs) / span).toFloat()
        val behind = dvr.endSecs - pending.targetSecs
        label = if (behind < 1) liveLabel else "-${formatPosition(behind)}"
    } else {
        fraction = if (durationSecs > 0) (pending.targetSecs / durationSecs).toFloat() else 0f
        label = formatPosition(pending.targetSecs)
    }
    val from = dvr?.currentSecs ?: positionSecs
    val delta = pending.targetSecs - from
    val deltaText = if (kotlin.math.abs(delta) < 1) "" else "${if (delta > 0) "+" else "-"}${formatPosition(kotlin.math.abs(delta))}"
    val url = state.currentPlaybackUrl.ifBlank { channel?.url.orEmpty() }
    val thumb = if (channel != null && url.isNotBlank()) {
        val utc = catchupStartMs?.let { it / 1000L + pending.targetSecs.toLong() }
            ?: (System.currentTimeMillis() / 1000L - (dvr?.let { (it.endSecs - pending.targetSecs).toLong() } ?: 0L))
        SeekPreviewResolver.resolveThumbnailUrl(streamUrl = url, catchupType = channel.catchup, explicitTemplate = channel.seekPreview, targetUtcSecs = utc)
    } else {
        null
    }
    return OsdScrub(fraction, label, deltaText, thumb)
}

/** An audio-only channel: its logo and name; the info bar tells its state. */
@Composable
fun RadioPresentation(channel: Channel?) {
    val colors = LocalIptvColors.current
    val typo = LocalIptvTypography.current
    Box(
        modifier = Modifier.fillMaxSize().background(Brush.radialGradient(colors = listOf(colors.bgTertiary, colors.bgPrimary))),
        contentAlignment = Alignment.Center,
    ) {
        Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(16.dp)) {
            if (channel != null && channel.logo.isNotBlank()) {
                AsyncImage(
                    model = channel.logo,
                    contentDescription = null,
                    contentScale = ContentScale.Fit,
                    modifier = Modifier.size(120.dp).clip(RoundedCornerShape(18.dp)).background(colors.bgSecondary).padding(12.dp),
                )
            } else {
                Icon(imageVector = WebIcons.Audio, contentDescription = null, tint = colors.accent, modifier = Modifier.size(72.dp))
            }
            Text(text = channel?.name.orEmpty(), style = typo.displayLarge, color = colors.textPrimary)
        }
    }
}

@Composable
fun NumberEntryOverlay(digits: String, modifier: Modifier = Modifier) {
    if (digits.isEmpty()) return
    val colors = LocalIptvColors.current
    val overlay = LocalOverlayColors.current
    val typo = LocalIptvTypography.current
    Box(
        modifier = modifier
            .clip(RoundedCornerShape(14.dp))
            .background(overlay.surfaceElevated)
            .border(2.dp, colors.accent, RoundedCornerShape(14.dp))
            .padding(horizontal = 24.dp, vertical = 12.dp),
    ) {
        Text(text = digits, style = typo.displayLarge, color = colors.accent)
    }
}

private fun playerKeyToDigit(key: Key): Int? = when (key) {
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
