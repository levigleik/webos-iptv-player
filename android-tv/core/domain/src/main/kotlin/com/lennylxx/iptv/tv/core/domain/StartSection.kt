package com.lennylxx.iptv.tv.core.domain

import com.lennylxx.iptv.tv.core.model.PlaylistEntry
import com.lennylxx.iptv.tv.core.model.PlaylistSourceType

object StartSection {
    // webOS loadData(coldStart): an enabled Xtream account opens Home and skips
    // auto-play, which would cover it; otherwise Live shows.
    fun coldStartsOnHome(playlists: List<PlaylistEntry>): Boolean =
        playlists.any { it.enabled && it.source == PlaylistSourceType.XTREAM && it.xtream != null }
}
