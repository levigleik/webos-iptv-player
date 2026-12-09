package com.lennylxx.iptv.tv.feature.player

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.layout
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import com.lennylxx.iptv.tv.core.designsystem.components.WebIcons
import com.lennylxx.iptv.tv.core.designsystem.components.webFocusRing
import com.lennylxx.iptv.tv.core.designsystem.theme.LocalIptvColors
import com.lennylxx.iptv.tv.core.designsystem.theme.RemoteKeyBlue
import com.lennylxx.iptv.tv.core.designsystem.theme.RemoteKeyGreen
import com.lennylxx.iptv.tv.core.designsystem.theme.RemoteKeyRed
import com.lennylxx.iptv.tv.core.designsystem.theme.WEB_RADIUS_PX
import com.lennylxx.iptv.tv.core.designsystem.theme.wdp
import com.lennylxx.iptv.tv.core.designsystem.theme.wsp
import com.lennylxx.iptv.tv.core.domain.SkipIntroFormatter
import com.lennylxx.iptv.tv.core.i18n.R as I18nR
import com.lennylxx.iptv.tv.core.model.AspectRatioMode

/** `.player-menu`: the settings panel on the right edge (`player-menu.ts`). */
@Composable
internal fun PlayerMenuPanel(
    mode: PlayerMenuMode,
    entries: List<MenuEntry>,
    focusIndex: Int,
    ctx: PlayerMenuContext,
    playingName: String?,
    modifier: Modifier = Modifier,
) {
    val colors = LocalIptvColors.current
    val scroll = rememberScrollState()
    val density = LocalDensity.current
    // Keep the focused row inside the list, as revealRow() does.
    val rowStride = (67 + 6).wdp
    LaunchedEffect(focusIndex, mode) {
        val rowPx = with(density) { rowStride.toPx() }
        val top = (focusIndex * rowPx).toInt()
        val viewport = scroll.viewportSize
        if (viewport > 0) {
            if (top < scroll.value) scroll.scrollTo(top)
            else if (top + rowPx > scroll.value + viewport) scroll.scrollTo((top + rowPx - viewport).toInt())
        }
    }
    val border = OsdPalette.panelBorder
    val line = 1.wdp
    Column(
        modifier = modifier
            .fillMaxHeight()
            .width(IntrinsicSize.Max)
            .widthIn(min = 340.wdp, max = 440.wdp)
            .background(OsdPalette.panel)
            .drawBehind { drawRect(border, topLeft = Offset.Zero, size = Size(line.toPx(), size.height)) }
            .padding(24.wdp),
    ) {
        Column(modifier = Modifier.padding(bottom = 32.wdp)) {
            Text(
                text = when (mode) {
                    PlayerMenuMode.MAIN -> stringResource(I18nR.string.player_menu)
                    PlayerMenuMode.AUDIO -> stringResource(I18nR.string.player_audio_track)
                    PlayerMenuMode.SUBTITLES -> stringResource(I18nR.string.player_subtitles)
                    PlayerMenuMode.SPEED -> stringResource(I18nR.string.player_playback_speed)
                    PlayerMenuMode.ASPECT -> stringResource(I18nR.string.player_aspect_ratio)
                    PlayerMenuMode.SKIP -> stringResource(I18nR.string.player_skip_intro)
                },
                color = colors.accent,
                fontSize = 28.wsp,
                fontWeight = FontWeight.Bold,
            )
            if (mode == PlayerMenuMode.MAIN && !playingName.isNullOrBlank()) {
                Text(
                    stringResource(I18nR.string.player_playing, playingName),
                    color = OsdPalette.panelTextMuted,
                    fontSize = 18.wsp,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.padding(top = 4.wdp),
                )
            }
        }
        // .menu-items: margin -20px / padding 20px, so the scroll clip leaves room for
        // the focus glow and a nowrap label that runs past a row's padding.
        val bleed = 20.wdp
        Column(
            modifier = Modifier
                .weight(1f)
                .layout { measurable, constraints ->
                    val extra = bleed.roundToPx()
                    if (!constraints.hasBoundedWidth) {
                        // Intrinsic pass: the margin and the padding cancel out.
                        val placeable = measurable.measure(constraints)
                        return@layout layout((placeable.width - 2 * extra).coerceAtLeast(0), placeable.height) { placeable.place(-extra, 0) }
                    }
                    val placeable = measurable.measure(
                        constraints.copy(minWidth = constraints.minWidth + 2 * extra, maxWidth = constraints.maxWidth + 2 * extra),
                    )
                    layout(constraints.maxWidth, placeable.height) { placeable.place(-extra, 0) }
                }
                .verticalScroll(scroll)
                .padding(horizontal = bleed),
            verticalArrangement = Arrangement.spacedBy(6.wdp),
        ) {
            entries.forEachIndexed { index, entry ->
                MenuRowView(entry, focused = index == focusIndex, ctx = ctx)
            }
        }
    }
}

