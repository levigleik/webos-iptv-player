package com.lennylxx.iptv.tv.core.parsers

import java.io.ByteArrayInputStream
import java.nio.charset.Charset
import java.nio.charset.StandardCharsets
import java.util.zip.GZIPInputStream
import java.util.zip.ZipInputStream

data class SubtitleCue(
    val startMs: Long,
    val endMs: Long,
    val text: String,
    val alignment: Int = 2, // ASS numpad alignment 1..9 (default bottom-center = 2)
    val layer: Int = 0,
    val primaryColorArgb: Int = 0xFFFFFFFF.toInt(),
    val outlineColorArgb: Int = 0xFF000000.toInt(),
    val backColorArgb: Int = 0x80000000.toInt(),
    val fontSizeSp: Float = 0f,
    val bold: Boolean = false,
    val italic: Boolean = false,
    val underline: Boolean = false,
    val strikeOut: Boolean = false,
    val outlinePx: Float = 2f,
    val shadowPx: Float = 1f,
    val marginL: Int = 0,
    val marginR: Int = 0,
    val marginV: Int = 0,
    val posX: Float? = null,
    val posY: Float? = null,
    val playResX: Int = 0,
    val playResY: Int = 0,
)

data class AssStyle(
    val name: String,
    val fontName: String = "Sans",
    val fontSize: Float = 24f,
    val primaryColorArgb: Int = 0xFFFFFFFF.toInt(),
    val outlineColorArgb: Int = 0xFF000000.toInt(),
    val backColorArgb: Int = 0x80000000.toInt(),
    val bold: Boolean = false,
    val italic: Boolean = false,
    val underline: Boolean = false,
    val strikeOut: Boolean = false,
    val outline: Float = 2f,
    val shadow: Float = 1f,
    val alignment: Int = 2,
    val marginL: Int = 10,
    val marginR: Int = 10,
    val marginV: Int = 10,
)

data class AssDocument(
    val playResX: Int,
    val playResY: Int,
    val styles: Map<String, AssStyle>,
    val cues: List<SubtitleCue>,
)

/**
 * Decodes subtitle bytes with UTF-8 / UTF-16 BOM detection and Windows-1252 fallback
 * mirroring `src/utils/subtitle-decode.ts`.
 */
object SubtitleDecoder {
    fun decode(bytes: ByteArray): String {
        if (bytes.size >= 3 &&
            bytes[0] == 0xEF.toByte() &&
            bytes[1] == 0xBB.toByte() &&
            bytes[2] == 0xBF.toByte()
        ) {
            return String(bytes, 3, bytes.size - 3, StandardCharsets.UTF_8)
        }
        if (bytes.size >= 2) {
            if (bytes[0] == 0xFF.toByte() && bytes[1] == 0xFE.toByte()) {
                return String(bytes, 2, bytes.size - 2, StandardCharsets.UTF_16LE)
            }
            if (bytes[0] == 0xFE.toByte() && bytes[1] == 0xFF.toByte()) {
                return String(bytes, 2, bytes.size - 2, StandardCharsets.UTF_16BE)
            }
        }
        val utf8 = String(bytes, StandardCharsets.UTF_8)
        // If invalid UTF-8 sequences produced U+FFFD replacement chars, fall back to Windows-1252.
        if (!utf8.contains('\uFFFD')) return utf8
        val cp1252 = runCatching { Charset.forName("windows-1252") }.getOrDefault(StandardCharsets.ISO_8859_1)
        return String(bytes, cp1252)
    }
}

/**
 * Extracts subtitle files from `.zip` archives (SubDL/Assrt) and decompresses `.gz` payloads.
 */
object ArchiveExtractor {
    private val SUBTITLE_EXTS = setOf("srt", "vtt", "ass", "ssa")

    data class ExtractedSubtitle(
        val fileName: String,
        val bytes: ByteArray,
    )

