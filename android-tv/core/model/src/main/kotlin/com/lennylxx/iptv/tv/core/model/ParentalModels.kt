package com.lennylxx.iptv.tv.core.model

import kotlinx.serialization.Serializable

@Serializable
enum class ParentalRuleValue {
    ALLOW,
    PROTECT,
}

@Serializable
enum class ParentalConcealMode {
    SHOW_LOCKED,
    HIDE_LOCKED,
}

@Serializable
enum class ParentalUnlockDuration {
    ONCE,
    FIVE_MINUTES,
    FIFTEEN_MINUTES,
    UNTIL_BACKGROUNDED,
}

@Serializable
data class ParentalPinThrottle(
    val failures: Int = 0,
    val lockouts: Int = 0,
    val blockedUntil: Long = 0L,
)

@Serializable
data class ParentalPinRecord(
    val algorithm: String = "sha256",
    val salt: String,
    val digest: String,
)

@Serializable
data class ParentalControlConfig(
    val version: Int = AppConfig.PARENTAL_CONTROL_VERSION,
    val enabled: Boolean = false,
    val pin: ParentalPinRecord? = null,
    val concealMode: ParentalConcealMode = ParentalConcealMode.SHOW_LOCKED,
    val unlockDuration: ParentalUnlockDuration = ParentalUnlockDuration.UNTIL_BACKGROUNDED,
    val groupRules: Map<String, ParentalRuleValue> = emptyMap(),
    val itemRules: Map<String, ParentalRuleValue> = emptyMap(),
    val approvedSources: List<String> = emptyList(),
)

@Serializable
enum class AppSection(val id: String, val xtreamOnly: Boolean) {
    SEARCH("search", true),
    HOME("home", true),
    MOVIES("movies", true),
    SERIES("series", true),
    LIVE("live", false),
    EPG("epg", false),
    SETTINGS("settings", false);

    companion object {
        val defaultOrder: List<AppSection> = listOf(HOME, MOVIES, SERIES, LIVE, EPG, SETTINGS)

        fun orderSections(savedIds: List<String>): List<AppSection> {
            val orderable = defaultOrder
            val byId = orderable.associateBy { it.id }
            val result = mutableListOf<AppSection>()
            for (id in savedIds) {
                val sec = byId[id]
                if (sec != null && sec !in result) result.add(sec)
            }
            for (sec in orderable) {
                if (sec !in result) result.add(sec)
            }
            return result
        }
    }
}

@Serializable
enum class OverlayStyle(val id: String) {
    DARK("dark"),
    FROSTED("frosted");

    companion object {
        fun fromId(id: String?): OverlayStyle =
            entries.firstOrNull { it.id == id } ?: DARK
    }
}

@Serializable
enum class AnimationMode(val id: String) {
    ESSENTIAL("essential"),
    REDUCED("reduced"),
    FULL("full");

    companion object {
        fun fromId(id: String?): AnimationMode =
            entries.firstOrNull { it.id == id } ?: FULL
    }
}

@Serializable
enum class HeaderPlaybackMode(val id: String) {
    ON("on"),
    OFF("off");

    companion object {
        fun fromId(id: String?): HeaderPlaybackMode =
            entries.firstOrNull { it.id == id } ?: ON
    }
}

@Serializable
enum class AutoFrameRateMode(val id: String) {
    OFF("off"),
    SEAMLESS("seamless"),
    ALWAYS("always");

    companion object {
        fun fromId(id: String?): AutoFrameRateMode =
            entries.firstOrNull { it.id == id } ?: OFF
    }
}

@Serializable
data class OnlineSubtitleConfig(
    val preferredLanguage: String = "",
    val onlyPreferredLanguage: Boolean = false,
    val subdlApiKey: String = "",
    val assrtApiKey: String = "",
    val opensubtitlesApiKey: String = "",
    val opensubtitlesUsername: String = "",
    val opensubtitlesPassword: String = "",
    val opensubtitlesToken: String = "",
)

@Serializable
data class AppPreferences(
    val themeId: String = "midnight",
    val overlayStyle: OverlayStyle = OverlayStyle.DARK,
    val textSizePercent: Int = 100,
    val animationMode: AnimationMode = AnimationMode.FULL,
    val localePreference: String = "system",
    val autoPlay: Boolean = false,
    val livePreview: Boolean = false,
    val showGuideTab: Boolean = false,
    val tabOrder: List<String> = AppSection.defaultOrder.map { it.id },
    val channelCycleMode: ChannelCycleMode = ChannelCycleMode.GLOBAL,
    val headerPlayback: HeaderPlaybackMode = HeaderPlaybackMode.ON,
    val playerOsdTimeoutMs: Long = AppConfig.Player.DEFAULT_OSD_TIMEOUT_MS,
    val numberEntryTimeoutMs: Long = AppConfig.Player.DEFAULT_NUMBER_ENTRY_TIMEOUT_MS,
    val liveReconnectAttempts: Int = AppConfig.Player.DEFAULT_LIVE_RECONNECT_ATTEMPTS,
    val playlistRefreshIntervalHours: Int = AppConfig.DEFAULT_PLAYLIST_REFRESH_INTERVAL_HOURS,
    val epgRefreshIntervalHours: Int = AppConfig.DEFAULT_EPG_REFRESH_INTERVAL_HOURS,
    val xtreamCatalogRefreshIntervalHours: Int = AppConfig.DEFAULT_XTREAM_CATALOG_REFRESH_INTERVAL_HOURS,
    val tzMode: TzMode = TzMode.DEVICE,
    val epgOffsetsByUrl: Map<String, Int> = emptyMap(),
    val hideArabic: Boolean = false,
    val showHiddenChannels: Boolean = false,
    val selectedXtreamAccountId: String? = null,
    val guideOffSources: Set<String> = emptySet(),
    val autoFrameRate: Boolean = false,
    val autoFrameRateMode: AutoFrameRateMode = AutoFrameRateMode.OFF,
    val watchNextEnabled: Boolean = true,
    val vodSort: CatalogSortPreference = CatalogSortPreference(),
    val seriesSort: CatalogSortPreference = CatalogSortPreference(),
    val tmdbApiKey: String = "",
    val omdbApiKey: String = "",
    val onlineSubtitleConfig: OnlineSubtitleConfig = OnlineSubtitleConfig(),
)
