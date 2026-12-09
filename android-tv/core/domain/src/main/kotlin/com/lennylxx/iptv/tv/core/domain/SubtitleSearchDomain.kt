package com.lennylxx.iptv.tv.core.domain

import com.lennylxx.iptv.tv.core.model.OnlineSubtitleResult
import com.lennylxx.iptv.tv.core.model.ResumeKind
import com.lennylxx.iptv.tv.core.model.SubtitleFormat
import com.lennylxx.iptv.tv.core.model.SubtitleProviderId

data class CleanedSubtitleTitle(
    val title: String,
    val year: Int,
)

/**
 * Cleans provider VOD/Episode titles for online subtitle queries and ranks/filters results.
 * Mirrors `src/services/subtitle-search/search-title.ts` + `subtitle-search-service.ts`.
 */
object SubtitleSearchDomain {
    private val EPISODE_LABEL = Regex("""^(.*?) — S\d+E\d+(?: — |$)""")
    private val COUNTRY_PREFIX = Regex("""^\s*\|[^|]{1,6}\|\s*""")
    private val BRACKETS = Regex("""\s*\[[^\]]*\]""")
    private val QUALITY = Regex(
        """\s*\b(?:4K|UHD|FHD|HD|SD|2160p|1080p|720p|480p|HDR10\+?|HDR|DV|HEVC|H\.?26[45]|x26[45]|REMUX|BluRay|WEB-?DL|WEBRip|Dual(?: Audio)?|Dublado|Legendado|Nacional)\b""",
        RegexOption.IGNORE_CASE,
    )
    private val TRAILING_YEAR = Regex("""\s*\((\d{4})\)\s*$""")
    private val EMPTY_PARENS = Regex("""\s*\(\s*\)""")
    private val TRAILING_PUNCT = Regex("""\s*[-–—:|]\s*$""")
    private val MULTI_SPACE = Regex("""\s+""")

    fun cleanTitle(name: String, kind: ResumeKind): CleanedSubtitleTitle {
        val series = if (kind == ResumeKind.EPISODE) EPISODE_LABEL.find(name)?.groupValues?.get(1) else null
        var title = MovieVersions.parseName(series ?: name).title
            .replace(COUNTRY_PREFIX, "")
            .replace(BRACKETS, "")
            .replace(QUALITY, "")
            .replace(EMPTY_PARENS, "")
        var year = 0
        val ym = TRAILING_YEAR.find(title)
        if (ym != null) {
            year = ym.groupValues[1].toIntOrNull() ?: 0
            title = title.substring(0, ym.range.first)
        }
        title = title.replace(TRAILING_PUNCT, "").replace(MULTI_SPACE, " ").trim()
        return CleanedSubtitleTitle(title = title.ifEmpty { name.trim() }, year = year)
    }

    fun formatFromFileName(name: String): SubtitleFormat {
        val clean = name.substringBefore('?').substringBefore('#').lowercase()
        return when {
            clean.endsWith(".vtt") -> SubtitleFormat.VTT
            clean.endsWith(".ass") -> SubtitleFormat.ASS
            clean.endsWith(".ssa") -> SubtitleFormat.SSA
            else -> SubtitleFormat.SRT
        }
    }

    private val POSITIVE_NUMERIC_ID = Regex("""^[1-9]\d*$""")

    fun normalizeNumericId(raw: String?): String? {
        val cleaned = raw?.trim()?.removePrefix("tt")?.removePrefix("TT")?.trim().orEmpty()
        return cleaned.takeIf { POSITIVE_NUMERIC_ID.matches(it) }
    }