    fun isZip(bytes: ByteArray): Boolean =
        bytes.size >= 4 &&
            bytes[0] == 0x50.toByte() &&
            bytes[1] == 0x4B.toByte() &&
            (bytes[2] == 0x03.toByte() || bytes[2] == 0x05.toByte() || bytes[2] == 0x07.toByte())

    fun isGzip(bytes: ByteArray): Boolean =
        bytes.size >= 2 &&
            bytes[0] == 0x1F.toByte() &&
            bytes[1] == 0x8B.toByte()

    fun extractFirstSubtitleFromZip(zipBytes: ByteArray): ExtractedSubtitle? {
        if (!isZip(zipBytes)) return null
        return runCatching {
            ZipInputStream(ByteArrayInputStream(zipBytes)).use { zis ->
                var entry = zis.nextEntry
                while (entry != null) {
                    if (!entry.isDirectory) {
                        val ext = entry.name.substringAfterLast('.', "").lowercase()
                        if (ext in SUBTITLE_EXTS) {
                            return@use ExtractedSubtitle(entry.name, zis.readBytes())
                        }
                    }
                    entry = zis.nextEntry
                }
                null
            }
        }.getOrNull()
    }

    fun gunzip(bytes: ByteArray): ByteArray =
        GZIPInputStream(ByteArrayInputStream(bytes)).use { it.readBytes() }
}

/**
 * SRT, WebVTT, and full-styled ASS/SSA cue parsers with live offset shifting.
 */
object SubtitleParsers {
    private val SRT_TIMING = Regex("""(\d{1,2}):(\d{2}):(\d{2})[,.](\d{1,3})\s*-->\s*(\d{1,2}):(\d{2}):(\d{2})[,.](\d{1,3})""")
    private val VTT_TIMING = Regex("""(?:(\d{1,2}):)?(\d{2}):(\d{2})\.(\d{1,3})\s*-->\s*(?:(\d{1,2}):)?(\d{2}):(\d{2})\.(\d{1,3})""")
    private val HTML_TAGS = Regex("""<[^>]+>""")
    private val ASS_OVERRIDE_BLOCK = Regex("""\{([^}]*)\}""")
    private val ASS_POS = Regex("""\\pos\(\s*([-+]?\d+(?:\.\d+)?)\s*,\s*([-+]?\d+(?:\.\d+)?)\s*\)""")
    private val ASS_AN = Regex("""\\an([1-9])""")
    private val ASS_A_LEGACY = Regex("""\\a(\d{1,2})\b""")
    private val ASS_COLOR = Regex("""\\(?:1?c)&H([0-9A-Fa-f]{6,8})&?""")
    private val ASS_OUTLINE_COLOR = Regex("""\\3c&H([0-9A-Fa-f]{6,8})&?""")
    private val ASS_ALPHA = Regex("""\\(?:1a|alpha)&H([0-9A-Fa-f]{2})&?""")
    private val ASS_FS = Regex("""\\fs(\d+(?:\.\d+)?)""")
    private val ASS_BOLD = Regex("""\\b([01])""")
    private val ASS_ITALIC = Regex("""\\i([01])""")
    private val ASS_UNDERLINE = Regex("""\\u([01])""")
    private val ASS_STRIKE = Regex("""\\s([01])""")
    private val ASS_DRAWING = Regex("""\\p([1-9]\d*)""")

    private val BLANK_LINE_SPLIT = Regex("""\n[ \t]*\n+""")

