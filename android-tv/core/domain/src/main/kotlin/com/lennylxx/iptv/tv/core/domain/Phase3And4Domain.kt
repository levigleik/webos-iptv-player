package com.lennylxx.iptv.tv.core.domain

import com.lennylxx.iptv.tv.core.model.AppConfig
import com.lennylxx.iptv.tv.core.model.CatalogSortField
import com.lennylxx.iptv.tv.core.model.CatalogSortPreference
import com.lennylxx.iptv.tv.core.model.Episode
import com.lennylxx.iptv.tv.core.model.ResumeEntry
import com.lennylxx.iptv.tv.core.model.ResumeKind
import com.lennylxx.iptv.tv.core.model.SearchMeta
import com.lennylxx.iptv.tv.core.model.SeriesInfo
import com.lennylxx.iptv.tv.core.model.SeriesItem
import com.lennylxx.iptv.tv.core.model.SortDirection
import com.lennylxx.iptv.tv.core.model.VodItem
import com.lennylxx.iptv.tv.core.model.VodQueueItem
import com.lennylxx.iptv.tv.core.model.WatchlistOwner
import com.lennylxx.iptv.tv.core.model.XtreamCredentials
import java.net.URI
import java.net.URLEncoder

/**
 * Restores provider genre names whose accented letters were replaced with '?'
 * mirroring `src/utils/lost-accents.ts`.
 */
object LostAccents {
    private val NON_ASCII = Regex("[^\\x00-\\x7F]")
    private val GENRE_NAMES = listOf(
        // pt-BR
        "Ação", "Animação", "Comédia", "Documentário", "Família", "Ficção", "Ficção científica",
        "História", "Música", "Mistério", "Política", "Ação e Aventura", "Ficção científica e Fantasia",
        "Guerra e Política", "Notícias",
        // es
        "Acción", "Animación", "Fantasía", "Ciencia ficción", "Película de TV", "Bélica",
        "Acción y Aventura", "Ciencia ficción y Fantasía",
        // fr
        "Comédie", "Mystère", "Téléfilm", "Téléréalité", "Actualités",
        // de
        "Komödie",
        // pl
        "Kryminał", "Wiadomości",
        // tr
        "Suç", "Müzik", "Savaş", "Vahşi Batı", "Çocuklar", "Gerçeklik",
    )

    private val BY_MASK: Map<String, String> = buildMap {
        for (name in GENRE_NAMES) {
            val mask = NON_ASCII.replace(name, "?").lowercase()
            if (mask != name.lowercase() && mask !in this) {
                put(mask, name)
            }
        }
    }

    private val DELIM = Regex("""(\s*[,/|;&]\s*)""")

    private val LOST_LETTER = Regex("""\?[A-Za-z]|[A-Za-z]\?+[A-Za-z]""")

    fun needsOverview(plot: String?): Boolean =
        plot != null && LOST_LETTER.containsMatchIn(plot) && plot.none { it.code > 127 && it.isLetter() }

    fun overview(plot: String?, localizedOverview: String?): String =
        if (needsOverview(plot) && !localizedOverview.isNullOrBlank()) localizedOverview else plot.orEmpty()

    fun repairGenres(genre: String): String {
        if ('?' !in genre) return genre
        val parts = mutableListOf<String>()
        var last = 0
        for (m in DELIM.findAll(genre)) {
            parts.add(restore(genre.substring(last, m.range.first).trim()))
            val sep = m.value.trim()
            parts.add(if (sep == "," || sep == ";") "$sep " else " $sep ")
            last = m.range.last + 1
        }
        parts.add(restore(genre.substring(last).trim()))
        return parts.joinToString("")
    }

    private fun restore(damaged: String): String {
        if ('?' !in damaged) return damaged
        val name = BY_MASK[damaged.lowercase()] ?: return damaged
        val upper = damaged == damaged.uppercase() && damaged != damaged.lowercase()
        val sb = StringBuilder(damaged.length)
        for (i in damaged.indices) {
            val ch = damaged[i]
            sb.append(if (ch == '?' && i < name.length) (if (upper) name[i].uppercaseChar() else name[i]) else ch)
        }
        return sb.toString()
    }
}

/**
 * Title normalization, TMDB catalog matching, and local catalog similarity scoring
 * for "More like this" mirroring `src/utils/related-titles.ts`.
 */
