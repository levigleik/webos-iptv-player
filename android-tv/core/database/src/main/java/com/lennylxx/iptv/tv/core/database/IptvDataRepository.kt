package com.lennylxx.iptv.tv.core.database

import android.content.Context
import androidx.room.Room
import com.lennylxx.iptv.tv.core.database.cache.CacheDao
import com.lennylxx.iptv.tv.core.database.cache.CacheDatabase
import com.lennylxx.iptv.tv.core.database.cache.CacheMetadataEntity
import com.lennylxx.iptv.tv.core.database.cache.CachedChannelEntity
import com.lennylxx.iptv.tv.core.database.cache.CachedEpgChannelEntity
import com.lennylxx.iptv.tv.core.database.cache.CachedEpgProgrammeEntity
import com.lennylxx.iptv.tv.core.database.cache.CachedSeriesCategoryEntity
import com.lennylxx.iptv.tv.core.database.cache.CachedSeriesEntity
import com.lennylxx.iptv.tv.core.database.cache.CachedVodCategoryEntity
import com.lennylxx.iptv.tv.core.database.cache.CachedVodEntity
import com.lennylxx.iptv.tv.core.database.cache.ChannelHealthEntity
import com.lennylxx.iptv.tv.core.database.cache.TmdbCacheEntity
import com.lennylxx.iptv.tv.core.database.user.CatalogMarkEntity
import com.lennylxx.iptv.tv.core.database.user.CatchupProgressEntity
import com.lennylxx.iptv.tv.core.database.user.FavoriteEntity
import com.lennylxx.iptv.tv.core.database.user.LiveCategorySnapshotEntity
import com.lennylxx.iptv.tv.core.database.user.MIGRATION_USER_1_2
import com.lennylxx.iptv.tv.core.database.user.ManualEpgSourceEntity
import com.lennylxx.iptv.tv.core.database.user.PlaybackPrefEntity
import com.lennylxx.iptv.tv.core.database.user.PlaylistEntryEntity
import com.lennylxx.iptv.tv.core.database.user.RecentlyWatchedLiveEntity
import com.lennylxx.iptv.tv.core.database.user.ReminderEntity
import com.lennylxx.iptv.tv.core.database.user.ResumeEntity
import com.lennylxx.iptv.tv.core.database.user.SearchHistoryEntity
import com.lennylxx.iptv.tv.core.database.user.SkipIntroPrefEntity
import com.lennylxx.iptv.tv.core.database.user.UploadedPlaylistEntity
import com.lennylxx.iptv.tv.core.database.user.UserDataDao
import com.lennylxx.iptv.tv.core.database.user.UserDataDatabase
import com.lennylxx.iptv.tv.core.database.user.WatchlistEntity
import com.lennylxx.iptv.tv.core.domain.ArabicScript
import com.lennylxx.iptv.tv.core.domain.ChannelIdentity
import com.lennylxx.iptv.tv.core.domain.TextSearch
import com.lennylxx.iptv.tv.core.model.AppConfig
import com.lennylxx.iptv.tv.core.model.AspectRatioMode
import com.lennylxx.iptv.tv.core.model.AudioPref
import com.lennylxx.iptv.tv.core.model.CatalogMark
import com.lennylxx.iptv.tv.core.model.CatalogMarkKind
import com.lennylxx.iptv.tv.core.model.CatchupProgressEntry
import com.lennylxx.iptv.tv.core.model.Channel
import com.lennylxx.iptv.tv.core.model.ChannelHealthRecord
import com.lennylxx.iptv.tv.core.model.ChannelHealthStatus
import com.lennylxx.iptv.tv.core.model.ManualEpgSource
import com.lennylxx.iptv.tv.core.model.ParsedEpg
import com.lennylxx.iptv.tv.core.model.PickedOnlineSub
import com.lennylxx.iptv.tv.core.model.PlaylistEntry
import com.lennylxx.iptv.tv.core.model.PlaylistSourceType
import com.lennylxx.iptv.tv.core.model.Programme
import com.lennylxx.iptv.tv.core.model.Reminder
import com.lennylxx.iptv.tv.core.model.ResumeEntry
import com.lennylxx.iptv.tv.core.model.ResumeKind
import com.lennylxx.iptv.tv.core.model.SeriesCategory
import com.lennylxx.iptv.tv.core.model.SeriesItem
import com.lennylxx.iptv.tv.core.model.SubtitlePref
import com.lennylxx.iptv.tv.core.model.UploadedPlaylistMeta
import com.lennylxx.iptv.tv.core.model.VodCategory
import com.lennylxx.iptv.tv.core.model.VodItem
import com.lennylxx.iptv.tv.core.model.WatchlistEntry
import com.lennylxx.iptv.tv.core.model.WatchlistKind
import com.lennylxx.iptv.tv.core.model.WatchlistOwner
import com.lennylxx.iptv.tv.core.model.XtreamCredentials
import com.lennylxx.iptv.tv.core.model.XtreamLiveCategorySnapshot
import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.android.qualifiers.ApplicationContext
import dagger.hilt.components.SingletonComponent
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import javax.inject.Inject
import javax.inject.Singleton

data class EpgWindowData(
    val programmesByEpgId: Map<String, List<Programme>> = emptyMap(),
    val sourceUrlByEpgId: Map<String, String> = emptyMap(),
    val lowerIdToActual: Map<String, String> = emptyMap(),
    val aliasToEpgId: Map<String, String> = emptyMap(),
    val feedTzOffsetBySource: Map<String, Int> = emptyMap(),
    val minStartMs: Long? = null,
    val maxStopMs: Long? = null,
)

