package com.lennylxx.iptv.tv.feature.player

import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.LocalTextStyle
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shadow
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import coil3.compose.AsyncImage
import coil3.request.ImageRequest
import com.lennylxx.iptv.tv.core.designsystem.components.WebIcons
import com.lennylxx.iptv.tv.core.designsystem.components.motionEnabled
import com.lennylxx.iptv.tv.core.designsystem.components.webFocusRing
import com.lennylxx.iptv.tv.core.designsystem.theme.LocalIptvColors
import com.lennylxx.iptv.tv.core.designsystem.theme.RemoteKeyGreen
import com.lennylxx.iptv.tv.core.designsystem.theme.RemoteKeyYellow
import com.lennylxx.iptv.tv.core.designsystem.theme.WEB_RADIUS_PX
import com.lennylxx.iptv.tv.core.designsystem.theme.wdp
import com.lennylxx.iptv.tv.core.designsystem.theme.wsp
import com.lennylxx.iptv.tv.core.i18n.R as I18nR
import com.lennylxx.iptv.tv.core.model.AppConfig
import com.lennylxx.iptv.tv.core.model.Programme
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * The info bar (`player-osd.ts`, `.player-osd` in `css/player.css`): no panel
 * or scrim, white text with a soft shadow straight on the video.
 */
internal object OsdPalette {
    val textPrimary = Color.White
    val textSecondary = Color(0xFFDCDCE4)
    val textMuted = Color(0xFFB8B8C4)
    // The panels' fixed dark palette (.player-sidebar, .player-menu).
    val panel = Color(0xEB0A0A0F)
    val panelText = Color(0xFFE8E8E8)
    val panelTextSecondary = Color(0xFFA0A0B0)
    val panelTextMuted = Color(0xFF666680)
    val panelBorder = Color(0xFF2A2A3E)
    val panelBgSecondary = Color(0xFF12121A)
    val panelBgTertiary = Color(0xFF1A1A2E)
    val chip = Color.White.copy(alpha = 0.14f)
}

/** Which top-right OSD button holds the keys after Up (`PlayerOsd.focusMenu`). */
enum class OsdFocus { NONE, SKIP, MENU }

/** A pending seek target (`PlayerOsdScrub`). */
data class OsdScrub(
    val fraction: Float,
    val label: String,
    val delta: String,
    val thumbnailUrl: String?,
)

data class OsdStreamTags(val tags: List<String>, val texts: List<String>)

@Composable
private fun osdText(size: TextUnit, weight: FontWeight = FontWeight.Normal, color: Color = OsdPalette.textPrimary): TextStyle {
    // text-shadow: 0 1px 2px rgba(0,0,0,.9), 0 0 12px rgba(0,0,0,.6) — Compose draws one.
    val px = with(LocalDensity.current) { 1.wdp.toPx() }
    return LocalTextStyle.current.merge(
        fontSize = size,
        fontWeight = weight,
        color = color,
        shadow = Shadow(Color.Black.copy(alpha = 0.8f), Offset(0f, px), blurRadius = 4 * px),
    )
}

fun formatPosition(seconds: Double): String {
    val s = seconds.coerceAtLeast(0.0).toLong()
    val h = s / 3600
    val m = (s % 3600) / 60
    val sec = s % 60
    return if (h > 0) String.format(Locale.US, "%d:%02d:%02d", h, m, sec) else String.format(Locale.US, "%d:%02d", m, sec)
}

fun formatClock(ms: Long): String = SimpleDateFormat("HH:mm", Locale.US).format(Date(ms))

@Composable
private fun formatDuration(ms: Long): String {
    val totalMin = (ms / 60_000L).coerceAtLeast(0L)
    val h = totalMin / 60
    val m = totalMin % 60
    return if (h > 0) stringResource(I18nR.string.duration_hours_minutes, h, m) else stringResource(I18nR.string.duration_minutes, m)
}

