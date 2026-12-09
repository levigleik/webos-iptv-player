package com.lennylxx.iptv.tv.core.player

import androidx.annotation.OptIn
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.MimeTypes
import androidx.media3.common.util.UnstableApi
import androidx.media3.datasource.DataSource
import androidx.media3.datasource.okhttp.OkHttpDataSource
import androidx.media3.exoplayer.drm.DefaultDrmSessionManager
import androidx.media3.exoplayer.drm.FrameworkMediaDrm
import androidx.media3.exoplayer.drm.HttpMediaDrmCallback
import androidx.media3.exoplayer.drm.LocalMediaDrmCallback
import androidx.media3.exoplayer.source.DefaultMediaSourceFactory
import androidx.media3.exoplayer.source.MediaSource
import com.lennylxx.iptv.tv.core.domain.ChannelIdentity
import com.lennylxx.iptv.tv.core.domain.DrmConfigParser
import com.lennylxx.iptv.tv.core.model.Channel
import com.lennylxx.iptv.tv.core.model.DrmConfig
import com.lennylxx.iptv.tv.core.model.DrmScheme
import com.lennylxx.iptv.tv.core.model.HeaderPlaybackMode
import com.lennylxx.iptv.tv.core.model.SidecarSubtitle
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import kotlinx.serialization.json.putJsonArray
import kotlinx.serialization.json.addJsonObject
import okhttp3.Cookie
import okhttp3.CookieJar
import okhttp3.HttpUrl
import okhttp3.OkHttpClient
import java.util.concurrent.ConcurrentHashMap
import kotlin.io.encoding.Base64
import kotlin.io.encoding.ExperimentalEncodingApi

data class StreamRequest(
    val url: String,
    val title: String,
    val httpHeaders: Map<String, String> = emptyMap(),
    val drmConfig: DrmConfig? = null,
    val sidecarSubtitles: List<SidecarSubtitle> = emptyList(),
    val startPositionMs: Long = C.TIME_UNSET,
    val isRadio: Boolean = false,
) {
    companion object {
        fun fromChannel(channel: Channel, headerMode: HeaderPlaybackMode): StreamRequest {
            val headers = if (headerMode == HeaderPlaybackMode.ON) {
                ChannelIdentity.channelHttpHeaders(channel)
            } else {
                emptyMap()
            }
            return StreamRequest(
                url = channel.url,
                title = channel.name,
                httpHeaders = headers,
                drmConfig = DrmConfigParser.parse(channel.extras),
                isRadio = channel.radio,
            )
        }
    }
}

/**
 * Builds Media3 MediaSources with per-stream OkHttp headers, session cookies,
 * Widevine / PlayReady / ClearKey DRM, and sidecar subtitles.
 */
@OptIn(UnstableApi::class)
object MediaSourceFactoryBuilder {

