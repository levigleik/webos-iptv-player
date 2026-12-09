package com.lennylxx.iptv.tv

import android.content.Context
import androidx.hilt.work.HiltWorker
import androidx.work.Constraints
import androidx.work.CoroutineWorker
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.NetworkType
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import com.lennylxx.iptv.tv.core.database.IptvDataRepository
import com.lennylxx.iptv.tv.core.database.cache.CacheMetadataEntity
import com.lennylxx.iptv.tv.core.database.prefs.PreferencesStore
import com.lennylxx.iptv.tv.core.domain.ChannelCustomizationEngine
import com.lennylxx.iptv.tv.core.model.AppConfig
import com.lennylxx.iptv.tv.core.model.PlaylistSourceType
import com.lennylxx.iptv.tv.core.network.EpgLoader
import com.lennylxx.iptv.tv.core.network.PlaylistLoader
import com.lennylxx.iptv.tv.core.network.XtreamClient
import dagger.assisted.Assisted
import dagger.assisted.AssistedInject
import dagger.hilt.android.qualifiers.ApplicationContext
import java.util.concurrent.TimeUnit
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Periodic WorkManager job refreshing playlists, EPG feeds, and Xtream VOD/Series catalogs
 * with connected-network constraints, freshness checks, and 1-hour refusal cooldown.
 */
