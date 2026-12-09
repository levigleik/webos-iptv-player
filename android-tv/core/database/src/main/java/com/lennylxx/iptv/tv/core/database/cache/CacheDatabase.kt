package com.lennylxx.iptv.tv.core.database.cache

import androidx.room.Dao
import androidx.room.Database
import androidx.room.Entity
import androidx.room.Fts4
import androidx.room.Index
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.PrimaryKey
import androidx.room.Query
import androidx.room.RoomDatabase
import androidx.room.Transaction
import kotlinx.coroutines.flow.Flow

data class CategoryCountRow(
    val categoryId: String,
    val itemCount: Int,
)

data class EpgTimeBoundsRow(
    val minStartMs: Long?,
    val maxStopMs: Long?,
)

@Entity(
    tableName = "cached_channels",
    indices = [
        Index(value = ["groupName"]),
        Index(value = ["isArabic"]),
        Index(value = ["positionIndex"]),
    ],
)
data class CachedChannelEntity(
    @PrimaryKey(autoGenerate = true) val rowId: Long = 0,
    val channelKey: String,
    val epgId: String,
    val name: String,
    val normalizedName: String,
    val logo: String,
    val groupName: String,
    val url: String,
    val urlSuffix: String? = null,
    val httpHeadersJson: String? = null,
    val extrasJson: String? = null,
    val playlistIdsJson: String = "[]",
    val channelNumber: Int? = null,
    val tvgShift: Double? = null,
    val radio: Boolean = false,
    val catchup: String = "",
    val catchupSource: String = "",
    val catchupAccountId: String? = null,
    val catchupStreamId: String? = null,
    val catchupDays: Int = 0,
    val catchupCorrection: Double? = null,
    val seekPreview: String? = null,
    val isArabic: Boolean = false,
    val positionIndex: Int = 0,
)

@Fts4(contentEntity = CachedChannelEntity::class)
@Entity(tableName = "cached_channels_fts")
data class CachedChannelFts(
    val name: String,
    val normalizedName: String,
)

@Entity(
    tableName = "cached_vod_categories",
    primaryKeys = ["accountId", "categoryId"],
)
data class CachedVodCategoryEntity(
    val accountId: String,
    val categoryId: String,
    val name: String,
    val isArabic: Boolean = false,
    val sortOrder: Int = 0,
)

@Entity(
    tableName = "cached_series_categories",
    primaryKeys = ["accountId", "categoryId"],
)
data class CachedSeriesCategoryEntity(
    val accountId: String,
    val categoryId: String,
    val name: String,
    val isArabic: Boolean = false,
    val sortOrder: Int = 0,
)

@Entity(
    tableName = "cached_vod_items",
    indices = [
        Index(value = ["accountId", "categoryId"]),
        Index(value = ["accountId", "isArabic"]),
        Index(value = ["accountId", "streamId"]),
        Index(value = ["accountId", "tmdbId"]),
    ],
)
data class CachedVodEntity(
    @PrimaryKey(autoGenerate = true) val rowId: Long = 0,
    val accountId: String,
    val streamId: String,
    val name: String,
    val normalizedName: String,
    val poster: String,
    val rating: String,
    val categoryId: String,
    val containerExtension: String,
    val addedAt: Long? = null,
    val year: Int? = null,
    val genre: String? = null,
    val tmdbId: String? = null,
    val isArabic: Boolean = false,
)

@Fts4(contentEntity = CachedVodEntity::class)
@Entity(tableName = "cached_vod_fts")
data class CachedVodFts(
    val name: String,
    val normalizedName: String,
)

@Entity(
    tableName = "cached_series_items",
    indices = [
        Index(value = ["accountId", "categoryId"]),
        Index(value = ["accountId", "isArabic"]),
        Index(value = ["accountId", "seriesId"]),
    ],
)
data class CachedSeriesEntity(
    @PrimaryKey(autoGenerate = true) val rowId: Long = 0,
    val accountId: String,
    val seriesId: String,
    val name: String,
    val normalizedName: String,
    val poster: String,
    val rating: String,
    val categoryId: String,
    val addedAt: Long? = null,
    val year: Int? = null,
    val genre: String? = null,
    val tmdbId: String? = null,
    val isArabic: Boolean = false,
)

