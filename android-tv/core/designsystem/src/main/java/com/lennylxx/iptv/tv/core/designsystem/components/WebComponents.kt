package com.lennylxx.iptv.tv.core.designsystem.components

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.focusGroup
import androidx.compose.foundation.focusable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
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
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.scale
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size as GeoSize
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import coil3.compose.AsyncImage
import coil3.request.ImageRequest
import coil3.size.Size
import com.lennylxx.iptv.tv.core.designsystem.theme.LocalIptvColors
import com.lennylxx.iptv.tv.core.designsystem.theme.WEB_RADIUS_PX
import com.lennylxx.iptv.tv.core.designsystem.theme.catalogControl
import com.lennylxx.iptv.tv.core.designsystem.theme.catalogFocus
import com.lennylxx.iptv.tv.core.designsystem.theme.catalogSurface
import com.lennylxx.iptv.tv.core.designsystem.theme.wdp
import com.lennylxx.iptv.tv.core.designsystem.theme.wsp

/**
 * A D-pad target without any look of its own: OK (center/enter) fires on key
 * up, as on webOS, and the content draws the focused state itself.
 */
@Composable
fun WebFocusBox(
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    focusRequester: FocusRequester? = null,
    onFocused: (() -> Unit)? = null,
    // False while its surface leaves (a menu sliding out): no focus, no clicks.
    enabled: Boolean = true,
    content: @Composable (focused: Boolean) -> Unit,
) {
    var focused by remember { mutableStateOf(false) }
    var pressed by remember { mutableStateOf(false) }
    val interaction = remember { MutableInteractionSource() }
    Box(
        modifier = modifier
            .let { if (focusRequester != null) it.focusRequester(focusRequester) else it }
            .onFocusChanged { state ->
                focused = state.isFocused
                if (!state.isFocused) pressed = false
                if (state.isFocused && enabled) onFocused?.invoke()
            }
            .onPreviewKeyEvent { event ->
                val confirm = event.key == Key.DirectionCenter || event.key == Key.Enter || event.key == Key.NumPadEnter
                if (!confirm || !enabled) return@onPreviewKeyEvent false
                // Only a press that started here clicks: the release of the OK that
                // opened this surface (and moved focus to it) must not.
                when (event.type) {
                    KeyEventType.KeyDown -> pressed = true
                    KeyEventType.KeyUp -> if (pressed) {
                        pressed = false
                        onClick()
                    }
                }
                true
            }
            .focusProperties { canFocus = enabled }
            .focusable(interactionSource = interaction)
            .clickable(interactionSource = interaction, indication = null, enabled = enabled, onClick = onClick),
    ) {
        content(focused)
    }
}

/**
 * The shared `[data-focusable].focused` look (css/navigation.css): the border
 * takes `--focus-ring` (the accent) whatever the element sets, inside a 3 px
 * `--accent-glow` halo.
 */
fun Modifier.webFocusRing(focused: Boolean, ring: Color, glow: Color, radius: Dp, borderWidth: Dp, halo: Dp): Modifier =
    drawBehind {
        if (!focused) return@drawBehind
        val h = halo.toPx()
        drawRoundRect(
            color = glow,
            topLeft = Offset(-h, -h),
            size = GeoSize(size.width + 2 * h, size.height + 2 * h),
            cornerRadius = CornerRadius(radius.toPx() + h),
        )
    }.border(borderWidth, if (focused) ring else Color.Transparent, RoundedCornerShape(radius))

/**
 * The ring of a focused `.detail-btn-primary`: the accent ring vanishes on an
 * accent fill, so this one takes the text color, 4 px clear of the button.
 */
fun Modifier.webPrimaryFocusRing(focused: Boolean, ring: Color, gap: Color, radius: Dp, width: Dp): Modifier =
    drawBehind {
        if (!focused) return@drawBehind
        for ((color, spread) in listOf(ring to width.toPx() * 2, gap to width.toPx())) {
            drawRoundRect(
                color = color,
                topLeft = Offset(-spread, -spread),
                size = GeoSize(size.width + 2 * spread, size.height + 2 * spread),
                cornerRadius = CornerRadius(radius.toPx() + spread),
            )
        }
    }

/** `.detail-btn` (and `.detail-btn-primary`): an action on a detail page. */
@Composable
fun WebDetailButton(
    text: String,
    icon: ImageVector,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    primary: Boolean = false,
    focusRequester: FocusRequester? = null,
    onFocused: (() -> Unit)? = null,
) {
    val colors = LocalIptvColors.current
    val shape = RoundedCornerShape(WEB_RADIUS_PX.wdp)
    WebFocusBox(onClick = onClick, modifier = modifier, focusRequester = focusRequester, onFocused = onFocused) { focused ->
        val bg = when {
            primary -> colors.accent
            focused -> colors.catalogControl
            else -> Color.Transparent
        }
        val fg = if (primary) Color.White else colors.textPrimary
        Row(
            modifier = Modifier
                .scale(if (focused) 1.03f else 1f)
                .defaultMinSize(minHeight = 64.wdp)
                .let {
                    if (primary) {
                        it.webPrimaryFocusRing(focused, colors.textPrimary, colors.bgPrimary, WEB_RADIUS_PX.wdp, 4.wdp)
                    } else {
                        it.webFocusRing(focused, colors.accent, colors.accentGlow, WEB_RADIUS_PX.wdp, 3.wdp, 3.wdp)
                    }
                }
                .clip(shape)
                .background(bg)
                .padding(horizontal = if (primary) 32.wdp else 20.wdp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.wdp),
        ) {
            Icon(imageVector = icon, contentDescription = null, tint = fg, modifier = Modifier.size(28.wdp))
            Text(
                text = text,
                color = fg,
                fontSize = 24.wsp,
                fontWeight = if (primary) FontWeight.SemiBold else FontWeight.Medium,
                maxLines = 1,
            )
        }
    }
}

