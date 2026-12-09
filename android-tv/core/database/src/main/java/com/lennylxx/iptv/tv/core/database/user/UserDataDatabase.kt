package com.lennylxx.iptv.tv.core.database.user

import androidx.room.Dao
import androidx.room.Database
import androidx.room.Entity
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.PrimaryKey
import androidx.room.Query
import androidx.room.RoomDatabase
import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase
import kotlinx.coroutines.flow.Flow

@Entity(tableName = "playlist_entries")
data class PlaylistEntryEntity(
    @PrimaryKey val id: String,
    val name: String,
    val url: String,
    val source: String,
    val enabled: Boolean,
    val xtreamJson: String? = null,
    val count: Int? = null,
    val revision: Long? = null,
    val sortOrder: Int = 0,
)

@Entity(tableName = "manual_epg_sources")
data class ManualEpgSourceEntity(
    @PrimaryKey val url: String,
    val playlistIdsJson: String = "[]",
    val sortOrder: Int = 0,
)

@Entity(tableName = "live_category_snapshots")
data class LiveCategorySnapshotEntity(
    @PrimaryKey val playlistId: String,
    val knownIdsJson: String = "[]",
    val announcedIdsJson: String = "[]",
    val countsJson: String = "{}",
)

@Entity(tableName = "uploaded_playlists")
data class UploadedPlaylistEntity(
    @PrimaryKey val id: String,
    val name: String,
    val filePath: String,
    val channelCount: Int,
    val uploadedAt: Long,
)

@Entity(tableName = "favorites")
data class FavoriteEntity(
    @PrimaryKey val channelKey: String,
    val addedAt: Long,
)

@Entity(tableName = "recently_watched_live")
data class RecentlyWatchedLiveEntity(
    @PrimaryKey val channelKey: String,
    val updatedAt: Long,
)

@Entity(tableName = "playback_prefs")
data class PlaybackPrefEntity(
    @PrimaryKey val scopeKey: String,
    val audioName: String? = null,
    val audioLang: String? = null,
    val subOff: Boolean? = null,
    val subCc: Boolean = false,
    val subName: String? = null,
    val subLang: String? = null,
    val subOffsetSecs: Double = 0.0,
    val aspectRatio: String = "auto",
    val pickedOnlineSubJson: String? = null,
)

@Entity(tableName = "resume_entries", primaryKeys = ["accountId", "kind", "itemId"])
data class ResumeEntity(
    val accountId: String,
    val kind: String,
    val itemId: String,
    val name: String,
    val poster: String,
    val ext: String,
    val positionSecs: Double,
    val durationSecs: Double,
    val updatedAt: Long,
    val season: Int? = null,
    val episode: Int? = null,
    val categoryId: String? = null,
    val payloadJson: String? = null,
)

@Entity(tableName = "watchlist_entries", primaryKeys = ["accountId", "kind", "itemId"])
data class WatchlistEntity(
    val accountId: String,
    val kind: String,
    val itemId: String,
    val name: String,
    val poster: String,
    val rating: String,
    val categoryId: String,
    val containerExtension: String? = null,
    val addedAt: Long,
)

@Entity(tableName = "catalog_marks", primaryKeys = ["accountId", "kind", "itemId"])
data class CatalogMarkEntity(
    val accountId: String,
    val kind: String,
    val itemId: String,
    val watched: Boolean,
    val hidden: Boolean,
    val updatedAt: Long,
)

@Entity(tableName = "catchup_progress", primaryKeys = ["channelKey", "progStartMs"])
data class CatchupProgressEntity(
    val channelKey: String,
    val progStartMs: Long,
    val progEndMs: Long,
    val epgSourceUrl: String? = null,
    val title: String? = null,
    val description: String? = null,
    val icon: String? = null,
    val catchupId: String? = null,
    val positionSecs: Double,
    val durationSecs: Double,
    val updatedAt: Long,
    val completed: Boolean,
)

@Entity(tableName = "reminders", primaryKeys = ["channelKey", "startMs"])
data class ReminderEntity(
    val channelKey: String,
    val startMs: Long,
    val stopMs: Long,
    val channelName: String,
    val title: String,
    val playlistIdsJson: String = "[]",
    val epgSourceUrl: String? = null,
    val answered: Boolean = false,
)

@Entity(tableName = "skip_intro_prefs", primaryKeys = ["accountId", "seriesId"])
data class SkipIntroPrefEntity(
    val accountId: String,
    val seriesId: String,
    val seconds: Int,
)

@Entity(tableName = "search_history")
data class SearchHistoryEntity(
    @PrimaryKey val query: String,
    val updatedAt: Long,
)

@Dao
interface UserDataDao {
    @Query("SELECT * FROM playlist_entries ORDER BY sortOrder ASC")
    fun observePlaylists(): Flow<List<PlaylistEntryEntity>>