    fun parseSrt(input: String): List<SubtitleCue> {
        val cues = mutableListOf<SubtitleCue>()
        val normalized = input.removePrefix("\uFEFF").replace("\r\n", "\n").replace('\r', '\n')
        for (block in normalized.split(BLANK_LINE_SPLIT)) {
            val lines = block.lines().map { it.trimEnd() }.filter { it.isNotBlank() }
            if (lines.isEmpty()) continue
            val timingIdx = lines.indexOfFirst { SRT_TIMING.containsMatchIn(it) }
            if (timingIdx < 0) continue
            val m = SRT_TIMING.find(lines[timingIdx]) ?: continue
            val start = toMs(m.groupValues[1], m.groupValues[2], m.groupValues[3], m.groupValues[4])
            val end = toMs(m.groupValues[5], m.groupValues[6], m.groupValues[7], m.groupValues[8])
            val rawText = lines.drop(timingIdx + 1).joinToString("\n")
            val italic = rawText.contains("<i>", ignoreCase = true)
            val bold = rawText.contains("<b>", ignoreCase = true)
            val alignment = ASS_AN.find(rawText)?.groupValues?.get(1)?.toIntOrNull() ?: 2
            val text = rawText
                .replace(ASS_OVERRIDE_BLOCK, "")
                .replace(HTML_TAGS, "")
                .trim()
            if (text.isNotEmpty() && end > start) {
                cues.add(SubtitleCue(start, end, text, alignment = alignment, bold = bold, italic = italic))
            }
        }
        return cues.sortedBy { it.startMs }
    }

    fun parseWebVtt(input: String): List<SubtitleCue> {
        val cues = mutableListOf<SubtitleCue>()
        val normalized = input.removePrefix("\uFEFF").replace("\r\n", "\n").replace('\r', '\n')
        for (block in normalized.split(BLANK_LINE_SPLIT)) {
            val lines = block.lines().map { it.trimEnd() }.filter { it.isNotBlank() }
            if (lines.isEmpty() || lines.first().startsWith("WEBVTT") || lines.first().startsWith("NOTE")) continue
            val timingIdx = lines.indexOfFirst { VTT_TIMING.containsMatchIn(it) }
            if (timingIdx < 0) continue
            val m = VTT_TIMING.find(lines[timingIdx]) ?: continue
            val start = toMs(m.groupValues[1].ifEmpty { "0" }, m.groupValues[2], m.groupValues[3], m.groupValues[4])
            val end = toMs(m.groupValues[5].ifEmpty { "0" }, m.groupValues[6], m.groupValues[7], m.groupValues[8])
            val rawText = lines.drop(timingIdx + 1).joinToString("\n")
            val italic = rawText.contains("<i>", ignoreCase = true)
            val bold = rawText.contains("<b>", ignoreCase = true)
            val text = rawText.replace(HTML_TAGS, "").trim()
            if (text.isNotEmpty() && end > start) {
                cues.add(SubtitleCue(start, end, text, bold = bold, italic = italic))
            }
        }
        return cues.sortedBy { it.startMs }
    }

    fun parseAss(input: String): List<SubtitleCue> = parseAssDocument(input).cues

