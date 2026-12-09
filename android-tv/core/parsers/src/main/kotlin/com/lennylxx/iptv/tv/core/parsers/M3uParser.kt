package com.lennylxx.iptv.tv.core.parsers

import com.lennylxx.iptv.tv.core.model.Channel
import com.lennylxx.iptv.tv.core.model.ParseIssueLevel
import com.lennylxx.iptv.tv.core.model.ParsedPlaylist
import com.lennylxx.iptv.tv.core.model.PlaylistFormat
import com.lennylxx.iptv.tv.core.model.PlaylistFormatDetection
import com.lennylxx.iptv.tv.core.model.PlaylistParseIssue
import com.lennylxx.iptv.tv.core.model.UNCATEGORIZED_GROUP
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.jsonPrimitive
import java.io.BufferedReader
import java.io.Reader
import java.io.StringReader
import java.net.URI
import java.net.URLDecoder

/**
 * Full-featured M3U/M3U8 parser mirroring `src/parsers/m3u-parser.ts`.
 * Supports streaming line-by-line reading, format detection, `#EXTHTTP`,
 * `#EXTVLCOPT`, `#KODIPROP`, `#EXTGRP`, `|Header=Value` URL suffixes,
 * catch-up inheritance/revocation, `seek_preview`, `radio`, and multi-group channels.
 */
object M3uParser {
    private const val DEFAULT_MAX_ISSUES = 500
    private val ATTR_REGEX = Regex("""([a-zA-Z0-9_-]+)\s*=\s*(?:"([^"]*)"|'([^']*)'|([^\s,]+))""")
    private val HLS_MASTER_TAGS = Regex("""(?m)^#EXT-X-(?:STREAM-INF|MEDIA|I-FRAME-STREAM-INF):""")
    private val HLS_MEDIA_TAGS = Regex("""(?m)^#EXT-X-(?:TARGETDURATION|MEDIA-SEQUENCE|ENDLIST)|^#EXTINF:\s*\d+(?:\.\d+)?\s*,\s*$""")
    private val DASH_MPD = Regex("""<MPD\b""", RegexOption.IGNORE_CASE)
    private val XMLTV_TAG = Regex("""<tv\b""", RegexOption.IGNORE_CASE)
    private val HTML_TAG = Regex("""<!DOCTYPE\s+html|<html\b""", RegexOption.IGNORE_CASE)
    private val SCHEME_REGEX = Regex("""^[a-zA-Z][a-zA-Z0-9+.-]*://""")
    private val json = Json { ignoreUnknownKeys = true; isLenient = true }

    fun detectFormat(sample: String): PlaylistFormatDetection {
        val hadBom = sample.startsWith("\uFEFF")
        val cleaned = if (hadBom) sample.substring(1) else sample
        val trimmed = cleaned.trimStart()
        if (trimmed.isEmpty()) {
            return PlaylistFormatDetection(PlaylistFormat.UNKNOWN, 0.0, "empty input", hadBom)
        }
        if (HTML_TAG.containsMatchIn(trimmed.take(512))) {
            return PlaylistFormatDetection(PlaylistFormat.HTML, 0.95, "HTML document", hadBom)
        }
        if (XMLTV_TAG.containsMatchIn(trimmed.take(512))) {
            return PlaylistFormatDetection(PlaylistFormat.XMLTV, 0.95, "XMLTV document", hadBom)
        }
        if (DASH_MPD.containsMatchIn(trimmed.take(1024))) {
            return PlaylistFormatDetection(PlaylistFormat.DASH, 0.95, "MPEG-DASH MPD", hadBom)
        }
        if (trimmed.startsWith("{") || trimmed.startsWith("[")) {
            return PlaylistFormatDetection(PlaylistFormat.JSON, 0.85, "JSON payload", hadBom)
        }
        if (HLS_MASTER_TAGS.containsMatchIn(trimmed)) {
            return PlaylistFormatDetection(PlaylistFormat.HLS_MASTER, 0.95, "HLS master playlist", hadBom)
        }
        if (trimmed.startsWith("#EXTM3U") && HLS_MEDIA_TAGS.containsMatchIn(trimmed) && !trimmed.contains("tvg-") && !trimmed.contains("group-title")) {
            return PlaylistFormatDetection(PlaylistFormat.HLS_MEDIA, 0.9, "HLS media playlist", hadBom)
        }
        if (trimmed.startsWith("#EXTM3U") || trimmed.contains("#EXTINF:")) {
            return PlaylistFormatDetection(PlaylistFormat.EXTENDED_M3U, 0.95, "Extended M3U", hadBom)
        }
        val firstNonComment = trimmed.lineSequence()
            .map { it.trim() }
            .firstOrNull { it.isNotEmpty() && !it.startsWith("#") }
        if (firstNonComment != null && SCHEME_REGEX.containsMatchIn(firstNonComment)) {
            return PlaylistFormatDetection(PlaylistFormat.SIMPLE_M3U, 0.7, "Plain URL list", hadBom)
        }
        return PlaylistFormatDetection(PlaylistFormat.UNKNOWN, 0.0, "unrecognized format", hadBom)
    }

