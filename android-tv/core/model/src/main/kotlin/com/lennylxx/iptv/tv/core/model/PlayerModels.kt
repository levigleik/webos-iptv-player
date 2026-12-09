package com.lennylxx.iptv.tv.core.model

import kotlinx.serialization.Serializable

@Serializable
enum class AspectRatioMode(val id: String) {
    AUTO("auto"),
    RATIO_16_9("16:9"),
    RATIO_4_3("4:3"),
    ZOOM("zoom");

    companion object {
        fun fromId(id: String?): AspectRatioMode =
            entries.firstOrNull { it.id == id } ?: AUTO
    }
}

@Serializable
data class AudioTrackOption(
    val index: Int,
    val label: String,
    val language: String = "",
    val name: String = "",
    val active: Boolean = false,
    val available: Boolean = true,
)

@Serializable
data class AudioPref(
    val name: String,
    val lang: String,
)

@Serializable
data class SubtitleTrackOption(
    val index: Int, // -1 represents Off
    val label: String,
    val language: String = "",
    val name: String = "",
    val active: Boolean = false,
    val available: Boolean = true,
    val isForced: Boolean = false,
)

@Serializable
data class SubtitlePref(
    val off: Boolean = false,
    val name: String = "",
    val lang: String = "",
    val cc: Boolean = false,
)

@Serializable
enum class DrmScheme {
    WIDEVINE,
    PLAYREADY,
    CLEARKEY,
}

@Serializable
data class DrmConfig(
    val scheme: DrmScheme,
    val licenseUrl: String? = null,
    val licenseHeaders: Map<String, String> = emptyMap(),
    val clearKeys: Map<String, String> = emptyMap(),
)

@Serializable
data class StreamInfo(
    val width: Int = 0,
    val height: Int = 0,
    val frameRate: Float = 0f,
    val videoCodec: String = "",
    val audioCodec: String = "",
    val audioChannels: Int = 0,
    val hdrLabel: String = "",
    val bitrateBps: Int = 0,
) {
    val resolutionLabel: String
        get() = when {
            height >= 2160 || width >= 3840 -> "4K"
            height >= 1440 -> "1440p"
            height >= 1080 -> "1080p"
            height >= 720 -> "720p"
            height >= 576 -> "576p"
            height >= 480 -> "480p"
            height > 0 -> "${height}p"
            else -> ""
        }
}

@Serializable
data class DvrWindow(
    val startSecs: Double,
    val endSecs: Double,
    val currentSecs: Double,
) {
    val spanSecs: Double get() = (endSecs - startSecs).coerceAtLeast(0.0)
    val available: Boolean get() = spanSecs > AppConfig.Player.DVR_MIN_WINDOW_SECS
    val atLiveEdge: Boolean get() = (endSecs - currentSecs) <= AppConfig.Player.DVR_LIVE_EDGE_SECS
}

@Serializable
enum class SubtitleProviderId {
    SUBDL,
    OPENSUBTITLES,
    ASSRT,
}

@Serializable
enum class SubtitleFormat {
    SRT,
    VTT,
    ASS,
    SSA,
}

@Serializable
data class PickedOnlineSub(
    val providerId: SubtitleProviderId,
    val id: String,
    val name: String,
    val lang: String,
    val format: SubtitleFormat,
)

@Serializable
data class SubtitleQuery(
    val title: String,
    val type: String = "movie", // "movie" or "episode"
    val imdbId: String? = null,
    val tmdbId: String? = null,
    val year: Int? = null,
    val season: Int? = null,
    val episode: Int? = null,
    val manualQuery: String? = null,
)

@Serializable
data class OnlineSubtitleResult(
    val providerId: SubtitleProviderId,
    val id: String,
    val language: String,
    val releaseName: String,
    val fileName: String,
    val format: SubtitleFormat,
    val hearingImpaired: Boolean = false,
    val downloads: Int = 0,
)

data class SubtitleText(
    val text: String,
    val format: SubtitleFormat,
)

@Serializable
data class LiveCategoryInfo(
    val id: String,
    val name: String,
)

@Serializable
data class UploadedPlaylistMeta(
    val id: String,
    val name: String,
    val count: Int,
    val uploadedAt: Long,
    val filePath: String = "",
)