    /**
     * Parses a complete ASS/SSA script preserving PlayResX/PlayResY, `[V4+ Styles]` / `[V4 Styles]`,
     * and inline override tags (`\an`, `\pos`, `\c`, `\1c`, `\3c`, `\alpha`, `\b`, `\i`, `\u`, `\s`, `\fs`).
     * Drops vector drawing commands (`\p1..`) cleanly so raw path coordinates never leak onto screen.
     */
    fun parseAssDocument(input: String): AssDocument {
        val normalized = input.removePrefix("\uFEFF").replace("\r\n", "\n").replace('\r', '\n')
        var section = ""
        var playResX = 384
        var playResY = 288
        var styleCols: List<String> = emptyList()
        val styles = linkedMapOf<String, AssStyle>()
        var eventCols: List<String> = listOf("layer", "start", "end", "style", "name", "marginl", "marginr", "marginv", "effect", "text")
        val cues = mutableListOf<SubtitleCue>()

        for (rawLine in normalized.lines()) {
            val line = rawLine.trim()
            if (line.isEmpty() || line.startsWith(";")) continue
            if (line.startsWith("[") && line.endsWith("]")) {
                section = line.substring(1, line.length - 1).trim().lowercase()
                continue
            }
            when (section) {
                "script info" -> {
                    val colon = line.indexOf(':')
                    if (colon > 0) {
                        val key = line.substring(0, colon).trim().lowercase()
                        val value = line.substring(colon + 1).trim()
                        when (key) {
                            "playresx" -> value.toIntOrNull()?.takeIf { it > 0 }?.let { playResX = it }
                            "playresy" -> value.toIntOrNull()?.takeIf { it > 0 }?.let { playResY = it }
                        }
                    }
                }
                "v4+ styles", "v4 styles" -> {
                    if (line.startsWith("Format:", ignoreCase = true)) {
                        styleCols = line.substring(7).split(',').map { it.trim().lowercase() }
                    } else if (line.startsWith("Style:", ignoreCase = true) && styleCols.isNotEmpty()) {
                        val parts = line.substring(6).split(',', limit = styleCols.size).map { it.trim() }
                        fun col(name: String): String? {
                            val idx = styleCols.indexOf(name)
                            return if (idx in parts.indices) parts[idx] else null
                        }
                        val name = col("name")?.takeIf { it.isNotEmpty() } ?: continue
                        val rawAlign = col("alignment")?.toIntOrNull() ?: 2
                        val alignment = if (section == "v4 styles") legacyAlignmentToNumpad(rawAlign) else rawAlign.coerceIn(1, 9)
                        val style = AssStyle(
                            name = name,
                            fontName = col("fontname").orEmpty().ifEmpty { "Sans" },
                            fontSize = col("fontsize")?.toFloatOrNull()?.takeIf { it > 0f } ?: 24f,
                            primaryColorArgb = parseAssColor(col("primarycolour")) ?: 0xFFFFFFFF.toInt(),
                            outlineColorArgb = parseAssColor(col("outlinecolour")) ?: 0xFF000000.toInt(),
                            backColorArgb = parseAssColor(col("backcolour")) ?: 0x80000000.toInt(),
                            bold = (col("bold")?.toIntOrNull() ?: 0) != 0,
                            italic = (col("italic")?.toIntOrNull() ?: 0) != 0,
                            underline = (col("underline")?.toIntOrNull() ?: 0) != 0,
                            strikeOut = (col("strikeout")?.toIntOrNull() ?: 0) != 0,
                            outline = col("outline")?.toFloatOrNull() ?: 2f,
                            shadow = col("shadow")?.toFloatOrNull() ?: 1f,
                            alignment = alignment,
                            marginL = col("marginl")?.toIntOrNull() ?: 10,
                            marginR = col("marginr")?.toIntOrNull() ?: 10,
                            marginV = col("marginv")?.toIntOrNull() ?: 10,
                        )
                        styles[name.lowercase()] = style
                    }
                }
                "events" -> {
                    if (line.startsWith("Format:", ignoreCase = true)) {
                        eventCols = line.substring(7).split(',').map { it.trim().lowercase() }
                    } else if (line.startsWith("Dialogue:", ignoreCase = true)) {
                        val textCol = eventCols.indexOf("text").takeIf { it >= 0 } ?: 9
                        val parts = line.substring(9).trim().split(',', limit = textCol + 1)
                        if (parts.size <= textCol) continue
                        fun ecol(name: String, fallbackIdx: Int): String {
                            val idx = eventCols.indexOf(name).takeIf { it >= 0 } ?: fallbackIdx
                            return parts.getOrNull(idx)?.trim().orEmpty()
                        }
                        val start = parseAssTime(ecol("start", 1)) ?: continue
                        val end = parseAssTime(ecol("end", 2)) ?: continue
                        if (end <= start) continue
                        val layer = ecol("layer", 0).toIntOrNull() ?: 0
                        val styleName = ecol("style", 3).lowercase()
                        val style = styles[styleName] ?: styles["default"] ?: AssStyle("Default")
                        val marginL = ecol("marginl", 5).toIntOrNull()?.takeIf { it > 0 } ?: style.marginL
                        val marginR = ecol("marginr", 6).toIntOrNull()?.takeIf { it > 0 } ?: style.marginR
                        val marginV = ecol("marginv", 7).toIntOrNull()?.takeIf { it > 0 } ?: style.marginV
                        val rawText = parts[textCol]

                        // Skip ASS vector drawings (\p1, \p2, ...)
                        if (ASS_DRAWING.containsMatchIn(rawText)) continue

                        var alignment = style.alignment
                        var primaryColor = style.primaryColorArgb
                        var outlineColor = style.outlineColorArgb
                        var fontSize = style.fontSize
                        var bold = style.bold
                        var italic = style.italic
                        var underline = style.underline
                        var strikeOut = style.strikeOut
                        var posX: Float? = null
                        var posY: Float? = null

                        for (blockMatch in ASS_OVERRIDE_BLOCK.findAll(rawText)) {
                            val tags = blockMatch.groupValues[1]
                            ASS_AN.find(tags)?.groupValues?.get(1)?.toIntOrNull()?.let { alignment = it }
                            ASS_A_LEGACY.find(tags)?.groupValues?.get(1)?.toIntOrNull()?.let { alignment = legacyAlignmentToNumpad(it) }
                            ASS_POS.find(tags)?.let { pm ->
                                posX = pm.groupValues[1].toFloatOrNull()
                                posY = pm.groupValues[2].toFloatOrNull()
                            }
                            ASS_COLOR.find(tags)?.groupValues?.get(1)?.let { hex ->
                                parseAssColor("&H$hex&")?.let { parsedColor ->
                                    // Preserve existing alpha if 6-digit BGR override
                                    val alpha = if (hex.length == 6) (primaryColor ushr 24) and 0xFF else (parsedColor ushr 24) and 0xFF
                                    primaryColor = (alpha shl 24) or (parsedColor and 0x00FFFFFF)
                                }
                            }
                            ASS_OUTLINE_COLOR.find(tags)?.groupValues?.get(1)?.let { hex ->
                                parseAssColor("&H$hex&")?.let { outlineColor = it }
                            }
                            ASS_ALPHA.find(tags)?.groupValues?.get(1)?.toIntOrNull(16)?.let { assAlpha ->
                                val androidAlpha = (255 - assAlpha).coerceIn(0, 255)
                                primaryColor = (androidAlpha shl 24) or (primaryColor and 0x00FFFFFF)
                            }
                            ASS_FS.find(tags)?.groupValues?.get(1)?.toFloatOrNull()?.takeIf { it > 0f }?.let { fontSize = it }
                            ASS_BOLD.find(tags)?.groupValues?.get(1)?.let { bold = it == "1" }
                            ASS_ITALIC.find(tags)?.groupValues?.get(1)?.let { italic = it == "1" }
                            ASS_UNDERLINE.find(tags)?.groupValues?.get(1)?.let { underline = it == "1" }
                            ASS_STRIKE.find(tags)?.groupValues?.get(1)?.let { strikeOut = it == "1" }
                        }

                        val cleanText = rawText
                            .replace(ASS_OVERRIDE_BLOCK, "")
                            .replace("\\N", "\n")
                            .replace("\\n", "\n")
                            .replace("\\h", " ")
                            .trim()

                        if (cleanText.isNotEmpty()) {
                            cues.add(
                                SubtitleCue(
                                    startMs = start,
                                    endMs = end,
                                    text = cleanText,
                                    alignment = alignment,
                                    layer = layer,
                                    primaryColorArgb = primaryColor,
                                    outlineColorArgb = outlineColor,
                                    backColorArgb = style.backColorArgb,
                                    fontSizeSp = fontSize,
                                    bold = bold,
                                    italic = italic,
                                    underline = underline,
                                    strikeOut = strikeOut,
                                    outlinePx = style.outline,
                                    shadowPx = style.shadow,
                                    marginL = marginL,
                                    marginR = marginR,
                                    marginV = marginV,
                                    posX = posX,
                                    posY = posY,
                                    playResX = playResX,
                                    playResY = playResY,
                                ),
                            )
                        }
                    }
                }
            }
        }
        return AssDocument(
            playResX = playResX,
            playResY = playResY,
            styles = styles,
            cues = cues.sortedWith(compareBy<SubtitleCue>({ it.startMs }, { it.layer })),
        )
    }

