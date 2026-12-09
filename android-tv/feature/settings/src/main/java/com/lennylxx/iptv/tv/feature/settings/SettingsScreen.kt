package com.lennylxx.iptv.tv.feature.settings

import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.LocalBringIntoViewSpec
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInParent
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import com.lennylxx.iptv.tv.core.designsystem.components.ConfirmationDialog
import com.lennylxx.iptv.tv.core.designsystem.components.WebFocusBox
import com.lennylxx.iptv.tv.core.designsystem.components.WebIcons
import com.lennylxx.iptv.tv.core.designsystem.components.webFocusRing
import com.lennylxx.iptv.tv.core.designsystem.theme.IptvThemes
import com.lennylxx.iptv.tv.core.designsystem.theme.LocalIptvColors
import com.lennylxx.iptv.tv.core.designsystem.theme.NearestBringIntoViewSpec
import com.lennylxx.iptv.tv.core.designsystem.theme.RemoteKeyGreen
import com.lennylxx.iptv.tv.core.designsystem.theme.WEB_RADIUS_PX
import com.lennylxx.iptv.tv.core.designsystem.theme.wdp
import com.lennylxx.iptv.tv.core.designsystem.theme.wsp
import com.lennylxx.iptv.tv.core.i18n.LocaleManager
import com.lennylxx.iptv.tv.core.i18n.R as I18nR
import com.lennylxx.iptv.tv.core.lanserver.LanServerSessionInfo
import com.lennylxx.iptv.tv.core.lanserver.QrCodeGenerator
import com.lennylxx.iptv.tv.core.model.AnimationMode
import com.lennylxx.iptv.tv.core.model.AppConfig
import com.lennylxx.iptv.tv.core.model.AppPreferences
import com.lennylxx.iptv.tv.core.model.AppSection
import com.lennylxx.iptv.tv.core.model.AutoFrameRateMode
import com.lennylxx.iptv.tv.core.model.ChannelCycleMode
import com.lennylxx.iptv.tv.core.model.EpgSource
import com.lennylxx.iptv.tv.core.model.HeaderPlaybackMode
import com.lennylxx.iptv.tv.core.model.ManualEpgSource
import com.lennylxx.iptv.tv.core.model.OverlayStyle
import com.lennylxx.iptv.tv.core.model.PlaylistEntry
import com.lennylxx.iptv.tv.core.model.PlaylistSourceType
import com.lennylxx.iptv.tv.core.model.TzMode
import com.lennylxx.iptv.tv.core.model.UploadedPlaylistMeta
import com.lennylxx.iptv.tv.core.model.XtreamCredentials
import com.lennylxx.iptv.tv.core.model.XtreamLiveOutputPreference
import com.lennylxx.iptv.tv.core.network.XtreamAccountInfo
import kotlinx.coroutines.launch
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.UUID
import kotlin.math.abs

enum class SettingsCategory(val icon: ImageVector) {
    GENERAL(WebIcons.SettingsGlobe),
    SOURCES(WebIcons.SettingsSources),
    GUIDE(WebIcons.SettingsGuide),
    APPEARANCE(WebIcons.SettingsAppearance),
    PLAYBACK(WebIcons.SettingsPlayback),
    SUBTITLES(WebIcons.SettingsCaptions),
    ADVANCED(WebIcons.SettingsAdvanced),
    DATA(WebIcons.SettingsDatabase),
}

data class SettingsCallbacks(
    val onSaveAll: (AppPreferences, List<PlaylistEntry>, List<ManualEpgSource>, String) -> Unit,
    val onPreviewTheme: (String) -> Unit,
    val onEnsureLanSetupStarted: () -> Unit,
    val onStopLanSetup: () -> Unit,
    val onOpenParentalControls: () -> Unit,
    val onTestXtream: (PlaylistEntry) -> Unit,
    val onOpenLiveCategories: (PlaylistEntry) -> Unit,
    val onDeleteUpload: (String) -> Unit,
    val onOpenChannelEditor: () -> Unit,
    val onOpenChannelHealth: () -> Unit,
    val onResetChannelCustomization: () -> Unit,
    val onOpenReminders: () -> Unit,
    val onRefreshAll: () -> Unit,
    val onClearDisposableCaches: () -> Unit,
    val onClearRecentlyWatched: () -> Unit,
    val onClearContinueWatching: () -> Unit,
    val onClearWatchlist: () -> Unit,
    val onFactoryReset: () -> Unit,
    val onRevealDrawer: () -> Unit,
)

private val SUBTITLE_LANGUAGE_OPTIONS = listOf(
    "" to null,
    "en" to "English",
    "zh-CN" to "简体中文",
    "zh-TW" to "繁體中文",
    "es" to "Español",
    "fr" to "Français",
    "de" to "Deutsch",
    "pt" to "Português",
    "pt-BR" to "Português (Brasil)",
    "ru" to "Русский",
    "ja" to "日本語",
    "ko" to "한국어",
)

private val LIVE_RECONNECT_OPTIONS = listOf(0, 1, 2, 3, 5)
private val NUMBER_ENTRY_TIMEOUT_OPTIONS = listOf(800L, 1200L, 2000L, 3000L)
private val PLAYER_OSD_TIMEOUT_OPTIONS = listOf(3000L, 5000L, 8000L, 10_000L)
private val REFRESH_INTERVAL_OPTIONS = listOf(0, 3, 6, 12, 24)
private val XTREAM_CATALOG_REFRESH_OPTIONS = listOf(6, 12, 24, 48)

/**
 * Full webOS-faithful Settings screen mirroring `src/components/settings.ts` & `css/settings.css`.
 */
