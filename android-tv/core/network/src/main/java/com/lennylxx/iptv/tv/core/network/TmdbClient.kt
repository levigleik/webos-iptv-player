package com.lennylxx.iptv.tv.core.network

import com.lennylxx.iptv.tv.core.domain.RelatedTitles
import com.lennylxx.iptv.tv.core.model.TmdbCastMember
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.jsonObject
import okhttp3.OkHttpClient
import okhttp3.Request
import java.net.URLEncoder
import java.util.Collections
import javax.inject.Inject
import javax.inject.Singleton

data class TmdbMovieDetailsResult(
    val tmdbId: String,
    val overview: String,
    val cast: List<TmdbCastMember>,
    val relatedPicks: List<RelatedTitles.RelatedPick>,
    val imdbId: String? = null,
)

data class TmdbSeriesDetails(val overview: String, val imdbId: String?)

/**
 * TMDB v3/v4 client mirroring `src/services/tmdb.ts`.
 * - Supports both v3 API keys (`?api_key=`) and v4 Bearer JWT read tokens (`eyJ...`).
 * - Resolves movies by tmdbId / imdbId / strictly matched title+year (filtering adult titles).
 * - Fetches localized overview, `More like this` scored recommendations, and top 30 cast with `w185` photos.
 * - Uses a bounded LRU cache so memory stays flat on low-RAM TV boxes.
 */