@Fts4(contentEntity = CachedSeriesEntity::class)
@Entity(tableName = "cached_series_fts")
data class CachedSeriesFts(
    val name: String,
    val normalizedName: String,
)

@Entity(
    tableName = "cached_epg_channels",
    primaryKeys = ["sourceUrl", "epgId"],
)
data class CachedEpgChannelEntity(
    val sourceUrl: String,
    val epgId: String,
    val name: String,
    val aliasesJson: String = "[]",
    val icon: String = "",
)

@Entity(
    tableName = "cached_epg_programmes",
    indices = [
        Index(value = ["epgId", "startMs", "stopMs"]),
        Index(value = ["sourceUrl"]),
    ],
)
data class CachedEpgProgrammeEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val sourceUrl: String,
    val epgId: String,
    val startMs: Long,
    val stopMs: Long,
    val title: String,
    val description: String,
    val category: String,
    val icon: String,
    val catchupId: String? = null,
)

@Entity(tableName = "channel_health")
data class ChannelHealthEntity(
    @PrimaryKey val channelKey: String,
    val status: String,
    val consecutiveFailures: Int,
    val lastCheckedAt: Long,
    val lastHealthyAt: Long? = null,
    val latencyMs: Long? = null,
    val error: String? = null,
)

@Entity(tableName = "tmdb_cache")
data class TmdbCacheEntity(
    @PrimaryKey val cacheKey: String,
    val tmdbId: String,
    val overview: String,
    val castJson: String,
    val picksJson: String,
    val fetchedAt: Long,
)

@Entity(tableName = "cache_metadata")
data class CacheMetadataEntity(
    @PrimaryKey val resourceKey: String,
    val fetchedAt: Long = 0L,
    val refusedAt: Long = 0L,
    val itemCount: Int = 0,
    val tzOffsetMinutes: Int? = null,
)

@Dao
interface CacheDao {
    @Query("SELECT * FROM cached_channels WHERE (:hideArabic = 0 OR isArabic = 0) ORDER BY positionIndex ASC")
    fun observeChannels(hideArabic: Boolean): Flow<List<CachedChannelEntity>>

    @Query("SELECT * FROM cached_channels WHERE (:hideArabic = 0 OR isArabic = 0) ORDER BY positionIndex ASC")
    suspend fun getChannels(hideArabic: Boolean): List<CachedChannelEntity>

    @Query("DELETE FROM cached_channels")
    suspend fun clearChannels()

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertChannels(items: List<CachedChannelEntity>)

    @Transaction
    suspend fun replaceAllChannels(items: List<CachedChannelEntity>) {
        clearChannels()
        items.chunked(1000).forEach { insertChannels(it) }
    }

    @Query(CatalogSearchSql.CHANNELS)
    suspend fun searchChannelsFts(matchQuery: String, hideArabic: Boolean, limit: Int = 200): List<CachedChannelEntity>

    @Query("SELECT * FROM cached_vod_categories WHERE accountId = :accountId AND (:hideArabic = 0 OR isArabic = 0) ORDER BY sortOrder ASC")
    fun observeVodCategories(accountId: String, hideArabic: Boolean): Flow<List<CachedVodCategoryEntity>>

    @Query("DELETE FROM cached_vod_categories WHERE accountId = :accountId")
    suspend fun clearVodCategories(accountId: String)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertVodCategories(items: List<CachedVodCategoryEntity>)

    @Transaction
    suspend fun replaceVodCategories(accountId: String, items: List<CachedVodCategoryEntity>) {
        clearVodCategories(accountId)
        insertVodCategories(items)
    }

    @Query("SELECT * FROM cached_series_categories WHERE accountId = :accountId AND (:hideArabic = 0 OR isArabic = 0) ORDER BY sortOrder ASC")
    fun observeSeriesCategories(accountId: String, hideArabic: Boolean): Flow<List<CachedSeriesCategoryEntity>>

