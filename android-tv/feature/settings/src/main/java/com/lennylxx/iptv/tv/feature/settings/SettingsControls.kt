package com.lennylxx.iptv.tv.feature.settings

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.zIndex
import com.lennylxx.iptv.tv.core.designsystem.components.WebFocusBox
import com.lennylxx.iptv.tv.core.designsystem.components.webFocusRing
import com.lennylxx.iptv.tv.core.designsystem.theme.IptvColors
import com.lennylxx.iptv.tv.core.designsystem.theme.LocalIptvColors
import com.lennylxx.iptv.tv.core.designsystem.theme.WEB_RADIUS_PX
import com.lennylxx.iptv.tv.core.designsystem.theme.wdp
import com.lennylxx.iptv.tv.core.designsystem.theme.wsp
import com.lennylxx.iptv.tv.core.i18n.R as I18nR

internal enum class SettingsButtonVariant { PRIMARY, SECONDARY, DANGER }

/** Matches `.btn`, `.btn-primary`, `.btn-secondary`, `.btn-danger` in `css/main.css` & `css/settings.css`. */
@Composable
internal fun SettingsButton(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    variant: SettingsButtonVariant = SettingsButtonVariant.SECONDARY,
    enabled: Boolean = true,
    fullWidth: Boolean = false,
    minWidthPx: Int = 0,
    leadingDotColor: Color? = null,
    focusRequester: FocusRequester? = null,
    onFocused: (() -> Unit)? = null,
    content: (@Composable RowScope.(focused: Boolean) -> Unit)? = null,
) {
    val colors = LocalIptvColors.current
    val radius = WEB_RADIUS_PX.wdp
    val shape = RoundedCornerShape(radius)
    WebFocusBox(
        onClick = onClick,
        enabled = enabled,
        focusRequester = focusRequester,
        onFocused = onFocused,
        modifier = modifier
            .let { if (fullWidth) it.fillMaxWidth() else it }
            .alpha(if (enabled) 1f else 0.38f),
    ) { focused ->
        val bg = when (variant) {
            SettingsButtonVariant.PRIMARY -> if (focused) colors.accent else colors.accentDim
            SettingsButtonVariant.SECONDARY -> if (focused) colors.accentDim else colors.bgTertiary
            SettingsButtonVariant.DANGER -> if (focused) colors.danger else colors.danger.copy(alpha = 0.16f)
        }
        val borderColor = when {
            focused -> colors.accent
            variant == SettingsButtonVariant.PRIMARY -> colors.accent
            variant == SettingsButtonVariant.DANGER -> colors.danger.copy(alpha = 0.7f)
            else -> colors.border
        }
        val fg = when {
            focused -> Color.White
            variant == SettingsButtonVariant.PRIMARY -> Color.White
            variant == SettingsButtonVariant.DANGER -> Color(0xFFFF8A80)
            else -> colors.textPrimary
        }
        Row(
            modifier = Modifier
                .let { if (fullWidth) it.fillMaxWidth() else it }
                .defaultMinSize(minWidth = if (minWidthPx > 0) minWidthPx.wdp else 0.wdp, minHeight = 54.wdp)
                .webFocusRing(focused, colors.accent, colors.accentGlow, radius, 2.wdp, 3.wdp)
                .clip(shape)
                .background(bg)
                .border(1.5f.wdp, borderColor, shape)
                .padding(horizontal = 20.wdp, vertical = 12.wdp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.Center,
        ) {
            if (leadingDotColor != null) {
                Box(
                    modifier = Modifier
                        .padding(end = 10.wdp)
                        .size(14.wdp)
                        .clip(CircleShape)
                        .background(leadingDotColor),
                )
            }
            if (content != null) {
                content(focused)
            } else {
                Text(
                    text = text,
                    color = fg,
                    fontSize = 22.wsp,
                    fontWeight = if (variant == SettingsButtonVariant.PRIMARY) FontWeight.SemiBold else FontWeight.Normal,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    textAlign = TextAlign.Center,
                )
            }
        }
    }
}

/** Matches `.settings-input` (`css/settings.css` lines 607-621). */
@Composable
internal fun SettingsInput(
    value: String,
    onValueChange: (String) -> Unit,
    placeholder: String = "",
    modifier: Modifier = Modifier,
    isPassword: Boolean = false,
    keyboardType: KeyboardType = KeyboardType.Text,
    onFocused: (() -> Unit)? = null,
) {
    val colors = LocalIptvColors.current
    val radius = WEB_RADIUS_PX.wdp
    val shape = RoundedCornerShape(radius)
    var focused by remember { mutableStateOf(false) }

    Box(
        modifier = modifier
            .fillMaxWidth()
            .defaultMinSize(minHeight = 54.wdp)
            .webFocusRing(focused, colors.accent, colors.accentGlow, radius, 2.wdp, 3.wdp)
            .clip(shape)
            .background(colors.bgSecondary)
            .border(2.wdp, if (focused) colors.accent else colors.border, shape)
            .padding(horizontal = 16.wdp, vertical = 12.wdp),
        contentAlignment = Alignment.CenterStart,
    ) {
        if (value.isEmpty() && placeholder.isNotEmpty()) {
            Text(
                text = placeholder,
                color = colors.textMuted,
                fontSize = 22.wsp,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
        BasicTextField(
            value = value,
            onValueChange = onValueChange,
            singleLine = true,
            textStyle = TextStyle(
                color = colors.textPrimary,
                fontSize = 22.wsp,
            ),
            cursorBrush = SolidColor(colors.accent),
            visualTransformation = if (isPassword) PasswordVisualTransformation() else VisualTransformation.None,
            keyboardOptions = KeyboardOptions(keyboardType = keyboardType),
            modifier = Modifier
                .fillMaxWidth()
                .onFocusChanged { st ->
                    focused = st.isFocused
                    if (st.isFocused) onFocused?.invoke()
                },
        )
    }
}

internal data class DropdownOption<T>(
    val value: T,
    val label: String,
)

/** Matches `.dropdown` / `.dropdown-trigger` / `.dropdown-menu` (`css/settings.css` lines 515-605). */
@Composable
internal fun <T> SettingsDropdown(
    options: List<DropdownOption<T>>,
    selectedValue: T,
    onSelect: (T) -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    minWidthPx: Int = 320,
    onFocused: (() -> Unit)? = null,
) {
    val colors = LocalIptvColors.current
    val radius = WEB_RADIUS_PX.wdp
    val shape = RoundedCornerShape(radius)
    var expanded by remember { mutableStateOf(false) }
    val triggerFocus = remember { FocusRequester() }
    val activeOptionFocus = remember { FocusRequester() }
    val currentLabel = options.firstOrNull { it.value == selectedValue }?.label
        ?: options.firstOrNull()?.label.orEmpty()

    LaunchedEffect(expanded) {
        if (expanded) {
            runCatching { activeOptionFocus.requestFocus() }
        }
    }

    Column(
        modifier = modifier
            .width(minWidthPx.wdp)
            .alpha(if (enabled) 1f else 0.55f),
    ) {
        WebFocusBox(
            onClick = { if (enabled) expanded = !expanded },
            enabled = enabled,
            focusRequester = triggerFocus,
            onFocused = onFocused,
            modifier = Modifier.fillMaxWidth(),
        ) { focused ->
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .defaultMinSize(minHeight = 54.wdp)
                    .webFocusRing(focused, colors.accent, colors.accentGlow, radius, 2.wdp, 3.wdp)
                    .clip(shape)
                    .background(colors.bgSecondary)
                    .border(2.wdp, if (focused || expanded) colors.accent else colors.border, shape)
                    .padding(horizontal = 16.wdp, vertical = 12.wdp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Text(
                    text = currentLabel,
                    color = colors.textPrimary,
                    fontSize = 22.wsp,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f, fill = false),
                )
                Spacer(modifier = Modifier.width(12.wdp))
                val caretColor = if (expanded) colors.accent else colors.textSecondary
                Canvas(modifier = Modifier.size(width = 14.wdp, height = 8.wdp)) {
                    rotate(if (expanded) 180f else 0f) {
                        val path = Path().apply {
                            moveTo(0f, 0f)
                            lineTo(size.width, 0f)
                            lineTo(size.width / 2f, size.height)
                            close()
                        }
                        drawPath(path, caretColor)
                    }
                }
            }
        }

        if (expanded) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(top = 6.wdp)
                    .heightIn(max = 340.wdp)
                    .clip(shape)
                    .background(colors.bgSecondary)
                    .border(2.wdp, colors.border, shape)
                    .verticalScroll(rememberScrollState())
                    .padding(horizontal = 10.wdp, vertical = 8.wdp)
                    .onPreviewKeyEvent { ev ->
                        if (ev.type == KeyEventType.KeyUp && (ev.key == Key.Back || ev.key == Key.Escape)) {
                            expanded = false
                            runCatching { triggerFocus.requestFocus() }
                            true
                        } else {
                            false
                        }
                    },
            ) {
                val activeIdx = options.indexOfFirst { it.value == selectedValue }.coerceAtLeast(0)
                options.forEachIndexed { idx, opt ->
                    val isSelected = opt.value == selectedValue
                    WebFocusBox(
                        onClick = {
                            onSelect(opt.value)
                            expanded = false
                            runCatching { triggerFocus.requestFocus() }
                        },
                        focusRequester = if (idx == activeIdx) activeOptionFocus else null,
                        modifier = Modifier.fillMaxWidth(),
                    ) { optFocused ->
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(6.wdp))
                                .background(if (optFocused) colors.bgTertiary else Color.Transparent)
                                .padding(horizontal = 16.wdp, vertical = 12.wdp),
                        ) {
                            Text(
                                text = opt.label,
                                color = if (isSelected) colors.accent else colors.textPrimary,
                                fontSize = 22.wsp,
                                fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Normal,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                    }
                }
            }
        }
    }
}

