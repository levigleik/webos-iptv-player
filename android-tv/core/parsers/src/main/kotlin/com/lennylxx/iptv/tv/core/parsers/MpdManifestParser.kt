package com.lennylxx.iptv.tv.core.parsers

import org.xml.sax.Attributes
import org.xml.sax.InputSource
import org.xml.sax.helpers.DefaultHandler
import java.io.StringReader
import javax.xml.parsers.SAXParserFactory

data class MpdTrackMeta(
    val language: String,
    val label: String,
    val role: String,
    val mimeType: String,
)

data class MpdImageTrack(
    val mediaTemplate: String,
    val timescale: Long,
    val duration: Long,
    val startNumber: Int,
    val tileCols: Int,
    val tileRows: Int,
    val width: Int,
    val height: Int,
)

data class ParsedMpd(
    val isDynamic: Boolean,
    val timeShiftBufferDepthSecs: Double?,
    val drmSchemeIds: Set<String>,
    val audioTracks: List<MpdTrackMeta>,
    val subtitleTracks: List<MpdTrackMeta>,
    val imageTrack: MpdImageTrack? = null,
)

/**
 * Lightweight MPEG-DASH MPD manifest parser mirroring `src/parsers/mpd-manifest.ts`.
 * Uses SAXParserFactory so it runs identically on pure JVM and Android API 24+.
 */
object MpdManifestParser {
    const val WIDEVINE_SCHEME = "urn:uuid:edef8ba9-79d6-4ace-a3c8-27dcd51d21ed"
    const val PLAYREADY_SCHEME = "urn:uuid:9a04f079-9840-4286-ab92-e65be0885f95"
    const val CLEARKEY_SCHEME = "urn:uuid:e2719d58-a985-b3c9-781a-b030af78d30e"

    private val ISO_DURATION = Regex("""PT(?:(\d+)H)?(?:(\d+)M)?(?:(\d+(?:\.\d+)?)S)?""")
    private val TILE_DIM = Regex("""^(\d+)x(\d+)$""", RegexOption.IGNORE_CASE)

    fun parseIsoDurationSecs(raw: String?): Double? {
        if (raw.isNullOrBlank()) return null
        val match = ISO_DURATION.find(raw.trim()) ?: return null
        val h = match.groupValues[1].toDoubleOrNull() ?: 0.0
        val m = match.groupValues[2].toDoubleOrNull() ?: 0.0
        val s = match.groupValues[3].toDoubleOrNull() ?: 0.0
        val total = h * 3600.0 + m * 60.0 + s
        return total.takeIf { it > 0.0 }
    }