    @Query("DELETE FROM cached_series_categories WHERE accountId = :accountId")
    suspend fun clearSeriesCategories(accountId: String)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertSeriesCategories(items: List<CachedSeriesCategoryEntity>)

    @Transaction
    suspend fun replaceSeriesCategories(accountId: String, items: List<CachedSeriesCategoryEntity>) {
        clearSeriesCategories(accountId)
        insertSeriesCategories(items)
    }

    // --- Low-RAM bounded & SQL-backed VOD / Series queries ---
    @Query("SELECT * FROM cached_vod_items WHERE accountId = :accountId AND (:hideArabic = 0 OR isArabic = 0) LIMIT :limit")
    fun observeVodForAccount(accountId: String, hideArabic: Boolean, limit: Int = 2500): Flow<List<CachedVodEntity>>

    @Query(
        """
        SELECT categoryId, COUNT(*) AS itemCount
        FROM cached_vod_items
        WHERE accountId = :accountId AND (:hideArabic = 0 OR isArabic = 0)
        GROUP BY categoryId
        """,
    )
    suspend fun getVodCategoryCounts(accountId: String, hideArabic: Boolean): List<CategoryCountRow>

    @Query(
        """
        SELECT * FROM cached_vod_items
        WHERE accountId = :accountId AND categoryId = :categoryId AND (:hideArabic = 0 OR isArabic = 0)
        ORDER BY COALESCE(addedAt, 0) DESC
        LIMIT :limit
        """,
    )
    suspend fun getVodByCategory(accountId: String, categoryId: String, hideArabic: Boolean, limit: Int = 5000): List<CachedVodEntity>

    @Query(
        """
        SELECT * FROM cached_vod_items
        WHERE accountId = :accountId AND (:hideArabic = 0 OR isArabic = 0)
        ORDER BY COALESCE(addedAt, 0) DESC
        LIMIT :limit OFFSET :offset
        """,
    )
    suspend fun getVodPage(accountId: String, hideArabic: Boolean, limit: Int = 500, offset: Int = 0): List<CachedVodEntity>

    @Query("SELECT * FROM cached_vod_items WHERE accountId = :accountId AND streamId IN (:streamIds)")
    suspend fun getVodByStreamIds(accountId: String, streamIds: List<String>): List<CachedVodEntity>

    @Query("SELECT * FROM cached_vod_items WHERE accountId = :accountId AND tmdbId IN (:tmdbIds) AND (:hideArabic = 0 OR isArabic = 0)")
    suspend fun getVodByTmdbIds(accountId: String, tmdbIds: List<String>, hideArabic: Boolean): List<CachedVodEntity>

    @Query("SELECT * FROM cached_vod_items WHERE accountId = :accountId AND normalizedName LIKE :likePattern AND (:hideArabic = 0 OR isArabic = 0) LIMIT :limit")
    suspend fun getVodByNameLike(accountId: String, likePattern: String, hideArabic: Boolean, limit: Int = 50): List<CachedVodEntity>

    @Query("SELECT * FROM cached_series_items WHERE accountId = :accountId AND (:hideArabic = 0 OR isArabic = 0) LIMIT :limit")
    fun observeSeriesForAccount(accountId: String, hideArabic: Boolean, limit: Int = 2500): Flow<List<CachedSeriesEntity>>

    @Query(
        """
        SELECT categoryId, COUNT(*) AS itemCount
        FROM cached_series_items
        WHERE accountId = :accountId AND (:hideArabic = 0 OR isArabic = 0)
        GROUP BY categoryId
        """,
    )
    suspend fun getSeriesCategoryCounts(accountId: String, hideArabic: Boolean): List<CategoryCountRow>