    fun parse(
        input: String,
        sourceUrl: String = "",
        maxChannels: Int = 0,
        maxIssues: Int = DEFAULT_MAX_ISSUES,
    ): ParsedPlaylist = parse(StringReader(input), sourceUrl, maxChannels, maxIssues)

    fun parse(
        reader: Reader,
        sourceUrl: String = "",
        maxChannels: Int = 0,
        maxIssues: Int = DEFAULT_MAX_ISSUES,
        keepUrl: ((String) -> Boolean)? = null,
    ): ParsedPlaylist {
        val buffered = if (reader is BufferedReader) reader else BufferedReader(reader)
        // Buffer only the initial 32 KB sample for format detection, then stream the rest line-by-line.
        val preambleLines = mutableListOf<String>()
        val sampleBuilder = StringBuilder(4096)
        while (sampleBuilder.length < 32_768) {
            val next = buffered.readLine() ?: break
            sampleBuilder.append(next).append('\n')
            preambleLines.add(next)
        }

        val detection = detectFormat(sampleBuilder.toString())
        val issues = mutableListOf<PlaylistParseIssue>()
        fun addIssue(level: ParseIssueLevel, code: String, message: String, lineNo: Int) {
            if (issues.size < maxIssues) {
                issues.add(PlaylistParseIssue(level, code, message, lineNo))
            }
        }

        if (detection.format == PlaylistFormat.HLS_MASTER ||
            detection.format == PlaylistFormat.HLS_MEDIA ||
            detection.format == PlaylistFormat.DASH
        ) {
            if (sourceUrl.isNotBlank()) {
                val single = Channel(
                    name = nameFromUrl(sourceUrl),
                    group = UNCATEGORIZED_GROUP,
                    url = sourceUrl,
                )
                return ParsedPlaylist(
                    channels = listOf(single),
                    groups = listOf(UNCATEGORIZED_GROUP),
                    format = detection.format,
                    issues = issues,
                )
            }
            val kind = if (detection.format == PlaylistFormat.DASH) "dash" else "hls"
            addIssue(ParseIssueLevel.ERROR, "$kind-without-source", "${kind.uppercase()} input requires source URL", 1)
            return ParsedPlaylist(emptyList(), emptyList(), format = detection.format, issues = issues)
        }

        val headerAttributes = linkedMapOf<String, String>()
        val epgUrls = linkedSetOf<String>()
        var maxConnections: Int? = null
        var playlistName: String? = null
        var headerCatchup = ""
        var headerCatchupSource = ""
        var headerCatchupDays = 0
        var headerCatchupCorrection: Double? = null
        var catchupInheritActive = true
        var anyChannelInheritedCatchup = false

        val channels = mutableListOf<Channel>()
        val groupOrder = linkedSetOf<String>()

        var pendingExtInf: String? = null
        var pendingExtGrp: String? = null
        var pendingExtras: MutableMap<String, String>? = null
        var pendingHttpHeaders: MutableMap<String, String>? = null

        fun resetPending() {
            pendingExtInf = null
            pendingExtGrp = null
            pendingExtras = null
            pendingHttpHeaders = null
        }

        var index = 0
        var preambleCursor = 0
        while (true) {
            val rawLine = if (preambleCursor < preambleLines.size) {
                preambleLines[preambleCursor++]
            } else {
                buffered.readLine() ?: break
            }
            val lineNo = ++index
            val trimmed = (if (index == 1 && rawLine.startsWith("\uFEFF")) rawLine.substring(1) else rawLine).trim()
            if (trimmed.isEmpty()) continue

            when {
                trimmed.startsWith("#EXTM3U", ignoreCase = true) -> {
                    val attrs = parseAttributes(trimmed.substring(7))
                    headerAttributes.putAll(attrs)
                    for (epgKey in listOf("url-tvg", "x-tvg-url", "tvg-url")) {
                        attrs[epgKey]?.split(',')?.forEach { candidate ->
                            val clean = candidate.trim()
                            if (clean.isNotEmpty()) epgUrls.add(clean)
                        }
                    }
                    attrs["max-connections"]?.toIntOrNull()?.takeIf { it > 0 }?.let { maxConnections = it }
                    attrs["x-playlist-name"]?.takeIf { it.isNotBlank() }?.let { playlistName = it }
                    attrs["catchup"]?.takeIf { it.isNotBlank() }?.let { headerCatchup = it }
                    attrs["catchup-source"]?.takeIf { it.isNotBlank() }?.let { headerCatchupSource = it }
                    (attrs["catchup-days"] ?: attrs["tvg-rec"] ?: attrs["timeshift"])
                        ?.toIntOrNull()?.takeIf { it > 0 }?.let { headerCatchupDays = it }
                    attrs["catchup-correction"]?.toDoubleOrNull()?.let { headerCatchupCorrection = it }
                }

                trimmed.startsWith("#EXTINF:", ignoreCase = true) -> {
                    if (pendingExtInf != null) {
                        addIssue(ParseIssueLevel.WARNING, "orphan-extinf", "EXTINF without following stream URL", lineNo)
                    }
                    pendingExtInf = trimmed.substring(8)
                }

                trimmed.startsWith("#EXTGRP:", ignoreCase = true) -> {
                    pendingExtGrp = trimmed.substring(8).trim().ifEmpty { null }
                }

                trimmed.startsWith("#EXTVLCOPT:", ignoreCase = true) -> {
                    val body = trimmed.substring(11).trim()
                    val eq = body.indexOf('=')
                    if (eq > 0) {
                        val key = body.substring(0, eq).trim().lowercase()
                        val value = body.substring(eq + 1).trim()
                        if (key.isNotEmpty() && value.isNotEmpty()) {
                            val map = pendingExtras ?: linkedMapOf<String, String>().also { pendingExtras = it }
                            map[key] = value
                        }
                    }
                }

                trimmed.startsWith("#KODIPROP:", ignoreCase = true) -> {
                    val body = trimmed.substring(10).trim()
                    val eq = body.indexOf('=')
                    if (eq > 0) {
                        val key = body.substring(0, eq).trim().lowercase()
                        val value = body.substring(eq + 1).trim()
                        if (key.isNotEmpty() && value.isNotEmpty()) {
                            val map = pendingExtras ?: linkedMapOf<String, String>().also { pendingExtras = it }
                            map[key] = value
                        }
                    }
                }

                trimmed.startsWith("#EXTHTTP:", ignoreCase = true) -> {
                    val rawJson = trimmed.substring(9).trim()
                    runCatching {
                        val obj = json.parseToJsonElement(rawJson) as? JsonObject
                        obj?.forEach { (k, v) ->
                            val str = v.jsonPrimitive.content.trim()
                            if (k.isNotBlank() && str.isNotEmpty()) {
                                val headers = pendingHttpHeaders ?: linkedMapOf<String, String>().also { pendingHttpHeaders = it }
                                headers[k.trim()] = str
                            }
                        }
                    }.onFailure {
                        addIssue(ParseIssueLevel.WARNING, "invalid-exthttp", "Malformed #EXTHTTP JSON", lineNo)
                    }
                }

                trimmed.startsWith("#") -> {
                    // Other comments/directives ignored.
                }

                else -> {
                    if (maxChannels > 0 && channels.size >= maxChannels) break

                    val (rawStreamUrl, urlSuffix, suffixHeaders) = splitUrlHeaders(trimmed)
                    val resolvedUrl = resolveUrl(rawStreamUrl, sourceUrl)
                    // Dropped before the Channel exists, so a huge VOD-laden list stays cheap.
                    if (keepUrl != null && !keepUrl(resolvedUrl)) {
                        resetPending()
                        continue
                    }
                    val mergedHeaders = linkedMapOf<String, String>()
                    pendingHttpHeaders?.let { mergedHeaders.putAll(it) }
                    suffixHeaders.forEach { (k, v) -> mergedHeaders[k] = v }

                    val extInf = pendingExtInf
                    val channel = if (extInf != null) {
                        buildChannelFromExtInf(
                            extInf = extInf,
                            url = resolvedUrl,
                            urlSuffix = urlSuffix,
                            extGrp = pendingExtGrp,
                            extras = pendingExtras,
                            httpHeaders = mergedHeaders.takeIf { it.isNotEmpty() },
                            headerCatchup = headerCatchup,
                            headerCatchupSource = headerCatchupSource,
                            headerCatchupDays = headerCatchupDays,
                            headerCatchupCorrection = headerCatchupCorrection,
                            catchupInheritActive = catchupInheritActive,
                            onOwnCatchupDeclared = {
                                if (catchupInheritActive) {
                                    catchupInheritActive = false
                                    if (anyChannelInheritedCatchup) {
                                        for (i in channels.indices) {
                                            val prev = channels[i]
                                            if (prev.catchupInherited) {
                                                channels[i] = prev.copy(
                                                    catchup = "",
                                                    catchupSource = "",
                                                    catchupDays = 0,
                                                    catchupInherited = false,
                                                    catchupCorrection = null,
                                                )
                                            }
                                        }
                                        anyChannelInheritedCatchup = false
                                    }
                                }
                            },
                            onInheritedCatchup = { anyChannelInheritedCatchup = true },
                        )
                    } else {
                        Channel(
                            name = nameFromUrl(resolvedUrl),
                            group = pendingExtGrp ?: UNCATEGORIZED_GROUP,
                            url = resolvedUrl,
                            urlSuffix = urlSuffix,
                            extras = pendingExtras?.toMap(),
                            httpHeaders = mergedHeaders.takeIf { it.isNotEmpty() },
                        )
                    }

                    channels.add(channel)
                    groupOrder.add(channel.group)
                    channel.sourceGroups?.forEach { groupOrder.add(it) }
                    resetPending()
                }
            }
        }

        val epgList = epgUrls.toList()
        return ParsedPlaylist(
            channels = channels,
            groups = groupOrder.toList(),
            epgUrl = epgList.firstOrNull().orEmpty(),
            epgUrls = epgList,
            headerAttributes = headerAttributes,
            maxConnections = maxConnections,
            name = playlistName,
            format = detection.format,
            issues = issues,
        )
    }

