package com.lennylxx.iptv.tv

import android.content.Intent
import android.os.Build
import android.os.Bundle
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.activity.viewModels
import androidx.appcompat.app.AppCompatActivity
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.lennylxx.iptv.tv.core.designsystem.components.focusBlocked
import com.lennylxx.iptv.tv.core.designsystem.components.ToastBanner
import com.lennylxx.iptv.tv.core.designsystem.theme.IptvTheme
import com.lennylxx.iptv.tv.core.domain.EpisodeCredits
import com.lennylxx.iptv.tv.core.domain.ParentalControlEngine
import com.lennylxx.iptv.tv.core.model.AppSection
import com.lennylxx.iptv.tv.core.model.AutoFrameRateMode
import com.lennylxx.iptv.tv.core.model.CatalogMarkKind
import com.lennylxx.iptv.tv.core.model.PlaylistSourceType
import com.lennylxx.iptv.tv.core.model.ResumeKind
import com.lennylxx.iptv.tv.feature.catalog.MovieDetailScreen
import com.lennylxx.iptv.tv.feature.catalog.MoviesCatalogScreen
import com.lennylxx.iptv.tv.feature.catalog.SeriesCatalogScreen
import com.lennylxx.iptv.tv.feature.catalog.SeriesDetailScreen
import com.lennylxx.iptv.tv.feature.epg.EpgScreen
import com.lennylxx.iptv.tv.feature.home.HomeScreen
import com.lennylxx.iptv.tv.feature.live.LiveScreen
import com.lennylxx.iptv.tv.feature.navigation.HiddenSideDrawer
import com.lennylxx.iptv.tv.feature.parental.ParentalControlsScreen
import com.lennylxx.iptv.tv.feature.parental.ParentalPinPromptModal
import com.lennylxx.iptv.tv.feature.player.NumberEntryOverlay
import com.lennylxx.iptv.tv.feature.player.PlayerScreen
import com.lennylxx.iptv.tv.feature.reminders.EXTRA_REMINDER_CHANNEL_KEY
import com.lennylxx.iptv.tv.feature.reminders.ReminderManagerScreen
import com.lennylxx.iptv.tv.feature.reminders.ReminderPromptModal
import com.lennylxx.iptv.tv.feature.search.SearchScreen
import com.lennylxx.iptv.tv.feature.settings.ChannelHealthModal
import com.lennylxx.iptv.tv.feature.settings.ChannelListEditorScreen
import com.lennylxx.iptv.tv.feature.settings.DeviceSetupQrModal
import com.lennylxx.iptv.tv.feature.settings.LiveCategoryPickerModal
import com.lennylxx.iptv.tv.feature.settings.SettingsCallbacks
import com.lennylxx.iptv.tv.feature.settings.SettingsScreen
import dagger.hilt.android.AndroidEntryPoint
import kotlin.math.abs

@AndroidEntryPoint
class MainActivity : AppCompatActivity() {

    private val viewModel: AppViewModel by viewModels()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        handleLaunchIntent(intent)

