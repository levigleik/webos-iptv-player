package com.lennylxx.iptv.tv.feature.navigation

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.EnterExitState
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.core.MutableTransitionState
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.focusGroup
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import com.lennylxx.iptv.tv.core.designsystem.components.CssEase
import com.lennylxx.iptv.tv.core.designsystem.components.WebFocusBox
import com.lennylxx.iptv.tv.core.designsystem.components.fullMotion
import com.lennylxx.iptv.tv.core.designsystem.components.motionEnabled
import com.lennylxx.iptv.tv.core.designsystem.components.WebIcons
import com.lennylxx.iptv.tv.core.designsystem.components.webFocusRing
import com.lennylxx.iptv.tv.core.designsystem.theme.LocalIptvColors
import com.lennylxx.iptv.tv.core.designsystem.theme.RemoteKeyGreen
import com.lennylxx.iptv.tv.core.designsystem.theme.RemoteKeyRed
import com.lennylxx.iptv.tv.core.designsystem.theme.WEB_RADIUS_PX
import com.lennylxx.iptv.tv.core.designsystem.theme.wdp
import com.lennylxx.iptv.tv.core.designsystem.theme.webAvatarColor
import com.lennylxx.iptv.tv.core.designsystem.theme.webFirstLetter
import com.lennylxx.iptv.tv.core.designsystem.theme.wsp
import com.lennylxx.iptv.tv.core.i18n.R as I18nR
import com.lennylxx.iptv.tv.core.model.AppSection
import com.lennylxx.iptv.tv.core.model.PlaylistEntry

/**
 * The section menu, ported from `src/components/tab-bar.ts` + `css/tab-bar.css`
 * and the avatar of `account-switcher.ts`: a 400 px panel that slides in over
 * a scrim only while it holds the keys. Up/Down switch section live, Right or
 * OK hand the keys back to the content, Back is the step toward leaving.
 */
@OptIn(ExperimentalComposeUiApi::class)
@Composable
fun HiddenSideDrawer(
    visible: Boolean,
    activeSection: AppSection,
    sections: List<AppSection>,
    xtreamAccounts: List<PlaylistEntry>,
    selectedAccountId: String?,
    parentalUnlocked: Boolean,
    onSelectSection: (AppSection) -> Unit,
    onSelectAccount: (String) -> Unit,
    onLockParentalNow: () -> Unit,
    onDismissToContent: () -> Unit,
    onBackPressedInDrawer: () -> Unit,
    modifier: Modifier = Modifier,
    onFocusSection: (AppSection) -> Unit = {},
) {
    // Kept composed while it slides out, so `visible` gates focus and keys below.
    val shown = remember { MutableTransitionState(false) }
    shown.targetState = visible
    if (!shown.currentState && !shown.targetState) return
    val motion = motionEnabled()
    val fadeScrim = fullMotion()

    AnimatedVisibility(visibleState = shown, enter = EnterTransition.None, exit = ExitTransition.None) {
    // The transition's target, not the captured parameter: it flips the moment the menu starts leaving.
    CompositionLocalProvider(LocalDrawerShown provides (transition.targetState == EnterExitState.Visible)) {
    val colors = LocalIptvColors.current
    val context = LocalContext.current
    val appName = remember(context) { context.applicationInfo.loadLabel(context.packageManager).toString() }
    var showAccountMenu by remember { mutableStateOf(false) }
    val focusRequesters = remember(sections) { sections.associateWith { FocusRequester() } }

    LaunchedEffect(visible) {
        if (!visible) return@LaunchedEffect
        val target = focusRequesters[activeSection] ?: focusRequesters.values.firstOrNull()
        runCatching { target?.requestFocus() }
    }

    val borderWidth = 1.wdp
    Box(
        modifier = modifier
            .fillMaxSize()
            .focusProperties { onExit = { if (visible) cancelFocusChange() } }
            .focusGroup()
            .onPreviewKeyEvent { event ->
                if (!visible || event.type != KeyEventType.KeyUp) return@onPreviewKeyEvent false
                when (event.key) {
                    Key.DirectionRight -> if (!showAccountMenu) { onDismissToContent(); true } else false
                    Key.Back, Key.Escape -> {
                        if (showAccountMenu) showAccountMenu = false else onBackPressedInDrawer()
                        true
                    }
                    else -> false
                }
            },
    ) {
        // .tab-bar-scrim: fades (200 ms) only in `full`.
        Box(
            modifier = Modifier
                .fillMaxSize()
                .animateEnterExit(
                    enter = if (fadeScrim) fadeIn(tween(200, easing = CssEase)) else EnterTransition.None,
                    exit = if (fadeScrim) fadeOut(tween(200, easing = CssEase)) else ExitTransition.None,
                )
                .background(colors.heroScrim.copy(alpha = 0.62f)),
        )
        // .tab-bar-inner: translateX(-404px) → 0 over 220 ms.
        Column(
            modifier = Modifier
                .animateEnterExit(
                    enter = if (motion) slideInHorizontally(tween(220, easing = CssEase)) { -it } else EnterTransition.None,
                    exit = if (motion) slideOutHorizontally(tween(220, easing = CssEase)) { -it } else ExitTransition.None,
                )
                .fillMaxHeight()
                .width(400.wdp)
                .background(colors.bgSecondary)
                .drawBehind {
                    val w = borderWidth.toPx()
                    drawRect(colors.border, topLeft = androidx.compose.ui.geometry.Offset(size.width - w, 0f), size = androidx.compose.ui.geometry.Size(w, size.height))
                }
                .padding(start = 24.wdp, end = 24.wdp, top = 48.wdp, bottom = 40.wdp),
            verticalArrangement = Arrangement.spacedBy(8.wdp),
        ) {
            Text(
                text = appName,
                color = colors.accent,
                fontSize = 26.wsp,
                fontWeight = FontWeight.SemiBold,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.padding(start = 22.wdp, end = 22.wdp, bottom = 32.wdp),
            )
            for (section in sections) {
                SectionTab(
                    icon = sectionWebIcon(section),
                    label = sectionLabel(section),
                    active = section == activeSection,
                    keyDot = when (section) {
                        AppSection.EPG -> RemoteKeyRed
                        AppSection.SEARCH -> RemoteKeyGreen
                        else -> null
                    },
                    focusRequester = focusRequesters[section],
                    onFocused = { if (section != AppSection.SEARCH) onFocusSection(section) },
                    onClick = { onSelectSection(section) },
                )
            }
            Spacer(modifier = Modifier.weight(1f))
            if (parentalUnlocked) LockNowButton(onLockParentalNow)
            val active = xtreamAccounts.firstOrNull { it.id == selectedAccountId } ?: xtreamAccounts.firstOrNull()
            if (active != null) {
                Box(modifier = Modifier.heightIn(min = 64.wdp).padding(horizontal = 14.wdp), contentAlignment = Alignment.CenterStart) {
                    AccountAvatar(name = active.name, size = 52, onClick = { showAccountMenu = !showAccountMenu })
                }
            }
        }

        if (showAccountMenu && xtreamAccounts.isNotEmpty()) {
            AccountMenu(
                accounts = xtreamAccounts,
                selectedAccountId = active(xtreamAccounts, selectedAccountId),
                onSelect = { id ->
                    showAccountMenu = false
                    onSelectAccount(id)
                },
                modifier = Modifier.align(Alignment.BottomStart).offset(x = 424.wdp, y = (-40).wdp),
            )
        }
    }
    }
    }
}

