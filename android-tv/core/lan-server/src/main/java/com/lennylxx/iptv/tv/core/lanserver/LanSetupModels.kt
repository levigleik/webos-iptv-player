package com.lennylxx.iptv.tv.core.lanserver

import com.lennylxx.iptv.tv.core.model.ManualEpgSource
import com.lennylxx.iptv.tv.core.model.UploadedPlaylistMeta
import kotlinx.serialization.Serializable

@Serializable
data class LanPlaylistSummary(
    val id: String,
    val name: String,
    val url: String,
    val enabled: Boolean = true,
)

@Serializable
data class LanXtreamSummary(
    val id: String,
    val name: String,
    val serverUrl: String,
    val username: String,
    val enabled: Boolean = true,
)

@Serializable
data class LanUploadedSummary(
    val id: String,
    val uploadId: String,
    val enabled: Boolean = true,
)

@Serializable
data class LanOnlineSubtitlesSummary(
    val preferredLanguage: String = "",
    val subdlConfigured: Boolean = false,
    val assrtConfigured: Boolean = false,
    val opensubtitlesConfigured: Boolean = false,
    val opensubtitlesApiKeyConfigured: Boolean = false,
    val opensubtitlesPasswordConfigured: Boolean = false,
    val opensubtitlesUsername: String = "",
)

@Serializable
data class LanSetupState(
    val playlists: List<LanPlaylistSummary> = emptyList(),
    val xtreamAccounts: List<LanXtreamSummary> = emptyList(),
    val uploadedPlaylists: List<LanUploadedSummary> = emptyList(),
    val manualEpgSources: List<ManualEpgSource> = emptyList(),
    val onlineSubtitles: LanOnlineSubtitlesSummary = LanOnlineSubtitlesSummary(),
)

data class LanServerSessionInfo(
    val ip: String,
    val port: Int,
    val setupUrl: String,
    val manualUrl: String,
    val pairingCode: String,
    val token: String,
)

sealed interface LanSetupAction {
    val id: Long

    data class AddPlaylist(override val id: Long, val name: String, val url: String) : LanSetupAction
    data class AddXtream(override val id: Long, val serverUrl: String, val username: String, val password: String) : LanSetupAction
    data class SetManualEpgSources(override val id: Long, val sources: List<ManualEpgSource>) : LanSetupAction
    data class RemoveSource(override val id: Long, val sourceId: String) : LanSetupAction
    data class SetSourceEnabled(override val id: Long, val sourceId: String, val enabled: Boolean) : LanSetupAction
    data class UpdateOnlineSubtitles(
        override val id: Long,
        val preferredLanguage: String,
        val subdlApiKey: String? = null,
        val assrtApiKey: String? = null,
        val clearOpenSubtitles: Boolean = false,
        val openSubtitlesApiKey: String? = null,
        val openSubtitlesUsername: String? = null,
        val openSubtitlesPassword: String? = null,
    ) : LanSetupAction
}

sealed interface LanUploadEvent {
    data class Added(val meta: UploadedPlaylistMeta) : LanUploadEvent
    data class Deleted(val uploadId: String) : LanUploadEvent
}
