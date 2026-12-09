package com.lennylxx.iptv.tv.feature.settings

import androidx.compose.foundation.Image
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
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.ArrowDownward
import androidx.compose.material.icons.rounded.ArrowUpward
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Error
import androidx.compose.material.icons.rounded.QrCode2
import androidx.compose.material.icons.rounded.Visibility
import androidx.compose.material.icons.rounded.VisibilityOff
import androidx.compose.material.icons.rounded.Warning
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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.lennylxx.iptv.tv.core.designsystem.components.TvFocusableSurface
import com.lennylxx.iptv.tv.core.designsystem.components.TvModalContainer
import com.lennylxx.iptv.tv.core.designsystem.theme.LocalIptvColors
import com.lennylxx.iptv.tv.core.designsystem.theme.LocalIptvTypography
import com.lennylxx.iptv.tv.core.domain.ChannelIdentity
import com.lennylxx.iptv.tv.core.i18n.R as I18nR
import com.lennylxx.iptv.tv.core.lanserver.LanServerSessionInfo
import com.lennylxx.iptv.tv.core.lanserver.QrCodeGenerator
import com.lennylxx.iptv.tv.core.model.Channel
import com.lennylxx.iptv.tv.core.model.ChannelCustomization
import com.lennylxx.iptv.tv.core.model.ChannelHealthRecord
import com.lennylxx.iptv.tv.core.model.ChannelHealthStatus
import com.lennylxx.iptv.tv.core.model.ChannelOverride
import com.lennylxx.iptv.tv.core.model.GroupOverride
import com.lennylxx.iptv.tv.core.model.LiveCategoryInfo
import com.lennylxx.iptv.tv.core.model.XtreamLiveCategoryFilter
import com.lennylxx.iptv.tv.core.model.XtreamLiveCategoryFilterMode
import com.lennylxx.iptv.tv.core.network.ChannelHealthSummary

/**
 * Full-screen Channel List Editor mirroring `src/components/channel-list-editor.ts`:
 * Reorder channels, rename, hide/unhide, reassign group, create/hide custom groups,
 * map manual EPG channel ID, and adjust per-channel EPG offset delta in ±15 min steps.
 */
