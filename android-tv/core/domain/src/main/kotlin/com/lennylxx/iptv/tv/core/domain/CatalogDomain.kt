package com.lennylxx.iptv.tv.core.domain

import com.lennylxx.iptv.tv.core.model.AppConfig
import com.lennylxx.iptv.tv.core.model.CatalogSortField
import com.lennylxx.iptv.tv.core.model.CatalogSortPreference
import com.lennylxx.iptv.tv.core.model.DrmConfig
import com.lennylxx.iptv.tv.core.model.DrmScheme
import com.lennylxx.iptv.tv.core.model.SortDirection
import com.lennylxx.iptv.tv.core.model.VodItem
import com.lennylxx.iptv.tv.core.parsers.MpdManifestParser
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.jsonPrimitive
import java.text.Normalizer
import kotlin.io.encoding.Base64
import kotlin.io.encoding.ExperimentalEncodingApi

/**
 * Arabic script detection mirroring `src/utils/arabic-text.ts` & `arabic-script.ts`.
 * Matches only true Arabic Unicode blocks (Latin tags like "AR |" are NOT matched).
 */
object ArabicScript {
    private val ARABIC_REGEX = Regex("[\u0600-\u06FF\u0750-\u077F\u0870-\u089F\u08A0-\u08FF\uFB50-\uFDFF\uFE70-\uFEFF]")

    fun hasArabicScript(text: String?): Boolean =
        !text.isNullOrEmpty() && ARABIC_REGEX.containsMatchIn(text)

    fun hiddenAsArabic(hideArabicEnabled: Boolean, vararg names: String?): Boolean {
        if (!hideArabicEnabled) return false
        return names.any { hasArabicScript(it) }
    }
}

/**
 * Accent folding and relevance ranking mirroring `src/utils/channel-search.ts`.
 */
object TextSearch {
    private val DIACRITICS = Regex("\\p{InCombiningDiacriticalMarks}+")
    private val MULTI_SPACE = Regex("\\s+")

    fun foldSearchText(text: String): String {
        val decomposed = Normalizer.normalize(text, Normalizer.Form.NFD)
        return DIACRITICS.replace(decomposed, "")
            .lowercase()
            .replace(MULTI_SPACE, " ")
            .trim()
    }

    fun rankScore(name: String, foldedQuery: String): Int {
        if (foldedQuery.isEmpty()) return 0
        val foldedName = foldSearchText(name)
        return when {
            foldedName == foldedQuery -> 100
            foldedName.startsWith(foldedQuery) -> 80
            foldedName.contains(" $foldedQuery") -> 60
            foldedName.contains(foldedQuery) -> 40
            else -> {
                val terms = foldedQuery.split(' ').filter { it.isNotEmpty() }
                if (terms.size > 1 && terms.all { it in foldedName }) 20 else 0
            }
        }
    }
}

/**
 * Movie copy collapsing and version labels mirroring `src/utils/movie-versions.ts`.
 */
object MovieVersions {
    enum class VersionTag { SUBTITLED, UHD_4K, HDR, DV, HYBRID }

    data class ParsedVersionName(val title: String, val tags: List<VersionTag>)
    data class VersionLabel(val video: String, val subtitled: Boolean)
    data class MovieVersion(val item: VodItem, val label: VersionLabel)
    data class CollapsedMovies(val items: List<VodItem>, val copies: Map<String, List<String>>)

    private val BRACKET_TAGS: Map<String, VersionTag?> = mapOf(
        "l" to VersionTag.SUBTITLED,
        "4k" to VersionTag.UHD_4K,
        "hdr" to VersionTag.HDR,
        "hdrr" to VersionTag.HDR,
        "dv" to VersionTag.DV,
        "hybrid" to VersionTag.HYBRID,
        "hybird" to VersionTag.HYBRID,
        "sdr" to null,
    )

    private val BRACKET = Regex("""\s*\[([^]]*)]""")
    private val TRAILING_4K = Regex("""\s+4K\s*$""", RegexOption.IGNORE_CASE)
    private val MULTI_SPACE = Regex("""\s+""")

    fun parseName(name: String): ParsedVersionName {
        val tags = mutableListOf<VersionTag>()
        fun add(tag: VersionTag?) {
            if (tag != null && tag !in tags) tags.add(tag)
        }

        var title = BRACKET.replace(name) { match ->
            val key = match.groupValues[1].trim().lowercase()
            if (key !in BRACKET_TAGS) {
                match.value
            } else {
                add(BRACKET_TAGS[key])
                ""
            }
        }
        while (true) {
            val m = TRAILING_4K.find(title) ?: break
            add(VersionTag.UHD_4K)
            title = title.substring(0, m.range.first)
        }
        title = title.replace(MULTI_SPACE, " ").trim()
        return if (title.isNotEmpty()) ParsedVersionName(title, tags) else ParsedVersionName(name.trim(), emptyList())
    }

