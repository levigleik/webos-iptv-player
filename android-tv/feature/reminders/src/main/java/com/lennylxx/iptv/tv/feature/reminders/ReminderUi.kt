package com.lennylxx.iptv.tv.feature.reminders

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.NotificationsActive
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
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
import com.lennylxx.iptv.tv.core.designsystem.components.ConfirmationDialog
import com.lennylxx.iptv.tv.core.designsystem.components.TvFocusableSurface
import com.lennylxx.iptv.tv.core.designsystem.theme.LocalIptvColors
import com.lennylxx.iptv.tv.core.designsystem.theme.LocalIptvTypography
import com.lennylxx.iptv.tv.core.i18n.R as I18nR
import com.lennylxx.iptv.tv.core.model.Reminder
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

@Composable
fun ReminderPromptModal(
    reminder: Reminder?,
    onTuneNow: (Reminder) -> Unit,
    onDismiss: (Reminder) -> Unit,
) {
    if (reminder == null) return
    ConfirmationDialog(
        title = reminder.title,
        message = "${reminder.channelName} is starting now.",
        confirmLabel = stringResource(I18nR.string.common_continue),
        cancelLabel = stringResource(I18nR.string.common_close),
        onConfirm = { onTuneNow(reminder) },
        onDismiss = { onDismiss(reminder) },
    )
}

/**
 * Date-grouped Reminder Manager mirroring `src/components/reminder-manager.ts`.
 */
@Composable
fun ReminderManagerScreen(
    reminders: List<Reminder>,
    onDeleteReminder: (Reminder) -> Unit,
    onBack: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = LocalIptvColors.current
    val typo = LocalIptvTypography.current
    val dayFmt = remember { SimpleDateFormat("EEE, MMM d", Locale.getDefault()) }
    val timeFmt = remember { SimpleDateFormat("HH:mm", Locale.getDefault()) }

    val grouped = remember(reminders) {
        reminders.sortedBy { it.startMs }.groupBy { dayFmt.format(Date(it.startMs)) }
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
            .padding(32.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                Icon(
                    imageVector = Icons.Rounded.NotificationsActive,
                    contentDescription = null,
                    tint = colors.accent,
                    modifier = Modifier.size(28.dp),
                )
                Text(text = "Program Reminders", style = typo.displayLarge, color = colors.textPrimary)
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

        if (reminders.isEmpty()) {
            Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                Text(text = "No upcoming reminders.", style = typo.titleLarge, color = colors.textMuted)
            }
        } else {
            LazyColumn(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                grouped.forEach { (dayLabel, itemsForDay) ->
                    item(key = "day_$dayLabel") {
                        Text(text = dayLabel, style = typo.titleLarge, color = colors.accent)
                    }
                    items(itemsForDay, key = { "${it.channelKey}_${it.startMs}" }) { reminder ->
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(12.dp))
                                .background(colors.bgSecondary)
                                .border(1.dp, colors.border, RoundedCornerShape(12.dp))
                                .padding(horizontal = 18.dp, vertical = 14.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween,
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(text = reminder.title, style = typo.titleMedium, color = colors.textPrimary)
                                Spacer(modifier = Modifier.height(2.dp))
                                Text(
                                    text = "${reminder.channelName} · ${timeFmt.format(Date(reminder.startMs))} – ${timeFmt.format(Date(reminder.stopMs))}",
                                    style = typo.bodyMedium,
                                    color = colors.textSecondary,
                                )
                            }
                            TvFocusableSurface(
                                onClick = { onDeleteReminder(reminder) },
                                focusedContainerColor = colors.danger,
                            ) {
                                Text(
                                    text = stringResource(I18nR.string.common_remove),
                                    style = typo.labelLarge,
                                    color = colors.textPrimary,
                                    modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp),
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}