@Module
@InstallIn(SingletonComponent::class)
object DatabaseModule {
    @Provides
    @Singleton
    fun provideUserDataDatabase(@ApplicationContext context: Context): UserDataDatabase =
        Room.databaseBuilder(context, UserDataDatabase::class.java, "user_data.db")
            .addMigrations(MIGRATION_USER_1_2)
            .build()

    @Provides
    @Singleton
    fun provideCacheDatabase(@ApplicationContext context: Context): CacheDatabase =
        Room.databaseBuilder(context, CacheDatabase::class.java, "cache.db")
            .fallbackToDestructiveMigration(dropAllTables = true)
            .build()

    @Provides
    fun provideUserDataDao(db: UserDataDatabase): UserDataDao = db.userDataDao()

    @Provides
    fun provideCacheDao(db: CacheDatabase): CacheDao = db.cacheDao()
}

@Singleton
class IptvDataRepository @Inject constructor(
    private val userDao: UserDataDao,
    private val cacheDao: CacheDao,
) {
    private val json = Json { ignoreUnknownKeys = true }

    // --- Playlists & Favorites ---
    fun observePlaylists(): Flow<List<PlaylistEntry>> =
        userDao.observePlaylists().map { list -> list.map { it.toDomain(json) } }

    suspend fun getPlaylists(): List<PlaylistEntry> =
        userDao.getPlaylists().map { it.toDomain(json) }

    suspend fun savePlaylist(entry: PlaylistEntry, sortOrder: Int = 0) {
        userDao.upsertPlaylist(entry.toEntity(json, sortOrder))
    }

    suspend fun replacePlaylists(entries: List<PlaylistEntry>) {
        userDao.clearPlaylists()
        entries.forEachIndexed { idx, entry ->
            userDao.upsertPlaylist(entry.toEntity(json, idx))
        }
    }

    suspend fun deletePlaylist(id: String) = userDao.deletePlaylist(id)

    // --- Manual XMLTV Sources ---
    fun observeManualEpgSources(): Flow<List<ManualEpgSource>> =
        userDao.observeManualEpgSources().map { list -> list.map { it.toDomain(json) } }

    suspend fun getManualEpgSources(): List<ManualEpgSource> =
        userDao.getManualEpgSources().map { it.toDomain(json) }

    suspend fun saveManualEpgSource(source: ManualEpgSource, sortOrder: Int = 0) {
        userDao.upsertManualEpgSource(
            ManualEpgSourceEntity(
                url = source.url.trim(),
                playlistIdsJson = json.encodeToString(source.playlistIds),
                sortOrder = sortOrder,
            ),
        )
    }

    suspend fun replaceManualEpgSources(sources: List<ManualEpgSource>) {
        userDao.clearManualEpgSources()
        sources.forEachIndexed { idx, src -> saveManualEpgSource(src, idx) }
    }

    suspend fun deleteManualEpgSource(url: String) = userDao.deleteManualEpgSource(url)

    // --- Live Category Snapshots ---
    suspend fun getLiveCategorySnapshot(playlistId: String): XtreamLiveCategorySnapshot? {
        val row = userDao.getLiveCategorySnapshot(playlistId) ?: return null
        return XtreamLiveCategorySnapshot(
            knownIds = runCatching { json.decodeFromString<List<String>>(row.knownIdsJson) }.getOrDefault(emptyList()),
            announcedIds = runCatching { json.decodeFromString<List<String>>(row.announcedIdsJson) }.getOrDefault(emptyList()),
            counts = runCatching { json.decodeFromString<Map<String, Int>>(row.countsJson) }.getOrDefault(emptyMap()),
        )
    }

    suspend fun saveLiveCategorySnapshot(playlistId: String, snapshot: XtreamLiveCategorySnapshot) {
        userDao.upsertLiveCategorySnapshot(
            LiveCategorySnapshotEntity(
                playlistId = playlistId,
                knownIdsJson = json.encodeToString(snapshot.knownIds),
                announcedIdsJson = json.encodeToString(snapshot.announcedIds),
                countsJson = json.encodeToString(snapshot.counts),
            ),
        )
    }

    // --- Uploaded Playlists ---
    fun observeUploadedPlaylists(): Flow<List<UploadedPlaylistMeta>> =
        userDao.observeUploadedPlaylists().map { list ->
            list.map { UploadedPlaylistMeta(it.id, it.name, it.channelCount, it.uploadedAt, it.filePath) }
        }

    suspend fun getUploadedPlaylists(): List<UploadedPlaylistMeta> =
        userDao.getUploadedPlaylists().map { UploadedPlaylistMeta(it.id, it.name, it.channelCount, it.uploadedAt, it.filePath) }

    suspend fun saveUploadedPlaylist(meta: UploadedPlaylistMeta) {
        userDao.upsertUploadedPlaylist(
            UploadedPlaylistEntity(meta.id, meta.name, meta.filePath, meta.count, meta.uploadedAt),
        )
    }

    suspend fun deleteUploadedPlaylist(id: String) = userDao.deleteUploadedPlaylist(id)

    fun observeFavoriteKeys(): Flow<Set<String>> =
        userDao.observeFavorites().map { it.toSet() }

    suspend fun toggleFavorite(channelKey: String, isCurrentlyFavorite: Boolean) {
        if (isCurrentlyFavorite) userDao.removeFavorite(channelKey)
        else userDao.addFavorite(FavoriteEntity(channelKey, System.currentTimeMillis()))
    }

    fun observeRecentlyWatchedKeys(): Flow<List<String>> =
        userDao.observeRecentlyWatchedLive().map { list -> list.map { it.channelKey } }

    suspend fun recordLiveWatch(channelKey: String) {
        userDao.upsertRecentlyWatchedLive(RecentlyWatchedLiveEntity(channelKey, System.currentTimeMillis()))
    }

    suspend fun clearRecentlyWatched() {
        userDao.clearRecentlyWatchedLive()
        userDao.clearAllCatchupProgress()
    }

    // --- Per-stream Playback Preferences, Subtitle Offset, Picked Online Sub & Skip Intro ---
    suspend fun getAspectRatio(scopeKey: String): AspectRatioMode =
        AspectRatioMode.fromId(userDao.getPlaybackPref(scopeKey)?.aspectRatio)

    suspend fun saveAspectRatio(scopeKey: String, mode: AspectRatioMode) {
        val prev = userDao.getPlaybackPref(scopeKey) ?: PlaybackPrefEntity(scopeKey = scopeKey)
        userDao.upsertPlaybackPref(prev.copy(aspectRatio = mode.id))
    }

    suspend fun getAudioPref(scopeKey: String): AudioPref? {
        val pref = userDao.getPlaybackPref(scopeKey) ?: return null
        if (pref.audioName.isNullOrEmpty() && pref.audioLang.isNullOrEmpty()) return null
        return AudioPref(pref.audioName.orEmpty(), pref.audioLang.orEmpty())
    }

    suspend fun saveAudioPref(scopeKey: String, audio: AudioPref) {
        val prev = userDao.getPlaybackPref(scopeKey) ?: PlaybackPrefEntity(scopeKey = scopeKey)
        userDao.upsertPlaybackPref(prev.copy(audioName = audio.name, audioLang = audio.lang))
    }

    suspend fun getSubtitlePref(scopeKey: String): SubtitlePref? {
        val pref = userDao.getPlaybackPref(scopeKey) ?: return null
        if (pref.subOff == null && pref.subName.isNullOrEmpty() && pref.subLang.isNullOrEmpty()) return null
        return SubtitlePref(
            off = pref.subOff == true,
            name = pref.subName.orEmpty(),
            lang = pref.subLang.orEmpty(),
            cc = pref.subCc,
        )
    }

    suspend fun saveSubtitlePref(scopeKey: String, sub: SubtitlePref) {
        val prev = userDao.getPlaybackPref(scopeKey) ?: PlaybackPrefEntity(scopeKey = scopeKey)
        userDao.upsertPlaybackPref(
            prev.copy(subOff = sub.off, subCc = sub.cc, subName = sub.name, subLang = sub.lang),
        )
    }

    suspend fun getSubtitleOffsetSecs(scopeKey: String): Double =
        userDao.getPlaybackPref(scopeKey)?.subOffsetSecs ?: 0.0

    suspend fun saveSubtitleOffsetSecs(scopeKey: String, offsetSecs: Double) {
        val prev = userDao.getPlaybackPref(scopeKey) ?: PlaybackPrefEntity(scopeKey = scopeKey)
        userDao.upsertPlaybackPref(prev.copy(subOffsetSecs = offsetSecs))
    }

    suspend fun getPickedOnlineSub(scopeKey: String): PickedOnlineSub? {
        val raw = userDao.getPlaybackPref(scopeKey)?.pickedOnlineSubJson ?: return null
        return runCatching { json.decodeFromString<PickedOnlineSub>(raw) }.getOrNull()
    }

    suspend fun savePickedOnlineSub(scopeKey: String, picked: PickedOnlineSub?) {
        val prev = userDao.getPlaybackPref(scopeKey) ?: PlaybackPrefEntity(scopeKey = scopeKey)
        userDao.upsertPlaybackPref(prev.copy(pickedOnlineSubJson = picked?.let { json.encodeToString(it) }))
    }

    suspend fun getSkipIntroSeconds(accountId: String, seriesId: String): Int =
        userDao.getSkipIntroPref(accountId, seriesId)?.seconds ?: AppConfig.Player.SKIP_INTRO_DEFAULT_SECS

    suspend fun saveSkipIntroSeconds(accountId: String, seriesId: String, seconds: Int) {
        userDao.upsertSkipIntroPref(SkipIntroPrefEntity(accountId, seriesId, seconds))
    }

    // --- Search History ---
    fun observeSearchHistory(): Flow<List<String>> =
        userDao.observeSearchHistory(AppConfig.Search.HISTORY_MAX_ENTRIES)

    suspend fun addSearchHistory(query: String) {
        val clean = query.trim()
        if (clean.length < 2) return
        userDao.upsertSearchHistory(SearchHistoryEntity(clean, System.currentTimeMillis()))
    }

    suspend fun clearSearchHistory() = userDao.clearSearchHistory()

    // --- Continue Watching (Resume) ---
    fun observeResume(accountId: String): Flow<List<ResumeEntry>> =
        userDao.observeResumeForAccount(accountId, AppConfig.Xtream.RESUME_MAX_ITEMS)
            .map { list -> list.map { it.toDomain(json) } }

    suspend fun getResume(accountId: String, kind: ResumeKind, itemId: String): ResumeEntry? =
        userDao.getResume(accountId, kind.name, itemId)?.toDomain(json)

    suspend fun saveResume(entry: ResumeEntry) {
        userDao.upsertResume(entry.toEntity(json))
    }

    suspend fun deleteResume(accountId: String, kind: ResumeKind, itemId: String) {
        userDao.deleteResume(accountId, kind.name, itemId)
    }

    suspend fun clearResumeForAccount(accountId: String) {
        userDao.clearResumeForAccount(accountId)
    }

    suspend fun clearAllResume() = userDao.clearAllResume()

    // --- Watchlist ---
    fun observeWatchlist(accountId: String, kind: WatchlistKind): Flow<List<WatchlistEntry>> =
        userDao.observeWatchlist(accountId, kind.name, AppConfig.Xtream.WATCHLIST_MAX_ITEMS)
            .map { list -> list.map { it.toDomain() } }

    suspend fun upsertWatchlist(entry: WatchlistEntry) {
        userDao.upsertWatchlist(entry.toEntity())
    }

    suspend fun removeWatchlist(accountId: String, kind: WatchlistKind, itemId: String) {
        userDao.deleteWatchlist(accountId, kind.name, itemId)
    }

    suspend fun clearWatchlist(accountId: String, kind: WatchlistKind) {
        userDao.clearWatchlist(accountId, kind.name)
    }

    // --- Catalog Marks (Watched / Hidden) ---
    fun observeCatalogMarks(accountId: String): Flow<List<CatalogMark>> =
        userDao.observeCatalogMarks(accountId).map { list -> list.map { it.toDomain() } }

    suspend fun saveCatalogMark(mark: CatalogMark) {
        userDao.upsertCatalogMark(mark.toEntity())
    }

    suspend fun saveCatalogMarks(marks: List<CatalogMark>) {
        userDao.upsertCatalogMarks(marks.map { it.toEntity() })
    }

    // --- Catch-up Progress ---
    fun observeCatchupProgress(): Flow<List<CatchupProgressEntry>> =
        userDao.observeAllCatchupProgress().map { list -> list.map { it.toDomain() } }

    suspend fun getCatchupProgress(channelKey: String, progStartMs: Long): CatchupProgressEntry? =
        userDao.getCatchupProgress(channelKey, progStartMs)?.toDomain()

    suspend fun saveCatchupProgress(entry: CatchupProgressEntry) {
        userDao.upsertCatchupProgress(entry.toEntity())
    }

    suspend fun pruneExpiredCatchup(cutoffMs: Long) {
        userDao.pruneExpiredCatchupProgress(cutoffMs)
    }

    // --- Reminders ---
    fun observeReminders(): Flow<List<Reminder>> =
        userDao.observeReminders().map { list -> list.map { it.toDomain(json) } }

    suspend fun getReminders(): List<Reminder> =
        userDao.getReminders().map { it.toDomain(json) }

    suspend fun saveReminder(reminder: Reminder) {
        userDao.upsertReminder(reminder.toEntity(json))
    }

    suspend fun deleteReminder(channelKey: String, startMs: Long) {
        userDao.deleteReminder(channelKey, startMs)
    }

    suspend fun prunePastReminders(nowMs: Long = System.currentTimeMillis()) {
        userDao.prunePastReminders(nowMs)
    }

    // --- Cached Channels & FTS ---
    fun observeCachedChannels(hideArabic: Boolean): Flow<List<Channel>> =
        cacheDao.observeChannels(hideArabic).map { list -> list.map { it.toDomain(json) } }

    suspend fun getCachedChannels(hideArabic: Boolean): List<Channel> =
        cacheDao.getChannels(hideArabic).map { it.toDomain(json) }

    suspend fun replaceCachedChannels(channels: List<Channel>) {
        val entities = channels.mapIndexed { idx, ch -> ch.toCacheEntity(json, idx) }
        cacheDao.replaceAllChannels(entities)
    }

    suspend fun searchChannels(query: String, hideArabic: Boolean, limit: Int = 200): List<Channel> {
        val ftsQuery = toFtsPrefixQuery(query) ?: return emptyList()
        val folded = TextSearch.foldSearchText(query)
        return cacheDao.searchChannelsFts(ftsQuery, hideArabic, limit)
            .map { it.toDomain(json) }
            .sortedByDescending { TextSearch.rankScore(it.name, folded) }
    }

    // --- Channel Health ---
    fun observeChannelHealth(): Flow<Map<String, ChannelHealthRecord>> =
        cacheDao.observeAllHealth().map { list -> list.associate { it.channelKey to it.toDomain() } }

    suspend fun saveChannelHealthBatch(records: Map<String, ChannelHealthRecord>) {
        if (records.isEmpty()) return
        cacheDao.upsertHealth(records.map { (k, v) -> v.toEntity(k) })
    }

    suspend fun clearChannelHealth() = cacheDao.clearAllHealth()

    // --- TMDB Disk Cache ---
    suspend fun getTmdbCache(cacheKey: String): TmdbCacheEntity? = cacheDao.getTmdbCache(cacheKey)

    suspend fun saveTmdbCache(entry: TmdbCacheEntity) = cacheDao.upsertTmdbCache(entry)

    // --- Cached EPG (with channel aliases & source TZ offsets) ---
    suspend fun replaceEpgForSource(sourceUrl: String, parsed: ParsedEpg) {
        val channelRows = parsed.channels.map { (epgId, ch) ->
            CachedEpgChannelEntity(
                sourceUrl = sourceUrl,
                epgId = epgId,
                name = ch.name,
                aliasesJson = json.encodeToString(ch.aliases),
                icon = ch.icon,
            )
        }
        val rows = mutableListOf<CachedEpgProgrammeEntity>()
        for ((epgId, list) in parsed.programmes) {
            for (p in list) {
                rows.add(
                    CachedEpgProgrammeEntity(
                        sourceUrl = sourceUrl,
                        epgId = epgId,
                        startMs = p.startMs,
                        stopMs = p.stopMs,
                        title = p.title,
                        description = p.description,
                        category = p.category,
                        icon = p.icon,
                        catchupId = p.catchupId,
                    ),
                )
            }
        }
        cacheDao.replaceEpgForSource(sourceUrl, channelRows, rows)
        cacheDao.upsertMetadata(
            CacheMetadataEntity(
                resourceKey = "epg:$sourceUrl",
                fetchedAt = System.currentTimeMillis(),
                itemCount = rows.size,
                tzOffsetMinutes = parsed.tzOffsetMinutes,
            ),
        )
    }

    suspend fun getEpgForChannel(epgId: String, fromMs: Long, toMs: Long): List<Programme> =
        cacheDao.getProgrammesForChannel(epgId, fromMs, toMs).map { it.toDomain() }

    suspend fun getEpgWindow(fromMs: Long, toMs: Long): Map<String, List<Programme>> {
        val rows = cacheDao.getProgrammesInWindow(fromMs, toMs)
        return rows.groupBy({ it.epgId }) { it.toDomain() }
    }

    suspend fun getEpgWindowRich(fromMs: Long, toMs: Long): EpgWindowData {
        val rows = cacheDao.getProgrammesInWindow(fromMs, toMs)
        val byEpgId = linkedMapOf<String, MutableList<Programme>>()
        val sourceByEpgId = linkedMapOf<String, String>()
        val lowerToActual = linkedMapOf<String, String>()
        for (row in rows) {
            byEpgId.getOrPut(row.epgId) { mutableListOf() }.add(row.toDomain())
            sourceByEpgId.putIfAbsent(row.epgId, row.sourceUrl)
            lowerToActual.putIfAbsent(row.epgId.lowercase(), row.epgId)
        }
        val aliasMap = linkedMapOf<String, String>()
        for (ch in cacheDao.getAllEpgChannels()) {
            lowerToActual.putIfAbsent(ch.epgId.lowercase(), ch.epgId)
            val foldedMain = TextSearch.foldSearchText(ch.name)
            if (foldedMain.isNotEmpty()) aliasMap.putIfAbsent(foldedMain, ch.epgId)
            val aliases = runCatching { json.decodeFromString<List<String>>(ch.aliasesJson) }.getOrDefault(emptyList())
            for (alias in aliases) {
                val folded = TextSearch.foldSearchText(alias)
                if (folded.isNotEmpty()) aliasMap.putIfAbsent(folded, ch.epgId)
            }
        }
        val tzBySource = cacheDao.getAllEpgMetadata()
            .mapNotNull { m -> m.tzOffsetMinutes?.let { m.resourceKey.removePrefix("epg:") to it } }
            .toMap()
        val bounds = cacheDao.getEpgTimeBounds()
        return EpgWindowData(
            programmesByEpgId = byEpgId,
            sourceUrlByEpgId = sourceByEpgId,
            lowerIdToActual = lowerToActual,
            aliasToEpgId = aliasMap,
            feedTzOffsetBySource = tzBySource,
            minStartMs = bounds?.minStartMs,
            maxStopMs = bounds?.maxStopMs,
        )
    }

    suspend fun searchEpgProgrammes(query: String, fromMs: Long, limit: Int = 200): List<Pair<String, Programme>> {
        val clean = query.trim()
        if (clean.isEmpty()) return emptyList()
        return cacheDao.searchProgrammes("%$clean%", fromMs, limit).map { it.epgId to it.toDomain() }
    }

    // --- Cached Xtream VOD & Series + Low-RAM SQL Queries + FTS ---
    fun observeVodCategories(accountId: String, hideArabic: Boolean): Flow<List<VodCategory>> =
        cacheDao.observeVodCategories(accountId, hideArabic).map { list -> list.map { VodCategory(it.categoryId, it.name) } }

    suspend fun replaceVodCategories(accountId: String, categories: List<VodCategory>) {
        cacheDao.replaceVodCategories(
            accountId,
            categories.mapIndexed { idx, c ->
                CachedVodCategoryEntity(accountId, c.id, c.name, ArabicScript.hasArabicScript(c.name), idx)
            },
        )
    }

    fun observeSeriesCategories(accountId: String, hideArabic: Boolean): Flow<List<SeriesCategory>> =
        cacheDao.observeSeriesCategories(accountId, hideArabic).map { list -> list.map { SeriesCategory(it.categoryId, it.name) } }

    suspend fun replaceSeriesCategories(accountId: String, categories: List<SeriesCategory>) {
        cacheDao.replaceSeriesCategories(
            accountId,
            categories.mapIndexed { idx, c ->
                CachedSeriesCategoryEntity(accountId, c.id, c.name, ArabicScript.hasArabicScript(c.name), idx)
            },
        )
    }

    fun observeVodItems(accountId: String, hideArabic: Boolean): Flow<List<VodItem>> =
        cacheDao.observeVodForAccount(accountId, hideArabic).map { list -> list.map { it.toDomain() } }

    suspend fun getVodCategoryCounts(accountId: String, hideArabic: Boolean): Map<String, Int> =
        cacheDao.getVodCategoryCounts(accountId, hideArabic).associate { it.categoryId to it.itemCount }

    suspend fun getVodByCategory(accountId: String, categoryId: String, hideArabic: Boolean, limit: Int = 5000): List<VodItem> =
        cacheDao.getVodByCategory(accountId, categoryId, hideArabic, limit).map { it.toDomain() }

    suspend fun getVodPage(accountId: String, hideArabic: Boolean, limit: Int = 500, offset: Int = 0): List<VodItem> =
        cacheDao.getVodPage(accountId, hideArabic, limit, offset).map { it.toDomain() }

    suspend fun getVodByStreamIds(accountId: String, streamIds: List<String>): List<VodItem> =
        if (streamIds.isEmpty()) emptyList() else cacheDao.getVodByStreamIds(accountId, streamIds).map { it.toDomain() }

    suspend fun getVodByTmdbIds(accountId: String, tmdbIds: List<String>, hideArabic: Boolean): List<VodItem> =
        if (tmdbIds.isEmpty()) emptyList() else cacheDao.getVodByTmdbIds(accountId, tmdbIds, hideArabic).map { it.toDomain() }

    suspend fun getVodByNameLike(accountId: String, foldedPrefix: String, hideArabic: Boolean, limit: Int = 50): List<VodItem> {
        val clean = foldedPrefix.trim()
        if (clean.isEmpty()) return emptyList()
        return cacheDao.getVodByNameLike(accountId, "$clean%", hideArabic, limit).map { it.toDomain() }
    }

    suspend fun clearVodForAccount(accountId: String) = cacheDao.clearVodForAccount(accountId)

    suspend fun insertVodBatch(items: List<VodItem>) {
        val entities = items.map { item ->
            CachedVodEntity(
                accountId = item.accountId,
                streamId = item.streamId,
                name = item.name,
                normalizedName = TextSearch.foldSearchText(item.name),
                poster = item.poster,
                rating = item.rating,
                categoryId = item.categoryId,
                containerExtension = item.containerExtension,
                addedAt = item.addedAt,
                year = item.year,
                genre = item.genre,
                tmdbId = item.tmdbId,
                isArabic = ArabicScript.hasArabicScript(item.name),
            )
        }
        cacheDao.insertVodBatch(entities)
    }

    suspend fun searchVod(accountId: String, query: String, hideArabic: Boolean, limit: Int = 200): List<VodItem> {
        val ftsQuery = toFtsPrefixQuery(query) ?: return emptyList()
        val folded = TextSearch.foldSearchText(query)
        return cacheDao.searchVodFts(accountId, ftsQuery, hideArabic, limit)
            .map { it.toDomain() }
            .sortedByDescending { TextSearch.rankScore(it.name, folded) }
    }

    fun observeSeriesItems(accountId: String, hideArabic: Boolean): Flow<List<SeriesItem>> =
        cacheDao.observeSeriesForAccount(accountId, hideArabic).map { list -> list.map { it.toDomain() } }

    suspend fun getSeriesCategoryCounts(accountId: String, hideArabic: Boolean): Map<String, Int> =
        cacheDao.getSeriesCategoryCounts(accountId, hideArabic).associate { it.categoryId to it.itemCount }

    suspend fun getSeriesByCategory(accountId: String, categoryId: String, hideArabic: Boolean, limit: Int = 5000): List<SeriesItem> =
        cacheDao.getSeriesByCategory(accountId, categoryId, hideArabic, limit).map { it.toDomain() }

    suspend fun getSeriesPage(accountId: String, hideArabic: Boolean, limit: Int = 500, offset: Int = 0): List<SeriesItem> =
        cacheDao.getSeriesPage(accountId, hideArabic, limit, offset).map { it.toDomain() }

    suspend fun getSeriesByIds(accountId: String, seriesIds: List<String>): List<SeriesItem> =
        if (seriesIds.isEmpty()) emptyList() else cacheDao.getSeriesByIds(accountId, seriesIds).map { it.toDomain() }

    suspend fun clearSeriesForAccount(accountId: String) = cacheDao.clearSeriesForAccount(accountId)

    suspend fun insertSeriesBatch(items: List<SeriesItem>) {
        val entities = items.map { item ->
            CachedSeriesEntity(
                accountId = item.accountId,
                seriesId = item.seriesId,
                name = item.name,
                normalizedName = TextSearch.foldSearchText(item.name),
                poster = item.poster,
                rating = item.rating,
                categoryId = item.categoryId,
                addedAt = item.addedAt,
                year = item.year,
                genre = item.genre,
                tmdbId = item.tmdbId,
                isArabic = ArabicScript.hasArabicScript(item.name),
            )
        }
        cacheDao.insertSeriesBatch(entities)
    }

    suspend fun searchSeries(accountId: String, query: String, hideArabic: Boolean, limit: Int = 200): List<SeriesItem> {
        val ftsQuery = toFtsPrefixQuery(query) ?: return emptyList()
        val folded = TextSearch.foldSearchText(query)
        return cacheDao.searchSeriesFts(accountId, ftsQuery, hideArabic, limit)
            .map { it.toDomain() }
            .sortedByDescending { TextSearch.rankScore(it.name, folded) }
    }

    suspend fun getCacheMetadata(resourceKey: String): CacheMetadataEntity? = cacheDao.getMetadata(resourceKey)

    suspend fun saveCacheMetadata(meta: CacheMetadataEntity) = cacheDao.upsertMetadata(meta)

    suspend fun clearDisposableCachesOnly() {
        cacheDao.clearAllVod()
        cacheDao.clearAllSeries()
        cacheDao.clearAllVodCategories()
        cacheDao.clearAllSeriesCategories()
        cacheDao.clearAllEpg()
        cacheDao.clearAllEpgChannels()
        cacheDao.clearAllHealth()
        cacheDao.clearAllTmdbCache()
        cacheDao.clearAllMetadata()
    }

    suspend fun clearAllUserAndCacheData() {
        clearDisposableCachesOnly()
        cacheDao.clearChannels()
        userDao.clearPlaylists()
        userDao.clearManualEpgSources()
        userDao.clearLiveCategorySnapshots()
        userDao.clearUploadedPlaylists()
        userDao.clearFavorites()
        userDao.clearRecentlyWatchedLive()
        userDao.clearPlaybackPrefs()
        userDao.clearSkipIntroPrefs()
        userDao.clearSearchHistory()
        userDao.clearAllResume()
        userDao.clearAllWatchlist()
        userDao.clearAllCatalogMarks()
        userDao.clearAllCatchupProgress()
        userDao.clearAllReminders()
    }

    companion object {
        private val NON_WORD_UNICODE = Regex("""[^\p{L}\p{N}]""")

        fun toFtsPrefixQuery(raw: String): String? {
            val tokens = TextSearch.foldSearchText(raw)
                .split(' ')
                .map { it.replace(NON_WORD_UNICODE, "") }
                .filter { it.isNotEmpty() }
            if (tokens.isEmpty()) return null
            return tokens.joinToString(" ") { "$it*" }
        }
    }
}