    fun labelFor(tags: List<VersionTag>): VersionLabel {
        val range = when {
            VersionTag.HYBRID in tags -> "Hybrid"
            VersionTag.DV in tags -> "Dolby Vision"
            VersionTag.HDR in tags -> "HDR"
            else -> ""
        }
        val video = listOfNotNull(
            if (VersionTag.UHD_4K in tags) "4K" else null,
            range.takeIf { it.isNotEmpty() },
        ).joinToString(" ")
        return VersionLabel(video = video, subtitled = VersionTag.SUBTITLED in tags)
    }

    private val VIDEO_ORDER = listOf("", "HDR", "Dolby Vision", "Hybrid", "4K", "4K HDR", "4K Dolby Vision", "4K Hybrid")

    private fun rank(label: VersionLabel): Int {
        val idx = VIDEO_ORDER.indexOf(label.video).let { if (it < 0) 8 else it }
        return idx * 2 + if (label.subtitled) 1 else 0
    }

    private fun newer(a: VodItem, b: VodItem): Boolean {
        val added = (a.addedAt ?: 0L) - (b.addedAt ?: 0L)
        if (added != 0L) return added > 0
        return (a.streamId.toLongOrNull() ?: 0L) > (b.streamId.toLongOrNull() ?: 0L)
    }

    // Port of webOS movieVersions(): one copy per label (the newest, unless it is
    // the target's own) in a fixed order; empty when the target has no other copy.
    fun versionsOf(target: VodItem, candidates: List<VodItem>): List<MovieVersion> {
        val title = parseName(target.name).title
        val same = mutableListOf<Pair<VodItem, List<VersionTag>>>()
        var self = target
        for (item in candidates) {
            val parsed = parseName(item.name)
            if (parsed.title != title) continue
            same.add(item to parsed.tags)
            if (item.streamId == target.streamId) self = target.copy(year = target.year ?: item.year)
        }
        if (same.none { it.first.streamId == target.streamId }) same.add(target to parseName(target.name).tags)
        val years = same.mapNotNull { it.first.year }.toSet()
        fun sameFilm(item: VodItem): Boolean {
            if (item.streamId == target.streamId) return true
            val selfYear = self.year ?: return item.year == null || years.size <= 1
            return if (item.year != null) item.year == selfYear else years.size <= 1
        }
        val byLabel = linkedMapOf<VersionLabel, MovieVersion>()
        for ((entryItem, tags) in same) {
            if (!sameFilm(entryItem)) continue
            val label = labelFor(tags)
            val kept = byLabel[label]
            val item = if (entryItem.streamId == target.streamId) self else entryItem
            if (kept == null || item === self || (kept.item !== self && newer(item, kept.item))) {
                byLabel[label] = MovieVersion(item, label)
            }
        }
        if (byLabel.size < 2) return emptyList()
        return byLabel.values.sortedBy { rank(it.label) }
    }

    fun collapse(items: List<VodItem>): CollapsedMovies {
        val grouped = linkedMapOf<String, MutableList<Pair<VodItem, ParsedVersionName>>>()
        for (item in items) {
            val parsed = parseName(item.name)
            val key = "${parsed.title.lowercase()}|${item.year ?: 0}"
            grouped.getOrPut(key) { mutableListOf() }.add(item to parsed)
        }

        val kept = mutableListOf<VodItem>()
        val copies = linkedMapOf<String, List<String>>()
        for (group in grouped.values) {
            val sorted = group.sortedWith(
                compareBy<Pair<VodItem, ParsedVersionName>>({ rank(labelFor(it.second.tags)) })
                    .thenByDescending { it.first.addedAt ?: 0L },
            )
            val primary = sorted.first().first
            kept.add(primary)
            if (sorted.size > 1) {
                val ids = sorted.map { it.first.streamId }
                for (id in ids) copies[id] = ids
            }
        }
        return CollapsedMovies(kept, copies)
    }
}

object CatalogSort {
    fun sortVod(items: List<VodItem>, pref: CatalogSortPreference): List<VodItem> {
        val cmp = when (pref.field) {
            CatalogSortField.NAME -> compareBy<VodItem> { TextSearch.foldSearchText(it.name) }
            CatalogSortField.ADDED -> compareBy<VodItem> { it.addedAt ?: 0L }
            CatalogSortField.RATING -> compareBy<VodItem> { it.rating.toDoubleOrNull() ?: 0.0 }
            CatalogSortField.YEAR -> compareBy<VodItem> { it.year ?: 0 }
        }
        val finalCmp = if (pref.direction == SortDirection.DESC) cmp.reversed() else cmp
        return items.sortedWith(finalCmp)
    }
}

object SkipIntroFormatter {
    fun format(seconds: Int): String {
        val m = seconds / 60
        val s = seconds % 60
        return when {
            m == 0 -> "${s}s"
            s == 0 -> "${m}m"
            else -> "${m}m${s}s"
        }
    }

    fun isValid(seconds: Int): Boolean = seconds in AppConfig.Player.SKIP_INTRO_OPTIONS_SECS
}

