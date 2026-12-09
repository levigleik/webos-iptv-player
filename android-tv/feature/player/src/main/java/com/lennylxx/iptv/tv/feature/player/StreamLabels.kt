package com.lennylxx.iptv.tv.feature.player

/**
 * The OSD's format tags, from `src/utils/stream-info.ts`: the height tier,
 * HDR/HLG, and codec names. Media3 reports codecs as MIME subtypes
 * (`video/avc` → "AVC"), so they map onto the webOS names here.
 */
object StreamLabels {
    fun resolution(height: Int): String? = when {
        height <= 0 -> null
        height >= 2160 -> "4K"
        height >= 1080 -> "1080p"
        height >= 720 -> "720p"
        else -> "SD"
    }

    fun hdr(label: String): String? = when (label.trim().uppercase()) {
        "HDR10", "PQ", "HDR" -> "HDR"
        "HLG" -> "HLG"
        else -> null
    }

    private val CODECS = mapOf(
        "AVC" to "H.264",
        "H264" to "H.264",
        "HEVC" to "HEVC",
        "H265" to "HEVC",
        "DOLBY-VISION" to "Dolby Vision",
        "AV01" to "AV1",
        "X-VND.ON2.VP9" to "VP9",
        "VP9" to "VP9",
        "X-VND.ON2.VP8" to "VP8",
        "VP8" to "VP8",
        "MP4V-ES" to "MPEG-4",
        "MP4A-LATM" to "AAC",
        "AAC" to "AAC",
        "AC3" to "Dolby Digital",
        "EAC3" to "Dolby Digital+",
        "EAC3-JOC" to "Dolby Digital+ Atmos",
        "AC4" to "Dolby AC-4",
        "TRUE-HD" to "Dolby TrueHD",
        "OPUS" to "Opus",
        "MPEG" to "MP3",
        "FLAC" to "FLAC",
        "VND.DTS" to "DTS",
        "VND.DTS.HD" to "DTS",
    )

    /** A codec's OSD name, or null for one the webOS readout has no name for. */
    fun codec(mimeSubtype: String): String? = CODECS[mimeSubtype.trim().uppercase()]
}