object RelatedTitles {
    private val BRACKETS = Regex("""\[[^\]]*\]|\([^)]*\)""")
    private val YEAR_IN_TITLE = Regex("""[\[(]((?:19|20)\d{2})[])]|\b((?:19|20)\d{2})\s*$""")
    private val TRAILING_TAGS = Regex(
        """\s+(?:4k|uhd|fhd|hd|sd|hdr|dv|hybrid|dub|dublado|leg|legendado|dual|cam|ts|3d|60fps)$""",
        RegexOption.IGNORE_CASE,
    )
    private val LEADING_ARTICLE = Regex("""^(?:o|a|os|as|um|uma|the|el|la|los|las|le|les|der|die|das)\s+""")
    private val CONJUNCTION = Regex("""\s+(?:&|and|e|y|et|und)\s+""")
    private val SUBTITLE_SPLIT = Regex("""\s*:\s+|\s+[-–—]\s+""")
    private val SEQUEL = Regex("""\s+(?:\d{1,2}|i{1,3}|iv|v|vi{0,3}|part \d+|parte \d+)$""")
    private val NON_ALNUM = Regex("""[^\p{L}\p{N}]+""")
    private val GENRE_SPLIT = Regex("""[,/|&]""")

    private const val FRANCHISE_SCORE = 100.0
    private const val CATEGORY_SCORE = 30.0
    private const val GENRE_SCORE = 15.0
    private const val MIN_LOCAL_SCORE = CATEGORY_SCORE

    data class RelatedPick(
        val tmdbId: Int,
        val title: String,
        val originalTitle: String,
        val year: Int,
        val score: Double,
    )

    fun extractTitleYear(name: String): Int? {
        val m = YEAR_IN_TITLE.find(name) ?: return null
        return (m.groupValues[1].ifEmpty { m.groupValues[2] }).toIntOrNull()
    }

    fun cleanMovieTitle(name: String): String {
        var title = MovieVersions.parseName(name).title
            .replace(BRACKETS, " ")
            .replace(Regex("""\s+"""), " ")
            .trim()
        while (true) {
            val m = TRAILING_TAGS.find(title) ?: break
            if (m.range.first <= 0) break
            title = title.substring(0, m.range.first).trim()
        }
        title = YEAR_IN_TITLE.replace(title, "").trim().trimEnd('-', '|', ':').trim()
        return title.ifEmpty { name.trim() }
    }

    fun tmdbLanguage(preference: String, deviceLocale: String): String {
        val locale = when (preference.trim()) {
            "", "auto", "system" -> deviceLocale
            else -> preference.trim()
        }
        return if (locale.isBlank() || locale.equals("en", ignoreCase = true)) "en-US" else locale
    }

    fun titleKey(title: String): String {
        val folded = TextSearch.foldSearchText(cleanMovieTitle(title))
            .replace(CONJUNCTION, " and ")
            .replace("&", " and ")
        return NON_ALNUM.replace(folded, " ").trim()
    }

    private fun stripLeadingArticle(key: String): String {
        val stripped = LEADING_ARTICLE.replaceFirst(key, "")
        return if (stripped != key && stripped.length >= 4) stripped else key
    }

    private fun franchiseKey(name: String): String {
        val cleaned = cleanMovieTitle(name)
        val head = cleaned.split(SUBTITLE_SPLIT).firstOrNull().orEmpty()
        return SEQUEL.replaceFirst(titleKey(head), "").trim()
    }

    private fun genreTokens(genre: String?): Set<String> =
        LostAccents.repairGenres(genre.orEmpty())
            .split(GENRE_SPLIT)
            .map { TextSearch.foldSearchText(it) }
            .filter { it.isNotEmpty() }
            .toSet()

    private fun yearOf(item: VodItem): Int = item.year ?: extractTitleYear(item.name) ?: 0

    private fun copyPenalty(name: String): Int {
        val tags = MovieVersions.parseName(name).tags
        return (if (MovieVersions.VersionTag.SUBTITLED in tags) 10 else 0) + tags.size
    }