/** Matches `.toggle-group` / `.toggle-option` (`css/settings.css` lines 790-792, 974-1006). */
@Composable
internal fun <T> SettingsToggleGroup(
    options: List<DropdownOption<T>>,
    selectedValue: T,
    onSelect: (T) -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    onFocused: (() -> Unit)? = null,
) {
    val colors = LocalIptvColors.current
    val radius = WEB_RADIUS_PX.wdp
    Row(modifier = modifier.alpha(if (enabled) 1f else 0.38f)) {
        options.forEachIndexed { idx, opt ->
            val active = opt.value == selectedValue
            val shape = when {
                options.size == 1 -> RoundedCornerShape(radius)
                idx == 0 -> RoundedCornerShape(topStart = radius, bottomStart = radius)
                idx == options.lastIndex -> RoundedCornerShape(topEnd = radius, bottomEnd = radius)
                else -> RoundedCornerShape(0.wdp)
            }
            WebFocusBox(
                onClick = { if (enabled) onSelect(opt.value) },
                enabled = enabled,
                onFocused = onFocused,
                modifier = Modifier
                    .let { if (idx > 0) it.offset(x = (-2 * idx).wdp) else it }
                    .zIndex(if (active) 1f else 0f),
            ) { focused ->
                val bg = if (active) colors.accent else colors.bgTertiary
                val borderColor = when {
                    focused -> colors.accent
                    active -> colors.accent
                    else -> colors.border
                }
                val fg = if (active) Color.White else colors.textSecondary
                val halo = 3.wdp
                Box(
                    modifier = Modifier
                        .defaultMinSize(minWidth = 120.wdp, minHeight = 52.wdp)
                        .drawBehind {
                            if (!focused) return@drawBehind
                            val h = halo.toPx()
                            drawRoundRect(
                                color = colors.accentGlow,
                                topLeft = Offset(-h, -h),
                                size = Size(size.width + 2 * h, size.height + 2 * h),
                                cornerRadius = CornerRadius(radius.toPx() + h),
                            )
                        }
                        .clip(shape)
                        .background(bg)
                        .border(2.wdp, borderColor, shape)
                        .padding(horizontal = 24.wdp, vertical = 10.wdp),
                    contentAlignment = Alignment.Center,
                ) {
                    Text(
                        text = opt.label,
                        color = if (focused && !active) colors.textPrimary else fg,
                        fontSize = 22.wsp,
                        fontWeight = if (active) FontWeight.SemiBold else FontWeight.Normal,
                        maxLines = 1,
                        softWrap = false,
                    )
                }
            }
        }
    }
}

