package com.lennylxx.iptv.tv.core.network

import com.lennylxx.iptv.tv.core.domain.XtreamUrlBuilder
import com.lennylxx.iptv.tv.core.model.AppConfig
import com.lennylxx.iptv.tv.core.model.Episode
import com.lennylxx.iptv.tv.core.model.SeriesCategory
import com.lennylxx.iptv.tv.core.model.SeriesInfo
import com.lennylxx.iptv.tv.core.model.SeriesItem
import com.lennylxx.iptv.tv.core.model.SidecarSubtitle
import com.lennylxx.iptv.tv.core.model.VodCategory
import com.lennylxx.iptv.tv.core.model.VodInfo
import com.lennylxx.iptv.tv.core.model.VodItem
import com.lennylxx.iptv.tv.core.model.XtreamCredentials
import com.lennylxx.iptv.tv.core.parsers.JsonCatalogStreamParser
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import okhttp3.OkHttpClient
import okhttp3.Request
import java.io.IOException
import java.util.concurrent.TimeUnit
import javax.inject.Inject
import javax.inject.Singleton

data class XtreamAccountInfo(
    val status: String,
    val expDate: Long?,
    val activeCons: Int,
    val maxConnections: Int,
    val allowedOutputFormats: List<String>,
    val serverTimeNow: Long?,
    val timezone: String?,
)

/**
 * Xtream Codes client preserving the fork's low-memory / low-request policy:
 * - Single unfiltered `get_vod_streams` / `get_series` streaming request.
 * - Never falls back to per-category hammering on failure.
 * - Enforces a 1-hour refusal cooldown when the panel rejects a whole-catalog fetch.
 */