    @Query("SELECT * FROM playlist_entries ORDER BY sortOrder ASC")
    suspend fun getPlaylists(): List<PlaylistEntryEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertPlaylist(entry: PlaylistEntryEntity)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertPlaylists(entries: List<PlaylistEntryEntity>)

    @Query("DELETE FROM playlist_entries WHERE id = :id")
    suspend fun deletePlaylist(id: String)

    @Query("DELETE FROM playlist_entries")
    suspend fun clearPlaylists()

    // --- Manual XMLTV Sources ---
    @Query("SELECT * FROM manual_epg_sources ORDER BY sortOrder ASC")
    fun observeManualEpgSources(): Flow<List<ManualEpgSourceEntity>>

    @Query("SELECT * FROM manual_epg_sources ORDER BY sortOrder ASC")
    suspend fun getManualEpgSources(): List<ManualEpgSourceEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertManualEpgSource(entry: ManualEpgSourceEntity)

    @Query("DELETE FROM manual_epg_sources WHERE url = :url")
    suspend fun deleteManualEpgSource(url: String)

    @Query("DELETE FROM manual_epg_sources")
    suspend fun clearManualEpgSources()

    // --- Live Category Snapshots ---
    @Query("SELECT * FROM live_category_snapshots WHERE playlistId = :playlistId")
    suspend fun getLiveCategorySnapshot(playlistId: String): LiveCategorySnapshotEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertLiveCategorySnapshot(snapshot: LiveCategorySnapshotEntity)

    @Query("DELETE FROM live_category_snapshots")
    suspend fun clearLiveCategorySnapshots()

    // --- Uploaded Playlists ---
    @Query("SELECT * FROM uploaded_playlists ORDER BY uploadedAt DESC")
    fun observeUploadedPlaylists(): Flow<List<UploadedPlaylistEntity>>

    @Query("SELECT * FROM uploaded_playlists ORDER BY uploadedAt DESC")
    suspend fun getUploadedPlaylists(): List<UploadedPlaylistEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertUploadedPlaylist(entry: UploadedPlaylistEntity)

    @Query("DELETE FROM uploaded_playlists WHERE id = :id")
    suspend fun deleteUploadedPlaylist(id: String)

    @Query("DELETE FROM uploaded_playlists")
    suspend fun clearUploadedPlaylists()

    // --- Favorites & Recently Watched ---
    @Query("SELECT channelKey FROM favorites ORDER BY addedAt DESC")
    fun observeFavorites(): Flow<List<String>>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun addFavorite(entry: FavoriteEntity)

    @Query("DELETE FROM favorites WHERE channelKey = :channelKey")
    suspend fun removeFavorite(channelKey: String)

    @Query("DELETE FROM favorites")
    suspend fun clearFavorites()

    @Query("SELECT * FROM recently_watched_live ORDER BY updatedAt DESC LIMIT :limit")
    fun observeRecentlyWatchedLive(limit: Int = 30): Flow<List<RecentlyWatchedLiveEntity>>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertRecentlyWatchedLive(entry: RecentlyWatchedLiveEntity)

    @Query("DELETE FROM recently_watched_live")
    suspend fun clearRecentlyWatchedLive()

    @Query("SELECT * FROM playback_prefs WHERE scopeKey = :scopeKey")
    suspend fun getPlaybackPref(scopeKey: String): PlaybackPrefEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertPlaybackPref(pref: PlaybackPrefEntity)

    @Query("DELETE FROM playback_prefs")
    suspend fun clearPlaybackPrefs()

    @Query("SELECT * FROM skip_intro_prefs WHERE accountId = :accountId AND seriesId = :seriesId")
    suspend fun getSkipIntroPref(accountId: String, seriesId: String): SkipIntroPrefEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertSkipIntroPref(pref: SkipIntroPrefEntity)

    @Query("DELETE FROM skip_intro_prefs")
    suspend fun clearSkipIntroPrefs()

    @Query("SELECT query FROM search_history ORDER BY updatedAt DESC LIMIT :limit")
    fun observeSearchHistory(limit: Int = 10): Flow<List<String>>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertSearchHistory(entry: SearchHistoryEntity)

    @Query("DELETE FROM search_history")
    suspend fun clearSearchHistory()

    // --- Continue Watching (Resume) ---
    @Query("SELECT * FROM resume_entries WHERE accountId = :accountId ORDER BY updatedAt DESC LIMIT :limit")
    fun observeResumeForAccount(accountId: String, limit: Int = 50): Flow<List<ResumeEntity>>

    @Query("SELECT * FROM resume_entries WHERE accountId = :accountId AND kind = :kind AND itemId = :itemId")
    suspend fun getResume(accountId: String, kind: String, itemId: String): ResumeEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertResume(entry: ResumeEntity)

    @Query("DELETE FROM resume_entries WHERE accountId = :accountId AND kind = :kind AND itemId = :itemId")
    suspend fun deleteResume(accountId: String, kind: String, itemId: String)

    @Query("DELETE FROM resume_entries WHERE accountId = :accountId")
    suspend fun clearResumeForAccount(accountId: String)

