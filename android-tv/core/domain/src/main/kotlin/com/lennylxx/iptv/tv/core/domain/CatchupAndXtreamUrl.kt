package com.lennylxx.iptv.tv.core.domain

import com.lennylxx.iptv.tv.core.model.AppConfig
import com.lennylxx.iptv.tv.core.model.Channel
import com.lennylxx.iptv.tv.core.model.DvrWindow
import com.lennylxx.iptv.tv.core.model.XtreamCredentials
import com.lennylxx.iptv.tv.core.model.XtreamLiveCategoryFilter
import com.lennylxx.iptv.tv.core.model.XtreamLiveCategoryFilterMode
import com.lennylxx.iptv.tv.core.model.XtreamLiveOutputPreference
import java.net.URI
import java.net.URLEncoder
import java.util.Calendar
import java.util.GregorianCalendar
import java.util.TimeZone

internal object UtcDateParts {
    private val UTC_TZ: TimeZone = TimeZone.getTimeZone("UTC")

    data class Parts(
        val year: Int,
        val month: Int,
        val day: Int,
        val hour: Int,
        val minute: Int,
        val second: Int,
    )

    fun fromEpochSeconds(epochSecs: Long): Parts {
        val cal = GregorianCalendar(UTC_TZ).apply {
            timeInMillis = epochSecs * 1000L
        }
        return Parts(
            year = cal.get(Calendar.YEAR),
            month = cal.get(Calendar.MONTH) + 1,
            day = cal.get(Calendar.DAY_OF_MONTH),
            hour = cal.get(Calendar.HOUR_OF_DAY),
            minute = cal.get(Calendar.MINUTE),
            second = cal.get(Calendar.SECOND),
        )
    }

    fun formatIsoUtc(epochSecs: Long): String {
        val p = fromEpochSeconds(epochSecs)
        return "%04d-%02d-%02dT%02d:%02d:%02dZ".format(p.year, p.month, p.day, p.hour, p.minute, p.second)
    }

    fun formatXtreamTimeshift(epochSecs: Long): String {
        val p = fromEpochSeconds(epochSecs)
        return "%04d-%02d-%02d:%02d-%02d".format(p.year, p.month, p.day, p.hour, p.minute)
    }
}

/**
 * Pure URL derivation for Xtream Codes / XUI.one portals mirroring `src/utils/xtream-url.ts`.
 */
object XtreamUrlBuilder {
    private val SCHEME = Regex("""^https?://""", RegexOption.IGNORE_CASE)

    fun normalizeBaseUrl(input: String): String {
        var s = input.trim()
        if (!SCHEME.containsMatchIn(s)) s = "http://$s"
        return s.trimEnd('/')
    }

    private fun enc(value: String): String = URLEncoder.encode(value, "UTF-8").replace("+", "%20")

    private fun credsQuery(creds: XtreamCredentials): String =
        "username=${enc(creds.username)}&password=${enc(creds.password)}"

    fun resolveLiveOutput(
        preference: XtreamLiveOutputPreference,
        allowedOutputFormats: List<String> = emptyList(),
    ): String = when (preference) {
        XtreamLiveOutputPreference.HLS -> "m3u8"
        XtreamLiveOutputPreference.TS -> "ts"
        XtreamLiveOutputPreference.AUTO -> if ("m3u8" in allowedOutputFormats) "m3u8" else "ts"
    }

    fun playlistUrl(baseUrl: String, creds: XtreamCredentials, output: String = "ts"): String =
        "${normalizeBaseUrl(baseUrl)}/get.php?${credsQuery(creds)}&type=m3u_plus&output=$output"

    fun epgUrl(baseUrl: String, creds: XtreamCredentials): String =
        "${normalizeBaseUrl(baseUrl)}/xmltv.php?${credsQuery(creds)}"

    fun playerApiUrl(
        baseUrl: String,
        creds: XtreamCredentials,
        action: String? = null,
        params: Map<String, String> = emptyMap(),
    ): String {
        val sb = StringBuilder("${normalizeBaseUrl(baseUrl)}/player_api.php?${credsQuery(creds)}")
        if (!action.isNullOrBlank()) sb.append("&action=").append(enc(action))
        for ((k, v) in params) {
            sb.append('&').append(k).append('=').append(enc(v))
        }
        return sb.toString()
    }