// False while the menu slides out: its items take no focus and no clicks.
private val LocalDrawerShown = compositionLocalOf { true }

private fun active(accounts: List<PlaylistEntry>, selected: String?): String? =
    (accounts.firstOrNull { it.id == selected } ?: accounts.firstOrNull())?.id

// .tab-bar-tab: 64 px, 26/500 secondary; the shown section in accent 600;
// focus takes the tertiary fill, the ring and the primary text.
@Composable
private fun SectionTab(
    icon: ImageVector,
    label: String,
    active: Boolean,
    keyDot: Color?,
    focusRequester: FocusRequester?,
    onFocused: () -> Unit,
    onClick: () -> Unit,
) {
    val colors = LocalIptvColors.current
    val radius = WEB_RADIUS_PX.wdp
    WebFocusBox(onClick = onClick, focusRequester = focusRequester, onFocused = onFocused, enabled = LocalDrawerShown.current, modifier = Modifier.fillMaxWidth()) { focused ->
        val color = when {
            focused -> colors.textPrimary
            active -> colors.accent
            else -> colors.textSecondary
        }
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(64.wdp)
                .webFocusRing(focused, colors.accent, colors.accentGlow, radius, 2.wdp, 3.wdp)
                .clip(RoundedCornerShape(radius))
                .background(if (focused) colors.bgTertiary else Color.Transparent)
                .padding(horizontal = 20.wdp),
            contentAlignment = Alignment.CenterStart,
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(icon, contentDescription = null, tint = color, modifier = Modifier.padding(end = 20.wdp).size(30.wdp))
                Text(
                    text = label,
                    color = color,
                    fontSize = 26.wsp,
                    fontWeight = if (active) FontWeight.SemiBold else FontWeight.Medium,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            if (keyDot != null) {
                Box(
                    modifier = Modifier
                        .align(Alignment.CenterEnd)
                        .size(10.wdp)
                        .clip(CircleShape)
                        .background(keyDot.copy(alpha = 0.8f)),
                )
            }
        }
    }
}