@Composable
private fun MenuRowView(entry: MenuEntry, focused: Boolean, ctx: PlayerMenuContext) {
    val colors = LocalIptvColors.current
    val radius = WEB_RADIUS_PX.wdp
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .webFocusRing(focused, colors.accent, colors.accentGlow, radius, 2.wdp, 3.wdp)
            // No clip: a long nowrap label runs past the padding, as it does on webOS.
            .background(if (focused) Color.White.copy(alpha = 0.12f) else Color.Transparent, RoundedCornerShape(radius))
            .padding(horizontal = 20.wdp, vertical = 18.wdp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(14.wdp),
    ) {
        when (entry) {
            is MenuEntry.Color -> {
                Dot(
                    when (entry.color) {
                        MenuColor.RED -> RemoteKeyRed
                        MenuColor.GREEN -> RemoteKeyGreen
                        MenuColor.BLUE -> RemoteKeyBlue
                    },
                )
                Label(
                    stringResource(
                        when (entry.color) {
                            MenuColor.RED -> I18nR.string.player_guide
                            MenuColor.GREEN -> I18nR.string.player_toggle_favorite
                            MenuColor.BLUE -> I18nR.string.common_settings
                        },
                    ),
                )
            }
            MenuEntry.OpenSkip -> {
                RowIcon(WebIcons.SkipIntro, RemoteKeyGreen)
                Label(stringResource(I18nR.string.player_skip_intro))
                Value(SkipIntroFormatter.format(ctx.skipSeconds))
            }
            MenuEntry.OpenAudio -> {
                RowIcon(WebIcons.Audio, Color(0xFF9B59B6))
                Label(stringResource(I18nR.string.player_audio_track))
                Value(ctx.audioTracks.firstOrNull { it.active }?.label.orEmpty())
            }
            MenuEntry.OpenSubtitles -> {
                RowIcon(WebIcons.Subtitle, Color(0xFF1ABC9C))
                Label(stringResource(I18nR.string.player_subtitles))
                Value(ctx.activeSidecarName ?: ctx.subtitleTracks.firstOrNull { it.active }?.label ?: stringResource(I18nR.string.common_off))
            }
            MenuEntry.OpenAspect -> {
                RowIcon(WebIcons.Aspect, Color(0xFFF06292))
                Label(stringResource(I18nR.string.player_aspect_ratio))
                Value(aspectLabel(ctx.aspect))
            }
            MenuEntry.OpenSpeed -> {
                RowIcon(WebIcons.Speed, Color(0xFFF5B041))
                Label(stringResource(I18nR.string.player_playback_speed))
                Value(speedLabel(ctx.speed))
            }
            MenuEntry.Back -> {
                Check("‹", back = true)
                Label(stringResource(I18nR.string.common_back))
            }
            is MenuEntry.PickSkip -> Pick(SkipIntroFormatter.format(entry.seconds), PlayerMenuModel.isActive(entry, ctx))
            is MenuEntry.PickAudio -> Pick(entry.track.label, PlayerMenuModel.isActive(entry, ctx), entry.track.available)
            is MenuEntry.PickSubtitle -> Pick(entry.track?.label ?: stringResource(I18nR.string.common_off), PlayerMenuModel.isActive(entry, ctx), entry.track?.available ?: true)
            is MenuEntry.PickSidecar -> Pick(entry.sidecar.name, PlayerMenuModel.isActive(entry, ctx))
            is MenuEntry.ActiveOnlineSubtitle -> Pick(entry.label, PlayerMenuModel.isActive(entry, ctx))
            is MenuEntry.PickAspect -> Pick(aspectLabel(entry.mode), PlayerMenuModel.isActive(entry, ctx))
            is MenuEntry.PickSpeed -> Pick(speedLabel(entry.rate), PlayerMenuModel.isActive(entry, ctx))
            MenuEntry.SearchOnline -> {
                Check("")
                Label(stringResource(I18nR.string.player_search_online))
            }
            MenuEntry.SubtitleSync -> {
                Check("")
                Label(stringResource(I18nR.string.player_subtitle_sync))
            }
        }
    }
}