    fun liveStreamUrl(baseUrl: String, creds: XtreamCredentials, streamId: String, output: String = "ts"): String =
        "${normalizeBaseUrl(baseUrl)}/live/${enc(creds.username)}/${enc(creds.password)}/${enc(streamId)}.$output"

    fun vodStreamUrl(baseUrl: String, creds: XtreamCredentials, streamId: String, ext: String): String {
        val cleanExt = ext.trim().trimStart('.').ifEmpty { "mp4" }
        return "${normalizeBaseUrl(baseUrl)}/movie/${enc(creds.username)}/${enc(creds.password)}/${enc(streamId)}.$cleanExt"
    }

    fun seriesEpisodeUrl(baseUrl: String, creds: XtreamCredentials, episodeId: String, ext: String): String {
        val cleanExt = ext.trim().trimStart('.').ifEmpty { "mp4" }
        return "${normalizeBaseUrl(baseUrl)}/series/${enc(creds.username)}/${enc(creds.password)}/${enc(episodeId)}.$cleanExt"
    }

    fun timeshiftUrl(
        baseUrl: String,
        creds: XtreamCredentials,
        streamId: String,
        startEpochSecs: Long,
        durationMinutes: Int,
        output: String = "ts",
    ): String {
        val dt = UtcDateParts.formatXtreamTimeshift(startEpochSecs)
        val dur = durationMinutes.coerceAtLeast(1)
        return "${normalizeBaseUrl(baseUrl)}/timeshift/${enc(creds.username)}/${enc(creds.password)}/$dur/$dt/${enc(streamId)}.$output"
    }

    /**
     * Extracts numeric Xtream live stream ID from common live stream URL shapes
     * (`/live/user/pass/12345.ts`, `/user/pass/12345`, etc.).
     */
    // get.php lists VOD and series too; Live keeps only the rest, as on webOS.
    fun isLiveStreamUrl(url: String): Boolean {
        val path = url.substringBefore('?').substringBefore('#')
        return !path.contains("/movie/") && !path.contains("/series/")
    }

    fun extractStreamIdFromLiveUrl(url: String): String? {
        val path = url.substringBefore('?').substringBefore('#')
        val last = path.substringAfterLast('/')
        val stem = last.substringBeforeLast('.')
        return stem.takeIf { it.isNotEmpty() && it.all { ch -> ch.isDigit() } }
    }

    fun categoryAllowed(categoryId: String, filter: XtreamLiveCategoryFilter?): Boolean {
        if (filter == null) return true
        return when (filter.mode) {
            XtreamLiveCategoryFilterMode.INCLUDE -> categoryId in filter.ids
            XtreamLiveCategoryFilterMode.EXCLUDE -> categoryId !in filter.ids
        }
    }
}

/**
 * M3U catch-up URL builder covering `default`, `append`, `shift`, `archive`,
 * `timeshift`, `vod`, Flussonic (`flussonic-hls/dash/ts`), Xtream (`xtream`/`xc`),
 * `$`-prefixed placeholders, and time-shift directives (`{{shift:start:...}}` / `{utc:+30m}`).
 * Mirrors `src/utils/catchup-url.ts`.
 */
object CatchupUrlBuilder {
    enum class Mode {
        DEFAULT,
        APPEND,
        SHIFT,
        ARCHIVE,
        TIMESHIFT,
        FLUSSONIC_HLS,
        FLUSSONIC_DASH,
        FLUSSONIC_TS,
        VOD,
        XTREAM,
    }

    data class Request(
        val liveUrl: String,
        val type: String,
        val source: String,
        val startSecs: Long,
        val endSecs: Long,
        val nowSecs: Long,
        val catchupId: String = "",
        val channelId: String = "",
        val correctionHours: Double = 0.0,
        val xtreamBaseUrl: String? = null,
        val xtreamCredentials: XtreamCredentials? = null,
        val xtreamStreamId: String? = null,
        val xtreamOutput: String = "ts",
    )