// .tab-bar-lock: a warning pill that ends the parental unlock session.
@Composable
private fun LockNowButton(onClick: () -> Unit) {
    val colors = LocalIptvColors.current
    val pill = RoundedCornerShape(999.wdp)
    WebFocusBox(onClick = onClick, enabled = LocalDrawerShown.current) { focused ->
        Row(
            modifier = Modifier
                .clip(pill)
                .background(if (focused) colors.warning else Color.Transparent)
                .border(2.wdp, colors.warning, pill)
                .padding(horizontal = 18.wdp, vertical = 6.wdp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            val fg = if (focused) colors.bgPrimary else colors.warning
            Icon(WebIcons.Unlock, contentDescription = null, tint = fg, modifier = Modifier.padding(end = 10.wdp).size(26.wdp))
            Text(stringResource(I18nR.string.parental_lock_now), color = fg, fontSize = 22.wsp)
        }
    }
}

// .account-avatar: the account's initial on its hashed color; focus rings it in accent.
@Composable
private fun AccountAvatar(name: String, size: Int, onClick: () -> Unit) {
    val colors = LocalIptvColors.current
    val ring = 3.wdp
    WebFocusBox(onClick = onClick, enabled = LocalDrawerShown.current) { focused ->
        Box(
            modifier = Modifier
                .size(size.wdp)
                .drawBehind {
                    if (focused) {
                        val r = this.size.minDimension / 2 + ring.toPx()
                        drawCircle(colors.accent, radius = r)
                    }
                }
                .clip(CircleShape)
                .background(webAvatarColor(name)),
            contentAlignment = Alignment.Center,
        ) {
            Text(webFirstLetter(name), color = Color.White, fontSize = (size / 2).wsp, fontWeight = FontWeight.Bold)
        }
    }
}

// .account-menu: a card beside the panel listing the accounts, the current one checked.
@Composable
private fun AccountMenu(
    accounts: List<PlaylistEntry>,
    selectedAccountId: String?,
    onSelect: (String) -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = LocalIptvColors.current
    val first = remember { FocusRequester() }
    LaunchedEffect(Unit) { runCatching { first.requestFocus() } }
    val shape = RoundedCornerShape(10.wdp)
    Column(
        modifier = modifier
            .widthIn(min = 320.wdp)
            .clip(shape)
            .background(colors.bgSecondary)
            .border(1.wdp, colors.border, shape)
            .padding(8.wdp),
    ) {
        accounts.forEachIndexed { index, account ->
            WebFocusBox(onClick = { onSelect(account.id) }, focusRequester = if (index == 0) first else null, enabled = LocalDrawerShown.current) { focused ->
                Row(
                    modifier = Modifier
                        .widthIn(min = 304.wdp)
                        .clip(RoundedCornerShape(8.wdp))
                        .background(if (focused) colors.accent.copy(alpha = 0.18f) else Color.Transparent)
                        .padding(horizontal = 14.wdp, vertical = 12.wdp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(16.wdp),
                ) {
                    Box(
                        modifier = Modifier.size(40.wdp).clip(CircleShape).background(webAvatarColor(account.name)),
                        contentAlignment = Alignment.Center,
                    ) {
                        Text(webFirstLetter(account.name), color = Color.White, fontSize = 20.wsp, fontWeight = FontWeight.Bold)
                    }
                    Text(
                        text = account.name,
                        color = if (focused) colors.textPrimary else colors.textSecondary,
                        fontSize = 26.wsp,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f, fill = false),
                    )
                    Box(modifier = Modifier.size(26.wdp)) {
                        if (account.id == selectedAccountId) {
                            Icon(WebIcons.Check, contentDescription = null, tint = colors.accent, modifier = Modifier.size(26.wdp))
                        }
                    }
                }
            }
        }
    }
}

private fun sectionWebIcon(section: AppSection): ImageVector = when (section) {
    AppSection.HOME -> WebIcons.SectionHome
    AppSection.MOVIES -> WebIcons.SectionMovies
    AppSection.SERIES -> WebIcons.SectionSeries
    AppSection.LIVE -> WebIcons.SectionLive
    AppSection.EPG -> WebIcons.SectionGuide
    AppSection.SETTINGS -> WebIcons.SectionSettings
    AppSection.SEARCH -> WebIcons.SectionSearch
}

@Composable
fun sectionLabel(section: AppSection): String = when (section) {
    AppSection.HOME -> stringResource(I18nR.string.nav_home)
    AppSection.MOVIES -> stringResource(I18nR.string.nav_movies)
    AppSection.SERIES -> stringResource(I18nR.string.nav_series)
    AppSection.LIVE -> stringResource(I18nR.string.nav_live)
    AppSection.EPG -> stringResource(I18nR.string.nav_epg)
    AppSection.SETTINGS -> stringResource(I18nR.string.nav_settings)
    AppSection.SEARCH -> stringResource(I18nR.string.nav_search)
}
