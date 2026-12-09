package com.lennylxx.iptv.tv.core.domain

import com.lennylxx.iptv.tv.core.model.Channel
import com.lennylxx.iptv.tv.core.model.ChannelCustomization
import com.lennylxx.iptv.tv.core.model.EpgSource
import com.lennylxx.iptv.tv.core.model.EpgSourceKind
import com.lennylxx.iptv.tv.core.model.ManualEpgSource
import com.lennylxx.iptv.tv.core.model.PlaylistEntry
import com.lennylxx.iptv.tv.core.model.PlaylistSourceType
import com.lennylxx.iptv.tv.core.model.Programme

/**
 * Applies user channel customizations (rename, regroup, hide, reorder, custom groups)
 * and builds deduplicated playlists & prioritized EPG sources.
 */
object ChannelCustomizationEngine {

    fun mergePlaylists(entries: List<Pair<String, List<Channel>>>): List<Channel> {
        val byExact = linkedMapOf<String, Channel>()
        for ((playlistId, channels) in entries) {
            for (ch in channels) {
                val exactId = ChannelIdentity.channelExactStreamIdentity(ch)
                val existing = byExact[exactId]
                if (existing == null) {
                    byExact[exactId] = ch.copy(playlistIds = listOf(playlistId))
                } else if (playlistId !in existing.playlistIds) {
                    byExact[exactId] = existing.copy(playlistIds = existing.playlistIds + playlistId)
                }
            }
        }
        return byExact.values.toList()
    }

    fun applyCustomization(
        channels: List<Channel>,
        customization: ChannelCustomization?,
        showHidden: Boolean = false,
    ): List<Channel> {
        if (customization == null) return channels
        val orderRank = customization.order.withIndex().associate { it.value to it.index }

        val mapped = channels.mapNotNull { ch ->
            val key = ChannelIdentity.channelKey(ch)
            val override = customization.overrides[key] ?: customization.overrides[ChannelIdentity.legacyChannelKey(ch)]
            val effectiveGroupKey = override?.group ?: ch.group
            val groupOverride = customization.groupOverrides[effectiveGroupKey]
            val isHidden = (override?.hidden == true) || (groupOverride?.hidden == true)
            if (isHidden && !showHidden) return@mapNotNull null

            val displayGroup = groupOverride?.name?.takeIf { it.isNotBlank() } ?: effectiveGroupKey
            val displayName = override?.name?.takeIf { it.isNotBlank() } ?: ch.name
            val resolvedId = override?.epgChannelId?.takeIf { it.isNotBlank() } ?: ch.id
            val resolvedShift = if (override?.epgOffsetDeltaMinutes != null) {
                (ch.tvgShift ?: 0.0) + (override.epgOffsetDeltaMinutes!! / 60.0)
            } else {
                ch.tvgShift
            }
            ch.copy(
                id = resolvedId,
                name = displayName,
                sourceName = ch.sourceName ?: ch.name,
                group = displayGroup,
                sourceGroup = ch.sourceGroup ?: ch.group,
                groupKey = effectiveGroupKey,
                tvgShift = resolvedShift,
            )
        }

        if (orderRank.isEmpty()) return mapped
        return mapped.withIndex()
            .sortedWith(
                compareBy<IndexedValue<Channel>>(
                    { orderRank[ChannelIdentity.channelKey(it.value)] ?: Int.MAX_VALUE },
                    { it.index },
                ),
            )
            .map { it.value }
    }

    fun buildEpgSources(
        playlists: List<PlaylistEntry>,
        manualSources: List<ManualEpgSource>,
        m3uDiscovered: Map<String, List<String>>,
        offsetsByUrl: Map<String, Int>,
        guideOffSources: Set<String>,
    ): List<EpgSource> {
        val enabledPlaylists = playlists.filter { it.enabled }
        val enabledIds = enabledPlaylists.map { it.id }.toSet()
        val seenUrls = linkedSetOf<String>()
        val result = mutableListOf<EpgSource>()

        // 1. Manual XMLTV sources (highest priority, top to bottom)
        for (manual in manualSources) {
            val url = manual.url.trim()
            if (url.isEmpty() || url in seenUrls) continue
            val scopedIds = if (manual.playlistIds.isEmpty()) {
                emptyList()
            } else {
                manual.playlistIds.filter { it in enabledIds && it !in guideOffSources }
            }
            if (manual.playlistIds.isNotEmpty() && scopedIds.isEmpty()) continue
            seenUrls.add(url)
            result.add(
                EpgSource(
                    url = url,
                    playlistIds = scopedIds,
                    kind = EpgSourceKind.MANUAL,
                    offsetMinutes = offsetsByUrl[url] ?: 0,
                ),
            )
        }

        // 2. M3U header discovered XMLTV URLs
        for (entry in enabledPlaylists) {
            if (entry.id in guideOffSources) continue
            for (rawUrl in m3uDiscovered[entry.id].orEmpty()) {
                val url = rawUrl.trim()
                if (url.isEmpty() || url in seenUrls) continue
                seenUrls.add(url)
                result.add(
                    EpgSource(
                        url = url,
                        playlistIds = listOf(entry.id),
                        kind = EpgSourceKind.M3U,
                        offsetMinutes = offsetsByUrl[url] ?: 0,
                    ),
                )
            }
        }

        // 3. Xtream derived xmltv.php URLs (respecting per-account Guide Off)
        for (entry in enabledPlaylists) {
            if (entry.source != PlaylistSourceType.XTREAM || entry.xtream == null) continue
            if (entry.id in guideOffSources) continue
            val url = XtreamUrlBuilder.epgUrl(entry.url, entry.xtream!!)
            if (url in seenUrls) continue
            seenUrls.add(url)
            result.add(
                EpgSource(
                    url = url,
                    playlistIds = listOf(entry.id),
                    kind = EpgSourceKind.XTREAM,
                    offsetMinutes = offsetsByUrl[url] ?: 0,
                ),
            )
        }

        return result
    }
}