    /**
     * Parses ASS `&HAABBGGRR` or `&HBBGGRR&` (or decimal SSA color) into standard Android ARGB int.
     * Note: ASS alpha 0x00 is opaque and 0xFF is fully transparent (inverted from Android).
     */
    fun parseAssColor(raw: String?): Int? {
        val text = raw?.trim()?.trimEnd('&') ?: return null
        if (text.isEmpty()) return null
        val hex = when {
            text.startsWith("&H", ignoreCase = true) -> text.substring(2)
            text.startsWith("H", ignoreCase = true) -> text.substring(1)
            else -> {
                val dec = text.toLongOrNull() ?: return null
                dec.toString(16).padStart(6, '0')
            }
        }
        val clean = hex.padStart(6, '0').takeLast(8)
        val value = clean.toLongOrNull(16) ?: return null
        val r = (value and 0xFF).toInt()
        val g = ((value ushr 8) and 0xFF).toInt()
        val b = ((value ushr 16) and 0xFF).toInt()
        val assAlpha = if (clean.length == 8) ((value ushr 24) and 0xFF).toInt() else 0
        val alpha = (255 - assAlpha).coerceIn(0, 255)
        return (alpha shl 24) or (r shl 16) or (g shl 8) or b
    }

    private fun legacyAlignmentToNumpad(legacy: Int): Int = when (legacy) {
        1 -> 1
        2 -> 2
        3 -> 3
        5 -> 7
        6 -> 8
        7 -> 9
        9 -> 4
        10 -> 5
        11 -> 6
        else -> 2
    }