/** Matches `.source-toggle` pill switch (`css/settings.css` lines 1008-1053). */
@Composable
internal fun SettingsSourceSwitch(
    enabled: Boolean,
    onToggle: () -> Unit,
    modifier: Modifier = Modifier,
    onFocused: (() -> Unit)? = null,
) {
    val colors = LocalIptvColors.current
    val radius = WEB_RADIUS_PX.wdp
    val shape = RoundedCornerShape(radius)
    WebFocusBox(onClick = onToggle, modifier = modifier, onFocused = onFocused) { focused ->
        Row(
            modifier = Modifier
                .webFocusRing(focused, colors.accent, colors.accentGlow, radius, 2.wdp, 3.wdp)
                .clip(shape)
                .background(if (focused) colors.bgTertiary else Color.Transparent)
                .padding(horizontal = 10.wdp, vertical = 10.wdp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.wdp),
        ) {
            Box(
                modifier = Modifier
                    .size(width = 50.wdp, height = 26.wdp)
                    .clip(RoundedCornerShape(15.wdp))
                    .background(if (enabled) colors.accent else colors.bgTertiary)
                    .border(2.wdp, if (enabled) colors.accent else colors.border, RoundedCornerShape(15.wdp)),
                contentAlignment = if (enabled) Alignment.CenterEnd else Alignment.CenterStart,
            ) {
                Box(
                    modifier = Modifier
                        .padding(horizontal = 4.wdp)
                        .size(16.wdp)
                        .clip(CircleShape)
                        .background(if (enabled) Color.White else colors.textMuted),
                )
            }
            Text(
                text = stringResource(if (enabled) I18nR.string.settings_on else I18nR.string.settings_off),
                color = colors.textSecondary,
                fontSize = 18.wsp,
                maxLines = 1,
            )
        }
    }
}

