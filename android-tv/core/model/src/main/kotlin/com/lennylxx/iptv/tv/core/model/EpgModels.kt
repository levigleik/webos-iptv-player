package com.lennylxx.iptv.tv.core.model

import kotlinx.serialization.Serializable

@Serializable
enum class EpgSourceKind {
    MANUAL,
    M3U,
    XTREAM,
}

@Serializable
data class EpgSource(
    val url: String,
    val playlistIds: List<String> = emptyList(),
    val kind: EpgSourceKind,
    val offsetMinutes: Int = 0,
)

@Serializable
data class ManualEpgSource(
    val url: String,
    val playlistIds: List<String> = emptyList(),
)

@Serializable
data class Programme(
    val startMs: Long,
    val stopMs: Long,
    val title: String,
    val description: String = "",
    val category: String = "",
    val icon: String = "",
    val catchupId: String? = null,
)

@Serializable
data class EpgChannel(
    val name: String,
    val icon: String = "",
    val aliases: List<String> = emptyList(),
)

@Serializable
data class ParsedEpg(
    val channels: Map<String, EpgChannel>,
    val programmes: Map<String, List<Programme>>,
    val channelCatalogComplete: Boolean = true,
    val sourceName: String? = null,
    val tzOffsetMinutes: Int? = null,
)

@Serializable
data class CatchupInfo(
    val startMs: Long,
    val endMs: Long,
    val title: String,
    val description: String = "",
    val icon: String = "",
    val epgSourceUrl: String? = null,
    val catchupId: String? = null,
    val resumeSecs: Double? = null,
)

@Serializable
data class CatchupProgressEntry(
    val channelKey: String,
    val progStartMs: Long,
    val progEndMs: Long,
    val epgSourceUrl: String? = null,
    val title: String? = null,
    val description: String? = null,
    val icon: String? = null,
    val catchupId: String? = null,
    val positionSecs: Double,
    val durationSecs: Double,
    val updatedAt: Long,
    val completed: Boolean = false,
)

@Serializable
data class Reminder(
    val channelKey: String,
    val channelName: String,
    val playlistIds: List<String> = emptyList(),
    val epgSourceUrl: String? = null,
    val title: String,
    val startMs: Long,
    val stopMs: Long,
    val answered: Boolean = false,
)

@Serializable
enum class TzMode {
    DEVICE,
    FEED,
}