@HiltWorker
class CatalogRefreshWorker @AssistedInject constructor(
    @Assisted appContext: Context,
    @Assisted params: WorkerParameters,
    private val preferencesStore: PreferencesStore,
    private val repository: IptvDataRepository,
    private val playlistLoader: PlaylistLoader,
    private val epgLoader: EpgLoader,
    private val xtreamClient: XtreamClient,
) : CoroutineWorker(appContext, params) {

    override suspend fun doWork(): Result {
        val prefs = preferencesStore.getPreferences()
        val playlists = repository.getPlaylists().filter { it.enabled }
        if (playlists.isEmpty()) return Result.success()

        val now = System.currentTimeMillis()

        // 1. Playlists (if stale)
        val playlistMeta = repository.getCacheMetadata(KEY_PLAYLISTS)
        val playlistIntervalMs = prefs.playlistRefreshIntervalHours * 3_600_000L
        var discoveredEpg = emptyMap<String, List<String>>()
        if (playlistMeta == null || now - playlistMeta.fetchedAt >= playlistIntervalMs) {
            runCatching {
                val res = playlistLoader.loadAll(playlists)
                discoveredEpg = res.discoveredEpgUrlsByPlaylist
                if (res.channels.isNotEmpty()) {
                    repository.replaceCachedChannels(res.channels)
                    repository.saveCacheMetadata(CacheMetadataEntity(KEY_PLAYLISTS, fetchedAt = System.currentTimeMillis(), itemCount = res.channels.size))
                }
            }
        }

        // 2. EPG sources (if stale)
        val epgIntervalMs = prefs.epgRefreshIntervalHours * 3_600_000L
        val manualEpg = repository.getManualEpgSources()
        val epgSources = ChannelCustomizationEngine.buildEpgSources(
            playlists = playlists,
            manualSources = manualEpg,
            m3uDiscovered = discoveredEpg,
            offsetsByUrl = prefs.epgOffsetsByUrl,
            guideOffSources = prefs.guideOffSources,
        )
        val cachedChannels = repository.getCachedChannels(hideArabic = false)
        val chanIds = cachedChannels.mapNotNull { it.id.takeIf { id -> id.isNotBlank() } }.toSet()
        val chanNames = cachedChannels.map { it.name.lowercase() }.toSet()
        for (src in epgSources) {
            val meta = repository.getCacheMetadata("epg:${src.url}")
            if (meta != null && (now - meta.fetchedAt) < epgIntervalMs) continue
            runCatching {
                val parsed = epgLoader.loadEpg(src.url, channelIds = chanIds, channelNamesLower = chanNames)
                repository.replaceEpgForSource(src.url, parsed)
            }
        }

        // 3. Xtream VOD + Series catalogs (sequential, never clears good cache before non-empty batch)
        val catalogIntervalMs = prefs.xtreamCatalogRefreshIntervalHours * 3_600_000L
        val xtreamAccounts = playlists.filter { it.source == PlaylistSourceType.XTREAM && it.xtream != null }
        for (acc in xtreamAccounts) {
            val creds = acc.xtream ?: continue
            runCatching { repository.replaceVodCategories(acc.id, xtreamClient.fetchVodCategories(acc.url, creds)) }
            runCatching { repository.replaceSeriesCategories(acc.id, xtreamClient.fetchSeriesCategories(acc.url, creds)) }

            refreshWholeVodSafely(acc.id, acc.url, creds, catalogIntervalMs, now)
            refreshWholeSeriesSafely(acc.id, acc.url, creds, catalogIntervalMs, now)
        }

        return Result.success()
    }

    private suspend fun refreshWholeVodSafely(
        accountId: String,
        url: String,
        creds: com.lennylxx.iptv.tv.core.model.XtreamCredentials,
        refreshMs: Long,
        now: Long,
    ) {
        val key = "vod_whole:$accountId"
        val meta = repository.getCacheMetadata(key)
        val fresh = meta != null && meta.itemCount > 0 && (now - meta.fetchedAt) < refreshMs
        val refused = meta != null && meta.refusedAt > 0L && (now - meta.refusedAt) < AppConfig.Xtream.WHOLE_CATALOG_RETRY_MS
        if (fresh || refused) return

        runCatching {
            var cleared = false
            val count = xtreamClient.streamWholeVodCatalog(accountId, url, creds) { batch ->
                if (batch.isNotEmpty()) {
                    if (!cleared) {
                        repository.clearVodForAccount(accountId)
                        cleared = true
                    }
                    repository.insertVodBatch(batch)
                }
            }
            if (count > 0) {
                repository.saveCacheMetadata(CacheMetadataEntity(key, fetchedAt = System.currentTimeMillis(), itemCount = count))
            } else {
                repository.saveCacheMetadata(CacheMetadataEntity(key, refusedAt = System.currentTimeMillis()))
            }
        }.onFailure {
            repository.saveCacheMetadata(CacheMetadataEntity(key, refusedAt = System.currentTimeMillis()))
        }
    }

    private suspend fun refreshWholeSeriesSafely(
        accountId: String,
        url: String,
        creds: com.lennylxx.iptv.tv.core.model.XtreamCredentials,
        refreshMs: Long,
        now: Long,
    ) {
        val key = "series_whole:$accountId"
        val meta = repository.getCacheMetadata(key)
        val fresh = meta != null && meta.itemCount > 0 && (now - meta.fetchedAt) < refreshMs
        val refused = meta != null && meta.refusedAt > 0L && (now - meta.refusedAt) < AppConfig.Xtream.WHOLE_CATALOG_RETRY_MS
        if (fresh || refused) return

        runCatching {
            var cleared = false
            val count = xtreamClient.streamWholeSeriesCatalog(accountId, url, creds) { batch ->
                if (batch.isNotEmpty()) {
                    if (!cleared) {
                        repository.clearSeriesForAccount(accountId)
                        cleared = true
                    }
                    repository.insertSeriesBatch(batch)
                }
            }
            if (count > 0) {
                repository.saveCacheMetadata(CacheMetadataEntity(key, fetchedAt = System.currentTimeMillis(), itemCount = count))
            } else {
                repository.saveCacheMetadata(CacheMetadataEntity(key, refusedAt = System.currentTimeMillis()))
            }
        }.onFailure {
            repository.saveCacheMetadata(CacheMetadataEntity(key, refusedAt = System.currentTimeMillis()))
        }
    }

    companion object {
        const val WORK_NAME = "iptv_periodic_catalog_refresh"
        const val KEY_PLAYLISTS = "playlists:all"
    }
}

@Singleton
class CatalogRefreshScheduler @Inject constructor(
    @ApplicationContext private val context: Context,
) {
    fun schedule(minIntervalHours: Int = 6) {
        val clampedHours = minIntervalHours.coerceIn(1, 24).toLong()
        val constraints = Constraints.Builder()
            .setRequiredNetworkType(NetworkType.CONNECTED)
            .build()
        val request = PeriodicWorkRequestBuilder<CatalogRefreshWorker>(clampedHours, TimeUnit.HOURS)
            .setConstraints(constraints)
            .build()
        runCatching {
            WorkManager.getInstance(context).enqueueUniquePeriodicWork(
                CatalogRefreshWorker.WORK_NAME,
                ExistingPeriodicWorkPolicy.UPDATE,
                request,
            )
        }
    }
}
