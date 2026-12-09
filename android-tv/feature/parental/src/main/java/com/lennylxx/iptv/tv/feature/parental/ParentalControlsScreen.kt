package com.lennylxx.iptv.tv.feature.parental

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.LockOpen
import androidx.compose.material.icons.rounded.Shield
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.lennylxx.iptv.tv.core.designsystem.components.TvFocusableSurface
import com.lennylxx.iptv.tv.core.designsystem.theme.LocalIptvColors
import com.lennylxx.iptv.tv.core.designsystem.theme.LocalIptvTypography
import com.lennylxx.iptv.tv.core.domain.ParentalControlEngine
import com.lennylxx.iptv.tv.core.domain.ParentalParentTarget
import com.lennylxx.iptv.tv.core.domain.ParentalSourceKind
import com.lennylxx.iptv.tv.core.i18n.R as I18nR
import com.lennylxx.iptv.tv.core.model.ParentalConcealMode
import com.lennylxx.iptv.tv.core.model.ParentalControlConfig
import com.lennylxx.iptv.tv.core.model.ParentalRuleValue
import com.lennylxx.iptv.tv.core.model.ParentalUnlockDuration
import com.lennylxx.iptv.tv.core.model.PlaylistEntry
import com.lennylxx.iptv.tv.core.model.SeriesCategory
import com.lennylxx.iptv.tv.core.model.VodCategory

data class ParentalGroupEntry(
    val target: ParentalParentTarget,
    val label: String,
    val sourceName: String,
    val suggestedAdult: Boolean,
)

/**
 * PIN-gated Parental Controls management screen mirroring `src/components/parental-controls.ts`.
 */
