package com.lennylxx.iptv.tv.feature.catalog

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.itemsIndexed
import androidx.compose.foundation.lazy.itemsIndexed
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
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.scale
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size as GeoSize
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.Dp
import coil3.compose.AsyncImage
import coil3.request.ImageRequest
import coil3.size.Size
import com.lennylxx.iptv.tv.core.designsystem.components.TvModalContainer
import com.lennylxx.iptv.tv.core.designsystem.components.WebDetailButton
import com.lennylxx.iptv.tv.core.designsystem.components.WebFocusBox
import com.lennylxx.iptv.tv.core.designsystem.components.WebIcons
import com.lennylxx.iptv.tv.core.designsystem.components.WebPlaceholder
import com.lennylxx.iptv.tv.core.designsystem.components.WebPosterTile
import com.lennylxx.iptv.tv.core.designsystem.components.WebTabButton
import com.lennylxx.iptv.tv.core.designsystem.components.webFocusRing
import com.lennylxx.iptv.tv.core.designsystem.theme.IptvColors
import com.lennylxx.iptv.tv.core.designsystem.theme.LocalIptvColors
import com.lennylxx.iptv.tv.core.designsystem.theme.WEB_RADIUS_PX
import com.lennylxx.iptv.tv.core.designsystem.theme.catalogControl
import com.lennylxx.iptv.tv.core.designsystem.theme.catalogFocus
import com.lennylxx.iptv.tv.core.designsystem.theme.catalogSurface
import com.lennylxx.iptv.tv.core.designsystem.theme.wdp
import com.lennylxx.iptv.tv.core.designsystem.theme.wsp
import com.lennylxx.iptv.tv.core.domain.LostAccents
import com.lennylxx.iptv.tv.core.domain.MovieVersions
import com.lennylxx.iptv.tv.core.model.ResumeEntry
import com.lennylxx.iptv.tv.core.model.TmdbCastMember
import com.lennylxx.iptv.tv.core.model.VodInfo
import com.lennylxx.iptv.tv.core.model.VodItem
import com.lennylxx.iptv.tv.core.i18n.R as I18nR

private const val PREVIEW_CAST_AVATARS = 5
private const val PREVIEW_CAST_NAMES = 2
private val VERSION_PLACEHOLDER_WIDTHS = listOf(132, 112)
private const val RELATED_PLACEHOLDER_TILES = 6
private val YEAR = Regex("""\d{4}""")

/**
 * The movie page, ported from `MoviesView.renderDetail()` (src/components/movies.ts)
 * with the sizes of `css/catalog-view.css`: artwork bleeding behind the text,
 * actions, the Versions/Cast strip, and "More like this".
 */
