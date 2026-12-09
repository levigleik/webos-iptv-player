package com.lennylxx.iptv.tv.core.designsystem.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.focusGroup
import androidx.compose.foundation.focusable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AccountCircle
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.CalendarMonth
import androidx.compose.material.icons.rounded.ChildCare
import androidx.compose.material.icons.rounded.Favorite
import androidx.compose.material.icons.rounded.History
import androidx.compose.material.icons.rounded.Home
import androidx.compose.material.icons.rounded.LiveTv
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.Movie
import androidx.compose.material.icons.rounded.MusicNote
import androidx.compose.material.icons.rounded.Newspaper
import androidx.compose.material.icons.rounded.Public
import androidx.compose.material.icons.rounded.Radio
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material.icons.rounded.SportsSoccer
import androidx.compose.material.icons.rounded.Tv
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.lennylxx.iptv.tv.core.designsystem.theme.LocalIptvColors
import com.lennylxx.iptv.tv.core.designsystem.theme.LocalIptvTypography
import com.lennylxx.iptv.tv.core.designsystem.theme.LocalOverlayColors
import com.lennylxx.iptv.tv.core.model.AppSection
import com.lennylxx.iptv.tv.core.model.BuiltinChannelGroup

/**
 * Standard 10-foot focusable surface with a single unambiguous focus ring.
 */
@Composable
fun TvFocusableSurface(
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    onLongClick: (() -> Unit)? = null,
    selected: Boolean = false,
    shape: Shape = RoundedCornerShape(10.dp),
    containerColor: Color = LocalIptvColors.current.bgCard,
    focusedContainerColor: Color = LocalIptvColors.current.bgTertiary,
    focusRequester: FocusRequester? = null,
    onFocused: (() -> Unit)? = null,
    content: @Composable (focused: Boolean) -> Unit,
) {
    val colors = LocalIptvColors.current
    var focused by remember { mutableStateOf(false) }

    val borderStroke = when {
        focused -> BorderStroke(2.5.dp, colors.accent)
        selected -> BorderStroke(1.dp, colors.accentDim)
        else -> BorderStroke(1.dp, colors.border.copy(alpha = 0.45f))
    }

    val bg = when {
        focused -> focusedContainerColor
        selected -> colors.accentDim.copy(alpha = 0.22f)
        else -> containerColor
    }

    var pressDownAt by remember { mutableStateOf(0L) }

    val baseMod = modifier
        .let { if (focusRequester != null) it.focusRequester(focusRequester) else it }
        .clip(shape)
        .background(bg)
        .border(borderStroke, shape)
        .onFocusChanged { state ->
            focused = state.isFocused
            if (state.isFocused) onFocused?.invoke()
        }
        .onPreviewKeyEvent { event ->
            val isConfirm = event.key == Key.DirectionCenter ||
                event.key == Key.Enter ||
                event.key == Key.NumPadEnter
            if (!isConfirm) return@onPreviewKeyEvent false
            when (event.type) {
                KeyEventType.KeyDown -> {
                    if (pressDownAt == 0L) {
                        pressDownAt = System.currentTimeMillis()
                    }
                    if (onLongClick != null && System.currentTimeMillis() - pressDownAt >= 550L) {
                        pressDownAt = -1L
                        onLongClick()
                    }
                    true
                }
                KeyEventType.KeyUp -> {
                    // A release without a press here belongs to the OK that opened this surface.
                    val pressedHere = pressDownAt > 0L
                    pressDownAt = 0L
                    if (pressedHere) onClick()
                    true
                }
                else -> false
            }
        }
        .focusable()
        .clickable(onClick = onClick)

    Box(modifier = baseMod) {
        content(focused)
    }
}

/**
 * Modal focus-trapping container analogous to pushing a modal `FocusScope` on webOS.
 * Prevents D-pad focus from escaping to underlying surfaces while visible.
 */
@OptIn(ExperimentalComposeUiApi::class)
@Composable
fun TvModalContainer(
    onDismiss: () -> Unit,
    modifier: Modifier = Modifier,
    initialFocusRequester: FocusRequester = remember { FocusRequester() },
    scrim: Color = Color.Black.copy(alpha = 0.68f),
    content: @Composable (FocusRequester) -> Unit,
) {
    LaunchedEffect(Unit) {
        runCatching { initialFocusRequester.requestFocus() }
    }

    Box(
        modifier = modifier
            .fillMaxSize()
            .focusProperties {
                onExit = { cancelFocusChange() }
            }
            .focusGroup()
            .onPreviewKeyEvent { event ->
                if (event.type == KeyEventType.KeyUp &&
                    (event.key == Key.Back || event.key == Key.Escape)
                ) {
                    onDismiss()
                    true
                } else {
                    false
                }
            },
        contentAlignment = Alignment.Center,
    ) {
        // The scrim fades in under a dialog that drops into place (catalog-fade-in / catalog-panel-in).
        Box(modifier = Modifier.fillMaxSize().webFadeIn().background(scrim))
        Box(modifier = Modifier.webPanelIn(), contentAlignment = Alignment.Center) {
            content(initialFocusRequester)
        }
    }
}