@Composable
fun ChannelListEditorScreen(
    rawChannels: List<Channel>,
    customization: ChannelCustomization,
    availableEpgIds: List<String>,
    onSaveCustomization: (ChannelCustomization) -> Unit,
    onBack: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = LocalIptvColors.current
    val typo = LocalIptvTypography.current

    var draft by remember(customization) { mutableStateOf(customization) }
    var selectedChannelKey by remember { mutableStateOf<String?>(null) }
    var newGroupName by remember { mutableStateOf("") }
    var renameText by remember { mutableStateOf("") }
    var manualEpgIdText by remember { mutableStateOf("") }

    val orderedChannels = remember(rawChannels, draft.order) {
        val rank = draft.order.withIndex().associate { it.value to it.index }
        rawChannels.withIndex()
            .sortedWith(compareBy({ rank[ChannelIdentity.channelKey(it.value)] ?: Int.MAX_VALUE }, { it.index }))
            .map { it.value }
    }

    val allGroups = remember(rawChannels, draft.customGroups) {
        (rawChannels.map { it.sourceGroup ?: it.group } + draft.customGroups).distinct()
    }

    val selectedChannel = remember(orderedChannels, selectedChannelKey) {
        orderedChannels.firstOrNull { ChannelIdentity.channelKey(it) == selectedChannelKey } ?: orderedChannels.firstOrNull()
    }

    fun selectChannel(ch: Channel) {
        val key = ChannelIdentity.channelKey(ch)
        selectedChannelKey = key
        val ov = draft.overrides[key]
        renameText = ov?.name ?: ch.sourceName ?: ch.name
        manualEpgIdText = ov?.epgChannelId ?: ch.id
    }

    fun updateOverride(key: String, transform: (ChannelOverride) -> ChannelOverride) {
        val nextMap = LinkedHashMap(draft.overrides)
        nextMap[key] = transform(nextMap[key] ?: ChannelOverride())
        draft = draft.copy(overrides = nextMap)
        onSaveCustomization(draft)
    }

    fun moveChannel(key: String, delta: Int) {
        val currentOrder = orderedChannels.map { ChannelIdentity.channelKey(it) }.toMutableList()
        val idx = currentOrder.indexOf(key)
        val target = (idx + delta).coerceIn(0, (currentOrder.size - 1).coerceAtLeast(0))
        if (idx >= 0 && idx != target) {
            val moved = currentOrder.removeAt(idx)
            currentOrder.add(target, moved)
            draft = draft.copy(order = currentOrder)
            onSaveCustomization(draft)
        }
    }

    Column(
        modifier = modifier
            .fillMaxSize()
            .background(colors.bgPrimary)
            .onPreviewKeyEvent { ev ->
                if (ev.type == KeyEventType.KeyUp && (ev.key == Key.Back || ev.key == Key.Escape)) {
                    onBack()
                    true
                } else {
                    false
                }
            }
            .padding(24.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            Text(text = "Channel List Editor (${orderedChannels.size})", style = typo.headlineMedium, color = colors.textPrimary)
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                TvFocusableSurface(
                    onClick = {
                        draft = ChannelCustomization()
                        onSaveCustomization(draft)
                    },
                    focusedContainerColor = colors.danger,
                ) {
                    Text(text = "Reset Edits", style = typo.labelLarge, color = colors.textPrimary, modifier = Modifier.padding(horizontal = 14.dp, vertical = 8.dp))
                }
                TvFocusableSurface(onClick = onBack) {
                    Text(text = stringResource(I18nR.string.common_back), style = typo.labelLarge, color = colors.textPrimary, modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp))
                }
            }
        }

        Row(modifier = Modifier.fillMaxSize(), horizontalArrangement = Arrangement.spacedBy(18.dp)) {
            // Left: Channel list with quick hide & reorder
            LazyColumn(
                modifier = Modifier
                    .weight(1.1f)
                    .fillMaxHeight()
                    .clip(RoundedCornerShape(14.dp))
                    .background(colors.bgSecondary)
                    .border(1.dp, colors.border, RoundedCornerShape(14.dp)),
                contentPadding = PaddingValues(10.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                itemsIndexed(orderedChannels, key = { idx, ch -> "${ChannelIdentity.channelKey(ch)}_$idx" }) { idx, ch ->
                    val key = ChannelIdentity.channelKey(ch)
                    val ov = draft.overrides[key]
                    val hidden = ov?.hidden == true
                    val displayName = ov?.name?.takeIf { it.isNotBlank() } ?: ch.name
                    val isSel = selectedChannel?.let { ChannelIdentity.channelKey(it) == key } == true

                    TvFocusableSurface(
                        onClick = { selectChannel(ch) },
                        onFocused = { selectChannel(ch) },
                        selected = isSel,
                        containerColor = Color.Transparent,
                        focusedContainerColor = colors.bgCard,
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 12.dp, vertical = 9.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                        ) {
                            Text(text = "${idx + 1}", style = typo.labelSmall, color = colors.textMuted, modifier = Modifier.width(34.dp))
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = displayName,
                                    style = typo.bodyMedium,
                                    color = if (hidden) colors.textMuted else colors.textPrimary,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                                Text(
                                    text = ov?.group ?: ch.group,
                                    style = typo.labelSmall,
                                    color = colors.textMuted,
                                    maxLines = 1,
                                )
                            }
                            if (hidden) {
                                Icon(imageVector = Icons.Rounded.VisibilityOff, contentDescription = null, tint = colors.warning, modifier = Modifier.size(16.dp))
                            }
                        }
                    }
                }
            }

            // Right: Selected channel editor + custom group creator
            LazyColumn(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxHeight()
                    .clip(RoundedCornerShape(14.dp))
                    .background(colors.bgSecondary)
                    .border(1.dp, colors.border, RoundedCornerShape(14.dp))
                    .padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(14.dp),
            ) {
                val ch = selectedChannel
                if (ch != null) {
                    val key = ChannelIdentity.channelKey(ch)
                    val ov = draft.overrides[key] ?: ChannelOverride()
                    val offsetDelta = ov.epgOffsetDeltaMinutes ?: 0

                    item {
                        Text(text = "Edit: ${ov.name ?: ch.name}", style = typo.titleLarge, color = colors.accent)
                    }

                    item {
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            TvFocusableSurface(onClick = { moveChannel(key, -1) }) {
                                Row(modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                                    Icon(imageVector = Icons.Rounded.ArrowUpward, contentDescription = null, tint = colors.textPrimary, modifier = Modifier.size(16.dp))
                                    Text(text = "Move Up", style = typo.labelMedium, color = colors.textPrimary)
                                }
                            }
                            TvFocusableSurface(onClick = { moveChannel(key, 1) }) {
                                Row(modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                                    Icon(imageVector = Icons.Rounded.ArrowDownward, contentDescription = null, tint = colors.textPrimary, modifier = Modifier.size(16.dp))
                                    Text(text = "Move Down", style = typo.labelMedium, color = colors.textPrimary)
                                }
                            }
                            TvFocusableSurface(
                                onClick = { updateOverride(key) { it.copy(hidden = !it.hidden) } },
                                selected = ov.hidden,
                            ) {
                                Row(modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                                    Icon(
                                        imageVector = if (ov.hidden) Icons.Rounded.Visibility else Icons.Rounded.VisibilityOff,
                                        contentDescription = null,
                                        tint = colors.textPrimary,
                                        modifier = Modifier.size(16.dp),
                                    )
                                    Text(text = if (ov.hidden) "Unhide" else "Hide", style = typo.labelMedium, color = colors.textPrimary)
                                }
                            }
                        }
                    }

                    item {
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                            OutlinedTextField(
                                value = renameText,
                                onValueChange = { renameText = it },
                                label = { Text("Custom Name") },
                                singleLine = true,
                                modifier = Modifier.weight(1f),
                            )
                            TvFocusableSurface(onClick = { updateOverride(key) { it.copy(name = renameText.trim().takeIf { n -> n.isNotEmpty() }) } }) {
                                Text(text = "Save", style = typo.labelLarge, color = colors.textPrimary, modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp))
                            }
                        }
                    }

                    item {
                        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                            Text(text = "Assign Group", style = typo.labelLarge, color = colors.textSecondary)
                            LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                items(allGroups) { g ->
                                    val activeGroup = ov.group ?: ch.group
                                    TvFocusableSurface(
                                        onClick = { updateOverride(key) { it.copy(group = g) } },
                                        selected = activeGroup == g,
                                    ) {
                                        Text(text = g, style = typo.labelMedium, color = colors.textPrimary, modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp))
                                    }
                                }
                            }
                        }
                    }

                    item {
                        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            Text(text = "Manual EPG Channel ID & Offset Delta (${offsetDelta}m)", style = typo.labelLarge, color = colors.textSecondary)
                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                                OutlinedTextField(
                                    value = manualEpgIdText,
                                    onValueChange = { manualEpgIdText = it },
                                    label = { Text("EPG Channel ID") },
                                    singleLine = true,
                                    modifier = Modifier.weight(1f),
                                )
                                TvFocusableSurface(onClick = { updateOverride(key) { it.copy(epgChannelId = manualEpgIdText.trim().takeIf { id -> id.isNotEmpty() }) } }) {
                                    Text(text = "Map", style = typo.labelLarge, color = colors.textPrimary, modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp))
                                }
                            }
                            if (availableEpgIds.isNotEmpty()) {
                                LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                    items(availableEpgIds.take(20)) { epgId ->
                                        TvFocusableSurface(
                                            onClick = {
                                                manualEpgIdText = epgId
                                                updateOverride(key) { it.copy(epgChannelId = epgId) }
                                            },
                                            selected = (ov.epgChannelId ?: ch.id) == epgId,
                                        ) {
                                            Text(text = epgId, style = typo.labelSmall, color = colors.textPrimary, modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp))
                                        }
                                    }
                                }
                            }
                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                TvFocusableSurface(onClick = { updateOverride(key) { it.copy(epgOffsetDeltaMinutes = (offsetDelta - 15).coerceAtLeast(-720)) } }) {
                                    Text(text = "-15m", style = typo.labelMedium, color = colors.textPrimary, modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp))
                                }
                                TvFocusableSurface(onClick = { updateOverride(key) { it.copy(epgOffsetDeltaMinutes = 0) } }) {
                                    Text(text = "0m", style = typo.labelMedium, color = colors.textPrimary, modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp))
                                }
                                TvFocusableSurface(onClick = { updateOverride(key) { it.copy(epgOffsetDeltaMinutes = (offsetDelta + 15).coerceAtMost(720)) } }) {
                                    Text(text = "+15m", style = typo.labelMedium, color = colors.textPrimary, modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp))
                                }
                            }
                        }
                    }
                }

                // Custom group creator & group visibility
                item {
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text(text = "Create Custom Group / Hide Groups", style = typo.titleMedium, color = colors.textPrimary)
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                            OutlinedTextField(
                                value = newGroupName,
                                onValueChange = { newGroupName = it },
                                label = { Text("New Custom Group") },
                                singleLine = true,
                                modifier = Modifier.weight(1f),
                            )
                            TvFocusableSurface(
                                onClick = {
                                    val clean = newGroupName.trim()
                                    if (clean.isNotEmpty() && clean !in draft.customGroups) {
                                        draft = draft.copy(customGroups = draft.customGroups + clean)
                                        newGroupName = ""
                                        onSaveCustomization(draft)
                                    }
                                },
                            ) {
                                Text(text = "Create", style = typo.labelLarge, color = colors.textPrimary, modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp))
                            }
                        }
                        LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            items(allGroups) { g ->
                                val hidden = draft.groupOverrides[g]?.hidden == true
                                TvFocusableSurface(
                                    onClick = {
                                        val next = LinkedHashMap(draft.groupOverrides)
                                        val cur = next[g] ?: GroupOverride()
                                        next[g] = cur.copy(hidden = !cur.hidden)
                                        draft = draft.copy(groupOverrides = next)
                                        onSaveCustomization(draft)
                                    },
                                    selected = hidden,
                                ) {
                                    Text(
                                        text = if (hidden) "Hidden: $g" else g,
                                        style = typo.labelSmall,
                                        color = if (hidden) colors.warning else colors.textPrimary,
                                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

/**
 * Live Category Picker for Xtream accounts mirroring `src/components/live-category-picker.ts`.
 */
@Composable
fun LiveCategoryPickerModal(
    accountName: String,
    categories: List<LiveCategoryInfo>,
    newlyAddedIds: Set<String>,
    initialFilter: XtreamLiveCategoryFilter?,
    onSaveFilter: (XtreamLiveCategoryFilter?) -> Unit,
    onDismiss: () -> Unit,
) {
    val colors = LocalIptvColors.current
    val typo = LocalIptvTypography.current
    var mode by remember(initialFilter) { mutableStateOf(initialFilter?.mode ?: XtreamLiveCategoryFilterMode.EXCLUDE) }
    var selectedIds by remember(initialFilter) { mutableStateOf(initialFilter?.ids?.toSet().orEmpty()) }

    TvModalContainer(onDismiss = onDismiss) { initialFocus ->
        Column(
            modifier = Modifier
                .fillMaxWidth(0.75f)
                .fillMaxHeight(0.82f)
                .clip(RoundedCornerShape(16.dp))
                .background(colors.bgSecondary)
                .border(1.dp, colors.border, RoundedCornerShape(16.dp))
                .padding(24.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Text(text = "$accountName — Live Categories", style = typo.headlineMedium, color = colors.textPrimary)
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                TvFocusableSurface(
                    onClick = { mode = XtreamLiveCategoryFilterMode.INCLUDE },
                    selected = mode == XtreamLiveCategoryFilterMode.INCLUDE,
                    focusRequester = initialFocus,
                ) {
                    Text(text = "Include Selected Only", style = typo.labelLarge, color = colors.textPrimary, modifier = Modifier.padding(horizontal = 14.dp, vertical = 8.dp))
                }
                TvFocusableSurface(
                    onClick = { mode = XtreamLiveCategoryFilterMode.EXCLUDE },
                    selected = mode == XtreamLiveCategoryFilterMode.EXCLUDE,
                ) {
                    Text(text = "Exclude Selected", style = typo.labelLarge, color = colors.textPrimary, modifier = Modifier.padding(horizontal = 14.dp, vertical = 8.dp))
                }
                TvFocusableSurface(onClick = { selectedIds = emptySet() }) {
                    Text(text = "Clear Filter (All)", style = typo.labelLarge, color = colors.textSecondary, modifier = Modifier.padding(horizontal = 14.dp, vertical = 8.dp))
                }
            }

            if (newlyAddedIds.isNotEmpty()) {
                Text(
                    text = "${newlyAddedIds.size} new live categor(ies) detected since last sync.",
                    style = typo.labelMedium,
                    color = colors.accent,
                )
            }

            LazyColumn(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                items(categories, key = { it.id }) { cat ->
                    val checked = cat.id in selectedIds
                    val isNew = cat.id in newlyAddedIds
                    TvFocusableSurface(
                        onClick = {
                            selectedIds = if (checked) selectedIds - cat.id else selectedIds + cat.id
                        },
                        selected = checked,
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 14.dp, vertical = 10.dp),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Text(
                                text = if (isNew) "${cat.name}  [NEW]" else cat.name,
                                style = typo.bodyLarge,
                                color = if (isNew) colors.accent else colors.textPrimary,
                            )
                            Text(
                                text = if (checked) "Selected" else "—",
                                style = typo.labelMedium,
                                color = if (checked) colors.success else colors.textMuted,
                            )
                        }
                    }
                }
            }

            Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                TvFocusableSurface(
                    onClick = {
                        val filter = if (selectedIds.isEmpty()) null else XtreamLiveCategoryFilter(mode, selectedIds.toList())
                        onSaveFilter(filter)
                        onDismiss()
                    },
                    focusedContainerColor = colors.accent,
                ) { focused ->
                    Text(
                        text = "Save & Reload",
                        style = typo.labelLarge,
                        color = if (focused) colors.bgPrimary else colors.textPrimary,
                        modifier = Modifier.padding(horizontal = 18.dp, vertical = 10.dp),
                    )
                }
                TvFocusableSurface(onClick = onDismiss) {
                    Text(text = stringResource(I18nR.string.common_cancel), style = typo.labelLarge, color = colors.textPrimary, modifier = Modifier.padding(horizontal = 18.dp, vertical = 10.dp))
                }
            }
        }
    }
}