@Composable
fun MovieDetailScreen(
    movie: VodItem,
    info: VodInfo?,
    tmdbCast: List<TmdbCastMember>,
    castLoading: Boolean,
    relatedMovies: List<VodItem>,
    relatedLoading: Boolean,
    versions: List<VodItem>,
    versionsPending: Boolean,
    resume: ResumeEntry?,
    inWatchlist: Boolean,
    watched: Boolean,
    hidden: Boolean,
    onPlay: (VodItem, Double) -> Unit,
    onClearProgress: (VodItem) -> Unit,
    onToggleWatchlist: () -> Unit,
    onToggleWatched: () -> Unit,
    onToggleHidden: () -> Unit,
    onSelectVersion: (VodItem) -> Unit,
    onOpenMovie: (VodItem) -> Unit,
    onBack: () -> Unit,
    modifier: Modifier = Modifier,
    imdbRating: String? = null,
    tmdbOverview: String? = null,
) {
    val colors = LocalIptvColors.current
    var showCast by remember { mutableStateOf(false) }
    val firstAction = remember(movie.streamId) { FocusRequester() }
    LaunchedEffect(movie.streamId) { runCatching { firstAction.requestFocus() } }

    val saved = resume != null && resume.positionSecs > 0
    val year = info?.releaseDate?.let { YEAR.find(it)?.value }.orEmpty()
    val minutes = if (info != null && info.durationSecs > 0) {
        stringResource(I18nR.string.catalog_minutes, (info.durationSecs / 60).toString())
    } else {
        ""
    }
    val genre = info?.genre?.takeIf { it.isNotBlank() }?.let { LostAccents.repairGenres(it) }.orEmpty()
    val meta = listOf(year, minutes, genre).filter { it.isNotBlank() }.joinToString(" · ")
    val providerRating = ratingScore(info?.rating) ?: movie.rating
    val plot = LostAccents.overview(info?.plot, tmdbOverview)
    val labels = remember(versions) { versions.associate { it.streamId to MovieVersions.labelFor(MovieVersions.parseName(it.name).tags) } }
    val standard = stringResource(I18nR.string.catalog_version_standard)
    val subtitled = stringResource(I18nR.string.catalog_version_subtitled)
    val pageScroll = rememberScrollState()

    Box(
        modifier = modifier
            .fillMaxSize()
            .background(colors.bgPrimary)
            .onPreviewKeyEvent { ev ->
                if (!showCast && ev.type == KeyEventType.KeyUp && (ev.key == Key.Back || ev.key == Key.Escape)) {
                    onBack()
                    true
                } else {
                    false
                }
            },
    ) {
        Box(modifier = Modifier.fillMaxSize().verticalScroll(pageScroll)) {
            DetailHero(backdrop = info?.backdrop.orEmpty(), poster = info?.poster?.ifBlank { null } ?: movie.poster)
            // .catalog-view padding 40px 80px 60px; .movies-detail .detail-body padding-top 200px
            Column(modifier = Modifier.fillMaxWidth().padding(top = 240.wdp, bottom = 60.wdp)) {
                Column(modifier = Modifier.padding(horizontal = 80.wdp)) {
                    Text(
                        text = movie.name,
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
                    // The cast line gives way to the TMDB cast preview below.
                    val castText = if (tmdbCast.isNotEmpty() || castLoading) "" else info?.cast.orEmpty()
                    Credits(castText, info?.director.orEmpty(), colors)

                    // .detail-actions: margin 40px 0 0 -23px, gap 8px
                    Row(
                        modifier = Modifier.padding(top = 40.wdp).offset(x = (-23).wdp),
                        horizontalArrangement = Arrangement.spacedBy(8.wdp),
                    ) {
                        val primaryStart = Modifier.padding(start = 23.wdp)
                        if (saved) {
                            WebDetailButton(
                                text = stringResource(I18nR.string.common_resume),
                                icon = WebIcons.Play,
                                primary = true,
                                onClick = { onPlay(movie, resume!!.positionSecs) },
                                focusRequester = firstAction,
                                modifier = primaryStart,
                            )
                        }
                        WebDetailButton(
                            text = stringResource(if (saved) I18nR.string.catalog_play_from_start else I18nR.string.catalog_play),
                            icon = WebIcons.Play,
                            primary = !saved,
                            onClick = { onPlay(movie, 0.0) },
                            focusRequester = if (saved) null else firstAction,
                            modifier = if (saved) Modifier else primaryStart,
                        )
                        WebDetailButton(
                            text = stringResource(if (inWatchlist) I18nR.string.catalog_remove_watchlist else I18nR.string.catalog_add_watchlist),
                            icon = WebIcons.watchlist(inWatchlist),
                            onClick = onToggleWatchlist,
                        )
                        WebDetailButton(
                            text = stringResource(if (watched) I18nR.string.catalog_mark_not_watched else I18nR.string.catalog_mark_watched),
                            icon = if (watched) WebIcons.Remove else WebIcons.Check,
                            onClick = onToggleWatched,
                        )
                        WebDetailButton(
                            text = stringResource(if (hidden) I18nR.string.catalog_unhide else I18nR.string.catalog_hide),
                            icon = if (hidden) WebIcons.Show else WebIcons.Hide,
                            onClick = onToggleHidden,
                        )
                        if (saved) {
                            WebDetailButton(
                                text = stringResource(I18nR.string.catalog_remove_continue_watching),
                                icon = WebIcons.Remove,
                                onClick = { onClearProgress(movie) },
                            )
                        }
                    }

                    val hasVersions = versions.size > 1 || versionsPending
                    val hasCast = tmdbCast.isNotEmpty() || castLoading
                    if (hasVersions || hasCast) {
                        DetailStrip(
                            hasVersions = hasVersions,
                            hasCast = hasCast,
                            versions = { versionTabs(versions, movie, labels, standard, subtitled, onSelectVersion) },
                            cast = {
                                if (tmdbCast.isNotEmpty()) {
                                    CastTrigger(tmdbCast, onClick = { showCast = true })
                                } else {
                                    WebPlaceholder(width = 260, height = 56)
                                }
                            },
                        )
                    }
                }

                if (relatedMovies.isNotEmpty() || relatedLoading) {
                    RelatedRail(relatedMovies, onOpenMovie)
                }
            }
        }

        if (showCast) {
            CastOverlay(title = movie.name, cast = tmdbCast, onDismiss = { showCast = false })
        }
    }
}

@Composable
internal fun Credits(cast: String, director: String, colors: IptvColors) {
    if (cast.isBlank() && director.isBlank()) return
    @Composable
    fun line(label: String, value: String) {
        Text(
            text = buildAnnotatedString {
                withStyle(SpanStyle(color = colors.textSecondary)) { append(label) }
                append("  ")
                append(value)
            },
            color = colors.textPrimary,
            fontSize = 22.wsp,
            lineHeight = 33.wsp,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.widthIn(max = 1040.wdp),
        )
    }
    Column {
        if (cast.isNotBlank()) line(stringResource(I18nR.string.catalog_cast), cast)
        if (director.isNotBlank()) line(stringResource(I18nR.string.catalog_director), director)
    }
}

// .detail-hero: 900 px of artwork that scrolls away with the page, under the
// theme scrim; a portrait poster stays whole at the right when there is no backdrop.
@Composable
internal fun DetailHero(backdrop: String, poster: String) {
    val colors = LocalIptvColors.current
    val context = LocalContext.current
    val scrim = colors.heroScrim
    val usePoster = backdrop.isBlank()
    val url = if (usePoster) poster else backdrop
    val horizontalStops = if (usePoster) {
        arrayOf(0f to colors.bgPrimary, 0.3f to scrim.copy(alpha = 0.6f), 0.7f to Color.Transparent)
    } else {
        arrayOf(
            0f to scrim.copy(alpha = 0.96f),
            0.36f to scrim.copy(alpha = 0.82f),
            0.64f to scrim.copy(alpha = 0.3f),
            0.86f to Color.Transparent,
        )
    }
    // linear-gradient(0deg, bg 2%, transparent 48%) runs bottom-up.
    val verticalStops = if (usePoster) {
        arrayOf(0.6f to Color.Transparent, 1f to colors.bgPrimary)
    } else {
        arrayOf(0.52f to Color.Transparent, 0.98f to colors.bgPrimary)
    }
    Box(modifier = Modifier.fillMaxWidth().height(900.wdp)) {
        if (url.isNotBlank()) {
            val request = remember(url, context) {
                ImageRequest.Builder(context).data(url).size(if (usePoster) Size(600, 900) else Size(1280, 720)).build()
            }
            AsyncImage(
                model = request,
                contentDescription = null,
                contentScale = if (usePoster) ContentScale.Fit else ContentScale.Crop,
                alignment = if (usePoster) Alignment.TopEnd else androidx.compose.ui.BiasAlignment(0f, -0.6f),
                modifier = if (usePoster) {
                    Modifier.align(Alignment.TopEnd).width(600.wdp).height(900.wdp)
                } else {
                    Modifier.fillMaxSize()
                },
            )
        }
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(Brush.horizontalGradient(*horizontalStops))
                .background(Brush.verticalGradient(*verticalStops)),
        )
    }
}