    private fun buildChannelFromExtInf(
        extInf: String,
        url: String,
        urlSuffix: String?,
        extGrp: String?,
        extras: Map<String, String>?,
        httpHeaders: Map<String, String>?,
        headerCatchup: String,
        headerCatchupSource: String,
        headerCatchupDays: Int,
        headerCatchupCorrection: Double?,
        catchupInheritActive: Boolean,
        onOwnCatchupDeclared: () -> Unit,
        onInheritedCatchup: () -> Unit,
    ): Channel {
        val commaIndex = findDisplayNameComma(extInf)
        val attrPart = if (commaIndex >= 0) extInf.substring(0, commaIndex) else extInf
        val displayName = (if (commaIndex >= 0) extInf.substring(commaIndex + 1) else "").trim()
        val attrs = parseAttributes(attrPart)

        val name = displayName.ifEmpty {
            attrs["tvg-name"]?.trim().orEmpty().ifEmpty { nameFromUrl(url) }
        }
        val id = attrs["tvg-id"]?.trim().orEmpty()
        val logo = attrs["tvg-logo"]?.trim().orEmpty()

        val rawGroups = mutableListOf<String>()
        attrs["group-title"]?.split(';')?.forEach { part ->
            val g = part.trim()
            if (g.isNotEmpty() && g !in rawGroups) rawGroups.add(g)
        }
        if (!extGrp.isNullOrBlank() && extGrp !in rawGroups) {
            rawGroups.add(extGrp)
        }
        val primaryGroup = rawGroups.firstOrNull() ?: UNCATEGORIZED_GROUP

        val channelNumber = (attrs["tvg-chno"] ?: attrs["chno"] ?: attrs["channel-number"])
            ?.trim()?.toIntOrNull()?.takeIf { it > 0 }
        val tvgShift = (attrs["tvg-shift"] ?: attrs["timeshift"])?.trim()?.toDoubleOrNull()
        val radio = attrs["radio"]?.equals("true", ignoreCase = true) == true
        val seekPreview = attrs["seek_preview"]?.trim()?.takeIf { it.isNotEmpty() }

        val ownCatchup = attrs["catchup"]?.trim().orEmpty()
        val ownCatchupSource = attrs["catchup-source"]?.trim().orEmpty()
        val ownCatchupDays = (attrs["catchup-days"] ?: attrs["tvg-rec"])?.trim()?.toIntOrNull() ?: 0
        val ownCatchupCorrection = attrs["catchup-correction"]?.trim()?.toDoubleOrNull()
        val hasOwnCatchup = ownCatchup.isNotEmpty() || ownCatchupSource.isNotEmpty() || ownCatchupDays > 0

        var effectiveCatchup = ownCatchup
        var effectiveCatchupSource = ownCatchupSource
        var effectiveCatchupDays = ownCatchupDays
        var effectiveCorrection = ownCatchupCorrection
        var catchupDerived = false
        var catchupInherited = false

        if (hasOwnCatchup) {
            onOwnCatchupDeclared()
            if (effectiveCatchup.isEmpty() && effectiveCatchupSource.isEmpty() && effectiveCatchupDays > 0) {
                catchupDerived = true
            }
        } else if (catchupInheritActive && (headerCatchup.isNotEmpty() || headerCatchupSource.isNotEmpty() || headerCatchupDays > 0)) {
            effectiveCatchup = headerCatchup
            effectiveCatchupSource = headerCatchupSource
            effectiveCatchupDays = headerCatchupDays
            effectiveCorrection = headerCatchupCorrection
            catchupInherited = true
            onInheritedCatchup()
        }

        return Channel(
            id = id,
            name = name,
            logo = logo,
            group = primaryGroup,
            url = url,
            extras = extras?.takeIf { it.isNotEmpty() }?.toMap(),
            httpHeaders = httpHeaders,
            urlSuffix = urlSuffix,
            channelNumber = channelNumber,
            tvgShift = tvgShift,
            radio = radio,
            sourceGroups = rawGroups.takeIf { it.size > 1 },
            catchup = effectiveCatchup,
            catchupSource = effectiveCatchupSource,
            catchupDays = effectiveCatchupDays,
            catchupDerived = catchupDerived,
            catchupInherited = catchupInherited,
            catchupCorrection = effectiveCorrection,
            seekPreview = seekPreview,
        )
    }