    fun parse(xmlText: String): ParsedMpd {
        var isDynamic = false
        var timeShiftDepth: Double? = null
        val drmSchemes = linkedSetOf<String>()
        val audioTracks = mutableListOf<MpdTrackMeta>()
        val subtitleTracks = mutableListOf<MpdTrackMeta>()
        var imageTrack: MpdImageTrack? = null

        val handler = object : DefaultHandler() {
            private var inAdaptationSet = false
            private var curContentType = ""
            private var curMimeType = ""
            private var curLang = ""
            private var curLabel = ""
            private var curRole = ""
            private var inLabel = false
            private val labelBuf = StringBuilder()

            // Image track state (DASH thumbnail AdaptationSet)
            private var imgMediaTemplate = ""
            private var imgTimescale = 1L
            private var imgDuration = 0L
            private var imgStartNumber = 1
            private var imgTileCols = 1
            private var imgTileRows = 1
            private var imgWidth = 0
            private var imgHeight = 0

            override fun startElement(uri: String?, localName: String?, qName: String?, attributes: Attributes) {
                val local = (localName?.takeIf { it.isNotEmpty() } ?: qName.orEmpty())
                    .substringAfterLast(':')
                    .lowercase()
                when (local) {
                    "mpd" -> {
                        isDynamic = attributes.getValue("type")
                            ?.equals("dynamic", ignoreCase = true) == true
                        timeShiftDepth = parseIsoDurationSecs(attributes.getValue("timeShiftBufferDepth"))
                    }
                    "contentprotection" -> {
                        attributes.getValue("schemeIdUri")?.trim()?.lowercase()
                            ?.takeIf { it.isNotEmpty() }
                            ?.let { drmSchemes.add(it) }
                    }
                    "adaptationset" -> {
                        inAdaptationSet = true
                        curContentType = attributes.getValue("contentType")?.lowercase().orEmpty()
                        curMimeType = attributes.getValue("mimeType")?.lowercase().orEmpty()
                        curLang = attributes.getValue("lang").orEmpty()
                        curLabel = ""
                        curRole = ""
                        imgMediaTemplate = ""
                        imgTimescale = 1L
                        imgDuration = 0L
                        imgStartNumber = 1
                        imgTileCols = 1
                        imgTileRows = 1
                        imgWidth = 0
                        imgHeight = 0
                    }
                    "role" -> if (inAdaptationSet) {
                        curRole = attributes.getValue("value")?.lowercase().orEmpty()
                    }
                    "label" -> if (inAdaptationSet) {
                        inLabel = true
                        labelBuf.setLength(0)
                    }
                    "representation" -> if (inAdaptationSet) {
                        attributes.getValue("mimeType")?.lowercase()?.takeIf { it.isNotEmpty() }?.let {
                            if (curMimeType.isEmpty()) curMimeType = it
                        }
                        imgWidth = attributes.getValue("width")?.toIntOrNull() ?: imgWidth
                        imgHeight = attributes.getValue("height")?.toIntOrNull() ?: imgHeight
                    }
                    "segmenttemplate" -> if (inAdaptationSet) {
                        attributes.getValue("media")?.takeIf { it.isNotBlank() }?.let { imgMediaTemplate = it }
                        attributes.getValue("timescale")?.toLongOrNull()?.takeIf { it > 0L }?.let { imgTimescale = it }
                        attributes.getValue("duration")?.toLongOrNull()?.takeIf { it > 0L }?.let { imgDuration = it }
                        attributes.getValue("startNumber")?.toIntOrNull()?.let { imgStartNumber = it }
                    }
                    "essentialproperty" -> if (inAdaptationSet) {
                        val scheme = attributes.getValue("schemeIdUri")?.lowercase().orEmpty()
                        if (scheme.contains("thumbnail_tile")) {
                            val dim = TILE_DIM.find(attributes.getValue("value").orEmpty().trim())
                            if (dim != null) {
                                imgTileCols = dim.groupValues[1].toIntOrNull()?.coerceAtLeast(1) ?: 1
                                imgTileRows = dim.groupValues[2].toIntOrNull()?.coerceAtLeast(1) ?: 1
                            }
                        }
                    }
                }
            }

            override fun characters(ch: CharArray, start: Int, length: Int) {
                if (inLabel) labelBuf.append(ch, start, length)
            }

            override fun endElement(uri: String?, localName: String?, qName: String?) {
                val local = (localName?.takeIf { it.isNotEmpty() } ?: qName.orEmpty())
                    .substringAfterLast(':')
                    .lowercase()
                if (local == "label" && inLabel) {
                    curLabel = labelBuf.toString().trim()
                    inLabel = false
                } else if (local == "adaptationset" && inAdaptationSet) {
                    val isAudio = curContentType == "audio" || curMimeType.startsWith("audio/")
                    val isText = curContentType == "text" ||
                        curMimeType.startsWith("text/") ||
                        curMimeType.contains("ttml") ||
                        curMimeType.contains("vtt")
                    val isImage = curContentType == "image" || curMimeType.startsWith("image/")
                    val meta = MpdTrackMeta(curLang, curLabel, curRole, curMimeType)
                    if (isAudio) audioTracks.add(meta)
                    else if (isText) subtitleTracks.add(meta)
                    else if (isImage && imageTrack == null && imgMediaTemplate.isNotEmpty() && imgDuration > 0L) {
                        imageTrack = MpdImageTrack(
                            mediaTemplate = imgMediaTemplate,
                            timescale = imgTimescale,
                            duration = imgDuration,
                            startNumber = imgStartNumber,
                            tileCols = imgTileCols,
                            tileRows = imgTileRows,
                            width = imgWidth,
                            height = imgHeight,
                        )
                    }
                    inAdaptationSet = false
                }
            }
        }

        val factory = SAXParserFactory.newInstance().apply {
            isNamespaceAware = false
            runCatching { setFeature("http://xml.org/sax/features/external-general-entities", false) }
            runCatching { setFeature("http://xml.org/sax/features/external-parameter-entities", false) }
            runCatching { setFeature("http://apache.org/xml/features/nonvalidating/load-external-dtd", false) }
        }
        runCatching {
            factory.newSAXParser().parse(InputSource(StringReader(xmlText)), handler)
        }
        return ParsedMpd(isDynamic, timeShiftDepth, drmSchemes, audioTracks, subtitleTracks, imageTrack)
    }
}
