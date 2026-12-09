package com.lennylxx.iptv.tv.feature.epg

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.NotificationsActive
import androidx.compose.material.icons.rounded.Replay
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.lennylxx.iptv.tv.core.designsystem.components.LiveBadge
import com.lennylxx.iptv.tv.core.designsystem.components.ParentalLockBadge
import com.lennylxx.iptv.tv.core.designsystem.components.TvFocusableSurface
import com.lennylxx.iptv.tv.core.designsystem.components.TvModalContainer
import com.lennylxx.iptv.tv.core.designsystem.theme.LocalIptvColors
import com.lennylxx.iptv.tv.core.designsystem.theme.LocalIptvTypography
import com.lennylxx.iptv.tv.core.domain.CatchupUrlBuilder
import com.lennylxx.iptv.tv.core.domain.ChannelIdentity
import com.lennylxx.iptv.tv.core.domain.EpgTimeIndex
import com.lennylxx.iptv.tv.core.domain.TextSearch
import com.lennylxx.iptv.tv.core.i18n.R as I18nR
import com.lennylxx.iptv.tv.core.model.CatchupInfo
import com.lennylxx.iptv.tv.core.model.CatchupProgressEntry
import com.lennylxx.iptv.tv.core.model.Channel
import com.lennylxx.iptv.tv.core.model.Programme
import com.lennylxx.iptv.tv.core.model.Reminder
import com.lennylxx.iptv.tv.core.model.TzMode
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale
import java.util.TimeZone

private const val DAY_MS = 24L * 60 * 60 * 1000

/**
 * 3-pane Program Guide (EPG) mirroring `src/components/epg-grid.ts` + `catchup-resume-prompt.ts`.
 * - Auto-derived day strip from loaded EPG bounds + live clock ticker + "Today" shortcut (Green / button)
 * - Full EPG ID / alias resolution + TzMode (DEVICE / FEED) + per-source & per-channel time offsets
 * - Off-main-thread search result IDs, CH+/- 10-row paging, catch-up retention/ID check,
 *   safe Back=cancel resume prompt, and program reminders.
 */