/**
 * Channel Health Scanner modal mirroring `src/services/channel-health.ts` UI controls.
 */
@Composable
fun ChannelHealthModal(
    channels: List<Channel>,
    records: Map<String, ChannelHealthRecord>,
    summary: ChannelHealthSummary,
    isRunning: Boolean,
    onStartScan: () -> Unit,
    onCancelScan: () -> Unit,
    onHideUnavailable: () -> Unit,
    onClearHealth: () -> Unit,
    onDismiss: () -> Unit,
) {
    val colors = LocalIptvColors.current
    val typo = LocalIptvTypography.current
    var statusFilter by remember { mutableStateOf<ChannelHealthStatus?>(null) }

    val filtered = remember(channels, records, statusFilter) {
        if (statusFilter == null) channels
        else channels.filter { records[ChannelIdentity.channelKey(it)]?.status == statusFilter }
    }

    TvModalContainer(onDismiss = onDismiss) { initialFocus ->
        Column(
            modifier = Modifier
                .fillMaxWidth(0.82f)
                .fillMaxHeight(0.84f)
                .clip(RoundedCornerShape(16.dp))
                .background(colors.bgSecondary)
                .border(1.dp, colors.border, RoundedCornerShape(16.dp))
                .padding(24.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Text(text = "Channel Health Check", style = typo.headlineMedium, color = colors.textPrimary)
            Text(
                text = "Healthy: ${summary.healthy}  ·  Suspect: ${summary.suspect}  ·  Unavailable: ${summary.unavailable}  ·  Unknown: ${summary.unknown}",
                style = typo.titleMedium,
                color = colors.textSecondary,
            )
            if (isRunning && summary.total > 0) {
                LinearProgressIndicator(
                    progress = { (summary.completed.toFloat() / summary.total.toFloat()).coerceIn(0f, 1f) },
                    modifier = Modifier.fillMaxWidth().height(5.dp),
                    color = colors.accent,
                    trackColor = colors.border,
                )
            }

            LazyRow(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                item {
                    TvFocusableSurface(
                        onClick = if (isRunning) onCancelScan else onStartScan,
                        focusRequester = initialFocus,
                        focusedContainerColor = if (isRunning) colors.danger else colors.accent,
                    ) { focused ->
                        Text(
                            text = if (isRunning) "Stop Scan" else "Start Health Scan",
                            style = typo.labelLarge,
                            color = if (focused) colors.bgPrimary else colors.textPrimary,
                            modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp),
                        )
                    }
                }
                if (summary.unavailable > 0) {
                    item {
                        TvFocusableSurface(onClick = onHideUnavailable) {
                            Text(text = "Hide Unavailable (${summary.unavailable})", style = typo.labelLarge, color = colors.warning, modifier = Modifier.padding(horizontal = 14.dp, vertical = 8.dp))
                        }
                    }
                }
                item {
                    TvFocusableSurface(onClick = onClearHealth) {
                        Text(text = "Clear Results", style = typo.labelLarge, color = colors.textSecondary, modifier = Modifier.padding(horizontal = 14.dp, vertical = 8.dp))
                    }
                }
                item {
                    TvFocusableSurface(onClick = { statusFilter = null }, selected = statusFilter == null) {
                        Text(text = "All", style = typo.labelMedium, color = colors.textPrimary, modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp))
                    }
                }
                item {
                    TvFocusableSurface(onClick = { statusFilter = ChannelHealthStatus.UNAVAILABLE }, selected = statusFilter == ChannelHealthStatus.UNAVAILABLE) {
                        Text(text = "Unavailable", style = typo.labelMedium, color = colors.danger, modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp))
                    }
                }
                item {
                    TvFocusableSurface(onClick = { statusFilter = ChannelHealthStatus.HEALTHY }, selected = statusFilter == ChannelHealthStatus.HEALTHY) {
                        Text(text = "Healthy", style = typo.labelMedium, color = colors.success, modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp))
                    }
                }
            }

            LazyColumn(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                itemsIndexed(filtered.take(400), key = { idx, ch -> "${ChannelIdentity.channelKey(ch)}_$idx" }) { _, ch ->
                    val rec = records[ChannelIdentity.channelKey(ch)]
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(10.dp))
                            .background(colors.bgCard.copy(alpha = 0.6f))
                            .padding(horizontal = 14.dp, vertical = 10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        val (icon, tint) = when (rec?.status) {
                            ChannelHealthStatus.HEALTHY -> Icons.Rounded.CheckCircle to colors.success
                            ChannelHealthStatus.SUSPECT -> Icons.Rounded.Warning to colors.warning
                            ChannelHealthStatus.UNAVAILABLE -> Icons.Rounded.Error to colors.danger
                            null -> Icons.Rounded.Warning to colors.textMuted
                        }
                        Icon(imageVector = icon, contentDescription = null, tint = tint, modifier = Modifier.size(18.dp))
                        Text(text = ch.name, style = typo.bodyMedium, color = colors.textPrimary, modifier = Modifier.weight(1f), maxLines = 1, overflow = TextOverflow.Ellipsis)
                        Text(
                            text = when (rec?.status) {
                                ChannelHealthStatus.HEALTHY -> "${rec.latencyMs ?: 0}ms"
                                ChannelHealthStatus.SUSPECT, ChannelHealthStatus.UNAVAILABLE -> rec.error ?: rec.status.name
                                null -> "Not checked"
                            },
                            style = typo.labelSmall,
                            color = tint,
                        )
                    }
                }
            }

            TvFocusableSurface(onClick = onDismiss) {
                Text(text = stringResource(I18nR.string.common_close), style = typo.labelLarge, color = colors.textPrimary, modifier = Modifier.padding(horizontal = 18.dp, vertical = 10.dp))
            }
        }
    }
}