@OptIn(ExperimentalFoundationApi::class, ExperimentalLayoutApi::class)
@Composable
fun SettingsScreen(
    prefs: AppPreferences,
    playlists: List<PlaylistEntry>,
    uploads: List<UploadedPlaylistMeta>,
    manualEpgSources: List<ManualEpgSource>,
    activeEpgSources: List<EpgSource>,
    reminderCount: Int,
    parentalEnabled: Boolean,
    parentalConfigured: Boolean,
    xtreamTestResults: Map<String, XtreamAccountInfo?>,
    lanSessionInfo: LanServerSessionInfo?,
    activeAccountName: String?,
    continueWatchingCount: Int,
    watchlistCount: Int,
    holdsKeys: Boolean,
    callbacks: SettingsCallbacks,
    modifier: Modifier = Modifier,
) {
    val colors = LocalIptvColors.current
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val mainScroll = rememberScrollState()

    // Start the embedded LAN setup server while Settings is open so the QR code
    // renders inline inside General, matching webOS `.device-setup-card`.
    DisposableEffect(Unit) {
        callbacks.onEnsureLanSetupStarted()
        onDispose { callbacks.onStopLanSetup() }
    }

    // Draft form state — edited freely across all sections and persisted on Save Changes (or Green key).
    var draftPrefs by remember(prefs) { mutableStateOf(prefs) }
    var draftPlaylists by remember(playlists) { mutableStateOf(playlists) }
    var draftManualEpg by remember(manualEpgSources) { mutableStateOf(manualEpgSources) }
    var selectedEpgOffsetUrl by remember(activeEpgSources) { mutableStateOf(activeEpgSources.firstOrNull()?.url.orEmpty()) }
    var activeCategory by remember { mutableStateOf(SettingsCategory.GENERAL) }
    var sidebarHasFocus by remember { mutableStateOf(true) }

    var confirmResetApp by remember { mutableStateOf(false) }
    var confirmClearCache by remember { mutableStateOf(false) }
    var confirmResetCustomization by remember { mutableStateOf(false) }

    val categoryOffsets = remember { mutableStateMapOf<SettingsCategory, Int>() }
    val navFocusRequesters = remember { SettingsCategory.entries.associateWith { FocusRequester() } }
    val paneFocusRequesters = remember { SettingsCategory.entries.associateWith { FocusRequester() } }

    // Keep active category synced when the user scrolls the right pane.
    LaunchedEffect(mainScroll.value) {
        if (!sidebarHasFocus) {
            val scrollY = mainScroll.value + 40
            val current = SettingsCategory.entries.lastOrNull { cat ->
                val y = categoryOffsets[cat]
                y != null && y <= scrollY
            }
            if (current != null && current != activeCategory) {
                activeCategory = current
            }
        }
    }

    // Focus the active sidebar category when Settings takes keys.
    LaunchedEffect(holdsKeys) {
        if (holdsKeys) {
            runCatching { navFocusRequesters[activeCategory]?.requestFocus() }
        }
    }

    val savedToastText = stringResource(I18nR.string.settings_save_apply)

    fun saveAll() {
        val cleanedPlaylists = draftPlaylists.filter { pl ->
            when (pl.source) {
                PlaylistSourceType.XTREAM -> pl.url.isNotBlank() && !pl.xtream?.username.isNullOrBlank()
                PlaylistSourceType.URL -> pl.url.isNotBlank()
                PlaylistSourceType.UPLOAD -> true
            }
        }.map { pl ->
            when (pl.source) {
                PlaylistSourceType.XTREAM -> pl.copy(
                    name = pl.name.trim().ifEmpty { pl.xtream?.username?.trim().orEmpty().ifEmpty { "Xtream" } },
                    url = pl.url.trim(),
                    xtream = pl.xtream?.copy(
                        username = pl.xtream?.username?.trim().orEmpty(),
                        password = pl.xtream?.password.orEmpty(),
                    ),
                )
                PlaylistSourceType.URL -> pl.copy(
                    name = pl.name.trim().ifEmpty { "Playlist" },
                    url = pl.url.trim(),
                )
                PlaylistSourceType.UPLOAD -> pl
            }
        }
        val cleanedEpg = draftManualEpg
            .map { it.copy(url = it.url.trim()) }
            .filter { it.url.isNotBlank() }
            .distinctBy { it.url }
        val cleanedSubs = draftPrefs.onlineSubtitleConfig.copy(
            preferredLanguage = draftPrefs.onlineSubtitleConfig.preferredLanguage.trim(),
            subdlApiKey = draftPrefs.onlineSubtitleConfig.subdlApiKey.trim(),
            assrtApiKey = draftPrefs.onlineSubtitleConfig.assrtApiKey.trim(),
            opensubtitlesApiKey = draftPrefs.onlineSubtitleConfig.opensubtitlesApiKey.trim(),
            opensubtitlesUsername = draftPrefs.onlineSubtitleConfig.opensubtitlesUsername.trim(),
        )
        val finalPrefs = draftPrefs.copy(
            tmdbApiKey = draftPrefs.tmdbApiKey.trim(),
            omdbApiKey = draftPrefs.omdbApiKey.trim(),
            onlineSubtitleConfig = cleanedSubs,
        )
        callbacks.onSaveAll(finalPrefs, cleanedPlaylists, cleanedEpg, savedToastText)
    }

    fun cancelChanges() {
        if (draftPrefs.themeId != prefs.themeId) {
            callbacks.onPreviewTheme(prefs.themeId)
        }
        draftPrefs = prefs
        draftPlaylists = playlists
        draftManualEpg = manualEpgSources
        callbacks.onRevealDrawer()
    }

    fun jumpToCategory(category: SettingsCategory, moveFocusToPane: Boolean = false) {
        activeCategory = category
        val y = categoryOffsets[category] ?: 0
        scope.launch {
            mainScroll.animateScrollTo(y)
            if (moveFocusToPane) {
                runCatching { paneFocusRequesters[category]?.requestFocus() }
            }
        }
    }

    Row(
        modifier = modifier
            .fillMaxSize()
            .background(colors.bgPrimary)
            .padding(start = 40.wdp, top = 40.wdp, end = 60.wdp, bottom = 40.wdp)
            .onPreviewKeyEvent { ev ->
                if (ev.type == KeyEventType.KeyDown && ev.key == Key.ProgramGreen) {
                    saveAll()
                    true
                } else {
                    false
                }
            },
        horizontalArrangement = Arrangement.spacedBy(32.wdp),
    ) {
        // --- Left Sidebar (`.settings-sidebar`) ---
        Column(
            modifier = Modifier
                .width(328.wdp)
                .fillMaxHeight()
                .clip(RoundedCornerShape(10.wdp))
                .background(colors.bgSecondary)
                .border(1.wdp, colors.border, RoundedCornerShape(10.wdp))
                .padding(horizontal = 12.wdp, vertical = 20.wdp)
                .onFocusChanged { sidebarHasFocus = it.hasFocus }
                .onPreviewKeyEvent { ev ->
                    if (ev.type != KeyEventType.KeyDown) return@onPreviewKeyEvent false
                    when (ev.key) {
                        Key.DirectionLeft -> {
                            callbacks.onRevealDrawer()
                            true
                        }
                        Key.DirectionRight -> {
                            jumpToCategory(activeCategory, moveFocusToPane = true)
                            true
                        }
                        else -> false
                    }
                },
        ) {
            Text(
                text = stringResource(I18nR.string.common_settings),
                color = colors.accent,
                fontSize = 36.wsp,
                fontWeight = FontWeight.Bold,
                maxLines = 1,
                softWrap = false,
                modifier = Modifier.padding(start = 16.wdp, end = 16.wdp, bottom = 22.wdp),
            )

            Column(verticalArrangement = Arrangement.spacedBy(6.wdp)) {
                SettingsCategory.entries.forEach { category ->
                    val isActive = activeCategory == category
                    val accent = colors.accent
                    val radius = WEB_RADIUS_PX.wdp
                    val barW = 4.wdp
                    val barInsetY = 13.wdp
                    val barOffsetX = 12.wdp
                    WebFocusBox(
                        onClick = { jumpToCategory(category, moveFocusToPane = true) },
                        focusRequester = navFocusRequesters[category],
                        onFocused = {
                            if (activeCategory != category) {
                                jumpToCategory(category, moveFocusToPane = false)
                            }
                        },
                        modifier = Modifier.fillMaxWidth(),
                    ) { focused ->
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .defaultMinSize(minHeight = 58.wdp)
                                .drawBehind {
                                    if (isActive) {
                                        val top = barInsetY.toPx()
                                        drawRect(
                                            color = accent,
                                            topLeft = Offset(-barOffsetX.toPx(), top),
                                            size = Size(barW.toPx(), (size.height - 2 * top).coerceAtLeast(0f)),
                                        )
                                    }
                                }
                                .webFocusRing(focused, colors.accent, colors.accentGlow, radius, 1.5f.wdp, 3.wdp)
                                .clip(RoundedCornerShape(radius))
                                .background(if (focused) colors.bgTertiary else Color.Transparent)
                                .padding(horizontal = 14.wdp, vertical = 10.wdp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(14.wdp),
                        ) {
                            val tint = when {
                                isActive -> colors.accent
                                focused -> colors.textPrimary
                                else -> colors.textSecondary
                            }
                            Icon(
                                imageVector = category.icon,
                                contentDescription = null,
                                tint = tint,
                                modifier = Modifier.size(24.wdp),
                            )
                            Text(
                                text = categoryLabel(category),
                                color = tint,
                                fontSize = 20.wsp,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                    }
                }
            }

            // Save & Cancel (`.settings-sidebar-actions`)
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(top = 20.wdp)
                    .height(1.wdp)
                    .background(colors.border),
            )
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(top = 20.wdp, start = 2.wdp, end = 2.wdp),
                verticalArrangement = Arrangement.spacedBy(10.wdp),
            ) {
                SettingsButton(
                    text = stringResource(I18nR.string.settings_save_apply),
                    onClick = { saveAll() },
                    variant = SettingsButtonVariant.PRIMARY,
                    fullWidth = true,
                    leadingDotColor = RemoteKeyGreen,
                )
                SettingsButton(
                    text = stringResource(I18nR.string.common_cancel),
                    onClick = { cancelChanges() },
                    variant = SettingsButtonVariant.SECONDARY,
                    fullWidth = true,
                )
            }

            // Key hints (`.settings-nav-help`) — hidden at >= 120% text size, matching webOS.
            if (draftPrefs.textSizePercent < 120) {
                Spacer(modifier = Modifier.weight(1f))
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(1.wdp)
                        .background(colors.border),
                )
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(start = 10.wdp, end = 10.wdp, top = 18.wdp),
                    verticalArrangement = Arrangement.spacedBy(8.wdp),
                ) {
                    SidebarNavHelpRow(WebIcons.NavVertical, stringResource(I18nR.string.settings_nav_choose_category))
                    SidebarNavHelpRow(WebIcons.NavHorizontal, stringResource(I18nR.string.settings_nav_enter_return))
                }
            }
        }

        // --- Right Frameless Scrollable Content Pane (`.settings-main` / `.settings-scroll`) ---
        CompositionLocalProvider(LocalBringIntoViewSpec provides NearestBringIntoViewSpec) {
            Column(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxHeight()
                    .onPreviewKeyEvent { ev ->
                        if (ev.type == KeyEventType.KeyUp && (ev.key == Key.Back || ev.key == Key.Escape)) {
                            runCatching { navFocusRequesters[activeCategory]?.requestFocus() }
                            true
                        } else {
                            false
                        }
                    }
                    .verticalScroll(mainScroll)
                    .padding(start = 12.wdp, end = 12.wdp, bottom = 32.wdp),
            ) {
                // =========================================================
                // 1. GENERAL (Language + Device Setup + Parental Controls)
                // =========================================================
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .onGloballyPositioned { categoryOffsets[SettingsCategory.GENERAL] = it.positionInParent().y.toInt() },
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.Top,
                    ) {
                        // Left 50%: Language
                        Column(
                            modifier = Modifier
                                .weight(1f)
                                .padding(bottom = 24.wdp),
                        ) {
                            val localizedLang = stringResource(I18nR.string.settings_language)
                            val langHeading = if (localizedLang == "Language") localizedLang else "$localizedLang / Language"
                            SectionTitle(langHeading)
                            val langOpts = remember(context) {
                                listOf(DropdownOption(LocaleManager.SYSTEM_LOCALE, context.getString(I18nR.string.settings_language_system))) +
                                    LocaleManager.supportedLocales.map { DropdownOption(it.code, it.displayName) }
                            }
                            SettingsDropdown(
                                options = langOpts,
                                selectedValue = draftPrefs.localePreference,
                                onSelect = { draftPrefs = draftPrefs.copy(localePreference = it) },
                                modifier = Modifier.focusRequester(paneFocusRequesters[SettingsCategory.GENERAL]!!),
                                onFocused = { activeCategory = SettingsCategory.GENERAL },
                            )
                            SectionHint(stringResource(I18nR.string.settings_language_hint))
                        }

                        // Right 50%: Set up with your phone or computer (inline QR card)
                        Column(
                            modifier = Modifier
                                .weight(1f)
                                .padding(start = 44.wdp, bottom = 24.wdp),
                        ) {
                            SectionTitle(stringResource(I18nR.string.settings_device_setup))
                            DeviceSetupInlineCard(sessionInfo = lanSessionInfo)
                        }
                    }

                    SectionDivider()

                    // Parental Controls
                    Column(modifier = Modifier.fillMaxWidth().padding(bottom = 24.wdp)) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            modifier = Modifier.padding(bottom = 20.wdp),
                        ) {
                            Text(
                                text = stringResource(I18nR.string.settings_parental_controls),
                                color = colors.textPrimary,
                                fontSize = 30.wsp,
                                fontWeight = FontWeight.SemiBold,
                            )
                            Spacer(modifier = Modifier.width(20.wdp))
                            Row(
                                modifier = Modifier
                                    .clip(RoundedCornerShape(999.wdp))
                                    .background(if (parentalEnabled) colors.warning.copy(alpha = 0.15f) else colors.bgTertiary)
                                    .padding(start = 10.wdp, end = 14.wdp, top = 4.wdp, bottom = 4.wdp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(6.wdp),
                            ) {
                                Icon(
                                    imageVector = WebIcons.Lock,
                                    contentDescription = null,
                                    tint = if (parentalEnabled) colors.warning else colors.textMuted,
                                    modifier = Modifier.size(20.wdp),
                                )
                                Text(
                                    text = stringResource(if (parentalEnabled) I18nR.string.parental_status_on else I18nR.string.parental_status_off),
                                    color = if (parentalEnabled) colors.textPrimary else colors.textSecondary,
                                    fontSize = 20.wsp,
                                )
                            }
                        }
                        SettingsButton(
                            text = stringResource(if (parentalConfigured) I18nR.string.parental_manage else I18nR.string.parental_turn_on),
                            onClick = callbacks.onOpenParentalControls,
                            variant = if (parentalConfigured) SettingsButtonVariant.SECONDARY else SettingsButtonVariant.PRIMARY,
                            minWidthPx = 288,
                            onFocused = { activeCategory = SettingsCategory.GENERAL },
                        )
                        SectionHint(stringResource(I18nR.string.parental_settings_hint))
                    }

                    SectionDivider()
                }

                // =========================================================
                // 2. SOURCES (Xtream, M3U Playlists, Uploads, Channels)
                // =========================================================
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .onGloballyPositioned { categoryOffsets[SettingsCategory.SOURCES] = it.positionInParent().y.toInt() },
                ) {
                    // Xtream Accounts
                    SectionTitle(stringResource(I18nR.string.settings_xtream_account))
                    val xtreamList = draftPlaylists.filter { it.source == PlaylistSourceType.XTREAM }
                    if (xtreamList.isEmpty()) {
                        EmptyHint(stringResource(I18nR.string.settings_no_xtream))
                    } else {
                        xtreamList.forEachIndexed { idx, acc ->
                            val guideOn = acc.id !in draftPrefs.guideOffSources
                            XtreamAccountCard(
                                account = acc,
                                guideOn = guideOn,
                                testResult = xtreamTestResults[acc.id],
                                firstFocusRequester = if (idx == 0) paneFocusRequesters[SettingsCategory.SOURCES] else null,
                                onUpdate = { updated ->
                                    draftPlaylists = draftPlaylists.map { if (it.id == acc.id) updated else it }
                                },
                                onToggleGuide = { on ->
                                    val nextOff = if (on) draftPrefs.guideOffSources - acc.id else draftPrefs.guideOffSources + acc.id
                                    draftPrefs = draftPrefs.copy(guideOffSources = nextOff)
                                },
                                onCheck = { callbacks.onTestXtream(acc) },
                                onOpenLiveCategories = { callbacks.onOpenLiveCategories(acc) },
                                onRemove = { draftPlaylists = draftPlaylists.filterNot { it.id == acc.id } },
                                onFocused = { activeCategory = SettingsCategory.SOURCES },
                            )
                        }
                    }
                    SettingsButton(
                        text = stringResource(I18nR.string.settings_add_xtream),
                        onClick = {
                            val newEntry = PlaylistEntry(
                                id = UUID.randomUUID().toString(),
                                name = "",
                                url = "",
                                source = PlaylistSourceType.XTREAM,
                                enabled = true,
                                xtream = XtreamCredentials(username = "", password = ""),
                            )
                            draftPlaylists = draftPlaylists + newEntry
                        },
                        variant = SettingsButtonVariant.PRIMARY,
                        focusRequester = if (xtreamList.isEmpty()) paneFocusRequesters[SettingsCategory.SOURCES] else null,
                        onFocused = { activeCategory = SettingsCategory.SOURCES },
                    )
                    SectionHint("${stringResource(I18nR.string.settings_stream_format)}: ${stringResource(I18nR.string.settings_stream_format_hint)}")
                    SectionHint("${stringResource(I18nR.string.live_categories_title)}: ${stringResource(I18nR.string.live_categories_settings_hint)}")

                    Spacer(modifier = Modifier.height(24.wdp))
                    SectionDivider()

                    // M3U Playlists
                    SectionTitle(stringResource(I18nR.string.settings_playlists))
                    val urlPlaylists = draftPlaylists.filter { it.source == PlaylistSourceType.URL }
                    if (urlPlaylists.isEmpty()) {
                        EmptyHint(stringResource(I18nR.string.settings_no_playlists))
                    } else {
                        Row(
                            modifier = Modifier.fillMaxWidth().padding(bottom = 6.wdp),
                            horizontalArrangement = Arrangement.spacedBy(12.wdp),
                        ) {
                            Text(
                                text = stringResource(I18nR.string.settings_name),
                                color = colors.textSecondary,
                                fontSize = 22.wsp,
                                modifier = Modifier.weight(3f),
                            )
                            Text(
                                text = stringResource(I18nR.string.settings_url),
                                color = colors.textSecondary,
                                fontSize = 22.wsp,
                                modifier = Modifier.weight(7f),
                            )
                            Spacer(modifier = Modifier.width(254.wdp))
                        }
                        urlPlaylists.forEach { pl ->
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(bottom = 12.wdp)
                                    .alpha(if (pl.enabled) 1f else 0.62f),
                                horizontalArrangement = Arrangement.spacedBy(12.wdp),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                SettingsInput(
                                    value = pl.name,
                                    onValueChange = { v -> draftPlaylists = draftPlaylists.map { if (it.id == pl.id) it.copy(name = v) else it } },
                                    placeholder = stringResource(I18nR.string.settings_my_playlist),
                                    modifier = Modifier.weight(3f),
                                    onFocused = { activeCategory = SettingsCategory.SOURCES },
                                )
                                SettingsInput(
                                    value = pl.url,
                                    onValueChange = { v -> draftPlaylists = draftPlaylists.map { if (it.id == pl.id) it.copy(url = v) else it } },
                                    placeholder = "https://...m3u",
                                    keyboardType = KeyboardType.Uri,
                                    modifier = Modifier.weight(7f),
                                    onFocused = { activeCategory = SettingsCategory.SOURCES },
                                )
                                SettingsSourceSwitch(
                                    enabled = pl.enabled,
                                    onToggle = { draftPlaylists = draftPlaylists.map { if (it.id == pl.id) it.copy(enabled = !it.enabled) else it } },
                                    onFocused = { activeCategory = SettingsCategory.SOURCES },
                                )
                                SettingsButton(
                                    text = stringResource(I18nR.string.common_remove),
                                    onClick = { draftPlaylists = draftPlaylists.filterNot { it.id == pl.id } },
                                    variant = SettingsButtonVariant.DANGER,
                                    onFocused = { activeCategory = SettingsCategory.SOURCES },
                                )
                            }
                        }
                    }
                    SettingsButton(
                        text = stringResource(I18nR.string.settings_add_playlist),
                        onClick = {
                            val newPl = PlaylistEntry(
                                id = UUID.randomUUID().toString(),
                                name = "",
                                url = "",
                                source = PlaylistSourceType.URL,
                                enabled = true,
                            )
                            draftPlaylists = draftPlaylists + newPl
                        },
                        variant = SettingsButtonVariant.PRIMARY,
                        onFocused = { activeCategory = SettingsCategory.SOURCES },
                    )

                    Spacer(modifier = Modifier.height(24.wdp))
                    SectionDivider()

                    // Uploaded Playlists
                    SectionTitle(stringResource(I18nR.string.settings_upload_playlist))
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(WEB_RADIUS_PX.wdp))
                            .background(colors.bgSecondary)
                            .border(1.wdp, colors.border, RoundedCornerShape(WEB_RADIUS_PX.wdp))
                            .padding(20.wdp),
                        verticalArrangement = Arrangement.spacedBy(12.wdp),
                    ) {
                        if (uploads.isEmpty()) {
                            EmptyHint(stringResource(I18nR.string.settings_no_uploads))
                        } else {
                            uploads.forEach { up ->
                                val linked = draftPlaylists.firstOrNull { it.id == "upload:${up.id}" || it.id == "upload_${up.id}" }
                                val enabled = linked?.enabled ?: true
                                Row(
                                    modifier = Modifier.fillMaxWidth().alpha(if (enabled) 1f else 0.62f),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(12.wdp),
                                ) {
                                    Text(
                                        text = "${up.name} — ${pluralStringResource(I18nR.plurals.channel_count, up.count, up.count)}",
                                        color = colors.textPrimary,
                                        fontSize = 24.wsp,
                                        modifier = Modifier.weight(1f),
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                    )
                                    if (linked != null) {
                                        SettingsSourceSwitch(
                                            enabled = enabled,
                                            onToggle = {
                                                draftPlaylists = draftPlaylists.map {
                                                    if (it.id == linked.id) it.copy(enabled = !it.enabled) else it
                                                }
                                            },
                                            onFocused = { activeCategory = SettingsCategory.SOURCES },
                                        )
                                    }
                                    SettingsButton(
                                        text = stringResource(I18nR.string.common_remove),
                                        onClick = { callbacks.onDeleteUpload(up.id) },
                                        variant = SettingsButtonVariant.DANGER,
                                        onFocused = { activeCategory = SettingsCategory.SOURCES },
                                    )
                                }
                            }
                        }
                    }

                    Spacer(modifier = Modifier.height(24.wdp))
                    SectionDivider()

                    // Channels
                    SectionTitle(stringResource(I18nR.string.settings_channels))
                    SettingBlock(stringResource(I18nR.string.settings_channel_health)) {
                        SettingsButton(
                            text = stringResource(I18nR.string.settings_check_channel_health),
                            onClick = callbacks.onOpenChannelHealth,
                            variant = SettingsButtonVariant.SECONDARY,
                            minWidthPx = 288,
                            onFocused = { activeCategory = SettingsCategory.SOURCES },
                        )
                        SectionHint(stringResource(I18nR.string.settings_channel_health_hint))
                    }
                    SettingBlock(stringResource(I18nR.string.settings_edit_channel_list)) {
                        SettingsButton(
                            text = stringResource(I18nR.string.settings_edit_channel_list),
                            onClick = callbacks.onOpenChannelEditor,
                            variant = SettingsButtonVariant.SECONDARY,
                            minWidthPx = 288,
                            onFocused = { activeCategory = SettingsCategory.SOURCES },
                        )
                        SectionHint(stringResource(I18nR.string.settings_edit_channel_list_hint))
                    }
                    SettingBlock(stringResource(I18nR.string.settings_show_hidden)) {
                        SettingsToggleGroup(
                            options = onOffOptions(),
                            selectedValue = draftPrefs.showHiddenChannels,
                            onSelect = { draftPrefs = draftPrefs.copy(showHiddenChannels = it) },
                            onFocused = { activeCategory = SettingsCategory.SOURCES },
                        )
                        SectionHint(stringResource(I18nR.string.settings_show_hidden_hint))
                    }
                    SettingBlock(stringResource(I18nR.string.settings_hide_arabic)) {
                        SettingsToggleGroup(
                            options = onOffOptions(),
                            selectedValue = draftPrefs.hideArabic,
                            onSelect = { draftPrefs = draftPrefs.copy(hideArabic = it) },
                            onFocused = { activeCategory = SettingsCategory.SOURCES },
                        )
                        SectionHint(stringResource(I18nR.string.settings_hide_arabic_hint))
                    }
                    SettingBlock(stringResource(I18nR.string.settings_reset_customization)) {
                        SettingsButton(
                            text = stringResource(I18nR.string.settings_reset_customization),
                            onClick = { confirmResetCustomization = true },
                            variant = SettingsButtonVariant.DANGER,
                            minWidthPx = 288,
                            onFocused = { activeCategory = SettingsCategory.SOURCES },
                        )
                        SectionHint(stringResource(I18nR.string.settings_reset_customization_hint))
                    }

                    SectionDivider()
                }

                // =========================================================
                // 3. PROGRAM GUIDE (EPG)
                // =========================================================
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .onGloballyPositioned { categoryOffsets[SettingsCategory.GUIDE] = it.positionInParent().y.toInt() },
                ) {
                    SectionTitle(stringResource(I18nR.string.settings_epg))

                    SettingBlock(stringResource(I18nR.string.settings_manual_epg_sources)) {
                        if (draftManualEpg.isEmpty()) {
                            EmptyHint(stringResource(I18nR.string.settings_no_epg_sources))
                        } else {
                            Column(verticalArrangement = Arrangement.spacedBy(12.wdp)) {
                                draftManualEpg.forEachIndexed { idx, src ->
                                    ManualEpgSourceCard(
                                        index = idx,
                                        total = draftManualEpg.size,
                                        source = src,
                                        playlists = draftPlaylists,
                                        firstFocusRequester = if (idx == 0) paneFocusRequesters[SettingsCategory.GUIDE] else null,
                                        onUrlChange = { url ->
                                            draftManualEpg = draftManualEpg.mapIndexed { i, item ->
                                                if (i == idx) item.copy(url = url) else item
                                            }
                                        },
                                        onMove = { delta ->
                                            val target = idx + delta
                                            if (target in draftManualEpg.indices) {
                                                val list = draftManualEpg.toMutableList()
                                                val moved = list.removeAt(idx)
                                                list.add(target, moved)
                                                draftManualEpg = list
                                            }
                                        },
                                        onRemove = {
                                            draftManualEpg = draftManualEpg.filterIndexed { i, _ -> i != idx }
                                        },
                                        onUpdateScope = { nextIds ->
                                            draftManualEpg = draftManualEpg.mapIndexed { i, item ->
                                                if (i == idx) item.copy(playlistIds = nextIds) else item
                                            }
                                        },
                                        onFocused = { activeCategory = SettingsCategory.GUIDE },
                                    )
                                }
                            }
                            Spacer(modifier = Modifier.height(12.wdp))
                        }
                        SettingsButton(
                            text = "+ ${stringResource(I18nR.string.settings_add_epg_source)}",
                            onClick = { draftManualEpg = draftManualEpg + ManualEpgSource(url = "", playlistIds = emptyList()) },
                            variant = SettingsButtonVariant.PRIMARY,
                            focusRequester = if (draftManualEpg.isEmpty()) paneFocusRequesters[SettingsCategory.GUIDE] else null,
                            onFocused = { activeCategory = SettingsCategory.GUIDE },
                        )
                        SectionHint(stringResource(I18nR.string.settings_xmltv_urls_hint))
                    }

                    SettingBlock(stringResource(I18nR.string.settings_time_zone)) {
                        SettingsToggleGroup(
                            options = listOf(
                                DropdownOption(TzMode.DEVICE, stringResource(I18nR.string.settings_device)),
                                DropdownOption(TzMode.FEED, stringResource(I18nR.string.settings_feed)),
                            ),
                            selectedValue = draftPrefs.tzMode,
                            onSelect = { draftPrefs = draftPrefs.copy(tzMode = it) },
                            onFocused = { activeCategory = SettingsCategory.GUIDE },
                        )
                        SectionHint(stringResource(I18nR.string.settings_time_zone_unknown))
                    }

                    SettingBlock(stringResource(I18nR.string.settings_time_correction)) {
                        if (activeEpgSources.isEmpty()) {
                            SettingsDropdown(
                                options = listOf(DropdownOption("", stringResource(I18nR.string.settings_no_epg_sources))),
                                selectedValue = "",
                                onSelect = {},
                                enabled = false,
                                minWidthPx = 380,
                            )
                        } else {
                            val currentUrl = selectedEpgOffsetUrl.takeIf { u -> activeEpgSources.any { it.url == u } }
                                ?: activeEpgSources.first().url
                            val currentOffset = draftPrefs.epgOffsetsByUrl[currentUrl] ?: 0
                            fun stepOffset(delta: Int) {
                                val nextVal = if (delta == 0) 0 else (currentOffset + delta).coerceIn(-720, 720)
                                val nextMap = LinkedHashMap(draftPrefs.epgOffsetsByUrl)
                                if (nextVal == 0) nextMap.remove(currentUrl) else nextMap[currentUrl] = nextVal
                                draftPrefs = draftPrefs.copy(epgOffsetsByUrl = nextMap)
                            }
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(12.wdp),
                            ) {
                                SettingsDropdown(
                                    options = activeEpgSources.map { DropdownOption(it.url, it.url) },
                                    selectedValue = currentUrl,
                                    onSelect = { selectedEpgOffsetUrl = it },
                                    minWidthPx = 360,
                                    modifier = Modifier.weight(1f, fill = false),
                                    onFocused = { activeCategory = SettingsCategory.GUIDE },
                                )
                                SettingsButton(
                                    text = "−",
                                    onClick = { stepOffset(-15) },
                                    minWidthPx = 54,
                                    onFocused = { activeCategory = SettingsCategory.GUIDE },
                                )
                                SettingsButton(
                                    text = formatEpgOffset(
                                        currentOffset,
                                        stringResource(I18nR.string.settings_offset_zero),
                                        stringResource(I18nR.string.settings_offset_hours),
                                        stringResource(I18nR.string.settings_offset_minutes),
                                    ),
                                    onClick = { stepOffset(0) },
                                    minWidthPx = 180,
                                    onFocused = { activeCategory = SettingsCategory.GUIDE },
                                )
                                SettingsButton(
                                    text = "+",
                                    onClick = { stepOffset(15) },
                                    minWidthPx = 54,
                                    onFocused = { activeCategory = SettingsCategory.GUIDE },
                                )
                            }
                            SectionHint("${stringResource(I18nR.string.settings_time_correction_example)}: 20:00 -> ${correctedTime(currentOffset)}")
                        }
                        SectionHint(stringResource(I18nR.string.settings_time_correction_hint))
                    }

                    SettingBlock(stringResource(I18nR.string.reminder_manager_title)) {
                        SettingsButton(
                            text = stringResource(I18nR.string.settings_manage_reminders, reminderCount),
                            onClick = callbacks.onOpenReminders,
                            variant = SettingsButtonVariant.SECONDARY,
                            minWidthPx = 288,
                            onFocused = { activeCategory = SettingsCategory.GUIDE },
                        )
                    }

                    SectionDivider()
                }

                // =========================================================
                // 4. APPEARANCE
                // =========================================================
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .onGloballyPositioned { categoryOffsets[SettingsCategory.APPEARANCE] = it.positionInParent().y.toInt() },
                ) {
                    SectionTitle(stringResource(I18nR.string.settings_appearance))

                    SettingBlock(stringResource(I18nR.string.settings_overlay_glass)) {
                        SettingsToggleGroup(
                            options = listOf(
                                DropdownOption(OverlayStyle.DARK, stringResource(I18nR.string.settings_overlay_dark)),
                                DropdownOption(OverlayStyle.FROSTED, stringResource(I18nR.string.settings_overlay_frosted)),
                            ),
                            selectedValue = draftPrefs.overlayStyle,
                            onSelect = { draftPrefs = draftPrefs.copy(overlayStyle = it) },
                            modifier = Modifier.focusRequester(paneFocusRequesters[SettingsCategory.APPEARANCE]!!),
                            onFocused = { activeCategory = SettingsCategory.APPEARANCE },
                        )
                        SectionHint(stringResource(I18nR.string.settings_overlay_hint))
                    }

                    SettingBlock(stringResource(I18nR.string.settings_text_size)) {
                        val sizeOpts = IptvThemes.SUPPORTED_TEXT_SIZES.map { pct ->
                            val label = if (pct == 100) stringResource(I18nR.string.settings_text_size_default, pct) else "$pct%"
                            DropdownOption(pct, label)
                        }
                        SettingsDropdown(
                            options = sizeOpts,
                            selectedValue = draftPrefs.textSizePercent,
                            onSelect = { draftPrefs = draftPrefs.copy(textSizePercent = it) },
                            onFocused = { activeCategory = SettingsCategory.APPEARANCE },
                        )
                    }

                    SettingBlock(stringResource(I18nR.string.settings_guide_tab)) {
                        SettingsToggleGroup(
                            options = onOffOptions(),
                            selectedValue = draftPrefs.showGuideTab,
                            onSelect = { draftPrefs = draftPrefs.copy(showGuideTab = it) },
                            onFocused = { activeCategory = SettingsCategory.APPEARANCE },
                        )
                        SectionHint(stringResource(I18nR.string.settings_guide_tab_hint))
                    }

                    SettingBlock(stringResource(I18nR.string.settings_tab_order)) {
                        val ordered = AppSection.orderSections(draftPrefs.tabOrder)
                        Column(
                            modifier = Modifier.width(560.wdp),
                            verticalArrangement = Arrangement.spacedBy(8.wdp),
                        ) {
                            ordered.forEachIndexed { idx, sec ->
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(10.wdp),
                                ) {
                                    Text(
                                        text = "${idx + 1}",
                                        color = colors.accent,
                                        fontSize = 20.wsp,
                                        fontWeight = FontWeight.Bold,
                                        textAlign = TextAlign.Center,
                                        modifier = Modifier.width(32.wdp),
                                    )
                                    Text(
                                        text = sectionDisplayName(sec),
                                        color = colors.textPrimary,
                                        fontSize = 24.wsp,
                                        modifier = Modifier.weight(1f),
                                    )
                                    SettingsButton(
                                        text = "",
                                        enabled = idx > 0,
                                        minWidthPx = 54,
                                        onClick = {
                                            val list = ordered.map { it.id }.toMutableList()
                                            val moved = list.removeAt(idx)
                                            list.add(idx - 1, moved)
                                            draftPrefs = draftPrefs.copy(tabOrder = list)
                                        },
                                        onFocused = { activeCategory = SettingsCategory.APPEARANCE },
                                    ) { focused ->
                                        Icon(
                                            imageVector = WebIcons.ChevronUp,
                                            contentDescription = null,
                                            tint = if (focused) Color.White else colors.textPrimary,
                                            modifier = Modifier.size(24.wdp),
                                        )
                                    }
                                    SettingsButton(
                                        text = "",
                                        enabled = idx < ordered.lastIndex,
                                        minWidthPx = 54,
                                        onClick = {
                                            val list = ordered.map { it.id }.toMutableList()
                                            val moved = list.removeAt(idx)
                                            list.add(idx + 1, moved)
                                            draftPrefs = draftPrefs.copy(tabOrder = list)
                                        },
                                        onFocused = { activeCategory = SettingsCategory.APPEARANCE },
                                    ) { focused ->
                                        Icon(
                                            imageVector = WebIcons.ChevronDown,
                                            contentDescription = null,
                                            tint = if (focused) Color.White else colors.textPrimary,
                                            modifier = Modifier.size(24.wdp),
                                        )
                                    }
                                }
                            }
                        }
                        SectionHint(stringResource(I18nR.string.settings_tab_order_hint))
                    }

                    SettingBlock(stringResource(I18nR.string.settings_theme)) {
                        // 5-column theme swatch grid matching `.theme-swatch-grid`
                        Column(verticalArrangement = Arrangement.spacedBy(18.wdp)) {
                            IptvThemes.all.chunked(5).forEach { rowThemes ->
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.spacedBy(18.wdp),
                                ) {
                                    rowThemes.forEach { theme ->
                                        SettingsThemeSwatch(
                                            theme = theme,
                                            active = draftPrefs.themeId == theme.id,
                                            onSelect = {
                                                draftPrefs = draftPrefs.copy(themeId = theme.id)
                                                callbacks.onPreviewTheme(theme.id)
                                            },
                                            onPreview = {
                                                activeCategory = SettingsCategory.APPEARANCE
                                                callbacks.onPreviewTheme(theme.id)
                                            },
                                            modifier = Modifier.weight(1f),
                                        )
                                    }
                                    repeat(5 - rowThemes.size) {
                                        Spacer(modifier = Modifier.weight(1f))
                                    }
                                }
                            }
                        }
                    }

                    SectionDivider()
                }

                // =========================================================
                // 5. PLAYBACK
                // =========================================================
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .onGloballyPositioned { categoryOffsets[SettingsCategory.PLAYBACK] = it.positionInParent().y.toInt() },
                ) {
                    SectionTitle(stringResource(I18nR.string.settings_playback))

                    SettingBlock(stringResource(I18nR.string.settings_auto_play)) {
                        SettingsToggleGroup(
                            options = onOffOptions(),
                            selectedValue = draftPrefs.autoPlay,
                            onSelect = { draftPrefs = draftPrefs.copy(autoPlay = it) },
                            modifier = Modifier.focusRequester(paneFocusRequesters[SettingsCategory.PLAYBACK]!!),
                            onFocused = { activeCategory = SettingsCategory.PLAYBACK },
                        )
                    }

                    SettingBlock(stringResource(I18nR.string.settings_live_preview)) {
                        SettingsToggleGroup(
                            options = onOffOptions(),
                            selectedValue = draftPrefs.livePreview,
                            onSelect = { draftPrefs = draftPrefs.copy(livePreview = it) },
                            onFocused = { activeCategory = SettingsCategory.PLAYBACK },
                        )
                        SectionHint(stringResource(I18nR.string.settings_live_preview_hint))
                    }

                    SettingBlock(stringResource(I18nR.string.settings_channel_cycle_mode)) {
                        SettingsToggleGroup(
                            options = listOf(
                                DropdownOption(ChannelCycleMode.GLOBAL, stringResource(I18nR.string.settings_channel_cycle_global)),
                                DropdownOption(ChannelCycleMode.ACTIVE, stringResource(I18nR.string.settings_channel_cycle_active)),
                            ),
                            selectedValue = draftPrefs.channelCycleMode,
                            onSelect = { draftPrefs = draftPrefs.copy(channelCycleMode = it) },
                            onFocused = { activeCategory = SettingsCategory.PLAYBACK },
                        )
                        SectionHint(stringResource(I18nR.string.settings_channel_cycle_mode_hint))
                    }

                    SectionDivider()
                }

                // =========================================================
                // 6. ONLINE SUBTITLES
                // =========================================================
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .onGloballyPositioned { categoryOffsets[SettingsCategory.SUBTITLES] = it.positionInParent().y.toInt() },
                ) {
                    SectionTitle(stringResource(I18nR.string.settings_online_subtitles))
                    val subCfg = draftPrefs.onlineSubtitleConfig

                    SettingBlock(stringResource(I18nR.string.settings_preferred_subtitle)) {
                        val anyLabel = stringResource(I18nR.string.settings_any)
                        val langOpts = remember(anyLabel) {
                            SUBTITLE_LANGUAGE_OPTIONS.map { (code, label) ->
                                DropdownOption(code, label ?: anyLabel)
                            }
                        }
                        SettingsDropdown(
                            options = langOpts,
                            selectedValue = subCfg.preferredLanguage,
                            onSelect = { lang ->
                                draftPrefs = draftPrefs.copy(onlineSubtitleConfig = subCfg.copy(preferredLanguage = lang))
                            },
                            modifier = Modifier.focusRequester(paneFocusRequesters[SettingsCategory.SUBTITLES]!!),
                            onFocused = { activeCategory = SettingsCategory.SUBTITLES },
                        )
                    }

                    SettingBlock(stringResource(I18nR.string.settings_hide_other_subtitle_languages)) {
                        SettingsToggleGroup(
                            options = onOffOptions(),
                            selectedValue = subCfg.onlyPreferredLanguage,
                            onSelect = { only ->
                                draftPrefs = draftPrefs.copy(onlineSubtitleConfig = subCfg.copy(onlyPreferredLanguage = only))
                            },
                            onFocused = { activeCategory = SettingsCategory.SUBTITLES },
                        )
                        SectionHint(stringResource(I18nR.string.settings_hide_other_subtitle_languages_hint))
                    }

                    // SubDL.com API key
                    DomainFieldBlock(domain = "SubDL.com", label = stringResource(I18nR.string.settings_api_key)) {
                        SettingsInput(
                            value = subCfg.subdlApiKey,
                            onValueChange = { key ->
                                draftPrefs = draftPrefs.copy(onlineSubtitleConfig = subCfg.copy(subdlApiKey = key))
                            },
                            placeholder = "api_key",
                            onFocused = { activeCategory = SettingsCategory.SUBTITLES },
                        )
                    }

                    // Assrt.net Token
                    DomainFieldBlock(domain = "Assrt.net", label = stringResource(I18nR.string.settings_assrt_token)) {
                        SettingsInput(
                            value = subCfg.assrtApiKey,
                            onValueChange = { key ->
                                draftPrefs = draftPrefs.copy(onlineSubtitleConfig = subCfg.copy(assrtApiKey = key))
                            },
                            placeholder = "token",
                            onFocused = { activeCategory = SettingsCategory.SUBTITLES },
                        )
                        SectionHint(stringResource(I18nR.string.settings_assrt_description))
                    }

                    // OpenSubtitles.com 3-field row
                    Row(
                        modifier = Modifier.fillMaxWidth().padding(bottom = 12.wdp),
                        horizontalArrangement = Arrangement.spacedBy(16.wdp),
                        verticalAlignment = Alignment.Bottom,
                    ) {
                        Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(6.wdp)) {
                            DomainLabel(domain = "OpenSubtitles.com", label = stringResource(I18nR.string.settings_api_key))
                            SettingsInput(
                                value = subCfg.opensubtitlesApiKey,
                                onValueChange = { key ->
                                    draftPrefs = draftPrefs.copy(onlineSubtitleConfig = subCfg.copy(opensubtitlesApiKey = key))
                                },
                                placeholder = "api_key",
                                onFocused = { activeCategory = SettingsCategory.SUBTITLES },
                            )
                        }
                        Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(6.wdp)) {
                            Text(
                                text = stringResource(I18nR.string.settings_username),
                                color = colors.textSecondary,
                                fontSize = 24.wsp,
                            )
                            SettingsInput(
                                value = subCfg.opensubtitlesUsername,
                                onValueChange = { usr ->
                                    draftPrefs = draftPrefs.copy(onlineSubtitleConfig = subCfg.copy(opensubtitlesUsername = usr))
                                },
                                placeholder = "username",
                                onFocused = { activeCategory = SettingsCategory.SUBTITLES },
                            )
                        }
                        Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(6.wdp)) {
                            Text(
                                text = stringResource(I18nR.string.settings_password),
                                color = colors.textSecondary,
                                fontSize = 24.wsp,
                            )
                            SettingsInput(
                                value = subCfg.opensubtitlesPassword,
                                onValueChange = { pwd ->
                                    draftPrefs = draftPrefs.copy(onlineSubtitleConfig = subCfg.copy(opensubtitlesPassword = pwd))
                                },
                                placeholder = "password",
                                isPassword = true,
                                onFocused = { activeCategory = SettingsCategory.SUBTITLES },
                            )
                        }
                    }

                    Spacer(modifier = Modifier.height(12.wdp))
                    SectionDivider()
                }

                // =========================================================
                // 7. ADVANCED (`.settings-advanced-matrix`)
                // =========================================================
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(bottom = 32.wdp)
                        .onGloballyPositioned { categoryOffsets[SettingsCategory.ADVANCED] = it.positionInParent().y.toInt() },
                ) {
                    SectionTitle(stringResource(I18nR.string.settings_advanced))

                    val refreshAllLabel = stringResource(I18nR.string.settings_refresh_all)
                    val offLabel = stringResource(I18nR.string.common_off)
                    val hasXtream = draftPlaylists.any { it.enabled && it.source == PlaylistSourceType.XTREAM }

                    val matrixBorderW = 1.wdp
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .background(colors.bgSecondary)
                            .drawBehind {
                                val line = matrixBorderW.toPx()
                                drawRect(colors.border, Offset.Zero, Size(size.width, line))
                                drawRect(colors.border, Offset(0f, size.height - line), Size(size.width, line))
                            },
                    ) {
                        SettingsAdvancedRow(
                            groupLabel = stringResource(I18nR.string.settings_advanced_group_interface),
                            title = stringResource(I18nR.string.settings_animation_mode),
                            hint = stringResource(I18nR.string.settings_animation_hint),
                            showTopDivider = false,
                        ) {
                            SettingsToggleGroup(
                                options = listOf(
                                    DropdownOption(AnimationMode.ESSENTIAL, stringResource(I18nR.string.settings_animation_essential)),
                                    DropdownOption(AnimationMode.REDUCED, stringResource(I18nR.string.settings_animation_reduced)),
                                    DropdownOption(AnimationMode.FULL, stringResource(I18nR.string.settings_animation_full)),
                                ),
                                selectedValue = draftPrefs.animationMode,
                                onSelect = { draftPrefs = draftPrefs.copy(animationMode = it) },
                                modifier = Modifier.focusRequester(paneFocusRequesters[SettingsCategory.ADVANCED]!!),
                                onFocused = { activeCategory = SettingsCategory.ADVANCED },
                            )
                        }

                        SettingsAdvancedRow(
                            groupLabel = stringResource(I18nR.string.settings_advanced_group_playback),
                            title = stringResource(I18nR.string.settings_live_reconnect_attempts),
                            hint = stringResource(I18nR.string.settings_live_reconnect_hint),
                        ) {
                            SettingsDropdown(
                                options = LIVE_RECONNECT_OPTIONS.map { DropdownOption(it, it.toString()) },
                                selectedValue = draftPrefs.liveReconnectAttempts,
                                onSelect = { draftPrefs = draftPrefs.copy(liveReconnectAttempts = it) },
                                minWidthPx = 184,
                                onFocused = { activeCategory = SettingsCategory.ADVANCED },
                            )
                        }

                        SettingsAdvancedRow(
                            groupLabel = "",
                            title = stringResource(I18nR.string.settings_http_headers),
                            hint = stringResource(I18nR.string.settings_http_headers_hint),
                        ) {
                            SettingsToggleGroup(
                                options = listOf(
                                    DropdownOption(HeaderPlaybackMode.OFF, offLabel),
                                    DropdownOption(HeaderPlaybackMode.ON, stringResource(I18nR.string.settings_on)),
                                ),
                                selectedValue = draftPrefs.headerPlayback,
                                onSelect = { draftPrefs = draftPrefs.copy(headerPlayback = it) },
                                onFocused = { activeCategory = SettingsCategory.ADVANCED },
                            )
                        }

                        SettingsAdvancedRow(
                            groupLabel = "",
                            title = "Auto Frame Rate",
                            hint = "Matches TV display refresh rate to video frame rate on Android 11+.",
                        ) {
                            SettingsToggleGroup(
                                options = listOf(
                                    DropdownOption(AutoFrameRateMode.OFF, offLabel),
                                    DropdownOption(AutoFrameRateMode.SEAMLESS, "Seamless"),
                                    DropdownOption(AutoFrameRateMode.ALWAYS, "Always"),
                                ),
                                selectedValue = draftPrefs.autoFrameRateMode,
                                onSelect = { mode ->
                                    draftPrefs = draftPrefs.copy(autoFrameRateMode = mode, autoFrameRate = mode != AutoFrameRateMode.OFF)
                                },
                                onFocused = { activeCategory = SettingsCategory.ADVANCED },
                            )
                        }

                        SettingsAdvancedRow(
                            groupLabel = "",
                            title = "Watch Next",
                            hint = "Sync Continue Watching titles to the Android TV Home screen.",
                        ) {
                            SettingsToggleGroup(
                                options = onOffOptions(),
                                selectedValue = draftPrefs.watchNextEnabled,
                                onSelect = { draftPrefs = draftPrefs.copy(watchNextEnabled = it) },
                                onFocused = { activeCategory = SettingsCategory.ADVANCED },
                            )
                        }

                        SettingsAdvancedRow(
                            groupLabel = stringResource(I18nR.string.settings_advanced_group_on_screen_display),
                            title = stringResource(I18nR.string.settings_number_entry_osd_timeout),
                            hint = stringResource(I18nR.string.settings_number_entry_osd_timeout_hint),
                        ) {
                            SettingsDropdown(
                                options = NUMBER_ENTRY_TIMEOUT_OPTIONS.map { ms ->
                                    DropdownOption(ms, formatDurationSeconds(ms))
                                },
                                selectedValue = draftPrefs.numberEntryTimeoutMs,
                                onSelect = { draftPrefs = draftPrefs.copy(numberEntryTimeoutMs = it) },
                                minWidthPx = 184,
                                onFocused = { activeCategory = SettingsCategory.ADVANCED },
                            )
                        }

                        SettingsAdvancedRow(
                            groupLabel = "",
                            title = stringResource(I18nR.string.settings_player_osd_timeout),
                            hint = stringResource(I18nR.string.settings_player_osd_timeout_hint),
                        ) {
                            SettingsDropdown(
                                options = PLAYER_OSD_TIMEOUT_OPTIONS.map { ms ->
                                    DropdownOption(ms, formatDurationSeconds(ms))
                                },
                                selectedValue = draftPrefs.playerOsdTimeoutMs,
                                onSelect = { draftPrefs = draftPrefs.copy(playerOsdTimeoutMs = it) },
                                minWidthPx = 184,
                                onFocused = { activeCategory = SettingsCategory.ADVANCED },
                            )
                        }

                        SettingsAdvancedRow(
                            groupLabel = stringResource(I18nR.string.settings_advanced_group_background_refresh),
                            title = stringResource(I18nR.string.settings_playlist_refresh_interval),
                            hint = stringResource(I18nR.string.settings_playlist_refresh_hint, refreshAllLabel),
                        ) {
                            SettingsDropdown(
                                options = REFRESH_INTERVAL_OPTIONS.map { hrs ->
                                    val lbl = if (hrs == 0) offLabel else pluralStringResource(I18nR.plurals.settings_refresh_hours, hrs, hrs)
                                    DropdownOption(hrs, lbl)
                                },
                                selectedValue = draftPrefs.playlistRefreshIntervalHours,
                                onSelect = { draftPrefs = draftPrefs.copy(playlistRefreshIntervalHours = it) },
                                minWidthPx = 184,
                                onFocused = { activeCategory = SettingsCategory.ADVANCED },
                            )
                        }

                        SettingsAdvancedRow(
                            groupLabel = "",
                            title = stringResource(I18nR.string.settings_epg_refresh_interval),
                            hint = stringResource(I18nR.string.settings_epg_refresh_hint, refreshAllLabel),
                        ) {
                            SettingsDropdown(
                                options = REFRESH_INTERVAL_OPTIONS.map { hrs ->
                                    val lbl = if (hrs == 0) offLabel else pluralStringResource(I18nR.plurals.settings_refresh_hours, hrs, hrs)
                                    DropdownOption(hrs, lbl)
                                },
                                selectedValue = draftPrefs.epgRefreshIntervalHours,
                                onSelect = { draftPrefs = draftPrefs.copy(epgRefreshIntervalHours = it) },
                                minWidthPx = 184,
                                onFocused = { activeCategory = SettingsCategory.ADVANCED },
                            )
                        }

                        if (hasXtream) {
                            SettingsAdvancedRow(
                                groupLabel = "",
                                title = stringResource(I18nR.string.settings_xtream_catalog_refresh_interval),
                                hint = stringResource(I18nR.string.settings_xtream_catalog_refresh_hint, refreshAllLabel),
                            ) {
                                SettingsDropdown(
                                    options = XTREAM_CATALOG_REFRESH_OPTIONS.map { hrs ->
                                        DropdownOption(hrs, pluralStringResource(I18nR.plurals.settings_refresh_hours, hrs, hrs))
                                    },
                                    selectedValue = draftPrefs.xtreamCatalogRefreshIntervalHours,
                                    onSelect = { draftPrefs = draftPrefs.copy(xtreamCatalogRefreshIntervalHours = it) },
                                    minWidthPx = 184,
                                    onFocused = { activeCategory = SettingsCategory.ADVANCED },
                                )
                            }

                            SettingsAdvancedRow(
                                groupLabel = "",
                                accentPrefix = "TMDB",
                                title = stringResource(I18nR.string.settings_api_key),
                                hint = stringResource(I18nR.string.settings_tmdb_hint),
                            ) {
                                SettingsInput(
                                    value = draftPrefs.tmdbApiKey,
                                    onValueChange = { draftPrefs = draftPrefs.copy(tmdbApiKey = it) },
                                    placeholder = "api_key",
                                    modifier = Modifier.width(360.wdp),
                                    onFocused = { activeCategory = SettingsCategory.ADVANCED },
                                )
                            }

                            SettingsAdvancedRow(
                                groupLabel = "",
                                accentPrefix = "OMDb",
                                title = stringResource(I18nR.string.settings_api_key),
                                hint = "",
                            ) {
                                SettingsInput(
                                    value = draftPrefs.omdbApiKey,
                                    onValueChange = { draftPrefs = draftPrefs.copy(omdbApiKey = it) },
                                    isPassword = true,
                                    modifier = Modifier.width(360.wdp),
                                    onFocused = { activeCategory = SettingsCategory.ADVANCED },
                                )
                            }
                        }
                    }
                }

                // =========================================================
                // 8. DATA MANAGEMENT
                // =========================================================
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .onGloballyPositioned { categoryOffsets[SettingsCategory.DATA] = it.positionInParent().y.toInt() },
                ) {
                    SectionTitle(stringResource(I18nR.string.settings_data_management))

                    SettingBlock(stringResource(I18nR.string.channel_recently_watched)) {
                        SettingsButton(
                            text = stringResource(I18nR.string.settings_clear_recently_watched),
                            onClick = callbacks.onClearRecentlyWatched,
                            variant = SettingsButtonVariant.DANGER,
                            minWidthPx = 288,
                            focusRequester = paneFocusRequesters[SettingsCategory.DATA],
                            onFocused = { activeCategory = SettingsCategory.DATA },
                        )
                        SectionHint(stringResource(I18nR.string.settings_clear_recent_description))
                    }

                    if (!activeAccountName.isNullOrBlank()) {
                        SettingBlock(stringResource(I18nR.string.catalog_continue_watching)) {
                            SettingsButton(
                                text = stringResource(I18nR.string.settings_clear_continue_watching),
                                onClick = callbacks.onClearContinueWatching,
                                variant = SettingsButtonVariant.DANGER,
                                minWidthPx = 288,
                                onFocused = { activeCategory = SettingsCategory.DATA },
                            )
                            SectionHint(
                                stringResource(
                                    I18nR.string.settings_clear_continue_watching_description_uncounted,
                                    activeAccountName,
                                ) + " ($continueWatchingCount)",
                            )
                        }

                        SettingBlock(stringResource(I18nR.string.common_watchlist)) {
                            SettingsButton(
                                text = stringResource(I18nR.string.settings_clear_watchlist),
                                onClick = callbacks.onClearWatchlist,
                                variant = SettingsButtonVariant.DANGER,
                                minWidthPx = 288,
                                onFocused = { activeCategory = SettingsCategory.DATA },
                            )
                            SectionHint(
                                stringResource(
                                    I18nR.string.settings_clear_watchlist_description,
                                    activeAccountName,
                                    watchlistCount,
                                ),
                            )
                        }
                    }

                    Row(
                        modifier = Modifier.padding(top = 12.wdp, bottom = 28.wdp),
                        horizontalArrangement = Arrangement.spacedBy(16.wdp),
                    ) {
                        SettingsButton(
                            text = stringResource(I18nR.string.settings_refresh_all),
                            onClick = callbacks.onRefreshAll,
                            variant = SettingsButtonVariant.SECONDARY,
                            onFocused = { activeCategory = SettingsCategory.DATA },
                        )
                        SettingsButton(
                            text = stringResource(I18nR.string.settings_clear_cache),
                            onClick = { confirmClearCache = true },
                            variant = SettingsButtonVariant.DANGER,
                            onFocused = { activeCategory = SettingsCategory.DATA },
                        )
                    }

                    SectionDivider()

                    SettingBlock(stringResource(I18nR.string.settings_reset_app)) {
                        SettingsButton(
                            text = stringResource(I18nR.string.settings_reset_app),
                            onClick = { confirmResetApp = true },
                            variant = SettingsButtonVariant.DANGER,
                            minWidthPx = 288,
                            onFocused = { activeCategory = SettingsCategory.DATA },
                        )
                        SectionHint(stringResource(I18nR.string.settings_reset_app_description))
                    }
                }

                // Footer `.settings-about`
                Text(
                    text = "${AppConfig.APP_NAME} v1.18.0",
                    color = colors.textMuted,
                    fontSize = 18.wsp,
                    textAlign = TextAlign.Center,
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(top = 24.wdp, bottom = 16.wdp),
                )
            }
        }
    }

    if (confirmClearCache) {
        ConfirmationDialog(
            title = stringResource(I18nR.string.settings_clear_cache_title),
            message = stringResource(I18nR.string.settings_clear_cache_message),
            confirmLabel = stringResource(I18nR.string.settings_clear_cache),
            cancelLabel = stringResource(I18nR.string.common_cancel),
            destructive = true,
            onConfirm = {
                confirmClearCache = false
                callbacks.onClearDisposableCaches()
            },
            onDismiss = { confirmClearCache = false },
        )
    }

    if (confirmResetCustomization) {
        ConfirmationDialog(
            title = stringResource(I18nR.string.settings_reset_customization_title),
            message = stringResource(I18nR.string.settings_reset_customization_message),
            confirmLabel = stringResource(I18nR.string.settings_reset_customization),
            cancelLabel = stringResource(I18nR.string.common_cancel),
            destructive = true,
            onConfirm = {
                confirmResetCustomization = false
                callbacks.onResetChannelCustomization()
            },
            onDismiss = { confirmResetCustomization = false },
        )
    }

    if (confirmResetApp) {
        ConfirmationDialog(
            title = stringResource(I18nR.string.settings_reset_app_title),
            message = stringResource(I18nR.string.settings_reset_app_message),
            confirmLabel = stringResource(I18nR.string.settings_reset_app),
            cancelLabel = stringResource(I18nR.string.common_cancel),
            destructive = true,
            onConfirm = {
                confirmResetApp = false
                callbacks.onFactoryReset()
            },
            onDismiss = { confirmResetApp = false },
        )
    }
}