@Composable
fun EpgScreen(
    channels: List<Channel>,
    programmesByEpgId: Map<String, List<Programme>>,
    sourceUrlByEpgId: Map<String, String> = emptyMap(),
    lowerIdToActual: Map<String, String> = emptyMap(),
    aliasToEpgId: Map<String, String> = emptyMap(),
    epgOffsetsByUrl: Map<String, Int> = emptyMap(),
    feedTzOffsetBySource: Map<String, Int> = emptyMap(),
    tzMode: TzMode = TzMode.DEVICE,
    minEpgMs: Long? = null,
    maxEpgMs: Long? = null,
    matchedSearchEpgIds: Set<String>? = null,
    onSearchQueryChanged: (String) -> Unit = {},
    catchupProgress: List<CatchupProgressEntry>,
    reminders: List<Reminder>,
    lockedChannelKeys: Set<String> = emptySet(),
    onWatchLive: (Channel) -> Unit,
    onPlayCatchup: (Channel, CatchupInfo) -> Unit,
    onToggleReminder: (Channel, Programme) -> Unit,
    onOpenReminderManager: () -> Unit,
    onRevealDrawer: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = LocalIptvColors.current
    val typo = LocalIptvTypography.current
    val scope = rememberCoroutineScope()
    val searchFocus = remember { FocusRequester() }

    var nowMs by remember { mutableLongStateOf(System.currentTimeMillis()) }
    LaunchedEffect(Unit) {
        while (true) {
            delay(60_000L)
            nowMs = System.currentTimeMillis()
        }
    }

    val todayStartMs = remember(nowMs) { startOfDayMs(nowMs) }
    val dayOffsets = remember(todayStartMs, minEpgMs, maxEpgMs) {
        val minOff = minEpgMs?.let { (((it - todayStartMs) / DAY_MS).toInt()).coerceIn(-7, 0) } ?: -3
        val maxOff = maxEpgMs?.let { (((it - todayStartMs) / DAY_MS).toInt()).coerceIn(0, 7) } ?: 3
        val lo = minOf(minOff, 0)
        val hi = maxOf(maxOff, 0)
        (lo..hi).toList().ifEmpty { (-3..3).toList() }
    }

    var selectedDayOffset by remember { mutableIntStateOf(0) }
    var searchQuery by remember { mutableStateOf("") }
    var selectedChannelIndex by remember { mutableIntStateOf(0) }
    var focusedProgramme by remember { mutableStateOf<Programme?>(null) }
    var pendingResume by remember { mutableStateOf<Pair<Channel, CatchupInfo>?>(null) }

    val channelListState = rememberLazyListState()
    val availableEpgIds = remember(programmesByEpgId) { programmesByEpgId.keys }
    val deviceTzOffsetMins = remember(nowMs) { TimeZone.getDefault().getOffset(nowMs) / 60_000 }

    val resolvedEpgIdByChannelKey = remember(channels, availableEpgIds, lowerIdToActual, aliasToEpgId) {
        channels.associate { ch ->
            ChannelIdentity.channelKey(ch) to EpgTimeIndex.resolveEpgChannelId(ch, availableEpgIds, lowerIdToActual, aliasToEpgId)
        }
    }

    val filteredChannels = remember(channels, searchQuery, matchedSearchEpgIds, resolvedEpgIdByChannelKey) {
        val q = TextSearch.foldSearchText(searchQuery)
        if (q.isEmpty()) channels
        else channels.filter { ch ->
            val nameHit = TextSearch.foldSearchText(ch.name).contains(q)
            val epgId = resolvedEpgIdByChannelKey[ChannelIdentity.channelKey(ch)]
            val progHit = epgId != null && matchedSearchEpgIds != null && epgId in matchedSearchEpgIds
            nameHit || progHit
        }
    }

    val activeChannel = filteredChannels.getOrNull(selectedChannelIndex.coerceIn(0, (filteredChannels.size - 1).coerceAtLeast(0)))
    val dayStart = todayStartMs + selectedDayOffset * DAY_MS
    val dayEnd = dayStart + DAY_MS

    val dayProgrammes = remember(
        activeChannel,
        programmesByEpgId,
        resolvedEpgIdByChannelKey,
        sourceUrlByEpgId,
        epgOffsetsByUrl,
        feedTzOffsetBySource,
        tzMode,
        deviceTzOffsetMins,
        dayStart,
        dayEnd,
    ) {
        if (activeChannel == null) emptyList()
        else {
            val epgId = resolvedEpgIdByChannelKey[ChannelIdentity.channelKey(activeChannel)]
            val raw = if (epgId != null) programmesByEpgId[epgId].orEmpty() else emptyList()
            val srcUrl = epgId?.let { sourceUrlByEpgId[it] }
            val srcOffset = srcUrl?.let { epgOffsetsByUrl[it] } ?: 0
            val feedTz = srcUrl?.let { feedTzOffsetBySource[it] }
            val totalOffsetMins = EpgTimeIndex.effectiveOffsetMinutes(
                sourceOffsetMinutes = srcOffset,
                channelTvgShiftHours = activeChannel.tvgShift,
                tzMode = tzMode,
                feedTzOffsetMinutes = feedTz,
                deviceTzOffsetMinutes = deviceTzOffsetMins,
            )
            raw.asSequence()
                .map { EpgTimeIndex.applyOffset(it, totalOffsetMins) }
                .filter { it.stopMs > dayStart && it.startMs < dayEnd }
                .toList()
        }
    }

    LaunchedEffect(activeChannel, selectedDayOffset, dayProgrammes) {
        focusedProgramme = EpgTimeIndex.currentProgramme(dayProgrammes, nowMs)
            ?: dayProgrammes.firstOrNull()
    }

    val progressMap = remember(catchupProgress) {
        catchupProgress.associateBy { "${it.channelKey}_${it.progStartMs}" }
    }
    val reminderKeys = remember(reminders) {
        reminders.map { "${it.channelKey}_${it.startMs}" }.toSet()
    }

    val dayFmt = remember { SimpleDateFormat("EEE d", Locale.getDefault()) }
    val timeFmt = remember { SimpleDateFormat("HH:mm", Locale.getDefault()) }

    Column(
        modifier = modifier
            .fillMaxSize()
            .background(colors.bgPrimary)
            .onPreviewKeyEvent { ev ->
                if (ev.type != KeyEventType.KeyUp) return@onPreviewKeyEvent false
                when (ev.key) {
                    Key.F2 -> { // Green key -> Today
                        selectedDayOffset = 0
                        true
                    }
                    Key.F3 -> { // Yellow key -> Search
                        runCatching { searchFocus.requestFocus() }
                        true
                    }
                    else -> false
                }
            }
            .padding(24.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        // Header: Title + Today shortcut + Day strip + Search + Reminders
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Text(
                text = stringResource(I18nR.string.epg_title),
                style = typo.headlineMedium,
                color = colors.textPrimary,
            )
            if (selectedDayOffset != 0) {
                TvFocusableSurface(
                    onClick = { selectedDayOffset = 0 },
                    focusedContainerColor = colors.accent,
                ) { focused ->
                    Text(
                        text = stringResource(I18nR.string.common_today),
                        style = typo.labelLarge,
                        color = if (focused) colors.bgPrimary else colors.accent,
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                    )
                }
            }
            LazyRow(
                modifier = Modifier.weight(1f),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                items(dayOffsets, key = { it }) { offset ->
                    val label = when (offset) {
                        0 -> stringResource(I18nR.string.common_today)
                        1 -> stringResource(I18nR.string.common_tomorrow)
                        else -> dayFmt.format(Date(todayStartMs + offset * DAY_MS))
                    }
                    TvFocusableSurface(
                        onClick = { selectedDayOffset = offset },
                        selected = selectedDayOffset == offset,
                    ) {
                        Text(
                            text = label,
                            style = typo.labelLarge,
                            color = colors.textPrimary,
                            modifier = Modifier.padding(horizontal = 14.dp, vertical = 8.dp),
                        )
                    }
                }
            }
            OutlinedTextField(
                value = searchQuery,
                onValueChange = {
                    searchQuery = it
                    selectedChannelIndex = 0
                    onSearchQueryChanged(it)
                },
                label = { Text(stringResource(I18nR.string.common_search)) },
                singleLine = true,
                modifier = Modifier
                    .width(220.dp)
                    .focusRequester(searchFocus),
            )
            TvFocusableSurface(onClick = onOpenReminderManager) {
                Row(
                    modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    Icon(
                        imageVector = Icons.Rounded.NotificationsActive,
                        contentDescription = "Reminders",
                        tint = colors.accent,
                        modifier = Modifier.size(18.dp),
                    )
                    Text(text = "${reminders.size}", style = typo.labelLarge, color = colors.textPrimary)
                }
            }
        }

        // 3-pane Guide Grid
        Row(
            modifier = Modifier.fillMaxSize(),
            horizontalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            // Pane 1: Channels
            LazyColumn(
                state = channelListState,
                modifier = Modifier
                    .width(280.dp)
                    .fillMaxHeight()
                    .clip(RoundedCornerShape(14.dp))
                    .background(colors.bgSecondary)
                    .border(1.dp, colors.border, RoundedCornerShape(14.dp))
                    .onPreviewKeyEvent { ev ->
                        if (ev.type != KeyEventType.KeyDown) return@onPreviewKeyEvent false
                        when (ev.key) {
                            Key.DirectionLeft -> {
                                onRevealDrawer()
                                true
                            }
                            Key.ChannelDown -> {
                                val next = (selectedChannelIndex + 10).coerceAtMost((filteredChannels.size - 1).coerceAtLeast(0))
                                selectedChannelIndex = next
                                scope.launch { channelListState.scrollToItem(next) }
                                true
                            }
                            Key.ChannelUp -> {
                                val prev = (selectedChannelIndex - 10).coerceAtLeast(0)
                                selectedChannelIndex = prev
                                scope.launch { channelListState.scrollToItem(prev) }
                                true
                            }
                            else -> false
                        }
                    },
                contentPadding = PaddingValues(10.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                itemsIndexed(filteredChannels, key = { idx, ch -> "${ChannelIdentity.channelExactStreamKey(ch)}_$idx" }) { idx, ch ->
                    val chKey = ChannelIdentity.channelKey(ch)
                    val isSel = activeChannel?.let { ChannelIdentity.channelExactStreamKey(it) == ChannelIdentity.channelExactStreamKey(ch) } == true
                    TvFocusableSurface(
                        onClick = { selectedChannelIndex = idx },
                        onFocused = { selectedChannelIndex = idx },
                        selected = isSel,
                        containerColor = Color.Transparent,
                        focusedContainerColor = colors.bgCard,
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 10.dp, vertical = 10.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            Text(
                                text = (ch.channelNumber ?: (idx + 1)).toString(),
                                style = typo.labelSmall,
                                color = colors.textMuted,
                                modifier = Modifier.width(30.dp),
                            )
                            Text(
                                text = ch.name,
                                style = typo.bodyMedium,
                                color = colors.textPrimary,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.weight(1f),
                            )
                            if (chKey in lockedChannelKeys) {
                                ParentalLockBadge()
                            }
                            if (CatchupUrlBuilder.hasCatchup(ch)) {
                                Icon(
                                    imageVector = Icons.Rounded.Replay,
                                    contentDescription = null,
                                    tint = colors.accent,
                                    modifier = Modifier.size(15.dp),
                                )
                            }
                        }
                    }
                }
            }

            // Pane 2: Programmes for selected channel & day
            LazyColumn(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxHeight()
                    .clip(RoundedCornerShape(14.dp))
                    .background(colors.bgSecondary)
                    .border(1.dp, colors.border, RoundedCornerShape(14.dp)),
                contentPadding = PaddingValues(12.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                if (dayProgrammes.isEmpty()) {
                    item {
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(40.dp),
                            contentAlignment = Alignment.Center,
                        ) {
                            Text(text = "No guide data for this day.", style = typo.titleMedium, color = colors.textMuted)
                        }
                    }
                } else {
                    itemsIndexed(dayProgrammes, key = { idx, p -> "${p.startMs}_${p.stopMs}_$idx" }) { _, prog ->
                        val curNow = nowMs
                        val isLiveNow = curNow in prog.startMs until prog.stopMs
                        val isFuture = prog.startMs > curNow
                        val ch = activeChannel
                        val chKey = ch?.let { ChannelIdentity.channelKey(it) }.orEmpty()
                        val canCatchup = ch != null && CatchupUrlBuilder.isProgrammePlayable(
                            channel = ch,
                            startMs = prog.startMs,
                            stopMs = prog.stopMs,
                            catchupId = prog.catchupId,
                            nowMs = curNow,
                        )
                        val savedProgress = progressMap["${chKey}_${prog.startMs}"]
                        val hasReminder = "${chKey}_${prog.startMs}" in reminderKeys

                        TvFocusableSurface(
                            onClick = {
                                if (ch == null) return@TvFocusableSurface
                                when {
                                    isLiveNow -> onWatchLive(ch)
                                    canCatchup -> {
                                        val info = CatchupInfo(
                                            startMs = prog.startMs,
                                            endMs = prog.stopMs,
                                            title = prog.title,
                                            description = prog.description,
                                            icon = prog.icon,
                                            catchupId = prog.catchupId,
                                            resumeSecs = savedProgress?.takeIf { !it.completed && it.positionSecs >= 15.0 }?.positionSecs,
                                        )
                                        if (info.resumeSecs != null) {
                                            pendingResume = ch to info
                                        } else {
                                            onPlayCatchup(ch, info)
                                        }
                                    }
                                    isFuture -> onToggleReminder(ch, prog)
                                }
                            },
                            onFocused = { focusedProgramme = prog },
                            selected = focusedProgramme == prog,
                            containerColor = colors.bgCard.copy(alpha = 0.6f),
                            modifier = Modifier.fillMaxWidth(),
                        ) {
                            Column(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 14.dp, vertical = 10.dp),
                                verticalArrangement = Arrangement.spacedBy(4.dp),
                            ) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                                ) {
                                    Text(
                                        text = "${timeFmt.format(Date(prog.startMs))} – ${timeFmt.format(Date(prog.stopMs))}",
                                        style = typo.labelMedium,
                                        color = colors.accent,
                                    )
                                    if (isLiveNow) LiveBadge()
                                    if (canCatchup) {
                                        Icon(
                                            imageVector = Icons.Rounded.Replay,
                                            contentDescription = null,
                                            tint = colors.success,
                                            modifier = Modifier.size(15.dp),
                                        )
                                    }
                                    if (hasReminder) {
                                        Icon(
                                            imageVector = Icons.Rounded.NotificationsActive,
                                            contentDescription = null,
                                            tint = colors.warning,
                                            modifier = Modifier.size(15.dp),
                                        )
                                    }
                                }
                                Text(
                                    text = prog.title,
                                    style = typo.titleMedium,
                                    color = colors.textPrimary,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                                if (isLiveNow) {
                                    LinearProgressIndicator(
                                        progress = { EpgTimeIndex.progressFraction(prog, curNow) },
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .height(3.dp),
                                        color = colors.accent,
                                        trackColor = colors.border,
                                    )
                                } else if (savedProgress != null && savedProgress.durationSecs > 0.0) {
                                    val frac = if (savedProgress.completed) 1f
                                    else (savedProgress.positionSecs / savedProgress.durationSecs).toFloat().coerceIn(0f, 1f)
                                    LinearProgressIndicator(
                                        progress = { frac },
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .height(3.dp),
                                        color = colors.success,
                                        trackColor = colors.border,
                                    )
                                }
                            }
                        }
                    }
                }
            }

            // Pane 3: Focused Programme Details
            Column(
                modifier = Modifier
                    .width(340.dp)
                    .fillMaxHeight()
                    .clip(RoundedCornerShape(14.dp))
                    .background(colors.bgSecondary)
                    .border(1.dp, colors.border, RoundedCornerShape(14.dp))
                    .padding(18.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                val p = focusedProgramme
                if (p == null) {
                    Text(text = activeChannel?.name.orEmpty(), style = typo.titleLarge, color = colors.textPrimary)
                } else {
                    Text(text = p.title, style = typo.titleLarge, color = colors.textPrimary)
                    Text(
                        text = "${timeFmt.format(Date(p.startMs))} – ${timeFmt.format(Date(p.stopMs))}",
                        style = typo.labelLarge,
                        color = colors.accent,
                    )
                    if (p.category.isNotBlank()) {
                        Text(text = p.category, style = typo.labelMedium, color = colors.textSecondary)
                    }
                    Spacer(modifier = Modifier.height(4.dp))
                    Text(
                        text = p.description.ifBlank { "No description available." },
                        style = typo.bodyMedium,
                        color = colors.textSecondary,
                    )
                }
            }
        }
    }

    // Catch-up Resume Prompt (Back cleanly cancels without starting playback)
    val resumePair = pendingResume
    if (resumePair != null) {
        val (ch, info) = resumePair
        val mins = ((info.resumeSecs ?: 0.0) / 60.0).toInt()
        TvModalContainer(onDismiss = { pendingResume = null }) { initialFocus ->
            Column(
                modifier = Modifier
                    .widthIn(min = 440.dp, max = 560.dp)
                    .clip(RoundedCornerShape(16.dp))
                    .background(colors.bgSecondary)
                    .border(1.dp, colors.border, RoundedCornerShape(16.dp))
                    .padding(26.dp),
                verticalArrangement = Arrangement.spacedBy(14.dp),
            ) {
                Text(text = info.title, style = typo.titleLarge, color = colors.textPrimary)
                Text(
                    text = "Resume from ${mins}m or start from the beginning?",
                    style = typo.bodyMedium,
                    color = colors.textSecondary,
                )
                Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    TvFocusableSurface(
                        onClick = {
                            pendingResume = null
                            onPlayCatchup(ch, info)
                        },
                        focusRequester = initialFocus,
                        focusedContainerColor = colors.accent,
                    ) { focused ->
                        Text(
                            text = stringResource(I18nR.string.common_resume),
                            style = typo.labelLarge,
                            color = if (focused) colors.bgPrimary else colors.textPrimary,
                            modifier = Modifier.padding(horizontal = 20.dp, vertical = 10.dp),
                        )
                    }
                    TvFocusableSurface(
                        onClick = {
                            pendingResume = null
                            onPlayCatchup(ch, info.copy(resumeSecs = null))
                        },
                    ) {
                        Text(
                            text = "Start over",
                            style = typo.labelLarge,
                            color = colors.textPrimary,
                            modifier = Modifier.padding(horizontal = 18.dp, vertical = 10.dp),
                        )
                    }
                    TvFocusableSurface(onClick = { pendingResume = null }) {
                        Text(
                            text = stringResource(I18nR.string.common_cancel),
                            style = typo.labelLarge,
                            color = colors.textSecondary,
                            modifier = Modifier.padding(horizontal = 16.dp, vertical = 10.dp),
                        )
                    }
                }
            }
        }
    }
}

private fun startOfDayMs(epochMs: Long): Long {
    val cal = Calendar.getInstance()
    cal.timeInMillis = epochMs
    cal.set(Calendar.HOUR_OF_DAY, 0)
    cal.set(Calendar.MINUTE, 0)
    cal.set(Calendar.SECOND, 0)
    cal.set(Calendar.MILLISECOND, 0)
    return cal.timeInMillis
}