    /**
     * Combines TMDB picks (first) with local catalog similarity scoring (franchise stem,
     * category, shared genres, year proximity, rating), collapsing duplicate copies and
     * excluding the target movie itself.
     */
    fun matchCatalog(
        targetStreamId: String,
        picks: List<RelatedPick>,
        catalog: List<VodItem>,
        limit: Int = 20,
        target: VodItem? = null,
    ): List<VodItem> {
        if (catalog.isEmpty() || limit <= 0) return emptyList()
        val resolvedTarget = target ?: catalog.firstOrNull { it.streamId == targetStreamId }
        val targetCanonical = resolvedTarget?.let { stripLeadingArticle(titleKey(it.name)) }.orEmpty()
        val targetYear = resolvedTarget?.let { yearOf(it) } ?: 0
        val targetTmdb = resolvedTarget?.tmdbId?.trim().orEmpty()

        // Deduplicate copies into best representative per canonical title+year bucket
        val deduped = linkedMapOf<String, VodItem>()
        for (item in catalog) {
            if (item.streamId == targetStreamId) continue
            if (targetTmdb.isNotEmpty() && item.tmdbId == targetTmdb) continue
            val key = titleKey(item.name)
            val canonical = stripLeadingArticle(key)
            val itemYear = yearOf(item)
            if (targetCanonical.isNotEmpty() && canonical == targetCanonical &&
                (targetYear == 0 || itemYear == 0 || kotlin.math.abs(targetYear - itemYear) <= 2)
            ) {
                continue
            }
            val bucket = "${canonical.ifEmpty { item.streamId }}|$itemYear"
            val existing = deduped[bucket]
            if (existing == null || copyPenalty(item.name) < copyPenalty(existing.name)) {
                deduped[bucket] = item
            }
        }
        val films = deduped.values.toList()

        val byTmdb = mutableMapOf<String, VodItem>()
        val byTitle = mutableMapOf<String, MutableList<VodItem>>()
        val byBare = mutableMapOf<String, MutableList<VodItem>>()
        for (item in films) {
            item.tmdbId?.takeIf { it.isNotBlank() }?.let { byTmdb.putIfAbsent(it, item) }
            val key = titleKey(item.name)
            if (key.isNotEmpty()) {
                byTitle.getOrPut(key) { mutableListOf() }.add(item)
                val bare = stripLeadingArticle(key)
                if (bare != key) byBare.getOrPut(bare) { mutableListOf() }.add(item)
            }
        }

        val matched = mutableListOf<VodItem>()
        val seenIds = mutableSetOf(targetStreamId)

        // 1. Online TMDB picks first
        for (pick in picks.sortedByDescending { it.score }) {
            val tKey = titleKey(pick.title)
            val oKey = titleKey(pick.originalTitle)
            val candidate = byTmdb[pick.tmdbId.toString()]
                ?: findBestTitleMatch(byTitle[tKey], pick.year)
                ?: findBestTitleMatch(byTitle[oKey], pick.year)
                ?: findBestTitleMatch(byBare[stripLeadingArticle(tKey)], pick.year)
                ?: findBestTitleMatch(byBare[stripLeadingArticle(oKey)], pick.year)
            if (candidate != null && seenIds.add(candidate.streamId)) {
                matched.add(candidate)
                if (matched.size >= limit) return matched
            }
        }

        // 2. Local catalog similarity fallback (works even without a TMDB API key)
        if (resolvedTarget != null && matched.size < limit) {
            val targetStem = franchiseKey(resolvedTarget.name)
            val targetGenres = genreTokens(resolvedTarget.genre)
            val localScored = films.asSequence()
                .filter { it.streamId !in seenIds }
                .mapNotNull { item ->
                    var score = 0.0
                    val stem = franchiseKey(item.name)
                    if (stem.length > 2 && stem == targetStem) score += FRANCHISE_SCORE
                    if (item.categoryId.isNotEmpty() && item.categoryId == resolvedTarget.categoryId) score += CATEGORY_SCORE
                    val sharedGenres = genreTokens(item.genre).count { it in targetGenres }
                    score += minOf(sharedGenres, 2) * GENRE_SCORE
                    if (score < MIN_LOCAL_SCORE) return@mapNotNull null
                    val y = yearOf(item)
                    if (targetYear > 0 && y > 0) {
                        val gap = kotlin.math.abs(targetYear - y)
                        if (gap <= 2) score += 10.0 else if (gap <= 5) score += 5.0
                    }
                    val rating = item.rating.toDoubleOrNull() ?: 0.0
                    if (rating > 0.0) score += minOf(rating, 10.0) / 2.0
                    item to score
                }
                .sortedByDescending { it.second }
                .take(limit - matched.size)
            for ((item, _) in localScored) {
                if (seenIds.add(item.streamId)) matched.add(item)
            }
        }

        return matched
    }

