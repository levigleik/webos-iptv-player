package com.lennylxx.iptv.tv

import androidx.lifecycle.DefaultLifecycleObserver
import androidx.lifecycle.LifecycleOwner
import androidx.lifecycle.ProcessLifecycleOwner
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.lennylxx.iptv.tv.core.database.EpgWindowData
import com.lennylxx.iptv.tv.core.database.IptvDataRepository
import com.lennylxx.iptv.tv.core.database.cache.CacheMetadataEntity
import com.lennylxx.iptv.tv.core.database.cache.TmdbCacheEntity
import com.lennylxx.iptv.tv.core.database.prefs.PreferencesStore
import com.lennylxx.iptv.tv.core.domain.CatchupUrlBuilder
import com.lennylxx.iptv.tv.core.domain.ChannelCustomizationEngine
import com.lennylxx.iptv.tv.core.domain.ChannelIdentity
import com.lennylxx.iptv.tv.core.domain.EpisodeCredits
import com.lennylxx.iptv.tv.core.domain.MovieVersions
import com.lennylxx.iptv.tv.core.domain.StartSection
import com.lennylxx.iptv.tv.core.domain.ParentalControlEngine
import com.lennylxx.iptv.tv.core.domain.ParentalPinCrypto
import com.lennylxx.iptv.tv.core.domain.RelatedTitles
import com.lennylxx.iptv.tv.core.domain.SubtitleSearchDomain
import com.lennylxx.iptv.tv.core.domain.TextSearch
import com.lennylxx.iptv.tv.core.domain.VodQueueBuilder
import com.lennylxx.iptv.tv.core.domain.XtreamUrlBuilder
import com.lennylxx.iptv.tv.core.i18n.LocaleManager
import com.lennylxx.iptv.tv.core.lanserver.LanOnlineSubtitlesSummary
import com.lennylxx.iptv.tv.core.lanserver.LanPlaylistSummary
import com.lennylxx.iptv.tv.core.lanserver.LanServerSessionInfo
import com.lennylxx.iptv.tv.core.lanserver.LanSetupAction
import com.lennylxx.iptv.tv.core.lanserver.LanSetupServer
import com.lennylxx.iptv.tv.core.lanserver.LanSetupState
import com.lennylxx.iptv.tv.core.lanserver.LanUploadEvent
import com.lennylxx.iptv.tv.core.lanserver.LanUploadedSummary
import com.lennylxx.iptv.tv.core.lanserver.LanXtreamSummary
import com.lennylxx.iptv.tv.core.model.AppConfig
import com.lennylxx.iptv.tv.core.model.AppPreferences
import com.lennylxx.iptv.tv.core.model.AppSection
import com.lennylxx.iptv.tv.core.model.AspectRatioMode
import com.lennylxx.iptv.tv.core.model.BuiltinChannelGroup
import com.lennylxx.iptv.tv.core.model.CatalogMark
import com.lennylxx.iptv.tv.core.model.CatalogMarkKind
import com.lennylxx.iptv.tv.core.model.CatalogSortPreference
import com.lennylxx.iptv.tv.core.model.CatchupInfo
import com.lennylxx.iptv.tv.core.model.CatchupProgressEntry
import com.lennylxx.iptv.tv.core.model.Channel
import com.lennylxx.iptv.tv.core.model.ChannelCustomization
import com.lennylxx.iptv.tv.core.model.ChannelCycleMode
import com.lennylxx.iptv.tv.core.model.ChannelHealthRecord
import com.lennylxx.iptv.tv.core.model.ChannelHealthStatus
import com.lennylxx.iptv.tv.core.model.ChannelOverride
import com.lennylxx.iptv.tv.core.model.ChannelScope
import com.lennylxx.iptv.tv.core.model.EpgSource
import com.lennylxx.iptv.tv.core.model.Episode
import com.lennylxx.iptv.tv.core.model.LiveCategoryInfo
import com.lennylxx.iptv.tv.core.model.ManualEpgSource
import com.lennylxx.iptv.tv.core.model.OnlineSubtitleResult
import com.lennylxx.iptv.tv.core.model.ParentalConcealMode
import com.lennylxx.iptv.tv.core.model.ParentalControlConfig
import com.lennylxx.iptv.tv.core.model.ParentalPinThrottle
import com.lennylxx.iptv.tv.core.model.ParentalUnlockDuration
import com.lennylxx.iptv.tv.core.model.PickedOnlineSub
import com.lennylxx.iptv.tv.core.model.PlaylistEntry
import com.lennylxx.iptv.tv.core.model.PlaylistSourceType
import com.lennylxx.iptv.tv.core.model.PlaylistTab
import com.lennylxx.iptv.tv.core.model.Programme
import com.lennylxx.iptv.tv.core.model.Reminder
import com.lennylxx.iptv.tv.core.model.ResumeEntry
import com.lennylxx.iptv.tv.core.model.ResumeKind
import com.lennylxx.iptv.tv.core.model.SeriesCategory
import com.lennylxx.iptv.tv.core.model.SeriesInfo
import com.lennylxx.iptv.tv.core.model.SeriesItem
import com.lennylxx.iptv.tv.core.model.SearchMeta
import com.lennylxx.iptv.tv.core.model.SidecarSubtitle
import com.lennylxx.iptv.tv.core.model.SubtitleFormat
import com.lennylxx.iptv.tv.core.model.SubtitleQuery
import com.lennylxx.iptv.tv.core.model.TmdbCastMember
import com.lennylxx.iptv.tv.core.model.UploadedPlaylistMeta
import com.lennylxx.iptv.tv.core.model.VodCategory
import com.lennylxx.iptv.tv.core.model.VodInfo
import com.lennylxx.iptv.tv.core.model.VodItem
import com.lennylxx.iptv.tv.core.model.VodQueueItem
import com.lennylxx.iptv.tv.core.model.WatchlistEntry
import com.lennylxx.iptv.tv.core.model.WatchlistKind
import com.lennylxx.iptv.tv.core.model.WatchlistOwner
import com.lennylxx.iptv.tv.core.model.XtreamCredentials
import com.lennylxx.iptv.tv.core.model.XtreamLiveCategoryFilter
import com.lennylxx.iptv.tv.core.model.XtreamLiveCategorySnapshot
import com.lennylxx.iptv.tv.core.model.XtreamLiveOutputPreference
import com.lennylxx.iptv.tv.core.network.ChannelHealthChecker
import com.lennylxx.iptv.tv.core.network.ChannelHealthSummary
import com.lennylxx.iptv.tv.core.network.EpgLoader
import com.lennylxx.iptv.tv.core.network.OnlineSubtitleClient
import com.lennylxx.iptv.tv.core.network.PlaylistLoader
import com.lennylxx.iptv.tv.core.domain.LostAccents
import com.lennylxx.iptv.tv.core.network.OmdbClient
import com.lennylxx.iptv.tv.core.network.TmdbClient
import com.lennylxx.iptv.tv.core.network.TmdbMovieDetailsResult
import com.lennylxx.iptv.tv.core.network.XtreamAccountInfo
import com.lennylxx.iptv.tv.core.network.XtreamClient
import com.lennylxx.iptv.tv.core.player.PlayerEvent
import com.lennylxx.iptv.tv.core.player.PlayerUiState
import com.lennylxx.iptv.tv.core.player.SharedPlayerSession
import com.lennylxx.iptv.tv.feature.home.HomeTabKind
import com.lennylxx.iptv.tv.feature.reminders.ReminderScheduler
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.doubleOrNull
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.put
import java.io.File
import java.io.IOException
import java.util.Locale
import java.util.UUID
import javax.inject.Inject

data class MovieDetailUiState(
    val movie: VodItem,
    val info: VodInfo? = null,
    val resolvedTmdbId: String? = null,
    val tmdbOverview: String? = null,
    val resolvedImdbId: String? = null,
    val tmdbCast: List<TmdbCastMember> = emptyList(),
    val relatedMovies: List<VodItem> = emptyList(),
    val versions: List<VodItem> = emptyList(),
    val resume: ResumeEntry? = null,
    val versionsPending: Boolean = true,
    val castLoading: Boolean = false,
    val relatedLoading: Boolean = true,
)

data class SeriesDetailUiState(
    val series: SeriesItem,
    val info: SeriesInfo? = null,
    val tmdbOverview: String? = null,
)

data class ParentalPromptState(
    val title: String,
    val subtitle: String = "",
    val errorMessage: String? = null,
    val grantSessionUnlock: Boolean = true,
    val onVerified: () -> Unit,
)

data class LiveCategoryPickerState(
    val account: PlaylistEntry,
    val categories: List<LiveCategoryInfo>,
    val newlyAddedIds: Set<String>,
)

data class AppShellState(
    val imdbRatings: Map<Triple<String, String, String>, String> = emptyMap(),
    val activeSection: AppSection = AppSection.LIVE,
    // The section Search opened over: it stays drawn, dimmed, under the box.
    val searchBaseSection: AppSection = AppSection.HOME,
    // The search result whose page is open: the search reopens on it.
    val searchReturnKey: String? = null,
    val isPlayerFullscreen: Boolean = false,
    val drawerVisible: Boolean = false,
    val showReminderManager: Boolean = false,
    val showParentalControls: Boolean = false,
    val showChannelEditor: Boolean = false,
    val showChannelHealth: Boolean = false,
    val showDeviceSetupQr: Boolean = false,
    val liveCategoryPicker: LiveCategoryPickerState? = null,
    val parentalPrompt: ParentalPromptState? = null,
    val parentalUnlockedUntilMs: Long = 0L,
    val activeReminderPrompt: Reminder? = null,
    val activeChannelScope: ChannelScope = ChannelScope(),
    val numberEntryDigits: String = "",
    val toastMessage: String? = null,
    val isRefreshingPlaylists: Boolean = false,
    val isPreloadingCatalog: Boolean = false,
    val exitRequested: Boolean = false,
    val epgWindow: EpgWindowData = EpgWindowData(),
    val matchedSearchEpgIds: Set<String>? = null,
    val activeEpgSources: List<EpgSource> = emptyList(),
    // Low-RAM Home & Catalog state (SQL-bounded, never holds 185k items in heap)
    val homeVodRails: Map<String, List<VodItem>> = emptyMap(),
    val vodCategoryCounts: Map<String, Int> = emptyMap(),
    val homeSeriesRails: Map<String, List<SeriesItem>> = emptyMap(),
    val seriesCategoryCounts: Map<String, Int> = emptyMap(),
    val selectedVodCategoryId: String = "all",
    val selectedSeriesCategoryId: String = "all",
    val activeVodItems: List<VodItem> = emptyList(),
    val activeSeriesItems: List<SeriesItem> = emptyList(),
    val movieDetail: MovieDetailUiState? = null,
    val seriesDetail: SeriesDetailUiState? = null,
    val searchQuery: String = "",
    val searchIncludeChannels: Boolean = false,
    val searchMovies: List<VodItem> = emptyList(),
    val searchSeries: List<SeriesItem> = emptyList(),
    val searchChannels: List<Channel> = emptyList(),
    val vodQueue: List<VodQueueItem> = emptyList(),
    // Episodes before the playing one, for CH−.
    val vodPrevious: List<VodQueueItem> = emptyList(),
    val upNextItem: VodQueueItem? = null,
    val activeSkipIntroSecs: Int = AppConfig.Player.SKIP_INTRO_DEFAULT_SECS,
    // Online subtitles
    val onlineSubResults: List<OnlineSubtitleResult> = emptyList(),
    val isSearchingOnlineSubs: Boolean = false,
    val onlineSubError: String? = null,
    // Channel health & Xtream diagnostics
    val healthSummary: ChannelHealthSummary = ChannelHealthSummary(),
    val isHealthScanning: Boolean = false,
    val xtreamTestResults: Map<String, XtreamAccountInfo?> = emptyMap(),
)