/**
 * Fast binary-search lookup for current and upcoming programmes mirroring `src/utils/epg-time-index.ts`.
 */
object EpgTimeIndex {

    fun findCurrentIndex(programmes: List<Programme>, nowMs: Long): Int {
        if (programmes.isEmpty()) return -1
        var low = 0
        var high = programmes.lastIndex
        while (low <= high) {
            val mid = (low + high) ushr 1
            val p = programmes[mid]
            when {
                nowMs < p.startMs -> high = mid - 1
                nowMs >= p.stopMs -> low = mid + 1
                else -> return mid
            }
        }
        return -1
    }

    fun currentProgramme(programmes: List<Programme>, nowMs: Long): Programme? {
        val idx = findCurrentIndex(programmes, nowMs)
        return if (idx >= 0) programmes[idx] else null
    }

    fun upcomingProgrammes(programmes: List<Programme>, nowMs: Long, count: Int): List<Programme> {
        if (programmes.isEmpty() || count <= 0) return emptyList()
        val curIdx = findCurrentIndex(programmes, nowMs)
        val startIdx = if (curIdx >= 0) {
            curIdx + 1
        } else {
            val ins = programmes.indexOfFirst { it.startMs > nowMs }
            if (ins < 0) return emptyList() else ins
        }
        return programmes.subList(startIdx, minOf(programmes.size, startIdx + count))
    }

    fun progressFraction(programme: Programme, nowMs: Long): Float {
        val span = (programme.stopMs - programme.startMs).toFloat()
        if (span <= 0f) return 0f
        return ((nowMs - programme.startMs) / span).coerceIn(0f, 1f)
    }

    fun applyOffset(programme: Programme, offsetMinutes: Int): Programme {
        if (offsetMinutes == 0) return programme
        val deltaMs = offsetMinutes * 60_000L
        return programme.copy(startMs = programme.startMs + deltaMs, stopMs = programme.stopMs + deltaMs)
    }

    /**
     * Computes effective timezone + source + channel EPG shift in minutes.
     * In [TzMode.FEED] mode, timestamps are shifted by `(feedTzOffsetMinutes - deviceTzOffsetMinutes)`
     * so times render in the broadcast feed's wall clock instead of device local time.
     */
    fun effectiveOffsetMinutes(
        sourceOffsetMinutes: Int = 0,
        channelTvgShiftHours: Double? = null,
        channelOffsetDeltaMinutes: Int = 0,
        tzMode: com.lennylxx.iptv.tv.core.model.TzMode = com.lennylxx.iptv.tv.core.model.TzMode.DEVICE,
        feedTzOffsetMinutes: Int? = null,
        deviceTzOffsetMinutes: Int = 0,
    ): Int {
        val tvgShiftMins = kotlin.math.round((channelTvgShiftHours ?: 0.0) * 60.0).toInt()
        val tzShift = if (tzMode == com.lennylxx.iptv.tv.core.model.TzMode.FEED && feedTzOffsetMinutes != null) {
            feedTzOffsetMinutes - deviceTzOffsetMinutes
        } else {
            0
        }
        return sourceOffsetMinutes + tvgShiftMins + channelOffsetDeltaMinutes + tzShift
    }

    /**
     * Resolves a [Channel] to its matching EPG channel ID using exact ID, case-insensitive ID,
     * and normalized display-name/alias index.
     */
    fun resolveEpgChannelId(
        channel: Channel,
        availableEpgIds: Set<String>,
        lowerIdToActual: Map<String, String>,
        aliasToEpgId: Map<String, String>,
    ): String? {
        if (channel.id.isNotBlank()) {
            if (channel.id in availableEpgIds) return channel.id
            lowerIdToActual[channel.id.lowercase()]?.let { return it }
        }
        val foldedName = TextSearch.foldSearchText(channel.name)
        aliasToEpgId[foldedName]?.let { return it }
        val sourceName = channel.sourceName?.let { TextSearch.foldSearchText(it) }
        if (!sourceName.isNullOrBlank()) {
            aliasToEpgId[sourceName]?.let { return it }
        }
        return null
    }
}
