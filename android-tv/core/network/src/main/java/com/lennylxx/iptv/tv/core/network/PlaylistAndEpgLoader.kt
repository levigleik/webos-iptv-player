package com.lennylxx.iptv.tv.core.network

import com.lennylxx.iptv.tv.core.domain.ChannelCustomizationEngine
import com.lennylxx.iptv.tv.core.domain.XtreamUrlBuilder
import com.lennylxx.iptv.tv.core.model.AppConfig
import com.lennylxx.iptv.tv.core.model.Channel
import com.lennylxx.iptv.tv.core.model.ParsedEpg
import com.lennylxx.iptv.tv.core.model.PlaylistEntry
import com.lennylxx.iptv.tv.core.model.PlaylistSourceType
import com.lennylxx.iptv.tv.core.parsers.M3uParser
import com.lennylxx.iptv.tv.core.parsers.XmltvParser
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import java.io.File
import java.io.FileInputStream
import java.io.IOException
import java.io.InputStreamReader
import java.nio.charset.StandardCharsets
import javax.inject.Inject
import javax.inject.Singleton

data class LoadedPlaylistsResult(
    val channels: List<Channel>,
    val discoveredEpgUrlsByPlaylist: Map<String, List<String>>,
    val errors: Map<String, String>,
)

@Singleton
class PlaylistLoader @Inject constructor(
    private val httpClient: OkHttpClient,
    private val xtreamClient: XtreamClient,
) {
    suspend fun loadAll(entries: List<PlaylistEntry>): LoadedPlaylistsResult = withContext(Dispatchers.IO) {
        val perPlaylistChannels = mutableListOf<Pair<String, List<Channel>>>()
        val discoveredEpg = linkedMapOf<String, List<String>>()
        val errors = linkedMapOf<String, String>()

        for (entry in entries) {
            if (!entry.enabled) continue
            runCatching {
                val parsed = when (entry.source) {
                    PlaylistSourceType.UPLOAD -> loadLocalOrHttpPlaylist(entry.url)
                    PlaylistSourceType.URL -> loadHttpPlaylist(entry.url)
                    PlaylistSourceType.XTREAM -> {
                        val creds = entry.xtream ?: error("Missing Xtream credentials")
                        val formats = runCatching {
                            xtreamClient.fetchAccountInfo(entry.url, creds).allowedOutputFormats
                        }.getOrDefault(emptyList())
                        val out = XtreamUrlBuilder.resolveLiveOutput(creds.liveOutput, formats)
                        val m3uUrl = XtreamUrlBuilder.playlistUrl(entry.url, creds, out)
                        val rawParsed = loadHttpPlaylist(m3uUrl, keepUrl = XtreamUrlBuilder::isLiveStreamUrl)

                        // Optional live category filter (by category name resolved from get_live_categories)
                        val filter = creds.liveCategories
                        val allowedGroupNames = if (filter != null) {
                            val cats = runCatching { xtreamClient.fetchLiveCategories(entry.url, creds) }.getOrDefault(emptyList())
                            val allowedIds = cats.filter { XtreamUrlBuilder.categoryAllowed(it.id, filter) }
                                .map { it.name.trim().lowercase() }
                                .toSet()
                            allowedIds.takeIf { cats.isNotEmpty() }
                        } else null

                        val enriched = rawParsed.channels
                            .filter { ch -> allowedGroupNames == null || ch.group.trim().lowercase() in allowedGroupNames }
                            .map { ch ->
                                val sid = ch.catchupStreamId ?: XtreamUrlBuilder.extractStreamIdFromLiveUrl(ch.url)
                                if (ch.catchup.equals("xtream", ignoreCase = true) || ch.catchup.equals("xc", ignoreCase = true) || ch.catchupDays > 0) {
                                    ch.copy(
                                        catchup = ch.catchup.ifBlank { "xtream" },
                                        catchupAccountId = entry.id,
                                        catchupStreamId = sid,
                                    )
                                } else {
                                    ch.copy(catchupAccountId = entry.id, catchupStreamId = sid)
                                }
                            }
                        rawParsed.copy(channels = enriched)
                    }
                }
                perPlaylistChannels.add(entry.id to parsed.channels)
                if (parsed.epgUrls.isNotEmpty()) {
                    discoveredEpg[entry.id] = parsed.epgUrls
                }
            }.onFailure { err ->
                errors[entry.id] = err.message ?: "Load failed"
            }
        }

        LoadedPlaylistsResult(
            channels = ChannelCustomizationEngine.mergePlaylists(perPlaylistChannels),
            discoveredEpgUrlsByPlaylist = discoveredEpg,
            errors = errors,
        )
    }

    private fun loadLocalOrHttpPlaylist(urlOrPath: String): com.lennylxx.iptv.tv.core.model.ParsedPlaylist {
        if (urlOrPath.startsWith("http://", ignoreCase = true) || urlOrPath.startsWith("https://", ignoreCase = true)) {
            return loadHttpPlaylist(urlOrPath)
        }
        val cleanPath = urlOrPath.removePrefix("file://")
        val file = File(cleanPath)
        if (!file.exists()) throw IOException("Uploaded playlist file missing: ${file.name}")
        return InputStreamReader(FileInputStream(file), StandardCharsets.UTF_8).use { reader ->
            M3uParser.parse(reader, sourceUrl = urlOrPath)
        }
    }

    private fun loadHttpPlaylist(
        url: String,
        keepUrl: ((String) -> Boolean)? = null,
    ): com.lennylxx.iptv.tv.core.model.ParsedPlaylist {
        val req = Request.Builder().url(url).get().build()
        httpClient.newCall(req).execute().use { resp ->
            if (!resp.isSuccessful) throw IOException("HTTP ${resp.code}")
            val stream = resp.body.byteStream()
            return InputStreamReader(stream, StandardCharsets.UTF_8).use { reader ->
                M3uParser.parse(reader, sourceUrl = url, keepUrl = keepUrl)
            }
        }
    }
}

@Singleton
class EpgLoader @Inject constructor(
    private val httpClient: OkHttpClient,
) {
    suspend fun loadEpg(
        url: String,
        channelIds: Set<String>? = null,
        channelNamesLower: Set<String>? = null,
        maxProgrammes: Int = AppConfig.Epg.MAX_RETAINED_PROGRAMMES,
    ): ParsedEpg = withContext(Dispatchers.IO) {
        val req = Request.Builder().url(url).get().build()
        httpClient.newCall(req).execute().use { resp ->
            if (!resp.isSuccessful) throw IOException("HTTP ${resp.code}")
            val stream = resp.body.byteStream()
            XmltvParser.parse(
                inputStream = stream,
                options = XmltvParser.Options(
                    channelIds = channelIds,
                    channelNamesLower = channelNamesLower,
                    maxProgrammes = maxProgrammes,
                ),
            )
        }
    }
}