@Composable
private fun DeviceSetupInlineCard(sessionInfo: LanServerSessionInfo?) {
    val colors = LocalIptvColors.current
    if (sessionInfo == null) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .defaultMinSize(minHeight = 180.wdp),
            contentAlignment = Alignment.CenterStart,
        ) {
            Text(
                text = stringResource(I18nR.string.settings_checking_setup),
                color = colors.textSecondary,
                fontSize = 20.wsp,
            )
        }
        return
    }
    val qrBitmap = remember(sessionInfo.setupUrl) {
        runCatching { QrCodeGenerator.generateBitmap(sessionInfo.setupUrl, 240).asImageBitmap() }.getOrNull()
    }
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .defaultMinSize(minHeight = 188.wdp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(24.wdp),
    ) {
        if (qrBitmap != null) {
            Box(
                modifier = Modifier
                    .size(188.wdp)
                    .clip(RoundedCornerShape(WEB_RADIUS_PX.wdp))
                    .background(Color.White)
                    .padding(10.wdp),
            ) {
                Image(bitmap = qrBitmap, contentDescription = null, modifier = Modifier.fillMaxSize())
            }
        }
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = stringResource(I18nR.string.settings_setup_scan_qr),
                color = colors.textSecondary,
                fontSize = 20.wsp,
            )
            Text(
                text = stringResource(I18nR.string.settings_setup_open_in_browser),
                color = colors.textSecondary,
                fontSize = 20.wsp,
                modifier = Modifier.padding(top = 12.wdp),
            )
            Text(
                text = sessionInfo.manualUrl,
                color = colors.accent,
                fontSize = 24.wsp,
                fontWeight = FontWeight.SemiBold,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Text(
                text = stringResource(I18nR.string.settings_setup_pairing_prompt),
                color = colors.textSecondary,
                fontSize = 20.wsp,
                modifier = Modifier.padding(top = 14.wdp),
            )
            Text(
                text = sessionInfo.pairingCode,
                color = colors.textPrimary,
                fontSize = 24.wsp,
                fontWeight = FontWeight.SemiBold,
            )
        }
    }
}