    @Query(
        """
        SELECT * FROM cached_series_items
        WHERE accountId = :accountId AND categoryId = :categoryId AND (:hideArabic = 0 OR isArabic = 0)
        ORDER BY COALESCE(addedAt, 0) DESC
        LIMIT :limit
        """,
    )
    suspend fun getSeriesByCategory(accountId: String, categoryId: String, hideArabic: Boolean, limit: Int = 5000): List<CachedSeriesEntity>

    @Query(
        """
        SELECT * FROM cached_series_items
        WHERE accountId = :accountId AND (:hideArabic = 0 OR isArabic = 0)
        ORDER BY COALESCE(addedAt, 0) DESC
        LIMIT :limit OFFSET :offset
        """,
    )
    suspend fun getSeriesPage(accountId: String, hideArabic: Boolean, limit: Int = 500, offset: Int = 0): List<CachedSeriesEntity>

    @Query("SELECT * FROM cached_series_items WHERE accountId = :accountId AND seriesId IN (:seriesIds)")
    suspend fun getSeriesByIds(accountId: String, seriesIds: List<String>): List<CachedSeriesEntity>

    @Query("DELETE FROM cached_vod_items WHERE accountId = :accountId")
    suspend fun clearVodForAccount(accountId: String)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertVodBatch(items: List<CachedVodEntity>)

    @Query(CatalogSearchSql.VOD)
    suspend fun searchVodFts(accountId: String, matchQuery: String, hideArabic: Boolean, limit: Int = 200): List<CachedVodEntity>

    @Query("DELETE FROM cached_series_items WHERE accountId = :accountId")
    suspend fun clearSeriesForAccount(accountId: String)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertSeriesBatch(items: List<CachedSeriesEntity>)

    @Query(CatalogSearchSql.SERIES)
    suspend fun searchSeriesFts(accountId: String, matchQuery: String, hideArabic: Boolean, limit: Int = 200): List<CachedSeriesEntity>

    // --- EPG Programmes & Channel Aliases ---
    @Query("DELETE FROM cached_epg_programmes WHERE sourceUrl = :sourceUrl")
    suspend fun clearEpgSource(sourceUrl: String)

    @Query("DELETE FROM cached_epg_channels WHERE sourceUrl = :sourceUrl")
    suspend fun clearEpgChannelsForSource(sourceUrl: String)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertEpgProgrammes(items: List<CachedEpgProgrammeEntity>)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertEpgChannels(items: List<CachedEpgChannelEntity>)

    @Query("SELECT * FROM cached_epg_channels")
    suspend fun getAllEpgChannels(): List<CachedEpgChannelEntity>

    @Query("SELECT * FROM cached_epg_programmes WHERE epgId = :epgId AND stopMs > :fromMs AND startMs < :toMs ORDER BY startMs ASC")
    suspend fun getProgrammesForChannel(epgId: String, fromMs: Long, toMs: Long): List<CachedEpgProgrammeEntity>

    @Query("SELECT * FROM cached_epg_programmes WHERE stopMs > :fromMs AND startMs < :toMs ORDER BY startMs ASC LIMIT :limit")
    suspend fun getProgrammesInWindow(fromMs: Long, toMs: Long, limit: Int = 80_000): List<CachedEpgProgrammeEntity>

    @Query("SELECT MIN(startMs) AS minStartMs, MAX(stopMs) AS maxStopMs FROM cached_epg_programmes")
    suspend fun getEpgTimeBounds(): EpgTimeBoundsRow?

    @Query("SELECT * FROM cached_epg_programmes WHERE title LIKE :likeQuery AND stopMs > :fromMs ORDER BY startMs ASC LIMIT :limit")
    suspend fun searchProgrammes(likeQuery: String, fromMs: Long, limit: Int = 200): List<CachedEpgProgrammeEntity>

    @Transaction
    suspend fun replaceEpgForSource(
        sourceUrl: String,
        channels: List<CachedEpgChannelEntity>,
        items: List<CachedEpgProgrammeEntity>,
    ) {
        clearEpgSource(sourceUrl)
        clearEpgChannelsForSource(sourceUrl)
        channels.chunked(1000).forEach { insertEpgChannels(it) }
        items.chunked(1000).forEach { insertEpgProgrammes(it) }
    }

