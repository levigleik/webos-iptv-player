package com.lennylxx.iptv.tv.core.parsers

import com.lennylxx.iptv.tv.core.model.PlaylistFormat
import com.lennylxx.iptv.tv.core.model.UNCATEGORIZED_GROUP
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.StringReader

class M3uParserTest {

    @Test
    fun `parses extended M3U with header EPG, groups, headers, KODIPROP, and catchup`() {
        val m3u = """
            #EXTM3U url-tvg="http://host/epg1.xml,http://host/epg2.xml" max-connections="3" x-playlist-name="List A"
            #EXTINF:-1 tvg-id="ch1" tvg-logo="http://host/logo1.png" tvg-chno="101" group-title="Group A;Group B" catchup="append" catchup-source="?start={utc}&end={utcend}" catchup-days="7" seek_preview="http://host/thumb/{utc}.jpg",Alpha TV
            #EXTVLCOPT:http-referrer=http://host/ref
            #KODIPROP:inputstream.adaptive.license_type=widevine
            #EXTHTTP:{"Authorization":"Bearer tok1"}
            http://host/live/ch1.m3u8|User-Agent=AgentOne&Cookie=sid%3D1
            #EXTINF:-1 tvg-id="ch2" radio="true",Bravo Radio
            #EXTGRP:Audio
            http://host/live/ch2.ts
        """.trimIndent()

        val parsed = M3uParser.parse(m3u)
        assertEquals(PlaylistFormat.EXTENDED_M3U, parsed.format)
        assertEquals(listOf("http://host/epg1.xml", "http://host/epg2.xml"), parsed.epgUrls)
        assertEquals(3, parsed.maxConnections)
        assertEquals("List A", parsed.name)
        assertEquals(2, parsed.channels.size)

        val ch1 = parsed.channels[0]
        assertEquals("ch1", ch1.id)
        assertEquals("Alpha TV", ch1.name)
        assertEquals("Group A", ch1.group)
        assertEquals(listOf("Group A", "Group B"), ch1.sourceGroups)
        assertEquals(101, ch1.channelNumber)
        assertEquals("append", ch1.catchup)
        assertEquals("?start={utc}&end={utcend}", ch1.catchupSource)
        assertEquals(7, ch1.catchupDays)
        assertEquals("http://host/thumb/{utc}.jpg", ch1.seekPreview)
        assertEquals("http://host/live/ch1.m3u8", ch1.url)
        assertEquals("User-Agent=AgentOne&Cookie=sid%3D1", ch1.urlSuffix)
        assertEquals("Bearer tok1", ch1.httpHeaders?.get("Authorization"))
        assertEquals("AgentOne", ch1.httpHeaders?.get("User-Agent"))
        assertEquals("sid=1", ch1.httpHeaders?.get("Cookie"))
        assertEquals("widevine", ch1.extras?.get("inputstream.adaptive.license_type"))

        val ch2 = parsed.channels[1]
        assertEquals("Bravo Radio", ch2.name)
        assertEquals("Audio", ch2.group)
        assertTrue(ch2.radio)
    }

    @Test
    fun `revokes inherited header catchup once any channel declares its own`() {
        val m3u = """
            #EXTM3U catchup="shift" catchup-days="3"
            #EXTINF:-1 tvg-id="ch1",Alpha
            http://host/a
            #EXTINF:-1 tvg-id="ch2" catchup="append" catchup-source="?t={utc}",Bravo
            http://host/b
            #EXTINF:-1 tvg-id="ch3",Charlie
            http://host/c
        """.trimIndent()

        val parsed = M3uParser.parse(m3u)
        assertEquals("", parsed.channels[0].catchup)
        assertFalse(parsed.channels[0].catchupInherited)
        assertEquals("append", parsed.channels[1].catchup)
        assertEquals("", parsed.channels[2].catchup)
    }

    @Test
    fun `wraps single HLS master playlist when sourceUrl is given`() {
        val hls = """
            #EXTM3U
            #EXT-X-STREAM-INF:BANDWIDTH=1280000
            low.m3u8
        """.trimIndent()

        val parsed = M3uParser.parse(hls, sourceUrl = "http://host/stream/master.m3u8")
        assertEquals(PlaylistFormat.HLS_MASTER, parsed.format)
        assertEquals(1, parsed.channels.size)
        assertEquals("http://host/stream/master.m3u8", parsed.channels[0].url)
        assertEquals(UNCATEGORIZED_GROUP, parsed.channels[0].group)
        assertNull(parsed.channels[0].urlSuffix)
    }

    @Test
    fun `preserves literal pipe in query when suffix is not a known HTTP header`() {
        val m3u = """
            #EXTM3U
            #EXTINF:-1 tvg-id="ch1",Alpha
            http://host/play?opts=a|b
            #EXTINF:-1 tvg-id="ch2",Bravo
            http://host/play?opts=a|b|Referer=http://host/ref
        """.trimIndent()

        val parsed = M3uParser.parse(m3u)
        assertEquals("http://host/play?opts=a|b", parsed.channels[0].url)
        assertNull(parsed.channels[0].urlSuffix)
        assertNull(parsed.channels[0].httpHeaders)

        assertEquals("http://host/play?opts=a|b", parsed.channels[1].url)
        assertEquals("Referer=http://host/ref", parsed.channels[1].urlSuffix)
        assertEquals("http://host/ref", parsed.channels[1].httpHeaders?.get("Referer"))
    }

    @Test
    fun `keepUrl drops entries before they become channels and keeps their tags from leaking`() {
        val m3u = """
            #EXTM3U
            #EXTINF:-1 group-title="Live A",Alpha
            http://host/live/u/p/1.ts
            #EXTINF:-1 group-title="Movies A",Bravo
            #EXTGRP:Movies B
            http://host/movie/u/p/2.mp4
            #EXTINF:-1 group-title="Series A",Charlie
            http://host/series/u/p/3.mkv
            #EXTINF:-1,Delta
            http://host/live/u/p/4.ts
        """.trimIndent()

        val parsed = M3uParser.parse(StringReader(m3u), keepUrl = { !it.contains("/movie/") && !it.contains("/series/") })
        assertEquals(listOf("Alpha", "Delta"), parsed.channels.map { it.name })
        assertEquals(UNCATEGORIZED_GROUP, parsed.channels[1].group)
        assertEquals(listOf("Live A", UNCATEGORIZED_GROUP), parsed.groups)
    }
}