/** `.series-season-btn`: a season, or a movie's version, read as a tab. */
@Composable
fun WebTabButton(
    text: String,
    active: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    focusRequester: FocusRequester? = null,
    onFocused: (() -> Unit)? = null,
    trailing: (@Composable () -> Unit)? = null,
) {
    val colors = LocalIptvColors.current
    val shape = RoundedCornerShape(WEB_RADIUS_PX.wdp)
    val underline = 3.wdp
    WebFocusBox(onClick = onClick, modifier = modifier, focusRequester = focusRequester, onFocused = onFocused) { focused ->
        val accent = colors.accent
        Row(
            modifier = Modifier
                .scale(if (focused) 1.03f else 1f)
                .defaultMinSize(minHeight = 56.wdp)
                .webFocusRing(focused, colors.accent, colors.accentGlow, WEB_RADIUS_PX.wdp, 3.wdp, 3.wdp)
                .clip(shape)
                .background(if (focused) colors.catalogControl else Color.Transparent)
                .drawBehind {
                    // box-shadow: inset 0 -3px 0 var(--accent)
                    if (active) {
                        val h = underline.toPx()
                        drawRect(accent, topLeft = Offset(0f, size.height - h), size = GeoSize(size.width, h))
                    }
                }
                .padding(horizontal = 16.wdp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                text = text,
                color = if (active || focused) colors.textPrimary else colors.textSecondary,
                fontSize = 26.wsp,
                fontWeight = FontWeight.SemiBold,
                maxLines = 1,
            )
            trailing?.invoke()
        }
    }
}

/**
 * `.catalog-tile`: a 220×330 poster with its name under it. Focus draws the
 * 3 px `--catalog-focus` outline 2 px out, its glow, and scales the poster.
 */
@Composable
fun WebPosterTile(
    name: String,
    poster: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    focusRequester: FocusRequester? = null,
    onFocused: (() -> Unit)? = null,
    showName: Boolean = true,
    overlay: (@Composable () -> Unit)? = null,
) {
    val colors = LocalIptvColors.current
    val context = LocalContext.current
    val radius = 12.wdp
    val outline = 3.wdp
    val outlineGap = 2.wdp
    val glow = 6.wdp
    WebFocusBox(onClick = onClick, modifier = modifier.width(220.wdp), focusRequester = focusRequester, onFocused = onFocused) { focused ->
        val focusColor = colors.catalogFocus
        Column {
            Box(
                modifier = Modifier
                    .size(220.wdp, 330.wdp)
                    .scale(if (focused) 1.04f else 1f)
                    .drawBehind {
                        if (!focused) return@drawBehind
                        val r = radius.toPx()
                        val gap = outlineGap.toPx()
                        val w = outline.toPx()
                        val g = glow.toPx()
                        // box-shadow: 0 0 0 6px focus/0.25
                        drawRoundRect(
                            color = focusColor.copy(alpha = 0.25f),
                            topLeft = Offset(-g, -g),
                            size = GeoSize(size.width + 2 * g, size.height + 2 * g),
                            cornerRadius = CornerRadius(r + g),
                        )
                        // outline: 3px solid focus, offset 2px
                        val o = gap + w / 2
                        drawRoundRect(
                            color = focusColor,
                            topLeft = Offset(-o, -o),
                            size = GeoSize(size.width + 2 * o, size.height + 2 * o),
                            cornerRadius = CornerRadius(r + o),
                            style = Stroke(width = w),
                        )
                    }
                    .clip(RoundedCornerShape(radius))
                    .background(colors.catalogSurface),
                contentAlignment = Alignment.Center,
            ) {
                if (poster.isNotBlank()) {
                    val request = remember(poster, context) {
                        ImageRequest.Builder(context).data(poster).size(Size(330, 495)).build()
                    }
                    AsyncImage(
                        model = request,
                        contentDescription = null,
                        contentScale = ContentScale.Crop,
                        modifier = Modifier.fillMaxSize(),
                    )
                } else {
                    Text(text = name.take(1), color = colors.textSecondary, fontSize = 72.wsp)
                }
                overlay?.invoke()
            }
            if (showName) {
                Text(
                    text = name,
                    color = colors.textPrimary,
                    fontSize = 22.wsp,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier
                        .padding(top = 10.wdp)
                        .offset(y = if (focused) 4.wdp else 0.wdp),
                )
            }
        }
    }
}

/** A placeholder block with the catalog surface color (loading rows). */
@Composable
fun WebPlaceholder(width: Int, height: Int, modifier: Modifier = Modifier) {
    Box(
        modifier = modifier
            .width(width.wdp)
            .height(height.wdp)
            .clip(RoundedCornerShape(WEB_RADIUS_PX.wdp))
            .background(LocalIptvColors.current.catalogSurface),
    )
}

/**
 * Keeps focus out of a layer drawn under an open overlay (the section under
 * the search box): neither the D-pad nor a request can move focus into it.
 */
fun Modifier.focusBlocked(blocked: Boolean): Modifier =
    focusProperties { onEnter = { if (blocked) cancelFocusChange() } }.focusGroup()