@Composable
private fun XtreamAccountCard(
    account: PlaylistEntry,
    guideOn: Boolean,
    testResult: XtreamAccountInfo?,
    firstFocusRequester: FocusRequester?,
    onUpdate: (PlaylistEntry) -> Unit,
    onToggleGuide: (Boolean) -> Unit,
    onCheck: () -> Unit,
    onOpenLiveCategories: () -> Unit,
    onRemove: () -> Unit,
    onFocused: () -> Unit,
) {
    val colors = LocalIptvColors.current
    val creds = account.xtream ?: XtreamCredentials("", "")
    val liveOutput = creds.liveOutput
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(bottom = 16.wdp)
            .alpha(if (account.enabled) 1f else 0.62f)
            .clip(RoundedCornerShape(WEB_RADIUS_PX.wdp))
            .background(colors.bgSecondary)
            .border(1.wdp, colors.border, RoundedCornerShape(WEB_RADIUS_PX.wdp))
            .padding(20.wdp),
        verticalArrangement = Arrangement.spacedBy(16.wdp),
    ) {
        // Row 1: Name, Server URL, Username, Password, Live Stream Format (exact match to 25-settings.png)
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(16.wdp),
            verticalAlignment = Alignment.Bottom,
        ) {
            Column(modifier = Modifier.weight(1.2f), verticalArrangement = Arrangement.spacedBy(6.wdp)) {
                Text(stringResource(I18nR.string.settings_label), color = colors.textSecondary, fontSize = 24.wsp)
                SettingsInput(
                    value = account.name,
                    onValueChange = { onUpdate(account.copy(name = it)) },
                    placeholder = stringResource(I18nR.string.settings_my_provider),
                    modifier = if (firstFocusRequester != null) Modifier.focusRequester(firstFocusRequester) else Modifier,
                    onFocused = onFocused,
                )
            }
            Column(modifier = Modifier.weight(2f), verticalArrangement = Arrangement.spacedBy(6.wdp)) {
                Text(stringResource(I18nR.string.settings_server_url), color = colors.textSecondary, fontSize = 24.wsp)
                SettingsInput(
                    value = account.url,
                    onValueChange = { onUpdate(account.copy(url = it)) },
                    placeholder = "http://host:port",
                    keyboardType = KeyboardType.Uri,
                    onFocused = onFocused,
                )
            }
            Column(modifier = Modifier.weight(1.2f), verticalArrangement = Arrangement.spacedBy(6.wdp)) {
                Text(stringResource(I18nR.string.settings_username), color = colors.textSecondary, fontSize = 24.wsp)
                SettingsInput(
                    value = creds.username,
                    onValueChange = { onUpdate(account.copy(xtream = creds.copy(username = it))) },
                    placeholder = "username",
                    onFocused = onFocused,
                )
            }
            Column(modifier = Modifier.weight(1.2f), verticalArrangement = Arrangement.spacedBy(6.wdp)) {
                Text(stringResource(I18nR.string.settings_password), color = colors.textSecondary, fontSize = 24.wsp)
                SettingsInput(
                    value = creds.password,
                    onValueChange = { onUpdate(account.copy(xtream = creds.copy(password = it))) },
                    placeholder = "password",
                    isPassword = true,
                    onFocused = onFocused,
                )
            }
            Column(modifier = Modifier.width(236.wdp), verticalArrangement = Arrangement.spacedBy(6.wdp)) {
                Text(stringResource(I18nR.string.settings_stream_format), color = colors.textSecondary, fontSize = 24.wsp, maxLines = 1)
                SettingsDropdown(
                    options = listOf(
                        DropdownOption(XtreamLiveOutputPreference.TS, stringResource(I18nR.string.settings_stream_format_ts)),
                        DropdownOption(XtreamLiveOutputPreference.HLS, stringResource(I18nR.string.settings_stream_format_hls)),
                        DropdownOption(XtreamLiveOutputPreference.AUTO, stringResource(I18nR.string.settings_stream_format_auto)),
                    ),
                    selectedValue = liveOutput,
                    onSelect = { onUpdate(account.copy(xtream = creds.copy(liveOutput = it))) },
                    minWidthPx = 220,
                    onFocused = onFocused,
                )
            }
        }

        // Row 2: Program Guide toggle
        Column(verticalArrangement = Arrangement.spacedBy(8.wdp)) {
            Text(stringResource(I18nR.string.settings_guide), color = colors.textSecondary, fontSize = 24.wsp)
            SettingsToggleGroup(
                options = onOffOptions(),
                selectedValue = guideOn,
                onSelect = onToggleGuide,
                onFocused = onFocused,
            )
        }

        // Row 3: Footer actions (Source switch + Check + Live categories + Remove + inline test status)
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(16.wdp),
        ) {
            SettingsSourceSwitch(
                enabled = account.enabled,
                onToggle = { onUpdate(account.copy(enabled = !account.enabled)) },
                onFocused = onFocused,
            )
            SettingsButton(
                text = stringResource(I18nR.string.settings_check),
                onClick = onCheck,
                variant = SettingsButtonVariant.SECONDARY,
                onFocused = onFocused,
            )
            val filter = creds.liveCategories
            val catSummary = if (filter == null) stringResource(I18nR.string.live_categories_all) else "${filter.ids.size}"
            SettingsButton(
                text = "${stringResource(I18nR.string.live_categories_title)}  $catSummary",
                onClick = onOpenLiveCategories,
                variant = SettingsButtonVariant.SECONDARY,
                onFocused = onFocused,
            )
            SettingsButton(
                text = stringResource(I18nR.string.common_remove),
                onClick = onRemove,
                variant = SettingsButtonVariant.DANGER,
                onFocused = onFocused,
            )
            if (testResult != null) {
                val exp = testResult.expDate?.let { SimpleDateFormat("yyyy-MM-dd", Locale.getDefault()).format(Date(it * 1000L)) } ?: "∞"
                Text(
                    text = "${testResult.status} · ${testResult.activeCons}/${testResult.maxConnections} · $exp",
                    color = colors.accent,
                    fontSize = 18.wsp,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f),
                )
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun ManualEpgSourceCard(
    index: Int,
    total: Int,
    source: ManualEpgSource,
    playlists: List<PlaylistEntry>,
    firstFocusRequester: FocusRequester?,
    onUrlChange: (String) -> Unit,
    onMove: (Int) -> Unit,
    onRemove: () -> Unit,
    onUpdateScope: (List<String>) -> Unit,
    onFocused: () -> Unit,
) {
    val colors = LocalIptvColors.current
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(WEB_RADIUS_PX.wdp))
            .background(colors.bgSecondary)
            .border(1.wdp, colors.border, RoundedCornerShape(WEB_RADIUS_PX.wdp))
            .padding(16.wdp),
        verticalArrangement = Arrangement.spacedBy(12.wdp),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.wdp),
        ) {
            Text(
                text = "${index + 1}",
                color = colors.accent,
                fontSize = 20.wsp,
                fontWeight = FontWeight.Bold,
                textAlign = TextAlign.Center,
                modifier = Modifier.width(32.wdp),
            )
            SettingsInput(
                value = source.url,
                onValueChange = onUrlChange,
                placeholder = "http://host/guide.xml",
                keyboardType = KeyboardType.Uri,
                modifier = Modifier
                    .weight(1f)
                    .let { if (firstFocusRequester != null) it.focusRequester(firstFocusRequester) else it },
                onFocused = onFocused,
            )
            SettingsButton(
                text = "",
                enabled = index > 0,
                minWidthPx = 54,
                onClick = { onMove(-1) },
                onFocused = onFocused,
            ) { focused ->
                Icon(WebIcons.ChevronUp, null, tint = if (focused) Color.White else colors.textPrimary, modifier = Modifier.size(24.wdp))
            }
            SettingsButton(
                text = "",
                enabled = index < total - 1,
                minWidthPx = 54,
                onClick = { onMove(1) },
                onFocused = onFocused,
            ) { focused ->
                Icon(WebIcons.ChevronDown, null, tint = if (focused) Color.White else colors.textPrimary, modifier = Modifier.size(24.wdp))
            }
            SettingsButton(
                text = stringResource(I18nR.string.common_remove),
                onClick = onRemove,
                variant = SettingsButtonVariant.DANGER,
                onFocused = onFocused,
            )
        }

        Row(
            modifier = Modifier.fillMaxWidth().padding(start = 42.wdp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.wdp),
        ) {
            Text(
                text = stringResource(I18nR.string.settings_epg_applies_to),
                color = colors.textMuted,
                fontSize = 18.wsp,
            )
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(8.wdp),
                verticalArrangement = Arrangement.spacedBy(8.wdp),
            ) {
                val allSelected = source.playlistIds.isEmpty()
                EpgScopePill(
                    label = stringResource(I18nR.string.settings_all_playlists),
                    active = allSelected,
                    onClick = { onUpdateScope(emptyList()) },
                    onFocused = onFocused,
                )
                playlists.forEach { pl ->
                    val active = pl.id in source.playlistIds
                    EpgScopePill(
                        label = pl.name.ifBlank { pl.url },
                        active = active,
                        onClick = {
                            val next = if (active) source.playlistIds - pl.id else source.playlistIds + pl.id
                            onUpdateScope(next)
                        },
                        onFocused = onFocused,
                    )
                }
            }
        }
    }
}