    private fun parseAttributes(input: String): Map<String, String> {
        val result = linkedMapOf<String, String>()
        for (match in ATTR_REGEX.findAll(input)) {
            val key = match.groupValues[1].lowercase()
            val value = match.groupValues[2].ifEmpty {
                match.groupValues[3].ifEmpty { match.groupValues[4] }
            }
            result[key] = value
        }
        return result
    }

    private fun findDisplayNameComma(extInf: String): Int {
        var inDouble = false
        var inSingle = false
        for (i in extInf.indices) {
            when (extInf[i]) {
                '"' -> if (!inSingle) inDouble = !inDouble
                '\'' -> if (!inDouble) inSingle = !inSingle
                ',' -> if (!inDouble && !inSingle) return i
            }
        }
        return -1
    }

    private data class SplitUrlResult(
        val url: String,
        val suffix: String?,
        val headers: Map<String, String>,
    )

    private val KNOWN_PIPE_HEADERS = setOf(
        "user-agent",
        "http-user-agent",
        "referer",
        "referrer",
        "http-referrer",
        "cookie",
        "authorization",
        "origin",
        "accept",
        "host",
    )

    /**
     * Splits a trailing `|Name=value&...` HTTP header suffix off a stream URL only
     * when every `&`-delimited pair is `Name=value` and at least one names a known
     * HTTP header, preserving literal pipes inside URL query parameters.
     */
    private fun splitUrlHeaders(raw: String): SplitUrlResult {
        var searchFrom = 0
        while (true) {
            val pipeIndex = raw.indexOf('|', searchFrom)
            if (pipeIndex < 0) return SplitUrlResult(raw, null, emptyMap())
            val candidateSuffix = raw.substring(pipeIndex + 1).trim()
            if (candidateSuffix.isNotEmpty()) {
                val parsed = parsePipeHeaderSuffix(candidateSuffix)
                if (parsed != null) {
                    return SplitUrlResult(raw.substring(0, pipeIndex).trim(), candidateSuffix, parsed)
                }
            }
            searchFrom = pipeIndex + 1
        }
    }