    @Query("DELETE FROM resume_entries")
    suspend fun clearAllResume()

    // --- Watchlist ---
    @Query("SELECT * FROM watchlist_entries WHERE accountId = :accountId AND kind = :kind ORDER BY addedAt DESC LIMIT :limit")
    fun observeWatchlist(accountId: String, kind: String, limit: Int = 200): Flow<List<WatchlistEntity>>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertWatchlist(entry: WatchlistEntity)

    @Query("DELETE FROM watchlist_entries WHERE accountId = :accountId AND kind = :kind AND itemId = :itemId")
    suspend fun deleteWatchlist(accountId: String, kind: String, itemId: String)

    @Query("DELETE FROM watchlist_entries WHERE accountId = :accountId AND kind = :kind")
    suspend fun clearWatchlist(accountId: String, kind: String)

    @Query("DELETE FROM watchlist_entries")
    suspend fun clearAllWatchlist()

    // --- Catalog Marks (Watched / Hidden) ---
    @Query("SELECT * FROM catalog_marks WHERE accountId = :accountId")
    fun observeCatalogMarks(accountId: String): Flow<List<CatalogMarkEntity>>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertCatalogMark(mark: CatalogMarkEntity)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertCatalogMarks(marks: List<CatalogMarkEntity>)

    @Query("DELETE FROM catalog_marks")
    suspend fun clearAllCatalogMarks()

    // --- Catch-up Progress ---
    @Query("SELECT * FROM catchup_progress ORDER BY updatedAt DESC")
    fun observeAllCatchupProgress(): Flow<List<CatchupProgressEntity>>

    @Query("SELECT * FROM catchup_progress WHERE channelKey = :channelKey AND progStartMs = :progStartMs")
    suspend fun getCatchupProgress(channelKey: String, progStartMs: Long): CatchupProgressEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertCatchupProgress(entry: CatchupProgressEntity)

    @Query("DELETE FROM catchup_progress WHERE progEndMs < :cutoffMs")
    suspend fun pruneExpiredCatchupProgress(cutoffMs: Long)

    @Query("DELETE FROM catchup_progress")
    suspend fun clearAllCatchupProgress()

    // --- Reminders ---
    @Query("SELECT * FROM reminders ORDER BY startMs ASC")
    fun observeReminders(): Flow<List<ReminderEntity>>

    @Query("SELECT * FROM reminders ORDER BY startMs ASC")
    suspend fun getReminders(): List<ReminderEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertReminder(reminder: ReminderEntity)

    @Query("DELETE FROM reminders WHERE channelKey = :channelKey AND startMs = :startMs")
    suspend fun deleteReminder(channelKey: String, startMs: Long)

    @Query("DELETE FROM reminders WHERE stopMs < :nowMs")
    suspend fun prunePastReminders(nowMs: Long)

    @Query("DELETE FROM reminders")
    suspend fun clearAllReminders()
}

val MIGRATION_USER_1_2 = object : Migration(1, 2) {
    override fun migrate(db: SupportSQLiteDatabase) {
        db.execSQL(
            """
            CREATE TABLE IF NOT EXISTS `manual_epg_sources` (
                `url` TEXT NOT NULL,
                `playlistIdsJson` TEXT NOT NULL,
                `sortOrder` INTEGER NOT NULL,
                PRIMARY KEY(`url`)
            )
            """.trimIndent(),
        )
        db.execSQL(
            """
            CREATE TABLE IF NOT EXISTS `live_category_snapshots` (
                `playlistId` TEXT NOT NULL,
                `knownIdsJson` TEXT NOT NULL,
                `announcedIdsJson` TEXT NOT NULL,
                `countsJson` TEXT NOT NULL,
                PRIMARY KEY(`playlistId`)
            )
            """.trimIndent(),
        )
        db.execSQL(
            """
            CREATE TABLE IF NOT EXISTS `uploaded_playlists` (
                `id` TEXT NOT NULL,
                `name` TEXT NOT NULL,
                `filePath` TEXT NOT NULL,
                `channelCount` INTEGER NOT NULL,
                `uploadedAt` INTEGER NOT NULL,
                PRIMARY KEY(`id`)
            )
            """.trimIndent(),
        )
    }
}

@Database(
    entities = [
        PlaylistEntryEntity::class,
        ManualEpgSourceEntity::class,
        LiveCategorySnapshotEntity::class,
        UploadedPlaylistEntity::class,
        FavoriteEntity::class,
        RecentlyWatchedLiveEntity::class,
        PlaybackPrefEntity::class,
        ResumeEntity::class,
        WatchlistEntity::class,
        CatalogMarkEntity::class,
        CatchupProgressEntity::class,
        ReminderEntity::class,
        SkipIntroPrefEntity::class,
        SearchHistoryEntity::class,
    ],
    version = 2,
    exportSchema = false,
)
abstract class UserDataDatabase : RoomDatabase() {
    abstract fun userDataDao(): UserDataDao
}