private fun PlaylistEntryEntity.toDomain(json: Json): PlaylistEntry = PlaylistEntry(
    id = id,
    name = name,
    url = url,
    source = runCatching { PlaylistSourceType.valueOf(source) }.getOrDefault(PlaylistSourceType.URL),
    enabled = enabled,
    xtream = xtreamJson?.let { runCatching { json.decodeFromString<XtreamCredentials>(it) }.getOrNull() },
    count = count,
    revision = revision,
)

private fun PlaylistEntry.toEntity(json: Json, sortOrder: Int): PlaylistEntryEntity = PlaylistEntryEntity(
    id = id,
    name = name,
    url = url,
    source = source.name,
    enabled = enabled,
    xtreamJson = xtream?.let { json.encodeToString(it) },
    count = count,
    revision = revision,
    sortOrder = sortOrder,
)

private fun ManualEpgSourceEntity.toDomain(json: Json): ManualEpgSource = ManualEpgSource(
    url = url,
    playlistIds = runCatching { json.decodeFromString<List<String>>(playlistIdsJson) }.getOrDefault(emptyList()),
)

private fun ChannelHealthEntity.toDomain(): ChannelHealthRecord = ChannelHealthRecord(
    status = runCatching { ChannelHealthStatus.valueOf(status) }.getOrDefault(ChannelHealthStatus.SUSPECT),
    consecutiveFailures = consecutiveFailures,
    lastCheckedAt = lastCheckedAt,
    lastHealthyAt = lastHealthyAt,
    latencyMs = latencyMs,
    error = error,
)

