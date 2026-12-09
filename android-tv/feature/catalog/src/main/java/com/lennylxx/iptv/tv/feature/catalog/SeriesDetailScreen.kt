package com.lennylxx.iptv.tv.feature.catalog

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.scale
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import com.lennylxx.iptv.tv.core.designsystem.components.WebDetailButton
import com.lennylxx.iptv.tv.core.designsystem.components.WebFocusBox
import com.lennylxx.iptv.tv.core.designsystem.components.WebIcons
import com.lennylxx.iptv.tv.core.designsystem.components.WebTabButton
import com.lennylxx.iptv.tv.core.designsystem.components.webFocusRing
import com.lennylxx.iptv.tv.core.designsystem.theme.LocalIptvColors
import com.lennylxx.iptv.tv.core.designsystem.theme.WEB_RADIUS_PX
import com.lennylxx.iptv.tv.core.designsystem.theme.catalogControl
import com.lennylxx.iptv.tv.core.designsystem.theme.catalogSurface
import com.lennylxx.iptv.tv.core.designsystem.theme.wdp
import com.lennylxx.iptv.tv.core.designsystem.theme.wsp
import com.lennylxx.iptv.tv.core.domain.LostAccents
import com.lennylxx.iptv.tv.core.i18n.R as I18nR
import com.lennylxx.iptv.tv.core.model.Episode
import com.lennylxx.iptv.tv.core.model.ResumeEntry
import com.lennylxx.iptv.tv.core.model.SeriesInfo
import com.lennylxx.iptv.tv.core.model.SeriesItem

private val EPISODE_LABEL = Regex("""^(.*?) — S(\d+)E(\d+)(?: — |$)""")

// `resumeEpisodeCode()` in series.ts: "S1 E3" on the Resume button.
internal fun resumeEpisodeCode(entry: ResumeEntry): String {
    if (entry.season != null && entry.episode != null) return "S${entry.season} E${entry.episode}"
    val label = EPISODE_LABEL.find(entry.name) ?: return ""
    return "S${label.groupValues[2]} E${label.groupValues[3]}"
}

