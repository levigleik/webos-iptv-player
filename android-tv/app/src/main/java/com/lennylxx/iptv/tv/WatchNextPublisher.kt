package com.lennylxx.iptv.tv

import android.content.Context
import android.net.Uri
import android.os.Build
import androidx.tvprovider.media.tv.TvContractCompat
import androidx.tvprovider.media.tv.WatchNextProgram
import com.lennylxx.iptv.tv.core.model.ResumeEntry
import com.lennylxx.iptv.tv.core.model.ResumeKind
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Publishes active Continue Watching entries to Android TV / Google TV's native "Watch Next" row
 * via `TvContractCompat.WatchNextPrograms`. Degrades silently on non-TV / Fire TV devices.
 */
@Singleton
class WatchNextPublisher @Inject constructor(
    @ApplicationContext private val context: Context,
) {
    companion object {
        private const val MAX_WATCH_NEXT_ITEMS = 12
        private val PROJECTION = arrayOf(
            TvContractCompat.WatchNextPrograms._ID,
            TvContractCompat.WatchNextPrograms.COLUMN_INTERNAL_PROVIDER_ID,
        )

        fun buildResumeUri(accountId: String, kind: ResumeKind, itemId: String): Uri =
            Uri.Builder()
                .scheme("iptvtv")
                .authority("resume")
                .appendPath(accountId)
                .appendPath(kind.name)
                .appendPath(itemId)
                .build()

        fun parseResumeUri(uri: Uri?): Triple<String, ResumeKind, String>? {
            if (uri == null || uri.scheme != "iptvtv" || uri.host != "resume") return null
            val segs = uri.pathSegments
            if (segs.size < 3) return null
            val kind = runCatching { ResumeKind.valueOf(segs[1]) }.getOrNull() ?: return null
            return Triple(segs[0], kind, segs[2])
        }

        fun internalProviderId(entry: ResumeEntry): String =
            "${entry.accountId}:${entry.kind.name}:${entry.itemId}"
    }

    suspend fun sync(entries: List<ResumeEntry>, enabled: Boolean) = withContext(Dispatchers.IO) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) return@withContext
        runCatching {
            val resolver = context.contentResolver
            val existing = queryExistingIds()
            if (!enabled || entries.isEmpty()) {
                for (rowId in existing.values) {
                    resolver.delete(TvContractCompat.buildWatchNextProgramUri(rowId), null, null)
                }
                return@runCatching
            }

            val bounded = entries.take(MAX_WATCH_NEXT_ITEMS)
            val activeKeys = HashSet<String>()

            for (entry in bounded) {
                val key = internalProviderId(entry)
                activeKeys.add(key)

                val builder = WatchNextProgram.Builder()
                    .setType(
                        if (entry.kind == ResumeKind.VOD) {
                            TvContractCompat.WatchNextPrograms.TYPE_MOVIE
                        } else {
                            TvContractCompat.WatchNextPrograms.TYPE_TV_EPISODE
                        },
                    )
                    .setWatchNextType(TvContractCompat.WatchNextPrograms.WATCH_NEXT_TYPE_CONTINUE)
                    .setLastEngagementTimeUtcMillis(entry.updatedAt)
                    .setTitle(entry.name)
                    .setDurationMillis((entry.durationSecs * 1000.0).toInt().coerceAtLeast(0))
                    .setLastPlaybackPositionMillis((entry.positionSecs * 1000.0).toInt().coerceAtLeast(0))
                    .setInternalProviderId(key)
                    .setIntentUri(buildResumeUri(entry.accountId, entry.kind, entry.itemId))

                if (entry.poster.isNotBlank()) {
                    builder.setPosterArtUri(Uri.parse(entry.poster))
                }
                if (entry.season != null) {
                    builder.setSeasonNumber(entry.season!!)
                }
                if (entry.episode != null) {
                    builder.setEpisodeNumber(entry.episode!!)
                }

                val values = builder.build().toContentValues()
                val existingRowId = existing[key]
                if (existingRowId != null) {
                    resolver.update(TvContractCompat.buildWatchNextProgramUri(existingRowId), values, null, null)
                } else {
                    resolver.insert(TvContractCompat.WatchNextPrograms.CONTENT_URI, values)
                }
            }

            // Remove entries that were finished or deleted from Continue Watching
            for ((key, rowId) in existing) {
                if (key !in activeKeys) {
                    resolver.delete(TvContractCompat.buildWatchNextProgramUri(rowId), null, null)
                }
            }
        }
    }

    private fun queryExistingIds(): Map<String, Long> {
        val result = linkedMapOf<String, Long>()
        context.contentResolver.query(
            TvContractCompat.WatchNextPrograms.CONTENT_URI,
            PROJECTION,
            null,
            null,
            null,
        )?.use { cursor ->
            val idIdx = cursor.getColumnIndex(TvContractCompat.WatchNextPrograms._ID)
            val keyIdx = cursor.getColumnIndex(TvContractCompat.WatchNextPrograms.COLUMN_INTERNAL_PROVIDER_ID)
            if (idIdx >= 0 && keyIdx >= 0) {
                while (cursor.moveToNext()) {
                    val key = cursor.getString(keyIdx)
                    if (!key.isNullOrBlank()) {
                        result[key] = cursor.getLong(idIdx)
                    }
                }
            }
        }
        return result
    }
}