@OptIn(kotlinx.coroutines.ExperimentalCoroutinesApi::class)
@HiltViewModel
class AppViewModel @Inject constructor(
    private val preferencesStore: PreferencesStore,
    private val repository: IptvDataRepository,
    private val playlistLoader: PlaylistLoader,
    private val epgLoader: EpgLoader,
    private val xtreamClient: XtreamClient,
    private val tmdbClient: TmdbClient,
    private val omdbClient: OmdbClient,
    private val onlineSubtitleClient: OnlineSubtitleClient,
    private val channelHealthChecker: ChannelHealthChecker,
    private val lanSetupServer: LanSetupServer,
    private val reminderScheduler: ReminderScheduler,
    private val catalogRefreshScheduler: CatalogRefreshScheduler,
    private val watchNextPublisher: WatchNextPublisher,
    val playerSession: SharedPlayerSession,
) : ViewModel() {

    private val json = Json { ignoreUnknownKeys = true }

    val preferences: StateFlow<AppPreferences> = preferencesStore.preferences
        .stateIn(viewModelScope, SharingStarted.Eagerly, AppPreferences())

    val channelCustomization: StateFlow<ChannelCustomization> = preferencesStore.channelCustomization
        .stateIn(viewModelScope, SharingStarted.Eagerly, ChannelCustomization())

    val parentalConfig: StateFlow<ParentalControlConfig> = preferencesStore.parentalControl
        .stateIn(viewModelScope, SharingStarted.Eagerly, ParentalControlConfig())

    val parentalThrottle: StateFlow<ParentalPinThrottle> = preferencesStore.parentalThrottle
        .stateIn(viewModelScope, SharingStarted.Eagerly, ParentalPinThrottle())

    val playlists: StateFlow<List<PlaylistEntry>> = repository.observePlaylists()
        .stateIn(viewModelScope, SharingStarted.Eagerly, emptyList())

    val uploadedPlaylists: StateFlow<List<UploadedPlaylistMeta>> = repository.observeUploadedPlaylists()
        .stateIn(viewModelScope, SharingStarted.Eagerly, emptyList())

    val manualEpgSources: StateFlow<List<ManualEpgSource>> = repository.observeManualEpgSources()
        .stateIn(viewModelScope, SharingStarted.Eagerly, emptyList())

    val rawChannels: StateFlow<List<Channel>> = preferences
        .map { it.hideArabic }
        .distinctUntilChanged()
        .flatMapLatest { hideArabic -> repository.observeCachedChannels(hideArabic = hideArabic) }
        .stateIn(viewModelScope, SharingStarted.Eagerly, emptyList())

    val channelHealthRecords: StateFlow<Map<String, ChannelHealthRecord>> = repository.observeChannelHealth()
        .stateIn(viewModelScope, SharingStarted.Eagerly, emptyMap())

    val lanSessionInfo: StateFlow<LanServerSessionInfo?> = lanSetupServer.sessionInfo

    val favoriteKeys: StateFlow<Set<String>> = repository.observeFavoriteKeys()
        .stateIn(viewModelScope, SharingStarted.Eagerly, emptySet())

    val recentlyWatchedKeys: StateFlow<List<String>> = repository.observeRecentlyWatchedKeys()
        .stateIn(viewModelScope, SharingStarted.Eagerly, emptyList())

    val catchupProgress: StateFlow<List<CatchupProgressEntry>> = repository.observeCatchupProgress()
        .stateIn(viewModelScope, SharingStarted.Eagerly, emptyList())

    val reminders: StateFlow<List<Reminder>> = repository.observeReminders()
        .stateIn(viewModelScope, SharingStarted.Eagerly, emptyList())

    val searchHistory: StateFlow<List<String>> = repository.observeSearchHistory()
        .stateIn(viewModelScope, SharingStarted.Eagerly, emptyList())

    val activeXtreamAccount: StateFlow<PlaylistEntry?> = combine(playlists, preferences) { lists, prefs ->
        val xtream = lists.filter { it.enabled && it.source == PlaylistSourceType.XTREAM && it.xtream != null }
        xtream.firstOrNull { it.id == prefs.selectedXtreamAccountId } ?: xtream.firstOrNull()
    }.stateIn(viewModelScope, SharingStarted.Eagerly, null)

    val vodCategories: StateFlow<List<VodCategory>> = combine(activeXtreamAccount, preferences.map { it.hideArabic }.distinctUntilChanged()) { acc, hide -> acc to hide }
        .flatMapLatest { (acc, hideArabic) ->
            if (acc == null) flowOf(emptyList()) else repository.observeVodCategories(acc.id, hideArabic)
        }
        .stateIn(viewModelScope, SharingStarted.Eagerly, emptyList())

    val seriesCategories: StateFlow<List<SeriesCategory>> = combine(activeXtreamAccount, preferences.map { it.hideArabic }.distinctUntilChanged()) { acc, hide -> acc to hide }
        .flatMapLatest { (acc, hideArabic) ->
            if (acc == null) flowOf(emptyList()) else repository.observeSeriesCategories(acc.id, hideArabic)
        }
        .stateIn(viewModelScope, SharingStarted.Eagerly, emptyList())

    val resumeEntries: StateFlow<List<ResumeEntry>> = activeXtreamAccount
        .flatMapLatest { acc -> if (acc == null) flowOf(emptyList()) else repository.observeResume(acc.id) }
        .stateIn(viewModelScope, SharingStarted.Eagerly, emptyList())

    val vodWatchlist: StateFlow<List<WatchlistEntry>> = activeXtreamAccount
        .flatMapLatest { acc -> if (acc == null) flowOf(emptyList()) else repository.observeWatchlist(acc.id, WatchlistKind.VOD) }
        .stateIn(viewModelScope, SharingStarted.Eagerly, emptyList())

    val seriesWatchlist: StateFlow<List<WatchlistEntry>> = activeXtreamAccount
        .flatMapLatest { acc -> if (acc == null) flowOf(emptyList()) else repository.observeWatchlist(acc.id, WatchlistKind.SERIES) }
        .stateIn(viewModelScope, SharingStarted.Eagerly, emptyList())

    val catalogMarks: StateFlow<List<CatalogMark>> = activeXtreamAccount
        .flatMapLatest { acc -> if (acc == null) flowOf(emptyList()) else repository.observeCatalogMarks(acc.id) }
        .stateIn(viewModelScope, SharingStarted.Eagerly, emptyList())

    val playerState: StateFlow<PlayerUiState> = playerSession.state

    private val _shell = MutableStateFlow(AppShellState())
    val shell: StateFlow<AppShellState> = _shell.asStateFlow()

    private val catalogRevision = MutableStateFlow(0L)

    val channels: StateFlow<List<Channel>> = combine(
        rawChannels,
        channelCustomization,
        preferences.map { it.showHiddenChannels }.distinctUntilChanged(),
        parentalConfig,
        shell.map { it.parentalUnlockedUntilMs }.distinctUntilChanged(),
    ) { raw, cust, showHidden, pCfg, unlockedUntil ->
        val customized = ChannelCustomizationEngine.applyCustomization(raw, cust, showHidden)
        val unlocked = isParentalSessionUnlocked(pCfg, unlockedUntil)
        if (ParentalControlEngine.isConcealing(pCfg, unlocked)) {
            customized.filterNot { ch ->
                ParentalControlEngine.isConcealed(pCfg, ParentalControlEngine.liveRequest(ch), unlocked)
            }
        } else {
            customized
        }
    }.stateIn(viewModelScope, SharingStarted.Eagerly, emptyList())

    val lockedChannelKeys: StateFlow<Set<String>> = combine(
        channels,
        parentalConfig,
        shell.map { it.parentalUnlockedUntilMs }.distinctUntilChanged(),
    ) { list, pCfg, unlockedUntil ->
        if (!ParentalControlEngine.isEnabled(pCfg)) return@combine emptySet()
        val unlocked = isParentalSessionUnlocked(pCfg, unlockedUntil)
        if (unlocked) return@combine emptySet()
        list.mapNotNull { ch ->
            val dec = ParentalControlEngine.decision(pCfg, ParentalControlEngine.liveRequest(ch), unlocked)
            if (!dec.allowed) ChannelIdentity.channelKey(ch) else null
        }.toSet()
    }.stateIn(viewModelScope, SharingStarted.Eagerly, emptySet())

    val visibleSections: StateFlow<List<AppSection>> = combine(preferences, playlists) { prefs, lists ->
        val hasXtream = lists.any { it.enabled && it.source == PlaylistSourceType.XTREAM }
        val ordered = AppSection.orderSections(prefs.tabOrder)
            .filter { sec ->
                if (!hasXtream && sec.xtreamOnly) return@filter false
                if (!prefs.showGuideTab && sec == AppSection.EPG) return@filter false
                true
            }
        if (hasXtream) listOf(AppSection.SEARCH) + ordered else ordered
    }.stateIn(viewModelScope, SharingStarted.Eagerly, listOf(AppSection.LIVE, AppSection.EPG, AppSection.SETTINGS))

    val playlistTabs: StateFlow<List<PlaylistTab>> = playlists.map { lists ->
        lists.filter { it.enabled }.map { PlaylistTab(it.id, it.name) }
    }.stateIn(viewModelScope, SharingStarted.Eagerly, emptyList())

    private var toastJob: Job? = null
    private var numberEntryJob: Job? = null
    private var liveWatchConfirmJob: Job? = null
    private var catalogPreloadJob: Job? = null
    private var searchJob: Job? = null
    private val pendingImdbRatings = mutableSetOf<Triple<String, String, String>>()
    private var epgSearchJob: Job? = null
    private var healthScanJob: Job? = null
    private var lanCollectorJob: Job? = null
    private var lastDrawerBackMs: Long = 0L
    private var didAutoPlay = false
    private var discoveredEpgByPlaylist: Map<String, List<String>> = emptyMap()
    private var pendingDeepLinkChannelKey: String? = null
    private var pendingWatchNextResume: Triple<String, ResumeKind, String>? = null
    private var lastPlaylistsSnapshot: List<PlaylistEntry> = emptyList()
    private val onlineSubtitleTextCache = LinkedHashMap<String, Pair<String, SubtitleFormat>>()

    private val processLifecycleObserver = object : DefaultLifecycleObserver {
        override fun onStop(owner: LifecycleOwner) {
            if (parentalConfig.value.unlockDuration == ParentalUnlockDuration.UNTIL_BACKGROUNDED &&
                _shell.value.parentalUnlockedUntilMs > 0L
            ) {
                lockParentalNow()
            }
            // The app may never come back: Home or power-off keeps the place too.
            if (_shell.value.isPlayerFullscreen) viewModelScope.launch { flushPlaybackProgress(forceFinished = false) }
        }
    }

    init {
        runCatching { ProcessLifecycleOwner.get().lifecycle.addObserver(processLifecycleObserver) }

        viewModelScope.launch {
            preferencesStore.imdbRatings.collect { ratings -> _shell.update { it.copy(imdbRatings = ratings) } }
        }

        viewModelScope.launch {
            val prefs = preferencesStore.getPreferences()
            LocaleManager.applyLocale(prefs.localePreference)
            playerSession.setAutoFrameRateMode(prefs.autoFrameRateMode)
            catalogRefreshScheduler.schedule(
                minOf(
                    prefs.playlistRefreshIntervalHours,
                    prefs.epgRefreshIntervalHours,
                    prefs.xtreamCatalogRefreshIntervalHours,
                ),
            )
            bootstrapChannelsAndAutoPlay(prefs)
            loadCachedEpgWindow()
            scheduleCatalogPreload()
        }

        // Observe player events (auto-advance, playback end, passive channel health)
        viewModelScope.launch {
            playerSession.events.collect { event ->
                when (event) {
                    PlayerEvent.AdvanceNextChannel -> stepChannel(1)
                    PlayerEvent.PlaybackEnded -> onPlaybackEnded()
                    is PlayerEvent.PlaybackHealthy -> recordPassiveHealth(event.channel, healthy = true, latencyMs = event.latencyMs)
                    is PlayerEvent.PlaybackFailed -> recordPassiveHealth(event.channel, healthy = false, error = event.reason)
                    is PlayerEvent.Toast -> showToast(event.message)
                }
            }
        }

        // Keep Auto Frame Rate mode synced to ExoPlayer
        viewModelScope.launch {
            preferences.map { it.autoFrameRateMode }.distinctUntilChanged().collect { mode ->
                playerSession.setAutoFrameRateMode(mode)
            }
        }

        // Sync Continue Watching to Android TV native Watch Next row
        viewModelScope.launch {
            combine(resumeEntries, preferences.map { it.watchNextEnabled }.distinctUntilChanged()) { entries, enabled ->
                entries to enabled
            }.collect { (entries, enabled) ->
                watchNextPublisher.sync(entries, enabled)
            }
        }

        // Resolve cold-start Reminder deep link once channels finish loading
        viewModelScope.launch {
            channels.collect { list ->
                val pending = pendingDeepLinkChannelKey
                if (pending != null && list.isNotEmpty()) {
                    val target = list.firstOrNull { ChannelIdentity.channelKey(it) == pending }
                    if (target != null) {
                        pendingDeepLinkChannelKey = null
                        openChannelFullscreen(target)
                    }
                }
            }
        }

        // Resolve cold-start Watch Next deep link once playlists load
        viewModelScope.launch {
            playlists.collect { lists ->
                if (lastPlaylistsSnapshot.isNotEmpty()) {
                    val updated = ParentalControlEngine.reviewChangedSources(parentalConfig.value, lastPlaylistsSnapshot, lists)
                    if (updated != parentalConfig.value) {
                        preferencesStore.setParentalControl(updated)
                    }
                }
                lastPlaylistsSnapshot = lists

                val pending = pendingWatchNextResume
                if (pending != null && lists.isNotEmpty()) {
                    val (accId, kind, itemId) = pending
                    val entry = repository.getResume(accId, kind, itemId)
                    if (entry != null) {
                        pendingWatchNextResume = null
                        preferencesStore.updatePreferences { it.copy(selectedXtreamAccountId = accId) }
                        resumeContinueEntry(entry)
                    }
                }
            }
        }

        // Low-RAM Home Rails + Category counts loader (runs off main thread, bounded to top 15 categories x 25 items)
        viewModelScope.launch {
            combine(
                activeXtreamAccount,
                vodCategories,
                seriesCategories,
                preferences.map { it.hideArabic }.distinctUntilChanged(),
                catalogRevision,
            ) { acc, vCats, sCats, hideArabic, _ ->
                Tuple5(acc, vCats, sCats, hideArabic, Unit)
            }.collect { (acc, vCats, sCats, hideArabic, _) ->
                if (acc == null) {
                    _shell.update {
                        it.copy(
                            homeVodRails = emptyMap(),
                            vodCategoryCounts = emptyMap(),
                            homeSeriesRails = emptyMap(),
                            seriesCategoryCounts = emptyMap(),
                        )
                    }
                    return@collect
                }
                val (vCounts, vRails, sCounts, sRails) = withContext(Dispatchers.IO) {
                    val vc = repository.getVodCategoryCounts(acc.id, hideArabic)
                    val vr = linkedMapOf<String, List<VodItem>>()
                    for (cat in vCats.take(HOME_MAX_CATEGORY_RAILS)) {
                        val items = repository.getVodByCategory(acc.id, cat.id, hideArabic, limit = HOME_RAIL_ITEMS)
                        if (items.isNotEmpty()) vr[cat.id] = items
                    }
                    val sc = repository.getSeriesCategoryCounts(acc.id, hideArabic)
                    val sr = linkedMapOf<String, List<SeriesItem>>()
                    for (cat in sCats.take(HOME_MAX_CATEGORY_RAILS)) {
                        val items = repository.getSeriesByCategory(acc.id, cat.id, hideArabic, limit = HOME_RAIL_ITEMS)
                        if (items.isNotEmpty()) sr[cat.id] = items
                    }
                    Quad(vc, vr, sc, sr)
                }
                _shell.update {
                    it.copy(
                        vodCategoryCounts = vCounts,
                        homeVodRails = vRails,
                        seriesCategoryCounts = sCounts,
                        homeSeriesRails = sRails,
                    )
                }
            }
        }

        // Low-RAM active VOD category grid loader
        viewModelScope.launch {
            combine(
                activeXtreamAccount,
                shell.map { it.selectedVodCategoryId }.distinctUntilChanged(),
                preferences.map { it.hideArabic }.distinctUntilChanged(),
                vodWatchlist,
                catalogRevision,
            ) { acc, catId, hideArabic, wl, _ ->
                Tuple5(acc, catId, hideArabic, wl, Unit)
            }.collect { (acc, catId, hideArabic, wl, _) ->
                if (acc == null) {
                    _shell.update { it.copy(activeVodItems = emptyList()) }
                    return@collect
                }
                val items = withContext(Dispatchers.IO) {
                    when (catId) {
                        "all" -> repository.getVodPage(acc.id, hideArabic, limit = 500, offset = 0)
                        "watchlist" -> {
                            val ids = wl.map { it.itemId }
                            val fromCache = repository.getVodByStreamIds(acc.id, ids).associateBy { it.streamId }
                            wl.map { e ->
                                fromCache[e.itemId] ?: VodItem(
                                    accountId = acc.id,
                                    streamId = e.itemId,
                                    name = e.name,
                                    poster = e.poster,
                                    rating = e.rating,
                                    categoryId = e.categoryId,
                                    containerExtension = e.containerExtension ?: "mp4",
                                )
                            }
                        }
                        else -> repository.getVodByCategory(acc.id, catId, hideArabic, limit = 2500)
                    }
                }
                _shell.update { it.copy(activeVodItems = items) }
            }
        }

        // Low-RAM active Series category grid loader
        viewModelScope.launch {
            combine(
                activeXtreamAccount,
                shell.map { it.selectedSeriesCategoryId }.distinctUntilChanged(),
                preferences.map { it.hideArabic }.distinctUntilChanged(),
                seriesWatchlist,
                catalogRevision,
            ) { acc, catId, hideArabic, wl, _ ->
                Tuple5(acc, catId, hideArabic, wl, Unit)
            }.collect { (acc, catId, hideArabic, wl, _) ->
                if (acc == null) {
                    _shell.update { it.copy(activeSeriesItems = emptyList()) }
                    return@collect
                }
                val items = withContext(Dispatchers.IO) {
                    when (catId) {
                        "all" -> repository.getSeriesPage(acc.id, hideArabic, limit = 500, offset = 0)
                        "watchlist" -> {
                            val ids = wl.map { it.itemId }
                            val fromCache = repository.getSeriesByIds(acc.id, ids).associateBy { it.seriesId }
                            wl.map { e ->
                                fromCache[e.itemId] ?: SeriesItem(
                                    accountId = acc.id,
                                    seriesId = e.itemId,
                                    name = e.name,
                                    poster = e.poster,
                                    rating = e.rating,
                                    categoryId = e.categoryId,
                                )
                            }
                        }
                        else -> repository.getSeriesByCategory(acc.id, catId, hideArabic, limit = 2500)
                    }
                }
                _shell.update { it.copy(activeSeriesItems = items) }
            }
        }

        startReminderScanner()
        startProgressCheckpointer()
    }

    override fun onCleared() {
        runCatching { ProcessLifecycleOwner.get().lifecycle.removeObserver(processLifecycleObserver) }
        lanSetupServer.stop()
        super.onCleared()
    }

    private suspend fun bootstrapChannelsAndAutoPlay(prefs: AppPreferences) {
        // As on webOS, an Xtream account starts on Home, which a resumed channel would cover.
        if (StartSection.coldStartsOnHome(repository.getPlaylists())) {
            didAutoPlay = true
            _shell.update { it.copy(activeSection = AppSection.HOME) }
        }
        val cached = repository.getCachedChannels(prefs.hideArabic)
        val cust = preferencesStore.getChannelCustomization()
        val customized = ChannelCustomizationEngine.applyCustomization(cached, cust, prefs.showHiddenChannels)
        if (customized.isNotEmpty() && prefs.autoPlay && !didAutoPlay) {
            didAutoPlay = true
            val last = preferencesStore.getLastChannel()
            val idx = if (last != null) ChannelIdentity.resolveLastChannelIndex(last, customized) else 0
            val target = customized.getOrNull(idx ?: 0)
            if (target != null && !isChannelBlockedByParental(target)) {
                openChannelFullscreen(target, ChannelScope())
            }
        }
        if (repository.getPlaylists().any { it.enabled }) {
            refreshPlaylists()
        }
    }

    // --- Parental Controls (T5.4) ---
    fun isParentalSessionUnlocked(
        cfg: ParentalControlConfig = parentalConfig.value,
        unlockedUntilMs: Long = _shell.value.parentalUnlockedUntilMs,
    ): Boolean {
        if (!ParentalControlEngine.isEnabled(cfg)) return true
        return unlockedUntilMs > System.currentTimeMillis()
    }

    fun lockParentalNow() {
        _shell.update { it.copy(parentalUnlockedUntilMs = 0L) }
        showToast("Parental lock engaged")
    }

    private fun isChannelBlockedByParental(channel: Channel): Boolean {
        val cfg = parentalConfig.value
        val unlocked = isParentalSessionUnlocked(cfg)
        return !ParentalControlEngine.decision(cfg, ParentalControlEngine.liveRequest(channel), unlocked).allowed
    }

    private fun withParentalGate(
        title: String,
        allowed: Boolean,
        grantSessionUnlock: Boolean = true,
        action: () -> Unit,
    ) {
        if (allowed) {
            action()
            return
        }
        _shell.update {
            it.copy(
                parentalPrompt = ParentalPromptState(
                    title = title,
                    subtitle = "Enter Parental PIN",
                    grantSessionUnlock = grantSessionUnlock,
                    onVerified = action,
                ),
            )
        }
    }

    fun submitParentalPin(pin: String) {
        val prompt = _shell.value.parentalPrompt ?: return
        val cfg = parentalConfig.value
        val pinRec = cfg.pin
        if (pinRec == null) {
            _shell.update { it.copy(parentalPrompt = null) }
            prompt.onVerified()
            return
        }
        viewModelScope.launch {
            val outcome = ParentalControlEngine.verifyWithThrottle(pin, pinRec, parentalThrottle.value)
            preferencesStore.setParentalThrottle(outcome.nextThrottle)
            if (outcome.accepted) {
                val expiry = if (prompt.grantSessionUnlock) {
                    ParentalControlEngine.unlockExpiryMs(cfg.unlockDuration)
                } else {
                    _shell.value.parentalUnlockedUntilMs
                }
                _shell.update {
                    it.copy(
                        parentalPrompt = null,
                        parentalUnlockedUntilMs = maxOf(it.parentalUnlockedUntilMs, expiry),
                    )
                }
                prompt.onVerified()
            } else {
                val msg = if (outcome.blockedForMs > 0L) {
                    "Too many incorrect attempts"
                } else {
                    "Incorrect PIN"
                }
                _shell.update { st ->
                    st.copy(parentalPrompt = st.parentalPrompt?.copy(errorMessage = msg))
                }
            }
        }
    }

    fun dismissParentalPrompt() = _shell.update { it.copy(parentalPrompt = null) }

    fun openParentalControls() {
        val cfg = parentalConfig.value
        if (ParentalControlEngine.isEnabled(cfg)) {
            withParentalGate(
                title = "Parental Controls",
                allowed = false,
                grantSessionUnlock = false,
            ) {
                _shell.update { it.copy(showParentalControls = true) }
            }
        } else {
            _shell.update { it.copy(showParentalControls = true) }
        }
    }

    fun closeParentalControls() = _shell.update { it.copy(showParentalControls = false) }

    fun enableParentalWithPin(pin: String) {
        viewModelScope.launch {
            val pinRec = ParentalPinCrypto.createPin(pin)
            val allSources = ParentalControlEngine.allSourceKeys(playlists.value)
            val next = ParentalControlEngine.repairConfig(
                parentalConfig.value.copy(
                    enabled = true,
                    pin = pinRec,
                    approvedSources = allSources,
                ),
                playlists.value,
            )
            preferencesStore.setParentalControl(next)
            preferencesStore.setParentalThrottle(ParentalPinThrottle())
            showToast("Parental PIN enabled")
        }
    }

    fun changeParentalPin(pin: String) {
        viewModelScope.launch {
            val pinRec = ParentalPinCrypto.createPin(pin)
            preferencesStore.setParentalControl(parentalConfig.value.copy(pin = pinRec))
            preferencesStore.setParentalThrottle(ParentalPinThrottle())
            showToast("Parental PIN updated")
        }
    }

    fun disableParentalControls() {
        viewModelScope.launch {
            preferencesStore.setParentalControl(
                parentalConfig.value.copy(enabled = false, pin = null),
            )
            preferencesStore.setParentalThrottle(ParentalPinThrottle())
            _shell.update { it.copy(parentalUnlockedUntilMs = 0L) }
            showToast("Parental controls disabled")
        }
    }

    fun updateParentalConfig(config: ParentalControlConfig) {
        viewModelScope.launch {
            val repaired = ParentalControlEngine.repairConfig(config, playlists.value)
            preferencesStore.setParentalControl(repaired)
        }
    }

    // --- Reminder scanner & deep-links (Bug 3.7 + T6.4) ---
    private fun startReminderScanner() {
        viewModelScope.launch {
            while (isActive) {
                val now = System.currentTimeMillis()
                repository.prunePastReminders(now)
                val due = repository.getReminders().firstOrNull { !it.answered && now in it.startMs..it.stopMs }
                if (due != null && _shell.value.activeReminderPrompt == null) {
                    _shell.update { it.copy(activeReminderPrompt = due) }
                }
                delay(AppConfig.REMINDER_SCAN_INTERVAL_MS)
            }
        }
    }

    fun handleReminderDeepLink(channelKey: String) {
        val target = channels.value.firstOrNull { ChannelIdentity.channelKey(it) == channelKey }
        if (target != null) {
            pendingDeepLinkChannelKey = null
            openChannelFullscreen(target)
        } else {
            pendingDeepLinkChannelKey = channelKey
        }
    }

    fun handleWatchNextDeepLink(accountId: String, kind: ResumeKind, itemId: String) {
        viewModelScope.launch {
            val entry = repository.getResume(accountId, kind, itemId)
            if (entry != null && playlists.value.any { it.id == accountId }) {
                pendingWatchNextResume = null
                preferencesStore.updatePreferences { it.copy(selectedXtreamAccountId = accountId) }
                resumeContinueEntry(entry)
            } else {
                pendingWatchNextResume = Triple(accountId, kind, itemId)
            }
        }
    }

    fun toggleReminder(channel: Channel, programme: Programme) {
        viewModelScope.launch {
            val key = ChannelIdentity.channelKey(channel)
            val existing = reminders.value.firstOrNull { it.channelKey == key && it.startMs == programme.startMs }
            if (existing != null) {
                repository.deleteReminder(key, programme.startMs)
                reminderScheduler.cancel(key, programme.startMs)
                showToast("Reminder removed")
            } else {
                val reminder = Reminder(
                    channelKey = key,
                    channelName = channel.name,
                    playlistIds = channel.playlistIds,
                    title = programme.title,
                    startMs = programme.startMs,
                    stopMs = programme.stopMs,
                )
                repository.saveReminder(reminder)
                reminderScheduler.schedule(reminder)
                showToast("Reminder set for ${programme.title}")
            }
        }
    }

    fun deleteReminder(reminder: Reminder) {
        viewModelScope.launch {
            repository.deleteReminder(reminder.channelKey, reminder.startMs)
            reminderScheduler.cancel(reminder.channelKey, reminder.startMs)
        }
    }

    fun answerReminderPrompt(reminder: Reminder, tuneNow: Boolean) {
        _shell.update { it.copy(activeReminderPrompt = null) }
        viewModelScope.launch {
            repository.saveReminder(reminder.copy(answered = true))
            if (tuneNow) handleReminderDeepLink(reminder.channelKey)
        }
    }

    fun openReminderManager() = _shell.update { it.copy(showReminderManager = true) }
    fun closeReminderManager() = _shell.update { it.copy(showReminderManager = false) }

    // --- VOD & Catch-up Progress Checkpointing + Immediate Flush (Bug 3.4 / 4.6) ---
    private fun startProgressCheckpointer() {
        viewModelScope.launch {
            while (isActive) {
                delay(AppConfig.Player.VOD_PROGRESS_SAVE_MS)
                if (_shell.value.isPlayerFullscreen) {
                    flushPlaybackProgress(forceFinished = false, leaving = false)
                }
            }
        }
    }

    private suspend fun flushPlaybackProgress(forceFinished: Boolean, leaving: Boolean = true) {
        val ps = playerState.value
        if (ps.isLive) return
        val durSecs = ps.durationMs / 1000.0
        val posSecs = if (forceFinished && durSecs > 0.0) durSecs else ps.positionMs / 1000.0
        if (durSecs <= 0.0 && !forceFinished) return

        val vod = ps.activeVod
        val catchup = ps.activeCatchup
        val ch = ps.activeChannel

        if (vod != null) {
            val outcome = if (forceFinished) EpisodeCredits.Outcome.FINISH else EpisodeCredits.outcome(vod.kind, posSecs, durSecs, leaving)
            if (outcome == EpisodeCredits.Outcome.FINISH) {
                val next = _shell.value.let { EpisodeCredits.nextAfter(vod, it.vodPrevious, it.vodQueue) }
                repository.deleteResume(vod.accountId, vod.kind, vod.itemId)
                val markKind = if (vod.kind == ResumeKind.VOD) CatalogMarkKind.VOD else CatalogMarkKind.EPISODE
                repository.saveCatalogMark(
                    CatalogMark(vod.accountId, markKind, vod.itemId, watched = true, updatedAt = System.currentTimeMillis()),
                )
                if (vod.kind == ResumeKind.VOD) {
                    repository.removeWatchlist(vod.accountId, WatchlistKind.VOD, vod.itemId)
                }
                if (next?.watchlistOwner != null) {
                    val saved = repository.getResume(next.accountId, next.kind, next.itemId)
                    repository.saveResume(EpisodeCredits.nextPlace(next, saved, System.currentTimeMillis()))
                }
            } else if (outcome == EpisodeCredits.Outcome.SAVE && posSecs >= AppConfig.Xtream.RESUME_MIN_SECS) {
                repository.saveResume(
                    ResumeEntry(
                        accountId = vod.accountId,
                        kind = vod.kind,
                        itemId = vod.itemId,
                        name = vod.title,
                        poster = vod.poster,
                        ext = vod.url.substringAfterLast('.', "mp4").substringBefore('?'),
                        positionSecs = posSecs,
                        durationSecs = durSecs,
                        updatedAt = System.currentTimeMillis(),
                        categoryId = vod.categoryId,
                        watchlistOwner = vod.watchlistOwner,
                        season = vod.searchMeta?.season,
                        episode = vod.searchMeta?.episode,
                    ),
                )
            }
        } else if (catchup != null && ch != null) {
            val completed = forceFinished || (durSecs > 0.0 && durSecs - posSecs <= AppConfig.Catchup.FINISH_PAD_SECS)
            if (posSecs >= AppConfig.Catchup.RESUME_MIN_SECS || completed) {
                repository.saveCatchupProgress(
                    CatchupProgressEntry(
                        channelKey = ChannelIdentity.channelKey(ch),
                        progStartMs = catchup.startMs,
                        progEndMs = catchup.endMs,
                        title = catchup.title,
                        description = catchup.description,
                        icon = catchup.icon,
                        catchupId = catchup.catchupId,
                        positionSecs = posSecs,
                        durationSecs = durSecs,
                        updatedAt = System.currentTimeMillis(),
                        completed = completed,
                    ),
                )
            }
        }
    }

    private fun onPlaybackEnded() {
        viewModelScope.launch { flushPlaybackProgress(forceFinished = true) }
        val next = _shell.value.vodQueue.firstOrNull()
        if (next != null) {
            _shell.update { it.copy(upNextItem = next) }
        }
    }

    fun playNextQueuedItem() {
        val queue = _shell.value.vodQueue
        val next = queue.firstOrNull() ?: return
        val current = playerState.value.activeVod
        val previous = if (current != null && current.kind == ResumeKind.EPISODE) _shell.value.vodPrevious + current else emptyList()
        _shell.update { it.copy(upNextItem = null, vodQueue = queue.drop(1)) }
        playVodQueueItem(next, resumeSecs = 0.0, upcoming = queue.drop(1), previous = previous)
    }

    // CH+/CH− on an episode: the next or previous one, from its own saved point.
    fun stepEpisode(step: Int) {
        if (_shell.value.upNextItem != null) return
        val current = playerState.value.activeVod ?: return
        val move = VodQueueBuilder.stepEpisode(current, _shell.value.vodPrevious, _shell.value.vodQueue, step) ?: return
        viewModelScope.launch {
            flushPlaybackProgress(forceFinished = false, leaving = step > 0)
            val saved = repository.getResume(move.target.accountId, ResumeKind.EPISODE, move.target.itemId)?.positionSecs ?: 0.0
            playVodQueueItem(move.target, saved, upcoming = move.upcoming, previous = move.previous)
        }
    }

    fun dismissUpNext() = _shell.update { it.copy(upNextItem = null) }

    // --- Playlists & EPG loading (Bugs 3.1-3.3) ---
    fun refreshPlaylists() {
        viewModelScope.launch {
            _shell.update { it.copy(isRefreshingPlaylists = true) }
            val lists = repository.getPlaylists()
            val result = playlistLoader.loadAll(lists)
            discoveredEpgByPlaylist = result.discoveredEpgUrlsByPlaylist
            if (result.channels.isNotEmpty()) {
                repository.replaceCachedChannels(result.channels)
                repository.saveCacheMetadata(
                    CacheMetadataEntity(CatalogRefreshWorker.KEY_PLAYLISTS, fetchedAt = System.currentTimeMillis(), itemCount = result.channels.size),
                )
            }
            _shell.update { it.copy(isRefreshingPlaylists = false) }
            if (result.errors.isNotEmpty()) {
                showToast("Some playlists failed to load (${result.errors.size})")
            } else if (result.channels.isNotEmpty()) {
                showToast("Loaded ${result.channels.size} channels")
            }
            refreshEpg(lists)
        }
    }

    private fun refreshEpg(lists: List<PlaylistEntry>) {
        viewModelScope.launch {
            val prefs = preferences.value
            val manual = repository.getManualEpgSources()
            val sources = ChannelCustomizationEngine.buildEpgSources(
                playlists = lists,
                manualSources = manual,
                m3uDiscovered = discoveredEpgByPlaylist,
                offsetsByUrl = prefs.epgOffsetsByUrl,
                guideOffSources = prefs.guideOffSources,
            )
            _shell.update { it.copy(activeEpgSources = sources) }
            val allRaw = repository.getCachedChannels(hideArabic = false)
            val chanIds = allRaw.mapNotNull { it.id.takeIf { id -> id.isNotBlank() } }.toSet()
            val chanNames = allRaw.map { it.name.lowercase() }.toSet()
            for (src in sources) {
                runCatching {
                    val parsed = epgLoader.loadEpg(src.url, channelIds = chanIds, channelNamesLower = chanNames)
                    repository.replaceEpgForSource(src.url, parsed)
                }
            }
            loadCachedEpgWindow()
        }
    }

    private suspend fun loadCachedEpgWindow() {
        val now = System.currentTimeMillis()
        val rich = withContext(Dispatchers.IO) {
            repository.getEpgWindowRich(now - 3L * 86_400_000L, now + 4L * 86_400_000L)
        }
        val lists = repository.getPlaylists()
        val manual = repository.getManualEpgSources()
        val prefs = preferences.value
        val activeSources = ChannelCustomizationEngine.buildEpgSources(
            playlists = lists,
            manualSources = manual,
            m3uDiscovered = discoveredEpgByPlaylist,
            offsetsByUrl = prefs.epgOffsetsByUrl,
            guideOffSources = prefs.guideOffSources,
        )
        _shell.update { it.copy(epgWindow = rich, activeEpgSources = activeSources) }
    }

    fun searchEpg(query: String) {
        epgSearchJob?.cancel()
        if (query.isBlank()) {
            _shell.update { it.copy(matchedSearchEpgIds = null) }
            return
        }
        epgSearchJob = viewModelScope.launch {
            delay(180L)
            val matches = withContext(Dispatchers.IO) {
                val fromMs = System.currentTimeMillis() - 3L * 86_400_000L
                repository.searchEpgProgrammes(query, fromMs, limit = 300).map { it.first }.toSet()
            }
            _shell.update { it.copy(matchedSearchEpgIds = matches) }
        }
    }

    // --- Safe Whole-Catalog Preload (Bug 4.2 fixed) ---
    private fun scheduleCatalogPreload() {
        catalogPreloadJob?.cancel()
        catalogPreloadJob = viewModelScope.launch {
            delay(AppConfig.Xtream.SEARCH_CATALOG_PRELOAD_DELAY_MS)
            val acc = activeXtreamAccount.value ?: return@launch
            preloadAccountCatalog(acc)
        }
    }

    private suspend fun preloadAccountCatalog(account: PlaylistEntry) {
        val creds = account.xtream ?: return
        val now = System.currentTimeMillis()
        val refreshMs = preferences.value.xtreamCatalogRefreshIntervalHours * 3_600_000L

        _shell.update { it.copy(isPreloadingCatalog = true) }
        try {
            runCatching { repository.replaceVodCategories(account.id, xtreamClient.fetchVodCategories(account.url, creds)) }
            runCatching { repository.replaceSeriesCategories(account.id, xtreamClient.fetchSeriesCategories(account.url, creds)) }

            val vodKey = "vod_whole:${account.id}"
            val vodMeta = repository.getCacheMetadata(vodKey)
            val vodFresh = vodMeta != null && vodMeta.itemCount > 0 && (now - vodMeta.fetchedAt) < refreshMs
            val vodRefused = vodMeta != null && vodMeta.refusedAt > 0L && (now - vodMeta.refusedAt) < AppConfig.Xtream.WHOLE_CATALOG_RETRY_MS
            if (!vodFresh && !vodRefused) {
                runCatching {
                    var cleared = false
                    val count = xtreamClient.streamWholeVodCatalog(account.id, account.url, creds) { batch ->
                        if (batch.isNotEmpty()) {
                            if (!cleared) {
                                repository.clearVodForAccount(account.id)
                                cleared = true
                            }
                            repository.insertVodBatch(batch)
                        }
                    }
                    if (count > 0) {
                        repository.saveCacheMetadata(CacheMetadataEntity(vodKey, fetchedAt = System.currentTimeMillis(), itemCount = count))
                    } else {
                        repository.saveCacheMetadata(CacheMetadataEntity(vodKey, refusedAt = System.currentTimeMillis()))
                    }
                }.onFailure {
                    repository.saveCacheMetadata(CacheMetadataEntity(vodKey, refusedAt = System.currentTimeMillis()))
                }
            }

            val seriesKey = "series_whole:${account.id}"
            val seriesMeta = repository.getCacheMetadata(seriesKey)
            val seriesFresh = seriesMeta != null && seriesMeta.itemCount > 0 && (now - seriesMeta.fetchedAt) < refreshMs
            val seriesRefused = seriesMeta != null && seriesMeta.refusedAt > 0L && (now - seriesMeta.refusedAt) < AppConfig.Xtream.WHOLE_CATALOG_RETRY_MS
            if (!seriesFresh && !seriesRefused) {
                runCatching {
                    var cleared = false
                    val count = xtreamClient.streamWholeSeriesCatalog(account.id, account.url, creds) { batch ->
                        if (batch.isNotEmpty()) {
                            if (!cleared) {
                                repository.clearSeriesForAccount(account.id)
                                cleared = true
                            }
                            repository.insertSeriesBatch(batch)
                        }
                    }
                    if (count > 0) {
                        repository.saveCacheMetadata(CacheMetadataEntity(seriesKey, fetchedAt = System.currentTimeMillis(), itemCount = count))
                    } else {
                        repository.saveCacheMetadata(CacheMetadataEntity(seriesKey, refusedAt = System.currentTimeMillis()))
                    }
                }.onFailure {
                    repository.saveCacheMetadata(CacheMetadataEntity(seriesKey, refusedAt = System.currentTimeMillis()))
                }
            }
        } finally {
            catalogRevision.update { it + 1L }
            _shell.update { it.copy(isPreloadingCatalog = false) }
        }
    }

    // --- Catalog Detail, SQL Versions & TMDB + Local Related Fallback (Bugs 4.4–4.5) ---
    fun openMovieDetail(movie: VodItem) {
        val pCfg = parentalConfig.value
        val allowed = ParentalControlEngine.decision(pCfg, ParentalControlEngine.vodRequest(movie), isParentalSessionUnlocked(pCfg)).allowed
        withParentalGate(title = movie.name, allowed = allowed) {
            openMovieDetailUnlocked(movie)
        }
    }

    private fun openMovieDetailUnlocked(movie: VodItem) {
        _shell.update {
            it.copy(
                movieDetail = MovieDetailUiState(
                    movie = movie,
                    versions = listOf(movie),
                    castLoading = preferences.value.tmdbApiKey.isNotBlank(),
                ),
                seriesDetail = null,
            )
        }
        viewModelScope.launch {
            val acc = activeXtreamAccount.value ?: return@launch
            val creds = acc.xtream ?: return@launch
            val hideArabic = preferences.value.hideArabic

            // Find versions via bounded SQL prefix search (never scans 185k items in heap)
            val parsedMovie = MovieVersions.parseName(movie.name)
            val foldedPrefix = TextSearch.foldSearchText(parsedMovie.title).take(16)
            val versions = withContext(Dispatchers.IO) {
                val candidates = repository.getVodByNameLike(acc.id, foldedPrefix, hideArabic, limit = 40)
                MovieVersions.versionsOf(movie, candidates).map { it.item }.ifEmpty { listOf(movie) }
            }
            val resume = repository.getResume(acc.id, ResumeKind.VOD, movie.streamId)
            _shell.update { st ->
                if (st.movieDetail?.movie?.streamId != movie.streamId) st
                else st.copy(movieDetail = st.movieDetail.copy(versions = versions, versionsPending = false, resume = resume))
            }

            val info = runCatching { xtreamClient.fetchVodInfo(acc.url, creds, movie.streamId) }.getOrNull()
            _shell.update { st ->
                if (st.movieDetail?.movie?.streamId != movie.streamId) st
                else st.copy(movieDetail = st.movieDetail.copy(info = info))
            }

            val tmdbDetails = fetchMovieTmdb(movie, info)

            if (_shell.value.movieDetail?.movie == movie) loadMovieImdbRating(movie, info, tmdbDetails?.imdbId)

            // Build bounded candidate pool for RelatedTitles (works with OR without TMDB!)
            val related = withContext(Dispatchers.IO) {
                val tmdbPickIds = tmdbDetails?.relatedPicks.orEmpty().map { it.tmdbId.toString() }.filter { it.isNotBlank() }
                val byTmdb = repository.getVodByTmdbIds(acc.id, tmdbPickIds, hideArabic)
                val byCat = repository.getVodByCategory(acc.id, movie.categoryId, hideArabic, limit = 250)
                val pool = (byTmdb + byCat).distinctBy { it.streamId }
                RelatedTitles.matchCatalog(
                    targetStreamId = movie.streamId,
                    picks = tmdbDetails?.relatedPicks.orEmpty(),
                    catalog = pool,
                    target = movie.copy(genre = info?.genre?.ifBlank { movie.genre } ?: movie.genre),
                )
            }
            _shell.update { st ->
                val detail = st.movieDetail
                if (detail == null || (detail.movie != movie && movie !in detail.versions)) st
                else st.copy(
                    movieDetail = detail.copy(
                        resolvedTmdbId = detail.resolvedTmdbId ?: SubtitleSearchDomain.normalizeNumericId(tmdbDetails?.tmdbId),
                        tmdbOverview = detail.tmdbOverview ?: tmdbDetails?.overview?.takeIf { it.isNotBlank() },
                        resolvedImdbId = detail.resolvedImdbId ?: tmdbDetails?.imdbId,
                        tmdbCast = detail.tmdbCast.ifEmpty { tmdbDetails?.cast.orEmpty() },
                        castLoading = false,
                        relatedMovies = related,
                        relatedLoading = false,
                    ),
                )
            }
        }
    }

    // Picking another copy swaps the page's movie; cast and "More like this" stay.
    fun switchMovieVersion(version: VodItem) {
        val current = _shell.value.movieDetail ?: return
        if (current.movie.streamId == version.streamId) return
        _shell.update { it.copy(movieDetail = current.copy(movie = version, info = null, resume = null)) }
        viewModelScope.launch {
            val acc = activeXtreamAccount.value ?: return@launch
            val creds = acc.xtream ?: return@launch
            val resume = repository.getResume(acc.id, ResumeKind.VOD, version.streamId)
            val info = runCatching { xtreamClient.fetchVodInfo(acc.url, creds, version.streamId) }.getOrNull()
            _shell.update { st ->
                if (st.movieDetail?.movie?.streamId != version.streamId) st
                else st.copy(movieDetail = st.movieDetail.copy(info = info, resume = resume))
            }
            val needsOverview = LostAccents.needsOverview(info?.plot) && current.tmdbOverview.isNullOrBlank()
            val needsImdbId = preferences.value.omdbApiKey.isNotBlank() &&
                info?.imdbId.isNullOrBlank() && current.resolvedImdbId.isNullOrBlank()
            if (_shell.value.movieDetail?.movie != version) return@launch
            val tmdb = if (needsOverview || needsImdbId) fetchMovieTmdb(version, info) else null
            if (_shell.value.movieDetail?.movie != version) return@launch
            if (tmdb != null) {
                _shell.update { st ->
                    val detail = st.movieDetail
                    if (detail?.movie != version) st else st.copy(movieDetail = detail.copy(
                        tmdbOverview = tmdb.overview.takeIf { it.isNotBlank() } ?: detail.tmdbOverview,
                        resolvedImdbId = tmdb.imdbId ?: detail.resolvedImdbId,
                        resolvedTmdbId = tmdb.tmdbId,
                    ))
                }
            }
            loadMovieImdbRating(version, info, _shell.value.movieDetail?.resolvedImdbId)
        }
    }

    private suspend fun fetchMovieTmdb(movie: VodItem, info: VodInfo?): TmdbMovieDetailsResult? {
        val apiKey = preferences.value.tmdbApiKey
        if (apiKey.isBlank()) return null
        val language = normalizeTmdbLocale(preferences.value.localePreference)
        val tmdbId = info?.tmdbId?.takeIf { it.isNotBlank() } ?: movie.tmdbId
        val imdbId = info?.imdbId?.takeIf { it.isNotBlank() }
        val year = info?.year?.takeIf { it > 0 } ?: movie.year
        val identity = when {
            !tmdbId.isNullOrBlank() -> "tmdb:$tmdbId"
            imdbId != null -> "imdb:$imdbId"
            else -> "stream:${movie.accountId}:${movie.streamId}"
        }
        val cacheKey = "movie:$identity:${year ?: 0}:$language"
        val cached = repository.getTmdbCache(cacheKey)
        if (cached != null && System.currentTimeMillis() - cached.fetchedAt < TMDB_CACHE_TTL_MS) {
            decodeTmdbCache(cached)?.let { return it }
        }
        return tmdbClient.fetchMovieDetails(apiKey, tmdbId, imdbId, movie.name, year, language)?.also {
            repository.saveTmdbCache(encodeTmdbCache(cacheKey, it))
        }
    }

    fun openSeriesDetail(series: SeriesItem) {
        val pCfg = parentalConfig.value
        val allowed = ParentalControlEngine.decision(pCfg, ParentalControlEngine.seriesRequest(series), isParentalSessionUnlocked(pCfg)).allowed
        withParentalGate(title = series.name, allowed = allowed) {
            openSeriesDetailUnlocked(series)
        }
    }

    private fun openSeriesDetailUnlocked(series: SeriesItem) {
        _shell.update {
            it.copy(
                seriesDetail = SeriesDetailUiState(series = series),
                movieDetail = null,
            )
        }
        viewModelScope.launch {
            val acc = activeXtreamAccount.value ?: return@launch
            val creds = acc.xtream ?: return@launch
            val info = runCatching { xtreamClient.fetchSeriesInfo(acc.url, creds, series.seriesId) }.getOrNull()
            _shell.update { st ->
                if (st.seriesDetail?.series?.seriesId != series.seriesId) st
                else st.copy(seriesDetail = st.seriesDetail.copy(info = info))
            }
            if (_shell.value.seriesDetail?.series == series) {
                val title = info?.originalTitle?.takeIf { it.isNotBlank() } ?: series.name
                val cleaned = SubtitleSearchDomain.cleanTitle(title, ResumeKind.EPISODE)
                val year = info?.year?.takeIf { it > 0 } ?: series.year ?: cleaned.year
                val needsImdbId = preferences.value.omdbApiKey.isNotBlank() && info?.imdbId.isNullOrBlank()
                val metadata = if (LostAccents.needsOverview(info?.plot) || needsImdbId) {
                    tmdbClient.fetchSeriesDetails(
                        apiKey = preferences.value.tmdbApiKey,
                        tmdbId = info?.tmdbId?.takeIf { it.isNotBlank() } ?: series.tmdbId,
                        title = cleaned.title,
                        year = year,
                        language = normalizeTmdbLocale(preferences.value.localePreference),
                        includeImdbId = needsImdbId,
                    )
                } else null
                if (_shell.value.seriesDetail?.series == series) {
                    if (!metadata?.overview.isNullOrBlank()) {
                        _shell.update { st ->
                            val detail = st.seriesDetail
                            if (detail?.series == series) st.copy(seriesDetail = detail.copy(tmdbOverview = metadata.overview))
                            else st
                        }
                    }
                    loadImdbRating(
                        Triple("series", series.accountId, series.seriesId),
                        info?.imdbId?.takeIf { it.isNotBlank() } ?: metadata?.imdbId,
                        cleaned.title, year,
                    )
                }
            }
        }
    }

    fun closeDetails() {
        _shell.update { it.copy(movieDetail = null, seriesDetail = null) }
    }

    private fun loadMovieImdbRating(movie: VodItem, info: VodInfo?, tmdbImdbId: String?) {
        val name = info?.originalTitle?.takeIf { it.isNotBlank() } ?: movie.name
        val cleaned = SubtitleSearchDomain.cleanTitle(name, ResumeKind.VOD)
        loadImdbRating(
            Triple("movie", movie.accountId, movie.streamId),
            info?.imdbId?.takeIf { it.isNotBlank() } ?: tmdbImdbId,
            cleaned.title,
            info?.year?.takeIf { it > 0 } ?: movie.year ?: cleaned.year,
        )
    }

    private fun loadImdbRating(key: Triple<String, String, String>, imdbId: String?, title: String, year: Int) {
        val apiKey = preferences.value.omdbApiKey
        if (apiKey.isBlank() || key in _shell.value.imdbRatings || !pendingImdbRatings.add(key)) return
        viewModelScope.launch {
            try {
                val rating = omdbClient.rating(apiKey, imdbId, title, year, key.first) ?: return@launch
                try {
                    preferencesStore.saveImdbRating(key, rating)
                } catch (_: IOException) {
                    _shell.update { it.copy(imdbRatings = it.imdbRatings + (key to rating)) }
                }
            } finally {
                pendingImdbRatings.remove(key)
            }
        }
    }

    fun playMovie(movie: VodItem, resumeSecs: Double) {
        val acc = activeXtreamAccount.value ?: return
        val creds = acc.xtream ?: return
        val detail = _shell.value.movieDetail
        val url = XtreamUrlBuilder.vodStreamUrl(acc.url, creds, movie.streamId, movie.containerExtension)
        val parsed = MovieVersions.parseName(movie.name)
        val item = VodQueueItem(
            url = url,
            title = parsed.title,
            poster = movie.poster,
            accountId = acc.id,
            itemId = movie.streamId,
            kind = ResumeKind.VOD,
            categoryId = movie.categoryId,
            subtitles = detail?.info?.subtitles.orEmpty(),
            searchMeta = SearchMeta(
                year = detail?.info?.year?.takeIf { it > 0 } ?: movie.year,
                tmdbId = SubtitleSearchDomain.normalizeNumericId(detail?.info?.tmdbId)
                    ?: SubtitleSearchDomain.normalizeNumericId(movie.tmdbId)
                    ?: SubtitleSearchDomain.normalizeNumericId(detail?.resolvedTmdbId),
                imdbId = SubtitleSearchDomain.normalizeNumericId(detail?.info?.imdbId),
            ),
        )
        playVodQueueItem(item, resumeSecs, upcoming = emptyList())
    }

    fun playSeriesEpisode(series: SeriesItem, info: SeriesInfo?, episode: Episode) {
        val acc = activeXtreamAccount.value ?: return
        val creds = acc.xtream ?: return
        val (previousQueue, nextQueue) = if (info != null) {
            VodQueueBuilder.buildEpisodeQueue(acc.id, acc.url, creds, series, info, episode)
        } else {
            emptyList<VodQueueItem>() to emptyList()
        }
        val url = XtreamUrlBuilder.seriesEpisodeUrl(acc.url, creds, episode.id, episode.containerExtension)
        val item = VodQueueItem(
            url = url,
            title = series.name,
            poster = episode.poster.ifEmpty { series.poster },
            accountId = acc.id,
            itemId = episode.id,
            kind = ResumeKind.EPISODE,
            categoryId = series.categoryId,
            parentalItemId = series.seriesId,
            subtitles = episode.subtitles,
            episodeTitle = episode.title.ifBlank { null },
            watchlistOwner = WatchlistOwner(series.seriesId, series.name, series.poster),
            searchMeta = SearchMeta(
                year = series.year,
                tmdbId = series.tmdbId,
                season = episode.season,
                episode = episode.episode,
            ),
        )
        viewModelScope.launch {
            val skipSecs = repository.getSkipIntroSeconds(acc.id, series.seriesId)
            val savedResume = repository.getResume(acc.id, ResumeKind.EPISODE, episode.id)?.positionSecs ?: 0.0
            _shell.update { it.copy(activeSkipIntroSecs = skipSecs) }
            playVodQueueItem(item, savedResume, upcoming = nextQueue, previous = previousQueue)
        }
    }

    fun resumeContinueEntry(entry: ResumeEntry) {
        val pCfg = parentalConfig.value
        val allowed = ParentalControlEngine.decision(pCfg, ParentalControlEngine.resumeRequest(entry), isParentalSessionUnlocked(pCfg)).allowed
        withParentalGate(title = entry.watchlistOwner?.name ?: entry.name, allowed = allowed) {
            resumeContinueEntryUnlocked(entry)
        }
    }

    private fun resumeContinueEntryUnlocked(entry: ResumeEntry) {
        val acc = playlists.value.firstOrNull { it.id == entry.accountId } ?: activeXtreamAccount.value ?: return
        val creds = acc.xtream ?: return
        val url = if (entry.kind == ResumeKind.VOD) {
            XtreamUrlBuilder.vodStreamUrl(acc.url, creds, entry.itemId, entry.ext)
        } else {
            XtreamUrlBuilder.seriesEpisodeUrl(acc.url, creds, entry.itemId, entry.ext)
        }
        val item = VodQueueItem(
            url = url,
            title = entry.name,
            poster = entry.poster,
            accountId = acc.id,
            itemId = entry.itemId,
            kind = entry.kind,
            categoryId = entry.categoryId,
            parentalItemId = entry.watchlistOwner?.itemId ?: entry.itemId,
            watchlistOwner = entry.watchlistOwner,
            searchMeta = SearchMeta(
                season = entry.season,
                episode = entry.episode,
            ),
        )
        viewModelScope.launch {
            // Rebuild episode queue and skip-intro duration when resuming a series episode (Bug 4.6)
            var upcoming = emptyList<VodQueueItem>()
            var previous = emptyList<VodQueueItem>()
            var playing = item
            if (entry.kind == ResumeKind.VOD) {
                val vodInfo = runCatching { xtreamClient.fetchVodInfo(acc.url, creds, entry.itemId) }.getOrNull()
                if (vodInfo != null) {
                    playing = playing.copy(
                        subtitles = vodInfo.subtitles,
                        searchMeta = SearchMeta(
                            year = vodInfo.year.takeIf { it > 0 },
                            tmdbId = SubtitleSearchDomain.normalizeNumericId(vodInfo.tmdbId),
                            imdbId = SubtitleSearchDomain.normalizeNumericId(vodInfo.imdbId),
                        ),
                    )
                }
            } else if (entry.kind == ResumeKind.EPISODE) {
                val seriesId = entry.watchlistOwner?.itemId
                if (!seriesId.isNullOrBlank()) {
                    val skipSecs = repository.getSkipIntroSeconds(acc.id, seriesId)
                    _shell.update { it.copy(activeSkipIntroSecs = skipSecs) }
                    val seriesInfo = runCatching { xtreamClient.fetchSeriesInfo(acc.url, creds, seriesId) }.getOrNull()
                    if (seriesInfo != null) {
                        val ep = seriesInfo.episodesBySeason.values.flatten().firstOrNull { it.id == entry.itemId }
                        if (ep != null) {
                            val stubSeries = SeriesItem(
                                accountId = acc.id,
                                seriesId = seriesId,
                                name = entry.watchlistOwner?.name ?: entry.name,
                                poster = entry.watchlistOwner?.poster ?: entry.poster,
                                categoryId = entry.categoryId.orEmpty(),
                            )
                            val queues = VodQueueBuilder.buildEpisodeQueue(acc.id, acc.url, creds, stubSeries, seriesInfo, ep)
                            previous = queues.first
                            upcoming = queues.second
                            // The saved entry carries no episode title; the series info does.
                            playing = VodQueueBuilder.episodeItem(acc.id, acc.url, creds, stubSeries, seriesInfo, ep)
                        }
                    }
                }
            }
            playVodQueueItem(playing, entry.positionSecs, upcoming = upcoming, previous = previous)
        }
    }

    private fun playVodQueueItem(
        item: VodQueueItem,
        resumeSecs: Double,
        upcoming: List<VodQueueItem>,
        previous: List<VodQueueItem> = emptyList(),
    ) {
        _shell.update {
            it.copy(
                isPlayerFullscreen = true,
                drawerVisible = false,
                vodQueue = upcoming,
                vodPrevious = previous,
                upNextItem = null,
                onlineSubResults = emptyList(),
                onlineSubError = null,
            )
        }
        viewModelScope.launch {
            val prefKey = ChannelIdentity.playbackPreferenceKey(null, item)
            val aspectKey = ChannelIdentity.aspectPreferenceKey(null, item)
            val offsetSecs = repository.getSubtitleOffsetSecs(prefKey)
            playerSession.playVod(
                item = item,
                resumeSecs = resumeSecs,
                aspectRatio = repository.getAspectRatio(aspectKey),
                audioPref = repository.getAudioPref(prefKey),
                subtitlePref = repository.getSubtitlePref(prefKey),
                subtitleOffsetSecs = offsetSecs,
            )
            // Restore previously picked online subtitle if this VOD still matches.
            val picked = repository.getPickedOnlineSub(prefKey)
            if (picked != null) {
                restorePickedOnlineSubtitle(item, picked, offsetSecs)
            }
        }
    }

    private suspend fun restorePickedOnlineSubtitle(
        item: VodQueueItem,
        picked: PickedOnlineSub,
        offsetSecs: Double,
    ) {
        val cacheKey = "${picked.providerId}:${picked.id}"
        val cached = onlineSubtitleTextCache[cacheKey]
        val loaded = cached ?: runCatching {
            val cfg = preferences.value.onlineSubtitleConfig
            val sub = onlineSubtitleClient.download(
                result = OnlineSubtitleResult(
                    providerId = picked.providerId,
                    id = picked.id,
                    language = picked.lang,
                    releaseName = picked.name,
                    fileName = picked.name,
                    format = picked.format,
                ),
                config = cfg,
                onNewOpenSubtitlesToken = { tok -> saveOpenSubtitlesToken(tok) },
            )
            (sub.text to sub.format).also { onlineSubtitleTextCache[cacheKey] = it }
        }.getOrNull() ?: return
        if (playerState.value.activeVod?.itemId != item.itemId) return
        val label = picked.name.ifBlank { SubtitleSearchDomain.languageDisplayName(picked.lang).ifBlank { "Subtitle" } }
        playerSession.applyExternalSubtitles(label, loaded.first, loaded.second, offsetSecs)
    }

    private suspend fun saveOpenSubtitlesToken(token: String) {
        if (token.isBlank()) return
        preferencesStore.updatePreferences { cur ->
            cur.copy(onlineSubtitleConfig = cur.onlineSubtitleConfig.copy(opensubtitlesToken = token))
        }
    }

    // --- Online Subtitles, Sidecars & Offset (T5.1, T5.2, T5.3) ---
    fun searchOnlineSubtitles(manualQuery: String?) {
        val ps = playerState.value
        val vod = ps.activeVod
        val meta = vod?.searchMeta
        val kind = vod?.kind ?: ResumeKind.VOD
        val cleaned = SubtitleSearchDomain.cleanTitle(vod?.watchlistOwner?.name ?: ps.title, kind)
        val cleanManual = manualQuery?.trim()?.takeIf { it.isNotEmpty() }
        val year = meta?.year ?: cleaned.year.takeIf { it > 0 }
        _shell.update { it.copy(isSearchingOnlineSubs = true, onlineSubError = null) }
        viewModelScope.launch {
            var imdbId = SubtitleSearchDomain.normalizeNumericId(meta?.imdbId)
            var tmdbId = SubtitleSearchDomain.normalizeNumericId(meta?.tmdbId)
            // Resolve TMDB id when searching automatically for a localized title without IDs.
            if (cleanManual == null && imdbId == null && tmdbId == null && kind == ResumeKind.VOD) {
                val tmdbKey = preferences.value.tmdbApiKey
                if (tmdbKey.isNotBlank()) {
                    val tmdbLang = normalizeTmdbLocale(preferences.value.localePreference)
                    val cacheKey = "movie:${TextSearch.foldSearchText(cleaned.title)}:${year ?: 0}:$tmdbLang"
                    val cachedRow = repository.getTmdbCache(cacheKey)
                    val fromCache = SubtitleSearchDomain.normalizeNumericId(cachedRow?.tmdbId)
                    tmdbId = fromCache ?: runCatching {
                        tmdbClient.fetchMovieDetails(
                            apiKey = tmdbKey,
                            tmdbId = null,
                            imdbId = null,
                            title = cleaned.title,
                            year = year,
                            language = tmdbLang,
                        )?.also { fetched ->
                            repository.saveTmdbCache(encodeTmdbCache(cacheKey, fetched))
                        }?.let { SubtitleSearchDomain.normalizeNumericId(it.tmdbId) }
                    }.getOrNull()
                }
            }
            val query = SubtitleQuery(
                title = cleaned.title,
                type = if (kind == ResumeKind.EPISODE) "episode" else "movie",
                year = year,
                season = meta?.season,
                episode = meta?.episode,
                imdbId = imdbId,
                tmdbId = tmdbId,
                manualQuery = cleanManual,
            )
            val cfg = preferences.value.onlineSubtitleConfig
            runCatching {
                onlineSubtitleClient.search(query, cfg)
            }.onSuccess { results ->
                _shell.update { it.copy(isSearchingOnlineSubs = false, onlineSubResults = results, onlineSubError = null) }
            }.onFailure { err ->
                _shell.update { it.copy(isSearchingOnlineSubs = false, onlineSubError = err.message ?: "Subtitle search failed") }
            }
        }
    }

    fun pickOnlineSubtitle(result: OnlineSubtitleResult) {
        viewModelScope.launch {
            val cfg = preferences.value.onlineSubtitleConfig
            val langLabel = SubtitleSearchDomain.languageDisplayName(result.language).ifBlank { result.language.uppercase() }
            showToast("Downloading $langLabel subtitle…")
            runCatching {
                val cacheKey = "${result.providerId}:${result.id}"
                onlineSubtitleTextCache[cacheKey]?.let { (text, fmt) ->
                    com.lennylxx.iptv.tv.core.model.SubtitleText(text, fmt)
                } ?: onlineSubtitleClient.download(
                    result = result,
                    config = cfg,
                    onNewOpenSubtitlesToken = { tok -> saveOpenSubtitlesToken(tok) },
                ).also { downloaded ->
                    onlineSubtitleTextCache[cacheKey] = downloaded.text to downloaded.format
                }
            }.onSuccess { sub ->
                val displayName = result.releaseName.ifBlank { result.fileName }.ifBlank { langLabel }
                val label = if (langLabel.isNotBlank() && !displayName.contains(langLabel, ignoreCase = true)) {
                    "$langLabel · $displayName"
                } else {
                    displayName
                }
                val cueCount = playerSession.applyExternalSubtitles(label, sub.text, sub.format)
                if (cueCount == 0) {
                    showToast("Subtitle file contained no readable lines")
                    return@onSuccess
                }
                val ps = playerState.value
                val key = ChannelIdentity.playbackPreferenceKey(ps.activeChannel, ps.activeVod)
                if (key.isNotEmpty()) {
                    repository.savePickedOnlineSub(
                        key,
                        PickedOnlineSub(result.providerId, result.id, label, result.language, sub.format),
                    )
                }
                showToast("Subtitles: $label")
            }.onFailure { err ->
                showToast("Failed to download subtitle: ${err.message ?: "network error"}")
            }
        }
    }

    fun selectSidecarSubtitle(sidecar: SidecarSubtitle) {
        viewModelScope.launch {
            val label = sidecar.name.ifBlank { sidecar.lang.ifBlank { "Sidecar" } }
            val inlineText = sidecar.text
            if (!inlineText.isNullOrBlank()) {
                val fmt = SubtitleSearchDomain.formatFromFileName(sidecar.url.ifBlank { sidecar.name })
                val count = playerSession.applyExternalSubtitles(label, inlineText, fmt)
                showToast(if (count > 0) "Loaded $label" else "Subtitle file contained no readable lines")
                return@launch
            }
            if (sidecar.url.isBlank()) return@launch
            runCatching {
                onlineSubtitleClient.downloadDirect(
                    url = sidecar.url,
                    fallbackFormat = SubtitleSearchDomain.formatFromFileName(sidecar.url.ifBlank { sidecar.name }),
                )
            }.onSuccess { sub ->
                val count = playerSession.applyExternalSubtitles(label, sub.text, sub.format)
                showToast(if (count > 0) "Loaded $label" else "Subtitle file contained no readable lines")
            }.onFailure {
                showToast("Failed to load sidecar subtitle")
            }
        }
    }

    fun adjustSubtitleOffset(offsetSecs: Double) {
        val clamped = playerSession.setSubtitleOffsetSecs(offsetSecs)
        val ps = playerState.value
        val key = ChannelIdentity.playbackPreferenceKey(ps.activeChannel, ps.activeVod)
        if (key.isNotEmpty()) {
            viewModelScope.launch { repository.saveSubtitleOffsetSecs(key, clamped) }
        }
    }

    fun selectSkipIntroSeconds(seconds: Int) {
        _shell.update { it.copy(activeSkipIntroSecs = seconds) }
        val vod = playerState.value.activeVod ?: return
        val seriesId = vod.watchlistOwner?.itemId ?: vod.parentalItemId ?: return
        viewModelScope.launch {
            repository.saveSkipIntroSeconds(vod.accountId, seriesId, seconds)
        }
    }

    fun toggleWatchlistVod(movie: VodItem) {
        val acc = activeXtreamAccount.value ?: return
        viewModelScope.launch {
            val exists = vodWatchlist.value.any { it.itemId == movie.streamId }
            if (exists) {
                repository.removeWatchlist(acc.id, WatchlistKind.VOD, movie.streamId)
            } else {
                repository.upsertWatchlist(
                    WatchlistEntry(acc.id, WatchlistKind.VOD, movie.streamId, movie.name, movie.poster, movie.rating, movie.categoryId, movie.containerExtension, System.currentTimeMillis()),
                )
            }
        }
    }

    fun toggleWatchlistSeries(series: SeriesItem) {
        val acc = activeXtreamAccount.value ?: return
        viewModelScope.launch {
            val exists = seriesWatchlist.value.any { it.itemId == series.seriesId }
            if (exists) {
                repository.removeWatchlist(acc.id, WatchlistKind.SERIES, series.seriesId)
            } else {
                repository.upsertWatchlist(
                    WatchlistEntry(acc.id, WatchlistKind.SERIES, series.seriesId, series.name, series.poster, series.rating, series.categoryId, null, System.currentTimeMillis()),
                )
            }
        }
    }

    fun toggleCatalogMark(kind: CatalogMarkKind, itemId: String, toggleWatched: Boolean = false, toggleHidden: Boolean = false) {
        val acc = activeXtreamAccount.value ?: return
        viewModelScope.launch {
            val cur = catalogMarks.value.firstOrNull { it.kind == kind && it.itemId == itemId }
            val next = CatalogMark(
                accountId = acc.id,
                kind = kind,
                itemId = itemId,
                watched = if (toggleWatched) !(cur?.watched ?: false) else (cur?.watched ?: false),
                hidden = if (toggleHidden) !(cur?.hidden ?: false) else (cur?.hidden ?: false),
                updatedAt = System.currentTimeMillis(),
            )
            repository.saveCatalogMark(next)
        }
    }

    // A series' or season's Mark (not) watched sets every listed episode at once.
    fun setEpisodesWatched(episodeIds: List<String>, watched: Boolean) {
        val acc = activeXtreamAccount.value ?: return
        viewModelScope.launch {
            val now = System.currentTimeMillis()
            val current = catalogMarks.value.filter { it.kind == CatalogMarkKind.EPISODE }.associateBy { it.itemId }
            repository.saveCatalogMarks(
                episodeIds.map { id ->
                    CatalogMark(
                        accountId = acc.id,
                        kind = CatalogMarkKind.EPISODE,
                        itemId = id,
                        watched = watched,
                        hidden = current[id]?.hidden ?: false,
                        updatedAt = now,
                    )
                },
            )
        }
    }

    fun clearEpisodeResume(entry: ResumeEntry) {
        val acc = activeXtreamAccount.value ?: return
        viewModelScope.launch { repository.deleteResume(acc.id, ResumeKind.EPISODE, entry.itemId) }
    }

    fun clearMovieResume(movie: VodItem) {
        val acc = activeXtreamAccount.value ?: return
        viewModelScope.launch {
            repository.deleteResume(acc.id, ResumeKind.VOD, movie.streamId)
            _shell.update { st -> st.copy(movieDetail = st.movieDetail?.copy(resume = null)) }
        }
    }

    fun openCategoryFromHome(kind: HomeTabKind, categoryId: String) {
        if (kind == HomeTabKind.VOD) {
            _shell.update { it.copy(activeSection = AppSection.MOVIES, selectedVodCategoryId = categoryId, movieDetail = null, seriesDetail = null) }
        } else {
            _shell.update { it.copy(activeSection = AppSection.SERIES, selectedSeriesCategoryId = categoryId, movieDetail = null, seriesDetail = null) }
        }
    }

    fun selectVodCategory(categoryId: String) = _shell.update { it.copy(selectedVodCategoryId = categoryId) }
    fun selectSeriesCategory(categoryId: String) = _shell.update { it.copy(selectedSeriesCategoryId = categoryId) }

    fun setVodSort(pref: CatalogSortPreference) {
        viewModelScope.launch { preferencesStore.updatePreferences { it.copy(vodSort = pref) } }
    }

    fun setSeriesSort(pref: CatalogSortPreference) {
        viewModelScope.launch { preferencesStore.updatePreferences { it.copy(seriesSort = pref) } }
    }

    // --- FTS Search (Bug 4.7 fixed: menu Search excludes channels; Live Search includes channels) ---
    fun openLiveSearch() {
        _shell.update {
            it.copy(
                activeSection = AppSection.SEARCH,
                searchBaseSection = if (it.activeSection == AppSection.SEARCH) it.searchBaseSection else it.activeSection,
                searchReturnKey = null,
                drawerVisible = false,
                isPlayerFullscreen = false,
                searchIncludeChannels = true,
                searchQuery = "",
                searchMovies = emptyList(),
                searchSeries = emptyList(),
                searchChannels = emptyList(),
            )
        }
    }

    fun updateSearchQuery(query: String, commitHistory: Boolean = false) {
        _shell.update { it.copy(searchQuery = query, searchReturnKey = if (query == it.searchQuery) it.searchReturnKey else null) }
        searchJob?.cancel()
        searchJob = viewModelScope.launch {
            if (query.isBlank()) {
                _shell.update { it.copy(searchMovies = emptyList(), searchSeries = emptyList(), searchChannels = emptyList()) }
                return@launch
            }
            if (commitHistory) repository.addSearchHistory(query)
            val hideArabic = preferences.value.hideArabic
            val accId = activeXtreamAccount.value?.id
            val pCfg = parentalConfig.value
            val unlocked = isParentalSessionUnlocked(pCfg)
            val conceal = ParentalControlEngine.isConcealing(pCfg, unlocked)

            val chRes = if (_shell.value.searchIncludeChannels) {
                val raw = repository.searchChannels(query, hideArabic)
                val cust = ChannelCustomizationEngine.applyCustomization(raw, channelCustomization.value, preferences.value.showHiddenChannels)
                if (conceal) cust.filterNot { ParentalControlEngine.isConcealed(pCfg, ParentalControlEngine.liveRequest(it), unlocked) } else cust
            } else emptyList()

            val vodRes = if (accId != null) {
                val list = repository.searchVod(accId, query, hideArabic)
                if (conceal) list.filterNot { ParentalControlEngine.isConcealed(pCfg, ParentalControlEngine.vodRequest(it), unlocked) } else list
            } else emptyList()

            val serRes = if (accId != null) {
                val list = repository.searchSeries(accId, query, hideArabic)
                if (conceal) list.filterNot { ParentalControlEngine.isConcealed(pCfg, ParentalControlEngine.seriesRequest(it), unlocked) } else list
            } else emptyList()

            _shell.update { it.copy(searchChannels = chRes, searchMovies = vodRes, searchSeries = serRes) }
        }
    }

    fun clearSearchHistory() {
        viewModelScope.launch { repository.clearSearchHistory() }
    }

    // --- Catch-up playback (Bug 3.4: Xtream timeshift + correctionHours + subtitle offset) ---
    fun playCatchup(channel: Channel, info: CatchupInfo) {
        val allowed = !isChannelBlockedByParental(channel)
        withParentalGate(title = channel.name, allowed = allowed) {
            playCatchupUnlocked(channel, info)
        }
    }

    private fun playCatchupUnlocked(channel: Channel, info: CatchupInfo) {
        val xtAcc = channel.catchupAccountId?.let { id -> playlists.value.firstOrNull { it.id == id } }
        val xtCreds = xtAcc?.xtream
        val xtOut = xtCreds?.let { XtreamUrlBuilder.resolveLiveOutput(it.liveOutput, emptyList()) } ?: "ts"

        val catchupUrl = CatchupUrlBuilder.buildUrl(
            CatchupUrlBuilder.Request(
                liveUrl = channel.url,
                type = channel.catchup,
                source = channel.catchupSource,
                startSecs = info.startMs / 1000L,
                endSecs = info.endMs / 1000L,
                nowSecs = System.currentTimeMillis() / 1000L,
                catchupId = info.catchupId.orEmpty(),
                channelId = channel.id,
                correctionHours = channel.catchupCorrection ?: 0.0,
                xtreamBaseUrl = xtAcc?.url,
                xtreamCredentials = xtCreds,
                xtreamStreamId = channel.catchupStreamId,
                xtreamOutput = xtOut,
            ),
        )
        if (catchupUrl == null) {
            showToast("Catch-up unavailable for this program")
            return
        }
        _shell.update { it.copy(isPlayerFullscreen = true, drawerVisible = false, onlineSubResults = emptyList(), onlineSubError = null) }
        viewModelScope.launch {
            val prefs = preferences.value
            val key = ChannelIdentity.channelKey(channel)
            playerSession.playCatchup(
                channel = channel,
                catchup = info,
                catchupUrl = catchupUrl,
                headerMode = prefs.headerPlayback,
                aspectRatio = repository.getAspectRatio(key),
                audioPref = repository.getAudioPref(key),
                subtitlePref = repository.getSubtitlePref(key),
                subtitleOffsetSecs = repository.getSubtitleOffsetSecs(key),
            )
        }
    }

    // --- Channel List Editor, Live Category Picker & Channel Health (T5.5) ---
    fun openChannelEditor() = _shell.update { it.copy(showChannelEditor = true) }
    fun closeChannelEditor() = _shell.update { it.copy(showChannelEditor = false) }

    fun saveChannelCustomization(cust: ChannelCustomization) {
        viewModelScope.launch {
            preferencesStore.setChannelCustomization(cust)
            showToast("Channel list saved")
        }
    }

    fun openLiveCategoryPicker(account: PlaylistEntry) {
        val creds = account.xtream ?: return
        viewModelScope.launch {
            showToast("Loading live categories…")
            val cats = runCatching { xtreamClient.fetchLiveCategories(account.url, creds) }.getOrDefault(emptyList())
            val prevSnapshot = repository.getLiveCategorySnapshot(account.id)
            val known = prevSnapshot?.knownIds?.toSet()
            val newlyAdded = if (known != null) {
                cats.map { it.id }.filterNot { it in known }.toSet()
            } else emptySet()
            _shell.update {
                it.copy(
                    liveCategoryPicker = LiveCategoryPickerState(
                        account = account,
                        categories = cats,
                        newlyAddedIds = newlyAdded,
                    ),
                )
            }
        }
    }

    fun closeLiveCategoryPicker() = _shell.update { it.copy(liveCategoryPicker = null) }

    fun saveLiveCategoryFilter(account: PlaylistEntry, filter: XtreamLiveCategoryFilter?) {
        val creds = account.xtream ?: return
        val picker = _shell.value.liveCategoryPicker
        viewModelScope.launch {
            val updated = account.copy(xtream = creds.copy(liveCategories = filter))
            val idx = playlists.value.indexOfFirst { it.id == account.id }.coerceAtLeast(0)
            repository.savePlaylist(updated, sortOrder = idx)
            if (picker != null) {
                val allIds = picker.categories.map { it.id }
                repository.saveLiveCategorySnapshot(
                    account.id,
                    XtreamLiveCategorySnapshot(knownIds = allIds, announcedIds = allIds, counts = emptyMap()),
                )
            }
            refreshPlaylists()
        }
    }

    fun openChannelHealth() {
        val summary = channelHealthChecker.summarize(channels.value, channelHealthRecords.value, 0)
        _shell.update { it.copy(showChannelHealth = true, healthSummary = summary) }
    }

    fun closeChannelHealth() = _shell.update { it.copy(showChannelHealth = false) }

    fun startChannelHealthScan() {
        if (healthScanJob?.isActive == true) return
        val targets = channels.value
        if (targets.isEmpty()) {
            showToast("No channels to check")
            return
        }
        _shell.update { it.copy(isHealthScanning = true) }
        healthScanJob = viewModelScope.launch {
            try {
                channelHealthChecker.checkAll(
                    channels = targets,
                    existingRecords = channelHealthRecords.value,
                    onBatchSaved = { batch -> repository.saveChannelHealthBatch(batch) },
                    onProgress = { summary -> _shell.update { it.copy(healthSummary = summary) } },
                )
            } finally {
                _shell.update { it.copy(isHealthScanning = false) }
            }
        }
    }

    fun cancelChannelHealthScan() {
        healthScanJob?.cancel()
        _shell.update { it.copy(isHealthScanning = false) }
    }

    fun hideUnavailableChannels() {
        val unavailableKeys = channelHealthRecords.value
            .filterValues { it.status == ChannelHealthStatus.UNAVAILABLE }
            .keys
        if (unavailableKeys.isEmpty()) return
        viewModelScope.launch {
            val cur = channelCustomization.value
            val nextOverrides = LinkedHashMap(cur.overrides)
            for (k in unavailableKeys) {
                val ov = nextOverrides[k] ?: ChannelOverride()
                nextOverrides[k] = ov.copy(hidden = true)
            }
            preferencesStore.setChannelCustomization(cur.copy(overrides = nextOverrides))
            showToast("Hidden ${unavailableKeys.size} unavailable channel(s)")
        }
    }

    fun clearChannelHealth() {
        viewModelScope.launch {
            repository.clearChannelHealth()
            _shell.update { it.copy(healthSummary = channelHealthChecker.summarize(channels.value, emptyMap(), 0)) }
        }
    }

    private fun recordPassiveHealth(channel: Channel, healthy: Boolean, latencyMs: Long? = null, error: String? = null) {
        viewModelScope.launch {
            val key = ChannelIdentity.channelKey(channel)
            val prev = channelHealthRecords.value[key]
            val now = System.currentTimeMillis()
            val next = if (healthy) {
                ChannelHealthRecord(
                    status = ChannelHealthStatus.HEALTHY,
                    consecutiveFailures = 0,
                    lastCheckedAt = now,
                    lastHealthyAt = now,
                    latencyMs = latencyMs,
                )
            } else {
                val fails = (prev?.consecutiveFailures ?: 0) + 1
                ChannelHealthRecord(
                    status = if (fails >= AppConfig.ChannelHealth.FAILURES_UNTIL_UNAVAILABLE) {
                        ChannelHealthStatus.UNAVAILABLE
                    } else ChannelHealthStatus.SUSPECT,
                    consecutiveFailures = fails,
                    lastCheckedAt = now,
                    lastHealthyAt = prev?.lastHealthyAt,
                    error = error,
                )
            }
            repository.saveChannelHealthBatch(mapOf(key to next))
        }
    }

    // --- Embedded LAN Setup & QR Server (T5.8) ---
    fun ensureLanSetupStarted() {
        if (lanSetupServer.sessionInfo.value != null && lanCollectorJob?.isActive == true) {
            viewModelScope.launch { pushLanSetupState() }
            return
        }
        viewModelScope.launch {
            runCatching {
                lanSetupServer.start()
                pushLanSetupState()
            }
        }
        lanCollectorJob?.cancel()
        lanCollectorJob = viewModelScope.launch {
            launch {
                lanSetupServer.actions.collect { action ->
                    handleLanSetupAction(action)
                    lanSetupServer.markActionProcessed(action.id)
                    pushLanSetupState()
                }
            }
            launch {
                lanSetupServer.uploadEvents.collect { ev ->
                    when (ev) {
                        is LanUploadEvent.Added -> {
                            repository.saveUploadedPlaylist(ev.meta)
                            val entry = PlaylistEntry(
                                id = "upload:${ev.meta.id}",
                                name = ev.meta.name,
                                url = ev.meta.filePath,
                                source = PlaylistSourceType.UPLOAD,
                                enabled = true,
                                count = ev.meta.count,
                                revision = ev.meta.uploadedAt,
                            )
                            repository.savePlaylist(entry, sortOrder = playlists.value.size)
                            refreshPlaylists()
                            showToast("Uploaded playlist \"${ev.meta.name}\" (${ev.meta.count} channels)")
                        }
                        is LanUploadEvent.Deleted -> {
                            repository.deleteUploadedPlaylist(ev.uploadId)
                            repository.deletePlaylist("upload:${ev.uploadId}")
                            refreshPlaylists()
                        }
                    }
                    pushLanSetupState()
                }
            }
        }
    }

    fun stopLanSetupIfUnused() {
        if (_shell.value.showDeviceSetupQr) return
        lanCollectorJob?.cancel()
        lanCollectorJob = null
        lanSetupServer.stop()
    }

    fun openDeviceSetupQr() {
        _shell.update { it.copy(showDeviceSetupQr = true) }
        ensureLanSetupStarted()
    }

    fun closeDeviceSetupQr() {
        _shell.update { it.copy(showDeviceSetupQr = false) }
        if (_shell.value.activeSection != AppSection.SETTINGS) {
            lanCollectorJob?.cancel()
            lanCollectorJob = null
            lanSetupServer.stop()
        }
    }

    private suspend fun handleLanSetupAction(action: LanSetupAction) {
        when (action) {
            is LanSetupAction.AddPlaylist -> addM3uPlaylist(action.name, action.url)
            is LanSetupAction.AddXtream -> addXtreamAccount(action.username, action.serverUrl, action.username, action.password)
            is LanSetupAction.SetManualEpgSources -> {
                repository.replaceManualEpgSources(action.sources)
                refreshEpg(repository.getPlaylists())
                showToast("Updated manual EPG sources from phone")
            }
            is LanSetupAction.RemoveSource -> deletePlaylist(action.sourceId)
            is LanSetupAction.SetSourceEnabled -> setPlaylistEnabled(action.sourceId, action.enabled)
            is LanSetupAction.UpdateOnlineSubtitles -> {
                preferencesStore.updatePreferences { cur ->
                    val s = cur.onlineSubtitleConfig
                    val nextSub = s.copy(
                        preferredLanguage = action.preferredLanguage,
                        subdlApiKey = action.subdlApiKey ?: s.subdlApiKey,
                        assrtApiKey = action.assrtApiKey ?: s.assrtApiKey,
                        opensubtitlesApiKey = if (action.clearOpenSubtitles) "" else (action.openSubtitlesApiKey ?: s.opensubtitlesApiKey),
                        opensubtitlesUsername = if (action.clearOpenSubtitles) "" else (action.openSubtitlesUsername ?: s.opensubtitlesUsername),
                        opensubtitlesPassword = if (action.clearOpenSubtitles) "" else (action.openSubtitlesPassword ?: s.opensubtitlesPassword),
                        opensubtitlesToken = if (action.clearOpenSubtitles) "" else s.opensubtitlesToken,
                    )
                    cur.copy(onlineSubtitleConfig = nextSub)
                }
                showToast("Updated online subtitle settings from phone")
            }
        }
    }

    private suspend fun pushLanSetupState() {
        val lists = repository.getPlaylists()
        val manual = repository.getManualEpgSources()
        val sub = preferences.value.onlineSubtitleConfig
        lanSetupServer.updateState(
            LanSetupState(
                playlists = lists.filter { it.source == PlaylistSourceType.URL }.map {
                    LanPlaylistSummary(it.id, it.name, it.url, it.enabled)
                },
                xtreamAccounts = lists.filter { it.source == PlaylistSourceType.XTREAM }.map {
                    LanXtreamSummary(it.id, it.name, it.url, it.xtream?.username.orEmpty(), it.enabled)
                },
                uploadedPlaylists = lists.filter { it.source == PlaylistSourceType.UPLOAD }.map {
                    LanUploadedSummary(it.id, it.id.removePrefix("upload:"), it.enabled)
                },
                manualEpgSources = manual,
                onlineSubtitles = LanOnlineSubtitlesSummary(
                    preferredLanguage = sub.preferredLanguage,
                    subdlConfigured = sub.subdlApiKey.isNotBlank(),
                    assrtConfigured = sub.assrtApiKey.isNotBlank(),
                    opensubtitlesConfigured = sub.opensubtitlesApiKey.isNotBlank() && sub.opensubtitlesUsername.isNotBlank() && sub.opensubtitlesPassword.isNotBlank(),
                    opensubtitlesApiKeyConfigured = sub.opensubtitlesApiKey.isNotBlank(),
                    opensubtitlesPasswordConfigured = sub.opensubtitlesPassword.isNotBlank(),
                    opensubtitlesUsername = sub.opensubtitlesUsername,
                ),
            ),
        )
    }

    // --- Playlist, Xtream, Manual EPG & Settings Operations (T5.6) ---
    fun addM3uPlaylist(name: String, url: String) {
        val cleanUrl = url.trim()
        if (cleanUrl.isEmpty()) return
        val entry = PlaylistEntry(
            id = UUID.randomUUID().toString(),
            name = name.trim().ifEmpty { "Playlist" },
            url = cleanUrl,
            source = PlaylistSourceType.URL,
            enabled = true,
        )
        viewModelScope.launch {
            repository.savePlaylist(entry, sortOrder = playlists.value.size)
            refreshPlaylists()
        }
    }

    fun addXtreamAccount(name: String, baseUrl: String, username: String, password: String) {
        if (baseUrl.isBlank() || username.isBlank()) return
        val entry = PlaylistEntry(
            id = UUID.randomUUID().toString(),
            name = name.trim().ifEmpty { username.trim() },
            url = baseUrl.trim(),
            source = PlaylistSourceType.XTREAM,
            enabled = true,
            xtream = XtreamCredentials(username = username.trim(), password = password.trim()),
        )
        viewModelScope.launch {
            repository.savePlaylist(entry, sortOrder = playlists.value.size)
            preferencesStore.updatePreferences { it.copy(selectedXtreamAccountId = entry.id) }
            refreshPlaylists()
            preloadAccountCatalog(entry)
        }
    }

    fun testXtreamAccount(account: PlaylistEntry) {
        val creds = account.xtream ?: return
        viewModelScope.launch {
            val info = runCatching { xtreamClient.fetchAccountInfo(account.url, creds) }.getOrNull()
            _shell.update { it.copy(xtreamTestResults = it.xtreamTestResults + (account.id to info)) }
            showToast(if (info != null) "${account.name}: ${info.status}" else "${account.name}: connection failed")
        }
    }

    fun changeXtreamOutput(account: PlaylistEntry, output: XtreamLiveOutputPreference) {
        val creds = account.xtream ?: return
        viewModelScope.launch {
            val idx = playlists.value.indexOfFirst { it.id == account.id }.coerceAtLeast(0)
            repository.savePlaylist(account.copy(xtream = creds.copy(liveOutput = output)), sortOrder = idx)
            refreshPlaylists()
        }
    }

    fun toggleGuideOffSource(sourceId: String) {
        viewModelScope.launch {
            preferencesStore.updatePreferences { cur ->
                val next = if (sourceId in cur.guideOffSources) cur.guideOffSources - sourceId else cur.guideOffSources + sourceId
                cur.copy(guideOffSources = next)
            }
            refreshEpg(repository.getPlaylists())
        }
    }

    fun setPlaylistEnabled(id: String, enabled: Boolean) {
        viewModelScope.launch {
            val list = repository.getPlaylists()
            val idx = list.indexOfFirst { it.id == id }
            if (idx >= 0) {
                repository.savePlaylist(list[idx].copy(enabled = enabled), sortOrder = idx)
                refreshPlaylists()
            }
        }
    }

    fun deletePlaylist(id: String) {
        viewModelScope.launch {
            repository.deletePlaylist(id)
            refreshPlaylists()
        }
    }

    fun deleteUploadedPlaylist(uploadId: String) {
        viewModelScope.launch {
            val meta = uploadedPlaylists.value.firstOrNull { it.id == uploadId }
            meta?.filePath?.let { runCatching { File(it).delete() } }
            lanSetupServer.deleteUpload(uploadId)
            repository.deleteUploadedPlaylist(uploadId)
            repository.deletePlaylist("upload:$uploadId")
            refreshPlaylists()
        }
    }

    fun addManualEpgSource(url: String, playlistIds: List<String>) {
        val clean = url.trim()
        if (clean.isEmpty()) return
        viewModelScope.launch {
            repository.saveManualEpgSource(ManualEpgSource(clean, playlistIds), sortOrder = manualEpgSources.value.size)
            refreshEpg(repository.getPlaylists())
            showToast("Added XMLTV source")
        }
    }

    fun deleteManualEpgSource(url: String) {
        viewModelScope.launch {
            repository.deleteManualEpgSource(url)
            refreshEpg(repository.getPlaylists())
        }
    }

    fun adjustEpgOffset(sourceUrl: String, deltaMinutes: Int) {
        viewModelScope.launch {
            preferencesStore.updatePreferences { cur ->
                val curVal = cur.epgOffsetsByUrl[sourceUrl] ?: 0
                val nextVal = if (deltaMinutes == 0) 0 else (curVal + deltaMinutes).coerceIn(-720, 720)
                val nextMap = LinkedHashMap(cur.epgOffsetsByUrl)
                if (nextVal == 0) nextMap.remove(sourceUrl) else nextMap[sourceUrl] = nextVal
                cur.copy(epgOffsetsByUrl = nextMap)
            }
        }
    }

    fun selectLocale(code: String) {
        viewModelScope.launch {
            preferencesStore.updatePreferences { it.copy(localePreference = code) }
            LocaleManager.applyLocale(code)
        }
    }

    fun updatePreferences(transform: (AppPreferences) -> AppPreferences) {
        viewModelScope.launch {
            preferencesStore.updatePreferences(transform)
            val updated = preferencesStore.getPreferences()
            catalogRefreshScheduler.schedule(
                minOf(
                    updated.playlistRefreshIntervalHours,
                    updated.epgRefreshIntervalHours,
                    updated.xtreamCatalogRefreshIntervalHours,
                ),
            )
        }
    }

    fun clearDisposableCaches() {
        viewModelScope.launch {
            repository.clearDisposableCachesOnly()
            catalogRevision.update { it + 1L }
            _shell.update { it.copy(epgWindow = EpgWindowData()) }
            showToast("Cleared EPG, catalog, TMDB & health caches")
        }
    }

    fun clearContinueWatching() {
        viewModelScope.launch {
            val acc = activeXtreamAccount.value
            if (acc != null) {
                repository.clearResumeForAccount(acc.id)
            } else {
                repository.clearAllResume()
            }
            watchNextPublisher.sync(emptyList(), enabled = false)
            showToast("Cleared Continue Watching")
        }
    }

    fun clearRecentlyWatched() {
        viewModelScope.launch {
            repository.clearRecentlyWatched()
            showToast("Cleared Recently Watched")
        }
    }

    fun clearActiveWatchlist() {
        val acc = activeXtreamAccount.value ?: return
        viewModelScope.launch {
            repository.clearWatchlist(acc.id, WatchlistKind.VOD)
            repository.clearWatchlist(acc.id, WatchlistKind.SERIES)
            showToast("Cleared Watchlist")
        }
    }

    fun resetChannelCustomization() {
        viewModelScope.launch {
            preferencesStore.setChannelCustomization(ChannelCustomization())
            showToast("Channel customization reset")
        }
    }

    fun saveSettingsForm(
        nextPrefs: AppPreferences,
        nextPlaylists: List<PlaylistEntry>,
        nextManualEpg: List<ManualEpgSource>,
        savedToast: String,
    ) {
        viewModelScope.launch {
            val prevPrefs = preferences.value
            val prevPlaylists = repository.getPlaylists()
            val prevManualEpg = repository.getManualEpgSources()

            // Preserve cached OpenSubtitles token unless credentials or API key changed.
            val prevOs = prevPrefs.onlineSubtitleConfig
            val nextOs = nextPrefs.onlineSubtitleConfig
            val osCredsChanged = prevOs.opensubtitlesApiKey != nextOs.opensubtitlesApiKey ||
                prevOs.opensubtitlesUsername != nextOs.opensubtitlesUsername ||
                prevOs.opensubtitlesPassword != nextOs.opensubtitlesPassword
            val finalPrefs = nextPrefs.copy(
                onlineSubtitleConfig = nextOs.copy(
                    opensubtitlesToken = if (osCredsChanged) "" else prevOs.opensubtitlesToken,
                ),
            )

            preferencesStore.updatePreferences { finalPrefs }
            if (finalPrefs.localePreference != prevPrefs.localePreference) {
                LocaleManager.applyLocale(finalPrefs.localePreference)
            }
            catalogRefreshScheduler.schedule(
                minOf(
                    finalPrefs.playlistRefreshIntervalHours.takeIf { it > 0 } ?: 24,
                    finalPrefs.epgRefreshIntervalHours.takeIf { it > 0 } ?: 24,
                    finalPrefs.xtreamCatalogRefreshIntervalHours.takeIf { it > 0 } ?: 24,
                ),
            )

            val playlistsChanged = nextPlaylists != prevPlaylists
            if (playlistsChanged) {
                repository.replacePlaylists(nextPlaylists)
            }
            val manualEpgChanged = nextManualEpg != prevManualEpg
            if (manualEpgChanged) {
                repository.replaceManualEpgSources(nextManualEpg)
            }
            val guideOffChanged = finalPrefs.guideOffSources != prevPrefs.guideOffSources
            if (playlistsChanged) {
                refreshPlaylists()
                val xtreamAccounts = nextPlaylists.filter { it.enabled && it.source == PlaylistSourceType.XTREAM }
                if (xtreamAccounts.none { it.id == finalPrefs.selectedXtreamAccountId } && xtreamAccounts.isNotEmpty()) {
                    preferencesStore.updatePreferences { it.copy(selectedXtreamAccountId = xtreamAccounts.first().id) }
                }
                xtreamAccounts.firstOrNull { it.id == finalPrefs.selectedXtreamAccountId }?.let { preloadAccountCatalog(it) }
            } else if (manualEpgChanged || guideOffChanged) {
                refreshEpg(nextPlaylists)
            }
            pushLanSetupState()
            showToast(savedToast)
        }
    }

    fun factoryReset() {
        viewModelScope.launch {
            playerSession.stop()
            lanSetupServer.stop()
            repository.clearAllUserAndCacheData()
            preferencesStore.clearAll()
            watchNextPublisher.sync(emptyList(), enabled = false)
            catalogRevision.update { it + 1L }
            _shell.value = AppShellState(activeSection = AppSection.LIVE)
            showToast("All app data reset")
        }
    }

    // --- Live Playback & Navigation ---
    fun previewChannel(channel: Channel) {
        if (isChannelBlockedByParental(channel)) return
        viewModelScope.launch {
            val prefs = preferences.value
            val key = ChannelIdentity.channelKey(channel)
            playerSession.playChannel(
                channel = channel,
                headerMode = prefs.headerPlayback,
                aspectRatio = repository.getAspectRatio(key),
                audioPref = repository.getAudioPref(key),
                subtitlePref = repository.getSubtitlePref(key),
                subtitleOffsetSecs = repository.getSubtitleOffsetSecs(key),
                maxReconnectAttempts = prefs.liveReconnectAttempts,
                muted = false,
            )
        }
    }

    fun openChannelFullscreen(channel: Channel, scope: ChannelScope = _shell.value.activeChannelScope) {
        val allowed = !isChannelBlockedByParental(channel)
        withParentalGate(title = channel.name, allowed = allowed) {
            openChannelFullscreenUnlocked(channel, scope)
        }
    }

    private fun openChannelFullscreenUnlocked(channel: Channel, scope: ChannelScope) {
        _shell.update {
            it.copy(
                isPlayerFullscreen = true,
                drawerVisible = false,
                activeChannelScope = scope,
                upNextItem = null,
                onlineSubResults = emptyList(),
                onlineSubError = null,
            )
        }
        viewModelScope.launch {
            val prefs = preferences.value
            val key = ChannelIdentity.channelKey(channel)
            val all = channels.value
            val idx = all.indexOfFirst { it.url == channel.url }.coerceAtLeast(0)
            preferencesStore.setLastChannel(ChannelIdentity.toLastChannel(idx, channel))

            playerSession.playChannel(
                channel = channel,
                headerMode = prefs.headerPlayback,
                aspectRatio = repository.getAspectRatio(key),
                audioPref = repository.getAudioPref(key),
                subtitlePref = repository.getSubtitlePref(key),
                subtitleOffsetSecs = repository.getSubtitleOffsetSecs(key),
                maxReconnectAttempts = prefs.liveReconnectAttempts,
                muted = false,
            )

            liveWatchConfirmJob?.cancel()
            liveWatchConfirmJob = launch {
                delay(AppConfig.RecentlyWatched.LIVE_CONFIRM_MS)
                repository.recordLiveWatch(key)
            }
        }
    }

    fun stepChannel(delta: Int) {
        val list = channelsForCycle()
        if (list.isEmpty()) return
        val currentUrl = playerState.value.activeChannel?.url
        val currentIdx = list.indexOfFirst { it.url == currentUrl }
        val nextIdx = if (currentIdx < 0) 0 else Math.floorMod(currentIdx + delta, list.size)
        openChannelFullscreen(list[nextIdx])
    }

    private fun channelsForCycle(): List<Channel> {
        val all = channels.value
        if (preferences.value.channelCycleMode == ChannelCycleMode.GLOBAL) return all
        val scope = _shell.value.activeChannelScope
        val playlistScoped = if (scope.playlist == null) all else all.filter { scope.playlist in it.playlistIds }
        return when (scope.group) {
            BuiltinChannelGroup.ALL.key -> playlistScoped
            BuiltinChannelGroup.FAVORITES.key -> {
                val favs = favoriteKeys.value
                playlistScoped.filter { ChannelIdentity.channelKey(it) in favs }
            }
            BuiltinChannelGroup.RECENTLY_WATCHED.key -> {
                val byKey = playlistScoped.associateBy { ChannelIdentity.channelKey(it) }
                recentlyWatchedKeys.value.mapNotNull { byKey[it] }
            }
            else -> {
                val rawGroup = scope.group.removePrefix("source:")
                playlistScoped.filter { it.group == rawGroup }
            }
        }.ifEmpty { all }
    }

    fun exitPlayerFullscreen() {
        liveWatchConfirmJob?.cancel()
        val wasVodOrCatchup = !playerState.value.isLive
        viewModelScope.launch {
            if (wasVodOrCatchup) {
                flushPlaybackProgress(forceFinished = false)
            }
            if (wasVodOrCatchup || !preferences.value.livePreview) {
                playerSession.stop()
            }
        }
        _shell.update { it.copy(isPlayerFullscreen = false, upNextItem = null) }
    }

    fun toggleFavorite(channel: Channel) {
        viewModelScope.launch {
            val key = ChannelIdentity.channelKey(channel)
            val currentlyFav = key in favoriteKeys.value
            repository.toggleFavorite(key, currentlyFav)
            showToast(if (currentlyFav) "Removed \"${channel.name}\" from favorites" else "Added \"${channel.name}\" to favorites")
        }
    }

    fun selectAspectRatio(mode: AspectRatioMode) {
        playerSession.setAspectRatio(mode)
        val ps = playerState.value
        val key = ChannelIdentity.aspectPreferenceKey(ps.activeChannel, ps.activeVod)
        if (key.isEmpty()) return
        viewModelScope.launch { repository.saveAspectRatio(key, mode) }
    }

    fun selectAudioTrack(index: Int) {
        val pref = playerSession.selectAudioTrack(index) ?: return
        val ps = playerState.value
        val key = ChannelIdentity.playbackPreferenceKey(ps.activeChannel, ps.activeVod)
        if (key.isEmpty()) return
        viewModelScope.launch { repository.saveAudioPref(key, pref) }
    }

    fun selectSubtitleTrack(index: Int) {
        val pref = playerSession.selectSubtitleTrack(index)
        val ps = playerState.value
        val key = ChannelIdentity.playbackPreferenceKey(ps.activeChannel, ps.activeVod)
        if (key.isEmpty()) return
        viewModelScope.launch {
            repository.saveSubtitlePref(key, pref)
            repository.savePickedOnlineSub(key, null)
        }
    }

    fun onDigitPressed(digit: Int) {
        val nextDigits = (_shell.value.numberEntryDigits + digit.toString())
            .takeLast(AppConfig.Player.CHANNEL_NUMBER_MAX_DIGITS)
        _shell.update { it.copy(numberEntryDigits = nextDigits) }
        numberEntryJob?.cancel()
        numberEntryJob = viewModelScope.launch {
            delay(preferences.value.numberEntryTimeoutMs)
            val num = nextDigits.toIntOrNull()
            _shell.update { it.copy(numberEntryDigits = "") }
            if (num != null && num > 0) {
                val all = channels.value
                val target = all.firstOrNull { it.channelNumber == num } ?: all.getOrNull(num - 1)
                if (target != null) {
                    openChannelFullscreen(target)
                } else {
                    showToast("Channel #$num not found")
                }
            }
        }
    }

    fun revealDrawer() = _shell.update { it.copy(drawerVisible = true) }
    fun dismissDrawer() = _shell.update { it.copy(drawerVisible = false) }

    // Up/Down in the menu switch the section under it at once; the menu keeps the keys.
    fun focusSection(section: AppSection) {
        if (_shell.value.activeSection == section) return
        _shell.update {
            it.copy(
                activeSection = section,
                movieDetail = null,
                seriesDetail = null,
                searchIncludeChannels = false,
            )
        }
    }

    fun rememberSearchResult(key: String) = _shell.update { it.copy(searchReturnKey = key) }

    // Back in the search box: the box closes and the section under it returns.
    fun closeSearch() {
        searchJob?.cancel()
        _shell.update {
            it.copy(
                activeSection = it.searchBaseSection,
                searchReturnKey = null,
                searchQuery = "",
                searchMovies = emptyList(),
                searchSeries = emptyList(),
                searchChannels = emptyList(),
                searchIncludeChannels = false,
            )
        }
    }

    fun selectSection(section: AppSection) {
        // Menu Search always searches Movies & Series only (Live has its own Live Search button)
        _shell.update {
            val base = when {
                section != AppSection.SEARCH -> section
                it.activeSection != AppSection.SEARCH -> it.activeSection
                else -> it.searchBaseSection
            }
            it.copy(
                activeSection = section,
                searchBaseSection = base,
                searchReturnKey = null,
                drawerVisible = false,
                isPlayerFullscreen = false,
                showReminderManager = false,
                showParentalControls = false,
                showChannelEditor = false,
                movieDetail = null,
                seriesDetail = null,
                searchIncludeChannels = false,
            )
        }
    }

    fun selectXtreamAccount(accountId: String) {
        viewModelScope.launch {
            preferencesStore.updatePreferences { it.copy(selectedXtreamAccountId = accountId) }
            val acc = playlists.value.firstOrNull { it.id == accountId }
            if (acc != null) preloadAccountCatalog(acc)
        }
    }

    fun onBackInDrawer() {
        val now = System.currentTimeMillis()
        if (now - lastDrawerBackMs <= AppConfig.Navigation.DOUBLE_BACK_EXIT_WINDOW_MS) {
            _shell.update { it.copy(exitRequested = true) }
        } else {
            lastDrawerBackMs = now
            showToast("Press Back again to exit")
        }
    }

    fun showToast(message: String) {
        toastJob?.cancel()
        _shell.update { it.copy(toastMessage = message) }
        toastJob = viewModelScope.launch {
            delay(2600L)
            _shell.update { it.copy(toastMessage = null) }
        }
    }

    private fun encodeTmdbCache(cacheKey: String, data: TmdbMovieDetailsResult): TmdbCacheEntity {
        val castJson = json.encodeToString(data.cast)
        val picksArr = buildJsonArray {
            for (p in data.relatedPicks) {
                add(
                    buildJsonObject {
                        put("tmdbId", p.tmdbId)
                        put("title", p.title)
                        put("originalTitle", p.originalTitle)
                        put("year", p.year)
                        put("score", p.score)
                    },
                )
            }
        }
        return TmdbCacheEntity(
            cacheKey = cacheKey,
            tmdbId = data.tmdbId,
            overview = data.overview,
            castJson = castJson,
            picksJson = buildJsonObject {
                put("picks", picksArr)
                put("imdbId", data.imdbId)
            }.toString(),
            fetchedAt = System.currentTimeMillis(),
        )
    }

    private fun decodeTmdbCache(entity: TmdbCacheEntity): TmdbMovieDetailsResult? = runCatching {
        val cast = json.decodeFromString<List<TmdbCastMember>>(entity.castJson)
        val cached = json.parseToJsonElement(entity.picksJson)
        val fields = cached as? JsonObject
        val picks = (cached as? JsonArray ?: fields?.get("picks") as? JsonArray).orEmpty().mapNotNull { el ->
            val obj = el.jsonObject
            val id = obj["tmdbId"]?.jsonPrimitive?.intOrNull ?: return@mapNotNull null
            RelatedTitles.RelatedPick(
                tmdbId = id,
                title = obj["title"]?.jsonPrimitive?.content.orEmpty(),
                originalTitle = obj["originalTitle"]?.jsonPrimitive?.content.orEmpty(),
                year = obj["year"]?.jsonPrimitive?.intOrNull ?: 0,
                score = obj["score"]?.jsonPrimitive?.doubleOrNull ?: 0.0,
            )
        }
        TmdbMovieDetailsResult(
            tmdbId = entity.tmdbId,
            overview = entity.overview,
            cast = cast,
            relatedPicks = picks,
            imdbId = fields?.get("imdbId")?.jsonPrimitive?.contentOrNull,
        )
    }.getOrNull()

    private fun normalizeTmdbLocale(preference: String): String =
        RelatedTitles.tmdbLanguage(preference, Locale.getDefault().toLanguageTag())

    companion object {
        private const val HOME_MAX_CATEGORY_RAILS = 15
        private const val HOME_RAIL_ITEMS = 25
        private const val TMDB_CACHE_TTL_MS = 7L * 86_400_000L
    }
}

private data class Quad<A, B, C, D>(val first: A, val second: B, val third: C, val fourth: D)
private data class Tuple5<A, B, C, D, E>(val first: A, val second: B, val third: C, val fourth: D, val fifth: E)
