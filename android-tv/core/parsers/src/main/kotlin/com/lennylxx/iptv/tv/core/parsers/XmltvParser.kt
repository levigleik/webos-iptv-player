package com.lennylxx.iptv.tv.core.parsers

import com.lennylxx.iptv.tv.core.model.EpgChannel
import com.lennylxx.iptv.tv.core.model.ParsedEpg
import com.lennylxx.iptv.tv.core.model.Programme
import org.xml.sax.Attributes
import org.xml.sax.InputSource
import org.xml.sax.helpers.DefaultHandler
import java.io.BufferedInputStream
import java.io.InputStream
import java.io.InputStreamReader
import java.io.Reader
import java.io.StringReader
import java.nio.charset.StandardCharsets
import java.util.Calendar
import java.util.GregorianCalendar
import java.util.TimeZone
import java.util.zip.GZIPInputStream
import javax.xml.parsers.SAXParserFactory

/**
 * Streaming XMLTV parser mirroring `src/parsers/xmltv-parser.ts`.
 * Uses SAXParserFactory (built into both JVM and Android API 1+) rather than StAX
 * (`javax.xml.stream` is absent on Android ART).
 * Auto-detects GZIP streams, parses channel aliases, programme metadata,
 * `catchup-id`, timezone offsets, and enforces the memory-safety programme cap.
 */
object XmltvParser {
    private const val DAY_MS = 24L * 60 * 60 * 1000
    private val UTC_TZ: TimeZone = TimeZone.getTimeZone("UTC")
    private val TIMESTAMP_REGEX = Regex(
        """^(\d{4})(\d{2})(\d{2})(\d{2})(\d{2})(\d{2})?(?:\s*([+-])(\d{2}):?(\d{2}))?""",
    )

    data class Options(
        val nowMs: Long = System.currentTimeMillis(),
        val channelIds: Set<String>? = null,
        val channelNamesLower: Set<String>? = null,
        val maxProgrammes: Int = Int.MAX_VALUE,
        val windowDaysBefore: Int = 7,
        val windowDaysAfter: Int = 7,
    )

    data class ParsedTimestamp(
        val epochMs: Long,
        val offsetMinutes: Int?,
    )

    fun parseTimestamp(raw: String?): ParsedTimestamp? {
        val text = raw?.trim().orEmpty()
        val m = TIMESTAMP_REGEX.find(text) ?: return null
        val year = m.groupValues[1].toInt()
        val month = m.groupValues[2].toInt().coerceIn(1, 12)
        val day = m.groupValues[3].toInt().coerceIn(1, 31)
        val hour = m.groupValues[4].toInt().coerceIn(0, 23)
        val minute = m.groupValues[5].toInt().coerceIn(0, 59)
        val second = m.groupValues[6].takeIf { it.isNotEmpty() }?.toInt()?.coerceIn(0, 59) ?: 0

        val sign = m.groupValues[7]
        val offsetMinutes = if (sign.isNotEmpty()) {
            val oh = m.groupValues[8].toInt()
            val om = m.groupValues[9].toInt()
            val total = oh * 60 + om
            if (sign == "-") -total else total
        } else {
            null
        }
        return runCatching {
            val cal = GregorianCalendar(UTC_TZ).apply {
                isLenient = true
                clear()
                set(year, month - 1, day, hour, minute, second)
                set(Calendar.MILLISECOND, 0)
            }
            val utcMs = cal.timeInMillis - (offsetMinutes ?: 0) * 60_000L
            ParsedTimestamp(utcMs, offsetMinutes)
        }.getOrNull()
    }

    fun parse(xml: String, options: Options = Options()): ParsedEpg =
        parse(StringReader(xml), options)

    fun parse(inputStream: InputStream, options: Options = Options()): ParsedEpg {
        val buffered = BufferedInputStream(inputStream)
        buffered.mark(2)
        val b0 = buffered.read()
        val b1 = buffered.read()
        buffered.reset()
        val decodedStream = if (b0 == 0x1f && b1 == 0x8b) GZIPInputStream(buffered) else buffered
        return InputStreamReader(decodedStream, StandardCharsets.UTF_8).use { reader ->
            parse(reader, options)
        }
    }