    fun buildMediaSource(
        baseClient: OkHttpClient,
        request: StreamRequest,
    ): MediaSource {
        val sessionClient = baseClient.newBuilder()
            .cookieJar(InMemorySessionCookieJar())
            .build()

        val dataSourceFactory = OkHttpDataSource.Factory(sessionClient).apply {
            if (request.httpHeaders.isNotEmpty()) {
                val headers = LinkedHashMap(request.httpHeaders)
                headers.entries.firstOrNull { it.key.equals("User-Agent", ignoreCase = true) }?.let { ua ->
                    setUserAgent(ua.value)
                    headers.remove(ua.key)
                }
                if (headers.isNotEmpty()) {
                    setDefaultRequestProperties(headers)
                }
            }
        }

        val mediaItem = buildMediaItem(request)
        val sourceFactory = DefaultMediaSourceFactory(dataSourceFactory)

        val drm = request.drmConfig
        if (drm != null && drm.scheme == DrmScheme.CLEARKEY && drm.clearKeys.isNotEmpty()) {
            val clearKeyPayload = buildClearKeyJson(drm.clearKeys)
            val callback = LocalMediaDrmCallback(clearKeyPayload.toByteArray(Charsets.UTF_8))
            val drmManager = DefaultDrmSessionManager.Builder()
                .setUuidAndExoMediaDrmProvider(C.CLEARKEY_UUID, FrameworkMediaDrm.DEFAULT_PROVIDER)
                .build(callback)
            sourceFactory.setDrmSessionManagerProvider { drmManager }
        } else if (drm != null && !drm.licenseUrl.isNullOrBlank()) {
            val uuid = when (drm.scheme) {
                DrmScheme.WIDEVINE -> C.WIDEVINE_UUID
                DrmScheme.PLAYREADY -> C.PLAYREADY_UUID
                DrmScheme.CLEARKEY -> C.CLEARKEY_UUID
            }
            val callback = HttpMediaDrmCallback(drm.licenseUrl, dataSourceFactory).apply {
                drm.licenseHeaders.forEach { (k, v) -> setKeyRequestProperty(k, v) }
            }
            val drmManager = DefaultDrmSessionManager.Builder()
                .setUuidAndExoMediaDrmProvider(uuid, FrameworkMediaDrm.DEFAULT_PROVIDER)
                .build(callback)
            sourceFactory.setDrmSessionManagerProvider { drmManager }
        }

        return sourceFactory.createMediaSource(mediaItem)
    }

    fun buildMediaItem(request: StreamRequest): MediaItem {
        val builder = MediaItem.Builder().setUri(request.url)
        val mime = guessMimeType(request.url)
        if (mime != null) builder.setMimeType(mime)

        if (request.sidecarSubtitles.isNotEmpty()) {
            val subs = request.sidecarSubtitles
                .filter { it.url.isNotBlank() }
                .map { sub ->
                    MediaItem.SubtitleConfiguration.Builder(android.net.Uri.parse(sub.url))
                        .setId(sub.id)
                        .setLabel(sub.name)
                        .setLanguage(sub.lang.ifBlank { null })
                        .setMimeType(guessSubtitleMime(sub.url))
                        .build()
                }
            builder.setSubtitleConfigurations(subs)
        }
        return builder.build()
    }

    fun buildClearKeyJson(clearKeysHex: Map<String, String>): String {
        val obj = buildJsonObject {
            putJsonArray("keys") {
                for ((kidHex, keyHex) in clearKeysHex) {
                    addJsonObject {
                        put("kty", "oct")
                        put("kid", hexToBase64Url(kidHex))
                        put("k", hexToBase64Url(keyHex))
                    }
                }
            }
            put("type", "temporary")
        }
        return obj.toString()
    }

    @OptIn(ExperimentalEncodingApi::class)
    private fun hexToBase64Url(hex: String): String {
        val bytes = ByteArray(hex.length / 2) { i ->
            hex.substring(i * 2, i * 2 + 2).toInt(16).toByte()
        }
        return Base64.UrlSafe.withPadding(Base64.PaddingOption.ABSENT).encode(bytes)
    }

    private fun guessMimeType(url: String): String? {
        val path = url.substringBefore('?').substringBefore('#').lowercase()
        return when {
            path.endsWith(".m3u8") -> MimeTypes.APPLICATION_M3U8
            path.endsWith(".mpd") -> MimeTypes.APPLICATION_MPD
            else -> null
        }
    }

    private fun guessSubtitleMime(url: String): String {
        val path = url.substringBefore('?').substringBefore('#').lowercase()
        return when {
            path.endsWith(".vtt") -> MimeTypes.TEXT_VTT
            path.endsWith(".ass") || path.endsWith(".ssa") -> MimeTypes.TEXT_SSA
            else -> MimeTypes.APPLICATION_SUBRIP
        }
    }
}

private class InMemorySessionCookieJar : CookieJar {
    private val store = ConcurrentHashMap<String, List<Cookie>>()

    override fun saveFromResponse(url: HttpUrl, cookies: List<Cookie>) {
        if (cookies.isNotEmpty()) {
            store[url.host] = cookies
        }
    }

    override fun loadForRequest(url: HttpUrl): List<Cookie> = store[url.host].orEmpty()
}