        setContent {
            val prefs by viewModel.preferences.collectAsStateWithLifecycle()
            val shell by viewModel.shell.collectAsStateWithLifecycle()
            val playlists by viewModel.playlists.collectAsStateWithLifecycle()
            val uploads by viewModel.uploadedPlaylists.collectAsStateWithLifecycle()
            val manualEpg by viewModel.manualEpgSources.collectAsStateWithLifecycle()
            val rawChannels by viewModel.rawChannels.collectAsStateWithLifecycle()
            val channels by viewModel.channels.collectAsStateWithLifecycle()
            val channelCustomization by viewModel.channelCustomization.collectAsStateWithLifecycle()
            val healthRecords by viewModel.channelHealthRecords.collectAsStateWithLifecycle()
            val parentalConfig by viewModel.parentalConfig.collectAsStateWithLifecycle()
            val parentalThrottle by viewModel.parentalThrottle.collectAsStateWithLifecycle()
            val lockedChannelKeys by viewModel.lockedChannelKeys.collectAsStateWithLifecycle()
            val lanSessionInfo by viewModel.lanSessionInfo.collectAsStateWithLifecycle()
            val favorites by viewModel.favoriteKeys.collectAsStateWithLifecycle()
            val recentlyWatched by viewModel.recentlyWatchedKeys.collectAsStateWithLifecycle()
            val catchupProgress by viewModel.catchupProgress.collectAsStateWithLifecycle()
            val reminders by viewModel.reminders.collectAsStateWithLifecycle()
            val searchHistory by viewModel.searchHistory.collectAsStateWithLifecycle()
            val activeAccount by viewModel.activeXtreamAccount.collectAsStateWithLifecycle()
            val vodCategories by viewModel.vodCategories.collectAsStateWithLifecycle()
            val seriesCategories by viewModel.seriesCategories.collectAsStateWithLifecycle()
            val resumeEntries by viewModel.resumeEntries.collectAsStateWithLifecycle()
            val vodWatchlist by viewModel.vodWatchlist.collectAsStateWithLifecycle()
            val seriesWatchlist by viewModel.seriesWatchlist.collectAsStateWithLifecycle()
            val catalogMarks by viewModel.catalogMarks.collectAsStateWithLifecycle()
            val sections by viewModel.visibleSections.collectAsStateWithLifecycle()
            val tabs by viewModel.playlistTabs.collectAsStateWithLifecycle()
            val playerState by viewModel.playerState.collectAsStateWithLifecycle()

            val parentalEnabled = ParentalControlEngine.isEnabled(parentalConfig)
            val parentalUnlocked = parentalEnabled && viewModel.isParentalSessionUnlocked(parentalConfig, shell.parentalUnlockedUntilMs)
            val concealingParental = ParentalControlEngine.isConcealing(parentalConfig, parentalUnlocked)

            // Display.Mode refresh rate sync when Auto Frame Rate is set to ALWAYS on Android 11+
            LaunchedEffect(shell.isPlayerFullscreen, prefs.autoFrameRateMode, playerState.streamInfo.frameRate) {
                applyPreferredDisplayRefreshRate(
                    active = shell.isPlayerFullscreen && prefs.autoFrameRateMode == AutoFrameRateMode.ALWAYS,
                    videoFps = playerState.streamInfo.frameRate,
                )
            }

            // Compute locked VOD & Series IDs for lock badge rendering (and filter concealed items)
            val visibleVodItems = remember(shell.activeVodItems, parentalConfig, parentalUnlocked, concealingParental) {
                if (!concealingParental) shell.activeVodItems
                else shell.activeVodItems.filterNot { ParentalControlEngine.isConcealed(parentalConfig, ParentalControlEngine.vodRequest(it), parentalUnlocked) }
            }
            val visibleSeriesItems = remember(shell.activeSeriesItems, parentalConfig, parentalUnlocked, concealingParental) {
                if (!concealingParental) shell.activeSeriesItems
                else shell.activeSeriesItems.filterNot { ParentalControlEngine.isConcealed(parentalConfig, ParentalControlEngine.seriesRequest(it), parentalUnlocked) }
            }
            val lockedVodIds = remember(visibleVodItems, shell.homeVodRails, shell.searchMovies, parentalConfig, parentalUnlocked) {
                if (!parentalEnabled || parentalUnlocked) emptySet()
                else {
                    val pool = visibleVodItems + shell.homeVodRails.values.flatten() + shell.searchMovies
                    pool.mapNotNull { m ->
                        if (!ParentalControlEngine.decision(parentalConfig, ParentalControlEngine.vodRequest(m), false).allowed) m.streamId else null
                    }.toSet()
                }
            }
            val lockedSeriesIds = remember(visibleSeriesItems, shell.homeSeriesRails, shell.searchSeries, parentalConfig, parentalUnlocked) {
                if (!parentalEnabled || parentalUnlocked) emptySet()
                else {
                    val pool = visibleSeriesItems + shell.homeSeriesRails.values.flatten() + shell.searchSeries
                    pool.mapNotNull { s ->
                        if (!ParentalControlEngine.decision(parentalConfig, ParentalControlEngine.seriesRequest(s), false).allowed) s.seriesId else null
                    }.toSet()
                }
            }
            val visibleHomeVodRails = remember(shell.homeVodRails, parentalConfig, parentalUnlocked, concealingParental) {
                if (!concealingParental) shell.homeVodRails
                else shell.homeVodRails.mapValues { (_, list) ->
                    list.filterNot { ParentalControlEngine.isConcealed(parentalConfig, ParentalControlEngine.vodRequest(it), parentalUnlocked) }
                }.filterValues { it.isNotEmpty() }
            }
            val visibleHomeSeriesRails = remember(shell.homeSeriesRails, parentalConfig, parentalUnlocked, concealingParental) {
                if (!concealingParental) shell.homeSeriesRails
                else shell.homeSeriesRails.mapValues { (_, list) ->
                    list.filterNot { ParentalControlEngine.isConcealed(parentalConfig, ParentalControlEngine.seriesRequest(it), parentalUnlocked) }
                }.filterValues { it.isNotEmpty() }
            }
            val visibleResumeEntries = remember(resumeEntries, parentalConfig, parentalUnlocked, concealingParental) {
                if (!concealingParental) resumeEntries
                else resumeEntries.filterNot { ParentalControlEngine.isConcealed(parentalConfig, ParentalControlEngine.resumeRequest(it), parentalUnlocked) }
            }

            var previewThemeId by remember(prefs.themeId, shell.activeSection) { mutableStateOf<String?>(null) }

            val settingsCallbacks = remember(viewModel) {
                SettingsCallbacks(
                    onSaveAll = { nextPrefs, nextPlaylists, nextManualEpg, toast ->
                        previewThemeId = null
                        viewModel.saveSettingsForm(nextPrefs, nextPlaylists, nextManualEpg, toast)
                    },
                    onPreviewTheme = { previewThemeId = it },
                    onEnsureLanSetupStarted = { viewModel.ensureLanSetupStarted() },
                    onStopLanSetup = { viewModel.stopLanSetupIfUnused() },
                    onOpenParentalControls = { viewModel.openParentalControls() },
                    onTestXtream = { viewModel.testXtreamAccount(it) },
                    onOpenLiveCategories = { viewModel.openLiveCategoryPicker(it) },
                    onDeleteUpload = { viewModel.deleteUploadedPlaylist(it) },
                    onOpenChannelEditor = { viewModel.openChannelEditor() },
                    onOpenChannelHealth = { viewModel.openChannelHealth() },
                    onResetChannelCustomization = { viewModel.resetChannelCustomization() },
                    onOpenReminders = { viewModel.openReminderManager() },
                    onRefreshAll = { viewModel.refreshPlaylists() },
                    onClearDisposableCaches = { viewModel.clearDisposableCaches() },
                    onClearRecentlyWatched = { viewModel.clearRecentlyWatched() },
                    onClearContinueWatching = { viewModel.clearContinueWatching() },
                    onClearWatchlist = { viewModel.clearActiveWatchlist() },
                    onFactoryReset = { viewModel.factoryReset() },
                    onRevealDrawer = { viewModel.revealDrawer() },
                )
            }

            LaunchedEffect(shell.exitRequested) {
                if (shell.exitRequested) finish()
            }

            val hasSubScreenOrModal = shell.isPlayerFullscreen ||
                shell.drawerVisible ||
                shell.showReminderManager ||
                shell.showParentalControls ||
                shell.showChannelEditor ||
                shell.showChannelHealth ||
                shell.showDeviceSetupQr ||
                shell.liveCategoryPicker != null ||
                shell.parentalPrompt != null ||
                shell.activeReminderPrompt != null ||
                shell.movieDetail != null ||
                shell.seriesDetail != null

            BackHandler {
                if (systemBackAction(hasSubScreenOrModal) == SystemBack.REVEAL_DRAWER) viewModel.revealDrawer()
            }

            IptvTheme(
                themeId = previewThemeId ?: prefs.themeId,
                overlayStyle = prefs.overlayStyle,
                textSizePercent = prefs.textSizePercent,
                animationMode = prefs.animationMode,
            ) {
                    val searchOpen = shell.activeSection == AppSection.SEARCH && !shell.isPlayerFullscreen &&
                        !shell.showReminderManager && !shell.showParentalControls && !shell.showChannelEditor &&
                        shell.movieDetail == null && shell.seriesDetail == null
                Box(modifier = Modifier.fillMaxSize()) {
                    // The section under the search box keeps drawing but can't take focus.
                    Box(modifier = Modifier.fillMaxSize().focusBlocked(searchOpen)) {
                    when {
                        shell.isPlayerFullscreen -> PlayerScreen(
                            playerSession = viewModel.playerSession,
                            playerState = playerState,
                            channels = channels,
                            favoriteKeys = favorites,
                            osdTimeoutMs = prefs.playerOsdTimeoutMs,
                            skipIntroSeconds = shell.activeSkipIntroSecs,
                            upNextItem = shell.upNextItem,
                            nextEpisode = EpisodeCredits.nextAfter(playerState.activeVod, shell.vodPrevious, shell.vodQueue),
                            onlineSubResults = shell.onlineSubResults,
                            isSearchingOnlineSubs = shell.isSearchingOnlineSubs,
                            onlineSubError = shell.onlineSubError,
                            programmesByEpgId = shell.epgWindow.programmesByEpgId,
                            onSelectChannel = { ch -> viewModel.openChannelFullscreen(ch) },
                            onStepChannel = { delta -> viewModel.stepChannel(delta) },
                            onToggleFavorite = { ch -> viewModel.toggleFavorite(ch) },
                            onSelectAspectRatio = { mode -> viewModel.selectAspectRatio(mode) },
                            onSelectAudioTrack = { idx -> viewModel.selectAudioTrack(idx) },
                            onSelectSubtitleTrack = { idx -> viewModel.selectSubtitleTrack(idx) },
                            onSelectSidecarSubtitle = { sidecar -> viewModel.selectSidecarSubtitle(sidecar) },
                            onSearchOnlineSubtitles = { q -> viewModel.searchOnlineSubtitles(q) },
                            onPickOnlineSubtitle = { res -> viewModel.pickOnlineSubtitle(res) },
                            onAdjustSubtitleOffset = { secs -> viewModel.adjustSubtitleOffset(secs) },
                            onSelectSkipIntroSeconds = { secs -> viewModel.selectSkipIntroSeconds(secs) },
                            onPlayNextQueued = { viewModel.playNextQueuedItem() },
                            onDismissUpNext = { viewModel.dismissUpNext() },
                            onStepEpisode = { viewModel.stepEpisode(it) },
                            onOpenGuide = { viewModel.selectSection(AppSection.EPG) },
                            onOpenSettings = { viewModel.selectSection(AppSection.SETTINGS) },
                            onDigitPressed = { d -> viewModel.onDigitPressed(d) },
                            onExitPlayer = { viewModel.exitPlayerFullscreen() },
                        )

                        shell.showReminderManager -> ReminderManagerScreen(
                            reminders = reminders,
                            onDeleteReminder = { viewModel.deleteReminder(it) },
                            onBack = { viewModel.closeReminderManager() },
                        )

                        shell.showParentalControls -> {
                            val liveGroupsByPlaylist = remember(rawChannels) {
                                rawChannels
                                    .flatMap { ch -> ch.playlistIds.map { pid -> pid to (ch.sourceGroup ?: ch.group) } }
                                    .groupBy({ it.first }, { it.second })
                                    .mapValues { (_, list) -> list.distinct().sorted() }
                            }
                            ParentalControlsScreen(
                                config = parentalConfig,
                                playlists = playlists,
                                liveGroupsByPlaylist = liveGroupsByPlaylist,
                                vodCategories = vodCategories,
                                seriesCategories = seriesCategories,
                                activeXtreamAccountId = activeAccount?.id,
                                onSetPinAndEnable = { viewModel.enableParentalWithPin(it) },
                                onChangePin = { viewModel.changeParentalPin(it) },
                                onDisableAndClearPin = { viewModel.disableParentalControls() },
                                onUpdateConfig = { viewModel.updateParentalConfig(it) },
                                onBack = { viewModel.closeParentalControls() },
                            )
                        }

                        shell.showChannelEditor -> ChannelListEditorScreen(
                            rawChannels = rawChannels,
                            customization = channelCustomization,
                            availableEpgIds = remember(shell.epgWindow) { shell.epgWindow.programmesByEpgId.keys.sorted() },
                            onSaveCustomization = { viewModel.saveChannelCustomization(it) },
                            onBack = { viewModel.closeChannelEditor() },
                        )

                        shell.movieDetail != null -> {
                            val detail = shell.movieDetail!!
                            val mark = catalogMarks.firstOrNull {
                                it.kind == CatalogMarkKind.VOD && it.itemId == detail.movie.streamId
                            }
                            MovieDetailScreen(
                                movie = detail.movie,
                                info = detail.info,
                                tmdbOverview = detail.tmdbOverview,
                                imdbRating = shell.imdbRatings[Triple("movie", detail.movie.accountId, detail.movie.streamId)],
                                tmdbCast = detail.tmdbCast,
                                castLoading = detail.castLoading,
                                relatedMovies = detail.relatedMovies,
                                relatedLoading = detail.relatedLoading,
                                versions = detail.versions,
                                versionsPending = detail.versionsPending,
                                resume = detail.resume,
                                inWatchlist = vodWatchlist.any { it.itemId == detail.movie.streamId },
                                watched = mark?.watched == true,
                                hidden = mark?.hidden == true,
                                onPlay = { ver, resumeSecs -> viewModel.playMovie(ver, resumeSecs) },
                                onClearProgress = { viewModel.clearMovieResume(it) },
                                onToggleWatchlist = { viewModel.toggleWatchlistVod(detail.movie) },
                                onToggleWatched = { viewModel.toggleCatalogMark(CatalogMarkKind.VOD, detail.movie.streamId, toggleWatched = true) },
                                onToggleHidden = { viewModel.toggleCatalogMark(CatalogMarkKind.VOD, detail.movie.streamId, toggleHidden = true) },
                                onSelectVersion = { viewModel.switchMovieVersion(it) },
                                onOpenMovie = { viewModel.openMovieDetail(it) },
                                onBack = { viewModel.closeDetails() },
                            )
                        }

                        shell.seriesDetail != null -> {
                            val detail = shell.seriesDetail!!
                            val seriesMark = catalogMarks.firstOrNull {
                                it.kind == CatalogMarkKind.SERIES && it.itemId == detail.series.seriesId
                            }
                            val watchedEpisodes = remember(catalogMarks) {
                                catalogMarks
                                    .filter { it.kind == CatalogMarkKind.EPISODE && it.watched }
                                    .map { it.itemId }
                                    .toSet()
                            }
                            val episodeResumeProgress = remember(resumeEntries) {
                                resumeEntries
                                    .filter { it.kind == ResumeKind.EPISODE && it.durationSecs > 0.0 }
                                    .associate { it.itemId to (it.positionSecs / it.durationSecs).toFloat().coerceIn(0f, 1f) }
                            }
                            SeriesDetailScreen(
                                series = detail.series,
                                info = detail.info,
                                tmdbOverview = detail.tmdbOverview,
                                imdbRating = shell.imdbRatings[Triple("series", detail.series.accountId, detail.series.seriesId)],
                                watchedEpisodeIds = watchedEpisodes,
                                episodeResumeProgress = episodeResumeProgress,
                                inWatchlist = seriesWatchlist.any { it.itemId == detail.series.seriesId },
                                hidden = seriesMark?.hidden == true,
                                onPlayEpisode = { ep -> viewModel.playSeriesEpisode(detail.series, detail.info, ep) },
                                onToggleEpisodeWatched = { ep -> viewModel.toggleCatalogMark(CatalogMarkKind.EPISODE, ep.id, toggleWatched = true) },
                                onToggleWatchlist = { viewModel.toggleWatchlistSeries(detail.series) },
                                onToggleHidden = { viewModel.toggleCatalogMark(CatalogMarkKind.SERIES, detail.series.seriesId, toggleHidden = true) },
                                onBack = { viewModel.closeDetails() },
                                resume = visibleResumeEntries
                                    .filter { it.watchlistOwner?.itemId == detail.series.seriesId }
                                    .maxByOrNull { it.updatedAt },
                                onResume = { viewModel.resumeContinueEntry(it) },
                                onClearResume = { viewModel.clearEpisodeResume(it) },
                                onSetEpisodesWatched = { eps, watched -> viewModel.setEpisodesWatched(eps.map { it.id }, watched) },
                            )
                        }

                        else -> when (if (shell.activeSection == AppSection.SEARCH) shell.searchBaseSection else shell.activeSection) {
                            AppSection.HOME -> HomeScreen(
                                vodCategories = vodCategories,
                                vodRails = visibleHomeVodRails,
                                vodCategoryCounts = shell.vodCategoryCounts,
                                seriesCategories = seriesCategories,
                                seriesRails = visibleHomeSeriesRails,
                                seriesCategoryCounts = shell.seriesCategoryCounts,
                                resumeEntries = visibleResumeEntries,
                                lockedVodIds = lockedVodIds,
                                lockedSeriesIds = lockedSeriesIds,
                                onOpenMovie = { viewModel.openMovieDetail(it) },
                                onOpenSeries = { viewModel.openSeriesDetail(it) },
                                onResumeEntry = { viewModel.resumeContinueEntry(it) },
                                onOpenCategory = { kind, catId -> viewModel.openCategoryFromHome(kind, catId) },
                                onOpenSearch = { viewModel.selectSection(AppSection.SEARCH) },
                                onRevealDrawer = { viewModel.revealDrawer() },
                                holdsKeys = !shell.drawerVisible && shell.activeSection != AppSection.SEARCH,
                            )

                            AppSection.MOVIES -> MoviesCatalogScreen(
                                categories = vodCategories,
                                items = visibleVodItems,
                                watchlist = vodWatchlist,
                                marks = catalogMarks,
                                selectedCategoryId = shell.selectedVodCategoryId,
                                sortPref = prefs.vodSort,
                                lockedVodIds = lockedVodIds,
                                imdbRatings = shell.imdbRatings,
                                onSelectCategory = { viewModel.selectVodCategory(it) },
                                onChangeSort = { viewModel.setVodSort(it) },
                                onOpenMovie = { viewModel.openMovieDetail(it) },
                                onRevealDrawer = { viewModel.revealDrawer() },
                                rails = visibleHomeVodRails,
                                categoryCounts = shell.vodCategoryCounts,
                                resumeEntries = visibleResumeEntries,
                                onOpenSearch = { viewModel.selectSection(AppSection.SEARCH) },
                                holdsKeys = !shell.drawerVisible && shell.activeSection != AppSection.SEARCH,
                            )

                            AppSection.SERIES -> SeriesCatalogScreen(
                                categories = seriesCategories,
                                items = visibleSeriesItems,
                                watchlist = seriesWatchlist,
                                marks = catalogMarks,
                                selectedCategoryId = shell.selectedSeriesCategoryId,
                                sortPref = prefs.seriesSort,
                                lockedSeriesIds = lockedSeriesIds,
                                imdbRatings = shell.imdbRatings,
                                onSelectCategory = { viewModel.selectSeriesCategory(it) },
                                onChangeSort = { viewModel.setSeriesSort(it) },
                                onOpenSeries = { viewModel.openSeriesDetail(it) },
                                onRevealDrawer = { viewModel.revealDrawer() },
                                rails = visibleHomeSeriesRails,
                                categoryCounts = shell.seriesCategoryCounts,
                                resumeEntries = visibleResumeEntries,
                                onOpenSearch = { viewModel.selectSection(AppSection.SEARCH) },
                                holdsKeys = !shell.drawerVisible && shell.activeSection != AppSection.SEARCH,
                            )

                            AppSection.LIVE -> LiveScreen(
                                allChannels = channels,
                                playlistTabs = tabs,
                                favoriteKeys = favorites,
                                recentlyWatchedKeys = recentlyWatched,
                                programmesByEpgId = shell.epgWindow.programmesByEpgId,
                                healthRecords = healthRecords,
                                lockedChannelKeys = lockedChannelKeys,
                                livePreviewEnabled = prefs.livePreview,
                                playerSession = viewModel.playerSession,
                                playerState = playerState,
                                onSelectChannelFullscreen = { ch, scope -> viewModel.openChannelFullscreen(ch, scope) },
                                onPreviewChannel = { ch -> viewModel.previewChannel(ch) },
                                onToggleFavorite = { ch -> viewModel.toggleFavorite(ch) },
                                onOpenLiveSearch = { viewModel.openLiveSearch() },
                                onRevealDrawer = { viewModel.revealDrawer() },
                                onOpenSettings = { viewModel.selectSection(AppSection.SETTINGS) },
                                onDigitPressed = { d -> viewModel.onDigitPressed(d) },
                            )

                            AppSection.EPG -> EpgScreen(
                                channels = channels,
                                programmesByEpgId = shell.epgWindow.programmesByEpgId,
                                sourceUrlByEpgId = shell.epgWindow.sourceUrlByEpgId,
                                lowerIdToActual = shell.epgWindow.lowerIdToActual,
                                aliasToEpgId = shell.epgWindow.aliasToEpgId,
                                epgOffsetsByUrl = prefs.epgOffsetsByUrl,
                                feedTzOffsetBySource = shell.epgWindow.feedTzOffsetBySource,
                                tzMode = prefs.tzMode,
                                minEpgMs = shell.epgWindow.minStartMs,
                                maxEpgMs = shell.epgWindow.maxStopMs,
                                matchedSearchEpgIds = shell.matchedSearchEpgIds,
                                onSearchQueryChanged = { viewModel.searchEpg(it) },
                                catchupProgress = catchupProgress,
                                reminders = reminders,
                                lockedChannelKeys = lockedChannelKeys,
                                onWatchLive = { viewModel.openChannelFullscreen(it) },
                                onPlayCatchup = { ch, info -> viewModel.playCatchup(ch, info) },
                                onToggleReminder = { ch, prog -> viewModel.toggleReminder(ch, prog) },
                                onOpenReminderManager = { viewModel.openReminderManager() },
                                onRevealDrawer = { viewModel.revealDrawer() },
                            )

                            // Drawn above, over its base section.
                            AppSection.SEARCH -> Unit

                            AppSection.SETTINGS -> SettingsScreen(
                                prefs = prefs,
                                playlists = playlists,
                                uploads = uploads,
                                manualEpgSources = manualEpg,
                                activeEpgSources = shell.activeEpgSources,
                                reminderCount = reminders.size,
                                parentalEnabled = parentalEnabled,
                                parentalConfigured = parentalConfig.pin != null,
                                xtreamTestResults = shell.xtreamTestResults,
                                lanSessionInfo = lanSessionInfo,
                                activeAccountName = activeAccount?.name,
                                continueWatchingCount = resumeEntries.size,
                                watchlistCount = vodWatchlist.size + seriesWatchlist.size,
                                holdsKeys = !shell.drawerVisible &&
                                    !shell.showParentalControls &&
                                    !shell.showChannelEditor &&
                                    !shell.showChannelHealth &&
                                    shell.liveCategoryPicker == null &&
                                    shell.parentalPrompt == null,
                                callbacks = settingsCallbacks,
                            )
                        }
                    }

                    }
                    if (searchOpen) {
                        SearchScreen(
                            query = shell.searchQuery,
                            isPreloadingCatalog = shell.isPreloadingCatalog,
                            recentSearches = searchHistory,
                            movieResults = shell.searchMovies,
                            seriesResults = shell.searchSeries,
                            channelResults = shell.searchChannels,
                            includeChannels = shell.searchIncludeChannels,
                            lockedVodIds = lockedVodIds,
                            lockedSeriesIds = lockedSeriesIds,
                            lockedChannelKeys = lockedChannelKeys,
                            onQueryChange = { viewModel.updateSearchQuery(it) },
                            onCommitQuery = { viewModel.updateSearchQuery(it, commitHistory = true) },
                            onClearHistory = { viewModel.clearSearchHistory() },
                            onOpenMovie = { viewModel.openMovieDetail(it) },
                            onOpenSeries = { viewModel.openSeriesDetail(it) },
                            onOpenChannel = { viewModel.openChannelFullscreen(it) },
                            onRevealDrawer = { viewModel.revealDrawer() },
                            onClose = { viewModel.closeSearch() },
                            returnKey = shell.searchReturnKey,
                            onRememberResult = { viewModel.rememberSearchResult(it) },
                        )
                    }

                    // Hidden Left Navigation Drawer
                    HiddenSideDrawer(
                        visible = shell.drawerVisible && !shell.isPlayerFullscreen,
                        activeSection = shell.activeSection,
                        sections = sections,
                        xtreamAccounts = playlists.filter { it.enabled && it.source == PlaylistSourceType.XTREAM },
                        selectedAccountId = prefs.selectedXtreamAccountId,
                        parentalUnlocked = parentalUnlocked,
                        onSelectSection = { viewModel.selectSection(it) },
                        onSelectAccount = { viewModel.selectXtreamAccount(it) },
                        onLockParentalNow = { viewModel.lockParentalNow() },
                        onDismissToContent = { viewModel.dismissDrawer() },
                        onBackPressedInDrawer = { viewModel.onBackInDrawer() },
                        onFocusSection = { viewModel.focusSection(it) },
                    )

                    // Modals (highest focus priority)
                    shell.liveCategoryPicker?.let { picker ->
                        LiveCategoryPickerModal(
                            accountName = picker.account.name,
                            categories = picker.categories,
                            newlyAddedIds = picker.newlyAddedIds,
                            initialFilter = picker.account.xtream?.liveCategories,
                            onSaveFilter = { filter -> viewModel.saveLiveCategoryFilter(picker.account, filter) },
                            onDismiss = { viewModel.closeLiveCategoryPicker() },
                        )
                    }

                    if (shell.showChannelHealth) {
                        ChannelHealthModal(
                            channels = channels,
                            records = healthRecords,
                            summary = shell.healthSummary,
                            isRunning = shell.isHealthScanning,
                            onStartScan = { viewModel.startChannelHealthScan() },
                            onCancelScan = { viewModel.cancelChannelHealthScan() },
                            onHideUnavailable = { viewModel.hideUnavailableChannels() },
                            onClearHealth = { viewModel.clearChannelHealth() },
                            onDismiss = { viewModel.closeChannelHealth() },
                        )
                    }

                    if (shell.showDeviceSetupQr) {
                        DeviceSetupQrModal(
                            sessionInfo = lanSessionInfo,
                            onDismiss = { viewModel.closeDeviceSetupQr() },
                        )
                    }

                    ReminderPromptModal(
                        reminder = shell.activeReminderPrompt,
                        onTuneNow = { viewModel.answerReminderPrompt(it, tuneNow = true) },
                        onDismiss = { viewModel.answerReminderPrompt(it, tuneNow = false) },
                    )

                    shell.parentalPrompt?.let { prompt ->
                        ParentalPinPromptModal(
                            title = prompt.title,
                            subtitle = prompt.subtitle,
                            errorMessage = prompt.errorMessage,
                            blockedUntilMs = parentalThrottle.blockedUntil,
                            onSubmitPin = { pin -> viewModel.submitParentalPin(pin) },
                            onDismiss = { viewModel.dismissParentalPrompt() },
                        )
                    }

                    NumberEntryOverlay(
                        digits = shell.numberEntryDigits,
                        modifier = Modifier
                            .align(Alignment.TopEnd)
                            .padding(32.dp),
                    )

                    ToastBanner(
                        message = shell.toastMessage,
                        modifier = Modifier
                            .align(Alignment.BottomCenter)
                            .padding(bottom = 36.dp),
                    )
                }
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        handleLaunchIntent(intent)
    }

    private fun handleLaunchIntent(intent: Intent?) {
        val channelKey = intent?.getStringExtra(EXTRA_REMINDER_CHANNEL_KEY)
        if (!channelKey.isNullOrBlank()) {
            viewModel.handleReminderDeepLink(channelKey)
            return
        }
        val watchNext = WatchNextPublisher.parseResumeUri(intent?.data)
        if (watchNext != null) {
            viewModel.handleWatchNextDeepLink(watchNext.first, watchNext.second, watchNext.third)
        }
    }

    private fun applyPreferredDisplayRefreshRate(active: Boolean, videoFps: Float) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.R) return
        val disp = display ?: return
        val attrs = window.attributes
        if (!active || videoFps <= 1f) {
            if (attrs.preferredDisplayModeId != 0) {
                attrs.preferredDisplayModeId = 0
                window.attributes = attrs
            }
            return
        }
        val currentMode = disp.mode
        // Match exact rate or integer 2x multiple (e.g., 24->24/48, 25->50, 29.97->59.94) at current resolution
        val bestMode = disp.supportedModes
            .filter { it.physicalWidth == currentMode.physicalWidth && it.physicalHeight == currentMode.physicalHeight }
            .minByOrNull { mode ->
                val direct = abs(mode.refreshRate - videoFps)
                val doubled = abs(mode.refreshRate - videoFps * 2f)
                minOf(direct, doubled)
            }
        if (bestMode != null && attrs.preferredDisplayModeId != bestMode.modeId) {
            val delta = minOf(abs(bestMode.refreshRate - videoFps), abs(bestMode.refreshRate - videoFps * 2f))
            if (delta <= 0.15f) {
                attrs.preferredDisplayModeId = bestMode.modeId
                window.attributes = attrs
            }
        }
    }

    override fun onDestroy() {
        if (isFinishing) {
            viewModel.playerSession.release()
        }
        super.onDestroy()
    }
}
