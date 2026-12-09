package com.lennylxx.iptv.tv.core.model

import kotlinx.serialization.Serializable

const val UNCATEGORIZED_GROUP = "builtin:uncategorized"

enum class BuiltinChannelGroup(val key: String) {
    ALL("builtin:all"),
    FAVORITES("builtin:favorites"),
    RECENTLY_WATCHED("builtin:recently-watched"),
}

@Serializable
enum class XtreamCatchupSourceKind {
    PATH_TS,
    PATH_BARE,
    PATH_HLS,
    LEGACY_TS,
    LEGACY_BARE,
    LEGACY_HLS,
}

@Serializable
data class XtreamCatchupSource(
    val kind: XtreamCatchupSourceKind,
    val url: String,
)

@Serializable
data class Channel(
    val id: String = "",
    val name: String,
    val logo: String = "",
    val group: String = UNCATEGORIZED_GROUP,
    val url: String,
    val extras: Map<String, String>? = null,
    val sourceAttributes: Map<String, String>? = null,
    val httpHeaders: Map<String, String>? = null,
    val urlSuffix: String? = null,
    val channelNumber: Int? = null,
    val tvgShift: Double? = null,
    val radio: Boolean = false,
    val sourceGroups: List<String>? = null,
    val sourceName: String? = null,
    val sourceGroup: String? = null,
    val groupKey: String? = null,
    val playlistIds: List<String> = emptyList(),
    val catchup: String = "",
    val catchupSource: String = "",
    val catchupAccountId: String? = null,
    val catchupStreamId: String? = null,
    val catchupDays: Int = 0,
    val catchupDerived: Boolean = false,
    val catchupInherited: Boolean = false,
    val catchupCorrection: Double? = null,
    val catchupTimeZone: String? = null,
    val catchupTimeOffsetMinutes: Int? = null,
    val seekPreview: String? = null,
)

@Serializable
data class LastChannel(
    val index: Int,
    val key: String? = null,
    val stream: String? = null,
    val exact: String? = null,
)

@Serializable
enum class LivePlaybackStatus {
    LOADING,
    PLAYING,
    BUFFERING,
    PAUSED,
    ERROR,
}

@Serializable
enum class ChannelHealthStatus {
    HEALTHY,
    SUSPECT,
    UNAVAILABLE,
}

@Serializable
data class ChannelHealthRecord(
    val status: ChannelHealthStatus,
    val consecutiveFailures: Int,
    val lastCheckedAt: Long,
    val lastHealthyAt: Long? = null,
    val latencyMs: Long? = null,
    val error: String? = null,
)

@Serializable
data class PlaylistTab(
    val id: String,
    val name: String,
)

@Serializable
enum class PlaylistFormat {
    EXTENDED_M3U,
    DASH,
    HLS_MASTER,
    HLS_MEDIA,
    SIMPLE_M3U,
    XMLTV,
    JSON,
    HTML,
    UNKNOWN,
}

@Serializable
data class PlaylistFormatDetection(
    val format: PlaylistFormat,
    val confidence: Double,
    val reason: String,
    val hadBom: Boolean,
)

@Serializable
enum class ParseIssueLevel {
    WARNING,
    ERROR,
}

@Serializable
data class PlaylistParseIssue(
    val level: ParseIssueLevel,
    val code: String,
    val message: String,
    val line: Int,
)

@Serializable
data class ParsedPlaylist(
    val channels: List<Channel>,
    val groups: List<String>,
    val epgUrl: String = "",
    val epgUrls: List<String> = emptyList(),
    val headerAttributes: Map<String, String> = emptyMap(),
    val maxConnections: Int? = null,
    val name: String? = null,
    val format: PlaylistFormat = PlaylistFormat.EXTENDED_M3U,
    val issues: List<PlaylistParseIssue> = emptyList(),
)

@Serializable
enum class XtreamLiveOutputPreference {
    AUTO,
    TS,
    HLS,
}

@Serializable
enum class XtreamLiveCategoryFilterMode {
    INCLUDE,
    EXCLUDE,
}

@Serializable
data class XtreamLiveCategoryFilter(
    val mode: XtreamLiveCategoryFilterMode,
    val ids: List<String>,
)

@Serializable
data class XtreamLiveCategorySnapshot(
    val knownIds: List<String>,
    val announcedIds: List<String>,
    val counts: Map<String, Int>,
)

@Serializable
enum class PlaylistSourceType {
    URL,
    UPLOAD,
    XTREAM,
}

@Serializable
data class XtreamCredentials(
    val username: String,
    val password: String,
    val liveOutput: XtreamLiveOutputPreference = XtreamLiveOutputPreference.AUTO,
    val liveCategories: XtreamLiveCategoryFilter? = null,
)

@Serializable
data class PlaylistEntry(
    val id: String,
    val name: String,
    val url: String,
    val source: PlaylistSourceType = PlaylistSourceType.URL,
    val enabled: Boolean = true,
    val xtream: XtreamCredentials? = null,
    val count: Int? = null,
    val revision: Long? = null,
)

@Serializable
data class ChannelOverride(
    val name: String? = null,
    val group: String? = null,
    val epgChannelId: String? = null,
    val epgOffsetDeltaMinutes: Int? = null,
    val hidden: Boolean = false,
)

@Serializable
data class GroupOverride(
    val name: String? = null,
    val hidden: Boolean = false,
)

@Serializable
data class ChannelCustomization(
    val version: Int = AppConfig.CHANNEL_CUSTOMIZATION_VERSION,
    val overrides: Map<String, ChannelOverride> = emptyMap(),
    val order: List<String> = emptyList(),
    val groupOrder: List<String> = emptyList(),
    val groupOverrides: Map<String, GroupOverride> = emptyMap(),
    val customGroups: List<String> = emptyList(),
)

@Serializable
data class ChannelScope(
    val group: String = BuiltinChannelGroup.ALL.key,
    val playlist: String? = null,
)

@Serializable
enum class ChannelCycleMode {
    GLOBAL,
    ACTIVE,
}

@Serializable
data class RecentlyWatchedLiveEntry(
    val channelKey: String,
    val updatedAt: Long,
)