    private fun findBestTitleMatch(items: List<VodItem>?, year: Int): VodItem? {
        if (items.isNullOrEmpty()) return null
        if (year <= 0) return items.first()
        return items.firstOrNull {
            val y = yearOf(it)
            y > 0 && kotlin.math.abs(y - year) <= 2
        } ?: items.firstOrNull { yearOf(it) == 0 }
    }
}

/**
 * Resolves seek-bar preview frame URLs from OTT Navigator `seek_preview` templates,
 * Flussonic DVR `{utc}-preview.jpg`, Nimble Streamer `dvr_thumbnail_{utc}.jpg`,
 * and HLS `#EXT-X-IMAGE-STREAM-INF` / `#EXT-X-TILES` playlists.
 * Mirrors `src/services/seek-preview.ts`.
 */
object SeekPreviewResolver {
    private val URL_SPLIT = Regex("""^(https?://[^?#]+/)([^/?#]*)(\?[^#]*)?""", RegexOption.IGNORE_CASE)
    private val FLUSSONIC_FILE = Regex(
        """^(?:(?:index|mono|video|archive|audio|tracks-[\w,]+)-\d+-(?:\d+|now)\.(?:m3u8|mpd|ts)|(?:video-)?timeshift_(?:abs|rel)-\d+\.(?:m3u8|ts|mpd)|archive-\d+-\d+\.mp4)$""",
        RegexOption.IGNORE_CASE,
    )
    private val FLUSSONIC_GENERIC = Regex("""^(?:index|mono|video)\.m3u8$|^(?:index|Manifest)\.mpd$|^mpegts$""", RegexOption.IGNORE_CASE)
    private val FLUSSONIC_CATCHUP = Regex("""^(?:flussonic|fs|flussonic-(?:hls|dash|ts))$""", RegexOption.IGNORE_CASE)
    private val NIMBLE_FILE = Regex("""^playlist(?:_fmp4)?_dvr(?:_range-\d+-\d+|_timeshift-\d+(?:-\d+)?)?\.m3u8$""", RegexOption.IGNORE_CASE)
    private val GLOBAL_SHIFT = Regex("""\{\{shift:start:([+-]\d+[smhd]?)\}\}""", RegexOption.IGNORE_CASE)
    private val TEMPLATE_VAR = Regex("""\$?\{([a-zA-Z_-]+)(?::([+-]\d+[smhd]?))?\}""")
    private val HLS_ATTR = Regex("""(?:^|,)\s*([A-Z0-9-]+)=("[^"]*"|[^,]*)""")
    private val DIM_RE = Regex("""^(\d+)x(\d+)$""", RegexOption.IGNORE_CASE)

    data class HlsImageTileSpec(val width: Int, val height: Int, val cols: Int, val rows: Int, val eachSecs: Double)
    data class HlsImageSegment(val startSecs: Double, val durationSecs: Double, val url: String, val tiles: HlsImageTileSpec?)

    fun flussonicTemplate(streamUrl: String, catchupType: String): String {
        val m = URL_SPLIT.find(streamUrl) ?: return ""
        val dir = m.groupValues[1]
        val file = m.groupValues[2]
        val query = m.groupValues[3]
        val known = FLUSSONIC_FILE.matches(file) || (FLUSSONIC_CATCHUP.matches(catchupType) && FLUSSONIC_GENERIC.matches(file))
        return if (known) "${dir}{utc}-preview.jpg$query" else ""
    }

    fun nimbleTemplate(streamUrl: String): String {
        val m = URL_SPLIT.find(streamUrl) ?: return ""
        val dir = m.groupValues[1]
        val file = m.groupValues[2]
        val query = m.groupValues[3]
        return if (NIMBLE_FILE.matches(file)) "${dir}dvr_thumbnail_{utc}.jpg$query" else ""
    }