// .detail-strip: Versions and the TMDB cast preview share one wrapping row.
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun DetailStrip(
    hasVersions: Boolean,
    hasCast: Boolean,
    versions: @Composable () -> Unit,
    cast: @Composable () -> Unit,
) {
    val colors = LocalIptvColors.current
    FlowRow(
        modifier = Modifier.padding(top = 32.wdp),
        horizontalArrangement = Arrangement.spacedBy(48.wdp),
        verticalArrangement = Arrangement.spacedBy(16.wdp),
        itemVerticalAlignment = Alignment.CenterVertically,
    ) {
        if (hasVersions) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.wdp)) {
                Text(
                    text = stringResource(I18nR.string.catalog_versions),
                    color = colors.textSecondary,
                    fontSize = 24.wsp,
                    fontWeight = FontWeight.SemiBold,
                    modifier = Modifier.padding(end = 8.wdp),
                )
                versions()
            }
        }
        if (hasCast) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(20.wdp)) {
                Text(
                    text = stringResource(I18nR.string.catalog_cast),
                    color = colors.textSecondary,
                    fontSize = 24.wsp,
                    fontWeight = FontWeight.SemiBold,
                )
                cast()
            }
        }
    }
}

@Composable
private fun versionTabs(
    versions: List<VodItem>,
    current: VodItem,
    labels: Map<String, MovieVersions.VersionLabel>,
    standard: String,
    subtitled: String,
    onSelect: (VodItem) -> Unit,
) {
    if (versions.size < 2) {
        VERSION_PLACEHOLDER_WIDTHS.forEach { WebPlaceholder(width = it, height = 56) }
        return
    }
    versions.forEach { version ->
        val label = labels[version.streamId] ?: MovieVersions.VersionLabel("", false)
        val text = listOf(label.video, if (label.subtitled) subtitled else "").filter { it.isNotEmpty() }
            .joinToString(" · ").ifEmpty { standard }
        WebTabButton(
            text = text,
            active = version.streamId == current.streamId,
            onClick = { if (version.streamId != current.streamId) onSelect(version) },
        )
    }
}