@Composable
fun ConfirmationDialog(
    title: String,
    message: String,
    confirmLabel: String,
    cancelLabel: String,
    onConfirm: () -> Unit,
    onDismiss: () -> Unit,
    destructive: Boolean = false,
) {
    val colors = LocalIptvColors.current
    val typo = LocalIptvTypography.current

    TvModalContainer(onDismiss = onDismiss) { initialFocus ->
        Column(
            modifier = Modifier
                .widthIn(min = 420.dp, max = 560.dp)
                .clip(RoundedCornerShape(16.dp))
                .background(colors.bgSecondary)
                .border(1.dp, colors.border, RoundedCornerShape(16.dp))
                .padding(28.dp),
        ) {
            Text(text = title, style = typo.titleLarge, color = colors.textPrimary)
            Spacer(modifier = Modifier.height(10.dp))
            Text(text = message, style = typo.bodyMedium, color = colors.textSecondary)
            Spacer(modifier = Modifier.height(24.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(16.dp)) {
                TvFocusableSurface(
                    onClick = onConfirm,
                    focusRequester = initialFocus,
                    containerColor = if (destructive) colors.danger.copy(alpha = 0.2f) else colors.bgCard,
                    focusedContainerColor = if (destructive) colors.danger else colors.accent,
                ) { focused ->
                    Text(
                        text = confirmLabel,
                        style = typo.labelLarge,
                        color = if (focused) colors.bgPrimary else colors.textPrimary,
                        modifier = Modifier.padding(horizontal = 24.dp, vertical = 12.dp),
                    )
                }
                TvFocusableSurface(
                    onClick = onDismiss,
                    containerColor = colors.bgCard,
                    focusedContainerColor = colors.bgTertiary,
                ) {
                    Text(
                        text = cancelLabel,
                        style = typo.labelLarge,
                        color = colors.textPrimary,
                        modifier = Modifier.padding(horizontal = 24.dp, vertical = 12.dp),
                    )
                }
            }
        }
    }
}

@Composable
fun ToastBanner(
    message: String?,
    modifier: Modifier = Modifier,
) {
    if (message.isNullOrBlank()) return
    val overlay = LocalOverlayColors.current
    val typo = LocalIptvTypography.current

    Box(
        modifier = modifier
            .clip(RoundedCornerShape(24.dp))
            .background(overlay.surfaceElevated)
            .border(1.dp, overlay.border, RoundedCornerShape(24.dp))
            .padding(horizontal = 22.dp, vertical = 12.dp),
    ) {
        Text(
            text = message,
            style = typo.bodyMedium,
            color = overlay.textPrimary,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

@Composable
fun LiveBadge(
    label: String = "LIVE",
    modifier: Modifier = Modifier,
) {
    val colors = LocalIptvColors.current
    val typo = LocalIptvTypography.current

    Row(
        modifier = modifier
            .clip(RoundedCornerShape(6.dp))
            .background(colors.danger)
            .padding(horizontal = 8.dp, vertical = 3.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        Box(
            modifier = Modifier
                .size(6.dp)
                .clip(CircleShape)
                .background(Color.White),
        )
        Text(
            text = label,
            style = typo.labelSmall.copy(fontWeight = FontWeight.Bold),
            color = Color.White,
        )
    }
}

@Composable
fun ParentalLockBadge(modifier: Modifier = Modifier) {
    val colors = LocalIptvColors.current
    Icon(
        imageVector = Icons.Rounded.Lock,
        contentDescription = null,
        tint = colors.warning,
        modifier = modifier.size(16.dp),
    )
}

@Composable
fun AvatarBadge(
    name: String,
    size: Dp = 36.dp,
    modifier: Modifier = Modifier,
) {
    val colors = LocalIptvColors.current
    val typo = LocalIptvTypography.current
    val initial = name.trim().firstOrNull()?.uppercaseChar()?.toString() ?: "?"

    Box(
        modifier = modifier
            .size(size)
            .clip(CircleShape)
            .background(colors.accentDim),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            text = initial,
            style = typo.labelLarge,
            color = Color.White,
        )
    }
}

fun sectionIcon(section: AppSection): ImageVector = when (section) {
    AppSection.HOME -> Icons.Rounded.Home
    AppSection.MOVIES -> Icons.Rounded.Movie
    AppSection.SERIES -> Icons.Rounded.Tv
    AppSection.LIVE -> Icons.Rounded.LiveTv
    AppSection.EPG -> Icons.Rounded.CalendarMonth
    AppSection.SETTINGS -> Icons.Rounded.Settings
    AppSection.SEARCH -> Icons.Rounded.Search
}

fun groupIconFor(groupKey: String, label: String): ImageVector {
    return when (groupKey) {
        BuiltinChannelGroup.ALL.key -> Icons.Rounded.LiveTv
        BuiltinChannelGroup.FAVORITES.key -> Icons.Rounded.Favorite
        BuiltinChannelGroup.RECENTLY_WATCHED.key -> Icons.Rounded.History
        else -> {
            val lower = label.lowercase()
            when {
                "sport" in lower || "futebol" in lower || "esport" in lower -> Icons.Rounded.SportsSoccer
                "news" in lower || "notíc" in lower || "notic" in lower -> Icons.Rounded.Newspaper
                "movie" in lower || "film" in lower || "cine" in lower -> Icons.Rounded.Movie
                "kid" in lower || "infantil" in lower || "cartoon" in lower -> Icons.Rounded.ChildCare
                "music" in lower || "músic" in lower -> Icons.Rounded.MusicNote
                "radio" in lower || "rádio" in lower -> Icons.Rounded.Radio
                "4k" in lower || "uhd" in lower -> Icons.Rounded.AutoAwesome
                "int" in lower || "world" in lower -> Icons.Rounded.Public
                else -> Icons.Rounded.Tv
            }
        }
    }
}

fun accountIcon(): ImageVector = Icons.Rounded.AccountCircle
