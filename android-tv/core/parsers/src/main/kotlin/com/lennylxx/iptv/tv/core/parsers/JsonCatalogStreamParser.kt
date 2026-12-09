package com.lennylxx.iptv.tv.core.parsers

import com.lennylxx.iptv.tv.core.model.SeriesItem
import com.lennylxx.iptv.tv.core.model.VodItem
import kotlinx.serialization.ExperimentalSerializationApi
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.decodeToSequence
import java.io.InputStream

/**
 * Streaming JSON array parser for huge Xtream catalog responses (`get_vod_streams`
 * and `get_series`, up to 200+ MB), keeping only the fields the app uses and
 * delivering items in batches to avoid OOM on low-RAM TV devices.
 *
 * Mirrors `src/parsers/json-array-stream.ts` + `src/services/xtream-catalog-stream.ts`.
 */
object JsonCatalogStreamParser {
    private val json = Json {
        ignoreUnknownKeys = true
        isLenient = true
    }

    @OptIn(ExperimentalSerializationApi::class)
    suspend fun streamVodItems(
        input: InputStream,
        accountId: String,
        batchSize: Int = 1000,
        onBatch: suspend (List<VodItem>) -> Unit,
    ): Int {
        val batch = ArrayList<VodItem>(batchSize)
        var total = 0
        val seq = json.decodeToSequence<JsonObject>(input)
        for (obj in seq) {
            val streamId = obj.stringField("stream_id") ?: continue
            val name = obj.stringField("name")?.takeIf { it.isNotBlank() } ?: continue
            batch.add(
                VodItem(
                    accountId = accountId,
                    streamId = streamId,
                    name = name,
                    poster = obj.stringField("stream_icon").orEmpty(),
                    rating = obj.stringField("rating").orEmpty(),
                    categoryId = obj.stringField("category_id").orEmpty(),
                    containerExtension = obj.stringField("container_extension").orEmpty(),
                    addedAt = obj.longField("added"),
                    year = obj.yearField("year") ?: obj.yearField("releaseDate"),
                    genre = obj.stringField("genre")?.takeIf { it.isNotBlank() },
                    tmdbId = obj.stringField("tmdb")?.takeIf { it.isNotBlank() && it != "0" },
                ),
            )
            total += 1
            if (batch.size >= batchSize) {
                onBatch(batch.toList())
                batch.clear()
            }
        }
        if (batch.isNotEmpty()) {
            onBatch(batch.toList())
        }
        return total
    }

    @OptIn(ExperimentalSerializationApi::class)
    suspend fun streamSeriesItems(
        input: InputStream,
        accountId: String,
        batchSize: Int = 1000,
        onBatch: suspend (List<SeriesItem>) -> Unit,
    ): Int {
        val batch = ArrayList<SeriesItem>(batchSize)
        var total = 0
        val seq = json.decodeToSequence<JsonObject>(input)
        for (obj in seq) {
            val seriesId = obj.stringField("series_id") ?: continue
            val name = obj.stringField("name")?.takeIf { it.isNotBlank() } ?: continue
            batch.add(
                SeriesItem(
                    accountId = accountId,
                    seriesId = seriesId,
                    name = name,
                    poster = obj.stringField("cover").orEmpty(),
                    rating = obj.stringField("rating").orEmpty(),
                    categoryId = obj.stringField("category_id").orEmpty(),
                    addedAt = obj.longField("last_modified") ?: obj.longField("added"),
                    year = obj.yearField("releaseDate") ?: obj.yearField("year"),
                    genre = obj.stringField("genre")?.takeIf { it.isNotBlank() },
                    tmdbId = obj.stringField("tmdb")?.takeIf { it.isNotBlank() && it != "0" },
                ),
            )
            total += 1
            if (batch.size >= batchSize) {
                onBatch(batch.toList())
                batch.clear()
            }
        }
        if (batch.isNotEmpty()) {
            onBatch(batch.toList())
        }
        return total
    }

    private fun JsonObject.stringField(key: String): String? {
        val primitive = this[key] as? JsonPrimitive ?: return null
        if (primitive.content == "null") return null
        return primitive.content.trim()
    }

    private fun JsonObject.longField(key: String): Long? =
        stringField(key)?.toLongOrNull()?.takeIf { it > 0L }

    private fun JsonObject.yearField(key: String): Int? =
        stringField(key)?.take(4)?.toIntOrNull()?.takeIf { it in 1900..2100 }
}
