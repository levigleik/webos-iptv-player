package com.lennylxx.iptv.tv.feature.parental

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Backspace
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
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
import com.lennylxx.iptv.tv.core.designsystem.components.TvModalContainer
import com.lennylxx.iptv.tv.core.designsystem.theme.LocalIptvColors
import com.lennylxx.iptv.tv.core.designsystem.theme.LocalIptvTypography
import com.lennylxx.iptv.tv.core.i18n.R as I18nR
import com.lennylxx.iptv.tv.core.model.AppConfig
import kotlinx.coroutines.delay

enum class PinPromptMode {
    VERIFY,
    CREATE,
    CONFIRM,
}

/**
 * 4-digit TV PIN prompt mirroring `src/components/parental-pin-prompt.ts`.
 * Supports both hardware remote digits 0-9 and D-pad numeric keypad with persistent throttle lockout.
 */
@Composable
fun ParentalPinPromptModal(
    title: String,
    subtitle: String = "",
    errorMessage: String? = null,
    blockedUntilMs: Long = 0L,
    onSubmitPin: (String) -> Unit,
    onDismiss: () -> Unit,
) {
    val colors = LocalIptvColors.current
    val typo = LocalIptvTypography.current
    var entered by remember(title, subtitle) { mutableStateOf("") }
    var nowMs by remember { mutableLongStateOf(System.currentTimeMillis()) }

    val remainingSecs = ((blockedUntilMs - nowMs + 999L) / 1000L).coerceAtLeast(0L)
    val isLockedOut = remainingSecs > 0L

    LaunchedEffect(blockedUntilMs) {
        while (System.currentTimeMillis() < blockedUntilMs) {
            nowMs = System.currentTimeMillis()
            delay(500L)
        }
        nowMs = System.currentTimeMillis()
    }

    LaunchedEffect(errorMessage) {
        if (!errorMessage.isNullOrBlank()) {
            entered = ""
        }
    }

    fun appendDigit(d: Int) {
        if (isLockedOut || entered.length >= AppConfig.PARENTAL_PIN_LENGTH) return
        val next = entered + d.toString()
        entered = next
        if (next.length == AppConfig.PARENTAL_PIN_LENGTH) {
            onSubmitPin(next)
            entered = ""
        }
    }

    fun backspace() {
        if (entered.isNotEmpty()) entered = entered.dropLast(1)
    }

    TvModalContainer(onDismiss = onDismiss) { initialFocus ->
        Column(
            modifier = Modifier
                .width(440.dp)
                .clip(RoundedCornerShape(18.dp))
                .background(colors.bgSecondary)
                .border(1.dp, colors.border, RoundedCornerShape(18.dp))
                .onPreviewKeyEvent { ev ->
                    if (ev.type != KeyEventType.KeyUp) return@onPreviewKeyEvent false
                    val digit = keyToDigit(ev.key)
                    if (digit != null) {
                        appendDigit(digit)
                        true
                    } else if (ev.key == Key.Backspace || ev.key == Key.Delete) {
                        backspace()
                        true
                    } else {
                        false
                    }
                }
                .padding(28.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                Icon(
                    imageVector = Icons.Rounded.Lock,
                    contentDescription = null,
                    tint = colors.accent,
                    modifier = Modifier.size(24.dp),
                )
                Text(text = title, style = typo.titleLarge, color = colors.textPrimary)
            }
            if (subtitle.isNotBlank()) {
                Text(text = subtitle, style = typo.bodyMedium, color = colors.textSecondary)
            }

            // 4 PIN dots
            Row(horizontalArrangement = Arrangement.spacedBy(18.dp), modifier = Modifier.padding(vertical = 8.dp)) {
                repeat(AppConfig.PARENTAL_PIN_LENGTH) { idx ->
                    val filled = idx < entered.length
                    Box(
                        modifier = Modifier
                            .size(18.dp)
                            .clip(CircleShape)
                            .background(if (filled) colors.accent else colors.bgTertiary)
                            .border(1.5.dp, if (filled) colors.accent else colors.border, CircleShape),
                    )
                }
            }

            if (isLockedOut) {
                Text(
                    text = "Too many wrong attempts. Try again in ${remainingSecs}s.",
                    style = typo.labelLarge,
                    color = colors.danger,
                )
            } else if (!errorMessage.isNullOrBlank()) {
                Text(text = errorMessage, style = typo.labelLarge, color = colors.danger)
            }

            // 3x4 TV D-pad keypad
            val rows = listOf(
                listOf(1, 2, 3),
                listOf(4, 5, 6),
                listOf(7, 8, 9),
            )
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                rows.forEachIndexed { rIdx, digits ->
                    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        digits.forEachIndexed { cIdx, digit ->
                            TvFocusableSurface(
                                onClick = { appendDigit(digit) },
                                focusRequester = if (rIdx == 0 && cIdx == 0) initialFocus else null,
                                modifier = Modifier.size(width = 96.dp, height = 52.dp),
                            ) {
                                Box(modifier = Modifier.fillMaxWidth().padding(vertical = 12.dp), contentAlignment = Alignment.Center) {
                                    Text(text = digit.toString(), style = typo.titleLarge, color = colors.textPrimary)
                                }
                            }
                        }
                    }
                }
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    TvFocusableSurface(
                        onClick = onDismiss,
                        modifier = Modifier.size(width = 96.dp, height = 52.dp),
                    ) {
                        Box(modifier = Modifier.fillMaxWidth().padding(vertical = 14.dp), contentAlignment = Alignment.Center) {
                            Text(text = stringResource(I18nR.string.common_cancel), style = typo.labelLarge, color = colors.textSecondary)
                        }
                    }
                    TvFocusableSurface(
                        onClick = { appendDigit(0) },
                        modifier = Modifier.size(width = 96.dp, height = 52.dp),
                    ) {
                        Box(modifier = Modifier.fillMaxWidth().padding(vertical = 12.dp), contentAlignment = Alignment.Center) {
                            Text(text = "0", style = typo.titleLarge, color = colors.textPrimary)
                        }
                    }
                    TvFocusableSurface(
                        onClick = { backspace() },
                        modifier = Modifier.size(width = 96.dp, height = 52.dp),
                    ) {
                        Box(modifier = Modifier.fillMaxWidth().padding(vertical = 14.dp), contentAlignment = Alignment.Center) {
                            Icon(
                                imageVector = Icons.Rounded.Backspace,
                                contentDescription = null,
                                tint = colors.textPrimary,
                                modifier = Modifier.size(20.dp),
                            )
                        }
                    }
                }
            }
            Spacer(modifier = Modifier.height(2.dp))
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