private fun ChannelHealthRecord.toEntity(channelKey: String): ChannelHealthEntity = ChannelHealthEntity(
    channelKey = channelKey,
    status = status.name,
    consecutiveFailures = consecutiveFailures,
    lastCheckedAt = lastCheckedAt,
    lastHealthyAt = lastHealthyAt,
    latencyMs = latencyMs,
    error = error,
)

private fun ResumeEntity.toDomain(json: Json): ResumeEntry = ResumeEntry(
    accountId = accountId,
    kind = runCatching { ResumeKind.valueOf(kind) }.getOrDefault(ResumeKind.VOD),
    itemId = itemId,
    name = name,
    poster = poster,
    ext = ext,
    positionSecs = positionSecs,
    durationSecs = durationSecs,
    updatedAt = updatedAt,
    season = season,
    episode = episode,
    categoryId = categoryId,
    watchlistOwner = payloadJson?.let { runCatching { json.decodeFromString<WatchlistOwner>(it) }.getOrNull() },
)

private fun ResumeEntry.toEntity(json: Json): ResumeEntity = ResumeEntity(
    accountId = accountId,
    kind = kind.name,
    itemId = itemId,
    name = name,
    poster = poster,
    ext = ext,
    positionSecs = positionSecs,
    durationSecs = durationSecs,
    updatedAt = updatedAt,
    season = season,
    episode = episode,
    categoryId = categoryId,
    payloadJson = watchlistOwner?.let { json.encodeToString(it) },
)