    fun parse(reader: Reader, options: Options = Options()): ParsedEpg {
        val minMs = options.nowMs - options.windowDaysBefore * DAY_MS
        val maxMs = options.nowMs + options.windowDaysAfter * DAY_MS
        val filtering = !options.channelIds.isNullOrEmpty() || !options.channelNamesLower.isNullOrEmpty()
        val acceptedIds = if (filtering) options.channelIds.orEmpty().toMutableSet() else null
        val acceptedIdsLower = if (filtering) options.channelIds.orEmpty().map { it.lowercase() }.toMutableSet() else null

        val channels = linkedMapOf<String, EpgChannel>()
        val programmes = linkedMapOf<String, MutableList<Programme>>()
        var sourceName: String? = null
        var tzOffsetMinutes: Int? = null
        var retainedCount = 0

        val handler = object : DefaultHandler() {
            private var inChannel = false
            private var curChanId = ""
            private val curDisplayNames = mutableListOf<String>()
            private var curChanIcon = ""

            private var inProgramme = false
            private var progChanId = ""
            private var progStartMs = 0L
            private var progStopMs = 0L
            private var progCatchupId: String? = null
            private var progTitle = ""
            private var progDesc = ""
            private var progCategory = ""
            private var progIcon = ""

            private var activeTag = ""
            private val textBuf = StringBuilder()

            override fun startElement(uri: String?, localName: String?, qName: String?, attributes: Attributes) {
                val local = (localName?.takeIf { it.isNotEmpty() } ?: qName.orEmpty())
                    .substringAfterLast(':')
                    .lowercase()
                activeTag = local
                textBuf.setLength(0)

                when (local) {
                    "tv" -> {
                        sourceName = attributes.getValue("source-info-name")
                            ?: attributes.getValue("generator-info-name")
                    }
                    "channel" -> {
                        inChannel = true
                        curChanId = attributes.getValue("id")?.trim().orEmpty()
                        curDisplayNames.clear()
                        curChanIcon = ""
                    }
                    "programme" -> {
                        inProgramme = true
                        progChanId = attributes.getValue("channel")?.trim().orEmpty()
                        val startParsed = parseTimestamp(attributes.getValue("start"))
                        val stopParsed = parseTimestamp(attributes.getValue("stop"))
                        if (tzOffsetMinutes == null && startParsed?.offsetMinutes != null) {
                            tzOffsetMinutes = startParsed.offsetMinutes
                        }
                        progStartMs = startParsed?.epochMs ?: 0L
                        progStopMs = stopParsed?.epochMs ?: (if (progStartMs > 0L) progStartMs + 3_600_000L else 0L)
                        progCatchupId = attributes.getValue("catchup-id")?.trim()?.takeIf { it.isNotEmpty() }
                        progTitle = ""
                        progDesc = ""
                        progCategory = ""
                        progIcon = ""
                    }
                    "icon" -> {
                        val src = attributes.getValue("src")?.trim().orEmpty()
                        if (src.isNotEmpty()) {
                            if (inChannel && curChanIcon.isEmpty()) curChanIcon = src
                            if (inProgramme && progIcon.isEmpty()) progIcon = src
                        }
                    }
                }
            }

            override fun characters(ch: CharArray, start: Int, length: Int) {
                if ((inChannel && activeTag == "display-name") ||
                    (inProgramme && (activeTag == "title" || activeTag == "desc" || activeTag == "category"))
                ) {
                    textBuf.append(ch, start, length)
                }
            }

            override fun endElement(uri: String?, localName: String?, qName: String?) {
                val local = (localName?.takeIf { it.isNotEmpty() } ?: qName.orEmpty())
                    .substringAfterLast(':')
                    .lowercase()
                val text = textBuf.toString().trim()
                textBuf.setLength(0)

                if (text.isNotEmpty()) {
                    if (inChannel && local == "display-name") {
                        if (curDisplayNames.size < 4 && text !in curDisplayNames) {
                            curDisplayNames.add(text)
                        }
                    } else if (inProgramme) {
                        when (local) {
                            "title" -> if (progTitle.isEmpty()) progTitle = text
                            "desc" -> if (progDesc.isEmpty()) progDesc = text
                            "category" -> if (progCategory.isEmpty()) progCategory = text
                        }
                    }
                }

                if (local == "channel" && inChannel) {
                    if (curChanId.isNotEmpty()) {
                        val primaryName = curDisplayNames.firstOrNull() ?: curChanId
                        val aliases = if (curDisplayNames.size > 1) curDisplayNames.drop(1) else emptyList()
                        if (acceptedIds != null && options.channelNamesLower != null) {
                            val matchedByName = curDisplayNames.any { it.lowercase() in options.channelNamesLower }
                            if (matchedByName) {
                                acceptedIds.add(curChanId)
                                acceptedIdsLower?.add(curChanId.lowercase())
                            }
                        }
                        channels[curChanId] = EpgChannel(
                            name = primaryName,
                            icon = curChanIcon,
                            aliases = aliases,
                        )
                    }
                    inChannel = false
                } else if (local == "programme" && inProgramme) {
                    val channelAllowed = acceptedIds == null ||
                        progChanId in acceptedIds ||
                        (acceptedIdsLower != null && progChanId.lowercase() in acceptedIdsLower)
                    if (channelAllowed &&
                        progChanId.isNotEmpty() &&
                        progStartMs > 0L &&
                        progStopMs > progStartMs &&
                        progStopMs >= minMs &&
                        progStartMs <= maxMs &&
                        retainedCount < options.maxProgrammes
                    ) {
                        val list = programmes.getOrPut(progChanId) { mutableListOf() }
                        list.add(
                            Programme(
                                startMs = progStartMs,
                                stopMs = progStopMs,
                                title = progTitle.ifEmpty { "Untitled" },
                                description = progDesc,
                                category = progCategory,
                                icon = progIcon,
                                catchupId = progCatchupId,
                            ),
                        )
                        retainedCount += 1
                    }
                    inProgramme = false
                }
                activeTag = ""
            }
        }

        val factory = SAXParserFactory.newInstance().apply {
            isNamespaceAware = false
            runCatching { setFeature("http://xml.org/sax/features/external-general-entities", false) }
            runCatching { setFeature("http://xml.org/sax/features/external-parameter-entities", false) }
            runCatching { setFeature("http://apache.org/xml/features/disallow-doctype-decl", false) }
            runCatching { setFeature("http://apache.org/xml/features/nonvalidating/load-external-dtd", false) }
        }
        runCatching {
            factory.newSAXParser().parse(InputSource(reader), handler)
        }

        programmes.values.forEach { list -> list.sortBy { it.startMs } }

        return ParsedEpg(
            channels = channels,
            programmes = programmes,
            channelCatalogComplete = true,
            sourceName = sourceName,
            tzOffsetMinutes = tzOffsetMinutes,
        )
    }
}
