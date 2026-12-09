package com.lennylxx.iptv.tv.feature.player

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.focusable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shadow
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.lennylxx.iptv.tv.core.designsystem.components.TvModalContainer
import com.lennylxx.iptv.tv.core.designsystem.components.WebFocusBox
import com.lennylxx.iptv.tv.core.designsystem.components.WebIcons
import com.lennylxx.iptv.tv.core.designsystem.theme.LocalIptvColors
import com.lennylxx.iptv.tv.core.designsystem.theme.LocalOverlayColors
import com.lennylxx.iptv.tv.core.designsystem.theme.WEB_RADIUS_PX
import com.lennylxx.iptv.tv.core.designsystem.theme.wdp
import com.lennylxx.iptv.tv.core.designsystem.theme.wsp
import com.lennylxx.iptv.tv.core.domain.SubtitleSearchDomain
import com.lennylxx.iptv.tv.core.i18n.R as I18nR
import com.lennylxx.iptv.tv.core.model.AppConfig
import com.lennylxx.iptv.tv.core.model.OnlineSubtitleResult
import com.lennylxx.iptv.tv.core.model.SubtitleProviderId
import com.lennylxx.iptv.tv.core.parsers.SubtitleCue
import java.text.NumberFormat
import java.util.Locale
import kotlin.math.abs
import kotlin.math.roundToInt

/**
 * Renders SRT, WebVTT, and full-styled ASS/SSA cues (9-grid `\an1..9` alignment,
 * scaled `\pos(x,y)`, primary/outline/shadow colors, bold/italic/underline/strikeout,
 * multi-layer simultaneous dialogues) synchronized to `position + subtitleOffsetMs`.
 */
@Composable
fun StyledAssSubtitleOverlay(
    cues: List<SubtitleCue>,
    modifier: Modifier = Modifier,
) {
    if (cues.isEmpty()) return
    BoxWithConstraints(
        modifier = modifier
            .fillMaxSize()
            .padding(horizontal = 48.dp, vertical = 34.dp),
    ) {
        val maxWidthPx = constraints.maxWidth.toFloat().coerceAtLeast(1f)
        val maxHeightPx = constraints.maxHeight.toFloat().coerceAtLeast(1f)

        val positioned = cues.filter { it.posX != null && it.posY != null }
        val alignedGroups = cues.filter { it.posX == null || it.posY == null }.groupBy { it.alignment }

        for ((alignNum, groupCues) in alignedGroups) {
            val boxAlignment = assAlignmentToCompose(alignNum)
            val textAlign = when (alignNum) {
                1, 4, 7 -> TextAlign.Start
                3, 6, 9 -> TextAlign.End
                else -> TextAlign.Center
            }
            Column(
                modifier = Modifier.align(boxAlignment),
                horizontalAlignment = when (alignNum) {
                    1, 4, 7 -> Alignment.Start
                    3, 6, 9 -> Alignment.End
                    else -> Alignment.CenterHorizontally
                },
                verticalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                for (cue in groupCues) {
                    SubtitleCueText(cue = cue, textAlign = textAlign)
                }
            }
        }

        for (cue in positioned) {
            val refW = cue.playResX.takeIf { it > 0 }?.toFloat() ?: 1920f
            val refH = cue.playResY.takeIf { it > 0 }?.toFloat() ?: 1080f
            val xPx = ((cue.posX ?: 0f) / refW * maxWidthPx).roundToInt().coerceIn(0, maxWidthPx.roundToInt())
            val yPx = ((cue.posY ?: 0f) / refH * maxHeightPx).roundToInt().coerceIn(0, maxHeightPx.roundToInt())
            Box(modifier = Modifier.offset { IntOffset(xPx, yPx) }) {
                SubtitleCueText(cue = cue, textAlign = TextAlign.Center)
            }
        }
    }
}