    fun resolveThumbnailUrl(
        streamUrl: String,
        catchupType: String,
        explicitTemplate: String?,
        targetUtcSecs: Long,
        widthPx: Int = 320,
        nowSecs: Long = System.currentTimeMillis() / 1000L,
    ): String? {
        val rawTemplate = explicitTemplate?.takeIf { it.isNotBlank() }
            ?: flussonicTemplate(streamUrl, catchupType).takeIf { it.isNotEmpty() }
            ?: nimbleTemplate(streamUrl).takeIf { it.isNotEmpty() }
            ?: return null

        // Round to 10-second step so adjacent seek targets reuse one cached frame.
        val snappedUtc = (targetUtcSecs / 10L) * 10L
        var globalShift = 0L
        var invalidGlobal = false
        val body = GLOBAL_SHIFT.replace(rawTemplate) { m ->
            val parsed = CatchupUrlBuilder.parseShiftSeconds(m.groupValues[1])
            if (parsed == null) invalidGlobal = true else globalShift = parsed
            ""
        }
        if (invalidGlobal) return null

        val token = extractQueryParam(streamUrl, "token").ifEmpty { extractQueryParam(streamUrl, "key") }
        var unresolved = false
        val expanded = TEMPLATE_VAR.replace(body) { match ->
            val rawName = match.groupValues[1]
            val localShift = CatchupUrlBuilder.parseShiftSeconds(match.groupValues[2]) ?: 0L
            val at = snappedUtc + globalShift + localShift
            val lower = rawName.lowercase()
            when {
                rawName == "Y" -> UtcDateParts.fromEpochSeconds(at).year.toString().padStart(4, '0')
                rawName == "m" -> UtcDateParts.fromEpochSeconds(at).month.toString().padStart(2, '0')
                rawName == "d" -> UtcDateParts.fromEpochSeconds(at).day.toString().padStart(2, '0')
                rawName == "H" -> UtcDateParts.fromEpochSeconds(at).hour.toString().padStart(2, '0')
                rawName == "M" -> UtcDateParts.fromEpochSeconds(at).minute.toString().padStart(2, '0')
                rawName == "S" -> UtcDateParts.fromEpochSeconds(at).second.toString().padStart(2, '0')
                lower == "utc" || lower == "start" || lower == "utcend" || lower == "end" -> at.toString()
                lower == "width" -> widthPx.toString()
                lower == "start_iso" || lower == "end_iso" -> UtcDateParts.formatIsoUtc(at)
                lower == "timestamp" || lower == "current_utc" || lower == "lutc" -> nowSecs.toString()
                lower == "now_iso" -> UtcDateParts.formatIsoUtc(nowSecs)
                lower == "offset" -> (nowSecs - at).coerceAtLeast(0L).toString()
                lower == "token" || lower == "key" -> {
                    if (token.isNotEmpty()) URLEncoder.encode(token, "UTF-8")
                    else {
                        unresolved = true
                        match.value
                    }
                }
                lower.startsWith("start-") -> CatchupUrlBuilder.formatField(at, lower.removePrefix("start-")) ?: run {
                    unresolved = true
                    match.value
                }
                lower.startsWith("end-") -> CatchupUrlBuilder.formatField(at, lower.removePrefix("end-")) ?: run {
                    unresolved = true
                    match.value
                }
                else -> {
                    unresolved = true
                    match.value
                }
            }
        }
        return if (unresolved) null else expanded
    }

    fun pickHlsImageStream(masterText: String, masterUrl: String, targetWidth: Int = 320): String {
        var best = ""
        var bestScore = Int.MAX_VALUE
        for (line in masterText.lineSequence()) {
            if (!line.startsWith("#EXT-X-IMAGE-STREAM-INF:")) continue
            val attrs = parseHlsAttrs(line.substringAfter(':'))
            val uri = attrs["URI"] ?: continue
            val res = attrs["RESOLUTION"]?.let { DIM_RE.find(it) }
            val w = res?.groupValues?.get(1)?.toIntOrNull()
            val score = if (w != null) kotlin.math.abs(w - targetWidth) else targetWidth
            if (score < bestScore) {
                bestScore = score
                best = resolveRelativeUrl(uri, masterUrl)
            }
        }
        return best
    }