@Composable
private fun aspectLabel(mode: AspectRatioMode): String = when (mode) {
    AspectRatioMode.AUTO -> stringResource(I18nR.string.player_aspect_auto)
    AspectRatioMode.ZOOM -> stringResource(I18nR.string.player_aspect_zoom)
    AspectRatioMode.RATIO_16_9 -> "16:9"
    AspectRatioMode.RATIO_4_3 -> "4:3"
}

// "1x", "1.5x": the rate as the webOS menu prints a JS number.
private fun speedLabel(rate: Float): String {
    val text = if (rate == rate.toInt().toFloat()) rate.toInt().toString() else rate.toString()
    return "${text}x"
}

@Composable
private fun Dot(color: Color) {
    Box(modifier = Modifier.size(14.wdp).clip(CircleShape).background(color))
}

// .menu-icon: 22 px, in the dot's slot with -4 px margins.
@Composable
private fun RowIcon(icon: ImageVector, tint: Color) {
    Icon(icon, contentDescription = null, tint = tint, modifier = Modifier.size(22.wdp))
}

@Composable
private fun Label(text: String) {
    // white-space: nowrap — the label keeps its line; the value chip gives way.
    Text(
        text,
        color = OsdPalette.panelText,
        fontSize = 22.wsp,
        maxLines = 1,
        softWrap = false,
        overflow = TextOverflow.Visible,
    )
}

@Composable
private fun androidx.compose.foundation.layout.RowScope.Value(text: String) {
    if (text.isBlank()) return
    Box(modifier = Modifier.weight(1f), contentAlignment = Alignment.CenterEnd) {
        Text(
            text,
            color = OsdPalette.panelTextMuted,
            fontSize = 16.wsp,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.padding(start = 12.wdp).widthIn(max = 140.wdp),
        )
    }
}

@Composable
private fun Check(text: String, back: Boolean = false) {
    Text(
        text,
        color = if (back) OsdPalette.panelText else Color(0xFF2ECC71),
        fontSize = if (back) 26.wsp else 22.wsp,
        fontWeight = FontWeight.Bold,
        textAlign = TextAlign.Center,
        modifier = Modifier.width(18.wdp),
    )
}

@Composable
private fun androidx.compose.foundation.layout.RowScope.Pick(label: String, active: Boolean, available: Boolean = true) {
    Check(if (active) "✓" else "")
    Text(
        label,
        color = OsdPalette.panelText.copy(alpha = if (available) 1f else 0.4f),
        fontSize = 22.wsp,
        maxLines = 1,
        overflow = TextOverflow.Ellipsis,
        modifier = Modifier.weight(1f),
    )
}