@Composable
fun ParentalControlsScreen(
    config: ParentalControlConfig,
    playlists: List<PlaylistEntry>,
    liveGroupsByPlaylist: Map<String, List<String>>,
    vodCategories: List<VodCategory>,
    seriesCategories: List<SeriesCategory>,
    activeXtreamAccountId: String?,
    onSetPinAndEnable: (String) -> Unit,
    onChangePin: (String) -> Unit,
    onDisableAndClearPin: () -> Unit,
    onUpdateConfig: (ParentalControlConfig) -> Unit,
    onBack: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = LocalIptvColors.current
    val typo = LocalIptvTypography.current

    var pinFlowStep by remember { mutableStateOf<String?>(null) } // "create_1", "create_2", "change_1", "change_2"
    var pendingNewPin by remember { mutableStateOf("") }
    var pinFlowError by remember { mutableStateOf<String?>(null) }

    val playlistById = remember(playlists) { playlists.associateBy { it.id } }

    val allGroups = remember(playlists, liveGroupsByPlaylist, vodCategories, seriesCategories, activeXtreamAccountId) {
        buildList {
            for (pl in playlists) {
                for (g in liveGroupsByPlaylist[pl.id].orEmpty()) {
                    add(
                        ParentalGroupEntry(
                            target = ParentalParentTarget.LiveGroup(pl.id, g),
                            label = g,
                            sourceName = "${pl.name} · Live",
                            suggestedAdult = ParentalControlEngine.isSuggestedAdultGroup(g),
                        ),
                    )
                }
            }
            if (activeXtreamAccountId != null) {
                val accName = playlistById[activeXtreamAccountId]?.name ?: "Xtream"
                for (cat in vodCategories) {
                    add(
                        ParentalGroupEntry(
                            target = ParentalParentTarget.VodCategory(activeXtreamAccountId, cat.id),
                            label = cat.name,
                            sourceName = "$accName · Movies",
                            suggestedAdult = ParentalControlEngine.isSuggestedAdultGroup(cat.name),
                        ),
                    )
                }
                for (cat in seriesCategories) {
                    add(
                        ParentalGroupEntry(
                            target = ParentalParentTarget.SeriesCategory(activeXtreamAccountId, cat.id),
                            label = cat.name,
                            sourceName = "$accName · Series",
                            suggestedAdult = ParentalControlEngine.isSuggestedAdultGroup(cat.name),
                        ),
                    )
                }
            }
        }
    }

    val suggestedCount = remember(allGroups, config.groupRules) {
        allGroups.count { it.suggestedAdult && config.groupRules[it.target.targetKey()] != ParentalRuleValue.PROTECT }
    }

    val unapprovedSources = remember(playlists, config.approvedSources) {
        ParentalControlEngine.allSourceKeys(playlists).filter { it !in config.approvedSources }
    }

    Column(
        modifier = modifier
            .fillMaxSize()
            .background(colors.bgPrimary)
            .onPreviewKeyEvent { ev ->
                if (ev.type == KeyEventType.KeyUp && (ev.key == Key.Back || ev.key == Key.Escape) && pinFlowStep == null) {
                    onBack()
                    true
                } else {
                    false
                }
            }
            .padding(32.dp),
        verticalArrangement = Arrangement.spacedBy(18.dp),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                Icon(imageVector = Icons.Rounded.Shield, contentDescription = null, tint = colors.accent, modifier = Modifier.size(30.dp))
                Text(text = "Parental Controls", style = typo.displayLarge, color = colors.textPrimary)
            }
            TvFocusableSurface(onClick = onBack) {
                Text(
                    text = stringResource(I18nR.string.common_back),
                    style = typo.labelLarge,
                    color = colors.textPrimary,
                    modifier = Modifier.padding(horizontal = 18.dp, vertical = 10.dp),
                )
            }
        }

        LazyColumn(
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(bottom = 28.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            // Status & PIN actions
            item {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(14.dp))
                        .background(colors.bgSecondary)
                        .border(1.dp, colors.border, RoundedCornerShape(14.dp))
                        .padding(18.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    Text(
                        text = if (ParentalControlEngine.isEnabled(config)) "Status: Enabled (PIN active)" else "Status: Off",
                        style = typo.titleLarge,
                        color = if (ParentalControlEngine.isEnabled(config)) colors.success else colors.textSecondary,
                    )
                    LazyRow(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                        if (!ParentalControlEngine.isEnabled(config)) {
                            item {
                                TvFocusableSurface(
                                    onClick = {
                                        pinFlowError = null
                                        pinFlowStep = "create_1"
                                    },
                                    focusedContainerColor = colors.accent,
                                ) { focused ->
                                    Text(
                                        text = "Enable & Set 4-Digit PIN",
                                        style = typo.labelLarge,
                                        color = if (focused) colors.bgPrimary else colors.textPrimary,
                                        modifier = Modifier.padding(horizontal = 18.dp, vertical = 10.dp),
                                    )
                                }
                            }
                        } else {
                            item {
                                TvFocusableSurface(
                                    onClick = {
                                        pinFlowError = null
                                        pinFlowStep = "change_1"
                                    },
                                ) {
                                    Text(
                                        text = "Change PIN",
                                        style = typo.labelLarge,
                                        color = colors.textPrimary,
                                        modifier = Modifier.padding(horizontal = 18.dp, vertical = 10.dp),
                                    )
                                }
                            }
                            item {
                                TvFocusableSurface(
                                    onClick = onDisableAndClearPin,
                                    focusedContainerColor = colors.danger,
                                ) {
                                    Text(
                                        text = "Disable & Remove PIN",
                                        style = typo.labelLarge,
                                        color = colors.textPrimary,
                                        modifier = Modifier.padding(horizontal = 18.dp, vertical = 10.dp),
                                    )
                                }
                            }
                        }
                    }
                }
            }

            if (ParentalControlEngine.isEnabled(config)) {
                // Conceal Mode & Unlock Duration
                item {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(14.dp))
                            .background(colors.bgSecondary)
                            .border(1.dp, colors.border, RoundedCornerShape(14.dp))
                            .padding(18.dp),
                        verticalArrangement = Arrangement.spacedBy(12.dp),
                    ) {
                        Text(text = "Locked Content Display", style = typo.titleMedium, color = colors.textPrimary)
                        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                            for (mode in ParentalConcealMode.entries) {
                                val label = if (mode == ParentalConcealMode.SHOW_LOCKED) "Show with lock icon" else "Hide completely"
                                TvFocusableSurface(
                                    onClick = {
                                        val repaired = ParentalControlEngine.repairConfig(config.copy(concealMode = mode), playlists)
                                        onUpdateConfig(repaired)
                                    },
                                    selected = config.concealMode == mode,
                                ) {
                                    Text(
                                        text = label,
                                        style = typo.labelLarge,
                                        color = colors.textPrimary,
                                        modifier = Modifier.padding(horizontal = 16.dp, vertical = 10.dp),
                                    )
                                }
                            }
                        }

                        Text(text = "Unlock Session Duration", style = typo.titleMedium, color = colors.textPrimary)
                        LazyRow(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                            items(ParentalUnlockDuration.entries) { dur ->
                                val disabled = config.concealMode == ParentalConcealMode.HIDE_LOCKED && dur == ParentalUnlockDuration.ONCE
                                if (!disabled) {
                                    val label = when (dur) {
                                        ParentalUnlockDuration.ONCE -> "Ask every time"
                                        ParentalUnlockDuration.FIVE_MINUTES -> "5 minutes"
                                        ParentalUnlockDuration.FIFTEEN_MINUTES -> "15 minutes"
                                        ParentalUnlockDuration.UNTIL_BACKGROUNDED -> "Until app closes"
                                    }
                                    TvFocusableSurface(
                                        onClick = { onUpdateConfig(config.copy(unlockDuration = dur)) },
                                        selected = config.unlockDuration == dur,
                                    ) {
                                        Text(
                                            text = label,
                                            style = typo.labelLarge,
                                            color = colors.textPrimary,
                                            modifier = Modifier.padding(horizontal = 16.dp, vertical = 10.dp),
                                        )
                                    }
                                }
                            }
                        }
                    }
                }

                // Unreviewed sources & Adult group suggestion actions
                if (unapprovedSources.isNotEmpty() || suggestedCount > 0) {
                    item {
                        Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                            if (suggestedCount > 0) {
                                TvFocusableSurface(
                                    onClick = {
                                        val nextRules = LinkedHashMap(config.groupRules)
                                        for (entry in allGroups) {
                                            if (entry.suggestedAdult) {
                                                nextRules[entry.target.targetKey()] = ParentalRuleValue.PROTECT
                                            }
                                        }
                                        val allKeys = ParentalControlEngine.allSourceKeys(playlists)
                                        onUpdateConfig(
                                            config.copy(
                                                groupRules = nextRules,
                                                approvedSources = (config.approvedSources + allKeys).distinct(),
                                            ),
                                        )
                                    },
                                    focusedContainerColor = colors.warning,
                                ) { focused ->
                                    Text(
                                        text = "Lock $suggestedCount suggested adult group(s)",
                                        style = typo.labelLarge,
                                        color = if (focused) colors.bgPrimary else colors.textPrimary,
                                        modifier = Modifier.padding(horizontal = 16.dp, vertical = 10.dp),
                                    )
                                }
                            }
                            if (unapprovedSources.isNotEmpty()) {
                                TvFocusableSurface(
                                    onClick = {
                                        val allKeys = ParentalControlEngine.allSourceKeys(playlists)
                                        onUpdateConfig(config.copy(approvedSources = (config.approvedSources + allKeys).distinct()))
                                    },
                                ) {
                                    Text(
                                        text = "Approve ${unapprovedSources.size} new source(s)",
                                        style = typo.labelLarge,
                                        color = colors.textPrimary,
                                        modifier = Modifier.padding(horizontal = 16.dp, vertical = 10.dp),
                                    )
                                }
                            }
                        }
                    }
                }

                item {
                    Text(
                        text = "Groups & Categories (${allGroups.size})",
                        style = typo.titleLarge,
                        color = colors.textPrimary,
                    )
                }

                items(allGroups, key = { it.target.targetKey() }) { entry ->
                    val key = entry.target.targetKey()
                    val isLocked = ParentalControlEngine.groupLocked(config, entry.target)
                    TvFocusableSurface(
                        onClick = {
                            val nextRules = LinkedHashMap(config.groupRules)
                            val approved = if (entry.target.sourceKey() in config.approvedSources) {
                                config.approvedSources
                            } else {
                                config.approvedSources + entry.target.sourceKey()
                            }
                            if (isLocked) nextRules.remove(key) else nextRules[key] = ParentalRuleValue.PROTECT
                            onUpdateConfig(config.copy(groupRules = nextRules, approvedSources = approved))
                        },
                        selected = isLocked,
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 16.dp, vertical = 12.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween,
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(text = entry.label, style = typo.titleMedium, color = colors.textPrimary)
                                Text(
                                    text = buildString {
                                        append(entry.sourceName)
                                        if (entry.suggestedAdult) append(" · Suggested adult")
                                    },
                                    style = typo.labelSmall,
                                    color = if (entry.suggestedAdult) colors.warning else colors.textMuted,
                                )
                            }
                            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                Icon(
                                    imageVector = if (isLocked) Icons.Rounded.Lock else Icons.Rounded.LockOpen,
                                    contentDescription = null,
                                    tint = if (isLocked) colors.warning else colors.textMuted,
                                    modifier = Modifier.size(18.dp),
                                )
                                Text(
                                    text = if (isLocked) "Locked" else "Open",
                                    style = typo.labelLarge,
                                    color = if (isLocked) colors.warning else colors.textSecondary,
                                )
                            }
                        }
                    }
                }
            }
        }
    }

    // Create / Change PIN 2-step flow
    when (pinFlowStep) {
        "create_1", "change_1" -> ParentalPinPromptModal(
            title = if (pinFlowStep == "create_1") "Create 4-Digit PIN" else "Enter New 4-Digit PIN",
            subtitle = "Enter 4 digits to protect locked content",
            errorMessage = pinFlowError,
            onSubmitPin = { pin ->
                pendingNewPin = pin
                pinFlowError = null
                pinFlowStep = if (pinFlowStep == "create_1") "create_2" else "change_2"
            },
            onDismiss = { pinFlowStep = null },
        )
        "create_2", "change_2" -> ParentalPinPromptModal(
            title = "Confirm 4-Digit PIN",
            subtitle = "Re-enter the same 4 digits",
            errorMessage = pinFlowError,
            onSubmitPin = { pin ->
                if (pin == pendingNewPin) {
                    val isCreate = pinFlowStep == "create_2"
                    pinFlowStep = null
                    pendingNewPin = ""
                    pinFlowError = null
                    if (isCreate) onSetPinAndEnable(pin) else onChangePin(pin)
                } else {
                    pinFlowError = "PINs did not match. Try again."
                    pinFlowStep = if (pinFlowStep == "create_2") "create_1" else "change_1"
                }
            },
            onDismiss = { pinFlowStep = null },
        )
    }
}