    private val CATCHUP_ID_REGEX = Regex("""\$?\{catchup-id\}""", RegexOption.IGNORE_CASE)
    private val GLOBAL_SHIFT_REGEX = Regex("""\{\{shift:(start|end):([+-]\d+[smhd]?)\}\}""", RegexOption.IGNORE_CASE)
    private val VAR_REGEX = Regex("""\$?\{([a-zA-Z_-]+)(?::([+-]\d+[smhd]?))?\}""")
    private val SHIFT_SPEC = Regex("""^([+-])(\d+)([smhd]?)$""", RegexOption.IGNORE_CASE)

    fun hasCatchup(channel: Channel): Boolean {
        val type = channel.catchup.trim().lowercase()
        val src = channel.catchupSource.trim()
        if (type == "xtream" || type == "xc") {
            return src.isNotEmpty() || !channel.catchupStreamId.isNullOrBlank() ||
                XtreamUrlBuilder.extractStreamIdFromLiveUrl(channel.url) != null
        }
        return resolveMode(type, src, channel.url) != null
    }

    fun needsCatchupId(channel: Channel): Boolean {
        val type = channel.catchup.trim().lowercase()
        if (type == "xtream" || type == "xc") return false
        val src = channel.catchupSource.trim()
        if (type == "vod") {
            val tmpl = src.ifEmpty { "{catchup-id}" }
            return CATCHUP_ID_REGEX.containsMatchIn(tmpl)
        }
        return CATCHUP_ID_REGEX.containsMatchIn(src)
    }

    fun isWithinRetention(channel: Channel, startMs: Long, nowMs: Long = System.currentTimeMillis()): Boolean {
        if (channel.catchupDays <= 0) return true
        return startMs >= nowMs - channel.catchupDays * 86_400_000L
    }

    fun isProgrammePlayable(
        channel: Channel,
        startMs: Long,
        stopMs: Long,
        catchupId: String?,
        nowMs: Long = System.currentTimeMillis(),
    ): Boolean {
        if (stopMs > nowMs) return false
        if (!hasCatchup(channel)) return false
        if (needsCatchupId(channel) && catchupId.isNullOrBlank()) return false
        return isWithinRetention(channel, startMs, nowMs)
    }