@Composable
private fun SubtitleCueText(
    cue: SubtitleCue,
    textAlign: TextAlign,
) {
    val fontSizeSp = if (cue.fontSizeSp > 0f && cue.playResY > 0) {
        // Scale ASS script font size relative to 1080p TV canvas
        ((cue.fontSizeSp / cue.playResY.toFloat()) * 640f).coerceIn(18f, 44f)
    } else {
        26f
    }
    val deco = when {
        cue.underline && cue.strikeOut -> TextDecoration.combine(listOf(TextDecoration.Underline, TextDecoration.LineThrough))
        cue.underline -> TextDecoration.Underline
        cue.strikeOut -> TextDecoration.LineThrough
        else -> TextDecoration.None
    }
    val style = TextStyle(
        color = Color(cue.primaryColorArgb),
        fontSize = fontSizeSp.sp,
        lineHeight = (fontSizeSp * 1.24f).sp,
        fontWeight = if (cue.bold) FontWeight.Bold else FontWeight.SemiBold,
        fontStyle = if (cue.italic) FontStyle.Italic else FontStyle.Normal,
        textDecoration = deco,
        textAlign = textAlign,
        shadow = Shadow(
            color = Color(cue.outlineColorArgb),
            offset = Offset(cue.shadowPx.coerceAtLeast(1f), cue.shadowPx.coerceAtLeast(1f)),
            blurRadius = (cue.outlinePx * 2.5f).coerceIn(2f, 10f),
        ),
    )

    Box(
        modifier = Modifier
            .clip(RoundedCornerShape(6.dp))
            .background(Color.Black.copy(alpha = 0.56f))
            .padding(horizontal = 14.dp, vertical = 5.dp),
    ) {
        Text(text = cue.text, style = style)
    }
}

private fun assAlignmentToCompose(an: Int): Alignment = when (an) {
    1 -> Alignment.BottomStart
    2 -> Alignment.BottomCenter
    3 -> Alignment.BottomEnd
    4 -> Alignment.CenterStart
    5 -> Alignment.Center
    6 -> Alignment.CenterEnd
    7 -> Alignment.TopStart
    8 -> Alignment.TopCenter
    9 -> Alignment.TopEnd
    else -> Alignment.BottomCenter
}

/**
 * Live Subtitle Timing Offset overlay (±60s, step 0.25s) mirroring `.subs-offset-card`
 * (`src/components/subtitle-offset-overlay.ts` + `css/player.css`).
 */