private fun WatchlistEntity.toDomain(): WatchlistEntry = WatchlistEntry(
    accountId = accountId,
    kind = runCatching { WatchlistKind.valueOf(kind) }.getOrDefault(WatchlistKind.VOD),
    itemId = itemId,
    name = name,
    poster = poster,
    rating = rating,
    categoryId = categoryId,
    containerExtension = containerExtension,
    addedAt = addedAt,
)

private fun WatchlistEntry.toEntity(): WatchlistEntity = WatchlistEntity(
    accountId = accountId,
    kind = kind.name,
    itemId = itemId,
    name = name,
    poster = poster,
    rating = rating,
    categoryId = categoryId,
    containerExtension = containerExtension,
    addedAt = addedAt,
)

private fun CatalogMarkEntity.toDomain(): CatalogMark = CatalogMark(
    accountId = accountId,
    kind = runCatching { CatalogMarkKind.valueOf(kind) }.getOrDefault(CatalogMarkKind.VOD),
    itemId = itemId,
    watched = watched,
    hidden = hidden,
    updatedAt = updatedAt,
)

private fun CatalogMark.toEntity(): CatalogMarkEntity = CatalogMarkEntity(
    accountId = accountId,
    kind = kind.name,
    itemId = itemId,
    watched = watched,
    hidden = hidden,
    updatedAt = updatedAt,
)

