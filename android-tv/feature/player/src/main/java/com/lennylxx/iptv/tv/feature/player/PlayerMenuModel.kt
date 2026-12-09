package com.lennylxx.iptv.tv.feature.player

import com.lennylxx.iptv.tv.core.model.AppConfig
import com.lennylxx.iptv.tv.core.model.AspectRatioMode
import com.lennylxx.iptv.tv.core.model.AudioTrackOption
import com.lennylxx.iptv.tv.core.model.SidecarSubtitle
import com.lennylxx.iptv.tv.core.model.SubtitleTrackOption

/** The player settings panel's pages (`PlayerMenu.mode` in `player-menu.ts`). */
enum class PlayerMenuMode { MAIN, AUDIO, SUBTITLES, SPEED, ASPECT, SKIP }

/** The color rows: Red opens the Guide, Green toggles the favorite, Blue opens Settings. */
enum class MenuColor { RED, GREEN, BLUE }

sealed class MenuEntry(val key: String) {
    class Color(val color: MenuColor) : MenuEntry("color:$color")
    data object OpenSkip : MenuEntry("open:skip")
    data object OpenAudio : MenuEntry("open:audio")
    data object OpenSubtitles : MenuEntry("open:subs")
    data object OpenAspect : MenuEntry("open:aspect")
    data object OpenSpeed : MenuEntry("open:speed")
    data object Back : MenuEntry("back")
    class PickSkip(val seconds: Int) : MenuEntry("skip:$seconds")
    class PickAudio(val track: AudioTrackOption) : MenuEntry("audio:${track.index}")
    class PickSubtitle(val track: SubtitleTrackOption?) : MenuEntry("sub:${track?.index ?: -1}")
    class PickSidecar(val sidecar: SidecarSubtitle) : MenuEntry("sidecar:${sidecar.id}")
    class ActiveOnlineSubtitle(val label: String) : MenuEntry("online:$label")
    class PickAspect(val mode: AspectRatioMode) : MenuEntry("aspect:${mode.id}")
    class PickSpeed(val rate: Float) : MenuEntry("speed:$rate")
    data object SearchOnline : MenuEntry("search")
    data object SubtitleSync : MenuEntry("sync")
}

data class PlayerMenuContext(
    val live: Boolean,
    val skipAvailable: Boolean = false,
    val skipSeconds: Int = AppConfig.Player.SKIP_INTRO_DEFAULT_SECS,
    val audioTracks: List<AudioTrackOption> = emptyList(),
    // Real tracks only: the "Off" row is the panel's own.
    val subtitleTracks: List<SubtitleTrackOption> = emptyList(),
    val sidecars: List<SidecarSubtitle> = emptyList(),
    val activeSidecarName: String? = null,
    val subtitleSearch: Boolean = false,
    val subtitleSyncAvailable: Boolean = false,
    val speedAvailable: Boolean = false,
    val speed: Float = 1f,
    val aspect: AspectRatioMode = AspectRatioMode.AUTO,
)

object PlayerMenuModel {
    const val AUTO_HIDE_MS = 5000L

    fun entries(mode: PlayerMenuMode, ctx: PlayerMenuContext): List<MenuEntry> = when (mode) {
        PlayerMenuMode.MAIN -> buildList {
            if (ctx.live) {
                add(MenuEntry.Color(MenuColor.RED))
                add(MenuEntry.Color(MenuColor.GREEN))
            }
            add(MenuEntry.Color(MenuColor.BLUE))
            if (ctx.skipAvailable) add(MenuEntry.OpenSkip)
            if (ctx.audioTracks.size >= 2) add(MenuEntry.OpenAudio)
            if (hasSubtitleRow(ctx)) add(MenuEntry.OpenSubtitles)
            add(MenuEntry.OpenAspect)
            if (ctx.speedAvailable) add(MenuEntry.OpenSpeed)
        }
        PlayerMenuMode.AUDIO -> listOf(MenuEntry.Back) + ctx.audioTracks.map { MenuEntry.PickAudio(it) }
        PlayerMenuMode.SUBTITLES -> buildList {
            add(MenuEntry.Back)
            add(MenuEntry.PickSubtitle(null))
            ctx.subtitleTracks.forEach { add(MenuEntry.PickSubtitle(it)) }
            ctx.sidecars.forEach { add(MenuEntry.PickSidecar(it)) }
            val activeExternal = ctx.activeSidecarName
            if (!activeExternal.isNullOrBlank() && ctx.sidecars.none { it.name == activeExternal }) {
                add(MenuEntry.ActiveOnlineSubtitle(activeExternal))
            }
            if (ctx.subtitleSearch) add(MenuEntry.SearchOnline)
            if (ctx.subtitleSyncAvailable) add(MenuEntry.SubtitleSync)
        }
        PlayerMenuMode.SPEED -> listOf(MenuEntry.Back) + AppConfig.Player.PLAYBACK_RATES.map { MenuEntry.PickSpeed(it) }
        PlayerMenuMode.ASPECT -> listOf(MenuEntry.Back) + AspectRatioMode.entries.map { MenuEntry.PickAspect(it) }
        PlayerMenuMode.SKIP -> listOf(MenuEntry.Back) + AppConfig.Player.SKIP_INTRO_OPTIONS_SECS.map { MenuEntry.PickSkip(it) }
    }

