package com.lennylxx.iptv.tv.feature.player

import com.lennylxx.iptv.tv.core.model.AudioTrackOption
import com.lennylxx.iptv.tv.core.model.SubtitleTrackOption
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class PlayerMenuModelTest {

    private val episode = PlayerMenuContext(live = false, skipAvailable = true, skipSeconds = 85, subtitleSearch = true, speedAvailable = true)

    @Test
    fun `live main page leads with Guide, Favorite and Settings`() {
        val keys = PlayerMenuModel.entries(PlayerMenuMode.MAIN, PlayerMenuContext(live = true)).map { it.key }
        assertEquals(listOf("color:RED", "color:GREEN", "color:BLUE", "open:aspect"), keys)
    }

    @Test
    fun `vod main page keeps only Settings among the colors and adds skip, subtitles and speed`() {
        val keys = PlayerMenuModel.entries(PlayerMenuMode.MAIN, episode).map { it.key }
        assertEquals(listOf("color:BLUE", "open:skip", "open:subs", "open:aspect", "open:speed"), keys)
    }

    @Test
    fun `audio row needs two tracks`() {
        val one = episode.copy(audioTracks = listOf(AudioTrackOption(0, "Track 1", active = true)))
        val two = one.copy(audioTracks = one.audioTracks + AudioTrackOption(1, "Track 2"))
        assertFalse(PlayerMenuModel.entries(PlayerMenuMode.MAIN, one).any { it is MenuEntry.OpenAudio })
        assertTrue(PlayerMenuModel.entries(PlayerMenuMode.MAIN, two).any { it is MenuEntry.OpenAudio })
    }

    // The skip picker used to apply a length without skipping, and the OSD button
    // skipped without letting the length be chosen.
    @Test
    fun `skip picker opens on the series' saved length past the Back row`() {
        val rows = PlayerMenuModel.entries(PlayerMenuMode.SKIP, episode)
        assertTrue(rows.first() is MenuEntry.Back)
        val focus = PlayerMenuModel.initialFocus(PlayerMenuMode.SKIP, episode)
        assertEquals(85, (rows[focus] as MenuEntry.PickSkip).seconds)
    }

    @Test
    fun `subtitles open on Off when no track is on`() {
        val ctx = episode.copy(subtitleTracks = listOf(SubtitleTrackOption(0, "Track 1"), SubtitleTrackOption(1, "Track 2")))
        val rows = PlayerMenuModel.entries(PlayerMenuMode.SUBTITLES, ctx)
        val focus = PlayerMenuModel.initialFocus(PlayerMenuMode.SUBTITLES, ctx)
        assertNull((rows[focus] as MenuEntry.PickSubtitle).track)
    }

    @Test
    fun `speed opens on the current rate`() {
        val ctx = episode.copy(speed = 1.5f)
        val rows = PlayerMenuModel.entries(PlayerMenuMode.SPEED, ctx)
        assertEquals(1.5f, (rows[PlayerMenuModel.initialFocus(PlayerMenuMode.SPEED, ctx)] as MenuEntry.PickSpeed).rate)
    }

    @Test
    fun `green opens the skip picker, then picks the length under focus`() {
        assertEquals(GreenKey.OPEN_SKIP, greenKeyAction(skipAvailable = true, menuVisible = false, menuMode = PlayerMenuMode.MAIN, sidebarVisible = false))
        assertEquals(GreenKey.PICK_FOCUSED_SKIP, greenKeyAction(skipAvailable = true, menuVisible = true, menuMode = PlayerMenuMode.SKIP, sidebarVisible = false))
        assertEquals(GreenKey.TOGGLE_FAVORITE, greenKeyAction(skipAvailable = false, menuVisible = false, menuMode = PlayerMenuMode.MAIN, sidebarVisible = true))
        assertEquals(GreenKey.NONE, greenKeyAction(skipAvailable = false, menuVisible = false, menuMode = PlayerMenuMode.MAIN, sidebarVisible = false))
    }

    @Test
    fun `skipping the intro stops at the end pad and never steps back`() {
        assertEquals(95.0, skipIntroTargetSecs(10.0, 600.0, 85)!!, 0.0)
        assertEquals(598.0, skipIntroTargetSecs(550.0, 600.0, 85)!!, 0.0)
        assertNull(skipIntroTargetSecs(599.0, 600.0, 85))
        assertNull(skipIntroTargetSecs(10.0, 0.0, 85))
    }

    @Test
    fun `stream tags use the webOS names`() {
        assertEquals("SD", StreamLabels.resolution(480))
        assertEquals("720p", StreamLabels.resolution(720))
        assertEquals("4K", StreamLabels.resolution(2160))
        assertNull(StreamLabels.resolution(0))
        assertEquals("H.264", StreamLabels.codec("AVC"))
        assertEquals("AAC", StreamLabels.codec("MP4A-LATM"))
        assertEquals("Dolby Digital+", StreamLabels.codec("EAC3"))
        assertEquals("HDR", StreamLabels.hdr("HDR10"))
        assertNull(StreamLabels.codec("X-UNKNOWN"))
    }

    @Test
    fun `an episode heads with its series over the code and title`() {
        val item = com.lennylxx.iptv.tv.core.model.VodQueueItem(
            url = "http://host/a",
            title = "Show",
            accountId = "acc1",
            itemId = "e1",
            kind = com.lennylxx.iptv.tv.core.model.ResumeKind.EPISODE,
            episodeTitle = "Pilot",
            watchlistOwner = com.lennylxx.iptv.tv.core.model.WatchlistOwner("s1", "Show"),
            searchMeta = com.lennylxx.iptv.tv.core.model.SearchMeta(season = 1, episode = 2),
        )
        assertEquals("Show" to "S1 E2 · Pilot", vodHeading(item))
        // Queued before titles were stored bare: the code isn't repeated.
        assertEquals("Show" to "S1 E2 · Pilot", vodHeading(item.copy(episodeTitle = "S1 E2 · Pilot")))
        assertEquals("Show" to "S1 E2", vodHeading(item.copy(episodeTitle = "S1 E2")))
    }

    // The Skip intro page stayed open under Up Next and still seeked on a pick.
    @Test
    fun `skip page closes once skipping no longer applies`() {
        assertTrue(PlayerMenuModel.pageStillApplies(PlayerMenuMode.SKIP, episode))
        assertFalse(PlayerMenuModel.pageStillApplies(PlayerMenuMode.SKIP, episode.copy(skipAvailable = false)))
        assertTrue(PlayerMenuModel.pageStillApplies(PlayerMenuMode.MAIN, episode.copy(skipAvailable = false)))
    }

    // Digits in a movie tuned a live channel and lost the resume point.
    @Test
    fun `number keys tune channels only outside a movie or episode`() {
        assertTrue(acceptsChannelDigits(null))
        assertFalse(
            acceptsChannelDigits(
                com.lennylxx.iptv.tv.core.model.VodQueueItem(
                    url = "http://host/a", title = "Movie", accountId = "acc1", itemId = "m1",
                    kind = com.lennylxx.iptv.tv.core.model.ResumeKind.VOD,
                ),
            ),
        )
    }
}
