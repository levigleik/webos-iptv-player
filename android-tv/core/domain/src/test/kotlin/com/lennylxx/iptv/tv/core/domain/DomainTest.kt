package com.lennylxx.iptv.tv.core.domain

import com.lennylxx.iptv.tv.core.model.Channel
import com.lennylxx.iptv.tv.core.model.ChannelCustomization
import com.lennylxx.iptv.tv.core.model.ChannelOverride
import com.lennylxx.iptv.tv.core.model.DrmScheme
import com.lennylxx.iptv.tv.core.model.ManualEpgSource
import com.lennylxx.iptv.tv.core.model.PlaylistEntry
import com.lennylxx.iptv.tv.core.model.PlaylistSourceType
import com.lennylxx.iptv.tv.core.model.Programme
import com.lennylxx.iptv.tv.core.model.VodItem
import com.lennylxx.iptv.tv.core.model.XtreamCredentials
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test

class DomainTest {

    @Test
    fun `channelKey ignores volatile token parameters while preserving stream identity`() {
        val ch1 = Channel(name = "Alpha", url = "http://host/live/ch1.m3u8?token=abc&quality=hd")
        val ch2 = Channel(name = "Alpha", url = "http://host/live/ch1.m3u8?quality=hd&token=xyz")
        assertEquals(ChannelIdentity.channelKey(ch1), ChannelIdentity.channelKey(ch2))

        val last = ChannelIdentity.toLastChannel(0, ch1)
        assertEquals(0, ChannelIdentity.resolveLastChannelIndex(last, listOf(ch2)))
    }

    @Test
    fun `arabic script filter ignores Latin AR prefix and detects true Arabic letters`() {
        assertFalse(ArabicScript.hasArabicScript("AR | Alpha Sports"))
        assertTrue(ArabicScript.hasArabicScript("قناة أخبار"))
        assertFalse(ArabicScript.hiddenAsArabic(false, "قناة"))
        assertTrue(ArabicScript.hiddenAsArabic(true, "Normal", "قناة"))
    }

    @Test
    fun `movie versions strips tags and collapses copies keeping base label primary`() {
        val v1 = VodItem("acc1", "10", "Movie Alpha", addedAt = 100, year = 2024)
        val v2 = VodItem("acc1", "11", "Movie Alpha 4K [HDR]", addedAt = 200, year = 2024)
        val v3 = VodItem("acc1", "12", "Movie Alpha [L]", addedAt = 150, year = 2024)

        val parsed = MovieVersions.parseName("Movie Alpha 4K [DV] [L]")
        assertEquals("Movie Alpha", parsed.title)
        assertEquals("4K Dolby Vision", MovieVersions.labelFor(parsed.tags).video)
        assertTrue(MovieVersions.labelFor(parsed.tags).subtitled)

        val collapsed = MovieVersions.collapse(listOf(v2, v3, v1))
        assertEquals(1, collapsed.items.size)
        assertEquals("10", collapsed.items[0].streamId)
        assertEquals(3, collapsed.copies["10"]?.size)
    }

    @Test
    fun `catchup url builder supports append, shift, vod, and flussonic`() {
        val appendUrl = CatchupUrlBuilder.buildUrl(
            CatchupUrlBuilder.Request(
                liveUrl = "http://host/ch1/index.m3u8",
                type = "append",
                source = "?start={utc}&end={utcend}",
                startSecs = 1700000000,
                endSecs = 1700003600,
                nowSecs = 1700007200,
            ),
        )
        assertEquals("http://host/ch1/index.m3u8?start=1700000000&end=1700003600", appendUrl)

        val flussonicUrl = CatchupUrlBuilder.buildUrl(
            CatchupUrlBuilder.Request(
                liveUrl = "http://host/live/ch1/index.m3u8",
                type = "flussonic",
                source = "",
                startSecs = 1700000000,
                endSecs = 1700003600,
                nowSecs = 1700007200,
            ),
        )
        assertEquals("http://host/live/ch1/timeshift_abs-1700000000.m3u8", flussonicUrl)

        val vodUrl = CatchupUrlBuilder.buildUrl(
            CatchupUrlBuilder.Request(
                liveUrl = "http://host/ch1",
                type = "vod",
                source = "http://host/vod/{catchup-id}.m3u8",
                startSecs = 1700000000,
                endSecs = 1700003600,
                nowSecs = 1700007200,
                catchupId = "ep-99",
            ),
        )
        assertEquals("http://host/vod/ep-99.m3u8", vodUrl)
    }

    @Test
    fun `drm config parser supports widevine headers and inline clearkey`() {
        val wv = DrmConfigParser.parse(
            mapOf(
                "inputstream.adaptive.license_type" to "com.widevine.alpha",
                "inputstream.adaptive.license_key" to "https://host/lic|Authorization=Bearer tok1&X-Test=1",
            ),
        )
        assertNotNull(wv)
        assertEquals(DrmScheme.WIDEVINE, wv!!.scheme)
        assertEquals("https://host/lic", wv.licenseUrl)
        assertEquals("Bearer tok1", wv.licenseHeaders["Authorization"])

        val ck = DrmConfigParser.parse(
            mapOf(
                "inputstream.adaptive.license_type" to "clearkey",
                "inputstream.adaptive.license_key" to "00112233445566778899aabbccddeeff:ffeeddccbbaa99887766554433221100",
            ),
        )
        assertNotNull(ck)
        assertEquals(DrmScheme.CLEARKEY, ck!!.scheme)
        assertEquals("ffeeddccbbaa99887766554433221100", ck.clearKeys["00112233445566778899aabbccddeeff"])
    }