    fun parseHlsImagePlaylist(text: String, playlistUrl: String): List<HlsImageSegment> {
        val out = mutableListOf<HlsImageSegment>()
        var start = 0.0
        var duration = 0.0
        var tiles: HlsImageTileSpec? = null
        var gap = false
        for (raw in text.lineSequence()) {
            val line = raw.trim()
            if (line.isEmpty()) continue
            when {
                line.startsWith("#EXTINF:") -> {
                    duration = line.substring(8).substringBefore(',').trim().toDoubleOrNull() ?: 0.0
                }
                line.startsWith("#EXT-X-TILES:") -> {
                    val attrs = parseHlsAttrs(line.substring(13))
                    val res = attrs["RESOLUTION"]?.let { DIM_RE.find(it) }
                    val layout = attrs["LAYOUT"]?.let { DIM_RE.find(it) }
                    val each = attrs["DURATION"]?.toDoubleOrNull() ?: 0.0
                    tiles = if (res != null && layout != null && each > 0.0) {
                        HlsImageTileSpec(
                            width = res.groupValues[1].toInt(),
                            height = res.groupValues[2].toInt(),
                            cols = layout.groupValues[1].toInt(),
                            rows = layout.groupValues[2].toInt(),
                            eachSecs = each,
                        )
                    } else null
                }
                line == "#EXT-X-GAP" -> gap = true
                !line.startsWith("#") -> {
                    if (!gap && duration > 0.0) {
                        out.add(HlsImageSegment(start, duration, resolveRelativeUrl(line, playlistUrl), tiles))
                    }
                    start += duration
                    duration = 0.0
                    tiles = null
                    gap = false
                }
            }
        }
        return out
    }

    private fun parseHlsAttrs(raw: String): Map<String, String> {
        val out = linkedMapOf<String, String>()
        for (m in HLS_ATTR.findAll(raw)) {
            out[m.groupValues[1]] = m.groupValues[2].trim('"')
        }
        return out
    }

    private fun resolveRelativeUrl(path: String, base: String): String =
        runCatching { URI(base).resolve(path).toString() }.getOrDefault(path)

    private fun extractQueryParam(url: String, name: String): String {
        val re = Regex("""[?&]$name=([^&#]*)""")
        return re.find(url)?.groupValues?.get(1).orEmpty()
    }
}

object SeriesSort {
    fun sortSeries(items: List<SeriesItem>, pref: CatalogSortPreference): List<SeriesItem> {
        val cmp = when (pref.field) {
            CatalogSortField.NAME -> compareBy<SeriesItem> { TextSearch.foldSearchText(it.name) }
            CatalogSortField.ADDED -> compareBy<SeriesItem> { it.addedAt ?: 0L }
            CatalogSortField.RATING -> compareBy<SeriesItem> { it.rating.toDoubleOrNull() ?: 0.0 }
            CatalogSortField.YEAR -> compareBy<SeriesItem> { it.year ?: 0 }
        }
        val finalCmp = if (pref.direction == SortDirection.DESC) cmp.reversed() else cmp
        return items.sortedWith(finalCmp)
    }
}

object VodQueueBuilder {
    fun buildEpisodeQueue(
        accountId: String,
        baseUrl: String,
        creds: XtreamCredentials,
        series: SeriesItem,
        info: SeriesInfo,
        currentEpisode: Episode,
    ): Pair<List<VodQueueItem>, List<VodQueueItem>> {
        val allOrdered = info.seasons.sorted().flatMap { season ->
            info.episodesBySeason[season].orEmpty().sortedBy { it.episode }
        }
        val queueItems = allOrdered.map { ep -> episodeItem(accountId, baseUrl, creds, series, info, ep) }
        val idx = queueItems.indexOfFirst { it.itemId == currentEpisode.id }
        if (idx < 0) return emptyList<VodQueueItem>() to emptyList()
        val prev = queueItems.subList(0, idx)
        val next = queueItems.subList(idx + 1, queueItems.size)
        return prev to next
    }

