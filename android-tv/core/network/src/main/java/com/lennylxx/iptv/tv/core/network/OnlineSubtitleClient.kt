package com.lennylxx.iptv.tv.core.network

import com.lennylxx.iptv.tv.core.domain.SubtitleSearchDomain
import com.lennylxx.iptv.tv.core.model.AppConfig
import com.lennylxx.iptv.tv.core.model.OnlineSubtitleConfig
import com.lennylxx.iptv.tv.core.model.OnlineSubtitleResult
import com.lennylxx.iptv.tv.core.model.SubtitleFormat
import com.lennylxx.iptv.tv.core.model.SubtitleProviderId
import com.lennylxx.iptv.tv.core.model.SubtitleQuery
import com.lennylxx.iptv.tv.core.model.SubtitleText
import com.lennylxx.iptv.tv.core.parsers.ArchiveExtractor
import com.lennylxx.iptv.tv.core.parsers.SubtitleDecoder
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.put
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import java.io.IOException
import java.net.URLEncoder
import java.util.concurrent.TimeUnit
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Parallel online subtitle search & download client across SubDL, OpenSubtitles, and Assrt.
 * Mirrors `src/services/subtitle-search/`.
 */
@Singleton
class OnlineSubtitleClient @Inject constructor(
    private val httpClient: OkHttpClient,
) {
    private val json = Json { ignoreUnknownKeys = true; isLenient = true }
    private val jsonMediaType = "application/json; charset=utf-8".toMediaType()
    private val searchClient: OkHttpClient by lazy {
        httpClient.newBuilder()
            .connectTimeout(AppConfig.Player.SUBTITLE_SEARCH_TIMEOUT_MS, TimeUnit.MILLISECONDS)
            .readTimeout(AppConfig.Player.SUBTITLE_SEARCH_TIMEOUT_MS, TimeUnit.MILLISECONDS)
            .build()
    }
    private val downloadClient: OkHttpClient by lazy {
        httpClient.newBuilder()
            .connectTimeout(15_000L, TimeUnit.MILLISECONDS)
            .readTimeout(25_000L, TimeUnit.MILLISECONDS)
            .build()
    }

    internal var subdlSearchBase = "https://api.subdl.com/api/v1/subtitles"
    internal var subdlDownloadBase = "https://dl.subdl.com"
    internal var openSubsBase = "https://api.opensubtitles.com/api/v1"
    internal var assrtBase = "https://api.assrt.net/v1"

    companion object {
        // Public OSS fallback token matching src/services/subtitle-search/assrt-provider.ts
        const val DEFAULT_ASSRT_TOKEN = "tNjXZUnOJWcHznHDyalNMYqqP6IdDdpQ"
        private const val OPENSUBS_USER_AGENT = "IptvPlayer v1.18"
        private val SUB_EXT = Regex("""\.(srt|vtt|ass|ssa)$""", RegexOption.IGNORE_CASE)
    }

    suspend fun search(
        query: SubtitleQuery,
        config: OnlineSubtitleConfig,
    ): List<OnlineSubtitleResult> = withContext(Dispatchers.IO) {
        coroutineScope {
            val jobs = buildList {
                if (isOpenSubsSearchConfigured(config)) {
                    add(
                        async {
                            withTimeoutOrNull(AppConfig.Player.SUBTITLE_SEARCH_TIMEOUT_MS) {
                                runCatching { searchOpenSubtitlesWithFallback(query, config) }
                                    .onFailure { warn("OpenSubtitles search failed: ${it.message}") }
                                    .getOrDefault(emptyList())
                            }.orEmpty()
                        },
                    )
                }
                if (config.subdlApiKey.isNotBlank()) {
                    add(
                        async {
                            withTimeoutOrNull(AppConfig.Player.SUBTITLE_SEARCH_TIMEOUT_MS) {
                                runCatching { searchSubdlWithFallback(query, config.subdlApiKey.trim()) }
                                    .onFailure { warn("SubDL search failed: ${it.message}") }
                                    .getOrDefault(emptyList())
                            }.orEmpty()
                        },
                    )
                }
                // Assrt always has a default OSS fallback token
                add(
                    async {
                        withTimeoutOrNull(AppConfig.Player.SUBTITLE_SEARCH_TIMEOUT_MS) {
                            runCatching { searchAssrt(query, config.assrtApiKey.trim().ifEmpty { DEFAULT_ASSRT_TOKEN }) }
                                .onFailure { warn("Assrt search failed: ${it.message}") }
                                .getOrDefault(emptyList())
                        }.orEmpty()
                    },
                )
            }
            val merged = jobs.awaitAll().flatten()
            SubtitleSearchDomain.rankAndFilter(
                results = merged,
                preferredLanguage = config.preferredLanguage,
                onlyPreferredLanguage = config.onlyPreferredLanguage,
            )
        }
    }

    suspend fun download(
        result: OnlineSubtitleResult,
        config: OnlineSubtitleConfig,
        onNewOpenSubtitlesToken: suspend (String) -> Unit = {},
    ): SubtitleText = withContext(Dispatchers.IO) {
        when (result.providerId) {
            SubtitleProviderId.SUBDL -> downloadSubdl(result)
            SubtitleProviderId.OPENSUBTITLES -> downloadOpenSubtitles(result, config, onNewOpenSubtitlesToken)
            SubtitleProviderId.ASSRT -> downloadAssrt(result, config.assrtApiKey.trim().ifEmpty { DEFAULT_ASSRT_TOKEN })
        }
    }

    suspend fun fetchDirectSubtitle(url: String): SubtitleText = withContext(Dispatchers.IO) {
        val bytes = downloadBytes(url)
        val ext = url.substringBefore('?').substringBefore('#')
        if (ext.endsWith(".zip", ignoreCase = true) || ArchiveExtractor.isZip(bytes)) {
            val extracted = ArchiveExtractor.extractFirstSubtitleFromZip(bytes)
                ?: throw IOException("No subtitle file found in zip")
            return@withContext SubtitleText(
                text = SubtitleDecoder.decode(extracted.bytes),
                format = SubtitleSearchDomain.formatFromFileName(extracted.fileName),
            )
        }
        val decoded = if (ArchiveExtractor.isGzip(bytes)) ArchiveExtractor.gunzip(bytes) else bytes
        SubtitleText(
            text = SubtitleDecoder.decode(decoded),
            format = SubtitleSearchDomain.formatFromFileName(ext),
        )
    }

    private fun isOpenSubsSearchConfigured(config: OnlineSubtitleConfig): Boolean =
        config.opensubtitlesApiKey.isNotBlank()

    private fun hasOpenSubsCredentials(config: OnlineSubtitleConfig): Boolean =
        config.opensubtitlesUsername.isNotBlank() && config.opensubtitlesPassword.isNotBlank()

    private fun searchSubdlWithFallback(q: SubtitleQuery, apiKey: String): List<OnlineSubtitleResult> {
        val primary = searchSubdl(q, apiKey, forceTitle = false)
        if (primary.isNotEmpty()) return primary
        val hasManual = !q.manualQuery.isNullOrBlank()
        val hadId = !hasManual && (
            SubtitleSearchDomain.normalizeNumericId(q.imdbId) != null ||
                SubtitleSearchDomain.normalizeNumericId(q.tmdbId) != null
            )
        return if (hadId && q.title.isNotBlank()) searchSubdl(q, apiKey, forceTitle = true) else emptyList()
    }

    private fun searchSubdl(q: SubtitleQuery, apiKey: String, forceTitle: Boolean = false): List<OnlineSubtitleResult> {
        val params = linkedMapOf(
            "api_key" to apiKey,
            "subs_per_page" to "30",
            "type" to if (q.type == "episode") "tv" else "movie",
        )
        val manual = q.manualQuery?.trim().orEmpty()
        val imdb = if (forceTitle) null else SubtitleSearchDomain.normalizeNumericId(q.imdbId)
        val tmdb = if (forceTitle) null else SubtitleSearchDomain.normalizeNumericId(q.tmdbId)
        when {
            manual.isNotEmpty() -> params["film_name"] = manual
            imdb != null -> params["imdb_id"] = "tt$imdb"
            tmdb != null -> params["tmdb_id"] = tmdb
            else -> {
                params["film_name"] = q.title
                q.year?.takeIf { it > 0 }?.let { params["year"] = it.toString() }
            }
        }
        if (q.type == "episode") {
            q.season?.let { params["season_number"] = it.toString() }
            q.episode?.let { params["episode_number"] = it.toString() }
        }
        val url = "$subdlSearchBase?${encodeParams(params)}"
        val body = getString(url)
        val root = json.parseToJsonElement(body).jsonObject
        val arr = root["subtitles"] as? JsonArray ?: return emptyList()
        return arr.mapNotNull { el ->
            val obj = el as? JsonObject ?: return@mapNotNull null
            val subUrl = obj.str("url") ?: return@mapNotNull null
            val name = obj.str("name").orEmpty()
            val lang = obj.str("language") ?: obj.str("lang").orEmpty()
            OnlineSubtitleResult(
                providerId = SubtitleProviderId.SUBDL,
                id = subUrl,
                language = lang,
                releaseName = obj.str("release_name") ?: name,
                fileName = name,
                format = SubtitleSearchDomain.formatFromFileName(name.ifEmpty { subUrl }),
                hearingImpaired = obj.str("hi").equals("true", ignoreCase = true),
                downloads = 0,
            )
        }
    }

    private fun downloadSubdl(result: OnlineSubtitleResult): SubtitleText {
        val url = when {
            result.id.startsWith("http", ignoreCase = true) -> result.id
            result.id.startsWith("/") -> "$subdlDownloadBase${result.id}"
            else -> "$subdlDownloadBase/${result.id}"
        }
        val bytes = downloadBytes(url)
        if (ArchiveExtractor.isZip(bytes)) {
            val extracted = ArchiveExtractor.extractFirstSubtitleFromZip(bytes)
                ?: throw IOException("SubDL: no subtitle in archive")
            return SubtitleText(
                text = SubtitleDecoder.decode(extracted.bytes),
                format = SubtitleSearchDomain.formatFromFileName(extracted.fileName),
            )
        }
        val decoded = if (ArchiveExtractor.isGzip(bytes)) ArchiveExtractor.gunzip(bytes) else bytes
        return SubtitleText(SubtitleDecoder.decode(decoded), result.format)
    }

    private fun searchOpenSubtitlesWithFallback(q: SubtitleQuery, config: OnlineSubtitleConfig): List<OnlineSubtitleResult> {
        val primary = searchOpenSubtitles(q, config, forceTitle = false)
        if (primary.isNotEmpty()) return primary
        val hasManual = !q.manualQuery.isNullOrBlank()
        val hadId = !hasManual && (
            SubtitleSearchDomain.normalizeNumericId(q.imdbId) != null ||
                SubtitleSearchDomain.normalizeNumericId(q.tmdbId) != null
            )
        return if (hadId && q.title.isNotBlank()) searchOpenSubtitles(q, config, forceTitle = true) else emptyList()
    }

    private fun searchOpenSubtitles(
        q: SubtitleQuery,
        config: OnlineSubtitleConfig,
        forceTitle: Boolean = false,
    ): List<OnlineSubtitleResult> {
        val params = linkedMapOf("type" to q.type)
        val manual = q.manualQuery?.trim().orEmpty()
        val imdb = if (forceTitle) null else SubtitleSearchDomain.normalizeNumericId(q.imdbId)
        val tmdb = if (forceTitle) null else SubtitleSearchDomain.normalizeNumericId(q.tmdbId)
        when {
            manual.isNotEmpty() -> params["query"] = manual
            imdb != null -> params["imdb_id"] = imdb
            tmdb != null -> params["tmdb_id"] = tmdb
            else -> params["query"] = q.title
        }
        if (q.type == "episode") {
            q.season?.let { params["season_number"] = it.toString() }
            q.episode?.let { params["episode_number"] = it.toString() }
        }
        val url = "$openSubsBase/subtitles?${encodeParams(params)}"
        val req = Request.Builder()
            .url(url)
            .header("Api-Key", config.opensubtitlesApiKey.trim())
            .header("Accept", "application/json")
            .header("Content-Type", "application/json")
            .header("User-Agent", OPENSUBS_USER_AGENT)
            .get()
            .build()
        val body = executeString(req, searchClient)
        val root = json.parseToJsonElement(body).jsonObject
        val data = root["data"] as? JsonArray ?: return emptyList()
        return data.mapNotNull { el ->
            val obj = el as? JsonObject ?: return@mapNotNull null
            val attrs = obj["attributes"] as? JsonObject ?: return@mapNotNull null
            val files = attrs["files"] as? JsonArray ?: return@mapNotNull null
            val first = files.firstOrNull() as? JsonObject ?: return@mapNotNull null
            val fileId = first.str("file_id") ?: return@mapNotNull null
            val fileName = first.str("file_name").orEmpty()
            OnlineSubtitleResult(
                providerId = SubtitleProviderId.OPENSUBTITLES,
                id = fileId,
                language = attrs.str("language").orEmpty(),
                releaseName = attrs.str("release") ?: fileName,
                fileName = fileName,
                format = SubtitleSearchDomain.formatFromFileName(fileName),
                hearingImpaired = attrs.str("hearing_impaired").equals("true", ignoreCase = true),
                downloads = attrs.str("download_count")?.toIntOrNull() ?: 0,
            )
        }
    }

    private suspend fun downloadOpenSubtitles(
        result: OnlineSubtitleResult,
        config: OnlineSubtitleConfig,
        onNewToken: suspend (String) -> Unit,
    ): SubtitleText {
        var downloadApiBase = openSubsBase

        suspend fun login(): String {
            val payload = buildJsonObject {
                put("username", config.opensubtitlesUsername.trim())
                put("password", config.opensubtitlesPassword)
            }.toString()
            val req = Request.Builder()
                .url("$openSubsBase/login")
                .header("Api-Key", config.opensubtitlesApiKey.trim())
                .header("Accept", "application/json")
                .header("User-Agent", OPENSUBS_USER_AGENT)
                .post(payload.toRequestBody(jsonMediaType))
                .build()
            val respBody = executeString(req, downloadClient)
            val obj = json.parseToJsonElement(respBody).jsonObject
            obj.str("base_url")?.takeIf { openSubsBase.startsWith("https://api.opensubtitles.com") }?.let { host ->
                val cleanHost = host.removePrefix("https://").removePrefix("http://").trimEnd('/')
                if (cleanHost.isNotEmpty()) downloadApiBase = "https://$cleanHost/api/v1"
            }
            val tok = obj.str("token")
                ?: throw IOException("OpenSubtitles login failed")
            onNewToken(tok)
            return tok
        }

        fun requestLink(token: String?): String {
            val fileId = result.id.toLongOrNull() ?: throw IOException("Invalid OpenSubtitles file_id")
            val payload = buildJsonObject { put("file_id", fileId) }.toString()
            val reqBuilder = Request.Builder()
                .url("$downloadApiBase/download")
                .header("Api-Key", config.opensubtitlesApiKey.trim())
                .header("Accept", "application/json")
                .header("User-Agent", OPENSUBS_USER_AGENT)
                .post(payload.toRequestBody(jsonMediaType))
            if (!token.isNullOrBlank()) {
                reqBuilder.header("Authorization", "Bearer $token")
            }
            val respBody = executeString(reqBuilder.build(), downloadClient)
            return json.parseToJsonElement(respBody).jsonObject.str("link")
                ?: throw IOException("OpenSubtitles returned no download link")
        }

        val link = if (hasOpenSubsCredentials(config)) {
            var token = config.opensubtitlesToken.trim().ifEmpty { login() }
            runCatching { requestLink(token) }.getOrElse {
                token = login()
                requestLink(token)
            }
        } else {
            requestLink(config.opensubtitlesToken.trim().takeIf { it.isNotEmpty() })
        }
        val bytes = downloadBytes(link)
        val decoded = if (ArchiveExtractor.isGzip(bytes)) ArchiveExtractor.gunzip(bytes) else bytes
        return SubtitleText(text = SubtitleDecoder.decode(decoded), format = result.format)
    }

    private fun searchAssrt(q: SubtitleQuery, token: String): List<OnlineSubtitleResult> {
        val manual = q.manualQuery?.trim().orEmpty()
        val searchText = if (manual.isNotEmpty()) {
            manual
        } else {
            buildList {
                add(q.title)
                if (q.type == "episode") {
                    q.season?.let { s ->
                        val tag = if (q.episode != null) "S%02dE%02d".format(s, q.episode) else "S%02d".format(s)
                        add(tag)
                    }
                } else {
                    q.year?.takeIf { it > 0 }?.let { add(it.toString()) }
                }
            }.filter { it.isNotBlank() }.joinToString(" ").trim()
        }
        if (searchText.length < 3) return emptyList()

        val url = "$assrtBase/sub/search?token=${enc(token)}&cnt=15&q=${enc(searchText)}"
        val root = json.parseToJsonElement(getString(url)).jsonObject
        if (root.str("status") != "0") return emptyList()
        val subs = (root["sub"] as? JsonObject)?.get("subs") as? JsonArray ?: return emptyList()
        return subs.mapNotNull { el ->
            val obj = el as? JsonObject ?: return@mapNotNull null
            val id = obj.str("id") ?: return@mapNotNull null
            val desc = (obj["lang"] as? JsonObject)?.str("desc").orEmpty()
            val lang = when {
                desc.contains('简') -> "zh-CN"
                desc.contains('繁') -> "zh-TW"
                desc.contains('英') -> "en"
                else -> "zh"
            }
            val videoName = obj.str("videoname").orEmpty()
            OnlineSubtitleResult(
                providerId = SubtitleProviderId.ASSRT,
                id = id,
                language = lang,
                releaseName = obj.str("native_name") ?: videoName,
                fileName = videoName,
                format = SubtitleFormat.SRT,
                hearingImpaired = false,
                downloads = obj.str("down_count")?.toIntOrNull() ?: 0,
            )
        }
    }

    private fun downloadAssrt(result: OnlineSubtitleResult, token: String): SubtitleText {
        val url = "$assrtBase/sub/detail?token=${enc(token)}&id=${enc(result.id)}"
        val root = json.parseToJsonElement(executeString(Request.Builder().url(url).get().build(), downloadClient)).jsonObject
        val sub = ((root["sub"] as? JsonObject)?.get("subs") as? JsonArray)?.firstOrNull() as? JsonObject
            ?: throw IOException("Assrt: no detail")

        val filelist = sub["filelist"] as? JsonArray
        if (filelist != null) {
            for (el in filelist) {
                val fObj = el as? JsonObject ?: continue
                val fname = fObj.str("f").orEmpty().substringBefore('?').substringBefore('#')
                val furl = fObj.str("url")
                if (!furl.isNullOrBlank() && SUB_EXT.containsMatchIn(fname)) {
                    return SubtitleText(
                        text = SubtitleDecoder.decode(downloadBytes(furl)),
                        format = SubtitleSearchDomain.formatFromFileName(fname),
                    )
                }
            }
        }
        val archiveUrl = sub.str("url") ?: throw IOException("Assrt: no downloadable subtitle")
        val stripped = archiveUrl.substringBefore('?').substringBefore('#')
        if (SUB_EXT.containsMatchIn(stripped)) {
            return SubtitleText(
                text = SubtitleDecoder.decode(downloadBytes(archiveUrl)),
                format = SubtitleSearchDomain.formatFromFileName(stripped),
            )
        }
        if (stripped.endsWith(".zip", ignoreCase = true)) {
            val extracted = ArchiveExtractor.extractFirstSubtitleFromZip(downloadBytes(archiveUrl))
                ?: throw IOException("Assrt: zip contained no subtitle")
            return SubtitleText(
                text = SubtitleDecoder.decode(extracted.bytes),
                format = SubtitleSearchDomain.formatFromFileName(extracted.fileName),
            )
        }
        throw IOException("Assrt: unsupported archive format")
    }

    suspend fun downloadDirect(url: String, fallbackFormat: SubtitleFormat = SubtitleFormat.SRT): SubtitleText =
        withContext(Dispatchers.IO) {
            val bytes = downloadBytes(url)
            val clean = url.substringBefore('?').substringBefore('#')
            if (clean.endsWith(".zip", ignoreCase = true) || ArchiveExtractor.isZip(bytes)) {
                val extracted = ArchiveExtractor.extractFirstSubtitleFromZip(bytes)
                    ?: throw IOException("No subtitle file found in zip")
                return@withContext SubtitleText(
                    text = SubtitleDecoder.decode(extracted.bytes),
                    format = SubtitleSearchDomain.formatFromFileName(extracted.fileName),
                )
            }
            val decoded = if (ArchiveExtractor.isGzip(bytes)) ArchiveExtractor.gunzip(bytes) else bytes
            val fmt = if (SUB_EXT.containsMatchIn(clean)) {
                SubtitleSearchDomain.formatFromFileName(clean)
            } else {
                fallbackFormat
            }
            SubtitleText(text = SubtitleDecoder.decode(decoded), format = fmt)
        }

    private fun getString(url: String): String =
        executeString(Request.Builder().url(url).get().build(), searchClient)

    private fun executeString(req: Request, client: OkHttpClient = searchClient): String =
        client.newCall(req).execute().use { resp ->
            if (!resp.isSuccessful) throw IOException("HTTP ${resp.code}")
            resp.body.string()
        }

    private fun downloadBytes(url: String): ByteArray =
        downloadClient.newCall(Request.Builder().url(url).get().build()).execute().use { resp ->
            if (!resp.isSuccessful) throw IOException("HTTP ${resp.code}")
            resp.body.bytes()
        }

    private fun warn(message: String) {
        runCatching { android.util.Log.w("OnlineSubtitles", message) }
    }

    private fun JsonObject.str(key: String): String? {
        val p = this[key] as? JsonPrimitive ?: return null
        val s = p.content.trim()
        return if (s.isEmpty() || s == "null") null else s
    }

    private fun encodeParams(params: Map<String, String>): String =
        params.entries.joinToString("&") { (k, v) -> "${enc(k)}=${enc(v)}" }

    private fun enc(value: String): String = URLEncoder.encode(value, "UTF-8")
}