/** Matches `.theme-swatch` (`src/components/settings.ts` lines 141-171, `css/settings.css` lines 1123-1264). */
@Composable
internal fun SettingsThemeSwatch(
    theme: IptvColors,
    active: Boolean,
    onSelect: () -> Unit,
    onPreview: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val radius = WEB_RADIUS_PX.wdp
    val shape = RoundedCornerShape(radius)
    WebFocusBox(
        onClick = onSelect,
        onFocused = onPreview,
        modifier = modifier,
    ) { focused ->
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .webFocusRing(focused, theme.accent, theme.accentGlow, radius, 2.wdp, 3.wdp)
                .clip(shape)
                .background(theme.bgPrimary)
                .border(2.wdp, if (focused || active) theme.accent else theme.border, shape),
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(14.wdp),
                verticalArrangement = Arrangement.spacedBy(10.wdp),
            ) {
                // Mini tab bar
                Row(horizontalArrangement = Arrangement.spacedBy(12.wdp)) {
                    Column {
                        Text(
                            text = stringResource(I18nR.string.nav_live),
                            color = theme.accent,
                            fontSize = 14.wsp,
                            fontWeight = FontWeight.Bold,
                            maxLines = 1,
                        )
                        Box(modifier = Modifier.padding(top = 2.wdp).width(26.wdp).height(2.wdp).background(theme.accent))
                    }
                    Text(
                        text = stringResource(I18nR.string.nav_movies),
                        color = theme.textSecondary.copy(alpha = 0.7f),
                        fontSize = 14.wsp,
                        fontWeight = FontWeight.Bold,
                        maxLines = 1,
                    )
                    Text(
                        text = stringResource(I18nR.string.nav_series),
                        color = theme.textSecondary.copy(alpha = 0.7f),
                        fontSize = 14.wsp,
                        fontWeight = FontWeight.Bold,
                        maxLines = 1,
                    )
                }
                // Mini channel tiles
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.wdp),
                ) {
                    listOf("ch1" to true, "ch2" to false, "ch3" to false).forEach { (lbl, isFocus) ->
                        Box(
                            modifier = Modifier
                                .weight(1f)
                                .height(42.wdp)
                                .clip(RoundedCornerShape(6.wdp))
                                .background(theme.bgCard)
                                .border(
                                    2.wdp,
                                    if (isFocus) theme.accent else Color.Transparent,
                                    RoundedCornerShape(6.wdp),
                                )
                                .padding(5.wdp),
                            contentAlignment = Alignment.BottomStart,
                        ) {
                            Text(
                                text = lbl,
                                color = if (isFocus) theme.textPrimary else theme.textSecondary,
                                fontSize = 12.wsp,
                                maxLines = 1,
                            )
                        }
                    }
                }
                // Mini rows
                Column(verticalArrangement = Arrangement.spacedBy(6.wdp)) {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(22.wdp)
                            .clip(RoundedCornerShape(4.wdp))
                            .background(theme.bgSecondary)
                            .padding(horizontal = 8.wdp),
                        contentAlignment = Alignment.CenterStart,
                    ) {
                        Text(
                            text = stringResource(I18nR.string.settings_preview_channel_one),
                            color = theme.textSecondary,
                            fontSize = 13.wsp,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(22.wdp)
                            .clip(RoundedCornerShape(4.wdp))
                            .background(theme.bgSecondary)
                            .padding(horizontal = 8.wdp),
                        contentAlignment = Alignment.CenterStart,
                    ) {
                        Text(
                            text = stringResource(I18nR.string.settings_preview_channel_two),
                            color = theme.textMuted,
                            fontSize = 13.wsp,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                }
                // Mini footer
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        text = stringResource(I18nR.string.settings_preview_epg_now),
                        color = theme.textMuted,
                        fontSize = 12.wsp,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f),
                    )
                    Row(horizontalArrangement = Arrangement.spacedBy(6.wdp)) {
                        Box(modifier = Modifier.size(12.wdp).clip(CircleShape).background(theme.danger))
                        Box(modifier = Modifier.size(12.wdp).clip(CircleShape).background(theme.success))
                        Box(modifier = Modifier.size(12.wdp).clip(CircleShape).background(theme.warning))
                    }
                }
            }
            // Theme name bar
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(theme.bgSecondary)
                    .padding(horizontal = 14.wdp, vertical = 10.wdp),
            ) {
                Text(
                    text = theme.displayName,
                    color = if (active) theme.accent else theme.textPrimary,
                    fontSize = 19.wsp,
                    fontWeight = FontWeight.Bold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
    }
}

