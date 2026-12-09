package com.lennylxx.iptv.tv.core.player

import androidx.media3.common.C
import androidx.media3.common.Format
import androidx.media3.common.TrackSelectionOverride
import androidx.media3.common.Tracks
import androidx.media3.exoplayer.ExoPlayer
import com.lennylxx.iptv.tv.core.model.AudioPref
import com.lennylxx.iptv.tv.core.model.AudioTrackOption
import com.lennylxx.iptv.tv.core.model.SubtitlePref
import com.lennylxx.iptv.tv.core.model.SubtitleTrackOption
import java.util.Locale

/**
 * Unified track extraction, selection, and per-stream preference matching
 * mirroring `src/utils/audio-tracks.ts` and `src/utils/subtitle-tracks.ts`.
 */
object TrackManager {

    data class TrackHandle(
        val group: Tracks.Group,
        val trackIndex: Int,
        val format: Format,
    )

    fun extractAudioTracks(tracks: Tracks): Pair<List<AudioTrackOption>, List<TrackHandle>> {
        val options = mutableListOf<AudioTrackOption>()
        val handles = mutableListOf<TrackHandle>()
        var idx = 0
        for (group in tracks.groups) {
            if (group.type != C.TRACK_TYPE_AUDIO) continue
            for (i in 0 until group.length) {
                if (!group.isTrackSupported(i)) continue
                val fmt = group.getTrackFormat(i)
                val label = formatAudioLabel(fmt, idx + 1)
                options.add(
                    AudioTrackOption(
                        index = idx,
                        label = label,
                        language = fmt.language.orEmpty(),
                        name = fmt.label.orEmpty(),
                        active = group.isTrackSelected(i),
                    ),
                )
                handles.add(TrackHandle(group, i, fmt))
                idx += 1
            }
        }
        return options to handles
    }

    fun extractSubtitleTracks(tracks: Tracks): Pair<List<SubtitleTrackOption>, List<TrackHandle>> {
        val options = mutableListOf<SubtitleTrackOption>()
        val handles = mutableListOf<TrackHandle>()
        var anyActive = false
        var idx = 0
        for (group in tracks.groups) {
            if (group.type != C.TRACK_TYPE_TEXT) continue
            for (i in 0 until group.length) {
                if (!group.isTrackSupported(i)) continue
                val fmt = group.getTrackFormat(i)
                val selected = group.isTrackSelected(i)
                if (selected) anyActive = true
                val isForced = (fmt.selectionFlags and C.SELECTION_FLAG_FORCED) != 0
                val label = formatSubtitleLabel(fmt, idx + 1, isForced)
                options.add(
                    SubtitleTrackOption(
                        index = idx,
                        label = label,
                        language = fmt.language.orEmpty(),
                        name = fmt.label.orEmpty(),
                        active = selected,
                        isForced = isForced,
                    ),
                )
                handles.add(TrackHandle(group, i, fmt))
                idx += 1
            }
        }
        val withOff = listOf(
            SubtitleTrackOption(index = -1, label = "Off", active = !anyActive),
        ) + options
        return withOff to handles
    }

    fun selectAudio(player: ExoPlayer, handle: TrackHandle) {
        val params = player.trackSelectionParameters.buildUpon()
            .setTrackTypeDisabled(C.TRACK_TYPE_AUDIO, false)
            .setOverrideForType(TrackSelectionOverride(handle.group.mediaTrackGroup, listOf(handle.trackIndex)))
            .build()
        player.trackSelectionParameters = params
    }

    fun selectSubtitle(player: ExoPlayer, handle: TrackHandle?) {
        val builder = player.trackSelectionParameters.buildUpon()
        if (handle == null) {
            builder.clearOverridesOfType(C.TRACK_TYPE_TEXT)
            builder.setTrackTypeDisabled(C.TRACK_TYPE_TEXT, true)
        } else {
            builder.setTrackTypeDisabled(C.TRACK_TYPE_TEXT, false)
            builder.setOverrideForType(TrackSelectionOverride(handle.group.mediaTrackGroup, listOf(handle.trackIndex)))
        }
        player.trackSelectionParameters = builder.build()
    }

    fun matchAudioPref(options: List<AudioTrackOption>, pref: AudioPref): Int? {
        if (pref.name.isNotBlank()) {
            options.firstOrNull { it.name.equals(pref.name, ignoreCase = true) }?.let { return it.index }
        }
        if (pref.lang.isNotBlank()) {
            options.firstOrNull { it.language.equals(pref.lang, ignoreCase = true) }?.let { return it.index }
        }
        return null
    }

    fun matchSubtitlePref(options: List<SubtitleTrackOption>, pref: SubtitlePref): Int? {
        if (pref.off) return -1
        val real = options.filter { it.index >= 0 }
        if (pref.name.isNotBlank()) {
            real.firstOrNull { it.name.equals(pref.name, ignoreCase = true) }?.let { return it.index }
        }
        if (pref.lang.isNotBlank()) {
            real.firstOrNull { it.language.equals(pref.lang, ignoreCase = true) }?.let { return it.index }
        }
        return null
    }

    private fun formatAudioLabel(fmt: Format, number: Int): String {
        val base = fmt.label?.takeIf { it.isNotBlank() }
            ?: fmt.language?.takeIf { it.isNotBlank() && it != "und" }?.let { langDisplayName(it) }
            ?: "Track $number"
        val ch = when (fmt.channelCount) {
            8 -> "7.1"
            6 -> "5.1"
            2 -> "2.0"
            1 -> "1.0"
            else -> ""
        }
        return if (ch.isNotEmpty() && ch !in base) "$base ($ch)" else base
    }

    private fun formatSubtitleLabel(fmt: Format, number: Int, isForced: Boolean): String {
        val base = fmt.label?.takeIf { it.isNotBlank() }
            ?: fmt.language?.takeIf { it.isNotBlank() && it != "und" }?.let { langDisplayName(it) }
            ?: "Track $number"
        return if (isForced && !base.contains("forced", ignoreCase = true)) "$base (Forced)" else base
    }

    private fun langDisplayName(code: String): String {
        val locale = Locale.forLanguageTag(code)
        val display = locale.getDisplayLanguage(Locale.getDefault())
        return display.takeIf { it.isNotBlank() && !it.equals(code, ignoreCase = true) }
            ?.replaceFirstChar { it.titlecase() }
            ?: code.uppercase()
    }
}