@Singleton
class TmdbClient @Inject constructor(
    private val httpClient: OkHttpClient,
) {
    private val json = Json { ignoreUnknownKeys = true; isLenient = true }
    internal var apiBaseOverride: String? = null

    private data class MovieMatch(val id: String, val verified: Boolean)

    private val detailCache: MutableMap<String, TmdbMovieDetailsResult> = Collections.synchronizedMap(
        object : LinkedHashMap<String, TmdbMovieDetailsResult>(64, 0.75f, true) {
            override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, TmdbMovieDetailsResult>?): Boolean =
                size > MAX_CACHE_ENTRIES
        },
    )

    companion object {
        private const val API_BASE = "https://api.themoviedb.org/3"
        private const val PROFILE_BASE = "https://image.tmdb.org/t/p/w185"
        private const val MAX_CAST = 30
        private const val MAX_CACHE_ENTRIES = 100
        private val PROFILE_PATH = Regex("^/[A-Za-z0-9._-]+$")
        private val POSITIVE_INT = Regex("^[1-9]\\d*$")
    }

    private fun baseUrl(): String = apiBaseOverride?.trimEnd('/') ?: API_BASE

    suspend fun fetchMovieDetails(
        apiKey: String,
        tmdbId: String?,
        imdbId: String?,
        title: String,
        year: Int?,
        language: String = "en-US",
    ): TmdbMovieDetailsResult? = withContext(Dispatchers.IO) {
        val key = apiKey.trim()
        if (key.isEmpty()) return@withContext null
        val tmdbLang = normalizeTmdbLanguage(language)

        val match = resolveMovieId(key, tmdbId, imdbId, title, year, tmdbLang) ?: return@withContext null
        val cacheKey = "${match.id}:$tmdbLang"
        detailCache[cacheKey]?.let { return@withContext it.forMatch(match) }

        val body = getOrNull(
            path = "/movie/${match.id}",
            key = key,
            language = tmdbLang,
            extraParams = "append_to_response=recommendations,similar,credits",
        ) ?: return@withContext null
        val root = runCatching { json.parseToJsonElement(body).jsonObject }.getOrNull() ?: return@withContext null

        val overview = root.str("overview").orEmpty()
        val credits = root["credits"] as? JsonObject
        val cast = parseCast(credits?.get("cast") as? JsonArray)
        val picks = parseRecommendations(
            recs = (root["recommendations"] as? JsonObject)?.get("results") as? JsonArray,
            similar = (root["similar"] as? JsonObject)?.get("results") as? JsonArray,
        )

        val result = TmdbMovieDetailsResult(
            tmdbId = match.id,
            overview = overview,
            cast = cast,
            relatedPicks = picks,
            imdbId = root.str("imdb_id"),
        )
        detailCache[cacheKey] = result
        result.forMatch(match)
    }

    private fun TmdbMovieDetailsResult.forMatch(match: MovieMatch): TmdbMovieDetailsResult =
        if (match.verified) this else copy(overview = "", imdbId = null)

    suspend fun fetchSeriesDetails(
        apiKey: String,
        tmdbId: String?,
        title: String,
        year: Int,
        language: String,
        includeImdbId: Boolean,
    ): TmdbSeriesDetails? = withContext(Dispatchers.IO) {
        if (apiKey.isBlank()) return@withContext null
        val lang = normalizeTmdbLanguage(language)
        val id = tmdbId?.takeIf { POSITIVE_INT.matches(it) }
            ?: resolveSeriesId(apiKey, title, year, lang)
            ?: return@withContext null
        val body = getOrNull(
            "/tv/$id", apiKey, lang,
            if (includeImdbId) "append_to_response=external_ids" else "",
        ) ?: return@withContext null
        val root = runCatching { json.parseToJsonElement(body).jsonObject }.getOrNull()
            ?: return@withContext null
        TmdbSeriesDetails(root.str("overview").orEmpty(), (root["external_ids"] as? JsonObject)?.str("imdb_id"))
    }

    private fun resolveSeriesId(apiKey: String, title: String, year: Int, language: String): String? {
        if (title.isBlank() || year <= 0) return null
        val titleKey = RelatedTitles.titleKey(title)
        val body = getOrNull(
            "/search/tv", apiKey, language,
            "query=${enc(title)}&first_air_date_year=$year&include_adult=false",
        ) ?: return null
        val root = runCatching { json.parseToJsonElement(body).jsonObject }.getOrNull() ?: return null
        val results = root["results"] as? JsonArray ?: return null
        return results.mapNotNull { entry ->
            val row = entry as? JsonObject ?: return@mapNotNull null
            if (row.str("first_air_date")?.take(4)?.toIntOrNull() != year) return@mapNotNull null
            if (listOf(row.str("name"), row.str("original_name")).none {
                RelatedTitles.titleKey(it.orEmpty()) == titleKey
            }) return@mapNotNull null
            row.str("id")?.takeIf { POSITIVE_INT.matches(it) }
        }.distinct().singleOrNull()
    }

    private fun resolveMovieId(
        apiKey: String,
        tmdbId: String?,
        imdbId: String?,
        title: String,
        year: Int?,
        language: String,
    ): MovieMatch? {
        val cleanTmdb = tmdbId?.trim().orEmpty()
        if (POSITIVE_INT.matches(cleanTmdb)) return MovieMatch(cleanTmdb, verified = true)

        val cleanImdb = imdbId?.trim()?.removePrefix("tt")?.removePrefix("TT").orEmpty()
        if (cleanImdb.isNotEmpty() && cleanImdb.all { it.isDigit() } && cleanImdb.any { it != '0' }) {
            getOrNull("/find/tt$cleanImdb", apiKey, language, "external_source=imdb_id")?.let { body ->
                val obj = runCatching { json.parseToJsonElement(body).jsonObject }.getOrNull()
                val first = (obj?.get("movie_results") as? JsonArray)?.firstOrNull() as? JsonObject
                first?.str("id")?.takeIf { POSITIVE_INT.matches(it) }?.let { return MovieMatch(it, verified = true) }
            }
        }

        val cleanTitle = RelatedTitles.cleanMovieTitle(title)
        val targetKey = RelatedTitles.titleKey(cleanTitle)
        if (targetKey.isBlank()) return null
        val targetYear = year?.takeIf { it in 1900..2100 } ?: RelatedTitles.extractTitleYear(title) ?: 0
        val body = getOrNull(
            path = "/search/movie",
            key = apiKey,
            language = language,
            extraParams = "query=${enc(cleanTitle)}&include_adult=false&page=1",
        ) ?: return null
        val obj = runCatching { json.parseToJsonElement(body).jsonObject }.getOrNull() ?: return null
        val results = obj["results"] as? JsonArray ?: return null

        var bestId: String? = null
        var bestGap = Int.MAX_VALUE
        var bestVotes = -1
        val exactIds = mutableSetOf<String>()
        for (el in results) {
            val movie = el as? JsonObject ?: continue
            val id = movie.str("id")?.takeIf { POSITIVE_INT.matches(it) } ?: continue
            if (movie.str("adult").equals("true", ignoreCase = true)) continue
            val mTitle = movie.str("title").orEmpty()
            val mOrig = movie.str("original_title").orEmpty()
            if (RelatedTitles.titleKey(mTitle) != targetKey && RelatedTitles.titleKey(mOrig) != targetKey) continue
            val mYear = movie.str("release_date")?.take(4)?.toIntOrNull() ?: 0
            if (targetYear > 0 && (mYear == 0 || kotlin.math.abs(targetYear - mYear) > 2)) continue
            val gap = if (targetYear > 0) kotlin.math.abs(targetYear - mYear) else 0
            if (targetYear > 0 && gap == 0) exactIds.add(id)
            val votes = movie.str("vote_count")?.toIntOrNull() ?: 0
            if (gap < bestGap || (gap == bestGap && votes > bestVotes)) {
                bestGap = gap
                bestVotes = votes
                bestId = id
            }
        }
        return bestId?.let { MovieMatch(it, verified = exactIds.singleOrNull() == it) }
    }

    private fun parseCast(raw: JsonArray?): List<TmdbCastMember> {
        if (raw == null) return emptyList()
        val seen = mutableSetOf<Int>()
        return raw.mapNotNull { el ->
            val obj = el as? JsonObject ?: return@mapNotNull null
            val id = obj.str("id")?.toIntOrNull() ?: return@mapNotNull null
            if (!seen.add(id)) return@mapNotNull null
            val name = obj.str("name")?.takeIf { it.isNotBlank() } ?: return@mapNotNull null
            val character = obj.str("character").orEmpty()
            val profile = obj.str("profile_path")?.takeIf { PROFILE_PATH.matches(it) }
            val photoUrl = if (profile != null) "$PROFILE_BASE$profile" else ""
            val order = obj.str("order")?.toIntOrNull() ?: Int.MAX_VALUE
            order to TmdbCastMember(id = id, name = name, character = character, photo = photoUrl)
        }.sortedBy { it.first }.take(MAX_CAST).map { it.second }
    }

    private fun parseRecommendations(recs: JsonArray?, similar: JsonArray?): List<RelatedTitles.RelatedPick> {
        val byId = linkedMapOf<Int, RelatedTitles.RelatedPick>()
        fun absorb(arr: JsonArray?, weight: Double) {
            if (arr == null) return
            for (el in arr) {
                val obj = el as? JsonObject ?: continue
                val id = obj.str("id")?.toIntOrNull() ?: continue
                if (obj.str("adult").equals("true", ignoreCase = true)) continue
                val title = obj.str("title").orEmpty()
                val orig = obj.str("original_title").orEmpty()
                val year = obj.str("release_date")?.take(4)?.toIntOrNull() ?: 0
                val voteAvg = obj.str("vote_average")?.toDoubleOrNull() ?: 0.0
                val voteCnt = obj.str("vote_count")?.toIntOrNull() ?: 0
                if (weight < 1.5 && voteCnt < 100) continue
                val score = weight * (1.0 + voteAvg / 10.0)
                val existing = byId[id]
                byId[id] = if (existing != null) existing.copy(score = existing.score + score)
                else RelatedTitles.RelatedPick(id, title, orig, year, score)
            }
        }
        absorb(recs, 2.0)
        absorb(similar, 1.0)
        return byId.values.sortedByDescending { it.score }
    }

    private fun getOrNull(path: String, key: String, language: String, extraParams: String = ""): String? = runCatching {
        val isBearer = key.startsWith("eyJ")
        val query = buildString {
            append("language=").append(enc(language))
            if (extraParams.isNotEmpty()) append('&').append(extraParams)
            if (!isBearer) append("&api_key=").append(enc(key))
        }
        val reqBuilder = Request.Builder().url("${baseUrl()}$path?$query").get()
        if (isBearer) {
            reqBuilder.header("Authorization", "Bearer $key")
        }
        httpClient.newCall(reqBuilder.build()).execute().use { resp ->
            if (!resp.isSuccessful) null else resp.body.string()
        }
    }.getOrNull()

    private fun normalizeTmdbLanguage(raw: String): String {
        val clean = raw.trim()
        return when {
            clean.isEmpty() || clean.equals("system", ignoreCase = true) -> "en-US"
            clean.equals("en", ignoreCase = true) -> "en-US"
            else -> clean
        }
    }

    private fun JsonObject.str(key: String): String? {
        val p = this[key] as? JsonPrimitive ?: return null
        val s = p.content.trim()
        return if (s == "null") null else s
    }

    private fun enc(value: String): String = URLEncoder.encode(value, "UTF-8")
}