@Composable
private fun EpgScopePill(
    label: String,
    active: Boolean,
    onClick: () -> Unit,
    onFocused: () -> Unit,
) {
    val colors = LocalIptvColors.current
    val shape = RoundedCornerShape(999.wdp)
    WebFocusBox(onClick = onClick, onFocused = onFocused) { focused ->
        Box(
            modifier = Modifier
                .webFocusRing(focused, colors.accent, colors.accentGlow, 999.wdp, 2.wdp, 3.wdp)
                .clip(shape)
                .background(if (active) colors.accentDim else colors.bgPrimary)
                .border(1.wdp, if (active || focused) colors.accent else colors.border, shape)
                .padding(horizontal = 14.wdp, vertical = 8.wdp),
        ) {
            Text(
                text = label,
                color = if (active || focused) Color.White else colors.textSecondary,
                fontSize = 18.wsp,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

@Composable
private fun SidebarNavHelpRow(icon: ImageVector, label: String) {
    val colors = LocalIptvColors.current
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(9.wdp),
    ) {
        Box(
            modifier = Modifier
                .size(28.wdp)
                .clip(RoundedCornerShape(6.wdp))
                .background(colors.bgPrimary)
                .border(1.wdp, colors.border, RoundedCornerShape(6.wdp)),
            contentAlignment = Alignment.Center,
        ) {
            Icon(imageVector = icon, contentDescription = null, tint = colors.textSecondary, modifier = Modifier.size(18.wdp))
        }
        Text(text = label, color = colors.textMuted, fontSize = 15.wsp, maxLines = 1)
    }
}

@Composable
private fun SectionTitle(title: String) {
    Text(
        text = title,
        color = LocalIptvColors.current.textPrimary,
        fontSize = 30.wsp,
        fontWeight = FontWeight.SemiBold,
        modifier = Modifier.padding(bottom = 20.wdp),
    )
}

@Composable
private fun SettingBlock(title: String, content: @Composable () -> Unit) {
    Column(modifier = Modifier.fillMaxWidth().padding(bottom = 22.wdp)) {
        Text(
            text = title,
            color = LocalIptvColors.current.textSecondary,
            fontSize = 24.wsp,
            modifier = Modifier.padding(bottom = 10.wdp),
        )
        content()
    }
}

@Composable
private fun DomainFieldBlock(domain: String, label: String, content: @Composable () -> Unit) {
    Column(modifier = Modifier.fillMaxWidth().padding(bottom = 18.wdp), verticalArrangement = Arrangement.spacedBy(6.wdp)) {
        DomainLabel(domain = domain, label = label)
        content()
    }
}

@Composable
private fun DomainLabel(domain: String, label: String) {
    val colors = LocalIptvColors.current
    Row(horizontalArrangement = Arrangement.spacedBy(8.wdp)) {
        Text(text = domain, color = colors.accent, fontSize = 24.wsp, fontWeight = FontWeight.Bold)
        Text(text = label, color = colors.textSecondary, fontSize = 24.wsp)
    }
}

@Composable
private fun SectionHint(text: String) {
    Text(
        text = text,
        color = LocalIptvColors.current.textMuted,
        fontSize = 18.wsp,
        lineHeight = 24.wsp,
        modifier = Modifier.padding(top = 8.wdp),
    )
}

@Composable
private fun EmptyHint(text: String) {
    Text(
        text = text,
        color = LocalIptvColors.current.textMuted,
        fontSize = 20.wsp,
        modifier = Modifier.padding(vertical = 12.wdp),
    )
}

@Composable
private fun SectionDivider() {
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .padding(bottom = 32.wdp)
            .height(1.wdp)
            .background(LocalIptvColors.current.border),
    )
}

@Composable
private fun onOffOptions(): List<DropdownOption<Boolean>> = listOf(
    DropdownOption(true, stringResource(I18nR.string.settings_on)),
    DropdownOption(false, stringResource(I18nR.string.settings_off)),
)

@Composable
private fun categoryLabel(category: SettingsCategory): String = stringResource(
    when (category) {
        SettingsCategory.GENERAL -> I18nR.string.settings_general
        SettingsCategory.SOURCES -> I18nR.string.settings_sources
        SettingsCategory.GUIDE -> I18nR.string.settings_guide
        SettingsCategory.APPEARANCE -> I18nR.string.settings_appearance
        SettingsCategory.PLAYBACK -> I18nR.string.settings_playback
        SettingsCategory.SUBTITLES -> I18nR.string.settings_online_subtitles
        SettingsCategory.ADVANCED -> I18nR.string.settings_advanced
        SettingsCategory.DATA -> I18nR.string.settings_data_management
    },
)

@Composable
private fun sectionDisplayName(section: AppSection): String = stringResource(
    when (section) {
        AppSection.HOME -> I18nR.string.nav_home
        AppSection.MOVIES -> I18nR.string.nav_movies
        AppSection.SERIES -> I18nR.string.nav_series
        AppSection.LIVE -> I18nR.string.nav_live
        AppSection.EPG -> I18nR.string.settings_guide
        AppSection.SETTINGS -> I18nR.string.nav_settings
        AppSection.SEARCH -> I18nR.string.common_search
    },
)

@Composable
private fun formatDurationSeconds(ms: Long): String {
    val secs = ms / 1000.0
    val whole = secs.toInt()
    val formatted = if (secs == whole.toDouble()) whole.toString() else String.format(Locale.getDefault(), "%.1f", secs)
    return pluralStringResource(I18nR.plurals.settings_duration_seconds, whole.coerceAtLeast(1), formatted)
}

private fun formatEpgOffset(minutes: Int, zeroLabel: String, hoursSuffix: String, minsSuffix: String): String {
    if (minutes == 0) return zeroLabel
    val sign = if (minutes > 0) "+" else "−"
    val absMin = abs(minutes)
    val h = absMin / 60
    val m = absMin % 60
    return when {
        h > 0 && m > 0 -> "$sign$h$hoursSuffix $m$minsSuffix"
        h > 0 -> "$sign$h$hoursSuffix"
        else -> "$sign$m$minsSuffix"
    }
}

private fun correctedTime(offsetMinutes: Int): String {
    val total = 20 * 60 + offsetMinutes
    val wrapped = ((total % (24 * 60)) + (24 * 60)) % (24 * 60)
    return String.format(Locale.US, "%02d:%02d", wrapped / 60, wrapped % 60)
}