    @Test
    fun `channel customization renames, hides, and reorders channels`() {
        val ch1 = Channel(name = "Alpha", url = "http://host/a", group = "Group 1")
        val ch2 = Channel(name = "Bravo", url = "http://host/b", group = "Group 1")
        val ch3 = Channel(name = "Charlie", url = "http://host/c", group = "Group 1")
        val k1 = ChannelIdentity.channelKey(ch1)
        val k2 = ChannelIdentity.channelKey(ch2)
        val k3 = ChannelIdentity.channelKey(ch3)

        val custom = ChannelCustomization(
            overrides = mapOf(
                k1 to ChannelOverride(name = "Alpha Renamed"),
                k2 to ChannelOverride(hidden = true),
            ),
            order = listOf(k3, k1),
        )

        val result = ChannelCustomizationEngine.applyCustomization(listOf(ch1, ch2, ch3), custom)
        assertEquals(listOf("Charlie", "Alpha Renamed"), result.map { it.name })
    }

    @Test
    fun `epg sources prioritize manual over m3u over xtream and respect guideOff`() {
        val p1 = PlaylistEntry(
            id = "p1",
            name = "Acc 1",
            url = "http://host:8080",
            source = PlaylistSourceType.XTREAM,
            xtream = XtreamCredentials("u1", "p1"),
        )
        val p2 = PlaylistEntry(
            id = "p2",
            name = "Acc 2",
            url = "http://host2:8080",
            source = PlaylistSourceType.XTREAM,
            xtream = XtreamCredentials("u2", "p2"),
        )
        val sources = ChannelCustomizationEngine.buildEpgSources(
            playlists = listOf(p1, p2),
            manualSources = listOf(ManualEpgSource("http://host/manual.xml")),
            m3uDiscovered = emptyMap(),
            offsetsByUrl = mapOf("http://host/manual.xml" to 60),
            guideOffSources = setOf("p2"),
        )
        assertEquals(2, sources.size)
        assertEquals("http://host/manual.xml", sources[0].url)
        assertEquals(60, sources[0].offsetMinutes)
        assertTrue(sources[1].url.contains("host:8080/xmltv.php"))
    }

    @Test
    fun `epg time index finds current and upcoming programmes via binary search`() {
        val progs = listOf(
            Programme(1000L, 2000L, "Show 1"),
            Programme(2000L, 3000L, "Show 2"),
            Programme(3000L, 4000L, "Show 3"),
        )
        assertEquals("Show 2", EpgTimeIndex.currentProgramme(progs, 2500L)?.title)
        assertEquals(listOf("Show 3"), EpgTimeIndex.upcomingProgrammes(progs, 2500L, 4).map { it.title })
        assertEquals(0.5f, EpgTimeIndex.progressFraction(progs[1], 2500L), 0.01f)
    }

    @Test
    fun `skip intro formatting matches webOS compact notation`() {
        assertEquals("45s", SkipIntroFormatter.format(45))
        assertEquals("1m", SkipIntroFormatter.format(60))
        assertEquals("1m25s", SkipIntroFormatter.format(85))
    }

    @Test
    fun `isLiveStreamUrl keeps live and bare entries and drops VOD and series`() {
        assertTrue(XtreamUrlBuilder.isLiveStreamUrl("http://host/live/u/p/1.ts"))
        assertTrue(XtreamUrlBuilder.isLiveStreamUrl("http://host/u/p/1"))
        assertFalse(XtreamUrlBuilder.isLiveStreamUrl("http://host/movie/u/p/2.mp4"))
        assertFalse(XtreamUrlBuilder.isLiveStreamUrl("http://host/series/u/p/3.mkv?x=/live/"))
    }

    @Test
    fun `versionsOf keeps one copy per label even when the catalog lists a copy twice`() {
        fun vod(id: String, name: String, year: Int? = 2023, added: Long = 0) =
            VodItem(accountId = "a1", streamId = id, name = name, year = year, addedAt = added)
        val plain = vod("1", "Movie Alpha")
        val versions = MovieVersions.versionsOf(
            plain,
            listOf(
                plain,
                vod("2", "Movie Alpha 4K [HDR]", added = 5),
                vod("2", "Movie Alpha 4K [HDR]", added = 5),
                vod("3", "Movie Alpha [L]"),
                vod("4", "Movie Alpha 4K [HDR]", added = 1),
                vod("5", "Movie Alpha", year = 1990),
                vod("6", "Movie Bravo 4K"),
            ),
        )
        assertEquals(listOf("1", "3", "2"), versions.map { it.item.streamId })
        assertEquals(listOf("", "", "4K HDR"), versions.map { it.label.video })
        assertTrue(MovieVersions.versionsOf(plain, listOf(plain, vod("6", "Movie Bravo"))).isEmpty())
    }

    @Test
    fun `an enabled Xtream account cold-starts on Home, anything else on Live`() {
        val creds = XtreamCredentials(username = "u1", password = "p1")
        val m3u = PlaylistEntry(id = "p1", name = "List A", url = "http://host/a")
        val xtream = PlaylistEntry(id = "x1", name = "Account A", url = "http://host/b", source = PlaylistSourceType.XTREAM, xtream = creds)
        assertTrue(StartSection.coldStartsOnHome(listOf(m3u, xtream)))
        assertFalse(StartSection.coldStartsOnHome(listOf(m3u)))
        assertFalse(StartSection.coldStartsOnHome(listOf(xtream.copy(enabled = false))))
    }
}