    /** One episode as a queue item: series title, the episode's own title and code. */
    fun episodeItem(
        accountId: String,
        baseUrl: String,
        creds: XtreamCredentials,
        series: SeriesItem,
        info: SeriesInfo,
        ep: Episode,
    ): VodQueueItem {
        val owner = WatchlistOwner(itemId = series.seriesId, name = series.name, poster = series.poster)
        return VodQueueItem(
            url = XtreamUrlBuilder.seriesEpisodeUrl(baseUrl, creds, ep.id, ep.containerExtension),
            title = series.name,
            poster = ep.poster.ifEmpty { series.poster },
            accountId = accountId,
            itemId = ep.id,
            kind = ResumeKind.EPISODE,
            categoryId = series.categoryId,
            parentalItemId = series.seriesId,
            subtitles = ep.subtitles,
            searchMeta = SearchMeta(
                imdbId = info.imdbId.takeIf { it.isNotBlank() },
                tmdbId = info.tmdbId.takeIf { it.isNotBlank() } ?: series.tmdbId,
                year = info.year.takeIf { it > 0 } ?: series.year,
                season = ep.season,
                episode = ep.episode,
            ),
            episodeTitle = ep.title.ifBlank { null },
            watchlistOwner = owner,
        )
    }

    data class EpisodeStep(val target: VodQueueItem, val previous: List<VodQueueItem>, val upcoming: List<VodQueueItem>)

    /** CH+/CH− on an episode (`Player.skipEpisode`): the neighbor, and the queues as seen from it. */
    fun stepEpisode(current: VodQueueItem, previous: List<VodQueueItem>, upcoming: List<VodQueueItem>, step: Int): EpisodeStep? {
        if (current.kind != ResumeKind.EPISODE) return null
        return if (step > 0) {
            val target = upcoming.firstOrNull() ?: return null
            EpisodeStep(target, previous + current, upcoming.drop(1))
        } else {
            val target = previous.lastOrNull() ?: return null
            EpisodeStep(target, previous.dropLast(1), listOf(current) + upcoming)
        }
    }
}

/** An episode's closing credits (`nextEpisodeLead` in `player.ts`): the next one is offered, and leaving finishes it. */
object EpisodeCredits {
    // A duration this short can't tell an end.
    private fun leadSecs(kind: ResumeKind, durationSecs: Double): Double {
        val lead = AppConfig.Player.NEXT_EPISODE_LEAD_SECS
        return if (kind == ResumeKind.EPISODE && durationSecs > 2 * lead) lead else 0.0
    }

    fun offersNext(kind: ResumeKind, positionSecs: Double, durationSecs: Double): Boolean {
        val lead = leadSecs(kind, durationSecs)
        return lead > 0.0 && positionSecs >= durationSecs - lead
    }

    fun isFinished(kind: ResumeKind, positionSecs: Double, durationSecs: Double): Boolean =
        durationSecs > 0.0 &&
            durationSecs - positionSecs <= maxOf(leadSecs(kind, durationSecs), AppConfig.Xtream.RESUME_FINISH_PAD_SECS)

    enum class Outcome { SAVE, FINISH, KEEP }

    /**
     * What a progress save does. Only [leaving] a title near its end finishes
     * it; a save while it plays on, or a step back, keeps the last point.
     */
    fun outcome(kind: ResumeKind, positionSecs: Double, durationSecs: Double, leaving: Boolean): Outcome = when {
        !isFinished(kind, positionSecs, durationSecs) -> Outcome.SAVE
        leaving -> Outcome.FINISH
        else -> Outcome.KEEP
    }

    /**
     * The episode after [current]. The queues move on before the player does,
     * so a queue already past [current] has no answer for it.
     */
    fun nextAfter(current: VodQueueItem?, previous: List<VodQueueItem>, upcoming: List<VodQueueItem>): VodQueueItem? =
        if (current?.kind != ResumeKind.EPISODE || previous.any { it.itemId == current.itemId }) {
            null
        } else {
            upcoming.firstOrNull()?.takeIf { it.itemId != current.itemId }
        }

    /** Where the series stands once its episode is finished (`advanceSeriesResume`): [next], at its own saved point. */
    fun nextPlace(next: VodQueueItem, saved: ResumeEntry?, nowMs: Long): ResumeEntry = ResumeEntry(
        accountId = next.accountId,
        kind = next.kind,
        itemId = next.itemId,
        name = next.title,
        poster = next.poster,
        ext = next.url.substringAfterLast('.', "mp4").substringBefore('?'),
        positionSecs = saved?.positionSecs ?: 0.0,
        durationSecs = saved?.durationSecs ?: 0.0,
        updatedAt = nowMs,
        categoryId = next.categoryId,
        watchlistOwner = next.watchlistOwner,
        season = next.searchMeta?.season,
        episode = next.searchMeta?.episode,
    )
}
