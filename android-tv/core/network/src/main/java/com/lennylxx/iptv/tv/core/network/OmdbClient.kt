package com.lennylxx.iptv.tv.core.network

import com.lennylxx.iptv.tv.core.domain.TextSearch
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import okhttp3.HttpUrl
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.OkHttpClient
import okhttp3.Request
import java.io.IOException
import java.util.Locale
import java.util.concurrent.TimeUnit
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
class OmdbClient internal constructor(client: OkHttpClient, private val endpoint: HttpUrl) {
    @Inject constructor(client: OkHttpClient) : this(client, "https://www.omdbapi.com/".toHttpUrl())

    private val http = client.newBuilder().callTimeout(6, TimeUnit.SECONDS).build()
    private val json = Json { ignoreUnknownKeys = true }

    @Serializable
    private data class Reply(
        val Response: String = "",
        val Title: String = "",
        val Year: String = "",
        val Type: String = "",
        val imdbID: String = "",
        val imdbRating: String = "",
    )

    suspend fun rating(
        apiKey: String,
        imdbId: String?,
        title: String,
        year: Int,
        type: String,
    ): String? = withContext(Dispatchers.IO) {
        if (apiKey.isBlank()) return@withContext null
        val id = imdbId.orEmpty().trim().lowercase(Locale.ROOT).removePrefix("tt")
            .takeIf { it.matches(Regex("[0-9]+")) && it.any { digit -> digit != '0' } }
            ?.padStart(7, '0')
        if (id == null && (title.isBlank() || year <= 0)) return@withContext null
        val url = endpoint.newBuilder().addQueryParameter("apikey", apiKey).apply {
            if (id != null) {
                addQueryParameter("i", "tt$id")
            } else {
                addQueryParameter("t", title)
                addQueryParameter("y", year.toString())
                addQueryParameter("type", type)
            }
        }.build()
        val reply = try {
            http.newCall(Request.Builder().url(url).build()).execute().use {
                if (!it.isSuccessful) return@withContext null
                json.decodeFromString<Reply>(it.body?.string() ?: return@withContext null)
            }
        } catch (_: IOException) {
            return@withContext null
        } catch (_: IllegalArgumentException) {
            return@withContext null
        }
        if (reply.Response != "True" || reply.Type != type) return@withContext null
        if (id != null && reply.imdbID != "tt$id") return@withContext null
        if (id == null && (reply.Year.take(4).toIntOrNull() != year ||
                TextSearch.foldSearchText(reply.Title) != TextSearch.foldSearchText(title))) {
            return@withContext null
        }
        reply.imdbRating.takeIf { it.toDoubleOrNull()?.let { score -> score > 0 && score <= 10 } == true }
    }
}
