package com.lennylxx.iptv.tv.core.domain

import com.lennylxx.iptv.tv.core.model.Channel
import com.lennylxx.iptv.tv.core.model.LastChannel
import com.lennylxx.iptv.tv.core.model.ResumeKind
import com.lennylxx.iptv.tv.core.model.VodQueueItem
import java.net.URLDecoder

/**
 * Channel identity and stable hashing mirroring `src/utils/channel-identity.ts`.
 * Produces deterministic 8-hex-char FNV-1a keys that survive rotating auth tokens.
 */
object ChannelIdentity {
    private val VOLATILE_QUERY_PARAMS = setOf(
        "access_token",
        "auth",
        "auth_token",
        "e",
        "exp",
        "expires",
        "expiry",
        "hdnea",
        "hdnts",
        "key",
        "mac",
        "signature",
        "sig",
        "token",
        "wmsauthsign",
    )

    private val DRM_OPTION_KEYS = listOf(
        "inputstream.adaptive.license_type",
        "inputstream.adaptive.license_key",
        "inputstream.adaptive.drm_legacy",
        "inputstream.adaptive.drm",
        "inputstream.adaptive.license_data",
    )

    fun fnv1a32Hex(input: String): String {
        var h = 0x811c9dc5.toInt()
        for (i in input.indices) {
            h = h xor input[i].code
            h *= 0x01000193
        }
        return h.toUInt().toString(16).padStart(8, '0')
    }

    fun stableStreamUrl(url: String): String {
        val withoutFragment = url.substringBefore('#')
        val queryAt = withoutFragment.indexOf('?')
        if (queryAt < 0) return withoutFragment
        val base = withoutFragment.substring(0, queryAt)
        val filtered = withoutFragment.substring(queryAt + 1)
            .split('&')
            .filter { part -> part.isNotEmpty() && queryParamName(part) !in VOLATILE_QUERY_PARAMS }
            .sorted()
            .joinToString("&")
        return if (filtered.isNotEmpty()) "$base?$filtered" else base
    }

    fun channelIdentityUrl(channel: Channel): String =
        if (!channel.urlSuffix.isNullOrEmpty()) "${channel.url}|${channel.urlSuffix}" else channel.url

    fun channelKey(channel: Channel): String =
        fnv1a32Hex(stableStreamUrl(channelIdentityUrl(channel)))

    fun legacyChannelKey(channel: Channel): String =
        fnv1a32Hex(channelIdentityUrl(channel).substringBefore('#').substringBefore('?'))

    fun channelHttpHeaders(channel: Channel): Map<String, String> {
        val headers = linkedMapOf<String, String>()
        channel.extras?.get("http-referrer")?.takeIf { it.isNotBlank() }?.let { headers["Referer"] = it }
        channel.extras?.get("http-user-agent")?.takeIf { it.isNotBlank() }?.let { headers["User-Agent"] = it }
        channel.httpHeaders?.forEach { (name, value) ->
            val lower = name.lowercase()
            if (lower == "referer" || lower == "referrer") headers.remove("Referer")
            else if (lower == "user-agent") headers.remove("User-Agent")
            if (value.isNotBlank()) headers[name] = value
        }
        return headers
    }

    fun channelStreamIdentity(channel: Channel): String {
        val stable = stableStreamUrl(channel.url)
        val withSuffix = if (!channel.urlSuffix.isNullOrEmpty()) "$stable|${channel.urlSuffix}" else stable
        return appendStreamFields(channel, withSuffix)
    }

    fun channelExactStreamIdentity(channel: Channel): String =
        appendStreamFields(channel, channelIdentityUrl(channel))

    fun channelStreamKey(channel: Channel): String = fnv1a32Hex(channelStreamIdentity(channel))

    fun channelExactStreamKey(channel: Channel): String = fnv1a32Hex(channelExactStreamIdentity(channel))

    fun toLastChannel(index: Int, channel: Channel): LastChannel = LastChannel(
        index = index,
        key = channelKey(channel),
        stream = channelStreamKey(channel),
        exact = channelExactStreamKey(channel),
    )

    /**
     * Resolves a persisted [LastChannel] most precise first:
     * exact -> stream -> key -> clamped index.
     */
    fun resolveLastChannelIndex(last: LastChannel, channels: List<Channel>): Int? {
        if (channels.isEmpty()) return null
        if (!last.exact.isNullOrEmpty()) {
            val idx = channels.indexOfFirst { channelExactStreamKey(it) == last.exact }
            if (idx >= 0) return idx
        }
        if (!last.stream.isNullOrEmpty()) {
            val idx = channels.indexOfFirst { channelStreamKey(it) == last.stream }
            if (idx >= 0) return idx
        }
        if (!last.key.isNullOrEmpty()) {
            val idx = channels.indexOfFirst { channelKey(it) == last.key || legacyChannelKey(it) == last.key }
            if (idx >= 0) return idx
        }
        return last.index.takeIf { it in channels.indices }
    }

    fun playbackPreferenceKey(channel: Channel?, vod: VodQueueItem?): String = when {
        vod != null -> "vod:${vod.accountId}:${vod.kind.name.lowercase()}:${vod.itemId}"
        channel != null -> channelKey(channel)
        else -> ""
    }

    fun aspectPreferenceKey(channel: Channel?, vod: VodQueueItem?): String {
        if (vod?.kind == ResumeKind.EPISODE && vod.watchlistOwner != null) {
            return "vod:${vod.accountId}:series:${vod.watchlistOwner!!.itemId}"
        }
        return playbackPreferenceKey(channel, vod)
    }

    private fun appendStreamFields(channel: Channel, baseUrl: String): String {
        val fields = mutableListOf<String>()
        channelHttpHeaders(channel).forEach { (name, value) ->
            fields.add("header:${name.lowercase()}:$value")
        }
        val extras = channel.extras.orEmpty()
        for (opt in DRM_OPTION_KEYS) {
            val value = extras[opt]
            if (!value.isNullOrEmpty()) fields.add("option:$opt:$value")
        }
        return if (fields.isEmpty()) baseUrl else "$baseUrl\n${fields.sorted().joinToString("\n")}"
    }

    private fun queryParamName(part: String): String {
        val raw = part.substringBefore('=').replace('+', ' ')
        return runCatching { URLDecoder.decode(raw, "UTF-8").lowercase() }.getOrDefault(raw.lowercase())
    }
}