    fun shiftOffset(cues: List<SubtitleCue>, offsetMs: Long): List<SubtitleCue> {
        if (offsetMs == 0L) return cues
        return cues.mapNotNull { cue ->
            val start = (cue.startMs + offsetMs).coerceAtLeast(0L)
            val end = (cue.endMs + offsetMs).coerceAtLeast(0L)
            if (end > start) cue.copy(startMs = start, endMs = end) else null
        }
    }

    fun activeCuesAt(cues: List<SubtitleCue>, positionMs: Long, offsetMs: Long = 0L): List<SubtitleCue> {
        if (cues.isEmpty()) return emptyList()
        // Positive offset delays subtitles (cue displays later); equivalent to checking cue time at position - offset.
        val mediaTime = positionMs - offsetMs
        if (mediaTime < 0L) return emptyList()
        return cues.filter { mediaTime in it.startMs until it.endMs }
    }

    private fun parseAssTime(raw: String): Long? {
        val parts = raw.split(':')
        if (parts.size != 3) return null
        val h = parts[0].toLongOrNull() ?: return null
        val m = parts[1].toLongOrNull() ?: return null
        val secParts = parts[2].split('.')
        val s = secParts[0].toLongOrNull() ?: return null
        val cs = secParts.getOrNull(1)?.padEnd(2, '0')?.take(2)?.toLongOrNull() ?: 0L
        return ((h * 3600 + m * 60 + s) * 1000L) + cs * 10L
    }

    private fun toMs(h: String, m: String, s: String, ms: String): Long {
        val millis = ms.padEnd(3, '0').take(3).toLong()
        return ((h.toLong() * 3600 + m.toLong() * 60 + s.toLong()) * 1000L) + millis
    }
}