    fun buildUrl(req: Request): String? {
        val type = req.type.trim().lowercase()
        val src = req.source.trim()
        val correctionSecs = kotlin.math.round(req.correctionHours * 3600.0).toLong()
        val baseStart = req.startSecs + correctionSecs
        val baseEnd = req.endSecs + correctionSecs
        val baseNow = req.nowSecs + correctionSecs

        // Xtream native timeshift URL when type is xtream/xc and no custom template is given
        if ((type == "xtream" || type == "xc") && !src.contains('{')) {
            val creds = req.xtreamCredentials
            val baseUrl = req.xtreamBaseUrl
            val streamId = req.xtreamStreamId?.takeIf { it.isNotBlank() }
                ?: XtreamUrlBuilder.extractStreamIdFromLiveUrl(req.liveUrl)
            if (creds != null && !baseUrl.isNullOrBlank() && streamId != null) {
                val durMin = (((baseEnd - baseStart).coerceAtLeast(60L) + 59L) / 60L).toInt().coerceAtLeast(1)
                return XtreamUrlBuilder.timeshiftUrl(baseUrl, creds, streamId, baseStart, durMin, req.xtreamOutput)
            }
            if (src.isEmpty()) return null
        }

        val mode = resolveMode(type, src, req.liveUrl) ?: return null
        var template = when (mode) {
            Mode.DEFAULT -> src
            Mode.APPEND -> {
                val sep = if (src.startsWith("?") || src.startsWith("&") || src.startsWith("/")) "" else {
                    if ('?' in req.liveUrl) "&" else "?"
                }
                req.liveUrl + sep + src
            }
            Mode.SHIFT, Mode.ARCHIVE, Mode.TIMESHIFT -> {
                val sep = if ('?' in req.liveUrl) "&" else "?"
                "${req.liveUrl}${sep}utc={utc}&lutc={lutc}"
            }
            Mode.VOD -> src.ifEmpty { "{catchup-id}" }
            Mode.FLUSSONIC_HLS -> rewriteFlussonic(src.ifEmpty { req.liveUrl }, "timeshift_abs-{utc}.m3u8")
            Mode.FLUSSONIC_DASH -> rewriteFlussonic(src.ifEmpty { req.liveUrl }, "timeshift_abs-{utc}.mpd")
            Mode.FLUSSONIC_TS -> rewriteFlussonic(src.ifEmpty { req.liveUrl }, "timeshift_abs-{utc}.ts")
            Mode.XTREAM -> src
        }

        if (CATCHUP_ID_REGEX.containsMatchIn(template) && req.catchupId.isBlank()) {
            return null
        }

        // Apply optional global {{shift:start:+5m}} / {{shift:end:-2m}} directives
        var startShift = 0L
        var endShift = 0L
        template = GLOBAL_SHIFT_REGEX.replace(template) { m ->
            val delta = parseShiftSeconds(m.groupValues[2]) ?: 0L
            if (m.groupValues[1].equals("start", ignoreCase = true)) startShift += delta else endShift += delta
            ""
        }

        val start = baseStart + startShift
        val end = baseEnd + endShift
        val duration = (end - start).coerceAtLeast(60L)
        val durMin = ((duration + 59) / 60).coerceAtLeast(1L)
        val offset = (baseNow - start).coerceAtLeast(0L)

        return VAR_REGEX.replace(template) { match ->
            val rawName = match.groupValues[1]
            val shift = parseShiftSeconds(match.groupValues[2]) ?: 0L
            val lower = rawName.lowercase()
            when {
                rawName == "Y" -> UtcDateParts.fromEpochSeconds(start + shift).year.toString().padStart(4, '0')
                rawName == "m" -> UtcDateParts.fromEpochSeconds(start + shift).month.toString().padStart(2, '0')
                rawName == "d" -> UtcDateParts.fromEpochSeconds(start + shift).day.toString().padStart(2, '0')
                rawName == "H" -> UtcDateParts.fromEpochSeconds(start + shift).hour.toString().padStart(2, '0')
                rawName == "M" -> UtcDateParts.fromEpochSeconds(start + shift).minute.toString().padStart(2, '0')
                rawName == "S" -> UtcDateParts.fromEpochSeconds(start + shift).second.toString().padStart(2, '0')
                lower == "utc" || lower == "start" -> (start + shift).toString()
                lower == "utcend" || lower == "end" -> (end + shift).toString()
                lower == "lutc" || lower == "now" || lower == "timestamp" || lower == "current_utc" -> (baseNow + shift).toString()
                lower == "duration" -> duration.toString()
                lower == "durmin" -> durMin.toString()
                lower == "offset" -> offset.toString()
                lower == "catchup-id" -> req.catchupId
                lower == "channel-id" -> req.channelId
                lower == "start_iso" -> UtcDateParts.formatIsoUtc(start + shift)
                lower == "end_iso" -> UtcDateParts.formatIsoUtc(end + shift)
                lower == "now_iso" -> UtcDateParts.formatIsoUtc(baseNow + shift)
                lower.startsWith("start-") -> formatField(start + shift, lower.removePrefix("start-")) ?: match.value
                lower.startsWith("end-") -> formatField(end + shift, lower.removePrefix("end-")) ?: match.value
                else -> match.value
            }
        }
    }

    internal fun parseShiftSeconds(raw: String?): Long? {
        if (raw.isNullOrBlank()) return null
        val m = SHIFT_SPEC.find(raw.trim()) ?: return null
        val sign = if (m.groupValues[1] == "-") -1L else 1L
        val amount = m.groupValues[2].toLongOrNull() ?: return null
        val unit = when (m.groupValues[3].lowercase()) {
            "m" -> 60L
            "h" -> 3600L
            "d" -> 86400L
            else -> 1L
        }
        return sign * amount * unit
    }