/** Matches `.settings-advanced-row` (`css/settings.css` lines 221-279). */
@Composable
internal fun SettingsAdvancedRow(
    groupLabel: String,
    title: String,
    hint: String,
    showTopDivider: Boolean = true,
    accentPrefix: String? = null,
    control: @Composable () -> Unit,
) {
    val colors = LocalIptvColors.current
    var rowHasFocus by remember { mutableStateOf(false) }
    val accent = colors.accent
    val border = colors.border
    val barPx = 3.wdp
    val divPx = 1.wdp
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .defaultMinSize(minHeight = 100.wdp)
            .onFocusChanged { rowHasFocus = it.hasFocus }
            .background(if (rowHasFocus) accent.copy(alpha = 0.06f) else Color.Transparent)
            .drawBehind {
                if (showTopDivider) {
                    drawRect(border, topLeft = Offset.Zero, size = Size(size.width, divPx.toPx()))
                }
                if (rowHasFocus) {
                    drawRect(accent, topLeft = Offset.Zero, size = Size(barPx.toPx(), size.height))
                }
            }
            .padding(horizontal = 20.wdp, vertical = 14.wdp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            text = groupLabel,
            color = colors.textMuted,
            fontSize = 18.wsp,
            fontWeight = FontWeight.SemiBold,
            modifier = Modifier.width(160.wdp),
        )
        Column(
            modifier = Modifier
                .weight(1f)
                .padding(start = 28.wdp),
        ) {
            if (accentPrefix != null) {
                Row(horizontalArrangement = Arrangement.spacedBy(6.wdp)) {
                    Text(
                        text = accentPrefix,
                        color = colors.accent,
                        fontSize = 24.wsp,
                        fontWeight = FontWeight.Bold,
                    )
                    Text(
                        text = title,
                        color = colors.textPrimary,
                        fontSize = 24.wsp,
                        fontWeight = FontWeight.SemiBold,
                    )
                }
            } else {
                Text(
                    text = title,
                    color = colors.textPrimary,
                    fontSize = 24.wsp,
                    fontWeight = FontWeight.SemiBold,
                )
            }
            if (hint.isNotBlank()) {
                Text(
                    text = hint,
                    color = colors.textMuted,
                    fontSize = 18.wsp,
                    lineHeight = 24.wsp,
                    modifier = Modifier.padding(top = 5.wdp),
                )
            }
        }
        Box(
            modifier = Modifier
                .padding(start = 24.wdp)
                .widthIn(min = 340.wdp),
            contentAlignment = Alignment.CenterEnd,
        ) {
            control()
        }
    }
}