@Singleton
class XtreamClient @Inject constructor(
    private val httpClient: OkHttpClient,
) {
    private val json = Json { ignoreUnknownKeys = true; isLenient = true }
    private val catalogClient: OkHttpClient by lazy {
        httpClient.newBuilder()
            .readTimeout(AppConfig.Xtream.WHOLE_CATALOG_TIMEOUT_MS, TimeUnit.MILLISECONDS)
            .build()
    }

    suspend fun fetchAccountInfo(baseUrl: String, creds: XtreamCredentials): XtreamAccountInfo =
        withContext(Dispatchers.IO) {
            val url = XtreamUrlBuilder.playerApiUrl(baseUrl, creds)
            val body = executeString(httpClient, url)
            val root = json.parseToJsonElement(body).jsonObject
            val userInfo = root["user_info"]?.jsonObject ?: JsonObject(emptyMap())
            val serverInfo = root["server_info"]?.jsonObject ?: JsonObject(emptyMap())
            val formats = (userInfo["allowed_output_formats"] as? JsonArray)
                ?.mapNotNull { runCatching { it.jsonPrimitive.content.lowercase() }.getOrNull() }
                .orEmpty()
            XtreamAccountInfo(
                status = userInfo["status"]?.jsonPrimitive?.content.orEmpty(),
                expDate = userInfo["exp_date"]?.jsonPrimitive?.content?.toLongOrNull(),
                activeCons = userInfo["active_cons"]?.jsonPrimitive?.content?.toIntOrNull() ?: 0,
                maxConnections = userInfo["max_connections"]?.jsonPrimitive?.content?.toIntOrNull() ?: 1,
                allowedOutputFormats = formats,
                serverTimeNow = serverInfo["timestamp_now"]?.jsonPrimitive?.content?.toLongOrNull(),
                timezone = serverInfo["timezone"]?.jsonPrimitive?.content,
            )
        }

    suspend fun fetchLiveCategories(baseUrl: String, creds: XtreamCredentials): List<com.lennylxx.iptv.tv.core.model.LiveCategoryInfo> =
        withContext(Dispatchers.IO) {
            val url = XtreamUrlBuilder.playerApiUrl(baseUrl, creds, action = "get_live_categories")
            val body = executeString(httpClient, url)
            json.parseToJsonElement(body).jsonArray.mapNotNull { el ->
                val obj = el as? JsonObject ?: return@mapNotNull null
                val id = obj["category_id"]?.jsonPrimitive?.content?.trim().orEmpty()
                val name = obj["category_name"]?.jsonPrimitive?.content?.trim().orEmpty()
                if (id.isNotEmpty() && name.isNotEmpty()) com.lennylxx.iptv.tv.core.model.LiveCategoryInfo(id, name) else null
            }
        }

    suspend fun fetchVodCategories(baseUrl: String, creds: XtreamCredentials): List<VodCategory> =
        withContext(Dispatchers.IO) {
            val url = XtreamUrlBuilder.playerApiUrl(baseUrl, creds, action = "get_vod_categories")
            val body = executeString(httpClient, url)
            json.parseToJsonElement(body).jsonArray.mapNotNull { el ->
                val obj = el as? JsonObject ?: return@mapNotNull null
                val id = obj["category_id"]?.jsonPrimitive?.content?.trim().orEmpty()
                val name = obj["category_name"]?.jsonPrimitive?.content?.trim().orEmpty()
                if (id.isNotEmpty() && name.isNotEmpty()) VodCategory(id, name) else null
            }
        }

    suspend fun fetchSeriesCategories(baseUrl: String, creds: XtreamCredentials): List<SeriesCategory> =
        withContext(Dispatchers.IO) {
            val url = XtreamUrlBuilder.playerApiUrl(baseUrl, creds, action = "get_series_categories")
            val body = executeString(httpClient, url)
            json.parseToJsonElement(body).jsonArray.mapNotNull { el ->
                val obj = el as? JsonObject ?: return@mapNotNull null
                val id = obj["category_id"]?.jsonPrimitive?.content?.trim().orEmpty()
                val name = obj["category_name"]?.jsonPrimitive?.content?.trim().orEmpty()
                if (id.isNotEmpty() && name.isNotEmpty()) SeriesCategory(id, name) else null
            }
        }

    suspend fun streamWholeVodCatalog(
        accountId: String,
        baseUrl: String,
        creds: XtreamCredentials,
        batchSize: Int = 1000,
        onBatch: suspend (List<VodItem>) -> Unit,
    ): Int = withContext(Dispatchers.IO) {
        val url = XtreamUrlBuilder.playerApiUrl(baseUrl, creds, action = "get_vod_streams")
        val req = Request.Builder().url(url).get().build()
        catalogClient.newCall(req).execute().use { resp ->
            if (!resp.isSuccessful) throw IOException("HTTP ${resp.code} fetching VOD catalog")
            val stream = resp.body.byteStream()
            JsonCatalogStreamParser.streamVodItems(stream, accountId, batchSize, onBatch)
        }
    }

    suspend fun streamWholeSeriesCatalog(
        accountId: String,
        baseUrl: String,
        creds: XtreamCredentials,
        batchSize: Int = 1000,
        onBatch: suspend (List<SeriesItem>) -> Unit,
    ): Int = withContext(Dispatchers.IO) {
        val url = XtreamUrlBuilder.playerApiUrl(baseUrl, creds, action = "get_series")
        val req = Request.Builder().url(url).get().build()
        catalogClient.newCall(req).execute().use { resp ->
            if (!resp.isSuccessful) throw IOException("HTTP ${resp.code} fetching Series catalog")
            val stream = resp.body.byteStream()
            JsonCatalogStreamParser.streamSeriesItems(stream, accountId, batchSize, onBatch)
        }
    }

    suspend fun fetchVodInfo(baseUrl: String, creds: XtreamCredentials, vodId: String): VodInfo =
        withContext(Dispatchers.IO) {
            val url = XtreamUrlBuilder.playerApiUrl(baseUrl, creds, action = "get_vod_info", params = mapOf("vod_id" to vodId))
            val body = executeString(httpClient, url)
            val root = json.parseToJsonElement(body).jsonObject
            val info = root["info"] as? JsonObject ?: JsonObject(emptyMap())
            val backdrop = (info["backdrop_path"] as? JsonArray)
                ?.firstOrNull()?.let { runCatching { it.jsonPrimitive.content.trim() }.getOrNull() }
                ?.takeIf { it.isNotEmpty() }
            val subs = parseSubtitles(info["subtitles"] as? JsonArray)
            VodInfo(
                plot = info.str("plot") ?: info.str("description").orEmpty(),
                cast = info.str("cast") ?: info.str("actors").orEmpty(),
                director = info.str("director").orEmpty(),
                genre = info.str("genre").orEmpty(),
                releaseDate = info.str("releasedate") ?: info.str("releaseDate").orEmpty(),
                durationSecs = info.str("duration_secs")?.toIntOrNull() ?: 0,
                poster = info.str("movie_image") ?: info.str("cover_big").orEmpty(),
                backdrop = backdrop,
                subtitles = subs,
                originalTitle = info.str("o_name") ?: info.str("original_title").orEmpty(),
                rating = info.ratingScore(),
                imdbId = positiveNumericId(info.str("imdb_id"), info.str("imdb")),
                tmdbId = positiveNumericId(info.str("tmdb_id"), info.str("tmdb")),
                year = (info.str("releasedate") ?: info.str("release_date") ?: info.str("year")).orEmpty().take(4).toIntOrNull() ?: 0,
            )
        }

    suspend fun fetchSeriesInfo(baseUrl: String, creds: XtreamCredentials, seriesId: String): SeriesInfo =
        withContext(Dispatchers.IO) {
            val url = XtreamUrlBuilder.playerApiUrl(baseUrl, creds, action = "get_series_info", params = mapOf("series_id" to seriesId))
            val body = executeString(httpClient, url)
            val root = json.parseToJsonElement(body).jsonObject
            val info = root["info"] as? JsonObject ?: JsonObject(emptyMap())
            val episodesObj = root["episodes"] as? JsonObject ?: JsonObject(emptyMap())
            val bySeason = sortedMapOf<Int, List<Episode>>()
            for ((seasonKey, arrEl) in episodesObj) {
                val seasonNum = seasonKey.toIntOrNull() ?: continue
                val eps = (arrEl as? JsonArray)?.mapNotNull { epEl ->
                    val epObj = epEl as? JsonObject ?: return@mapNotNull null
                    val id = epObj.str("id") ?: return@mapNotNull null
                    val epInfo = epObj["info"] as? JsonObject
                    Episode(
                        id = id,
                        title = epObj.str("title") ?: "Episode ${epObj.str("episode_num").orEmpty()}",
                        season = seasonNum,
                        episode = epObj.str("episode_num")?.toIntOrNull() ?: 0,
                        containerExtension = epObj.str("container_extension").orEmpty(),
                        durationSecs = epInfo?.str("duration_secs")?.toIntOrNull() ?: 0,
                        plot = epInfo?.str("plot").orEmpty(),
                        poster = epInfo?.str("movie_image").orEmpty(),
                        subtitles = parseSubtitles(epInfo?.get("subtitles") as? JsonArray),
                    )
                }?.sortedBy { it.episode }.orEmpty()
                if (eps.isNotEmpty()) bySeason[seasonNum] = eps
            }
            val backdrop = (info["backdrop_path"] as? JsonArray)
                ?.firstOrNull()?.let { runCatching { it.jsonPrimitive.content.trim() }.getOrNull() }
                ?.takeIf { it.isNotEmpty() }
            val releaseDate = info.str("releaseDate") ?: info.str("release_date") ?: info.str("releasedate")
            SeriesInfo(
                plot = info.str("plot").orEmpty(),
                cast = info.str("cast").orEmpty(),
                director = info.str("director").orEmpty(),
                genre = info.str("genre").orEmpty(),
                releaseDate = releaseDate.orEmpty(),
                episodeRunTimeMins = info.str("episode_run_time")?.toIntOrNull() ?: 0,
                poster = info.str("cover").orEmpty(),
                backdrop = backdrop,
                rating = info.ratingScore(),
                imdbId = positiveNumericId(info.str("imdb_id"), info.str("imdb")),
                tmdbId = positiveNumericId(info.str("tmdb_id"), info.str("tmdb")),
                year = releaseDate?.take(4)?.toIntOrNull()
                    ?: info.str("year")?.take(4)?.toIntOrNull() ?: 0,
                originalTitle = info.str("o_name") ?: info.str("original_title").orEmpty(),
                seasons = bySeason.keys.toList(),
                episodesBySeason = bySeason,
            )
        }

    private fun parseSubtitles(arr: JsonArray?): List<SidecarSubtitle> {
        if (arr == null) return emptyList()
        return arr.mapIndexedNotNull { idx, el ->
            val obj = el as? JsonObject ?: return@mapIndexedNotNull null
            val url = obj.str("url") ?: obj.str("subtitle_url") ?: obj.str("file") ?: return@mapIndexedNotNull null
            if (!url.startsWith("http://", ignoreCase = true) && !url.startsWith("https://", ignoreCase = true)) {
                return@mapIndexedNotNull null
            }
            SidecarSubtitle(
                id = obj.str("subtitle_id") ?: obj.str("id") ?: "sidecar-$idx",
                name = obj.str("title") ?: obj.str("name") ?: obj.str("label") ?: obj.str("language") ?: "Subtitle ${idx + 1}",
                lang = obj.str("language") ?: obj.str("lang").orEmpty(),
                url = url,
            )
        }
    }

    private fun positiveNumericId(vararg values: String?): String {
        for (value in values) {
            val cleaned = value?.trim()?.removePrefix("tt")?.removePrefix("TT")?.trim().orEmpty()
            if (cleaned.isNotEmpty() && cleaned.all { it.isDigit() } && cleaned.any { it != '0' }) {
                return cleaned
            }
        }
        return ""
    }

    private fun JsonObject.ratingScore(): String {
        val primary = str("rating")
        if (primary?.toDoubleOrNull()?.let { it > 0 && it <= 10 } == true) return primary
        val fallback = str("rating_5based")?.toDoubleOrNull()?.takeIf { it > 0 && it <= 5 }
        return fallback?.let { (it * 2).toString() }.orEmpty()
    }

    private fun JsonObject.str(key: String): String? {
        val raw = runCatching { this[key]?.jsonPrimitive?.content?.trim() }.getOrNull()
        return raw?.takeIf { it.isNotEmpty() && it != "null" }
    }

    private fun executeString(client: OkHttpClient, url: String): String {
        val req = Request.Builder().url(url).get().build()
        client.newCall(req).execute().use { resp ->
            if (!resp.isSuccessful) throw IOException("HTTP ${resp.code} for $url")
            return resp.body.string()
        }
    }
}
