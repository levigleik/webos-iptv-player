package com.lennylxx.iptv.tv.core.model

import kotlinx.serialization.Serializable

@Serializable
data class VodCategory(
    val id: String,
    val name: String,
)

@Serializable
data class VodItem(
    val accountId: String,
    val streamId: String,
    val name: String,
    val poster: String = "",
    val rating: String = "",
    val categoryId: String = "",
    val containerExtension: String = "",
    val addedAt: Long? = null,
    val year: Int? = null,
    val genre: String? = null,
    val tmdbId: String? = null,
)

@Serializable
data class SidecarSubtitle(
    val id: String,
    val name: String,
    val lang: String = "",
    val url: String = "",
    val text: String? = null,
)

@Serializable
data class VodInfo(
    val plot: String = "",
    val cast: String = "",
    val director: String = "",
    val genre: String = "",
    val releaseDate: String = "",
    val durationSecs: Int = 0,
    val poster: String = "",
    val backdrop: String? = null,
    val subtitles: List<SidecarSubtitle> = emptyList(),
    val imdbId: String = "",
    val tmdbId: String = "",
    val year: Int = 0,
    val originalTitle: String = "",
    val rating: String = "",
)

@Serializable
data class SeriesCategory(
    val id: String,
    val name: String,
)

@Serializable
data class SeriesItem(
    val accountId: String,
    val seriesId: String,
    val name: String,
    val poster: String = "",
    val rating: String = "",
    val categoryId: String = "",
    val addedAt: Long? = null,
    val year: Int? = null,
    val genre: String? = null,
    val tmdbId: String? = null,
)

@Serializable
data class Episode(
    val id: String,
    val title: String,
    val season: Int,
    val episode: Int,
    val containerExtension: String = "",
    val durationSecs: Int = 0,
    val plot: String = "",
    val poster: String = "",
    val subtitles: List<SidecarSubtitle> = emptyList(),
)

@Serializable
data class SeriesInfo(
    val plot: String = "",
    val cast: String = "",
    val director: String = "",
    val genre: String = "",
    val releaseDate: String = "",
    val episodeRunTimeMins: Int = 0,
    val poster: String = "",
    val backdrop: String? = null,
    val rating: String = "",
    val imdbId: String = "",
    val tmdbId: String = "",
    val year: Int = 0,
    val seasons: List<Int> = emptyList(),
    val episodesBySeason: Map<Int, List<Episode>> = emptyMap(),
    val originalTitle: String = "",
)

@Serializable
enum class WatchlistKind {
    VOD,
    SERIES,
}

@Serializable
enum class CatalogMarkKind {
    VOD,
    SERIES,
    EPISODE,
}

@Serializable
data class CatalogMark(
    val accountId: String,
    val kind: CatalogMarkKind,
    val itemId: String,
    val watched: Boolean = false,
    val hidden: Boolean = false,
    val updatedAt: Long,
)

@Serializable
data class WatchlistEntry(
    val accountId: String,
    val kind: WatchlistKind,
    val itemId: String,
    val name: String,
    val poster: String = "",
    val rating: String = "",
    val categoryId: String = "",
    val containerExtension: String? = null,
    val addedAt: Long,
)

@Serializable
enum class ResumeKind {
    VOD,
    EPISODE,
}

@Serializable
data class WatchlistOwner(
    val itemId: String,
    val name: String? = null,
    val poster: String? = null,
)

@Serializable
data class SearchMeta(
    val imdbId: String? = null,
    val tmdbId: String? = null,
    val year: Int? = null,
    val season: Int? = null,
    val episode: Int? = null,
)

@Serializable
data class VodQueueItem(
    val url: String,
    val title: String,
    val poster: String = "",
    val accountId: String,
    val itemId: String,
    val kind: ResumeKind,
    val categoryId: String? = null,
    val parentalItemId: String? = null,
    val subtitles: List<SidecarSubtitle> = emptyList(),
    val searchMeta: SearchMeta? = null,
    val episodeTitle: String? = null,
    val watchlistOwner: WatchlistOwner? = null,
)

@Serializable
data class ResumeEntry(
    val accountId: String,
    val kind: ResumeKind,
    val itemId: String,
    val name: String,
    val poster: String = "",
    val ext: String = "",
    val positionSecs: Double,
    val durationSecs: Double,
    val updatedAt: Long,
    val episodeQueue: List<VodQueueItem>? = null,
    val watchlistOwner: WatchlistOwner? = null,
    val season: Int? = null,
    val episode: Int? = null,
    val categoryId: String? = null,
)

@Serializable
enum class CatalogSortField {
    NAME,
    ADDED,
    RATING,
    YEAR,
}

@Serializable
enum class SortDirection {
    ASC,
    DESC,
}

@Serializable
data class CatalogSortPreference(
    val field: CatalogSortField = CatalogSortField.ADDED,
    val direction: SortDirection = SortDirection.DESC,
)

@Serializable
data class TmdbCastMember(
    val id: Int,
    val name: String,
    val character: String = "",
    val photo: String = "",
)