private fun CatchupProgressEntity.toDomain(): CatchupProgressEntry = CatchupProgressEntry(
    channelKey = channelKey,
    progStartMs = progStartMs,
    progEndMs = progEndMs,
    epgSourceUrl = epgSourceUrl,
    title = title,
    description = description,
    icon = icon,
    catchupId = catchupId,
    positionSecs = positionSecs,
    durationSecs = durationSecs,
    updatedAt = updatedAt,
    completed = completed,
)

private fun CatchupProgressEntry.toEntity(): CatchupProgressEntity = CatchupProgressEntity(
    channelKey = channelKey,
    progStartMs = progStartMs,
    progEndMs = progEndMs,
    epgSourceUrl = epgSourceUrl,
    title = title,
    description = description,
    icon = icon,
    catchupId = catchupId,
    positionSecs = positionSecs,
    durationSecs = durationSecs,
    updatedAt = updatedAt,
    completed = completed,
)

private fun ReminderEntity.toDomain(json: Json): Reminder = Reminder(
    channelKey = channelKey,
    channelName = channelName,
    playlistIds = runCatching { json.decodeFromString<List<String>>(playlistIdsJson) }.getOrDefault(emptyList()),
    epgSourceUrl = epgSourceUrl,
    title = title,
    startMs = startMs,
    stopMs = stopMs,
    answered = answered,
)