/**
 * Parses Kodi-style DRM properties (`#KODIPROP:inputstream.adaptive.*`) mirroring `src/services/drm-config.ts`.
 */
object DrmConfigParser {
    private val json = Json { ignoreUnknownKeys = true; isLenient = true }
    private val HEX32 = Regex("^[a-fA-F0-9]{32}$")

    fun parse(extras: Map<String, String>?): DrmConfig? {
        if (extras.isNullOrEmpty()) return null
        val licenseType = (extras["inputstream.adaptive.license_type"]
            ?: extras["inputstream.adaptive.drm_legacy"]?.substringBefore('|'))
            ?.trim()?.lowercase()
            ?: return null

        val scheme = when (licenseType) {
            "widevine", "com.widevine.alpha", MpdManifestParser.WIDEVINE_SCHEME -> DrmScheme.WIDEVINE
            "playready", "com.microsoft.playready", "com.microsoft.playready.recommendation", MpdManifestParser.PLAYREADY_SCHEME -> DrmScheme.PLAYREADY
            "clearkey", "org.w3.clearkey", MpdManifestParser.CLEARKEY_SCHEME -> DrmScheme.CLEARKEY
            else -> return null
        }

        val rawKey = (extras["inputstream.adaptive.license_key"]
            ?: extras["inputstream.adaptive.drm_legacy"]?.substringAfter('|', ""))
            ?.trim().orEmpty()

        val parts = rawKey.split('|')
        val licenseOrKeys = parts.getOrNull(0)?.trim().orEmpty()
        val headers = parseHeadersPart(parts.getOrNull(1))

        if (scheme == DrmScheme.CLEARKEY) {
            if (licenseOrKeys.startsWith("http://", ignoreCase = true) ||
                licenseOrKeys.startsWith("https://", ignoreCase = true)
            ) {
                return DrmConfig(scheme = scheme, licenseUrl = licenseOrKeys, licenseHeaders = headers)
            }
            val clearKeys = parseInlineClearKeys(licenseOrKeys)
            return if (clearKeys.isNotEmpty()) {
                DrmConfig(scheme = scheme, clearKeys = clearKeys, licenseHeaders = headers)
            } else {
                null
            }
        }

        val url = licenseOrKeys.takeIf {
            it.startsWith("http://", ignoreCase = true) || it.startsWith("https://", ignoreCase = true)
        }
        return DrmConfig(scheme = scheme, licenseUrl = url, licenseHeaders = headers)
    }

    private fun parseHeadersPart(raw: String?): Map<String, String> {
        if (raw.isNullOrBlank()) return emptyMap()
        val out = linkedMapOf<String, String>()
        for (pair in raw.split('&')) {
            val eq = pair.indexOf('=')
            if (eq <= 0) continue
            val name = pair.substring(0, eq).trim()
            val value = pair.substring(eq + 1).trim()
            if (name.isNotEmpty() && value.isNotEmpty()) out[name] = value
        }
        return out
    }

    private fun parseInlineClearKeys(raw: String): Map<String, String> {
        if (raw.isBlank()) return emptyMap()
        val pairs = linkedMapOf<String, String>()
        if (raw.startsWith("{")) {
            runCatching {
                val obj = json.parseToJsonElement(raw) as? JsonObject ?: return emptyMap()
                val keysArr = obj["keys"] as? JsonArray
                if (keysArr != null) {
                    for (entry in keysArr) {
                        val keyObj = entry as? JsonObject ?: continue
                        val kid = decodeKeyToHex(keyObj["kid"]?.jsonPrimitive?.content) ?: continue
                        val k = decodeKeyToHex(keyObj["k"]?.jsonPrimitive?.content) ?: continue
                        pairs[kid] = k
                    }
                } else {
                    for ((kidRaw, kEl) in obj) {
                        val kid = decodeKeyToHex(kidRaw) ?: continue
                        val k = decodeKeyToHex(kEl.jsonPrimitive.content) ?: continue
                        pairs[kid] = k
                    }
                }
            }
            return pairs
        }
        for (token in raw.split(',')) {
            val colon = token.indexOf(':')
            if (colon <= 0) continue
            val kid = decodeKeyToHex(token.substring(0, colon)) ?: continue
            val k = decodeKeyToHex(token.substring(colon + 1)) ?: continue
            pairs[kid] = k
        }
        return pairs
    }

    @OptIn(ExperimentalEncodingApi::class)
    private fun decodeKeyToHex(raw: String?): String? {
        val text = raw?.trim().orEmpty()
        if (HEX32.matches(text)) return text.lowercase()
        return runCatching {
            val padded = text.replace('-', '+').replace('_', '/').let {
                val mod = it.length % 4
                if (mod == 0) it else it + "=".repeat(4 - mod)
            }
            val bytes = Base64.decode(padded)
            if (bytes.size != 16) return null
            bytes.joinToString("") { "%02x".format(it) }
        }.getOrNull()
    }
}