/**
 * The series page, ported from `Series.renderDetail()` (src/components/series.ts):
 * the movie page's header, then the seasons as tabs and the season's episodes,
 * each with its own watched mark.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun SeriesDetailScreen(
    series: SeriesItem,
    info: SeriesInfo?,
    watchedEpisodeIds: Set<String>,
    episodeResumeProgress: Map<String, Float> = emptyMap(),
    inWatchlist: Boolean,
    hidden: Boolean,
    onPlayEpisode: (Episode) -> Unit,
    onToggleEpisodeWatched: (Episode) -> Unit,
    onToggleWatchlist: () -> Unit,
    onToggleHidden: () -> Unit,
    onBack: () -> Unit,
    modifier: Modifier = Modifier,
    loading: Boolean = info == null,
    resume: ResumeEntry? = null,
    onResume: (ResumeEntry) -> Unit = {},
    onClearResume: (ResumeEntry) -> Unit = {},
    onSetEpisodesWatched: (List<Episode>, Boolean) -> Unit = { _, _ -> },
    imdbRating: String? = null,
    tmdbOverview: String? = null,
) {
    val colors = LocalIptvColors.current
    val seasons = info?.seasons.orEmpty()
    var selectedSeason by remember(series.seriesId, seasons) { mutableStateOf(seasons.firstOrNull() ?: 1) }
    val episodes = info?.episodesBySeason?.get(selectedSeason).orEmpty()
    val allEpisodes = remember(info) { info?.episodesBySeason?.values?.flatten().orEmpty() }
    val seriesWatched = allEpisodes.isNotEmpty() && allEpisodes.all { it.id in watchedEpisodeIds }
    val seasonWatched = episodes.isNotEmpty() && episodes.all { it.id in watchedEpisodeIds }
    val firstAction = remember(series.seriesId) { FocusRequester() }
    LaunchedEffect(series.seriesId) { runCatching { firstAction.requestFocus() } }

    val year = info?.year?.takeIf { it > 0 }?.toString().orEmpty()
    val minutes = if (info != null && info.episodeRunTimeMins > 0) {
        stringResource(I18nR.string.catalog_minutes, info.episodeRunTimeMins.toString())
    } else {
        ""
    }
    val genre = info?.genre?.takeIf { it.isNotBlank() }?.let { LostAccents.repairGenres(it) }.orEmpty()
    val meta = listOf(year, minutes, genre).filter { it.isNotBlank() }.joinToString(" · ")
    val providerRating = ratingScore(info?.rating) ?: series.rating
    val plot = LostAccents.overview(info?.plot, tmdbOverview)

    Box(
        modifier = modifier
            .fillMaxSize()
            .background(colors.bgPrimary)
            .onPreviewKeyEvent { ev ->
                if (ev.type == KeyEventType.KeyUp && (ev.key == Key.Back || ev.key == Key.Escape)) {
                    onBack()
                    true
                } else {
                    false
                }
            },
    ) {
        Box(modifier = Modifier.fillMaxSize().verticalScroll(rememberScrollState())) {
            DetailHero(backdrop = info?.backdrop.orEmpty(), poster = info?.poster?.ifBlank { null } ?: series.poster)
            // .catalog-view padding-top 40px + .series-detail-head padding-top 160px
            Column(modifier = Modifier.fillMaxWidth().padding(top = 200.wdp, bottom = 60.wdp, start = 80.wdp, end = 80.wdp)) {
                Text(
                    text = series.name,
                    color = colors.textPrimary,
                    fontSize = 56.wsp,
                    fontWeight = FontWeight.Bold,
                    lineHeight = (56 * 1.1f).wsp,
                    modifier = Modifier.padding(bottom = 16.wdp),
                )
                CatalogDetailMetadata(meta, imdbRating, providerRating)
                if (plot.isNotBlank()) {
                    Text(
                        text = plot,
                        color = colors.textPrimary,
                        fontSize = 26.wsp,
                        lineHeight = 39.wsp,
                        maxLines = 6,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.widthIn(max = 1040.wdp).padding(bottom = 24.wdp),
                    )
                }
                Credits(info?.cast.orEmpty(), info?.director.orEmpty(), colors)

                Row(
                    modifier = Modifier.padding(top = 40.wdp).offset(x = (-23).wdp),
                    horizontalArrangement = Arrangement.spacedBy(8.wdp),
                ) {
                    if (resume != null) {
                        val code = resumeEpisodeCode(resume)
                        WebDetailButton(
                            text = stringResource(if (resume.positionSecs > 0) I18nR.string.common_resume else I18nR.string.catalog_play) +
                                if (code.isNotEmpty()) "  $code" else "",
                            icon = WebIcons.Play,
                            primary = true,
                            onClick = { onResume(resume) },
                            focusRequester = firstAction,
                            modifier = Modifier.padding(start = 23.wdp),
                        )
                    }
                    WebDetailButton(
                        text = stringResource(if (inWatchlist) I18nR.string.catalog_remove_watchlist else I18nR.string.catalog_add_watchlist),
                        icon = WebIcons.watchlist(inWatchlist),
                        onClick = onToggleWatchlist,
                        focusRequester = if (resume == null) firstAction else null,
                    )
                    if (allEpisodes.isNotEmpty()) {
                        WebDetailButton(
                            text = stringResource(if (seriesWatched) I18nR.string.catalog_mark_not_watched else I18nR.string.catalog_mark_watched),
                            icon = if (seriesWatched) WebIcons.Remove else WebIcons.Check,
                            onClick = { onSetEpisodesWatched(allEpisodes, !seriesWatched) },
                        )
                    }
                    WebDetailButton(
                        text = stringResource(if (hidden) I18nR.string.catalog_unhide else I18nR.string.catalog_hide),
                        icon = if (hidden) WebIcons.Show else WebIcons.Hide,
                        onClick = onToggleHidden,
                    )
                    if (resume != null) {
                        WebDetailButton(
                            text = stringResource(I18nR.string.catalog_remove_continue_watching),
                            icon = WebIcons.Remove,
                            onClick = { onClearResume(resume) },
                        )
                    }
                }

                when {
                    loading -> Hint(stringResource(I18nR.string.common_loading))
                    info == null -> Hint(stringResource(I18nR.string.catalog_load_episodes_failed))
                    seasons.isEmpty() -> Hint(stringResource(I18nR.string.catalog_no_episodes))
                    else -> {
                        // .series-seasons: margin 32px 0 0 -19px, gap 8px
                        FlowRow(
                            modifier = Modifier.padding(top = 32.wdp).offset(x = (-19).wdp),
                            horizontalArrangement = Arrangement.spacedBy(8.wdp),
                            verticalArrangement = Arrangement.spacedBy(8.wdp),
                            itemVerticalAlignment = Alignment.CenterVertically,
                        ) {
                            for (n in seasons) {
                                WebTabButton(
                                    text = stringResource(I18nR.string.catalog_season, n.toString()),
                                    active = n == selectedSeason,
                                    onClick = { selectedSeason = n },
                                )
                            }
                            if (episodes.isNotEmpty()) {
                                SeasonMark(watched = seasonWatched, onClick = { onSetEpisodesWatched(episodes, !seasonWatched) })
                            }
                        }
                        Column(
                            modifier = Modifier.padding(top = 32.wdp),
                            verticalArrangement = Arrangement.spacedBy(16.wdp),
                        ) {
                            if (episodes.isEmpty()) Hint(stringResource(I18nR.string.catalog_no_season_episodes))
                            for (ep in episodes) {
                                Row(
                                    modifier = Modifier.fillMaxWidth().height(IntrinsicSize.Min),
                                    horizontalArrangement = Arrangement.spacedBy(16.wdp),
                                ) {
                                    EpisodeRow(
                                        episode = ep,
                                        resumed = (episodeResumeProgress[ep.id] ?: 0f) > 0f,
                                        watched = ep.id in watchedEpisodeIds,
                                        onClick = { onPlayEpisode(ep) },
                                        modifier = Modifier.weight(1f),
                                    )
                                    EpisodeMark(watched = ep.id in watchedEpisodeIds, onClick = { onToggleEpisodeWatched(ep) })
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun Hint(text: String) {
    Text(text, color = LocalIptvColors.current.textSecondary, fontSize = 30.wsp, modifier = Modifier.padding(top = 32.wdp))
}

// .series-season-mark: the season tab row's own watched toggle.
@Composable
private fun SeasonMark(watched: Boolean, onClick: () -> Unit) {
    val colors = LocalIptvColors.current
    val radius = WEB_RADIUS_PX.wdp
    WebFocusBox(onClick = onClick, modifier = Modifier.padding(start = 24.wdp)) { focused ->
        Row(
            modifier = Modifier
                .scale(if (focused) 1.03f else 1f)
                .height(56.wdp)
                .webFocusRing(focused, colors.accent, colors.accentGlow, radius, 3.wdp, 3.wdp)
                .clip(RoundedCornerShape(radius))
                .background(if (focused) colors.catalogControl else Color.Transparent)
                .padding(horizontal = 16.wdp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.wdp),
        ) {
            val fg = if (focused) colors.textPrimary else colors.textSecondary
            Icon(if (watched) WebIcons.Remove else WebIcons.Check, contentDescription = null, tint = fg, modifier = Modifier.size(28.wdp))
            Text(
                stringResource(if (watched) I18nR.string.catalog_mark_season_not_watched else I18nR.string.catalog_mark_season_watched),
                color = fg,
                fontSize = 24.wsp,
                fontWeight = FontWeight.Medium,
            )
        }
    }
}

// .episode-row: a play badge, "E<n>" and the title, the length and the plot.
@Composable
private fun EpisodeRow(episode: Episode, resumed: Boolean, watched: Boolean, onClick: () -> Unit, modifier: Modifier = Modifier) {
    val colors = LocalIptvColors.current
    val radius = WEB_RADIUS_PX.wdp
    WebFocusBox(onClick = onClick, modifier = modifier) { focused ->
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .webFocusRing(focused, colors.accent, colors.accentGlow, radius, 3.wdp, 3.wdp)
                .clip(RoundedCornerShape(radius))
                .background(if (focused) colors.catalogSurface else Color.Transparent)
                .padding(horizontal = 24.wdp, vertical = 20.wdp),
            horizontalArrangement = Arrangement.spacedBy(20.wdp),
        ) {
            Icon(WebIcons.Play, contentDescription = null, tint = colors.textSecondary, modifier = Modifier.padding(top = 4.wdp).size(32.wdp))
            Column(modifier = Modifier.weight(1f)) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(16.wdp)) {
                    Text("E${episode.episode}", color = colors.textSecondary, fontSize = 28.wsp, fontWeight = FontWeight.Bold)
                    Text(
                        episode.title,
                        color = colors.textPrimary,
                        fontSize = 28.wsp,
                        fontWeight = FontWeight.SemiBold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f, fill = false),
                    )
                    when {
                        resumed -> Pill(stringResource(I18nR.string.common_resume), Color.White, colors.accent)
                        watched -> Pill(stringResource(I18nR.string.catalog_watched), colors.textSecondary, colors.catalogControl)
                    }
                }
                if (episode.durationSecs > 0) {
                    Text(
                        stringResource(I18nR.string.catalog_minutes, (episode.durationSecs / 60).toString()),
                        color = colors.textSecondary,
                        fontSize = 22.wsp,
                        modifier = Modifier.padding(top = 6.wdp),
                    )
                }
                if (episode.plot.isNotBlank()) {
                    Text(
                        episode.plot,
                        color = colors.textSecondary,
                        fontSize = 24.wsp,
                        lineHeight = (24 * 1.4f).wsp,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.padding(top = 10.wdp),
                    )
                }
            }
        }
    }
}

@Composable
private fun Pill(text: String, fg: Color, bg: Color) {
    Text(
        text,
        color = fg,
        fontSize = 20.wsp,
        fontWeight = FontWeight.SemiBold,
        modifier = Modifier.clip(RoundedCornerShape(6.wdp)).background(bg).padding(horizontal = 12.wdp, vertical = 2.wdp),
    )
}

// .episode-mark: an empty ring, or a white check on an accent circle once watched.
@Composable
private fun EpisodeMark(watched: Boolean, onClick: () -> Unit) {
    val colors = LocalIptvColors.current
    val radius = WEB_RADIUS_PX.wdp
    WebFocusBox(onClick = onClick, modifier = Modifier.fillMaxHeight()) { focused ->
        Box(
            modifier = Modifier
                .width(88.wdp)
                .fillMaxHeight()
                .webFocusRing(focused, colors.accent, colors.accentGlow, radius, 3.wdp, 3.wdp)
                .clip(RoundedCornerShape(radius))
                .background(if (focused) colors.catalogSurface else Color.Transparent),
            contentAlignment = Alignment.Center,
        ) {
            Box(
                modifier = Modifier
                    .size(44.wdp)
                    .clip(CircleShape)
                    .then(
                        if (watched) {
                            Modifier.background(colors.accent)
                        } else {
                            Modifier.border(2.wdp, if (focused) colors.textPrimary else colors.textSecondary, CircleShape)
                        },
                    )
                    .padding(9.wdp),
                contentAlignment = Alignment.Center,
            ) {
                if (watched || focused) {
                    Icon(WebIcons.Check, contentDescription = null, tint = if (watched) Color.White else colors.textPrimary, modifier = Modifier.fillMaxSize())
                }
            }
        }
    }
}