private fun Reminder.toEntity(json: Json): ReminderEntity = ReminderEntity(
    channelKey = channelKey,
    startMs = startMs,
    stopMs = stopMs,
    channelName = channelName,
    title = title,
    playlistIdsJson = json.encodeToString(playlistIds),
    epgSourceUrl = epgSourceUrl,
    answered = answered,
)

private fun Channel.toCacheEntity(json: Json, index: Int): CachedChannelEntity = CachedChannelEntity(
    channelKey = ChannelIdentity.channelKey(this),
    epgId = id,
    name = name,
    normalizedName = TextSearch.foldSearchText(name),
    logo = logo,
    groupName = group,
    url = url,
    urlSuffix = urlSuffix,
    httpHeadersJson = httpHeaders?.let { json.encodeToString(it) },
    extrasJson = extras?.let { json.encodeToString(it) },
    playlistIdsJson = json.encodeToString(playlistIds),
    channelNumber = channelNumber,
    tvgShift = tvgShift,
    radio = radio,
    catchup = catchup,
    catchupSource = catchupSource,
    catchupAccountId = catchupAccountId,
    catchupStreamId = catchupStreamId,
    catchupDays = catchupDays,
    catchupCorrection = catchupCorrection,
    seekPreview = seekPreview,
    isArabic = ArabicScript.hasArabicScript(name) || ArabicScript.hasArabicScript(group),
    positionIndex = index,
)