    private val PROVIDER_LANGUAGE_ALIASES = mapOf(
        "brazilian portuguese" to listOf("pt", "br"),
        "brazillian portuguese" to listOf("pt", "br"),
        "portuguese (brazil)" to listOf("pt", "br"),
        "portuguese brazil" to listOf("pt", "br"),
        "portuguese-br" to listOf("pt", "br"),
        "pb" to listOf("pt", "br"),
        "pob" to listOf("pt", "br"),
        "br_pt" to listOf("pt", "br"),
        "br-pt" to listOf("pt", "br"),
        "portuguese" to listOf("pt"),
        "por" to listOf("pt"),
        "english" to listOf("en"),
        "eng" to listOf("en"),
        "spanish" to listOf("es"),
        "spa" to listOf("es"),
        "french" to listOf("fr"),
        "fre" to listOf("fr"),
        "fra" to listOf("fr"),
        "german" to listOf("de"),
        "ger" to listOf("de"),
        "deu" to listOf("de"),
        "italian" to listOf("it"),
        "ita" to listOf("it"),
        "russian" to listOf("ru"),
        "rus" to listOf("ru"),
        "japanese" to listOf("ja"),
        "jpn" to listOf("ja"),
        "korean" to listOf("ko"),
        "kor" to listOf("ko"),
        "chinese" to listOf("zh"),
        "chinese bg code" to listOf("zh", "cn"),
        "big 5 code" to listOf("zh", "tw"),
        "simplified chinese" to listOf("zh", "cn"),
        "traditional chinese" to listOf("zh", "tw"),
        "zho" to listOf("zh"),
        "chi" to listOf("zh"),
        "arabic" to listOf("ar"),
        "ara" to listOf("ar"),
        "dutch" to listOf("nl"),
        "nld" to listOf("nl"),
        "dut" to listOf("nl"),
        "polish" to listOf("pl"),
        "pol" to listOf("pl"),
        "turkish" to listOf("tr"),
        "tur" to listOf("tr"),
        "ukrainian" to listOf("uk"),
        "ukr" to listOf("uk"),
    )

    private val ENDONYMS = mapOf(
        "en" to "English",
        "pt" to "Português",
        "pt-br" to "Português (BR)",
        "pt-pt" to "Português (PT)",
        "es" to "Español",
        "fr" to "Français",
        "de" to "Deutsch",
        "it" to "Italiano",
        "ru" to "Русский",
        "ja" to "日本語",
        "ko" to "한국어",
        "zh" to "中文",
        "zh-cn" to "简体中文",
        "zh-tw" to "繁體中文",
        "ar" to "العربية",
        "nl" to "Nederlands",
        "pl" to "Polski",
        "tr" to "Türkçe",
        "uk" to "Українська",
    )

    private fun languageParts(code: String): List<String> {
        val normalized = code.trim().lowercase().replace(MULTI_SPACE, " ")
        if (normalized.isEmpty()) return emptyList()
        PROVIDER_LANGUAGE_ALIASES[normalized]?.let { return it }
        val parts = normalized.split('-', '_').filter { it.isNotEmpty() }
        if (parts.size >= 2 && parts[0] == "br" && parts[1] == "pt") return listOf("pt", "br")
        val headAlias = parts.firstOrNull()?.let { PROVIDER_LANGUAGE_ALIASES[it] }
        if (headAlias != null) {
            return if (headAlias.size == 1 && parts.size >= 2) listOf(headAlias[0], parts[1]) else headAlias
        }
        return parts
    }

    fun languageDisplayName(raw: String): String {
        val parts = languageParts(raw)
        if (parts.isEmpty()) return ""
        if (parts.size >= 2) {
            ENDONYMS["${parts[0]}-${parts[1]}"]?.let { return it }
        }
        ENDONYMS[parts[0]]?.let { return it }
        return raw.trim()
    }

    /**
     * Bare preference (`pt`) matches its regional variants (`pt-BR`, `BR_PT`, `pt-PT`, `Brazilian Portuguese`);
     * regional preference (`pt-BR`) matches only that regional variant.
     */
    fun langMatches(resultLang: String, preferred: String): Boolean {
        val pref = preferred.trim()
        if (pref.isEmpty()) return false
        val res = languageParts(resultLang)
        val want = languageParts(pref)
        if (res.isEmpty() || want.isEmpty()) return false
        if (res[0] != want[0]) return false
        return want.size == 1 || (res.size >= 2 && res[1] == want[1])
    }

    private val PROVIDER_ORDER = listOf(
        SubtitleProviderId.OPENSUBTITLES,
        SubtitleProviderId.SUBDL,
        SubtitleProviderId.ASSRT,
    )

    fun rankAndFilter(
        results: List<OnlineSubtitleResult>,
        preferredLanguage: String,
        onlyPreferredLanguage: Boolean,
    ): List<OnlineSubtitleResult> {
        val pref = preferredLanguage.trim()
        val kept = if (pref.isNotEmpty() && onlyPreferredLanguage) {
            results.filter { langMatches(it.language, pref) }
        } else {
            results
        }
        return kept.sortedWith(
            compareBy<OnlineSubtitleResult> { if (langMatches(it.language, pref)) 0 else 1 }
                .thenByDescending { it.downloads }
                .thenBy { PROVIDER_ORDER.indexOf(it.providerId).let { idx -> if (idx < 0) 99 else idx } },
        )
    }
}
