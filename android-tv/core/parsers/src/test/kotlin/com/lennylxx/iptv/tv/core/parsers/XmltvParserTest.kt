package com.lennylxx.iptv.tv.core.parsers

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Test
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.nio.charset.StandardCharsets
import java.util.zip.GZIPOutputStream

class XmltvParserTest {

    @Test
    fun `parses channels, aliases, programmes, catchup-id, and timezone offset`() {
        val nowMs = XmltvParser.parseTimestamp("20261208120000 +0000")!!.epochMs
        val xml = """
            <?xml version="1.0" encoding="UTF-8"?>
            <tv source-info-name="Guide Feed">
              <channel id="ch1">
                <display-name>Alpha HD</display-name>
                <display-name>Alpha</display-name>
                <icon src="http://host/ch1.png"/>
              </channel>
              <programme start="20261208100000 -0300" stop="20261208110000 -0300" channel="ch1" catchup-id="prog-42">
                <title>Morning Show</title>
                <desc>Daily headlines</desc>
                <category>News</category>
                <icon src="http://host/prog1.png"/>
              </programme>
            </tv>
        """.trimIndent()

        val parsed = XmltvParser.parse(xml, XmltvParser.Options(nowMs = nowMs))
        assertEquals("Guide Feed", parsed.sourceName)
        assertEquals(-180, parsed.tzOffsetMinutes)
        assertEquals(1, parsed.channels.size)
        assertEquals("Alpha HD", parsed.channels["ch1"]?.name)
        assertEquals(listOf("Alpha"), parsed.channels["ch1"]?.aliases)

        val progs = parsed.programmes["ch1"]
        assertNotNull(progs)
        assertEquals(1, progs!!.size)
        assertEquals("Morning Show", progs[0].title)
        assertEquals("prog-42", progs[0].catchupId)
    }

    @Test
    fun `auto-decompresses gzipped XMLTV stream`() {
        val nowMs = XmltvParser.parseTimestamp("20261208120000 +0000")!!.epochMs
        val xml = """
            <tv>
              <channel id="ch2"><display-name>Bravo</display-name></channel>
              <programme start="20261208110000 +0000" stop="20261208130000 +0000" channel="ch2">
                <title>Feature Film</title>
              </programme>
            </tv>
        """.trimIndent()

        val bos = ByteArrayOutputStream()
        GZIPOutputStream(bos).use { it.write(xml.toByteArray(StandardCharsets.UTF_8)) }

        val parsed = XmltvParser.parse(ByteArrayInputStream(bos.toByteArray()), XmltvParser.Options(nowMs = nowMs))
        assertEquals("Feature Film", parsed.programmes["ch2"]?.firstOrNull()?.title)
    }
}