    /** A page opens on its current value, past the Back row; the main page on its first row. */
    fun initialFocus(mode: PlayerMenuMode, ctx: PlayerMenuContext): Int {
        val rows = entries(mode, ctx)
        val active = rows.indexOfFirst { isActive(it, ctx) }
        return when {
            mode == PlayerMenuMode.MAIN -> 0
            active >= 0 -> active
            mode == PlayerMenuMode.AUDIO -> 0
            else -> 1
        }
    }

    fun isActive(entry: MenuEntry, ctx: PlayerMenuContext): Boolean = when (entry) {
        is MenuEntry.PickAudio -> entry.track.active
        is MenuEntry.PickSubtitle -> {
            val sidecarOn = ctx.activeSidecarName != null
            if (entry.track == null) !sidecarOn && ctx.subtitleTracks.none { it.active } else !sidecarOn && entry.track.active
        }
        is MenuEntry.PickSidecar -> ctx.activeSidecarName == entry.sidecar.name
        is MenuEntry.ActiveOnlineSubtitle -> ctx.activeSidecarName == entry.label
        is MenuEntry.PickSpeed -> entry.rate == ctx.speed
        is MenuEntry.PickAspect -> entry.mode == ctx.aspect
        is MenuEntry.PickSkip -> entry.seconds == ctx.skipSeconds
        else -> false
    }

    /** The Skip intro page closes once skipping no longer applies (Up Next took over). */
    fun pageStillApplies(mode: PlayerMenuMode, ctx: PlayerMenuContext): Boolean =
        mode != PlayerMenuMode.SKIP || ctx.skipAvailable

    private fun hasSubtitleRow(ctx: PlayerMenuContext): Boolean =
        ctx.subtitleTracks.isNotEmpty() || ctx.sidecars.isNotEmpty() || ctx.subtitleSearch
}

/** What the Green key does in the player (`App.handleAction` + `PlayerMenu.toggleSkipIntro`). */
enum class GreenKey { OPEN_SKIP, PICK_FOCUSED_SKIP, TOGGLE_FAVORITE, NONE }

fun greenKeyAction(skipAvailable: Boolean, menuVisible: Boolean, menuMode: PlayerMenuMode, sidebarVisible: Boolean): GreenKey = when {
    skipAvailable && menuVisible && menuMode == PlayerMenuMode.SKIP -> GreenKey.PICK_FOCUSED_SKIP
    skipAvailable -> GreenKey.OPEN_SKIP
    sidebarVisible || menuVisible -> GreenKey.TOGGLE_FAVORITE
    else -> GreenKey.NONE
}

/** Skipping the intro moves on by [seconds], never past the end pad and never back. */
fun skipIntroTargetSecs(positionSecs: Double, durationSecs: Double, seconds: Int): Double? {
    if (durationSecs <= 0.0) return null
    val max = (durationSecs - AppConfig.Player.SEEK_END_PAD_SECS).coerceAtLeast(0.0)
    if (positionSecs >= max) return null
    return minOf(max, positionSecs + seconds)
}

/** Number keys tune a channel; in a movie or episode they do nothing, as on webOS. */
fun acceptsChannelDigits(vod: com.lennylxx.iptv.tv.core.model.VodQueueItem?): Boolean = vod == null