    private fun parsePipeHeaderSuffix(suffix: String): Map<String, String>? {
        val headers = linkedMapOf<String, String>()
        var hasKnownHeader = false
        for (pair in suffix.split('&')) {
            val eq = pair.indexOf('=')
            if (eq <= 0) return null
            val rawName = pair.substring(0, eq).trim()
            val rawVal = pair.substring(eq + 1).trim()
            if (rawName.isEmpty() || rawName.any { it.isWhitespace() || it == '\r' || it == '\n' }) return null
            val lower = rawName.lowercase()
            if (lower in KNOWN_PIPE_HEADERS || lower.startsWith("x-")) {
                hasKnownHeader = true
            }
            val decodedVal = runCatching { URLDecoder.decode(rawVal, "UTF-8") }.getOrDefault(rawVal)
            if (decodedVal.contains('\r') || decodedVal.contains('\n')) continue
            val canonicalName = when (lower) {
                "user-agent", "http-user-agent" -> "User-Agent"
                "referer", "referrer", "http-referrer" -> "Referer"
                "cookie" -> "Cookie"
                "authorization" -> "Authorization"
                "origin" -> "Origin"
                else -> rawName
            }
            if (decodedVal.isNotEmpty()) {
                headers[canonicalName] = decodedVal
            }
        }
        return if (hasKnownHeader && headers.isNotEmpty()) headers else null
    }

    private fun resolveUrl(location: String, sourceUrl: String): String {
        if (SCHEME_REGEX.containsMatchIn(location) || sourceUrl.isBlank()) return location
        return runCatching { URI(sourceUrl).resolve(location).toString() }.getOrDefault(location)
    }

    private fun nameFromUrl(url: String): String {
        val clean = url.substringBefore('?').substringBefore('#').trimEnd('/')
        val segment = clean.substringAfterLast('/')
        return segment.ifEmpty { "Channel" }
    }
}