/**
 * Device Setup via Phone QR Code modal backed by `:core:lan-server` (Ktor CIO + ZXing).
 */
@Composable
fun DeviceSetupQrModal(
    sessionInfo: LanServerSessionInfo?,
    onDismiss: () -> Unit,
) {
    val colors = LocalIptvColors.current
    val typo = LocalIptvTypography.current

    val qrBitmap = remember(sessionInfo?.setupUrl) {
        sessionInfo?.setupUrl?.let { runCatching { QrCodeGenerator.generateBitmap(it, 320).asImageBitmap() }.getOrNull() }
    }

    TvModalContainer(onDismiss = onDismiss) { initialFocus ->
        Row(
            modifier = Modifier
                .fillMaxWidth(0.76f)
                .clip(RoundedCornerShape(18.dp))
                .background(colors.bgSecondary)
                .border(1.dp, colors.border, RoundedCornerShape(18.dp))
                .padding(28.dp),
            horizontalArrangement = Arrangement.spacedBy(28.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Box(
                modifier = Modifier
                    .size(260.dp)
                    .clip(RoundedCornerShape(14.dp))
                    .background(Color.White)
                    .padding(12.dp),
                contentAlignment = Alignment.Center,
            ) {
                if (qrBitmap != null) {
                    Image(bitmap = qrBitmap, contentDescription = "Setup QR Code", modifier = Modifier.fillMaxSize())
                } else {
                    Icon(imageVector = Icons.Rounded.QrCode2, contentDescription = null, tint = Color.Black, modifier = Modifier.size(96.dp))
                }
            }

            Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Text(text = "Device Setup (Phone / Browser)", style = typo.headlineMedium, color = colors.textPrimary)
                if (sessionInfo == null) {
                    Text(text = "Starting local LAN server…", style = typo.bodyLarge, color = colors.textSecondary)
                } else {
                    Text(
                        text = "Scan the QR code on a phone connected to the same Wi-Fi/LAN to add playlists, Xtream accounts, EPG sources, online subtitle keys, or upload .m3u files.",
                        style = typo.bodyMedium,
                        color = colors.textSecondary,
                    )
                    Spacer(modifier = Modifier.height(4.dp))
                    Text(text = "Manual URL: ${sessionInfo.manualUrl}", style = typo.titleMedium, color = colors.accent)
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        Text(text = "Pairing Code:", style = typo.titleMedium, color = colors.textSecondary)
                        Text(
                            text = sessionInfo.pairingCode,
                            style = typo.displayLarge.copy(fontWeight = FontWeight.Bold),
                            color = colors.accent,
                        )
                    }
                    Text(
                        text = "Changes applied from your phone sync automatically while this screen is open.",
                        style = typo.labelMedium,
                        color = colors.success,
                    )
                }
                Spacer(modifier = Modifier.height(6.dp))
                TvFocusableSurface(onClick = onDismiss, focusRequester = initialFocus) {
                    Text(
                        text = stringResource(I18nR.string.common_close),
                        style = typo.labelLarge,
                        color = colors.textPrimary,
                        modifier = Modifier.padding(horizontal = 22.dp, vertical = 10.dp),
                    )
                }
            }
        }
    }
}