    internal fun formatField(epochSecs: Long, field: String): String? {
        val p = UtcDateParts.fromEpochSeconds(epochSecs)
        return when (field) {
            "year" -> p.year.toString().padStart(4, '0')
            "mon" -> p.month.toString().padStart(2, '0')
            "day" -> p.day.toString().padStart(2, '0')
            "hour" -> p.hour.toString().padStart(2, '0')
            "min" -> p.minute.toString().padStart(2, '0')
            "sec" -> p.second.toString().padStart(2, '0')
            else -> null
        }
    }

    private fun resolveMode(type: String, src: String, liveUrl: String): Mode? {
        val usableSource = if ('/' in src) src else ""
        return when (type) {
            "append" -> if (src.isNotEmpty()) Mode.APPEND else null
            "vod" -> Mode.VOD
            "xtream", "xc" -> if (src.isNotEmpty()) Mode.XTREAM else null
            "default" -> if (usableSource.isNotEmpty()) Mode.DEFAULT else Mode.SHIFT
            "shift" -> if (usableSource.contains('{')) Mode.DEFAULT else Mode.SHIFT
            "archive" -> if (usableSource.contains('{')) Mode.DEFAULT else Mode.ARCHIVE
            "timeshift" -> if (usableSource.contains('{')) Mode.DEFAULT else Mode.TIMESHIFT
            "flussonic" -> {
                val base = usableSource.ifEmpty { liveUrl }
                when {
                    base.contains(".mpd", ignoreCase = true) -> Mode.FLUSSONIC_DASH
                    base.contains(".m3u8", ignoreCase = true) -> Mode.FLUSSONIC_HLS
                    base.contains(".ts", ignoreCase = true) || base.contains("mpegts", ignoreCase = true) -> Mode.FLUSSONIC_TS
                    else -> null
                }
            }
            "flussonic-hls" -> Mode.FLUSSONIC_HLS
            "flussonic-dash" -> Mode.FLUSSONIC_DASH
            "flussonic-ts", "fs" -> Mode.FLUSSONIC_TS
            else -> if (src.isNotEmpty()) Mode.DEFAULT else null
        }
    }

    private fun rewriteFlussonic(url: String, archiveFile: String): String {
        val uri = runCatching { URI(url) }.getOrNull() ?: return url
        val path = uri.rawPath ?: return url
        val dir = path.substringBeforeLast('/', "")
        val query = uri.rawQuery?.let { "?$it" }.orEmpty()
        return "${uri.scheme}://${uri.rawAuthority}$dir/$archiveFile$query"
    }
}

/**
 * Progressive D-pad seek scrubbing mirroring `src/utils/seek-scrub.ts`.
 */
object SeekScrub {
    fun stepSeconds(
        holdDurationMs: Long,
        spanSecs: Double,
    ): Double {
        val steps = AppConfig.Player.SEEK_STEPS_SECS
        val tier = (holdDurationMs / AppConfig.Player.SEEK_STEP_HOLD_MS).toInt().coerceIn(0, steps.lastIndex)
        val rawStep = steps[tier].toDouble()
        if (spanSecs <= 0.0) return rawStep
        val maxStep = (spanSecs * AppConfig.Player.SEEK_MAX_STEP_FRACTION).coerceAtLeast(steps.first().toDouble())
        return minOf(rawStep, maxStep)
    }

    fun clampTarget(targetSecs: Double, minSecs: Double, maxSecs: Double): Double {
        val safeMax = (maxSecs - AppConfig.Player.SEEK_END_PAD_SECS).coerceAtLeast(minSecs)
        return targetSecs.coerceIn(minSecs, safeMax)
    }

    fun goLiveTarget(window: DvrWindow): Double =
        (window.endSecs - AppConfig.Player.DVR_GO_LIVE_PAD_SECS).coerceAtLeast(window.startSecs)

    fun oldestTarget(window: DvrWindow): Double =
        (window.startSecs + AppConfig.Player.DVR_OLDEST_PAD_SECS).coerceAtMost(window.endSecs)
}