private fun CachedChannelEntity.toDomain(json: Json): Channel = Channel(
    id = epgId,
    name = name,
    logo = logo,
    group = groupName,
    url = url,
    urlSuffix = urlSuffix,
    httpHeaders = httpHeadersJson?.let { runCatching { json.decodeFromString<Map<String, String>>(it) }.getOrNull() },
    extras = extrasJson?.let { runCatching { json.decodeFromString<Map<String, String>>(it) }.getOrNull() },
    playlistIds = runCatching { json.decodeFromString<List<String>>(playlistIdsJson) }.getOrDefault(emptyList()),
    channelNumber = channelNumber,
    tvgShift = tvgShift,
    radio = radio,
    catchup = catchup,
    catchupSource = catchupSource,
    catchupAccountId = catchupAccountId,
    catchupStreamId = catchupStreamId,
    catchupDays = catchupDays,
    catchupCorrection = catchupCorrection,
    seekPreview = seekPreview,
)

private fun CachedEpgProgrammeEntity.toDomain(): Programme = Programme(
    startMs = startMs,
    stopMs = stopMs,
    title = title,
    description = description,
    category = category,
    icon = icon,
    catchupId = catchupId,
)

private fun CachedVodEntity.toDomain(): VodItem = VodItem(
    accountId = accountId,
    streamId = streamId,
    name = name,
    poster = poster,
    rating = rating,
    categoryId = categoryId,
    containerExtension = containerExtension,
    addedAt = addedAt,
    year = year,
    genre = genre,
    tmdbId = tmdbId,
)

private fun CachedSeriesEntity.toDomain(): SeriesItem = SeriesItem(
    accountId = accountId,
    seriesId = seriesId,
    name = name,
    poster = poster,
    rating = rating,
    categoryId = categoryId,
    addedAt = addedAt,
    year = year,
    genre = genre,
    tmdbId = tmdbId,
)