// .detail-cast-trigger: overlapping avatars, the first names, "+N" and a chevron.
@Composable
private fun CastTrigger(cast: List<TmdbCastMember>, onClick: () -> Unit) {
    val colors = LocalIptvColors.current
    val context = LocalContext.current
    val shape = RoundedCornerShape(WEB_RADIUS_PX.wdp)
    val avatars = cast.take(PREVIEW_CAST_AVATARS)
    val names = cast.take(PREVIEW_CAST_NAMES).joinToString(", ") { it.name }
    val more = cast.size - avatars.size
    WebFocusBox(onClick = onClick) { focused ->
        Row(
            modifier = Modifier
                .scale(if (focused) 1.02f else 1f)
                .height(56.wdp)
                .webFocusRing(focused, colors.accent, colors.accentGlow, WEB_RADIUS_PX.wdp, 3.wdp, 3.wdp)
                .clip(shape)
                .background(if (focused) colors.catalogControl else Color.Transparent)
                .padding(start = 10.wdp, end = 16.wdp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(14.wdp),
        ) {
            Row {
                avatars.forEachIndexed { index, member ->
                    Box(
                        modifier = Modifier
                            .offset(x = (-10 * index).wdp)
                            .size(44.wdp)
                            .clip(CircleShape)
                            .background(colors.catalogSurface)
                            .border(2.wdp, if (focused) colors.catalogControl else colors.bgPrimary, CircleShape),
                        contentAlignment = Alignment.Center,
                    ) {
                        Text(member.name.take(1), color = colors.textSecondary, fontSize = 18.wsp, fontWeight = FontWeight.SemiBold)
                        if (member.photo.isNotBlank()) {
                            val request = remember(member.photo, context) {
                                ImageRequest.Builder(context).data(member.photo).size(Size(88, 88)).build()
                            }
                            AsyncImage(
                                model = request,
                                contentDescription = null,
                                contentScale = ContentScale.Crop,
                                alignment = androidx.compose.ui.BiasAlignment(0f, -0.6f),
                                modifier = Modifier.fillMaxSize().clip(CircleShape),
                            )
                        }
                    }
                }
            }
            // The overlap pulls the row in by 10 px per extra avatar.
            Text(
                text = names,
                color = colors.textPrimary,
                fontSize = 22.wsp,
                fontWeight = FontWeight.Medium,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier
                    .offset(x = (-10 * (avatars.size - 1).coerceAtLeast(0)).wdp)
                    .widthIn(max = 340.wdp),
            )
            if (more > 0) {
                Text(
                    text = "+$more",
                    color = colors.textSecondary,
                    fontSize = 20.wsp,
                    fontWeight = FontWeight.SemiBold,
                    modifier = Modifier.offset(x = (-10 * (avatars.size - 1).coerceAtLeast(0)).wdp),
                )
            }
            Icon(
                imageVector = WebIcons.ChevronRight,
                contentDescription = null,
                tint = if (focused) colors.textPrimary else colors.textSecondary,
                modifier = Modifier
                    .offset(x = (-10 * (avatars.size - 1).coerceAtLeast(0)).wdp)
                    .size(22.wdp),
            )
        }
    }
}

// .detail-related: margin-top 48px, rail title 30/600, posters bleeding to the edges.
@Composable
private fun RelatedRail(related: List<VodItem>, onOpenMovie: (VodItem) -> Unit) {
    val colors = LocalIptvColors.current
    Column(modifier = Modifier.padding(top = 48.wdp)) {
        Text(
            text = stringResource(I18nR.string.catalog_more_like_this),
            color = colors.textPrimary,
            fontSize = 30.wsp,
            fontWeight = FontWeight.SemiBold,
            modifier = Modifier.padding(start = 80.wdp, bottom = 12.wdp),
        )
        LazyRow(
            contentPadding = PaddingValues(start = 80.wdp, end = 80.wdp, top = 12.wdp, bottom = 24.wdp),
            horizontalArrangement = Arrangement.spacedBy(20.wdp),
        ) {
            if (related.isEmpty()) {
                items(RELATED_PLACEHOLDER_TILES) { WebPlaceholder(width = 220, height = 330) }
            } else {
                itemsIndexed(related, key = { index, item -> "${item.streamId}:$index" }) { _, item ->
                    WebPosterTile(name = item.name, poster = item.poster, onClick = { onOpenMovie(item) })
                }
            }
        }
    }
}

/**
 * The full cast, ported from `src/components/cast-overlay.ts`: a 1480 px
 * dialog over the theme scrim with 208×260 photo cards, six to a row.
 */
@Composable
fun CastOverlay(title: String, cast: List<TmdbCastMember>, onDismiss: () -> Unit) {
    val colors = LocalIptvColors.current
    val shape = RoundedCornerShape(WEB_RADIUS_PX.wdp)
    TvModalContainer(onDismiss = onDismiss, scrim = colors.heroScrim.copy(alpha = 0.72f)) { initialFocus ->
        Column(
            modifier = Modifier
                .width(1480.wdp)
                .height(880.wdp)
                .clip(shape)
                .background(colors.bgSecondary)
                .border(1.wdp, colors.border, shape)
                .padding(start = 44.wdp, end = 44.wdp, top = 36.wdp, bottom = 28.wdp),
        ) {
            Row(
                modifier = Modifier.padding(bottom = 16.wdp),
                horizontalArrangement = Arrangement.spacedBy(20.wdp),
            ) {
                Text(
                    text = stringResource(I18nR.string.catalog_cast),
                    color = colors.textPrimary,
                    fontSize = 36.wsp,
                    fontWeight = FontWeight.Bold,
                    modifier = Modifier.alignByBaseline(),
                )
                Text(
                    text = title,
                    color = colors.textSecondary,
                    fontSize = 24.wsp,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.alignByBaseline(),
                )
            }
            LazyVerticalGrid(
                columns = GridCells.Fixed(6),
                horizontalArrangement = Arrangement.spacedBy(22.wdp),
                verticalArrangement = Arrangement.spacedBy(20.wdp),
                contentPadding = PaddingValues(16.wdp),
                modifier = Modifier.fillMaxSize().offset(x = (-16).wdp),
            ) {
                itemsIndexed(cast, key = { index, member -> "${member.id}:$index" }) { index, member ->
                    CastCard(member, focusRequester = if (index == 0) initialFocus else null)
                }
            }
        }
    }
}

@Composable
private fun CastCard(member: TmdbCastMember, focusRequester: FocusRequester?) {
    val colors = LocalIptvColors.current
    val context = LocalContext.current
    val radius: Dp = 12.wdp
    val outline = 3.wdp
    val gap = 2.wdp
    val glow = 6.wdp
    WebFocusBox(onClick = {}, focusRequester = focusRequester, modifier = Modifier.width(208.wdp)) { focused ->
        val focusColor = colors.catalogFocus
        Column {
            Box(
                modifier = Modifier
                    .size(208.wdp, 260.wdp)
                    .scale(if (focused) 1.04f else 1f)
                    .drawBehind {
                        if (!focused) return@drawBehind
                        val r = radius.toPx()
                        val g = glow.toPx()
                        drawRoundRect(
                            color = focusColor.copy(alpha = 0.25f),
                            topLeft = Offset(-g, -g),
                            size = GeoSize(size.width + 2 * g, size.height + 2 * g),
                            cornerRadius = CornerRadius(r + g),
                        )
                        val o = gap.toPx() + outline.toPx() / 2
                        drawRoundRect(
                            color = focusColor,
                            topLeft = Offset(-o, -o),
                            size = GeoSize(size.width + 2 * o, size.height + 2 * o),
                            cornerRadius = CornerRadius(r + o),
                            style = Stroke(width = outline.toPx()),
                        )
                    }
                    .clip(RoundedCornerShape(radius))
                    .background(colors.catalogSurface),
                contentAlignment = Alignment.Center,
            ) {
                Text(member.name.take(1), color = colors.textSecondary, fontSize = 64.wsp, fontWeight = FontWeight.SemiBold)
                if (member.photo.isNotBlank()) {
                    val request = remember(member.photo, context) {
                        ImageRequest.Builder(context).data(member.photo).size(Size(312, 390)).build()
                    }
                    AsyncImage(
                        model = request,
                        contentDescription = null,
                        contentScale = ContentScale.Crop,
                        alignment = androidx.compose.ui.BiasAlignment(0f, -0.6f),
                        modifier = Modifier.fillMaxSize(),
                    )
                }
            }
            val shift = if (focused) 4.wdp else 0.wdp
            Text(
                text = member.name,
                color = colors.textPrimary,
                fontSize = 20.wsp,
                fontWeight = FontWeight.SemiBold,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.padding(top = 10.wdp).offset(y = shift),
            )
            if (member.character.isNotBlank()) {
                Text(
                    text = member.character,
                    color = colors.textSecondary,
                    fontSize = 18.wsp,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.padding(top = 2.wdp).offset(y = shift),
                )
            }
        }
    }
}