@Composable
fun SubtitleOffsetOverlay(
    offsetSecs: Double,
    onAdjustOffset: (Double) -> Unit,
    onDismiss: () -> Unit,
) {
    val colors = LocalIptvColors.current
    val overlay = LocalOverlayColors.current
    val step = AppConfig.Player.SUBTITLE_OFFSET_STEP_SECS
    val resetFocus = remember { FocusRequester() }
    val okFocus = remember { FocusRequester() }

    TvModalContainer(onDismiss = onDismiss, scrim = Color.Transparent) { adjusterFocus ->
        Column(
            modifier = Modifier
                .widthIn(min = 480.wdp, max = 660.wdp)
                .clip(RoundedCornerShape(12.wdp))
                .background(overlay.surfaceElevated.copy(alpha = 0.88f))
                .border(1.wdp, overlay.border, RoundedCornerShape(12.wdp))
                .padding(horizontal = 36.wdp, vertical = 28.wdp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Text(
                text = stringResource(I18nR.string.player_subtitle_sync),
                color = overlay.textSecondary,
                fontSize = 24.wsp,
                modifier = Modifier.padding(bottom = 14.wdp),
            )
            val sign = when {
                offsetSecs > 0.0 -> "+"
                offsetSecs < 0.0 -> "-"
                else -> ""
            }
            WebFocusBox(
                onClick = onDismiss,
                focusRequester = adjusterFocus,
                modifier = Modifier
                    .padding(bottom = 16.wdp)
                    .testTag("subtitle_offset_adjuster")
                    .onPreviewKeyEvent { ev ->
                        if (ev.type != KeyEventType.KeyDown) return@onPreviewKeyEvent false
                        when (ev.key) {
                            Key.DirectionLeft -> {
                                onAdjustOffset(offsetSecs - step)
                                true
                            }
                            Key.DirectionRight -> {
                                onAdjustOffset(offsetSecs + step)
                                true
                            }
                            Key.DirectionDown -> {
                                runCatching { okFocus.requestFocus() }
                                true
                            }
                            Key.DirectionUp -> true
                            else -> false
                        }
                    },
            ) { focused ->
                Row(
                    modifier = Modifier
                        .clip(RoundedCornerShape(10.wdp))
                        .background(if (focused) colors.accentDim.copy(alpha = 0.35f) else Color.White.copy(alpha = 0.06f))
                        .border(
                            width = if (focused) 2.wdp else 1.wdp,
                            color = if (focused) colors.accent else overlay.border.copy(alpha = 0.7f),
                            shape = RoundedCornerShape(10.wdp),
                        )
                        .padding(horizontal = 18.wdp, vertical = 10.wdp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(20.wdp),
                ) {
                    Icon(
                        imageVector = WebIcons.ChevronLeft,
                        contentDescription = null,
                        tint = if (focused) colors.accent else overlay.textSecondary,
                        modifier = Modifier.size(30.wdp),
                    )
                    Text(
                        text = String.format(Locale.US, "%s%.2f s", sign, abs(offsetSecs)),
                        color = overlay.textPrimary,
                        fontSize = 52.wsp,
                        fontWeight = FontWeight.Bold,
                    )
                    Icon(
                        imageVector = WebIcons.ChevronRight,
                        contentDescription = null,
                        tint = if (focused) colors.accent else overlay.textSecondary,
                        modifier = Modifier.size(30.wdp),
                    )
                }
            }
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(bottom = 14.wdp)
                    .clip(RoundedCornerShape(8.wdp))
                    .background(Color.White.copy(alpha = 0.06f))
                    .border(1.wdp, overlay.border.copy(alpha = 0.6f), RoundedCornerShape(8.wdp))
                    .padding(horizontal = 16.wdp, vertical = 12.wdp),
                verticalArrangement = Arrangement.spacedBy(8.wdp),
            ) {
                SubtitleSyncTipRow(
                    badge = "-",
                    text = stringResource(I18nR.string.subtitle_sync_tip_late),
                )
                SubtitleSyncTipRow(
                    badge = "+",
                    text = stringResource(I18nR.string.subtitle_sync_tip_early),
                )
            }
            Text(
                text = stringResource(I18nR.string.subtitle_sync_hint),
                color = overlay.textSecondary,
                fontSize = 17.wsp,
                textAlign = TextAlign.Center,
                modifier = Modifier.padding(bottom = 18.wdp),
            )
            Row(
                horizontalArrangement = Arrangement.spacedBy(16.wdp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                WebFocusBox(
                    onClick = { onAdjustOffset(0.0) },
                    focusRequester = resetFocus,
                    modifier = Modifier.onPreviewKeyEvent { ev ->
                        if (ev.type != KeyEventType.KeyDown) return@onPreviewKeyEvent false
                        when (ev.key) {
                            Key.DirectionRight -> {
                                runCatching { okFocus.requestFocus() }
                                true
                            }
                            Key.DirectionUp -> {
                                runCatching { adjusterFocus.requestFocus() }
                                true
                            }
                            Key.DirectionLeft, Key.DirectionDown -> true
                            else -> false
                        }
                    },
                ) { focused ->
                    Box(
                        modifier = Modifier
                            .widthIn(min = 140.wdp)
                            .clip(RoundedCornerShape(WEB_RADIUS_PX.wdp))
                            .background(if (focused) colors.accentDim else Color.White.copy(alpha = 0.1f))
                            .border(
                                1.wdp,
                                if (focused) colors.accent else Color.Transparent,
                                RoundedCornerShape(WEB_RADIUS_PX.wdp),
                            )
                            .padding(horizontal = 24.wdp, vertical = 10.wdp),
                        contentAlignment = Alignment.Center,
                    ) {
                        Text(
                            text = stringResource(I18nR.string.subtitle_reset),
                            color = if (focused) Color.White else overlay.textPrimary,
                            fontSize = 20.wsp,
                        )
                    }
                }
                WebFocusBox(
                    onClick = onDismiss,
                    focusRequester = okFocus,
                    modifier = Modifier.onPreviewKeyEvent { ev ->
                        if (ev.type != KeyEventType.KeyDown) return@onPreviewKeyEvent false
                        when (ev.key) {
                            Key.DirectionLeft -> {
                                runCatching { resetFocus.requestFocus() }
                                true
                            }
                            Key.DirectionUp -> {
                                runCatching { adjusterFocus.requestFocus() }
                                true
                            }
                            Key.DirectionRight, Key.DirectionDown -> true
                            else -> false
                        }
                    },
                ) { focused ->
                    Box(
                        modifier = Modifier
                            .widthIn(min = 140.wdp)
                            .clip(RoundedCornerShape(WEB_RADIUS_PX.wdp))
                            .background(if (focused) colors.accentDim else Color.White.copy(alpha = 0.14f))
                            .border(
                                1.wdp,
                                if (focused) colors.accent else Color.Transparent,
                                RoundedCornerShape(WEB_RADIUS_PX.wdp),
                            )
                            .padding(horizontal = 28.wdp, vertical = 10.wdp),
                        contentAlignment = Alignment.Center,
                    ) {
                        Text(
                            text = stringResource(I18nR.string.common_ok),
                            color = if (focused) Color.White else overlay.textPrimary,
                            fontSize = 20.wsp,
                            fontWeight = FontWeight.SemiBold,
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun SubtitleSyncTipRow(badge: String, text: String) {
    val colors = LocalIptvColors.current
    val overlay = LocalOverlayColors.current
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.wdp),
    ) {
        Box(
            modifier = Modifier
                .size(28.wdp)
                .clip(RoundedCornerShape(6.wdp))
                .background(colors.accent.copy(alpha = 0.22f))
                .border(1.wdp, colors.accent.copy(alpha = 0.6f), RoundedCornerShape(6.wdp)),
            contentAlignment = Alignment.Center,
        ) {
            Text(
                text = badge,
                color = Color.White,
                fontSize = 19.wsp,
                fontWeight = FontWeight.Bold,
            )
        }
        Text(
            text = text,
            color = overlay.textPrimary.copy(alpha = 0.92f),
            fontSize = 18.wsp,
            lineHeight = 23.wsp,
        )
    }
}

/**
 * Online Subtitle Search overlay (SubDL / OpenSubtitles / Assrt)
 * mirroring `.subs-overlay` (`src/components/subtitle-search-overlay.ts` + `css/player.css`).
 */
@Composable
fun SubtitleSearchOverlay(
    initialQuery: String,
    isSearching: Boolean,
    results: List<OnlineSubtitleResult>,
    errorMessage: String?,
    onSearch: (manualQuery: String) -> Unit,
    onPickResult: (OnlineSubtitleResult) -> Unit,
    onDismiss: () -> Unit,
) {
    val colors = LocalIptvColors.current
    val overlay = LocalOverlayColors.current
    var query by remember(initialQuery) { mutableStateOf(initialQuery) }
    var inputFocused by remember { mutableStateOf(false) }
    val overlayFocus = remember { FocusRequester() }
    val firstRowFocus = remember { FocusRequester() }
    val inputFocus = remember { FocusRequester() }

    LaunchedEffect(isSearching, results.size) {
        if (!isSearching && results.isNotEmpty() && !inputFocused) {
            runCatching { firstRowFocus.requestFocus() }
        }
    }

    TvModalContainer(
        onDismiss = onDismiss,
        initialFocusRequester = overlayFocus,
        scrim = Color.Black.copy(alpha = 0.45f),
    ) { _ ->
        Column(
            modifier = Modifier
                .width(1100.wdp)
                .heightIn(min = 240.wdp, max = 600.wdp)
                .clip(RoundedCornerShape(12.wdp))
                .background(overlay.surfaceElevated.copy(alpha = 0.95f))
                .border(1.wdp, overlay.border, RoundedCornerShape(12.wdp))
                .focusRequester(overlayFocus)
                .focusable()
                .onPreviewKeyEvent { ev ->
                    if (!inputFocused && results.isEmpty() && ev.type == KeyEventType.KeyDown && ev.key == Key.DirectionUp) {
                        runCatching { inputFocus.requestFocus() }
                        true
                    } else {
                        false
                    }
                }
                .padding(24.wdp),
        ) {
            Text(
                text = stringResource(I18nR.string.subtitle_online),
                color = overlay.textPrimary,
                fontSize = 32.wsp,
                fontWeight = FontWeight.SemiBold,
                modifier = Modifier.padding(bottom = 16.wdp),
            )

            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(bottom = 16.wdp)
                    .clip(RoundedCornerShape(WEB_RADIUS_PX.wdp))
                    .background(colors.bgTertiary)
                    .border(
                        2.wdp,
                        if (inputFocused) colors.accent else Color.Transparent,
                        RoundedCornerShape(WEB_RADIUS_PX.wdp),
                    )
                    .padding(horizontal = 16.wdp, vertical = 12.wdp),
                contentAlignment = Alignment.CenterStart,
            ) {
                if (query.isEmpty()) {
                    Text(
                        text = stringResource(I18nR.string.subtitle_search_title),
                        color = colors.textMuted,
                        fontSize = 24.wsp,
                    )
                }
                BasicTextField(
                    value = query,
                    onValueChange = { query = it },
                    singleLine = true,
                    textStyle = TextStyle(
                        color = overlay.textPrimary,
                        fontSize = 24.wsp,
                    ),
                    cursorBrush = SolidColor(colors.accent),
                    keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                    keyboardActions = KeyboardActions(
                        onSearch = {
                            val trimmed = query.trim()
                            if (trimmed.isNotEmpty()) onSearch(trimmed)
                        },
                    ),
                    modifier = Modifier
                        .fillMaxWidth()
                        .focusRequester(inputFocus)
                        .onFocusChanged { inputFocused = it.isFocused }
                        .onPreviewKeyEvent { ev ->
                            if (ev.type != KeyEventType.KeyDown) return@onPreviewKeyEvent false
                            when (ev.key) {
                                Key.Enter, Key.NumPadEnter -> {
                                    val trimmed = query.trim()
                                    if (trimmed.isNotEmpty()) onSearch(trimmed)
                                    true
                                }
                                Key.DirectionDown -> {
                                    if (results.isNotEmpty()) {
                                        runCatching { firstRowFocus.requestFocus() }
                                        true
                                    } else {
                                        false
                                    }
                                }
                                else -> false
                            }
                        },
                )
            }

            when {
                isSearching -> {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(vertical = 32.wdp),
                        contentAlignment = Alignment.Center,
                    ) {
                        Text(
                            text = stringResource(I18nR.string.subtitle_searching),
                            color = overlay.textSecondary,
                            fontSize = 24.wsp,
                        )
                    }
                }
                !errorMessage.isNullOrBlank() -> {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(vertical = 32.wdp),
                        contentAlignment = Alignment.Center,
                    ) {
                        Text(
                            text = errorMessage,
                            color = colors.danger,
                            fontSize = 24.wsp,
                            textAlign = TextAlign.Center,
                        )
                    }
                }
                results.isEmpty() -> {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(vertical = 32.wdp),
                        contentAlignment = Alignment.Center,
                    ) {
                        Text(
                            text = stringResource(I18nR.string.subtitle_none_found),
                            color = overlay.textSecondary,
                            fontSize = 24.wsp,
                        )
                    }
                }
                else -> {
                    LazyColumn(
                        modifier = Modifier
                            .fillMaxWidth()
                            .weight(1f, fill = false),
                        verticalArrangement = Arrangement.spacedBy(4.wdp),
                    ) {
                        itemsIndexed(results, key = { idx, res -> "${res.providerId}:${res.id}:$idx" }) { idx, res ->
                            val rowLabel = formatSubtitleResultLabel(res)
                            WebFocusBox(
                                onClick = { onPickResult(res) },
                                focusRequester = if (idx == 0) firstRowFocus else null,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .onPreviewKeyEvent { ev ->
                                        if (idx == 0 && ev.type == KeyEventType.KeyDown && ev.key == Key.DirectionUp) {
                                            runCatching { inputFocus.requestFocus() }
                                            true
                                        } else {
                                            false
                                        }
                                    },
                            ) { focused ->
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .clip(RoundedCornerShape(6.wdp))
                                        .background(if (focused) colors.accentDim else Color.Transparent)
                                        .padding(horizontal = 16.wdp, vertical = 12.wdp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(12.wdp),
                                ) {
                                    Text(
                                        text = rowLabel,
                                        color = if (focused) Color.White else overlay.textSecondary,
                                        fontSize = 22.wsp,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                        modifier = Modifier.weight(1f),
                                    )
                                    if (res.downloads > 0) {
                                        Row(
                                            verticalAlignment = Alignment.CenterVertically,
                                            horizontalArrangement = Arrangement.spacedBy(5.wdp),
                                        ) {
                                            Icon(
                                                imageVector = WebIcons.Download,
                                                contentDescription = null,
                                                tint = if (focused) Color.White else colors.textMuted,
                                                modifier = Modifier.size(16.wdp),
                                            )
                                            Text(
                                                text = NumberFormat.getIntegerInstance(Locale.US).format(res.downloads),
                                                color = if (focused) Color.White else colors.textMuted,
                                                fontSize = 18.wsp,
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
    }
}

private fun formatSubtitleResultLabel(r: OnlineSubtitleResult): String {
    val provider = when (r.providerId) {
        SubtitleProviderId.OPENSUBTITLES -> "OpenSubtitles"
        SubtitleProviderId.SUBDL -> "SubDL"
        SubtitleProviderId.ASSRT -> "Assrt"
    }
    val lang = SubtitleSearchDomain.languageDisplayName(r.language)
    val release = r.releaseName.ifBlank { r.fileName }
    val parts = buildList {
        add(provider)
        if (lang.isNotBlank()) add(lang)
        if (release.isNotBlank()) add(release)
        if (r.hearingImpaired) add("HI")
    }
    return parts.joinToString(" · ")
}