// Movies and episodes: title up top, transport centered, the bar along the bottom.
@Composable
internal fun VodOsd(
    title: String,
    detail: String,
    tags: OsdStreamTags,
    paused: Boolean,
    positionSecs: Double,
    durationSecs: Double,
    scrub: OsdScrub?,
    skipAvailable: Boolean,
    focus: OsdFocus,
) {
    Column(
        modifier = Modifier.fillMaxSize().padding(start = 80.wdp, end = 80.wdp, top = 56.wdp, bottom = 48.wdp),
        verticalArrangement = Arrangement.SpaceBetween,
    ) {
        Row(verticalAlignment = Alignment.Top) {
            Column(modifier = Modifier.weight(1f)) {
                Text(title, style = osdText(40.wsp, FontWeight.SemiBold), maxLines = 1, overflow = TextOverflow.Ellipsis)
                if (detail.isNotBlank()) {
                    Text(detail, style = osdText(28.wsp, color = OsdPalette.textSecondary), maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
            }
            Row(modifier = Modifier.padding(start = 24.wdp), verticalAlignment = Alignment.CenterVertically) {
                StreamInfo(tags, modifier = Modifier.padding(end = 24.wdp))
                if (skipAvailable) SkipIntroButton(focused = focus == OsdFocus.SKIP, modifier = Modifier.padding(end = 16.wdp))
                MenuButton(focused = focus == OsdFocus.MENU)
            }
        }
        Box(modifier = Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
            Box(modifier = Modifier.size(112.wdp), contentAlignment = Alignment.Center) {
                ShadowIcon(if (paused) WebIcons.Play else WebIcons.Pause, 104.wdp)
            }
        }
        val fraction = if (durationSecs > 0) (positionSecs / durationSecs).toFloat() else 0f
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(16.wdp)) {
            Text(formatPosition(positionSecs), style = osdText(22.wsp))
            SeekBar(fraction = fraction, scrub = scrub, modifier = Modifier.weight(1f))
            Text(if (durationSecs > 0) formatPosition(durationSecs) else "", style = osdText(22.wsp, color = OsdPalette.textSecondary))
            Box(modifier = Modifier.size(32.wdp), contentAlignment = Alignment.Center) { ShadowIcon(WebIcons.Resync, 24.wdp) }
        }
    }
}

/** The Live bar along the bottom: channel, then the programme or the DVR/catch-up row. */
@Composable
internal fun LiveOsd(
    channelNumber: Int,
    channelLogo: String,
    channelName: String,
    tags: OsdStreamTags,
    now: Programme?,
    next: Programme?,
    nowMs: Long,
    dvr: LiveDvrUi?,
    catchup: CatchupUi?,
    scrub: OsdScrub?,
    paused: Boolean,
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    Column(modifier = modifier.fillMaxWidth().padding(start = 80.wdp, end = 80.wdp, bottom = 48.wdp)) {
        Row(
            modifier = Modifier.padding(bottom = 12.wdp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(16.wdp),
        ) {
            if (channelNumber > 0) Text(channelNumber.toString(), style = osdText(32.wsp, FontWeight.Medium, OsdPalette.textSecondary))
            if (channelLogo.isNotBlank()) {
                val request = remember(channelLogo, context) { ImageRequest.Builder(context).data(channelLogo).build() }
                AsyncImage(
                    model = request,
                    contentDescription = null,
                    contentScale = ContentScale.Fit,
                    modifier = Modifier.size(48.wdp).clip(RoundedCornerShape(4.wdp)),
                )
            }
            Text(
                channelName,
                style = osdText(40.wsp, FontWeight.SemiBold),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.padding(end = 8.wdp).weight(1f, fill = false),
            )
            StreamInfo(tags)
        }
        when {
            catchup != null -> {
                OsdLabel(stringResource(I18nR.string.common_catchup))
                ProgrammeDetail(catchup.title, catchup.icon, "${formatClock(catchup.startMs)} - ${formatClock(catchup.endMs)}", formatDuration(catchup.endMs - catchup.startMs))
                Row(
                    modifier = Modifier.padding(top = 16.wdp, bottom = 12.wdp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(16.wdp),
                ) {
                    SmallIcon(if (paused) WebIcons.Play else WebIcons.Pause, 28.wdp)
                    Text(formatPosition(catchup.positionSecs), style = osdText(22.wsp))
                    val f = if (catchup.durationSecs > 0) (catchup.positionSecs / catchup.durationSecs).toFloat() else 0f
                    SeekBar(fraction = f, scrub = scrub, modifier = Modifier.weight(1f))
                    Text(formatPosition(catchup.durationSecs), style = osdText(22.wsp, color = OsdPalette.textSecondary))
                    Box(modifier = Modifier.size(32.wdp), contentAlignment = Alignment.Center) { ShadowIcon(WebIcons.Resync, 24.wdp) }
                }
                if (catchup.description.isNotBlank()) Description(catchup.description)
            }
            now != null || dvr != null -> {
                OsdLabel(stringResource(if (dvr != null && !dvr.atLiveEdge) I18nR.string.player_timeshift else I18nR.string.player_now))
                if (now != null) {
                    ProgrammeDetail(
                        now.title,
                        now.icon,
                        "${formatClock(now.startMs)} - ${formatClock(now.stopMs)}",
                        stringResource(I18nR.string.player_remaining, formatDuration(now.stopMs - nowMs)),
                    )
                }
                if (dvr != null) {
                    Row(
                        modifier = Modifier.padding(top = 16.wdp, bottom = 12.wdp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(16.wdp),
                    ) {
                        SmallIcon(if (paused) WebIcons.Play else WebIcons.Pause, 28.wdp)
                        Text(
                            if (dvr.atLiveEdge) stringResource(I18nR.string.common_live) else "-${formatPosition(dvr.behindSecs)}",
                            style = osdText(22.wsp),
                            modifier = Modifier.widthIn(min = 72.wdp),
                        )
                        SeekBar(fraction = dvr.fraction, scrub = scrub, modifier = Modifier.weight(1f))
                        LiveDot(atLive = dvr.atLiveEdge)
                    }
                } else if (now != null) {
                    Row(
                        modifier = Modifier.padding(top = 16.wdp, bottom = 12.wdp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(16.wdp),
                    ) {
                        Text(formatClock(nowMs), style = osdText(22.wsp))
                        val span = (now.stopMs - now.startMs).coerceAtLeast(1L)
                        ProgressTrack(((nowMs - now.startMs).toFloat() / span).coerceIn(0f, 1f), Modifier.weight(1f))
                        Text(formatClock(now.stopMs), style = osdText(22.wsp, color = OsdPalette.textSecondary))
                    }
                }
                if (now != null && now.description.isNotBlank()) Description(now.description)
                if (next != null) {
                    Row(
                        modifier = Modifier.padding(top = 6.wdp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(12.wdp),
                    ) {
                        Text(
                            stringResource(I18nR.string.player_next),
                            style = osdText(18.wsp, FontWeight.Bold, OsdPalette.textMuted).copy(letterSpacing = 1.wsp),
                        )
                        Text(next.title, style = osdText(24.wsp, color = OsdPalette.textSecondary), maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f, fill = false))
                        Text(formatClock(next.startMs), style = osdText(24.wsp, color = OsdPalette.textMuted))
                    }
                }
            }
        }
    }
}

data class LiveDvrUi(val fraction: Float, val behindSecs: Double, val atLiveEdge: Boolean)

data class CatchupUi(
    val title: String,
    val icon: String,
    val description: String,
    val startMs: Long,
    val endMs: Long,
    val positionSecs: Double,
    val durationSecs: Double,
)

/** `.osd-next-episode`: the queued episode or movie, counting down. */
@Composable
internal fun UpNextOsd(
    title: String,
    detail: String,
    image: String,
    poster: Boolean,
    seconds: Int,
    focusPlay: Boolean,
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    val colors = LocalIptvColors.current
    Row(
        modifier = modifier.fillMaxWidth().padding(start = 80.wdp, end = 80.wdp, bottom = 48.wdp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(24.wdp),
    ) {
        if (image.isNotBlank()) {
            val request = remember(image, context) { ImageRequest.Builder(context).data(image).build() }
            AsyncImage(
                model = request,
                contentDescription = null,
                contentScale = ContentScale.Crop,
                modifier = Modifier
                    .size(width = if (poster) 144.wdp else 384.wdp, height = 216.wdp)
                    .clip(RoundedCornerShape(8.wdp))
                    .background(OsdPalette.chip),
            )
        }
        Column(modifier = Modifier.weight(1f)) {
            Text(
                stringResource(I18nR.string.player_up_next).uppercase(),
                style = osdText(20.wsp, FontWeight.SemiBold, OsdPalette.textSecondary).copy(letterSpacing = 1.wsp),
            )
            Text(title, style = osdText(40.wsp, FontWeight.SemiBold), maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(top = 4.wdp))
            if (detail.isNotBlank()) Text(detail, style = osdText(28.wsp, color = OsdPalette.textSecondary), maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text(
                pluralStringResource(I18nR.plurals.player_playing_in, seconds, seconds),
                style = osdText(24.wsp, color = OsdPalette.textSecondary),
                modifier = Modifier.padding(top = 8.wdp),
            )
            Row(modifier = Modifier.padding(top = 16.wdp), horizontalArrangement = Arrangement.spacedBy(12.wdp)) {
                val radius = 8.wdp
                Row(
                    modifier = Modifier
                        .webFocusRing(focusPlay, colors.accent, colors.accentGlow, radius, 0.dp, 3.wdp)
                        .clip(RoundedCornerShape(radius))
                        .background(colors.accent)
                        .padding(horizontal = 20.wdp, vertical = 10.wdp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Icon(WebIcons.Play, contentDescription = null, tint = Color.White, modifier = Modifier.padding(end = 8.wdp).size(22.wdp))
                    Text(stringResource(I18nR.string.player_play_now), color = Color.White, fontSize = 22.wsp, fontWeight = FontWeight.SemiBold)
                }
                Box(
                    modifier = Modifier
                        .clip(RoundedCornerShape(radius))
                        .background(OsdPalette.chip)
                        .border(1.wdp, OsdPalette.chip, RoundedCornerShape(radius))
                        .padding(horizontal = 20.wdp, vertical = 10.wdp),
                ) {
                    Text(stringResource(I18nR.string.common_cancel), color = Color.White, fontSize = 22.wsp, fontWeight = FontWeight.SemiBold)
                }
            }
        }
    }
}

/**
 * `.next-episode`: the next episode, offered over the credits. It sits clear of
 * the seek bar, so opening the info bar doesn't move it.
 */
@Composable
internal fun NextEpisodeCard(title: String, image: String, focused: Boolean, modifier: Modifier = Modifier) {
    val context = LocalContext.current
    val colors = LocalIptvColors.current
    val shape = RoundedCornerShape(WEB_RADIUS_PX.wdp)
    Column(
        modifier = modifier
            .padding(end = 80.wdp, bottom = 152.wdp)
            .width(384.wdp)
            .webFocusRing(focused, colors.accent, colors.accentGlow, WEB_RADIUS_PX.wdp, 3.wdp, 3.wdp)
            .background(OsdPalette.panelBgSecondary.copy(alpha = 0.9f), shape)
            .padding(3.wdp)
            .clip(RoundedCornerShape(5.wdp))
            .background(if (focused) OsdPalette.chip else Color.Transparent)
            .semantics { selected = focused }
            .testTag("next-episode"),
    ) {
        if (image.isNotBlank()) {
            val request = remember(image, context) { ImageRequest.Builder(context).data(image).build() }
            AsyncImage(
                model = request,
                contentDescription = null,
                contentScale = ContentScale.Crop,
                modifier = Modifier.fillMaxWidth().height(213.wdp).background(OsdPalette.chip),
            )
        }
        Row(
            modifier = Modifier.padding(horizontal = 16.wdp, vertical = 14.wdp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(16.wdp),
        ) {
            Icon(WebIcons.Play, contentDescription = null, tint = OsdPalette.panelText, modifier = Modifier.size(36.wdp))
            Column(modifier = Modifier.weight(1f)) {
                Text(stringResource(I18nR.string.player_up_next), color = OsdPalette.panelTextSecondary, fontSize = 20.wsp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                Text(title, color = OsdPalette.panelText, fontSize = 24.wsp, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
        }
    }
}

/** `.osd-message`: reconnecting, a stream error. */
@Composable
internal fun OsdMessage(text: String, modifier: Modifier = Modifier) {
    val colors = LocalIptvColors.current
    Box(modifier = modifier.fillMaxWidth().padding(start = 80.wdp, end = 80.wdp, bottom = 48.wdp), contentAlignment = Alignment.Center) {
        Text(text, style = osdText(26.wsp, color = colors.warning), modifier = Modifier.padding(20.wdp))
    }
}

@Composable
private fun OsdLabel(text: String) {
    Text(
        text.uppercase(),
        style = osdText(18.wsp, FontWeight.SemiBold, OsdPalette.textSecondary).copy(letterSpacing = 1.wsp),
        modifier = Modifier.padding(top = 4.wdp, bottom = 4.wdp),
    )
}

@Composable
private fun ProgrammeDetail(title: String, icon: String, time: String, remaining: String) {
    val context = LocalContext.current
    Row(horizontalArrangement = Arrangement.spacedBy(16.wdp)) {
        if (icon.isNotBlank()) {
            val request = remember(icon, context) { ImageRequest.Builder(context).data(icon).build() }
            AsyncImage(
                model = request,
                contentDescription = null,
                contentScale = ContentScale.Crop,
                modifier = Modifier.size(120.wdp, 80.wdp).clip(RoundedCornerShape(6.wdp)),
            )
        }
        Column {
            Text(title, style = osdText(32.wsp, FontWeight.SemiBold), maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(bottom = 4.wdp))
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(16.wdp)) {
                Text(time, style = osdText(24.wsp, color = OsdPalette.textSecondary))
                Text(remaining, style = osdText(22.wsp, color = OsdPalette.textSecondary))
            }
        }
    }
}

@Composable
private fun Description(text: String) {
    Text(
        text,
        style = osdText(22.wsp, color = OsdPalette.textSecondary).copy(lineHeight = 22.wsp * 1.3f),
        maxLines = 2,
        overflow = TextOverflow.Ellipsis,
        modifier = Modifier.padding(top = 4.wdp).widthIn(max = 1200.wdp),
    )
}

// .osd-dvr-live: a dot and "LIVE", red with a glow at the live edge.
@Composable
private fun LiveDot(atLive: Boolean) {
    val colors = LocalIptvColors.current
    val color = if (atLive) colors.danger else OsdPalette.textMuted
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.wdp)) {
        Box(
            modifier = Modifier
                .size(12.wdp)
                .let { if (atLive) it.shadow(4.wdp, CircleShape, ambientColor = colors.danger, spotColor = colors.danger) else it }
                .clip(CircleShape)
                .background(color),
        )
        Text(stringResource(I18nR.string.common_live), style = osdText(22.wsp, color = color))
    }
}

/** Format facts as quiet outlined tags (`.si-pill`), then the audio/subtitle texts (`.si-text`). */
@Composable
internal fun StreamInfo(tags: OsdStreamTags, modifier: Modifier = Modifier) {
    if (tags.tags.isEmpty() && tags.texts.isEmpty()) return
    Row(modifier = modifier, verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.wdp)) {
        tags.tags.forEach { tag ->
            Box(
                modifier = Modifier
                    .border(1.wdp, Color.White.copy(alpha = 0.7f), RoundedCornerShape(4.wdp))
                    .padding(horizontal = 8.wdp, vertical = 1.wdp),
            ) {
                Text(tag, style = osdText(16.wsp, FontWeight.SemiBold).copy(letterSpacing = 0.25f.wsp))
            }
        }
        tags.texts.forEach { Text(it, style = osdText(18.wsp, color = OsdPalette.textSecondary)) }
    }
}

// .osd-skip-btn: icon + "Skip intro", with the Green key's dot.
@Composable
private fun SkipIntroButton(focused: Boolean, modifier: Modifier = Modifier) {
    OsdTopButton(focused = focused, dot = RemoteKeyGreen, modifier = modifier) {
        Row(modifier = Modifier.padding(start = 16.wdp, end = 24.wdp), verticalAlignment = Alignment.CenterVertically) {
            ShadowIcon(WebIcons.SkipIntro, 36.wdp, Modifier.padding(end = 8.wdp))
            Text(stringResource(I18nR.string.player_skip_intro), style = osdText(24.wsp))
        }
    }
}

// .osd-menu-btn: the settings panel's sliders, with the Yellow key's dot.
@Composable
internal fun MenuButton(focused: Boolean, modifier: Modifier = Modifier) {
    OsdTopButton(focused = focused, dot = RemoteKeyYellow, modifier = modifier.size(56.wdp)) {
        ShadowIcon(WebIcons.PlayerSettings, 44.wdp)
    }
}

@Composable
private fun OsdTopButton(focused: Boolean, dot: Color, modifier: Modifier = Modifier, content: @Composable () -> Unit) {
    val colors = LocalIptvColors.current
    val radius = WEB_RADIUS_PX.wdp
    // Sized by its content (the skip button) or by the caller (the 56 px menu button).
    Box(modifier = modifier.height(56.wdp)) {
        Box(
            modifier = Modifier
                .matchParentSize()
                .webFocusRing(focused, colors.accent, colors.accentGlow, radius, 2.wdp, 3.wdp)
                .clip(RoundedCornerShape(radius))
                .background(if (focused) Color.White.copy(alpha = 0.16f) else Color.Transparent),
        )
        Box(modifier = Modifier.fillMaxHeight().align(Alignment.Center), contentAlignment = Alignment.Center) { content() }
        Box(
            modifier = Modifier
                .align(Alignment.TopEnd)
                .offset(x = 2.wdp)
                .size(14.wdp)
                .shadow(2.wdp, CircleShape)
                .clip(CircleShape)
                .background(dot),
        )
    }
}

@Composable
private fun ShadowIcon(icon: ImageVector, size: Dp, modifier: Modifier = Modifier) {
    Box(modifier = modifier.size(size)) {
        // drop-shadow(0 1px 3px rgba(0,0,0,.8))
        Icon(icon, contentDescription = null, tint = Color.Black.copy(alpha = 0.45f), modifier = Modifier.fillMaxSize().offset(y = 1.wdp))
        Icon(icon, contentDescription = null, tint = OsdPalette.textPrimary, modifier = Modifier.fillMaxSize())
    }
}

@Composable
private fun SmallIcon(icon: ImageVector, size: Dp) {
    Box(modifier = Modifier.size(32.wdp), contentAlignment = Alignment.Center) { ShadowIcon(icon, size) }
}

// .osd-progress without a seek: a 4 px track.
@Composable
private fun ProgressTrack(fraction: Float, modifier: Modifier = Modifier) {
    val colors = LocalIptvColors.current
    val shown by animateFloatAsState(fraction, if (motionEnabled()) tween(1000, easing = LinearEasing) else tween(0), label = "progress")
    Box(modifier = modifier.height(4.wdp).clip(RoundedCornerShape(2.wdp)).background(Color.White.copy(alpha = 0.35f))) {
        Box(modifier = Modifier.fillMaxWidth(shown.coerceIn(0f, 1f)).height(4.wdp).background(colors.accent))
    }
}

/**
 * `.osd-progress[data-seekbar]`: the 4 px track in a 36 px hit area, a white
 * knob at the position, and while scrubbing a hollow knob at the target with
 * the bubble (preview frame, time, jump) centered over it.
 */
@Composable
internal fun SeekBar(fraction: Float, scrub: OsdScrub?, modifier: Modifier = Modifier) {
    val colors = LocalIptvColors.current
    val shown by animateFloatAsState(fraction.coerceIn(0f, 1f), if (motionEnabled()) tween(120, easing = LinearEasing) else tween(0), label = "seek")
    BoxWithConstraints(modifier = modifier.height(36.wdp), contentAlignment = Alignment.CenterStart) {
        val width = maxWidth
        Box(modifier = Modifier.fillMaxWidth().height(4.wdp).clip(RoundedCornerShape(2.wdp)).background(Color.White.copy(alpha = 0.35f))) {
            Box(modifier = Modifier.fillMaxWidth(shown).height(4.wdp).background(colors.accent))
        }
        Box(
            modifier = Modifier
                .offset(x = width * shown - 9.wdp)
                .size(18.wdp)
                .shadow(2.wdp, CircleShape)
                .clip(CircleShape)
                .background(Color.White),
        )
        if (scrub != null) {
            val f = scrub.fraction.coerceIn(0f, 1f)
            Box(
                modifier = Modifier
                    .offset(x = width * f - 11.wdp)
                    .size(22.wdp)
                    .clip(CircleShape)
                    .background(OsdPalette.panelBgSecondary)
                    .border(4.wdp, colors.accent, CircleShape),
            )
            ScrubBubble(scrub = scrub, barWidth = width, knobX = width * f)
        }
    }
}

@Composable
private fun ScrubBubble(scrub: OsdScrub, barWidth: Dp, knobX: Dp) {
    val context = LocalContext.current
    val density = LocalDensity.current
    val lift = 26.wdp
    Layout(
        content = {
            Column(
                modifier = Modifier
                    .shadow(10.wdp, RoundedCornerShape(10.wdp))
                    .clip(RoundedCornerShape(10.wdp))
                    .background(OsdPalette.panelBgSecondary)
                    .border(1.wdp, OsdPalette.panelBorder, RoundedCornerShape(10.wdp))
                    .padding(8.wdp),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                val thumb = scrub.thumbnailUrl
                if (!thumb.isNullOrBlank()) {
                    val request = remember(thumb, context) { ImageRequest.Builder(context).data(thumb).build() }
                    AsyncImage(
                        model = request,
                        contentDescription = null,
                        contentScale = ContentScale.Fit,
                        modifier = Modifier
                            .padding(bottom = 8.wdp)
                            .width(AppConfig.Player.SEEK_PREVIEW_WIDTH.wdp)
                            .height((AppConfig.Player.SEEK_PREVIEW_WIDTH * 9 / 16).wdp)
                            .clip(RoundedCornerShape(6.wdp))
                            .background(Color.Black),
                    )
                }
                Row(modifier = Modifier.padding(horizontal = 8.wdp), verticalAlignment = Alignment.CenterVertically) {
                    Text(scrub.label, color = OsdPalette.panelText, fontSize = 26.wsp, fontWeight = FontWeight.SemiBold)
                    if (scrub.delta.isNotBlank()) {
                        Text(scrub.delta, color = OsdPalette.panelTextSecondary, fontSize = 22.wsp, modifier = Modifier.padding(start = 12.wdp))
                    }
                }
            }
        },
    ) { measurables, _ ->
        // A zero-size anchor on the bar's center line; the bubble hangs 26 px above it,
        // centered on the knob and pushed inward where it would overhang either end.
        val placeable = measurables.first().measure(androidx.compose.ui.unit.Constraints())
        layout(0, 0) {
            with(density) {
                val bar = barWidth.roundToPx()
                val knob = knobX.roundToPx()
                val x = (knob - placeable.width / 2).coerceIn(0, (bar - placeable.width).coerceAtLeast(0))
                placeable.place(x, -lift.roundToPx() - placeable.height)
            }
        }
    }
}