    // --- Channel Health ---
    @Query("SELECT * FROM channel_health")
    fun observeAllHealth(): Flow<List<ChannelHealthEntity>>

    @Query("SELECT * FROM channel_health")
    suspend fun getAllHealth(): List<ChannelHealthEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertHealth(items: List<ChannelHealthEntity>)

    @Query("DELETE FROM channel_health")
    suspend fun clearAllHealth()

    // --- TMDB Cache ---
    @Query("SELECT * FROM tmdb_cache WHERE cacheKey = :cacheKey")
    suspend fun getTmdbCache(cacheKey: String): TmdbCacheEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertTmdbCache(entry: TmdbCacheEntity)

    @Query("DELETE FROM tmdb_cache WHERE fetchedAt < :cutoffMs")
    suspend fun pruneOldTmdbCache(cutoffMs: Long)

    @Query("DELETE FROM tmdb_cache")
    suspend fun clearAllTmdbCache()

    // --- Metadata & Cache Clearing ---
    @Query("SELECT * FROM cache_metadata WHERE resourceKey = :key")
    suspend fun getMetadata(key: String): CacheMetadataEntity?

    @Query("SELECT * FROM cache_metadata WHERE resourceKey LIKE 'epg:%'")
    suspend fun getAllEpgMetadata(): List<CacheMetadataEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertMetadata(meta: CacheMetadataEntity)

    @Query("DELETE FROM cached_vod_items")
    suspend fun clearAllVod()

    @Query("DELETE FROM cached_series_items")
    suspend fun clearAllSeries()

    @Query("DELETE FROM cached_vod_categories")
    suspend fun clearAllVodCategories()

    @Query("DELETE FROM cached_series_categories")
    suspend fun clearAllSeriesCategories()

    @Query("DELETE FROM cached_epg_programmes")
    suspend fun clearAllEpg()

    @Query("DELETE FROM cached_epg_channels")
    suspend fun clearAllEpgChannels()

    @Query("DELETE FROM cache_metadata")
    suspend fun clearAllMetadata()
}

@Database(
    entities = [
        CachedChannelEntity::class,
        CachedChannelFts::class,
        CachedVodCategoryEntity::class,
        CachedSeriesCategoryEntity::class,
        CachedVodEntity::class,
        CachedVodFts::class,
        CachedSeriesEntity::class,
        CachedSeriesFts::class,
        CachedEpgChannelEntity::class,
        CachedEpgProgrammeEntity::class,
        ChannelHealthEntity::class,
        TmdbCacheEntity::class,
        CacheMetadataEntity::class,
    ],
    version = 3,
    exportSchema = false,
)
abstract class CacheDatabase : RoomDatabase() {
    abstract fun cacheDao(): CacheDao
}

/**
 * Full-text searches. The FTS match runs once in a subquery: joined instead,
 * SQLite walks the account's rows by index and re-runs the match for each one,
 * which took 30 s for a one-letter prefix over 57k movies.
 */
object CatalogSearchSql {
    const val CHANNELS = """
        SELECT * FROM cached_channels
        WHERE rowId IN (SELECT docid FROM cached_channels_fts WHERE normalizedName MATCH :matchQuery)
          AND (:hideArabic = 0 OR isArabic = 0)
        ORDER BY positionIndex ASC
        LIMIT :limit
        """

    const val VOD = """
        SELECT * FROM cached_vod_items
        WHERE rowId IN (SELECT docid FROM cached_vod_fts WHERE normalizedName MATCH :matchQuery)
          AND accountId = :accountId
          AND (:hideArabic = 0 OR isArabic = 0)
        LIMIT :limit
        """

    const val SERIES = """
        SELECT * FROM cached_series_items
        WHERE rowId IN (SELECT docid FROM cached_series_fts WHERE normalizedName MATCH :matchQuery)
          AND accountId = :accountId
          AND (:hideArabic = 0 OR isArabic = 0)
        LIMIT :limit
        """
}
